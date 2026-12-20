package br.csmp.core.caos;

import java.util.LinkedHashSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Dados extras do Medidor de Caos que o placar (só números inteiros) não guarda:
 *  - a fração do caos, em milésimos (para somar e tirar 0,5, 0,10 ou 0,001 sem perder nada);
 *  - as posições das mudas plantadas por jogadores (só elas diminuem o caos quando viram árvore).
 * Fica salvo no mundo (overworld), então sobrevive a reinícios do servidor.
 */
public final class CaosExtra extends SavedData {
    private static final String NOME = "csmp_caos_extra";
    /** Máximo de mudas lembradas; as mais antigas são esquecidas primeiro. */
    private static final int MAX_MUDAS = 4000;

    /** Milésimos de ponto de caos que ainda não completaram 1 ponto inteiro (0 a 999). */
    int fracao;
    private final LinkedHashSet<String> mudas = new LinkedHashSet<>();

    public static CaosExtra obter(MinecraftServer servidor) {
        return servidor.overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(CaosExtra::new, CaosExtra::carregar, null), NOME);
    }

    private static CaosExtra carregar(CompoundTag tag, HolderLookup.Provider registros) {
        CaosExtra extra = new CaosExtra();
        if (tag.contains("fracaoMilesimos")) {
            extra.fracao = Math.floorMod(tag.getInt("fracaoMilesimos"), 1000);
        } else {
            // mundos salvos antes: a fração era guardada em centésimos
            extra.fracao = Math.floorMod(tag.getInt("fracao"), 100) * 10;
        }
        for (Tag t : tag.getList("mudas", Tag.TAG_STRING)) {
            extra.mudas.add(t.getAsString());
        }
        return extra;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
        tag.putInt("fracaoMilesimos", fracao);
        ListTag lista = new ListTag();
        for (String s : mudas) {
            lista.add(StringTag.valueOf(s));
        }
        tag.put("mudas", lista);
        return tag;
    }

    public int fracaoAtual() {
        return fracao;
    }

    public void definirFracao(int valor) {
        if (valor != fracao) {
            fracao = valor;
            setDirty();
        }
    }

    /** Anota que um jogador plantou uma muda neste lugar. */
    void lembrarMuda(String chave) {
        mudas.remove(chave);
        mudas.add(chave);
        while (mudas.size() > MAX_MUDAS) {
            var primeiro = mudas.iterator();
            primeiro.next();
            primeiro.remove();
        }
        setDirty();
    }

    /** true se a muda daquele lugar foi plantada por jogador (e esquece o registro). */
    boolean consumirMuda(String chave) {
        boolean tinha = mudas.remove(chave);
        if (tinha) {
            setDirty();
        }
        return tinha;
    }

    void esquecerMuda(String chave) {
        if (mudas.remove(chave)) {
            setDirty();
        }
    }
}
