package br.csmp.core.cartas;

import br.csmp.core.CsmpMod;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** O livro aberto das cartas: desenho e quebra de linhas, usados para escrever e para ler. */
final class Pergaminho {
    static final ResourceLocation ARTE =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/gui/carta_livro.png");
    static final int LARGURA = 300;
    static final int ALTURA = 188;
    static final int ARTE_L = 512;
    static final int ARTE_A = 256;

    static final int LINHA = 11;
    static final int TEXTO_L = 116;           // largura da escrita em cada pagina
    static final int LINHAS_ESQUERDA = 12;    // a pagina da esquerda comeca abaixo do titulo
    static final int LINHAS_DIREITA = 12;
    static final int MAXIMO_LINHAS = LINHAS_ESQUERDA + LINHAS_DIREITA;

    static final int TINTA = 0xFF3A2614;
    static final int TINTA_FRACA = 0xFF8A6A44;

    private Pergaminho() {}

    static void livro(GuiGraphics g, int x, int y) {
        g.blit(ARTE, x, y, 0.0F, 0.0F, LARGURA, ALTURA, ARTE_L, ARTE_A);
    }

    /** O selo de cera (32x32). */
    static void selo(GuiGraphics g, int x, int y) {
        g.blit(ARTE, x, y, 304.0F, 0.0F, 32, 32, ARTE_L, ARTE_A);
    }

    /** A carta fechada e lacrada (72x48). */
    static void envelope(GuiGraphics g, int x, int y) {
        g.blit(ARTE, x, y, 304.0F, 40.0F, 72, 48, ARTE_L, ARTE_A);
    }

    /** Onde fica cada linha na tela. */
    static int linhaX(int livroX, int indice) {
        return livroX + (indice < LINHAS_ESQUERDA ? 20 : 164);
    }

    static int linhaY(int livroY, int indice) {
        return indice < LINHAS_ESQUERDA ? livroY + 34 + indice * LINHA : livroY + 18 + (indice - LINHAS_ESQUERDA) * LINHA;
    }

    /** Quebra o texto em linhas [inicio, fim), nas palavras quando da. */
    static List<int[]> quebrar(Font fonte, String texto) {
        List<int[]> linhas = new ArrayList<>();
        int inicio = 0;
        int ultimoEspaco = -1;
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (c == '\n') {
                linhas.add(new int[] {inicio, i});
                inicio = i + 1;
                ultimoEspaco = -1;
                continue;
            }
            if (c == ' ') ultimoEspaco = i;
            if (fonte.width(texto.substring(inicio, i + 1)) > TEXTO_L) {
                if (ultimoEspaco > inicio) {
                    linhas.add(new int[] {inicio, ultimoEspaco});
                    inicio = ultimoEspaco + 1;
                } else {
                    linhas.add(new int[] {inicio, i});
                    inicio = i;
                }
                ultimoEspaco = -1;
            }
        }
        linhas.add(new int[] {inicio, texto.length()});
        return linhas;
    }
}
