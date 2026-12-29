package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.CsmpSons;
import br.csmp.core.comando.Msg;
import br.csmp.core.mundo.TeleporteSculk;
import br.csmp.core.pureza.TeleportePureza;
import br.csmp.core.santuario.TremorPayload;
import br.csmp.core.vazio.Vazio;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Nivel 4: a arena. Uma esfera de sculk se fecha bloco por bloco em volta do Arauto e vira um coliseu, com arquibancada,
 * plateia e lanternas de almas. Quem estava dentro fica preso ali; ela so se abre quando alguem la dentro morre.
 * <p>
 * Os blocos sao de verdade, entao tudo o que havia no lugar e anotado e gravado em disco <b>antes</b> de o primeiro
 * bloco mudar: ao abrir, ao desligar o servidor ou ao ligar de novo depois de uma queda, o terreno volta como era. Bloco
 * com inventario, bloco indestrutivel e parede com quadro ou moldura nao sao tocados.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class ArenaSculk {
    static final int NIVEL = 4;
    static final String CHAVE = "csmp_arena_pronta";
    private static final String DENTRO = "csmp_na_arena";
    private static final int RECARGA = 20 * 60 * 30;     // 30 minutos
    private static final int RAIO = 17;
    private static final double FOSSO = 11.5D;           // onde o piso acaba e a mureta comeca
    private static final int PUXAR = 14;                 // o fosso ja esta aberto: todos vao para dentro dele
    private static final int FORMADA = 70;
    private static final int MORTE_ABRE = 60;            // ticks entre a morte e a abertura
    private static final int ABANDONO = 20 * 60 * 10;     // ninguem la dentro, de modo nenhum, por 10 minutos
    private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final int POR_TICK = 450;

    private enum Fase { FORMANDO, LUTA, ABRINDO }

    private static final class Peca {
        final BlockPos pos;
        final BlockState antes;
        final BlockState novo;
        final int quando;

        Peca(BlockPos pos, BlockState antes, BlockState novo, int quando) {
            this.pos = pos;
            this.antes = antes;
            this.novo = novo;
            this.quando = quando;
        }
    }

    private static final class Arena {
        ServerLevel mundo;
        BlockPos centro;            // os pes do Arauto; o piso fica um bloco abaixo
        UUID dono;
        boolean forcada;            // aberta por comando: pode ter uma pessoa so
        List<Peca> pecas;
        CompoundTag salvo;
        Fase fase = Fase.FORMANDO;
        int t;
        int feitas;
        int abrirEm = -1;
        int vazia;
        int animo;
        int coro;                   // plateia batendo o pe junto
        int falaPeso;               // o som da arena que esta tocando, e ate quando
        int falaAte;
        int criticoEm = -1;
        UUID critico;               // quem acabou de acertar um critico
        final Set<UUID> porUmFio = new HashSet<>();
        final java.util.Map<UUID, UUID> derrubados = new java.util.HashMap<>();   // caido -> quem derrubou
        final Set<UUID> presos = new HashSet<>();
        final List<PlateiaEntity> plateia = new ArrayList<>();

        Vec3 meio() {
            return Vec3.atBottomCenterOf(centro);
        }

        boolean contem(Level nivel, double x, double y, double z, double folga) {
            double r = RAIO + folga;
            return nivel == mundo && meio().distanceToSqr(x, y, z) <= r * r;
        }
    }

    private static final List<Arena> ARENAS = new ArrayList<>();

    private ArenaSculk() {}

    public static boolean dentro(ServerPlayer p) {
        return de(p) != null;
    }

    private static Arena de(Entity e) {
        for (Arena a : ARENAS) {
            if (a.presos.contains(e.getUUID())) {
                return a;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ o que havia antes, em disco

    private static final class Salvos extends SavedData {
        private static final SavedData.Factory<Salvos> FABRICA = new SavedData.Factory<>(Salvos::new, Salvos::ler, null);
        final List<CompoundTag> todas = new ArrayList<>();

        static Salvos de(MinecraftServer servidor) {
            return servidor.overworld().getDataStorage().computeIfAbsent(FABRICA, "csmp_arenas");
        }

        private static Salvos ler(CompoundTag tag, HolderLookup.Provider registros) {
            Salvos s = new Salvos();
            for (Tag t : tag.getList("arenas", Tag.TAG_COMPOUND)) {
                s.todas.add((CompoundTag) t);
            }
            return s;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
            ListTag lista = new ListTag();
            lista.addAll(todas);
            tag.put("arenas", lista);
            return tag;
        }
    }

    private static CompoundTag gravar(Arena a) {
        List<BlockState> paleta = new ArrayList<>();
        long[] lugares = new long[a.pecas.size()];
        int[] antes = new int[a.pecas.size()];
        for (int i = 0; i < lugares.length; i++) {
            Peca p = a.pecas.get(i);
            int k = paleta.indexOf(p.antes);
            if (k < 0) {
                k = paleta.size();
                paleta.add(p.antes);
            }
            lugares[i] = p.pos.asLong();
            antes[i] = k;
        }
        CompoundTag t = new CompoundTag();
        t.putString("mundo", a.mundo.dimension().location().toString());
        t.putLongArray("lugares", lugares);
        t.putIntArray("antes", antes);
        ListTag lista = new ListTag();
        for (BlockState b : paleta) {
            lista.add(NbtUtils.writeBlockState(b));
        }
        t.put("paleta", lista);
        return t;
    }

    /** Sobrou de uma queda do servidor: devolve o terreno de uma vez. */
    @SubscribeEvent
    public static void aoLigar(ServerStartedEvent evento) {
        MinecraftServer servidor = evento.getServer();
        ARENAS.clear();
        Salvos s = Salvos.de(servidor);
        if (s.todas.isEmpty()) {
            return;
        }
        for (CompoundTag t : s.todas) {
            ResourceLocation id = ResourceLocation.tryParse(t.getString("mundo"));
            ServerLevel mundo = id == null ? null : servidor.getLevel(ResourceKey.create(Registries.DIMENSION, id));
            if (mundo == null) {
                continue;
            }
            var blocos = mundo.registryAccess().lookupOrThrow(Registries.BLOCK);
            List<BlockState> paleta = new ArrayList<>();
            for (Tag b : t.getList("paleta", Tag.TAG_COMPOUND)) {
                paleta.add(NbtUtils.readBlockState(blocos, (CompoundTag) b));
            }
            long[] lugares = t.getLongArray("lugares");
            int[] antes = t.getIntArray("antes");
            for (int i = 0; i < lugares.length && i < antes.length; i++) {
                devolver(mundo, BlockPos.of(lugares[i]), paleta.get(antes[i]));
            }
            Arauto.LOG.info("Arena de sculk que sobrou de uma queda foi desfeita ({} blocos)", lugares.length);
        }
        s.todas.clear();
        s.setDirty();
    }

    @SubscribeEvent
    public static void aoDesligar(ServerStoppingEvent evento) {
        for (Arena a : ARENAS) {
            for (Peca p : emOrdemDeVolta(a)) {
                devolver(a.mundo, p.pos, p.antes);
            }
            encerrar(a);
        }
        ARENAS.clear();
    }

    private static void devolver(ServerLevel mundo, BlockPos pos, BlockState antes) {
        if (mundo.getBlockEntity(pos) == null) {   // tumulo ou bau que apareceu ali: fica
            mundo.setBlock(pos, antes, UPDATE);
        }
    }

    /** Primeiro some o que nao existia (do alto para baixo); depois o terreno volta de baixo para cima, com apoio. */
    private static List<Peca> emOrdemDeVolta(Arena a) {
        List<Peca> l = new ArrayList<>(a.pecas);
        l.sort(Comparator.comparingInt(p -> p.antes.isAir() ? -p.pos.getY() - 100_000 : p.pos.getY()));
        return l;
    }

    // ------------------------------------------------------------------ a tecla

    static void tecla(ServerPlayer p) {
        if (Arauto.nivel(p) < NIVEL || !p.isAlive() || p.isSpectator() || dentro(p)) {
            return;
        }
        long agora = p.server.overworld().getGameTime();
        long falta = p.getPersistentData().getLong(CHAVE) - agora;
        if (falta > 0) {
            long s = (falta + 19) / 20;
            NucleoEntity.sussurro(p, "A plateia ainda dorme: " + s / 60 + "min " + s % 60 + "s.");
            return;
        }
        String nao = erguer(p, false);
        if (nao != null) {
            NucleoEntity.sussurro(p, nao);
            return;
        }
        p.getPersistentData().putLong(CHAVE, agora + RECARGA);
    }

    private static boolean lutador(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !p.isCreative() && !Juizo.caido(p)
                && !TeleporteSculk.viajando(p) && !TeleportePureza.viajando(p);
    }

    /** Ergue a arena em volta do jogador. Devolve o motivo se nao der, ou null. */
    private static String erguer(ServerPlayer p, boolean forcada) {
        ServerLevel mundo = p.serverLevel();
        if (Juizo.caido(p) || TeleporteSculk.viajando(p) || TeleportePureza.viajando(p)) {
            return "Seu corpo não obedece.";
        }
        if (Vazio.eh(mundo)) {
            return "Aqui nada responde.";
        }
        if (!p.onGround() && !forcada) {
            return "Você precisa estar com os pés no chão.";
        }
        BlockPos c = p.blockPosition();
        if (c.getY() - 2 < mundo.getMinBuildHeight() || c.getY() + RAIO + 1 >= mundo.getMaxBuildHeight()) {
            return "Não há espaço para a arena nesta altura.";
        }
        if (Monolito.perto(mundo, p.getX(), p.getZ(), 64.0D) != null) {
            return "O Monolito não divide o seu palco.";
        }
        for (Arena o : ARENAS) {
            if (o.mundo == mundo && o.centro.distSqr(c) < (RAIO * 2 + 4) * (RAIO * 2 + 4)) {
                return "Já existe uma arena perto demais.";
            }
        }
        Arena a = new Arena();
        a.mundo = mundo;
        a.centro = c;
        a.dono = p.getUUID();
        a.forcada = forcada;
        for (ServerPlayer o : mundo.players()) {
            if (o == p || (lutador(o) && o.getY() > c.getY() - 5 && a.contem(mundo, o.getX(), o.getY(), o.getZ(), -1.0D))) {
                a.presos.add(o.getUUID());
            }
        }
        if (a.presos.size() < 2 && !forcada) {
            return "Não há ninguém para a arena.";
        }
        a.pecas = planta(a);
        a.salvo = gravar(a);
        Salvos s = Salvos.de(p.server);
        s.todas.add(a.salvo);
        s.setDirty();
        p.server.overworld().getDataStorage().save();   // em disco antes de o primeiro bloco mudar
        ARENAS.add(a);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new ArautoPayloads.Gesto(p.getId(), 0));

        som(a, SoundEvents.WARDEN_ROAR, 4.0F, 0.6F);
        som(a, SoundEvents.SCULK_CATALYST_BLOOM, 4.0F, 0.5F);
        tocar(a, CsmpSons.ARENA_ABERTURA.get(), 5, 160);
        trilha(a);
        StringBuilder nomes = new StringBuilder();
        for (UUID id : a.presos) {
            ServerPlayer o = p.server.getPlayerList().getPlayer(id);
            if (o != null) {
                o.stopRiding();
                o.getPersistentData().putBoolean(DENTRO, true);
                PacketDistributor.sendToPlayer(o, new TremorPayload(FORMADA, 1.1F));
                Cerco.titulo(o, Component.literal("Arena de Sculk").withStyle(ChatFormatting.DARK_AQUA),
                        Component.literal("Só uma morte a abre.").withStyle(ChatFormatting.AQUA));
                nomes.append(nomes.isEmpty() ? "" : ", ").append(o.getGameProfile().getName());
            }
        }
        ArautoLog.evento("Arena", p.getGameProfile().getName() + " fechou uma arena em " + c.getX() + ", " + c.getY() + ", "
                + c.getZ() + ". Dentro: " + nomes + ".");
        return null;
    }

    // ------------------------------------------------------------------ a planta

    private static List<Peca> planta(Arena a) {
        ServerLevel mundo = a.mundo;
        RandomSource r = mundo.getRandom();
        Set<BlockPos> intocados = new HashSet<>();
        for (HangingEntity h : mundo.getEntitiesOfClass(HangingEntity.class, new AABB(a.centro).inflate(RAIO + 2))) {
            BlockPos.betweenClosedStream(h.getBoundingBox().inflate(0.6D)).forEach(q -> intocados.add(q.immutable()));
        }
        List<Peca> l = new ArrayList<>();
        BlockState ar = Blocks.AIR.defaultBlockState();
        for (int dy = -RAIO - 1; dy <= RAIO + 1; dy++) {
            for (int dx = -RAIO - 1; dx <= RAIO + 1; dx++) {
                for (int dz = -RAIO - 1; dz <= RAIO + 1; dz++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d >= RAIO + 0.5D) {
                        continue;
                    }
                    double plano = Math.sqrt(dx * dx + dz * dz);
                    BlockPos pos = a.centro.offset(dx, dy, dz);
                    if (mundo.isOutsideBuildHeight(pos)) {
                        continue;
                    }
                    BlockState antes = mundo.getBlockState(pos);
                    boolean casca = d >= RAIO - 0.5D;
                    BlockState novo;
                    int quando;
                    if (dy < -1) {
                        // embaixo do piso o chao fica; a casca so aparece onde ja era vazio
                        if (!casca || !(antes.canBeReplaced())) {
                            continue;
                        }
                        novo = casca(r);
                        quando = 20 + (dy + RAIO);
                    } else if (dy == -1) {
                        novo = casca ? casca(r) : piso(dx, dz, plano, r);
                        quando = (int) (plano * 0.5D);
                    } else if (casca) {
                        novo = casca(r);
                        quando = 18 + (int) (dy * 2.6D) + r.nextInt(5);
                    } else {
                        novo = interior(dx, dy, dz, plano, r);
                        quando = novo.isAir() ? 1 + dy * 3 / 4 : 18 + dy * 4 + r.nextInt(6);
                    }
                    if (novo == antes || (novo.isAir() && antes.isAir()) || mundo.getBlockEntity(pos) != null
                            || antes.getDestroySpeed(mundo, pos) < 0.0F || intocados.contains(pos)) {
                        continue;
                    }
                    l.add(new Peca(pos, antes, novo, quando));
                }
            }
        }
        l.sort(Comparator.comparingInt(p -> p.quando));
        return l;
    }

    private static BlockState casca(RandomSource r) {
        int n = r.nextInt(40);
        return (n == 0 ? Blocks.BONE_BLOCK : n < 5 ? Blocks.COBBLED_DEEPSLATE : Blocks.SCULK).defaultBlockState();
    }

    /** Lajota de ardosia com aneis e raios de sculk: pouco sculk, para o Arauto nao regenerar em qualquer lugar. */
    private static BlockState piso(int dx, int dz, double plano, RandomSource r) {
        boolean anel = Math.abs(plano - 7.0D) < 0.5D;
        boolean raio = plano > 7.5D && (dx == 0 || dz == 0 || Math.abs(dx) == Math.abs(dz));
        if (plano < 1.6D) {
            return Blocks.CHISELED_DEEPSLATE.defaultBlockState();
        }
        if (anel || raio) {
            return Blocks.SCULK.defaultBlockState();
        }
        return (r.nextInt(7) == 0 ? Blocks.CRACKED_DEEPSLATE_TILES : Blocks.DEEPSLATE_TILES).defaultBlockState();
    }

    private static final int MURETA = 3;

    private static BlockState interior(int dx, int dy, int dz, double plano, RandomSource r) {
        boolean poste = poste(dx, dz);
        if (plano >= FOSSO && plano < FOSSO + 1.0D) {
            if (dy < MURETA) {
                return (poste ? Blocks.POLISHED_DEEPSLATE : dy == MURETA - 1 ? Blocks.DEEPSLATE_BRICKS
                        : r.nextInt(5) == 0 ? Blocks.SCULK : Blocks.DEEPSLATE_TILES).defaultBlockState();
            }
            if (dy == MURETA && poste) {
                return Blocks.SOUL_LANTERN.defaultBlockState();
            }
        } else if (plano >= FOSSO + 1.0D) {
            if (dy < degrau(plano)) {
                return (r.nextInt(3) == 0 ? Blocks.SCULK : Blocks.DEEPSLATE_BRICKS).defaultBlockState();
            }
        } else if ((Math.abs(dx) == 5 && Math.abs(dz) == 5 || dx == 0 && Math.abs(dz) == 7 || dz == 0 && Math.abs(dx) == 7)
                && dy >= 6) {
            // lanternas penduradas na cupula por correntes
            return dy == 6 ? Blocks.SOUL_LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true)
                    : Blocks.CHAIN.defaultBlockState();
        }
        return Blocks.AIR.defaultBlockState();
    }

    /** Doze postes de uma coluna so em volta do fosso, cada um com a sua lanterna. */
    private static boolean poste(int dx, int dz) {
        for (int i = 0; i < 12; i++) {
            double ang = Math.PI * 2.0D * i / 12;
            if (dx == Math.round(12.0D * Math.cos(ang)) && dz == Math.round(12.0D * Math.sin(ang))) {
                return true;
            }
        }
        return false;
    }

    /** Altura da arquibancada nesta distancia do meio. */
    private static int degrau(double plano) {
        return MURETA + (int) ((plano - FOSSO - 1.0D) / 1.5D);
    }

    // ------------------------------------------------------------------ o tempo

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        for (Iterator<Arena> it = ARENAS.iterator(); it.hasNext(); ) {
            Arena a = it.next();
            if (a.mundo.getServer() != evento.getServer()) {
                it.remove();
                continue;
            }
            a.t++;
            if (a.t % 20 == 0) {
                trilha(a);
            }
            boolean acabou = switch (a.fase) {
                case FORMANDO -> formar(a);
                case LUTA -> lutar(a);
                case ABRINDO -> desfazer(a);
            };
            if (acabou) {
                encerrar(a);
                it.remove();
            }
        }
    }

    private static boolean formar(Arena a) {
        RandomSource r = a.mundo.getRandom();
        for (int n = 0; n < POR_TICK && a.feitas < a.pecas.size() && a.pecas.get(a.feitas).quando <= a.t; n++) {
            Peca p = a.pecas.get(a.feitas++);
            a.mundo.setBlock(p.pos, p.novo, UPDATE);
            if (!p.novo.isAir() && r.nextInt(25) == 0) {
                a.mundo.sendParticles(ParticleTypes.SCULK_CHARGE_POP, p.pos.getX() + 0.5D, p.pos.getY() + 0.5D,
                        p.pos.getZ() + 0.5D, 3, 0.4D, 0.4D, 0.4D, 0.01D);
            }
        }
        if (a.t % 3 == 0) {
            som(a, a.t % 2 == 0 ? SoundEvents.SCULK_BLOCK_SPREAD : SoundEvents.DEEPSLATE_BRICKS_PLACE, 3.0F, 0.5F + a.t * 0.008F);
        }
        for (ServerPlayer p : lutadores(a)) {
            p.fallDistance = 0.0F;
            if (a.t == PUXAR) {
                paraOFosso(a, p);
            } else if (a.t > PUXAR) {
                prender(a, p);
            }
        }
        if (a.t < FORMADA || a.feitas < a.pecas.size()) {
            return false;
        }
        // quem nao luta (bicho, aldeao) e ficou dentro da arquibancada vai para o fosso
        for (LivingEntity e : a.mundo.getEntitiesOfClass(LivingEntity.class, new AABB(a.centro).inflate(RAIO), x -> !(x instanceof ServerPlayer))) {
            if (a.contem(a.mundo, e.getX(), e.getY(), e.getZ(), 0.0D) && e.getY() >= a.centro.getY() - 1 && preso(a.mundo, e)) {
                paraOFosso(a, e);
            }
        }
        sentarPlateia(a);
        som(a, SoundEvents.WARDEN_SONIC_BOOM, 3.0F, 0.6F);
        for (ServerPlayer p : lutadores(a)) {
            PacketDistributor.sendToPlayer(p, new TremorPayload(16, 2.4F));
        }
        a.animo = 80;
        a.fase = Fase.LUTA;
        return false;
    }

    private static boolean lutar(Arena a) {
        // alguem que entrou no jogo ou surgiu aqui dentro tambem fica
        if (a.t % 20 == 0 && a.abrirEm < 0) {
            for (ServerPlayer p : a.mundo.players()) {
                if (!a.presos.contains(p.getUUID()) && lutador(p) && p.getY() >= a.centro.getY() - 1
                        && a.contem(a.mundo, p.getX(), p.getY(), p.getZ(), -1.0D)) {
                    a.presos.add(p.getUUID());
                    p.getPersistentData().putBoolean(DENTRO, true);
                }
            }
        }
        List<ServerPlayer> l = lutadores(a);
        for (ServerPlayer p : l) {
            prender(a, p);
        }
        // so uma morte abre (ou a staff); a unica excecao e a arena largada, sem ninguem dentro nem olhando
        boolean alguem = !l.isEmpty() || a.mundo.players().stream().anyMatch(p -> a.contem(p.level(), p.getX(), p.getY(), p.getZ(), 1.0D));
        a.vazia = alguem ? 0 : a.vazia + 1;
        if (a.abrirEm < 0 && a.vazia > ABANDONO) {
            abrir(a, 1, "abandonada");
        }
        torcer(a, l);
        if (a.abrirEm >= 0 && a.t >= a.abrirEm) {
            comecarAAbrir(a);
        }
        return false;
    }

    /** Os presos que estao no jogo, vivos e podendo lutar. */
    private static List<ServerPlayer> lutadores(Arena a) {
        List<ServerPlayer> l = new ArrayList<>();
        for (Iterator<UUID> it = a.presos.iterator(); it.hasNext(); ) {
            ServerPlayer p = a.mundo.getServer().getPlayerList().getPlayer(it.next());
            if (p == null) {
                continue;
            }
            // a staff levou, ou virou espectador/criativo: nao e mais da arena
            if (p.isSpectator() || p.isCreative() || TeleporteSculk.viajando(p) || TeleportePureza.viajando(p)) {
                p.getPersistentData().remove(DENTRO);
                it.remove();
                continue;
            }
            if (p.isAlive()) {
                l.add(p);
            }
        }
        return l;
    }

    /** Ninguem sai: nem por parede, nem por teleporte de item, magia ou /home. */
    private static void prender(Arena a, ServerPlayer p) {
        boolean fora = p.serverLevel() != a.mundo || p.getY() < a.centro.getY() - 1.5D
                || !a.contem(p.level(), p.getX(), p.getY(), p.getZ(), -0.8D);
        if (fora) {
            paraOFosso(a, p);
        }
    }

    private static void paraOFosso(Arena a, Entity e) {
        Vec3 c = a.meio();
        boolean mesmo = e.level() == a.mundo;
        double dx = mesmo ? e.getX() - c.x : 0.0D;
        double dz = mesmo ? e.getZ() - c.z : 0.0D;
        double plano = Math.sqrt(dx * dx + dz * dz);
        double cabe = Math.min(plano, 9.5D);
        double x = plano < 0.01D ? c.x : c.x + dx / plano * cabe;
        double z = plano < 0.01D ? c.z : c.z + dz / plano * cabe;
        // so mexe em quem precisa: quem ja esta no fosso, no nivel do piso, fica onde esta
        if (mesmo && plano <= 9.5D && Math.abs(e.getY() - c.y) < 1.2D) {
            return;
        }
        if (e instanceof ServerPlayer p) {
            p.stopRiding();
            p.teleportTo(a.mundo, x, c.y, z, p.getYRot(), p.getXRot());
        } else {
            e.teleportTo(x, c.y, z);
        }
        e.setDeltaMovement(Vec3.ZERO);
        e.fallDistance = 0.0F;
    }

    // ------------------------------------------------------------------ plateia

    private static void sentarPlateia(Arena a) {
        RandomSource r = a.mundo.getRandom();
        Vec3 c = a.meio();
        for (int fila = 0; fila < 2; fila++) {
            double raio = FOSSO + 1.9D + fila * 1.5D;
            int lugares = fila == 0 ? 30 : 34;
            for (int i = 0; i < lugares; i++) {
                if (r.nextInt(16) == 0) {
                    continue;
                }
                double ang = Math.PI * 2.0D * (i + fila * 0.5D + (r.nextDouble() - 0.5D) * 0.3D) / lugares;
                double x = c.x + Math.cos(ang) * raio, z = c.z + Math.sin(ang) * raio;
                // a altura vem do bloco em que ela pisa, contado do meio do bloco central
                BlockPos col = BlockPos.containing(x, c.y, z);
                double plano = Math.sqrt(Math.pow(col.getX() - a.centro.getX(), 2) + Math.pow(col.getZ() - a.centro.getZ(), 2));
                PlateiaEntity e = new PlateiaEntity(CsmpRegistro.PLATEIA.get(), a.mundo);
                float giro = (float) Math.toDegrees(Math.atan2(c.z - z, c.x - x)) - 90.0F;
                e.moveTo(x, c.y + (plano < FOSSO + 1.0D ? MURETA : degrau(plano)), z, giro, 0.0F);
                a.mundo.addFreshEntity(e);
                a.plateia.add(e);
                a.mundo.sendParticles(ParticleTypes.SCULK_SOUL, x, e.getY() + 0.6D, z, 3, 0.2D, 0.3D, 0.2D, 0.02D);
            }
        }
    }

    /**
     * A torcida: um rumor constante; de tempos em tempos (e sempre que alguem esta por um fio) todos batem o pe juntos;
     * e a cada golpe, ou na morte, a arquibancada inteira grita, pula e joga almas para o alto.
     */
    private static void torcer(Arena a, List<ServerPlayer> lutadores) {
        if (a.plateia.isEmpty()) {
            return;
        }
        RandomSource r = a.mundo.getRandom();
        boolean gritando = a.animo > 0;
        if (gritando) {
            a.animo--;
        }
        if (a.coro > 0) {
            a.coro--;
        }
        if (a.t % 20 == 0 && a.coro == 0) {
            boolean porUmFio = lutadores.stream().anyMatch(p -> p.getHealth() < p.getMaxHealth() * 0.35F);
            if (porUmFio || r.nextInt(12) == 0) {
                a.coro = PlateiaEntity.BATIDA * (porUmFio ? 6 : 10);
            } else if (!gritando && r.nextInt(14) == 0) {
                a.animo = 50;
            }
        }
        if (a.t % 5 == 0) {
            for (PlateiaEntity e : a.plateia) {
                e.torcer(gritando && r.nextInt(6) != 0 ? PlateiaEntity.GRITO : a.coro > 0 ? PlateiaEntity.CORO : PlateiaEntity.CALMA);
            }
        }
        // a batida do coro, junto com o pulo que cada um desenha
        if (a.coro > 0 && !tambores(a) && a.mundo.getGameTime() % PlateiaEntity.BATIDA == 0) {
            for (int i = 0; i < 4; i++) {
                PlateiaEntity e = a.plateia.get(i * a.plateia.size() / 4);
                daPlateia(a, e, SoundEvents.WARDEN_STEP, 2.5F, 0.6F);
                daPlateia(a, e, SoundEvents.PILLAGER_CELEBRATE, 1.3F, 0.55F + r.nextFloat() * 0.1F);
            }
        }
        if (gritando) {
            if (a.t % 3 == 0 && a.t >= a.falaAte) {
                PlateiaEntity e = a.plateia.get(r.nextInt(a.plateia.size()));
                SoundEvent som = switch (r.nextInt(5)) {
                    case 0, 1 -> SoundEvents.VILLAGER_CELEBRATE;
                    case 2 -> SoundEvents.PILLAGER_CELEBRATE;
                    case 3 -> SoundEvents.VINDICATOR_CELEBRATE;
                    default -> SoundEvents.WARDEN_LISTENING_ANGRY;
                };
                daPlateia(a, e, som, 2.0F, 0.55F + r.nextFloat() * 0.45F);
            }
            for (int i = 0; i < 2; i++) {
                PlateiaEntity e = a.plateia.get(r.nextInt(a.plateia.size()));
                a.mundo.sendParticles(r.nextInt(3) == 0 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.SCULK_SOUL, e.getX(),
                        e.getY() + 1.7D, e.getZ(), 2, 0.15D, 0.2D, 0.15D, 0.05D);
            }
        } else if (r.nextInt(16) == 0) {
            daPlateia(a, a.plateia.get(r.nextInt(a.plateia.size())),
                    r.nextInt(3) == 0 ? SoundEvents.VILLAGER_AMBIENT : SoundEvents.WARDEN_AMBIENT, 1.2F, 0.5F + r.nextFloat() * 0.3F);
        }
    }

    private static void daPlateia(Arena a, PlateiaEntity e, SoundEvent som, float volume, float tom) {
        a.mundo.playSound(null, e.getX(), e.getY(), e.getZ(), som, SoundSource.HOSTILE, volume, tom);
    }

    // ------------------------------------------------------------------ a abertura

    private static void abrir(Arena a, int espera, String motivo) {
        a.abrirEm = a.t + espera;
        ArautoLog.evento("Arena", "A arena em " + a.centro.getX() + ", " + a.centro.getY() + ", " + a.centro.getZ()
                + " vai se abrir (" + motivo + ").");
    }

    private static void comecarAAbrir(Arena a) {
        a.fase = Fase.ABRINDO;
        a.pecas = emOrdemDeVolta(a);
        a.feitas = 0;
        for (PlateiaEntity e : a.plateia) {
            a.mundo.sendParticles(ParticleTypes.SCULK_SOUL, e.getX(), e.getY() + 0.7D, e.getZ(), 6, 0.2D, 0.4D, 0.2D, 0.04D);
            e.discard();
        }
        a.plateia.clear();
        som(a, SoundEvents.WARDEN_DEATH, 4.0F, 0.7F);
        for (ServerPlayer p : lutadores(a)) {
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200, 0, true, false, false));
            Cerco.titulo(p, Component.literal("A arena se abre").withStyle(ChatFormatting.AQUA), null);
        }
    }

    private static boolean desfazer(Arena a) {
        int lote = Math.max(60, a.pecas.size() / 60);
        RandomSource r = a.mundo.getRandom();
        for (int n = 0; n < lote && a.feitas < a.pecas.size(); n++) {
            Peca p = a.pecas.get(a.feitas++);
            devolver(a.mundo, p.pos, p.antes);
            if (r.nextInt(30) == 0) {
                a.mundo.sendParticles(ParticleTypes.SCULK_CHARGE_POP, p.pos.getX() + 0.5D, p.pos.getY() + 0.5D,
                        p.pos.getZ() + 0.5D, 3, 0.4D, 0.4D, 0.4D, 0.02D);
            }
        }
        if (a.t % 5 == 0) {
            som(a, SoundEvents.SCULK_BLOCK_BREAK, 3.0F, 0.6F + r.nextFloat() * 0.3F);
        }
        soltarDaTerra(a);
        return a.feitas >= a.pecas.size();
    }

    private static boolean preso(ServerLevel mundo, Entity e) {
        BlockPos pe = BlockPos.containing(e.getX(), e.getY() + 0.1D, e.getZ());
        if (!mundo.getBlockState(pe).getCollisionShape(mundo, pe).isEmpty()) {
            return true;
        }
        BlockPos olho = BlockPos.containing(e.getX(), e.getEyeY(), e.getZ());
        return !mundo.getBlockState(olho).getCollisionShape(mundo, olho).isEmpty();
    }

    /** Terreno que voltou por cima de alguem ou de um item: sobe para o primeiro espaco livre. */
    private static void soltarDaTerra(Arena a) {
        for (Entity e : a.mundo.getEntities((Entity) null, new AABB(a.centro).inflate(RAIO + 1),
                x -> x instanceof LivingEntity || x instanceof ItemEntity || x instanceof ExperienceOrb)) {
            if (e.getY() >= a.centro.getY() - 2 && !e.isSpectator()) {
                soltar(a.mundo, e);
            }
        }
    }

    private static void soltar(ServerLevel mundo, Entity e) {
        if (!preso(mundo, e)) {
            return;
        }
        BlockPos p = BlockPos.containing(e.getX(), e.getY() + 0.1D, e.getZ());
        double y = mundo.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
        for (int k = 0; k <= RAIO * 2; k++) {
            BlockPos q = p.above(k);
            if (mundo.getBlockState(q).getCollisionShape(mundo, q).isEmpty()
                    && mundo.getBlockState(q.above()).getCollisionShape(mundo, q.above()).isEmpty()) {
                y = q.getY();
                break;
            }
        }
        e.teleportTo(e.getX(), y, e.getZ());
        e.fallDistance = 0.0F;
    }

    private static void encerrar(Arena a) {
        soltarDaTerra(a);
        for (PlateiaEntity e : a.plateia) {
            e.discard();
        }
        for (UUID id : a.presos) {
            ServerPlayer p = a.mundo.getServer().getPlayerList().getPlayer(id);
            if (p != null) {
                p.getPersistentData().remove(DENTRO);
            }
        }
        a.presos.clear();
        Salvos s = Salvos.de(a.mundo.getServer());
        s.todas.remove(a.salvo);
        s.setDirty();
    }

    // ------------------------------------------------------------------ os audios da arena

    private static final int ABERTURA = 20 * 10;         // os tambores entram enquanto a abertura termina

    private static boolean tambores(Arena a) {
        return a.fase == Fase.LUTA && a.abrirEm < 0 && a.t >= ABERTURA;
    }

    private static List<ServerPlayer> ouvintes(Arena a) {
        return a.mundo.players().stream().filter(p -> a.contem(p.level(), p.getX(), p.getY(), p.getZ(), 1.0D)).toList();
    }

    private static void trilha(Arena a) {
        for (ServerPlayer p : ouvintes(a)) {
            PacketDistributor.sendToPlayer(p, new ArautoPayloads.TrilhaArena(tambores(a) ? 2 : 1));
        }
    }

    /** So comeca se nada mais importante (ou igual) estiver tocando: numa troca rapida de golpes os sons nao se empilham. */
    private static boolean vez(Arena a, int peso, int ticks) {
        if (a.t < a.falaAte && peso <= a.falaPeso) {
            return false;
        }
        a.falaPeso = peso;
        a.falaAte = a.t + ticks;
        return true;
    }

    private static void tocar(Arena a, SoundEvent som, int peso, int ticks) {
        if (vez(a, peso, ticks)) {
            for (ServerPlayer p : ouvintes(a)) {
                p.playNotifySound(som, SoundSource.HOSTILE, 1.0F, 1.0F);
            }
        }
    }

    /** Quem matou e o lado contrario ouvem a queda de um inimigo; o morto e os dele, a de um companheiro. */
    private static void tocarMorte(Arena a, ServerPlayer morto, Entity matador) {
        if (!vez(a, 6, 160)) {
            return;
        }
        // quem foi derrubado e se acabou no chao morre sem autor: vale quem derrubou
        UUID autor = a.derrubados.remove(morto.getUUID());
        UUID quem = matador != null && matador != morto ? matador.getUUID() : autor;
        for (ServerPlayer p : ouvintes(a)) {
            boolean inimigo = p != morto && (p.getUUID().equals(quem) || a.presos.contains(p.getUUID()) && Arauto.eh(p) != Arauto.eh(morto));
            p.playNotifySound((inimigo ? CsmpSons.ARENA_MORTE_INIMIGO : CsmpSons.ARENA_MORTE_JOGADOR).get(), SoundSource.HOSTILE, 1.0F, 1.0F);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void aoAcertarCritico(CriticalHitEvent evento) {
        if (evento.isCriticalHit() && evento.getEntity() instanceof ServerPlayer p) {
            Arena a = de(p);
            if (a != null) {
                a.critico = p.getUUID();
                a.criticoEm = a.t;
            }
        }
    }

    /** Caiu em vez de morrer (mod de reviver): e o "por um fio" de verdade. */
    public static void derrubado(ServerPlayer caido, net.minecraft.world.entity.player.Player autor) {
        Arena a = de(caido);
        if (a == null || a.fase != Fase.LUTA) {
            return;
        }
        a.derrubados.remove(caido.getUUID());
        if (autor != null) {
            a.derrubados.put(caido.getUUID(), autor.getUUID());
        }
        a.porUmFio.add(caido.getUUID());
        tocar(a, CsmpSons.ARENA_QUASE_MORTE.get(), 4, 60);
    }

    private static void somDoGolpe(Arena a, LivingEntity alvo, LivingDamageEvent.Post evento) {
        float dano = evento.getNewDamage();
        Entity quem = evento.getSource().getEntity();
        boolean critico = a.criticoEm == a.t && quem != null && quem.getUUID().equals(a.critico)
                || br.csmp.core.compat.CriticoRpg.foi(evento.getSource());
        float vida = alvo.getHealth() / alvo.getMaxHealth();
        if (!(alvo instanceof ServerPlayer)) {
            if (critico) {
                tocar(a, CsmpSons.ARENA_CRITICO.get(), 2, 50);
            }
            return;
        }
        if (vida > 0.5F) {
            a.porUmFio.remove(alvo.getUUID());
        }
        if (vida <= 0.0F) {
            return;   // a morte tem o som dela
        }
        if (vida <= 0.25F && a.porUmFio.add(alvo.getUUID())) {
            tocar(a, CsmpSons.ARENA_QUASE_MORTE.get(), 4, 60);
        } else if (dano >= alvo.getMaxHealth() * 0.3F) {
            tocar(a, CsmpSons.ARENA_GRANDE_GOLPE.get(), 3, 70);
        } else if (critico) {
            tocar(a, CsmpSons.ARENA_CRITICO.get(), 2, 50);
        } else if (dano >= 1.0F) {
            tocar(a, CsmpSons.ARENA_GOLPE.get(), 1, 46);
        }
    }

    private static void som(Arena a, SoundEvent som, float volume, float tom) {
        a.mundo.playSound(null, a.centro, som, SoundSource.HOSTILE, volume, tom);
    }

    // ------------------------------------------------------------------ morte, dano e fugas

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void aoMorrer(LivingDeathEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer p)) {
            // um bicho abatido la dentro por alguem da arena
            if (evento.getSource().getEntity() instanceof ServerPlayer matador) {
                Arena a = de(matador);
                if (a != null && a.fase == Fase.LUTA) {
                    tocar(a, CsmpSons.ARENA_MORTE_INIMIGO.get(), 4, 160);
                }
            }
            return;
        }
        Arena a = de(p);
        if (a == null) {
            return;
        }
        a.presos.remove(p.getUUID());
        p.getPersistentData().remove(DENTRO);
        if (a.abrirEm < 0 && a.fase != Fase.ABRINDO) {
            a.animo = MORTE_ABRE;
            abrir(a, a.fase == Fase.FORMANDO ? FORMADA : MORTE_ABRE, "morte de " + p.getGameProfile().getName());
            som(a, SoundEvents.WARDEN_ROAR, 4.0F, 0.8F);
            tocarMorte(a, p, evento.getSource().getEntity());
        }
    }

    /** Enquanto ela se fecha ninguem apanha (nem sufoca na arquibancada). */
    @SubscribeEvent
    public static void aoFerir(LivingIncomingDamageEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p) {
            Arena a = de(p);
            if (a != null && a.fase == Fase.FORMANDO && !evento.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                evento.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void aposFerir(LivingDamageEvent.Post evento) {
        if (evento.getEntity() instanceof ServerPlayer p && evento.getNewDamage() > 0.0F) {
            Arena a = de(p);
            if (a != null && a.fase == Fase.LUTA) {
                a.animo = Math.max(a.animo, 20 + (int) Math.min(40.0F, evento.getNewDamage() * 4.0F));
                somDoGolpe(a, p, evento);
            }
        } else if (evento.getSource().getEntity() instanceof ServerPlayer quem && evento.getNewDamage() > 0.0F) {
            Arena a = de(quem);
            if (a != null && a.fase == Fase.LUTA) {
                somDoGolpe(a, evento.getEntity(), evento);
            }
        }
    }

    /** Perola e fruta do coro nao atravessam a casca, nem para sair nem para entrar. */
    @SubscribeEvent
    public static void aoTeleportar(EntityTeleportEvent evento) {
        Entity e = evento.getEntity();
        Arena a = de(e);
        if (evento instanceof EntityTeleportEvent.TeleportCommand) {
            if (a != null) {   // a staff tirou alguem com /tp
                a.presos.remove(e.getUUID());
                e.getPersistentData().remove(DENTRO);
            }
            return;
        }
        for (Arena o : ARENAS) {
            boolean la = o.contem(e.level(), evento.getTargetX(), evento.getTargetY(), evento.getTargetZ(), 0.5D);
            if (o == a ? !o.contem(e.level(), evento.getTargetX(), evento.getTargetY(), evento.getTargetZ(), -1.5D) : la) {
                evento.setCanceled(true);
                return;
            }
        }
    }

    /** Saiu no meio e a arena ja se foi: se o terreno voltou por cima dele, sobe. */
    @SubscribeEvent
    public static void aoEntrar(PlayerEvent.PlayerLoggedInEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p && p.getPersistentData().getBoolean(DENTRO) && de(p) == null) {
            p.getPersistentData().remove(DENTRO);
            soltar(p.serverLevel(), p);
        }
    }

    // ------------------------------------------------------------------ ninguem mexe nos blocos

    static boolean protegido(Object mundo, BlockPos p) {
        for (Arena a : ARENAS) {
            if (a.mundo == mundo && a.centro.distSqr(p) <= (RAIO + 1) * (RAIO + 1)) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void aoQuebrar(BlockEvent.BreakEvent evento) {
        if (protegido(evento.getLevel(), evento.getPos())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoColocar(BlockEvent.EntityPlaceEvent evento) {
        if (protegido(evento.getLevel(), evento.getPos())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoExplodir(ExplosionEvent.Detonate evento) {
        if (!ARENAS.isEmpty()) {
            evento.getAffectedBlocks().removeIf(p -> protegido(evento.getLevel(), p));
        }
    }

    @SubscribeEvent
    public static void aoUsarBalde(PlayerInteractEvent.RightClickItem evento) {
        if (evento.getItemStack().getItem() instanceof BucketItem && protegido(evento.getLevel(), evento.getEntity().blockPosition())) {
            evento.setCanceled(true);
        }
    }

    // ------------------------------------------------------------------ comandos

    /** /csmp arauto arena criar &lt;jogador&gt; | abrir | recarga &lt;jogador&gt; */
    static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("arena")
                .then(Commands.literal("criar").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> {
                            ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
                            String nome = p.getGameProfile().getName();
                            String nao = !lutador(p) ? "ele precisa estar vivo e no modo sobrevivência."
                                    : dentro(p) ? "ele já está numa arena." : erguer(p, true);
                            if (nao != null) {
                                Msg.erro(ctx.getSource(), "A arena não se ergueu em volta de " + nome + ": " + nao);
                                return 0;
                            }
                            Msg.ok(ctx.getSource(), "Arena erguida em volta de {" + nome + "}. Ela se abre com uma morte ou com"
                                    + " {/csmp arauto arena abrir}.", true);
                            return 1;
                        })))
                .then(Commands.literal("abrir").executes(ctx -> {
                    int n = 0;
                    for (Arena a : ARENAS) {
                        if (a.fase != Fase.ABRINDO) {
                            abrir(a, 1, "comando");
                            n++;
                        }
                    }
                    Msg.ok(ctx.getSource(), n == 0 ? "Nenhuma arena fechada agora." : "Abrindo {" + n + "} arena(s).", true);
                    return n;
                }))
                .then(Commands.literal("recarga").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> {
                            ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
                            p.getPersistentData().remove(CHAVE);
                            Msg.ok(ctx.getSource(), "Arena liberada de novo para {" + p.getGameProfile().getName() + "}.", true);
                            return 1;
                        })));
    }
}
