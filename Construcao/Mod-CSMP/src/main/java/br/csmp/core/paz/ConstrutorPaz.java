package br.csmp.core.paz;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * Constroi a Dimensao da Paz por codigo. E um lugar so de dentro, fechado e sombrio, sem nada do lado de fora:
 *
 * <ul>
 *   <li>o <b>saguao</b> (z de 0 a 40): um hotel antigo, com papel de parede vermelho de losangos, rodape de madeira,
 *   forro abobadado com vigas, colunas, tapete xadrez, lustres de velas, arandelas, portas fechadas dos lados e a
 *   entrada (trancada) no fundo. Quem chega aparece no fundo, olhando para a porta do Profeta;</li>
 *   <li>a <b>porta do Profeta</b> (z = 0), 3 x 3, com um postigo na altura dos olhos. O Profeta fica logo atras,
 *   num nicho;</li>
 *   <li>a <b>Biblioteca</b> (z de -1 a -34), a sala de reunioes: estantes do chao ao teto, mezanino com escadas,
 *   lareira, mesa de reunioes, tapete verde, abajures e papeis pelo chao.</li>
 * </ul>
 *
 * <p>Eixos: x para leste, z para o sul. O saguao fica ao sul da porta; a Biblioteca, ao norte.
 */
final class ConstrutorPaz {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int F = Paz.F;
    private static final int PISO = Paz.PISO;

    // Saguao: paredes em |x| = 9, z de 0 (porta do Profeta) a 40 (entrada)
    private static final int SX = 9;
    private static final int SZ = 40;
    /** Vigas e colunas do saguao. */
    private static final int[] SAGUAO_VIGAS = {4, 10, 16, 22, 28, 34};

    // Biblioteca: paredes em |x| = 16, z de -1 a -34, teto em F + 14
    private static final int BX = 16;
    private static final int BZ = -34;
    private static final int BTETO = F + 14;
    /** O mezanino ocupa |x| de 11 a 15, com o piso em F + 5. */
    private static final int MEZ = F + 5;
    private static final int[] BIB_VIGAS = {-4, -10, -16, -22, -28};

    private final ServerLevel nivel;
    private final RandomSource sorte;
    private final List<BlockPos> ajustar = new ArrayList<>();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    private ConstrutorPaz(ServerLevel nivel) {
        this.nivel = nivel;
        this.sorte = RandomSource.create(20261224L);
    }

    /** Constroi (ou reconstroi) tudo. Leva alguns segundos de uma vez so. */
    static void construir(ServerLevel nivel) {
        ConstrutorPaz c = new ConstrutorPaz(nivel);
        c.limpar();
        c.saguao();
        c.biblioteca();
        c.lareira();
        c.mezanino(1);
        c.mezanino(-1);
        c.mesaDeReunioes();
        c.cantosDeLeitura();
        c.papeis();
        c.molduraDaPorta();
        porta(nivel, false);
        c.ajustarFormas();
    }

    // ------------------------------------------------------------------ porta do Profeta (usada tambem em jogo)

    /** O bloco do meio da porta, que guarda o estado e desenha a porta inteira. */
    private static final BlockPos MEIO = new BlockPos(0, F + 1, 0);

    private static PortaProfetaBlock.BE entidade(ServerLevel nivel) {
        BlockState s = nivel.getBlockState(MEIO);
        if (!s.is(br.csmp.core.CsmpRegistro.PORTA_PROFETA.get())) {
            nivel.setBlock(MEIO, br.csmp.core.CsmpRegistro.PORTA_PROFETA.get().defaultBlockState(), Block.UPDATE_ALL);
        }
        return nivel.getBlockEntity(MEIO) instanceof PortaProfetaBlock.BE be ? be : null;
    }

