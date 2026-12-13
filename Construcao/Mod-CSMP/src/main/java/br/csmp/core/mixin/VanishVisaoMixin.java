package br.csmp.core.mixin;

import br.csmp.core.fantasma.Fantasma;
import java.util.List;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** As excecoes do CSMP na regra do Vanishmod de quem pode ver quem. */
@Pseudo
@Mixin(targets = "redstonedubstep.mods.vanishmod.VanishUtil", remap = false)
public abstract class VanishVisaoMixin {
    @Inject(method = "playerAllowedToSeeOther", at = @At("HEAD"), cancellable = true)
    private static void csmp$excecao(Entity quemOlha, Entity alvo, boolean olhaVanished, boolean alvoVanished,
            CallbackInfoReturnable<Boolean> info) {
        if (alvoVanished && Fantasma.liberado(quemOlha, alvo)) {
            info.setReturnValue(true);
        }
    }

    @Inject(method = {"removeVanishedFromPlayerList", "removeVanishedFromEntityList"}, at = @At("RETURN"),
            cancellable = true)
    private static void csmp$foraDasListas(List<?> lista, Entity quemPergunta, CallbackInfoReturnable<List<?>> info) {
        List<?> saida = info.getReturnValue();
        if (saida.stream().anyMatch(a -> Fantasma.foraDasListas(a, quemPergunta))) {
            info.setReturnValue(saida.stream().filter(a -> !Fantasma.foraDasListas(a, quemPergunta))
                    .collect(java.util.stream.Collectors.toList()));
        }
    }
}
