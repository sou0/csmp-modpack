package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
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
    private static final float CAIR = 16.0F, LEVANTAR = 12.0F;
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

    /** 0 = de pe, 1 = de joelhos. */
    public static float quanto(LivingEntity quem, float idade) {
        if (CAIU.isEmpty() && LEVANTA.isEmpty()) {
            return 0.0F;
        }
        Integer t = CAIU.get(quem.getId());
        float f;
        if (t != null) {
            f = Mth.clamp((idade - t) / CAIR, 0.0F, 1.0F);
        } else {
            t = LEVANTA.get(quem.getId());
            if (t == null) {
                return 0.0F;
            }
            f = 1.0F - Mth.clamp((idade - t) / LEVANTAR, 0.0F, 1.0F);
            if (f <= 0.0F) {
                LEVANTA.remove(quem.getId());
            }
        }
        return f * f * (3.0F - 2.0F * f);
    }

    /** Poe o modelo de joelhos. As medidas sao em pixels do modelo (o chao e y = 24, para baixo e positivo). */
    public static void ajoelhar(HumanoidModel<?> m, float f, float idade) {
        float folego = Mth.sin(idade * 0.11F);
        float curva = 0.62F + 0.05F * folego;
        // o quadril fica logo acima das pernas dobradas; o tronco sobe dele, curvado para a frente (-z)
        float quadrilY = 21.5F, quadrilZ = 2.0F;
        float ombroY = quadrilY - 12.0F * Mth.cos(curva), ombroZ = quadrilZ - 12.0F * Mth.sin(curva);
        por(m.body, f, 0.0F, ombroY, ombroZ, curva, 0.0F, 0.0F);
        por(m.head, f, 0.0F, ombroY, ombroZ, 0.95F + 0.06F * folego, 0.0F, 0.06F);
        float bracoY = ombroY + 2.0F * Mth.cos(curva), bracoZ = ombroZ + 2.0F * Mth.sin(curva);
        por(m.rightArm, f, -5.0F, bracoY, bracoZ, -0.12F, 0.0F, 0.12F);
        por(m.leftArm, f, 5.0F, bracoY, bracoZ, -0.22F, 0.0F, -0.10F);
        por(m.rightLeg, f, -2.1F, quadrilY, quadrilZ, 1.50F, 0.10F, 0.0F);
        por(m.leftLeg, f, 2.1F, quadrilY, quadrilZ, 1.50F, -0.10F, 0.0F);
        m.hat.copyFrom(m.head);
    }

    private static void por(ModelPart p, float f, float x, float y, float z, float rx, float ry, float rz) {
        p.x = Mth.lerp(f, p.x, x);
        p.y = Mth.lerp(f, p.y, y);
        p.z = Mth.lerp(f, p.z, z);
        p.xRot = Mth.lerp(f, p.xRot, rx);
        p.yRot = Mth.lerp(f, Mth.wrapDegrees(p.yRot * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD, ry);
        p.zRot = Mth.lerp(f, p.zRot, rz);
    }
}
