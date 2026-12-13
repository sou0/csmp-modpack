package br.csmp.core.mixin;

import br.csmp.core.compat.ReceitasDoJogo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Guarda o plugin de receitas do JEI para o {@link ReceitasDoJogo} usar. */
@Pseudo
@Mixin(targets = "mezz.jei.library.plugins.vanilla.VanillaPlugin", remap = false)
public class ReceitasDoJogoMixin {

    @Inject(method = "registerCategories", at = @At("HEAD"), require = 0)
    private void csmp$guardar(CallbackInfo ci) {
        ReceitasDoJogo.guardar(this);
    }
}
