package br.csmp.core.guia;

import br.csmp.core.guia.GuiaConteudo.Capitulo;
import br.csmp.core.guia.GuiaPaginas.Alvo;
import br.csmp.core.guia.GuiaPaginas.Contexto;
import br.csmp.core.guia.GuiaPaginas.Elemento;
import br.csmp.core.guia.GuiaPaginas.Livro;
import br.csmp.core.guia.GuiaPaginas.Pagina;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * O Guia do CSMP: um livro de couro que voa do canto da tela, abre a capa, vira as paginas e, ao fechar, volta a ser
 * o livrinho do canto. Marcadores do lado direito levam aos capitulos; palavras sublinhadas levam a outras paginas
 * ou abrem a ficha do item, com a receita desenhada no proprio livro.
 */
public class TelaGuia extends Screen {
    public static final ResourceLocation LIVRO = ResourceLocation.fromNamespaceAndPath("csmp", "textures/gui/guia/livro.png");
    public static final ResourceLocation CAPA = ResourceLocation.fromNamespaceAndPath("csmp", "textures/gui/guia/capa.png");
    public static final ResourceLocation ELEMENTOS = ResourceLocation.fromNamespaceAndPath("csmp", "textures/gui/guia/elementos.png");

    static final int W = 376;
    static final int H = 232;
    static final int ESP = 188;
    private static final int ABAS = 26;
    private static final long ABRE_MS = 760;
    private static final long FECHA_MS = 640;
    private static final long VIRA_MS = 330;

    private enum Fase { ABRINDO, ABERTO, FECHANDO }

    private static boolean seloNovo;

    private final List<Capitulo> caps;
    private final Map<String, Livro> livros = new HashMap<>();
    private int cap;
    private int esp;

    private Fase fase = Fase.ABRINDO;
    private long faseInicio = Util.getMillis();
    private final long criado = Util.getMillis();
    private final float origemX;
    private final float origemY;

    private boolean virando;
    private long viraInicio;
    private int viraDir;
    private Livro viraLivro;
    private int viraEsp;

    private ItemStack ficha = ItemStack.EMPTY;
    private List<GuiaReceitas.Receita> fichaReceitas = List.of();
    private int fichaIdx;
    private final Deque<ItemStack> fichaVoltar = new ArrayDeque<>();

    private final List<Alvo> alvos = new ArrayList<>();
    static final String TUTORIAL = "tutorial";
    private float escala = 1.0F;
    /** Tela que estava aberta antes (ex.: o menu principal); o guia volta para ela ao fechar. */
    Screen atras;
    private int bx;
    private int by;

    public TelaGuia(String capituloId, String ancora, int espalho, float origemX, float origemY, boolean novo) {
        super(Component.literal("Guia do CSMP"));
        GuiaConteudo.carregar();
        this.caps = GuiaConteudo.capitulos();
        this.origemX = origemX;
        this.origemY = origemY;
        seloNovo = novo;
        this.cap = Math.max(0, indice(capituloId));
        this.esp = Math.max(0, espalho);
        if (ancora != null) {
            Integer p = livro(cap).ancoras().get(ancora);
            if (p != null) this.esp = p / 2;
        }
        this.esp = Math.min(this.esp, espalhos(cap) - 1);
        tocar(SoundEvents.BOOK_PAGE_TURN, 0.8F, 1.0F);
        tocar(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.2F, 0.6F);
    }

    static boolean mostrarSeloNovo() {
        return seloNovo;
    }

    public String capituloAtual() {
        return caps.isEmpty() ? GuiaConteudo.NOVIDADES : caps.get(cap).id;
    }

    public int espalhoAtual() {
        return esp;
    }

    private int indice(String id) {
        if (id == null) return 0;
        for (int i = 0; i < caps.size(); i++) if (caps.get(i).id.equals(id)) return i;
        return 0;
    }

    private Livro livro(int i) {
        Capitulo c = caps.get(i);
        return livros.computeIfAbsent(c.id, k -> GuiaPaginas.paginar(c, font != null ? font : Minecraft.getInstance().font));
    }

    private int espalhos(int i) {
        return Math.max(1, (livro(i).paginas().size() + 1) / 2);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        escala = Math.min(1.0F, Math.min((width - 8) / (float) (W + ABAS), (height - 10) / (float) (H + 8)));
        bx = (width - W - ABAS + 8) / 2;
        by = (height - H) / 2;
    }

    // ------------------------------------------------------------------ coordenadas

    private float vx(double mx) {
        return (float) ((mx - width / 2.0) / escala + width / 2.0);
    }

    private float vy(double my) {
        return (float) ((my - height / 2.0) / escala + height / 2.0);
    }

