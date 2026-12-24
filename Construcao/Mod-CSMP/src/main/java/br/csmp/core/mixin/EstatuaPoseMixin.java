package br.csmp.core.mixin;

import br.csmp.core.sculk.EstatuaCliente;
import br.csmp.core.sculk.PoseDeEstatua;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cada parte que o sculk tomou fica no ponto exato em que estava: pernas, depois bracos, depois cabeca. */
@Mixin(value = HumanoidModel.class, priority = 1500)
public abstract class EstatuaPoseMixin {
    /** Cerca de 31 graus: a maior abertura de perna em que os pes ainda parecem pisar. */
    private static final float PASSADA_MAXIMA = 0.55F;
    private static final String SETUP = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V";

    // bracos (e tudo o que o passo mexe): travam na etapa 2
    @ModifyVariable(method = SETUP, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float csmp$passo(float valor, LivingEntity quem) {
        PoseDeEstatua p = EstatuaCliente.pose(quem.getUUID(), 2);
        return p == null ? valor : p.passoBracos();
    }

    @ModifyVariable(method = SETUP, at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private float csmp$forcaDoPasso(float valor, LivingEntity quem) {
        PoseDeEstatua p = EstatuaCliente.pose(quem.getUUID(), 2);
        return p == null ? valor : p.forcaBracos();
    }

    @ModifyVariable(method = SETUP, at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private float csmp$respiracao(float valor, LivingEntity quem) {
        PoseDeEstatua p = EstatuaCliente.pose(quem.getUUID(), 2);
        return p == null ? valor : p.idade();
    }

    // cabeca: trava na etapa 3
    @ModifyVariable(method = SETUP, at = @At("HEAD"), argsOnly = true, ordinal = 3)
    private float csmp$giroDaCabeca(float valor, LivingEntity quem) {
        PoseDeEstatua p = EstatuaCliente.pose(quem.getUUID(), 3);
        return p == null ? valor : Mth.wrapDegrees(p.cabeca() - p.corpo());
    }

    @ModifyVariable(method = SETUP, at = @At("HEAD"), argsOnly = true, ordinal = 4)
    private float csmp$inclinacaoDaCabeca(float valor, LivingEntity quem) {
        PoseDeEstatua p = EstatuaCliente.pose(quem.getUUID(), 3);
        return p == null ? valor : p.inclinacao();
    }

    // pernas: a partir da etapa 1 ficam no passo em que pararam, enquanto o resto ainda se mexe
    @Inject(method = SETUP, at = @At("TAIL"))
    private void csmp$pernas(LivingEntity quem, float passo, float forca, float idade, float giro, float inclinacao,
                             CallbackInfo info) {
        PoseDeEstatua p = EstatuaCliente.pose(quem.getUUID(), 1);
        HumanoidModel<?> modelo = (HumanoidModel<?>) (Object) this;
        // o resource pack de animacao (EMF) tambem para nas partes ja tomadas
        int etapa = p == null ? 0 : EstatuaCliente.etapa(quem.getUUID());
        if (etapa <= 0) {
            br.csmp.core.compat.EmfEstatua.partes(quem.getUUID());
        } else if (etapa == 1) {
            br.csmp.core.compat.EmfEstatua.partes(quem.getUUID(), modelo.rightLeg, modelo.leftLeg);
        } else {
            br.csmp.core.compat.EmfEstatua.partes(quem.getUUID(), modelo.rightLeg, modelo.leftLeg, modelo.rightArm,
                    modelo.leftArm, modelo.body);
        }
        if (p == null) {
            float queda = br.csmp.core.arauto.QuedaCliente.quanto(quem, idade);
            if (queda > 0.0F) {
                br.csmp.core.compat.EmfEstatua.partes(quem.getUUID(), modelo.rightLeg, modelo.leftLeg, modelo.rightArm,
                        modelo.leftArm, modelo.body, modelo.head, modelo.hat);
                br.csmp.core.arauto.QuedaCliente.ajoelhar(modelo, queda, idade);
            }
        }
        if (p == null || quem.isPassenger()) {
            return;
        }
        // passada grande deixaria os pes no ar: fica menor, ate onde eles ainda alcancam o chao
        float abertura = Mth.clamp(Mth.cos(p.passo() * 0.6662F) * 1.4F * p.forcaDoPasso(), -PASSADA_MAXIMA, PASSADA_MAXIMA);
        modelo.rightLeg.xRot = abertura;
        modelo.leftLeg.xRot = -abertura;
        // e o corpo desce o que a perna inclinada encurtou (12 pixels de perna, 2 de meia largura), para pisar de verdade
        float vao = Math.max(0.0F, 12.0F - (12.0F * Mth.cos(abertura) + 2.0F * Mth.sin(Math.abs(abertura))));
        for (ModelPart parte : new ModelPart[] {modelo.head, modelo.hat, modelo.body, modelo.rightArm, modelo.leftArm,
                modelo.rightLeg, modelo.leftLeg}) {
            parte.y += vao;
        }
    }
}
