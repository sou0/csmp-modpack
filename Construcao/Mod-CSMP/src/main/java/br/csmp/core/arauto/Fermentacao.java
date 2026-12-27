package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.event.brewing.RegisterBrewingRecipesEvent;

/** Suporte de pocoes: resistencia ao fogo + Almas Purificadas = Frasco de Luz Liquida (receita do lider, 27/12). */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Fermentacao {
    private Fermentacao() {}

    @SubscribeEvent
    public static void receitas(RegisterBrewingRecipesEvent evento) {
        for (Holder<Potion> pocao : List.of(Potions.FIRE_RESISTANCE, Potions.LONG_FIRE_RESISTANCE)) {
            Ingredient base = DataComponentIngredient.of(false, DataComponents.POTION_CONTENTS, new PotionContents(pocao), Items.POTION);
            evento.getBuilder().addRecipe(base, Ingredient.of(CsmpRegistro.ALMAS_PURIFICADAS.get()),
                    new ItemStack(CsmpRegistro.FRASCO_DE_LUZ.get()));
        }
    }
}
