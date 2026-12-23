package br.csmp.core.paz;

import br.csmp.core.CsmpMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/**
 * Dimensao da Paz (csmp:paz): um lugar so de dentro, sombrio, onde mora o Profeta. Um saguao de hotel antigo
 * (papel de parede vermelho, madeira, lustres de velas) termina na porta dele, que tem um postigo; atras dela fica a
 * Biblioteca, a sala de reunioes. Todas as coordenadas do lugar ficam aqui.
 */
public final class Paz {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "paz");
    public static final ResourceKey<Level> DIMENSAO = ResourceKey.create(Registries.DIMENSION, ID);

    /** Sobe quando a construcao muda: o proximo "/csmp paz ir" reconstroi. */
    public static final int VERSAO = 4;

    /** Bloco do piso; quem esta dentro pisa em PISO + 1 (= F). */
    public static final int PISO = 201;
    public static final int F = PISO + 1;

    /** Onde quem chega aparece: no fundo do saguao, olhando para a porta do Profeta. */
    public static final double CHEGADA_X = 0.5D, CHEGADA_Y = F, CHEGADA_Z = 37.5D;
    /** Para onde volta quem passou pela porta sem a confianca do Profeta. */
    public static final double ANTESSALA_X = 0.5D, ANTESSALA_Y = F, ANTESSALA_Z = 6.5D;
    /** O Profeta fica logo atras da porta, com o rosto na altura do postigo. */
    public static final double PROFETA_X = 0.5D, PROFETA_Y = F, PROFETA_Z = -0.5D;
    /** Com a porta aberta ele espera do lado de ca da mesa de reunioes, virado para quem entra. */
    public static final double PROFETA_MESA_Z = -10.5D;
    /** Porta do Profeta: o bloco de baixo, no meio (a porta tem 3 x 3). */
    public static final BlockPos PORTA = new BlockPos(0, F, 0);
    /** O postigo, a portinha na altura dos olhos. */
    public static final BlockPos POSTIGO = new BlockPos(0, F + 1, 0);

    private Paz() {}

    public static boolean eh(Level nivel) {
        return nivel != null && nivel.dimension().equals(DIMENSAO);
    }

    /** Alem da porta do Profeta (a Biblioteca). */
    public static boolean noSalao(double x, double y, double z) {
        return x >= -16.0D && x < 17.0D && z >= -34.0D && z < 0.0D && y >= PISO && y < 240.0D;
    }

    /** A porta do Profeta e a moldura dela, na parede do saguao. */
    public static boolean naPorta(BlockPos pos) {
        return pos.getZ() == 0 && pos.getX() >= -2 && pos.getX() <= 2 && pos.getY() >= F && pos.getY() <= F + 3;
    }
}
