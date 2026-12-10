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
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
import net.minecraft.resources.ResourceLocation;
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
 * Cliente do Emissor de Som.
 * <ul>
 *   <li><b>Tocar sincronizado:</b> o servidor manda o estado de cada emissor perto ({@link #estado}); a cada tick
 *       cada faixa e conferida: deve tocar? em que segundo? Quem chega no meio comeca no meio.</li>
 *   <li><b>Ao vivo:</b> volume, zonas e posicao sao lidos a cada tick; mudar corte, velocidade ou atraso recomeca a
 *       faixa no ponto certo. O bloco andando (Create, Sable) leva o som junto.</li>
 *   <li><b>Arquivos:</b> baixa e guarda os audios ({@code .minecraft/csmp_sons_cache}).</li>
 *   <li><b>OP:</b> segurando o item ou com o editor aberto, ve as zonas no mundo e o volume que chega onde esta.</li>
 * </ul>
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientSom {
    private ClientSom() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Cores das faixas (mesma ordem no editor e no mundo). */
    public static final int[] CORES = {
            0xE0404A, 0xE8B04B, 0x3FB8AF, 0x9B6BD6, 0xE07A3A, 0xD65C9B, 0x6FA8DC, 0x7BC67B};
    private static final long MEMORIA_MAX = 256L * 1024 * 1024;

    // ================= estado dos emissores =================

    /** Um emissor como o cliente conhece: o que o servidor mandou, mais a posicao suavizada. */
    static final class Emissor {
        final UUID id;
        ResourceLocation dim;
        BlockPos bloco;
        Vec3 pos;
        Vec3 alvo;
        boolean ligado;
        long inicio = -1L;
        List<SomFaixa> faixas = List.of();
        /** Ate que tick do relogio o Create (aqui no cliente) esta dizendo onde o bloco esta. */
        int andandoAte;
        /** So existe porque o editor abriu (o servidor ainda nao mandou nada). */
        boolean local;
        final Map<Integer, Tocando> tocando = new HashMap<>();

        Emissor(UUID id) {
            this.id = id;
        }
    }

    private static final class Tocando {
        SomInstancia som;
        String assinatura;
        String pendente;
        int pendenteDesde;
    }

    private static final Map<UUID, Emissor> ESTADOS = new HashMap<>();
    /** Blocos carregados (para desenhar quem ainda nao tem audio e achar o bloco do editor). */
    private static final Set<EmissorSomBE> BLOCOS = Collections.newSetFromMap(new WeakHashMap<>());

    private static int relogio;

    // ---- edicao (so OP) ----

    static BlockPos edicaoPos;
    static UUID edicaoId;
    static List<SomFaixa> edicaoFaixas;
    static int edicaoFaixa = -1;
    static int edicaoZona = -1;
    private static boolean edicaoSuja;
    private static int ultimoEnvio;

    // ---- previa do editor ----

    private static SomInstancia previa;
    private static long previaComeco;
    private static double previaDe;
    private static double previaAte;
    private static float previaVelocidade;

    // ---- arquivos ----

    private static final Map<String, CompletableFuture<AudioDecodificado>> MEMORIA = new LinkedHashMap<>(16, 0.75F, true);
    /**
     * O Minecraft so tem 8 canais de streaming para tudo (musica, discos, estas faixas...). Se todo bloco tocasse ao
     * mesmo tempo, quem chegasse por ultimo ficaria sem canal. Por isso so as faixas mais altas tocam (as outras
     * ficam esperando e entram quando uma sai), deixando uns canais livres para a musica do jogo.
     */
    private static final int MAX_FAIXAS_TOCANDO = 6;
    private record Chave(UUID emissor, int faixa) {
    }

    private static Set<Chave> permitidas = Set.of();

    private static final Map<String, Baixando> BAIXANDO = new HashMap<>();
    private static final Map<String, Long> FALHOU = new HashMap<>();

    /** Um download em andamento; as partes so sao criadas quando a primeira chega (ai se sabe o total). */
    private static final class Baixando {
        byte[][] partes;
        int recebidas;
        final CompletableFuture<byte[]> fim = new CompletableFuture<>();
    }

    // ================= quem pode ver =================

    public static boolean podeVer() {
        return EmissorSomBlock.ehOp(Minecraft.getInstance().player);
    }

    private static boolean segurandoItem(LocalPlayer jogador) {
        return jogador.getMainHandItem().is(CsmpRegistro.ITEM_EMISSOR_SOM.get())
                || jogador.getOffhandItem().is(CsmpRegistro.ITEM_EMISSOR_SOM.get());
    }

    static void registrar(EmissorSomBE emissor) {
        BLOCOS.add(emissor);
    }

    static void esquecer(EmissorSomBE emissor) {
        BLOCOS.remove(emissor);
    }

    // ================= pacotes do servidor =================

    static void estado(SomPayloads.Estado p) {
        Emissor e = ESTADOS.get(p.emissor());
        if (e == null) {
            e = new Emissor(p.emissor());
            e.pos = p.pos();
            ESTADOS.put(p.emissor(), e);
        }
        e.local = false;
        e.dim = p.dimensao();
        e.bloco = p.bloco();
        e.alvo = p.pos();
        e.ligado = p.ligado();
        e.inicio = p.inicio();
        e.faixas = p.faixas();
    }

    static void posicao(UUID id, Vec3 pos) {
        Emissor e = ESTADOS.get(id);
        if (e != null) {
            e.alvo = pos;
        }
    }

    static void remover(UUID id) {
        Emissor e = ESTADOS.remove(id);
        if (e != null) {
            pararTodos(e);
        }
    }

    /** O Create, aqui no cliente, moveu o bloco (elevador, contraption). */
    static void andouAqui(UUID id, Vec3 pos) {
        Emissor e = ESTADOS.get(id);
        if (e != null) {
            e.alvo = pos;
            e.andandoAte = relogio + 5;
        }
    }

    // ================= edicao =================

    static void abrirEditor(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof EmissorSomBE emissor && podeVer()) {
            List<SomFaixa> faixas = emissor.faixas();
            Emissor e = emissor.idSalvo() == null ? null : ESTADOS.get(emissor.idSalvo());
            if (e != null && !e.faixas.isEmpty()) {
                faixas = SomFaixa.copiar(e.faixas);
            }
            mc.setScreen(new EditorSomTela(pos, faixas));
        }
    }

    /** Chamado quando o editor entra na tela (depois de a tela anterior sair). */
    static void comecarEdicao(BlockPos pos, List<SomFaixa> faixas) {
        Minecraft mc = Minecraft.getInstance();
        edicaoPos = pos;
        edicaoId = mc.level != null && mc.level.getBlockEntity(pos) instanceof EmissorSomBE be ? be.idSalvo() : null;
        edicaoFaixas = SomFaixa.copiar(faixas);
        edicaoFaixa = faixas.isEmpty() ? -1 : 0;
        edicaoZona = faixas.isEmpty() ? -1 : 0;
        edicaoSuja = false;
    }

    /** O editor mudou algo: vale na hora aqui e vai para o servidor (no maximo a cada 4 ticks). */
    static void editar(List<SomFaixa> faixas) {
        edicaoFaixas = SomFaixa.copiar(faixas);
        edicaoSuja = true;
    }

    static void fecharEdicao() {
        if (edicaoSuja) {
            enviarEdicao();
        }
        edicaoPos = null;
        edicaoId = null;
        edicaoFaixas = null;
        edicaoFaixa = -1;
        edicaoZona = -1;
        pararPrevia();
    }

    private static void enviarEdicao() {
        if (edicaoPos != null && edicaoFaixas != null) {
            PacketDistributor.sendToServer(new SomPayloads.Editar(edicaoPos, SomFaixa.copiar(edicaoFaixas)));
        }
        edicaoSuja = false;
        ultimoEnvio = relogio;
    }

    /** Faixas que valem para o emissor: as da edicao aberta, se for ele; senao as do servidor. */
    private static List<SomFaixa> faixas(Emissor e) {
        if (edicaoFaixas != null && edicaoId != null && edicaoId.equals(e.id)) {
            return edicaoFaixas;
        }
        return e.faixas;
    }

    /** Posicao viva do bloco em edicao (acompanha Create/Sable), ou o centro do bloco. */
    static Vec3 posicaoEdicao() {
        if (edicaoId != null) {
            Emissor e = ESTADOS.get(edicaoId);
            if (e != null && e.pos != null) {
                return e.pos;
            }
        }
        return edicaoPos == null ? Vec3.ZERO : edicaoPos.getCenter();
    }

    // ================= arquivos =================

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

    /** Ja decodificado (sem pedir nada); null se ainda nao. */
    static synchronized AudioDecodificado pronto(String arquivo) {
        CompletableFuture<AudioDecodificado> f = MEMORIA.get(arquivo);
        return f != null && f.isDone() && !f.isCompletedExceptionally() ? f.getNow(null) : null;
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

    /** Pede o arquivo ao servidor (uma vez so, mesmo com varias faixas esperando); desiste em 30 s. */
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
                audio.picos();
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

    // ================= previa do editor =================

    /** Toca um trecho do audio sem posicao (so para quem edita), para achar onde cortar. */
    static void tocarPrevia(AudioDecodificado audio, double de, double ate, double desde, float velocidade, float volume) {
        pararPrevia();
        previa = new SomInstancia(null, 0, audio, de, ate, desde - de, false, velocidade, volume);
        previaComeco = System.currentTimeMillis();
        previaDe = desde;
        previaAte = ate;
        previaVelocidade = velocidade;
        Minecraft.getInstance().getSoundManager().play(previa);
    }

    static void pararPrevia() {
        if (previa != null) {
            previa.parar();
            Minecraft.getInstance().getSoundManager().stop(previa);
            previa = null;
        }
    }

    /** Segundo do audio onde a previa esta, ou -1 se parada. */
    static double posicaoPrevia() {
        if (previa == null) {
            return -1.0D;
        }
        double p = previaDe + (System.currentTimeMillis() - previaComeco) / 1000.0D * previaVelocidade;
        if (p >= previaAte || (previa.vida > 2 && !Minecraft.getInstance().getSoundManager().isActive(previa))) {
            pararPrevia();
            return -1.0D;
        }
        return p;
    }

    // ================= tocar =================

    /** Chamado pela propria instancia a cada tick: posicao e volume ao vivo. */
    static void ajustar(SomInstancia som) {
        Emissor e = ESTADOS.get(som.emissor);
        SomFaixa f = e == null ? null : faixaPorId(faixas(e), som.faixaId);
        if (f == null || e.pos == null) {
            som.volume(0.0F);
            return;
        }
        Vec3 ouvido = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        float fator = f.fator(e.pos, ouvido);
        Vec3 origem = f.origem(e.pos, ouvido);
        // dentro da parte cheia o som envolve (vem "de todo lado"); fora dela vem da direcao da zona
        som.posicionar(fator >= 0.999F ? ouvido : origem, fator * f.volume);
    }

    private static SomFaixa faixaPorId(List<SomFaixa> faixas, int id) {
        for (SomFaixa f : faixas) {
            if (f.id == id) {
                return f;
            }
        }
        return null;
    }

    private static void parar(Tocando t) {
        if (t != null && t.som != null) {
            t.som.parar();
            Minecraft.getInstance().getSoundManager().stop(t.som);
        }
    }

    private static void pararTodos(Emissor e) {
        for (Tocando t : e.tocando.values()) {
            parar(t);
        }
        e.tocando.clear();
    }

    /** Menor distancia normalizada ate uma zona (1 = na borda). */
    private static double perto(SomFaixa f, Vec3 bloco, Vec3 ouvido) {
        double min = Double.MAX_VALUE;
        for (SomZona z : f.zonas) {
            min = Math.min(min, z.distancia(z.centro(bloco), ouvido));
        }
        return min;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        relogio++;
        if (edicaoSuja && relogio - ultimoEnvio >= 4) {
            enviarEdicao();
        }
        if (edicaoFaixas != null && !(mc.screen instanceof EditorSomTela)) {
            fecharEdicao();
        }
        garantirEstadoDaEdicao(mc);
        ResourceLocation dim = mc.level.dimension().location();
        Vec3 ouvido = mc.gameRenderer.getMainCamera().getPosition();
        long agora = mc.level.getGameTime();
        escolherPermitidas(dim, ouvido, agora);
        for (Iterator<Emissor> it = ESTADOS.values().iterator(); it.hasNext(); ) {
            Emissor e = it.next();
            if (!dim.equals(e.dim)) {
                pararTodos(e);
                it.remove();
                continue;
            }
            // estado so local (o editor abriu e o servidor nunca mandou nada): se o bloco sumiu, o cubo some junto
            if (e.local && e.bloco != null && mc.level.isLoaded(e.bloco)
                    && !(mc.level.getBlockEntity(e.bloco) instanceof EmissorSomBE be && e.id.equals(be.idSalvo()))) {
                pararTodos(e);
                it.remove();
                continue;
            }
            moverAlvo(mc, e);
            e.pos = e.pos == null || e.pos.distanceToSqr(e.alvo) > 64.0D ? e.alvo : e.pos.lerp(e.alvo, 0.5D);
            List<SomFaixa> faixas = faixas(e);
            Set<Integer> vistas = new HashSet<>();
            for (SomFaixa f : faixas) {
                vistas.add(f.id);
                conferir(mc, e, f, agora, ouvido);
            }
            for (Iterator<Map.Entry<Integer, Tocando>> t = e.tocando.entrySet().iterator(); t.hasNext(); ) {
                Map.Entry<Integer, Tocando> en = t.next();
                if (!vistas.contains(en.getKey())) {
                    parar(en.getValue());
                    t.remove();
                }
            }
        }
        if (relogio % 4 == 0 && mc.screen == null && podeVer() && segurandoItem(mc.player)) {
            mostrarVolumeAqui(mc, ouvido);
        }
    }

    /** Onde o bloco esta: o Create daqui manda mais; senao o proprio bloco (fora de nave do Sable); senao o servidor. */
    /** Escolhe, entre as faixas que deveriam estar tocando agora, as mais altas (quem ja toca leva uma vantagem). */
    private static void escolherPermitidas(ResourceLocation dim, Vec3 ouvido, long agora) {
        record Candidato(Chave chave, float nota) {
        }
        List<Candidato> candidatos = new ArrayList<>();
        for (Emissor e : ESTADOS.values()) {
            if (!dim.equals(e.dim) || e.pos == null || e.inicio < 0) {
                continue;
            }
            for (SomFaixa f : faixas(e)) {
                AudioDecodificado audio = f.arquivo.isEmpty() ? null : pronto(f.arquivo);
                // ainda nao baixou/decodificou: nao segura canal (e precisa seguir para baixar)
                if (audio == null || perto(f, e.pos, ouvido) > 1.25D
                        || f.posicaoNoAudio(agora - e.inicio, e.ligado, audio.segundos()) < 0.0D) {
                    continue;
                }
                boolean tocando = e.tocando.containsKey(f.id);
                candidatos.add(new Candidato(new Chave(e.id, f.id), f.fator(e.pos, ouvido) * f.volume * (tocando ? 1.3F : 1.0F)));
            }
        }
        int limite = MAX_FAIXAS_TOCANDO - (previa != null ? 1 : 0);
        if (candidatos.size() <= limite) {
            permitidas = candidatos.stream().map(Candidato::chave).collect(java.util.stream.Collectors.toSet());
            return;
        }
        candidatos.sort((x, y) -> Float.compare(y.nota(), x.nota()));
        Set<Chave> escolhidas = new HashSet<>();
        for (int i = 0; i < limite && i < candidatos.size(); i++) {
            escolhidas.add(candidatos.get(i).chave());
        }
        permitidas = escolhidas;
    }

    private static void moverAlvo(Minecraft mc, Emissor e) {
        if (relogio < e.andandoAte) {
            return;
        }
        if (e.bloco != null && mc.level.isLoaded(e.bloco) && mc.level.getBlockEntity(e.bloco) instanceof EmissorSomBE be
                && e.id.equals(be.idSalvo())) {
            e.alvo = SomCompat.projetar(mc.level, Vec3.atCenterOf(e.bloco));
            // o bloco aqui e o mesmo que o servidor mandou (estado do bloco + dados): vale o que chegou por ultimo
            e.ligado = be.ligado();
            e.inicio = be.inicio();
        }
    }

    /** Editando um bloco que o servidor ainda nao sincronizou (sem audio ainda): cria um estado local. */
    private static void garantirEstadoDaEdicao(Minecraft mc) {
        if (edicaoId == null && edicaoPos != null && mc.level.getBlockEntity(edicaoPos) instanceof EmissorSomBE be) {
            edicaoId = be.idSalvo();
        }
        if (edicaoId == null || edicaoPos == null || ESTADOS.containsKey(edicaoId)
                || !(mc.level.getBlockEntity(edicaoPos) instanceof EmissorSomBE be)) {
            return;
        }
        Emissor e = new Emissor(edicaoId);
        e.local = true;
        e.dim = mc.level.dimension().location();
        e.bloco = edicaoPos;
        e.alvo = SomCompat.projetar(mc.level, Vec3.atCenterOf(edicaoPos));
        e.pos = e.alvo;
        e.ligado = be.ligado();
        e.inicio = be.inicio();
        e.faixas = be.faixas();
        ESTADOS.put(edicaoId, e);
    }

    private static void conferir(Minecraft mc, Emissor e, SomFaixa f, long agora, Vec3 ouvido) {
        Tocando t = e.tocando.get(f.id);
        if (f.arquivo.isEmpty() || e.inicio < 0 || e.pos == null) {
            pararEntrada(e, f.id, t);
            return;
        }
        double dist = perto(f, e.pos, ouvido);
        if (dist > (t != null ? 1.25D : 1.1D)) {
            pararEntrada(e, f.id, t);
            return;
        }
        CompletableFuture<AudioDecodificado> futuro = obter(f.arquivo);
        if (!futuro.isDone()) {
            if (t != null && t.som != null && t.som.audio != null && !f.arquivo.equals(t.assinatura.split("\\|")[0])) {
                pararEntrada(e, f.id, t);
            }
            return;
        }
        AudioDecodificado audio = futuro.isCompletedExceptionally() ? null : futuro.getNow(null);
        if (audio == null) {
            pararEntrada(e, f.id, t);
            return;
        }
        double duracao = audio.segundos();
        double pos = f.posicaoNoAudio(agora - e.inicio, e.ligado, duracao);
        if (pos < 0.0D) {
            pararEntrada(e, f.id, t);
            return;
        }
        if (!permitidas.contains(new Chave(e.id, f.id))) {
            // ha faixas mais altas ocupando os canais: esta espera
            pararEntrada(e, f.id, t);
            return;
        }
        String assinatura = f.arquivo + "|" + f.corteInicio + "|" + f.corteFim + "|" + f.velocidade + "|" + f.repetir
                + "|" + f.atraso + "|" + e.inicio;
        if (t != null) {
            t.som.idade++;
            boolean ativo = mc.getSoundManager().isActive(t.som);
            if (assinatura.equals(t.assinatura)) {
                t.pendente = null;
                if (!ativo && t.som.vida == 0 && t.som.idade > 40) {
                    // nunca ganhou canal (o jogo estava cheio): tenta de novo, ja no ponto certo
                    e.tocando.remove(f.id);
                }
                return; // tocando (ou ja terminou e nao deve recomecar)
            }
            boolean soReligou = t.assinatura.substring(0, t.assinatura.lastIndexOf('|'))
                    .equals(assinatura.substring(0, assinatura.lastIndexOf('|')));
            if (!soReligou) {
                // mexendo num controle: espera parar de mexer um instante antes de recomecar
                if (!assinatura.equals(t.pendente)) {
                    t.pendente = assinatura;
                    t.pendenteDesde = relogio;
                    return;
                }
                if (relogio - t.pendenteDesde < 6) {
                    return;
                }
            }
            parar(t);
            e.tocando.remove(f.id);
        }
        float volume = f.fator(e.pos, ouvido) * f.volume;
        Tocando novo = new Tocando();
        novo.assinatura = assinatura;
        e.tocando.put(f.id, novo);
        // o som leva ~1 tick para sair: comeca um pouquinho a frente
        double inicio = f.inicioEfetivo(duracao);
        double fim = f.fimEfetivo(duracao);
        double trecho = fim - inicio;
        double ponto = pos + 0.05D * f.velocidade;
        if (ponto >= trecho) {
            ponto = f.repetir ? ponto % trecho : Math.max(0.0D, trecho - 0.01D);
        }
        novo.som = new SomInstancia(e.id, f.id, audio, inicio, fim, ponto, f.repetir, f.velocidade, volume);
        mc.getSoundManager().play(novo.som);
    }

    private static void pararEntrada(Emissor e, int id, Tocando t) {
        if (t != null) {
            parar(t);
            e.tocando.remove(id);
        }
    }

    // ================= HUD =================

    private static void mostrarVolumeAqui(Minecraft mc, Vec3 ouvido) {
        float melhor = 0.0F;
        int melhorFaixa = -1;
        SomFaixa melhorF = null;
        Emissor melhorE = null;
        for (Emissor e : ESTADOS.values()) {
            if (e.pos == null) {
                continue;
            }
            List<SomFaixa> faixas = faixas(e);
            for (int i = 0; i < faixas.size(); i++) {
                SomFaixa f = faixas.get(i);
                if (f.arquivo.isEmpty()) {
                    continue;
                }
                float v = f.fator(e.pos, ouvido) * f.volume;
                if (v > melhor) {
                    melhor = v;
                    melhorFaixa = i;
                    melhorF = f;
                    melhorE = e;
                }
            }
        }
        Component msg;
        if (melhorE == null) {
            msg = Component.literal("♪ ").withColor(0xE8B04B)
                    .append(Component.literal("Nenhum Emissor de Som chega aqui").withColor(0x9A93A8));
        } else {
            int pct = Math.round(melhor * 100.0F);
            int cor = CORES[melhorFaixa % CORES.length];
            boolean tocando = melhorE.tocando.containsKey(melhorF.id);
            msg = Component.literal("♪ ").withColor(0xE8B04B)
                    .append(Component.literal("Volume aqui: ").withColor(0xC9C9C9))
                    .append(Component.literal(pct + "%").withStyle(ChatFormatting.BOLD).withColor(0xFFFFFF))
                    .append(Component.literal("  · faixa " + (melhorFaixa + 1) + " " + melhorF.nome).withColor(cor))
                    .append(Component.literal(tocando ? "  · tocando" : "  · parada").withColor(0x7A7488));
        }
        mc.gui.setOverlayMessage(msg, false);
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        for (Emissor e : ESTADOS.values()) {
            pararTodos(e);
        }
        ESTADOS.clear();
        BLOCOS.clear();
        BAIXANDO.clear();
        pararPrevia();
        edicaoPos = null;
        edicaoId = null;
        edicaoFaixas = null;
    }

    // ================= visualizacao no mundo =================

    @SubscribeEvent
    public static void desenhar(RenderLevelStageEvent evento) {
        if (evento.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !podeVer()) {
            return;
        }
        boolean editando = mc.screen instanceof EditorSomTela && edicaoFaixas != null;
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

        // o que desenhar: emissores sincronizados (posicao viva) + blocos que ainda nao tem estado
        Map<UUID, Object[]> desenhar = new LinkedHashMap<>();
        for (Emissor e : ESTADOS.values()) {
            if (e.pos != null) {
                desenhar.put(e.id, new Object[] {e.pos, faixas(e)});
            }
        }
        for (EmissorSomBE be : new ArrayList<>(BLOCOS)) {
            if (be.isRemoved() || (be.idSalvo() != null && desenhar.containsKey(be.idSalvo()))) {
                continue;
            }
            boolean este = editando && be.getBlockPos().equals(edicaoPos);
            desenhar.put(be.idSalvo() != null ? be.idSalvo() : UUID.nameUUIDFromBytes(be.getBlockPos().toString().getBytes()),
                    new Object[] {SomCompat.projetar(mc.level, be.getBlockPos().getCenter()), este ? edicaoFaixas : be.faixas()});
        }
        for (Map.Entry<UUID, Object[]> d : desenhar.entrySet()) {
            Vec3 b = (Vec3) d.getValue()[0];
            @SuppressWarnings("unchecked")
            List<SomFaixa> faixas = (List<SomFaixa>) d.getValue()[1];
            if (cam.distanceTo(b) > 256.0D) {
                continue;
            }
            boolean esteEditado = editando && d.getKey().equals(edicaoId);
            cubo(linhas, pose, b, 0.52D, 0.52D, 0.52D, 0xE8B04B, esteEditado || !editando ? 255 : 110);
            for (int i = 0; i < faixas.size(); i++) {
                SomFaixa f = faixas.get(i);
                int cor = CORES[i % CORES.length];
                boolean faixaSel = esteEditado && i == edicaoFaixa;
                for (int zi = 0; zi < f.zonas.size(); zi++) {
                    SomZona z = f.zonas.get(zi);
                    boolean destaque = !editando || (faixaSel && (zi == edicaoZona || edicaoZona < 0));
                    boolean apagado = editando && !faixaSel;
                    Vec3 c = z.centro(b);
                    int a = apagado ? 60 : destaque ? 255 : 150;
                    linha(linhas, pose, b, c, 0xE8B04B, apagado ? 40 : 130);
                    cubo(linhas, pose, c, 0.18D, 0.18D, 0.18D, cor, a);
                    elipsoide(linhas, pose, c, z.rx, z.ry, z.rz, cor, apagado ? 25 : destaque ? 120 : 70, true);
                    float k50 = z.escalaDoVolume(0.5F);
                    elipsoide(linhas, pose, c, z.rx * k50, z.ry * k50, z.rz * k50, cor, apagado ? 35 : destaque ? 150 : 90, false);
                    if (z.cheio > 0.02F) {
                        elipsoide(linhas, pose, c, z.rx * z.cheio, z.ry * z.cheio, z.rz * z.cheio, cor,
                                apagado ? 50 : destaque ? 235 : 130, false);
                    }
                    if (cam.distanceTo(c) < 64.0D && (zi == 0 || faixaSel)) {
                        final int indice = i;
                        final int zona = zi;
                        rotulos.add(() -> rotulo(mc, pilha, buffers, camera, c, f, indice, zona, cor, apagado));
                    }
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

    static String tempo(double s) {
        if (s < 0) {
            s = 0;
        }
        int m = (int) (s / 60);
        return String.format(Locale.ROOT, "%d:%04.1f", m, s - m * 60);
    }

    private static void rotulo(Minecraft mc, PoseStack pilha, MultiBufferSource buffers, Camera camera, Vec3 c,
                               SomFaixa f, int indice, int zona, int cor, boolean apagado) {
        Font fonte = mc.font;
        String nome = f.nome.isEmpty() ? "sem áudio" : f.nome;
        String l1 = "● " + (indice + 1) + (f.zonas.size() > 1 ? "." + (zona + 1) : "") + "  " + nome;
        SomZona z = f.zonas.get(zona);
        String l2 = String.format(Locale.ROOT, "%d%%  ·  %s × %s × %s  ·  %.2fx%s%s%s",
                Math.round(f.volume * 100), num(z.rx), num(z.ry), num(z.rz), f.velocidade,
                f.atraso > 0 ? String.format(Locale.ROOT, "  ·  +%.2fs", f.atraso / 20.0F) : "",
                f.corteInicio > 0 || f.corteFim > 0 ? "  ·  ✂ " + tempo(f.corteInicio) + "–" + (f.corteFim > 0 ? tempo(f.corteFim) : "fim") : "",
                f.repetir ? "  ·  ⟳" : f.pararAoDesligar ? "  ·  ■" : "");
        int alfa = apagado ? 0x70 : 0xFF;
        desenharTexto(fonte, pilha, buffers, camera, c.add(0, 0.75D, 0), l1, (alfa << 24) | cor, 0.025F);
        desenharTexto(fonte, pilha, buffers, camera, c.add(0, 0.5D, 0), l2, (alfa << 24) | 0xD8D0C0, 0.018F);
    }

    static String num(float v) {
        return v >= 100 || v == Math.rint(v) ? String.valueOf(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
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

    static void segmento(VertexConsumer v, PoseStack.Pose pose, double x1, double y1, double z1,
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

    static void cubo(VertexConsumer v, PoseStack.Pose pose, Vec3 c, double mx, double my, double mz, int cor, int alfa) {
        double[] xs = {c.x - mx, c.x + mx};
        double[] ys = {c.y - my, c.y + my};
        double[] zs = {c.z - mz, c.z + mz};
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

    /** Elipsoide de arame: os tres cortes principais; o de fora ganha dois paralelos (da a ideia de volume). */
    static void elipsoide(VertexConsumer v, PoseStack.Pose pose, Vec3 c, float rx, float ry, float rz, int cor, int alfa,
                          boolean paralelos) {
        float maior = Math.max(rx, Math.max(ry, rz));
        int seg = Math.max(32, Math.min(128, (int) (maior * 5.0F)));
        anel(v, pose, c, rx, rz, 0, seg, cor, alfa, 0.0D);
        anel(v, pose, c, rx, ry, 1, seg, cor, alfa, 0.0D);
        anel(v, pose, c, rz, ry, 2, seg, cor, alfa, 0.0D);
        if (paralelos) {
            double s = Math.sin(Math.toRadians(40.0D));
            double k = Math.cos(Math.toRadians(40.0D));
            anel(v, pose, c, (float) (rx * k), (float) (rz * k), 0, seg, cor, alfa * 2 / 3, ry * s);
            anel(v, pose, c, (float) (rx * k), (float) (rz * k), 0, seg, cor, alfa * 2 / 3, -ry * s);
        }
    }

    /** plano 0 = horizontal (XZ, deslocado em Y por {@code altura}), 1 = XY, 2 = ZY. */
    private static void anel(VertexConsumer v, PoseStack.Pose pose, Vec3 c, float ra, float rb, int plano, int seg,
                             int cor, int alfa, double altura) {
        double px = 0;
        double py = 0;
        double pz = 0;
        for (int i = 0; i <= seg; i++) {
            double ang = Math.PI * 2.0D * i / seg;
            double a = Math.cos(ang) * ra;
            double b = Math.sin(ang) * rb;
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
