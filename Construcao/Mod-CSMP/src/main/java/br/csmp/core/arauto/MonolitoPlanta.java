package br.csmp.core.arauto;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * O desenho de um Monolito, bloco a bloco. Tudo e calculado (nada de arquivo de estrutura), a partir de uma semente:
 * cada Monolito sai com o mesmo esqueleto, mas com o desgaste, o sculk, as costelas e as trilhas diferentes.
 * <pre>
 *   - um estrado redondo de ardosia em degraus, com um anel de runas (ardosia cinzelada e sculk) e um altar no meio,
 *     com o catalisador de sculk no centro;
 *   - um arco ogival enorme moldado em camadas: duas molduras polidas saltadas e, entre elas, um canal de sculk que
 *     corre de um pe ao outro. As bordas da curva sao acertadas com meias lajes;
 *   - contrafortes em degraus, com pinaculos e lanternas das almas; no alto, uma agulha e dois chifres de osso em meia-lua;
 *   - no alto, uma ponte de pedra de um pilar ao outro, com o vao livre embaixo; e nela que fica o altar, com o Nucleo
 *     flutuando em cima. Duas escadarias sobem ate ela, uma pela frente e outra por tras;
 *   - costelas de osso finas, em foice, com a base enterrada no sculk, em volta do altar (uma delas quebrada);
 *   - correntes descendo do alto do arco ate em cima do Nucleo;
 *   - postes com lanternas das almas dos dois lados do caminho;
 *   - trilhas de veias de sculk saindo do Monolito pelo chao, as pistas para quem procura.
 * </pre>
 * Coordenadas locais: x atravessa o arco, z e o caminho que passa por baixo dele (z+ e para onde o admin olhava),
 * y = 0 e o chao (a camada onde o admin pisava).
 */
final class MonolitoPlanta {
    /** Piso da ponte (a camada de blocos em que se anda). */
    static final int PONTE = 13;
    static final double NUCLEO_Y = PONTE + 4.6D;
    /** Altura do Nucleo nos Monolitos erguidos antes da ponte existir. */
    static final double NUCLEO_Y_ANTIGO = 6.6D;
    static final int RAIO = 14;
    private static final double VAO = 7.0D;      // os pilares ficam em x = -7 e +7
    private static final double NASCENTE = 22.0D; // altura em que o pilar vira arco
    private static final double RAIO_ARCO = 14.0D;
    private static final double TOPO = NASCENTE + Math.sqrt(RAIO_ARCO * RAIO_ARCO - VAO * VAO); // ~34,1
    private static final int PICO = (int) TOPO;
    private static final int ALTO = PICO + 11;   // ponta dos chifres

    private final ServerLevel mundo;
    private final BlockPos centro;
    private final Direction frente;
    private final Direction direita;
    private final long semente;
    private final RandomSource rnd;
    /** O que vai em cada posicao do mundo, na ordem em que deve subir. */
    final Map<BlockPos, BlockState> blocos = new LinkedHashMap<>();
    private final Map<BlockPos, Double> altura = new LinkedHashMap<>();

    MonolitoPlanta(ServerLevel mundo, BlockPos centro, Direction frente, long semente) {
        this.mundo = mundo;
        this.centro = centro;
        this.frente = frente;
        this.direita = frente.getClockWise();
        this.semente = semente;
        this.rnd = RandomSource.create(semente);
    }

    // ------------------------------------------------------------------ utilidades

    BlockPos mundo(int lx, int ly, int lz) {
        return centro.offset(direita.getStepX() * lx + frente.getStepX() * lz, ly, direita.getStepZ() * lx + frente.getStepZ() * lz);
    }

    private Direction.Axis eixo(double dx, double dy, double dz) {
        double wx = Math.abs(dx * direita.getStepX() + dz * frente.getStepX());
        double wz = Math.abs(dx * direita.getStepZ() + dz * frente.getStepZ());
        double wy = Math.abs(dy);
        if (wy >= wx && wy >= wz) {
            return Direction.Axis.Y;
        }
        return wx >= wz ? Direction.Axis.X : Direction.Axis.Z;
    }

    private void por(int lx, int ly, int lz, BlockState b) {
        BlockPos p = mundo(lx, ly, lz);
        blocos.put(p, b);
        altura.put(p, (double) ly);
    }

    private boolean tem(int lx, int ly, int lz) {
        BlockState b = blocos.get(mundo(lx, ly, lz));
        return b != null && !b.isAir();
    }

