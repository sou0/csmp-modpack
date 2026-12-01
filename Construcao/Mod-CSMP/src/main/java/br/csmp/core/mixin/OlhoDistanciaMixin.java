package br.csmp.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Os olhos do mod Olho de Betula montam a malha do olho a cada quadro, um por um, ate 64 blocos (o padrao do jogo).
 * Na floresta ha centenas deles, e dentro da nevoa so se ve uns 20 blocos: este mixin diminui a distancia em que eles
 * sao desenhados conforme a nevoa engrossa (os escondidos pela nevoa nao custam mais nada).
 * Pseudo: sem o mod Olho de Betula, nada acontece.
 */
@Pseudo
@Mixin(targets = "br.betula.EyeClient$Renderer", remap = false)
public abstract class OlhoDistanciaMixin {
    public int getViewDistance() {
        return br.csmp.core.mundo.ClientNeblina.distanciaDosOlhos();
    }
}
