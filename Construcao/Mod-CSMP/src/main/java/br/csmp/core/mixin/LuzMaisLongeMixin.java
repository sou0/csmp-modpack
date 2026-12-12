package br.csmp.core.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A luz de tocha, lanterna e afins alcanca mais longe na tela, pedido do lider. O bloco que o jogo calculou com nivel N
 * passa a ser desenhado como N x 1,5 (ate 15). Lugar sem luz nenhuma continua igual (breu) e a luz do ceu nao muda, e
 * o jogo em si (onde monstro nasce, por exemplo) tambem nao.
 *
 * Prioridade 1500 para rodar depois do Hardcore True Darkness, que escurece a mesma textura no fim do metodo.
 */
@Mixin(value = LightTexture.class, priority = 1500)
public abstract class LuzMaisLongeMixin {
    @Unique
    private static final float CSMP_ALCANCE = 1.5F;

    @Shadow
    @Final
    private NativeImage lightPixels;

    @Shadow
    @Final
    private DynamicTexture lightTexture;

    /** So mexe na textura quando o jogo acabou de refazer ela; senao o efeito se acumularia a cada quadro. */
    @Unique
    private boolean csmp$refez;

    /** Uma linha no log, para dar para conferir que o efeito entrou. */
    @Unique
    private boolean csmp$avisou;

    // require = 0: se outro mod mudar esse trecho do jogo, a luz volta ao normal em vez de o jogo nao abrir
    @Inject(method = "updateLightTexture",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;upload()V"),
            require = 0)
    private void csmp$marcar(float parcial, CallbackInfo ci) {
        csmp$refez = true;
    }

    @Inject(method = "updateLightTexture", at = @At("TAIL"), require = 0)
    private void csmp$alongar(float parcial, CallbackInfo ci) {
        if (!csmp$refez) {
            return;
        }
        csmp$refez = false;
        // x = luz de bloco, y = luz do ceu. Le sempre de uma coluna mais a direita, que ainda nao foi mudada.
        for (int bloco = 1; bloco < 15; bloco++) {
            int origem = Math.min(15, Math.round(bloco * CSMP_ALCANCE));
            for (int ceu = 0; ceu < 16; ceu++) {
                lightPixels.setPixelRGBA(bloco, ceu, lightPixels.getPixelRGBA(origem, ceu));
            }
        }
        lightTexture.upload();
        if (!csmp$avisou) {
            csmp$avisou = true;
            LogUtils.getLogger().info("[CSMP] luz mais longe ativa");
        }
    }
}
