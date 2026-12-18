package br.csmp.core.mixin;

import br.csmp.core.arauto.Arauto;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** O Warden nao se irrita com Arautos (nem pelo faro): eles sao do mesmo lado. */
@Mixin(Warden.class)
public abstract class WardenArautoMixin {
    @Inject(method = "canTargetEntity", at = @At("HEAD"), cancellable = true)
    private void csmp$naoVeArauto(Entity alvo, CallbackInfoReturnable<Boolean> cir) {
        if (alvo instanceof Player p && Arauto.eh(p)) {
            cir.setReturnValue(false);
        }
    }
}
