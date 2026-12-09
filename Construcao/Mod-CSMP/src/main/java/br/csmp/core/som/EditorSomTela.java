package br.csmp.core.som;

import com.mojang.blaze3d.vertex.BufferBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/**
 * Editor do Emissor de Som (so OP). Tudo vale na hora: cada mudanca ja toca para todo mundo (com um respiro de
 * alguns ticks entre os envios). "Desfazer tudo" volta ao que era quando abriu.
 * <ul>
 *   <li>Esquerda: as faixas (cada uma com seu audio).</li>
 *   <li>Centro: os blocos de verdade em 3D, com as zonas desenhadas por cima. Arrasta para girar, roda = zoom,
 *       botao direito = mover a camera. Clica numa zona para escolher, arrasta para mover (Shift = altura), arrasta
 *       as bolinhas das pontas para mudar o tamanho em X, Y ou Z. Clique duplo num bloco leva a zona ate ele.</li>
 *   <li>Embaixo: o player de corte, com a onda do audio.</li>
 *   <li>Direita: propriedades da faixa e da zona. Clique direito numa barra para digitar o valor.</li>
 * </ul>
 * A tela inteira e desenhada numa "resolucao virtual" e escalada para caber em qualquer tamanho de janela.
 */
public class EditorSomTela extends Screen {
    private static final int W = 580;
    private static final int H = 352;

    private static final int OURO = 0xFFE8B04B;
    private static final int OURO_ESCURO = 0xFF7A5C26;
    private static final int VERMELHO = 0xFFB0303A;
    private static final int TEXTO = 0xFFEDE6D6;
    private static final int APAGADO = 0xFF9A93A8;
    private static final int SOMBRA = 0xFF5E5868;
    private static final int VERDE = 0xFF7BC67B;
    private static final int CAIXA = 0xFF120A0E;
    private static final int BORDA = 0xFF3A2A30;

    // regioes (coordenadas virtuais)
    private static final int LX = 8;
    private static final int LW = 122;
    private static final int VX = 138;
    private static final int VY = 44;
    private static final int VW = 250;
    private static final int VH = 160;
    private static final int OX = 8;
    private static final int OY = 238;
    private static final int OW = 380;
    private static final int OH = 44;
    private static final int PX = 396;
    private static final int PW = 176;

    private static final int[] AREAS = {16, 24, 32, 48};

    private final BlockPos pos;
    private List<SomFaixa> faixas;
    private final List<SomFaixa> inicial;
    private int faixa;
    private int zona;
    private boolean travarProporcao;

    // escala da tela virtual
    private float k = 1.0F;
    private float ox;
    private float oy;

    private final List<Controle> controles = new ArrayList<>();
    private Controle segurando;
    private Barra digitando;
    private String digitado = "";

    // visao 3D
    private VisaoBlocos visao;
    private int area = 1;
    private int arrasto3d; // 0 nada, 1 girar, 2 mover zona, 3 ponta, 4 mover camera
    private int pontaEixo;
    private double ultimoMx;
    private double ultimoMy;
    private long ultimoClique;

    // player de corte
    private int arrastoCorte; // 0 nada, 1 inicio, 2 fim
    private double cursor = -1.0D;

    // envio
    private int proximoEnvio = 1;
    private final Map<Integer, int[]> enviando = new HashMap<>(); // envio -> {id da faixa}
    private final Map<Integer, String> nomesEnvio = new HashMap<>();
    private boolean escolhendo;
    private String status = "";
    private int corStatus = APAGADO;
    private String dica = "";

    public EditorSomTela(BlockPos pos, List<SomFaixa> faixas) {
        super(Component.literal("Emissor de Som"));
        this.pos = pos;
        this.faixas = SomFaixa.copiar(faixas);
        SomFaixa.garantirIds(this.faixas);
        this.inicial = SomFaixa.copiar(this.faixas);
        this.faixa = this.faixas.isEmpty() ? -1 : 0;
        this.zona = this.faixas.isEmpty() ? -1 : 0;
    }

    @Override
    public void added() {
        super.added();
        ClientSom.comecarEdicao(pos, faixas);
        sincronizarSelecao();
        if (visao == null) {
            visao = new VisaoBlocos(pos, AREAS[area]);
        }
    }

    private SomFaixa atual() {
        return faixa >= 0 && faixa < faixas.size() ? faixas.get(faixa) : null;
    }

    private SomZona zonaAtual() {
        SomFaixa f = atual();
        return f != null && zona >= 0 && zona < f.zonas.size() ? f.zonas.get(zona) : null;
    }

    private void selecionar(int f, int z) {
        faixa = f;
        SomFaixa a = atual();
        zona = a == null ? -1 : Mth.clamp(z, 0, a.zonas.size() - 1);
        digitando = null;
        sincronizarSelecao();
    }

    private void sincronizarSelecao() {
        ClientSom.edicaoFaixa = faixa;
        ClientSom.edicaoZona = zona;
    }

    /** Mudou algo: vale na hora (aqui) e vai para o servidor. */
    private void aplicar() {
        for (SomFaixa f : faixas) {
            f.limitar();
        }
        ClientSom.editar(faixas);
    }

    private int cor(int i) {
        return 0xFF000000 | ClientSom.CORES[Math.max(0, i) % ClientSom.CORES.length];
    }

    // ================= montagem =================

