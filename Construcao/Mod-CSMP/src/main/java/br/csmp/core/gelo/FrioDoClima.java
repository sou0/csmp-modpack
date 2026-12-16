package br.csmp.core.gelo;

import com.enzonic.aeronauticswinds.WindsSim;
import com.enzonic.aeronauticswinds.weather.WeatherType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.fml.ModList;

/**
 * O frio que nao vem do bioma: a neve do Create: Atmospherics (que cai tambem onde o bioma nao e de neve) e o chao
 * ja coberto de neve ou o lago congelado em volta.
 */
final class FrioDoClima {
    private static final int RAIO = 6;
    private static final int COLUNAS_PARA_CONTAR = 4;   // de 49: vale ja quando a neve comeca a aparecer
    private static final int ALTURA_PERTO = 8;

    private static boolean falhou;

    private FrioDoClima() {}

    /** O clima do Create: Atmospherics esta fazendo nevar neste ponto? */
    static boolean nevando(ServerLevel nivel, BlockPos pos) {
        if (falhou || !ModList.get().isLoaded("aeronauticswinds")) return false;
        try {
            return Atmosferico.nevando(nivel, pos);
        } catch (LinkageError erro) {   // outra versao do mod: fica so com o clima do jogo
            falhou = true;
            com.mojang.logging.LogUtils.getLogger().warn("CSMP: nao deu para ler o clima do Create: Atmospherics", erro);
            return false;
        }
    }

    /** Temperatura do ar em graus (Create: Atmospherics) ou NaN se o mod nao estiver no pack. */
    static double temperatura(ServerLevel nivel, BlockPos pos) {
        if (falhou || !ModList.get().isLoaded("aeronauticswinds")) return Double.NaN;
        try {
            return Atmosferico.temperatura(nivel, pos);
        } catch (LinkageError erro) {
            falhou = true;
            com.mojang.logging.LogUtils.getLogger().warn("CSMP: nao deu para ler o clima do Create: Atmospherics", erro);
            return Double.NaN;
        }
    }

    /** Neve em camadas ou gelo na superficie em volta (nao conta gelo compactado nem o que ele congela ao andar). */
    static boolean neveNoChao(ServerLevel nivel, BlockPos pos) {
        int achadas = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -RAIO; dx <= RAIO; dx += 2) {
            for (int dz = -RAIO; dz <= RAIO; dz += 2) {
                int x = pos.getX() + dx;
                int z = pos.getZ() + dz;
                if (!nivel.hasChunk(x >> 4, z >> 4)) continue;
                int y = nivel.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                if (Math.abs(y - pos.getY()) > ALTURA_PERTO) continue;
                BlockState estado = nivel.getBlockState(p.set(x, y, z));
                boolean gelado = estado.is(Blocks.SNOW) || estado.is(Blocks.ICE) || estado.is(Blocks.SNOW_BLOCK)
                        || estado.is(Blocks.POWDER_SNOW);
                if (gelado && ++achadas >= COLUNAS_PARA_CONTAR) return true;
            }
        }
        return false;
    }

    /** Separado para as classes do outro mod so serem carregadas quando ele esta no pack. */
    private static final class Atmosferico {
        static double temperatura(ServerLevel nivel, BlockPos pos) {
            WindsSim.Simulation clima = WindsSim.getOrNull(nivel);
            return clima == null ? Double.NaN : clima.temperatureC(nivel, pos.getX(), pos.getY(), pos.getZ());
        }

        static boolean nevando(ServerLevel nivel, BlockPos pos) {
            WindsSim.Simulation clima = WindsSim.getOrNull(nivel);
            if (clima == null) return false;
            WeatherType tempo = clima.weatherAt(nivel, pos.getX(), pos.getZ());
            if (tempo == null) return false;
            return switch (tempo) {
                case SNOW, BLIZZARD, ICE_STORM, DEEP_FREEZE -> true;
                default -> tempo.precipitates()
                        && clima.temperatureC(nivel, pos.getX(), pos.getY(), pos.getZ()) <= 0.0;
            };
        }
    }
}
