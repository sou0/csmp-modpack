package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * O Nucleo: um cerne de luz ciano que bate como um coracao, preso numa casca rachada de sculk que gira devagar;
 * em volta, lascas de osso e pedacos de ardosia orbitando, tentaculos pendurados e um halo.
 */
public class NucleoRenderer extends EntityRenderer<NucleoEntity> {
    static final ResourceLocation CERNE = tex("nucleo_cerne");
    static final ResourceLocation CASCA = tex("nucleo_casca");
    static final ResourceLocation CASCA_BRILHO = tex("nucleo_casca_brilho");
    static final ResourceLocation HALO = tex("halo");
    static final ResourceLocation TENTACULO = tex("tentaculo");
    static final ResourceLocation TENTACULO_BRILHO = tex("tentaculo_brilho");
    static final ResourceLocation OSSO = ResourceLocation.withDefaultNamespace("textures/block/bone_block_side.png");
    static final ResourceLocation ARDOSIA = ResourceLocation.withDefaultNamespace("textures/block/deepslate_tiles.png");

    static ResourceLocation tex(String nome) {
        return ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/arauto/" + nome + ".png");
    }

    public NucleoRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(NucleoEntity e) {
        return CASCA;
    }

    /** O pulso de coracao (duas batidas), de 0 a 1. */
    static float batida(float t, float periodo) {
        float x = t % periodo;
        double a = Math.exp(-Math.pow(x / 2.2D, 2));
        double b = 0.65D * Math.exp(-Math.pow((x - 6.0D) / 2.2D, 2));
        return (float) Math.min(1.0D, a + b);
    }

    static final ResourceLocation SCULK = ResourceLocation.withDefaultNamespace("textures/block/sculk.png");

