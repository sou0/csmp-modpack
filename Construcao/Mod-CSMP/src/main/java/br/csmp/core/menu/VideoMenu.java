package br.csmp.core.menu;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Video de fundo do menu, com som sincronizado. Entra no lugar do fundo de imagem do FancyMenu que aponta para
 * "csmp-menu-video.png": enquanto o video carrega (ou se falhar), aparece essa imagem parada.
 * Os quadros sao decodificados numa linha separada; a tela so envia o quadro pronto para a placa de video.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class VideoMenu {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final String MARCA = "csmp-menu-video";
    private static final ResourceLocation TEXTURA = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "menu_video");
    /** Volume do som do video (ainda multiplicado pelo volume Geral do jogo). */
    private static final float VOLUME = 1.0F;
    /** Sem desenhar por esse tempo, o menu fechou: pausa som e decodificacao. */
    private static final long PARADO_APOS = 400_000_000L;

    private enum Estado { NOVO, CARREGANDO, PRONTO, FALHOU }

    private record Quadro(long numero, ByteBuffer pixels) {
        void liberar() {
            STBImage.stbi_image_free(pixels);
        }
    }

    private static final Map<Object, Boolean> FUNDOS = new WeakHashMap<>();
    private static final ArrayBlockingQueue<Quadro> PRONTOS = new ArrayBlockingQueue<>(4);

    private static volatile Estado estado = Estado.NOVO;
    private static volatile PacoteVideo video;
    private static volatile boolean ativo;
    /** Quadro que a tela quer agora, contando todas as voltas (so cresce). */
    private static volatile long desejado;

    private static SomDoVideo som;
    private static Textura textura;
    private static boolean temImagem;
    private static long ultimoDesenho;
    private static long voltas;
    private static double posicaoNoVideo;

    private VideoMenu() {}

    /** O fundo do FancyMenu e o que marcamos para virar video? */
    public static boolean ehOFundo(Object fundo) {
        return FUNDOS.computeIfAbsent(fundo, f -> {
            try {
                Object propriedade = f.getClass().getField("textureSupplier").get(f);
                Object fonte = propriedade.getClass().getMethod("get").invoke(propriedade);
                if (fonte == null) return false;
                return String.valueOf(fonte.getClass().getMethod("getSourceWithPrefix").invoke(fonte)).contains(MARCA);
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOG.warn("[CSMP video] nao reconheci o fundo do FancyMenu: {}", e.toString());
                return false;
            }
        });
    }

    /** Desenha o quadro da vez na tela toda. Falso = ainda nao ha video (o FancyMenu desenha a imagem parada). */
    public static boolean desenhar(GuiGraphics tela) {
        if (estado == Estado.NOVO) carregar();
        if (estado != Estado.PRONTO) return false;
        try {
            avancar();
            enviarQuadro();
            if (!temImagem) return false;
            // cobre a tela inteira sem esticar (corta o que sobrar)
            int larguraTela = tela.guiWidth();
            int alturaTela = tela.guiHeight();
            float escala = Math.max((float) larguraTela / video.largura, (float) alturaTela / video.altura);
            int l = (int) Math.ceil(video.largura * escala);
            int a = (int) Math.ceil(video.altura * escala);
            RenderSystem.enableBlend();
            tela.blit(TEXTURA, (larguraTela - l) / 2, (alturaTela - a) / 2, l, a, 0F, 0F,
                    video.largura, video.altura, video.largura, video.altura);
            return true;
        } catch (RuntimeException e) {
            falhar("desenhar", e);
            return false;
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        if (ativo && System.nanoTime() - ultimoDesenho > PARADO_APOS) {
            ativo = false;
            if (som != null) som.pausar();
        }
    }

    /** Acerta o relogio (posicao do som) e pede o quadro correspondente. */
    private static void avancar() {
        Minecraft mc = Minecraft.getInstance();
        long agora = System.nanoTime();
        double passou = ativo ? Math.min(0.25D, (agora - ultimoDesenho) / 1.0e9D) : 0D;
        ultimoDesenho = agora;
        ativo = true;

        double posicao = -1;
        if (mc.level == null) {
            posicao = som.tocar(VOLUME * mc.options.getSoundSourceVolume(SoundSource.MASTER), posicaoNoVideo);
        } else {
            som.pausar(); // menus dentro do mundo: so a imagem, para nao tocar por cima do jogo
        }
        if (posicao < 0) posicao = (posicaoNoVideo + passou) % video.duracao();
        posicaoNoVideo = posicao;

        long numero = voltas * video.quadros + Math.min(video.quadros - 1, (long) (posicao * video.fps));
        if (numero < desejado - 3) { // o som deu a volta
            voltas++;
            numero += video.quadros;
        }
        desejado = Math.max(desejado, numero);
    }

    private static void enviarQuadro() {
        Quadro escolhido = null;
        for (Quadro q = PRONTOS.peek(); q != null && q.numero() <= desejado; q = PRONTOS.peek()) {
            PRONTOS.poll();
            if (escolhido != null) escolhido.liberar();
            escolhido = q;
        }
        if (escolhido == null) return;
        if (textura == null) {
            textura = new Textura();
            TextureUtil.prepareImage(textura.getId(), video.largura, video.altura);
            textura.setFilter(true, false);
            Minecraft.getInstance().getTextureManager().register(TEXTURA, textura);
        }
        GlStateManager._bindTexture(textura.getId());
        GlStateManager._pixelStore(GL12.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        GlStateManager._texSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, video.largura, video.altura,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, MemoryUtil.memAddress(escolhido.pixels()));
        escolhido.liberar();
        temImagem = true;
    }

    private static void carregar() {
        Path caminho = FMLPaths.CONFIGDIR.get().resolve("csmp").resolve("menu.csmv");
        if (!Files.isRegularFile(caminho)) {
            estado = Estado.FALHOU;
            LOG.warn("[CSMP video] sem o arquivo {}", caminho);
            return;
        }
        estado = Estado.CARREGANDO;
        Thread linha = new Thread(() -> {
            try {
                PacoteVideo aberto = PacoteVideo.abrir(caminho);
                video = aberto;
                som = new SomDoVideo(aberto);
                estado = Estado.PRONTO;
                LOG.info("[CSMP video] pronto: {}x{}, {} quadros a {}/s", aberto.largura, aberto.altura,
                        aberto.quadros, aberto.fps);
                decodificar(aberto);
            } catch (Exception | OutOfMemoryError e) {
                falhar("abrir ou decodificar", e);
            }
        }, "CSMP video do menu");
        linha.setDaemon(true);
        linha.setPriority(Thread.NORM_PRIORITY - 1);
        linha.start();
    }

    /** Vai preparando os proximos quadros; se atrasar, pula para o que a tela quer. */
    private static void decodificar(PacoteVideo aberto) throws Exception {
        long proximo = 0;
        while (estado == Estado.PRONTO) {
            if (!ativo && !PRONTOS.isEmpty()) {
                Thread.sleep(50);
                continue;
            }
            proximo = Math.max(proximo, desejado);
            Quadro quadro = new Quadro(proximo, aberto.decodificar((int) (proximo % aberto.quadros)));
            while (!PRONTOS.offer(quadro, 50, TimeUnit.MILLISECONDS)) {
                if (estado != Estado.PRONTO) {
                    quadro.liberar();
                    return;
                }
            }
            proximo++;
        }
    }

    private static void falhar(String onde, Throwable e) {
        estado = Estado.FALHOU;
        ativo = false;
        LOG.warn("[CSMP video] falhou ao {}; fica a imagem parada", onde, e);
    }

    private static final class Textura extends AbstractTexture {
        @Override
        public void load(ResourceManager recursos) {
            // o conteudo vem do video, quadro a quadro
        }
    }
}
