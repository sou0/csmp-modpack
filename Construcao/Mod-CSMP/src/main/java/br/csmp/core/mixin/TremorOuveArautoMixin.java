package br.csmp.core.mixin;

import br.csmp.core.arauto.SculkAmigo;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tremor.entity.TremorRuntime;
import tremor.hearing.Vibration;

/** O Tremor (e os filhotes, ouvintes e rastejantes) nao escuta os Arautos. Todo som passa por aqui. */
@Pseudo
@Mixin(targets = "tremor.hearing.VibrationListener", remap = false)
public abstract class TremorOuveArautoMixin {
    @Inject(method = "emit", at = @At("HEAD"), cancellable = true, require = 0)
    private static void csmp$naoOuveArauto(ServerLevel nivel, List<TremorRuntime> tremores, Vibration som, Entity causa,
            CallbackInfo info) {
        if (SculkAmigo.barulhoDeArauto(causa)) {
            info.cancel();
        }
    }
}
