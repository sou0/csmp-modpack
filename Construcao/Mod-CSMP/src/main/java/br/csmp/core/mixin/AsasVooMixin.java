package br.csmp.core.mixin;

import br.csmp.core.gelo.AsasDeGelo;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Deixa o Homem de Gelo continuar planando sem elytra no peitoral. */
@Mixin(LivingEntity.class)
public class AsasVooMixin {

    @ModifyExpressionValue(method = "updateFallFlying", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;canElytraFly(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean csmp$asasPodem(boolean pode) {
        return pode || csmp$temAsas();
    }

    @ModifyExpressionValue(method = "updateFallFlying", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;elytraFlightTick(Lnet/minecraft/world/entity/LivingEntity;I)Z"))
    private boolean csmp$asasPlanam(boolean planou) {
        return planou || csmp$temAsas();
    }

    private boolean csmp$temAsas() {
        return (Object) this instanceof Player jogador && (AsasDeGelo.tem(jogador) || br.csmp.core.arauto.Formas.plana(jogador));
    }
}
