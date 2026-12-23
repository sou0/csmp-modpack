package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/** O tentaculo do lider (Blockbench, "tentaculo - Converted"), com as animacoes dele em {@link TentaculoAnimacoes}. */
public class TentaculoModelo extends HierarchicalModel<TentaculoEntity> {
    public static final ModelLayerLocation CAMADA =
            new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "tentaculo_sculk"), "main");

    private final ModelPart raiz;
    private final Vector3f cache = new Vector3f();

    public TentaculoModelo(ModelPart raiz) {
        this.raiz = raiz;
    }

    @Override
    public ModelPart root() {
        return raiz;
    }

    public static LayerDefinition criarCamada() {
        MeshDefinition meshdefinition = new MeshDefinition();
        PartDefinition partdefinition = meshdefinition.getRoot();
        CubeDeformation z = CubeDeformation.NONE;

        PartDefinition base = partdefinition.addOrReplaceChild("base", CubeListBuilder.create().texOffs(14, 38).addBox(-7.0F, -29.0F, -7.0F, 14.0F, 29.0F, 14.0F, z)
                .texOffs(106, 38).addBox(-4.0F, -21.0F, 1.0F, 8.0F, 13.0F, 8.0F, z)
                .texOffs(17, 30).mirror().addBox(-5.0F, -29.0F, -10.0F, 10.0F, 29.0F, 7.0F, z).mirror(false), PartPose.offset(0.0F, 24.0F, 0.0F));
        base.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(60, 48).mirror().addBox(-6.0F, -31.0F, -6.0F, 12.0F, 31.0F, 12.0F, z).mirror(false), PartPose.offsetAndRotation(6.0F, 9.0F, 16.0F, 2.3617F, -0.425F, -3.0257F));
        base.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(0, 24).addBox(-6.0F, -31.0F, -6.0F, 12.0F, 31.0F, 12.0F, z), PartPose.offsetAndRotation(-21.0F, 9.0F, -4.0F, -0.2109F, 0.9852F, 0.6091F));
        base.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(26, 105).addBox(-6.0F, -31.0F, -6.0F, 12.0F, 31.0F, 12.0F, z), PartPose.offsetAndRotation(12.0F, 9.0F, -15.0F, -0.6109F, -0.6981F, 0.0F));
        PartDefinition bone2 = base.addOrReplaceChild("bone2", CubeListBuilder.create().texOffs(74, 72).addBox(-6.0F, -17.0F, -6.0F, 12.0F, 21.0F, 12.0F, z)
                .texOffs(60, 124).addBox(-3.0F, -12.0F, 2.0F, 6.0F, 8.0F, 6.0F, z)
                .texOffs(23, 90).addBox(-4.0F, -17.0F, -9.0F, 8.0F, 21.0F, 5.0F, z), PartPose.offset(0.0F, -29.0F, 0.0F));
        PartDefinition bone = bone2.addOrReplaceChild("bone", CubeListBuilder.create().texOffs(86, 23).addBox(-5.0F, -20.0F, -5.0F, 10.0F, 24.0F, 10.0F, z)
                .texOffs(98, 42).addBox(-3.0F, -14.0F, 3.0F, 6.0F, 8.0F, 4.0F, z)
                .texOffs(72, 61).addBox(-3.0F, -20.0F, -7.0F, 6.0F, 24.0F, 2.0F, z), PartPose.offset(0.0F, -17.0F, 0.0F));
        PartDefinition bone3 = bone.addOrReplaceChild("bone3", CubeListBuilder.create().texOffs(8, 29).addBox(-4.0F, -17.0F, -4.0F, 8.0F, 21.0F, 8.0F, z)
                .texOffs(28, 46).addBox(-3.0F, -12.0F, 4.0F, 6.0F, 7.0F, 2.0F, z)
                .texOffs(6, 22).addBox(-2.0F, -17.0F, -6.0F, 4.0F, 21.0F, 2.0F, z), PartPose.offset(0.0F, -20.0F, 0.0F));
        PartDefinition bone4 = bone3.addOrReplaceChild("bone4", CubeListBuilder.create().texOffs(76, 66).addBox(-3.0F, -15.0F, -3.0F, 6.0F, 17.0F, 6.0F, z)
                .texOffs(36, 9).mirror().addBox(-2.0F, -11.0F, 1.0F, 4.0F, 7.0F, 4.0F, z).mirror(false)
                .texOffs(94, 60).addBox(-1.0F, -15.0F, -5.0F, 2.0F, 17.0F, 2.0F, z), PartPose.offset(0.0F, -17.0F, 0.0F));
        PartDefinition bone5 = bone4.addOrReplaceChild("bone5", CubeListBuilder.create().texOffs(114, 52).addBox(-2.0F, -8.0F, -2.0F, 4.0F, 10.0F, 4.0F, z)
                .texOffs(122, 91).addBox(-1.0F, -6.0F, 2.0F, 2.0F, 6.0F, 2.0F, z)
                .texOffs(116, 84).addBox(-1.0F, -8.0F, -4.0F, 2.0F, 10.0F, 2.0F, z), PartPose.offset(0.0F, -14.0F, 0.0F));
        PartDefinition bone6 = bone5.addOrReplaceChild("bone6", CubeListBuilder.create().texOffs(118, 124).addBox(-2.0F, -5.0F, -2.0F, 4.0F, 5.0F, 4.0F, z), PartPose.offset(0.0F, -7.0F, 0.0F));
        bone6.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(122, 12).addBox(-2.0F, -7.0F, -1.0F, 2.0F, 7.0F, 2.0F, z), PartPose.offsetAndRotation(-2.0F, -3.0F, 0.0F, 0.0F, 0.0F, -0.4887F));
        bone6.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(122, 8).addBox(0.0F, -7.0F, -1.0F, 2.0F, 7.0F, 2.0F, z), PartPose.offsetAndRotation(2.0F, -3.0F, 0.0F, 0.0F, 0.0F, 0.4887F));
        bone6.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(38, 4).addBox(-1.0F, -9.0F, 0.0F, 2.0F, 9.0F, 2.0F, z), PartPose.offsetAndRotation(0.0F, -3.0F, 2.0F, -0.4887F, 0.0F, 0.0F));
        bone6.addOrReplaceChild("cube_r7", CubeListBuilder.create().texOffs(120, 124).addBox(-1.0F, -8.0F, -2.0F, 2.0F, 8.0F, 2.0F, z), PartPose.offsetAndRotation(0.0F, -3.0F, -2.0F, 0.4538F, 0.0F, 0.0F));
        bone6.addOrReplaceChild("cube_r8", CubeListBuilder.create().texOffs(49, 21).addBox(-0.5F, -13.0F, -0.5F, 1.0F, 5.0F, 1.0F, z)
                .texOffs(10, 12).addBox(-1.0F, -9.0F, -1.0F, 2.0F, 10.0F, 2.0F, z), PartPose.offsetAndRotation(0.0F, -5.0F, 0.0F, 0.2793F, 0.0F, 0.0F));
        return LayerDefinition.create(meshdefinition, 256, 256);
    }

    /** Escolhe a animacao pela idade do tentaculo (o mesmo calendario do servidor, em {@link TentaculoEntity}). */
    @Override
    public void setupAnim(TentaculoEntity e, float limbSwing, float limbSwingAmount, float idade, float netHeadYaw, float headPitch) {
        root().getAllParts().forEach(ModelPart::resetPose);
        float f = idade - TentaculoEntity.AVISO;
        AnimationDefinition anim;
        float desde;
        if (f < TentaculoEntity.EMERGE) {
            anim = TentaculoAnimacoes.EMERGIR;
            desde = 0;
        } else if (f < TentaculoEntity.ACORDA) {
            anim = TentaculoAnimacoes.PROCURANDO;
            desde = TentaculoEntity.EMERGE;
        } else if (f < TentaculoEntity.ATACA) {
            anim = TentaculoAnimacoes.ACORDANDO;
            desde = TentaculoEntity.ACORDA;
        } else if (f < TentaculoEntity.DEPOIS) {
            anim = TentaculoAnimacoes.ATACANDO;
            desde = TentaculoEntity.ATACA;
        } else if (f < TentaculoEntity.RECUA) {
            anim = e.acertou() ? TentaculoAnimacoes.ACERTO : TentaculoAnimacoes.ERRO;
            desde = TentaculoEntity.DEPOIS;
        } else {
            anim = TentaculoAnimacoes.RECUAR;
            desde = TentaculoEntity.RECUA;
        }
        KeyframeAnimations.animate(this, anim, (long) ((f - desde) * 50.0F), 1.0F, cache);
    }
}
