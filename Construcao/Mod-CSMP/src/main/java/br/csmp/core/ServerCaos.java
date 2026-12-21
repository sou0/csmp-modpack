package br.csmp.core;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Le o #caos do datapack csmp_caos e avisa os clientes quando muda. */
public final class ServerCaos {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static int ultimo = Integer.MIN_VALUE;

    private ServerCaos() {}

    /** Tick do servidor em que a bossbar do medidor e desligada de verdade (depois do fade de esconder). -1 = nada agendado. */
    private static int esconderEm = -1;
    private static final int TICKS_DO_FADE = 40;

    public static void agendarEsconder(MinecraftServer server) {
        esconderEm = server.getTickCount() + TICKS_DO_FADE;
    }

    public static void cancelarEsconder() {
        esconderEm = -1;
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (esconderEm >= 0 && server.getTickCount() >= esconderEm) {
            esconderEm = -1;
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput()
                    .withPermission(4), "function csmp_caos:barra");
        }
        if (server.getTickCount() % 20 != 0) return;
        int valor = ler(server);
        ClimaDoCaos.atualizar(server, valor);
        br.csmp.core.caos.Finale.avisarSeMudou(server);
        if (valor != ultimo) {
            ultimo = valor;
            PacketDistributor.sendToAllPlayers(new CaosPayload(valor));
        }
    }

    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, new CaosPayload(ler(player.server)));
            br.csmp.core.caos.Finale.aoEntrar(player);
        }
    }

    /** Renasceu (inclusive voltando do Vazio): recebe na hora o clima do mundo onde apareceu. */
    public static void onRenascer(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            br.csmp.core.compat.Atmospherics.sincronizar(player);
        }
    }

    /**
     * Jogador matou jogador: soma o "ganho" (#ganho, padrao 10) ao caos. Antes isso dependia do placar
     * playerKillCount do jogo, que nao sobe quando a morte vem de magia, cajado, flecha de mod ou de um empurrao para
     * o precipicio em alguns mods; aqui vale quem deu o golpe ou, se nao houver, quem bateu por ultimo (getKillCredit).
     * Mortes canceladas (reviver, totem) nao contam.
     */
    public static void onMorte(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (event.getEntity() instanceof net.minecraft.world.entity.npc.Villager aldeao) {
            aoMorrerAldeao(event, aldeao);
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer morto)) return;
        net.minecraft.world.entity.player.Player matador = null;
        if (event.getSource().getEntity() instanceof net.minecraft.world.entity.player.Player p) {
            matador = p;
        } else if (morto.getKillCredit() instanceof net.minecraft.world.entity.player.Player p) {
            matador = p;
        }
        // caido no mod de reviver que desistiu (ou o tempo acabou): vale quem derrubou
        java.util.UUID derrubador = event.isCanceled() ? null : br.csmp.core.compat.QuedaRevive.consumir(morto);
        boolean porJogador = derrubador != null || (matador != null && matador != morto);
        // registro no console do servidor, para saber por que uma morte contou ou nao
        String motivo = event.isCanceled() ? "nao contou: morte cancelada (reviver/totem)"
                : porJogador ? (derrubador != null ? "contou (tinha sido derrubado por jogador)" : "contou")
                : matador == null ? "nao contou: nenhum jogador causou" : "nao contou: se matou";
        LOG.info("[CSMP caos] {} morreu (causa {}, de {}, credito {}): {}", morto.getName().getString(),
                event.getSource().getMsgId(), event.getSource().getEntity() == null ? "-" : event.getSource().getEntity().getName().getString(),
                morto.getKillCredit() == null ? "-" : morto.getKillCredit().getName().getString(), motivo);
        if (event.isCanceled() || !porJogador) return;
        somar(morto.server);
    }

    /** Caos que sobe quando um jogador mata um aldeao, em centesimos de ponto (150 = 1,5). */
    private static final int ALDEAO_MORTO = 150;

    /** Jogador matou aldeao (golpe direto ou bateu por ultimo): o caos sobe 1,5. */
    private static void aoMorrerAldeao(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event,
                                       net.minecraft.world.entity.npc.Villager aldeao) {
        if (event.isCanceled() || aldeao.getServer() == null) return;
        boolean porJogador = event.getSource().getEntity() instanceof net.minecraft.world.entity.player.Player
                || aldeao.getKillCredit() instanceof net.minecraft.world.entity.player.Player;
        if (!porJogador) return;
        LOG.info("[CSMP caos] aldeao morto por jogador (causa {}): contou +1,5", event.getSource().getMsgId());
        ajustar(aldeao.getServer(), ALDEAO_MORTO);
    }

    /** Medidor travado por um operador (/csmp caos travar): so os comandos mexem nele. Fica no placar, vale depois de reiniciar. */
    public static boolean travado(MinecraftServer server) {
        Scoreboard sb = server.getScoreboard();
        Objective cfg = sb.getObjective("csmp_cfg");
        ReadOnlyScoreInfo info = cfg == null ? null : sb.getPlayerScoreInfo(ScoreHolder.forNameOnly("#travado"), cfg);
        return info != null && info.value() == 1;
    }

    private static void somar(MinecraftServer server) {
        if (travado(server)) return;
        Scoreboard sb = server.getScoreboard();
        Objective caos = sb.getObjective("csmp_caos");
        Objective cfg = sb.getObjective("csmp_cfg");
        if (caos == null) return;
        ReadOnlyScoreInfo g = cfg == null ? null : sb.getPlayerScoreInfo(ScoreHolder.forNameOnly("#ganho"), cfg);
        int ganho = g == null ? 10 : g.value();
        var placar = sb.getOrCreatePlayerScore(ScoreHolder.forNameOnly("#caos"), caos);
        placar.set(Math.max(0, Math.min(100, placar.get() + ganho)));
        // atualiza a barra, o nivel e o clima na hora (a mesma funcao do datapack)
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput()
                .withPermission(4), "function csmp_caos:atualizar");
    }

    /**
     * Soma ou tira caos em CENTÉSIMOS de ponto (50 = 0,5; -100 = 1; -10 = 0,10). O placar só guarda inteiros, então a
     * fração que sobra fica em {@link br.csmp.core.caos.CaosExtra} e entra na próxima conta. O caos fica entre 0 e 100.
     */
    public static void ajustar(MinecraftServer server, int centesimos) {
        ajustarMilesimos(server, centesimos * 10);
    }

    /**
     * Igual a {@link #ajustar}, mas em MILÉSIMOS de ponto (1 = 0,001). Serve para as ações que mexem muito pouco no
     * caos, como quebrar um bloco de sculk.
     */
    public static void ajustarMilesimos(MinecraftServer server, int milesimos) {
        Scoreboard sb = server.getScoreboard();
        Objective caos = sb.getObjective("csmp_caos");
        if (caos == null || milesimos == 0 || travado(server)) return;
        var extra = br.csmp.core.caos.CaosExtra.obter(server);
        var placar = sb.getOrCreatePlayerScore(ScoreHolder.forNameOnly("#caos"), caos);
        int atual = placar.get();
        long total = (long) extra.fracaoAtual() + milesimos;
        int inteiros = (int) Math.floorDiv(total, 1000L);
        int resto = (int) Math.floorMod(total, 1000L);
        int novo = Math.max(0, Math.min(100, atual + inteiros));
        if (novo != atual + inteiros) resto = 0; // bateu no 0 ou no 100: a sobra não vale
        extra.definirFracao(resto);
        if (novo != atual) {
            placar.set(novo);
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput()
                    .withPermission(4), "function csmp_caos:atualizar");
        }
    }

    public static int ler(MinecraftServer server) {
        Scoreboard sb = server.getScoreboard();
        Objective obj = sb.getObjective("csmp_caos");
        if (obj == null) return 0;
        ReadOnlyScoreInfo info = sb.getPlayerScoreInfo(ScoreHolder.forNameOnly("#caos"), obj);
        return info == null ? 0 : info.value();
    }
}