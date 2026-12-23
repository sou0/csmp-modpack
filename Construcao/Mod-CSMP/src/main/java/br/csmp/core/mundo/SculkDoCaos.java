package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import br.csmp.core.ServerCaos;
import br.csmp.core.comando.Msg;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * O sculk acompanha o Medidor de Caos no overworld, como um virus. Acima de 20% de caos aparecem focos de infeccao
 * no chao (mais focos e mais rapido quanto maior o caos) e cada foco se espalha para as colunas vizinhas, passando de
 * um chunk para o outro, ate uma quantidade por chunk que cresce com o caos (cerca de 2/3 do chao do chunk em 100%).
 * Essa quantidade e um nivel GERAL do mundo ({@link NivelSculk}) que sobe e desce com o tempo: quem chega num lugar
 * que estava descarregado ve os chunks alcancarem o mesmo nivel do resto em pouco tempo.
 * Antes ele so crescia a partir de sculk que ja existisse no chao, e na superficie quase nunca tem: nao comecava. Quando o caos desce, ele recua pelo mesmo caminho: cada bloco que virou sculk fica
 * anotado no proprio chunk com o bloco que era antes, e volta na ordem contraria (o ultimo a virar sculk e o primeiro a
 * voltar). Sculk quebrado ou trocado por um jogador no meio do caminho e so esquecido. So mexe nos chunks perto dos
 * jogadores; os outros ficam como estao ate alguem chegar perto.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class SculkDoCaos {
    /** Um bloco mudado pelo caos: onde, o que era antes e se ali ficou sculk (true) ou ar (planta tirada de cima). */
    record Mudanca(long pos, BlockState antes, boolean sculk) {
        static final Codec<Mudanca> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("p").forGetter(Mudanca::pos),
                BlockState.CODEC.fieldOf("a").forGetter(Mudanca::antes),
                Codec.BOOL.fieldOf("s").forGetter(Mudanca::sculk)).apply(i, Mudanca::new));
    }

    /** As mudancas de um chunk, na ordem em que aconteceram. */
    public static final class Registro {
        final List<Mudanca> lista;
        int blocosSculk;

        Registro() {
            this(new ArrayList<>());
        }

        Registro(List<Mudanca> lista) {
            this.lista = new ArrayList<>(lista);
            for (Mudanca m : this.lista) {
                if (m.sculk()) blocosSculk++;
            }
        }

        static final Codec<Registro> CODEC = Mudanca.CODEC.listOf().xmap(Registro::new, r -> r.lista);
    }

    public static final DeferredRegister<AttachmentType<?>> ANEXOS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CsmpMod.ID);
    public static final Supplier<AttachmentType<Registro>> REGISTRO = ANEXOS.register("sculk_do_caos",
            () -> AttachmentType.builder(() -> new Registro()).serialize(Registro.CODEC).build());

    private static final int RAIO_CHUNKS = 3;      // chunks em volta de cada jogador
    private static final int CHUNKS_POR_VEZ = 3;   // chunks sorteados por jogador a cada passo
    private static final int MUDANCAS_POR_CHUNK = 3; // tentativas por visita em 21% de caos; sobe ate 9 em 100%
    private static final int INTERVALO = 4;        // ticks entre passos
    private static final int MAXIMO_POR_CHUNK = 170;

    private static final int RAIO_ALCANCE = 8;      // chunks em volta do jogador que sao levados ao nivel geral
    private static final int COTA_POR_PASSO = 96;   // blocos mudados por passo para alcancar o nivel (servidor inteiro)
    private static final int COTA_POR_CHUNK = 24;   // e no maximo isto num mesmo chunk por passo
    private static final int TENTATIVAS_POR_PASSO = 900;
    private static final int FOLGA = 5;             // diferenca pequena fica por conta do crescimento normal
    /** Chunk onde quase nada pega (mar, gelo, construcao): espera um tempo antes de insistir. */
    private static final java.util.Map<Long, Long> ESPERA = new java.util.HashMap<>();
    /** Deslocamentos de chunk dentro do raio, do mais perto para o mais longe. */
    private static final int[][] ANEIS = aneis();

    private SculkDoCaos() {}

    public static void registrar(IEventBus modBus) {
        CavernasDoCaos.preparar();
        ManchasDeSculk.preparar();
        ANEXOS.register(modBus);
    }

    /** Quantos blocos de chao viram sculk por chunk neste nivel de caos (0 ate 20%, sobe mais rapido perto de 100%). */
    public static int alvo(int caos) {
        if (caos <= 20) return 0;
        double t = Math.min(1.0D, (caos - 20) / 80.0D);
        return (int) Math.round(Math.pow(t, 1.2D) * MAXIMO_POR_CHUNK);
    }

    private static int[][] aneis() {
        List<int[]> lista = new ArrayList<>();
        for (int x = -RAIO_ALCANCE; x <= RAIO_ALCANCE; x++) {
            for (int z = -RAIO_ALCANCE; z <= RAIO_ALCANCE; z++) {
                lista.add(new int[] {x, z});
            }
        }
        lista.sort(java.util.Comparator.comparingInt(d -> d[0] * d[0] + d[1] * d[1]));
        return lista.toArray(new int[0][]);
    }

    /**
     * Anda o nivel geral o equivalente a `segundos` de jogo. Subir leva uns 6 minutos de 0 ao maximo em 100% de caos;
     * descer, uns 3 minutos.
     */
    private static int andarNivel(net.minecraft.server.MinecraftServer servidor, int caos, double segundos) {
        double subida = (0.05D + 0.45D * forca(caos)) * segundos;
        return (int) NivelSculk.avancar(servidor, alvo(caos), subida, 0.9D * segundos);
    }

    /** 0 em 20% de caos, 1 em 100%. */
    private static double forca(int caos) {
        return Math.max(0.0D, Math.min(1.0D, (caos - 20) / 80.0D));
    }

    /**
     * Chance de um foco novo nascer num chunk visitado que ainda nao tem sculk e nao encosta em chunk infectado
     * (perto de chunk infectado ele chega espalhando). Cada chunk perto de um jogador e visitado ~1 vez por segundo:
     * em 25% de caos um foco a cada ~3 min por chunk, em 100% a cada ~15 s.
     */
    private static float chanceFoco(int caos) {
        double f = forca(caos);
        return (float) (0.004D + 0.06D * f * f);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        var servidor = evento.getServer();
        if (servidor.getTickCount() % INTERVALO != 0) return;
        ServerLevel mundo = servidor.overworld();
        if (mundo.players().isEmpty()) return;
        int caos = ServerCaos.ler(servidor);
        int nivel = andarNivel(servidor, caos, INTERVALO / 20.0D);
        RandomSource r = mundo.getRandom();
        List<BlockPos> perto = new ArrayList<>();
        for (ServerPlayer jogador : mundo.players()) {
            if (jogador.isSpectator()) continue;
            perto.add(jogador.blockPosition());
            ChunkPos centro = jogador.chunkPosition();
            for (int i = 0; i < CHUNKS_POR_VEZ; i++) {
                int cx = centro.x + r.nextInt(RAIO_CHUNKS * 2 + 1) - RAIO_CHUNKS;
                int cz = centro.z + r.nextInt(RAIO_CHUNKS * 2 + 1) - RAIO_CHUNKS;
                processar(mundo, cx, cz, jogador.getBlockY(), caos, nivel, chanceFoco(caos), r);
            }
        }
        alcancar(mundo, perto, nivel, r);
    }

    /**
     * Leva os chunks em volta dos jogadores ao nivel geral, comecando pelos mais perto: quem esta muito abaixo (lugar
     * que ficou descarregado enquanto a infeccao andava) cresce depressa, quem esta muito acima recua depressa.
     */
    private static void alcancar(ServerLevel mundo, List<BlockPos> centros, int nivel, RandomSource r) {
        int cota = COTA_POR_PASSO;
        int tentativas = TENTATIVAS_POR_PASSO;
        long agora = mundo.getGameTime();
        if (ESPERA.size() > 4096) ESPERA.clear();
        java.util.Set<Long> vistos = new java.util.HashSet<>();
        for (int[] d : ANEIS) {
            for (BlockPos centro : centros) {
                if (cota <= 0 || tentativas <= 0) return;
                LevelChunk chunk = mundo.getChunkSource().getChunkNow((centro.getX() >> 4) + d[0], (centro.getZ() >> 4) + d[1]);
                if (chunk == null || !vistos.add(chunk.getPos().toLong())) continue;
                int tem = chunk.hasData(REGISTRO) ? chunk.getData(REGISTRO).blocosSculk : 0;
                if (tem > nivel + FOLGA || (nivel == 0 && tem > 0)) {
                    Registro reg = chunk.getData(REGISTRO);
                    int quantos = Math.min(Math.min(COTA_POR_CHUNK, cota), tem - nivel);
                    for (int i = 0; i < quantos && recuar(mundo, chunk, reg); i++) {
                        cota--;
                    }
                } else if (tem < nivel - FOLGA && vizinhosCarregados(mundo, chunk.getPos())) {
                    Long ate = ESPERA.get(chunk.getPos().toLong());
                    if (ate != null && agora < ate) continue;
                    Registro reg = chunk.getData(REGISTRO);
                    int quantos = Math.min(Math.min(COTA_POR_CHUNK, cota), nivel - tem);
                    int yRef = alturaDeReferencia(mundo, chunk, centro);
                    int feitos = 0;
                    int gastas = 0;
                    while (feitos < quantos && gastas < quantos * 6 && tentativas > 0) {
                        gastas++;
                        tentativas--;
                        boolean pegou = reg.blocosSculk == 0 || r.nextFloat() < 0.08F
                                ? foco(mundo, chunk, reg, yRef, r, false)
                                : crescer(mundo, chunk, reg, nivel, yRef, r, false);
                        if (pegou) feitos++;
                    }
                    cota -= feitos;
                    if (gastas >= quantos * 6 && feitos * 8 < gastas) {
                        ESPERA.put(chunk.getPos().toLong(), agora + 200);
                    }
                }
            }
        }
    }

    /** Na borda do que esta carregado, olhar o bloco do lado puxaria o chunk vizinho na hora (travada). */
    private static boolean vizinhosCarregados(ServerLevel mundo, ChunkPos c) {
        for (int x = c.x - 1; x <= c.x + 1; x++) {
            for (int z = c.z - 1; z <= c.z + 1; z++) {
                if (mundo.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    /** Quem esta embaixo da terra leva a infeccao para a altura em que esta; senao ela vai pela superficie do chunk. */
    private static int alturaDeReferencia(ServerLevel mundo, LevelChunk chunk, BlockPos jogador) {
        if (jogador.getY() < chao(mundo, jogador.getX(), jogador.getZ()).getY() - 8) return jogador.getY();
        return chao(mundo, chunk.getPos().getMiddleBlockX(), chunk.getPos().getMiddleBlockZ()).getY() + 1;
    }

    /**
     * Algumas mudancas num chunk: cresce se tem menos sculk do que o caos pede, recua se tem mais.
     * yRef e a altura de quem esta perto: e ali que ele procura sculk que ja existia (caverna, superficie, construcao).
     */
    private static void processar(ServerLevel mundo, int cx, int cz, int yRef, int caos, int alvo, float chanceFoco, RandomSource r) {
        LevelChunk chunk = mundo.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) return;
        Registro reg = chunk.getData(REGISTRO);
        if (alvo > 0 && reg.blocosSculk == 0 && r.nextFloat() < chanceFoco && !vizinhoInfectado(mundo, cx, cz)) {
            foco(mundo, chunk, reg, yRef, r, true);
        }
        int tentativas = MUDANCAS_POR_CHUNK + (int) Math.round(6.0D * forca(caos));
        for (int k = 0; k < tentativas; k++) {
            if (reg.blocosSculk < alvo) {
                crescer(mundo, chunk, reg, alvo, yRef, r, true);
            } else if (reg.blocosSculk > alvo) {
                recuar(mundo, chunk, reg);
            } else {
                break;
            }
        }
    }

    private static BlockPos chao(ServerLevel mundo, int x, int z) {
        return new BlockPos(x, mundo.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
    }

    private static boolean vizinhoInfectado(ServerLevel mundo, int cx, int cz) {
        for (int x = cx - 1; x <= cx + 1; x++) {
            for (int z = cz - 1; z <= cz + 1; z++) {
                if (x == cx && z == cz) continue;
                LevelChunk c = mundo.getChunkSource().getChunkNow(x, z);
                if (c != null && c.getData(REGISTRO).blocosSculk > 0) return true;
            }
        }
        return false;
    }

    /** O bloco tem pelo menos uma face livre (ar, planta baixa): o sculk so cobre o que da para ver, nunca o miolo da pedra. */
    private static boolean exposto(ServerLevel mundo, BlockPos p) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            BlockState v = mundo.getBlockState(p.relative(d));
            if (v.isAir() || (v.canBeReplaced() && v.getFluidState().isEmpty())) return true;
        }
        return false;
    }

    /** Sculk que ja existia em cada chunk (natural, de caverna, colocado), achado por varredura; refeita a cada 5 s. */
    private static final java.util.Map<Long, long[]> NATURAIS = new java.util.HashMap<>();
    private static final java.util.Map<Long, Long> VARRIDO_EM = new java.util.HashMap<>();
    private static final int REVARRER = 100; // ticks

    /**
     * O sculk que ja existia no chunk e tem face livre: varre a superficie (topo de cada coluna) e a faixa de altura de
     * quem esta perto (yRef - 6 ate yRef + 6). Antes ele sorteava uma coluna por tentativa e quase nunca achava uma
     * mancha pequena: o sculk ao lado do jogador ficava parado.
     */
    private static long[] naturais(ServerLevel mundo, LevelChunk chunk, int yRef) {
        long chave = chunk.getPos().toLong();
        long agora = mundo.getGameTime();
        Long quando = VARRIDO_EM.get(chave);
        long[] guardado = NATURAIS.get(chave);
        if (guardado != null && quando != null && agora - quando < REVARRER) return guardado;
        if (NATURAIS.size() > 4096) { NATURAIS.clear(); VARRIDO_EM.clear(); }
        java.util.List<Long> achados = new ArrayList<>();
        int minX = chunk.getPos().getMinBlockX(), minZ = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = minX; x < minX + 16 && achados.size() < 64; x++) {
            for (int z = minZ; z < minZ + 16 && achados.size() < 64; z++) {
                BlockPos topo = chao(mundo, x, z);
                for (int dy = 0; dy >= -1; dy--) {
                    BlockPos q = topo.offset(0, dy, 0);
                    if (mundo.getBlockState(q).is(Blocks.SCULK) && exposto(mundo, q)) achados.add(q.asLong());
                }
                for (int y = yRef - 6; y <= yRef + 6; y++) {
                    if (y >= topo.getY() - 1) break; // a superficie ja foi vista
                    m.set(x, y, z);
                    if (!mundo.isOutsideBuildHeight(m) && chunk.getBlockState(m).is(Blocks.SCULK) && exposto(mundo, m)) {
                        achados.add(m.asLong());
                    }
                }
            }
        }
        long[] r = achados.stream().mapToLong(Long::longValue).toArray();
        NATURAIS.put(chave, r);
        VARRIDO_EM.put(chave, agora);
        return r;
    }

    /**
     * Um foco novo. Primeiro tenta o chao na altura de quem esta perto (caverna, porao); se nao achar, a superficie.
     */
    private static boolean foco(ServerLevel mundo, LevelChunk chunk, Registro reg, int yRef, RandomSource r, boolean efeitos) {
        int minX = chunk.getPos().getMinBlockX(), minZ = chunk.getPos().getMinBlockZ();
        for (int tentativa = 0; tentativa < 8; tentativa++) {
            int x = minX + r.nextInt(16), z = minZ + r.nextInt(16);
            BlockPos p = null;
            if (tentativa % 2 == 0) {
                for (int y = yRef + 4; y >= yRef - 10 && p == null; y--) {
                    BlockPos q = new BlockPos(x, y, z);
                    if (mundo.getBlockState(q.above()).isAir() && mundo.getBlockState(q).is(BlockTags.SCULK_REPLACEABLE)) p = q;
                }
            }
            if (p == null) p = chao(mundo, x, z);
            if (converter(mundo, chunk, reg, p, efeitos)) {
                if (efeitos) {
                    mundo.playSound(null, p, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 1.0F, 0.7F + r.nextFloat() * 0.2F);
                    mundo.sendParticles(ParticleTypes.SCULK_SOUL, p.getX() + 0.5D, p.getY() + 1.1D, p.getZ() + 0.5D, 6, 0.4D, 0.1D, 0.4D, 0.02D);
                }
                return true;
            }
        }
        return false;
    }

    /**
     * Uma tentativa de espalhar, como virus: pega um sculk (da frente que o caos ja espalhou, ou um que ja existia perto
     * da altura do jogador: natural, de caverna, colocado) e passa para um bloco encostado nele em qualquer direcao,
     * inclusive parede e teto, desde que o bloco tenha uma face livre.
     */
    private static boolean crescer(ServerLevel mundo, LevelChunk chunk, Registro reg, int alvo, int yRef, RandomSource r,
            boolean efeitos) {
        BlockPos semente = null;
        if (!reg.lista.isEmpty() && r.nextFloat() < 0.7F) {
            Mudanca m = reg.lista.get(reg.lista.size() - 1 - r.nextInt(Math.min(reg.lista.size(), 64)));
            if (m.sculk()) semente = BlockPos.of(m.pos());
        }
        if (semente == null) {
            long[] naturais = naturais(mundo, chunk, yRef);
            if (naturais.length > 0) semente = BlockPos.of(naturais[r.nextInt(naturais.length)]);
        }
        if (semente == null || !mundo.getBlockState(semente).is(Blocks.SCULK)) return false;
        BlockPos alvoPos = semente.offset(r.nextInt(3) - 1, r.nextInt(3) - 1, r.nextInt(3) - 1);
        if (alvoPos.equals(semente) || mundo.isOutsideBuildHeight(alvoPos) || !exposto(mundo, alvoPos)) return false;
        LevelChunk destino = mundo.getChunkSource().getChunkNow(alvoPos.getX() >> 4, alvoPos.getZ() >> 4);
        if (destino == null) return false;
        Registro regDestino = destino == chunk ? reg : destino.getData(REGISTRO);
        if (regDestino.blocosSculk >= alvo) return false;
        if (!converter(mundo, destino, regDestino, alvoPos, efeitos)) return false;
        if (efeitos && r.nextInt(3) == 0) {
            mundo.playSound(null, alvoPos, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.BLOCKS, 0.6F, 0.8F + r.nextFloat() * 0.3F);
        }
        return true;
    }

    /** Troca o bloco em alvoPos por sculk (tirando planta baixa de cima) e anota no chunk para poder voltar. */
    private static boolean converter(ServerLevel mundo, LevelChunk destino, Registro regDestino, BlockPos alvoPos, boolean efeitos) {
        BlockState antes = mundo.getBlockState(alvoPos);
        if (antes.is(Blocks.SCULK) || !antes.is(BlockTags.SCULK_REPLACEABLE) || antes.hasBlockEntity()
                || ManchasDeSculk.protegido(mundo, alvoPos)) return false;
        BlockPos cima = alvoPos.above();
        BlockState planta = mundo.getBlockState(cima);
        if (!planta.isAir() && planta.canBeReplaced()) {
            // so plantas baixas (grama, flores pequenas, neve fina); a planta sai e volta junto no recuo.
            // Bloco solido em cima (parede, teto de caverna) nao atrapalha: o sculk so cobre este.
            if (!planta.getFluidState().isEmpty() || planta.hasBlockEntity()
                    || planta.getBlock() instanceof DoublePlantBlock || !mundo.getBlockState(cima.above()).isAir()) {
                return false;
            }
            mundo.setBlock(cima, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            regDestino.lista.add(new Mudanca(cima.asLong(), planta, false));
        }
        mundo.setBlock(alvoPos, Blocks.SCULK.defaultBlockState(), Block.UPDATE_CLIENTS);
        regDestino.lista.add(new Mudanca(alvoPos.asLong(), antes, true));
        regDestino.blocosSculk++;
        destino.setUnsaved(true);
        if (efeitos) {
            mundo.sendParticles(ParticleTypes.SCULK_CHARGE_POP, alvoPos.getX() + 0.5D, alvoPos.getY() + 1.05D,
                    alvoPos.getZ() + 0.5D, 3, 0.3D, 0.0D, 0.3D, 0.01D);
        }
        return true;
    }

    /** Este bloco e sculk que o caos espalhou (e que ele vai devolver quando baixar)? */
    static boolean tem(LevelChunk chunk, BlockPos p) {
        return chunk.hasData(REGISTRO) && indice(chunk.getData(REGISTRO), p) >= 0;
    }

    private static int indice(Registro reg, BlockPos p) {
        long chave = p.asLong();
        for (int i = reg.lista.size() - 1; i >= 0; i--) {
            Mudanca m = reg.lista.get(i);
            if (m.sculk() && m.pos() == chave) return i;
        }
        return -1;
    }

    /** Frasco de Luz: devolve so este bloco (e a planta que estava em cima). Falso se nao foi o caos que o mudou. */
    static boolean curar(ServerLevel mundo, LevelChunk chunk, BlockPos p) {
        if (!chunk.hasData(REGISTRO)) return false;
        Registro reg = chunk.getData(REGISTRO);
        int i = indice(reg, p);
        if (i < 0) return false;
        BlockState antes = reg.lista.remove(i).antes();
        reg.blocosSculk--;
        mundo.setBlock(p, antes, Block.UPDATE_CLIENTS);
        if (i > 0) {
            Mudanca planta = reg.lista.get(i - 1);
            if (!planta.sculk() && planta.pos() == p.above().asLong()) {
                reg.lista.remove(i - 1);
                if (mundo.getBlockState(p.above()).isAir() && planta.antes().canSurvive(mundo, p.above())) {
                    mundo.setBlock(p.above(), planta.antes(), Block.UPDATE_CLIENTS);
                }
            }
        }
        chunk.setUnsaved(true);
        return true;
    }

    /** Desfaz a ultima mudanca do chunk (se o bloco ainda estiver como o caos deixou). */
    private static boolean recuar(ServerLevel mundo, LevelChunk chunk, Registro reg) {
        if (reg.lista.isEmpty()) {
            reg.blocosSculk = 0;
            return false;
        }
        Mudanca m = reg.lista.remove(reg.lista.size() - 1);
        BlockPos p = BlockPos.of(m.pos());
        BlockState agora = mundo.getBlockState(p);
        if (m.sculk()) {
            reg.blocosSculk--;
            if (agora.is(Blocks.SCULK)) {
                mundo.setBlock(p, m.antes(), Block.UPDATE_CLIENTS);
                mundo.sendParticles(ParticleTypes.SCULK_SOUL, p.getX() + 0.5D, p.getY() + 1.1D, p.getZ() + 0.5D, 1, 0.2D, 0.0D, 0.2D, 0.02D);
            }
            // a planta que estava em cima desse bloco volta junto
            if (!reg.lista.isEmpty()) {
                Mudanca planta = reg.lista.get(reg.lista.size() - 1);
                if (!planta.sculk() && planta.pos() == p.above().asLong()) {
                    reg.lista.remove(reg.lista.size() - 1);
                    if (mundo.getBlockState(p.above()).isAir() && planta.antes().canSurvive(mundo, p.above())) {
                        mundo.setBlock(p.above(), planta.antes(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        } else if (agora.isAir() && m.antes().canSurvive(mundo, p)) {
            mundo.setBlock(p, m.antes(), Block.UPDATE_CLIENTS);
        }
        chunk.setUnsaved(true);
        return true;
    }

    // ------------------------------------------------------------------ comando (/csmp caos sculk)

    /** ver | recuar (desfaz na hora o que o caos espalhou perto) | avancar <vezes> (adianta o tempo do sculk). */
    public static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("sculk")
                .then(Commands.literal("ver").executes(ctx -> ver(ctx.getSource())))
                .then(Commands.literal("recuar").executes(ctx -> recuarTudo(ctx.getSource())))
                .then(Commands.literal("avancar").then(Commands.argument("vezes", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 2000))
                        .executes(ctx -> passos(ctx.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "vezes")))));
    }

    private static int ver(CommandSourceStack fonte) {
        ServerLevel mundo = fonte.getServer().overworld();
        int caos = ServerCaos.ler(fonte.getServer());
        BlockPos p = BlockPos.containing(fonte.getPosition());
        LevelChunk chunk = mundo.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
        int aqui = chunk == null || fonte.getLevel() != mundo ? 0 : chunk.getData(REGISTRO).blocosSculk;
        int nivel = (int) NivelSculk.ler(fonte.getServer(), alvo(caos));
        Msg.ok(fonte, "Sculk do caos com {" + caos + "%} de caos: ate {" + alvo(caos) + "} blocos por chunk."
                + " Neste chunk: {" + aqui + "}. Nivel geral do mundo: {" + nivel + "}."
                + " Cavernas: {" + (NivelSculk.cavernas(fonte.getServer()) ? "tomadas" : "livres") + "} (neste chunk, {"
                + (chunk == null || fonte.getLevel() != mundo ? 0 : CavernasDoCaos.quantos(chunk)) + "} blocos).", false);
        return 1;
    }

    /** Adianta o tempo do sculk: roda varias passadas em todos os chunks carregados num raio de 3 (testes e admin). */
    private static int passos(CommandSourceStack fonte, int vezes) {
        ServerLevel mundo = fonte.getServer().overworld();
        int caos = ServerCaos.ler(fonte.getServer());
        int alvo = alvo(caos);
        BlockPos p = BlockPos.containing(fonte.getPosition());
        // adiantando o tempo: os focos aparecem como se tivesse passado bem mais tempo
        float chance = Math.max(0.05F, chanceFoco(caos));
        for (int v = 0; v < vezes; v++) {
            // uma passada por todos os chunks em volta vale uns 3 segundos de jogo
            int nivel = andarNivel(fonte.getServer(), caos, 3.3D);
            alcancar(mundo, List.of(p), nivel, mundo.getRandom());
            for (int cx = (p.getX() >> 4) - RAIO_CHUNKS; cx <= (p.getX() >> 4) + RAIO_CHUNKS; cx++) {
                for (int cz = (p.getZ() >> 4) - RAIO_CHUNKS; cz <= (p.getZ() >> 4) + RAIO_CHUNKS; cz++) {
                    processar(mundo, cx, cz, p.getY(), caos, nivel, chance, mundo.getRandom());
                }
            }
            if (NivelSculk.cavernas(fonte.getServer())) CavernasDoCaos.tomar(mundo, 4, 600);
        }
        Msg.ok(fonte, "Sculk do caos adiantado {" + vezes + "} passadas ("
                + (alvo == 0 ? "abaixo de 21% de caos ele so recua)." : "ate {" + alvo + "} blocos por chunk)."), true);
        return vezes;
    }

    private static int recuarTudo(CommandSourceStack fonte) {
        ServerLevel mundo = fonte.getServer().overworld();
        BlockPos p = BlockPos.containing(fonte.getPosition());
        int desfeitos = 0;
        for (int cx = (p.getX() >> 4) - 8; cx <= (p.getX() >> 4) + 8; cx++) {
            for (int cz = (p.getZ() >> 4) - 8; cz <= (p.getZ() >> 4) + 8; cz++) {
                LevelChunk chunk = mundo.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                Registro reg = chunk.getData(REGISTRO);
                while (recuar(mundo, chunk, reg)) {
                    desfeitos++;
                }
                if (CavernasDoCaos.quantos(chunk) > 0) {
                    desfeitos += CavernasDoCaos.recuar(mundo, chunk, Integer.MAX_VALUE);
                }
            }
        }
        NivelSculk.zerar(fonte.getServer());
        NivelSculk.cavernas(fonte.getServer(), false);
        CavernasDoCaos.esquecerVistos();
        ESPERA.clear();
        int n = desfeitos;
        Msg.ok(fonte, "Sculk do caos desfeito: {" + n + "} blocos num raio de 8 chunks. O nivel geral voltou a {0}"
                + " e cresce de novo se o caos passar de 20%.", true);
        return n;
    }
}