    @Override
    protected void init() {
        k = Math.min(1.0F, Math.min((this.width - 8) / (float) W, (this.height - 8) / (float) H));
        ox = this.width >= W * k + 24 ? 12 : (this.width - W * k) / 2.0F;
        oy = (this.height - H * k) / 2.0F;
        controles.clear();

        // faixas
        int by = 44 + SomFaixa.MAX_FAIXAS * 17 + 4;
        controles.add(new Botao(LX, by, 40, 16, "+ Nova", this::novaFaixa, () -> faixas.size() < SomFaixa.MAX_FAIXAS)
                .dica("Nova faixa (outro áudio tocando junto). Também dá para arrastar um arquivo para a janela."));
        controles.add(new Botao(LX + 41, by, 40, 16, "Duplicar", this::duplicarFaixa,
                () -> atual() != null && faixas.size() < SomFaixa.MAX_FAIXAS));
        controles.add(new Botao(LX + 82, by, 40, 16, "Remover", this::removerFaixa, () -> atual() != null).perigo()
                .dica("Remove a faixa escolhida (Delete)."));

        // visao 3D: botoes por cima, no canto
        controles.add(new Botao(VX + VW - 62, VY + 3, 59, 13, "↻ Blocos", () -> visao.recomecar(), () -> true)
                .dica("Tira a foto dos blocos de novo (se algo mudou em volta)."));
        controles.add(new Botao(VX + VW - 62 - 52, VY + 3, 50, 13, "Área", this::trocarArea, () -> true)
                .rotulo(() -> "Área " + AREAS[area])
                .dica("Quantos blocos em volta aparecem (para cada lado). Mais área = foto mais demorada."));
        controles.add(new Botao(VX + VW - 62 - 52 - 52, VY + 3, 50, 13, "Centrar", this::centrar, () -> true)
                .dica("Volta a câmera para a zona escolhida (ou para o bloco)."));

        // player de corte
        int cy = OY + OH + 4;
        controles.add(new Botao(OX, cy, 54, 15, "▶ Ouvir", this::ouvirOuParar, () -> audioAtual() != null)
                .rotulo(() -> ClientSom.posicaoPrevia() >= 0 ? "■ Parar" : "▶ Ouvir")
                .dica("Toca só para você o trecho cortado (ou a partir de onde você clicou na onda)."));
        controles.add(new Botao(OX + 56, cy, 66, 15, "⇤ Início aqui", () -> marcar(true), () -> audioAtual() != null && pontoAtual() >= 0)
                .dica("Começa a música no ponto que está tocando agora (ou onde você clicou)."));
        controles.add(new Botao(OX + 124, cy, 58, 15, "Fim aqui ⇥", () -> marcar(false), () -> audioAtual() != null && pontoAtual() >= 0)
                .dica("Termina a música no ponto que está tocando agora (ou onde você clicou)."));
        controles.add(new Botao(OX + 184, cy, 54, 15, "Sem corte", this::semCorte,
                () -> atual() != null && (atual().corteInicio > 0 || atual().corteFim > 0)));

        // propriedades da faixa
        int py = 52;
        controles.add(new Botao(PX, py, PW, 15, "Escolher arquivo de áudio…", this::escolherArquivo,
                () -> atual() != null && !escolhendo)
                .dica("Abre o explorador (mp3, ogg ou wav, até 12 MB). Também dá para arrastar o arquivo para a janela."));
        py += 18;
        controles.add(new Barra(PX, py, "Volume", Escala.LINEAR, 0.0F, 1.0F, 0.01F, () -> atual() != null,
                () -> atual().volume, v -> atual().volume = v, v -> Math.round(v * 100) + "%", "Volume máximo da faixa."));
        py += 17;
        controles.add(new Barra(PX, py, "Velocidade", Escala.LINEAR, 0.5F, 2.0F, 0.05F, () -> atual() != null,
                () -> atual().velocidade, v -> atual().velocidade = v, v -> String.format(Locale.ROOT, "%.2fx", v),
                "Mais rápido também fica mais agudo (0,5x a 2x)."));
        py += 17;
        controles.add(new Barra(PX, py, "Começa após", Escala.LINEAR, 0.0F, SomFaixa.ATRASO_MAX, 1.0F, () -> atual() != null,
                () -> (float) atual().atraso, v -> atual().atraso = Math.round(v), v -> String.format(Locale.ROOT, "%.2f s", v / 20.0F),
                "Espera depois que a redstone liga. Roda do mouse ajusta fino; clique direito para digitar (em ticks)."));
        py += 18;
        controles.add(new Alternar(PX, py, PW, "Repetir enquanto ligado", () -> atual() != null,
                () -> atual().repetir, v -> atual().repetir = v,
                "Ligado: toca em loop enquanto a redstone estiver ligada, e para quando desligar."));
        py += 13;
        controles.add(new Alternar(PX, py, PW, "Parar quando a redstone desligar", () -> atual() != null && !atual().repetir,
                () -> atual().repetir || atual().pararAoDesligar, v -> atual().pararAoDesligar = v,
                "Desligado: a música vai até o fim mesmo se a redstone desligar."));

        // zonas
        py += 30;
        for (int i = 0; i < SomFaixa.MAX_ZONAS; i++) {
            final int indice = i;
            controles.add(new Botao(PX + i * 17, py, 16, 13, String.valueOf(i + 1), () -> selecionar(faixa, indice),
                    () -> atual() != null && indice < atual().zonas.size()).marcado(() -> zona == indice)
                    .dica("Zona " + (i + 1) + ". Clique para escolher."));
        }
        controles.add(new Botao(PX + PW - 30, py, 14, 13, "+", this::novaZona,
                () -> atual() != null && atual().zonas.size() < SomFaixa.MAX_ZONAS)
                .dica("Nova zona: mais um lugar onde esta faixa se ouve (cada uma com seu tamanho)."));
        controles.add(new Botao(PX + PW - 14, py, 14, 13, "−", this::removerZona,
                () -> atual() != null && atual().zonas.size() > 1).perigo().dica("Remove a zona escolhida."));
        py += 17;
        float d = SomZona.DESLOCAMENTO_MAX;
        controles.add(new Barra(PX, py, "Centro X (L/O)", Escala.SIMETRICA, -d, d, 0.1F, () -> zonaAtual() != null,
                () -> zonaAtual().dx, v -> zonaAtual().dx = v, EditorSomTela::desloc, "Centro da zona em relação ao bloco. Na vista 3D, arraste o ponto."));
        py += 17;
        controles.add(new Barra(PX, py, "Centro Y (altura)", Escala.SIMETRICA, -d, d, 0.1F, () -> zonaAtual() != null,
                () -> zonaAtual().dy, v -> zonaAtual().dy = v, EditorSomTela::desloc, "Acima (+) ou abaixo (−). Na vista 3D, Shift + arrastar."));
        py += 17;
        controles.add(new Barra(PX, py, "Centro Z (N/S)", Escala.SIMETRICA, -d, d, 0.1F, () -> zonaAtual() != null,
                () -> zonaAtual().dz, v -> zonaAtual().dz = v, EditorSomTela::desloc, "Centro da zona em relação ao bloco."));
        py += 18;
        float rMin = SomZona.RAIO_MIN;
        float rMax = SomZona.RAIO_MAX;
        controles.add(new Barra(PX, py, "Tamanho X", Escala.LOG, rMin, rMax, 0.1F, () -> zonaAtual() != null,
                () -> zonaAtual().rx, v -> raio(0, v), EditorSomTela::blocos, "Até onde se ouve para leste/oeste. Clique direito para digitar qualquer valor."));
        py += 17;
        controles.add(new Barra(PX, py, "Tamanho Y", Escala.LOG, rMin, rMax, 0.1F, () -> zonaAtual() != null,
                () -> zonaAtual().ry, v -> raio(1, v), EditorSomTela::blocos, "Até onde se ouve para cima/baixo."));
        py += 17;
        controles.add(new Barra(PX, py, "Tamanho Z", Escala.LOG, rMin, rMax, 0.1F, () -> zonaAtual() != null,
                () -> zonaAtual().rz, v -> raio(2, v), EditorSomTela::blocos, "Até onde se ouve para norte/sul."));
        py += 17;
        controles.add(new Barra(PX, py, "Volume cheio até", Escala.LINEAR, 0.0F, 1.0F, 0.01F, () -> zonaAtual() != null,
                () -> zonaAtual().cheio, v -> zonaAtual().cheio = v, v -> Math.round(v * 100) + "% do tamanho",
                "Até aqui o volume fica cheio; depois cai até sumir na borda."));
        py += 18;
        controles.add(new Alternar(PX, py, PW, "Mudar X, Y e Z juntos", () -> zonaAtual() != null,
                () -> travarProporcao, v -> travarProporcao = v,
                "Ligado: mudar um tamanho muda os outros na mesma proporção."));

        // rodape
        int ry = H - 22;
        controles.add(new Botao(W - 8 - 60, ry, 60, 16, "Fechar", this::onClose, () -> true).principal()
                .dica("Fecha o editor. As mudanças já estão valendo (Esc também fecha)."));
        controles.add(new Botao(W - 8 - 60 - 4 - 80, ry, 80, 16, "Desfazer tudo", this::desfazerTudo,
                () -> true).dica("Volta tudo como estava quando o editor abriu."));
    }

    private void raio(int eixo, float v) {
        SomZona z = zonaAtual();
        float antes = eixo == 0 ? z.rx : eixo == 1 ? z.ry : z.rz;
        if (travarProporcao && antes > 0.0F) {
            float f = v / antes;
            z.rx = Mth.clamp(z.rx * f, SomZona.RAIO_MIN, SomZona.RAIO_MAX);
            z.ry = Mth.clamp(z.ry * f, SomZona.RAIO_MIN, SomZona.RAIO_MAX);
            z.rz = Mth.clamp(z.rz * f, SomZona.RAIO_MIN, SomZona.RAIO_MAX);
        }
        if (eixo == 0) {
            z.rx = v;
        } else if (eixo == 1) {
            z.ry = v;
        } else {
            z.rz = v;
        }
    }

    static String blocos(float v) {
        if (v >= 1000) {
            return String.format(Locale.ROOT, "%.1fk blocos", v / 1000.0F);
        }
        return v >= 20 || v == Math.rint(v) ? Math.round(v) + " blocos" : String.format(Locale.ROOT, "%.1f blocos", v);
    }

