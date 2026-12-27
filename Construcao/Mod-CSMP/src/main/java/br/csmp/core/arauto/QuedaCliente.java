package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/**
 * O Arauto caido ({@link Juizo}): cai de joelhos, curvado, com as maos quase no chao, respirando pesado, ate alguem o
 * curar. Vale por cima de qualquer animacao (o resource pack e avisado em EstatuaPoseMixin).
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class QuedaCliente {
    /** id -> idade (tickCount) em que caiu, ou em que comecou a levantar. */
    private static final Map<Integer, Integer> CAIU = new HashMap<>();
    private static final Map<Integer, Integer> LEVANTA = new HashMap<>();
    private static CameraType cameraAntes;

    private QuedaCliente() {}

    static void receber(List<Integer> ids) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            CAIU.clear();
            LEVANTA.clear();
            return;
        }
        for (int id : ids) {
            Entity e = mc.level.getEntity(id);
            if (e != null && !CAIU.containsKey(id)) {
                CAIU.put(id, e.tickCount);
                LEVANTA.remove(id);
                if (e == mc.player && mc.options.getCameraType().isFirstPerson()) {
                    cameraAntes = mc.options.getCameraType();
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                }
            }
        }
        CAIU.keySet().removeIf(id -> {
            if (ids.contains(id)) {
                return false;
            }
            Entity e = mc.level.getEntity(id);
            if (e != null) {
                LEVANTA.put(id, e.tickCount);
            }
            if (e == null || e == mc.player) {
                devolverCamera(mc);
            }
            return true;
        });
    }

    private static void devolverCamera(Minecraft mc) {
        if (cameraAntes != null) {
            mc.options.setCameraType(cameraAntes);
            cameraAntes = null;
        }
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        CAIU.clear();
        LEVANTA.clear();
        devolverCamera(Minecraft.getInstance());
    }

    /** Caido, caindo ou levantando. */
    static boolean ativa(LivingEntity quem) {
        if (CAIU.containsKey(quem.getId())) {
            return true;
        }
        Integer t = LEVANTA.get(quem.getId());
        if (t == null) {
            return false;
        }
        int foi = quem.tickCount - t;
        if (foi < 0 || foi > Gestos.LEVANTAR) {
            LEVANTA.remove(quem.getId());
            return false;
        }
        return true;
    }

    /** Cai em etapas, fica de joelhos respirando pesado e levanta em etapas (os quadros estao em {@link Gestos}). */
    static void posar(HumanoidModel<?> m, LivingEntity quem, float idade) {
        Integer t = CAIU.get(quem.getId());
        if (t != null) {
            float tempo = Math.max(0.0F, idade - t);
            float[] v = Gestos.cair(tempo);
            float f = Mth.clamp((tempo - Gestos.CAIR) / 10.0F, 0.0F, 1.0F) * Mth.sin(idade * 0.11F);
            v[3] += 0.05F * f;
            v[4] += 0.06F * f;
            Gestos.por(m, v, Laco.suave(tempo / 4.0F));
            return;
        }
        t = LEVANTA.get(quem.getId());
        if (t != null) {
            float tempo = Mth.clamp(idade - t, 0.0F, Gestos.LEVANTAR);
            Gestos.por(m, Gestos.levantar(tempo), Laco.suave((Gestos.LEVANTAR - tempo) / 7.0F));
        }
    }

    /** Enquanto se levanta nao anda (os pes escorregariam). */
    @SubscribeEvent
    public static void movimento(net.neoforged.neoforge.client.event.MovementInputUpdateEvent evento) {
        Integer t = LEVANTA.get(evento.getEntity().getId());
        if (t != null && evento.getEntity().tickCount - t < 26) {
            var i = evento.getInput();
            i.forwardImpulse = 0.0F;
            i.leftImpulse = 0.0F;
            i.up = i.down = i.left = i.right = i.jumping = i.shiftKeyDown = false;
        }
    }
}
