package br.csmp.core.caos;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * /csmp chaosfalar &lt;jogadores&gt; &lt;mensagem&gt;: o Caos fala com os jogadores escolhidos. Aparece para eles uma caixa de
 * dialogo que abre com animacao, as letras surgindo uma a uma e um olho em cima; depois ela fecha sozinha.
 * Ex.: /csmp chaosfalar @a Eu vejo voces.   /csmp chaosfalar Neru Voce nao deveria estar aqui.
 */
public final class CaosFalaComando {
    private CaosFalaComando() {}

    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("chaosfalar")
                .then(Commands.argument("jogadores", EntityArgument.players())
                        .then(Commands.argument("mensagem", StringArgumentType.greedyString())
                                .executes(ctx -> falar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"),
                                        StringArgumentType.getString(ctx, "mensagem")))));
    }

    private static int falar(CommandSourceStack fonte, Collection<ServerPlayer> jogadores, String mensagem) {
        String texto = mensagem.strip();
        if (texto.isEmpty()) {
            fonte.sendFailure(Component.literal("Escreva o que o Caos vai falar."));
            return 0;
        }
        if (texto.length() > CaosFalaPayload.MAXIMO) {
            fonte.sendFailure(Component.literal("Mensagem longa demais (maximo " + CaosFalaPayload.MAXIMO + " letras)."));
            return 0;
        }
        CaosFalaPayload pacote = new CaosFalaPayload(texto);
        for (ServerPlayer jogador : jogadores) {
            PacketDistributor.sendToPlayer(jogador, pacote);
        }
        int n = jogadores.size();
        fonte.sendSuccess(() -> Component.literal("O Caos falou com " + n + (n == 1 ? " jogador." : " jogadores.")), true);
        return n;
    }
}
