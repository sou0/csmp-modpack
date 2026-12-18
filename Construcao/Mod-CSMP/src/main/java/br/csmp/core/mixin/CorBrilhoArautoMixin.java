package br.csmp.core.mixin;

import br.csmp.core.arauto.ArautoCliente;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A cor do contorno do Arauto: ciano do sculk (so no cliente, so para o que o Arauto esta sentindo). */
@Mixin(Entity.class)
public abstract class CorBrilhoArautoMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void csmp$cor(CallbackInfoReturnable<Integer> cir) {
        Entity eu = (Entity) (Object) this;
        if (eu.level().isClientSide()) {
            int cor = ArautoCliente.corDoBrilho(eu);
            if (cor != -1) {
                cir.setReturnValue(cor);
            }
        }
    }
}
