package br.csmp.core.radio;

/** Frequencias em decimos de MHz, de 88,0 a 108,0 (a faixa do FM). */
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

    /** Soma e da a volta na faixa (passar de 108,0 volta para 88,0). */
    public static int somar(int freq, int passo) {
        int faixa = MAXIMA - MINIMA + 1;
        return MINIMA + Math.floorMod(limitar(freq) - MINIMA + passo, faixa);
    }

    public static String texto(int freq) {
        return (freq / 10) + "," + (freq % 10) + " MHz";
    }
}
