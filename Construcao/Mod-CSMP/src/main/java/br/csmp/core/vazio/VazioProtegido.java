package br.csmp.core.vazio;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * O Vazio nao se desfaz: ninguem (alem de OP e criativo) quebra blocos na dimensao do Vazio, nem o chao do Vazio
 * onde quer que ele esteja. Explosoes e mobs tambem nao levam blocos la dentro.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class VazioProtegido {
    private VazioProtegido() {}

    private static boolean admin(Player jogador) {
        return jogador.hasPermissions(2) || jogador.isCreative();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoQuebrar(BlockEvent.BreakEvent evento) {
        Player jogador = evento.getPlayer();
        if (admin(jogador)) {
            return;
        }
        boolean noVazio = evento.getLevel() instanceof net.minecraft.world.level.Level n && Vazio.eh(n);
        if (noVazio || evento.getState().is(CsmpRegistro.CHAO_VAZIO.get())) {
            evento.setCanceled(true);
            long agora = jogador.level().getGameTime();
            if (agora - jogador.getPersistentData().getLong("csmp_vazio_aviso") > 60L) {
                jogador.getPersistentData().putLong("csmp_vazio_aviso", agora);
                jogador.displayClientMessage(Component.literal("O Vazio nao cede.")
                        .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), true);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoMobQuebrar(LivingDestroyBlockEvent evento) {
        if (evento.getEntity().level() != null && Vazio.eh(evento.getEntity().level())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoExplodir(ExplosionEvent.Detonate evento) {
        if (Vazio.eh(evento.getLevel())) {
            evento.getAffectedBlocks().clear();
        }
    }
}
