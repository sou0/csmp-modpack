package br.csmp.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Le o estado do olho do mod Olho de Betula (quanto esta aberto, para onde olha), para saber se ele esta parado. */
@Pseudo
@Mixin(targets = "br.betula.Eye", remap = false)
public interface OlhoAcessor {
    @Accessor("opening") float csmp$abertura();
    @Accessor("prevOpening") float csmp$aberturaAntes();
    @Accessor("x") float csmp$x();
    @Accessor("prevX") float csmp$xAntes();
    @Accessor("y") float csmp$y();
    @Accessor("prevY") float csmp$yAntes();
    @Accessor("distance") float csmp$distancia();
    @Accessor("prevDistance") float csmp$distanciaAntes();
}
