package br.csmp.core.arauto;

import java.util.ArrayList;
import java.util.List;

/**
 * Acha os olhos no rosto de uma skin (8x8 pontos, ja com a camada de fora por cima). Cada olho e procurado sozinho, no seu
 * lado do rosto: os dois podem ter cor, altura e formato diferentes, ou um deles estar coberto (cabelo, tapa-olho). O
 * outro lado so serve de dica para o olho que nao tem branco. Sem jogo nenhum aqui dentro.
 */
final class AcharOlhos {
    /** Um ponto do olho: coluna, linha e se e a parte clara. */
    record Ponto(int x, int y, boolean claro) {}

    /** Metade do rosto, com a coluna 0 na orelha e a 3 no nariz; vale para os dois lados. */
    private record Lado(int[] rosto, boolean direito) {
        int x(int k) {
            return direito ? 7 - k : k;
        }

        /** Coluna 4 e a primeira do outro lado do nariz. */
        int cor(int k, int y) {
            return rosto[y * 8 + x(k)];
        }
    }

    /** Iris na coluna {@code iris}, das linhas y a y+alto-1; {@code branco} e a coluna do branco ou -1. */
    private record Olho(int iris, int branco, int y, int alto, double nota) {}

    private AcharOlhos() {}

    /**
     * Procura primeiro no rosto sem a camada de fora (cabelo claro por cima se confunde com o branco do olho) e fica com
     * o que achou se nada daquilo esta coberto; senao procura no rosto como ele aparece.
     *
     * @param base   o rosto por baixo: 64 cores 0xRRGGBB, linha por linha
     * @param rosto  o rosto como aparece, com a camada de fora por cima
     * @return vazia quando nao da para saber (mascara, sem rosto)
     */
    static List<Ponto> achar(int[] base, int[] rosto) {
        if (comBranco(new Lado(base, false)) != null || comBranco(new Lado(base, true)) != null) {
            List<Ponto> l = achar(base);
            if (!l.isEmpty() && l.stream().allMatch(p -> longe(base[p.y * 8 + p.x], rosto[p.y * 8 + p.x]) < 30.0D)) {
                return l;
            }
        }
        return achar(rosto);
    }

    private static List<Ponto> achar(int[] rosto) {
        Lado e = new Lado(rosto, false), d = new Lado(rosto, true);
        Olho a = comBranco(e), b = comBranco(d);
        List<Ponto> l = new ArrayList<>();
        if (a != null && b != null && Math.abs(a.y - b.y) > 1) {
            // um deles nao e olho: fica o mais certo
            if (a.nota >= b.nota) {
                b = null;
            } else {
                a = null;
            }
        }
        if (a != null || b != null) {
            if (a == null) {
                a = irmao(e, b);
            } else if (b == null) {
                b = irmao(d, a);
            }
            // um lado so, e sem muita certeza: melhor nada
            if ((a == null || b == null) && (a == null ? b : a).nota < 7.0D) {
                return List.of();
            }
            pintar(l, e, a);
            pintar(l, d, b);
            return l;
        }
        if (bloco(l, e, d) || colunas(l, e, d) || fendas(l, e, d)) {
            return l;
        }
        return List.of();
    }

    private static void pintar(List<Ponto> l, Lado s, Olho o) {
        if (o == null) {
            return;
        }
        for (int y = o.y; y < o.y + o.alto; y++) {
            l.add(new Ponto(s.x(o.iris), y, false));
            if (o.branco >= 0 && (branco(s, o.branco, o.iris, y) || vizinhoDoBranco(s, o, y))) {
                l.add(new Ponto(s.x(o.branco), y, true));
            }
        }
    }

    /** Num olho de dois pontos, a outra metade do branco costuma ser so um pouco mais escura. */
    private static boolean vizinhoDoBranco(Lado s, Olho o, int y) {
        int outra = y == o.y ? y + 1 : y - 1;
        return o.alto == 2 && branco(s, o.branco, o.iris, outra)
                && longe(s.cor(o.branco, y), s.cor(o.branco, outra)) < 80.0D
                && claridade(s.cor(o.branco, y)) > claridade(s.cor(o.iris, y));
    }

