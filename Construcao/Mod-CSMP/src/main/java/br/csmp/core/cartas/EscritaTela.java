package br.csmp.core.cartas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Escrever uma carta: um livro aberto. Ao enviar, a tinta vira runas, uma folha se solta, se dobra em carta lacrada
 * e sobe em direcao aos administradores. A carta portatil, depois de lacrada, queima na mao em vez de voar.
 */
public class EscritaTela extends Screen {
    private static final Style RUNAS = Style.EMPTY.withFont(ResourceLocation.withDefaultNamespace("alt"));
    // marcos da animacao, em ticks
    private static final float RUNAS_FIM = 16.0F;
    private static final float FOLHA_SAI = 30.0F;
    private static final float DOBRA_FIM = 46.0F;
    private static final float VOO_FIM = 78.0F;
    private static final float FIM = 112.0F;

    private static final int[] CORES_MAGIA = {0xFFE39A, 0xFFC94A, 0xFFF6D8, 0xC9A2FF};
    private static final int[] CORES_BRASA = {0xFFD24A, 0xFF8A1E, 0xE8481A, 0x6A625C};

    private static String rascunho = "";

    private enum Fase { ESCREVENDO, ESPERANDO, ENVIANDO }

    private static final class Faisca {
        float x, y, vx, vy;
        int vida, idade, cor;
    }

    private final BlockPos mesa;
    /** -1 = escrita no livro (bloco); 0 ou 1 = a mao que segura a carta portatil, que queima ao enviar. */
    private final int mao;
    private final StringBuilder texto = new StringBuilder(rascunho);
    private final List<Faisca> faiscas = new ArrayList<>();
    private Fase fase = Fase.ESCREVENDO;
    private int cursor = texto.length();
    private int tempo;       // desde que a tela abriu
    private int passo;       // desde que a fase mudou
    private String erro = "";

    private EscritaTela(BlockPos mesa, int mao) {
        super(Component.literal("Carta aos administradores"));
        this.mesa = mesa;
        this.mao = mao;
    }

    static void abrir(BlockPos mesa) {
        Minecraft.getInstance().setScreen(new EscritaTela(mesa, -1));
        som(SoundEvents.BOOK_PAGE_TURN, 0.9F);
    }

    static void abrirPortatil(InteractionHand mao) {
        Minecraft.getInstance().setScreen(new EscritaTela(BlockPos.ZERO, mao == InteractionHand.MAIN_HAND ? 0 : 1));
        som(SoundEvents.BOOK_PAGE_TURN, 1.2F);
    }

    private boolean portatil() {
        return mao >= 0;
    }

    static void resposta(String motivo) {
        if (motivo.isEmpty()) rascunho = "";
        if (Minecraft.getInstance().screen instanceof EscritaTela tela && tela.fase == Fase.ESPERANDO) {
            tela.passo = 0;
            if (motivo.isEmpty()) {
                tela.fase = Fase.ENVIANDO;
                som(SoundEvents.ENCHANTMENT_TABLE_USE, 1.2F);
            } else {
                tela.fase = Fase.ESCREVENDO;
                tela.erro = motivo;
                rascunho = tela.texto.toString();
            }
        }
    }

