package br.csmp.core.mixin;

import br.csmp.core.arauto.SculkAmigo;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** As pedras que o Tremor derruba do teto nao acertam Arautos. */
@Pseudo
@Mixin(targets = "tremor.entity.Perch", remap = false)
public abstract class TremorPedraArautoMixin {
    @WrapOperation(method = "fall", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z"))
    private boolean csmp$arautoNaoConta(ServerPlayer quem, Operation<Boolean> original) {
        return original.call(quem) || SculkAmigo.ignora(quem);
    }
}
