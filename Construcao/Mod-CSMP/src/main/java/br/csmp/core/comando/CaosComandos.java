package br.csmp.core.comando;

import br.csmp.core.ServerCaos;
import br.csmp.core.caos.Finale;
import br.csmp.core.fala.FalaComando;
import br.csmp.core.fala.FalaPayload;
import br.csmp.core.mundo.SculkDoCaos;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;

/**
 * /csmp caos: o Medidor de Caos inteiro num lugar so.
 *  ver | adicionar &lt;n&gt; | remover &lt;n&gt; | definir &lt;0-100&gt; | zerar
 *  barra mostrar|esconder (some com a barra do medidor para todos; o caos continua valendo)
 *  travar | destravar (o medidor fica parado: mortes, acoes e a queda por hora nao mexem; os comandos continuam mexendo)
 *  config [ganho &lt;n&gt; | queda &lt;n&gt; | intervalo &lt;segundos&gt; | clima ligar|desligar]
 *  falar &lt;jogadores&gt; &lt;mensagem&gt; | finale ligar|desligar|ver | sculk ver|recuar|avancar &lt;vezes&gt;
 * Os valores ficam no mesmo placar do datapack csmp_caos (#caos em csmp_caos; #ganho, #queda, #segundos e #clima em
 * csmp_cfg), entao as funcoes antigas (function csmp_caos:admin/...) continuam valendo para blocos de comando.
 */
public final class CaosComandos {
    private static final String CAOS = "csmp_caos";
    private static final String CFG = "csmp_cfg";

    private CaosComandos() {}

