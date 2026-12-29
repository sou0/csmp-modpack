package br.csmp.core.mixin;

import br.csmp.core.gelo.AsasDeGelo;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Abre as asas de gelo com o pulo no ar, mesmo sem elytra no peitoral. */
@Mixin(Player.class)
public class AsasAbrirMixin {

    @ModifyExpressionValue(method = "tryToStartFallFlying", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;canElytraFly(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean csmp$asasAbrem(boolean pode) {
        return pode || AsasDeGelo.tem((Player) (Object) this) || br.csmp.core.arauto.Formas.plana((Player) (Object) this);
    }
}
