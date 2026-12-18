package br.csmp.core.guia;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.SingleItemRecipe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Acha as receitas de um item (as que o servidor mandou ao cliente) e as desenha no estilo do livro. */
public final class GuiaReceitas {
    public static final int LARGURA = 112;
    public static final int ALTURA = 56;

    public enum Forma { GRADE, FORNO, LISTA }

    /** {@code largura}: colunas da grade (receitas com forma); 0 = sem forma. */
    public record Receita(String nome, ItemStack estacao, Forma forma, int largura, List<Ingredient> ingredientes,
            ItemStack resultado) { }

    /** Tipo de receita -> bloco onde ela e feita e o nome que aparece. */
    private static final Map<String, String[]> ESTACOES = Map.ofEntries(
            Map.entry("minecraft:crafting", new String[] {"minecraft:crafting_table", "Mesa de trabalho"}),
            Map.entry("minecraft:smelting", new String[] {"minecraft:furnace", "Fornalha"}),
            Map.entry("minecraft:blasting", new String[] {"minecraft:blast_furnace", "Alto-forno"}),
            Map.entry("minecraft:smoking", new String[] {"minecraft:smoker", "Defumador"}),
            Map.entry("minecraft:campfire_cooking", new String[] {"minecraft:campfire", "Fogueira"}),
            Map.entry("minecraft:stonecutting", new String[] {"minecraft:stonecutter", "Cortador de pedras"}),
            Map.entry("minecraft:smithing", new String[] {"minecraft:smithing_table", "Mesa de ferraria"}),
            Map.entry("create:mixing", new String[] {"create:mechanical_mixer", "Batedeira mecânica + bacia"}),
            Map.entry("create:compacting", new String[] {"create:mechanical_press", "Prensa mecânica + bacia"}),
            Map.entry("create:pressing", new String[] {"create:mechanical_press", "Prensa mecânica"}),
            Map.entry("create:crushing", new String[] {"create:crushing_wheel", "Rodas trituradoras"}),
            Map.entry("create:milling", new String[] {"create:millstone", "Moinho de pedra"}),
            Map.entry("create:cutting", new String[] {"create:mechanical_saw", "Serra mecânica"}),
            Map.entry("create:deploying", new String[] {"create:deployer", "Implantador"}),
            Map.entry("create:filling", new String[] {"create:spout", "Bico"}),
            Map.entry("create:emptying", new String[] {"create:item_drain", "Dreno de itens"}),
            Map.entry("create:splashing", new String[] {"create:encased_fan", "Ventilador + água"}),
            Map.entry("create:haunting", new String[] {"create:encased_fan", "Ventilador + fogo de alma"}),
            Map.entry("create:sandpaper_polishing", new String[] {"create:sand_paper", "Lixa"}),
            Map.entry("create:mechanical_crafting", new String[] {"create:mechanical_crafter", "Fabricadores mecânicos"}),
            Map.entry("create:sequenced_assembly", new String[] {"create:mechanical_press", "Montagem em sequência"}),
            Map.entry("create:item_application", new String[] {"create:andesite_casing", "Aplicar com o botão direito"}),
            Map.entry("farmersdelight:cooking", new String[] {"farmersdelight:cooking_pot", "Panela"}),
            Map.entry("farmersdelight:cutting", new String[] {"farmersdelight:cutting_board", "Tábua de corte"}),
            Map.entry("ars_nouveau:enchanting_apparatus", new String[] {"ars_nouveau:enchanting_apparatus", "Aparato de encantamento"}),
            Map.entry("ars_nouveau:imbuement", new String[] {"ars_nouveau:imbuement_chamber", "Câmara de imbuição"}),
            Map.entry("ars_nouveau:glyph", new String[] {"ars_nouveau:scribes_table", "Mesa do escriba"}));

