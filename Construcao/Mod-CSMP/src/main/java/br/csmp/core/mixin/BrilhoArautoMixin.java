package br.csmp.core.mixin;

import br.csmp.core.arauto.ArautoCliente;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** O contorno atraves das paredes: a ecolocalizacao do Arauto (nivel 3+) e a aura do Receptaculo vista pelos Puros. */
@Mixin(Minecraft.class)
public abstract class BrilhoArautoMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void csmp$brilho(Entity entidade, CallbackInfoReturnable<Boolean> cir) {
        if (ArautoCliente.corDoBrilho(entidade) != -1) {
            cir.setReturnValue(true);
        }
    }
}