    public static LiteralArgumentBuilder<CommandSourceStack> arvore() {
        return Commands.literal("caos")
                .executes(ctx -> ver(ctx.getSource()))
                .then(Commands.literal("ver").executes(ctx -> ver(ctx.getSource())))
                .then(Commands.literal("adicionar").then(Commands.argument("quantidade", IntegerArgumentType.integer(1, 100))
                        .executes(ctx -> mudar(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "quantidade"), false))))
                .then(Commands.literal("remover").then(Commands.argument("quantidade", IntegerArgumentType.integer(1, 100))
                        .executes(ctx -> mudar(ctx.getSource(), -IntegerArgumentType.getInteger(ctx, "quantidade"), false))))
                .then(Commands.literal("definir").then(Commands.argument("valor", IntegerArgumentType.integer(0, 100))
                        .executes(ctx -> mudar(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "valor"), true))))
                .then(Commands.literal("zerar").executes(ctx -> mudar(ctx.getSource(), 0, true)))
                .then(Commands.literal("travar").executes(ctx -> travar(ctx.getSource(), true)))
                .then(Commands.literal("destravar").executes(ctx -> travar(ctx.getSource(), false)))
                .then(Commands.literal("barra")
                        .then(Commands.literal("mostrar").executes(ctx -> barra(ctx.getSource(), true)))
                        .then(Commands.literal("esconder").executes(ctx -> barra(ctx.getSource(), false))))
                .then(Commands.literal("config")
                        .executes(ctx -> verConfig(ctx.getSource()))
                        .then(Commands.literal("ganho").then(Commands.argument("pontos", IntegerArgumentType.integer(0, 100))
                                .executes(ctx -> config(ctx.getSource(), "#ganho", IntegerArgumentType.getInteger(ctx, "pontos"),
                                        "Cada morte que conta agora soma {" + IntegerArgumentType.getInteger(ctx, "pontos") + "%} de caos."))))
                        .then(Commands.literal("queda").then(Commands.argument("pontos", IntegerArgumentType.integer(0, 100))
                                .executes(ctx -> config(ctx.getSource(), "#queda", IntegerArgumentType.getInteger(ctx, "pontos"),
                                        "O caos agora cai {" + IntegerArgumentType.getInteger(ctx, "pontos") + "%} a cada "
                                                + tempo(valor(ctx.getSource().getServer(), CFG, "#segundos", 3600)) + "."))))
                        .then(Commands.literal("intervalo").then(Commands.argument("segundos", IntegerArgumentType.integer(1, 604800))
                                .executes(ctx -> config(ctx.getSource(), "#segundos", IntegerArgumentType.getInteger(ctx, "segundos"),
                                        "O caos agora cai a cada {" + tempo(IntegerArgumentType.getInteger(ctx, "segundos")) + "}."))))
                        .then(Commands.literal("clima")
                                .then(Commands.literal("ligar").executes(ctx -> clima(ctx.getSource(), true)))
                                .then(Commands.literal("desligar").executes(ctx -> clima(ctx.getSource(), false)))))
                .then(FalaComando.falar(FalaPayload.CAOS))
                .then(FalaComando.dizer(FalaPayload.CAOS))
                .then(FalaComando.alvos())
                .then(Finale.comando())
                .then(SculkDoCaos.comando());
    }

    // ------------------------------------------------------------------ medidor

    public static String nivel(int caos) {
        if (caos >= 100) return "CAOS";
        if (caos >= 75) return "Apocalipse";
        if (caos >= 50) return "Caotico";
        if (caos >= 25) return "Tenso";
        return "Calmo";
    }

    private static int ver(CommandSourceStack fonte) {
        int caos = ServerCaos.ler(fonte.getServer());
        Msg.ok(fonte, "Medidor de Caos: {" + caos + "%} (" + nivel(caos) + ")"
                + (ServerCaos.travado(fonte.getServer()) ? ", {travado}" : "") + ". Detalhes: /csmp caos config", false);
        return caos;
    }

    /** absoluto = false soma o valor ao caos atual; absoluto = true define o caos com o valor. */
    private static int mudar(CommandSourceStack fonte, int valor, boolean absoluto) {
        MinecraftServer servidor = fonte.getServer();
        Objective obj = objetivo(fonte, CAOS);
        if (obj == null) return 0;
        int antes = ServerCaos.ler(servidor);
        int depois = Math.max(0, Math.min(100, absoluto ? valor : antes + valor));
        servidor.getScoreboard().getOrCreatePlayerScore(ScoreHolder.forNameOnly("#caos"), obj).set(depois);
        funcao(servidor, "csmp_caos:atualizar");
        String seta = antes == depois ? "continua em {" + depois + "%}" : "{" + antes + "%} -> {" + depois + "%}";
        Msg.ok(fonte, "Caos " + seta + " (" + nivel(depois) + ").", true);
        return depois;
    }

    // ------------------------------------------------------------------ config

    private static int verConfig(CommandSourceStack fonte) {
        MinecraftServer s = fonte.getServer();
        int caos = ServerCaos.ler(s);
        int ganho = valor(s, CFG, "#ganho", 10);
        int queda = valor(s, CFG, "#queda", 1);
        int segundos = valor(s, CFG, "#segundos", 3600);
        boolean clima = valor(s, CFG, "#clima", 1) == 1;
        fonte.sendSuccess(() -> Msg.linha("{Medidor de Caos}"), false);
        fonte.sendSuccess(() -> item("Agora", "{" + caos + "%} (" + nivel(caos) + ")"), false);
        boolean travado = ServerCaos.travado(s);
        fonte.sendSuccess(() -> item("Travado", "{" + (travado ? "sim" : "nao") + "}"), false);
        fonte.sendSuccess(() -> item("Por morte", "+{" + ganho + "%}"), false);
        fonte.sendSuccess(() -> item("Queda", "-{" + queda + "%} a cada {" + tempo(segundos) + "}"), false);
        boolean barra = valor(s, CFG, "#barra", 1) != 0;
        fonte.sendSuccess(() -> item("Barra na tela", "{" + (barra ? "visivel" : "escondida") + "}"), false);
        fonte.sendSuccess(() -> item("Clima pelo caos", "{" + (clima ? "ligado" : "desligado") + "}"), false);
        fonte.sendSuccess(() -> item("Finale", "{" + (Finale.ligado(s) ? "ligado" : "desligado") + "}"), false);
        return caos;
    }

    private static net.minecraft.network.chat.MutableComponent item(String nome, String valor) {
        return net.minecraft.network.chat.Component.literal("  ").append(Msg.texto(nome + ": ", 0x8A8A8A))
                .append(Msg.texto(valor, 0xC9C9C9));
    }

    private static int config(CommandSourceStack fonte, String chave, int valor, String mensagem) {
        Objective obj = objetivo(fonte, CFG);
        if (obj == null) return 0;
        fonte.getServer().getScoreboard().getOrCreatePlayerScore(ScoreHolder.forNameOnly(chave), obj).set(valor);
        Msg.ok(fonte, mensagem, true);
        return valor;
    }

    private static int travar(CommandSourceStack fonte, boolean travar) {
        Objective obj = objetivo(fonte, CFG);
        if (obj == null) return 0;
        fonte.getServer().getScoreboard().getOrCreatePlayerScore(ScoreHolder.forNameOnly("#travado"), obj).set(travar ? 1 : 0);
        int caos = ServerCaos.ler(fonte.getServer());
        Msg.ok(fonte, travar ? "Medidor de Caos {travado} em {" + caos + "%}. Mortes, acoes e a queda por tempo nao mexem nele; /csmp caos destravar solta."
                : "Medidor de Caos {destravado} em {" + caos + "%}.", true);
        return 1;
    }

    private static int barra(CommandSourceStack fonte, boolean mostrar) {
        Objective obj = objetivo(fonte, CFG);
        if (obj == null) return 0;
        var placar = fonte.getServer().getScoreboard().getOrCreatePlayerScore(ScoreHolder.forNameOnly("#barra"), obj);
        boolean estavaVisivel = placar.get() != 0;
        placar.set(mostrar ? 1 : 0);
        // fade: o aviso vai antes da bossbar mudar; para esconder, o servidor so a desliga depois que o fade acaba
        if (mostrar) {
            ServerCaos.cancelarEsconder();
            if (!estavaVisivel) {
                net.neoforged.neoforge.network.PacketDistributor.sendToAllPlayers(new br.csmp.core.BarraPayload(true));
            }
            funcao(fonte.getServer(), "csmp_caos:barra");
        } else if (estavaVisivel) {
            net.neoforged.neoforge.network.PacketDistributor.sendToAllPlayers(new br.csmp.core.BarraPayload(false));
            ServerCaos.agendarEsconder(fonte.getServer());
        } else {
            funcao(fonte.getServer(), "csmp_caos:barra");
        }
        Msg.ok(fonte, mostrar ? "Barra do Medidor de Caos {visivel} para todos."
                : "Barra do Medidor de Caos {escondida} para todos. O caos continua valendo; /csmp caos barra mostrar traz de volta.", true);
        return 1;
    }

    private static int clima(CommandSourceStack fonte, boolean ligar) {
        Objective obj = objetivo(fonte, CFG);
        if (obj == null) return 0;
        fonte.getServer().getScoreboard().getOrCreatePlayerScore(ScoreHolder.forNameOnly("#clima"), obj).set(ligar ? 1 : 0);
        funcao(fonte.getServer(), "csmp_caos:clima/regra");
        Msg.ok(fonte, ligar ? "Clima pelo caos {ligado}: o tempo acompanha o nivel do medidor."
                : "Clima pelo caos {desligado}: volta o clima normal do Minecraft.", true);
        return 1;
    }

    // ------------------------------------------------------------------ placar

    private static Objective objetivo(CommandSourceStack fonte, String nome) {
        Objective obj = fonte.getServer().getScoreboard().getObjective(nome);
        if (obj == null) {
            Msg.erro(fonte, "O placar " + nome + " nao existe. O datapack do caos carregou? Tente /reload.");
        }
        return obj;
    }

    private static int valor(MinecraftServer servidor, String objetivo, String chave, int padrao) {
        Scoreboard sb = servidor.getScoreboard();
        Objective obj = sb.getObjective(objetivo);
        if (obj == null) return padrao;
        ReadOnlyScoreInfo info = sb.getPlayerScoreInfo(ScoreHolder.forNameOnly(chave), obj);
        return info == null ? padrao : info.value();
    }

    private static void funcao(MinecraftServer servidor, String nome) {
        servidor.getCommands().performPrefixedCommand(servidor.createCommandSourceStack().withSuppressedOutput()
                .withPermission(4), "function " + nome);
    }

    /** 3600 -> "1 h", 90 -> "1 min 30 s". */
    static String tempo(int segundos) {
        int h = segundos / 3600, m = segundos % 3600 / 60, s = segundos % 60;
        StringBuilder b = new StringBuilder();
        if (h > 0) b.append(h).append(" h");
        if (m > 0) b.append(b.length() > 0 ? " " : "").append(m).append(" min");
        if (s > 0 || b.length() == 0) b.append(b.length() > 0 ? " " : "").append(s).append(" s");
        return b.toString();
    }
}
