package br.csmp.core.mixin;

import br.csmp.core.menu.VideoMenu;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Onde o FancyMenu desenharia o fundo de imagem marcado ("csmp-menu-video.png"), entra o video com som do csmp-core.
 * Os outros fundos de imagem nao mudam. Pseudo: sem o FancyMenu, nada acontece.
 */
@Pseudo
@Mixin(targets = "de.keksuccino.fancymenu.customization.background.backgrounds.image.ImageMenuBackground", remap = false)
public abstract class FundoVideoMixin {
    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void csmp$video(GuiGraphics tela, int mouseX, int mouseY, float parcial, CallbackInfo info) {
        if (VideoMenu.ehOFundo(this) && VideoMenu.desenhar(tela)) {
            info.cancel();
        }
    }
}
