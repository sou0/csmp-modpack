package br.csmp.core.mixin;

import br.csmp.core.arauto.SculkAmigo;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Os filhotes do Tremor nao perseguem Arautos. */
@Pseudo
@Mixin(targets = "tremor.lair.MiniTremor", remap = false)
public abstract class TremorFilhoteArautoMixin {
    @WrapOperation(method = "prey", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;isSpectator()Z"))
    private boolean csmp$arautoNaoConta(Player quem, Operation<Boolean> original) {
        return original.call(quem) || SculkAmigo.ignora(quem);
    }
}
