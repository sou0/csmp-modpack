package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * A plateia da arena. Modelo provisorio: o lider vai fazer o dele. Para trocar basta mudar {@link #criarCamada()} e as
 * texturas plateia.png e plateia_brilho.png; a torcida (pulo, bracos e a ola) continua igual.
 */
public class PlateiaRenderer extends EntityRenderer<PlateiaEntity> {
    public static final ModelLayerLocation CAMADA =
            new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "plateia_sculk"), "main");
    private static final ResourceLocation TEXTURA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/arauto/plateia.png");
    private static final ResourceLocation BRILHO =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/arauto/plateia_brilho.png");

    private final ModelPart raiz;
    private final ModelPart cabeca;
    private final ModelPart bracoE;
    private final ModelPart bracoD;

    public PlateiaRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.5F;
        this.raiz = ctx.bakeLayer(CAMADA);
        this.cabeca = raiz.getChild("cabeca");
        this.bracoE = raiz.getChild("braco_e");
        this.bracoD = raiz.getChild("braco_d");
    }

    public static LayerDefinition criarCamada() {
        MeshDefinition malha = new MeshDefinition();
        PartDefinition raiz = malha.getRoot();
        raiz.addOrReplaceChild("corpo", CubeListBuilder.create().texOffs(0, 12).addBox(-4, 0, -2.5F, 8, 12, 5),
                PartPose.offset(0, 12, 0));
        PartDefinition cabeca = raiz.addOrReplaceChild("cabeca", CubeListBuilder.create().texOffs(0, 0)
                .addBox(-3, -6, -3, 6, 6, 6), PartPose.offset(0, 12, 0));
        cabeca.addOrReplaceChild("antena_e", CubeListBuilder.create().texOffs(28, 0).addBox(-2.5F, -6, 0, 5, 6, 0),
                PartPose.offsetAndRotation(2.5F, -5, 0, 0, 0, 0.5F));
        cabeca.addOrReplaceChild("antena_d", CubeListBuilder.create().texOffs(28, 0).mirror().addBox(-2.5F, -6, 0, 5, 6, 0),
                PartPose.offsetAndRotation(-2.5F, -5, 0, 0, 0, -0.5F));
        raiz.addOrReplaceChild("braco_e", CubeListBuilder.create().texOffs(28, 12).addBox(-1, -1, -1, 2, 9, 2),
                PartPose.offset(5, 14, 0));
        raiz.addOrReplaceChild("braco_d", CubeListBuilder.create().texOffs(28, 12).mirror().addBox(-1, -1, -1, 2, 9, 2),
                PartPose.offset(-5, 14, 0));
        return LayerDefinition.create(malha, 64, 32);
    }

    @Override
    public ResourceLocation getTextureLocation(PlateiaEntity e) {
        return TEXTURA;
    }

    @Override
    public void render(PlateiaEntity e, float yaw, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz) {
        float t = e.tickCount + parcial;
        float seu = (e.getId() * 2.399F) % Mth.TWO_PI;
        float animo = Mth.lerp(parcial, e.animoAntes, e.animo);
        // a ola: passa pela arquibancada conforme o rumo de cada um
        float ola = Math.max(0.0F, Mth.sin((e.level().getGameTime() % 24000 + parcial) * 0.05F - e.getYRot() * Mth.DEG_TO_RAD) - 0.8F) * 5.0F;
        // no coro todos sobem e descem juntos, e os punhos batem no ar em cada batida
        float coro = Mth.lerp(parcial, e.coroAntes, e.coro);
        float fase = (e.level().getGameTime() % PlateiaEntity.BATIDA + parcial) / PlateiaEntity.BATIDA;
        float batida = Mth.sin(fase * Mth.PI) * coro;
        float alto = Math.min(1.0F, Math.max(Math.max(animo, ola), coro * 0.45F + batida * 0.5F));
        float pulo = Math.abs(Mth.sin(t * 0.32F + seu)) * 0.75F * animo + ola * 0.35F + batida * 0.4F;

        cabeca.zRot = Mth.sin(t * 0.07F + seu) * 0.12F * (1.0F - animo) + Mth.sin(t * 0.6F + seu) * 0.2F * animo;
        cabeca.xRot = 0.15F - 0.3F * alto;
        float abre = 0.12F + 0.05F * Mth.sin(t * 0.09F + seu);
        float aceno = Mth.sin(t * 0.55F + seu) * 0.35F * animo;
        bracoE.zRot = -Mth.lerp(alto, abre, 2.75F) + aceno;
        bracoD.zRot = Mth.lerp(alto, abre, 2.75F) + aceno;

        // iluminada por dentro: no escuro da arquibancada o corpo sumia contra o sculk da parede
        luz = LightTexture.pack(Math.max(12, LightTexture.block(luz)), LightTexture.sky(luz));
        pilha.pushPose();
        pilha.translate(0.0F, pulo, 0.0F);
        pilha.mulPose(Axis.YP.rotationDegrees(180.0F - e.getYRot()));
        float tamanho = 1.3F + (e.getId() % 5) * 0.09F;
        pilha.scale(-tamanho, -tamanho, tamanho);
        pilha.translate(0.0F, -1.501F, 0.0F);
        raiz.render(pilha, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURA)), luz, OverlayTexture.NO_OVERLAY);
        int forca = (int) (170 + 85 * Math.max(alto > 1.0F ? 1.0F : alto, 0.5F + 0.5F * Mth.sin(t * 0.1F + seu)));
        VertexConsumer brilho = buffers.getBuffer(RenderType.eyes(BRILHO));
        raiz.render(pilha, brilho, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                0xFF000000 | forca << 16 | forca << 8 | forca);
        pilha.popPose();
        super.render(e, yaw, parcial, pilha, buffers, luz);
    }
}
