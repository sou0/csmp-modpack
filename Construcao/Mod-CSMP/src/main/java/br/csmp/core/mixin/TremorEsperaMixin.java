package br.csmp.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Tremor em servidor lento: o mod desistia calado se o destino nao carregasse em 10 segundos, e copiava o terreno
 * com so 5 ms por tick (no nosso servidor a viagem levava quase um minuto). Aqui ele espera ate 1 minuto e usa ate
 * 15 ms por tick enquanto ha copia para fazer.
 */
@Pseudo
@Mixin(targets = "tremor.hollow.HollowManager$State", remap = false)
public abstract class TremorEsperaMixin {
    @ModifyConstant(method = "copying", constant = @Constant(longValue = 200L), require = 0)
    private long csmp$esperaMaisOChunk(long original) {
        return 1200L;
    }

    @ModifyArg(method = "tick", at = @At(value = "INVOKE", target = "Ltremor/hollow/TickBudget;start(J)V"), require = 0)
    private long csmp$copiaMaisRapido(long nanos) {
        return Math.max(nanos, 15_000_000L);
    }
}
