package br.csmp.core.bau;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** O bau de sculk: sobe do chao girando, abre num estouro, brilha no escuro e balanca as antenas. */
public class BauSculkRenderer implements BlockEntityRenderer<BauSculkBE> {
    public static final ModelLayerLocation CAMADA =
            new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "bau_sculk"), "main");
    private static final ResourceLocation TEXTURA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/bau_sculk.png");
    private static final ResourceLocation BRILHO =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/bau_sculk_brilho.png");

    private static final ResourceLocation TEXTURA_PUREZA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/bau_pureza.png");
    private static final ResourceLocation BRILHO_PUREZA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/bau_pureza_brilho.png");
    private static final ResourceLocation HALO =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/misc/anel_pureza.png");
    /** O da Pureza cai do ceu nestes ticks antes de pousar, desta altura. */
    private static final float QUEDA = 14.0F;
    private static final float ALTURA = 34.0F;

    private final ModelPart base;
    private final ModelPart tampa;
    private final ModelPart antenaE;
    private final ModelPart antenaD;

    public BauSculkRenderer(BlockEntityRendererProvider.Context contexto) {
        ModelPart raiz = contexto.bakeLayer(CAMADA);
        base = raiz.getChild("base");
        tampa = raiz.getChild("tampa");
        antenaE = tampa.getChild("antena_e");
        antenaD = tampa.getChild("antena_d");
    }

    public static LayerDefinition criarCamada() {
        MeshDefinition malha = new MeshDefinition();
        PartDefinition raiz = malha.getRoot();
        // um fio para dentro: a tampa cobre 1 pixel da base, e as duas faces no mesmo lugar tremiam
        raiz.addOrReplaceChild("base", CubeListBuilder.create().texOffs(0, 19)
                .addBox(1, 0, 1, 14, 10, 14, new CubeDeformation(-0.05F)), PartPose.ZERO);
        PartDefinition tampa = raiz.addOrReplaceChild("tampa", CubeListBuilder.create()
                .texOffs(0, 0).addBox(1, 0, 0, 14, 5, 14)
                .texOffs(0, 0).addBox(7, -2, 14, 2, 4, 1), PartPose.offset(0, 9, 1));
        tampa.addOrReplaceChild("antena_e", CubeListBuilder.create().texOffs(0, 45).addBox(-3, 0, 0, 6, 7, 0),
                PartPose.offset(3.5F, 5, 7));
        tampa.addOrReplaceChild("antena_d", CubeListBuilder.create().texOffs(16, 45).addBox(-3, 0, 0, 6, 7, 0),
                PartPose.offset(12.5F, 5, 7));
        return LayerDefinition.create(malha, 64, 64);
    }

    @Override
    public void render(BauSculkBE bau, float parcial, PoseStack pose, MultiBufferSource buffers, int luz,
            int sobreposto) {
        float idade = bau.idade(parcial);
        if (BauSculkBlock.pureza(bau.getBlockState())) {
            renderPureza(bau, idade, parcial, pose, buffers, luz, sobreposto);
            return;
        }
        antenaE.visible = true;
        antenaD.visible = true;
        if (idade < 0.0F) return;   // o ritual ainda esta juntando as almas

        float tempo = (bau.getLevel() == null ? 0 : bau.getLevel().getGameTime() % 24000) + parcial
                + (bau.getBlockPos().asLong() & 31);
        float subida = Mth.clamp(idade / 26.0F, 0.0F, 1.0F);
        float falta = 1.0F - subida;
        // passa um pouco do ponto e volta
        float s = subida - 1.0F;
        float mola = 1.0F + 2.7F * s * s * s + 1.7F * s * s;

        pose.pushPose();
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.translate(0.0F, -(1.0F - mola) * 0.9F, 0.0F);
        float escala = 0.25F + 0.75F * Math.min(1.08F, mola);
        pose.scale(escala, escala, escala);
        float frente = bau.getBlockState().getValue(BauSculkBlock.FACING).toYRot();
        pose.mulPose(Axis.YP.rotationDegrees(-frente + falta * falta * 540.0F));
        pose.translate(-0.5F, 0.0F, -0.5F);

        float aberta = bau.getOpenNess(parcial);
        aberta = 1.0F - (1.0F - aberta) * (1.0F - aberta) * (1.0F - aberta);
        // ao terminar de subir, a tampa salta uma vez
        if (idade > 22.0F && idade < 46.0F) {
            aberta = Math.max(aberta, Mth.sin((idade - 22.0F) / 24.0F * Mth.PI) * 0.8F);
        }
        tampa.xRot = -aberta * Mth.HALF_PI;
        float balanco = Mth.sin(tempo * 0.09F) * 0.14F + aberta * 0.3F;
        antenaE.zRot = 0.18F + balanco;
        antenaD.zRot = -0.18F - balanco;
        antenaE.yRot = Mth.sin(tempo * 0.05F) * 0.25F;
        antenaD.yRot = -antenaE.yRot;

        desenhar(pose, buffers.getBuffer(RenderType.entityCutout(TEXTURA)), luz, sobreposto, -1);
        // as veias brilham no escuro, num pulso lento
        float pulso = 0.55F + 0.45F * Mth.sin(tempo * 0.08F);
        int forca = (int) (255 * Math.max(pulso, falta));
        desenhar(pose, buffers.getBuffer(RenderType.eyes(BRILHO)), 15728880, sobreposto,
                0xFF000000 | forca << 16 | forca << 8 | forca);
        pose.popPose();
    }

    /** O da Pureza: despenca pelo feixe, amassa no impacto, quica uma vez e abre a tampa num salto. Leva um halo. */
    private void renderPureza(BauSculkBE bau, float idade, float parcial, PoseStack pose, MultiBufferSource buffers,
            int luz, int sobreposto) {
        if (idade < -QUEDA) return;   // o feixe ainda esta descendo
        float tempo = (bau.getLevel() == null ? 0 : bau.getLevel().getGameTime() % 24000) + parcial
                + (bau.getBlockPos().asLong() & 31);
        float y = 0.0F;
        float amassa = 0.0F;
        if (idade < 0.0F) {
            float caiu = 1.0F + idade / QUEDA;
            y = ALTURA * (1.0F - caiu * caiu);
            amassa = -0.25F * caiu;   // esticado pela velocidade
            luz = 15728880;
        } else if (idade < 24.0F) {
            amassa = 0.45F * (float) Math.exp(-idade * 0.28F) * Mth.cos(idade * 0.75F);
            y = idade > 3.0F && idade < 11.0F ? 0.28F * Mth.sin((idade - 3.0F) / 8.0F * Mth.PI) : 0.0F;
        }
        pose.pushPose();
        pose.translate(0.5F, y, 0.5F);
        pose.scale(1.0F + amassa * 0.5F, 1.0F - amassa, 1.0F + amassa * 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(-bau.getBlockState().getValue(BauSculkBlock.FACING).toYRot()
                + (idade < 0.0F ? idade * 26.0F : 0.0F)));
        pose.translate(-0.5F, 0.0F, -0.5F);
        float aberta = bau.getOpenNess(parcial);
        aberta = 1.0F - (1.0F - aberta) * (1.0F - aberta) * (1.0F - aberta);
        if (idade > 14.0F && idade < 38.0F) {
            aberta = Math.max(aberta, Mth.sin((idade - 14.0F) / 24.0F * Mth.PI) * 0.8F);
        }
        tampa.xRot = -aberta * Mth.HALF_PI;
        antenaE.visible = false;
        antenaD.visible = false;
        desenhar(pose, buffers.getBuffer(RenderType.entityCutout(TEXTURA_PUREZA)), luz, sobreposto, -1);
        float pulso = 0.6F + 0.4F * Mth.sin(tempo * 0.07F);
        int forca = (int) (255 * (idade < 20.0F ? 1.0F : pulso));
        desenhar(pose, buffers.getBuffer(RenderType.eyes(BRILHO_PUREZA)), 15728880, sobreposto,
                0xFF000000 | forca << 16 | forca << 8 | forca);
        pose.popPose();

        float surge = Mth.clamp((idade - 20.0F) / 20.0F, 0.0F, 1.0F);
        if (surge > 0.0F) {
            pose.pushPose();
            pose.translate(0.5F, 1.28F + 0.05F * Mth.sin(tempo * 0.06F) + aberta * 0.35F, 0.5F);
            pose.mulPose(Axis.YP.rotation(tempo * 0.03F));
            halo(pose.last(), buffers.getBuffer(RenderType.eyes(HALO)), 0.42F * surge, sobreposto);
            pose.popPose();
        }
    }

    private static void halo(PoseStack.Pose pose, VertexConsumer vc, float r, int sobreposto) {
        float[][] c = {{-r, -r, 0, 0}, {-r, r, 0, 1}, {r, r, 1, 1}, {r, -r, 1, 0}};
        for (int volta = 0; volta < 2; volta++) {   // as duas faces
            for (int i = 0; i < 4; i++) {
                float[] v = c[volta == 0 ? i : 3 - i];
                vc.addVertex(pose, v[0], 0.0F, v[1]).setColor(255, 255, 255, 255).setUv(v[2], v[3])
                        .setOverlay(sobreposto).setLight(15728880).setNormal(pose, 0.0F, 1.0F, 0.0F);
            }
        }
    }

    /** Enquanto cai, o bau esta bem acima do proprio bloco: sem isto ele so apareceria com o chao na tela. */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox(BauSculkBE bau) {
        var caixa = new net.minecraft.world.phys.AABB(bau.getBlockPos()).inflate(0.5D);
        return BauSculkBlock.pureza(bau.getBlockState()) && bau.idade(0.0F) < 2.0F ? caixa.expandTowards(0, ALTURA, 0) : caixa;
    }

    private void desenhar(PoseStack pose, VertexConsumer consumidor, int luz, int sobreposto, int cor) {
        base.render(pose, consumidor, luz, sobreposto, cor);
        tampa.render(pose, consumidor, luz, sobreposto, cor);
    }
}
