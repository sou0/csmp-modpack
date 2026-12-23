package br.csmp.core.mixin;

import br.csmp.core.sculk.EstatuaCliente;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skin Layers 3D: a roupa em relevo ficava por cima do sculk da estatua. Em quem o sculk esta tomando ela volta a ser a
 * camada plana do jogo, que o sculk cobre junto com o corpo.
 */
@Pseudo
@Mixin(targets = "dev.tr7zw.skinlayers.SkinUtil", remap = false)
public abstract class EstatuaSemRelevoMixin {
    @Inject(method = "setup3dLayers", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void csmp$semRelevo(AbstractClientPlayer jogador, @Coerce Object ajustes, boolean fino,
                                       CallbackInfoReturnable<Boolean> cir) {
        if (EstatuaCliente.coberto(jogador.getUUID())) {
            cir.setReturnValue(false);
        }
    }
}
