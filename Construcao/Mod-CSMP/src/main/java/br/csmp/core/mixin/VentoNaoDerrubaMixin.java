package br.csmp.core.mixin;

import net.minecraft.world.entity.projectile.windcharge.AbstractWindCharge;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ragdollified Reactions: a carga de vento nao joga ninguem no chao. */
@Pseudo
@Mixin(targets = "com.raiiiden.ragdollifiedreactions.server.ServerRagdolls", remap = false)
public abstract class VentoNaoDerrubaMixin {
    @Inject(method = "onDetonate", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void csmp$ventoNaoExplode(Level nivel, Explosion explosao, CallbackInfo ci) {
        if (explosao.getDirectSourceEntity() instanceof AbstractWindCharge) {
            ci.cancel();
        }
    }
}
