package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Removedor (item de administrador): clicar numa entidade com ele (botao esquerdo ou direito) tira a entidade do
 * mundo na hora, sem morte nem drops. Serve para estatuas, NPCs do Vazio, o Profeta e qualquer outra entidade,
 * ja que esses nao morrem. So funciona para quem tem permissao de administrador (op nivel 2); nunca remove jogadores.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Removedor {
    private Removedor() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void botaoDireito(PlayerInteractEvent.EntityInteract evento) {
        if (usar(evento.getEntity(), evento.getTarget(), evento.getEntity().getItemInHand(evento.getHand()).is(CsmpRegistro.REMOVEDOR.get()))) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void botaoEsquerdo(AttackEntityEvent evento) {
        if (usar(evento.getEntity(), evento.getTarget(), evento.getEntity().getMainHandItem().is(CsmpRegistro.REMOVEDOR.get()))) {
            evento.setCanceled(true);
        }
    }

    /** True se o clique foi com o Removedor (o evento normal e cancelado). */
    private static boolean usar(Player jogador, Entity alvo, boolean comRemovedor) {
        if (!comRemovedor) {
            return false;
        }
        if (!(jogador instanceof ServerPlayer sp) || !(sp.level() instanceof ServerLevel nivel)) {
            return true;
        }
        if (!sp.hasPermissions(2)) {
            sp.displayClientMessage(Component.literal("So administradores podem usar o Removedor.")
                    .withStyle(ChatFormatting.RED), true);
            return true;
        }
        if (alvo instanceof Player) {
            sp.displayClientMessage(Component.literal("O Removedor nao remove jogadores.").withStyle(ChatFormatting.RED), true);
            return true;
        }
        Entity raiz = alvo instanceof net.neoforged.neoforge.entity.PartEntity<?> parte ? parte.getParent() : alvo;
        String nome = raiz.getName().getString();
        nivel.sendParticles(ParticleTypes.POOF, raiz.getX(), raiz.getY() + raiz.getBbHeight() / 2.0D, raiz.getZ(),
                20, raiz.getBbWidth() / 2.0D, raiz.getBbHeight() / 2.0D, raiz.getBbWidth() / 2.0D, 0.02D);
        nivel.playSound(null, raiz.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8F, 0.6F);
        raiz.discard();
        sp.displayClientMessage(Component.literal("Removido: " + nome).withStyle(ChatFormatting.GRAY), true);
        return true;
    }
}
