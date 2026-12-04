package br.csmp.core.mixin;

import br.csmp.core.compat.QuedaRevive;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Anota quem derrubou o jogador no Ragdollified Player Revive. Sem o mod, este mixin nao faz nada. */
@Pseudo
@Mixin(targets = "com.raiiiden.ragdollifiedpr.DownedManager", remap = false)
public abstract class QuedaReviveMixin {
    @Inject(method = "begin", at = @At("HEAD"), require = 0, remap = false)
    private static void csmp$caiu(ServerPlayer jogador, long tick, DamageSource causa, CallbackInfo ci) {
        QuedaRevive.derrubado(jogador, causa);
    }

    @Inject(method = "revive", at = @At("HEAD"), require = 0, remap = false)
    private static void csmp$levantou(ServerPlayer jogador, @org.spongepowered.asm.mixin.injection.Coerce Object estado,
                                      CallbackInfo ci) {
        QuedaRevive.reerguido(jogador);
    }
}
