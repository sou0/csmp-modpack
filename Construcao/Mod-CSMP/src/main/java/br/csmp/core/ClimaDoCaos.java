package br.csmp.core;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.fml.ModList;

/**
 * O tempo fechando conforme o caos, com o Create: Atmospherics. Quem manda na chuva do pack e o clima por regiao dele,
 * que reescreve o clima do jogo a todo instante: o "/weather thunder" do datapack era desfeito na hora. Aqui o caos
 * forca o clima do proprio Atmospherics no mundo inteiro (e as nuvens do Create Sky acompanham).
 *
 * Abaixo de 25% o clima fica por conta do mod. Desligar: config_clima {valor:0}.
 */
final class ClimaDoCaos {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Cada fase: tipo de clima do Atmospherics e intensidade (0 a 2). Do tempo fechando ate a pior tempestade. */
    private record Fase(int aPartirDe, String tipo, double forca) {}

    private static final Fase[] FASES = {
            new Fase(25, "cloudy", 0.6D),
            new Fase(35, "overcast", 1.0D),
            new Fase(50, "storm", 0.7D),
            new Fase(60, "storm", 1.1D),
            new Fase(75, "thunderstorm", 1.1D),
            new Fase(90, "thunderstorm", 1.7D),
    };

    private static final int DURACAO = 300; // segundos que o clima forcado dura sozinho
    private static final int RENOVAR = 60;  // segundos entre renovacoes (o mesmo clima, sem corte)

    private static MinecraftServer dono;
    private static int aplicada = -1; // indice da fase forcada por nos; -1 = nada forcado
    private static int segundos;

    private ClimaDoCaos() {}

    /** Chamado uma vez por segundo. */
    static void atualizar(MinecraftServer servidor, int caos) {
        if (!ModList.get().isLoaded("aeronauticswinds")) return;
        if (servidor != dono) {
            dono = servidor;
            aplicada = -1;
        }
        int fase = ligado(servidor) ? fase(caos) : -1;
        if (fase < 0) {
            // so devolve o clima se fomos nos que forcamos (nao apaga um clima que o admin escolheu)
            if (aplicada >= 0) {
                rodar(servidor, "atmospherics weather reset world");
                aplicada = -1;
                LOG.info("[CSMP clima] caos {}: clima devolvido ao Atmospherics", caos);
            }
            return;
        }
        if (fase == aplicada && ++segundos < RENOVAR) return;
        boolean mudou = fase != aplicada;
        Fase f = FASES[fase];
        if (rodar(servidor, "atmospherics weather set " + f.tipo() + " " + f.forca() + " " + DURACAO + " world")) {
            aplicada = fase;
            if (mudou) {
                LOG.info("[CSMP clima] caos {}: forcado {} {}", caos, f.tipo(), f.forca());
            }
        }
        segundos = 0;
    }

    private static int fase(int caos) {
        int escolhida = -1;
        for (int i = 0; i < FASES.length; i++) {
            if (caos >= FASES[i].aPartirDe()) escolhida = i;
        }
        return escolhida;
    }

    /** O mesmo interruptor do datapack (#clima em csmp_cfg); sem valor, ligado. */
    private static boolean ligado(MinecraftServer servidor) {
        Scoreboard placar = servidor.getScoreboard();
        Objective cfg = placar.getObjective("csmp_cfg");
        if (cfg == null) return true;
        ReadOnlyScoreInfo valor = placar.getPlayerScoreInfo(ScoreHolder.forNameOnly("#clima"), cfg);
        return valor == null || valor.value() == 1;
    }

    private static boolean rodar(MinecraftServer servidor, String comando) {
        try {
            servidor.getCommands().getDispatcher().execute(comando,
                    servidor.createCommandSourceStack().withSuppressedOutput().withPermission(4));
            return true;
        } catch (CommandSyntaxException e) {
            LOG.warn("[CSMP clima] o Atmospherics recusou o comando '{}': {}", comando, e.getMessage());
            return false;
        }
    }
}
