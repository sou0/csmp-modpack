package br.csmp.core.santuario;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * Modelo de jogador com textura de pedra; esconde as partes que ainda nao foram montadas. Usa uma camada de modelo
 * propria (csmp:estatua) com a mesma forma do jogador: assim resourcepacks de animacao do jogador (Fresh Animations
 * + EMF) nao reconhecem a estatua como jogador e ela fica parada, como pedra.
 */
public class EstatuaRenderer extends HumanoidMobRenderer<EstatuaEntity, HumanoidModel<EstatuaEntity>> {
    public static final net.minecraft.client.model.geom.ModelLayerLocation CAMADA =
            new net.minecraft.client.model.geom.ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "estatua"), "main");

    public static net.minecraft.client.model.geom.builders.LayerDefinition criarCamada() {
        return net.minecraft.client.model.geom.builders.LayerDefinition.create(
                net.minecraft.client.model.PlayerModel.createMesh(net.minecraft.client.model.geom.builders.CubeDeformation.NONE, false), 64, 64);
    }

    private static final ResourceLocation TEXTURA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/estatua.png");

    public EstatuaRenderer(EntityRendererProvider.Context contexto) {
        super(contexto, new Parada(contexto.bakeLayer(CAMADA)), 0.0F);
    }

    /**
     * Modelo que nunca se mexe: o HumanoidModel normal balanca os bracos sozinho (o "respirar" do jogador parado),
     * vira a cabeca e anda. Aqui toda parte fica na pose de fabrica, como uma estatua de pedra.
     */
    private static final class Parada extends HumanoidModel<EstatuaEntity> {
        Parada(net.minecraft.client.model.geom.ModelPart raiz) {
            super(raiz);
        }

        @Override
        public void setupAnim(EstatuaEntity entidade, float passo, float passoForca, float idade, float cabecaY, float cabecaX) {
            for (net.minecraft.client.model.geom.ModelPart parte : new net.minecraft.client.model.geom.ModelPart[] {
                    this.head, this.hat, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg}) {
                parte.resetPose();
            }
            this.crouching = false;
            this.riding = false;
            this.young = false;
        }
    }

    @Override
    public void render(EstatuaEntity entidade, float guinada, float parcial, PoseStack pilha,
                       MultiBufferSource buffers, int luz) {
        int p = entidade.partes();
        HumanoidModel<EstatuaEntity> modelo = this.getModel();
        modelo.head.visible = (p & EstatuaEntity.CABECA) != 0;
        modelo.hat.visible = (p & EstatuaEntity.CABECA) != 0;
        modelo.body.visible = (p & EstatuaEntity.TORSO) != 0;
        modelo.rightArm.visible = (p & EstatuaEntity.BRACOS) != 0;
        modelo.leftArm.visible = (p & EstatuaEntity.BRACOS) != 0;
        modelo.rightLeg.visible = (p & EstatuaEntity.PERNAS) != 0;
        modelo.leftLeg.visible = (p & EstatuaEntity.PERNAS) != 0;
        if (p != 0) {
            // 100% parada: sem o vermelho de dano, sem tombar e sem tremer
            entidade.hurtTime = 0;
            entidade.deathTime = 0;
            super.render(entidade, guinada, parcial, pilha, buffers, luz);
        }
    }

    @Override
    protected boolean isShaking(EstatuaEntity entidade) {
        return false;
    }

    @Override
    protected float getWhiteOverlayProgress(EstatuaEntity entidade, float parcial) {
        return 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(EstatuaEntity entidade) {
        return TEXTURA;
    }
}
