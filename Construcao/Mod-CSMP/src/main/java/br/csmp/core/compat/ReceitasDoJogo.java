package br.csmp.core.compat;

import mezz.jei.api.IModPlugin;
import java.lang.reflect.Proxy;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

/**
 * Devolve ao JEI as receitas normais do jogo. O EMI, que vem dentro do Recipes &amp; Structures, impede o JEI
 * de registrá-las, e o livro do Cinematic Interaction só pergunta ao JEI: sem isto ele fica vazio até na
 * mesa de trabalho. Sem o EMI o JEI registra sozinho, e aqui não se faz nada.
 */
@JeiPlugin
public class ReceitasDoJogo implements IModPlugin {

    /** O plugin de receitas do próprio JEI, guardado pelo ReceitasDoJogoMixin quando cria as categorias. */
    private static IModPlugin doJogo;

    public static void guardar(Object plugin) {
        doJogo = (IModPlugin) plugin;
    }

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("csmp", "receitas_do_jogo");
    }

    @Override
    public void registerRecipes(IRecipeRegistration registro) {
        if (precisa()) doJogo.registerRecipes(semRebolo(registro));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registro) {
        if (precisa()) doJogo.registerRecipeCatalysts(registro);
    }

    /** As do rebolo ficam de fora: o EMI já tem as dele e não consegue ler as do JEI (um erro no log por receita). */
    private static IRecipeRegistration semRebolo(IRecipeRegistration registro) {
        return (IRecipeRegistration) Proxy.newProxyInstance(IRecipeRegistration.class.getClassLoader(),
                new Class<?>[] {IRecipeRegistration.class}, (eu, metodo, args) ->
                        metodo.getName().equals("addRecipes") && args[0] == RecipeTypes.GRINDSTONE
                                ? null : metodo.invoke(registro, args));
    }

    private static boolean precisa() {
        return doJogo != null && ModList.get().isLoaded("emi");
    }
}
