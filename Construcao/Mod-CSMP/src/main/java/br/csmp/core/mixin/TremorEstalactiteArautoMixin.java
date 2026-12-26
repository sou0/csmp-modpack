package br.csmp.core.mixin;

import br.csmp.core.arauto.SculkAmigo;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** As estalactites dos rastejantes nao acertam Arautos. */
@Pseudo
@Mixin(targets = "tremor.entity.StalactiteCrawlers", remap = false)
public abstract class TremorEstalactiteArautoMixin {
    @WrapOperation(method = "lambda$tickStalactite$8", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isSpectator()Z"))
    private static boolean csmp$arautoNaoConta(LivingEntity quem, Operation<Boolean> original) {
        return original.call(quem) || SculkAmigo.ignora(quem);
    }
}
