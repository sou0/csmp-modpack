package br.csmp.core.mixin;

import br.csmp.core.gelo.AsasDeGelo;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** O cliente tambem precisa saber que o pulo no ar abre as asas de gelo. */
@Mixin(LocalPlayer.class)
public class AsasClienteMixin {

    @ModifyExpressionValue(method = "aiStep", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;canElytraFly(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean csmp$asasNoCliente(boolean pode) {
        return pode || AsasDeGelo.tem((LocalPlayer) (Object) this) || br.csmp.core.arauto.Formas.plana((LocalPlayer) (Object) this);
    }
}
