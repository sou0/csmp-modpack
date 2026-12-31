package br.csmp.core.sculk;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.tags.BlockTags;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import br.csmp.core.CsmpMod;
import br.csmp.core.comando.Msg;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SculkChargeParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Estatua de sculk (/csmp estatua e /csmp curar). O sculk segue a pessoa e sobe pelo corpo aos poucos, travando em
 * etapas: quando cobre a parte de baixo as pernas param onde estavam (ainda mexe as maos e a cabeca); quando cobre
 * os bracos, so a cabeca; por fim ela e uma estatua: nao fala (nem no chat nem na voz) e nem a cabeca vira. So
 * /csmp estatua ... cabeca solta a cabeca, que perde o sculk (o lider mudou em 31/12). Um Frasco de Luz Liquida cura. Desde as pernas nao morre. Fica salvo no mundo: sair e voltar nao adianta. So a cura tira.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class EstatuaSculk {
    private static final int DURACAO = 20 * 14;
    private static final int FASES = 16;
    /** Em que tick o sculk fecha as pernas e os bracos (o desenho das fases 7 e 12). */
    private static final int PERNAS_EM = 122;
    private static final int BRACOS_EM = 210;
    /** O jeito rapido (/csmp estatua ... rapido): a pessoa ja para na hora e se fecha em 2 s. */
    private static final int PASSO_RAPIDO = DURACAO / 40;
    /** Libertar: em que ticks o sculk racha, a fase do desenho que sobra depois de cada vez, e quando estoura. */
    private static final int[] RACHA = {18, 34, 50}, SOBRA = {8, 5, 2};
    static final int LIVRE = 66;
    /** A cabeca da estatua: congelada (o normal), solta (sem sculk: olha e fala) ou a que olha sem falar (so enquanto se cura). */
    static final int CABECA_OLHA = 0, CABECA_SOLTA = 1, CABECA_DURA = 2;
    private static final String ARQUIVO = "csmp_estatuas_de_sculk";
    private static final ResourceLocation TRAVA = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "estatua_sculk");

    /** O que ja travou em cada um. Lido tambem pela rede e pela voz, em outras threads. */
    private static final Set<UUID> SEM_PERNAS = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> SEM_MAOS = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> PRESOS = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> FALAM = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> DUROS = ConcurrentHashMap.newKeySet();

    private EstatuaSculk() {}

    private static final class Registro {
        String nome;
        int ticks;
        boolean curando;
        PoseDeEstatua pose;
        int etapa;
        int gravada;
        boolean rapido;
        int cabeca;
        /** Ticks desde que comecou a se libertar. */
        int cura;
        int faseEnviada = -2;
        int etapaEnviada = -1;
    }

    private static final class Dados extends SavedData {
        final Map<UUID, Registro> todos = new HashMap<>();

        static Dados ler(CompoundTag tag, HolderLookup.Provider registros) {
            Dados d = new Dados();
            for (Tag t : tag.getList("estatuas", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                Registro r = new Registro();
                r.nome = c.getString("nome");
                r.ticks = Math.min(DURACAO, c.getInt("ticks"));
                r.rapido = c.getBoolean("rapido");
                r.curando = c.getBoolean("curando");
                r.cabeca = c.getInt("cabeca");
                if (r.cabeca == CABECA_OLHA && !r.curando) {
                    r.cabeca = CABECA_DURA; // estatua de antes de 31/12
                }
                r.etapa = c.getInt("etapa");
                r.gravada = c.getInt("gravada");
                r.pose = c.contains("pose") ? PoseDeEstatua.ler(c.getCompound("pose")) : null;
                d.todos.put(c.getUUID("id"), r);
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
            ListTag lista = new ListTag();
            this.todos.forEach((id, r) -> {
                CompoundTag c = new CompoundTag();
                c.putUUID("id", id);
                c.putString("nome", r.nome);
                c.putInt("ticks", r.ticks);
                c.putBoolean("rapido", r.rapido);
                c.putInt("cabeca", r.cabeca);
                c.putBoolean("curando", r.curando);
                c.putInt("etapa", r.etapa);
                c.putInt("gravada", r.gravada);
                if (r.pose != null) {
                    c.put("pose", r.pose.salvar());
                }
                lista.add(c);
            });
            tag.put("estatuas", lista);
            return tag;
        }
    }

    private static Dados dados(MinecraftServer servidor) {
        return servidor.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Dados::new, Dados::ler), ARQUIVO);
    }

    /** A pose que o jogo da propria pessoa registrou quando cada parte travou. Cada etapa vale uma vez. */
    public static void guardarPose(ServerPlayer j, int etapa, PoseDeEstatua pose) {
        Dados d = dados(j.server);
        Registro r = d.todos.get(j.getUUID());
        if (r == null || r.curando || etapa <= r.gravada || etapa > r.etapa || !pose.valida()) {
            return;
        }
        r.pose = pose;
        r.gravada = etapa;
        d.setDirty();
        PacketDistributor.sendToAllPlayers(recado(j.getUUID(), r));
    }

    private static SculkPayloads.Estatua recado(UUID id, Registro r) {
        int fase = Math.min(FASES - 1, (int) (r.ticks / (float) DURACAO * FASES));
        return new SculkPayloads.Estatua(id, fase, r.etapa, r.gravada, Optional.ofNullable(r.pose));
    }

    /** A etapa de quem esta virando (ou virou) estatua, mesmo fora do jogo; -1 se nao esta ou ja se curando. */
    public static int etapa(MinecraftServer servidor, UUID id) {
        Registro r = dados(servidor).todos.get(id);
        return r == null || r.curando ? -1 : r.etapa;
    }

    /** Estatua que nao fala (nem no chat nem na voz): por inteiro e sem a cabeca solta. */
    public static boolean mudo(UUID id) {
        return PRESOS.contains(id) && !FALAM.contains(id);
    }

    /** A cabeca tambem esta congelada. */
    public static boolean cabecaDura(UUID id) {
        return PRESOS.contains(id) && DUROS.contains(id);
    }

    /** Estatua por inteiro. */
    public static boolean preso(UUID id) {
        return PRESOS.contains(id);
    }

    public static boolean semMaos(UUID id) {
        return SEM_MAOS.contains(id);
    }

    public static boolean semPernas(UUID id) {
        return SEM_PERNAS.contains(id);
    }

    private static void marcar(UUID id, int etapa) {
        marcar(SEM_PERNAS, id, etapa >= 1);
        marcar(SEM_MAOS, id, etapa >= 2);
        marcar(PRESOS, id, etapa >= 3);
    }

    private static void marcar(Set<UUID> quem, UUID id, boolean dentro) {
        if (dentro) {
            quem.add(id);
        } else {
            quem.remove(id);
        }
    }

    // ------------------------------------------------------------------ comandos

    public static LiteralArgumentBuilder<CommandSourceStack> comandoEstatua() {
        return Commands.literal("estatua")
                .then(Commands.argument("jogadores", EntityArgument.players())
                        .executes(ctx -> virar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), false))
                        .then(Commands.literal("rapido")
                                .executes(ctx -> virar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), true)))
                        .then(Commands.literal("cabeca")
                                .executes(ctx -> cabeca(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores")))));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> comandoCurar() {
        return Commands.literal("curar")
                .then(Commands.argument("jogadores", GameProfileArgument.gameProfile())
                        .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                dados(ctx.getSource().getServer()).todos.values().stream().map(r -> r.nome), b))
                        .executes(ctx -> curar(ctx.getSource(), GameProfileArgument.getGameProfiles(ctx, "jogadores"))));
    }

    /** O sculk comeca a tomar esta pessoa. Falso se ja esta tomando (ou tomou). */
    public static boolean comecar(ServerPlayer j, boolean rapido) {
        Dados d = dados(j.server);
        Registro r = d.todos.get(j.getUUID());
        if (r != null && !r.curando) {
            return false;
        }
        if (r == null) {
            r = new Registro();
            d.todos.put(j.getUUID(), r);
        }
        r.nome = j.getGameProfile().getName();
        r.curando = false;
        r.cura = 0;
        r.rapido = rapido;
        r.cabeca = CABECA_DURA;
        r.pose = null;
        r.etapa = 0;
        r.gravada = 0;
        r.etapaEnviada = -1;
        cabecaDe(j.getUUID(), r.cabeca);
        PacketDistributor.sendToAllPlayers(new SculkPayloads.Cabeca(j.getUUID(), r.cabeca, false));
        j.serverLevel().playSound(null, j.blockPosition(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 1.0F, rapido ? 1.0F : 0.7F);
        j.displayClientMessage(Component.literal(rapido ? "O sculk te prendeu." : "O sculk está atrás de você...").withColor(0x6FE6E0), true);
        d.setDirty();
        return true;
    }

    private static void cabecaDe(UUID id, int cabeca) {
        marcar(FALAM, id, cabeca == CABECA_SOLTA);
        marcar(DUROS, id, cabeca == CABECA_DURA);
    }

    /** Solta a cabeca da estatua (olha e fala); de novo, congela ela onde estiver. */
    private static int cabeca(CommandSourceStack fonte, Collection<ServerPlayer> jogadores) {
        Dados d = dados(fonte.getServer());
        int n = 0;
        for (ServerPlayer j : jogadores) {
            String nome = j.getGameProfile().getName();
            Registro r = d.todos.get(j.getUUID());
            if (r == null || r.curando || r.etapa < 3) {
                Msg.erro(fonte, nome + (r == null || r.curando ? " não é estátua de sculk." : " ainda não virou estátua por inteiro."));
                continue;
            }
            boolean solta = r.cabeca != CABECA_SOLTA;
            r.cabeca = solta ? CABECA_SOLTA : CABECA_DURA;
            if (!solta && r.pose != null) {
                r.pose = r.pose.comCabeca(j.getYRot(), j.getXRot());
                PacketDistributor.sendToAllPlayers(recado(j.getUUID(), r));
            }
            cabecaDe(j.getUUID(), r.cabeca);
            PacketDistributor.sendToAllPlayers(new SculkPayloads.Cabeca(j.getUUID(), r.cabeca, true));
            ServerLevel m = j.serverLevel();
            double y = j.getEyeY();
            m.playSound(null, j.blockPosition(), solta ? SoundEvents.SCULK_BLOCK_BREAK : SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1.6F, 0.7F);
            m.playSound(null, j.blockPosition(), solta ? SoundEvents.DEEPSLATE_BREAK : SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 1.4F, 0.8F);
            m.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.SCULK.defaultBlockState()),
                    j.getX(), y, j.getZ(), solta ? 45 : 15, 0.25D, 0.25D, 0.25D, 0.12D);
            m.sendParticles(ParticleTypes.SCULK_SOUL, j.getX(), y, j.getZ(), 6, 0.2D, 0.2D, 0.2D, 0.03D);
            j.displayClientMessage(Component.literal(solta ? "Sua cabeça está livre: você pode olhar e falar."
                    : "O sculk fechou a sua cabeça de novo.").withColor(0x6FE6E0), true);
            Msg.ok(fonte, solta ? "A cabeça de " + nome + " está livre: olha e fala. Use de novo para congelar."
                    : "A cabeça de " + nome + " congelou de novo.", true);
            n++;
        }
        d.setDirty();
        return n;
    }

    private static int virar(CommandSourceStack fonte, Collection<ServerPlayer> jogadores, boolean rapido) {
        int n = 0;
        for (ServerPlayer j : jogadores) {
            if (!comecar(j, rapido)) {
                Msg.erro(fonte, j.getGameProfile().getName() + " já está virando sculk.");
                continue;
            }
            n++;
        }
        if (n > 0) {
            Msg.ok(fonte, "O sculk está tomando {" + n + "} " + (n == 1 ? "jogador" : "jogadores")
                    + ". Para soltar: /csmp curar <nome>.", true);
        }
        return n;
    }

    /**
     * Um Frasco de Luz Liquida numa estatua (pedido do lider, 27/12): cura sem precisar de adm, com a pessoa no jogo ou
     * nao. Falso se ela nao e estatua (ou ja esta se curando).
     */
    public static boolean curarComFrasco(ServerPlayer quem, UUID alvo) {
        Dados d = dados(quem == null ? net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer() : quem.server);
        Registro r = d.todos.get(alvo);
        if (r == null || r.curando) {
            return false;
        }
        soltar(quem == null ? net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer() : quem.server, alvo, r);
        d.setDirty();
        return true;
    }

    private static void soltar(MinecraftServer servidor, UUID id, Registro r) {
        if (r.curando) {
            return;
        }
        // quem ja esta preso continua preso ate o sculk estourar (ver libertar)
        r.curando = true;
        r.cura = 0;
        cabecaDe(id, CABECA_OLHA);
        r.cabeca = CABECA_OLHA;
        ServerPlayer online = servidor.getPlayerList().getPlayer(id);
        if (online != null) {
            online.serverLevel().playSound(null, online.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 1.6F);
        }
    }

    private static int curar(CommandSourceStack fonte, Collection<GameProfile> perfis) {
        Dados d = dados(fonte.getServer());
        int n = 0;
        for (GameProfile perfil : perfis) {
            Registro r = d.todos.get(perfil.getId());
            if (r == null) {
                Msg.erro(fonte, perfil.getName() + " não é estátua de sculk.");
                continue;
            }
            soltar(fonte.getServer(), perfil.getId(), r);
            n++;
        }
        d.setDirty();
        if (n > 0) {
            Msg.ok(fonte, "Curando {" + n + "} " + (n == 1 ? "jogador" : "jogadores")
                    + " do sculk (quem estiver fora do jogo se cura ao entrar).", true);
        }
        return n;
    }

    // ------------------------------------------------------------------ andamento

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        MinecraftServer servidor = evento.getServer();
        Dados d = dados(servidor);
        if (d.todos.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, Registro>> it = d.todos.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Registro> e = it.next();
            ServerPlayer j = servidor.getPlayerList().getPlayer(e.getKey());
            if (j == null || !j.isAlive()) {
                continue;
            }
            Registro r = e.getValue();
            int etapa = r.etapa;
            if (!passo(j, r)) {
                it.remove();
                d.setDirty();
            } else if (etapa != r.etapa || r.ticks % 20 == 0 && r.ticks < DURACAO) {
                d.setDirty();
            }
        }
    }

    /** Um tick de um jogador; false quando ele terminou de se curar. */
    private static boolean passo(ServerPlayer j, Registro r) {
        ServerLevel nivel = j.serverLevel();
        if (r.curando && r.etapa >= 1) {
            if (libertar(nivel, j, r)) {
                return false;
            }
        } else if (r.curando) {
            r.ticks = Math.max(0, r.ticks - 5);
            if (j.tickCount % 3 == 0) {
                nivel.sendParticles(ParticleTypes.END_ROD, j.getX(), j.getY() + 1.0D, j.getZ(), 3, 0.35D, 0.7D, 0.35D, 0.02D);
            }
            if (r.ticks == 0) {
                acabou(nivel, j);
                return false;
            }
        } else if (r.ticks < DURACAO) {
            r.ticks = Math.min(DURACAO, r.ticks + (r.rapido ? PASSO_RAPIDO : 1));
            if (r.ticks <= PASSO_RAPIDO) {
                j.stopRiding();
            }
        }
        float p = r.ticks / (float) DURACAO;
        int alvo = r.ticks >= DURACAO ? 3 : r.ticks >= BRACOS_EM ? 2 : r.ticks >= PERNAS_EM ? 1 : 0;
        if (r.rapido) {
            alvo = Math.max(2, alvo);
        }
        // as pernas so travam com os pes em algum lugar; o resto vem no seu tempo
        while (!r.curando && alvo > r.etapa && (r.rapido || r.etapa > 0 || j.onGround() || j.isInWater() || j.isPassenger())) {
            r.etapa++;
            travou(nivel, j, r.etapa);
            if (!r.rapido) {
                break;
            }
        }
        marcar(j.getUUID(), r.etapa);
        travar(j, r.etapa >= 1);
        if (r.etapa >= 1) {
            j.getFoodData().setFoodLevel(20);
            j.setAirSupply(j.getMaxAirSupply());
            j.clearFire();
            j.fallDistance = 0.0F;
            if (r.etapa >= 3) {
                j.setDeltaMovement(0.0D, 0.0D, 0.0D);
            }
        }
        int fase = Math.min(FASES - 1, (int) (p * FASES));
        int etapa = r.etapa;
        if (fase != r.faseEnviada || etapa != r.etapaEnviada || j.tickCount % 100 == 0) {
            r.faseEnviada = fase;
            r.etapaEnviada = etapa;
            PacketDistributor.sendToAllPlayers(recado(j.getUUID(), r));
        }
        // por onde a pessoa anda antes das pernas travarem o sculk e so desenho e vai sumindo atras dela;
        // sculk de verdade so fica onde ela vira estatua (quando as pernas travam, em travou)
        // o sculk no chao vai atras da pessoa; parada como estatua, fica uma mancha aos pes
        if (!r.curando && j.tickCount % (r.etapa >= 3 ? 20 : 4) == 0) {
            float raio = 1.1F + 2.2F * p;
            PacketDistributor.sendToPlayersNear(nivel, null, j.getX(), j.getY(), j.getZ(), 80.0D,
                    new SculkPayloads.Chao(j.getX(), j.getY() - 0.5D, j.getZ(), raio, r.etapa >= 3 ? 45 : 50));
        }
        if (!r.curando && r.etapa < 3) {
            if (r.ticks % 24 == 1) {
                nivel.playSound(null, j.blockPosition(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1.2F, 0.7F + p * 0.6F);
            }
            if (r.ticks % 50 == 25) {
                nivel.playSound(null, j.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.8F, 0.8F + p * 0.5F);
            }
            if (j.tickCount % 5 == 0) {
                nivel.sendParticles(new SculkChargeParticleOptions(j.getRandom().nextFloat() * 6.28F),
                        j.getX(), j.getY() + p * 1.6D, j.getZ(), 2, 0.25D, 0.15D, 0.25D, 0.0D);
            }
        } else if (!r.curando && j.tickCount % 40 == 0) {
            nivel.sendParticles(ParticleTypes.SCULK_SOUL, j.getX(), j.getY() + 1.4D, j.getZ(), 1, 0.25D, 0.2D, 0.25D, 0.02D);
        }
        return true;
    }

    /** A pessoa ficou livre: tira as travas e avisa todo mundo. */
    private static void acabou(ServerLevel nivel, ServerPlayer j) {
        marcar(j.getUUID(), 0);
        cabecaDe(j.getUUID(), CABECA_OLHA);
        travar(j, false);
        nivel.playSound(null, j.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.6F, 1.2F);
        PacketDistributor.sendToAllPlayers(new SculkPayloads.Estatua(j.getUUID(), -1, 0, 0, Optional.empty()));
        j.displayClientMessage(Component.literal("Você está livre do sculk.").withColor(0xFFE08A), true);
    }

    /**
     * A libertacao: a estatua treme com luz saindo das rachaduras (o desenho e do cliente), o sculk cai aos pedacos em tres
     * vezes, da cabeca para os pes, e no fim estoura em luz. So ai a pessoa se mexe. Verdadeiro quando acabou.
     */
    private static boolean libertar(ServerLevel nivel, ServerPlayer j, Registro r) {
        r.cura++;
        double x = j.getX(), y = j.getY(), z = j.getZ();
        if (r.cura == 1) {
            PacketDistributor.sendToAllPlayers(new SculkPayloads.Cura(j.getUUID()));
        }
        var pedacos = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.SCULK.defaultBlockState());
        // uma espiral de luz sobe em volta
        double ang = r.cura * 0.42D, sobe = (r.cura % 33) / 33.0D * 2.1D;
        for (int i = 0; i < 2; i++) {
            nivel.sendParticles(ParticleTypes.END_ROD, x + Math.cos(ang + i * Math.PI) * 0.75D, y + sobe, z + Math.sin(ang + i * Math.PI) * 0.75D,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        for (int i = 0; i < RACHA.length; i++) {
            if (r.cura == RACHA[i]) {
                r.ticks = Math.min(r.ticks, DURACAO * SOBRA[i] / FASES);
                double alto = y + 1.6D - i * 0.55D;
                nivel.playSound(null, j.blockPosition(), SoundEvents.DEEPSLATE_BREAK, SoundSource.PLAYERS, 1.6F, 0.7F + i * 0.15F);
                nivel.playSound(null, j.blockPosition(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.4F, 0.8F + i * 0.2F);
                nivel.sendParticles(pedacos, x, alto, z, 35, 0.3D, 0.2D, 0.3D, 0.1D);
                nivel.sendParticles(ParticleTypes.END_ROD, x, alto, z, 10, 0.25D, 0.2D, 0.25D, 0.06D);
            }
        }
        if (r.cura < LIVRE) {
            return false;
        }
        nivel.sendParticles(ParticleTypes.FLASH, x, y + 1.0D, z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        nivel.sendParticles(pedacos, x, y + 0.9D, z, 90, 0.35D, 0.7D, 0.35D, 0.3D);
        nivel.sendParticles(ParticleTypes.END_ROD, x, y + 1.0D, z, 45, 0.2D, 0.5D, 0.2D, 0.16D);
        nivel.playSound(null, j.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.4F, 0.7F);
        nivel.playSound(null, j.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0F, 1.5F);
        acabou(nivel, j);
        return true;
    }

    /** O instante em que uma parte do corpo trava. */
    private static void travou(ServerLevel nivel, ServerPlayer j, int etapa) {
        nivel.playSound(null, j.blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 1.8F,
                etapa == 3 ? 0.6F : 0.9F);
        nivel.sendParticles(ParticleTypes.SCULK_SOUL, j.getX(), j.getY() + etapa * 0.55D, j.getZ(), 10, 0.35D, 0.3D, 0.35D, 0.03D);
        if (etapa == 1) {
            j.stopRiding();
            espalhar(nivel, j, 2.4D);
            j.displayClientMessage(Component.literal("O sculk tomou as suas pernas...").withColor(0x6FE6E0), true);
        } else if (etapa == 2) {
            j.stopUsingItem();
            j.closeContainer();
            j.displayClientMessage(Component.literal("O sculk tomou os seus braços...").withColor(0x6FE6E0), true);
        } else {
            if (j.isSleeping()) {
                j.stopSleeping();
            }
            j.closeContainer();
        }
    }

    /**
     * Sculk permanente aos pes: so o terreno natural vira bloco de sculk (o que as construcoes usam fica como esta),
     * com o miolo certo, a borda falhada e veias em volta.
     */
    private static void espalhar(ServerLevel nivel, ServerPlayer j, double raio) {
        int alcance = (int) Math.ceil(raio) + 1;
        BlockPos pes = BlockPos.containing(j.getX(), j.getY() - 0.2D, j.getZ());
        int avisos = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        for (int dx = -alcance; dx <= alcance; dx++) {
            for (int dz = -alcance; dz <= alcance; dz++) {
                double d = Math.hypot(pes.getX() + dx + 0.5D - j.getX(), pes.getZ() + dz + 0.5D - j.getZ());
                if (d > raio + 0.9D) {
                    continue;
                }
                // a coluna pode estar um degrau acima ou abaixo
                for (int dy = 1; dy >= -1; dy--) {
                    BlockPos pos = pes.offset(dx, dy, dz);
                    BlockState chao = nivel.getBlockState(pos);
                    BlockState cima = nivel.getBlockState(pos.above());
                    if (chao.isAir() || chao.canBeReplaced() || cima.isSolidRender(nivel, pos.above())) {
                        continue;
                    }
                    if (chao.is(BlockTags.SCULK_REPLACEABLE) && !chao.hasBlockEntity()) {
                        if (d <= raio || j.getRandom().nextInt(12) == 0) {
                            if (!cima.isAir() && cima.canBeReplaced() && cima.getFluidState().isEmpty()) {
                                nivel.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), avisos);
                            }
                            br.csmp.core.mundo.ManchasDeSculk.lembrar(nivel, pos);
                            nivel.setBlock(pos, SculkVivoBlock.em(pos), avisos);
                            if (j.getRandom().nextInt(5) == 0) {
                                nivel.sendParticles(ParticleTypes.SCULK_CHARGE_POP, pos.getX() + 0.5D, pos.getY() + 1.05D,
                                        pos.getZ() + 0.5D, 3, 0.3D, 0.02D, 0.3D, 0.01D);
                            }
                        } else if (cima.isAir() && chao.isFaceSturdy(nivel, pos, Direction.UP) && j.getRandom().nextInt(16) == 0) {
                            nivel.setBlock(pos.above(), Blocks.SCULK_VEIN.defaultBlockState()
                                    .setValue(MultifaceBlock.getFaceProperty(Direction.DOWN), true), avisos);
                        }
                    }
                    break;
                }
            }
        }
    }

    /** Com as pernas tomadas a pessoa nao anda nem pula. Modificadores temporarios. */
    private static void travar(ServerPlayer j, boolean pernas) {
        mudar(j, Attributes.MOVEMENT_SPEED, pernas ? -1.0D : 0.0D);
        mudar(j, Attributes.JUMP_STRENGTH, pernas ? -1.0D : 0.0D);
    }

    private static void mudar(ServerPlayer j, Holder<Attribute> atributo, double quanto) {
        AttributeInstance inst = j.getAttribute(atributo);
        if (inst == null) {
            return;
        }
        AttributeModifier atual = inst.getModifier(TRAVA);
        if (quanto == 0.0D) {
            if (atual != null) {
                inst.removeModifier(TRAVA);
            }
        } else if (atual == null || Math.abs(atual.amount() - quanto) > 0.02D || quanto == -1.0D && atual.amount() != -1.0D) {
            inst.addOrUpdateTransientModifier(new AttributeModifier(TRAVA, quanto, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    // ------------------------------------------------------------------ entrar e sair

    @SubscribeEvent
    public static void entrou(PlayerEvent.PlayerLoggedInEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer j)) {
            return;
        }
        Dados d = dados(j.server);
        d.todos.forEach((id, r) -> {
            PacketDistributor.sendToPlayer(j, recado(id, r));
            if (r.cabeca != CABECA_OLHA) {
                PacketDistributor.sendToPlayer(j, new SculkPayloads.Cabeca(id, r.cabeca, false));
            }
        });
        Registro r = d.todos.get(j.getUUID());
        if (r != null) {
            r.faseEnviada = -2;
            r.cura = 0;
            cabecaDe(j.getUUID(), r.cabeca);
            if (r.etapa >= 1) {
                // ja entra travado, sem um tick de folga
                marcar(j.getUUID(), r.etapa);
                travar(j, true);
            }
        }
    }

    @SubscribeEvent
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        marcar(evento.getEntity().getUUID(), 0);
        cabecaDe(evento.getEntity().getUUID(), CABECA_OLHA);
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        SEM_PERNAS.clear();
        SEM_MAOS.clear();
        PRESOS.clear();
        FALAM.clear();
        DUROS.clear();
    }

    // ------------------------------------------------------------------ estatua nao faz nada e nao morre

    @SubscribeEvent
    public static void dano(LivingIncomingDamageEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer j && semPernas(j.getUUID()) && !evento.getSource().is(DamageTypes.GENERIC_KILL)) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void alvo(LivingChangeTargetEvent evento) {
        if (evento.getNewAboutToBeSetTarget() instanceof ServerPlayer j && semPernas(j.getUUID())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void clicarBloco(PlayerInteractEvent.RightClickBlock evento) {
        if (semMaos(evento.getEntity().getUUID())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void usarItem(PlayerInteractEvent.RightClickItem evento) {
        if (semMaos(evento.getEntity().getUUID())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void clicarEntidade(PlayerInteractEvent.EntityInteract evento) {
        if (semMaos(evento.getEntity().getUUID())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void bater(PlayerInteractEvent.LeftClickBlock evento) {
        if (semMaos(evento.getEntity().getUUID())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void atacar(AttackEntityEvent evento) {
        if (semMaos(evento.getEntity().getUUID())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void pegar(ItemEntityPickupEvent.Pre evento) {
        if (semMaos(evento.getPlayer().getUUID())) {
            evento.setCanPickup(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void experiencia(PlayerXpEvent.PickupXp evento) {
        if (semMaos(evento.getEntity().getUUID())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void falar(ServerChatEvent evento) {
        if (mudo(evento.getPlayer().getUUID())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void comandar(CommandEvent evento) {
        if (evento.getParseResults().getContext().getSource().getEntity() instanceof ServerPlayer j && semPernas(j.getUUID())) {
            evento.setCanceled(true);
        }
    }
}
