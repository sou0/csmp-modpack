package br.csmp.core.mixin;

import br.csmp.core.fantasma.FantasmaCliente;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sem a poeira de correr, que desenharia o caminho de quem esta escondido. */
@Mixin(Entity.class)
public abstract class FantasmaRastroMixin {
    @Inject(method = "canSpawnSprintParticle", at = @At("HEAD"), cancellable = true)
    private void csmp$fantasma(CallbackInfoReturnable<Boolean> info) {
        if (FantasmaCliente.escondido((Entity) (Object) this)) {
            info.setReturnValue(false);
        }
    }
}