    /** O casulo do cerco: placas de sculk se fecham em volta do Nucleo (esfera de Fibonacci) e giram devagar. */
    private static void casulo(NucleoEntity e, float t, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz) {
        float tempo = e.tempoNoEscudo + parcial;
        float fechado = e.escudo() ? Mth.clamp(tempo / 20.0F, 0.0F, 1.0F) : 1.0F - Mth.clamp(tempo / 10.0F, 0.0F, 1.0F);
        if (fechado <= 0.0F) {
            return;
        }
        fechado = fechado * fechado * (3.0F - 2.0F * fechado);
        var placa = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(SCULK));
        var brilho = Tubo.pincel(buffers, RenderType.eyes(TENTACULO_BRILHO));
        int n = 46;
        float ouro = (float) (Math.PI * (3.0D - Math.sqrt(5.0D)));
        float raio = 1.15F + (1.0F - fechado) * 1.6F;
        int b = (int) (90 + 120 * batida(t, 20.0F));
        for (int i = 0; i < n; i++) {
            float y = 1.0F - (i + 0.5F) * 2.0F / n;
            float r = Mth.sqrt(1.0F - y * y);
            float a = ouro * i + t * 0.012F;
            pilha.pushPose();
            pilha.translate(Math.cos(a) * r * raio, y * raio, Math.sin(a) * r * raio);
            pilha.mulPose(com.mojang.math.Axis.YP.rotation(-a));
            pilha.mulPose(com.mojang.math.Axis.ZP.rotation((float) Math.asin(y)));
            float m = 0.24F * fechado;
            Tubo.cubo(pilha.last(), placa, 0.05F, m, m, luz, 0xFFFFFFFF);
            if (i % 3 == 0) {
                Tubo.cubo(pilha.last(), brilho, 0.055F, m * 0.6F, m * 0.6F, LightTexture.FULL_BRIGHT,
                        0xFF000000 | b << 16 | b << 8 | b);
            }
            pilha.popPose();
        }
    }

    @Override
    public void render(NucleoEntity e, float yaw, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz) {
        float t = e.tickCount + parcial;
        int estado = e.estado();
        float escala = 1.0F;
        if (estado == 2) {
            escala = Math.max(0.0F, 1.0F - (e.tempoNoEstado + parcial) / 60.0F);
        }
        float periodo = estado == 1 ? 16.0F : 36.0F;
        float pulso = batida(t, periodo);
        int cheio = LightTexture.FULL_BRIGHT;

        pilha.pushPose();
        pilha.translate(0.0D, e.getBbHeight() / 2.0D + Math.sin(t * 0.05D) * 0.06D, 0.0D);
        pilha.scale(escala * 1.6F, escala * 1.6F, escala * 1.6F);

        // halo atras de tudo, virado para a camera
        pilha.pushPose();
        pilha.mulPose(this.entityRenderDispatcher.cameraOrientation());
        float halo = 1.5F + pulso * 0.35F + (estado == 1 ? 0.4F : 0.0F);
        int alfa = (int) (120 + pulso * 100);
        Tubo.quadro(pilha.last(), Tubo.pincel(buffers, RenderType.eyes(HALO)), halo, cheio, (alfa << 24) | 0xFFFFFF);
        pilha.popPose();

        // cerne
        pilha.pushPose();
        pilha.mulPose(Axis.YP.rotationDegrees(t * 4.0F));
        pilha.mulPose(Axis.XP.rotationDegrees(t * 2.6F));
        float c = 0.16F + pulso * 0.06F;
        Tubo.cubo(pilha.last(), Tubo.pincel(buffers, RenderType.eyes(CERNE)), c, c, c, cheio, 0xFFFFFFFF);
        pilha.popPose();

        // casca rachada (gira para o outro lado)
        pilha.pushPose();
        pilha.mulPose(Axis.YP.rotationDegrees(-t * 0.9F));
        pilha.mulPose(Axis.ZP.rotationDegrees(20.0F + Mth.sin(t * 0.02F) * 12.0F));
        float m = 0.34F + pulso * 0.025F;
        Tubo.cubo(pilha.last(), Tubo.pincel(buffers, RenderType.entityCutoutNoCull(CASCA)), m, m, m, luz, 0xFFFFFFFF);
        int brilho = (int) (150 + pulso * 105);
        Tubo.cubo(pilha.last(), Tubo.pincel(buffers, RenderType.eyes(CASCA_BRILHO)), m + 0.003F, m + 0.003F, m + 0.003F, cheio,
                0xFF000000 | brilho << 16 | brilho << 8 | brilho);
        pilha.popPose();

        // lascas de osso
        VertexConsumer osso = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(OSSO));
        for (int i = 0; i < 7; i++) {
            pilha.pushPose();
            float a = t * (1.1F + i * 0.07F) + i * 51.4F;
            pilha.mulPose(Axis.YP.rotationDegrees(a));
            pilha.mulPose(Axis.XP.rotationDegrees(25.0F + i * 17.0F));
            pilha.translate(0.0D, 0.0D, 0.85D + (i % 2) * 0.12D);
            pilha.mulPose(Axis.ZP.rotationDegrees(t * 3.0F + i * 40.0F));
            Tubo.cubo(pilha.last(), osso, 0.035F, 0.16F, 0.035F, luz, 0xFFFFFFFF);
            pilha.popPose();
        }
        // pedacos de ardosia, mais longe e devagar
        VertexConsumer pedra = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(ARDOSIA));
        for (int i = 0; i < 5; i++) {
            pilha.pushPose();
            float a = -t * 0.45F + i * 72.0F;
            pilha.mulPose(Axis.YP.rotationDegrees(a));
            pilha.translate(1.45D, Math.sin(t * 0.04D + i) * 0.25D - 0.1D, 0.0D);
            pilha.mulPose(Axis.XP.rotationDegrees(t * 0.8F + i * 30.0F));
            pilha.mulPose(Axis.YP.rotationDegrees(t * 0.6F));
            float s = 0.09F + (i % 3) * 0.03F;
            Tubo.cubo(pilha.last(), pedra, s, s * 0.8F, s, luz, 0xFFFFFFFF);
            pilha.popPose();
        }
        // tentaculos pendurados
        VertexConsumer tent = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(TENTACULO));
        VertexConsumer tentBrilho = Tubo.pincel(buffers, RenderType.eyes(TENTACULO_BRILHO));
        for (int i = 0; i < 4; i++) {
            List<Vector3f> pts = new ArrayList<>();
            float[] raios = new float[9];
            double base = i * Math.PI / 2 + 0.4D;
            for (int k = 0; k < 9; k++) {
                float f = k / 8.0F;
                double balanco = Math.sin(t * 0.07D + i * 1.7D + f * 3.0D) * 0.18D * f;
                double r = 0.22D + f * 0.15D;
                pts.add(new Vector3f((float) (Math.cos(base + balanco) * r + balanco * 0.5D), -0.25F - f * (0.9F + i * 0.12F),
                        (float) (Math.sin(base + balanco) * r)));
                raios[k] = Mth.lerp(f, 0.055F, 0.008F);
            }
            Tubo.desenhar(pilha.last(), tent, pts, raios, luz, 0xFFFFFFFF, 2.0F);
            Tubo.desenhar(pilha.last(), tentBrilho, pts, raios, cheio, 0xFF000000 | brilho << 16 | brilho << 8 | brilho, 2.0F);
        }
        casulo(e, t, parcial, pilha, buffers, luz);
        pilha.popPose();
        super.render(e, yaw, parcial, pilha, buffers, luz);
    }
}