    static String desloc(float v) {
        if (Math.abs(v) < 0.05F) {
            return "0";
        }
        return Math.abs(v) >= 20 ? String.format(Locale.ROOT, "%+d", Math.round(v)) : String.format(Locale.ROOT, "%+.1f", v);
    }

    // ================= acoes =================

    private int novoId() {
        int max = 0;
        for (SomFaixa f : faixas) {
            max = Math.max(max, f.id);
        }
        return max + 1;
    }

    private void novaFaixa() {
        SomFaixa f = SomFaixa.nova(novoId());
        SomZona base = zonaAtual();
        if (base != null) {
            f.zonas.set(0, base.copia());
        }
        faixas.add(f);
        selecionar(faixas.size() - 1, 0);
        aplicar();
    }

    private void duplicarFaixa() {
        SomFaixa f = atual().copia();
        f.id = novoId();
        faixas.add(f);
        selecionar(faixas.size() - 1, zona);
        aplicar();
    }

    private void removerFaixa() {
        ClientSom.pararPrevia();
        faixas.remove(faixa);
        selecionar(Math.min(faixa, faixas.size() - 1), 0);
        aplicar();
    }

    private void novaZona() {
        SomZona base = zonaAtual();
        SomZona z = base == null ? new SomZona() : base.copia();
        if (base != null) {
            z.dx = Mth.clamp(z.dx + Math.min(8.0F, z.rx), -SomZona.DESLOCAMENTO_MAX, SomZona.DESLOCAMENTO_MAX);
        }
        atual().zonas.add(z);
        selecionar(faixa, atual().zonas.size() - 1);
        aplicar();
    }

    private void removerZona() {
        atual().zonas.remove(zona);
        selecionar(faixa, Math.min(zona, atual().zonas.size() - 1));
        aplicar();
    }

    private void desfazerTudo() {
        ClientSom.pararPrevia();
        faixas = SomFaixa.copiar(inicial);
        selecionar(faixas.isEmpty() ? -1 : Math.min(Math.max(faixa, 0), faixas.size() - 1), 0);
        aplicar();
        mostrar("Tudo voltou como estava quando o editor abriu.", OURO);
    }

    private void trocarArea() {
        area = (area + 1) % AREAS.length;
        if (visao != null) {
            VisaoBlocos velha = visao;
            visao = new VisaoBlocos(pos, AREAS[area]);
            visao.giro = velha.giro;
            visao.inclinacao = velha.inclinacao;
            visao.foco = velha.foco;
            velha.close();
        }
    }

    private void centrar() {
        SomZona z = zonaAtual();
        visao.foco = z == null ? new Vec3(0.5D, 0.5D, 0.5D) : new Vec3(0.5D + z.dx, 0.5D + z.dy, 0.5D + z.dz);
        if (z != null) {
            visao.distancia = Mth.clamp(Math.max(z.rx, Math.max(z.ry, z.rz)) * 2.2F, 4.0F, visao.raio * 4.0F);
        }
    }

