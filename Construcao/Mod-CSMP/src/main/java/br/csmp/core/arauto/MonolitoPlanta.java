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
 *   - um estrado redondo de ardosia em tres degraus, com um anel de runas (ardosia cinzelada) e um altar no meio,
 *     com o catalisador de sculk no centro;
 *   - um arco ogival enorme (~21 blocos) de tijolos de ardosia, faixas polidas, base cinzelada com ardosia reforcada,
 *     coberto de sculk que escorre do alto;
 *   - costelas de osso que saem do arco e descem ate o chao, na frente e atras, como uma caixa toracica em volta do
 *     altar (uma delas quebrada);
 *   - correntes descendo do alto do arco ate em cima do Nucleo;
 *   - postes com lanternas das almas no anel de fora;
 *   - trilhas de veias de sculk saindo do Monolito pelo chao, as pistas para quem procura.
 * </pre>
 * Coordenadas locais: x atravessa o arco, z e o caminho que passa por baixo dele (z+ e para onde o admin olhava),
 * y = 0 e o chao (a camada onde o admin pisava).
 */
final class MonolitoPlanta {
    static final double NUCLEO_Y = 6.6D;
    private static final int RAIO = 10;
    private static final double VAO = 7.0D;      // os pilares ficam em x = -7 e +7
    private static final double NASCENTE = 8.0D; // altura em que o pilar vira arco
    private static final double RAIO_ARCO = 14.0D;
    private static final double TOPO = NASCENTE + Math.sqrt(RAIO_ARCO * RAIO_ARCO - VAO * VAO); // ~20,1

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
        correntes();
        postes();
        veias();
        trilhas();
        return this;
    }

    /** Abre espaco: tudo que nao e ar dentro do cilindro vira ar (arvores, grama alta, terreno). */
    private void limpar() {
        for (int ly = 1; ly <= 24; ly++) {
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

    private BlockState pisoDesgastado(int lx, int ly, int lz) {
        double n = ruido(lx, ly, lz, 2.5D) + (rnd.nextDouble() - 0.5D) * 0.25D;
        if (n < 0.33D) {
            return Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState();
        } else if (n < 0.7D) {
            return Blocks.DEEPSLATE_TILES.defaultBlockState();
        }
        return Blocks.POLISHED_DEEPSLATE.defaultBlockState();
    }

    /** Quanto sculk ha aqui: muito perto do altar e no pe do arco, pouco longe. */
    private boolean sculk(int lx, int ly, int lz, double base) {
        return ruido(lx + 100, ly, lz, 3.0D) * 0.7D + base > 0.78D;
    }

    private void estrado() {
        for (int lx = -RAIO; lx <= RAIO; lx++) {
            for (int lz = -RAIO; lz <= RAIO; lz++) {
                double r = Math.sqrt(lx * lx + lz * lz);
                double ang = Math.atan2(lz, lx);
                // degrau 0: o chao inteiro, com borda polida e o anel de runas
                if (r <= RAIO + 0.5D) {
                    BlockState b;
                    if (r > RAIO - 0.5D) {
                        b = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
                    } else if (r > 8.0D && r <= 9.0D) {
                        int setor = (int) Math.floor((ang + Math.PI) / (Math.PI * 2) * 32);
                        b = (setor % 2 == 0) ? Blocks.CHISELED_DEEPSLATE.defaultBlockState()
                                : Blocks.POLISHED_DEEPSLATE.defaultBlockState();
                    } else {
                        b = pisoDesgastado(lx, 0, lz);
                    }
                    if (r <= 8.0D && sculk(lx, 0, lz, (1.0D - r / 9.0D) * 0.55D)) {
                        b = Blocks.SCULK.defaultBlockState();
                    }
                    por(lx, 0, lz, b);
                }
                // degrau 1
                if (r <= 6.5D) {
                    BlockState b = r > 5.5D
                            ? Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM)
                            : (r > 4.6D && r <= 5.5D ? Blocks.DEEPSLATE_BRICKS.defaultBlockState() : pisoDesgastado(lx, 1, lz));
                    if (r <= 5.5D && sculk(lx, 1, lz, (1.0D - r / 7.0D) * 0.6D)) {
                        b = Blocks.SCULK.defaultBlockState();
                    }
                    por(lx, 1, lz, b);
                }
                // degrau 2: o altar
                if (r <= 3.5D) {
                    BlockState b = r > 2.5D
                            ? Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM)
                            : (r > 1.5D ? Blocks.CHISELED_DEEPSLATE.defaultBlockState() : Blocks.SCULK.defaultBlockState());
                    if (lx == 0 && lz == 0) {
                        b = Blocks.SCULK_CATALYST.defaultBlockState();
                    }
                    por(lx, 2, lz, b);
                }
            }
        }
    }

    /** Distancia de (x, y) ate a linha central do arco, e quanto do arco ja subiu (0 no pe, 1 no topo). */
    private static double[] distanciaArco(double x, double y) {
        double ax = Math.abs(x);
        double melhor;
        double s;
        // pilar reto
        double dy = y < 1 ? 1 - y : (y > NASCENTE ? y - NASCENTE : 0);
        melhor = Math.sqrt((ax - VAO) * (ax - VAO) + dy * dy);
        s = Mth.clamp((y - 1) / (TOPO - 1), 0, 1);
        // arco: centro no pe do outro lado
        double cx = -VAO; // para o lado x>0 (ax), o centro fica em -VAO
        double vx = ax - cx, vy = y - NASCENTE;
        double ang = Math.atan2(vy, vx);
        double angTopo = Math.atan2(TOPO - NASCENTE, VAO - cx - VAO);
        if (ang >= 0 && ang <= angTopo) {
            double d = Math.abs(Math.sqrt(vx * vx + vy * vy) - RAIO_ARCO);
            if (d < melhor) {
                melhor = d;
            }
        } else if (ang > angTopo) {
            double tx = 0, ty = TOPO;
            double d = Math.sqrt((ax - tx) * (ax - tx) + (y - ty) * (y - ty));
            melhor = Math.min(melhor, d);
        }
        return new double[] {melhor, s};
    }

    private void arco() {
        double topoFaixa = TOPO;
        for (int lx = -12; lx <= 12; lx++) {
            for (int ly = 1; ly <= (int) TOPO + 3; ly++) {
                double[] da = distanciaArco(lx, ly);
                double d = da[0], s = da[1];
                double espessura = Mth.lerp(s, 1.75D, 1.05D) + (ruido(lx, ly, 0, 4) - 0.5D) * 0.35D;
                double profundidade = Mth.lerp(s, 1.6D, 1.0D);
                boolean pe = ly <= 2;
                if (pe) {
                    espessura += 1.0D;
                    profundidade += 1.0D;
                }
                if (d > espessura) {
                    continue;
                }
                int pz = (int) Math.floor(profundidade + 0.5D);
                for (int lz = -pz; lz <= pz; lz++) {
                    BlockState b;
                    boolean casca = d > espessura - 1.0D || Math.abs(lz) == pz;
                    double n = ruido(lx, ly, lz, 2.0D);
                    if (pe) {
                        b = (Math.abs(lz) == pz && (Math.abs(lx) == 9 || Math.abs(lx) == 5))
                                ? Blocks.REINFORCED_DEEPSLATE.defaultBlockState()
                                : Blocks.CHISELED_DEEPSLATE.defaultBlockState();
                        if (ly == 2 && d > espessura - 1.0D && Math.abs(lz) < pz) {
                            b = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
                        }
                    } else if (ly % 4 == 3 && Math.abs(lx) >= 5) {
                        b = Blocks.POLISHED_DEEPSLATE.defaultBlockState(); // faixas no pilar
                    } else if (Math.abs(ly - NASCENTE) < 0.6D && Math.abs(lx) >= 5) {
                        b = Blocks.CHISELED_DEEPSLATE.defaultBlockState();
                    } else if (n < 0.3D) {
                        b = Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
                    } else if (n > 0.82D) {
                        b = Blocks.DEEPSLATE_TILES.defaultBlockState();
                    } else {
                        b = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
                    }
                    // pedra-chave no topo
                    if (ly >= (int) topoFaixa - 1 && Math.abs(lx) <= 1) {
                        b = (lx == 0 && lz == 0) ? Blocks.SCULK_CATALYST.defaultBlockState()
                                : Blocks.CHISELED_DEEPSLATE.defaultBlockState();
                    }
                    // o sculk: sobe do pe e escorre do topo
                    if (casca && b.getBlock() != Blocks.SCULK_CATALYST && b.getBlock() != Blocks.REINFORCED_DEEPSLATE) {
                        double escorre = Math.max(0, 1.0D - Math.abs(lx) / 6.0D) * (ly / TOPO) * 0.55D;
                        double sobe = Math.max(0, 1.0D - ly / 9.0D) * 0.45D;
                        double faixa = ruido(lx * 3.0D, ly * 0.35D, lz, 1.5D) > 0.72D ? 0.25D : 0.0D;
                        if (ruido(lx, ly + 50, lz, 2.2D) * 0.6D + escorre + sobe + faixa > 0.74D) {
                            b = Blocks.SCULK.defaultBlockState();
                        }
                    }
                    por(lx, ly, lz, b);
                }
            }
        }
    }

    /**
     * Costelas de osso: nascem do chao em volta do estrado e sobem curvando para dentro, como as costelas de um bicho
     * enorme enterrado, com as pontas viradas para o Nucleo. Ficam fora do caminho (frente e tras) e dos pilares.
     */
    private void costelas() {
        double[] angulos = {32, 58, 122, 148, 212, 238, 302, 328};
        int quebrada = rnd.nextInt(angulos.length);
        for (int i = 0; i < angulos.length; i++) {
            double a = Math.toRadians(angulos[i] + (rnd.nextDouble() - 0.5D) * 6.0D);
            double cx = Math.cos(a), cz = Math.sin(a);
            double alto = 11.0D + rnd.nextDouble() * 2.5D;
            double x0 = cx * 10.2D, z0 = cz * 10.2D;
            double x1 = cx * 12.0D, z1 = cz * 12.0D;
            double x2 = cx * 6.8D, z2 = cz * 6.8D;
            curva(x0, 0.5D, z0, x1, alto * 0.75D, z1, x2, alto, z2, i == quebrada);
        }
    }

    private static double xDoArco(double y) {
        if (y <= NASCENTE) {
            return VAO;
        }
        double vy = y - NASCENTE;
        return Math.sqrt(Math.max(0, RAIO_ARCO * RAIO_ARCO - vy * vy)) - VAO;
    }

    private void curva(double x0, double y0, double z0, double x1, double y1, double z1, double x2, double y2, double z2,
                       boolean quebrada) {
        int passos = 90;
        double fim = quebrada ? 0.55D : 1.0D;
        for (int k = 0; k <= passos; k++) {
            double t = k / (double) passos * fim;
            double a = (1 - t) * (1 - t), b = 2 * (1 - t) * t, c = t * t;
            double x = a * x0 + b * x1 + c * x2, y = a * y0 + b * y1 + c * y2, z = a * z0 + b * z1 + c * z2;
            double tx = 2 * (1 - t) * (x1 - x0) + 2 * t * (x2 - x1);
            double ty = 2 * (1 - t) * (y1 - y0) + 2 * t * (y2 - y1);
            double tz = 2 * (1 - t) * (z1 - z0) + 2 * t * (z2 - z1);
            BlockState osso = Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, eixo(tx, ty, tz));
            double grossura = Mth.lerp(t / fim, 1.0D, 0.4D);
            for (int ox = -1; ox <= 1; ox++) {
                for (int oy = -1; oy <= 1; oy++) {
                    for (int oz = -1; oz <= 1; oz++) {
                        double px = x + ox * 0.5D, py = y + oy * 0.5D, pz = z + oz * 0.5D;
                        if (ox * ox + oy * oy + oz * oz <= (grossura > 0.75D ? 1 : 0)) {
                            int bx = (int) Math.floor(px + 0.5D), by = (int) Math.floor(py + 0.5D), bz = (int) Math.floor(pz + 0.5D);
                            if (by >= 1 && !tem(bx, by, bz)) {
                                por(bx, by, bz, osso);
                            }
                        }
                    }
                }
            }
        }
        if (quebrada) {
            // o pedaco que caiu, deitado no chao
            int bx = (int) Math.round(x0 * 0.8D), bz = (int) Math.round(z0 * 0.8D);
            for (int i = 0; i < 3; i++) {
                if (!tem(bx + i, 1, bz)) {
                    por(bx + i, 1, bz, Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, eixo(1, 0, 0)));
                }
            }
        }
    }

    /** Correntes do alto do arco ate em cima do Nucleo. */
    private void correntes() {
        int topo = (int) TOPO - 2;
        for (int ly = topo; ly >= (int) NUCLEO_Y + 2; ly--) {
            if (!tem(0, ly, 0)) {
                por(0, ly, 0, Blocks.CHAIN.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y));
            }
        }
        for (int lado = -1; lado <= 1; lado += 2) {
            for (int ly = topo - 2; ly >= (int) NUCLEO_Y + 4; ly--) {
                if (!tem(lado * 2, ly, 0)) {
                    por(lado * 2, ly, 0, Blocks.CHAIN.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y));
                }
            }
        }
    }

    /** Postes com lanternas das almas no anel de fora, longe dos pilares e do caminho. */
    private void postes() {
        for (int k = 0; k < 8; k++) {
            double ang = Math.PI / 8 + k * Math.PI / 4;
            int lx = (int) Math.round(Math.cos(ang) * 9.4D);
            int lz = (int) Math.round(Math.sin(ang) * 9.4D);
            if (tem(lx, 1, lz)) {
                continue;
            }
            boolean caido = rnd.nextInt(5) == 0;
            por(lx, 1, lz, Blocks.DEEPSLATE_BRICK_WALL.defaultBlockState());
            if (caido) {
                continue; // um poste sem lanterna, quebrado
            }
            por(lx, 2, lz, Blocks.DEEPSLATE_BRICK_WALL.defaultBlockState());
            por(lx, 3, lz, Blocks.SOUL_LANTERN.defaultBlockState());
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
                if (rnd.nextFloat() > 0.45F) {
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
                    if (vizinho != null && !vizinho.isAir() && vizinho.isSolid()) {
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
