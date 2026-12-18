package br.csmp.core.fala;

import br.csmp.core.CsmpMod;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.DeltaTracker;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Caixa de dialogo das entidades que falam com os jogadores (cliente).
 * <ul>
 *   <li>Caos: caixa quase preta de borda vermelha, o olho em cima, letras que descem e acendem, estalos de sculk.</li>
 *   <li>Pureza: caixa branca de borda dourada, o halo em cima, letras douradas que sobem, sinos de ametista, e um
 *       brilho que passa pelo texto enquanto ele e lido.</li>
 * </ul>
 * A caixa abre esticando a partir do centro. A fala aparece primeiro no alfabeto da mesa de encantamento, com runas
 * boiando em volta, e uma onda vai "traduzindo" letra por letra com falhas de imagem. Depois fica na tela conforme o
 * tamanho do texto e fecha com a animacao ao contrario. Mensagens que chegam com uma aberta esperam a vez.
 * E desenhada como a camada mais alta da tela (ver ClientSetup), para nada da interface passar por cima.
 * As linhas sao quebradas aqui mesmo, guardando a posicao de cada letra no texto: assim a animacao de cada letra
 * termina certinho, ate a ultima (antes a quebra de linha do jogo desalinhava a contagem e o fim ficava borrado).
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class Dialogo {
    private static final int ABRIR = 12;          // ticks para abrir (e para fechar)
    private static final int PAUSA_RUNAS = 16;    // ticks com o texto todo em runas antes de traduzir
    private static final int FALHA = 7;           // ticks de falha de cada letra ao virar texto
    private static final int BRILHO = 5;          // ticks do clarao depois que a letra assenta
    /** O alfabeto da mesa de encantamento. */
    private static final Style RUNAS = Style.EMPTY.withFont(ResourceLocation.withDefaultNamespace("alt"));
    private static final int LARGURA_MAXIMA = 300;
    private static final int ALTURA_LINHA = 11;

    private enum Fase { FECHADO, ABRINDO, CIFRANDO, TRADUZINDO, LENDO, FECHANDO }

    private record Pedido(int voz, String texto) {}

    private static final ArrayDeque<Pedido> FILA = new ArrayDeque<>();
    private static Fase fase = Fase.FECHADO;
    private static int voz;
    private static String texto = "";
    private static int tempo;          // ticks dentro da fase atual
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
        // sem o nome de quem fala: os jogadores descobrem as entidades por outros caminhos
        chat.addMessage(Component.empty()
                .append(Component.literal(pureza() ? "✧ " : "◈ ")
                        .withStyle(pureza() ? ChatFormatting.GOLD : ChatFormatting.DARK_RED))
                .append(Component.literal(texto)
                        .withStyle(pureza() ? ChatFormatting.WHITE : ChatFormatting.RED, ChatFormatting.ITALIC)));
    }

    /** Ticks para as runas aparecerem, da esquerda para a direita. */
    private static int duracaoCifra() {
        return Mth.clamp(texto.length() / 3, 10, 36);
    }

    /** Ticks que a onda de traducao leva para atravessar o texto. */
    private static int duracaoTraducao() {
        return Mth.clamp((int) (texto.length() * 0.9F), 24, 110);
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
                    fase = Fase.CIFRANDO;
                    tempo = 0;
                    som(SoundEvents.ENCHANTMENT_TABLE_USE, pureza() ? 1.35F : 0.65F, 0.7F);
                }
            }
            case CIFRANDO -> {
                if (tempo >= duracaoCifra() + PAUSA_RUNAS) {
                    fase = Fase.TRADUZINDO;
                    tempo = 0;
                    som(SoundEvents.ILLUSIONER_CAST_SPELL, pureza() ? 1.6F : 0.7F, 0.35F);
                }
            }
            case TRADUZINDO -> {
                if (tempo < duracaoTraducao() && tempo % 3 == 0) {
                    if (pureza()) {
                        som(SoundEvents.AMETHYST_BLOCK_CHIME, 1.1F + (float) Math.random() * 0.45F, 0.3F);
                    } else {
                        som(SoundEvents.SCULK_CLICKING, 0.55F + (float) Math.random() * 0.25F, 0.35F);
                    }
                }
                if (tempo >= duracaoTraducao() + FALHA + BRILHO) {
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

    /** A camada da tela (registrada acima de todas as outras no ClientSetup). */
    public static void desenhar(GuiGraphics g, DeltaTracker delta) {
        if (fase == Fase.FECHADO) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font fonte = mc.font;
        float parcial = delta.getGameTimeDeltaPartialTick(false);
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
            olho(g, cx, y0 - 17, Mth.clamp(a, 0.0F, 1.0F), alfa, parcial);
        }

        float presenca = Mth.clamp(a, 0.0F, 1.0F);
        runasSoltas(g, fonte, x0, y0, x1, y1, presenca, parcial);

        // letras: so com a caixa aberta o bastante para caber o texto
        boolean aberta = fase == Fase.FECHANDO ? aA > 0.6F : aA >= 0.98F;
        if (!aberta) {
            return;
        }
        if (fase == Fase.ABRINDO) {
            return;
        }
        float t = tempo + parcial;
        // brilho que passa pelo texto da Pureza enquanto ele e lido
        float faixa = fase == Fase.LENDO ? t * 0.9F - 6.0F : -1000.0F;
        int y = cy - altura / 2 + 9;
        for (int[] linha : linhas) {
            String s = texto.substring(linha[0], linha[1]);
            int x = cx - fonte.width(s) / 2;
            for (int k = linha[0]; k < linha[1]; ) {
                int cp = texto.codePointAt(k);
                String c = new String(Character.toChars(cp));
                int celula = fonte.width(c);
                if (cp != ' ') {
                    letra(g, fonte, c, k, x, y, celula, t, alfa, faixa);
                }
                x += celula;
                k += Character.charCount(cp);
            }
            y += ALTURA_LINHA;
        }
        if (fase == Fase.TRADUZINDO && t < duracaoTraducao() + FALHA) {
            falhasNaCaixa(g, x0, y0, x1, y1, alfa);
        }
    }

    /** Uma letra: ainda em runa, falhando entre os dois alfabetos, ou ja traduzida. */
    private static void letra(GuiGraphics g, Font fonte, String c, int k, int x, int y, int celula, float t, int alfa,
            float faixa) {
        float parte = (float) k / Math.max(1, texto.length());
        int corRuna = pureza() ? 0xA87A14 : 0xC0302A;
        if (fase == Fase.CIFRANDO) {
            float idade = t - parte * duracaoCifra();
            if (idade <= 0.0F) {
                return;
            }
            float surgir = Mth.clamp(idade / 4.0F, 0.0F, 1.0F);
            int desloca = Math.round((1.0F - surgir) * (pureza() ? 4.0F : -4.0F));
            // de vez em quando uma runa "troca de ideia"
            boolean troca = sorte(k, (int) (relogio / 3)) % 9 == 0;
            runa(g, fonte, c, troca ? sorte(k, (int) relogio / 3) : -1, x, y + desloca, celula,
                    cor((int) (surgir * alfa), corRuna));
            return;
        }
        float d = fase == Fase.TRADUZINDO ? t - parte * duracaoTraducao() : FALHA + BRILHO;
        if (d < 0.0F) {
            runa(g, fonte, c, -1, x, y, celula, cor(alfa, corRuna));
            return;
        }
        boolean sombra = !pureza();
        if (d < FALHA) {
            int s = sorte(k, (int) relogio);
            int tremeY = s % 3 - 1;
            int tremeX = (s / 7) % 3 - 1;
            boolean mostraRuna = s % FALHA >= d;   // quanto mais perto do fim, mais vezes a letra de verdade
            // fantasmas vermelho e azul, como imagem fora de registro
            g.drawString(fonte, c, x - 2 + tremeX, y, cor((int) (alfa * 0.45F), 0xFF2850), false);
            g.drawString(fonte, c, x + 2 - tremeX, y, cor((int) (alfa * 0.45F), 0x28D8FF), false);
            if (mostraRuna) {
                runa(g, fonte, c, s, x + tremeX, y + tremeY, celula, cor(alfa, corRuna));
            } else {
                g.drawString(fonte, c, x + tremeX, y + tremeY, cor(alfa, pureza() ? 0x7A560C : 0xEFD9D6), sombra);
            }
            return;
        }
        float clarao = Mth.clamp(1.0F - (d - FALHA) / BRILHO, 0.0F, 1.0F);
        int corLetra = misturar(pureza() ? 0x7A560C : 0xEFD9D6, pureza() ? 0xE8B832 : 0xFF6A5A, clarao);
        if (pureza()) {
            float brilho = (float) Math.exp(-Math.pow(k - faixa, 2) / 10.0D);
            corLetra = misturar(corLetra, 0xC9921A, brilho * 0.7F);
        }
        g.drawString(fonte, c, x, y, cor(alfa, corLetra), sombra);
    }

    /**
     * Desenha a runa da letra, centrada no espaco dela. O alfabeto de encantamento so tem A a Z: letra acentuada usa a
     * sem acento, e numero e pontuacao ficam como sao. {@code sorteio} >= 0 troca por uma runa qualquer.
     */
    private static void runa(GuiGraphics g, Font fonte, String c, int sorteio, int x, int y, int celula, int argb) {
        String base = Normalizer.normalize(c, Normalizer.Form.NFD);
        char letra = Character.toLowerCase(base.charAt(0));
        if (letra < 'a' || letra > 'z') {
            g.drawString(fonte, c, x, y, argb, false);
            return;
        }
        if (sorteio >= 0) {
            letra = (char) ('a' + sorteio % 26);
        }
        Component runa = Component.literal(String.valueOf(letra)).withStyle(RUNAS);
        g.drawString(fonte, runa, x + (celula - fonte.width(runa)) / 2, y, argb, false);
    }

    /** Numero "aleatorio" estavel dentro do mesmo tick (para a falha nao tremer a cada quadro). */
    private static int sorte(int a, int b) {
        int h = a * 73428767 ^ (b + 1) * 912931;
        h ^= h >>> 13;
        h *= 1274126177;
        return (h ^ h >>> 16) & 0x7FFFFFFF;
    }

    /** Runas que boiam em volta da caixa; ficam mais fortes enquanto a fala esta cifrada. */
    private static void runasSoltas(GuiGraphics g, Font fonte, int x0, int y0, int x1, int y1, float a, float parcial) {
        float t = relogio + parcial;
        float forca = fase == Fase.CIFRANDO || fase == Fase.TRADUZINDO ? 0.85F : 0.4F;
        int corRuna = pureza() ? 0xF0BE48 : 0xD43028;
        for (int i = 0; i < 16; i++) {
            float passo = (i * 0.317F + t * 0.0022F) % 1.0F;
            float fora = 7.0F + (sorte(i, 3) % 12) + Mth.sin(t * 0.05F + i) * 2.0F;
            float x;
            float y;
            if (i % 4 < 2) {   // por cima e por baixo
                x = x0 + (x1 - x0) * passo;
                y = i % 4 == 0 ? y0 - fora - 6 : y1 + fora + 6;
                if (i % 4 == 0 && Math.abs(x - (x0 + x1) / 2.0F) < 40) {
                    continue;   // o emblema fica ali
                }
            } else {           // pelos lados
                x = i % 4 == 2 ? x0 - fora - 6 : x1 + fora;
                y = y0 + (y1 - y0) * passo;
            }
            float pisca = Mth.sin(t * 0.07F + i * 2.1F) * 0.5F + 0.5F;
            int alfaRuna = (int) (255 * a * forca * pisca);
            if (alfaRuna > 8) {
                String letra = String.valueOf((char) ('a' + sorte(i, (int) (t / 24)) % 26));
                g.drawString(fonte, Component.literal(letra).withStyle(RUNAS), (int) x, (int) y, cor(alfaRuna, corRuna), false);
            }
        }
    }

    /** Riscos horizontais que atravessam a caixa durante a traducao. */
    private static void falhasNaCaixa(GuiGraphics g, int x0, int y0, int x1, int y1, int alfa) {
        int alturaUtil = Math.max(1, y1 - y0 - 4);
        for (int i = 0; i < 3; i++) {
            int s = sorte(i + 40, (int) (relogio / 2));
            if (s % 3 != 0) {
                continue;
            }
            int y = y0 + 2 + s / 5 % alturaUtil;
            int largura = 20 + s / 11 % 90;
            int x = x0 + 2 + s / 17 % Math.max(1, x1 - x0 - 4 - largura);
            g.fill(x, y, Math.min(x1 - 2, x + largura), y + 1, cor(alfa / 3, pureza() ? 0xC99A2E : 0xFF2030));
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
     * O olho do Caos, em pixels de 2x2 em cima da caixa: amendoa larga com palpebras escuras, branco sombreado e com
     * veias, iris em aneis (borda escura, meio vermelho e um anel aceso em volta da pupila) com raios, pupila em fenda
     * que dilata devagar e um brilho de luz. Em volta, um halo vermelho oval que respira e espinhos de sculk nas
     * palpebras, de ponta acesa, que crescem e recuam. Abre junto com a caixa, pisca de vez em quando e a pupila passeia de um lado para o outro.
     */
    private static void olho(GuiGraphics g, int cx, int cy, float a, int alfa, float parcial) {
        float t = relogio + parcial;
        float ciclo = t % 90.0F;
        float piscar = ciclo < 5.0F ? Math.abs(ciclo - 2.5F) / 2.5F : 1.0F;
        float aberto = a * piscar;
        float olhar = Mth.sin(t * 0.045F) * 3.6F + Mth.sin(t * 0.17F) * 0.4F;
        float dilata = 0.75F + Mth.sin(t * 0.07F) * 0.35F;
        float respira = 0.75F + Mth.sin(t * 0.11F) * 0.25F;
        int px = 2;
        int raioX = 12;
        float alturaMax = 6.2F;

        // halo vermelho em camadas ovais (mais forte no meio), que respira
        for (int k = 4; k >= 1; k--) {
            float ex = raioX * px + k * 6;
            float ey = alturaMax * px * aberto + k * 4;
            int alfaHalo = (int) (alfa * 0.06F * respira * a);
            for (int yy = -(int) ey; yy <= (int) ey; yy++) {
                int w = (int) (ex * Math.sqrt(Math.max(0.0F, 1.0F - (yy / ey) * (yy / ey))));
                g.fill(cx - w, cy + yy + 1, cx + w, cy + yy + 2, cor(alfaHalo, 0xFF1A10));
            }
        }

        // espinhos de sculk saindo das palpebras, com a ponta acesa; crescem e recuam
        int[][] espinhos = {{-8, -1, 3}, {-4, -1, 4}, {0, -1, 5}, {4, -1, 4}, {8, -1, 3}, {-5, 1, 2}, {0, 1, 3}, {5, 1, 2}};
        for (int e = 0; e < espinhos.length; e++) {
            int ex0 = espinhos[e][0];
            int dy = espinhos[e][1];
            float cresce = a * aberto * (0.6F + 0.4F * Mth.sin(t * 0.09F + e * 1.7F));
            int passos = Math.round(espinhos[e][2] * cresce);
            float u = ex0 / (raioX + 0.6F);
            float topo = alturaMax * (float) Math.pow(Math.max(0.0F, 1.0F - u * u), 0.8) * aberto;
            int lado = Integer.signum(ex0);
            for (int i = 0; i < passos; i++) {
                int x = cx + (ex0 + lado * (i / 2)) * px - 1;
                int y = cy + dy * ((int) topo + 1 + i) * px;
                int c = i == passos - 1 ? 0x2DD4C8 : 0x1A0204;
                g.fill(x, y, x + px, y + px, cor((int) (alfa * (1.0F - i / (float) (passos + 2))), c));
            }
        }

        for (int ix = -raioX; ix <= raioX; ix++) {
            float u = ix / (raioX + 0.6F);
            float meia = alturaMax * (float) Math.pow(Math.max(0.0F, 1.0F - u * u), 0.8);
            float visivel = meia * aberto;
            int x = cx + ix * px - 1;
            if (visivel < 0.4F) {
                // fechado: so a linha das palpebras
                g.fill(x, cy, x + px, cy + px, cor(alfa, 0x2A0306));
                continue;
            }
            int lim = (int) Math.ceil(visivel);
            for (int iy = -lim; iy <= lim; iy++) {
                float dy = Math.abs(iy);
                if (dy > visivel + 0.3F) {
                    continue;
                }
                int y = cy + iy * px;
                int c;
                if (dy > visivel - 0.7F) {
                    // palpebra: borda quase preta, com a de cima mais grossa
                    c = iy < 0 ? 0x120003 : 0x2A0507;
                } else if (dy > visivel - 1.6F && iy < 0) {
                    c = 0x5A0E10; // sombra da palpebra de cima
                } else {
                    float dx = ix - olhar;
                    float r = (float) Math.sqrt(dx * dx + iy * iy * 1.15F);
                    float raioIris = 4.6F;
                    if (Math.abs(dx) < 0.45F + dilata * 0.6F && dy < 3.6F) {
                        c = 0x030000; // pupila em fenda
                    } else if (r < raioIris) {
                        float ang = (float) Math.atan2(iy, dx);
                        boolean raio = Mth.sin(ang * 7.0F) > 0.55F;
                        if (r < 1.9F) {
                            c = 0xFF5A2E; // anel aceso em volta da pupila
                        } else if (r > raioIris - 0.9F) {
                            c = 0x4A0406; // borda escura da iris
                        } else {
                            c = raio ? 0xE0241A : 0xA8100C;
                        }
                    } else {
                        // branco: mais escuro perto das pontas e embaixo, com veias
                        float sombra = Math.abs(u) * 0.35F + (iy > 0 ? 0.08F : 0.0F);
                        int ax = Math.abs(ix);
                        boolean veia = Math.abs(u) > 0.45F && (iy == Math.round((ax - raioX + 3) * -0.5F)
                                || (iy == Math.round((ax - raioX + 2) * 0.45F) && Math.abs(u) > 0.6F));
                        if (veia) {
                            c = misturar(0xB01A16, 0x6A0A0A, Math.abs(u) - 0.45F);
                        } else {
                            c = misturar(0xEDE1CF, 0x8E6A5E, sombra);
                        }
                    }
                }
                g.fill(x, y, x + px, y + px, cor(alfa, c));
            }
        }

        // brilho de luz na iris
        if (aberto > 0.6F) {
            int bxl = cx + Math.round(olhar - 2.0F) * px - 1;
            g.fill(bxl, cy - 2 * px, bxl + px, cy - px, cor((int) (alfa * 0.9F), 0xFFF2E6));
            g.fill(bxl + px, cy - px, bxl + 2 * px, cy, cor((int) (alfa * 0.45F), 0xFFF2E6));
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
