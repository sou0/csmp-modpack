package br.csmp.core.mixin;

import br.csmp.core.arauto.SculkAmigo;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Um caco jogado por um Arauto nao chama o Tremor contra ele: fica no chao como item comum. */
@Pseudo
@Mixin(targets = "tremor.entity.Frenzy", remap = false)
public abstract class TremorFrenesiArautoMixin {
    @WrapOperation(method = "onItemToss", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z"))
    private static boolean csmp$arautoNaoConta(ServerPlayer quem, Operation<Boolean> original) {
        return original.call(quem) || SculkAmigo.ignora(quem);
    }
}
