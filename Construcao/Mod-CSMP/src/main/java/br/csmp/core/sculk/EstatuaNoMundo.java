package br.csmp.core.sculk;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import com.mojang.authlib.properties.Property;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Estatuas de sculk no mundo, pedido do lider:
 *  - quem sai do jogo virando estatua deixa a estatua no lugar (uma {@link EstatuaEntity}), e os itens dele ficam
 *    guardados nela; ao voltar ele recebe o que sobrou e a estatua some. A cura (/csmp curar) vale mesmo fora do jogo;
 *  - estatua completa (a cabeca ja travou) pode ser saqueada: clique com o botao direito nela, dentro ou fora do jogo.
 * Os itens vao na mesma ordem do inventario: 0-35 mochila e barra, 36-39 armadura (pes ate cabeca), 40 mao esquerda.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class EstatuaNoMundo {
    private static final String ARQUIVO = "csmp_estatuas_no_mundo";
    private static final int ITENS = 41;
    private static final EquipmentSlot[] ARMADURA = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    private EstatuaNoMundo() {}

    private static final class Guardado {
        UUID entidade;
        final SimpleContainer itens = new SimpleContainer(45);
    }

    private static final class Dados extends SavedData {
        final Map<UUID, Guardado> todos = new HashMap<>();

        static Dados ler(CompoundTag tag, HolderLookup.Provider registros) {
            Dados d = new Dados();
            for (Tag t : tag.getList("estatuas", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                Guardado g = new Guardado();
                g.entidade = c.hasUUID("entidade") ? c.getUUID("entidade") : null;
                for (Tag i : c.getList("itens", Tag.TAG_COMPOUND)) {
                    CompoundTag ci = (CompoundTag) i;
                    int slot = ci.getInt("Slot");
                    ItemStack.parse(registros, ci.getCompound("Item")).ifPresent(p -> {
                        if (slot >= 0 && slot < ITENS) g.itens.setItem(slot, p);
                    });
                }
                d.todos.put(c.getUUID("id"), g);
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
            ListTag lista = new ListTag();
            todos.forEach((id, g) -> {
                CompoundTag c = new CompoundTag();
                c.putUUID("id", id);
                if (g.entidade != null) c.putUUID("entidade", g.entidade);
                ListTag itens = new ListTag();
                for (int i = 0; i < ITENS; i++) {
                    ItemStack p = g.itens.getItem(i);
                    if (p.isEmpty()) continue;
                    CompoundTag ci = new CompoundTag();
                    ci.putInt("Slot", i);
                    ci.put("Item", p.save(registros));
                    itens.add(ci);
                }
                c.put("itens", itens);
                lista.add(c);
            });
            tag.put("estatuas", lista);
            return tag;
        }
    }

    private static Dados dados(MinecraftServer servidor) {
        return servidor.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Dados::new, Dados::ler), ARQUIVO);
    }

    /** A estatua ainda vale: o dono esta fora do jogo, ainda e estatua, e esta e a estatua da ultima saida dele. */
    static boolean continua(MinecraftServer servidor, EstatuaEntity e) {
        UUID dono = e.dono();
        if (dono == null || servidor.getPlayerList().getPlayer(dono) != null || EstatuaSculk.etapa(servidor, dono) < 1) {
            return false;
        }
        Guardado g = dados(servidor).todos.get(dono);
        return g != null && e.getUUID().equals(g.entidade);
    }

    // ------------------------------------------------------------------ sair e voltar

    /** Por ultimo: outros (o Bau de Oferendas) fecham antes os menus abertos e devolvem o que estava neles. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer j) || EstatuaSculk.etapa(j.server, j.getUUID()) < 1) return;
        j.doCloseContainer();
        Dados d = dados(j.server);
        Guardado g = d.todos.computeIfAbsent(j.getUUID(), k -> new Guardado());
        Inventory inv = j.getInventory();
        for (int i = 0; i < ITENS; i++) {
            ItemStack p = inv.removeItemNoUpdate(i);
            if (p.isEmpty()) continue;
            ItemStack antes = g.itens.getItem(i);
            if (antes.isEmpty()) {
                g.itens.setItem(i, p);
            } else {
                ItemStack sobra = g.itens.addItem(p);
                if (!sobra.isEmpty()) j.drop(sobra, false);
            }
        }
        ServerLevel nivel = j.serverLevel();
        EstatuaEntity e = new EstatuaEntity(CsmpRegistro.ESTATUA_SCULK.get(), nivel);
        e.moveTo(j.getX(), j.getY(), j.getZ(), j.yBodyRot, 0.0F);
        Property pele = j.getGameProfile().getProperties().get("textures").stream().findFirst().orElse(null);
        e.dono(j.getUUID(), j.getGameProfile().getName(), pele == null ? "" : pele.value());
        e.cabeca(net.minecraft.util.Mth.wrapDegrees(j.getYRot() - j.yBodyRot), j.getXRot());
        nivel.addFreshEntity(e);
        g.entidade = e.getUUID();
        d.setDirty();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void entrou(PlayerEvent.PlayerLoggedInEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer j)) return;
        Dados d = dados(j.server);
        Guardado g = d.todos.remove(j.getUUID());
        if (g == null) return;
        d.setDirty();
        Inventory inv = j.getInventory();
        for (int i = 0; i < ITENS; i++) {
            ItemStack p = g.itens.removeItemNoUpdate(i);
            if (p.isEmpty()) continue;
            if (inv.getItem(i).isEmpty()) {
                inv.setItem(i, p);
            } else if (!inv.add(p)) {
                j.drop(p, false);
            }
        }
        // a estatua some no proximo segundo dela (continua() ve que o dono voltou), carregada agora ou depois
        if (g.entidade != null && j.serverLevel().getEntity(g.entidade) instanceof EstatuaEntity e) {
            e.discard();
        }
    }

    // ------------------------------------------------------------------ saque

    /** Estatua de quem esta fora do jogo. */
    static void saquear(Player quem, EstatuaEntity estatua) {
        if (!(quem instanceof ServerPlayer j) || EstatuaSculk.semMaos(j.getUUID())) return;
        UUID dono = estatua.dono();
        if (dono == null) return;
        if (EstatuaSculk.etapa(j.server, dono) < 3) {
            j.displayClientMessage(Component.literal("O sculk ainda não fechou essa estátua.").withStyle(ChatFormatting.DARK_AQUA), true);
            return;
        }
        Guardado g = dados(j.server).todos.get(dono);
        if (g == null) return;
        Container itens = new Embrulho(g.itens, estatua, () -> dados(j.server).setDirty());
        abrir(j, itens, estatua.nome());
    }

    /** Estatua de quem esta no jogo: mexe direto no inventario dele. */
    @SubscribeEvent
    public static void clicar(PlayerInteractEvent.EntityInteract evento) {
        if (!(evento.getTarget() instanceof ServerPlayer alvo) || !(evento.getEntity() instanceof ServerPlayer j)
                || evento.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND || j == alvo
                || !EstatuaSculk.preso(alvo.getUUID()) || EstatuaSculk.semMaos(j.getUUID())
                || evento.getItemStack().is(CsmpRegistro.FRASCO_DE_LUZ.get())) {   // o frasco cura, nao saqueia
            return;
        }
        evento.setCanceled(true);
        evento.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        Inventory inv = alvo.getInventory();
        SimpleContainer espelho = new SimpleContainer(45) {
            @Override
            public ItemStack getItem(int i) {
                return i < ITENS ? inv.getItem(i) : ItemStack.EMPTY;
            }

            @Override
            public void setItem(int i, ItemStack p) {
                if (i < ITENS) inv.setItem(i, p);
            }

            @Override
            public ItemStack removeItem(int i, int n) {
                return i < ITENS ? inv.removeItem(i, n) : ItemStack.EMPTY;
            }

            @Override
            public ItemStack removeItemNoUpdate(int i) {
                return i < ITENS ? inv.removeItemNoUpdate(i) : ItemStack.EMPTY;
            }

            @Override
            public boolean isEmpty() {
                return inv.isEmpty();
            }

            @Override
            public void setChanged() {
                inv.setChanged();
            }

            @Override
            public boolean stillValid(Player p) {
                return !alvo.hasDisconnected() && alvo.isAlive() && EstatuaSculk.preso(alvo.getUUID())
                        && p.level() == alvo.level() && p.distanceToSqr(alvo) <= 36.0;
            }
        };
        abrir(j, espelho, alvo.getGameProfile().getName());
    }

    private static void abrir(ServerPlayer j, Container itens, String nome) {
        j.serverLevel().playSound(null, j.blockPosition(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F);
        j.openMenu(new SimpleMenuProvider((id, inventario, p) -> menu(id, inventario, itens),
                Component.literal("Estátua de " + nome)));
    }

    /** Baú de 5 fileiras: 4 do inventario, e na ultima a armadura (so a peca certa entra) e a mao esquerda. */
    private static ChestMenu menu(int id, Inventory inventario, Container itens) {
        ChestMenu m = new ChestMenu(MenuType.GENERIC_9x5, id, inventario, itens, 5);
        for (int k = 36; k < 45; k++) {
            Slot velho = m.slots.get(k);
            Slot novo;
            if (k < 40) {
                EquipmentSlot parte = ARMADURA[k - 36];
                novo = new Slot(itens, k, velho.x, velho.y) {
                    @Override
                    public boolean mayPlace(ItemStack p) {
                        Equipable e = Equipable.get(p);
                        return e != null && e.getEquipmentSlot() == parte;
                    }

                    @Override
                    public int getMaxStackSize() {
                        return 1;
                    }
                };
            } else if (k == 40) {
                novo = new Slot(itens, k, velho.x, velho.y);
            } else {
                novo = new Slot(itens, k, velho.x, velho.y) {
                    @Override
                    public boolean mayPlace(ItemStack p) {
                        return false;
                    }

                    @Override
                    public boolean mayPickup(Player p) {
                        return false;
                    }

                    @Override
                    public boolean isActive() {
                        return false;
                    }
                };
            }
            novo.index = k;
            m.slots.set(k, novo);
        }
        return m;
    }

    /** Os itens guardados de quem esta fora: so valem perto da estatua, e cada mudanca e salva. */
    private static final class Embrulho extends SimpleContainer {
        private final SimpleContainer guardado;
        private final Entity estatua;
        private final Runnable salvar;

        Embrulho(SimpleContainer guardado, Entity estatua, Runnable salvar) {
            super(45);
            this.guardado = guardado;
            this.estatua = estatua;
            this.salvar = salvar;
        }

        @Override
        public ItemStack getItem(int i) {
            return guardado.getItem(i);
        }

        @Override
        public void setItem(int i, ItemStack p) {
            if (i < ITENS) guardado.setItem(i, p);
            salvar.run();
        }

        @Override
        public ItemStack removeItem(int i, int n) {
            ItemStack p = guardado.removeItem(i, n);
            salvar.run();
            return p;
        }

        @Override
        public ItemStack removeItemNoUpdate(int i) {
            ItemStack p = guardado.removeItemNoUpdate(i);
            salvar.run();
            return p;
        }

        @Override
        public boolean isEmpty() {
            return guardado.isEmpty();
        }

        @Override
        public void setChanged() {
            salvar.run();
        }

        @Override
        public boolean stillValid(Player p) {
            return estatua.isAlive() && p.level() == estatua.level() && p.distanceToSqr(estatua) <= 36.0;
        }
    }
}
