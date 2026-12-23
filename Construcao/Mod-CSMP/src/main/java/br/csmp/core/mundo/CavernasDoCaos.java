package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import br.csmp.core.ServerCaos;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Com o caos em 75% ou mais, as cavernas em volta dos jogadores sao tomadas por inteiro: chao, paredes e teto viram
 * sculk, sem o limite por chunk do {@link SculkDoCaos}. Quando o caos cai para 70% ou menos elas voltam ao que eram:
 * cada chunk guarda o bloco que havia em cada lugar. Minerio, construcao e bloco com inventario nao sao tocados (so o
 * que o sculk do jogo ja sabe tomar), e o sculk daqui nao da experiencia, senao viraria uma fazenda sem fim.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class CavernasDoCaos {
    private static final int COMECA = 75;
    private static final int RECUA = 70;
    private static final int INTERVALO = 4;       // ticks entre passos
    private static final int RAIO = 4;            // chunks em volta de cada jogador
    private static final int RAIO_RECUO = 8;
    private static final int ABAIXO = 28;         // altura coberta em volta do jogador
    private static final int ACIMA = 20;
    private static final int TETO = 6;            // caverna: pelo menos isto abaixo da superficie
    private static final int VARRER = 2;          // chunks varridos por passo (servidor inteiro)
    private static final int TROCAS = 220;        // blocos trocados por passo (servidor inteiro)
    private static final long REVER = 600;        // ticks ate olhar de novo um chunk ja tomado

    /** O que um chunk guardou: o lugar (compacto) e o bloco de antes, na ordem em que virou sculk. */
    public static final class Registro {
        final IntArrayList lugares;
        final IntArrayList antes;
        final List<BlockState> paleta;
        final IntOpenHashSet tem;

        Registro() {
            this(new IntArrayList(), new IntArrayList(), new ArrayList<>());
        }

        private Registro(IntArrayList lugares, IntArrayList antes, List<BlockState> paleta) {
            this.lugares = lugares;
            this.antes = antes;
            this.paleta = paleta;
            this.tem = new IntOpenHashSet(lugares);
        }

        private static Registro ler(IntStream lugares, IntStream antes, List<BlockState> paleta) {
            IntArrayList l = new IntArrayList(lugares.toArray());
            IntArrayList a = new IntArrayList(antes.toArray());
            int n = Math.min(l.size(), a.size());
            l.size(n);
            a.size(n);
            return new Registro(l, a, new ArrayList<>(paleta));
        }

        static final Codec<Registro> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT_STREAM.fieldOf("l").forGetter(r -> r.lugares.intStream()),
                Codec.INT_STREAM.fieldOf("a").forGetter(r -> r.antes.intStream()),
                BlockState.CODEC.listOf().fieldOf("p").forGetter(r -> r.paleta)).apply(i, Registro::ler));

        void anotar(int lugar, BlockState estado) {
            int k = paleta.indexOf(estado);
            if (k < 0) {
                k = paleta.size();
                paleta.add(estado);
            }
            if (tem.add(lugar)) {
                lugares.add(lugar);
                antes.add(k);
            }
        }
    }

    static final Supplier<AttachmentType<Registro>> REGISTRO = SculkDoCaos.ANEXOS.register("sculk_das_cavernas",
            () -> AttachmentType.builder(() -> new Registro()).serialize(Registro.CODEC).build());

    /** Chunk ja tomado: ate quando nao precisa olhar de novo, e em que altura foi olhado. */
    private record Visto(long ate, int y) {}

    private static final Map<Long, Visto> VISTOS = new HashMap<>();

    private CavernasDoCaos() {}

    /** So para a classe carregar antes do registro dos anexos. */
    static void preparar() {}

    private static int lugar(BlockPos p) {
        return (p.getY() + 2048) << 8 | (p.getZ() & 15) << 4 | (p.getX() & 15);
    }

    private static BlockPos pos(ChunkPos c, int lugar) {
        return new BlockPos(c.getMinBlockX() + (lugar & 15), (lugar >> 8) - 2048, c.getMinBlockZ() + (lugar >> 4 & 15));
    }

    static int quantos(LevelChunk chunk) {
        return chunk.hasData(REGISTRO) ? chunk.getData(REGISTRO).lugares.size() : 0;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        MinecraftServer servidor = evento.getServer();
        if (servidor.getTickCount() % INTERVALO != 2) return;
        ServerLevel mundo = servidor.overworld();
        if (mundo.players().isEmpty()) return;
        int caos = ServerCaos.ler(servidor);
        boolean tomadas = NivelSculk.cavernas(servidor);
        if (!tomadas && caos >= COMECA) {
            NivelSculk.cavernas(servidor, tomadas = true);
        } else if (tomadas && caos <= RECUA) {
            NivelSculk.cavernas(servidor, tomadas = false);
            VISTOS.clear();
        }
        if (tomadas) {
            tomar(mundo, VARRER, TROCAS);
        } else {
            recuar(mundo, TROCAS);
        }
    }

    // ------------------------------------------------------------------ avanco

    static void tomar(ServerLevel mundo, int varrer, int trocas) {
        long agora = mundo.getGameTime();
        if (VISTOS.size() > 4096) VISTOS.clear();
        for (int anel = 0; anel <= RAIO; anel++) {
            for (ServerPlayer jogador : mundo.players()) {
                if (jogador.isSpectator()) continue;
                ChunkPos centro = jogador.chunkPosition();
                int y = jogador.getBlockY();
                for (int dx = -anel; dx <= anel; dx++) {
                    for (int dz = -anel; dz <= anel; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != anel) continue;
                        if (varrer <= 0 || trocas <= 0) return;
                        ChunkPos c = new ChunkPos(centro.x + dx, centro.z + dz);
                        Visto v = VISTOS.get(c.toLong());
                        if (v != null && agora < v.ate && Math.abs(v.y - y) <= 8) continue;
                        LevelChunk chunk = carregado(mundo, c);
                        if (chunk == null) continue;
                        varrer--;
                        LongArrayList achados = expostos(mundo, chunk, y);
                        if (achados.isEmpty()) {
                            VISTOS.put(c.toLong(), new Visto(agora + REVER, y));
                            continue;
                        }
                        trocas -= converter(mundo, achados, trocas);
                    }
                }
            }
        }
    }

    /** O chunk, se ele e os quatro vizinhos estao carregados (a borda olha o bloco do lado). */
    private static LevelChunk carregado(ServerLevel mundo, ChunkPos c) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (mundo.getChunkSource().getChunkNow(c.x + d.getStepX(), c.z + d.getStepZ()) == null) return null;
        }
        return mundo.getChunkSource().getChunkNow(c.x, c.z);
    }

    /** Todo bloco que o sculk pode tomar encostado no ar das cavernas deste chunk, na faixa de altura do jogador. */
    private static LongArrayList expostos(ServerLevel mundo, LevelChunk chunk, int yJogador) {
        LongArrayList achados = new LongArrayList();
        IntOpenHashSet vistos = new IntOpenHashSet();
        ChunkPos c = chunk.getPos();
        int baixo = Math.max(mundo.getMinBuildHeight() + 1, yJogador - ABAIXO);
        BlockPos.MutableBlockPos ar = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = c.getMinBlockX(); x <= c.getMaxBlockX(); x++) {
            for (int z = c.getMinBlockZ(); z <= c.getMaxBlockZ(); z++) {
                int alto = Math.min(yJogador + ACIMA,
                        chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) - TETO);
                for (int y = baixo; y <= alto; y++) {
                    BlockState aqui = chunk.getBlockState(ar.set(x, y, z));
                    if (!aqui.isAir() && !(aqui.canBeReplaced() && aqui.getFluidState().isEmpty())) continue;
                    for (Direction d : Direction.values()) {
                        p.setWithOffset(ar, d);
                        boolean dentro = p.getX() >> 4 == c.x && p.getZ() >> 4 == c.z;
                        BlockState estado = dentro ? chunk.getBlockState(p) : mundo.getBlockState(p);
                        if (!tomavel(estado) || ManchasDeSculk.protegido(mundo, p)) continue;
                        // chave local (o vizinho pode estar um bloco fora do chunk)
                        int chave = (p.getY() + 2048) * 18 * 18 + (p.getZ() - c.getMinBlockZ() + 1) * 18
                                + p.getX() - c.getMinBlockX() + 1;
                        if (vistos.add(chave)) achados.add(p.asLong());
                    }
                }
            }
        }
        return achados;
    }

    private static boolean tomavel(BlockState estado) {
        return !estado.isAir() && estado.is(BlockTags.SCULK_REPLACEABLE) && !estado.hasBlockEntity();
    }

    private static int converter(ServerLevel mundo, LongArrayList achados, int cota) {
        RandomSource r = mundo.getRandom();
        int feitos = 0;
        // sorteia sem repetir: a infeccao aparece salpicada, nao em fatias
        for (int resta = achados.size(); resta > 0 && feitos < cota; resta--) {
            int i = r.nextInt(resta);
            BlockPos p = BlockPos.of(achados.getLong(i));
            achados.set(i, achados.getLong(resta - 1));
            LevelChunk chunk = mundo.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
            if (chunk == null) continue;
            BlockState antes = chunk.getBlockState(p);
            if (!tomavel(antes)) continue;
            chunk.getData(REGISTRO).anotar(lugar(p), antes);
            mundo.setBlock(p, Blocks.SCULK.defaultBlockState(), Block.UPDATE_CLIENTS);
            chunk.setUnsaved(true);
            feitos++;
            if (r.nextInt(12) == 0) {
                mundo.sendParticles(ParticleTypes.SCULK_CHARGE_POP, p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D,
                        3, 0.6D, 0.6D, 0.6D, 0.01D);
            }
            if (r.nextInt(70) == 0) {
                mundo.playSound(null, p, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.BLOCKS, 0.8F, 0.6F + r.nextFloat() * 0.4F);
            }
        }
        return feitos;
    }

    // ------------------------------------------------------------------ recuo

    static void recuar(ServerLevel mundo, int cota) {
        for (int anel = 0; anel <= RAIO_RECUO; anel++) {
            for (ServerPlayer jogador : mundo.players()) {
                ChunkPos centro = jogador.chunkPosition();
                for (int dx = -anel; dx <= anel; dx++) {
                    for (int dz = -anel; dz <= anel; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != anel) continue;
                        LevelChunk chunk = mundo.getChunkSource().getChunkNow(centro.x + dx, centro.z + dz);
                        if (chunk == null || !chunk.hasData(REGISTRO)) continue;
                        cota -= recuar(mundo, chunk, cota);
                        if (cota <= 0) return;
                    }
                }
            }
        }
    }

    /** Devolve ate {@code cota} blocos deste chunk; o que ja nao e sculk (quebrado, trocado) e so esquecido. */
    static int recuar(ServerLevel mundo, LevelChunk chunk, int cota) {
        Registro reg = chunk.getData(REGISTRO);
        int feitos = 0;
        while (feitos < cota && !reg.lugares.isEmpty()) {
            int fim = reg.lugares.size() - 1;
            int lugar = reg.lugares.removeInt(fim);
            BlockState antes = reg.paleta.get(reg.antes.removeInt(fim));
            reg.tem.remove(lugar);
            BlockPos p = pos(chunk.getPos(), lugar);
            if (chunk.getBlockState(p).is(Blocks.SCULK)) {
                mundo.setBlock(p, antes, Block.UPDATE_CLIENTS);
            }
            feitos++;
        }
        if (reg.lugares.isEmpty()) {
            chunk.removeData(REGISTRO);
        }
        chunk.setUnsaved(true);
        return feitos;
    }

    static boolean tem(LevelChunk chunk, BlockPos p) {
        return chunk.hasData(REGISTRO) && chunk.getData(REGISTRO).tem.contains(lugar(p));
    }

    /** Frasco de Luz: devolve so este bloco. Falso se nao foi daqui que ele virou sculk. */
    static boolean curar(ServerLevel mundo, LevelChunk chunk, BlockPos p) {
        if (!tem(chunk, p)) return false;
        Registro reg = chunk.getData(REGISTRO);
        int lugar = lugar(p);
        int i = reg.lugares.indexOf(lugar);
        reg.lugares.removeInt(i);
        BlockState antes = reg.paleta.get(reg.antes.removeInt(i));
        reg.tem.remove(lugar);
        mundo.setBlock(p, antes, Block.UPDATE_CLIENTS);
        chunk.setUnsaved(true);
        return true;
    }

    static void esquecerVistos() {
        VISTOS.clear();
    }

    @SubscribeEvent
    public static void semExperiencia(BlockDropsEvent evento) {
        if (!evento.getState().is(Blocks.SCULK) || evento.getLevel().dimension() != Level.OVERWORLD) return;
        LevelChunk chunk = evento.getLevel().getChunkAt(evento.getPos());
        if (chunk.hasData(REGISTRO) && chunk.getData(REGISTRO).tem.contains(lugar(evento.getPos()))) {
            evento.setDroppedExperience(0);
        }
    }
}
