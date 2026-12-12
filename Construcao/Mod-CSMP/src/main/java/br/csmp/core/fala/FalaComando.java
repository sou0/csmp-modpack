package br.csmp.core.fala;

import br.csmp.core.comando.Msg;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Collection;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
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
        avisarOps(fonte.getServer(), jogadores, quem, texto, voz);
        // false: os OPs ja receberam a fala acima, o aviso automatico de comando so repetiria
        Msg.ok(fonte, quem + " falou com {" + n + "} " + (n == 1 ? "jogador" : "jogadores") + ".", false);
        return n;
    }

    /**
     * Todo OP acompanha a fala no chat, mesmo sem ter enviado nem recebido (inclusive quem enviou). Quem esta entre os
     * escolhidos fica de fora daqui porque o proprio jogo dele ja poe a linha no chat (ver {@link Dialogo}).
     */
    private static void avisarOps(MinecraftServer servidor, Collection<ServerPlayer> jogadores, String quem, String texto,
            int voz) {
        boolean pureza = voz == FalaPayload.PUREZA;
        String para = jogadores.size() > 3 ? jogadores.size() + " jogadores"
                : jogadores.stream().map(j -> j.getGameProfile().getName()).collect(Collectors.joining(", "));
        Component linha = Component.empty()
                .append(Component.literal(quem)
                        .withStyle(pureza ? ChatFormatting.GOLD : ChatFormatting.DARK_RED, ChatFormatting.BOLD))
                .append(Component.literal(" → " + para + ": ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(texto).withStyle(pureza ? ChatFormatting.WHITE : ChatFormatting.RED));
        servidor.sendSystemMessage(linha); // fica tambem no log do servidor
        for (ServerPlayer op : servidor.getPlayerList().getPlayers()) {
            if (op.hasPermissions(2) && !jogadores.contains(op)) {
                op.sendSystemMessage(linha);
            }
        }
    }
}
