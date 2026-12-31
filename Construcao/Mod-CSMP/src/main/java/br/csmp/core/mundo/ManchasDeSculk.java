package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import br.csmp.core.ServerCaos;
import br.csmp.core.arauto.Arauto;
import br.csmp.core.arauto.Raiz;
import br.csmp.core.arauto.TentaculoEntity;
import br.csmp.core.sculk.SculkVivoBlock;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.LongStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * As manchas de sculk do mapa sao vivas (pedido do lider, 22/12):
 *  - o Frasco de Luz Liquida cura: cada bloco volta a ser o que era antes. Perto do impacto na hora; em volta, aos poucos
 *    e de forma desigual;
 *  - quem quebra ou purifica uma mancha chama um tentaculo;
 *  - a mancha se refaz depois de um tempo: 1 a 2 minutos se foi quebrada, 10 a 15 se foi purificada. O que se refaz nao da
 *    experiencia nem item. Sculk que um jogador colocou nao conta, e um bloco posto no buraco fica onde esta;
 *  - com o caos em 75% ou mais, tentaculos saem sozinhos do sculk perto dos Puros.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class ManchasDeSculk {
    private static final int RAIO_NA_HORA = 7;
    private static final int RAIO_BORDA = 10;       // a luz que se espalha chega de 10 a 17 blocos, conforme a direcao
    private static final int RAIO_MAXIMO = 17;
    private static final int LUZ_DURA = 20 * 60 * 10;
    private static final int QUEBRADA_VOLTA = 20 * 60;
    private static final int RAIO_CHUNKS = 6;
    private static final int VOLTAS_POR_VEZ = 5;
    private static final int MINIMO_DA_MANCHA = 3;
    private static final int CAOS_DOS_TENTACULOS = 75;
    private static final int DEFESA_RECARGA = 20 * 8;

    /** Um bloco que vai voltar a ser sculk. {@code antes}: o que ha ali enquanto isso (ar se foi quebrado). */
    private record Volta(long pos, BlockState antes, boolean caos, long quando) {
        static final Codec<Volta> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("p").forGetter(Volta::pos),
                BlockState.CODEC.fieldOf("a").forGetter(Volta::antes),
                Codec.BOOL.fieldOf("c").forGetter(Volta::caos),
                Codec.LONG.fieldOf("q").forGetter(Volta::quando)).apply(i, Volta::new));
    }

    /** O bloco que havia onde a estatua ou o Tremor deixou sculk. */
    private record Lembranca(long pos, BlockState antes) {
        static final Codec<Lembranca> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("p").forGetter(Lembranca::pos),
                BlockState.CODEC.fieldOf("a").forGetter(Lembranca::antes)).apply(i, Lembranca::new));
    }

    public static final class Registro {
        final List<Volta> voltas = new ArrayList<>();
        final Map<Long, BlockState> memoria = new HashMap<>();
        final LongOpenHashSet postos = new LongOpenHashSet();
        final LongOpenHashSet renascidos = new LongOpenHashSet();

        private static Registro ler(List<Volta> v, List<Lembranca> m, LongStream p, LongStream r) {
            Registro reg = new Registro();
            reg.voltas.addAll(v);
            m.forEach(l -> reg.memoria.put(l.pos, l.antes));
            p.forEach(reg.postos::add);
            r.forEach(reg.renascidos::add);
            return reg;
        }

        static final Codec<Registro> CODEC = RecordCodecBuilder.create(i -> i.group(
                Volta.CODEC.listOf().fieldOf("v").forGetter(r -> r.voltas),
                Lembranca.CODEC.listOf().fieldOf("m").forGetter(r -> r.memoria.entrySet().stream()
                        .map(e -> new Lembranca(e.getKey(), e.getValue())).toList()),
                Codec.LONG_STREAM.fieldOf("p").forGetter(r -> r.postos.longStream()),
                Codec.LONG_STREAM.fieldOf("r").forGetter(r -> r.renascidos.longStream())).apply(i, Registro::ler));
    }

    static final Supplier<AttachmentType<Registro>> REGISTRO = SculkDoCaos.ANEXOS.register("sculk_manchas",
            () -> AttachmentType.builder(() -> new Registro()).serialize(Registro.CODEC).build());

    /** Lugar purificado ha pouco: o sculk nao entra nele ate a luz se apagar. */
    private record Luz(ServerLevel mundo, BlockPos centro, long ate, int raio) {}

    /** A cura que se espalha: os blocos que faltam, na ordem. */
    private static final class Onda {
        ServerLevel mundo;
        List<BlockPos> fila;
        int feitos;
        int passo;
        int duracao;
        UUID quem;
        boolean achou;
    }

    private static final List<Luz> LUZES = new ArrayList<>();
    private static final List<Onda> ONDAS = new ArrayList<>();
    private static final Map<UUID, Long> DEFENDEU = new HashMap<>();
    private static final Map<UUID, Long> PROXIMO = new HashMap<>();

    private ManchasDeSculk() {}

    /** So para a classe carregar antes do registro dos anexos. */
    static void preparar() {}

    private static LevelChunk chunk(ServerLevel mundo, BlockPos p) {
        return mundo.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
    }

    private static boolean sculk(BlockState b) {
        return b.is(Blocks.SCULK) || SculkVivoBlock.eh(b);
    }

    private static boolean enfeite(BlockState b) {
        return b.is(Blocks.SCULK_VEIN) || b.is(Blocks.SCULK_CATALYST) || b.is(Blocks.SCULK_SENSOR)
                || b.is(Blocks.CALIBRATED_SCULK_SENSOR) || b.is(Blocks.SCULK_SHRIEKER);
    }

    /** Guarda o que ha em {@code p} agora, antes de virar sculk (estatua, cratera do Tremor). */
    public static void lembrar(ServerLevel mundo, BlockPos p) {
        BlockState antes = mundo.getBlockState(p);
        LevelChunk c = chunk(mundo, p);
        if (c != null && !sculk(antes) && !antes.isAir()) {
            c.getData(REGISTRO).memoria.putIfAbsent(p.asLong(), antes);
            c.setUnsaved(true);
        }
    }

    /** A luz de um frasco ainda protege este lugar? */
    static boolean protegido(ServerLevel mundo, BlockPos p) {
        for (Luz l : LUZES) {
            if (l.mundo == mundo && l.centro.distSqr(p) <= l.raio * l.raio) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ curar

    /** O frasco quebrou em {@code centro}. */
    public static void purificar(ServerLevel mundo, BlockPos centro, ServerPlayer quem) {
        List<BlockPos> perto = new ArrayList<>();
        List<BlockPos> longe = new ArrayList<>();
        RandomSource r = mundo.getRandom();
        double fase = r.nextDouble() * Math.PI * 2.0D;
        for (BlockPos p : BlockPos.betweenClosed(centro.offset(-RAIO_MAXIMO, -RAIO_MAXIMO, -RAIO_MAXIMO),
                centro.offset(RAIO_MAXIMO, RAIO_MAXIMO, RAIO_MAXIMO))) {
            double d = Math.sqrt(p.distSqr(centro));
            if (d > RAIO_MAXIMO || mundo.isOutsideBuildHeight(p) || chunk(mundo, p) == null) {
                continue;
            }
            BlockState b = mundo.getBlockState(p);
            if (!sculk(b) && !enfeite(b)) {
                continue;
            }
            if (d <= RAIO_NA_HORA) {
                perto.add(p.immutable());
                continue;
            }
            // a borda e irregular: linguas de luz em algumas direcoes, falhas em outras
            double a = Math.atan2(p.getZ() - centro.getZ(), p.getX() - centro.getX());
            double borda = RAIO_BORDA + 3.5D + 2.2D * Math.sin(a * 3.0D + fase) + 1.8D * Math.sin(a * 7.0D - fase * 2.0D);
            if (d <= borda && r.nextFloat() < 0.9F) {
                longe.add(p.immutable());
            }
        }
        LUZES.add(new Luz(mundo, centro.immutable(), mundo.getGameTime() + LUZ_DURA, RAIO_MAXIMO));
        // de fora para dentro: quem precisa olhar o vizinho para saber o que era encontra terreno limpo
        perto.sort(Comparator.comparingDouble(p -> -p.distSqr(centro)));
        boolean achou = false;
        int luzes = 0;
        for (BlockPos p : perto) {
            boolean era = sculk(mundo.getBlockState(p));
            if (curar(mundo, p)) {
                achou |= era;
                if (luzes < 90 && r.nextInt(3) == 0) {
                    luzes++;
                    brilho(mundo, p);
                }
            }
        }
        if (!longe.isEmpty()) {
            Onda o = new Onda();
            o.mundo = mundo;
            Map<BlockPos, Double> ordem = new HashMap<>();
            for (BlockPos p : longe) {
                ordem.put(p, Math.sqrt(p.distSqr(centro)) + r.nextDouble() * 7.0D);
            }
            longe.sort(Comparator.comparingDouble(ordem::get));
            o.fila = longe;
            o.duracao = 20 * 25;
            o.quem = quem == null ? null : quem.getUUID();
            o.achou = achou;
            ONDAS.add(o);
        }
        if (achou && quem != null) {
            defender(mundo, quem);
        }
    }

    /**
     * A luz de um Puro (o rastro e o raio das maos) cura na hora o sculk em volta de um ponto. Ao contrario do frasco, nao
     * chama tentaculo. Devolve quantos blocos curou.
     */
    public static int purificarPerto(ServerLevel mundo, net.minecraft.world.phys.Vec3 centro, double raio) {
        List<BlockPos> perto = new ArrayList<>();
        int r = (int) Math.ceil(raio);
        BlockPos meio = BlockPos.containing(centro);
        for (BlockPos p : BlockPos.betweenClosed(meio.offset(-r, -r, -r), meio.offset(r, r, r))) {
            if (p.getCenter().distanceToSqr(centro) <= raio * raio && !mundo.isOutsideBuildHeight(p) && chunk(mundo, p) != null) {
                BlockState b = mundo.getBlockState(p);
                if (sculk(b) || enfeite(b)) {
                    perto.add(p.immutable());
                }
            }
        }
        perto.sort(Comparator.comparingDouble(p -> -p.distSqr(meio)));
        int n = 0;
        for (BlockPos p : perto) {
            if (curar(mundo, p)) {
                brilho(mundo, p);
                n++;
            }
        }
        if (n > 0 && LUZES.stream().noneMatch(l -> l.mundo == mundo && l.raio >= r + 2 && l.centro.distSqr(meio) <= 4.0D)) {
            LUZES.add(new Luz(mundo, meio, mundo.getGameTime() + LUZ_DURA, r + 3));
        }
        return n;
    }

    private static void brilho(ServerLevel mundo, BlockPos p) {
        mundo.sendParticles(ParticleTypes.END_ROD, p.getX() + 0.5D, p.getY() + 1.1D, p.getZ() + 0.5D, 1, 0.3D, 0.1D, 0.3D, 0.02D);
    }

    /** Devolve o bloco ao que era antes do sculk. */
    private static boolean curar(ServerLevel mundo, BlockPos p) {
        LevelChunk c = chunk(mundo, p);
        if (c == null) {
            return false;
        }
        BlockState b = c.getBlockState(p);
        if (!sculk(b) && !enfeite(b) || Raiz.obraDoCaos(mundo, p)) {
            return false;
        }
        if (enfeite(b)) {
            BlockState raiz = Raiz.antes(mundo, p);
            mundo.setBlock(p, raiz != null ? raiz : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return true;
        }
        if (SculkDoCaos.curar(mundo, c, p) || CavernasDoCaos.curar(mundo, c, p)) {
            return true;
        }
        Registro reg = c.getData(REGISTRO);
        BlockState antes = reg.memoria.remove(p.asLong());
        boolean mancha = false;
        if (antes == null) {
            antes = Raiz.antes(mundo, p);
        }
        if (antes == null) {
            antes = adivinhar(mundo, p);
            mancha = b.is(Blocks.SCULK) && mundo.dimension() == Level.OVERWORLD && !reg.postos.contains(p.asLong());
        }
        mundo.setBlock(p, antes, Block.UPDATE_CLIENTS);
        reg.postos.remove(p.asLong());
        reg.renascidos.remove(p.asLong());
        if (mancha) {
            marcar(mundo, reg, new Volta(p.asLong(), antes, false,
                    mundo.getGameTime() + LUZ_DURA + mundo.getRandom().nextInt(20 * 60 * 5)));
        }
        c.setUnsaved(true);
        return true;
    }

    private static void marcar(ServerLevel mundo, Registro reg, Volta v) {
        reg.voltas.removeIf(o -> o.pos == v.pos);
        reg.voltas.add(v);
    }

    /**
     * Mancha que nasceu com o mapa: ninguem guardou o que havia ali. Vale o terreno mais perto que continua limpo, visto do
     * mesmo jeito (superficie com superficie, enterrado com enterrado).
     */
    private static BlockState adivinhar(ServerLevel mundo, BlockPos p) {
        boolean topo = aberto(mundo, p.above())
                && p.getY() >= mundo.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) - 2;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        Map<BlockState, Integer> votos = new HashMap<>();
        for (int r = 1; r <= 9; r++) {
            votos.clear();
            int alto = topo ? Math.min(r, 4) : Math.min(r, 2);
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    for (int dy = -alto; dy <= alto; dy++) {
                        if (Math.max(Math.max(Math.abs(dx), Math.abs(dz)), Math.abs(dy)) != r) {
                            continue;
                        }
                        m.set(p.getX() + dx, p.getY() + dy, p.getZ() + dz);
                        LevelChunk c = chunk(mundo, m);
                        if (c == null) {
                            continue;
                        }
                        BlockState b = c.getBlockState(m);
                        if (sculk(b) || b.isAir() || !b.is(BlockTags.SCULK_REPLACEABLE) || b.hasBlockEntity()
                                || aberto(mundo, m.above()) != topo && topo) {
                            continue;
                        }
                        votos.merge(b, 1, Integer::sum);
                    }
                }
            }
            if (!votos.isEmpty()) {
                BlockState b = votos.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
                // a terra seca em volta tambem e obra da mancha; e grama nao fica enterrada
                if (topo && b.is(Blocks.COARSE_DIRT)) {
                    return Blocks.GRASS_BLOCK.defaultBlockState();
                }
                return !topo && b.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState() : b;
            }
        }
        return (topo ? Blocks.GRASS_BLOCK : p.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
    }

    private static boolean aberto(ServerLevel mundo, BlockPos p) {
        return !mundo.getBlockState(p).isSolidRender(mundo, p);
    }

    // ------------------------------------------------------------------ quebrar e refazer

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void aoQuebrar(BlockEvent.BreakEvent evento) {
        if (!sculk(evento.getState()) || !(evento.getLevel() instanceof ServerLevel mundo)
                || mundo.dimension() != Level.OVERWORLD || !(evento.getPlayer() instanceof ServerPlayer p) || p.isCreative()) {
            return;
        }
        BlockPos pos = evento.getPos().immutable();
        LevelChunk c = chunk(mundo, pos);
        if (c == null || Raiz.obraDoCaos(mundo, pos)) {
            return;
        }
        Registro reg = c.getData(REGISTRO);
        if (reg.postos.remove(pos.asLong())) {
            c.setUnsaved(true);
            return;
        }
        boolean caos = SculkDoCaos.tem(c, pos) || CavernasDoCaos.tem(c, pos);
        if (!caos && !ehMancha(mundo, pos)) {
            return;
        }
        // o da raiz tambem: ela espalha uma vez so. Se secar antes, o lugar ja tera o bloco de antes e nada volta
        marcar(mundo, reg, new Volta(pos.asLong(), Blocks.AIR.defaultBlockState(), caos,
                mundo.getGameTime() + QUEBRADA_VOLTA + mundo.getRandom().nextInt(QUEBRADA_VOLTA)));
        c.setUnsaved(true);
        defender(mundo, p);
    }

    private static boolean ehMancha(ServerLevel mundo, BlockPos pos) {
        // os que ja foram quebrados e vao voltar contam: senao, minerando a mancha toda, os ultimos nao voltavam
        LongOpenHashSet voltando = new LongOpenHashSet();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                LevelChunk c = mundo.getChunkSource().getChunkNow((pos.getX() >> 4) + dx, (pos.getZ() >> 4) + dz);
                if (c != null && c.hasData(REGISTRO)) {
                    c.getData(REGISTRO).voltas.forEach(v -> voltando.add(v.pos));
                }
            }
        }
        int n = 0;
        for (BlockPos q : BlockPos.betweenClosed(pos.offset(-3, -3, -3), pos.offset(3, 3, 3))) {
            BlockState b = mundo.getBlockState(q);
            // o tronco e as folhas negras so nascem em volta das manchas do mapa
            if (b.is(br.csmp.core.CsmpRegistro.TRONCO_NEGRO.get()) || b.is(br.csmp.core.CsmpRegistro.FOLHAS_NEGRAS.get())
                    || (sculk(b) || voltando.contains(q.asLong())) && ++n >= MINIMO_DA_MANCHA) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void aoColocar(BlockEvent.EntityPlaceEvent evento) {
        if (evento.getLevel() instanceof ServerLevel mundo && evento.getPlacedBlock().is(Blocks.SCULK)
                && evento.getEntity() instanceof ServerPlayer p && !p.isCreative()) {
            LevelChunk c = chunk(mundo, evento.getPos());
            if (c != null) {
                c.getData(REGISTRO).postos.add(evento.getPos().asLong());
                c.setUnsaved(true);
            }
        }
    }

    /** O sculk que se refez nao da nada: senao seria uma fazenda sem fim. */
    @SubscribeEvent
    public static void semGanho(BlockDropsEvent evento) {
        if (!evento.getState().is(Blocks.SCULK)) {
            return;
        }
        LevelChunk c = chunk(evento.getLevel(), evento.getPos());
        if (c != null && c.hasData(REGISTRO) && c.getData(REGISTRO).renascidos.remove(evento.getPos().asLong())) {
            evento.setDroppedExperience(0);
            evento.getDrops().clear();
            c.setUnsaved(true);
        }
    }

    /** A mancha se defende: um tentaculo sai do chao perto de quem mexeu nela. */
    private static void defender(ServerLevel mundo, ServerPlayer p) {
        long agora = mundo.getGameTime();
        if (Arauto.eh(p) || p.isCreative() || p.isSpectator() || agora < DEFENDEU.getOrDefault(p.getUUID(), 0L)) {
            return;
        }
        if (TentaculoEntity.nascer(mundo, p, false)) {
            DEFENDEU.put(p.getUUID(), agora + DEFESA_RECARGA);
        }
    }

    // ------------------------------------------------------------------ o tempo

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        MinecraftServer servidor = evento.getServer();
        int t = servidor.getTickCount();
        if (t % 2 == 0 && !ONDAS.isEmpty()) {
            espalharLuz();
        }
        if (t % 20 != 7) {
            return;
        }
        ServerLevel mundo = servidor.overworld();
        LUZES.removeIf(l -> l.mundo.getGameTime() > l.ate);
        if (mundo.players().isEmpty()) {
            return;
        }
        refazer(mundo);
        if (ServerCaos.ler(servidor) >= CAOS_DOS_TENTACULOS) {
            cacar(mundo, ServerCaos.ler(servidor));
        } else {
            PROXIMO.clear();
        }
    }

    private static void espalharLuz() {
        Iterator<Onda> it = ONDAS.iterator();
        while (it.hasNext()) {
            Onda o = it.next();
            o.passo += 2;
            // devagar no comeco e no fim, com pausas: a cura anda aos trancos
            double f = Math.min(1.0D, o.passo / (double) o.duracao);
            int meta = (int) Math.ceil(o.fila.size() * Math.min(1.0D, f + 0.05D * Math.sin(f * 28.0D)));
            int n = 0;
            while (o.feitos < meta && n++ < 60) {
                BlockPos p = o.fila.get(o.feitos++);
                boolean era = sculk(o.mundo.getBlockState(p));
                if (curar(o.mundo, p)) {
                    if (era && !o.achou) {
                        o.achou = true;
                        if (o.quem != null && o.mundo.getPlayerByUUID(o.quem) instanceof ServerPlayer j) {
                            defender(o.mundo, j);
                        }
                    }
                    if (o.mundo.random.nextInt(3) == 0) {
                        brilho(o.mundo, p);
                    }
                    if (o.mundo.random.nextInt(24) == 0) {
                        o.mundo.playSound(null, p, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7F,
                                0.9F + o.mundo.random.nextFloat() * 0.5F);
                    }
                }
            }
            if (o.feitos >= o.fila.size()) {
                it.remove();
            }
        }
    }

    private static void refazer(ServerLevel mundo) {
        long agora = mundo.getGameTime();
        Set<Long> vistos = new HashSet<>();
        for (ServerPlayer j : mundo.players()) {
            ChunkPos centro = j.chunkPosition();
            for (int dx = -RAIO_CHUNKS; dx <= RAIO_CHUNKS; dx++) {
                for (int dz = -RAIO_CHUNKS; dz <= RAIO_CHUNKS; dz++) {
                    LevelChunk c = mundo.getChunkSource().getChunkNow(centro.x + dx, centro.z + dz);
                    if (c == null || !c.hasData(REGISTRO) || !vistos.add(c.getPos().toLong())) {
                        continue;
                    }
                    Registro reg = c.getData(REGISTRO);
                    int feitos = 0;
                    for (int i = reg.voltas.size() - 1; i >= 0 && feitos < VOLTAS_POR_VEZ; i--) {
                        Volta v = reg.voltas.get(i);
                        if (agora < v.quando) {
                            continue;
                        }
                        feitos++;
                        reg.voltas.remove(i);
                        c.setUnsaved(true);
                        voltar(mundo, c, reg, v, agora);
                    }
                }
            }
        }
    }

    private static void voltar(ServerLevel mundo, LevelChunk c, Registro reg, Volta v, long agora) {
        BlockPos p = BlockPos.of(v.pos);
        BlockState b = c.getBlockState(p);
        boolean quebrada = v.antes.isAir();
        if (quebrada ? !(b.isAir() || b.canBeReplaced() && b.getFluidState().isEmpty()) : !b.is(v.antes.getBlock())) {
            return;   // alguem pos outra coisa ali
        }
        if (v.caos && !SculkDoCaos.tem(c, p) && !CavernasDoCaos.tem(c, p)) {
            return;   // o caos baixou e o sculk dele ja recuou
        }
        if (protegido(mundo, p) || !mundo.getEntitiesOfClass(LivingEntity.class, new AABB(p)).isEmpty()) {
            reg.voltas.add(new Volta(v.pos, v.antes, v.caos, agora + 200));
            return;
        }
        mundo.setBlock(p, Blocks.SCULK.defaultBlockState(), Block.UPDATE_CLIENTS);
        reg.renascidos.add(v.pos);
        mundo.sendParticles(ParticleTypes.SCULK_CHARGE_POP, p.getX() + 0.5D, p.getY() + 1.05D, p.getZ() + 0.5D, 4, 0.3D, 0.05D,
                0.3D, 0.01D);
        mundo.playSound(null, p, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.BLOCKS, 0.8F, 0.7F + mundo.random.nextFloat() * 0.3F);
    }

    /** 75 a 100% de caos: o sculk caca os Puros. A cada 1,5 a 2 min em 75%; 35 a 65 s em 100%. */
    private static void cacar(ServerLevel mundo, int caos) {
        long agora = mundo.getGameTime();
        double f = Math.min(1.0D, (caos - CAOS_DOS_TENTACULOS) / 25.0D);
        for (ServerPlayer p : mundo.players()) {
            if (p.isCreative() || p.isSpectator() || !p.isAlive() || Arauto.eh(p)) {
                continue;
            }
            Long quando = PROXIMO.get(p.getUUID());
            if (quando != null && agora < quando) {
                continue;
            }
            int espera = (int) (1800 - 1100 * f) + mundo.random.nextInt(600);
            if (quando != null && !TentaculoEntity.nascer(mundo, p, true)) {
                espera = 100;   // nao ha sculk por perto agora
            }
            PROXIMO.put(p.getUUID(), agora + espera);
        }
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        LUZES.clear();
        ONDAS.clear();
        DEFENDEU.clear();
        PROXIMO.clear();
    }
}
