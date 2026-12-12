package br.csmp.core.fala;

import br.csmp.core.CsmpMod;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * Caixa de dialogo das entidades que falam com os jogadores (cliente).
 * <ul>
 *   <li>Caos: caixa quase preta de borda vermelha, o olho em cima, letras que descem e acendem, estalos de sculk.</li>
 *   <li>Pureza: caixa branca de borda dourada, o halo em cima, letras douradas que sobem, sinos de ametista, e um
 *       brilho que passa pelo texto enquanto ele e lido.</li>
 * </ul>
 * A caixa abre esticando a partir do centro, as letras surgem uma a uma, fica na tela conforme o tamanho do texto e
 * fecha com a animacao ao contrario. Mensagens que chegam com uma aberta esperam a vez.
 * As linhas sao quebradas aqui mesmo, guardando a posicao de cada letra no texto: assim a animacao de cada letra
 * termina certinho, ate a ultima (antes a quebra de linha do jogo desalinhava a contagem e o fim ficava borrado).
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class Dialogo {
    private static final int ABRIR = 12;          // ticks para abrir (e para fechar)
    private static final float LETRAS_POR_TICK = 1.25F;
    private static final float SURGIR = 4.0F;     // quantas letras depois uma letra termina de aparecer
    private static final int LARGURA_MAXIMA = 300;
    private static final int ALTURA_LINHA = 11;

    private enum Fase { FECHADO, ABRINDO, ESCREVENDO, LENDO, FECHANDO }

    private record Pedido(int voz, String texto) {}

    private static final ArrayDeque<Pedido> FILA = new ArrayDeque<>();
    private static Fase fase = Fase.FECHADO;
    private static int voz;
    private static String texto = "";
    private static int tempo;          // ticks dentro da fase atual
    private static float escritas;     // letras ja aparecidas (com fracao)
    private static int letrasTocadas;  // para o som das letras
    private static long relogio;       // ticks desde que o jogo abriu (animacao do emblema)

    private Dialogo() {}

    public static void receber(int qual, String mensagem) {
        if (mensagem == null || mensagem.isBlank()) {
            return;
        }
        FILA.add(new Pedido(qual, mensagem.strip()));
        if (fase == Fase.FECHADO) {
            proxima();
        }
    }

    private static boolean pureza() {
        return voz == FalaPayload.PUREZA;
    }

    private static void proxima() {
        Pedido p = FILA.poll();
        if (p == null) {
            fase = Fase.FECHADO;
            return;
        }
        voz = p.voz();
        texto = p.texto();
        fase = Fase.ABRINDO;
        tempo = 0;
        escritas = 0;
        letrasTocadas = 0;
        if (pureza()) {
            som(SoundEvents.BEACON_ACTIVATE, 1.7F, 0.35F);
            som(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2F, 0.6F);
        } else {
            som(SoundEvents.SCULK_CATALYST_BLOOM, 0.55F, 0.9F);
        }
    }

    /**
     * Quando a ultima letra termina de aparecer, a fala tambem fica no chat (so para quem recebeu), para dar para reler
     * depois que a caixa fecha. E uma linha local do cliente: nao depende do chat dos jogadores, que pode estar desligado.
     */
    private static void guardarNoChat() {
        var chat = Minecraft.getInstance().gui.getChat();
        net.minecraft.network.chat.MutableComponent nome = pureza()
                ? Component.literal("A Pureza").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                : Component.literal("O Caos").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
        chat.addMessage(Component.empty()
                .append(nome)
                .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(texto).withStyle(pureza() ? ChatFormatting.WHITE : ChatFormatting.RED)));
    }

    private static int tempoDeLeitura() {
        return Mth.clamp(50 + (int) (texto.length() * 1.6F), 70, 260);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        relogio++;
        if (fase == Fase.FECHADO || Minecraft.getInstance().isPaused()) {
            return;
        }
        tempo++;
        switch (fase) {
            case ABRINDO -> {
                if (tempo >= ABRIR) {
                    fase = Fase.ESCREVENDO;
                    tempo = 0;
                }
            }
            case ESCREVENDO -> {
                escritas = Math.min(texto.length() + SURGIR, escritas + LETRAS_POR_TICK);
                int agora = Math.min(texto.length(), (int) escritas);
                while (letrasTocadas < agora) {
                    char c = texto.charAt(letrasTocadas);
                    letrasTocadas++;
                    if (Character.isWhitespace(c)) {
                        continue;
                    }
                    if (pureza()) {
                        if (letrasTocadas % 3 == 0) {
                            som(SoundEvents.AMETHYST_BLOCK_CHIME, 1.1F + (float) Math.random() * 0.45F, 0.3F);
                        }
                    } else if (letrasTocadas % 2 == 0) {
                        som(SoundEvents.SCULK_CLICKING, 0.55F + (float) Math.random() * 0.25F, 0.35F);
                    }
                }
                // so passa para a leitura quando a ultima letra terminou de aparecer
                if (escritas >= texto.length() + SURGIR) {
                    fase = Fase.LENDO;
                    tempo = 0;
                    guardarNoChat();
                }
            }
            case LENDO -> {
                if (tempo >= tempoDeLeitura()) {
                    fase = Fase.FECHANDO;
                    tempo = 0;
                    if (pureza()) {
                        som(SoundEvents.BEACON_DEACTIVATE, 1.7F, 0.3F);
                    } else {
                        som(SoundEvents.SCULK_CATALYST_BLOOM, 0.4F, 0.6F);
                    }
                }
            }
            case FECHANDO -> {
                if (tempo >= ABRIR) {
                    proxima();
                }
            }
            default -> { }
        }
    }

    private static void som(SoundEvent som, float tom, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(som, tom, volume));
    }

    /** 0 = fechado, 1 = aberto, com aceleracao suave (passa um pouco do fim e assenta). */
    private static float abertura(float parcial) {
        float t = switch (fase) {
            case ABRINDO -> Math.min(1.0F, (tempo + parcial) / ABRIR);
            case FECHANDO -> 1.0F - Math.min(1.0F, (tempo + parcial) / ABRIR);
            case FECHADO -> 0.0F;
            default -> 1.0F;
        };
        float s = 1.70158F;
        float u = t - 1.0F;
        return Mth.clamp(1.0F + (s + 1.0F) * u * u * u + s * u * u, 0.0F, 1.08F);
    }

    /**
     * Quebra o texto em linhas que cabem na largura, por palavras (uma palavra maior que a linha e cortada).
     * Cada linha e {inicio, fim} no proprio texto, sem os espacos das pontas.
     */
    private static List<int[]> quebrar(Font fonte, String t, int largura) {
        List<int[]> linhas = new ArrayList<>();
        int n = t.length();
        int i = 0;
        while (i < n) {
            while (i < n && t.charAt(i) == ' ') {
                i++;
            }
            if (i >= n) {
                break;
            }
            int fim = -1;
            int j = i;
            while (j <= n) {
                int espaco = t.indexOf(' ', j);
                int ate = espaco < 0 ? n : espaco;
                if (fonte.width(t.substring(i, ate)) > largura) {
                    break;
                }
                fim = ate;
                if (ate >= n) {
                    break;
                }
                j = ate + 1;
            }
            if (fim < 0) {
                fim = i + 1;
                while (fim < n && fonte.width(t.substring(i, fim + 1)) <= largura) {
                    fim++;
                }
            }
            linhas.add(new int[] {i, fim});
            i = fim;
        }
        return linhas;
    }

    @SubscribeEvent
    public static void desenhar(RenderGuiEvent.Post evento) {
        if (fase == Fase.FECHADO) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        GuiGraphics g = evento.getGuiGraphics();
        Font fonte = mc.font;
        float parcial = evento.getPartialTick().getGameTimeDeltaPartialTick(false);
        float a = abertura(parcial);
        if (a <= 0.01F) {
            return;
        }
        int telaL = g.guiWidth();
        int telaA = g.guiHeight();
        int largura = Math.min(LARGURA_MAXIMA, telaL - 40);
        int interna = largura - 24;
        List<int[]> linhas = quebrar(fonte, texto, interna);
        int altura = linhas.size() * ALTURA_LINHA + 16;
        int cx = telaL / 2;
        int cy = (int) (telaA * 0.66F);

        // a caixa estica do centro: primeiro na largura, depois na altura
        float aL = Mth.clamp(a * 1.6F, 0.0F, 1.0F);
        float aA = Mth.clamp((a - 0.25F) / 0.75F, 0.0F, 1.08F);
        int meiaL = Math.max(2, (int) (largura / 2.0F * aL));
        int meiaA = Math.max(1, (int) (altura / 2.0F * aA));
        int x0 = cx - meiaL, x1 = cx + meiaL, y0 = cy - meiaA, y1 = cy + meiaA;
        int alfa = (int) (Mth.clamp(a, 0.0F, 1.0F) * 255);

        if (pureza()) {
            caixaPureza(g, x0, y0, x1, y1, alfa);
            halo(g, cx, y0 - 13, Mth.clamp(a, 0.0F, 1.0F), alfa, parcial);
        } else {
            caixaCaos(g, x0, y0, x1, y1, alfa);
            olho(g, cx, y0 - 13, Mth.clamp(a, 0.0F, 1.0F), alfa, parcial);
        }

        // letras: so com a caixa aberta o bastante para caber o texto
        boolean aberta = fase == Fase.FECHANDO ? aA > 0.6F : aA >= 0.98F;
        if (!aberta) {
            return;
        }
        float mostradas = switch (fase) {
            case ESCREVENDO -> escritas + LETRAS_POR_TICK * parcial;
            case ABRINDO -> 0.0F;
            default -> Float.MAX_VALUE;
        };
        // brilho que passa pelo texto da Pureza enquanto ele e lido
        float faixa = fase == Fase.LENDO ? (tempo + parcial) * 0.9F - 6.0F : -1000.0F;
        int y = cy - altura / 2 + 9;
        for (int[] linha : linhas) {
            String s = texto.substring(linha[0], linha[1]);
            int x = cx - fonte.width(s) / 2;
            for (int k = linha[0]; k < linha[1]; ) {
                int cp = texto.codePointAt(k);
                String c = new String(Character.toChars(cp));
                float idade = mostradas - k; // 0 = acabou de aparecer
                if (idade <= 0.0F) {
                    break;
                }
                float surgir = Mth.clamp(idade / SURGIR, 0.0F, 1.0F);
                int alfaLetra = (int) (surgir * alfa);
                if (alfaLetra > 8 && cp != ' ') {
                    // posicao sempre em pixel inteiro: letra nitida, sem borrao
                    int desloca = Math.round((1.0F - surgir) * (pureza() ? 4.0F : -4.0F));
                    int corLetra;
                    boolean sombra;
                    if (pureza()) {
                        corLetra = misturar(0xF6DE9A, 0x7A560C, surgir);
                        float brilho = (float) Math.exp(-Math.pow(k - faixa, 2) / 10.0D);
                        corLetra = misturar(corLetra, 0xC9921A, brilho * 0.7F);
                        sombra = false;
                    } else {
                        corLetra = misturar(0x6E1414, 0xEFD9D6, surgir);
                        sombra = surgir >= 1.0F;
                    }
                    g.drawString(fonte, c, x, y + desloca, cor(alfaLetra, corLetra), sombra);
                }
                x += fonte.width(c);
                k += Character.charCount(cp);
            }
            y += ALTURA_LINHA;
        }
    }

    // ------------------------------------------------------------------ Caos

    private static void caixaCaos(GuiGraphics g, int x0, int y0, int x1, int y1, int alfa) {
        // brilho vermelho em volta, fundo quase preto e borda dupla
        g.fill(x0 - 3, y0 - 3, x1 + 3, y1 + 3, cor(alfa / 5, 0x8A0000));
        g.fill(x0, y0, x1, y1, cor((int) (alfa * 0.9F), 0x070103));
        g.renderOutline(x0, y0, x1 - x0, y1 - y0, cor(alfa, 0xB01414));
        if (x1 - x0 > 6 && y1 - y0 > 6) {
            g.renderOutline(x0 + 2, y0 + 2, x1 - x0 - 4, y1 - y0 - 4, cor(alfa / 2, 0x4A0608));
        }
    }

    /**
     * Olho em pixels (amendoa 17x9, cada pixel 2x2 na tela) em cima da caixa. Abre junto com a caixa, pisca de vez em
     * quando e a pupila (em fenda) passeia devagar de um lado para o outro.
     */
    private static void olho(GuiGraphics g, int cx, int cy, float a, int alfa, float parcial) {
        float t = relogio + parcial;
        float ciclo = t % 80.0F;
        float piscar = ciclo < 4.0F ? Math.abs(ciclo - 2.0F) / 2.0F : 1.0F;
        float aberto = a * piscar;
        float pupila = Mth.sin(t * 0.05F) * 3.2F;
        int px = 2;
        g.fill(cx - 21, cy - 6, cx + 21, cy + 8, cor((int) (alfa * 0.18F * aberto), 0xFF1010));
        for (int ix = -8; ix <= 8; ix++) {
            float meia = 4.6F * (1.0F - (ix / 8.6F) * (ix / 8.6F));
            float visivel = meia * aberto;
            if (visivel < 0.35F) {
                g.fill(cx + ix * px - 1, cy, cx + ix * px + 1, cy + px, cor(alfa, 0x3A0306));
                continue;
            }
            for (int iy = -4; iy <= 4; iy++) {
                float dy = Math.abs(iy);
                if (dy > visivel) {
                    continue;
                }
                int c;
                boolean borda = dy > visivel - 1.0F;
                float dx = ix - pupila;
                float r = (float) Math.sqrt(dx * dx + iy * iy * 1.3F);
                if (borda) {
                    c = 0x2A0204;
                } else if (Math.abs(dx) < 0.7F && dy < 3.2F) {
                    c = 0x050000;
                } else if (r < 3.2F) {
                    c = r < 2.0F ? 0xD41A10 : 0x8E0C0A;
                } else {
                    c = 0xE3D6C6;
                }
                int x = cx + ix * px - 1;
                int y = cy + iy * px;
                g.fill(x, y, x + px, y + px, cor(alfa, c));
            }
        }
    }

    // ------------------------------------------------------------------ Pureza

    private static void caixaPureza(GuiGraphics g, int x0, int y0, int x1, int y1, int alfa) {
        // halo dourado suave em volta, fundo branco quente, borda dourada dupla e cantos em losango
        g.fill(x0 - 5, y0 - 5, x1 + 5, y1 + 5, cor(alfa / 10, 0xFFD27A));
        g.fill(x0 - 3, y0 - 3, x1 + 3, y1 + 3, cor(alfa / 6, 0xFFD27A));
        g.fill(x0, y0, x1, y1, cor((int) (alfa * 0.94F), 0xFFFCF4));
        g.renderOutline(x0, y0, x1 - x0, y1 - y0, cor(alfa, 0xC99A2E));
        if (x1 - x0 > 10 && y1 - y0 > 10) {
            g.renderOutline(x0 + 2, y0 + 2, x1 - x0 - 4, y1 - y0 - 4, cor((int) (alfa * 0.7F), 0xEDD08A));
            int[][] cantos = {{x0, y0}, {x1, y0}, {x0, y1}, {x1, y1}};
            for (int[] p : cantos) {
                losango(g, p[0], p[1], alfa);
            }
        }
    }

    private static void losango(GuiGraphics g, int x, int y, int alfa) {
        g.fill(x - 1, y - 3, x + 1, y + 3, cor(alfa, 0xC99A2E));
        g.fill(x - 3, y - 1, x + 3, y + 1, cor(alfa, 0xC99A2E));
        g.fill(x - 1, y - 1, x + 1, y + 1, cor(alfa, 0xFFF6D8));
    }

    /**
     * Halo em pixels (cada pixel 2x2 na tela) em cima da caixa: um anel dourado com o centro branco e oito raios que
     * giram devagar e pulsam. Cresce junto com a caixa.
     */
    private static void halo(GuiGraphics g, int cx, int cy, float a, int alfa, float parcial) {
        float t = relogio + parcial;
        int px = 2;
        float escala = Mth.clamp(a, 0.0F, 1.0F);
        g.fill(cx - 20, cy - 16, cx + 20, cy + 16, cor((int) (alfa * 0.10F * escala), 0xFFE7A0));
        float giro = t * 0.012F;
        for (int r = 0; r < 8; r++) {
            float ang = giro + r * (float) (Math.PI / 4.0D);
            float tamanho = (r % 2 == 0 ? 4.5F : 3.0F) + Mth.sin(t * 0.12F + r) * 0.8F;
            for (float d = 6.2F; d < 6.2F + tamanho * escala; d += 0.8F) {
                int x = cx + Math.round(Mth.cos(ang) * d * px) - 1;
                int y = cy + Math.round(Mth.sin(ang) * d * px) - 1;
                float some = 1.0F - (d - 6.2F) / (tamanho + 0.01F);
                g.fill(x, y, x + px, y + px, cor((int) (alfa * Mth.clamp(some, 0.15F, 1.0F)), 0xF0BE48));
            }
        }
        for (int ix = -6; ix <= 6; ix++) {
            for (int iy = -6; iy <= 6; iy++) {
                float r = (float) Math.sqrt(ix * ix + iy * iy) / Math.max(0.05F, escala);
                int c;
                if (r > 5.6F) {
                    continue;
                } else if (r > 4.4F) {
                    c = 0xC99A2E;          // anel
                } else if (r > 3.4F) {
                    c = 0xF6DE9A;          // brilho de dentro do anel
                } else {
                    c = misturar(0xFFFFFF, 0xFFF1C4, r / 3.4F);
                }
                int x = cx + ix * px - 1;
                int y = cy + iy * px - 1;
                g.fill(x, y, x + px, y + px, cor(alfa, c));
            }
        }
    }

    // ------------------------------------------------------------------ util

    private static int misturar(int de, int para, float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        int r = (int) Mth.lerp(t, (de >> 16) & 0xFF, (para >> 16) & 0xFF);
        int gr = (int) Mth.lerp(t, (de >> 8) & 0xFF, (para >> 8) & 0xFF);
        int b = (int) Mth.lerp(t, de & 0xFF, para & 0xFF);
        return (r << 16) | (gr << 8) | b;
    }

    private static int cor(int alfa, int rgb) {
        return (Mth.clamp(alfa, 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    @SubscribeEvent
    public static void aoSair(ClientPlayerNetworkEvent.LoggingOut evento) {
        FILA.clear();
        fase = Fase.FECHADO;
    }
}
