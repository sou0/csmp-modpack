package br.csmp.core.caos;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * O finale do caos (fase 5): uma musica so para ocasioes especiais, ligada e desligada por comando. Enquanto esta
 * ligado, ela toca para todos, em qualquer dimensao, no lugar das musicas das fases 1 a 4.
 *  /csmp finale ligar   |   /csmp finale desligar   |   /csmp finale ver
 * Fica guardado no placar (#finale em csmp_cfg, 1 = ligado): continua ligado depois de reiniciar o servidor e da para
 * ligar por bloco de comando ou datapack com /scoreboard players set #finale csmp_cfg 1.
 */
public final class Finale {
    private static final String PLACAR = "csmp_cfg";
    private static final ScoreHolder MARCA = ScoreHolder.forNameOnly("#finale");
    private static Boolean ultimo;

    private Finale() {}

    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("finale")
                .then(Commands.literal("ligar").executes(ctx -> mudar(ctx.getSource(), true)))
                .then(Commands.literal("desligar").executes(ctx -> mudar(ctx.getSource(), false)))
                .then(Commands.literal("ver").executes(ctx -> {
                    boolean ligado = ligado(ctx.getSource().getServer());
                    ctx.getSource().sendSuccess(() -> Component.literal("Finale (musica da fase 5): "
                            + (ligado ? "LIGADO" : "desligado")), false);
                    return ligado ? 1 : 0;
                }));
    }

    private static int mudar(CommandSourceStack fonte, boolean ligar) {
        Scoreboard sb = fonte.getServer().getScoreboard();
        Objective obj = sb.getObjective(PLACAR);
        if (obj == null) {
            obj = sb.addObjective(PLACAR, ObjectiveCriteria.DUMMY, Component.literal(PLACAR),
                    ObjectiveCriteria.RenderType.INTEGER, false, null);
        }
        sb.getOrCreatePlayerScore(MARCA, obj).set(ligar ? 1 : 0);
        avisarSeMudou(fonte.getServer());
        fonte.sendSuccess(() -> Component.literal(ligar
                ? "Finale ligado: a musica da fase 5 toca para todos."
                : "Finale desligado: volta a musica da fase do caos."), true);
        return 1;
    }

    public static boolean ligado(MinecraftServer servidor) {
        Scoreboard sb = servidor.getScoreboard();
        Objective obj = sb.getObjective(PLACAR);
        if (obj == null) return false;
        ReadOnlyScoreInfo info = sb.getPlayerScoreInfo(MARCA, obj);
        return info != null && info.value() > 0;
    }

    /** Chamado a cada segundo e depois do comando: so manda para os clientes quando muda. */
    public static void avisarSeMudou(MinecraftServer servidor) {
        boolean agora = ligado(servidor);
        if (ultimo == null || ultimo != agora) {
            ultimo = agora;
            PacketDistributor.sendToAllPlayers(new FinalePayload(agora));
        }
    }

    public static void aoEntrar(ServerPlayer jogador) {
        PacketDistributor.sendToPlayer(jogador, new FinalePayload(ligado(jogador.server)));
    }
}
