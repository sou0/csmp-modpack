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
    /** Quando percebe alguem: as veias acesas, e so elas brilhando no escuro. */
    private static final ResourceLocation ACESO =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/tentaculo_sculk_aceso.png");
    private static final ResourceLocation BRILHO =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/tentaculo_sculk_brilho.png");
    private final TentaculoModelo modelo;

    public TentaculoRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
        this.modelo = new TentaculoModelo(ctx.bakeLayer(TentaculoModelo.CAMADA));
    }

    @Override
    public ResourceLocation getTextureLocation(TentaculoEntity e) {
        return e.aceso() ? ACESO : TEXTURA;
    }

    @Override
    public void render(TentaculoEntity e, float yaw, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz) {
        if (e.estado() == TentaculoEntity.TREME) {
            return;
        }
        pilha.pushPose();
        pilha.mulPose(Axis.YP.rotationDegrees(180.0F - net.minecraft.util.Mth.rotLerp(parcial, e.yRotO, e.getYRot())));
        pilha.scale(-1.0F, -1.0F, 1.0F);
        pilha.translate(0.0F, -1.501F, 0.0F);
        modelo.setupAnim(e, 0, 0, e.tempo + parcial, 0, 0);
        modelo.renderToBuffer(pilha, buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(e))), luz, e.dor > 0 ? OverlayTexture.pack(0.0F, true) : OverlayTexture.NO_OVERLAY, -1);
        if (e.aceso()) {
            modelo.renderToBuffer(pilha, buffers.getBuffer(RenderType.eyes(BRILHO)), net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, -1);
        }
        pilha.popPose();
        super.render(e, yaw, parcial, pilha, buffers, luz);
    }
}
