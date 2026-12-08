package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import java.util.Iterator;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
 * Command blocks so para quem um admin liberar, do mesmo jeito que os cajados (StaffRestricao):
 *  - com permissao (/csmp permissao commandblock liberar &lt;jogadores&gt;): sempre tem um command block (o que estiver dentro de um
 *    cajado tambem conta); se perder, ganha outro. Nao da para jogar no chao e nao cai na morte (volta ao renascer).
 *  - sem permissao: nao pega command block do chao, e se um entrar no inventario ele some.
 * Jogadores no criativo nao sao afetados (admins testando). Para usar com o Command Block Staff, libere tambem o
 * cajado (/csmp permissao cajado liberar).
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class CommandBlockRestricao {
    public static final String LIBERADO = "csmp_cb_liberado";
    private static final String GUARDADOS = "csmp_cb_guardados";
    private static final String ULTIMO_AVISO = "csmp_cb_aviso";
    private static final Set<String> BLOCOS = Set.of("minecraft:command_block", "minecraft:chain_command_block",
            "minecraft:repeating_command_block", "minecraft:command_block_minecart");

    private CommandBlockRestricao() {}

    public static boolean liberado(net.minecraft.world.entity.player.Player jogador) {
        return jogador.getPersistentData().getBoolean(LIBERADO);
    }

    private static boolean commandBlock(ItemStack item) {
        return !item.isEmpty() && BLOCOS.contains(BuiltInRegistries.ITEM.getKey(item.getItem()).toString());
    }

    /** Um item (cajado) que guarda um command block dentro. */
    private static boolean temDentro(ItemStack item) {
        return !item.isEmpty() && !item.getComponentsPatch().isEmpty()
                && item.getComponentsPatch().toString().contains("command_block");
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

    @SubscribeEvent
    public static void aoTick(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador) || jogador.tickCount % 10 != 5 || livre(jogador)
                || !jogador.isAlive()) {
            return;
        }
        Inventory inv = jogador.getInventory();
        if (!liberado(jogador)) {
            boolean tirou = false;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (commandBlock(inv.getItem(i))) {
                    inv.setItem(i, ItemStack.EMPTY);
                    tirou = true;
                }
            }
            if (commandBlock(jogador.containerMenu.getCarried())) {
                jogador.containerMenu.setCarried(ItemStack.EMPTY);
                tirou = true;
            }
            if (tirou) {
                avisar(jogador, "O bloco se apaga nas suas maos. Ele nao e seu.");
            }
            return;
        }
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (commandBlock(item) || temDentro(item)) {
                return;
            }
        }
        ItemStack carregado = jogador.containerMenu.getCarried();
        if (commandBlock(carregado) || temDentro(carregado)) {
            return;
        }
        if (inv.add(new ItemStack(Items.COMMAND_BLOCK))) {
            avisar(jogador, "O command block volta para voce.");
        }
    }

    @SubscribeEvent
    public static void aoPegar(ItemEntityPickupEvent.Pre evento) {
        if (evento.getPlayer() instanceof ServerPlayer jogador && !livre(jogador) && !liberado(jogador)
                && commandBlock(evento.getItemEntity().getItem())) {
            evento.setCanPickup(TriState.FALSE);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoJogar(ItemTossEvent evento) {
        if (!(evento.getPlayer() instanceof ServerPlayer jogador) || livre(jogador)) {
            return;
        }
        ItemStack item = evento.getEntity().getItem();
        if (!commandBlock(item)) {
            return;
        }
        evento.setCanceled(true);
        if (liberado(jogador)) {
            if (!jogador.getInventory().add(item.copy())) {
                jogador.containerMenu.setCarried(item.copy());
            }
            avisar(jogador, "O command block se recusa a sair das suas maos.");
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoMorrer(LivingDropsEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador)) {
            return;
        }
        ListTag guardados = jogador.getPersistentData().getList(GUARDADOS, Tag.TAG_COMPOUND);
        Iterator<ItemEntity> it = evento.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack item = it.next().getItem();
            if (!commandBlock(item)) {
                continue;
            }
            if (liberado(jogador)) {
                guardados.add(item.save(jogador.registryAccess()));
            }
            it.remove();
        }
        jogador.getPersistentData().put(GUARDADOS, guardados);
    }

    @SubscribeEvent
    public static void aoClonar(PlayerEvent.Clone evento) {
        CompoundTag velho = evento.getOriginal().getPersistentData();
        CompoundTag novo = evento.getEntity().getPersistentData();
        for (String chave : new String[] {LIBERADO, GUARDADOS}) {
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

    // ------------------------------------------------------------------ /csmp permissao commandblock

    public static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("commandblock")
                .then(Commands.literal("liberar").then(Commands.argument("jogadores", EntityArgument.players())
                        .executes(ctx -> mudar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), true))))
                .then(Commands.literal("bloquear").then(Commands.argument("jogadores", EntityArgument.players())
                        .executes(ctx -> mudar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), false))));
    }

    private static int mudar(CommandSourceStack fonte, java.util.Collection<ServerPlayer> jogadores, boolean liberar) {
        java.util.List<String> nomes = new java.util.ArrayList<>();
        for (ServerPlayer jogador : jogadores) {
            jogador.getPersistentData().putBoolean(LIBERADO, liberar);
            nomes.add(jogador.getName().getString());
        }
        String quem = String.join(", ", nomes);
        br.csmp.core.comando.Msg.ok(fonte, liberar
                ? "Command block liberado para {" + quem + "}. Sempre vai ter um no inventario."
                : "Command blocks bloqueados para {" + quem + "}. Os que tiver somem.", true);
        return jogadores.size();
    }
}
