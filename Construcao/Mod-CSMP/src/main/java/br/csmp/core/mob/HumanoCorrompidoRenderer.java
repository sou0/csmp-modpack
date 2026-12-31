package br.csmp.core.mob;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Corpo de jogador, com a pele de um dos seis rostos, o sculk aceso e um andar torto. */
public class HumanoCorrompidoRenderer extends HumanoidMobRenderer<HumanoCorrompido, HumanoCorrompidoRenderer.Modelo> {
    private static final ResourceLocation[] PELE = new ResourceLocation[HumanoCorrompido.ROSTOS], BRILHO = new ResourceLocation[HumanoCorrompido.ROSTOS];

    static {
        for (int i = 0; i < HumanoCorrompido.ROSTOS; i++) {
            PELE[i] = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/humano_corrompido/" + i + ".png");
            BRILHO[i] = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/humano_corrompido/" + i + "_brilho.png");
        }
    }

    public HumanoCorrompidoRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new Modelo(ctx), 0.5F);
        this.addLayer(new Luz(this));
    }

    @Override
    public ResourceLocation getTextureLocation(HumanoCorrompido e) {
        return PELE[e.rosto()];
    }

    static final class Modelo extends PlayerModel<HumanoCorrompido> {
        Modelo(EntityRendererProvider.Context ctx) {
            super(ctx.bakeLayer(ModelLayers.PLAYER), false);
        }

        @Override
        public void setupAnim(HumanoCorrompido e, float anda, float forca, float idade, float yaw, float pitch) {
            super.setupAnim(e, anda, forca, idade, yaw, pitch);
            // o lado que o sculk tomou (esquerdo nos rostos pares) pende e se arrasta
            int lado = e.rosto() % 2 == 0 ? 1 : -1;
            var tomado = lado > 0 ? this.leftArm : this.rightArm;
            var livre = lado > 0 ? this.rightArm : this.leftArm;
            var perna = lado > 0 ? this.leftLeg : this.rightLeg;
            float onda = Mth.sin(idade * 0.08F + e.getId()), tique = Math.max(0.0F, Mth.sin(idade * 0.13F + e.getId() * 1.7F) - 0.93F) * 6.0F;
            this.head.zRot = lado * (0.20F + 0.05F * onda) + tique * Mth.sin(idade * 3.0F) * 0.35F;
            this.head.xRot += 0.08F;
            perna.xRot *= 0.55F;
            float golpe = Mth.sin(this.attackTime * Mth.PI);
            if (e.isAggressive()) {
                tomado.xRot = -1.45F + 0.12F * onda + golpe * 0.9F - 0.5F * Mth.sin(this.attackTime * Mth.TWO_PI);
                tomado.yRot = lado * 0.12F;
                tomado.zRot = 0.0F;
                livre.xRot = -0.85F + 0.15F * Mth.sin(idade * 0.11F) - golpe * 0.8F;
                livre.yRot = -lado * -0.10F;
            } else {
                tomado.xRot = tomado.xRot * 0.3F - 0.12F;
                tomado.zRot = -lado * (0.12F + 0.03F * onda);
            }
            this.hat.copyFrom(this.head);
            this.leftSleeve.copyFrom(this.leftArm);
            this.rightSleeve.copyFrom(this.rightArm);
            this.leftPants.copyFrom(this.leftLeg);
            this.rightPants.copyFrom(this.rightLeg);
        }
    }

    private static final class Luz extends RenderLayer<HumanoCorrompido, Modelo> {
        Luz(RenderLayerParent<HumanoCorrompido, Modelo> pai) {
            super(pai);
        }

        @Override
        public void render(PoseStack pilha, MultiBufferSource buffers, int luz, HumanoCorrompido e, float anda, float forca, float parcial,
                           float idade, float yaw, float pitch) {
            if (e.isInvisible()) {
                return;
            }
            int v = (int) (200 + 55 * Mth.sin(idade * 0.12F + e.getId()));
            this.getParentModel().renderToBuffer(pilha, buffers.getBuffer(RenderType.eyes(BRILHO[e.rosto()])), LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, 0xFF000000 | v << 16 | v << 8 | v);
        }
    }
}
