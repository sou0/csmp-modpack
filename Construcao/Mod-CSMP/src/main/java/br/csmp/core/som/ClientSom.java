package br.csmp.core.som;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

/**
 * Cliente do Emissor de Som: baixa e guarda os audios ({@code .minecraft/csmp_sons_cache}), toca os pontos quando o
 * servidor avisa, e — so para OP segurando o item ou com o editor aberto — desenha as esferas de volume no mundo e
 * mostra na barra de acao o volume que chega onde ele esta.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientSom {
    private ClientSom() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Cores dos pontos (mesma ordem no editor e no mundo). */
    public static final int[] CORES = {
            0xE0404A, 0xE8B04B, 0x3FB8AF, 0x9B6BD6, 0xE07A3A, 0xD65C9B, 0x6FA8DC, 0x7BC67B};
    private static final long MEMORIA_MAX = 256L * 1024 * 1024;

    private static final Set<EmissorSomBE> EMISSORES = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<BlockPos, List<SomInstancia>> TOCANDO = new HashMap<>();
    private static final Map<BlockPos, Integer> GERACAO = new HashMap<>();
    private static final Map<BlockPos, Long> ULTIMO_DISPARO = new HashMap<>();
    private static final List<SomInstancia> TESTE = new ArrayList<>();
    private static final Map<String, CompletableFuture<AudioDecodificado>> MEMORIA = new LinkedHashMap<>(16, 0.75F, true);
    private static final Map<String, Baixando> BAIXANDO = new HashMap<>();

    /** Edicao aberta agora (o mundo desenha esta copia, que ainda nao foi salva). */
    static BlockPos edicaoPos;
    static List<SomPonto> edicaoPontos;
    static int edicaoSelecionado = -1;

    private static int relogio;

    private static final Map<String, Long> FALHOU = new HashMap<>();

    /** Um download em andamento; as partes so sao criadas quando a primeira chega (ai se sabe o total). */
    private static final class Baixando {
        byte[][] partes;
        int recebidas;
        final CompletableFuture<byte[]> fim = new CompletableFuture<>();
    }

    // ---- quem pode ver ----

    public static boolean podeVer() {
        return EmissorSomBlock.ehOp(Minecraft.getInstance().player);
    }

    private static boolean segurandoItem(LocalPlayer jogador) {
        return jogador.getMainHandItem().is(CsmpRegistro.ITEM_EMISSOR_SOM.get())
                || jogador.getOffhandItem().is(CsmpRegistro.ITEM_EMISSOR_SOM.get());
    }

    static void registrar(EmissorSomBE emissor) {
        EMISSORES.add(emissor);
    }

    static void esquecer(EmissorSomBE emissor) {
        EMISSORES.remove(emissor);
    }

    static void abrirEditor(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof EmissorSomBE emissor && podeVer()) {
            mc.setScreen(new EditorSomTela(pos, emissor.pontos()));
        }
    }

    // ---- cache e download ----

    private static Path pastaCache() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("csmp_sons_cache");
    }

    /** Audio pronto para tocar: memoria, senao disco, senao pede ao servidor. */
    static synchronized CompletableFuture<AudioDecodificado> obter(String arquivo) {
        CompletableFuture<AudioDecodificado> pronto = MEMORIA.get(arquivo);
        if (pronto != null) {
            boolean tentarDeNovo = pronto.isCompletedExceptionally()
                    && System.currentTimeMillis() - FALHOU.getOrDefault(arquivo, 0L) > 30_000L;
            if (!tentarDeNovo) {
                return pronto;
            }
        }
        Path local = pastaCache().resolve(arquivo);
        CompletableFuture<byte[]> bytes = CompletableFuture.supplyAsync(() -> {
            try {
                if (Files.isRegularFile(local)) {
                    byte[] dados = Files.readAllBytes(local);
                    if (arquivo.equals(ServerSom.idDe(dados))) {
                        return dados;
                    }
                }
            } catch (IOException ignorado) {
                // cai no download abaixo
            }
            return null;
        }, Util.ioPool()).thenCompose(dados -> dados != null ? CompletableFuture.completedFuture(dados) : baixar(arquivo));
        CompletableFuture<AudioDecodificado> audio = bytes.thenApplyAsync(dados -> {
            try {
                return AudioDecodificado.de(dados);
            } catch (IOException e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, Util.backgroundExecutor());
        audio.whenComplete((a, erro) -> {
            if (erro != null) {
                LOG.warn("[CSMP] Audio {} indisponivel: {}", arquivo, erro.getMessage());
                synchronized (ClientSom.class) {
                    FALHOU.put(arquivo, System.currentTimeMillis());
                }
            }
        });
        MEMORIA.put(arquivo, audio);
        aparar();
        return audio;
    }

    private static void aparar() {
        long total = 0;
        List<String> chaves = new ArrayList<>(MEMORIA.keySet());
        for (int i = chaves.size() - 1; i >= 0; i--) {
            CompletableFuture<AudioDecodificado> f = MEMORIA.get(chaves.get(i));
            AudioDecodificado a = f.isDone() && !f.isCompletedExceptionally() ? f.getNow(null) : null;
            total += a == null ? 0 : a.pcm.length;
            if (total > MEMORIA_MAX) {
                MEMORIA.remove(chaves.get(i));
            }
        }
    }

    /** Pede o arquivo ao servidor (uma vez so, mesmo com varios pontos esperando); desiste em 30 s. */
    private static CompletableFuture<byte[]> baixar(String arquivo) {
        CompletableFuture<byte[]> resultado = new CompletableFuture<>();
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            Baixando b = BAIXANDO.get(arquivo);
            if (b == null) {
                Baixando novo = new Baixando();
                novo.fim.orTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                        .whenComplete((d, e) -> mc.execute(() -> BAIXANDO.remove(arquivo, novo)));
                BAIXANDO.put(arquivo, novo);
                PacketDistributor.sendToServer(new SomPayloads.Pedir(arquivo));
                b = novo;
            }
            b.fim.whenComplete((dados, erro) -> {
                if (erro != null) {
                    resultado.completeExceptionally(erro);
                } else {
                    resultado.complete(dados);
                }
            });
        });
        return resultado;
    }

    static void receberParte(SomPayloads.ArquivoParte p) {
        Baixando b = BAIXANDO.get(p.arquivo());
        if (b == null || p.total() <= 0 || p.parte() < 0 || p.parte() >= p.total()) {
            return;
        }
        if (b.partes == null) {
            b.partes = new byte[p.total()][];
        }
        if (b.partes.length != p.total()) {
            return;
        }
        if (b.partes[p.parte()] == null) {
            b.partes[p.parte()] = p.dados();
            b.recebidas++;
        }
        if (b.recebidas < b.partes.length) {
            return;
        }
        int tamanho = 0;
        for (byte[] parte : b.partes) {
            tamanho += parte.length;
        }
        byte[] dados = new byte[tamanho];
        int pos = 0;
        for (byte[] parte : b.partes) {
            System.arraycopy(parte, 0, dados, pos, parte.length);
            pos += parte.length;
        }
        if (!p.arquivo().equals(ServerSom.idDe(dados))) {
            b.fim.completeExceptionally(new IOException("arquivo corrompido no download"));
            return;
        }
        salvarNoCache(p.arquivo(), dados);
        b.fim.complete(dados);
    }

    private static void salvarNoCache(String arquivo, byte[] dados) {
        Util.ioPool().execute(() -> {
            try {
                Files.createDirectories(pastaCache());
                Path destino = pastaCache().resolve(arquivo);
                if (!Files.exists(destino)) {
                    Files.write(destino, dados);
                }
            } catch (IOException e) {
                LOG.warn("[CSMP] Nao consegui guardar o audio {} no cache", arquivo, e);
            }
        });
    }

    // ---- envio (so OP) ----

    /** Resultado de ler um arquivo do PC: id no servidor, nome e duracao. */
    record Lido(String arquivo, String nome, double segundos, byte[] dados) {}

    /** Le, confere e decodifica o arquivo (fora da thread do jogo). Falha com a mensagem para mostrar ao OP. */
    static CompletableFuture<Lido> ler(Path caminho) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                long tamanho = Files.size(caminho);
                if (tamanho > ServerSom.MAX_BYTES) {
                    throw new IOException("Arquivo grande demais (máximo " + ServerSom.MAX_BYTES / (1024 * 1024) + " MB).");
                }
                byte[] dados = Files.readAllBytes(caminho);
                String arquivo = ServerSom.idDe(dados);
                if (arquivo == null) {
                    throw new IOException("Formato não aceito. Use .ogg, .mp3 ou .wav.");
                }
                AudioDecodificado audio;
                try {
                    audio = AudioDecodificado.de(dados);
                } catch (IOException e) {
                    throw new IOException("Não consegui ler este áudio (" + e.getMessage() + ").");
                }
                String nome = caminho.getFileName().toString();
                synchronized (ClientSom.class) {
                    MEMORIA.put(arquivo, CompletableFuture.completedFuture(audio));
                }
                salvarNoCache(arquivo, dados);
                return new Lido(arquivo, nome, audio.segundos(), dados);
            } catch (IOException e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, Util.ioPool());
    }

    /** Manda o arquivo ao servidor em pedacos. A resposta chega em {@link #enviado}. */
    static void enviar(int envio, Lido lido) {
        byte[] d = lido.dados();
        int total = Math.max(1, (d.length + SomPayloads.PARTE_SUBIDA - 1) / SomPayloads.PARTE_SUBIDA);
        String nome = lido.nome().length() > 64 ? lido.nome().substring(0, 64) : lido.nome();
        for (int i = 0; i < total; i++) {
            int de = i * SomPayloads.PARTE_SUBIDA;
            byte[] parte = java.util.Arrays.copyOfRange(d, de, Math.min(d.length, de + SomPayloads.PARTE_SUBIDA));
            PacketDistributor.sendToServer(new SomPayloads.EnvioParte(envio, nome, i, total, parte));
        }
    }

    static void enviado(SomPayloads.Enviado p) {
        if (Minecraft.getInstance().screen instanceof EditorSomTela tela) {
            tela.envioRespondido(p);
        }
    }

    // ---- tocar ----

    static void tocar(BlockPos pos, boolean ligar) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getBlockEntity(pos) instanceof EmissorSomBE emissor)) {
            return;
        }
        if (!ligar) {
            // os que repetem param; os de uma vez terminam sozinhos. Marca o horario para o "retomar" nao religar
            // antes de o bloco aparecer desligado.
            ULTIMO_DISPARO.put(pos, System.currentTimeMillis());
            pararRepetidos(pos);
            return;
        }
        pararTodos(pos);
        int geracao = GERACAO.merge(pos, 1, Integer::sum);
        ULTIMO_DISPARO.put(pos, System.currentTimeMillis());
        for (SomPonto p : emissor.pontos()) {
            iniciar(pos, p, false, geracao);
        }
    }

    /** Toca a copia em edicao (sem salvar), so para quem esta editando. */
    static void testar(BlockPos pos, List<SomPonto> pontos) {
        pararTeste();
        for (SomPonto p : pontos) {
            iniciar(pos, p.copia(), true, -1);
        }
    }

    static void pararTeste() {
        for (SomInstancia s : TESTE) {
            s.parar();
            Minecraft.getInstance().getSoundManager().stop(s);
        }
        TESTE.clear();
    }

    static boolean testando() {
        TESTE.removeIf(s -> s.isStopped());
        return !TESTE.isEmpty();
    }

    private static void iniciar(BlockPos pos, SomPonto ponto, boolean teste, int geracao) {
        if (ponto.arquivo.isEmpty()) {
            return;
        }
        long pedido = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        obter(ponto.arquivo).whenComplete((audio, erro) -> mc.execute(() -> {
            if (audio == null) {
                return;
            }
            if (!teste && GERACAO.getOrDefault(pos, 0) != geracao) {
                return; // foi disparado de novo (ou o mundo mudou) enquanto baixava
            }
            long esperou = System.currentTimeMillis() - pedido;
            if (!teste && !ponto.repetir && esperou > 8_000L) {
                return; // chegou tarde demais para um som de uma vez so
            }
            SomInstancia som = new SomInstancia(pos, ponto, audio, teste);
            if (teste) {
                TESTE.add(som);
            } else {
                TOCANDO.computeIfAbsent(pos, k -> new ArrayList<>()).add(som);
            }
            int atraso = ponto.atraso - (int) (esperou / 50L);
            if (atraso > 0) {
                mc.getSoundManager().playDelayed(som, atraso);
            } else {
                mc.getSoundManager().play(som);
            }
        }));
    }

    static boolean deveRepetir(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getBlockEntity(pos) instanceof EmissorSomBE emissor && emissor.ligado();
    }

    private static void pararTodos(BlockPos pos) {
        List<SomInstancia> sons = TOCANDO.remove(pos);
        if (sons != null) {
            for (SomInstancia s : sons) {
                s.parar();
                Minecraft.getInstance().getSoundManager().stop(s);
            }
        }
    }

    private static void pararRepetidos(BlockPos pos) {
        List<SomInstancia> sons = TOCANDO.get(pos);
        if (sons != null) {
            for (SomInstancia s : sons) {
                if (s.ponto.repetir) {
                    s.parar();
                    Minecraft.getInstance().getSoundManager().stop(s);
                }
            }
        }
    }

    // ---- tick ----

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        relogio++;
        // limpa o que ja terminou (ou nunca comecou: atraso + folga)
        for (Iterator<List<SomInstancia>> it = TOCANDO.values().iterator(); it.hasNext(); ) {
            List<SomInstancia> sons = it.next();
            sons.removeIf(s -> s.isStopped() || (!mc.getSoundManager().isActive(s) && ++s.semCanal > s.ponto.atraso + 60));
            if (sons.isEmpty()) {
                it.remove();
            }
        }
        if (relogio % 20 == 0) {
            retomarRepetidos(mc);
        }
        if (relogio % 4 == 0 && mc.screen == null && podeVer() && segurandoItem(mc.player)) {
            mostrarVolumeAqui(mc);
        }
    }

    /** Quem chega perto (ou entra no jogo) com a redstone ja ligada ouve os sons que repetem. */
    private static void retomarRepetidos(Minecraft mc) {
        Vec3 ouvido = mc.gameRenderer.getMainCamera().getPosition();
        long agora = System.currentTimeMillis();
        for (EmissorSomBE emissor : new ArrayList<>(EMISSORES)) {
            if (emissor.isRemoved() || !emissor.ligado()) {
                continue;
            }
            BlockPos pos = emissor.getBlockPos();
            if (agora - ULTIMO_DISPARO.getOrDefault(pos, 0L) < 3_000L) {
                continue;
            }
            List<SomInstancia> sons = TOCANDO.get(pos);
            if (sons != null && sons.stream().anyMatch(s -> s.ponto.repetir)) {
                continue;
            }
            if (ouvido.distanceTo(pos.getCenter()) > emissor.alcanceMaximo() + 8.0D) {
                continue;
            }
            ULTIMO_DISPARO.put(pos, agora);
            int geracao = GERACAO.merge(pos, 1, Integer::sum);
            for (SomPonto p : emissor.pontos()) {
                if (p.repetir) {
                    iniciar(pos, p, false, geracao);
                }
            }
        }
    }

    private static void mostrarVolumeAqui(Minecraft mc) {
        Vec3 ouvido = mc.gameRenderer.getMainCamera().getPosition();
        float melhor = 0.0F;
        int melhorPonto = -1;
        BlockPos melhorBloco = null;
        for (EmissorSomBE emissor : new ArrayList<>(EMISSORES)) {
            if (emissor.isRemoved()) {
                continue;
            }
            List<SomPonto> pontos = emissor.pontos();
            for (int i = 0; i < pontos.size(); i++) {
                SomPonto p = pontos.get(i);
                Vec3 c = centro(emissor.getBlockPos(), p);
                float v = p.volumeEm(ouvido.distanceTo(c));
                if (v > melhor) {
                    melhor = v;
                    melhorPonto = i;
                    melhorBloco = emissor.getBlockPos();
                }
            }
        }
        Component msg;
        if (melhorBloco == null) {
            msg = Component.literal("♪ ").withColor(0xE8B04B)
                    .append(Component.literal("Nenhum Emissor de Som chega aqui").withColor(0x9A93A8));
        } else {
            int pct = Math.round(melhor * 100.0F);
            int cor = CORES[melhorPonto % CORES.length];
            msg = Component.literal("♪ ").withColor(0xE8B04B)
                    .append(Component.literal("Volume aqui: ").withColor(0xC9C9C9))
                    .append(Component.literal(pct + "%").withStyle(ChatFormatting.BOLD).withColor(0xFFFFFF))
                    .append(Component.literal("  · ponto " + (melhorPonto + 1)).withColor(cor))
                    .append(Component.literal("  · " + melhorBloco.toShortString()).withColor(0x7A7488));
        }
        mc.gui.setOverlayMessage(msg, false);
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        EMISSORES.clear();
        TOCANDO.clear();
        GERACAO.clear();
        ULTIMO_DISPARO.clear();
        TESTE.clear();
        BAIXANDO.clear();
        edicaoPos = null;
        edicaoPontos = null;
    }

    // ---- visualizacao no mundo ----

    static Vec3 centro(BlockPos bloco, SomPonto p) {
        return new Vec3(bloco.getX() + 0.5D + p.dx, bloco.getY() + 0.5D + p.dy, bloco.getZ() + 0.5D + p.dz);
    }

    @SubscribeEvent
    public static void desenhar(RenderLevelStageEvent evento) {
        if (evento.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !podeVer()) {
            return;
        }
        boolean editando = mc.screen instanceof EditorSomTela && edicaoPos != null;
        if (!editando && !segurandoItem(mc.player)) {
            return;
        }
        Camera camera = evento.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack pilha = evento.getPoseStack();
        pilha.pushPose();
        pilha.translate(-cam.x, -cam.y, -cam.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer linhas = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = pilha.last();

        List<Runnable> rotulos = new ArrayList<>();
        for (EmissorSomBE emissor : new ArrayList<>(EMISSORES)) {
            if (emissor.isRemoved()) {
                continue;
            }
            BlockPos pos = emissor.getBlockPos();
            if (cam.distanceTo(pos.getCenter()) > 160.0D) {
                continue;
            }
            boolean esteEditado = editando && pos.equals(edicaoPos);
            List<SomPonto> pontos = esteEditado ? edicaoPontos : emissor.pontos();
            Vec3 b = pos.getCenter();
            cubo(linhas, pose, b, 0.52D, 0xE8B04B, esteEditado || !editando ? 255 : 110);
            for (int i = 0; i < pontos.size(); i++) {
                SomPonto p = pontos.get(i);
                boolean destaque = !editando || (esteEditado && i == edicaoSelecionado);
                boolean apagado = editando && !destaque;
                int cor = CORES[i % CORES.length];
                Vec3 c = centro(pos, p);
                int a = apagado ? 70 : 255;
                linha(linhas, pose, b, c, 0xE8B04B, apagado ? 50 : 150);
                cubo(linhas, pose, c, 0.18D, cor, a);
                float r100 = p.raioDoVolume(1.0F);
                float r50 = p.raioDoVolume(0.5F);
                if (r100 > 0.05F) {
                    esfera(linhas, pose, c, r100, cor, apagado ? 60 : 235, false);
                }
                esfera(linhas, pose, c, r50, cor, apagado ? 40 : 150, false);
                esfera(linhas, pose, c, p.alcance, cor, apagado ? 25 : 90, true);
                if (cam.distanceTo(c) < 48.0D) {
                    final int indice = i;
                    rotulos.add(() -> rotulo(mc, pilha, buffers, camera, c, p, indice, cor, apagado, destaque && editando));
                }
            }
        }
        buffers.endBatch(RenderType.lines());
        for (Runnable r : rotulos) {
            r.run();
        }
        buffers.endBatch();
        pilha.popPose();
    }

    private static void rotulo(Minecraft mc, PoseStack pilha, MultiBufferSource buffers, Camera camera, Vec3 c,
                               SomPonto p, int indice, int cor, boolean apagado, boolean marcas) {
        Font fonte = mc.font;
        String nome = p.nome.isEmpty() ? "sem áudio" : p.nome;
        String l1 = "● " + (indice + 1) + "  " + nome;
        String l2 = String.format(Locale.ROOT, "%d%%  ·  %.0f blocos  ·  %.2fx%s%s",
                Math.round(p.volume * 100), p.alcance, p.velocidade,
                p.atraso > 0 ? String.format(Locale.ROOT, "  ·  +%.2fs", p.atraso / 20.0F) : "",
                p.repetir ? "  ·  ⟳" : "");
        int alfa = apagado ? 0x70 : 0xFF;
        desenharTexto(fonte, pilha, buffers, camera, c.add(0, 0.75D, 0), l1, (alfa << 24) | cor, 0.025F);
        desenharTexto(fonte, pilha, buffers, camera, c.add(0, 0.5D, 0), l2, (alfa << 24) | 0xD8D0C0, 0.018F);
        if (marcas) {
            // marca cada esfera com o volume dela (100%, 50%, 0%), do lado de quem olha
            Vec3 lado = new Vec3(camera.getLeftVector()).scale(-1.0D);
            float r100 = p.raioDoVolume(1.0F);
            if (r100 > 0.3F) {
                desenharTexto(fonte, pilha, buffers, camera, c.add(lado.scale(r100)), "100%", 0xFF000000 | cor, 0.03F);
            }
            desenharTexto(fonte, pilha, buffers, camera, c.add(lado.scale(p.raioDoVolume(0.5F))), "50%", 0xC0000000 | cor, 0.03F);
            desenharTexto(fonte, pilha, buffers, camera, c.add(lado.scale(p.alcance)), "0%", 0x90000000 | cor, 0.03F);
        }
    }

    private static void desenharTexto(Font fonte, PoseStack pilha, MultiBufferSource buffers, Camera camera, Vec3 onde,
                                      String texto, int argb, float escala) {
        pilha.pushPose();
        pilha.translate(onde.x, onde.y, onde.z);
        pilha.mulPose(camera.rotation());
        pilha.scale(escala, -escala, escala);
        Matrix4f m = pilha.last().pose();
        float x = -fonte.width(texto) / 2.0F;
        fonte.drawInBatch(texto, x, 0.0F, argb, false, m, buffers, Font.DisplayMode.SEE_THROUGH, 0x50100A0E,
                LightTexture.FULL_BRIGHT);
        pilha.popPose();
    }

    private static void linha(VertexConsumer v, PoseStack.Pose pose, Vec3 a, Vec3 b, int cor, int alfa) {
        segmento(v, pose, a.x, a.y, a.z, b.x, b.y, b.z, cor, alfa);
    }

    private static void segmento(VertexConsumer v, PoseStack.Pose pose, double x1, double y1, double z1,
                                 double x2, double y2, double z2, int cor, int alfa) {
        float nx = (float) (x2 - x1);
        float ny = (float) (y2 - y1);
        float nz = (float) (z2 - z1);
        float n = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (n < 1.0E-4F) {
            return;
        }
        nx /= n;
        ny /= n;
        nz /= n;
        int r = (cor >> 16) & 0xFF;
        int g = (cor >> 8) & 0xFF;
        int bl = cor & 0xFF;
        v.addVertex(pose, (float) x1, (float) y1, (float) z1).setColor(r, g, bl, alfa).setNormal(pose, nx, ny, nz);
        v.addVertex(pose, (float) x2, (float) y2, (float) z2).setColor(r, g, bl, alfa).setNormal(pose, nx, ny, nz);
    }

    private static void cubo(VertexConsumer v, PoseStack.Pose pose, Vec3 c, double m, int cor, int alfa) {
        double[] xs = {c.x - m, c.x + m};
        double[] ys = {c.y - m, c.y + m};
        double[] zs = {c.z - m, c.z + m};
        for (double y : ys) {
            for (double z : zs) {
                segmento(v, pose, xs[0], y, z, xs[1], y, z, cor, alfa);
            }
        }
        for (double x : xs) {
            for (double z : zs) {
                segmento(v, pose, x, ys[0], z, x, ys[1], z, cor, alfa);
            }
        }
        for (double x : xs) {
            for (double y : ys) {
                segmento(v, pose, x, y, zs[0], x, y, zs[1], cor, alfa);
            }
        }
    }

    /** Esfera de arame: equador + dois meridianos; a externa ganha tambem dois paralelos (da a ideia de volume). */
    private static void esfera(VertexConsumer v, PoseStack.Pose pose, Vec3 c, float raio, int cor, int alfa,
                               boolean paralelos) {
        int seg = Math.max(32, Math.min(128, (int) (raio * 5.0F)));
        anel(v, pose, c, raio, 0, seg, cor, alfa, 0.0D);
        anel(v, pose, c, raio, 1, seg, cor, alfa, 0.0D);
        anel(v, pose, c, raio, 2, seg, cor, alfa, 0.0D);
        if (paralelos) {
            double h = raio * Math.sin(Math.toRadians(40.0D));
            float rr = (float) (raio * Math.cos(Math.toRadians(40.0D)));
            anel(v, pose, c, rr, 0, seg, cor, alfa * 2 / 3, h);
            anel(v, pose, c, rr, 0, seg, cor, alfa * 2 / 3, -h);
        }
    }

    /** plano 0 = horizontal (XZ, deslocado em Y por {@code altura}), 1 = XY, 2 = ZY. */
    private static void anel(VertexConsumer v, PoseStack.Pose pose, Vec3 c, float raio, int plano, int seg, int cor,
                             int alfa, double altura) {
        double px = 0;
        double py = 0;
        double pz = 0;
        for (int i = 0; i <= seg; i++) {
            double ang = Math.PI * 2.0D * i / seg;
            double a = Math.cos(ang) * raio;
            double b = Math.sin(ang) * raio;
            double x;
            double y;
            double z;
            if (plano == 0) {
                x = c.x + a;
                y = c.y + altura;
                z = c.z + b;
            } else if (plano == 1) {
                x = c.x + a;
                y = c.y + b;
                z = c.z;
            } else {
                x = c.x;
                y = c.y + b;
                z = c.z + a;
            }
            if (i > 0) {
                segmento(v, pose, px, py, pz, x, y, z, cor, alfa);
            }
            px = x;
            py = y;
            pz = z;
        }
    }
}
