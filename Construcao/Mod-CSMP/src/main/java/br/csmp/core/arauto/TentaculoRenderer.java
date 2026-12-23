package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** O tentaculo do cerco, com o modelo e as animacoes do lider. */
public class TentaculoRenderer extends EntityRenderer<TentaculoEntity> {
    private static final ResourceLocation TEXTURA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/tentaculo_sculk.png");
    private final TentaculoModelo modelo;

    public TentaculoRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
        this.modelo = new TentaculoModelo(ctx.bakeLayer(TentaculoModelo.CAMADA));
    }

    @Override
    public ResourceLocation getTextureLocation(TentaculoEntity e) {
        return TEXTURA;
    }

    @Override
    public void render(TentaculoEntity e, float yaw, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz) {
        float idade = e.tickCount + parcial;
        if (idade < TentaculoEntity.AVISO) {
            return;
        }
        pilha.pushPose();
        pilha.mulPose(Axis.YP.rotationDegrees(180.0F - e.getYRot()));
        pilha.scale(-1.0F, -1.0F, 1.0F);
        pilha.translate(0.0F, -1.501F, 0.0F);
        modelo.setupAnim(e, 0, 0, idade, 0, 0);
        modelo.renderToBuffer(pilha, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURA)), luz, OverlayTexture.NO_OVERLAY, -1);
        pilha.popPose();
        super.render(e, yaw, parcial, pilha, buffers, luz);
    }
}
