package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;
import br.csmp.core.arauto.ArautoCamada;
import br.csmp.core.arauto.Brilho;
import br.csmp.core.arauto.OlhosDoArauto;
import br.csmp.core.arauto.Tubo;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * O corpo do Puro por cima da skin: 1 os olhos acesos em dourado, 2 os pes de luz, 3 o corpo quase todo de luz, 4 so luz,
 * com a coroa de raios atras da nuca. O que e novo aparece aos poucos ({@link PuroCliente#forca}).
 */
public final class PuroCamada extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation PES = textura("pes"), CORPO = textura("corpo"), LUZ = textura("luz"), AURA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/aura_pureza.png");
    private static final int LADOS = 28;

    public PuroCamada(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> pai) {
        super(pai);
    }

    private static ResourceLocation textura(String nome) {
        return ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/puro/" + nome + ".png");
    }

    private static float respira(float idade) {
        return 0.88F + 0.12F * Mth.sin(idade * 0.09F);
    }

    @Override
    public void render(PoseStack pilha, MultiBufferSource buffers, int luz, AbstractClientPlayer p, float balanco,
                       float forcaBalanco, float parcial, float idade, float yawCabeca, float pitchCabeca) {
        int nivel = PuroCliente.nivel(p);
        if (nivel <= 0 || p.isInvisible()) {
            return;
        }
        PlayerModel<AbstractClientPlayer> m = this.getParentModel();
        boolean escondido = ArautoCamada.mostrar(m);
        float r = respira(idade);
        // o sculk que transforma em estatua apaga a luz por onde cobre
        float vivo = 1.0F - br.csmp.core.sculk.EstatuaCliente.tomado(p.getUUID());
        float rosto = 1.0F - br.csmp.core.sculk.EstatuaCliente.cabecaCoberta(p.getUUID());
        float corpo = PuroCliente.forca(p, 3) * vivo, inteiro = PuroCliente.forca(p, 4), tudo = inteiro * vivo;
        float pes = PuroCliente.forca(p, 2) * (1.0F - PuroCliente.forca(p, 3)) * vivo;
        if (pes > 0.0F) {
            for (ModelPart parte : new ModelPart[] {m.leftLeg, m.leftPants, m.rightLeg, m.rightPants}) {
                parte.render(pilha, Tubo.pincel(buffers, Brilho.some(PES)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, alfa(pes));
                parte.render(pilha, Tubo.pincel(buffers, Brilho.de(PES)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, tom(0.55F * pes * r));
            }
        }
        if (corpo > 0.0F && tudo < 1.0F) {
            m.renderToBuffer(pilha, Tubo.pincel(buffers, Brilho.some(CORPO)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, alfa(corpo));
            m.renderToBuffer(pilha, Tubo.pincel(buffers, Brilho.de(CORPO)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, tom(0.30F * corpo * r));
        }
        if (tudo < 1.0F) {
            OlhosDoArauto.Par olhos = OlhosDoArauto.de(p, true);
            float f = PuroCliente.forca(p, 1) * rosto;
            if (olhos != null && f > 0.0F) {
                for (ModelPart parte : new ModelPart[] {m.head, m.hat}) {
                    parte.render(pilha, Tubo.pincel(buffers, Brilho.some(olhos.cor())), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, alfa(f));
                    parte.render(pilha, Tubo.pincel(buffers, Brilho.de(olhos.brilho())), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, tom(f * r));
                }
            }
        }
        if (tudo > 0.0F) {
            m.renderToBuffer(pilha, Tubo.pincel(buffers, Brilho.some(LUZ)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, alfa(tudo));
        }
        if (rosto > vivo && inteiro > 0.0F) {
            for (ModelPart parte : new ModelPart[] {m.head, m.hat}) {
                parte.render(pilha, Tubo.pincel(buffers, Brilho.some(LUZ)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, alfa(inteiro * rosto));
            }
        }
        if (corpo > 0.0F) {
            // as cascas de luz em volta do corpo
            for (int i = 1; i <= 2; i++) {
                float k = 1.0F + (0.05F + 0.02F * tudo) * i;
                float f = (i == 1 ? 0.30F : 0.14F) * corpo * r * (1.0F + 0.5F * tudo);
                pilha.pushPose();
                pilha.translate(0.0F, 0.75F, 0.0F);
                pilha.scale(k, k * 0.99F, k);
                pilha.translate(0.0F, -0.75F, 0.0F);
                m.renderToBuffer(pilha, Tubo.pincel(buffers, RenderType.eyes(AURA)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                        cor(f, f * 0.82F, f * 0.36F));
                pilha.popPose();
            }
        }
        if (inteiro * rosto > 0.0F) {
            aureola(pilha, buffers, m, idade, inteiro * rosto, r);
        }
        if (escondido) {
            ArautoCamada.esconder(m);
        }
    }

    static void braco(PoseStack pilha, MultiBufferSource buffers, ModelPart braco, ModelPart manga, int nivel, float f, float idade) {
        ResourceLocation t = nivel >= 4 ? LUZ : CORPO;
        braco.render(pilha, Tubo.pincel(buffers, Brilho.some(t)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, alfa(f));
        manga.render(pilha, Tubo.pincel(buffers, Brilho.some(t)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, alfa(f));
        braco.render(pilha, Tubo.pincel(buffers, Brilho.de(CORPO)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, tom(0.25F * f * respira(idade)));
    }

    private static final int RAIOS = 8;
    private static final float ANEL_DA_COROA = 0.36F, INCLINA = 0.30F;   // 17 graus

    /** A coroa de raios (pedido do lider, 29/12): um anel fino em pe atras da nuca, com pontas de luz como as de um sol. */
    private static void aureola(PoseStack pilha, MultiBufferSource buffers, PlayerModel<?> m, float idade, float f, float r) {
        pilha.pushPose();
        m.head.translateAndRotate(pilha);
        pilha.translate(0.0F, -0.29F + 0.010F * Mth.sin(idade * 0.07F), 0.38F);
        // em pe, com o topo caido para tras; o giro e lento, so para a luz nao ficar parada
        pilha.mulPose(com.mojang.math.Axis.XP.rotation(Mth.HALF_PI - INCLINA));
        pilha.mulPose(com.mojang.math.Axis.YP.rotation(idade * 0.006F));
        VertexConsumer cheio = Tubo.pincel(buffers, Brilho.some(LUZ));
        anel(pilha.last(), cheio, ANEL_DA_COROA, 0.014F, alfa(f));
        raios(pilha.last(), cheio, idade, f, 0.022F, 0.010F, alfa(f));
        VertexConsumer brilho = Tubo.pincel(buffers, RenderType.eyes(AURA));
        int perto = cor(0.50F * f * r, 0.40F * f * r, 0.16F * f * r), longe = cor(0.18F * f * r, 0.14F * f * r, 0.06F * f * r);
        anel(pilha.last(), brilho, ANEL_DA_COROA, 0.030F, perto);
        raios(pilha.last(), brilho, idade, f, 0.038F, 0.022F, perto);
        anel(pilha.last(), brilho, ANEL_DA_COROA, 0.060F, longe);
        raios(pilha.last(), brilho, idade, f, 0.062F, 0.040F, longe);
        pilha.popPose();
    }

    /** As pontas: piramides finas que saem do anel, uma longa e uma curta, cada uma pulsando no seu tempo. */
    private static void raios(PoseStack.Pose pose, VertexConsumer vc, float idade, float f, float largo, float alto, int cor) {
        float[][] canto = {{-largo, -alto}, {largo, -alto}, {largo, alto}, {-largo, alto}};
        for (int i = 0; i < RAIOS; i++) {
            float a = i * Mth.TWO_PI / RAIOS, c = Mth.cos(a), s = Mth.sin(a);
            float ponta = ANEL_DA_COROA + ((i % 2 == 0 ? 0.30F : 0.17F) + 0.015F * Mth.sin(idade * 0.08F + i * 1.7F)) * f;
            for (int k = 0; k < 4; k++) {
                float[] d = canto[k], e = canto[(k + 1) % 4];
                float[][] q = {{ANEL_DA_COROA, d[0], d[1]}, {ANEL_DA_COROA, e[0], e[1]}, {ponta, 0.0F, 0.0F}, {ponta, 0.0F, 0.0F}};
                float nt = (d[0] + e[0]) / (2 * largo), ny = (d[1] + e[1]) / (2 * alto);
                for (int lado = 0; lado < 2; lado++) {
                    for (int j = 0; j < 4; j++) {
                        float[] v = q[lado == 0 ? j : 3 - j];
                        vc.addVertex(pose, c * v[0] - s * v[1], v[2], s * v[0] + c * v[1]).setColor(cor)
                                .setUv(22.0F / 64.0F + (j == 1 || j == 2 ? 2.0F / 64.0F : 0.0F), 22.0F / 64.0F + (j > 1 ? 2.0F / 64.0F : 0.0F))
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                                .setNormal(pose, -s * nt, ny, c * nt);
                    }
                }
            }
        }
    }

    private static void anel(PoseStack.Pose pose, VertexConsumer vc, float raio, float meia, int cor) {
        float[][] canto = {{-meia, -meia}, {meia, -meia}, {meia, meia}, {-meia, meia}};
        for (int i = 0; i < LADOS; i++) {
            float a = i * Mth.TWO_PI / LADOS, b = (i + 1) * Mth.TWO_PI / LADOS;
            for (int k = 0; k < 4; k++) {
                float[] c = canto[k], d = canto[(k + 1) % 4];
                float nx = (c[0] + d[0]) / (2 * meia), ny = (c[1] + d[1]) / (2 * meia);
                float[][] q = {{a, c[0], c[1]}, {a, d[0], d[1]}, {b, d[0], d[1]}, {b, c[0], c[1]}};
                for (int lado = 0; lado < 2; lado++) {
                    for (int j = 0; j < 4; j++) {
                        float[] v = q[lado == 0 ? j : 3 - j];
                        // um canto da textura que e so luz (o lado do tronco)
                        vc.addVertex(pose, Mth.cos(v[0]) * (raio + v[1]), v[2], Mth.sin(v[0]) * (raio + v[1])).setColor(cor)
                                .setUv(22.0F / 64.0F + (j == 1 || j == 2 ? 2.0F / 64.0F : 0.0F), 22.0F / 64.0F + (j > 1 ? 2.0F / 64.0F : 0.0F))
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                                .setNormal(pose, Mth.cos(a) * nx, ny, Mth.sin(a) * nx);
                    }
                }
            }
        }
    }

    private static int alfa(float f) {
        return (int) (Mth.clamp(f, 0.0F, 1.0F) * 255.0F) << 24 | 0xFFFFFF;
    }

    private static int tom(float f) {
        return cor(f, f, f);
    }

    private static int cor(float r, float g, float b) {
        return 0xFF000000 | (int) (Mth.clamp(r, 0, 1) * 255) << 16 | (int) (Mth.clamp(g, 0, 1) * 255) << 8 | (int) (Mth.clamp(b, 0, 1) * 255);
    }
}
