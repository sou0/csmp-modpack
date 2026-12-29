package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.lwjgl.opengl.GL11;

/**
 * Os olhos acesos do Arauto (niveis 1 a 3) e do Puro (dourados), pintados em cima dos olhos da skin de cada jogador: a textura da skin e lida
 * uma vez, {@link AcharOlhos} diz onde eles estao e sai daqui uma textura so com eles. Skin sem olhos a vista (mascara,
 * capacete) fica sem: melhor nada do que olhos no lugar errado.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class OlhosDoArauto {
    /** As duas texturas de uma skin; as duas nulas quando nao se achou olho nenhum. */
    public record Par(int textura, ResourceLocation cor, ResourceLocation brilho) {}

    /** Cada time tem as suas cores, entao a mesma skin pode ter dois pares. */
    private record Chave(ResourceLocation skin, boolean puro) {}

    private static final int MAXIMO = 128;
    private static final Map<Chave, Par> PRONTOS = new HashMap<>();
    private static final Map<Chave, Long> TENTAR_EM = new HashMap<>();

    private OlhosDoArauto() {}

    /** null: ainda nao da (a skin esta carregando) ou esta skin nao mostra os olhos. */
    public static Par de(AbstractClientPlayer jogador, boolean puro) {
        Chave skin = new Chave(jogador.getSkin().texture(), puro);
        AbstractTexture textura = Minecraft.getInstance().getTextureManager().getTexture(skin.skin);
        Par par = PRONTOS.get(skin);
        if (par != null && par.textura == textura.getId()) {
            return par.cor == null ? null : par;
        }
        long agora = System.currentTimeMillis();
        if (agora < TENTAR_EM.getOrDefault(skin, 0L)) {
            return null;
        }
        TENTAR_EM.put(skin, agora + 2000L);
        if (PRONTOS.size() >= MAXIMO) {
            limpar();
        } else if (par != null) {
            soltar(par);
            PRONTOS.remove(skin);
        }
        try {
            par = ler(textura.getId(), puro);
        } catch (RuntimeException e) {
            Arauto.LOG.warn("Nao deu para ler a skin {}", skin, e);
            par = new Par(textura.getId(), null, null);
        }
        if (par == null) {
            return null;
        }
        PRONTOS.put(skin, par);
        TENTAR_EM.remove(skin);
        return par.cor == null ? null : par;
    }

    /** null se a textura ainda esta vazia. */
    private static Par ler(int id, boolean puro) {
        GlStateManager._bindTexture(id);
        int largura = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int altura = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (largura < 64 || altura < 32) {
            return null;
        }
        int k = largura / 64;
        int[] rosto = new int[64];
        int[] porBaixo = new int[64];
        boolean[] porFora = new boolean[64];
        boolean vazia = true;
        try (NativeImage imagem = new NativeImage(largura, altura, false)) {
            imagem.downloadTexture(0, false);
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    int base = imagem.getPixelRGBA((8 + x) * k, (8 + y) * k);
                    int fora = imagem.getPixelRGBA((40 + x) * k, (8 + y) * k);
                    boolean cobre = (fora >>> 24) > 127;
                    int c = cobre ? fora : base;
                    vazia &= base >>> 24 == 0;
                    porFora[y * 8 + x] = cobre;
                    rosto[y * 8 + x] = rgb(c);
                    porBaixo[y * 8 + x] = rgb(base);
                }
            }
        }
        if (vazia) {
            return null;
        }
        List<AcharOlhos.Ponto> olhos = AcharOlhos.achar(porBaixo, rosto);
        if (olhos.isEmpty()) {
            return new Par(id, null, null);
        }
        NativeImage cor = new NativeImage(64, 64, true);
        NativeImage brilho = new NativeImage(64, 64, true);
        for (AcharOlhos.Ponto p : olhos) {
            pintar(cor, porFora, p.x(), p.y(), puro ? 0xFFC247 : 0x062A30);
            pintar(brilho, porFora, p.x(), p.y(), puro ? p.claro() ? 0xFFF6CC : 0xFFB62E : p.claro() ? 0xA8FFF8 : 0x1FB9BF);
            if (puro) {
                continue;
            }
            // uma veia escorre do canto de fora de cada olho
            boolean canto = olhos.stream().noneMatch(o -> o.y() == p.y() && (p.x() < 4 ? o.x() < p.x() : o.x() > p.x()));
            int baixo = olhos.stream().filter(o -> o.x() < 4 == p.x() < 4).mapToInt(AcharOlhos.Ponto::y).max().orElse(7);
            if (p.y() == baixo && canto && baixo < 7) {
                pintar(cor, porFora, p.x(), baixo + 1, 0x04121A);
                pintar(brilho, porFora, p.x(), baixo + 1, 0x0C4A50);
            }
        }
        var texturas = Minecraft.getInstance().getTextureManager();
        return new Par(id, texturas.register("csmp_olhos", new DynamicTexture(cor)),
                texturas.register("csmp_olhos_brilho", new DynamicTexture(brilho)));
    }

    /** No rosto e, se a skin tem algo por fora ali (cabelo, oculos), por fora tambem, senao ficaria escondido. */
    private static void pintar(NativeImage imagem, boolean[] porFora, int x, int y, int rgb) {
        int abgr = 0xFF000000 | (rgb & 255) << 16 | (rgb & 0xFF00) | (rgb >> 16 & 255);
        imagem.setPixelRGBA(8 + x, 8 + y, abgr);
        if (porFora[y * 8 + x]) {
            imagem.setPixelRGBA(40 + x, 8 + y, abgr);
        }
    }

    /** A imagem guarda azul-verde-vermelho. */
    private static int rgb(int c) {
        return (c & 255) << 16 | (c & 0xFF00) | (c >> 16 & 255);
    }

    private static void soltar(Par par) {
        if (par.cor != null) {
            var texturas = Minecraft.getInstance().getTextureManager();
            texturas.release(par.cor);
            texturas.release(par.brilho);
        }
    }

    private static void limpar() {
        PRONTOS.values().forEach(OlhosDoArauto::soltar);
        PRONTOS.clear();
        TENTAR_EM.clear();
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        Minecraft.getInstance().execute(OlhosDoArauto::limpar);
    }
}
