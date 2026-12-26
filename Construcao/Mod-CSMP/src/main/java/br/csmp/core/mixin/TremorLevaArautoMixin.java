package br.csmp.core.mixin;

import br.csmp.core.arauto.SculkAmigo;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** O Tremor nao agarra, nao embosca e nao engole Arautos. O comando da staff continua podendo levar qualquer um. */
@Pseudo
@Mixin(targets = "tremor.awakening.AwakeningManager", remap = false)
public abstract class TremorLevaArautoMixin {
    @Inject(method = "takeable", at = @At("HEAD"), cancellable = true, require = 0)
    private static void csmp$naoLevaArauto(ServerPlayer jogador, CallbackInfoReturnable<Boolean> cir) {
        if (SculkAmigo.ignora(jogador)) {
            cir.setReturnValue(false);
        }
    }
}
