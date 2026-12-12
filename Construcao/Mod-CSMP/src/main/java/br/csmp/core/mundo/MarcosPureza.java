package br.csmp.core.mundo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Onde esta o Marco da Pureza de cada jogador (um por pessoa: o ultimo colocado e a base dela). Salvo no mundo. */
public final class MarcosPureza extends SavedData {
    private static final String ARQUIVO = "csmp_marcos_pureza";

    public record Marco(String nome, ResourceKey<Level> dimensao, BlockPos pos) {
    }

    private final Map<UUID, Marco> marcos = new LinkedHashMap<>();

    public static MarcosPureza de(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(MarcosPureza::new, MarcosPureza::ler, null), ARQUIVO);
    }

    public Map<UUID, Marco> todos() {
        return marcos;
    }

    public boolean tem(UUID dono) {
        return marcos.containsKey(dono);
    }

    public void registrar(UUID dono, Marco marco) {
        // no mesmo lugar so pode haver um: tira registro antigo de outra pessoa nesse bloco
        marcos.values().removeIf(m -> m.pos().equals(marco.pos()) && m.dimensao() == marco.dimensao());
        marcos.put(dono, marco);
        setDirty();
    }

    public void tirar(ResourceKey<Level> dimensao, BlockPos pos) {
        if (marcos.values().removeIf(m -> m.pos().equals(pos) && m.dimensao() == dimensao)) {
            setDirty();
        }
    }

    private static MarcosPureza ler(CompoundTag tag, HolderLookup.Provider registros) {
        MarcosPureza dados = new MarcosPureza();
        ListTag lista = tag.getList("marcos", Tag.TAG_COMPOUND);
        for (int i = 0; i < lista.size(); i++) {
            CompoundTag item = lista.getCompound(i);
            ResourceLocation dimensao = ResourceLocation.tryParse(item.getString("dimensao"));
            BlockPos pos = NbtUtils.readBlockPos(item, "pos").orElse(null);
            if (dimensao == null || pos == null || !item.hasUUID("dono")) {
                continue;
            }
            dados.marcos.put(item.getUUID("dono"),
                    new Marco(item.getString("nome"), ResourceKey.create(Registries.DIMENSION, dimensao), pos));
        }
        return dados;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
        ListTag lista = new ListTag();
        marcos.forEach((dono, marco) -> {
            CompoundTag item = new CompoundTag();
            item.putUUID("dono", dono);
            item.putString("nome", marco.nome());
            item.putString("dimensao", marco.dimensao().location().toString());
            item.put("pos", NbtUtils.writeBlockPos(marco.pos()));
            lista.add(item);
        });
        tag.put("marcos", lista);
        return tag;
    }
}
