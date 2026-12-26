package br.csmp.core.mixin;

import br.csmp.core.arauto.SculkAmigo;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** O que o Tremor chama para cacar alguem nunca escolhe um Arauto. */
@Pseudo
@Mixin(targets = "tremor.entity.Summons", remap = false)
public abstract class TremorChamadoArautoMixin {
    @WrapOperation(method = "hunted", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z"))
    private static boolean csmp$arautoNaoConta(ServerPlayer quem, Operation<Boolean> original) {
        return original.call(quem) || SculkAmigo.ignora(quem);
    }

    @ModifyExpressionValue(method = "hunted", require = 0, at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/EntitySelector;NO_CREATIVE_OR_SPECTATOR:Ljava/util/function/Predicate;"))
    private static Predicate<Entity> csmp$semArauto(Predicate<Entity> original) {
        return original.and(e -> !SculkAmigo.ignora(e));
    }
}
