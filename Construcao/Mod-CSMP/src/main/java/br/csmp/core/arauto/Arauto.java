package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.comando.Msg;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * O Voto do Arauto: quem faz o pacto num Monolito entra para o lado do Caos e vira Arauto, nivel 1 a 4 (0 = Puro).
 * O nivel fica no proprio jogador (sobrevive a morte e a reinicios) e so os administradores sobem os niveis seguintes
 * (/csmp arauto nivel). Os Arautos entram no time "csmp_caos" do placar (sem cor, para nao denunciar ninguem pelo nome).
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Arauto {
    static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    public static final String CHAVE = "csmp_arauto_nivel";
    public static final String TIME = "csmp_caos";
    public static final int MAXIMO = 4;

    /** O que o Arauto sente ao chegar em cada nivel (so ele le). */
    private static final String[] SUSSURROS = {
            "",
            "Seus olhos se abrem para o escuro.",
            "Suas mãos já não são só suas.",
            "Algo corre nas suas veias.",
            "Você é o Receptáculo."};

    private Arauto() {}

    public static int nivel(Player jogador) {
        return jogador == null ? 0 : Math.max(0, Math.min(MAXIMO, jogador.getPersistentData().getInt(CHAVE)));
    }

    public static boolean eh(Player jogador) {
        return nivel(jogador) > 0;
    }

    /** Muda o nivel. {@code efeito}: mostra a transformacao (som, particulas, sussurro) quando sobe. */
    public static void definir(ServerPlayer jogador, int nivel, boolean efeito) {
        int antes = nivel(jogador);
        nivel = Math.max(0, Math.min(MAXIMO, nivel));
        jogador.getPersistentData().putInt(CHAVE, nivel);
        if (nivel > 0) {
            br.csmp.core.pureza.Puro.perder(jogador);
        }
        time(jogador);
        if (nivel < antes) {
            ArautoPoderes.tirarEfeitos(jogador, nivel);
        }
        if (nivel <= antes) {
            Casulo.cancelar(jogador);
        } else if (efeito && !Casulo.comecar(jogador, antes, nivel)) {
            transformar(jogador, nivel);
        }
        if (nivel != antes) {
            ArautoLog.evento("Nível", jogador.getGameProfile().getName() + ": nível " + antes + " → " + nivel
                    + (nivel == 0 ? " (voltou a ser Puro)" : ""));
        }
        if (nivel != antes) {
            Missao.nivelMudou(jogador, antes, nivel);
        }
        if (nivel < MAXIMO) {
            Formas.perder(jogador);
        }
        if (nivel == 0) {
            Juizo.liberar(jogador);
        }
        sincronizar(jogador.server);
    }

    static void transformar(ServerPlayer jogador, int nivel) {
        ServerLevel nivelMundo = jogador.serverLevel();
        nivelMundo.playSound(null, jogador.blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 1.6F, 0.6F);
        nivelMundo.playSound(null, jogador.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.4F, 0.7F);
        nivelMundo.sendParticles(ParticleTypes.SCULK_SOUL, jogador.getX(), jogador.getY() + 1.0D, jogador.getZ(),
                24, 0.4D, 0.7D, 0.4D, 0.02D);
        nivelMundo.sendParticles(ParticleTypes.SCULK_CHARGE_POP, jogador.getX(), jogador.getY() + 1.0D, jogador.getZ(),
                30, 0.5D, 0.9D, 0.5D, 0.01D);
        jogador.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, true, false, false));
        jogador.displayClientMessage(Component.literal(SUSSURROS[nivel])
                .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC), true);
    }

    // ------------------------------------------------------------------ time do placar

    private static PlayerTeam timeDoCaos(MinecraftServer servidor) {
        var placar = servidor.getScoreboard();
        PlayerTeam time = placar.getPlayerTeam(TIME);
        if (time == null) {
            time = placar.addPlayerTeam(TIME);
            time.setDisplayName(Component.literal("Caos"));
        }
        return time;
    }

    /** Arauto no time do Caos; Puro fora dele. Quem esta no time do Vazio fica la (volta ao sair). */
    static void time(ServerPlayer jogador) {
        var placar = jogador.server.getScoreboard();
        String nome = jogador.getScoreboardName();
        PlayerTeam atual = placar.getPlayersTeam(nome);
        if (eh(jogador)) {
            if (atual == null) {
                placar.addPlayerToTeam(nome, timeDoCaos(jogador.server));
            }
        } else if (atual != null && TIME.equals(atual.getName())) {
            placar.removePlayerFromTeam(nome, atual);
        }
    }

    // ------------------------------------------------------------------ sincronizar

    public static Map<UUID, Integer> niveis(MinecraftServer servidor) {
        Map<UUID, Integer> mapa = new HashMap<>();
        for (ServerPlayer j : servidor.getPlayerList().getPlayers()) {
            int n = Casulo.visto(j, nivel(j));
            if (n > 0) {
                mapa.put(j.getUUID(), n);
            }
        }
        return mapa;
    }

    public static void sincronizar(MinecraftServer servidor) {
        PacketDistributor.sendToAllPlayers(new ArautoPayloads.Niveis(niveis(servidor)));
    }

    @SubscribeEvent
    public static void aoEntrar(PlayerEvent.PlayerLoggedInEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer jogador) {
            time(jogador);
            sincronizar(jogador.server);
        }
    }

    @SubscribeEvent
    public static void aoSair(PlayerEvent.PlayerLoggedOutEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer jogador) {
            jogador.server.execute(() -> sincronizar(jogador.server));
        }
    }

    @SubscribeEvent
    public static void aoClonar(PlayerEvent.Clone evento) {
        int n = evento.getOriginal().getPersistentData().getInt(CHAVE);
        if (n > 0) {
            evento.getEntity().getPersistentData().putInt(CHAVE, n);
        }
    }

    @SubscribeEvent
    public static void aoRenascer(PlayerEvent.PlayerRespawnEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer jogador) {
            sincronizar(jogador.server);
        }
    }

    /** A cada 5 s: quem saiu do time do Vazio volta para o do Caos. */
    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        MinecraftServer servidor = evento.getServer();
        if (servidor.getTickCount() % 100 == 0) {
            for (ServerPlayer j : servidor.getPlayerList().getPlayers()) {
                if (eh(j)) {
                    time(j);
                }
            }
        }
    }

    // ------------------------------------------------------------------ comandos

    /** /csmp arauto nivel|forma|ver|lista */
    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("arauto")
                .then(Commands.literal("nivel")
                        .then(Commands.argument("jogadores", EntityArgument.players())
                                .then(Commands.argument("nivel", IntegerArgumentType.integer(0, MAXIMO))
                                        .executes(ctx -> mudar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"),
                                                IntegerArgumentType.getInteger(ctx, "nivel"))))))
                .then(Commands.literal("ver")
                        .then(Commands.argument("jogador", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer j = EntityArgument.getPlayer(ctx, "jogador");
                                    int n = nivel(j);
                                    Msg.ok(ctx.getSource(), j.getGameProfile().getName()
                                            + (n == 0 ? " é Puro." : " é Arauto, nível " + n
                                                    + (Formas.forma(j) == 0 ? "" : " (" + Formas.NOMES[Formas.forma(j)] + ")") + "."), false);
                                    return n;
                                })))
                .then(Missao.comando())
                .then(Formas.comando())
                .then(FarolSculk.comando())
                .then(ArenaSculk.comando())
                .then(Commands.literal("cair")
                        .then(Commands.argument("jogadores", EntityArgument.players())
                                .executes(ctx -> queda(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), 0))))
                .then(Commands.literal("levantar")
                        .then(Commands.argument("jogadores", EntityArgument.players())
                                .executes(ctx -> queda(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), 1))))
                .then(Commands.literal("curar")
                        .then(Commands.argument("jogadores", EntityArgument.players())
                                .executes(ctx -> queda(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), 2))))
                .then(Commands.literal("pacto")
                        .then(Commands.argument("jogador", EntityArgument.player())
                                .executes(ctx -> pactoForcado(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador")))))
                .then(Commands.literal("lista").executes(ctx -> {
                    Map<UUID, Integer> mapa = niveis(ctx.getSource().getServer());
                    if (mapa.isEmpty()) {
                        Msg.ok(ctx.getSource(), "Nenhum Arauto online.", false);
                        return 0;
                    }
                    StringBuilder sb = new StringBuilder("Arautos online: ");
                    for (ServerPlayer j : ctx.getSource().getServer().getPlayerList().getPlayers()) {
                        if (eh(j)) {
                            sb.append(j.getGameProfile().getName()).append(" (").append(nivel(j)).append(")  ");
                        }
                    }
                    Msg.ok(ctx.getSource(), sb.toString().trim(), false);
                    return mapa.size();
                }));
    }

    /**
     * Conduz o pacto de um jogador que esta num Monolito (sem gastar coracao): a primeira vez faz a Mao surgir para ele;
     * a segunda (com a Mao ja esperando), a Mao o agarra.
     */
    private static int pactoForcado(CommandSourceStack fonte, ServerPlayer p) {
        var mundo = p.serverLevel();
        var area = p.getBoundingBox().inflate(12.0D);
        for (MaoEntity m : mundo.getEntitiesOfClass(MaoEntity.class, area)) {
            if (p.getUUID().equals(m.alvo) && m.fase() == 1) {
                m.comecar(mundo, p);
                Msg.ok(fonte, "A Mão agarrou " + p.getGameProfile().getName() + ".", true);
                return 1;
            }
        }
        for (NucleoEntity n : mundo.getEntitiesOfClass(NucleoEntity.class, area)) {
            if (n.estado() == 0) {
                n.despertar(p);
                Msg.ok(fonte, "A Mão surgiu para " + p.getGameProfile().getName() + ". Use o comando de novo para ela agarrar.", true);
                return 1;
            }
        }
        Msg.erro(fonte, p.getGameProfile().getName() + " não está perto de um Núcleo livre (12 blocos).");
        return 0;
    }

    /** qual: 0 cair, 1 levantar (continua Arauto), 2 curar (volta a ser Puro). */
    private static int queda(CommandSourceStack fonte, Collection<ServerPlayer> jogadores, int qual) {
        int n = 0;
        for (ServerPlayer j : jogadores) {
            String nome = j.getGameProfile().getName();
            boolean foi = switch (qual) {
                case 0 -> Juizo.derrubarPorComando(j);
                case 1 -> {
                    boolean estava = Juizo.caido(j);
                    Juizo.liberar(j);
                    yield estava;
                }
                default -> Juizo.curar(j, fonte.getPlayer());
            };
            if (foi) {
                n++;
                Msg.ok(fonte, nome + switch (qual) {
                    case 0 -> " caiu. Para curar: /csmp arauto curar " + nome;
                    case 1 -> " se levantou e continua Arauto.";
                    default -> " foi curado e voltou a ser Puro.";
                }, true);
            } else {
                Msg.erro(fonte, nome + (qual == 0 ? " não é Arauto, já está caído ou virou estátua." : " não está caído."));
            }
        }
        return n;
    }

    private static int mudar(CommandSourceStack fonte, Collection<ServerPlayer> jogadores, int nivel) {
        for (ServerPlayer j : jogadores) {
            definir(j, nivel, true);
        }
        Msg.ok(fonte, (nivel == 0 ? "Voltou a ser Puro: " : "Arauto nível " + nivel + ": ")
                + jogadores.stream().map(j -> j.getGameProfile().getName()).reduce((a, b) -> a + ", " + b).orElse(""), true);
        return jogadores.size();
    }
}
