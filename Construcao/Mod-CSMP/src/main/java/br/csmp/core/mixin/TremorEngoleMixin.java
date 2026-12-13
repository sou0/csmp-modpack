package br.csmp.core.mixin;

import br.csmp.core.tremorsculk.TremorSculk;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Avisa o CSMP quando o chao do tremor comeca a engolir a pessoa (para o sculk fechar em volta). */
@Pseudo
@Mixin(targets = "tremor.awakening.Awakening", remap = false)
public abstract class TremorEngoleMixin {
    @Shadow
    private ServerPlayer player() {
        throw new AssertionError();
    }

    @Inject(method = "setPhase", at = @At("TAIL"), require = 0)
    private void csmp$sculkFecha(@Coerce Enum<?> fase, long inicio, int ticks, CallbackInfo info) {
        if (fase.name().equals("SWALLOWING")) {
            ServerPlayer jogador = this.player();
            if (jogador != null) {
                TremorSculk.engolindo(jogador, ticks);
            }
        }
    }
}
