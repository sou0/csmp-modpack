package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Vector3f;

/**
 * O desenho da crisalida ({@link Casulo}): uma casca em gomos, com a textura do sculk do jogo, que segue o contorno do corpo
 * (pes juntos, ombros largos, cabeca) e e tecida de baixo para cima; por cima, fios que a prendem ao chao. No fim ela racha
 * pela frente e as duas metades caem para os lados.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class CasuloCliente {
    private static final ResourceLocation SCULK = ResourceLocation.withDefaultNamespace("block/sculk");
    private static final ResourceLocation BRANCO = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final int LADOS = 24;
    private static final int GOMO = 4;               // aneis por gomo
    private static final int ANEIS = 35;             // cada anel tem 1/16 de bloco
    private static final float ALTO = ANEIS / 16.0F;
    /** Altura (blocos) e meia largura do contorno do corpo. */
    private static final float[][] CONTORNO = {{0.0F, 0.16F}, {0.12F, 0.27F}, {0.42F, 0.36F}, {0.72F, 0.54F}, {1.15F, 0.58F},
            {1.38F, 0.58F}, {1.52F, 0.42F}, {1.62F, 0.39F}, {1.85F, 0.40F}, {2.03F, 0.30F}, {2.19F, 0.05F}};

    private static final Map<Integer, Integer> VIVOS = new HashMap<>();
    private static CameraType cameraAntes;

    private CasuloCliente() {}

    static void casulo(int jogador, boolean comeca) {
        Minecraft mc = Minecraft.getInstance();
        boolean eu = mc.player != null && mc.player.getId() == jogador;
        if (!comeca) {
            VIVOS.remove(jogador);
            if (eu) {
                devolverCamera(mc);
            }
            return;
        }
        VIVOS.put(jogador, 0);
        if (eu && mc.options.getCameraType().isFirstPerson()) {
            cameraAntes = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        }
    }

    private static void devolverCamera(Minecraft mc) {
        if (cameraAntes != null) {
            mc.options.setCameraType(cameraAntes);
            cameraAntes = null;
        }
    }

    @SubscribeEvent
    public static void aoTick(ClientTickEvent.Post evento) {
        if (VIVOS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            VIVOS.clear();
            devolverCamera(mc);
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        VIVOS.replaceAll((id, t) -> t + 1);
        if (VIVOS.getOrDefault(mc.player.getId(), 0) >= Casulo.FIM) {
            devolverCamera(mc);
        }
        VIVOS.values().removeIf(t -> t >= Casulo.FIM);
    }

    /** Fechado, o corpo nao aparece (nem o item na mao, que atravessaria a casca). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void desenhar(RenderPlayerEvent.Pre evento) {
        Player p = evento.getEntity();
        Integer tick = VIVOS.get(p.getId());
        if (tick == null || p.isInvisible()) {
            return;
        }
        float t = tick + evento.getPartialTick();
        PoseStack pilha = evento.getPoseStack();
        pilha.pushPose();
        pilha.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(evento.getPartialTick(), p.yBodyRotO, p.yBodyRot)));
        crisalida(pilha, evento.getMultiBufferSource(), evento.getPackedLight(), t);
        pilha.popPose();
        if (t >= Casulo.FECHA - 9 && t < Casulo.RACHA) {
            evento.setCanceled(true);
        }
    }

    private static float largura(float y) {
        for (int i = 1; i < CONTORNO.length; i++) {
            if (y <= CONTORNO[i][0]) {
                float f = (y - CONTORNO[i - 1][0]) / (CONTORNO[i][0] - CONTORNO[i - 1][0]);
                return Mth.lerp(f * f * (3.0F - 2.0F * f), CONTORNO[i - 1][1], CONTORNO[i][1]);
            }
        }
        return 0.04F;
    }

    /** Ponto da casca. {@code ang} 0 = frente (+z); y em blocos. */
    private static Vector3f ponto(float y, float ang, float grossura) {
        float gomo = Math.abs(Mth.sin(y * 16.0F / GOMO * Mth.PI));
        float r = (largura(y) + 0.05F * gomo) * grossura;
        // o corpo e mais largo que fundo, menos na cabeca
        float fundo = Mth.lerp(Mth.clamp((y - 1.4F) / 0.2F, 0.0F, 1.0F), 0.74F, 1.0F);
        return new Vector3f(Mth.sin(ang) * r, y, Mth.cos(ang) * r * fundo);
    }

    private static float acaso(int a, int b) {
        int h = a * 73428767 ^ b * 912931;
        h = (h ^ h >>> 13) * 1274126177;
        return (h >>> 8 & 1023) / 1023.0F;
    }

    private static void crisalida(PoseStack pilha, MultiBufferSource buffers, int luz, float t) {
        float cresce = Mth.clamp(t / Casulo.FECHA, 0.0F, 1.0F) * (ALTO + 0.45F);
        float abre = Mth.clamp((t - Casulo.RACHA) / (Casulo.FIM - Casulo.RACHA), 0.0F, 1.0F);
        float bate = t > Casulo.FECHA && abre <= 0.0F ? Math.max(0.0F, Mth.sin(t * (t < 75.0F ? 0.45F : 0.8F))) : 0.0F;
        float grossura = 1.0F + 0.035F * bate;
        VertexConsumer casca = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS));
        VertexConsumer fio = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(NucleoRenderer.TENTACULO));
        VertexConsumer brilho = Tubo.pincel(buffers, RenderType.eyes(BRANCO));
        var sprite = Minecraft.getInstance().getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(SCULK);
        for (int lado = -1; lado <= 1; lado += 2) {
            pilha.pushPose();
            if (abre > 0.0F) {
                // a metade tomba para o lado, com a base presa ao chao, e afunda
                float cai = abre * abre;
                pilha.translate(lado * 0.18F, -1.3F * Math.max(0.0F, abre - 0.55F) / 0.45F * 0.5F, 0.0F);
                pilha.mulPose(Axis.ZP.rotationDegrees(-lado * 82.0F * cai));
                pilha.translate(-lado * 0.18F, 0.0F, 0.0F);
                float some = 1.0F - 0.75F * Math.max(0.0F, abre - 0.6F) / 0.4F;
                pilha.scale(some, some, some);
            }
            metade(pilha.last(), casca, luz, lado, cresce, grossura, sprite);
            fios(pilha.last(), fio, luz, lado, cresce, grossura);
            pilha.popPose();
        }
        // a rachadura acesa na frente, antes de abrir
        float racha = Mth.clamp((t - (Casulo.TROCA - 25)) / 35.0F, 0.0F, 1.0F);
        if (racha > 0.0F && abre <= 0.25F) {
            int v = (int) (255 * racha * (0.6F + 0.4F * bate) * (1.0F - abre * 4.0F));
            int cor = 0xFF000000 | v * 90 / 255 << 16 | v * 245 / 255 << 8 | v * 235 / 255;
            List<Vector3f> linha = new ArrayList<>();
            int n = Math.max(2, (int) (15 * racha));
            float[] raios = new float[n];
            for (int i = 0; i < n; i++) {
                float y = 1.95F - 1.65F * i / 14.0F;
                linha.add(ponto(y, (acaso(i, 7) - 0.5F) * 0.42F, grossura * 1.01F));
                raios[i] = 0.012F + 0.03F * racha * acaso(i, 3);
            }
            Tubo.desenhar(pilha.last(), brilho, linha, raios, LightTexture.FULL_BRIGHT, cor, 6.0F);
        }
    }

    private static void metade(PoseStack.Pose pose, VertexConsumer vc, int luz, int lado, float cresce, float grossura,
                               net.minecraft.client.renderer.texture.TextureAtlasSprite sprite) {
        int meio = LADOS / 2;
        for (int a = 0; a < ANEIS; a++) {
            float y1 = a / 16.0F, y2 = (a + 1) / 16.0F;
            float v1 = sprite.getV((16 - a % 16) / 16.0F), v2 = sprite.getV((15 - a % 16) / 16.0F);
            for (int k = 0; k < meio; k++) {
                // a borda de cima e desfiada enquanto cresce
                if (y1 > cresce - 0.4F * acaso(k * (lado + 3), 11)) {
                    continue;
                }
                float g1 = lado * Mth.PI * k / meio, g2 = lado * Mth.PI * (k + 1) / meio;
                float u1 = sprite.getU(k % 8 / 8.0F), u2 = sprite.getU((k % 8 + 1) / 8.0F);
                Vector3f p1 = ponto(y1, g1, grossura), p2 = ponto(y1, g2, grossura);
                Vector3f p3 = ponto(y2, g2, grossura), p4 = ponto(y2, g1, grossura);
                Vector3f n = new Vector3f(p2).sub(p1).cross(new Vector3f(p4).sub(p1)).mul(lado);
                if (n.lengthSquared() < 1.0e-10F) {
                    continue;
                }
                n.normalize();
                vertice(pose, vc, p1, n, u1, v1, luz);
                vertice(pose, vc, p2, n, u2, v1, luz);
                vertice(pose, vc, p3, n, u2, v2, luz);
                vertice(pose, vc, p4, n, u1, v2, luz);
            }
        }
    }

    private static void vertice(PoseStack.Pose pose, VertexConsumer vc, Vector3f p, Vector3f n, float u, float v, int luz) {
        vc.addVertex(pose, p.x, p.y, p.z).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(luz).setNormal(pose, n.x, n.y, n.z);
    }

    /** Fios em diagonal tecendo a casca, e raizes que a prendem ao chao. */
    private static void fios(PoseStack.Pose pose, VertexConsumer vc, int luz, int lado, float cresce, float grossura) {
        for (int f = 0; f < 5; f++) {
            float base = 0.1F + f * 0.36F;
            List<Vector3f> pts = new ArrayList<>();
            for (int i = 0; i <= 10; i++) {
                float y = base + 0.034F * i + 0.03F * acaso(f, i + lado);
                if (y > Math.min(cresce + 0.12F, 2.05F)) {
                    break;
                }
                pts.add(ponto(y, lado * (0.12F + 0.29F * i), grossura * 1.03F));
            }
            if (pts.size() > 1) {
                Tubo.desenhar(pose, vc, pts, grossuras(pts.size(), 0.026F), luz, 0xFFFFFFFF, 6.0F);
            }
        }
        float solta = Mth.clamp(cresce * 2.0F, 0.0F, 1.0F);
        for (int f = 0; f < 3; f++) {
            float ang = lado * (0.5F + f * 1.0F);
            float longe = 0.42F + 0.25F * acaso(f, lado + 5);
            List<Vector3f> pts = new ArrayList<>();
            for (int i = 0; i <= 6; i++) {
                float s = i / 6.0F * solta;
                float r = 0.16F + longe * s;
                pts.add(new Vector3f(Mth.sin(ang + 0.3F * s) * r, 0.3F * (1.0F - s) * (1.0F - s) + 0.02F, Mth.cos(ang + 0.3F * s) * r));
            }
            Tubo.desenhar(pose, vc, pts, grossuras(pts.size(), 0.045F), luz, 0xFFFFFFFF, 6.0F);
        }
    }

    private static float[] grossuras(int n, float maior) {
        float[] r = new float[n];
        for (int i = 0; i < n; i++) {
            r[i] = maior * (1.0F - 0.6F * i / n);
        }
        return r;
    }
}
