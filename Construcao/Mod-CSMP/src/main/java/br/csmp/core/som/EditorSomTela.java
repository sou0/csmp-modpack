package br.csmp.core.som;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/**
 * Editor do Emissor de Som (so OP). Fica no canto esquerdo e nao escurece o mundo, para dar para ver as esferas
 * enquanto edita. Tres colunas: a lista de pontos, o mapa visto de cima (arrasta os pontos e as bordas das esferas)
 * e as propriedades do ponto escolhido.
 */
public class EditorSomTela extends Screen {
    private static final int LARGURA = 446;
    private static final int ALTURA = 268;

    private static final int OURO = 0xFFE8B04B;
    private static final int OURO_ESCURO = 0xFF7A5C26;
    private static final int VERMELHO = 0xFFB0303A;
    private static final int TEXTO = 0xFFEDE6D6;
    private static final int APAGADO = 0xFF9A93A8;
    private static final int SOMBRA = 0xFF5E5868;
    private static final int VERDE = 0xFF7BC67B;
    private static final int CAIXA = 0xFF120A0E;
    private static final int BORDA = 0xFF3A2A30;

    private final BlockPos pos;
    private final List<SomPonto> pontos;
    private int selecionado;

    private int x0;
    private int y0;
    private final List<Controle> controles = new ArrayList<>();
    private Controle segurando;

    // mapa
    private int mapaX;
    private int mapaY;
    private static final int MAPA = 140;
    private float escala;
    private int arrastoMapa; // 0 nada, 1 ponto, 2 borda 0%, 3 borda 100%

    // envio
    private int proximoEnvio = 1;
    private final Map<Integer, String> enviando = new HashMap<>();
    private final Map<String, Double> duracoes = new HashMap<>();
    private boolean escolhendo;
    private String status = "";
    private int corStatus = APAGADO;
    private String dica = "";

    public EditorSomTela(BlockPos pos, List<SomPonto> pontos) {
        super(Component.literal("Emissor de Som"));
        this.pos = pos;
        this.pontos = pontos;
        this.selecionado = pontos.isEmpty() ? -1 : 0;
        ClientSom.edicaoPos = pos;
        ClientSom.edicaoPontos = pontos;
        ClientSom.edicaoSelecionado = selecionado;
        for (SomPonto p : pontos) {
            carregarDuracao(p.arquivo);
        }
        this.escala = escalaQueCabe();
    }

    private void carregarDuracao(String arquivo) {
        if (arquivo.isEmpty() || duracoes.containsKey(arquivo)) {
            return;
        }
        ClientSom.obter(arquivo).thenAccept(a -> Minecraft.getInstance().execute(() -> duracoes.put(arquivo, a.segundos())));
    }

    private SomPonto atual() {
        return selecionado >= 0 && selecionado < pontos.size() ? pontos.get(selecionado) : null;
    }

    private void selecionar(int i) {
        selecionado = i;
        ClientSom.edicaoSelecionado = i;
    }

    private int corDoPonto(int i) {
        return 0xFF000000 | ClientSom.CORES[i % ClientSom.CORES.length];
    }