    private static float suave(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float saida(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        float c1 = 1.4F;
        float c3 = c1 + 1.0F;
        return 1.0F + c3 * (float) Math.pow(t - 1.0F, 3) + c1 * (float) Math.pow(t - 1.0F, 2);
    }

    private float tempo() {
        return (Util.getMillis() - criado) / 50.0F;
    }

    // ------------------------------------------------------------------ desenho

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        // No menu principal nao ha mundo atras: usa o fundo de menu do jogo
        if (minecraft != null && minecraft.level == null) super.renderBackground(g, mx, my, pt);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        long agora = Util.getMillis();
        float fundo = switch (fase) {
            case ABRINDO -> suave((agora - faseInicio) / (float) ABRE_MS * 1.6F);
            case ABERTO -> 1.0F;
            case FECHANDO -> 1.0F - suave((agora - faseInicio) / (float) FECHA_MS);
        };
        int a = (int) (fundo * 150);
        g.fillGradient(0, 0, width, height, (a << 24) | 0x0A0606, ((int) (a * 1.2F) << 24) | 0x140A06);

        int mx = (int) vx(mouseX);
        int my = (int) vy(mouseY);
        alvos.clear();
        g.pose().pushPose();
        g.pose().translate(width / 2.0F, height / 2.0F, 0);
        g.pose().scale(escala, escala, 1.0F);
        g.pose().translate(-width / 2.0F, -height / 2.0F, 0);

        switch (fase) {
            case ABRINDO -> desenharAbrindo(g, agora, mx, my);
            case ABERTO -> desenharAberto(g, agora, mx, my);
            case FECHANDO -> desenharFechando(g, agora, mx, my);
        }
        g.pose().popPose();

        if (fase == Fase.ABERTO && !virando) dicas(g, mouseX, mouseY, mx, my);
    }

    private void desenharAbrindo(GuiGraphics g, long agora, int mx, int my) {
        float p = (agora - faseInicio) / (float) ABRE_MS;
        if (p >= 1.0F) {
            fase = Fase.ABERTO;
            faseInicio = agora;
            desenharAberto(g, agora, mx, my);
            return;
        }
        float voo = 0.42F;
        if (p < voo) {
            capaVoando(g, saida(p / voo), true);
            return;
        }
        float ang = suave((p - voo) / (1.0F - voo)) * (float) Math.PI;
        livroComCapa(g, ang, mx, my, (p - voo) / (1.0F - voo));
    }

    private void desenharFechando(GuiGraphics g, long agora, int mx, int my) {
        float p = (agora - faseInicio) / (float) FECHA_MS;
        if (p >= 1.0F) {
            Minecraft.getInstance().setScreen(atras);
            return;
        }
        float fecha = 0.5F;
        if (p < fecha) {
            float ang = (1.0F - suave(p / fecha)) * (float) Math.PI;
            livroComCapa(g, ang, mx, my, 1.0F - p / fecha);
            return;
        }
        capaVoando(g, 1.0F - suave((p - fecha) / (1.0F - fecha)), false);
    }