    /** O melhor olho com branco e iris deste lado, ou null. */
    private static Olho comBranco(Lado s) {
        Olho melhor = null;
        for (int y = 2; y <= 6; y++) {
            for (int i = 1; i <= 3; i++) {
                for (int w : new int[] {i - 1, i + 1}) {
                    if (w > 3 || !branco(s, w, i, y)) {
                        continue;
                    }
                    int nariz = w < i ? i + 1 : i - 1;
                    double solta = longe(s.cor(i, y), s.cor(nariz, y));
                    if (solta < 45.0D) {
                        continue;
                    }
                    int de = y, alto = 1;
                    // o olho pode ter dois pontos de altura; o branco pode faltar numa das linhas
                    if (y < 6 && continua(s, i, w, nariz, y, y + 1)) {
                        alto = 2;
                    } else if (y > 2 && continua(s, i, w, nariz, y, y - 1)) {
                        de = y - 1;
                        alto = 2;
                    }
                    double nota = 3.0D + Math.min(solta, 150.0D) / 50.0D + (w < i ? 2.0D : 0.0D) + (i == 2 ? 1.0D : 0.0D)
                            + (alto == 2 ? 0.5D : 0.0D) + (claridade(s.cor(w, y)) - claridade(s.cor(i, y))) / 100.0D
                            - Math.abs(de + (alto - 1) * 0.5D - 4.5D) * 0.4D;
                    if (melhor == null || nota > melhor.nota) {
                        melhor = new Olho(i, w, de, alto, nota);
                    }
                }
            }
        }
        return melhor;
    }

    private static boolean continua(Lado s, int i, int w, int nariz, int y, int outra) {
        int c = s.cor(i, outra);
        boolean comBranco = branco(s, w, i, outra) || longe(s.cor(w, outra), s.cor(w, y)) < 80.0D;
        return longe(c, s.cor(i, y)) < (comBranco ? 140.0D : 60.0D) && longe(c, s.cor(nariz, outra)) > 45.0D
                && longe(c, s.cor(w, outra)) > 50.0D;   // sobrancelha e cabelo passam por cima dos dois pontos
    }

    /** Claro, quase sem cor, bem mais claro que a iris e separado do que esta em volta (cabelo e pele clara nao servem). */
    private static boolean branco(Lado s, int w, int i, int y) {
        int c = s.cor(w, y);
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        if (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 45 || claridade(c) < 125.0D
                || claridade(c) - claridade(s.cor(i, y)) < 40.0D) {
            return false;
        }
        int fora = w < i ? w - 1 : w + 1;
        if (fora >= 0 && longe(c, s.cor(fora, y)) < 40.0D) {
            return false;
        }
        boolean cima = longe(c, s.cor(w, y - 1)) > 40.0D;
        boolean baixo = y == 7 || longe(c, s.cor(w, y + 1)) > 40.0D;
        // com dois pontos de altura, so um dos lados se separa
        return cima || baixo;
    }

    /** O olho deste lado nao tem branco, mas o outro tem: procura a iris na mesma altura. */
    private static Olho irmao(Lado s, Olho outro) {
        for (int i : new int[] {outro.iris, 2, 1}) {
            int alto = 0, de = -1;
            for (int y = outro.y; y < outro.y + outro.alto; y++) {
                int c = s.cor(i, y);
                // tapa-olho e cabelo continuam para o lado; a iris nao
                if (longe(c, s.cor(i + 1, y)) > 50.0D && longe(c, s.cor(i - 1, y)) > 35.0D) {
                    de = de < 0 ? y : de;
                    alto++;
                }
            }
            if (alto > 0) {
                return new Olho(i, -1, de, alto, 0.0D);
            }
        }
        return null;
    }

