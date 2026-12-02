package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Guarda no mundo onde ficou o centro de cada Floresta das Betulas. O centro e calculado pelo mapa de biomas do
 * gerador, e esse mapa muda quando mods de terreno entram ou saem do pack (aconteceu com o Terralith): sem guardar,
 * a floresta "mudava de lugar" no calculo, mas continuava pintada no lugar antigo. Com isto, o que foi calculado uma
 * vez num mundo fica valendo para sempre nele.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class BosquesSalvos extends SavedData {
    private static final String NOME = "csmp_bosques";
    private static final SavedData.Factory<BosquesSalvos> FABRICA =
            new SavedData.Factory<>(BosquesSalvos::new, BosquesSalvos::ler, null);

    private final Map<Long, int[]> centros = new HashMap<>();

    private static BosquesSalvos ler(CompoundTag tag, HolderLookup.Provider registros) {
        BosquesSalvos d = new BosquesSalvos();
        ListTag lista = tag.getList("centros", Tag.TAG_COMPOUND);
        for (int i = 0; i < lista.size(); i++) {
            CompoundTag c = lista.getCompound(i);
            d.centros.put(c.getLong("celula"), c.getBoolean("sem") ? new int[0] : new int[] {c.getInt("x"), c.getInt("z")});
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
        ListTag lista = new ListTag();
        for (Map.Entry<Long, int[]> e : centros.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("celula", e.getKey());
            if (e.getValue().length == 0) {
                c.putBoolean("sem", true);
            } else {
                c.putInt("x", e.getValue()[0]);
                c.putInt("z", e.getValue()[1]);
            }
            lista.add(c);
        }
        tag.put("centros", lista);
        return tag;
    }

    private static BosquesSalvos de(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(FABRICA, NOME);
    }

    /** Ao abrir o mundo (antes de gerar o spawn): os centros guardados passam a valer. */
    @SubscribeEvent
    public static void aoCarregar(LevelEvent.Load evento) {
        if (evento.getLevel() instanceof ServerLevel nivel && nivel.dimension() == Level.OVERWORLD) {
            Bosques.carregar(nivel.getSeed(), de(nivel).centros);
        }
    }

    /** Ao salvar o mundo: os centros calculados nesta sessao vao para o arquivo. */
    @SubscribeEvent
    public static void aoSalvar(LevelEvent.Save evento) {
        if (evento.getLevel() instanceof ServerLevel nivel && nivel.dimension() == Level.OVERWORLD) {
            BosquesSalvos d = de(nivel);
            int antes = d.centros.size();
            d.centros.putAll(Bosques.calculados(nivel.getSeed()));
            if (d.centros.size() != antes) {
                d.setDirty();
            }
        }
    }
}
