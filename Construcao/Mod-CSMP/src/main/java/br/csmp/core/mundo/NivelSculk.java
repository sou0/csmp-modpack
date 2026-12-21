package br.csmp.core.mundo;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * O nivel geral do sculk do caos: quantos blocos por chunk a infeccao esta agora no mundo inteiro. Fica salvo no
 * mundo. Sobe e desce aos poucos atras do que o caos pede, e todo chunk perto de um jogador vai para esse mesmo nivel,
 * mesmo que tenha ficado descarregado enquanto a infeccao andava.
 */
final class NivelSculk extends SavedData {
    private static final String NOME = "csmp_sculk_nivel";
    private static final double SEM_VALOR = -1.0D;
    private double nivel = SEM_VALOR;
    /** As cavernas estao tomadas (caos chegou a 100% e ainda nao caiu para 90%)? */
    private boolean cavernas;

    private static final SavedData.Factory<NivelSculk> FABRICA =
            new SavedData.Factory<>(NivelSculk::new, NivelSculk::carregar, null);

    private static NivelSculk carregar(CompoundTag tag, HolderLookup.Provider registros) {
        NivelSculk dados = new NivelSculk();
        dados.nivel = tag.getDouble("Nivel");
        dados.cavernas = tag.getBoolean("Cavernas");
        return dados;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
        tag.putDouble("Nivel", Math.max(0.0D, this.nivel));
        tag.putBoolean("Cavernas", this.cavernas);
        return tag;
    }

    private static NivelSculk de(MinecraftServer servidor) {
        return servidor.overworld().getDataStorage().computeIfAbsent(FABRICA, NOME);
    }

    /** O nivel agora. Num mundo que ainda nao tinha esse dado, comeca no que o caos pede (nada recua de repente). */
    static double ler(MinecraftServer servidor, int alvo) {
        NivelSculk dados = de(servidor);
        if (dados.nivel < 0.0D) {
            dados.nivel = alvo;
            dados.setDirty();
        }
        return dados.nivel;
    }

    /** Anda em direcao ao que o caos pede, subindo ate `subida` ou descendo ate `queda` blocos. Devolve o nivel novo. */
    static double avancar(MinecraftServer servidor, int alvo, double subida, double queda) {
        double antes = ler(servidor, alvo);
        double depois = antes < alvo ? Math.min(alvo, antes + subida) : Math.max(alvo, antes - queda);
        if (depois != antes) {
            NivelSculk dados = de(servidor);
            dados.nivel = depois;
            dados.setDirty();
        }
        return depois;
    }

    static boolean cavernas(MinecraftServer servidor) {
        return de(servidor).cavernas;
    }

    static void cavernas(MinecraftServer servidor, boolean tomadas) {
        NivelSculk dados = de(servidor);
        dados.cavernas = tomadas;
        dados.setDirty();
    }

    static void zerar(MinecraftServer servidor) {
        NivelSculk dados = de(servidor);
        dados.nivel = 0.0D;
        dados.setDirty();
    }
}
