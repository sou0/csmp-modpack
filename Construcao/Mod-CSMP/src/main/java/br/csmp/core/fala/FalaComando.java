package br.csmp.core.fala;

import br.csmp.core.comando.Msg;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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

    // ------------------------------------------------------------------ lista de alvos

    /**
     * Cada staff tem a sua lista de jogadores (vale para o Caos e para a Pureza). Assim da para escolher as pessoas uma
     * vez e depois so mandar as falas com "dizer", sem repetir os nomes. A lista se apaga quando o servidor reinicia.
     */
    private static final Map<UUID, Set<UUID>> ALVOS = new HashMap<>();
    private static final UUID CONSOLE = new UUID(0L, 0L);

    private static UUID dono(CommandSourceStack fonte) {
        return fonte.getEntity() instanceof ServerPlayer p ? p.getUUID() : CONSOLE;
    }

    /** "alvos": ver | adicionar &lt;jogadores&gt; | remover &lt;jogadores&gt; | limpar. */
    public static LiteralArgumentBuilder<CommandSourceStack> alvos() {
        return Commands.literal("alvos")
                .executes(ctx -> verAlvos(ctx.getSource()))
                .then(Commands.literal("adicionar").then(Commands.argument("jogadores", EntityArgument.players())
                        .executes(ctx -> mudarAlvos(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), true))))
                .then(Commands.literal("remover").then(Commands.argument("jogadores", EntityArgument.players())
                        .executes(ctx -> mudarAlvos(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), false))))
                .then(Commands.literal("limpar").executes(ctx -> {
                    ALVOS.remove(dono(ctx.getSource()));
                    Msg.ok(ctx.getSource(), "Lista de alvos limpa.", false);
                    return 1;
                }));
    }

    /** "dizer &lt;mensagem&gt;": fala com todos da lista de alvos de quem mandou o comando. */
    public static LiteralArgumentBuilder<CommandSourceStack> dizer(int voz) {
        return Commands.literal("dizer")
                .then(Commands.argument("mensagem", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            List<ServerPlayer> lista = online(ctx.getSource());
                            if (lista.isEmpty()) {
                                Msg.erro(ctx.getSource(), "Sua lista de alvos esta vazia (ou ninguem dela esta online). "
                                        + "Use \"alvos adicionar <jogadores>\".");
                                return 0;
                            }
                            return enviar(ctx.getSource(), lista, StringArgumentType.getString(ctx, "mensagem"), voz);
                        }));
    }

    private static List<ServerPlayer> online(CommandSourceStack fonte) {
        List<ServerPlayer> lista = new ArrayList<>();
        for (UUID id : ALVOS.getOrDefault(dono(fonte), Set.of())) {
            ServerPlayer p = fonte.getServer().getPlayerList().getPlayer(id);
            if (p != null) lista.add(p);
        }
        return lista;
    }

    private static int mudarAlvos(CommandSourceStack fonte, Collection<ServerPlayer> jogadores, boolean por) {
        Set<UUID> lista = ALVOS.computeIfAbsent(dono(fonte), k -> new LinkedHashSet<>());
        for (ServerPlayer j : jogadores) {
            if (por) lista.add(j.getUUID()); else lista.remove(j.getUUID());
        }
        return verAlvos(fonte);
    }

    private static int verAlvos(CommandSourceStack fonte) {
        Set<UUID> lista = ALVOS.getOrDefault(dono(fonte), Set.of());
        if (lista.isEmpty()) {
            Msg.ok(fonte, "Sua lista de alvos esta vazia.", false);
            return 0;
        }
        List<String> nomes = new ArrayList<>();
        for (UUID id : lista) {
            ServerPlayer p = fonte.getServer().getPlayerList().getPlayer(id);
            nomes.add(p != null ? p.getGameProfile().getName() : "(offline)");
        }
        Msg.ok(fonte, "Alvos ({" + nomes.size() + "}): " + String.join(", ", nomes), false);
        return nomes.size();
    }

    // ------------------------------------------------------------------ envio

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
        // quem mandou tambem ve a caixa, do mesmo jeito que o jogador recebe
        List<ServerPlayer> viram = new ArrayList<>(jogadores);
        if (fonte.getEntity() instanceof ServerPlayer autor && !jogadores.contains(autor)) {
            PacketDistributor.sendToPlayer(autor, pacote);
            viram.add(autor);
        }
        int n = jogadores.size();
        String quem = voz == FalaPayload.PUREZA ? "A Pureza" : "O Caos";
        avisarOps(fonte.getServer(), jogadores, viram, quem, texto, voz);
        // false: os OPs ja receberam a fala acima, o aviso automatico de comando so repetiria
        Msg.ok(fonte, quem + " falou com {" + n + "} " + (n == 1 ? "jogador" : "jogadores") + ".", false);
        return n;
    }

    /**
     * Todo OP acompanha a fala no chat, mesmo sem ter enviado nem recebido (inclusive quem enviou). Quem esta entre os
     * escolhidos fica de fora daqui porque o proprio jogo dele ja poe a linha no chat (ver {@link Dialogo}).
     */
    private static void avisarOps(MinecraftServer servidor, Collection<ServerPlayer> jogadores,
            Collection<ServerPlayer> viram, String quem, String texto, int voz) {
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
            if (op.hasPermissions(2) && !viram.contains(op)) {
                op.sendSystemMessage(linha);
            }
        }
    }
}
