package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * As raizes de sculk que os Arautos plantam (a Semente Abissal da missao 1 e o Coracao de Raiz da missao 2). Cada raiz
 * espalha sculk pela superficie, em aneis, e guarda o bloco que havia em cada lugar. Quando a raiz seca (o bloco
 * central foi quebrado, o Monolito proximo caiu ou o seculo Sculk terminou), tudo volta a ser como era, aos poucos.
 * So vira sculk o que e terra, areia, pedra natural, cascalho, neve, argila e lama: construcoes nao sao tocadas.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Raiz {
    static final int TIPO_SEMENTE = 0;
    static final int TIPO_CORACAO = 1;
    /** Raio final do Coracao de Raiz (missao 2 cumprida quando chega aqui). */
    static final int RAIO_CORACAO = 50;
    static final int RAIO_SEMENTE = 6;
    /** Caos do Coracao de Raiz, em centesimos de ponto: 1 ao plantar e 0,1 a cada passo que o sculk avanca (6 no total). */
    private static final int CAOS_AO_PLANTAR = 100, CAOS_POR_PASSO = 10;
    private static final int PASSO = 240;
    private static final int UPDATE = Block.UPDATE_CLIENTS;

    static final class Uma {
        ResourceKey<Level> mundo;
        BlockPos pos;
        UUID dono;
        int tipo;
        int raio;
        int raioMax;
        boolean secando;
        /** Ate que raio ela ja somou caos (encolher e crescer de novo nao soma outra vez). */
        int contado;
        long proximo;
        final Map<Long, Integer> originais = new LinkedHashMap<>();
        final List<BlockState> paleta = new ArrayList<>();

        int indice(BlockState b) {
            int i = paleta.indexOf(b);
            if (i < 0) {
                paleta.add(b);
                i = paleta.size() - 1;
            }
            return i;
        }

        void guardar(ServerLevel mundo, BlockPos p) {
            originais.putIfAbsent(p.asLong(), indice(mundo.getBlockState(p)));
        }
    }

    static final class Salvas extends SavedData {
        private static final SavedData.Factory<Salvas> FABRICA = new SavedData.Factory<>(Salvas::new, Salvas::ler, null);
        final List<Uma> todas = new ArrayList<>();

        static Salvas de(MinecraftServer servidor) {
            return servidor.overworld().getDataStorage().computeIfAbsent(FABRICA, "csmp_raizes");
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
            ListTag lista = new ListTag();
            for (Uma u : todas) {
                CompoundTag t = new CompoundTag();
                t.putString("mundo", u.mundo.location().toString());
                t.putLong("pos", u.pos.asLong());
                if (u.dono != null) {
                    t.putUUID("dono", u.dono);
                }
                t.putInt("tipo", u.tipo);
                t.putInt("raio", u.raio);
                t.putInt("raioMax", u.raioMax);
                t.putBoolean("secando", u.secando);
                t.putInt("contado", u.contado);
                long[] pos = new long[u.originais.size()];
                int[] idx = new int[pos.length];
                int i = 0;
                for (Map.Entry<Long, Integer> e : u.originais.entrySet()) {
                    pos[i] = e.getKey();
                    idx[i++] = e.getValue();
                }
                t.put("posicoes", new LongArrayTag(pos));
                t.put("originais", new IntArrayTag(idx));
                ListTag paleta = new ListTag();
                for (BlockState b : u.paleta) {
                    paleta.add(NbtUtils.writeBlockState(b));
                }
                t.put("paleta", paleta);
                lista.add(t);
            }
            tag.put("raizes", lista);
            return tag;
        }

        static Salvas ler(CompoundTag tag, HolderLookup.Provider registros) {
            Salvas s = new Salvas();
            var blocos = registros.lookupOrThrow(Registries.BLOCK);
            ListTag lista = tag.getList("raizes", Tag.TAG_COMPOUND);
            for (int k = 0; k < lista.size(); k++) {
                CompoundTag t = lista.getCompound(k);
                Uma u = new Uma();
                u.mundo = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.getString("mundo")));
                u.pos = BlockPos.of(t.getLong("pos"));
                u.dono = t.hasUUID("dono") ? t.getUUID("dono") : null;
                u.tipo = t.getInt("tipo");
                u.raio = t.getInt("raio");
                u.raioMax = t.getInt("raioMax");
                u.secando = t.getBoolean("secando");
                u.contado = t.contains("contado") ? t.getInt("contado") : u.raio;
                ListTag paleta = t.getList("paleta", Tag.TAG_COMPOUND);
                for (int i = 0; i < paleta.size(); i++) {
                    u.paleta.add(NbtUtils.readBlockState(blocos, paleta.getCompound(i)));
                }
                long[] pos = t.getLongArray("posicoes");
                int[] idx = t.getIntArray("originais");
                for (int i = 0; i < pos.length && i < idx.length; i++) {
                    u.originais.put(pos[i], idx[i]);
                }
                s.todas.add(u);
            }
            return s;
        }
    }

    private Raiz() {}

    // ------------------------------------------------------------------ plantar

    /** Planta uma raiz. O bloco em {@code pos} vira o centro (Catalisador de sculk ou Coracao de Raiz). */
    static Uma plantar(ServerLevel mundo, BlockPos pos, UUID dono, int tipo, int raioMax) {
        Uma u = new Uma();
        u.mundo = mundo.dimension();
        u.pos = pos.immutable();
        u.dono = dono;
        u.tipo = tipo;
        u.raioMax = raioMax;
        u.proximo = mundo.getGameTime() + 40;
        u.guardar(mundo, pos);
        mundo.setBlock(pos, tipo == TIPO_CORACAO ? CsmpRegistro.CORACAO_DE_RAIZ.get().defaultBlockState()
                : Blocks.SCULK_CATALYST.defaultBlockState(), Block.UPDATE_ALL);
        Salvas s = Salvas.de(mundo.getServer());
        s.todas.add(u);
        s.setDirty();
        if (tipo == TIPO_CORACAO) {
            br.csmp.core.ServerCaos.ajustar(mundo.getServer(), CAOS_AO_PLANTAR);
        }
        return u;
    }

    /** A raiz deste Arauto plantada neste ponto, se ainda esta viva. */
    static Uma em(MinecraftServer servidor, UUID dono, int tipo, BlockPos pos) {
        for (Uma u : Salvas.de(servidor).todas) {
            if (!u.secando && u.tipo == tipo && dono.equals(u.dono) && u.pos.equals(pos)) {
                return u;
            }
        }
        return null;
    }

    /** Este Arauto tem uma raiz deste tipo que ainda nao chegou ao tamanho final? (Uma de cada vez.) */
    static boolean crescendo(MinecraftServer servidor, UUID dono, int tipo) {
        for (Uma u : Salvas.de(servidor).todas) {
            if (!u.secando && u.tipo == tipo && dono.equals(u.dono) && u.raio < Math.min(u.raioMax, Progresso.raioMaximo(servidor))) {
                return true;
            }
        }
        return false;
    }

    /** A raiz deste Arauto (do tipo pedido) que ainda esta viva. */
    static Uma de(MinecraftServer servidor, UUID dono, int tipo) {
        for (Uma u : Salvas.de(servidor).todas) {
            if (!u.secando && u.tipo == tipo && dono.equals(u.dono)) {
                return u;
            }
        }
        return null;
    }

    /** O que havia em {@code p} antes de uma raiz viva o tomar; null se nao foi uma raiz. */
    public static BlockState antes(ServerLevel mundo, BlockPos p) {
        for (Uma u : Salvas.de(mundo.getServer()).todas) {
            if (u.mundo == mundo.dimension()) {
                Integer i = u.originais.get(p.asLong());
                if (i != null && !u.pos.equals(p)) {
                    return u.paleta.get(i);
                }
            }
        }
        return null;
    }

    /** Este bloco faz parte de um Monolito, de uma arena de pe ou do centro de uma raiz? A luz do frasco nao desmancha isso. */
    public static boolean obraDoCaos(ServerLevel mundo, BlockPos p) {
        if (Monolito.dono(mundo, p) != null || ArenaSculk.protegido(mundo, p)) {
            return true;
        }
        for (Uma u : Salvas.de(mundo.getServer()).todas) {
            if (u.mundo == mundo.dimension() && u.pos.equals(p)) {
                return true;
            }
        }
        return false;
    }

    static void deixarCrescer(MinecraftServer servidor, Uma u, int raioMax) {
        u.raioMax = raioMax;
        Salvas.de(servidor).setDirty();
    }

    static void secar(MinecraftServer servidor, Uma u) {
        if (!u.secando) {
            u.secando = true;
            Salvas.de(servidor).setDirty();
        }
    }

    /** Todas as raizes perto (o Monolito caiu): secam. */
    static void secarPerto(ServerLevel mundo, BlockPos centro, double raio) {
        for (Uma u : Salvas.de(mundo.getServer()).todas) {
            if (u.mundo == mundo.dimension() && u.pos.distSqr(centro) < raio * raio) {
                u.secando = true;
            }
        }
        Salvas.de(mundo.getServer()).setDirty();
    }

    static void secarTudo(MinecraftServer servidor) {
        for (Uma u : Salvas.de(servidor).todas) {
            u.secando = true;
        }
        Salvas.de(servidor).setDirty();
    }

    /** O bloco central foi quebrado. */
    static void centroQuebrado(ServerLevel mundo, BlockPos pos) {
        for (Uma u : Salvas.de(mundo.getServer()).todas) {
            if (!u.secando && u.mundo == mundo.dimension() && u.pos.equals(pos)) {
                u.secando = true;
                mundo.playSound(null, pos, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.BLOCKS, 2.0F, 0.5F);
                Salvas.de(mundo.getServer()).setDirty();
                Missao.raizPerdida(mundo.getServer(), u);
            }
        }
    }

    // ------------------------------------------------------------------ o tempo

    @SubscribeEvent
    public static void aoTick(LevelTickEvent.Post evento) {
        if (!(evento.getLevel() instanceof ServerLevel mundo)) {
            return;
        }
        Salvas s = Salvas.de(mundo.getServer());
        if (s.todas.isEmpty()) {
            return;
        }
        long agora = mundo.getGameTime();
        Iterator<Uma> it = s.todas.iterator();
        while (it.hasNext()) {
            Uma u = it.next();
            if (u.mundo != mundo.dimension() || !mundo.isLoaded(u.pos)) {
                continue;
            }
            if (u.secando) {
                if (secarUmPouco(mundo, u)) {
                    it.remove();
                }
                s.setDirty();
                continue;
            }
            int limite = Math.min(u.raioMax, Progresso.raioMaximo(mundo.getServer()));
            if (u.raio > limite && agora % 10 == 0) {
                encolher(mundo, u, limite); // as bordas da infeccao secam
                s.setDirty();
            }
            if (agora >= u.proximo) {
                u.proximo = agora + Math.max(40, (int) (PASSO / Progresso.fatorRaiz(mundo.getServer())));
                if (u.raio < limite) {
                    u.raio++;
                    anel(mundo, u, u.raio);
                    if (u.tipo == TIPO_CORACAO && u.raio > u.contado) {
                        u.contado = u.raio;
                        br.csmp.core.ServerCaos.ajustar(mundo.getServer(), CAOS_POR_PASSO);
                    }
                    s.setDirty();
                }
                pulsar(mundo, u);
            }
        }
    }

    private static void pulsar(ServerLevel mundo, Uma u) {
        mundo.sendParticles(ParticleTypes.SCULK_SOUL, u.pos.getX() + 0.5D, u.pos.getY() + 1.1D, u.pos.getZ() + 0.5D, 3, 0.2D,
                0.1D, 0.2D, 0.02D);
        mundo.playSound(null, u.pos, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 1.0F, 0.7F);
    }

    /** Converte o anel de raio {@code r} (superficie e, na Furia, cavernas logo abaixo). */
    private static void anel(ServerLevel mundo, Uma u, int r) {
        boolean furia = Progresso.furia(mundo.getServer());
        int cx = u.pos.getX(), cz = u.pos.getZ();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > r || d <= r - 1) {
                    continue;
                }
                if (mundo.random.nextFloat() > 0.78F) {
                    continue; // fica com buracos, organico
                }
                int x = cx + dx, z = cz + dz;
                int topo = mundo.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                if (Math.abs(topo - u.pos.getY()) > 18) {
                    continue;
                }
                BlockPos chao = new BlockPos(x, topo, z);
                BlockState b = mundo.getBlockState(chao);
                BlockPos cima = chao.above();
                BlockState c = mundo.getBlockState(cima);
                if (!natural(b)) {
                    // talvez o topo seja uma planta ou neve: olha um abaixo
                    if (c.isAir() && (b.canBeReplaced() || b.is(BlockTags.REPLACEABLE_BY_TREES))) {
                        cima = chao;
                        chao = chao.below();
                        b = mundo.getBlockState(chao);
                        c = mundo.getBlockState(cima);
                    }
                    if (!natural(b)) {
                        continue;
                    }
                }
                if (mundo.getBlockEntity(chao) != null) {
                    continue;
                }
                if (!c.isAir() && (c.canBeReplaced() || c.is(BlockTags.REPLACEABLE_BY_TREES)) && mundo.getBlockEntity(cima) == null) {
                    u.guardar(mundo, cima);
                    mundo.setBlock(cima, Blocks.AIR.defaultBlockState(), UPDATE);
                }
                u.guardar(mundo, chao);
                mundo.setBlock(chao, Blocks.SCULK.defaultBlockState(), UPDATE);
                if (furia) {
                    cavernas(mundo, u, chao);
                }
            }
        }
    }

    /** Na Furia, a pedra das cavernas logo abaixo tambem vira sculk. */
    private static void cavernas(ServerLevel mundo, Uma u, BlockPos chao) {
        BlockPos.MutableBlockPos p = chao.mutable();
        for (int i = 0; i < 28; i++) {
            p.move(0, -1, 0);
            BlockState b = mundo.getBlockState(p);
            if (!b.is(BlockTags.BASE_STONE_OVERWORLD) || mundo.random.nextFloat() > 0.55F) {
                continue;
            }
            if (mundo.getBlockState(p.below()).isAir() || mundo.getBlockState(p.above()).isAir()) {
                u.guardar(mundo, p);
                mundo.setBlock(p, Blocks.SCULK.defaultBlockState(), UPDATE);
            }
        }
    }

    private static boolean natural(BlockState b) {
        return b.is(BlockTags.DIRT) || b.is(BlockTags.SAND) || b.is(BlockTags.BASE_STONE_OVERWORLD) || b.is(Blocks.GRAVEL)
                || b.is(Blocks.SNOW_BLOCK) || b.is(Blocks.CLAY) || b.is(Blocks.MUD) || b.is(Blocks.SANDSTONE)
                || b.is(Blocks.RED_SANDSTONE) || b.is(Blocks.TERRACOTTA) || b.is(Blocks.DIRT_PATH);
    }

    /** Devolve um lote de blocos ao que eram (do ultimo para o primeiro). True quando acabou. */
    private static boolean secarUmPouco(ServerLevel mundo, Uma u) {
        List<Long> chaves = new ArrayList<>(u.originais.keySet());
        int lote = Math.max(12, chaves.size() / 300 + 1);
        for (int i = 0; i < lote && !chaves.isEmpty(); i++) {
            long k = chaves.remove(chaves.size() - 1);
            int idx = u.originais.remove(k);
            BlockPos p = BlockPos.of(k);
            BlockState agora = mundo.getBlockState(p);
            if (agora.is(Blocks.SCULK) || agora.is(Blocks.SCULK_CATALYST) || agora.is(CsmpRegistro.CORACAO_DE_RAIZ.get())
                    || agora.is(Blocks.SCULK_VEIN) || agora.isAir()) {
                mundo.setBlock(p, u.paleta.get(idx), UPDATE);
                if (mundo.random.nextInt(8) == 0) {
                    mundo.sendParticles(ParticleTypes.SCULK_SOUL, p.getX() + 0.5D, p.getY() + 1.0D, p.getZ() + 0.5D, 1, 0.2D, 0.1D,
                            0.2D, 0.02D);
                }
            }
        }
        return u.originais.isEmpty();
    }

    /** Devolve o que passou do raio permitido. */
    private static void encolher(ServerLevel mundo, Uma u, int limite) {
        int feitos = 0;
        Iterator<Map.Entry<Long, Integer>> it = u.originais.entrySet().iterator();
        while (it.hasNext() && feitos < 60) {
            Map.Entry<Long, Integer> e = it.next();
            BlockPos p = BlockPos.of(e.getKey());
            double dx = p.getX() - u.pos.getX(), dz = p.getZ() - u.pos.getZ();
            if (dx * dx + dz * dz <= (double) limite * limite) {
                continue;
            }
            BlockState agora = mundo.getBlockState(p);
            if (agora.is(Blocks.SCULK) || agora.isAir()) {
                mundo.setBlock(p, u.paleta.get(e.getValue()), UPDATE);
            }
            it.remove();
            feitos++;
        }
        if (feitos == 0) {
            u.raio = limite;
        }
    }

    /** O Catalisador da Semente e um bloco comum: quebra-lo tambem mata a raiz. */
    @SubscribeEvent
    public static void aoQuebrar(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent evento) {
        if (evento.getLevel() instanceof ServerLevel sm && evento.getState().is(Blocks.SCULK_CATALYST)) {
            centroQuebrado(sm, evento.getPos());
        }
    }

    static int quantas(MinecraftServer servidor) {
        return Salvas.de(servidor).todas.size();
    }
}
