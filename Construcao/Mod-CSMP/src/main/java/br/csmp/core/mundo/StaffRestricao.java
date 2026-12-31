package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import java.util.Iterator;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Cajados do AVM Staff (Staff Mod) so para quem um admin liberar, como a magia do Ars Nouveau:
 *  - sem permissao: nao pega os cajados do chao, e se um deles entrar no inventario (bau, troca, criativo de outro)
 *    ele e apagado. As pecas, sucatas e moldes do mod sao livres: qualquer um pode pegar e guardar (os admins dao);
 *  - com permissao (/csmp permissao cajado liberar &lt;jogador&gt; [cajado]): sempre tem o cajado no inventario; se perder,
 *    ganha outro. O cajado nao pode ser jogado no chao (volta para o inventario) e nao cai na morte (volta ao renascer).
 * Jogadores no criativo nao sao afetados (admins testando).
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class StaffRestricao {
    public static final String LIBERADO = "csmp_staff_liberado";
    private static final String CAJADO = "csmp_staff_cajado";
    private static final String GUARDADOS = "csmp_staff_guardados";
    private static final String ULTIMO_AVISO = "csmp_staff_aviso";
    private static final Set<String> MODS = Set.of("avm_staff", "avm_command_staff", "avm_staff_commandblock");
    /** Os cajados em si (as pecas, sucatas e moldes do mod contam como "itens do mod", mas nao sao cajados). */
    private static final Set<String> CAJADOS = Set.of("avm_staff:royal_staff", "avm_staff:scepter_of_friendship",
            "avm_staff:faint_scepter_of_friendship", "avm_staff:staff");
    private static final String PADRAO = "avm_staff:royal_staff";

    private StaffRestricao() {}

    public static boolean liberado(net.minecraft.world.entity.player.Player jogador) {
        return jogador.getPersistentData().getBoolean(LIBERADO);
    }

    /** Itens que so quem tem permissao pode ter: os cajados e tudo dos mods de cajado de comando. */
    private static boolean doMod(ItemStack item) {
        if (item.isEmpty()) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item.getItem());
        return CAJADOS.contains(id.toString()) || (MODS.contains(id.getNamespace()) && !"avm_staff".equals(id.getNamespace()));
    }

    private static boolean cajado(ItemStack item) {
        return !item.isEmpty() && CAJADOS.contains(BuiltInRegistries.ITEM.getKey(item.getItem()).toString());
    }

    private static boolean livre(ServerPlayer jogador) {
        return jogador.isCreative() || jogador.isSpectator();
    }

    private static void avisar(ServerPlayer jogador, String texto) {
        long agora = jogador.level().getGameTime();
        if (agora - jogador.getPersistentData().getLong(ULTIMO_AVISO) > 60L) {
            jogador.getPersistentData().putLong(ULTIMO_AVISO, agora);
            jogador.displayClientMessage(Component.literal(texto).withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), true);
        }
    }

    // ------------------------------------------------------------------ todo meio segundo

    @SubscribeEvent
    public static void aoTick(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador) || jogador.tickCount % 10 != 0 || livre(jogador)
                || !jogador.isAlive()) {
            return;
        }
        Inventory inv = jogador.getInventory();
        if (!liberado(jogador)) {
            boolean tirou = false;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (doMod(inv.getItem(i))) {
                    inv.setItem(i, ItemStack.EMPTY);
                    tirou = true;
                }
            }
            if (doMod(jogador.containerMenu.getCarried())) {
                jogador.containerMenu.setCarried(ItemStack.EMPTY);
                tirou = true;
            }
            if (tirou) {
                avisar(jogador, "O cajado se desfaz nas suas maos. Ele nao e seu.");
            }
            return;
        }
        // liberado: sempre com um cajado, e um so de cada (montar nele ou arremessa-lo o tira da mao por um instante)
        boolean tem = umSo(jogador);
        for (net.minecraft.world.inventory.Slot s : jogador.containerMenu.slots) {
            tem |= cajado(s.getItem());
        }
        if (tem) {
            SEM_CAJADO.remove(jogador.getUUID());
            return;
        }
        if (SEM_CAJADO.merge(jogador.getUUID(), 1, Integer::sum) < ESPERA) {
            return;
        }
        SEM_CAJADO.remove(jogador.getUUID());
        ItemStack novo = cajadoDe(jogador);
        if (!novo.isEmpty() && inv.add(novo)) {
            avisar(jogador, "O cajado volta para voce.");
        }
    }

    /** Quantas conferencias (meio segundo cada) sem cajado nenhum ate ganhar outro. */
    private static final int ESPERA = 10;
    private static final java.util.Map<java.util.UUID, Integer> SEM_CAJADO = new java.util.HashMap<>();
    /** O bloco encaixado no cajado (o bloco de comando, por exemplo). */
    private static final String ENCAIXADO = "avm_staff:staff_item";

    /** Tira os cajados repetidos: de cada tipo fica o mais completo. Verdadeiro se ha algum. */
    private static boolean umSo(ServerPlayer jogador) {
        Inventory inv = jogador.getInventory();
        java.util.Map<net.minecraft.world.item.Item, Integer> fica = new java.util.HashMap<>();
        ItemStack naMao = jogador.containerMenu.getCarried();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (cajado(item)) {
                Integer outro = fica.get(item.getItem());
                if (outro == null || completo(item) > completo(inv.getItem(outro))) {
                    fica.put(item.getItem(), i);
                }
            }
        }
        // o que esta preso no ponteiro vale mais, a nao ser que o guardado seja mais completo
        if (cajado(naMao)) {
            Integer outro = fica.get(naMao.getItem());
            if (outro == null || completo(naMao) >= completo(inv.getItem(outro))) {
                fica.put(naMao.getItem(), -1);
            } else {
                jogador.containerMenu.setCarried(ItemStack.EMPTY);
                devolver(jogador, naMao);
            }
        }
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (cajado(item) && fica.get(item.getItem()) != i) {
                inv.setItem(i, ItemStack.EMPTY);
                devolver(jogador, item);
            }
        }
        return !fica.isEmpty();
    }

    private static int completo(ItemStack item) {
        return item.getComponentsPatch().size() + (encaixado(item) ? 100 : 0);
    }

    private static boolean encaixado(ItemStack item) {
        var tipo = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse(ENCAIXADO));
        return tipo != null && item.has(tipo);
    }

    /** O cajado repetido some, mas o bloco que estava encaixado nele volta para o dono. */
    private static void devolver(ServerPlayer jogador, ItemStack item) {
        if (!encaixado(item) || !(item.save(jogador.registryAccess()) instanceof CompoundTag tag)) {
            return;
        }
        CompoundTag dentro = tag.getCompound("components").getCompound(ENCAIXADO);
        if (!dentro.contains("id")) {
            dentro = dentro.getCompound("item");
        }
        ItemStack.parse(jogador.registryAccess(), dentro).ifPresent(bloco -> {
            if (!bloco.isEmpty() && !jogador.getInventory().add(bloco)) {
                jogador.drop(bloco, false);
            }
        });
    }

    /** O cajado nao fica guardado em bau, bigorna nem moldura de receita: volta quando a pessoa fecha a tela. */
    @SubscribeEvent
    public static void aoFechar(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador) || livre(jogador) || !liberado(jogador)) {
            return;
        }
        for (net.minecraft.world.inventory.Slot s : evento.getContainer().slots) {
            if (s.container != jogador.getInventory() && cajado(s.getItem())) {
                ItemStack item = s.getItem().copy();
                s.set(ItemStack.EMPTY);
                if (!jogador.getInventory().add(item)) {
                    s.set(item);
                } else {
                    avisar(jogador, "O cajado volta para voce.");
                }
            }
        }
    }

    private static ItemStack cajadoDe(ServerPlayer jogador) {
        String id = jogador.getPersistentData().getString(CAJADO);
        ResourceLocation rl = ResourceLocation.tryParse(id.isEmpty() ? PADRAO : id);
        if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) {
            rl = ResourceLocation.parse(PADRAO);
            if (!BuiltInRegistries.ITEM.containsKey(rl)) {
                return ItemStack.EMPTY; // o Staff Mod nao esta instalado
            }
        }
        return new ItemStack(BuiltInRegistries.ITEM.get(rl));
    }

    // ------------------------------------------------------------------ chao, morte

    /** Sem permissao nao pega do chao. */
    @SubscribeEvent
    public static void aoPegar(ItemEntityPickupEvent.Pre evento) {
        if (evento.getPlayer() instanceof ServerPlayer jogador && !livre(jogador) && !liberado(jogador)
                && doMod(evento.getItemEntity().getItem())) {
            evento.setCanPickup(TriState.FALSE);
            avisar(jogador, "Esse cajado nao responde a voce.");
        }
    }

    /** O cajado nao vai para o chao: volta para o inventario de quem tem permissao (sem permissao, some). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoJogar(ItemTossEvent evento) {
        if (!(evento.getPlayer() instanceof ServerPlayer jogador) || livre(jogador)) {
            return;
        }
        ItemStack item = evento.getEntity().getItem();
        if (liberado(jogador) && cajado(item)) {
            evento.setCanceled(true);
            if (!jogador.getInventory().add(item.copy())) {
                jogador.containerMenu.setCarried(item.copy());
            }
            avisar(jogador, "O cajado se recusa a sair das suas maos.");
        } else if (!liberado(jogador) && doMod(item)) {
            evento.setCanceled(true); // so some
        }
    }

    /** Na morte o cajado nao cai: fica guardado e volta quando o jogador renasce. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoMorrer(LivingDropsEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador)) {
            return;
        }
        ListTag guardados = jogador.getPersistentData().getList(GUARDADOS, Tag.TAG_COMPOUND);
        Iterator<ItemEntity> it = evento.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack item = it.next().getItem();
            if (liberado(jogador) && cajado(item)) {
                guardados.add(item.save(jogador.registryAccess()));
                it.remove();
            } else if (!liberado(jogador) && doMod(item)) {
                it.remove();
            }
        }
        jogador.getPersistentData().put(GUARDADOS, guardados);
    }

    @SubscribeEvent
    public static void aoClonar(PlayerEvent.Clone evento) {
        CompoundTag velho = evento.getOriginal().getPersistentData();
        CompoundTag novo = evento.getEntity().getPersistentData();
        for (String chave : new String[] {LIBERADO, CAJADO, GUARDADOS}) {
            if (velho.contains(chave)) {
                novo.put(chave, velho.get(chave).copy());
            }
        }
    }

    @SubscribeEvent
    public static void aoRenascer(PlayerEvent.PlayerRespawnEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador)) {
            return;
        }
        ListTag guardados = jogador.getPersistentData().getList(GUARDADOS, Tag.TAG_COMPOUND);
        for (int i = 0; i < guardados.size(); i++) {
            ItemStack.parse(jogador.registryAccess(), guardados.getCompound(i)).ifPresent(item -> {
                if (!jogador.getInventory().add(item)) {
                    jogador.drop(item, false);
                }
            });
        }
        jogador.getPersistentData().remove(GUARDADOS);
    }

    // ------------------------------------------------------------------ /csmp permissao cajado

    public static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> comando() {
        return Commands.literal("cajado")
                .then(Commands.literal("liberar").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> liberar(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador"), PADRAO))
                        .then(Commands.argument("cajado", ResourceLocationArgument.id())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(CAJADOS, b))
                                .executes(ctx -> liberar(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador"),
                                        ResourceLocationArgument.getId(ctx, "cajado").toString())))))
                .then(Commands.literal("bloquear").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> bloquear(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador")))));
    }

    private static int liberar(net.minecraft.commands.CommandSourceStack fonte, ServerPlayer jogador, String cajado) {
        if (!CAJADOS.contains(cajado)) {
            br.csmp.core.comando.Msg.erro(fonte, "Cajado desconhecido: " + cajado + ". Use um destes: "
                    + String.join(", ", CAJADOS) + ".");
            return 0;
        }
        jogador.getPersistentData().putBoolean(LIBERADO, true);
        jogador.getPersistentData().putString(CAJADO, cajado);
        br.csmp.core.comando.Msg.ok(fonte, "Cajado liberado para {" + jogador.getName().getString() + "} ({" + cajado
                + "}). Ele sempre vai ter um no inventario.", true);
        return 1;
    }

    private static int bloquear(net.minecraft.commands.CommandSourceStack fonte, ServerPlayer jogador) {
        jogador.getPersistentData().putBoolean(LIBERADO, false);
        br.csmp.core.comando.Msg.ok(fonte, "Cajados bloqueados para {" + jogador.getName().getString()
                + "}. Os que ele tiver somem.", true);
        return 1;
    }
}
