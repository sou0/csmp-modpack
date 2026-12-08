package br.csmp.core.comando;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Padrao das respostas dos comandos do CSMP: "CSMP » texto", sempre com as mesmas cores.
 * Valores (nomes, numeros, coordenadas) entre {chaves} no texto saem destacados: Msg.ok(fonte, "Caos em {42%}.", true).
 */
public final class Msg {
    private static final int OURO = 0xE8B04B;
    private static final int CINZA = 0xC9C9C9;
    private static final int DESTAQUE = 0xFFFFFF;
    private static final int ERRO = 0xF26B6B;

    private Msg() {}

    public static MutableComponent prefixo() {
        return Component.literal("CSMP").withStyle(s -> s.withColor(OURO).withBold(true))
                .append(Component.literal(" » ").withStyle(ChatFormatting.DARK_GRAY));
    }

    /** Texto com {destaques}. */
    public static MutableComponent texto(String texto, int cor) {
        MutableComponent saida = Component.empty();
        int i = 0;
        while (i < texto.length()) {
            int abre = texto.indexOf('{', i);
            int fecha = abre < 0 ? -1 : texto.indexOf('}', abre);
            if (abre < 0 || fecha < 0) {
                saida.append(Component.literal(texto.substring(i)).withStyle(s -> s.withColor(cor)));
                break;
            }
            if (abre > i) {
                saida.append(Component.literal(texto.substring(i, abre)).withStyle(s -> s.withColor(cor)));
            }
            saida.append(Component.literal(texto.substring(abre + 1, fecha)).withStyle(s -> s.withColor(DESTAQUE)));
            i = fecha + 1;
        }
        return saida;
    }

    public static MutableComponent linha(String texto) {
        return prefixo().append(texto(texto, CINZA));
    }

    /** Resposta de sucesso. avisarOps = true para mudancas (os outros operadores veem no chat, como no vanilla). */
    public static void ok(CommandSourceStack fonte, String texto, boolean avisarOps) {
        fonte.sendSuccess(() -> linha(texto), avisarOps);
    }

    public static void erro(CommandSourceStack fonte, String texto) {
        fonte.sendFailure(prefixo().append(texto(texto, ERRO)));
    }
}
