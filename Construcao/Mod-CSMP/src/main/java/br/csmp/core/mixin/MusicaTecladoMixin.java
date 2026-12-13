package br.csmp.core.mixin;

import br.csmp.core.musica.NotasAoVivo;
import immersive_melodies.network.ImmersivePayload;
import immersive_melodies.network.c2s.NoteBroadcastRequest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** As notas tocadas ao vivo vao pelo nosso recado, que o servidor repassa sem esperar o tick. */
@Pseudo
@Mixin(targets = "immersive_melodies.network.Network", remap = false)
public abstract class MusicaTecladoMixin {
    @Inject(method = "sendToServer", at = @At("HEAD"), cancellable = true)
    private static void csmp$notaRapida(ImmersivePayload recado, CallbackInfo info) {
        if (recado instanceof NoteBroadcastRequest nota && NotasAoVivo.enviar(nota.tone(), nota.velocity())) {
            info.cancel();
        }
    }
}
