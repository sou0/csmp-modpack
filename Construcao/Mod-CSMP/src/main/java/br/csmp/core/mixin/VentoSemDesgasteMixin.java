package br.csmp.core.mixin;

import net.minecraft.world.entity.projectile.windcharge.AbstractWindCharge;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TRMT (chao que se gasta): a carga de vento nao desgasta os blocos em volta. */
@Pseudo
@Mixin(targets = "com.trmtgtnh.neoforge.NeoForgeEvents", remap = false)
public abstract class VentoSemDesgasteMixin {
    @Inject(method = "onExplosion", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void csmp$ventoNaoExplode(ExplosionEvent.Detonate evento, CallbackInfo ci) {
        if (evento.getExplosion().getDirectSourceEntity() instanceof AbstractWindCharge) {
            ci.cancel();
        }
    }
}
