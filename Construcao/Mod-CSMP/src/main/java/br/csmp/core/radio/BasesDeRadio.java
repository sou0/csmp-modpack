package br.csmp.core.radio;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Onde esta cada Base de Radio e em que frequencia ela opera (em decimos de MHz: 1015 = 101,5 MHz). Salvo no mundo.
 * Os antigos Marcos da Pureza viraram bases: os que estavam registrados entram aqui na primeira leitura.
 */
public final class BasesDeRadio extends SavedData {
    private static final String ARQUIVO = "csmp_bases_de_radio";

    public record Base(ResourceKey<Level> dimensao, BlockPos pos, int freq) {
    }

    private final Map<String, Base> bases = new LinkedHashMap<>();
    private boolean importouMarcos;

    public static BasesDeRadio de(MinecraftServer servidor) {
        BasesDeRadio dados = servidor.overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(BasesDeRadio::new, BasesDeRadio::ler, null), ARQUIVO);
        if (!dados.importouMarcos) {
            dados.importouMarcos = true;
            for (var marco : br.csmp.core.mundo.MarcosPureza.de(servidor).todos().values()) {
                dados.bases.putIfAbsent(chave(marco.dimensao(), marco.pos()),
                        new Base(marco.dimensao(), marco.pos(), Frequencia.PADRAO));
            }
            dados.setDirty();
        }
        return dados;
    }

    static String chave(ResourceKey<Level> dimensao, BlockPos pos) {
        return dimensao.location() + "|" + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
    }

    public List<Base> todas() {
        return new ArrayList<>(bases.values());
    }

    /** Quantas bases operam nesta frequencia. */
    public int quantasNa(int freq) {
        return (int) bases.values().stream().filter(b -> b.freq() == freq).count();
    }

    public int freqEm(ResourceKey<Level> dimensao, BlockPos pos) {
        Base b = bases.get(chave(dimensao, pos));
        return b == null ? Frequencia.PADRAO : b.freq();
    }

    public void definir(ResourceKey<Level> dimensao, BlockPos pos, int freq) {
        bases.put(chave(dimensao, pos), new Base(dimensao, pos.immutable(), Frequencia.limitar(freq)));
        setDirty();
    }

    public void tirar(ResourceKey<Level> dimensao, BlockPos pos) {
        if (bases.remove(chave(dimensao, pos)) != null) {
            setDirty();
        }
    }

    private static BasesDeRadio ler(CompoundTag tag, HolderLookup.Provider registros) {
        BasesDeRadio dados = new BasesDeRadio();
        dados.importouMarcos = tag.getBoolean("importou_marcos");
        ListTag lista = tag.getList("bases", Tag.TAG_COMPOUND);
        for (int i = 0; i < lista.size(); i++) {
            CompoundTag item = lista.getCompound(i);
            ResourceLocation dim = ResourceLocation.tryParse(item.getString("dimensao"));
            if (dim == null) {
                continue;
            }
            ResourceKey<Level> chaveDim = ResourceKey.create(Registries.DIMENSION, dim);
            BlockPos pos = new BlockPos(item.getInt("x"), item.getInt("y"), item.getInt("z"));
            dados.bases.put(chave(chaveDim, pos), new Base(chaveDim, pos, Frequencia.limitar(item.getInt("freq"))));
        }
        return dados;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
        ListTag lista = new ListTag();
        for (Base b : bases.values()) {
            CompoundTag item = new CompoundTag();
            item.putString("dimensao", b.dimensao().location().toString());
            item.putInt("x", b.pos().getX());
            item.putInt("y", b.pos().getY());
            item.putInt("z", b.pos().getZ());
            item.putInt("freq", b.freq());
            lista.add(item);
        }
        tag.put("bases", lista);
        tag.putBoolean("importou_marcos", importouMarcos);
        return tag;
    }
}
