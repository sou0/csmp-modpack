package br.csmp.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Cada nota e marcada um pouco antes, para sair no milissegundo certo e nao no tick seguinte. */
@Pseudo
@Mixin(targets = "immersive_melodies.item.InstrumentItem", remap = false)
public abstract class MusicaNotaNaHoraMixin {
    @ModifyVariable(method = "inventoryClientTick", at = @At("STORE"), ordinal = 0, require = 0)
    private long csmp$antecedencia(long antecedencia) {
        return Math.max(antecedencia, 60L);
    }
}
