package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;
import br.csmp.core.arauto.Arauto;
import br.csmp.core.arauto.ArautoLog;
import br.csmp.core.arauto.ArautoPayloads;
import br.csmp.core.comando.Msg;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * O time da Pureza (pedido do lider, 28/12): os Puros que ela escolhe, nivel 1 a 4. So os administradores escolhem e sobem
 * o nivel (/csmp puro). O nivel fica no proprio jogador, como o do Arauto; ninguem e as duas coisas. Quem nao foi escolhido
 * continua uma pessoa comum (nivel 0).
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Puro {
    public static final String CHAVE = "csmp_puro_nivel";
    public static final String TIME = "csmp_pureza";
    public static final int MAXIMO = 4;
    private static final String[] SUSSURROS = {
            "A luz se despede de você.",
            "A Pureza escolheu você. Abra os olhos.",
            "Onde você pisa, a terra lembra o que era.",
            "Seu corpo já não faz sombra.",
            "Você é a luz."};

    private Puro() {}

    public static int nivel(Player p) {
        return p == null ? 0 : Math.max(0, Math.min(MAXIMO, p.getPersistentData().getInt(CHAVE)));
    }

    public static boolean eh(Player p) {
        return nivel(p) > 0;
    }

    /** Muda o nivel. Falso se a pessoa e Arauto (precisa ser curada antes). */
    public static boolean definir(ServerPlayer p, int nivel, boolean efeito) {
        nivel = Math.max(0, Math.min(MAXIMO, nivel));
        if (nivel > 0 && Arauto.eh(p)) {
            return false;
        }
        int antes = nivel(p);
        p.getPersistentData().putInt(CHAVE, nivel);
        time(p);
        if (nivel < antes) {
            PuroPoderes.tirarEfeitos(p, nivel);
        }
        if (nivel <= antes) {
            Ascensao.cancelar(p);
        } else if (efeito) {
            // o feixe vem na escolha e no ultimo nivel; no meio do caminho o corpo so vai se acendendo
            if (antes > 0 && nivel < MAXIMO || !Ascensao.comecar(p, antes, nivel)) {
                acender(p, nivel);
            }
        }
        if (nivel != antes) {
            ArautoLog.evento("Pureza", p.getGameProfile().getName() + ": nível " + antes + " → " + nivel
                    + (nivel == 0 ? " (deixou o time)" : ""));
        }
        if (nivel > 0 && antes == 0) {
            br.csmp.core.paz.ServerPaz.mandarClima(p);
        }
        sincronizar(p.server);
        return true;
    }

    /** Virou Arauto: deixa de ser Puro, sem cerimonia. */
    public static void perder(ServerPlayer p) {
        if (eh(p)) {
            definir(p, 0, false);
        }
    }

    /** O brilho e o sussurro da subida de nivel. */
    static void acender(ServerPlayer p, int nivel) {
        ServerLevel m = p.serverLevel();
        m.playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.4F, 1.4F);
        m.playSound(null, p.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.4F, 1.3F);
        m.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1.0D, p.getZ(), 50, 0.35D, 0.8D, 0.35D, 0.05D);
        m.sendParticles(ParticleTypes.WAX_ON, p.getX(), p.getY() + 0.2D, p.getZ(), 30, 0.5D, 0.1D, 0.5D, 0.1D);
        sussurro(p, SUSSURROS[nivel]);
    }

    static void sussurro(ServerPlayer p, String texto) {
        p.displayClientMessage(Component.literal(texto).withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), true);
    }

    // ------------------------------------------------------------------ time do placar

    /** Puro no time da Pureza (sem cor, como o do Caos); quem esta no time do Vazio fica la e volta ao sair. */
    private static void time(ServerPlayer p) {
        var placar = p.server.getScoreboard();
        String nome = p.getScoreboardName();
        PlayerTeam atual = placar.getPlayersTeam(nome);
        if (eh(p)) {
            if (atual == null || Arauto.TIME.equals(atual.getName())) {
                PlayerTeam time = placar.getPlayerTeam(TIME);
                if (time == null) {
                    time = placar.addPlayerTeam(TIME);
                    time.setDisplayName(Component.literal("Pureza"));
                }
                placar.addPlayerToTeam(nome, time);
            }
        } else if (atual != null && TIME.equals(atual.getName())) {
            placar.removePlayerFromTeam(nome, atual);
        }
    }

    // ------------------------------------------------------------------ sincronizar

    private static PuroPayloads.Niveis niveis(MinecraftServer s) {
        Map<UUID, Integer> mapa = new HashMap<>();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            int n = Ascensao.visto(p, nivel(p));
            if (n > 0) {
                mapa.put(p.getUUID(), n);
            }
        }
        return new PuroPayloads.Niveis(mapa);
    }

    static void sincronizar(MinecraftServer s) {
        PuroPayloads.Niveis recado = niveis(s);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            ArautoPayloads.enviar(p, recado);
        }
    }

    @SubscribeEvent
    public static void entrou(PlayerEvent.PlayerLoggedInEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p) {
            time(p);
            sincronizar(p.server);
        }
    }

    @SubscribeEvent
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p) {
            p.server.execute(() -> sincronizar(p.server));
        }
    }

    @SubscribeEvent
    public static void clonou(PlayerEvent.Clone evento) {
        int n = evento.getOriginal().getPersistentData().getInt(CHAVE);
        if (n > 0) {
            evento.getEntity().getPersistentData().putInt(CHAVE, n);
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        if (evento.getServer().getTickCount() % 100 == 50) {
            for (ServerPlayer p : evento.getServer().getPlayerList().getPlayers()) {
                if (eh(p)) {
                    time(p);
                }
            }
        }
    }

    // ------------------------------------------------------------------ comandos

    /** /csmp puro escolher|nivel|ver|lista|recarga */
    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("puro")
                .then(Commands.literal("escolher")
                        .then(Commands.argument("jogador", EntityArgument.player())
                                .executes(ctx -> escolher(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador")))))
                .then(Commands.literal("nivel")
                        .then(Commands.argument("jogadores", EntityArgument.players())
                                .then(Commands.argument("nivel", IntegerArgumentType.integer(0, MAXIMO))
                                        .executes(ctx -> mudar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"),
                                                IntegerArgumentType.getInteger(ctx, "nivel"))))))
                .then(Commands.literal("ver")
                        .then(Commands.argument("jogador", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
                                    int n = nivel(p);
                                    Msg.ok(ctx.getSource(), "{" + p.getGameProfile().getName() + "}" + (n == 0
                                            ? " não foi escolhido pela Pureza." : " é Puro, nível {" + n + "}."), false);
                                    return n;
                                })))
                .then(Commands.literal("recarga")
                        .then(Commands.argument("jogador", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
                                    PuroPoderes.zerarRecargas(p);
                                    Msg.ok(ctx.getSource(), "Poderes liberados de novo para {" + p.getGameProfile().getName() + "}.", true);
                                    return 1;
                                })))
                .then(Commands.literal("lista").executes(ctx -> {
                    List<ServerPlayer> puros = ctx.getSource().getServer().getPlayerList().getPlayers().stream().filter(Puro::eh).toList();
                    StringBuilder sb = new StringBuilder(puros.isEmpty() ? "Nenhum Puro escolhido online." : "Puros online: ");
                    for (ServerPlayer p : puros) {
                        sb.append("{").append(p.getGameProfile().getName()).append("} (").append(nivel(p)).append(")  ");
                    }
                    Msg.ok(ctx.getSource(), sb.toString().trim(), false);
                    return puros.size();
                }));
    }

    private static int escolher(CommandSourceStack fonte, ServerPlayer p) {
        String nome = p.getGameProfile().getName();
        if (eh(p)) {
            Msg.erro(fonte, nome + " já é Puro, nível " + nivel(p) + ". Para subir: /csmp puro nivel " + nome + " <1-4>.");
            return 0;
        }
        return mudar(fonte, List.of(p), 1);
    }

    private static int mudar(CommandSourceStack fonte, Collection<ServerPlayer> jogadores, int nivel) {
        int n = 0;
        for (ServerPlayer p : jogadores) {
            String nome = p.getGameProfile().getName();
            if (definir(p, nivel, true)) {
                n++;
                Msg.ok(fonte, nivel == 0 ? "{" + nome + "} deixou o time da Pureza." : "{" + nome + "} é Puro, nível {" + nivel + "}.", true);
            } else {
                Msg.erro(fonte, nome + " é Arauto. Cure antes: /csmp arauto nivel " + nome + " 0.");
            }
        }
        return n;
    }
}