    @Override
    protected void init() {
        x0 = this.width >= LARGURA + 24 ? 12 : (this.width - LARGURA) / 2;
        y0 = Math.max(4, (this.height - ALTURA) / 2);
        controles.clear();

        // coluna 1: pontos
        int lx = x0 + 8;
        int ly = y0 + 44 + SomPonto.MAX_PONTOS * 18 + 6;
        controles.add(new Botao(lx, ly, 36, 16, "+ Novo", this::novo, () -> pontos.size() < SomPonto.MAX_PONTOS));
        controles.add(new Botao(lx + 38, ly, 36, 16, "Duplicar", this::duplicar,
                () -> atual() != null && pontos.size() < SomPonto.MAX_PONTOS));
        controles.add(new Botao(lx + 76, ly, 36, 16, "Remover", this::remover, () -> atual() != null).perigo());

        // coluna 3: propriedades
        int px = x0 + LARGURA - 8 - 164;
        int py = y0 + 56;
        controles.add(new Botao(px, py, 164, 16, "Escolher arquivo de áudio…", this::escolherArquivo,
                () -> atual() != null && !escolhendo)
                .dica("Abre o explorador. Também dá para arrastar o arquivo para dentro da janela do jogo."));
        py += 24;
        controles.add(new Barra(px, py, "Volume", 0.0F, 1.0F, 0.01F, p -> p.volume, (p, v) -> p.volume = v,
                v -> Math.round(v * 100) + "%", "Volume máximo deste ponto."));
        py += 17;
        controles.add(new Barra(px, py, "Alcance", 1.0F, SomPonto.ALCANCE_MAX, 0.5F, p -> p.alcance, (p, v) -> p.alcance = v,
                v -> blocos(v), "A partir desta distância o som some (0%). No mapa, arraste a borda de fora."));
        py += 17;
        controles.add(new Barra(px, py, "Volume cheio até", 0.0F, 1.0F, 0.01F, p -> p.cheio, (p, v) -> p.cheio = v,
                v -> atual() == null ? "" : blocos(v * atual().alcance),
                "Até aqui o volume fica cheio; depois cai até sumir no alcance. No mapa, arraste a borda de dentro."));
        py += 17;
        controles.add(new Barra(px, py, "Velocidade", 0.5F, 2.0F, 0.05F, p -> p.velocidade, (p, v) -> p.velocidade = v,
                v -> String.format(Locale.ROOT, "%.2fx", v), "Mais rápido também fica mais agudo (0,5x a 2x)."));
        py += 17;
        controles.add(new Barra(px, py, "Começa após", 0.0F, SomPonto.ATRASO_MAX, 1.0F, p -> (float) p.atraso, (p, v) -> p.atraso = Math.round(v),
                v -> String.format(Locale.ROOT, "%.2f s", v / 20.0F),
                "Espera depois que a redstone liga. Use a roda do mouse para ajustar fino."));
        py += 17;
        controles.add(new Barra(px, py, "Leste / Oeste (X)", -SomPonto.DESLOCAMENTO_MAX, SomPonto.DESLOCAMENTO_MAX, 0.5F,
                p -> p.dx, (p, v) -> p.dx = v, v -> desloc(v), "Posição do som em relação ao bloco. No mapa, arraste o ponto."));
        py += 17;
        controles.add(new Barra(px, py, "Altura (Y)", -SomPonto.DESLOCAMENTO_MAX, SomPonto.DESLOCAMENTO_MAX, 0.5F,
                p -> p.dy, (p, v) -> p.dy = v, v -> desloc(v), "Acima (+) ou abaixo (−) do bloco."));
        py += 17;
        controles.add(new Barra(px, py, "Norte / Sul (Z)", -SomPonto.DESLOCAMENTO_MAX, SomPonto.DESLOCAMENTO_MAX, 0.5F,
                p -> p.dz, (p, v) -> p.dz = v, v -> desloc(v), "Posição do som em relação ao bloco. No mapa, arraste o ponto."));
        py += 19;
        controles.add(new Alternar(px, py, 164, "Repetir enquanto estiver ligado",
                "Ligado: toca em loop e para quando a redstone desliga. Desligado: toca uma vez a cada pulso."));

        // rodape
        int by = y0 + ALTURA - 22;
        int bx = x0 + LARGURA - 8;
        controles.add(new Botao(bx - 64, by, 64, 16, "Salvar", this::salvar, enviando::isEmpty).principal()
                .dica("Salva no bloco para todo mundo (Ctrl+S)."));
        controles.add(new Botao(bx - 64 - 4 - 56, by, 56, 16, "Cancelar", this::onClose, () -> true)
                .dica("Fecha sem salvar."));
        controles.add(new Botao(bx - 64 - 4 - 56 - 4 - 64, by, 64, 16, "▶ Testar", this::testarOuParar,
                () -> pontos.stream().anyMatch(p -> !p.arquivo.isEmpty()))
                .rotulo(() -> ClientSom.testando() ? "■ Parar" : "▶ Testar")
                .dica("Toca só para você, do jeito que está agora (sem salvar)."));

        mapaX = x0 + 8 + 112 + 10;
        mapaY = y0 + 44;
    }

    private static String blocos(float v) {
        return v == Math.floor(v) ? String.format(Locale.ROOT, "%.0f blocos", v) : String.format(Locale.ROOT, "%.1f blocos", v);
    }

    private static String desloc(float v) {
        return v == 0.0F ? "0" : String.format(Locale.ROOT, "%+.1f", v);
    }

    // ---- acoes ----

    private void novo() {
        SomPonto p = new SomPonto();
        if (!pontos.isEmpty()) {
            SomPonto base = pontos.get(pontos.size() - 1);
            p.alcance = base.alcance;
            p.cheio = base.cheio;
        }
        pontos.add(p);
        selecionar(pontos.size() - 1);
    }

    private void duplicar() {
        SomPonto p = atual().copia();
        p.dx = Mth.clamp(p.dx + 2.0F, -SomPonto.DESLOCAMENTO_MAX, SomPonto.DESLOCAMENTO_MAX);
        pontos.add(p);
        selecionar(pontos.size() - 1);
    }

    private void remover() {
        pontos.remove(selecionado);
        selecionar(Math.min(selecionado, pontos.size() - 1));
    }

