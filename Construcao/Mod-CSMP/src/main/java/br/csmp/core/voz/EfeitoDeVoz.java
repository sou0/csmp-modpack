package br.csmp.core.voz;

/**
 * As vozes do nivel 4 (pedido do lider, 28/12), uma amostra de cada vez a 48 kHz. Do Arauto: um pouco mais grave,
 * com uma sombra funda bem baixa por tras (o lider pediu menos distorcao em 31/12: a fala tem de se entender). Do Puro: clara, com um leve rasgo, eco e reverberacao de templo. So contas, sem nada do jogo.
 */
public final class EfeitoDeVoz {
    public static final int DEMONIO = 1, PURO = 2;

    /** Muda o tom com duas leituras atrasadas que se revezam (uma some enquanto a outra volta ao comeco). */
    private static final class Tom {
        private static final int JANELA = 2400;     // 50 ms
        private final float[] fita = new float[4096];
        private final double passo;
        private int pos;
        private double fase;

        Tom(double razao) {
            this.passo = (1.0D - razao) / JANELA;
        }

        float passar(float x) {
            fita[pos] = x;
            float s = ler(fase) + ler(fase + 0.5D);
            pos = (pos + 1) & 4095;
            fase += passo;
            fase -= Math.floor(fase);
            return s;
        }

        private float ler(double f) {
            f -= Math.floor(f);
            double atraso = 1.0D + f * (JANELA - 1);
            int inteiro = (int) atraso;
            float resto = (float) (atraso - inteiro);
            float a = fita[(pos - inteiro) & 4095], b = fita[(pos - inteiro - 1) & 4095];
            double peso = Math.sin(Math.PI * f);
            return (float) ((a + (b - a) * resto) * peso * peso);
        }
    }

    /** Atraso que se realimenta, com o agudo se apagando a cada volta. */
    private static final class Volta {
        private final float[] fita;
        private final float fica;
        private final float escuro;
        private int pos;
        private float antes;

        Volta(int tamanho, float fica, float escuro) {
            this.fita = new float[tamanho];
            this.fica = fica;
            this.escuro = escuro;
        }

        float passar(float x) {
            float s = fita[pos];
            antes = s * (1.0F - escuro) + antes * escuro;
            fita[pos] = x + antes * fica;
            pos = (pos + 1) % fita.length;
            return s;
        }
    }

    private static final class Espalha {
        private final float[] fita;
        private int pos;

        Espalha(int tamanho) {
            this.fita = new float[tamanho];
        }

        float passar(float x) {
            float s = fita[pos];
            fita[pos] = x + s * 0.5F;
            pos = (pos + 1) % fita.length;
            return s - x * 0.5F;
        }
    }

    private final int qual;
    private final Tom grave;
    private final Tom fundo;
    private final Volta eco;
    private final Volta[] sala;
    private final Espalha e1 = new Espalha(605), e2 = new Espalha(480);
    private double anel;
    private float baixa;
    private float altaX;
    private float altaY;

    public EfeitoDeVoz(int qual) {
        this.qual = qual;
        boolean demonio = qual == DEMONIO;
        this.grave = new Tom(demonio ? 0.86D : 1.006D);
        this.fundo = new Tom(demonio ? 0.64D : 1.5D);
        this.eco = demonio ? new Volta(5280, 0.22F, 0.45F) : new Volta(13440, 0.42F, 0.25F);
        this.sala = demonio ? new Volta[] {new Volta(1687, 0.62F, 0.5F), new Volta(1931, 0.62F, 0.5F)}
                : new Volta[] {new Volta(1694, 0.86F, 0.22F), new Volta(1760, 0.86F, 0.22F),
                        new Volta(1622, 0.86F, 0.22F), new Volta(1548, 0.86F, 0.22F)};
    }

    public short[] passar(short[] entrada) {
        short[] saida = new short[entrada.length];
        for (int i = 0; i < entrada.length; i++) {
            float s = qual == DEMONIO ? demonio(entrada[i] / 32768.0F) : puro(entrada[i] / 32768.0F);
            saida[i] = (short) Math.round(Math.max(-1.0F, Math.min(1.0F, s)) * 32767.0F);
        }
        return saida;
    }

    private float demonio(float x) {
        float alta = 0.988F * (altaY + x - altaX);     // sem o ronco que embola a fala
        altaX = x;
        altaY = alta;
        float v = grave.passar(alta) + fundo.passar(alta) * 0.24F;
        anel += 2.0D * Math.PI * 34.0D / 48000.0D;
        if (anel > Math.PI * 2.0D) {
            anel -= Math.PI * 2.0D;
        }
        v *= 0.95F + 0.05F * (float) Math.sin(anel);
        v = (float) Math.tanh(v * 1.35F) * 0.80F;
        baixa += 0.80F * (v - baixa);
        float volta = 0.0F;
        for (Volta c : sala) {
            volta += c.passar(baixa);
        }
        return limite(baixa + eco.passar(baixa) * 0.13F + volta * 0.045F);
    }

    private float puro(float x) {
        float alta = 0.982F * (altaY + x - altaX);     // tira o ronco abaixo de uns 140 Hz
        altaX = x;
        altaY = alta;
        float v = (float) Math.tanh((alta * 0.8F + grave.passar(alta) * 0.5F) * 1.9F) * 0.52F;
        float brilho = fundo.passar(alta);
        float volta = 0.0F;
        for (Volta c : sala) {
            volta += c.passar(v * 0.8F + brilho * 0.35F);
        }
        volta = e2.passar(e1.passar(volta * 0.25F));
        return limite(v + eco.passar(v + brilho * 0.12F) * 0.42F + volta * 0.55F);
    }

    /** Dobra os picos em vez de cortar. */
    private static float limite(float v) {
        return Math.abs(v) < 0.7F ? v : Math.signum(v) * (0.7F + 0.3F * (float) Math.tanh((Math.abs(v) - 0.7F) / 0.3F));
    }
}
