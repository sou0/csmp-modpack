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

        PartDefinition base = partdefinition.addOrReplaceChild("base", CubeListBuilder.create().texOffs(0, 0).addBox(-7.0F, -29.0F, -7.0F, 14.0F, 29.0F, 14.0F, z)
                .texOffs(198, 43).addBox(-4.0F, -21.0F, 1.0F, 8.0F, 13.0F, 8.0F, z)
                .texOffs(200, 0).addBox(-5.0F, -29.0F, -10.0F, 10.0F, 29.0F, 7.0F, z), PartPose.offset(0.0F, 24.0F, 0.0F));
        base.addOrReplaceChild("cube_r1", CubeListBuilder.create().texOffs(152, 0).addBox(-6.0F, -31.0F, -6.0F, 12.0F, 31.0F, 12.0F, z), PartPose.offsetAndRotation(6.0F, 9.0F, 16.0F, 2.3617F, -0.425F, -3.0257F));
        base.addOrReplaceChild("cube_r2", CubeListBuilder.create().texOffs(104, 0).addBox(-6.0F, -31.0F, -6.0F, 12.0F, 31.0F, 12.0F, z), PartPose.offsetAndRotation(-21.0F, 9.0F, -4.0F, -0.2109F, 0.9852F, 0.6091F));
        base.addOrReplaceChild("cube_r3", CubeListBuilder.create().texOffs(56, 0).addBox(-6.0F, -31.0F, -6.0F, 12.0F, 31.0F, 12.0F, z), PartPose.offsetAndRotation(12.0F, 9.0F, -15.0F, -0.6109F, -0.6981F, 0.0F));
        PartDefinition bone2 = base.addOrReplaceChild("bone2", CubeListBuilder.create().texOffs(40, 43).addBox(-6.0F, -17.0F, -6.0F, 12.0F, 21.0F, 12.0F, z)
                .texOffs(0, 77).addBox(-3.0F, -12.0F, 2.0F, 6.0F, 8.0F, 6.0F, z)
                .texOffs(136, 43).addBox(-4.0F, -17.0F, -9.0F, 8.0F, 21.0F, 5.0F, z), PartPose.offset(0.0F, -29.0F, 0.0F));
        PartDefinition bone = bone2.addOrReplaceChild("bone", CubeListBuilder.create().texOffs(0, 43).addBox(-5.0F, -20.0F, -5.0F, 10.0F, 24.0F, 10.0F, z)
                .texOffs(40, 77).addBox(-3.0F, -14.0F, 3.0F, 6.0F, 8.0F, 4.0F, z)
                .texOffs(120, 43).addBox(-3.0F, -20.0F, -7.0F, 6.0F, 24.0F, 2.0F, z), PartPose.offset(0.0F, -17.0F, 0.0F));
        PartDefinition bone3 = bone.addOrReplaceChild("bone3", CubeListBuilder.create().texOffs(88, 43).addBox(-4.0F, -17.0F, -4.0F, 8.0F, 21.0F, 8.0F, z)
                .texOffs(124, 77).addBox(-3.0F, -12.0F, 4.0F, 6.0F, 7.0F, 2.0F, z)
                .texOffs(186, 43).addBox(-2.0F, -17.0F, -6.0F, 4.0F, 21.0F, 2.0F, z), PartPose.offset(0.0F, -20.0F, 0.0F));
        PartDefinition bone4 = bone3.addOrReplaceChild("bone4", CubeListBuilder.create().texOffs(162, 43).addBox(-3.0F, -15.0F, -3.0F, 6.0F, 17.0F, 6.0F, z)
                .texOffs(68, 77).addBox(-2.0F, -11.0F, 1.0F, 4.0F, 7.0F, 4.0F, z)
                .texOffs(230, 43).addBox(-1.0F, -15.0F, -5.0F, 2.0F, 17.0F, 2.0F, z), PartPose.offset(0.0F, -17.0F, 0.0F));
        PartDefinition bone5 = bone4.addOrReplaceChild("bone5", CubeListBuilder.create().texOffs(238, 43).addBox(-2.0F, -8.0F, -2.0F, 4.0F, 10.0F, 4.0F, z)
                .texOffs(140, 77).addBox(-1.0F, -6.0F, 2.0F, 2.0F, 6.0F, 2.0F, z)
                .texOffs(32, 77).addBox(-1.0F, -8.0F, -4.0F, 2.0F, 10.0F, 2.0F, z), PartPose.offset(0.0F, -14.0F, 0.0F));
        PartDefinition bone6 = bone5.addOrReplaceChild("bone6", CubeListBuilder.create().texOffs(92, 77).addBox(-2.0F, -5.0F, -2.0F, 4.0F, 5.0F, 4.0F, z), PartPose.offset(0.0F, -7.0F, 0.0F));
        bone6.addOrReplaceChild("cube_r4", CubeListBuilder.create().texOffs(116, 77).addBox(-2.0F, -7.0F, -1.0F, 2.0F, 7.0F, 2.0F, z), PartPose.offsetAndRotation(-2.0F, -3.0F, 0.0F, 0.0F, 0.0F, -0.4887F));
        bone6.addOrReplaceChild("cube_r5", CubeListBuilder.create().texOffs(108, 77).addBox(0.0F, -7.0F, -1.0F, 2.0F, 7.0F, 2.0F, z), PartPose.offsetAndRotation(2.0F, -3.0F, 0.0F, 0.0F, 0.0F, 0.4887F));
        bone6.addOrReplaceChild("cube_r6", CubeListBuilder.create().texOffs(60, 77).addBox(-1.0F, -9.0F, 0.0F, 2.0F, 9.0F, 2.0F, z), PartPose.offsetAndRotation(0.0F, -3.0F, 2.0F, -0.4887F, 0.0F, 0.0F));
        bone6.addOrReplaceChild("cube_r7", CubeListBuilder.create().texOffs(84, 77).addBox(-1.0F, -8.0F, -2.0F, 2.0F, 8.0F, 2.0F, z), PartPose.offsetAndRotation(0.0F, -3.0F, -2.0F, 0.4538F, 0.0F, 0.0F));
        bone6.addOrReplaceChild("cube_r8", CubeListBuilder.create().texOffs(148, 77).addBox(-0.5F, -13.0F, -0.5F, 1.0F, 5.0F, 1.0F, z)
                .texOffs(24, 77).addBox(-1.0F, -9.0F, -1.0F, 2.0F, 10.0F, 2.0F, z), PartPose.offsetAndRotation(0.0F, -5.0F, 0.0F, 0.2793F, 0.0F, 0.0F));
        return LayerDefinition.create(meshdefinition, 256, 256);
    }

    /** Escolhe a animacao pelo estado do tentaculo, emendando na pose anterior em alguns ticks. */
    @Override
    public void setupAnim(TentaculoEntity e, float limbSwing, float limbSwingAmount, float tempo, float netHeadYaw, float headPitch) {
        root().getAllParts().forEach(ModelPart::resetPose);
        if (e.segurando()) {
            float[][] a = Laco.angulos(e.estado() == TentaculoEntity.ESMAGA, tempo, e.baixo());
            for (int i = 0; i < Laco.OSSOS.length; i++) {
                ModelPart osso = getAnyDescendantWithName(Laco.OSSOS[i]).orElseThrow();
                osso.xRot = a[i][0];
                osso.zRot = a[i][1];
            }
            misturar(e, e.estado() == TentaculoEntity.ESMAGA ? 1.0F : net.minecraft.util.Mth.clamp(tempo / 5.0F, 0.0F, 1.0F));
            return;
        }
        AnimationDefinition anim = switch (e.estado()) {
            case TentaculoEntity.TREME, TentaculoEntity.EMERGE -> TentaculoAnimacoes.EMERGIR;
            case TentaculoEntity.ACORDA, TentaculoEntity.VIGIA -> TentaculoAnimacoes.ACORDANDO;
            case TentaculoEntity.ATACA -> TentaculoAnimacoes.ATACANDO;
            case TentaculoEntity.ACERTO -> TentaculoAnimacoes.ACERTO;
            case TentaculoEntity.ERRO -> TentaculoAnimacoes.ERRO;
            case TentaculoEntity.RECUA -> TentaculoAnimacoes.RECUAR;
            default -> TentaculoAnimacoes.PROCURANDO;
        };
        // focado sem alcancar: segura a pose de acordado (o fim da animacao)
        float t = e.estado() == TentaculoEntity.VIGIA ? 30.0F : tempo;
        KeyframeAnimations.animate(this, anim, (long) (t * 50.0F), 1.0F, cache);
        misturar(e, net.minecraft.util.Mth.clamp(tempo / 5.0F, 0.0F, 1.0F));
    }

    /** Emenda na pose em que ele estava antes de trocar de animacao. */
    private void misturar(TentaculoEntity e, float mistura) {
        java.util.List<ModelPart> partes = root().getAllParts().toList();
        float[] pose = new float[partes.size() * 6];
        for (int i = 0; i < partes.size(); i++) {
            ModelPart p = partes.get(i);
            float[] v = {p.xRot, p.yRot, p.zRot, p.x, p.y, p.z};
            for (int k = 0; k < 6; k++) {
                if (e.poseAntes != null && mistura < 1.0F) {
                    v[k] = net.minecraft.util.Mth.lerp(mistura, e.poseAntes[i * 6 + k], v[k]);
                }
                pose[i * 6 + k] = v[k];
            }
            p.xRot = v[0];
            p.yRot = v[1];
            p.zRot = v[2];
            p.x = v[3];
            p.y = v[4];
            p.z = v[5];
        }
        e.poseAgora = pose;
    }
}