    /** Olhos em bloco 2x2 de uma cor so (robo, desenho): cada um pode ter a sua cor, mas os dois ficam no mesmo lugar. */
    private static boolean bloco(List<Ponto> l, Lado e, Lado d) {
        for (int y = 2; y <= 5; y++) {
            for (int k = 1; k <= 2; k++) {
                if (cheio(e, k, y) && cheio(d, k, y)) {
                    for (Lado s : new Lado[] {e, d}) {
                        for (int dy = 0; dy < 2; dy++) {
                            l.add(new Ponto(s.x(k), y + dy, false));
                            l.add(new Ponto(s.x(k + 1), y + dy, dy == 0));   // o brilho do lado do nariz
                        }
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean cheio(Lado s, int k, int y) {
        int c = s.cor(k, y);
        for (int dy = 0; dy < 2; dy++) {
            if (longe(c, s.cor(k, y + dy)) > 45.0D || longe(c, s.cor(k + 1, y + dy)) > 45.0D
                    || longe(c, s.cor(k - 1, y + dy)) < 60.0D || longe(c, s.cor(k + 2, y + dy)) < 60.0D) {
                return false;
            }
        }
        for (int dk = 0; dk < 2; dk++) {
            if (longe(c, s.cor(k + dk, y - 1)) < 60.0D || longe(c, s.cor(k + dk, y + 2)) < 60.0D) {
                return false;
            }
        }
        return true;
    }

    /** Olhos sem branco nenhum: um ponto (ou dois, um em cima do outro) de cada lado, na mesma coluna e altura. */
    private static boolean colunas(List<Ponto> l, Lado e, Lado d) {
        for (int i : new int[] {2, 1}) {
            for (int y : new int[] {5, 4, 6, 3}) {
                if (!solto(e, i, y) || !solto(d, i, y)) {
                    continue;
                }
                int alto = y < 6 && solto(e, i, y + 1) && solto(d, i, y + 1) ? 2 : 1;
                for (Lado s : new Lado[] {e, d}) {
                    pintar(l, s, new Olho(i, -1, y, alto, 0.0D));
                }
                return true;
            }
        }
        return false;
    }

    /** Capacete: duas fendas escuras e deitadas, uma de cada lado do nariz. Os olhos acendem la dentro. */
    private static boolean fendas(List<Ponto> l, Lado e, Lado d) {
        for (int y : new int[] {4, 3, 5}) {
            if (fenda(e, y) && fenda(d, y)) {
                for (Lado s : new Lado[] {e, d}) {
                    l.add(new Ponto(s.x(1), y, false));
                    l.add(new Ponto(s.x(2), y, true));
                }
                return true;
            }
        }
        return false;
    }

    private static boolean fenda(Lado s, int y) {
        int c = s.cor(1, y);
        return claridade(c) < 60.0D && longe(c, s.cor(2, y)) < 45.0D
                && longe(c, s.cor(0, y)) > 60.0D && longe(c, s.cor(3, y)) > 60.0D
                && longe(c, s.cor(1, y - 1)) > 60.0D && longe(c, s.cor(2, y - 1)) > 60.0D;
    }

    private static boolean solto(Lado s, int i, int y) {
        int c = s.cor(i, y);
        double pele = claridade(s.cor(i + 1, y));
        return longe(c, s.cor(i + 1, y)) > 60.0D && longe(c, s.cor(i - 1, y)) > 60.0D && claridade(c) < pele - 25.0D;
    }

    private static double claridade(int c) {
        return (c >> 16 & 255) * 0.3D + (c >> 8 & 255) * 0.59D + (c & 255) * 0.11D;
    }

    private static double longe(int a, int b) {
        int r = (a >> 16 & 255) - (b >> 16 & 255), g = (a >> 8 & 255) - (b >> 8 & 255), c = (a & 255) - (b & 255);
        return Math.sqrt(r * r + g * g + c * c);
    }
}
