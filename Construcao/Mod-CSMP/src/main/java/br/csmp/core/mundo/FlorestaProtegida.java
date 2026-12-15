package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * A Floresta das Betulas Indoceis nao se deixa levar:
 *  - os olhos (mod Olho de Betula) nao quebram, e o item some do inventario de quem nao e OP;
 *  - os troncos dentro do bioma nao quebram, nao descascam e aguentam explosao.
 * OP e criativo passam por cima (admins arrumando o mapa).
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class FlorestaProtegida {
    private static final String MOD_DO_OLHO = "olho_betula";
    private static final String ULTIMO_AVISO = "csmp_floresta_aviso";

    private FlorestaProtegida() {}

    private static boolean admin(Player jogador) {
        return jogador.hasPermissions(2) || jogador.isCreative();
    }

    private static boolean itemOlho(ItemStack item) {
        return !item.isEmpty() && MOD_DO_OLHO.equals(BuiltInRegistries.ITEM.getKey(item.getItem()).getNamespace());
    }

    private static boolean olho(BlockState estado) {
        return MOD_DO_OLHO.equals(BuiltInRegistries.BLOCK.getKey(estado.getBlock()).getNamespace())
                || estado.is(CsmpRegistro.BETULA_OLHO.get());
    }

    private static boolean protegido(LevelAccessor nivel, BlockPos pos, BlockState estado) {
        return olho(estado) || (estado.is(BlockTags.LOGS)
                && ((LevelReader) nivel).getBiome(pos).is(Bosques.BIOMA));
    }

    private static void avisar(Player jogador, String texto) {
        long agora = jogador.level().getGameTime();
        if (agora - jogador.getPersistentData().getLong(ULTIMO_AVISO) > 60L) {
            jogador.getPersistentData().putLong(ULTIMO_AVISO, agora);
            jogador.displayClientMessage(Component.literal(texto).withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoQuebrar(BlockEvent.BreakEvent evento) {
        Player jogador = evento.getPlayer();
        if (!admin(jogador) && protegido(evento.getLevel(), evento.getPos(), evento.getState())) {
            evento.setCanceled(true);
            avisar(jogador, olho(evento.getState()) ? "O olho nao sai do lugar." : "A madeira nao cede.");
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoDescascar(BlockEvent.BlockToolModificationEvent evento) {
        Player jogador = evento.getPlayer();
        if ((jogador == null || !admin(jogador)) && protegido(evento.getLevel(), evento.getPos(), evento.getState())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoExplodir(ExplosionEvent.Detonate evento) {
        Level nivel = evento.getLevel();
        evento.getAffectedBlocks().removeIf(pos -> protegido(nivel, pos, nivel.getBlockState(pos)));
    }

    @SubscribeEvent
    public static void aoMobQuebrar(LivingDestroyBlockEvent evento) {
        if (!(evento.getEntity() instanceof Player)
                && protegido(evento.getEntity().level(), evento.getPos(), evento.getState())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoTick(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador) || jogador.tickCount % 5 != 2 || admin(jogador)) {
            return;
        }
        Guardados.limparPorDentro(jogador, FlorestaProtegida::itemOlho);
        Inventory inv = jogador.getInventory();
        boolean tirou = false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (itemOlho(inv.getItem(i))) {
                inv.setItem(i, ItemStack.EMPTY);
                tirou = true;
            }
        }
        if (itemOlho(jogador.containerMenu.getCarried())) {
            jogador.containerMenu.setCarried(ItemStack.EMPTY);
            tirou = true;
        }
        if (tirou) {
            avisar(jogador, "O olho se desfaz nas suas maos.");
        }
    }

    @SubscribeEvent
    public static void aoPegar(ItemEntityPickupEvent.Pre evento) {
        if (itemOlho(evento.getItemEntity().getItem()) && !admin(evento.getPlayer())) {
            evento.setCanPickup(TriState.FALSE);
        }
    }

    /** Olho solto no chao so se um OP jogou. */
    @SubscribeEvent
    public static void aoAparecer(EntityJoinLevelEvent evento) {
        if (!evento.getLevel().isClientSide() && evento.getEntity() instanceof ItemEntity item && itemOlho(item.getItem())
                && !(item.getOwner() instanceof Player quem && admin(quem))) {
            evento.setCanceled(true);
        }
    }
}
