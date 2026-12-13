package br.csmp.core.mixin;

import br.csmp.core.fantasma.Fantasma;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Desligar o /vanish tambem desliga o modo interagir. */
@Pseudo
@Mixin(targets = "redstonedubstep.mods.vanishmod.VanishingHandler", remap = false)
public abstract class VanishMudouMixin {
    @Inject(method = "updateVanishedPlayerList", at = @At("TAIL"))
    private static void csmp$mudou(ServerPlayer jogador, boolean vanished, CallbackInfo info) {
        Fantasma.mudouOVanish(jogador, vanished);
    }
}
