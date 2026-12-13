package br.csmp.core.gelo;

import br.csmp.core.CsmpMod;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Voando com as asas de gelo e segurando o espaco, o Homem de Gelo quica no gelo e continua voando, ganhando um
 * pouco de velocidade a cada quique. O movimento do jogador e do cliente, por isso isto roda aqui.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class QuiqueNoGelo {
    private static final double SALTO = 0.38;
    private static final double IMPULSO = 0.12;
    private static final double VELOCIDADE_MAXIMA = 1.6;   // blocos por tick

    private QuiqueNoGelo() {}

    @SubscribeEvent
    public static void aoTick(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof LocalPlayer jogador)) return;
        if (!jogador.input.jumping || !jogador.onGround() || !jogador.isFallFlying() || !AsasDeGelo.tem(jogador)
                || !AsasDeGelo.geloEmbaixo(jogador, 0.5)) {
            return;
        }
        Vec3 v = jogador.getDeltaMovement();
        Vec3 frente = new Vec3(jogador.getLookAngle().x, 0, jogador.getLookAngle().z).normalize();
        double vx = v.x;
        double vz = v.z;
        if (v.horizontalDistance() < VELOCIDADE_MAXIMA) {
            vx += frente.x * IMPULSO;
            vz += frente.z * IMPULSO;
        }
        jogador.setDeltaMovement(vx, SALTO, vz);
        jogador.setOnGround(false);   // para o servidor, e para o jogo nao dar um pulo comum por cima
    }
}