    // ---- arquivo ----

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
            if (faixas.size() >= SomFaixa.MAX_FAIXAS) {
                return;
            }
            novaFaixa();
        }
        usarArquivo(arquivos.get(0));
    }

    private void usarArquivo(Path caminho) {
        SomFaixa alvo = atual();
        if (alvo == null) {
            return;
        }
        int idFaixa = alvo.id;
        String nome = caminho.getFileName().toString();
        mostrar("Lendo " + nome + "…", APAGADO);
        ClientSom.ler(caminho).whenComplete((lido, erro) -> Minecraft.getInstance().execute(() -> {
            if (lido == null) {
                Throwable causa = erro instanceof java.util.concurrent.CompletionException && erro.getCause() != null
                        ? erro.getCause() : erro;
                mostrar(causa == null ? "Não consegui ler o arquivo." : causa.getMessage(), VERMELHO);
                return;
            }
            int envio = proximoEnvio++;
            enviando.put(envio, new int[] {idFaixa});
            nomesEnvio.put(envio, lido.nome() + "\n" + lido.arquivo());
            mostrar("Enviando " + lido.nome() + " (" + Math.max(1, lido.dados().length / 1024) + " KB)…", OURO);
            ClientSom.enviar(envio, lido);
        }));
    }

    void envioRespondido(SomPayloads.Enviado p) {
        int[] alvo = enviando.remove(p.envio());
        String nomeId = nomesEnvio.remove(p.envio());
        if (alvo == null || nomeId == null) {
            return;
        }
        String nome = nomeId.substring(0, nomeId.indexOf('\n'));
        if (p.arquivo().isEmpty()) {
            mostrar(nome + ": " + p.erro(), VERMELHO);
            return;
        }
        // so agora a faixa aponta para o arquivo: o servidor ja tem, entao todo mundo consegue baixar
        for (SomFaixa f : faixas) {
            if (f.id == alvo[0]) {
                f.arquivo = p.arquivo();
                f.nome = nome;
                f.corteInicio = 0.0F;
                f.corteFim = 0.0F;
                aplicar();
                break;
            }
        }
        mostrar("✔ " + nome + " está no servidor e já vale.", VERDE);
    }

    private void mostrar(String texto, int cor) {
        status = texto;
        corStatus = cor;
    }

    // ---- corte ----

    private AudioDecodificado audioAtual() {
        SomFaixa f = atual();
        if (f == null || f.arquivo.isEmpty()) {
            return null;
        }
        AudioDecodificado a = ClientSom.pronto(f.arquivo);
        if (a == null) {
            ClientSom.obter(f.arquivo);
        }
        return a;
    }

    /** Onde marcar: o que esta tocando na previa, senao onde clicou na onda. */
    private double pontoAtual() {
        double p = ClientSom.posicaoPrevia();
        return p >= 0 ? p : cursor;
    }

    private void ouvirOuParar() {
        if (ClientSom.posicaoPrevia() >= 0) {
            ClientSom.pararPrevia();
            return;
        }
        SomFaixa f = atual();
        AudioDecodificado a = audioAtual();
        if (f == null || a == null) {
            return;
        }
        double de = f.inicioEfetivo(a.segundos());
        double ate = f.fimEfetivo(a.segundos());
        double desde = cursor >= de && cursor < ate ? cursor : de;
        ClientSom.tocarPrevia(a, de, ate, desde, f.velocidade, Math.max(0.2F, f.volume));
    }

    private void marcar(boolean inicio) {
        SomFaixa f = atual();
        AudioDecodificado a = audioAtual();
        double p = pontoAtual();
        if (f == null || a == null || p < 0) {
            return;
        }
        if (inicio) {
            f.corteInicio = (float) p;
            if (f.corteFim > 0 && f.corteFim <= f.corteInicio + 0.1F) {
                f.corteFim = 0.0F;
            }
        } else {
            f.corteFim = (float) Math.max(p, f.corteInicio + 0.1D);
        }
        aplicar();
    }

    private void semCorte() {
        SomFaixa f = atual();
        f.corteInicio = 0.0F;
        f.corteFim = 0.0F;
        aplicar();
    }

    @Override
    public void removed() {
        ClientSom.fecharEdicao();
        if (visao != null) {
            visao.close();
            visao = null;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ================= desenho =================

    private double vx(double mx) {
        return (mx - ox) / k;
    }

    private double vy(double my) {
        return (my - oy) / k;
    }

    /** Recorte em coordenadas virtuais (o recorte do jogo ignora a escala). */
    private void recortar(GuiGraphics g, int x1, int y1, int x2, int y2) {
        g.enableScissor(Math.round(ox + x1 * k), Math.round(oy + y1 * k), Math.round(ox + x2 * k), Math.round(oy + y2 * k));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float parcial) {
        // sem desfoque: o mundo (e as zonas desenhadas nele) continuam visiveis em volta
    }

    @Override
    public void render(GuiGraphics g, int mouseXReal, int mouseYReal, float parcial) {
        int mx = (int) Math.floor(vx(mouseXReal));
        int my = (int) Math.floor(vy(mouseYReal));
        dica = "";
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0.0F);
        g.pose().scale(k, k, 1.0F);
        painel(g);
        cabecalho(g);
        listaDeFaixas(g, mx, my);
        vista3d(g, mx, my);
        player(g, mx, my);
        propriedades(g);
        for (Controle c : controles) {
            if (c.dentro(mx, my) && c.dica != null && c.habilitado()) {
                dica = c.dica;
            }
            c.desenhar(g, mx, my);
        }
        rodape(g);
        g.pose().popPose();
    }

    private void painel(GuiGraphics g) {
        g.fill(3, 3, W + 3, H + 3, 0x70000000);
        g.fillGradient(0, 0, W, H, 0xF21B0F14, 0xF20A0508);
        g.fill(0, 0, W, 1, OURO);
        g.fill(0, H - 1, W, H, OURO);
        g.fill(0, 0, 1, H, OURO);
        g.fill(W - 1, 0, W, H, OURO);
        for (int[] c : new int[][] {{0, 0}, {W - 4, 0}, {0, H - 4}, {W - 4, H - 4}}) {
            g.fill(c[0], c[1], c[0] + 4, c[1] + 4, OURO);
        }
        g.fill(8, 26, W - 8, 27, OURO_ESCURO);
        g.fill(8, H - 28, W - 8, H - 27, 0x40FFFFFF);
        g.fill(PX - 5, 34, PX - 4, H - 34, 0x30FFFFFF);
    }

    private void cabecalho(GuiGraphics g) {
        g.fill(9, 10, 13, 14, VERMELHO);
        g.drawString(this.font, Component.literal("EMISSOR DE SOM").withStyle(s -> s.withBold(true)), 18, 8, OURO, false);
        float alcance = SomFaixa.alcance(faixas);
        String info = pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "   ·   " + faixas.size() + "/" + SomFaixa.MAX_FAIXAS
                + " faixas   ·   chega a " + blocos(alcance) + "   ·   ao vivo";
        g.drawString(this.font, info, W - 10 - this.font.width(info), 9, APAGADO, false);
        g.fill(W - 10 - this.font.width("ao vivo") - 7, 11, W - 10 - this.font.width("ao vivo") - 3, 15,
                (System.currentTimeMillis() / 600) % 2 == 0 ? VERDE : 0xFF3E6A3E);
    }

    private void titulo(GuiGraphics g, String texto, int x, int y) {
        g.drawString(this.font, texto, x, y, SOMBRA, false);
    }

    private String cortar(String s, int largura) {
        if (this.font.width(s) <= largura) {
            return s;
        }
        return this.font.plainSubstrByWidth(s, largura - 6) + "…";
    }

    private void listaDeFaixas(GuiGraphics g, int mx, int my) {
        titulo(g, "FAIXAS", LX, 34);
        for (int i = 0; i < SomFaixa.MAX_FAIXAS; i++) {
            int y = 44 + i * 17;
            if (i >= faixas.size()) {
                g.fill(LX, y, LX + LW, y + 15, 0x12FFFFFF);
                continue;
            }
            SomFaixa f = faixas.get(i);
            boolean sel = i == faixa;
            boolean sobre = mx >= LX && mx < LX + LW && my >= y && my < y + 15;
            g.fill(LX, y, LX + LW, y + 15, sel ? 0x60B0303A : sobre ? 0x30FFFFFF : 0x20FFFFFF);
            g.fill(LX, y, LX + 2, y + 15, cor(i));
            if (sel) {
                g.fill(LX + LW - 1, y, LX + LW, y + 15, OURO);
            }
            g.drawString(this.font, String.valueOf(i + 1), LX + 6, y + 4, cor(i), false);
            String icone = f.repetir ? "⟳" : f.pararAoDesligar ? "" : "»";
            String nome = f.nome.isEmpty() ? "sem áudio" : f.nome;
            g.drawString(this.font, cortar(nome, LW - 18 - 12), LX + 16, y + 4, f.nome.isEmpty() ? SOMBRA : TEXTO, false);
            if (!icone.isEmpty()) {
                g.drawString(this.font, icone, LX + LW - 10, y + 4, OURO, false);
            }
        }
    }

    // ---- vista 3D ----

    private void vista3d(GuiGraphics g, int mx, int my) {
        titulo(g, "VISTA 3D", VX, 34);
        g.fill(VX - 1, VY - 1, VX + VW + 1, VY + VH + 1, BORDA);
        g.fillGradient(VX, VY, VX + VW, VY + VH, 0xFF1A2230, 0xFF0B0E14);
        if (visao == null) {
            return;
        }
        visao.montar(6L);
        g.flush();
        visao.desenhar(ox + VX * k, oy + VY * k, VW * k, VH * k, this::linhas3d);
        // rotulos das zonas
        recortar(g, VX, VY, VX + VW, VY + VH);
        for (int i = 0; i < faixas.size(); i++) {
            SomFaixa f = faixas.get(i);
            for (int zi = 0; zi < f.zonas.size(); zi++) {
                SomZona z = f.zonas.get(zi);
                float[] t = visao.naTela(0.5D + z.dx, 0.5D + z.dy, 0.5D + z.dz);
                if (t == null) {
                    continue;
                }
                float sx = (t[0] - ox) / k;
                float sy = (t[1] - oy) / k;
                boolean sel = i == faixa && zi == zona;
                int m = sel ? 3 : 2;
                g.fill((int) sx - m - 1, (int) sy - m - 1, (int) sx + m + 2, (int) sy + m + 2, sel ? 0xFFFFFFFF : 0xFF000000);
                g.fill((int) sx - m, (int) sy - m, (int) sx + m + 1, (int) sy + m + 1, cor(i));
                String r = (i + 1) + (f.zonas.size() > 1 ? "." + (zi + 1) : "");
                g.drawString(this.font, r, (int) sx + m + 3, (int) sy - m - 7, cor(i), true);
            }
        }
        SomZona z = zonaAtual();
        if (z != null) {
            for (int e = 0; e < 6; e++) {
                float[] t = ponta(z, e);
                if (t != null) {
                    float sx = (t[0] - ox) / k;
                    float sy = (t[1] - oy) / k;
                    boolean sobre = Math.hypot(mx - sx, my - sy) <= 5.0D;
                    g.fill((int) sx - 2, (int) sy - 2, (int) sx + 3, (int) sy + 3, sobre ? 0xFFFFFFFF : 0xFF000000);
                    g.fill((int) sx - 1, (int) sy - 1, (int) sx + 2, (int) sy + 2, e / 2 == 0 ? 0xFFE0404A : e / 2 == 1 ? 0xFF7BC67B : 0xFF6FA8DC);
                }
            }
        }
        g.disableScissor();
        float prog = visao.progresso();
        if (prog < 1.0F) {
            g.fill(VX + 4, VY + VH - 6, VX + 4 + Math.round((VW - 8) * prog), VY + VH - 4, OURO);
            g.drawString(this.font, "montando blocos… " + Math.round(prog * 100) + "%", VX + 4, VY + VH - 16, APAGADO, true);
        }
        // bussola
        g.drawString(this.font, "X", VX + 4, VY + 4, 0xFFE0404A, true);
        g.drawString(this.font, "Y", VX + 12, VY + 4, 0xFF7BC67B, true);
        g.drawString(this.font, "Z", VX + 20, VY + 4, 0xFF6FA8DC, true);
        if (mx >= VX && mx < VX + VW && my >= VY && my < VY + VH && arrasto3d == 0) {
            dica = "Arraste: girar · roda: zoom · direito: mover câmera · clique numa zona: escolher · arraste a zona: mover"
                    + " (Shift = altura) · bolinhas: tamanho X/Y/Z · clique duplo num bloco: levar a zona até lá";
        }
    }

    /** Ponta do elipsoide na tela: e = 0/1 (+X/−X), 2/3 (+Y/−Y), 4/5 (+Z/−Z). */
    private float[] ponta(SomZona z, int e) {
        double s = e % 2 == 0 ? 1.0D : -1.0D;
        double x = 0.5D + z.dx + (e / 2 == 0 ? s * z.rx : 0);
        double y = 0.5D + z.dy + (e / 2 == 1 ? s * z.ry : 0);
        double zz = 0.5D + z.dz + (e / 2 == 2 ? s * z.rz : 0);
        return visao.naTela(x, y, zz);
    }

    private void linhas3d(BufferBuilder b) {
        // eixos no bloco e o proprio bloco
        seg(b, 0.5, 0.5, 0.5, 2.5, 0.5, 0.5, 0xFFE0404A);
        seg(b, 0.5, 0.5, 0.5, 0.5, 2.5, 0.5, 0xFF7BC67B);
        seg(b, 0.5, 0.5, 0.5, 0.5, 0.5, 2.5, 0xFF6FA8DC);
        caixa(b, 0.0, 0.0, 0.0, 1.0, 1.0, 1.0, OURO);
        for (int i = 0; i < faixas.size(); i++) {
            SomFaixa f = faixas.get(i);
            int c = ClientSom.CORES[i % ClientSom.CORES.length];
            boolean faixaSel = i == faixa;
            for (int zi = 0; zi < f.zonas.size(); zi++) {
                SomZona z = f.zonas.get(zi);
                boolean sel = faixaSel && zi == zona;
                int a = sel ? 0xFF : faixaSel ? 0xB0 : 0x50;
                double cx = 0.5 + z.dx;
                double cy = 0.5 + z.dy;
                double cz = 0.5 + z.dz;
                seg(b, 0.5, 0.5, 0.5, cx, cy, cz, (a / 2 << 24) | 0xE8B04B);
                elipsoide(b, cx, cy, cz, z.rx, z.ry, z.rz, (a << 24) | c, true);
                if (z.cheio > 0.02F) {
                    elipsoide(b, cx, cy, cz, z.rx * z.cheio, z.ry * z.cheio, z.rz * z.cheio, ((a * 3 / 4) << 24) | c, false);
                }
                if (sel) {
                    seg(b, cx - z.rx, cy, cz, cx + z.rx, cy, cz, 0x90E0404A);
                    seg(b, cx, cy - z.ry, cz, cx, cy + z.ry, cz, 0x907BC67B);
                    seg(b, cx, cy, cz - z.rz, cx, cy, cz + z.rz, 0x906FA8DC);
                }
            }
        }
    }

    private static void seg(BufferBuilder b, double x1, double y1, double z1, double x2, double y2, double z2, int argb) {
        b.addVertex((float) x1, (float) y1, (float) z1).setColor(argb);
        b.addVertex((float) x2, (float) y2, (float) z2).setColor(argb);
    }

    private static void caixa(BufferBuilder b, double x1, double y1, double z1, double x2, double y2, double z2, int argb) {
        double[] xs = {x1, x2};
        double[] ys = {y1, y2};
        double[] zs = {z1, z2};
        for (double y : ys) {
            for (double z : zs) {
                seg(b, x1, y, z, x2, y, z, argb);
            }
        }
        for (double x : xs) {
            for (double z : zs) {
                seg(b, x, y1, z, x, y2, z, argb);
            }
        }
        for (double x : xs) {
            for (double y : ys) {
                seg(b, x, y, z1, x, y, z2, argb);
            }
        }
    }

    private static void elipsoide(BufferBuilder b, double cx, double cy, double cz, float rx, float ry, float rz, int argb,
                                  boolean paralelos) {
        int n = 48;
        anel(b, cx, cy, cz, rx, rz, 0, n, argb, 0.0D);
        anel(b, cx, cy, cz, rx, ry, 1, n, argb, 0.0D);
        anel(b, cx, cy, cz, rz, ry, 2, n, argb, 0.0D);
        if (paralelos) {
            double s = Math.sin(Math.toRadians(40.0D));
            double c = Math.cos(Math.toRadians(40.0D));
            int fraco = (((argb >>> 24) * 2 / 3) << 24) | (argb & 0xFFFFFF);
            anel(b, cx, cy, cz, (float) (rx * c), (float) (rz * c), 0, n, fraco, ry * s);
            anel(b, cx, cy, cz, (float) (rx * c), (float) (rz * c), 0, n, fraco, -ry * s);
        }
    }

    private static void anel(BufferBuilder b, double cx, double cy, double cz, float ra, float rb, int plano, int n, int argb,
                             double altura) {
        double px = 0;
        double py = 0;
        double pz = 0;
        for (int i = 0; i <= n; i++) {
            double ang = Math.PI * 2.0D * i / n;
            double a = Math.cos(ang) * ra;
            double c = Math.sin(ang) * rb;
            double x = plano == 2 ? cx : cx + a;
            double y = plano == 0 ? cy + altura : cy + c;
            double z = plano == 0 ? cz + c : plano == 1 ? cz : cz + a;
            if (i > 0) {
                seg(b, px, py, pz, x, y, z, argb);
            }
            px = x;
            py = y;
            pz = z;
        }
    }

    // ---- player de corte ----

    private void player(GuiGraphics g, int mx, int my) {
        SomFaixa f = atual();
        titulo(g, f == null ? "CORTE" : "CORTE · faixa " + (faixa + 1), OX, OY - 12);
        g.fill(OX - 1, OY - 1, OX + OW + 1, OY + OH + 1, BORDA);
        g.fill(OX, OY, OX + OW, OY + OH, CAIXA);
        AudioDecodificado a = audioAtual();
        if (f == null || f.arquivo.isEmpty()) {
            g.drawCenteredString(this.font, "Escolha um áudio para a faixa", OX + OW / 2, OY + OH / 2 - 4, SOMBRA);
            return;
        }
        if (a == null) {
            g.drawCenteredString(this.font, "carregando o áudio…", OX + OW / 2, OY + OH / 2 - 4, APAGADO);
            return;
        }
        double dur = a.segundos();
        float[] picos = a.picos();
        int c = ClientSom.CORES[faixa % ClientSom.CORES.length];
        double de = f.inicioEfetivo(dur);
        double ate = f.fimEfetivo(dur);
        int meio = OY + OH / 2;
        for (int x = 0; x < OW; x++) {
            int i = Math.min(picos.length - 1, x * picos.length / OW);
            int alt = Math.max(1, Math.round(picos[i] * (OH / 2 - 2)));
            double t = (x + 0.5D) / OW * dur;
            boolean dentro = t >= de && t <= ate;
            g.fill(OX + x, meio - alt, OX + x + 1, meio + alt, dentro ? 0xD0000000 | c : 0x40000000 | c);
        }
        int xi = OX + (int) Math.round(de / dur * OW);
        int xf = OX + (int) Math.round(ate / dur * OW);
        g.fill(OX, OY, xi, OY + OH, 0x90000000);
        g.fill(xf, OY, OX + OW, OY + OH, 0x90000000);
        marcador(g, xi, true, arrastoCorte == 1 || (arrastoCorte == 0 && Math.abs(mx - xi) <= 3 && my >= OY && my < OY + OH));
        marcador(g, xf, false, arrastoCorte == 2 || (arrastoCorte == 0 && Math.abs(mx - xf) <= 3 && my >= OY && my < OY + OH));
        if (cursor >= 0) {
            int xc = OX + (int) Math.round(cursor / dur * OW);
            g.fill(xc, OY, xc + 1, OY + OH, 0x80FFFFFF);
        }
        double tocando = ClientSom.posicaoPrevia();
        if (tocando >= 0) {
            int xp = OX + (int) Math.round(tocando / dur * OW);
            g.fill(xp, OY - 2, xp + 1, OY + OH + 2, 0xFFFFFFFF);
        }
        String tempos = "início " + ClientSom.tempo(de) + "  ·  fim " + ClientSom.tempo(ate) + "  ·  trecho "
                + ClientSom.tempo((ate - de) / f.velocidade) + "  ·  total " + ClientSom.tempo(dur);
        g.drawString(this.font, tempos, OX + OW - this.font.width(tempos), OY - 12, APAGADO, false);
        if (tocando >= 0) {
            String agora = ClientSom.tempo(tocando);
            g.drawString(this.font, agora, OX + 242, OY + OH + 8, TEXTO, false);
        } else if (cursor >= 0) {
            g.drawString(this.font, "clique: " + ClientSom.tempo(cursor), OX + 242, OY + OH + 8, APAGADO, false);
        }
        if (mx >= OX && mx < OX + OW && my >= OY && my < OY + OH && arrastoCorte == 0) {
            dica = "Arraste as marcas para cortar onde começa e termina. Clique na onda para escolher um ponto (e ouvir dali).";
        }
    }

    private void marcador(GuiGraphics g, int x, boolean inicio, boolean destaque) {
        int c = destaque ? 0xFFFFFFFF : OURO;
        g.fill(x - (inicio ? 0 : 1), OY - 1, x + (inicio ? 1 : 0), OY + OH + 1, c);
        int dir = inicio ? 1 : -1;
        for (int i = 0; i < 4; i++) {
            int a = x + dir * i;
            g.fill(Math.min(a, a + dir), OY - 1 + i, Math.max(a, a + dir) + (dir < 0 ? 1 : 0), OY + 6 - i, c);
        }
    }

    // ---- propriedades ----

    private void propriedades(GuiGraphics g) {
        SomFaixa f = atual();
        if (f == null) {
            titulo(g, "PROPRIEDADES", PX, 34);
            g.drawString(this.font, "Crie uma faixa com \"+ Nova\"", PX, 60, APAGADO, false);
            g.drawString(this.font, "ou arraste um áudio para cá.", PX, 72, APAGADO, false);
            return;
        }
        g.drawString(this.font, "FAIXA " + (faixa + 1), PX, 34, cor(faixa), false);
        String nome = f.nome.isEmpty() ? "Nenhum áudio escolhido" : f.nome;
        AudioDecodificado a = f.arquivo.isEmpty() ? null : ClientSom.pronto(f.arquivo);
        String dur = a == null ? "" : "  " + ClientSom.tempo(a.segundos());
        g.drawString(this.font, cortar(nome, PW - 44 - this.font.width(dur)), PX + 44, 34, f.nome.isEmpty() ? SOMBRA : TEXTO, false);
        g.drawString(this.font, dur, PX + PW - this.font.width(dur), 34, APAGADO, false);
        if (!enviando.isEmpty()) {
            g.drawString(this.font, "enviando…", PX + PW - this.font.width("enviando…"), 44, OURO, false);
        }
        SomZona z = zonaAtual();
        String tz = "ZONAS";
        g.drawString(this.font, tz, PX, 154, SOMBRA, false);
        if (z != null) {
            String info = "alcance " + blocos(z.alcance());
            g.drawString(this.font, info, PX + PW - this.font.width(info), 154, APAGADO, false);
        }
    }

    private void rodape(GuiGraphics g) {
        int y = H - 18;
        String texto = !dica.isEmpty() ? dica : status;
        int c = !dica.isEmpty() ? APAGADO : corStatus;
        int largura = W - 16 - (60 + 4 + 80) - 8;
        List<net.minecraft.util.FormattedCharSequence> linhas = this.font.split(Component.literal(texto), largura);
        for (int i = 0; i < Math.min(2, linhas.size()); i++) {
            g.drawString(this.font, linhas.get(i), 8, y - (linhas.size() > 1 ? 5 : 0) + i * 10, c, false);
        }
    }

    // ================= mouse e teclado =================

    private boolean dentroDaVista(double x, double y) {
        return x >= VX && x < VX + VW && y >= VY && y < VY + VH;
    }

    private boolean dentroDaOnda(double x, double y) {
        return x >= OX - 3 && x < OX + OW + 3 && y >= OY && y < OY + OH;
    }

    @Override
    public boolean mouseClicked(double mxReal, double myReal, int botao) {
        double mx = vx(mxReal);
        double my = vy(myReal);
        if (digitando != null) {
            confirmarDigitado();
        }
        // botoes primeiro (alguns ficam por cima da vista 3D)
        for (Controle c : controles) {
            if (c.habilitado() && c.dentro(mx, my)) {
                if (botao == 1 && c instanceof Barra b) {
                    digitando = b;
                    digitado = b.textoAtual();
                    return true;
                }
                if (botao == 0 && c.clicar(mx, my)) {
                    segurando = c;
                }
                return true;
            }
        }
        // lista de faixas
        for (int i = 0; i < faixas.size(); i++) {
            int y = 44 + i * 17;
            if (mx >= LX && mx < LX + LW && my >= y && my < y + 15) {
                selecionar(i, 0);
                return true;
            }
        }
        if (dentroDaVista(mx, my) && visao != null) {
            ultimoMx = mx;
            ultimoMy = my;
            if (botao == 1) {
                arrasto3d = 4;
                return true;
            }
            long agora = System.currentTimeMillis();
            boolean duplo = agora - ultimoClique < 300;
            ultimoClique = agora;
            if (duplo && zonaAtual() != null && levarZonaAoBloco(mxReal, myReal)) {
                return true;
            }
            SomZona z = zonaAtual();
            if (z != null) {
                for (int e = 0; e < 6; e++) {
                    float[] t = ponta(z, e);
                    if (t != null && Math.hypot(mx - (t[0] - ox) / k, my - (t[1] - oy) / k) <= 5.0D) {
                        arrasto3d = 3;
                        pontaEixo = e / 2;
                        return true;
                    }
                }
            }
            // zona mais perto do clique (a escolhida tem preferencia)
            int melhorF = -1;
            int melhorZ = -1;
            double melhor = 7.0D;
            for (int i = 0; i < faixas.size(); i++) {
                SomFaixa f = faixas.get(i);
                for (int zi = 0; zi < f.zonas.size(); zi++) {
                    SomZona q = f.zonas.get(zi);
                    float[] t = visao.naTela(0.5D + q.dx, 0.5D + q.dy, 0.5D + q.dz);
                    if (t == null) {
                        continue;
                    }
                    double d = Math.hypot(mx - (t[0] - ox) / k, my - (t[1] - oy) / k) - (i == faixa && zi == zona ? 2 : 0);
                    if (d < melhor) {
                        melhor = d;
                        melhorF = i;
                        melhorZ = zi;
                    }
                }
            }
            if (melhorF >= 0) {
                selecionar(melhorF, melhorZ);
                arrasto3d = 2;
                return true;
            }
            arrasto3d = 1;
            return true;
        }
        if (dentroDaOnda(mx, my) && botao == 0) {
            SomFaixa f = atual();
            AudioDecodificado a = audioAtual();
            if (f != null && a != null) {
                double dur = a.segundos();
                int xi = OX + (int) Math.round(f.inicioEfetivo(dur) / dur * OW);
                int xf = OX + (int) Math.round(f.fimEfetivo(dur) / dur * OW);
                if (Math.abs(mx - xi) <= 3) {
                    arrastoCorte = 1;
                } else if (Math.abs(mx - xf) <= 3) {
                    arrastoCorte = 2;
                } else {
                    cursor = Mth.clamp((mx - OX) / OW, 0.0D, 1.0D) * dur;
                    if (ClientSom.posicaoPrevia() >= 0) {
                        ClientSom.pararPrevia();
                        ouvirOuParar();
                    }
                }
            }
            return true;
        }
        return super.mouseClicked(mxReal, myReal, botao);
    }

    /** Clique duplo num bloco da vista: o centro da zona vai para o espaco em frente a face clicada. */
    private boolean levarZonaAoBloco(double mxReal, double myReal) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return false;
        }
        Vec3[] raio = visao.raioDoMouse(mxReal, myReal);
        Vec3 base = Vec3.atLowerCornerOf(pos);
        Vec3 de = base.add(raio[0]);
        Vec3 ate = de.add(raio[1].scale(visao.raio * 4.0D + visao.distancia));
        BlockHitResult acerto = mc.level.clip(new ClipContext(de, ate, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
        if (acerto.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        BlockPos alvo = acerto.getBlockPos().relative(acerto.getDirection());
        SomZona z = zonaAtual();
        z.dx = alvo.getX() - pos.getX();
        z.dy = alvo.getY() - pos.getY();
        z.dz = alvo.getZ() - pos.getZ();
        aplicar();
        return true;
    }

    @Override
    public boolean mouseDragged(double mxReal, double myReal, int botao, double dxReal, double dyReal) {
        double mx = vx(mxReal);
        double my = vy(myReal);
        if (arrasto3d != 0 && visao != null) {
            double dx = mx - ultimoMx;
            double dy = my - ultimoMy;
            ultimoMx = mx;
            ultimoMy = my;
            SomZona z = zonaAtual();
            if (arrasto3d == 1) {
                visao.girar((float) dx * 0.6F, (float) dy * 0.6F);
            } else if (arrasto3d == 4) {
                // move o foco no plano da tela
                double g = Math.toRadians(visao.giro);
                double passo = visao.distancia * 0.004D;
                Vec3 direita = new Vec3(Math.cos(g), 0.0D, Math.sin(g));
                visao.foco = visao.foco.add(direita.scale(-dx * passo)).add(0.0D, dy * passo, 0.0D);
            } else if (z != null) {
                Vec3[] raio = visao.raioDoMouse(mxReal, myReal);
                Vec3 centro = new Vec3(0.5D + z.dx, 0.5D + z.dy, 0.5D + z.dz);
                if (arrasto3d == 2) {
                    if (hasShiftDown()) {
                        double s = maisPerto(centro, new Vec3(0, 1, 0), raio[0], raio[1]);
                        if (!Double.isNaN(s)) {
                            z.dy = arredondar(z.dy + (float) s);
                        }
                    } else if (Math.abs(raio[1].y) > 1.0E-3D) {
                        double t = (centro.y - raio[0].y) / raio[1].y;
                        if (t > 0) {
                            Vec3 p = raio[0].add(raio[1].scale(t));
                            z.dx = arredondar((float) (p.x - 0.5D));
                            z.dz = arredondar((float) (p.z - 0.5D));
                        }
                    }
                } else if (arrasto3d == 3) {
                    Vec3 eixo = pontaEixo == 0 ? new Vec3(1, 0, 0) : pontaEixo == 1 ? new Vec3(0, 1, 0) : new Vec3(0, 0, 1);
                    double s = maisPerto(centro, eixo, raio[0], raio[1]);
                    if (!Double.isNaN(s)) {
                        float r = Mth.clamp(Math.round(Math.abs(s) * 10.0D) / 10.0F, SomZona.RAIO_MIN, SomZona.RAIO_MAX);
                        raio(pontaEixo, r);
                    }
                }
                z.limitar();
                aplicar();
            }
            return true;
        }
        if (arrastoCorte != 0) {
            SomFaixa f = atual();
            AudioDecodificado a = audioAtual();
            if (f != null && a != null) {
                double dur = a.segundos();
                float t = (float) (Mth.clamp((mx - OX) / OW, 0.0D, 1.0D) * dur);
                t = Math.round(t * 20.0F) / 20.0F;
                if (arrastoCorte == 1) {
                    f.corteInicio = Math.min(t, (float) f.fimEfetivo(dur) - 0.1F);
                    f.corteInicio = Math.max(0.0F, f.corteInicio);
                } else {
                    float fim = Math.max(t, f.corteInicio + 0.1F);
                    f.corteFim = fim >= dur - 0.05D ? 0.0F : fim;
                }
                aplicar();
            }
            return true;
        }
        if (segurando != null) {
            segurando.arrastar(mx);
            return true;
        }
        return super.mouseDragged(mxReal, myReal, botao, dxReal, dyReal);
    }

    private static float arredondar(float v) {
        return Math.round(v * 10.0F) / 10.0F;
    }

    /** Ponto da reta (c + s*eixo) mais perto do raio (o + t*d): devolve s. */
    private static double maisPerto(Vec3 c, Vec3 eixo, Vec3 o, Vec3 d) {
        Vec3 w = c.subtract(o);
        double a = eixo.dot(eixo);
        double b = eixo.dot(d);
        double cc = d.dot(d);
        double dd = eixo.dot(w);
        double e = d.dot(w);
        double den = a * cc - b * b;
        if (Math.abs(den) < 1.0E-6D) {
            return Double.NaN;
        }
        return (b * e - cc * dd) / den;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int botao) {
        arrasto3d = 0;
        arrastoCorte = 0;
        segurando = null;
        return super.mouseReleased(mx, my, botao);
    }

    @Override
    public boolean mouseScrolled(double mxReal, double myReal, double rodaX, double rodaY) {
        double mx = vx(mxReal);
        double my = vy(myReal);
        if (dentroDaVista(mx, my) && visao != null) {
            visao.aproximar(rodaY > 0);
            return true;
        }
        for (Controle c : controles) {
            if (c instanceof Barra b && b.habilitado() && b.dentro(mx, my)) {
                b.rolar(rodaY);
                return true;
            }
        }
        return super.mouseScrolled(mxReal, myReal, rodaX, rodaY);
    }

    @Override
    public boolean keyPressed(int tecla, int codigo, int modificadores) {
        if (digitando != null) {
            if (tecla == GLFW.GLFW_KEY_ENTER || tecla == GLFW.GLFW_KEY_KP_ENTER) {
                confirmarDigitado();
            } else if (tecla == GLFW.GLFW_KEY_ESCAPE) {
                digitando = null;
            } else if (tecla == GLFW.GLFW_KEY_BACKSPACE && !digitado.isEmpty()) {
                digitado = digitado.substring(0, digitado.length() - 1);
            }
            return true;
        }
        if (tecla == GLFW.GLFW_KEY_Z && (modificadores & GLFW.GLFW_MOD_CONTROL) != 0) {
            desfazerTudo();
            return true;
        }
        if (tecla == GLFW.GLFW_KEY_DELETE && atual() != null) {
            removerFaixa();
            return true;
        }
        if (tecla == GLFW.GLFW_KEY_SPACE && audioAtual() != null) {
            ouvirOuParar();
            return true;
        }
        return super.keyPressed(tecla, codigo, modificadores);
    }

    @Override
    public boolean charTyped(char c, int modificadores) {
        if (digitando != null) {
            if ((Character.isDigit(c) || c == '.' || c == ',' || c == '-' || c == '+') && digitado.length() < 12) {
                digitado += c == ',' ? '.' : c;
            }
            return true;
        }
        return super.charTyped(c, modificadores);
    }

    private void confirmarDigitado() {
        Barra b = digitando;
        digitando = null;
        if (b == null || !b.habilitado()) {
            return;
        }
        try {
            b.definir(Float.parseFloat(digitado.replace("+", "")), true);
        } catch (NumberFormatException ignorado) {
            mostrar("Valor inválido: " + digitado, VERMELHO);
        }
    }

    // ================= controles proprios (no visual do CSMP) =================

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

        /** true = continua segurando (arrastar). */
        abstract boolean clicar(double mx, double my);

        void arrastar(double mx) {
        }
    }

    private final class Botao extends Controle {
        private final String texto;
        private final Runnable acao;
        private final Supplier<Boolean> ativo;
        private Supplier<String> rotulo;
        private Supplier<Boolean> marcado;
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

        Botao marcado(Supplier<Boolean> marcado) {
            this.marcado = marcado;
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
            boolean sel = on && marcado != null && marcado.get();
            int fundo = estilo == 1 || sel ? (sobre ? 0xFF8A2430 : 0xFF6E1C26) : (sobre ? 0xFF2E1E24 : 0xFF1E1418);
            int borda = !on ? BORDA : sobre || sel ? OURO : estilo == 1 ? 0xFFC9963E : estilo == 2 ? 0xFF6E2A30 : 0xFF5A4630;
            g.fill(x, y, x + w, y + h, borda);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, on ? fundo : 0xFF140D10);
            String t = rotulo != null ? rotulo.get() : texto;
            int c = !on ? SOMBRA : estilo == 2 && sobre ? 0xFFFF8A8A : sobre || sel ? 0xFFFFFFFF : TEXTO;
            String corte = font.plainSubstrByWidth(t, w - 4);
            g.drawCenteredString(font, corte, x + w / 2, y + (h - 8) / 2, c);
        }

        @Override
        boolean clicar(double mx, double my) {
            Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance
                    .forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.35F));
            acao.run();
            return false;
        }
    }

    private enum Escala { LINEAR, LOG, SIMETRICA }

    private final class Barra extends Controle {
        private final String nome;
        private final Escala escala;
        private final float min;
        private final float max;
        private final float passo;
        private final Supplier<Boolean> ativo;
        private final Supplier<Float> ler;
        private final Consumer<Float> escrever;
        private final Function<Float, String> formato;

        Barra(int x, int y, String nome, Escala escala, float min, float max, float passo, Supplier<Boolean> ativo,
              Supplier<Float> ler, Consumer<Float> escrever, Function<Float, String> formato, String dica) {
            super(x, y, PW, 15);
            this.nome = nome;
            this.escala = escala;
            this.min = min;
            this.max = max;
            this.passo = passo;
            this.ativo = ativo;
            this.ler = ler;
            this.escrever = escrever;
            this.formato = formato;
            this.dica = dica + (dica.contains("digitar") ? "" : " Clique direito para digitar.");
        }

        @Override
        boolean habilitado() {
            return ativo.get();
        }

        /** 0..1 -> valor */
        private float valorDe(float t) {
            t = Mth.clamp(t, 0.0F, 1.0F);
            return switch (escala) {
                case LINEAR -> min + t * (max - min);
                case LOG -> (float) (min * Math.pow(max / min, t));
                case SIMETRICA -> {
                    float u = t * 2.0F - 1.0F;
                    yield (float) (Math.signum(u) * Math.expm1(Math.abs(u) * Math.log1p(max)));
                }
            };
        }

        /** valor -> 0..1 */
        private float posicaoDe(float v) {
            return Mth.clamp(switch (escala) {
                case LINEAR -> (v - min) / (max - min);
                case LOG -> (float) (Math.log(Math.max(min, v) / min) / Math.log(max / min));
                case SIMETRICA -> (float) ((Math.signum(v) * Math.log1p(Math.abs(v)) / Math.log1p(max) + 1.0D) / 2.0D);
            }, 0.0F, 1.0F);
        }

        String textoAtual() {
            float v = ler.get();
            return v == Math.rint(v) ? String.valueOf(Math.round(v)) : String.format(Locale.ROOT, "%.2f", v);
        }

        void definir(float v, boolean digitado) {
            if (!digitado || passo >= 1.0F) {
                v = Math.round(v / passo) * passo;
            }
            escrever.accept(Mth.clamp(v, min, max));
            aplicar();
        }

        void rolar(double roda) {
            float v = ler.get();
            boolean fino = hasShiftDown();
            float delta;
            if (escala == Escala.LINEAR) {
                delta = fino ? passo : Math.max(passo, (max - min) / 100.0F);
            } else {
                delta = fino ? passo : Math.max(passo * 5.0F, Math.abs(v) * 0.1F);
            }
            definir(v + (roda > 0 ? delta : -delta), false);
        }

        @Override
        void desenhar(GuiGraphics g, int mx, int my) {
            boolean on = habilitado();
            boolean sobre = on && (dentro(mx, my) || segurando == this);
            boolean editando = digitando == this;
            g.fill(x, y, x + w, y + h, editando ? OURO : sobre ? OURO_ESCURO : BORDA);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, CAIXA);
            if (!on) {
                g.drawString(font, nome, x + 4, y + 4, SOMBRA, false);
                return;
            }
            float v = ler.get();
            float t = posicaoDe(v);
            int c = ClientSom.CORES[Math.max(0, faixa) % ClientSom.CORES.length];
            int fim = x + 1 + Math.round(t * (w - 2));
            if (escala == Escala.SIMETRICA) {
                int meio = x + 1 + (w - 2) / 2;
                g.fill(Math.min(meio, fim), y + 1, Math.max(meio, fim), y + h - 1, 0x58000000 | c);
                g.fill(meio, y + 1, meio + 1, y + h - 1, 0x50FFFFFF);
            } else {
                g.fillGradient(x + 1, y + 1, fim, y + h - 1, 0x70000000 | c, 0x38000000 | c);
            }
            g.fill(fim - 1, y + 1, fim + 1, y + h - 1, sobre ? 0xFFFFFFFF : OURO);
            g.drawString(font, nome, x + 4, y + 4, TEXTO, false);
            String valor = editando ? digitado + ((System.currentTimeMillis() / 400) % 2 == 0 ? "_" : " ") : formato.apply(v);
            g.drawString(font, valor, x + w - 4 - font.width(valor), y + 4, editando || sobre ? 0xFFFFFFFF : OURO, false);
        }

        @Override
        boolean clicar(double mx, double my) {
            arrastar(mx);
            return true;
        }

        @Override
        void arrastar(double mx) {
            if (!habilitado()) {
                return;
            }
            definir(valorDe((float) ((mx - x - 1) / (w - 2))), false);
        }
    }

    private final class Alternar extends Controle {
        private final String texto;
        private final Supplier<Boolean> ativo;
        private final Supplier<Boolean> ler;
        private final Consumer<Boolean> escrever;

        Alternar(int x, int y, int w, String texto, Supplier<Boolean> ativo, Supplier<Boolean> ler, Consumer<Boolean> escrever,
                 String dica) {
            super(x, y, w, 12);
            this.texto = texto;
            this.ativo = ativo;
            this.ler = ler;
            this.escrever = escrever;
            this.dica = dica;
        }

        @Override
        boolean habilitado() {
            return ativo.get();
        }

        @Override
        void desenhar(GuiGraphics g, int mx, int my) {
            boolean on = habilitado();
            boolean marcado = (on || atual() != null) && ler.get();
            boolean sobre = on && dentro(mx, my);
            g.fill(x, y + 1, x + 10, y + 11, sobre ? OURO : BORDA);
            g.fill(x + 1, y + 2, x + 9, y + 10, CAIXA);
            if (marcado) {
                g.fill(x + 3, y + 4, x + 7, y + 8, on ? OURO : SOMBRA);
            }
            g.drawString(font, font.plainSubstrByWidth(texto, w - 14), x + 14, y + 2, !on ? SOMBRA : marcado ? TEXTO : APAGADO, false);
        }

        @Override
        boolean clicar(double mx, double my) {
            escrever.accept(!ler.get());
            aplicar();
            return false;
        }
    }
}
