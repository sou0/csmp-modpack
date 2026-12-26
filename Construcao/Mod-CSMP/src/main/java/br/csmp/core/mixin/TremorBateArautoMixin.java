package br.csmp.core.mixin;

import br.csmp.core.arauto.SculkAmigo;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** O Tremor nao bate em Arautos, nao se esconde para esperar por eles e nao desvia deles. */
@Pseudo
@Mixin(targets = "tremor.entity.TremorMind", remap = false)
public abstract class TremorBateArautoMixin {
    @WrapOperation(method = {"strike", "lookForPrey", "lurkOver", "keepAway"}, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z"))
    private boolean csmp$arautoNaoConta(ServerPlayer quem, Operation<Boolean> original) {
        return original.call(quem) || SculkAmigo.ignora(quem);
    }
}