    public static List<Receita> de(ItemStack alvo) {
        List<Receita> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || alvo.isEmpty()) return out;
        for (RecipeHolder<?> h : mc.level.getRecipeManager().getRecipes()) {
            Recipe<?> r = h.value();
            ItemStack res;
            try {
                res = r.getResultItem(mc.level.registryAccess());
            } catch (Exception e) {
                continue;
            }
            if (res == null || res.isEmpty() || !res.is(alvo.getItem())) continue;
            List<Ingredient> ingr;
            try {
                ingr = r.getIngredients();
            } catch (Exception e) {
                continue;
            }
            ResourceLocation tipo = BuiltInRegistries.RECIPE_TYPE.getKey(r.getType());
            String tipoId = tipo == null ? "?" : tipo.toString();
            String[] est = ESTACOES.get(tipoId);
            ItemStack estacao = est == null ? ItemStack.EMPTY : GuiaPaginas.item(est[0]);
            String nome = est != null ? est[1] : nomeDoTipo(tipo);
            Forma forma;
            int largura = 0;
            if (r instanceof ShapedRecipe s) {
                forma = Forma.GRADE;
                largura = s.getWidth();
            } else if (r instanceof CraftingRecipe) {
                forma = Forma.GRADE;
            } else if (r instanceof AbstractCookingRecipe || r instanceof SingleItemRecipe) {
                forma = Forma.FORNO;
            } else {
                forma = Forma.LISTA;
            }
            List<Ingredient> limpos = forma == Forma.GRADE && largura > 0 ? ingr
                    : ingr.stream().filter(i -> !i.isEmpty()).toList();
            if (limpos.isEmpty() && forma != Forma.GRADE) continue;
            out.add(new Receita(nome, estacao, forma, largura, limpos, res.copy()));
        }
        // mesa de trabalho primeiro, depois as demais
        out.sort(Comparator.comparingInt(r -> r.forma() == Forma.GRADE ? 0 : r.forma() == Forma.FORNO ? 1 : 2));
        return out;
    }

    private static String nomeDoTipo(ResourceLocation tipo) {
        if (tipo == null) return "Receita";
        String p = tipo.getPath().replace('_', ' ');
        String mod = net.neoforged.fml.ModList.get().getModContainerById(tipo.getNamespace())
                .map(c -> c.getModInfo().getDisplayName()).orElse(tipo.getNamespace());
        return Character.toUpperCase(p.charAt(0)) + p.substring(1) + " (" + mod + ")";
    }

    static void casa(GuiGraphics g, int x, int y) {
        g.blit(TelaGuia.ELEMENTOS, x, y, 100, 0, 18, 18, 256, 256);
    }

    private static ItemStack daVez(Ingredient i, float tempo, int semente) {
        ItemStack[] opcoes = i.getItems();
        if (opcoes.length == 0) return ItemStack.EMPTY;
        return opcoes[(int) ((tempo / 24.0F) + semente) % opcoes.length];
    }

    private static void slot(GuiGraphics g, ItemStack s, int x, int y, GuiaPaginas.Contexto c) {
        casa(g, x, y);
        if (s.isEmpty()) return;
        g.renderItem(s, x + 1, y + 1);
        g.renderItemDecorations(Minecraft.getInstance().font, s, x + 1, y + 1);
        boolean sobre = c.mx() >= x && c.mx() < x + 18 && c.my() >= y && c.my() < y + 18;
        if (sobre) g.fill(x + 1, y + 1, x + 17, y + 17, 0x55FFFFFF);
        if (c.ativo()) c.alvos().add(new GuiaPaginas.Alvo(null, s, x, y, x + 18, y + 18));
    }

    /** Desenha a receita numa area de LARGURA x ALTURA. */
    public static void desenhar(GuiGraphics g, Font f, Receita r, int x, int y, GuiaPaginas.Contexto c) {
        int seta = x + 60;
        int sai = x + 90;
        switch (r.forma()) {
            case GRADE -> {
                int larg = r.largura() > 0 ? r.largura() : 3;
                for (int i = 0; i < 9; i++) {
                    int col = i % 3;
                    int lin = i / 3;
                    ItemStack s = ItemStack.EMPTY;
                    if (r.largura() > 0) {
                        if (col < larg) {
                            int idx = lin * larg + col;
                            if (idx < r.ingredientes().size()) s = daVez(r.ingredientes().get(idx), c.tempo(), i);
                        }
                    } else if (i < r.ingredientes().size()) {
                        s = daVez(r.ingredientes().get(i), c.tempo(), i);
                    }
                    slot(g, s, x + col * 18, y + lin * 18 + 1, c);
                }
            }
            case FORNO -> {
                slot(g, daVez(r.ingredientes().get(0), c.tempo(), 0), x + 30, y + 1, c);
                g.blit(TelaGuia.ELEMENTOS, x + 32, y + 21, 146, 0, 14, 14, 256, 256);
                if (!r.estacao().isEmpty()) {
                    g.renderItem(r.estacao(), x + 31, y + 37);
                }
            }
            case LISTA -> {
                int n = Math.min(9, r.ingredientes().size());
                for (int i = 0; i < n; i++) {
                    slot(g, daVez(r.ingredientes().get(i), c.tempo(), i), x + (i % 3) * 18, y + (i / 3) * 18 + 1, c);
                }
                if (r.ingredientes().size() > 9) {
                    g.drawString(f, "+" + (r.ingredientes().size() - 9), x + 2, y + ALTURA - 2, 0xFF6E5A42, false);
                }
            }
        }
        g.blit(TelaGuia.ELEMENTOS, seta, y + 20, 120, 0, 24, 16, 256, 256);
        if (!r.estacao().isEmpty() && r.forma() != Forma.FORNO) {
            g.pose().pushPose();
            g.pose().translate(seta + 4, y + 4, 0);
            g.pose().scale(0.9F, 0.9F, 1.0F);
            g.renderItem(r.estacao(), 0, 0);
            g.pose().popPose();
            if (c.ativo()) c.alvos().add(new GuiaPaginas.Alvo(null, r.estacao(), seta + 4, y + 4, seta + 19, y + 19));
        }
        // resultado numa casa maior
        g.fill(sai - 3, y + 15, sai + 21, y + 39, 0xFF8A6A30);
        g.fill(sai - 2, y + 16, sai + 20, y + 38, 0xFFE8D6AE);
        slot(g, r.resultado(), sai, y + 18, c);
    }

    public static Component nomeDoMod(ItemStack s) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(s.getItem());
        String mod = net.neoforged.fml.ModList.get().getModContainerById(id.getNamespace())
                .map(c -> c.getModInfo().getDisplayName()).orElse(id.getNamespace());
        return Component.literal(mod);
    }

    private GuiaReceitas() {
    }
}
