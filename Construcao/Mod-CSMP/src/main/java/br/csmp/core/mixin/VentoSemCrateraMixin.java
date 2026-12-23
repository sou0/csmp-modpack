package br.csmp.core.mixin;

import net.minecraft.world.entity.projectile.windcharge.AbstractWindCharge;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Explosion Overhaul: a carga de vento (do Breeze e do jogador) nao abre cratera nem abala; so empurra, como no jogo normal. */
@Pseudo
@Mixin(targets = "com.vinlanx.explosionoverhaul.ServerExplosionHandler", remap = false)
public abstract class VentoSemCrateraMixin {
    @Inject(method = "onExplosionDetonate", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void csmp$ventoNaoExplode(ExplosionEvent.Detonate evento, CallbackInfo ci) {
        if (evento.getExplosion().getDirectSourceEntity() instanceof AbstractWindCharge) {
            ci.cancel();
        }
    }
}
