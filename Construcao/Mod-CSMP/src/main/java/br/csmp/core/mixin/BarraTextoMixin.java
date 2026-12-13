package br.csmp.core.mixin;

import br.csmp.core.ClientBarra;
import net.minecraft.client.gui.components.BossHealthOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** O nome da barra de chefe some e aparece junto com a barra (fade do Medidor de Caos). */
@Mixin(BossHealthOverlay.class)
public class BarraTextoMixin {

    @ModifyArg(method = "render", require = 0, index = 4, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)I"))
    private int csmp$letrasComFade(int cor) {
        return ClientBarra.corDoTexto(cor);
    }
}
