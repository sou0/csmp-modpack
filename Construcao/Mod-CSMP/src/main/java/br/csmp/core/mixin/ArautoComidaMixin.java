package br.csmp.core.mixin;

import br.csmp.core.arauto.ArautoPoderes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Arauto de nivel 3 ou mais: a comida comum mata so metade da fome. */
@Mixin(Player.class)
public abstract class ArautoComidaMixin {
    @ModifyArg(method = "eat(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/food/FoodProperties;)Lnet/minecraft/world/item/ItemStack;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/food/FoodData;eat(Lnet/minecraft/world/food/FoodProperties;)V"))
    private FoodProperties csmp$metade(FoodProperties inteira) {
        return ArautoPoderes.comida((Player) (Object) this, inteira);
    }
}