    /** Ruido suave (valor interpolado) de 0 a 1. */
    private double ruido(double x, double y, double z, double escala) {
        x /= escala;
        y /= escala;
        z /= escala;
        int x0 = Mth.floor(x), y0 = Mth.floor(y), z0 = Mth.floor(z);
        double fx = suave(x - x0), fy = suave(y - y0), fz = suave(z - z0);
        double r = 0.0D;
        for (int i = 0; i < 8; i++) {
            int ix = i & 1, iy = (i >> 1) & 1, iz = (i >> 2) & 1;
            double w = (ix == 1 ? fx : 1 - fx) * (iy == 1 ? fy : 1 - fy) * (iz == 1 ? fz : 1 - fz);
            r += w * hash(x0 + ix, y0 + iy, z0 + iz);
        }
        return r;
    }

    private static double suave(double t) {
        return t * t * (3 - 2 * t);
    }

    private double hash(int x, int y, int z) {
        long h = semente ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L);
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }

    // ------------------------------------------------------------------ o desenho

    MonolitoPlanta desenhar() {
        limpar();
        fundacao();
        estrado();
        arco();
        costelas();
        ponte();
        correntes();
        coroa();
        postes();
        escadaria(1);
        escadaria(-1);
        veias();
        trilhas();
        return this;
    }

    /** Abre espaco: tudo que nao e ar dentro do cilindro vira ar (arvores, grama alta, terreno). */
    private void limpar() {
        for (int ly = 1; ly <= ALTO; ly++) {
            for (int lx = -RAIO - 1; lx <= RAIO + 1; lx++) {
                for (int lz = -RAIO - 1; lz <= RAIO + 1; lz++) {
                    double r = Math.sqrt(lx * lx + lz * lz);
                    if (r <= RAIO + 1.5D && !mundo.getBlockState(mundo(lx, ly, lz)).isAir()) {
                        por(lx, ly, lz, Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
    }

    /** Embaixo do estrado: preenche buracos ate o chao firme (no maximo 10 blocos), para nada ficar flutuando. */
    private void fundacao() {
        for (int lx = -RAIO; lx <= RAIO; lx++) {
            for (int lz = -RAIO; lz <= RAIO; lz++) {
                if (Math.sqrt(lx * lx + lz * lz) > RAIO + 0.5D) {
                    continue;
                }
                for (int ly = -1; ly >= -10; ly--) {
                    BlockState atual = mundo.getBlockState(mundo(lx, ly, lz));
                    if (!atual.canBeReplaced() && atual.getFluidState().isEmpty()) {
                        break;
                    }
                    por(lx, ly, lz, ruido(lx, ly, lz, 3) < 0.5D ? Blocks.COBBLED_DEEPSLATE.defaultBlockState()
                            : Blocks.DEEPSLATE.defaultBlockState());
                }
            }
        }
    }

    // atalhos dos blocos que se repetem
    private static final BlockState POLIDA = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
    private static final BlockState CINZELADA = Blocks.CHISELED_DEEPSLATE.defaultBlockState();
    private static final BlockState TIJOLO = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
    private static final BlockState LADRILHO = Blocks.DEEPSLATE_TILES.defaultBlockState();
    private static final BlockState SCULK = Blocks.SCULK.defaultBlockState();
    private static final BlockState MURETA = Blocks.DEEPSLATE_BRICK_WALL.defaultBlockState();
    private static final BlockState LANTERNA = Blocks.SOUL_LANTERN.defaultBlockState();
    private static final BlockState LAJE_POLIDA = Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState();

    private void porSeLivre(int lx, int ly, int lz, BlockState b) {
        if (!tem(lx, ly, lz)) {
            por(lx, ly, lz, b);
        }
    }

    private BlockState pisoDesgastado(int lx, int ly, int lz) {
        double n = ruido(lx, ly, lz, 2.5D) + (rnd.nextDouble() - 0.5D) * 0.2D;
        if (n < 0.27D) {
            return Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState();
        }
        return n < 0.75D ? LADRILHO : POLIDA;
    }

    private BlockState tijolo(int lx, int ly, int lz) {
        double n = ruido(lx, ly, lz, 2.2D);
        if (n < 0.24D) {
            return Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
        }
        return n > 0.8D ? LADRILHO : TIJOLO;
    }

    private boolean sculk(int lx, int ly, int lz, double base) {
        return ruido(lx + 100, ly, lz, 3.0D) * 0.7D + base > 0.75D;
    }

    private void estrado() {
        for (int lx = -RAIO - 1; lx <= RAIO + 1; lx++) {
            for (int lz = -RAIO - 1; lz <= RAIO + 1; lz++) {
                double r = Math.sqrt(lx * lx + lz * lz);
                double ang = Math.atan2(lz, lx);
                // degrau 0: o chao, com meia laje na beirada, o anel de runas e oito raios polidos
                if (r <= RAIO + 0.5D) {
                    BlockState b;
                    if (r > RAIO - 0.5D) {
                        b = LAJE_POLIDA;
                    } else if (r > RAIO - 1.5D) {
                        b = POLIDA;
                    } else if (r > RAIO - 3.5D && r <= RAIO - 2.5D) {
                        b = (int) Math.floor((ang + Math.PI) / (Math.PI * 2) * 64) % 4 == 0 ? SCULK : CINZELADA;
                    } else if (r > 5.0D && Math.abs(Math.sin(ang * 4)) * r < 0.75D) {
                        b = POLIDA;
                    } else {
                        b = pisoDesgastado(lx, 0, lz);
                    }
                    if (r <= 7.5D && sculk(lx, 0, lz, (1.0D - r / 9.0D) * 0.5D)) {
                        b = SCULK;
                    }
                    por(lx, 0, lz, b);
                }
                // degrau 1
                if (r <= 6.5D) {
                    BlockState b = r > 5.5D ? Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState()
                            : (r > 4.5D ? POLIDA : pisoDesgastado(lx, 1, lz));
                    if (r <= 4.5D && sculk(lx, 1, lz, (1.0D - r / 7.0D) * 0.55D)) {
                        b = SCULK;
                    }
                    por(lx, 1, lz, b);
                }
                // degrau 2: o altar
                if (r <= 3.5D) {
                    BlockState b = r > 2.5D ? LAJE_POLIDA : (r > 1.5D ? CINZELADA : SCULK);
                    if (lx == 0 && lz == 0) {
                        b = Blocks.SCULK_CATALYST.defaultBlockState();
                    }
                    por(lx, 2, lz, b);
                }
            }
        }
    }

    // ------------------------------------------------------------------ o arco

    private interface Material {
        BlockState em(int lx, int ly, int lz);
    }

    /** Distancia de (x, y) ate a linha do arco: positiva para fora dele, negativa para dentro do vao. */
    private static double distanciaArco(double x, double y) {
        double ax = Math.abs(x);
        return y <= NASCENTE ? ax - VAO : Math.hypot(ax + VAO, y - NASCENTE) - RAIO_ARCO;
    }

    /** A versao em meia laje de um bloco, para a borda da curva nao ficar em degraus inteiros. */
    private static BlockState meia(BlockState b, boolean embaixo) {
        Block laje = b.is(Blocks.DEEPSLATE_BRICKS) || b.is(Blocks.CRACKED_DEEPSLATE_BRICKS) ? Blocks.DEEPSLATE_BRICK_SLAB
                : b.is(Blocks.POLISHED_DEEPSLATE) || b.is(Blocks.CHISELED_DEEPSLATE) ? Blocks.POLISHED_DEEPSLATE_SLAB
                : Blocks.DEEPSLATE_TILE_SLAB;
        return laje.defaultBlockState().setValue(SlabBlock.TYPE, embaixo ? SlabType.BOTTOM : SlabType.TOP);
    }

    /**
     * Uma fatia do arco em {@code lz}: tudo entre as distancias {@code de} e {@code ate} da linha central (no pe; as
     * folgas {@code deTopo} e {@code ateTopo} sao somadas aos poucos ate o topo, para ele afinar).
     */
    private void camada(int lz, double de, double deTopo, double ate, double ateTopo, Material material) {
        for (int lx = -13; lx <= 13; lx++) {
            for (int ly = 1; ly <= PICO + 3; ly++) {
                double k = (ly - 1) / TOPO;
                double a = de + deTopo * k, b = ate + ateTopo * k;
                double d1 = distanciaArco(lx, ly - 0.25D), d2 = distanciaArco(lx, ly + 0.25D);
                boolean embaixo = d1 >= a && d1 <= b, emCima = d2 >= a && d2 <= b;
                if (!embaixo && !emCima) {
                    continue;
                }
                BlockState m = material.em(lx, ly, lz);
                por(lx, ly, lz, embaixo && emCima || ly <= NASCENTE ? m : meia(m, embaixo));
            }
        }
    }

    private void arco() {
        Material canal = (x, y, z) -> ruido(x, y + 40, z, 2.4D) < 0.3D ? LADRILHO : SCULK;
        Material moldura = (x, y, z) -> y <= NASCENTE && y % 4 == 0 ? CINZELADA : POLIDA;
        for (int lz = -1; lz <= 1; lz++) {
            camada(lz, -1.45D, 0.35D, 1.75D, -0.35D, lz == 0 ? this::tijolo : canal);
        }
        for (int lz = -2; lz <= 2; lz += 4) {
            camada(lz, 0.75D, -0.1D, 1.95D, -0.35D, moldura);
            camada(lz, -1.6D, 0.4D, -0.65D, 0.1D, moldura);
        }
        for (int lado = -1; lado <= 1; lado += 2) {
            pe(lado);
            contraforte(lado);
        }
    }

    /** A base alargada do pilar. */
    private void pe(int lado) {
        for (int i = -3; i <= 3; i++) {
            for (int lz = -3; lz <= 3; lz++) {
                int ai = Math.abs(i), az = Math.abs(lz);
                int lx = lado * 7 + i;
                por(lx, 1, lz, ai == 3 && az == 3 ? Blocks.REINFORCED_DEEPSLATE.defaultBlockState() : POLIDA);
                if (ai <= 2 && !(az == 3 && ai == 2)) {
                    por(lx, 2, lz, CINZELADA);
                }
                if (ai == 2 && az == 2) {
                    por(lx, 3, lz, POLIDA);
                }
            }
        }
    }

    /** Sobe por fora do pilar e recua em degraus; na ponta, um pinaculo com lanterna. */
    private void contraforte(int lado) {
        for (int ly = 1; ly <= 24; ly++) {
            int ate = ly <= 9 ? 11 : ly <= 18 ? 10 : 9;
            for (int x = 9; x <= ate; x++) {
                for (int lz = -1; lz <= 1; lz++) {
                    porSeLivre(lado * x, ly, lz, ly % 5 == 0 ? POLIDA : tijolo(lado * x, ly, lz));
                }
            }
        }
        for (int lz = -1; lz <= 1; lz++) {
            por(lado * 11, 10, lz, LAJE_POLIDA);
            porSeLivre(lado * 10, 19, lz, LAJE_POLIDA);
        }
        pilha(lado * 11, 10, 0, CINZELADA, MURETA, MURETA, LANTERNA);
    }

    private void pilha(int lx, int ly, int lz, BlockState... blocosDaPilha) {
        for (BlockState b : blocosDaPilha) {
            por(lx, ly++, lz, b);
        }
    }

    /** A pedra-chave, a agulha e os dois chifres em meia-lua, que abrem para fora e fecham em cima. */
    private void coroa() {
        for (int ly = PICO - 1; ly <= PICO + 2; ly++) {
            for (int lx = -1; lx <= 1; lx++) {
                for (int lz = -2; lz <= 2; lz++) {
                    if (ly == PICO + 2 && (lx != 0 || Math.abs(lz) > 1)) {
                        continue;
                    }
                    por(lx, ly, lz, lx == 0 && Math.abs(lz) == 2 && ly == PICO ? Blocks.SCULK_CATALYST.defaultBlockState()
                            : lx == 0 || ly == PICO + 1 ? CINZELADA : POLIDA);
                }
            }
        }
        pilha(0, PICO + 3, 0, CINZELADA, MURETA, MURETA, LANTERNA);
        for (int lado = -1; lado <= 1; lado += 2) {
            for (int k = 0; k <= 120; k++) {
                double t = k / 120.0D;
                double a = Math.toRadians(-112 + 168 * t);
                double x = lado * (5.2D + 6.0D * Math.cos(a)), y = PICO + 4.6D + 6.0D * Math.sin(a);
                double dentro = -lado * 0.7D * Math.cos(a);
                BlockState osso = osso(Math.sin(a), Math.cos(a), 0);
                chifre(x, y, 0, osso);
                if (t < 0.62D) {
                    chifre(x + dentro, y, 0, osso);
                }
                if (t < 0.38D) {
                    chifre(x, y, 1, osso);
                    chifre(x, y, -1, osso);
                }
            }
        }
    }

    private void chifre(double x, double y, int lz, BlockState osso) {
        porSeLivre((int) Math.floor(x + 0.5D), (int) Math.floor(y + 0.5D), lz, osso);
    }

    private BlockState osso(double dx, double dy, double dz) {
        return Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, eixo(dx, dy, dz));
    }

    // ------------------------------------------------------------------ costelas, correntes e postes

    /**
     * Costelas de osso em foice: nascem do sculk em volta do estrado, abrem e voltam para dentro, com as pontas viradas
     * para o Nucleo. Ficam fora do caminho (frente e tras) e dos pilares.
     */
    private void costelas() {
        double[] angulos = {30, 52, 128, 150, 210, 232, 308, 330};
        int quebrada = rnd.nextInt(angulos.length);
        for (int i = 0; i < angulos.length; i++) {
            double a = Math.toRadians(angulos[i] + (rnd.nextDouble() - 0.5D) * 4.0D);
            double cx = Math.cos(a), cz = Math.sin(a);
            boolean maior = Math.abs(cz) > 0.65D; // as quatro perto do caminho sao mais altas
            double alto = (maior ? 19.0D : 15.0D) + rnd.nextDouble();
            double ponta = maior ? 8.0D : 9.5D;
            curva(cx * 11.6D, 0.6D, cz * 11.6D, cx * 17.0D, alto * 0.62D, cz * 17.0D, cx * ponta, alto, cz * ponta, i == quebrada);
            int bx = (int) Math.round(cx * 11.6D), bz = (int) Math.round(cz * 11.6D);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) <= 1) {
                        porSeLivre(bx + dx, 1, bz + dz, rnd.nextFloat() < 0.6F ? SCULK : LAJE_POLIDA);
                    }
                }
            }
        }
    }

    private void curva(double x0, double y0, double z0, double x1, double y1, double z1, double x2, double y2, double z2,
                       boolean quebrada) {
        int passos = 90;
        double fim = quebrada ? 0.5D : 1.0D;
        for (int k = 0; k <= passos; k++) {
            double t = k / (double) passos * fim;
            double a = (1 - t) * (1 - t), b = 2 * (1 - t) * t, c = t * t;
            double x = a * x0 + b * x1 + c * x2, y = a * y0 + b * y1 + c * y2, z = a * z0 + b * z1 + c * z2;
            BlockState osso = osso(2 * (1 - t) * (x1 - x0) + 2 * t * (x2 - x1), 2 * (1 - t) * (y1 - y0) + 2 * t * (y2 - y1),
                    2 * (1 - t) * (z1 - z0) + 2 * t * (z2 - z1));
            boolean grossa = t / fim < 0.16D; // so a base tem mais de um bloco
            for (Direction d : Direction.values()) {
                double f = grossa ? 0.5D : 0.0D;
                int bx = (int) Math.floor(x + d.getStepX() * f + 0.5D), by = (int) Math.floor(y + d.getStepY() * f + 0.5D);
                int bz = (int) Math.floor(z + d.getStepZ() * f + 0.5D);
                if (by >= 1) {
                    porSeLivre(bx, by, bz, osso);
                }
            }
        }
        if (quebrada) {
            // o pedaco que caiu, deitado no chao
            int bx = (int) Math.round(x0 * 0.8D), bz = (int) Math.round(z0 * 0.8D);
            for (int i = 0; i < 3; i++) {
                porSeLivre(bx + i, 1, bz, osso(1, 0, 0));
            }
        }
    }

    // ------------------------------------------------------------------ a ponte e as escadarias

    /** Meia largura da ponte em {@code lx}: um disco no meio (o altar), estreita ate os pilares. */
    private static boolean naPonte(int lx, int lz) {
        return Math.abs(lx) <= 6 && Math.abs(lz) <= 2 || Math.hypot(lx, lz) <= 4.3D;
    }

    /** A ponte de um pilar ao outro, com o altar do Nucleo no meio e o vao livre por baixo. */
    private void ponte() {
        for (int lx = -6; lx <= 6; lx++) {
            for (int lz = -4; lz <= 4; lz++) {
                if (!naPonte(lx, lz)) {
                    continue;
                }
                double r = Math.hypot(lx, lz);
                BlockState piso = r <= 1.5D ? SCULK : r <= 2.5D ? CINZELADA : r <= 3.3D ? POLIDA : pisoDesgastado(lx, PONTE, lz);
                if (r > 2.5D && r < 5.0D && sculk(lx, PONTE, lz, 0.3D)) {
                    piso = SCULK;
                }
                porSeLivre(lx, PONTE, lz, lx == 0 && lz == 0 ? Blocks.SCULK_CATALYST.defaultBlockState() : piso);
                // por baixo ela engrossa em arco na direcao dos pilares
                int grossura = 1 + (int) Math.round(Math.pow(Math.abs(lx) / 6.0D, 2.2D) * 4.0D);
                if (Math.abs(lz) <= 1 || r <= 2.9D) {
                    for (int k = 1; k <= grossura; k++) {
                        porSeLivre(lx, PONTE - k, lz, k == grossura && Math.abs(lx) < 4 ? CINZELADA : tijolo(lx, PONTE - k, lz));
                    }
                }
                // mureta na beirada, menos onde as escadarias chegam
                boolean beira = !naPonte(lx, lz + 1) || !naPonte(lx, lz - 1);
                boolean chegada = lz < 0 && lx >= 3 && lx <= 5 || lz > 0 && lx <= -3 && lx >= -5;
                if (beira && !chegada && Math.abs(lx) <= 5) {
                    porSeLivre(lx, PONTE + 1, lz, MURETA);
                }
            }
        }
        for (int lado = -1; lado <= 1; lado += 2) {
            por(lado * 3, PONTE + 2, lado * 3, LANTERNA);
            // dois tentaculos de sculk pendurados embaixo do altar
            for (int k = 2; k <= 4; k++) {
                porSeLivre(lado, PONTE - k, 0, k == 4 ? Blocks.SCULK_CATALYST.defaultBlockState() : SCULK);
            }
        }
    }

    /**
     * Uma escadaria de dois blocos de largura, do chao ate a ponte. {@code lado} 1: sobe pela frente (z negativo), a
     * direita; -1: por tras, do outro lado. Desce ate achar o terreno, se ele for mais baixo que o estrado.
     */
    private void escadaria(int lado) {
        Direction sobe = lado > 0 ? frente : frente.getOpposite();
        BlockState degrau = Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState()
                .setValue(net.minecraft.world.level.block.StairBlock.FACING, sobe);
        for (int k = 0; k <= PONTE + 5; k++) {
            int ly = PONTE - k, lz = -lado * (3 + k);
            boolean acabou = ly < 1;
            for (int i = 3; i <= 4; i++) {
                int lx = lado * i;
                if (acabou) {
                    BlockState chao = mundo.getBlockState(mundo(lx, ly, lz));
                    if (Math.abs(lz) <= RAIO || !chao.canBeReplaced()) {
                        continue;   // ja chegou no chao
                    }
                }
                for (int h = 1; h <= 4; h++) {
                    // passagem livre por cima do degrau
                    BlockPos p = mundo(lx, ly + h, lz);
                    if (tem(lx, ly + h, lz) || !mundo.getBlockState(p).isAir()) {
                        por(lx, ly + h, lz, Blocks.AIR.defaultBlockState());
                    }
                }
                por(lx, ly, lz, degrau);
                // o corpo da escada: um bloco por baixo, e um pilar que desce ate o chao no meio do lance
                boolean pilar = k == 5 || k == 6;
                for (int y = ly - 1; y >= (pilar ? 1 : ly - 1); y--) {
                    if (y >= 1) {
                        porSeLivre(lx, y, lz, pilar && y < ly - 1 && y % 4 == 0 ? CINZELADA : tijolo(lx, y, lz));
                    }
                }
            }
        }
    }

    /** Correntes do alto do arco ate em cima do Nucleo. */
    private void correntes() {
        BlockState corrente = Blocks.CHAIN.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
        for (int lx = -2; lx <= 2; lx += 2) {
            for (int ly = (int) NUCLEO_Y + (lx == 0 ? 2 : 5); ly < PICO - 1; ly++) {
                porSeLivre(lx, ly, 0, corrente);
            }
        }
    }

    /** Quatro postes com lanternas das almas, dos dois lados do caminho. */
    private void postes() {
        for (int lx = -6; lx <= 6; lx += 12) {
            for (int lz = -11; lz <= 11; lz += 22) {
                pilha(lx, 1, lz, CINZELADA, MURETA, MURETA, LANTERNA);
            }
        }
    }

    /** Veias de sculk nas faces expostas perto do sculk. */
    private void veias() {
        List<BlockPos> sculks = new ArrayList<>();
        for (var e : blocos.entrySet()) {
            if (e.getValue().is(Blocks.SCULK)) {
                sculks.add(e.getKey());
            }
        }
        for (BlockPos s : sculks) {
            for (Direction d : Direction.values()) {
                BlockPos v = s.relative(d);
                if (rnd.nextFloat() > 0.3F) {
                    continue;
                }
                BlockState ali = blocos.get(v);
                boolean livre = ali != null ? ali.isAir() : mundo.getBlockState(v).isAir();
                if (!livre) {
                    continue;
                }
                BlockState veia = Blocks.SCULK_VEIN.defaultBlockState();
                boolean algum = false;
                for (Direction f : Direction.values()) {
                    BlockState vizinho = blocos.get(v.relative(f));
                    if (vizinho != null && vizinho.isFaceSturdy(mundo, v.relative(f), f.getOpposite())) {
                        veia = veia.setValue(MultifaceBlock.getFaceProperty(f), true);
                        algum = true;
                    }
                }
                if (algum) {
                    blocos.put(v, veia);
                    altura.put(v, altura.getOrDefault(s, 0.0D) + 0.1D);
                }
            }
        }
    }

    /** As pistas: trilhas de veias de sculk pelo chao, saindo do Monolito. */
    private void trilhas() {
        int quantas = 5 + rnd.nextInt(3);
        for (int i = 0; i < quantas; i++) {
            double ang = (Math.PI * 2 * i) / quantas + (rnd.nextDouble() - 0.5D) * 0.6D;
            double x = Math.cos(ang) * (RAIO + 1.5D), z = Math.sin(ang) * (RAIO + 1.5D);
            int comprimento = 24 + rnd.nextInt(22);
            for (int passo = 0; passo < comprimento; passo++) {
                ang += (rnd.nextDouble() - 0.5D) * 0.5D;
                x += Math.cos(ang);
                z += Math.sin(ang);
                double forca = 1.0D - passo / (double) comprimento;
                marcarChao((int) Math.round(x), (int) Math.round(z), forca, passo);
                if (rnd.nextDouble() < 0.35D * forca) {
                    marcarChao((int) Math.round(x + Math.cos(ang + Math.PI / 2)), (int) Math.round(z + Math.sin(ang + Math.PI / 2)),
                            forca * 0.6D, passo);
                }
            }
        }
    }

    private void marcarChao(int lx, int lz, double forca, int passo) {
        BlockPos topo = mundo(lx, 0, lz);
        int y = mundo.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, topo.getX(), topo.getZ());
        BlockPos acima = new BlockPos(topo.getX(), y, topo.getZ());
        BlockPos chao = acima.below();
        if (Math.abs(y - centro.getY()) > 14 || blocos.containsKey(acima) || blocos.containsKey(chao)) {
            return;
        }
        BlockState c = mundo.getBlockState(chao);
        BlockState a = mundo.getBlockState(acima);
        if (!c.isFaceSturdy(mundo, chao, Direction.UP) || !(a.isAir() || a.canBeReplaced()) || !a.getFluidState().isEmpty()
                || mundo.getBlockEntity(chao) != null) {
            return;
        }
        double h = 30 + passo * 0.01D;
        if (rnd.nextDouble() < 0.28D * forca) {
            blocos.put(chao, Blocks.SCULK.defaultBlockState());
            altura.put(chao, h);
        } else if (rnd.nextDouble() < 0.04D * forca) {
            blocos.put(chao, Blocks.BONE_BLOCK.defaultBlockState()
                    .setValue(RotatedPillarBlock.AXIS, rnd.nextBoolean() ? Direction.Axis.X : Direction.Axis.Z));
            altura.put(chao, h);
        }
        blocos.put(acima, Blocks.SCULK_VEIN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(Direction.DOWN), true));
        altura.put(acima, h);
    }

    /** A ordem de subida: de baixo para cima, com um pouco de bagunca; as trilhas por ultimo. */
    List<BlockPos> ordem() {
        List<BlockPos> lista = new ArrayList<>(blocos.keySet());
        Map<BlockPos, Double> chave = new LinkedHashMap<>();
        for (BlockPos p : lista) {
            chave.put(p, altura.getOrDefault(p, 0.0D) + rnd.nextDouble() * 1.4D);
        }
        lista.sort((a, b) -> Double.compare(chave.get(a), chave.get(b)));
        return lista;
    }
}