    /** A capa fechada indo (ou voltando) do livrinho do canto ate o lugar do livro. t: 0 = no canto, 1 = no lugar. */
    private void capaVoando(GuiGraphics g, float t, boolean chegando) {
        float ox = vx(origemX);
        float oy = vy(origemY);
        float fx = bx + ESP + ESP / 2.0F;
        float fy = by + H / 2.0F;
        float cx = Mth.lerp(t, ox, fx);
        float cy = Mth.lerp(t, oy, fy) - (float) Math.sin(t * Math.PI) * 30.0F;
        float s = Mth.lerp(t, 0.09F, 1.0F);
        float giro = (1.0F - t) * (chegando ? -18.0F : 14.0F);
        float alfa = Mth.clamp(t * 3.0F, 0.0F, 1.0F);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(giro));
        g.pose().scale(s, s, 1.0F);
        g.pose().translate(-ESP / 2.0F, -H / 2.0F, 0);
        // sombra
        g.fill(6, 8, ESP + 6, H + 8, ((int) (alfa * 90) << 24));
        g.setColor(1.0F, 1.0F, 1.0F, alfa);
        capa(g, 0, 0);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        g.pose().popPose();
    }

    private void capa(GuiGraphics g, int x, int y) {
        g.blit(CAPA, x, y, 0, 0, ESP, H, 256, 256);
        int cx = x + ESP / 2 + 4;
        g.pose().pushPose();
        g.pose().translate(cx, y + 151, 0);
        g.pose().scale(2.0F, 2.0F, 1.0F);
        Component csmp = Component.literal("CSMP").withStyle(s -> s.withBold(true));
        g.drawString(font, csmp, -font.width(csmp) / 2 + 1, 1, 0xFF3A1010, false);
        g.drawString(font, csmp, -font.width(csmp) / 2, 0, 0xFFE8C77A, false);
        g.pose().popPose();
        Component sub = Component.literal("GUIA DO SOBREVIVENTE");
        g.drawString(font, sub, cx - font.width(sub) / 2, y + 173, 0xFFC9A04A, false);
    }

    /** Livro abrindo ou fechando: ang 0 = capa fechada sobre a pagina direita, PI = livro aberto. */
    private void livroComCapa(GuiGraphics g, float ang, int mx, int my, float abas) {
        desenharAbas(g, mx, my, Mth.clamp(abas, 0.0F, 1.0F), false);
        Livro l = livro(cap);
        // metade direita: couro + pagina
        g.blit(LIVRO, bx + ESP, by, ESP, 0, ESP, H, 512, 256);
        iconesDasAbas(g, mx, my, Mth.clamp(abas, 0.0F, 1.0F), false);
        pagina(g, l, esp * 2 + 1, false, false, mx, my);
        float c = (float) Math.cos(ang);
        if (c > 0.0F) {
            // sombra que a capa faz ao levantar
            g.fill(bx + ESP, by, bx + W, by + H, ((int) ((1.0F - c) * 70) << 24));
            g.pose().pushPose();
            g.pose().translate(0, 0, 250);
            escalaX(g, bx + ESP, c);
            capa(g, bx + ESP, by);
            g.fill(bx + ESP, by, bx + W, by + H, ((int) ((1.0F - c) * 120) << 24));
            g.pose().popPose();
        } else {
            g.pose().pushPose();
            g.pose().translate(0, 0, 250);
            escalaX(g, bx + ESP, -c);
            g.blit(LIVRO, bx, by, 0, 0, ESP, H, 512, 256);
            pagina(g, l, esp * 2, true, false, mx, my);
            g.fill(bx, by, bx + ESP, by + H, ((int) ((1.0F + c) * 120) << 24));
            g.pose().popPose();
        }
    }

    private static void escalaX(GuiGraphics g, float eixo, float f) {
        g.pose().translate(eixo, 0, 0);
        g.pose().scale(Math.max(0.0001F, f), 1.0F, 1.0F);
        g.pose().translate(-eixo, 0, 0);
    }

    private void desenharAberto(GuiGraphics g, long agora, int mx, int my) {
        boolean interativo = !virando && ficha.isEmpty();
        desenharAbas(g, mx, my, 1.0F, interativo);
        g.blit(LIVRO, bx, by, 0, 0, W, H, 512, 256);
        iconesDasAbas(g, mx, my, 1.0F, interativo);

        if (virando) {
            float p = (agora - viraInicio) / (float) VIRA_MS;
            if (p >= 1.0F) {
                virando = false;
            } else {
                virar(g, suave(p), mx, my);
                return;
            }
        }
        Livro l = livro(cap);
        pagina(g, l, esp * 2, true, interativo, mx, my);
        pagina(g, l, esp * 2 + 1, false, interativo, mx, my);
        botoes(g, mx, my, interativo);
        if (!ficha.isEmpty()) desenharFicha(g, mx, my);
    }

    private void virar(GuiGraphics g, float p, int mx, int my) {
        Livro novo = livro(cap);
        Livro velho = viraLivro;
        int baseEsq;
        int baseDir;
        Livro lEsq;
        Livro lDir;
        if (viraDir > 0) {
            lEsq = velho;
            baseEsq = viraEsp * 2;
            lDir = novo;
            baseDir = esp * 2 + 1;
        } else {
            lEsq = novo;
            baseEsq = esp * 2;
            lDir = velho;
            baseDir = viraEsp * 2 + 1;
        }
        pagina(g, lEsq, baseEsq, true, false, mx, my);
        pagina(g, lDir, baseDir, false, false, mx, my);
        float c = (float) Math.cos(p * Math.PI);
        boolean primeiraMetade = c > 0.0F;
        float f = Math.abs(c);
        // a folha que vira
        Livro lf;
        int pf;
        boolean esquerda;
        if (viraDir > 0) {
            lf = primeiraMetade ? velho : novo;
            pf = primeiraMetade ? viraEsp * 2 + 1 : esp * 2;
            esquerda = !primeiraMetade;
        } else {
            lf = primeiraMetade ? velho : novo;
            pf = primeiraMetade ? viraEsp * 2 : esp * 2 + 1;
            esquerda = primeiraMetade;
        }
        // sombra projetada na pagina de baixo
        int sombra = (int) (Math.sin(p * Math.PI) * 60);
        if (esquerda) g.fill(bx + 10, by + 6, bx + ESP, by + H - 10, sombra << 24);
        else g.fill(bx + ESP, by + 6, bx + W - 10, by + H - 10, sombra << 24);
        g.pose().pushPose();
        g.pose().translate(0, 0, 250);
        escalaX(g, bx + ESP, f);
        pagina(g, lf, pf, esquerda, false, mx, my);
        int escuro = (int) ((1.0F - f) * 110);
        if (esquerda) g.fill(bx + 10, by + 6, bx + ESP, by + H - 10, escuro << 24);
        else g.fill(bx + ESP, by + 6, bx + W - 10, by + H - 10, escuro << 24);
        g.pose().popPose();
    }

    /** Fundo + cabecalho + conteudo + numero de uma pagina. */
    private void pagina(GuiGraphics g, Livro l, int indice, boolean esquerda, boolean interativo, int mx, int my) {
        int px = esquerda ? bx + 10 : bx + ESP;
        g.blit(LIVRO, px, by + 6, esquerda ? 10 : ESP, 6, ESP - 10 + (esquerda ? 0 : 0), H - 16, 512, 256);
        int cx = esquerda ? bx + 22 : bx + ESP + 14;
        if (indice >= l.paginas().size()) {
            // pagina em branco: so um enfeite
            g.blit(ELEMENTOS, cx + (GuiaPaginas.LARGURA - 120) / 2, by + H / 2 - 3, 0, 90, 120, 7, 256, 256);
            return;
        }
        Pagina pg = l.paginas().get(indice);
        String cab = esquerda ? caps.get(capDe(l)).titulo : pg.secao;
        if (cab != null && !cab.isEmpty()) {
            String cabTxt = font.plainSubstrByWidth(cab.toUpperCase(java.util.Locale.ROOT), GuiaPaginas.LARGURA - 20);
            g.drawString(font, cabTxt, cx + (GuiaPaginas.LARGURA - font.width(cabTxt)) / 2, by + 11, 0xFFA08664, false);
        }
        Contexto c = new Contexto(mx, my, tempo(), interativo, alvos, linkSobMouse(mx, my));
        for (Elemento e : pg.elementos) {
            e.desenhar(g, font, cx, by + 24 + e.y, c);
        }
        String num = "· " + (indice + 1) + " ·";
        g.drawString(font, num, cx + (GuiaPaginas.LARGURA - font.width(num)) / 2, by + H - 22, 0xFFA08664, false);
    }

    private int capDe(Livro l) {
        for (int i = 0; i < caps.size(); i++) if (livros.get(caps.get(i).id) == l) return i;
        return cap;
    }

    /** O link sob o mouse no quadro anterior (para o sublinhado reagir). */
    private String linkSobMouse(int mx, int my) {
        for (Alvo a : ultimosAlvos) if (a.link() != null && a.dentro(mx, my)) return a.link();
        return null;
    }

    private List<Alvo> ultimosAlvos = List.of();

    private int passoAbas() {
        return Math.min(23, (H - 24) / Math.max(1, caps.size()));
    }

    /** As fitas dos marcadores: desenhadas antes do livro, saindo por baixo da capa. */
    private void desenharAbas(GuiGraphics g, int mx, int my, float t, boolean interativo) {
        int n = caps.size();
        for (int i = 0; i < n; i++) {
            Capitulo c = caps.get(i);
            int y = by + 12 + i * passoAbas();
            boolean ativa = i == cap;
            boolean sobre = interativo && mx >= bx + W && mx < bx + W + ABAS && my >= y && my < y + 20;
            int x = abaX(ativa, sobre, t);
            int cor = c.cor;
            float r = ((cor >> 16) & 255) / 255.0F;
            float gg = ((cor >> 8) & 255) / 255.0F;
            float b = (cor & 255) / 255.0F;
            float luz = ativa ? 1.15F : sobre ? 1.05F : 0.8F;
            g.setColor(Math.min(1.0F, r * luz), Math.min(1.0F, gg * luz), Math.min(1.0F, b * luz), 1.0F);
            g.blit(ELEMENTOS, x, y, 0, ativa ? 24 : 0, ativa ? 30 : 26, 20, 256, 256);
            g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (sobre) alvos.add(new Alvo("aba:" + i, null, bx + W, y, x + 30, y + 20));
        }
    }

    private int abaX(boolean ativa, boolean sobre, float t) {
        return bx + W - 26 + (int) ((ativa ? 26 : sobre ? 24 : 20) * t);
    }

    /** Os icones das abas, por cima da borda do livro. */
    private void iconesDasAbas(GuiGraphics g, int mx, int my, float t, boolean interativo) {
        for (int i = 0; i < caps.size(); i++) {
            Capitulo c = caps.get(i);
            int y = by + 12 + i * passoAbas();
            boolean ativa = i == cap;
            boolean sobre = interativo && mx >= bx + W && mx < bx + W + ABAS && my >= y && my < y + 20;
            int x = abaX(ativa, sobre, t);
            ItemStack icone = GuiaPaginas.item(c.icone.toString());
            if (!icone.isEmpty() && x + 6 > bx + W - 8) g.renderItem(icone, x + 7, y + 2);
            if (c.id.equals(GuiaConteudo.NOVIDADES) && seloNovo) {
                float pulso = (float) (Math.sin(tempo() * 0.25F) * 0.5F + 0.5F);
                g.fill(x + 20, y + 2, x + 23, y + 5, ((int) (120 + pulso * 135) << 24) | 0xFF3B30);
            }
        }
    }

    private void botoes(GuiGraphics g, int mx, int my, boolean interativo) {
        // fechar (selo de cera)
        int xx = bx + W - 13;
        int xy = by - 5;
        boolean sobreX = interativo && mx >= xx && mx < xx + 16 && my >= xy && my < xy + 16;
        g.blit(ELEMENTOS, xx, xy, 60, sobreX ? 18 : 0, 16, 16, 256, 256);
        alvos.add(new Alvo("fechar", null, xx, xy, xx + 16, xy + 16));
        // sumario
        if (!(TUTORIAL.equals(caps.get(cap).id) && esp == 0)) {
            int hx = bx + 16;
            int hy = by + 9;
            boolean sobreH = interativo && mx >= hx && mx < hx + 14 && my >= hy && my < hy + 14;
            g.blit(ELEMENTOS, hx, hy, 80, sobreH ? 16 : 0, 14, 14, 256, 256);
            alvos.add(new Alvo("sumario", null, hx, hy, hx + 14, hy + 14));
        }
        // setas
        if (temAnterior()) {
            int ax = bx + 20;
            int ay = by + H - 25;
            boolean s = interativo && mx >= ax && mx < ax + 18 && my >= ay && my < ay + 12;
            g.pose().pushPose();
            g.pose().translate(ax + 18, ay, 0);
            g.pose().scale(-1.0F, 1.0F, 1.0F);
            g.blit(ELEMENTOS, 0, 0, 40, s ? 14 : 0, 18, 12, 256, 256);
            g.pose().popPose();
            alvos.add(new Alvo("anterior", null, ax, ay, ax + 18, ay + 12));
        }
        if (temProxima()) {
            int ax = bx + W - 38;
            int ay = by + H - 25;
            boolean s = interativo && mx >= ax && mx < ax + 18 && my >= ay && my < ay + 12;
            g.blit(ELEMENTOS, ax, ay, 40, s ? 14 : 0, 18, 12, 256, 256);
            alvos.add(new Alvo("proxima", null, ax, ay, ax + 18, ay + 12));
        }
        ultimosAlvos = new ArrayList<>(alvos);
    }

    private boolean temAnterior() {
        return esp > 0 || cap > 0;
    }

    private boolean temProxima() {
        return esp < espalhos(cap) - 1 || cap < caps.size() - 1;
    }

    // ------------------------------------------------------------------ ficha do item

    private static final int FW = 236;
    private static final int FH = 156;

    private void desenharFicha(GuiGraphics g, int mx, int my) {
        // por cima dos itens das paginas (que sao desenhados mais "perto" da tela)
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        desenharFichaDentro(g, mx, my);
        g.pose().popPose();
    }

    private void desenharFichaDentro(GuiGraphics g, int mx, int my) {
        g.fill(bx + 4, by + 2, bx + W - 4, by + H - 4, 0x99100808);
        int x = bx + (W - FW) / 2;
        int y = by + (H - FH) / 2;
        g.fill(x - 3, y - 3, x + FW + 3, y + FH + 3, 0xFF3A1414);
        g.fill(x - 1, y - 1, x + FW + 1, y + FH + 1, 0xFFC9A04A);
        g.fill(x, y, x + FW, y + FH, 0xFFF0E4C8);
        g.fill(x, y, x + FW, y + 40, 0xFFE6D5AE);
        g.fill(x, y + 40, x + FW, y + 41, 0xFFC9A04A);
        // item grande
        g.pose().pushPose();
        g.pose().translate(x + 8, y + 4, 0);
        g.pose().scale(2.0F, 2.0F, 1.0F);
        g.renderItem(ficha, 0, 0);
        g.pose().popPose();
        Component nome = ficha.getHoverName().copy().withStyle(s -> s.withBold(true));
        g.drawString(font, font.substrByWidth(nome, FW - 70).getString(), x + 46, y + 10, 0xFF3B2A1C, false);
        g.drawString(font, GuiaReceitas.nomeDoMod(ficha).getString(), x + 46, y + 22, 0xFF8C7558, false);

        Contexto c = new Contexto(mx, my, tempo(), true, alvos, null);
        if (fichaReceitas.isEmpty()) {
            List<net.minecraft.util.FormattedCharSequence> linhas = font.split(Component.literal(
                    "Este item não tem receita de criação. Ele é encontrado no mundo, cai de criaturas, vem de baús "
                            + "ou de uma máquina."), FW - 24);
            int ly = y + 60;
            for (var l : linhas) {
                g.drawString(font, l, x + 12, ly, 0xFF5A4630, false);
                ly += 10;
            }
        } else {
            GuiaReceitas.Receita r = fichaReceitas.get(fichaIdx);
            Component tipo = Component.literal(r.nome());
            g.drawString(font, tipo, x + (FW - font.width(tipo)) / 2, y + 47, 0xFF8C7558, false);
            GuiaReceitas.desenhar(g, font, r, x + (FW - GuiaReceitas.LARGURA) / 2, y + 60, c);
            if (fichaReceitas.size() > 1) {
                String pag = (fichaIdx + 1) + " / " + fichaReceitas.size();
                int py = y + FH - 18;
                int pw = font.width(pag);
                g.drawString(font, pag, x + (FW - pw) / 2, py + 2, 0xFF6E5A42, false);
                botaoSeta(g, x + FW / 2 - pw / 2 - 24, py, false, mx, my, "ficha_ant");
                botaoSeta(g, x + FW / 2 + pw / 2 + 6, py, true, mx, my, "ficha_prox");
            }
        }
        // botoes: fechar, voltar, JEI
        int xx = x + FW - 12;
        int xy = y - 6;
        boolean sobreX = mx >= xx && mx < xx + 16 && my >= xy && my < xy + 16;
        g.blit(ELEMENTOS, xx, xy, 60, sobreX ? 18 : 0, 16, 16, 256, 256);
        alvos.add(new Alvo("ficha_fechar", null, xx, xy, xx + 16, xy + 16));
        if (!fichaVoltar.isEmpty()) botaoTexto(g, x + 6, y + FH - 18, "‹ Voltar", mx, my, "ficha_voltar");
        if (ModList.get().isLoaded("jei")) {
            String jei = "Ver no JEI";
            botaoTexto(g, x + FW - font.width(jei) - 16, y + FH - 18, jei, mx, my, "ficha_jei");
        }
        ultimosAlvos = new ArrayList<>(alvos);
    }

    private void botaoSeta(GuiGraphics g, int x, int y, boolean direita, int mx, int my, String id) {
        boolean s = mx >= x && mx < x + 18 && my >= y && my < y + 12;
        g.pose().pushPose();
        if (!direita) {
            g.pose().translate(x + 18, y, 0);
            g.pose().scale(-1.0F, 1.0F, 1.0F);
            g.blit(ELEMENTOS, 0, 0, 40, s ? 14 : 0, 18, 12, 256, 256);
        } else {
            g.blit(ELEMENTOS, x, y, 40, s ? 14 : 0, 18, 12, 256, 256);
        }
        g.pose().popPose();
        alvos.add(new Alvo(id, null, x, y, x + 18, y + 12));
    }

    private void botaoTexto(GuiGraphics g, int x, int y, String texto, int mx, int my, String id) {
        int w = font.width(texto) + 10;
        boolean s = mx >= x && mx < x + w && my >= y && my < y + 13;
        g.fill(x, y, x + w, y + 13, s ? 0xFFC9A04A : 0xFF8A6A30);
        g.fill(x + 1, y + 1, x + w - 1, y + 12, s ? 0xFFF6E4B4 : 0xFFE8D6AE);
        g.drawString(font, texto, x + 5, y + 3, 0xFF3B2A1C, false);
        alvos.add(new Alvo(id, null, x, y, x + w, y + 13));
    }

    private void abrirFicha(ItemStack s, boolean guardarAtual) {
        if (s == null || s.isEmpty()) return;
        if (guardarAtual && !ficha.isEmpty()) fichaVoltar.push(ficha);
        ficha = s.copyWithCount(1);
        fichaReceitas = GuiaReceitas.de(ficha);
        fichaIdx = 0;
        tocar(SoundEvents.BOOK_PAGE_TURN, 1.4F, 0.5F);
    }

    private void fecharFicha() {
        ficha = ItemStack.EMPTY;
        fichaVoltar.clear();
        tocar(SoundEvents.BOOK_PUT, 1.2F, 0.4F);
    }

    // ------------------------------------------------------------------ dicas do mouse

    private void dicas(GuiGraphics g, int mouseX, int mouseY, int mx, int my) {
        for (Alvo a : alvos) {
            if (!a.dentro(mx, my)) continue;
            if (a.item() != null && !a.item().isEmpty()) {
                List<Component> linhas = new ArrayList<>(getTooltipFromItem(Minecraft.getInstance(), a.item()));
                linhas.add(Component.literal("Clique para ver como se faz").withStyle(s -> s.withColor(0x7FD4C8).withItalic(true)));
                g.renderComponentTooltip(font, linhas, mouseX, mouseY);
                return;
            }
            String l = a.link();
            if (l == null) continue;
            if (l.startsWith("aba:")) {
                Capitulo c = caps.get(Integer.parseInt(l.substring(4)));
                List<Component> linhas = new ArrayList<>();
                linhas.add(Component.literal(c.titulo).withStyle(s -> s.withBold(true)));
                if (!c.descricao.isEmpty()) {
                    linhas.add(Component.literal(c.descricao).withStyle(s -> s.withColor(0xB8A88A)));
                }
                g.renderComponentTooltip(font, linhas, mouseX, mouseY);
                return;
            }
            String dica = switch (l) {
                case "fechar" -> "Fechar o guia (ele fica no livrinho do canto)";
                case "sumario" -> "Início do tutorial";
                case "anterior" -> "Página anterior";
                case "proxima" -> "Próxima página";
                case "ficha_jei" -> "Todas as receitas e usos no JEI";
                default -> l.startsWith("pagina:") ? "Ir para: " + destino(l) : null;
            };
            if (dica != null) {
                g.renderTooltip(font, Component.literal(dica), mouseX, mouseY);
                return;
            }
        }
    }

    private String destino(String link) {
        String alvo = link.substring(7);
        String id = alvo.contains("#") ? alvo.substring(0, alvo.indexOf('#')) : alvo;
        Capitulo c = GuiaConteudo.capitulo(id);
        return c == null ? alvo : c.titulo;
    }

    // ------------------------------------------------------------------ entrada

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int botao) {
        if (fase != Fase.ABERTO || virando) return true;
        float mx = vx(mouseX);
        float my = vy(mouseY);
        if (!ficha.isEmpty()) {
            for (Alvo a : ultimosAlvos) {
                if (!a.dentro(mx, my)) continue;
                if (a.item() != null && !a.item().isEmpty()) {
                    if (!ItemStack.isSameItem(a.item(), ficha)) abrirFicha(a.item(), true);
                    return true;
                }
                if (a.link() == null) continue;
                switch (a.link()) {
                    case "ficha_fechar" -> fecharFicha();
                    case "ficha_voltar" -> {
                        ItemStack v = fichaVoltar.pop();
                        abrirFicha(v, false);
                    }
                    case "ficha_ant" -> {
                        fichaIdx = (fichaIdx - 1 + fichaReceitas.size()) % fichaReceitas.size();
                        tocar(SoundEvents.UI_BUTTON_CLICK.value(), 1.4F, 0.3F);
                    }
                    case "ficha_prox" -> {
                        fichaIdx = (fichaIdx + 1) % fichaReceitas.size();
                        tocar(SoundEvents.UI_BUTTON_CLICK.value(), 1.4F, 0.3F);
                    }
                    case "ficha_jei" -> {
                        if (GuiaJei.mostrar(ficha)) tocar(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.3F);
                    }
                    default -> { }
                }
                return true;
            }
            int x = bx + (W - FW) / 2;
            int y = by + (H - FH) / 2;
            if (mx < x - 3 || mx > x + FW + 3 || my < y - 3 || my > y + FH + 3) fecharFicha();
            return true;
        }
        for (Alvo a : ultimosAlvos) {
            if (!a.dentro(mx, my)) continue;
            if (a.item() != null && !a.item().isEmpty()) {
                abrirFicha(a.item(), false);
                return true;
            }
            String l = a.link();
            if (l == null) continue;
            if (l.startsWith("aba:")) {
                irPara(Integer.parseInt(l.substring(4)), 0);
            } else if (l.startsWith("pagina:")) {
                String alvo = l.substring(7);
                String id = alvo.contains("#") ? alvo.substring(0, alvo.indexOf('#')) : alvo;
                String anc = alvo.contains("#") ? alvo.substring(alvo.indexOf('#') + 1) : null;
                int i = id.isEmpty() ? cap : indiceSeExiste(id);
                if (i >= 0) {
                    Integer pag = anc == null ? Integer.valueOf(0) : livro(i).ancoras().get(anc);
                    irPara(i, pag == null ? 0 : pag / 2);
                }
            } else {
                switch (l) {
                    case "fechar" -> onClose();
                    case "sumario" -> {
                        int i = indiceSeExiste(TUTORIAL);
                        if (i >= 0) irPara(i, 0);
                    }
                    case "anterior" -> anterior();
                    case "proxima" -> proxima();
                    default -> { }
                }
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, botao);
    }

    private int indiceSeExiste(String id) {
        for (int i = 0; i < caps.size(); i++) if (caps.get(i).id.equals(id)) return i;
        return -1;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (fase != Fase.ABERTO || virando || !ficha.isEmpty()) return true;
        if (sy < 0) proxima();
        else if (sy > 0) anterior();
        return true;
    }

    @Override
    public boolean keyPressed(int tecla, int scan, int mods) {
        if (fase == Fase.ABERTO && !virando) {
            if (tecla == GLFW.GLFW_KEY_ESCAPE && !ficha.isEmpty()) {
                fecharFicha();
                return true;
            }
            if (ficha.isEmpty()) {
                if (tecla == GLFW.GLFW_KEY_RIGHT || tecla == GLFW.GLFW_KEY_D || tecla == GLFW.GLFW_KEY_PAGE_DOWN) {
                    proxima();
                    return true;
                }
                if (tecla == GLFW.GLFW_KEY_LEFT || tecla == GLFW.GLFW_KEY_A || tecla == GLFW.GLFW_KEY_PAGE_UP) {
                    anterior();
                    return true;
                }
            }
            if (GuiaCliente.TECLA.matches(tecla, scan)) {
                onClose();
                return true;
            }
        }
        return super.keyPressed(tecla, scan, mods);
    }

    private void proxima() {
        if (esp < espalhos(cap) - 1) mudar(cap, esp + 1, 1);
        else if (cap < caps.size() - 1) mudar(cap + 1, 0, 1);
    }

    private void anterior() {
        if (esp > 0) mudar(cap, esp - 1, -1);
        else if (cap > 0) mudar(cap - 1, espalhos(cap - 1) - 1, -1);
    }

    private void irPara(int novoCap, int novoEsp) {
        novoEsp = Mth.clamp(novoEsp, 0, espalhos(novoCap) - 1);
        if (novoCap == cap && novoEsp == esp) return;
        int dir = novoCap != cap ? Integer.compare(novoCap, cap) : Integer.compare(novoEsp, esp);
        mudar(novoCap, novoEsp, dir);
    }

    private void mudar(int novoCap, int novoEsp, int dir) {
        viraLivro = livro(cap);
        viraEsp = esp;
        viraDir = dir == 0 ? 1 : dir;
        cap = novoCap;
        esp = novoEsp;
        virando = true;
        viraInicio = Util.getMillis();
        tocar(SoundEvents.BOOK_PAGE_TURN, 0.9F + (float) Math.random() * 0.25F, 1.0F);
    }

    @Override
    public void onClose() {
        if (fase == Fase.FECHANDO) return;
        if (fase == Fase.ABRINDO) {
            Minecraft.getInstance().setScreen(atras);
            return;
        }
        fase = Fase.FECHANDO;
        faseInicio = Util.getMillis();
        ficha = ItemStack.EMPTY;
        tocar(SoundEvents.BOOK_PUT, 0.9F, 0.9F);
    }

    @Override
    public void removed() {
        GuiaCliente.fechou(this);
        super.removed();
    }

    /** Usado so pelo teste automatico (GuiaCliente, com -Dcsmp.guia.teste). */
    void teste(String acao, String arg) {
        switch (acao) {
            case "proxima" -> proxima();
            case "anterior" -> anterior();
            case "capitulo" -> {
                String id = arg.contains("#") ? arg.substring(0, arg.indexOf('#')) : arg;
                int i = indiceSeExiste(id);
                if (i < 0) return;
                Integer pag = arg.contains("#") ? livro(i).ancoras().get(arg.substring(arg.indexOf('#') + 1)) : Integer.valueOf(0);
                irPara(i, pag == null ? 0 : pag / 2);
            }
            case "ficha" -> abrirFicha(GuiaPaginas.item(arg), false);
            case "fecharFicha" -> fecharFicha();
            case "fechar" -> onClose();
            default -> { }
        }
    }

    private static void tocar(SoundEvent som, float tom, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(som, tom, volume));
    }
}
