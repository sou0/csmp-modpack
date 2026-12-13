package br.csmp.core.mixin;

import br.csmp.core.fantasma.FantasmaCliente;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Quem nao e desenhado tambem nao e mirado (nem pelo Jade) nem empurra ninguem. */
@Mixin(LivingEntity.class)
public abstract class FantasmaCorpoMixin {
    @Inject(method = {"isPickable", "isPushable"}, at = @At("HEAD"), cancellable = true)
    private void csmp$fantasma(CallbackInfoReturnable<Boolean> info) {
        if (FantasmaCliente.escondido((LivingEntity) (Object) this)) {
            info.setReturnValue(false);
        }
    }

    /** Bolinhas de pocao e farelo de comida tambem mostrariam onde a pessoa esta. */
    @WrapWithCondition(method = {"tickEffects", "spawnItemParticles"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private boolean csmp$semParticulas(Level mundo, ParticleOptions particula, double x, double y, double z,
            double vx, double vy, double vz) {
        return !FantasmaCliente.escondido((LivingEntity) (Object) this);
    }
}
