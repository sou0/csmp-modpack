package br.csmp.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Os olhos do mod Olho de Betula montam a malha do olho a cada quadro, um por um (uns mil pedacos por olho).
 * Aqui eles ganham um "orcamento": a distancia em que sao desenhados se ajusta sozinha para ficar perto de
 * {@link br.csmp.core.mundo.OlhosOrcamento#ALVO} olhos por quadro, nunca alem do que a nevoa deixa ver.
 * Assim o custo fica limitado, por mais denso que seja o bosque. Pseudo: sem o mod Olho de Betula, nada acontece.
 */
@Pseudo
@Mixin(targets = "br.betula.EyeClient$Renderer", remap = false)
public abstract class OlhoDistanciaMixin {
    public int getViewDistance() {
        return br.csmp.core.mundo.OlhosOrcamento.distancia();
    }

    // conta cada olho desenhado (um bloco de olho pode ter 1, 2, 3 ou mais olhos, conforme o desenho sorteado)
    @Inject(method = "renderEye(Lbr/betula/EyePose;FFFFZLbr/betula/BarkFace;[[Lbr/betula/EyeSurface$Point;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"), require = 0)
    private void csmp$contar(CallbackInfo info) {
        br.csmp.core.mundo.OlhosOrcamento.desenhou();
    }
}