    private static void som(SoundEvent evento, float tom) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(evento, tom, 0.8F));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        if (fase != Fase.ENVIANDO) rascunho = texto.toString();   // fechar nao perde o que foi escrito
    }

    private int livroX() {
        return (width - Pergaminho.LARGURA) / 2;
    }

    private int livroY() {
        return (height - Pergaminho.ALTURA) / 2;
    }

    // ------------------------------------------------------------------ escrita

    private boolean cabe(String novo) {
        return novo.length() <= CartaPayloads.MAXIMO && Pergaminho.quebrar(font, novo).size() <= Pergaminho.MAXIMO_LINHAS;
    }

    private void inserir(String s) {
        for (int i = 0; i < s.length(); i++) {
            String um = String.valueOf(s.charAt(i));
            if (!cabe(texto.substring(0, cursor) + um + texto.substring(cursor))) return;
            texto.insert(cursor, um);
            cursor++;
        }
        erro = "";
    }

    @Override
    public boolean charTyped(char c, int modificadores) {
        if (fase != Fase.ESCREVENDO || c == '§' || c < ' ') return false;
        inserir(String.valueOf(c));
        return true;
    }

    @Override
    public boolean keyPressed(int tecla, int codigo, int modificadores) {
        if (super.keyPressed(tecla, codigo, modificadores)) return true;   // ESC fecha
        if (fase != Fase.ESCREVENDO) return false;
        if (Screen.isPaste(tecla)) {
            inserir(minecraft.keyboardHandler.getClipboard().replace("\r", "").replace("§", "").replace("\t", " "));
            return true;
        }
        switch (tecla) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> inserir("\n");
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (cursor > 0) texto.deleteCharAt(--cursor);
            }
            case GLFW.GLFW_KEY_DELETE -> {
                if (cursor < texto.length()) texto.deleteCharAt(cursor);
            }
            case GLFW.GLFW_KEY_LEFT -> cursor = Math.max(0, cursor - 1);
            case GLFW.GLFW_KEY_RIGHT -> cursor = Math.min(texto.length(), cursor + 1);
            case GLFW.GLFW_KEY_HOME -> cursor = linhaDoCursor(Pergaminho.quebrar(font, texto.toString()))[1];
            case GLFW.GLFW_KEY_END -> cursor = linhaDoCursor(Pergaminho.quebrar(font, texto.toString()))[2];
            case GLFW.GLFW_KEY_UP -> mudarDeLinha(-1);
            case GLFW.GLFW_KEY_DOWN -> mudarDeLinha(1);
            default -> {
                return false;
            }
        }
        return true;
    }

    /** {indice da linha, inicio, fim} onde esta o cursor. */
    private int[] linhaDoCursor(List<int[]> linhas) {
        for (int i = linhas.size() - 1; i >= 0; i--) {
            if (cursor >= linhas.get(i)[0]) return new int[] {i, linhas.get(i)[0], linhas.get(i)[1]};
        }
        return new int[] {0, 0, 0};
    }

    private void mudarDeLinha(int quanto) {
        List<int[]> linhas = Pergaminho.quebrar(font, texto.toString());
        int[] atual = linhaDoCursor(linhas);
        int alvo = atual[0] + quanto;
        if (alvo < 0 || alvo >= linhas.size()) return;
        int coluna = cursor - atual[1];
        cursor = Math.min(linhas.get(alvo)[1], linhas.get(alvo)[0] + coluna);
    }

    private boolean sobreSelo(double mx, double my) {
        int x = livroX() + 246;
        int y = livroY() + 150;
        return mx >= x - 34 && mx < x + 32 && my >= y && my < y + 32;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int botao) {
        if (fase != Fase.ESCREVENDO || botao != 0) return super.mouseClicked(mx, my, botao);
        if (sobreSelo(mx, my)) {
            enviar();
            return true;
        }
        List<int[]> linhas = Pergaminho.quebrar(font, texto.toString());
        for (int i = 0; i < Pergaminho.MAXIMO_LINHAS; i++) {
            int x = Pergaminho.linhaX(livroX(), i);
            int y = Pergaminho.linhaY(livroY(), i);
            if (mx >= x - 4 && mx < x + Pergaminho.TEXTO_L + 4 && my >= y - 1 && my < y + Pergaminho.LINHA - 1) {
                if (i >= linhas.size()) {
                    cursor = texto.length();
                } else {
                    int[] l = linhas.get(i);
                    String parte = font.plainSubstrByWidth(texto.substring(l[0], l[1]), (int) (mx - x) + 3);
                    cursor = l[0] + parte.length();
                }
                return true;
            }
        }
        return super.mouseClicked(mx, my, botao);
    }

    private void enviar() {
        if (texto.toString().isBlank()) {
            erro = "A folha esta em branco.";
            som(SoundEvents.VILLAGER_NO, 1.0F);
            return;
        }
        fase = Fase.ESPERANDO;
        passo = 0;
        erro = "";
        som(SoundEvents.BOOK_PUT, 1.1F);
        PacketDistributor.sendToServer(new CartaPayloads.Enviar(mao, mesa, texto.toString()));
    }

    // ------------------------------------------------------------------ tempo

    @Override
    public void tick() {
        tempo++;
        passo++;
        if (fase == Fase.ESPERANDO && passo > 100) {
            fase = Fase.ESCREVENDO;
            erro = "O servidor não respondeu.";
        }
        if (fase == Fase.ENVIANDO) {
            animar();
            if (passo >= FIM) onClose();
        }
        for (Iterator<Faisca> it = faiscas.iterator(); it.hasNext(); ) {
            Faisca f = it.next();
            f.x += f.vx;
            f.y += f.vy;
            f.vy -= 0.02F;
            f.vx *= 0.94F;
            if (++f.idade > f.vida) it.remove();
        }
    }

    private void animar() {
        if (passo == (int) FOLHA_SAI) som(SoundEvents.BOOK_PAGE_TURN, 0.75F);
        if (passo == (int) DOBRA_FIM) {
            if (portatil()) {
                som(SoundEvents.FLINTANDSTEEL_USE, 1.0F);
                som(SoundEvents.FIRE_AMBIENT, 1.3F);
            } else {
                som(SoundEvents.ILLUSIONER_CAST_SPELL, 1.5F);
            }
        }
        if (passo == (int) VOO_FIM) {
            if (portatil()) som(SoundEvents.FIRE_EXTINGUISH, 1.6F);
            else som(SoundEvents.PLAYER_LEVELUP, 1.5F);
            som(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F);
            for (int i = 0; i < 70 && !portatil(); i++) {
                double a = Math.random() * Math.PI * 2;
                double v = 1.0 + Math.random() * 4.0;
                faisca(width / 2.0F, livroY() + 20, (float) (Math.cos(a) * v), (float) (Math.sin(a) * v * 0.7),
                        24 + (int) (Math.random() * 16));
            }
        }
        if (passo < RUNAS_FIM + 6) {   // a tinta solta poeira dourada
            for (int i = 0; i < 4; i++) {
                int linha = (int) (Math.random() * Pergaminho.MAXIMO_LINHAS);
                faisca(Pergaminho.linhaX(livroX(), linha) + (float) Math.random() * Pergaminho.TEXTO_L,
                        Pergaminho.linhaY(livroY(), linha) + 4, 0, 0.3F, 14);
            }
        }
        if (portatil()) {
            if (passo > DOBRA_FIM && passo < VOO_FIM) brasas();
        } else if (passo > DOBRA_FIM && passo < VOO_FIM) {   // rastro da carta subindo
            float[] p = voo(passo);
            for (int i = 0; i < 4; i++) {
                faisca(p[0] + (float) (Math.random() - 0.5) * 40 * p[2], p[1] + 14 * p[2],
                        (float) (Math.random() - 0.5), -(float) Math.random(), 18);
            }
        }
    }

    private void faisca(float x, float y, float vx, float vy, int vida) {
        faisca(x, y, vx, vy, vida, CORES_MAGIA);
    }

    private void faisca(float x, float y, float vx, float vy, int vida, int[] cores) {
        Faisca f = new Faisca();
        f.x = x;
        f.y = y;
        f.vx = vx;
        f.vy = vy;
        f.vida = vida;
        f.cor = cores[(int) (Math.random() * cores.length)];
        faiscas.add(f);
    }

    // ------------------------------------------------------------------ a carta portatil queimando

    /** Quanto da carta ja queimou no tempo t (0 a 1), de baixo para cima. */
    private static float queimado(float t) {
        return Mth.clamp((t - DOBRA_FIM - 4.0F) / (VOO_FIM - DOBRA_FIM - 6.0F), 0.0F, 1.0F);
    }

    /** Altura da parte que ainda nao queimou na coluna i (0 a 71): a beirada e irregular e ondula. */
    private static int restante(int i, float t) {
        float onda = Mth.sin(i * 0.23F + 1.3F) * 4.0F + Mth.sin(i * 0.71F + t * 0.35F) * 2.2F + Mth.sin(i * 1.9F) * 1.3F;
        // o fogo comeca pelo canto direito
        return (int) Mth.clamp(66.0F - queimado(t) * 84.0F - i * 0.16F + onda, 0.0F, 48.0F);
    }

    private float cartaY(float t) {
        return livroY() + 86.0F - 10.0F * queimado(t);
    }

    private void brasas() {
        for (int k = 0; k < 7; k++) {
            int i = (int) (Math.random() * 72);
            int alto = restante(i, passo);
            if (alto <= 0 || alto >= 48) continue;
            faisca(width / 2.0F - 36 + i, cartaY(passo) - 24 + alto, (float) (Math.random() - 0.5) * 0.9F,
                    -0.6F - (float) Math.random() * 1.2F, 12 + (int) (Math.random() * 14), CORES_BRASA);
        }
    }

    private void desenharQueima(GuiGraphics g, float t) {
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(width / 2.0F, cartaY(t), 200.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin((t - DOBRA_FIM) * 0.16F) * 2.5F));
        for (int i = 0; i < 72; i++) {
            int alto = restante(i, t);
            if (alto <= 0) continue;
            int x = i - 36;
            g.blit(Pergaminho.ARTE, x, -24, 304.0F + i, 40.0F, 1, alto, Pergaminho.ARTE_L, Pergaminho.ARTE_A);
            if (alto >= 48) continue;
            // papel escurecendo, carvao, brasa e a ponta da chama
            int base = -24 + alto;
            g.fill(x, base - Math.min(7, alto), x + 1, base, 0x50321405);
            g.fill(x, base - Math.min(3, alto), x + 1, base, 0xC01E0D05);
            g.fill(x, base - 1, x + 1, base, 0xFFFF7A1E);
            int chama = 2 + (int) (2.5F + 2.5F * Mth.sin(i * 0.9F + t * 1.7F));
            g.fillGradient(x, base - chama, x + 1, base, 0x00FFD24A, 0xB0FFB52E);
        }
        pose.popPose();
    }

    /** {x, y, escala} da carta lacrada no voo, para o tempo t. */
    private float[] voo(float t) {
        float p = Mth.clamp((t - DOBRA_FIM) / (VOO_FIM - DOBRA_FIM), 0.0F, 1.0F);
        float subida = p * p * (3.0F - 2.0F * p);
        float x = width / 2.0F + Mth.sin(p * Mth.PI * 2.0F) * 46.0F * (1.0F - p * 0.5F);
        float y = Mth.lerp(subida, livroY() + 86.0F, livroY() + 20.0F) - Mth.sin(p * Mth.PI) * 24.0F;
        return new float[] {x, y, 1.0F - 0.85F * p * p};
    }

    // ------------------------------------------------------------------ desenho

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float parcial) {
        g.fillGradient(0, 0, width, height, 0xC0100A14, 0xD8050308);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float parcial) {
        renderBackground(g, mx, my, parcial);
        float t = fase == Fase.ENVIANDO ? passo + parcial : 0.0F;
        // o livro entra subindo de leve
        float entrada = Mth.clamp((tempo + parcial) / 7.0F, 0.0F, 1.0F);
        float sobe = (1.0F - entrada) * (1.0F - entrada) * 24.0F;
        int x = livroX();
        int y = livroY() + (int) sobe;
        Pergaminho.livro(g, x, y);

        String titulo = "Carta aos Guardiões";
        g.drawString(font, titulo, x + 20 + (Pergaminho.TEXTO_L - font.width(titulo)) / 2, y + 16, 0xFF6A2A1A, false);
        g.fill(x + 30, y + 28, x + 126, y + 29, 0xA08A6A44);

        desenharTexto(g, x, y, t);
        if (fase != Fase.ENVIANDO) {
            desenharRodape(g, x, y, mx, my, parcial);
        } else {
            desenharEnvio(g, x, y, t);
        }
        for (Faisca f : faiscas) {
            float resto = 1.0F - (float) f.idade / f.vida;
            int argb = (int) (255 * resto) << 24 | f.cor;
            int px = (int) (f.x + f.vx * parcial);
            int py = (int) (f.y + f.vy * parcial);
            int tam = resto > 0.6F ? 2 : 1;
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            g.fill(px, py, px + tam, py + tam, argb);
            g.pose().popPose();
        }
    }

    private void desenharTexto(GuiGraphics g, int x, int y, float t) {
        String s = texto.toString();
        List<int[]> linhas = Pergaminho.quebrar(font, s);
        if (s.isEmpty() && fase == Fase.ESCREVENDO) {
            g.drawString(font, "Escreva aqui...", x + 20, y + 34, 0x808A6A44, false);
        }
        // a tinta se apaga quando a folha sai
        int alfa = (int) (255 * Mth.clamp(1.0F - (t - FOLHA_SAI) / 8.0F, 0.0F, 1.0F));
        if (alfa < 8) return;
        float runas = fase == Fase.ENVIANDO ? Mth.clamp(t / RUNAS_FIM, 0.0F, 1.0F) : 0.0F;
        for (int i = 0; i < linhas.size() && i < Pergaminho.MAXIMO_LINHAS; i++) {
            int[] l = linhas.get(i);
            int lx = Pergaminho.linhaX(x, i);
            int ly = Pergaminho.linhaY(y, i);
            String linha = s.substring(l[0], l[1]);
            int corte = (int) (linha.length() * runas);   // da esquerda para a direita vira runa, em ouro
            String mudou = linha.substring(0, corte);
            if (!mudou.isEmpty()) {
                g.drawString(font, Component.literal(mudou.toLowerCase()).withStyle(RUNAS), lx, ly,
                        alfa << 24 | 0xB07A10, false);
            }
            g.drawString(font, linha.substring(corte), lx + font.width(mudou), ly, alfa << 24 | (Pergaminho.TINTA & 0xFFFFFF),
                    false);
        }
        if (fase == Fase.ESCREVENDO && tempo / 6 % 2 == 0) {
            int[] atual = linhaDoCursor(linhas);
            if (atual[0] < Pergaminho.MAXIMO_LINHAS) {
                int cx = Pergaminho.linhaX(x, atual[0]) + font.width(s.substring(atual[1], Math.min(cursor, atual[2])));
                int cy = Pergaminho.linhaY(y, atual[0]);
                g.fill(cx, cy - 1, cx + 1, cy + 9, Pergaminho.TINTA);
            }
        }
    }

    private void desenharRodape(GuiGraphics g, int x, int y, int mx, int my, float parcial) {
        g.drawString(font, texto.length() + "/" + CartaPayloads.MAXIMO, x + 20, y + 170, Pergaminho.TINTA_FRACA, false);
        boolean em = fase == Fase.ESCREVENDO && sobreSelo(mx, my);
        float pulsa = em ? 1.14F : 1.0F + Mth.sin((tempo + parcial) * 0.12F) * 0.03F;
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(x + 262.0F, y + 166.0F, 0.0F);
        pose.scale(pulsa, pulsa, 1.0F);
        Pergaminho.selo(g, -16, -16);
        pose.popPose();
        String rotulo = fase == Fase.ESPERANDO ? "Lacrando..." : "Enviar";
        g.drawString(font, rotulo, x + 244 - font.width(rotulo), y + 162, em ? 0xFF9A2A1A : 0xFF6A2A1A, false);
        if (!erro.isEmpty()) {
            g.drawCenteredString(font, erro, width / 2, y + Pergaminho.ALTURA + 6, 0xFFFF7A6A);
        }
    }

    private void desenharEnvio(GuiGraphics g, int x, int y, float t) {
        PoseStack pose = g.pose();
        float meioX = width / 2.0F;
        // 1) a folha se solta do meio do livro e cresce um pouco; 2) dobra-se ate virar a carta
        if (t > FOLHA_SAI - 8 && t < DOBRA_FIM) {
            float nasce = Mth.clamp((t - (FOLHA_SAI - 8)) / 8.0F, 0.0F, 1.0F);
            float dobra = Mth.clamp((t - FOLHA_SAI) / (DOBRA_FIM - FOLHA_SAI), 0.0F, 1.0F);
            dobra = dobra * dobra * (3.0F - 2.0F * dobra);
            float largura = Mth.lerp(dobra, 116.0F, 72.0F) * (0.6F + 0.4F * nasce);
            float altura = Mth.lerp(dobra, 150.0F, 48.0F) * (0.6F + 0.4F * nasce);
            int alfa = (int) (255 * nasce);
            pose.pushPose();
            pose.translate(meioX, y + 94.0F - 8.0F * nasce, 200.0F);
            pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(dobra * Mth.PI) * -6.0F));
            int l = (int) (largura / 2);
            int a = (int) (altura / 2);
            g.fill(-l + 4, -a + 6, l + 4, a + 6, (alfa / 3) << 24);                  // sombra
            g.fill(-l, -a, l, a, alfa << 24 | 0xF1DFB4);
            g.renderOutline(-l, -a, l * 2, a * 2, alfa << 24 | 0xA8854E);
            for (int i = 0; i < a * 2 / 11 - 1; i++) {                               // runas na folha
                String risco = "lorem ipsum dolor".substring(i % 4, 17 - i % 3);
                Component runas = Component.literal(risco).withStyle(RUNAS);
                if (font.width(runas) < l * 2 - 8 && alfa > 8) {
                    g.drawString(font, runas, -l + 6, -a + 8 + i * 11, (int) (alfa * (1 - dobra)) << 24 | 0x9A6A12, false);
                }
            }
            if (dobra > 0.5F) {                                                      // as abas fechando
                int dentro = (int) ((dobra - 0.5F) * 2 * a);
                for (int i = 0; i <= l; i += 2) {
                    int alto = dentro * (l - i) / Math.max(1, l);
                    g.fill(-i - 1, -a, -i + 1, -a + alto, alfa << 24 | 0xE0C78F);
                    g.fill(i - 1, -a, i + 1, -a + alto, alfa << 24 | 0xE0C78F);
                }
            }
            pose.popPose();
        }
        // 3) lacrada, ela sobe
        if (portatil() && t >= DOBRA_FIM && t < VOO_FIM) {
            desenharQueima(g, t);
        } else if (t >= DOBRA_FIM && t < VOO_FIM) {
            float[] p = voo(t);
            float carimbo = Mth.clamp((t - DOBRA_FIM) / 5.0F, 0.0F, 1.0F);
            float escala = p[2] * (1.0F + (1.0F - carimbo) * 0.25F);
            pose.pushPose();
            pose.translate(p[0], p[1], 200.0F);
            pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin((t - DOBRA_FIM) * 0.28F) * 12.0F));
            pose.scale(escala, escala, 1.0F);
            Pergaminho.envelope(g, -36, -24);
            pose.popPose();
        }
        // 4) a confirmacao
        if (t >= VOO_FIM) {
            float surge = Mth.clamp((t - VOO_FIM) / 8.0F, 0.0F, 1.0F);
            float some = Mth.clamp((FIM - t) / 8.0F, 0.0F, 1.0F);
            int alfa = (int) (255 * surge * some);
            if (alfa > 8) {
                String frase = "Sua carta chegou aos Guardiões";
                float escala = 1.0F + 0.35F * surge;
                pose.pushPose();
                pose.translate(meioX, y + 90.0F, 300.0F);
                pose.scale(escala, escala, 1.0F);
                g.fill(-font.width(frase) / 2 - 8, -5, font.width(frase) / 2 + 8, 14, (alfa * 3 / 4) << 24 | 0x140A1E);
                g.drawString(font, frase, -font.width(frase) / 2, 1, alfa << 24 | 0xFFE39A, true);
                pose.popPose();
            }
        }
    }
}
