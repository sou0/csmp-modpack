package br.csmp.core.mago;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.util.Set;

/**
 * Para quem não foi liberado com {@code /mago set} (mod csmp-mago), os papéis mágicos (glifos, pergaminhos, fios e
 * páginas do códice) aparecem como "Pergaminho Desconhecido". Só muda o que o jogador LÊ na própria tela: o item
 * continua o mesmo, e o texto não cita magos de propósito.
 */
public final class PergaminhoDesconhecido {
    /** Os mesmos mods que o csmp-mago trava. */
    private static final Set<String> MODS = Set.of("ars_additions", "ars_caelum", "ars_controle", "ars_creo",
            "ars_elemancy", "ars_elemental", "ars_nouveau", "ars_ocultas", "ars_zero", "not_enough_glyphs",
            "occultism");

    /** {@code br.mago.Gate.clientGranted}; null se o csmp-mago não estiver instalado (aí nada é escondido). */
    private static final Field LIBERADO = campoLiberado();

    private PergaminhoDesconhecido() {}

    private static Field campoLiberado() {
        try {
            return Class.forName("br.mago.Gate", false, PergaminhoDesconhecido.class.getClassLoader())
                    .getField("clientGranted");
        } catch (ReflectiveOperationException | LinkageError e) {
            return null;
        }
    }

    public static boolean esconder(ItemStack item) {
        // so na tela do jogador; o servidor (inclusive o interno do mundo local) continua vendo o nome de verdade
        if (LIBERADO == null || item.isEmpty() || !"Render thread".equals(Thread.currentThread().getName())) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item.getItem());
        if (!MODS.contains(id.getNamespace()) || !ehPapel(id.getPath())) {
            return false;
        }
        try {
            return !LIBERADO.getBoolean(null);
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    private static boolean ehPapel(String nome) {
        return nome.startsWith("glyph_") || nome.startsWith("thread_") || nome.endsWith("_parchment")
                || nome.endsWith("_scroll") || nome.endsWith("codex_entry");
    }

    /** Nome dado por um jogador (bigorna) continua valendo: serve para o RP. */
    public static boolean temNomeProprio(ItemStack item) {
        return item.has(DataComponents.CUSTOM_NAME);
    }
}
