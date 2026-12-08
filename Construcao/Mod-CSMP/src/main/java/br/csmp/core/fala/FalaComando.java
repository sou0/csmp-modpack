package br.csmp.core.fala;

import br.csmp.core.comando.Msg;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * "falar &lt;jogadores&gt; &lt;mensagem&gt;": a caixa de dialogo do Caos (vermelha, com o olho) ou da Pureza (branca e
 * dourada, com o halo) aparece para os jogadores escolhidos. Ex.: /csmp caos falar @a Eu vejo voces.
 */
public final class FalaComando {
    private FalaComando() {}

    public static LiteralArgumentBuilder<CommandSourceStack> falar(int voz) {
        return Commands.literal("falar")
                .then(Commands.argument("jogadores", EntityArgument.players())
                        .then(Commands.argument("mensagem", StringArgumentType.greedyString())
                                .executes(ctx -> enviar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"),
                                        StringArgumentType.getString(ctx, "mensagem"), voz))));
    }

    public static int enviar(CommandSourceStack fonte, Collection<ServerPlayer> jogadores, String mensagem, int voz) {
        String texto = mensagem.strip().replaceAll("\\s+", " ");
        if (texto.isEmpty()) {
            Msg.erro(fonte, "Escreva a mensagem.");
            return 0;
        }
        if (texto.length() > FalaPayload.MAXIMO) {
            Msg.erro(fonte, "Mensagem longa demais: " + texto.length() + " letras (maximo " + FalaPayload.MAXIMO + ").");
            return 0;
        }
        FalaPayload pacote = new FalaPayload(voz, texto);
        for (ServerPlayer jogador : jogadores) {
            PacketDistributor.sendToPlayer(jogador, pacote);
        }
        int n = jogadores.size();
        String quem = voz == FalaPayload.PUREZA ? "A Pureza" : "O Caos";
        Msg.ok(fonte, quem + " falou com {" + n + "} " + (n == 1 ? "jogador" : "jogadores") + ".", true);
        return n;
    }
}
