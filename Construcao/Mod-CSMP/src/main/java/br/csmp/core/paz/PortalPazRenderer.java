package br.csmp.core.paz;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Desenha o portal da Paz: um plano so, com a luz dourada girando (16 quadros de 32 x 48), visto dos dois lados. */
public class PortalPazRenderer extends EntityRenderer<PortalPazEntity> {
    private static final ResourceLocation TEXTURA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/portal_paz.png");
    private static final int QUADROS = 16;

    public PortalPazRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(PortalPazEntity e) {
        return TEXTURA;
    }

    @Override
    public void render(PortalPazEntity e, float yaw, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz) {
        float t = e.tickCount + parcial;
        float abre = Mth.clamp(t / 14.0F, 0.0F, 1.0F);
        abre = 1.0F - (1.0F - abre) * (1.0F - abre);
        int q = (int) (t / 2.5F) % QUADROS;
        float v0 = q / (float) QUADROS, v1 = (q + 1) / (float) QUADROS;
        float w = PortalPazEntity.LARGURA * 0.5F * abre;
        float h = PortalPazEntity.ALTURA * 0.5F * abre * (1.0F + 0.012F * Mth.sin(t * 0.12F));
        pilha.pushPose();
        pilha.translate(0.0F, PortalPazEntity.ALTURA * 0.5F + 0.02F, 0.0F);
        pilha.mulPose(Axis.YP.rotationDegrees(-e.getYRot()));
        PoseStack.Pose p = pilha.last();
        // recorte, e nao translucido: assim as nuvens e a agua atras nao aparecem por cima da luz
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURA));
        vertice(vc, p, -w, h, 0.0F, v0);
        vertice(vc, p, -w, -h, 0.0F, v1);
        vertice(vc, p, w, -h, 1.0F, v1);
        vertice(vc, p, w, h, 1.0F, v0);
        pilha.popPose();
        super.render(e, yaw, parcial, pilha, buffers, luz);
    }

    private static void vertice(VertexConsumer vc, PoseStack.Pose p, float x, float y, float u, float v) {
        vc.addVertex(p, x, y, 0.0F).setColor(0xFFFFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(p, 0.0F, 1.0F, 0.0F);
    }
}
