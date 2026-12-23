package br.csmp.core.radio;

/**
 * Os cantos da Voz da Pureza: so se ouvem os cristais que estao no mesmo canto. Por dentro continua o numero antigo, de
 * 880 a 1080, para nao mudar os blocos ja colocados; o jogador ve de 1 a 201, e todo cristal novo nasce no canto 1.
 */
public final class Frequencia {
    public static final int MINIMA = 880;
    public static final int MAXIMA = 1080;
    public static final int PADRAO = 1000;

    private Frequencia() {}

    public static int limitar(int freq) {
        if (freq < MINIMA || freq > MAXIMA) {
            return PADRAO;
        }
        return freq;
    }

    /** Soma e da a volta na faixa (depois do ultimo canto vem o primeiro). */
    public static int somar(int freq, int passo) {
        int faixa = MAXIMA - MINIMA + 1;
        return MINIMA + Math.floorMod(limitar(freq) - MINIMA + passo, faixa);
    }

    /** Quantos cantos existem. */
    public static final int CANTOS = MAXIMA - MINIMA + 1;

    public static int canto(int freq) {
        return Math.floorMod(limitar(freq) - PADRAO, CANTOS) + 1;
    }

    public static String texto(int freq) {
        return "Canto " + canto(freq);
    }
}
