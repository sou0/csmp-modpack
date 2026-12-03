package br.csmp.core.santuario;

import br.csmp.core.CsmpRegistro;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Depois da troca do ritual sobram pedacos de arvore no ar: a troca corta o tronco na altura ou na borda do desenho, e
 * a copa fica para tras. Aqui se acha o que ainda esta preso a um tronco apoiado no chao e se tira o resto, so em volta
 * das colunas trocadas.
 */
final class ArvoresSoltas {
    private static final int ALCANCE = 34;  // ate onde se tira (as raizes vao ate 27)
    private static final int FOLGA = 8;     // o apoio pode estar um pouco fora dessa area
    private static final int ABAIXO = 24;
    private static final int ACIMA = 80;
    private static final int PERTO_DA_TROCA = 6;
    private static final int ALCANCE_DA_FOLHA = 7;

    private ArvoresSoltas() {}

    private static boolean tronco(BlockState s) {
        return s.is(BlockTags.LOGS) || s.is(CsmpRegistro.TRONCO_NEGRO.get()) || s.is(CsmpRegistro.BETULA_OLHO.get());
    }

    private static boolean folha(BlockState s) {
        return s.is(BlockTags.LEAVES) || s.getBlock() instanceof LeavesBlock;
    }

    /** Folha colocada a mao (sebe, enfeite): so cai se tambem nao estiver apoiada em nada. */
    private static boolean folhaColocada(BlockState s) {
        return s.hasProperty(LeavesBlock.PERSISTENT) && s.getValue(LeavesBlock.PERSISTENT);
    }

    private static boolean firme(ServerLevel nivel, BlockPos abaixo) {
        BlockState s = nivel.getBlockState(abaixo);
        return !tronco(s) && !folha(s) && !s.isAir() && !s.canBeReplaced() && s.getFluidState().isEmpty();
    }

    /** Tira troncos e folhas sem apoio em volta de (x, z). colunas = {dx, dz, ...} trocadas. Devolve quantos saiu. */
    static int limpar(ServerLevel nivel, int x, int yBase, int z, List<int[]> colunas) {
        Set<Long> perto = new HashSet<>();
        for (int[] c : colunas) {
            for (int ax = -PERTO_DA_TROCA; ax <= PERTO_DA_TROCA; ax++) {
                for (int az = -PERTO_DA_TROCA; az <= PERTO_DA_TROCA; az++) {
                    perto.add(BlockPos.asLong(x + c[0] + ax, 0, z + c[1] + az));
                }
            }
        }
        int raio = ALCANCE + FOLGA;
        int y0 = Math.max(nivel.getMinBuildHeight() + 1, yBase - ABAIXO);
        int y1 = Math.min(nivel.getMaxBuildHeight() - 1, yBase + ACIMA);
        Set<Long> troncos = new HashSet<>();
        Set<Long> folhas = new HashSet<>();
        ArrayDeque<Long> filaTroncos = new ArrayDeque<>();
        ArrayDeque<Long> filaColocadas = new ArrayDeque<>();
        Set<Long> apoiados = new HashSet<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int dx = -raio; dx <= raio; dx++) {
            for (int dz = -raio; dz <= raio; dz++) {
                if (!nivel.hasChunk((x + dx) >> 4, (z + dz) >> 4)) {
                    continue;
                }
                for (int y = y0; y <= y1; y++) {
                    p.set(x + dx, y, z + dz);
                    BlockState s = nivel.getBlockState(p);
                    if (tronco(s)) {
                        long k = p.asLong();
                        troncos.add(k);
                        // apoiado no chao, ou continuando para fora da area olhada
                        if (Math.abs(dx) == raio || Math.abs(dz) == raio || y == y0 || firme(nivel, q.setWithOffset(p, Direction.DOWN))) {
                            apoiados.add(k);
                            filaTroncos.add(k);
                        }
                    } else if (folha(s)) {
                        long k = p.asLong();
                        folhas.add(k);
                        if (folhaColocada(s) && firme(nivel, q.setWithOffset(p, Direction.DOWN))) {
                            apoiados.add(k);
                            filaColocadas.add(k);
                        }
                    }
                }
            }
        }
        // tronco apoiado segura os troncos encostados, inclusive na diagonal (galhos)
        while (!filaTroncos.isEmpty()) {
            BlockPos a = BlockPos.of(filaTroncos.poll());
            for (int ax = -1; ax <= 1; ax++) {
                for (int ay = -1; ay <= 1; ay++) {
                    for (int az = -1; az <= 1; az++) {
                        long k = q.set(a.getX() + ax, a.getY() + ay, a.getZ() + az).asLong();
                        if (troncos.contains(k) && apoiados.add(k)) {
                            filaTroncos.add(k);
                        }
                    }
                }
            }
        }
        // folha fica se estiver a poucos blocos (por folhas) de um tronco apoiado
        ArrayDeque<Long> fronteira = new ArrayDeque<>(filaColocadas);
        for (long k : apoiados) {
            if (troncos.contains(k)) {
                fronteira.add(k);
            }
        }
        for (int passo = 0; passo < ALCANCE_DA_FOLHA && !fronteira.isEmpty(); passo++) {
            ArrayDeque<Long> proxima = new ArrayDeque<>();
            for (long de : fronteira) {
                BlockPos a = BlockPos.of(de);
                for (Direction d : Direction.values()) {
                    long k = q.setWithOffset(a, d).asLong();
                    if (folhas.contains(k) && apoiados.add(k)) {
                        proxima.add(k);
                    }
                }
            }
            fronteira = proxima;
        }
        int tirados = 0;
        for (Set<Long> grupo : List.of(troncos, folhas)) {
            for (long k : grupo) {
                if (apoiados.contains(k)) {
                    continue;
                }
                BlockPos a = BlockPos.of(k);
                if (Math.abs(a.getX() - x) > ALCANCE || Math.abs(a.getZ() - z) > ALCANCE
                        || !perto.contains(BlockPos.asLong(a.getX(), 0, a.getZ()))) {
                    continue;
                }
                // sem soltar itens: cipos e enfeites presos neles somem junto
                nivel.setBlock(a, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                tirados++;
            }
        }
        return tirados;
    }
}
