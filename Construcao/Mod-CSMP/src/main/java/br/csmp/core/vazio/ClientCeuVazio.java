package br.csmp.core.vazio;

import br.csmp.core.CsmpMod;
import br.csmp.core.mundo.ClientNeblina;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Ceu preto e nevoa do Vazio garantidos. Os eventos de nevoa do jogo nao bastavam: os mods de clima mexem na nevoa e
 * no ceu depois deles, e as vezes o Vazio ficava com o ceu aceso e quase sem nevoa. Aqui a nevoa e aplicada pelo
 * FogRendererMixin depois de todos, e o ceu desenhado por qualquer mod e coberto de preto logo em seguida.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientCeuVazio {
    private ClientCeuVazio() {}

    /** Nivel do Vazio se a nevoa dele vale para esta camera (nao embaixo d'agua, na lava, nem com cegueira). */
    private static ClientLevel noVazio(Camera camera) {
        ClientLevel nivel = Minecraft.getInstance().level;
        if (!Vazio.eh(nivel) || camera.getFluidInCamera() != FogType.NONE) {
            return null;
        }
        if (camera.getEntity() instanceof LivingEntity vivo
                && (vivo.hasEffect(MobEffects.BLINDNESS) || vivo.hasEffect(MobEffects.DARKNESS))) {
            return null;
        }
        return nivel;
    }

    /** Comeco e fim da nevoa no Vazio; null fora dele. */
    public static float[] distancias(Camera camera, float parcial) {
        ClientLevel nivel = noVazio(camera);
        return nivel == null ? null
                : new float[] {0.0F, AtmosferaVazio.distanciaDaNevoa(nivel.getGameTime(), parcial)};
    }

    /** Cor da nevoa (e do ceu) no Vazio; null fora dele. */
    public static float[] cor(Camera camera, float parcial) {
        ClientLevel nivel = noVazio(camera);
        if (nivel == null) {
            return null;
        }
        Vec3 c = AtmosferaVazio.corNevoa(nivel.getGameTime(), parcial);
        return new float[] {(float) c.x, (float) c.y, (float) c.z};
    }

    @SubscribeEvent
    public static void pintarCeu(RenderLevelStageEvent evento) {
        if (evento.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) {
            return;
        }
        float[] c = cor(evento.getCamera(), evento.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (c != null) {
            ClientNeblina.pintarTela(c[0], c[1], c[2], 1.0F);
        }
    }
}
