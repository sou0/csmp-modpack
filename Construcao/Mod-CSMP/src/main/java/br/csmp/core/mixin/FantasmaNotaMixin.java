package br.csmp.core.mixin;

import br.csmp.core.fantasma.FantasmaCliente;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** A notinha que sobe de quem toca mostraria onde esta o escondido: o som sai, a nota nao. */
@Pseudo
@Mixin(targets = "immersive_melodies.item.InstrumentItem", remap = false)
public abstract class FantasmaNotaMixin {
    @WrapWithCondition(method = "playNote(Lnet/minecraft/world/entity/Entity;Limmersive_melodies/resources/Note;JZ)Limmersive_melodies/client/sound/CancelableSoundInstance;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private boolean csmp$semNota(Level mundo, ParticleOptions particula, double x, double y, double z, double vx,
            double vy, double vz, @Local(argsOnly = true) Entity quem) {
        return !FantasmaCliente.escondido(quem);
    }
}