    private void testarOuParar() {
        if (ClientSom.testando()) {
            ClientSom.pararTeste();
        } else {
            ClientSom.testar(pos, pontos);
        }
    }

    private void salvar() {
        if (!enviando.isEmpty()) {
            return;
        }
        PacketDistributor.sendToServer(new SomPayloads.Editar(pos, new ArrayList<>(pontos)));
        onClose();
    }

    private void escolherArquivo() {
        if (escolhendo || atual() == null) {
            return;
        }
        escolhendo = true;
        Thread t = new Thread(() -> {
            String caminho;
            try (MemoryStack pilha = MemoryStack.stackPush()) {
                PointerBuffer filtros = pilha.mallocPointer(3);
                filtros.put(pilha.UTF8("*.mp3"));
                filtros.put(pilha.UTF8("*.ogg"));
                filtros.put(pilha.UTF8("*.wav"));
                filtros.flip();
                caminho = TinyFileDialogs.tinyfd_openFileDialog("CSMP - escolha um áudio", null, filtros,
                        "Áudio (mp3, ogg, wav)", false);
            } catch (Throwable erro) {
                caminho = null;
            }
            String escolhido = caminho;
            Minecraft.getInstance().execute(() -> {
                escolhendo = false;
                if (escolhido != null) {
                    usarArquivo(Path.of(escolhido));
                }
            });
        }, "CSMP escolher audio");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public void onFilesDrop(List<Path> arquivos) {
        if (arquivos.isEmpty() || !Files.isRegularFile(arquivos.get(0))) {
            return;
        }
        if (atual() == null) {
            if (pontos.size() >= SomPonto.MAX_PONTOS) {
                return;
            }
            novo();
        }
        usarArquivo(arquivos.get(0));
    }

    private void usarArquivo(Path caminho) {
        SomPonto alvo = atual();
        if (alvo == null) {
            return;
        }
        String nome = caminho.getFileName().toString();
        mostrar("Lendo " + nome + "…", APAGADO);
        ClientSom.ler(caminho).whenComplete((lido, erro) -> Minecraft.getInstance().execute(() -> {
            if (lido == null) {
                Throwable causa = erro instanceof java.util.concurrent.CompletionException && erro.getCause() != null
                        ? erro.getCause() : erro;
                mostrar(causa == null ? "Não consegui ler o arquivo." : causa.getMessage(), VERMELHO);
                return;
            }
            alvo.arquivo = lido.arquivo();
            alvo.nome = lido.nome();
            duracoes.put(lido.arquivo(), lido.segundos());
            int envio = proximoEnvio++;
            enviando.put(envio, lido.nome());
            mostrar("Enviando " + lido.nome() + " (" + Math.max(1, lido.dados().length / 1024) + " KB)…", OURO);
            ClientSom.enviar(envio, lido);
        }));
    }

    void envioRespondido(SomPayloads.Enviado p) {
        String nome = enviando.remove(p.envio());
        if (nome == null) {
            return;
        }
        if (p.arquivo().isEmpty()) {
            mostrar(nome + ": " + p.erro(), VERMELHO);
        } else {
            mostrar("✔ " + nome + " está no servidor.", VERDE);
        }
    }

    private void mostrar(String texto, int cor) {
        status = texto;
        corStatus = cor;
    }

    @Override
    public void removed() {
        ClientSom.pararTeste();
        ClientSom.edicaoPos = null;
        ClientSom.edicaoPontos = null;
        ClientSom.edicaoSelecionado = -1;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- desenho ----

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float parcial) {
        // sem desfoque nem escurecer: o mundo (e as esferas) continuam visiveis
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float parcial) {
        dica = "";
        painel(g);
        cabecalho(g);
        listaDePontos(g, mouseX, mouseY);
        mapa(g, mouseX, mouseY);
        propriedades(g);
        for (Controle c : controles) {
            if (c.dentro(mouseX, mouseY) && c.dica != null && c.habilitado()) {
                dica = c.dica;
            }
            c.desenhar(g, mouseX, mouseY);
        }
        rodape(g);
    }

    private void painel(GuiGraphics g) {
        int x1 = x0 + LARGURA;
        int y1 = y0 + ALTURA;
        g.fill(x0 + 3, y0 + 3, x1 + 3, y1 + 3, 0x70000000);
        g.fillGradient(x0, y0, x1, y1, 0xF21B0F14, 0xF20A0508);
        g.fill(x0, y0, x1, y0 + 1, OURO);
        g.fill(x0, y1 - 1, x1, y1, OURO);
        g.fill(x0, y0, x0 + 1, y1, OURO);
        g.fill(x1 - 1, y0, x1, y1, OURO);
        // cantos marcados
        for (int[] c : new int[][] {{x0, y0}, {x1 - 4, y0}, {x0, y1 - 4}, {x1 - 4, y1 - 4}}) {
            g.fill(c[0], c[1], c[0] + 4, c[1] + 4, OURO);
        }
        g.fill(x0 + 8, y0 + 26, x1 - 8, y0 + 27, OURO_ESCURO);
        g.fill(x0 + 8, y1 - 28, x1 - 8, y1 - 27, 0x40FFFFFF);
    }

    private void cabecalho(GuiGraphics g) {
        g.fill(x0 + 9, y0 + 10, x0 + 13, y0 + 14, VERMELHO);
        g.drawString(this.font, Component.literal("EMISSOR DE SOM").withStyle(s -> s.withBold(true)), x0 + 18, y0 + 8, OURO, false);
        float alcance = 0;
        for (SomPonto p : pontos) {
            alcance = Math.max(alcance, p.alcance + (float) Math.sqrt(p.dx * p.dx + p.dy * p.dy + p.dz * p.dz));
        }
        String info = pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "   ·   " + pontos.size() + "/" + SomPonto.MAX_PONTOS
                + " pontos   ·   chega a " + Math.round(alcance) + " blocos";
        g.drawString(this.font, info, x0 + LARGURA - 10 - this.font.width(info), y0 + 9, APAGADO, false);
    }

    private void titulo(GuiGraphics g, String texto, int x, int y) {
        g.drawString(this.font, texto, x, y, SOMBRA, false);
    }

    private void listaDePontos(GuiGraphics g, int mx, int my) {
        int lx = x0 + 8;
        int ly = y0 + 34;
        titulo(g, "PONTOS", lx, ly);
        for (int i = 0; i < SomPonto.MAX_PONTOS; i++) {
            int y = y0 + 44 + i * 18;
            if (i >= pontos.size()) {
                g.fill(lx, y, lx + 112, y + 16, 0x14FFFFFF);
                continue;
            }
            SomPonto p = pontos.get(i);
            boolean sel = i == selecionado;
            boolean sobre = mx >= lx && mx < lx + 112 && my >= y && my < y + 16;
            g.fill(lx, y, lx + 112, y + 16, sel ? 0x60B0303A : sobre ? 0x30FFFFFF : 0x20FFFFFF);
            g.fill(lx, y, lx + 2, y + 16, corDoPonto(i));
            if (sel) {
                g.fill(lx + 111, y, lx + 112, y + 16, OURO);
            }
            g.drawString(this.font, String.valueOf(i + 1), lx + 6, y + 4, corDoPonto(i), false);
            String nome = p.nome.isEmpty() ? "sem áudio" : p.nome;
            int largura = 112 - 18 - (p.repetir ? 10 : 0) - 4;
            String corte = this.font.plainSubstrByWidth(nome, largura);
            if (!corte.equals(nome)) {
                corte = this.font.plainSubstrByWidth(nome, largura - 6) + "…";
            }
            g.drawString(this.font, corte, lx + 16, y + 4, p.nome.isEmpty() ? SOMBRA : TEXTO, false);
            if (p.repetir) {
                g.drawString(this.font, "⟳", lx + 112 - 10, y + 4, OURO, false);
            }
        }
    }

    // ---- mapa visto de cima ----

    private float escalaQueCabe() {
        float max = 8.0F;
        for (SomPonto p : pontos) {
            max = Math.max(max, Math.max(Math.abs(p.dx), Math.abs(p.dz)) + p.alcance);
        }
        return Mth.clamp((MAPA / 2.0F - 6.0F) / max, 0.25F, 16.0F);
    }

    private int telaX(float blocosX) {
        return Math.round(mapaX + MAPA / 2.0F + blocosX * escala);
    }

    private int telaY(float blocosZ) {
        return Math.round(mapaY + MAPA / 2.0F + blocosZ * escala);
    }

    private void mapa(GuiGraphics g, int mx, int my) {
        titulo(g, "MAPA (VISTO DE CIMA)", mapaX, y0 + 34);
        g.fill(mapaX - 1, mapaY - 1, mapaX + MAPA + 1, mapaY + MAPA + 1, BORDA);
        g.fill(mapaX, mapaY, mapaX + MAPA, mapaY + MAPA, 0xFF0C0709);
        g.enableScissor(mapaX, mapaY, mapaX + MAPA, mapaY + MAPA);
        // grade: espacamento em blocos que de pelo menos 10 px
        int passo = 1;
        while (passo * escala < 10.0F && passo < 64) {
            passo *= 2;
        }
        int alcanceGrade = (int) (MAPA / escala) + passo;
        for (int b = -alcanceGrade; b <= alcanceGrade; b += passo) {
            int cor = b == 0 ? 0x38FFFFFF : 0x12FFFFFF;
            int sx = telaX(b);
            int sy = telaY(b);
            g.fill(sx, mapaY, sx + 1, mapaY + MAPA, cor);
            g.fill(mapaX, sy, mapaX + MAPA, sy + 1, cor);
        }
        // pontos: os outros primeiro, o escolhido por cima
        for (int i = 0; i < pontos.size(); i++) {
            if (i != selecionado) {
                pontoNoMapa(g, i, false);
            }
        }
        if (atual() != null) {
            pontoNoMapa(g, selecionado, true);
        }
        // o bloco
        int cx = telaX(0);
        int cy = telaY(0);
        int lado = Math.max(3, Math.round(escala));
        g.fill(cx - lado / 2 - 1, cy - lado / 2 - 1, cx + lado / 2 + 2, cy + lado / 2 + 2, 0xFF000000);
        g.fill(cx - lado / 2, cy - lado / 2, cx + lado / 2 + 1, cy + lado / 2 + 1, OURO);
        g.disableScissor();

        // pontos cardeais e escala
        g.drawCenteredString(this.font, "N", mapaX + MAPA / 2, mapaY + 2, APAGADO);
        g.drawCenteredString(this.font, "S", mapaX + MAPA / 2, mapaY + MAPA - 10, APAGADO);
        g.drawString(this.font, "O", mapaX + 3, mapaY + MAPA / 2 - 4, APAGADO, false);
        g.drawString(this.font, "L", mapaX + MAPA - 8, mapaY + MAPA / 2 - 4, APAGADO, false);
        String escalaTxt = "grade: " + passo + (passo == 1 ? " bloco" : " blocos");
        g.drawString(this.font, escalaTxt, mapaX, mapaY + MAPA + 4, SOMBRA, false);

        if (dentroDoMapa(mx, my)) {
            float bx = (mx - mapaX - MAPA / 2.0F) / escala;
            float bz = (my - mapaY - MAPA / 2.0F) / escala;
            String onde = String.format(Locale.ROOT, "X %+.1f  Z %+.1f", bx, bz);
            g.drawString(this.font, onde, mapaX + MAPA - this.font.width(onde), mapaY + MAPA + 4, APAGADO, false);
            if (arrastoMapa == 0) {
                dica = "Arraste um ponto para mover. Arraste a borda de fora (0%) ou a de dentro (100%) do ponto escolhido. Roda = zoom.";
            }
        }
        // legenda das camadas
        int ly = mapaY + MAPA + 16;
        legenda(g, mapaX, ly, 0x50, "100%");
        legenda(g, mapaX + 46, ly, 0x30, "50%");
        legenda(g, mapaX + 86, ly, 0x16, "0%");
    }

    private void legenda(GuiGraphics g, int x, int y, int alfa, String texto) {
        int cor = atual() != null ? ClientSom.CORES[selecionado % ClientSom.CORES.length] : 0xE8B04B;
        g.fill(x, y, x + 8, y + 8, (alfa << 24) | cor);
        g.fill(x, y, x + 8, y + 1, 0xFF000000 | cor);
        g.drawString(this.font, texto, x + 11, y, APAGADO, false);
    }

    private void pontoNoMapa(GuiGraphics g, int i, boolean escolhido) {
        SomPonto p = pontos.get(i);
        int cor = ClientSom.CORES[i % ClientSom.CORES.length];
        int cx = telaX(p.dx);
        int cy = telaY(p.dz);
        float mult = escolhido ? 1.0F : 0.45F;
        disco(g, cx, cy, p.alcance * escala, ((int) (0x16 * mult) << 24) | cor);
        disco(g, cx, cy, p.raioDoVolume(0.5F) * escala, ((int) (0x1A * mult) << 24) | cor);
        disco(g, cx, cy, p.raioDoVolume(1.0F) * escala, ((int) (0x26 * mult) << 24) | cor);
        anel(g, cx, cy, p.alcance * escala, ((int) (0xB0 * mult) << 24) | cor);
        anel(g, cx, cy, p.raioDoVolume(1.0F) * escala, ((int) (0xFF * mult) << 24) | cor);
        int m = escolhido ? 3 : 2;
        g.fill(cx - m - 1, cy - m - 1, cx + m + 2, cy + m + 2, escolhido ? 0xFFFFFFFF : 0xFF000000);
        g.fill(cx - m, cy - m, cx + m + 1, cy + m + 1, 0xFF000000 | cor);
        g.drawString(this.font, String.valueOf(i + 1), cx + m + 3, cy - m - 6, 0xFF000000 | cor, true);
    }

    private static void disco(GuiGraphics g, int cx, int cy, float raio, int argb) {
        int r = Math.round(raio);
        if (r < 1) {
            return;
        }
        for (int dy = -r; dy <= r; dy++) {
            int meia = (int) Math.sqrt((double) r * r - (double) dy * dy);
            g.fill(cx - meia, cy + dy, cx + meia + 1, cy + dy + 1, argb);
        }
    }

    private static void anel(GuiGraphics g, int cx, int cy, float raio, int argb) {
        if (raio < 1.0F) {
            return;
        }
        int passos = Math.max(24, (int) (raio * 6.5F));
        int ux = Integer.MIN_VALUE;
        int uy = Integer.MIN_VALUE;
        for (int i = 0; i < passos; i++) {
            double a = Math.PI * 2.0D * i / passos;
            int x = cx + (int) Math.round(Math.cos(a) * raio);
            int y = cy + (int) Math.round(Math.sin(a) * raio);
            if (x != ux || y != uy) {
                g.fill(x, y, x + 1, y + 1, argb);
                ux = x;
                uy = y;
            }
        }
    }

    private boolean dentroDoMapa(double mx, double my) {
        return mx >= mapaX && mx < mapaX + MAPA && my >= mapaY && my < mapaY + MAPA;
    }

    // ---- propriedades ----

    private void propriedades(GuiGraphics g) {
        int px = x0 + LARGURA - 8 - 164;
        SomPonto p = atual();
        if (p == null) {
            titulo(g, "PROPRIEDADES", px, y0 + 34);
            g.drawString(this.font, "Crie um ponto com \"+ Novo\"", px, y0 + 60, APAGADO, false);
            g.drawString(this.font, "ou arraste um áudio para cá.", px, y0 + 72, APAGADO, false);
            return;
        }
        g.drawString(this.font, "PONTO " + (selecionado + 1), px, y0 + 34, corDoPonto(selecionado), false);
        // arquivo
        g.fill(px, y0 + 44, px + 164, y0 + 54, 0x00000000);
        String nome = p.nome.isEmpty() ? "Nenhum áudio escolhido" : p.nome;
        Double seg = duracoes.get(p.arquivo);
        String dur = seg == null ? "" : String.format(Locale.ROOT, "  %d:%02d", (int) (seg / 60), (int) (seg % 60));
        int largura = 164 - this.font.width(dur);
        String corte = this.font.plainSubstrByWidth(nome, largura);
        if (!corte.equals(nome)) {
            corte = this.font.plainSubstrByWidth(nome, largura - 6) + "…";
        }
        g.drawString(this.font, corte, px, y0 + 45, p.nome.isEmpty() ? SOMBRA : TEXTO, false);
        g.drawString(this.font, dur, px + 164 - this.font.width(dur), y0 + 45, APAGADO, false);
    }

    private void rodape(GuiGraphics g) {
        int y = y0 + ALTURA - 18;
        String texto = !dica.isEmpty() ? dica : status;
        int cor = !dica.isEmpty() ? APAGADO : corStatus;
        int largura = LARGURA - 16 - (64 + 4 + 56 + 4 + 64) - 8;
        List<net.minecraft.util.FormattedCharSequence> linhas = this.font.split(Component.literal(texto), largura);
        for (int i = 0; i < Math.min(2, linhas.size()); i++) {
            g.drawString(this.font, linhas.get(i), x0 + 8, y - (linhas.size() > 1 ? 5 : 0) + i * 10, cor, false);
        }
    }

    // ---- mouse e teclado ----

    @Override
    public boolean mouseClicked(double mx, double my, int botao) {
        // lista
        int lx = x0 + 8;
        for (int i = 0; i < pontos.size(); i++) {
            int y = y0 + 44 + i * 18;
            if (mx >= lx && mx < lx + 112 && my >= y && my < y + 16) {
                selecionar(i);
                return true;
            }
        }
        // mapa
        if (dentroDoMapa(mx, my) && botao == 0) {
            SomPonto p = atual();
            if (p != null) {
                double d = Math.hypot(mx - telaX(p.dx), my - telaY(p.dz));
                if (d <= 5.0D) {
                    arrastoMapa = 1;
                    return true;
                }
                if (Math.abs(d - p.alcance * escala) <= 3.0D) {
                    arrastoMapa = 2;
                    return true;
                }
                if (Math.abs(d - p.raioDoVolume(1.0F) * escala) <= 3.0D) {
                    arrastoMapa = 3;
                    return true;
                }
            }
            for (int i = pontos.size() - 1; i >= 0; i--) {
                SomPonto q = pontos.get(i);
                if (Math.hypot(mx - telaX(q.dx), my - telaY(q.dz)) <= 5.0D) {
                    selecionar(i);
                    arrastoMapa = 1;
                    return true;
                }
            }
            return true;
        }
        for (Controle c : controles) {
            if (c.habilitado() && c.dentro(mx, my) && c.clicar(mx, my)) {
                segurando = c;
                return true;
            }
        }
        return super.mouseClicked(mx, my, botao);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int botao, double dx, double dy) {
        SomPonto p = atual();
        if (arrastoMapa != 0 && p != null) {
            float bx = (float) ((mx - mapaX - MAPA / 2.0D) / escala);
            float bz = (float) ((my - mapaY - MAPA / 2.0D) / escala);
            if (arrastoMapa == 1) {
                p.dx = Mth.clamp(Math.round(bx * 2.0F) / 2.0F, -SomPonto.DESLOCAMENTO_MAX, SomPonto.DESLOCAMENTO_MAX);
                p.dz = Mth.clamp(Math.round(bz * 2.0F) / 2.0F, -SomPonto.DESLOCAMENTO_MAX, SomPonto.DESLOCAMENTO_MAX);
            } else {
                float d = (float) Math.hypot(bx - p.dx, bz - p.dz);
                if (arrastoMapa == 2) {
                    p.alcance = Mth.clamp(Math.round(d * 2.0F) / 2.0F, 1.0F, SomPonto.ALCANCE_MAX);
                } else {
                    p.cheio = Mth.clamp(Math.round(d / p.alcance * 100.0F) / 100.0F, 0.0F, 1.0F);
                }
            }
            return true;
        }
        if (segurando != null) {
            segurando.arrastar(mx);
            return true;
        }
        return super.mouseDragged(mx, my, botao, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int botao) {
        arrastoMapa = 0;
        segurando = null;
        return super.mouseReleased(mx, my, botao);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double rodaX, double rodaY) {
        if (dentroDoMapa(mx, my)) {
            escala = Mth.clamp(escala * (rodaY > 0 ? 1.25F : 0.8F), 0.25F, 16.0F);
            return true;
        }
        for (Controle c : controles) {
            if (c instanceof Barra b && b.habilitado() && b.dentro(mx, my)) {
                b.rolar(rodaY);
                return true;
            }
        }
        return super.mouseScrolled(mx, my, rodaX, rodaY);
    }

    @Override
    public boolean keyPressed(int tecla, int codigo, int modificadores) {
        if (tecla == GLFW.GLFW_KEY_S && (modificadores & GLFW.GLFW_MOD_CONTROL) != 0) {
            salvar();
            return true;
        }
        if (tecla == GLFW.GLFW_KEY_DELETE && atual() != null) {
            remover();
            return true;
        }
        return super.keyPressed(tecla, codigo, modificadores);
    }

    // ---- controles proprios (no visual do CSMP) ----

    private abstract class Controle {
        final int x;
        final int y;
        final int w;
        final int h;
        String dica;

        Controle(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        boolean dentro(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        boolean habilitado() {
            return true;
        }

        abstract void desenhar(GuiGraphics g, int mx, int my);

        abstract boolean clicar(double mx, double my);

        void arrastar(double mx) {
        }
    }

    private final class Botao extends Controle {
        private final String texto;
        private final Runnable acao;
        private final Supplier<Boolean> ativo;
        private Supplier<String> rotulo;
        private int estilo; // 0 normal, 1 principal, 2 perigo

        Botao(int x, int y, int w, int h, String texto, Runnable acao, Supplier<Boolean> ativo) {
            super(x, y, w, h);
            this.texto = texto;
            this.acao = acao;
            this.ativo = ativo;
        }

        Botao principal() {
            estilo = 1;
            return this;
        }

        Botao perigo() {
            estilo = 2;
            return this;
        }

        Botao dica(String texto) {
            this.dica = texto;
            return this;
        }

        Botao rotulo(Supplier<String> rotulo) {
            this.rotulo = rotulo;
            return this;
        }

        @Override
        boolean habilitado() {
            return ativo.get();
        }

        @Override
        void desenhar(GuiGraphics g, int mx, int my) {
            boolean on = habilitado();
            boolean sobre = on && dentro(mx, my);
            int fundo = estilo == 1 ? (sobre ? 0xFF8A2430 : 0xFF6E1C26) : (sobre ? 0xFF2E1E24 : 0xFF1E1418);
            int borda = !on ? BORDA : sobre ? OURO : estilo == 1 ? 0xFFC9963E : estilo == 2 ? 0xFF6E2A30 : 0xFF5A4630;
            g.fill(x, y, x + w, y + h, borda);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, on ? fundo : 0xFF140D10);
            String t = rotulo != null ? rotulo.get() : texto;
            int cor = !on ? SOMBRA : estilo == 2 && sobre ? 0xFFFF8A8A : sobre ? 0xFFFFFFFF : TEXTO;
            String corte = font.plainSubstrByWidth(t, w - 4);
            g.drawCenteredString(font, corte, x + w / 2, y + (h - 8) / 2, cor);
        }

        @Override
        boolean clicar(double mx, double my) {
            Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance
                    .forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.35F));
            acao.run();
            return false;
        }
    }

    private interface Definir {
        void definir(SomPonto p, float valor);
    }

    private final class Barra extends Controle {
        private final String nome;
        private final float min;
        private final float max;
        private final float passo;
        private final Function<SomPonto, Float> ler;
        private final Definir escrever;
        private final Function<Float, String> formato;

        Barra(int x, int y, String nome, float min, float max, float passo, Function<SomPonto, Float> ler,
              Definir escrever, Function<Float, String> formato, String dica) {
            super(x, y, 164, 15);
            this.nome = nome;
            this.min = min;
            this.max = max;
            this.passo = passo;
            this.ler = ler;
            this.escrever = escrever;
            this.formato = formato;
            this.dica = dica;
        }

        @Override
        boolean habilitado() {
            return atual() != null;
        }

        private void definir(float v) {
            v = Math.round(v / passo) * passo;
            escrever.definir(atual(), Mth.clamp(v, min, max));
        }

        void rolar(double roda) {
            float v = ler.apply(atual());
            boolean fino = hasShiftDown();
            float delta = fino ? passo : Math.max(passo, (max - min) / 100.0F);
            definir(v + (roda > 0 ? delta : -delta));
        }

        @Override
        void desenhar(GuiGraphics g, int mx, int my) {
            boolean on = habilitado();
            boolean sobre = on && (dentro(mx, my) || segurando == this);
            g.fill(x, y, x + w, y + h, sobre ? OURO_ESCURO : BORDA);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, CAIXA);
            if (!on) {
                g.drawString(font, nome, x + 4, y + 4, SOMBRA, false);
                return;
            }
            float v = ler.apply(atual());
            float t = (v - min) / (max - min);
            int cor = ClientSom.CORES[selecionado % ClientSom.CORES.length];
            int fim = x + 1 + Math.round(t * (w - 2));
            if (min < 0 && max > 0) {
                // barras com zero no meio enchem a partir do meio
                int meio = x + 1 + Math.round((-min) / (max - min) * (w - 2));
                g.fill(Math.min(meio, fim), y + 1, Math.max(meio, fim), y + h - 1, 0x58000000 | cor);
                g.fill(meio, y + 1, meio + 1, y + h - 1, 0x50FFFFFF);
            } else {
                g.fillGradient(x + 1, y + 1, fim, y + h - 1, 0x70000000 | cor, 0x38000000 | cor);
            }
            g.fill(fim - 1, y + 1, fim + 1, y + h - 1, sobre ? 0xFFFFFFFF : OURO);
            g.drawString(font, nome, x + 4, y + 4, TEXTO, false);
            String valor = formato.apply(v);
            g.drawString(font, valor, x + w - 4 - font.width(valor), y + 4, sobre ? 0xFFFFFFFF : OURO, false);
        }

        @Override
        boolean clicar(double mx, double my) {
            arrastar(mx);
            return true;
        }

        @Override
        void arrastar(double mx) {
            if (atual() == null) {
                return;
            }
            float t = (float) Mth.clamp((mx - x - 1) / (w - 2), 0.0D, 1.0D);
            definir(min + t * (max - min));
        }
    }

    private final class Alternar extends Controle {
        private final String texto;

        Alternar(int x, int y, int w, String texto, String dica) {
            super(x, y, w, 12);
            this.texto = texto;
            this.dica = dica;
        }

        @Override
        boolean habilitado() {
            return atual() != null;
        }

        @Override
        void desenhar(GuiGraphics g, int mx, int my) {
            boolean on = habilitado();
            boolean marcado = on && atual().repetir;
            boolean sobre = on && dentro(mx, my);
            g.fill(x, y + 1, x + 10, y + 11, sobre ? OURO : BORDA);
            g.fill(x + 1, y + 2, x + 9, y + 10, CAIXA);
            if (marcado) {
                g.fill(x + 3, y + 4, x + 7, y + 8, OURO);
            }
            String corte = font.plainSubstrByWidth(texto, w - 14);
            g.drawString(font, corte, x + 14, y + 2, !on ? SOMBRA : marcado ? TEXTO : APAGADO, false);
        }

        @Override
        boolean clicar(double mx, double my) {
            atual().repetir = !atual().repetir;
            return false;
        }
    }
}
