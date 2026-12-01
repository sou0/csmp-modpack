package br.csmp.core.mundo;

import br.csmp.core.CsmpRegistro;
import br.csmp.core.santuario.EstatuaFeature;
import com.mojang.serialization.Codec;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Detalhes da Floresta das Betulas Indoceis, um chunk por vez. Roda so dentro do bioma (que ja nasce de verdade,
 * com as betulas, pelo {@link BosquePintura}): poe os olhos nos troncos, monta o cemiterio com a estatua no chunk do
 * centro e esconde minidungeons com uma peca rachada.
 */
public class BosqueFeature extends Feature<NoneFeatureConfiguration> {

    public BosqueFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> contexto) {
        WorldGenLevel nivel = contexto.level();
        ChunkPos chunk = new ChunkPos(contexto.origin());
        int meioX = chunk.getMinBlockX() + 8;
        int meioZ = chunk.getMinBlockZ() + 8;
        int[] centro = Bosques.maisPerto(nivel.getLevel(), meioX, meioZ);
        if (centro == null || Bosques.distanciaDaBorda(centro, meioX, meioZ) > 24.0D) {
            return false;
        }
        RandomSource aleatorio = contexto.random();
        colocarOlhos(nivel, chunk, centro, aleatorio);
        boolean ehCentro = chunk.getMinBlockX() + 8 == centro[0] && chunk.getMinBlockZ() + 8 == centro[1];
        if (ehCentro) {
            int y = EstatuaFeature.encontrarChao(nivel, centro[0], centro[1]);
            EstatuaFeature.construir(nivel, new BlockPos(centro[0], y, centro[1]), false);
        } else if (Bosques.distanciaDaBorda(centro, meioX, meioZ) < -30.0D && Math.floorMod(chunk.toLong() * 0x9E3779B97F4A7C15L >>> 20, 6L) == 0L) {
            masmorra(nivel, meioX, meioZ);
        }
        return true;
    }

    private static boolean dentro(int[] centro, int x, int z) {
        return Bosques.distanciaDaBorda(centro, x, z) <= 0.0D;
    }

    private static final ResourceLocation VIGIA = ResourceLocation.fromNamespaceAndPath("olho_betula", "vigia_da_betula");
    private static final ResourceLocation OLHO_SIMPLES = ResourceLocation.fromNamespaceAndPath("olho_betula", "olho_de_betula");
    /** Quantos desenhos de olhos o Vigia da Betula tem (EyePose.LAYOUTS do mod olho_betula). */
    private static final int DESENHOS_DO_VIGIA = 17;

    /**
     * Poe olhos em alguns troncos de betula (de 1 a 4 blocos acima do chao). Com o mod Olho de Betula (do pessoal do
     * lider) usa os olhos dele, grudados do lado do tronco e olhando para fora; sem ele, troca o tronco pelo nosso.
     */
    private static void colocarOlhos(WorldGenLevel nivel, ChunkPos chunk, int[] centro, RandomSource r) {
        Block vigia = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(VIGIA).orElse(null);
        BlockState nosso = CsmpRegistro.BETULA_OLHO.get().defaultBlockState();
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = chunk.getMinBlockX() + dx;
                int z = chunk.getMinBlockZ() + dz;
                if (!dentro(centro, x, z)) {
                    continue;
                }
                int base = baseDoTronco(nivel, x, z);
                if (base == Integer.MIN_VALUE || r.nextInt(10) == 0) {
                    continue; // sem tronco aqui, ou esta arvore fica sem olhos (9 em cada 10 tem)
                }
                int olhos = 2 + r.nextInt(4);
                for (int o = 0; o < olhos; o++) {
                // olhos na parte de baixo do tronco (a altura dos olhos de quem passa): 1 a 6 blocos, mais perto do chao
                BlockPos pos = new BlockPos(x, base + 1 + Math.min(r.nextInt(6), r.nextInt(6)), z);
                if (!nivel.getBlockState(pos).is(Blocks.BIRCH_LOG)) {
                    continue;
                }
                if (vigia == null) {
                    nivel.setBlock(pos, nosso, 2);
                    nivel.scheduleTick(pos, CsmpRegistro.BETULA_OLHO.get(), 20 + r.nextInt(40));
                    continue;
                }
                // tenta os 4 lados, comecando por um sorteado, ate achar ar para o olho
                net.minecraft.core.Direction lado = net.minecraft.core.Direction.Plane.HORIZONTAL.getRandomDirection(r);
                for (int t = 0; t < 4 && !nivel.getBlockState(pos.relative(lado)).isAir(); t++) {
                    lado = lado.getClockWise();
                }
                BlockPos fora = pos.relative(lado);
                if (!nivel.getBlockState(fora).isAir()) {
                    continue;
                }
                // so o Vigia da Betula (o olho preto); o "olho de betula" comum nao entra na floresta
                boolean ehVigia = true;
                Block bloco = vigia;
                BlockState estado = bloco.defaultBlockState();
                if (estado.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)) {
                    estado = estado.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, lado);
                }
                nivel.setBlock(fora, estado, 2);
                if (ehVigia) {
                    // o desenho do vigia normalmente e sorteado quando o jogador coloca; aqui sorteamos na geracao
                    var be = nivel.getBlockEntity(fora);
                    if (be != null) {
                        CompoundTag dados = be.saveWithFullMetadata(nivel.registryAccess());
                        dados.putInt("Variant", r.nextInt(DESENHOS_DO_VIGIA));
                        be.loadWithComponents(dados, nivel.registryAccess());
                        be.setChanged();
                    }
                }
                }
            }
        }
    }

    /**
     * Base do tronco de betula nesta coluna, ou MIN_VALUE se nao houver. Na geracao, o mapa de altura
     * WORLD_SURFACE_WG ainda nao conta as arvores: ele aponta para o primeiro bloco acima do chao, que e
     * justamente a base do tronco (confere alguns blocos em volta por causa de desniveis).
     */
    private static int baseDoTronco(WorldGenLevel nivel, int x, int z) {
        int h = nivel.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = h - 2; y <= h + 2; y++) {
            p.set(x, y, z);
            if (nivel.getBlockState(p).is(Blocks.BIRCH_LOG) && !nivel.getBlockState(p.below()).is(Blocks.BIRCH_LOG)) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    /**
     * Sala escondida debaixo da floresta: 9x9 com paredes de ardosia, sculk no chao e um bau com uma peca rachada.
     * Em cima, na superficie, fica uma marca de sculk para quem souber procurar.
     */
    private static void masmorra(WorldGenLevel nivel, int cx, int cz) {
        int superficie = nivel.getHeight(Heightmap.Types.WORLD_SURFACE_WG, cx, cz);
        int y = Math.max(nivel.getMinBuildHeight() + 12, Math.min(superficie - 14, 40));
        Random r = new Random(((long) cx << 32) ^ cz);
        BlockState parede = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                for (int dy = 0; dy <= 5; dy++) {
                    boolean casca = Math.abs(dx) == 5 || Math.abs(dz) == 5 || dy == 0 || dy == 5;
                    BlockPos pos = new BlockPos(cx + dx, y + dy, cz + dz);
                    nivel.setBlock(pos, casca ? (r.nextInt(5) == 0 ? Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState() : parede)
                            : Blocks.AIR.defaultBlockState(), 2);
                }
                if (Math.abs(dx) < 5 && Math.abs(dz) < 5 && r.nextInt(3) == 0) {
                    nivel.setBlock(new BlockPos(cx + dx, y + 1, cz + dz), Blocks.SCULK.defaultBlockState(), 2);
                }
            }
        }
        BlockPos bau = new BlockPos(cx, y + 1, cz);
        nivel.setBlock(bau, Blocks.CHEST.defaultBlockState(), 2);
        CompoundTag dados = new CompoundTag();
        dados.putString("id", "minecraft:chest");
        dados.putInt("x", bau.getX());
        dados.putInt("y", bau.getY());
        dados.putInt("z", bau.getZ());
        ListTag itens = new ListTag();
        CompoundTag peca = new CompoundTag();
        peca.putByte("Slot", (byte) 13);
        peca.putString("id", "csmp:peca_rachada");
        peca.putInt("count", 1);
        itens.add(peca);
        CompoundTag ouro = new CompoundTag();
        ouro.putByte("Slot", (byte) 11);
        ouro.putString("id", "minecraft:gold_ingot");
        ouro.putInt("count", 2 + r.nextInt(4));
        itens.add(ouro);
        dados.put("Items", itens);
        nivel.getChunk(bau).setBlockEntityNbt(dados);
        nivel.setBlock(new BlockPos(cx + 3, y + 1, cz + 3), Blocks.SOUL_LANTERN.defaultBlockState(), 2);
        nivel.setBlock(new BlockPos(cx - 3, y + 1, cz - 3), Blocks.SOUL_LANTERN.defaultBlockState(), 2);
        // marca na superficie
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos topo = new BlockPos(cx + dx, superficie - 1, cz + dz);
                if (nivel.getBlockState(topo).is(BlockTags.DIRT) || nivel.getBlockState(topo).is(Blocks.PODZOL)) {
                    nivel.setBlock(topo, Blocks.SCULK.defaultBlockState(), 2);
                }
            }
        }
    }
}