    /**
     * Fecha ou abre a porta do Profeta. O bloco do meio fica sempre (ele desenha a porta, aberta ou fechada); as
     * outras oito casas viram vao solido (fechada) ou ar (aberta).
     */
    static void porta(ServerLevel nivel, boolean aberta) {
        PortaProfetaBlock.BE be = entidade(nivel);
        BlockState meio = nivel.getBlockState(MEIO);
        if (meio.getValue(PortaProfetaBlock.ABERTA) != aberta) {
            nivel.setBlock(MEIO, meio.setValue(PortaProfetaBlock.ABERTA, aberta), Block.UPDATE_ALL);
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        BlockState vao = aberta ? Blocks.AIR.defaultBlockState()
                : br.csmp.core.CsmpRegistro.PORTA_PROFETA_VAO.get().defaultBlockState();
        for (int x = -1; x <= 1; x++) {
            for (int y = F; y <= F + 2; y++) {
                if (x == 0 && y == F + 1) continue;
                nivel.setBlock(p.set(x, y, 0), vao, Block.UPDATE_ALL);
            }
        }
        if (be != null) be.definir(aberta, false);
    }

    static boolean portaAberta(ServerLevel nivel) {
        BlockState s = nivel.getBlockState(MEIO);
        return s.is(br.csmp.core.CsmpRegistro.PORTA_PROFETA.get()) && s.getValue(PortaProfetaBlock.ABERTA);
    }

    /** Corre a placa do postigo (so com a porta fechada). */
    static void postigo(ServerLevel nivel, boolean aberto) {
        if (portaAberta(nivel)) return;
        PortaProfetaBlock.BE be = entidade(nivel);
        if (be != null) be.definir(false, aberto);
    }

    static boolean postigoAberto(ServerLevel nivel) {
        return nivel.getBlockEntity(MEIO) instanceof PortaProfetaBlock.BE be && be.postigo && !be.aberta;
    }

    // ------------------------------------------------------------------ luzes do clima

    /**
     * Luzes invisiveis espalhadas pelo lugar, que o clima acende ou apaga (/csmp paz clima): na sombria ficam
     * apagadas e so as velas, os abajures e a lareira iluminam; na clara tudo fica iluminado por igual.
     */
    private static List<BlockPos> luzesDoClima() {
        List<BlockPos> l = new ArrayList<>();
        for (int z = 4; z <= 37; z += 6) {
            l.add(new BlockPos(-3, F + 5, z));
            l.add(new BlockPos(3, F + 5, z));
        }
        for (int z = -6; z >= -30; z -= 6) {
            for (int x = -8; x <= 8; x += 8) l.add(new BlockPos(x, F + 9, z));
            l.add(new BlockPos(-13, F + 3, z));
            l.add(new BlockPos(13, F + 3, z));
            l.add(new BlockPos(-13, MEZ + 4, z));
            l.add(new BlockPos(13, MEZ + 4, z));
        }
        return l;
    }

    /** Acende as luzes do clima com a forca que o valor (0 a 100) pede. */
    static void aplicarClima(ServerLevel nivel, int clima) {
        int forca = Math.round(Math.max(0, clima - 25) / 75.0F * 14.0F);
        BlockState luz = forca <= 0 ? Blocks.AIR.defaultBlockState()
                : Blocks.LIGHT.defaultBlockState().setValue(BlockStateProperties.LEVEL, forca);
        for (BlockPos p : luzesDoClima()) {
            BlockState agora = nivel.getBlockState(p);
            if ((agora.isAir() || agora.is(Blocks.LIGHT)) && agora != luz) {
                nivel.setBlock(p, luz, Block.UPDATE_ALL);
            }
        }
    }

    // ------------------------------------------------------------------ basico

    private void set(int x, int y, int z, BlockState estado) {
        this.nivel.setBlock(this.cursor.set(x, y, z), estado, FLAGS);
    }

    private void setAjustar(int x, int y, int z, BlockState estado) {
        set(x, y, z, estado);
        this.ajustar.add(new BlockPos(x, y, z));
    }

    private BlockState get(int x, int y, int z) {
        return this.nivel.getBlockState(this.cursor.set(x, y, z));
    }

    private void caixa(int x1, int y1, int z1, int x2, int y2, int z2, BlockState estado) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                    set(x, y, z, estado);
                }
            }
        }
    }

    /** Coloca nos dois lados (x e -x), espelhando para onde o bloco olha. */
    private void espelho(int x, int y, int z, BlockState estado) {
        set(x, y, z, estado);
        set(-x, y, z, espelhar(estado));
    }

    private static BlockState espelhar(BlockState estado) {
        if (estado.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            Direction d = estado.getValue(BlockStateProperties.HORIZONTAL_FACING);
            if (d.getAxis() == Direction.Axis.X) {
                return estado.setValue(BlockStateProperties.HORIZONTAL_FACING, d.getOpposite());
            }
        }
        return estado;
    }

    private static BlockState degrau(Block bloco, Direction lado, boolean deCabeca) {
        return bloco.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, lado)
                .setValue(BlockStateProperties.HALF, deCabeca ? Half.TOP : Half.BOTTOM);
    }

    private static BlockState laje(Block bloco, boolean emCima) {
        return bloco.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, emCima ? SlabType.TOP : SlabType.BOTTOM);
    }

    private static BlockState pilar(Block bloco) {
        return bloco.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
    }

    private static BlockState tora(Block bloco, Direction.Axis eixo) {
        return bloco.defaultBlockState().setValue(BlockStateProperties.AXIS, eixo);
    }

    private static BlockState ar() {
        return Blocks.AIR.defaultBlockState();
    }

    private static BlockState tabua() {
        return Blocks.DARK_OAK_PLANKS.defaultBlockState();
    }

    private static BlockState vela(int quantas) {
        return Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, quantas)
                .setValue(BlockStateProperties.LIT, true);
    }

    private static BlockState cerca() {
        return Blocks.DARK_OAK_FENCE.defaultBlockState();
    }

    /** Apaga tudo o que havia (inclusive a ilha da versao antiga, que ficava em volta). */
    private void limpar() {
        for (int x = -80; x <= 80; x++) {
            for (int z = -90; z <= 65; z++) {
                for (int y = 150; y <= 255; y++) {
                    if (!get(x, y, z).isAir()) {
                        set(x, y, z, ar());
                    }
                }
            }
        }
    }

    private BlockState estante(Direction frente) {
        if (this.sorte.nextFloat() < 0.8F) {
            return Blocks.BOOKSHELF.defaultBlockState();
        }
        BlockState s = Blocks.CHISELED_BOOKSHELF.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, frente);
        for (var vaga : ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES) {
            s = s.setValue(vaga, this.sorte.nextFloat() < 0.6F);
        }
        return s;
    }

    /** Lustre de velas (luz quente e fraca): corrente do teto ate y, cruz de cerca com velas nas pontas. */
    private void lustre(int x, int yTeto, int y, int z, int braco) {
        for (int yy = y + 1; yy < yTeto; yy++) {
            set(x, yy, z, pilar(Blocks.CHAIN));
        }
        setAjustar(x, y, z, cerca());
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int i = 1; i <= braco; i++) {
                setAjustar(x + d.getStepX() * i, y, z + d.getStepZ() * i, cerca());
            }
            set(x + d.getStepX() * braco, y + 1, z + d.getStepZ() * braco, vela(3));
        }
    }

    /** Abajur de chao: haste de cerca e uma lanterna em cima. */
    private void abajur(int x, int y, int z) {
        setAjustar(x, y, z, cerca());
        setAjustar(x, y + 1, z, cerca());
        set(x, y + 2, z, Blocks.LANTERN.defaultBlockState());
    }

    /** Planta podada: vaso decorado com dois blocos de folhas de pinheiro. */
    private void topiaria(int x, int z) {
        set(x, F, z, Blocks.DECORATED_POT.defaultBlockState());
        BlockState folha = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
        set(x, F + 1, z, folha);
        set(x, F + 2, z, folha);
    }

    // ------------------------------------------------------------------ saguao

    /** Altura do forro do saguao: abobada que sobe das paredes para o meio. */
    private static int forroSaguao(int x) {
        int a = Math.abs(x);
        return a >= 7 ? F + 7 : a >= 5 ? F + 8 : F + 9;
    }

    /** Papel de parede de losangos (vermelho com linhas escuras). */
    private static BlockState papel(int h, int y) {
        boolean linha = Math.floorMod(h + y, 4) == 0 || Math.floorMod(h - y, 4) == 0;
        return (linha ? Blocks.NETHER_WART_BLOCK : Blocks.RED_CONCRETE).defaultBlockState();
    }

    /** Uma coluna de parede: rodape, friso, papel e cornija. h e a posicao ao longo da parede (para os losangos). */
    private void parede(int x, int z, int h) {
        set(x, PISO, z, tabua());
        set(x, F, z, tabua());
        set(x, F + 1, z, tabua());
        set(x, F + 2, z, Blocks.STRIPPED_DARK_OAK_WOOD.defaultBlockState());
        for (int y = F + 3; y <= F + 6; y++) {
            set(x, y, z, papel(h, y));
        }
        for (int y = F + 7; y <= F + 10; y++) {
            set(x, y, z, tabua());
        }
    }

    private void saguao() {
        // contrapiso e piso: tabuas escuras nas laterais, claras no meio
        caixa(-SX, PISO - 1, 0, SX, PISO - 1, SZ + 1, Blocks.DEEPSLATE_TILES.defaultBlockState());
        for (int x = -SX + 1; x <= SX - 1; x++) {
            for (int z = 1; z < SZ; z++) {
                set(x, PISO, z, (Math.abs(x) >= 6 ? Blocks.DARK_OAK_PLANKS : Blocks.SPRUCE_PLANKS).defaultBlockState());
            }
        }
        // paredes
        for (int z = 0; z <= SZ; z++) {
            parede(SX, z, z);
            parede(-SX, z, z);
        }
        for (int x = -SX; x <= SX; x++) {
            parede(x, SZ, x);
            parede(x, 0, x);
        }
        // forro abobadado
        for (int x = -SX + 1; x <= SX - 1; x++) {
            int y = forroSaguao(x);
            for (int z = 1; z < SZ; z++) {
                set(x, y, z, Blocks.SPRUCE_PLANKS.defaultBlockState());
                for (int yy = y + 1; yy <= F + 10; yy++) {
                    set(x, yy, z, tabua());
                }
            }
        }
        for (int z = 1; z < SZ; z++) {
            espelho(6, F + 7, z, degrau(Blocks.SPRUCE_STAIRS, Direction.EAST, true));
            espelho(4, F + 8, z, degrau(Blocks.SPRUCE_STAIRS, Direction.EAST, true));
            espelho(8, F + 6, z, degrau(Blocks.DARK_OAK_STAIRS, Direction.EAST, true));
        }
        for (int x = -SX + 1; x <= SX - 1; x++) {
            set(x, F + 6, 1, degrau(Blocks.DARK_OAK_STAIRS, Direction.NORTH, true));
            set(x, F + 6, SZ - 1, degrau(Blocks.DARK_OAK_STAIRS, Direction.SOUTH, true));
        }
        // vigas, pilastras e colunas
        for (int z : SAGUAO_VIGAS) {
            for (int x = -SX + 1; x <= SX - 1; x++) {
                set(x, forroSaguao(x) - 1, z, tora(Blocks.DARK_OAK_LOG, Direction.Axis.X));
            }
            for (int y = F; y <= F + 6; y++) {
                espelho(8, y, z, pilar(Blocks.STRIPPED_DARK_OAK_LOG));
                espelho(6, y, z, pilar(Blocks.STRIPPED_SPRUCE_LOG));
            }
            espelho(6, F, z, tabua());
            espelho(6, F + 6, z, tabua());
        }
        // tapete xadrez no meio, com borda escura
        for (int x = -5; x <= 5; x++) {
            for (int z = 3; z <= SZ - 2; z++) {
                Block tapete;
                if (Math.abs(x) == 5 || z == 3 || z == SZ - 2) {
                    tapete = Blocks.BLACK_CARPET;
                } else if (Math.abs(x) == 2 || Math.floorMod(z - 3, 6) == 0) {
                    tapete = Blocks.BROWN_CARPET;
                } else {
                    tapete = Blocks.RED_CARPET;
                }
                set(x, F, z, tapete.defaultBlockState());
            }
        }
        // lustres de velas
        for (int z : new int[] {7, 19, 31}) {
            lustre(0, F + 9, F + 6, z, 2);
        }
        // arandelas e aparadores nas paredes do lado
        for (int z : new int[] {7, 19, 31, 37}) {
            for (int lado = -1; lado <= 1; lado += 2) {
                setAjustar(8 * lado, F + 2, z, cerca());
                set(8 * lado, F + 3, z, vela(2));
            }
            if (z != 37) {
                espelho(8, F, z, degrau(Blocks.DARK_OAK_STAIRS, Direction.EAST, true));
                espelho(8, F + 1, z, Blocks.POTTED_FERN.defaultBlockState());
            }
        }
        // portas fechadas dos lados (quartos que ninguem abre)
        for (int z : new int[] {13, 25}) {
            portaFechada(SX, z, Direction.WEST);
            portaFechada(-SX, z, Direction.EAST);
        }
        // entrada no fundo (trancada: nao ha lado de fora)
        for (int y = F; y <= F + 3; y++) {
            set(-2, y, SZ, pilar(Blocks.DARK_OAK_LOG));
            set(2, y, SZ, pilar(Blocks.DARK_OAK_LOG));
            for (int x = -1; x <= 1; x++) {
                set(x, y, SZ + 1, Blocks.DEEPSLATE_TILES.defaultBlockState());
            }
        }
        for (int x = -1; x <= 1; x++) {
            set(x, F + 2, SZ, tabua());
            set(x, F + 3, SZ, tabua());
        }
        set(0, F, SZ, pilar(Blocks.STRIPPED_DARK_OAK_LOG));
        set(0, F + 1, SZ, pilar(Blocks.STRIPPED_DARK_OAK_LOG));
        BlockState entrada = Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH)
                .setValue(DoorBlock.OPEN, false);
        set(-1, F, SZ, entrada.setValue(DoorBlock.HINGE, DoorHingeSide.LEFT).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(-1, F + 1, SZ, entrada.setValue(DoorBlock.HINGE, DoorHingeSide.LEFT).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        set(1, F, SZ, entrada.setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(1, F + 1, SZ, entrada.setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        // poltronas e mesinhas perto da entrada; plantas podadas nos cantos
        for (int lado = -1; lado <= 1; lado += 2) {
            int x = 7 * lado;
            Direction costas = lado > 0 ? Direction.EAST : Direction.WEST;
            set(x, F, 33, degrau(Blocks.MANGROVE_STAIRS, costas, false));
            set(x, F, 31 + 5, degrau(Blocks.MANGROVE_STAIRS, costas, false));
            setAjustar(x, F, 35, cerca());
            set(x, F + 1, 35, Blocks.DARK_OAK_PRESSURE_PLATE.defaultBlockState());
            topiaria(7 * lado, 39);
            topiaria(4 * lado, 1);
        }
    }

    /** Porta decorativa fechada numa parede do saguao, com uma parede atras. */
    private void portaFechada(int x, int z, Direction frente) {
        int fora = x + (x > 0 ? 1 : -1);
        for (int y = F; y <= F + 3; y++) {
            set(x, y, z - 1, pilar(Blocks.DARK_OAK_LOG));
            set(x, y, z + 1, pilar(Blocks.DARK_OAK_LOG));
            set(fora, y, z, Blocks.DEEPSLATE_TILES.defaultBlockState());
        }
        set(x, F + 2, z, tabua());
        set(x, F + 3, z, tabua());
        BlockState porta = Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, frente)
                .setValue(DoorBlock.OPEN, false).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT);
        set(x, F, z, porta.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(x, F + 1, z, porta.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    /** Moldura da porta do Profeta, do lado do saguao, e o nicho atras dela (onde ele fica). */
    private void molduraDaPorta() {
        for (int y = F; y <= F + 3; y++) {
            set(-2, y, 0, pilar(Blocks.DARK_OAK_LOG));
            set(2, y, 0, pilar(Blocks.DARK_OAK_LOG));
        }
        for (int x = -1; x <= 1; x++) {
            set(x, F + 3, 0, tabua());
            set(x, F + 4, 1, degrau(Blocks.DARK_OAK_STAIRS, Direction.NORTH, true));
        }
        set(-2, F + 4, 1, degrau(Blocks.DARK_OAK_STAIRS, Direction.NORTH, true));
        set(2, F + 4, 1, degrau(Blocks.DARK_OAK_STAIRS, Direction.NORTH, true));
        // arandelas dos dois lados da porta
        setAjustar(-3, F + 2, 1, cerca());
        setAjustar(3, F + 2, 1, cerca());
        set(-3, F + 3, 1, vela(2));
        set(3, F + 3, 1, vela(2));
        // capacho
        for (int x = -1; x <= 1; x++) {
            set(x, F, 1, Blocks.BROWN_CARPET.defaultBlockState());
            set(x, F, 2, Blocks.BROWN_CARPET.defaultBlockState());
        }
        // o nicho do Profeta (z = -1), aberto para a Biblioteca, com uma luz fraca no rosto dele
        for (int x = -1; x <= 1; x++) {
            for (int y = F; y <= F + 2; y++) {
                set(x, y, -1, ar());
            }
            set(x, PISO, -1, tabua());
        }
        set(0, F + 2, -1, Blocks.LIGHT.defaultBlockState().setValue(BlockStateProperties.LEVEL, 6));
    }

    // ------------------------------------------------------------------ biblioteca

    private void biblioteca() {
        caixa(-BX, PISO - 1, BZ, BX, PISO - 1, -1, Blocks.DEEPSLATE_TILES.defaultBlockState());
        // paredes, piso e teto
        for (int x = -BX; x <= BX; x++) {
            for (int z = BZ; z <= -1; z++) {
                set(x, PISO, z, tabua());
                set(x, BTETO, z, tabua());
                if (Math.abs(x) == BX || z == BZ || z == -1) {
                    for (int y = F; y < BTETO; y++) {
                        set(x, y, z, tabua());
                    }
                }
            }
        }
        // estantes nas paredes do lado: andar de baixo (F a F+4) e de cima (F+6 a F+11), friso entre elas
        for (int z = BZ + 1; z <= -2; z++) {
            for (int lado = -1; lado <= 1; lado += 2) {
                int x = (BX - 1) * lado;
                Direction frente = lado > 0 ? Direction.WEST : Direction.EAST;
                for (int y = F; y <= F + 4; y++) set(x, y, z, estante(frente));
                set(x, F + 5, z, tora(Blocks.DARK_OAK_LOG, Direction.Axis.Z));
                for (int y = F + 6; y <= F + 11; y++) set(x, y, z, estante(frente));
                set(x, F + 12, z, tabua());
                set(x - lado, F + 13, z, degrau(Blocks.DARK_OAK_STAIRS, lado > 0 ? Direction.EAST : Direction.WEST, true));
            }
        }
        // estantes no fundo e na parede da porta
        for (int x = -BX + 1; x <= BX - 1; x++) {
            for (int y = F; y <= F + 11; y++) {
                if (y == F + 5) {
                    set(x, y, BZ + 1, tora(Blocks.DARK_OAK_LOG, Direction.Axis.X));
                    set(x, y, -2, tora(Blocks.DARK_OAK_LOG, Direction.Axis.X));
                } else {
                    set(x, y, BZ + 1, estante(Direction.SOUTH));
                    set(x, y, -2, estante(Direction.NORTH));
                }
            }
            set(x, F + 12, BZ + 1, tabua());
            set(x, F + 12, -2, tabua());
            set(x, F + 13, BZ + 2, degrau(Blocks.DARK_OAK_STAIRS, Direction.NORTH, true));
            set(x, F + 13, -3, degrau(Blocks.DARK_OAK_STAIRS, Direction.SOUTH, true));
        }
        // passagem do nicho do Profeta para a Biblioteca, com moldura
        for (int x = -1; x <= 1; x++) {
            for (int y = F; y <= F + 2; y++) set(x, y, -2, ar());
            set(x, F + 3, -2, tabua());
            set(x, F + 4, -2, tabua());
        }
        for (int y = F; y <= F + 4; y++) {
            set(-2, y, -2, pilar(Blocks.DARK_OAK_LOG));
            set(2, y, -2, pilar(Blocks.DARK_OAK_LOG));
        }
        // vigas do teto
        for (int z : BIB_VIGAS) {
            for (int x = -BX + 1; x <= BX - 1; x++) {
                set(x, BTETO - 1, z, tora(Blocks.DARK_OAK_LOG, Direction.Axis.X));
            }
        }
        // tapete verde com borda marrom
        for (int x = -9; x <= 9; x++) {
            for (int z = -30; z <= -4; z++) {
                boolean borda = Math.abs(x) == 9 || z == -30 || z == -4;
                set(x, F, z, (borda ? Blocks.BROWN_CARPET : Blocks.GREEN_CARPET).defaultBlockState());
            }
        }
        // lustres
        lustre(0, BTETO, F + 8, -7, 2);
        lustre(0, BTETO, F + 8, -18, 3);
        lustre(0, BTETO, F + 8, -26, 2);
    }

    /** Lareira no meio da parede do fundo, com chamine ate o teto. */
    private void lareira() {
        int z = BZ + 1;
        for (int x = -3; x <= 3; x++) {
            for (int y = F; y < BTETO; y++) {
                set(x, y, z, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
            }
            set(x, PISO, z + 1, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
            set(x, PISO, z + 2, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
        }
        for (int x = -1; x <= 1; x++) {
            set(x, F, z, ar());
            set(x, F + 1, z, ar());
            set(x, PISO, z, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
        }
        set(0, F, z, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.SIGNAL_FIRE, false)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
        // consolo com velas e uma caveira
        for (int x = -3; x <= 3; x++) {
            set(x, F + 2, z + 1, degrau(Blocks.DARK_OAK_STAIRS, Direction.NORTH, true));
        }
        set(-3, F + 3, z + 1, vela(3));
        set(3, F + 3, z + 1, vela(3));
        set(-1, F + 3, z + 1, vela(1));
        set(1, F + 3, z + 1, vela(2));
        set(0, F + 3, z + 1, Blocks.SKELETON_SKULL.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 0));
        // duas poltronas de frente para o fogo
        set(-2, F, z + 4, degrau(Blocks.MANGROVE_STAIRS, Direction.SOUTH, false));
        set(2, F, z + 4, degrau(Blocks.MANGROVE_STAIRS, Direction.SOUTH, false));
    }

    /** Mezanino num lado (|x| de 11 a 15), com guarda-corpo, colunas e a escada. */
    private void mezanino(int lado) {
        Direction paraFora = lado > 0 ? Direction.EAST : Direction.WEST;
        for (int x = 11; x <= 15; x++) {
            for (int z = BZ + 2; z <= -3; z++) {
                set(x * lado, MEZ, z, tabua());
            }
        }
        for (int z = BZ + 2; z <= -3; z++) {
            if (z != -13 && z != -14) {
                setAjustar(11 * lado, MEZ + 1, z, cerca());
            }
            set(11 * lado, MEZ - 1, z, degrau(Blocks.DARK_OAK_STAIRS, paraFora.getOpposite(), true));
        }
        for (int z : BIB_VIGAS) {
            for (int y = F; y < BTETO - 1; y++) {
                if (y != MEZ) set(11 * lado, y, z, pilar(Blocks.DARK_OAK_LOG));
            }
        }
        // escada: sobe para o norte junto ao mezanino, de z = -7 (chao) a z = -12, e o patamar em -13 e -14
        for (int i = 0; i <= 5; i++) {
            int z = -7 - i;
            for (int yy = F; yy < F + i; yy++) set(10 * lado, yy, z, tabua());
            set(10 * lado, F + i, z, degrau(Blocks.DARK_OAK_STAIRS, Direction.NORTH, false));
        }
        for (int z = -14; z <= -13; z++) {
            for (int yy = F; yy <= MEZ; yy++) set(10 * lado, yy, z, tabua());
        }
        // leitura la em cima: mesinha com velas, cadeira e um abajur
        set(14 * lado, MEZ + 1, -20, degrau(Blocks.DARK_OAK_STAIRS, paraFora, true));
        set(14 * lado, MEZ + 2, -20, vela(2));
        set(13 * lado, MEZ + 1, -20, degrau(Blocks.MANGROVE_STAIRS, paraFora.getOpposite(), false));
        abajur(14 * lado, MEZ + 1, -28);
    }

    private void mesaDeReunioes() {
        for (int z = -23; z <= -13; z++) {
            for (int x = -1; x <= 1; x++) {
                set(x, F, z, laje(Blocks.DARK_OAK_SLAB, true));
            }
        }
        for (int z = -22; z <= -14; z += 2) {
            set(2, F, z, degrau(Blocks.DARK_OAK_STAIRS, Direction.EAST, false));
            set(-2, F, z, degrau(Blocks.DARK_OAK_STAIRS, Direction.WEST, false));
        }
        set(0, F, -12, degrau(Blocks.DARK_OAK_STAIRS, Direction.SOUTH, false));
        set(0, F, -24, degrau(Blocks.DARK_OAK_STAIRS, Direction.NORTH, false));
        set(0, F + 1, -15, vela(3));
        set(0, F + 1, -18, vela(4));
        set(0, F + 1, -21, vela(3));
        set(1, F + 1, -16, Blocks.WHITE_CARPET.defaultBlockState());
        set(-1, F + 1, -20, Blocks.WHITE_CARPET.defaultBlockState());
        // o atril do Profeta na cabeceira, com um livro
        set(0, F, -26, Blocks.LECTERN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
                .setValue(BlockStateProperties.HAS_BOOK, true));
        if (this.nivel.getBlockEntity(this.cursor.set(0, F, -26)) instanceof LecternBlockEntity atril) {
            atril.setBook(new ItemStack(Items.WRITABLE_BOOK));
        }
    }

    /** Embaixo do mezanino: escrivaninhas com velas e abajures; o resto fica no escuro. */
    private void cantosDeLeitura() {
        for (int lado = -1; lado <= 1; lado += 2) {
            Direction paraFora = lado > 0 ? Direction.EAST : Direction.WEST;
            for (int z : new int[] {-7, -19, -31}) {
                set(14 * lado, F, z, degrau(Blocks.DARK_OAK_STAIRS, paraFora, true));
                set(14 * lado, F, z + 1, degrau(Blocks.DARK_OAK_STAIRS, paraFora, true));
                set(13 * lado, F, z, degrau(Blocks.SPRUCE_STAIRS, paraFora.getOpposite(), false));
                set(14 * lado, F + 1, z + 1, vela(1));
            }
            abajur(13 * lado, F, -13);
            abajur(13 * lado, F, -25);
        }
        abajur(-7, F, -3);
        abajur(7, F, -3);
    }

    /** Papeis espalhados pelo tapete. */
    private void papeis() {
        for (int i = 0; i < 9; i++) {
            int x = this.sorte.nextInt(17) - 8;
            int z = -5 - this.sorte.nextInt(25);
            if (get(x, F, z).is(Blocks.GREEN_CARPET)) {
                set(x, F, z, Blocks.WHITE_CARPET.defaultBlockState());
            }
        }
    }

    // ------------------------------------------------------------------ acabamento

    /** Cercas, grades e degraus se ligam aos vizinhos depois de tudo colocado. */
    private void ajustarFormas() {
        for (BlockPos p : this.ajustar) {
            BlockState antes = this.nivel.getBlockState(p);
            BlockState depois = Block.updateFromNeighbourShapes(antes, this.nivel, p);
            if (depois != antes) {
                this.nivel.setBlock(p, depois, FLAGS);
            }
        }
    }
}
