package br.csmp.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Dentro de uma nuvem (elas comecam perto de Y=190) o Create Atmospherics fechava a visao em 7 blocos, numero fixo no
 * codigo dele: quem construia ou voava nessa altura nao via nada. Aqui a nevoa continua, so que bem mais longe.
 */
@Pseudo
@Mixin(targets = "com.enzonic.aeronauticswinds.client.CloudImmersion", remap = false)
public abstract class NevoaDaNuvemMixin {
    @ModifyConstant(method = "fog", constant = @Constant(floatValue = 7.0F), require = 0, remap = false)
    private static float csmp$visaoDentroDaNuvem(float blocos) {
        return 112.0F;
    }
}
