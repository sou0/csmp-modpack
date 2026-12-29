package br.csmp.core.npc;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * O modelo definitivo do Profeta (capuz, tronco, bracos, manto e mascara de sol, numa malha so), feito pelo lider no BBS
 * e convertido para triangulos. O modelo
 * inteiro vira para onde a cabeca olha, para a mascara acompanhar quem chega perto.
 *
 * As animacoes (pedido do lider, 29/12) dobram a propria malha: parado ele flutua, respira e o manto ondula; de tempos em
 * tempos ({@link #ESPECIAL}) sobe, abre os bracos e a mascara se acende. Embaixo do manto sai a luz que o sustenta, e ele
 * fica mais iluminado quanto mais forte esta a Pureza (/csmp paz clima).
 */
public class ProfetaRenderer extends EntityRenderer<ProfetaEntity> {
    /** Pedacos da malha, pela ordem dos triangulos: capuz, mascara, tronco, os dois bracos e o manto. */
    private static final int MASCARA = 24, TRONCO = 9976, BRACO_D = 10012, BRACO_E = 10036, MANTO = 10060;
    /** A cada quantos ticks vem a animacao especial, e quanto ela dura. */
    private static final int CICLO = 420, ESPECIAL = 130;
    private static final ResourceLocation LUZ = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/luz_profeta.png");

    private final Malha[] partes;

    public ProfetaRenderer(EntityRendererProvider.Context contexto) {
        this(contexto, new Malha("profeta/modelo", "profeta"));
    }

    private ProfetaRenderer(EntityRendererProvider.Context contexto, Malha... partes) {
        super(contexto);
        this.partes = partes;
        this.shadowRadius = 0.5F;
    }

    @Override
    public ResourceLocation getTextureLocation(ProfetaEntity entidade) {
        return partes[0].textura;
    }

    @Override
    public void render(ProfetaEntity entidade, float giro, float parcial, PoseStack pilha, MultiBufferSource buffers,
                       int luz) {
        pilha.pushPose();
        pilha.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(parcial, entidade.yHeadRotO, entidade.yHeadRot)));
        float t = entidade.tickCount + parcial;
        float s = Mth.positiveModulo(t + entidade.getId() * 37.0F, CICLO) - (CICLO - ESPECIAL);
        float especial = s <= 0.0F ? 0.0F : suave(Math.min(s / 28.0F, (ESPECIAL - s) / 34.0F));
        float pureza = br.csmp.core.paz.ClientPaz.claridade();
        float sobe = 0.13F + 0.035F * Mth.sin(t * 0.055F) + 0.20F * especial;
        // com a Pureza forte ele quase nao depende da luz do lugar
        int bloco = Math.max(net.minecraft.client.renderer.LightTexture.block(luz), Math.round(5.0F + 9.0F * pureza + 2.0F * especial));
        int luzDele = net.minecraft.client.renderer.LightTexture.pack(Math.min(15, bloco), net.minecraft.client.renderer.LightTexture.sky(luz));
        pilha.pushPose();
        pilha.translate(0.0F, sobe, 0.0F);
        for (Malha parte : partes) {
            parte.animar(t, especial);
            parte.desenhar(pilha.last(), buffers.getBuffer(RenderType.entityCutoutNoCull(parte.textura)), luzDele, 0, null);
            float corpo = 0.05F + 0.30F * pureza + 0.16F * especial;
            float mascara = 0.10F + 0.25F * pureza + 0.55F * especial * (0.85F + 0.15F * Mth.sin(t * 0.35F));
            parte.desenhar(pilha.last(), buffers.getBuffer(br.csmp.core.arauto.Brilho.de(parte.textura)),
                    net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, 1, new float[] {corpo, mascara});
        }
        pilha.popPose();
        luzDoManto(pilha, buffers, t, sobe, 0.55F + 0.45F * pureza + 0.35F * especial);
        pilha.popPose();
        super.render(entidade, giro, parcial, pilha, buffers, luz);
    }

    private static float suave(float f) {
        f = Mth.clamp(f, 0.0F, 1.0F);
        return f * f * (3.0F - 2.0F * f);
    }

    private static int ouro(float f) {
        f = Mth.clamp(f, 0.0F, 1.0F);
        return 0xFF000000 | (int) (255 * f) << 16 | (int) (222 * f) << 8 | (int) (150 * f);
    }

    /**
     * A luz que o sustenta: um clarao no chao, um veu que desce da barra do manto ate ele, aneis que se abrem devagar e
     * pontos de luz subindo em volta. A textura e um ponto macio (metade de cima) e um degrade (metade de baixo).
     */
    private static void luzDoManto(PoseStack pilha, MultiBufferSource buffers, float t, float sobe, float forca) {
        VertexConsumer vc = buffers.getBuffer(RenderType.eyes(LUZ));
        PoseStack.Pose p = pilha.last();
        float pulsa = 0.88F + 0.12F * Mth.sin(t * 0.08F);
        chao(p, vc, 0.075F, 1.05F, ouro(0.55F * forca * pulsa));
        chao(p, vc, 0.085F, 0.55F, ouro(0.60F * forca * pulsa));
        for (int i = 0; i < 2; i++) {
            float f = Mth.positiveModulo(t / 70.0F + i * 0.5F, 1.0F);
            anel(p, vc, 0.08F, 0.35F + 0.95F * f, 0.07F + 0.05F * f, ouro(0.45F * forca * (1.0F - f) * Math.min(1.0F, f * 5.0F)));
        }
        // o veu: da barra do manto (elipse) ate o chao, com raios de larguras diferentes
        float alto = 0.24F + sobe;
        final int lados = 28;
        for (int camada = 0; camada < 2; camada++) {
            float gira = t * (camada == 0 ? 0.010F : -0.014F), cresce = 1.0F - 0.22F * camada;
            for (int i = 0; i < lados; i++) {
                float a = i * Mth.TWO_PI / lados + gira, b = (i + 1) * Mth.TWO_PI / lados + gira;
                float raio = 0.55F + 0.45F * Mth.sin(i * 2.4F + camada * 1.7F + t * 0.05F);
                int cor = ouro(0.42F * forca * pulsa * raio);
                ponto(p, vc, Mth.cos(a) * 0.36F * cresce, alto, Mth.sin(a) * 0.15F * cresce, 0.02F, 0.52F, cor);
                ponto(p, vc, Mth.cos(b) * 0.36F * cresce, alto, Mth.sin(b) * 0.15F * cresce, 0.98F, 0.52F, cor);
                ponto(p, vc, Mth.cos(b) * 0.55F * cresce, 0.07F, Mth.sin(b) * 0.36F * cresce, 0.98F, 0.98F, cor);
                ponto(p, vc, Mth.cos(a) * 0.55F * cresce, 0.07F, Mth.sin(a) * 0.36F * cresce, 0.02F, 0.98F, cor);
            }
        }
        // pontos de luz que sobem em espiral e somem no alto do manto
        for (int i = 0; i < 9; i++) {
            float f = Mth.positiveModulo(t / (75.0F + i * 6.0F) + i * 0.37F, 1.0F);
            float ang = i * 2.4F + f * 3.4F, longe = 0.62F - 0.16F * f;
            pilha.pushPose();
            pilha.translate(Mth.cos(ang) * longe, 0.05F + 1.25F * f, Mth.sin(ang) * longe * 0.8F);
            float m = 0.045F * (0.7F + 0.5F * Mth.sin(i * 1.9F + t * 0.2F));
            int cor = ouro(1.1F * forca * Mth.sin(f * Mth.PI));
            PoseStack.Pose q = pilha.last();
            // tres quadrados cruzados: aparece de qualquer lado sem precisar virar para a camera
            quadrado(q, vc, m, 0, cor);
            quadrado(q, vc, m, 1, cor);
            quadrado(q, vc, m, 2, cor);
            pilha.popPose();
        }
    }

    private static void quadrado(PoseStack.Pose p, VertexConsumer vc, float m, int eixo, int cor) {
        float[][] c = {{-m, -m, 0.0F, 0.0F}, {m, -m, 1.0F, 0.0F}, {m, m, 1.0F, 0.48F}, {-m, m, 0.0F, 0.48F}};
        for (float[] k : c) {
            ponto(p, vc, eixo == 1 ? 0.0F : k[0], eixo == 2 ? 0.0F : k[1], eixo == 0 ? 0.0F : eixo == 1 ? k[0] : k[1], k[2], k[3], cor);
        }
    }

    private static void chao(PoseStack.Pose p, VertexConsumer vc, float y, float m, int cor) {
        ponto(p, vc, -m, y, -m, 0.0F, 0.0F, cor);
        ponto(p, vc, -m, y, m, 0.0F, 0.48F, cor);
        ponto(p, vc, m, y, m, 1.0F, 0.48F, cor);
        ponto(p, vc, m, y, -m, 1.0F, 0.0F, cor);
    }

    /** Um anel deitado, macio nas duas bordas. */
    private static void anel(PoseStack.Pose p, VertexConsumer vc, float y, float raio, float meia, int cor) {
        final int lados = 32;
        for (int i = 0; i < lados; i++) {
            float a = i * Mth.TWO_PI / lados, b = (i + 1) * Mth.TWO_PI / lados;
            for (int k = -1; k <= 1; k += 2) {
                float fora = raio + k * meia;
                ponto(p, vc, Mth.cos(a) * raio, y, Mth.sin(a) * raio, 0.3F, 0.52F, cor);
                ponto(p, vc, Mth.cos(b) * raio, y, Mth.sin(b) * raio, 0.7F, 0.52F, cor);
                ponto(p, vc, Mth.cos(b) * fora, y, Mth.sin(b) * fora, 0.7F, 0.98F, cor);
                ponto(p, vc, Mth.cos(a) * fora, y, Mth.sin(a) * fora, 0.3F, 0.98F, cor);
            }
        }
    }

    private static void ponto(PoseStack.Pose p, VertexConsumer vc, float x, float y, float z, float u, float v, int cor) {
        vc.addVertex(p, x, y, z).setColor(cor).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(net.minecraft.client.renderer.LightTexture.FULL_BRIGHT).setNormal(p, 0.0F, 1.0F, 0.0F);
    }

    /** Uma parte do modelo: triangulos com 8 numeros por vertice (posicao, textura e normal). */
    private static final class Malha {
        private static final int POR_VERTICE = 8;
        private static final int POR_TRIANGULO = 3 * POR_VERTICE;

        private final ResourceLocation textura;
        private final float[] dados;
        /** Os mesmos numeros na pose do momento. */
        private final float[] vivos;

        private Malha(String malha, String nomeDaTextura) {
            this.textura = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/" + nomeDaTextura + ".png");
            String caminho = "/assets/" + CsmpMod.ID + "/model/" + malha + ".mesh";
            try (InputStream entrada = ProfetaRenderer.class.getResourceAsStream(caminho)) {
                if (entrada == null) {
                    throw new IOException("falta " + caminho);
                }
                FloatBuffer numeros = ByteBuffer.wrap(entrada.readAllBytes()).asFloatBuffer();
                this.dados = new float[numeros.remaining()];
                numeros.get(this.dados);
                this.vivos = this.dados.clone();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private void animar(float t, float esp) {
            float respira = Mth.sin(t * 0.07F);
            // a cabeca pende devagar; na especial, ergue o rosto
            float cx = 0.035F * Mth.sin(t * 0.043F) - 0.24F * esp, cz = 0.045F * Mth.sin(t * 0.031F) * (1.0F - esp);
            // os bracos: junto do corpo, respirando; na especial, abertos e com as palmas para cima
            float bz = 0.05F + 0.025F * respira + (1.05F + 0.05F * Mth.sin(t * 0.11F)) * esp;
            float bx = -0.05F * Mth.sin(t * 0.05F) - 0.42F * esp;
            float mascara = 1.0F + 0.012F * respira + 0.10F * esp;
            float[] v = new float[6];
            for (int i = 0; i < dados.length; i += POR_VERTICE) {
                int tri = i / POR_TRIANGULO;
                float x = dados[i], y = dados[i + 1], z = dados[i + 2];
                v[3] = dados[i + 5];
                v[4] = dados[i + 6];
                v[5] = dados[i + 7];
                if (tri < TRONCO) {
                    if (tri >= MASCARA) {
                        x *= mascara;
                        y = 1.90F + (y - 1.90F) * mascara;
                        z += 0.02F * esp;
                    }
                    v[0] = x;
                    v[1] = y - 1.68F;
                    v[2] = z;
                    girarX(v, cx);
                    girarZ(v, cz);
                    v[1] += 1.68F + 0.008F * respira;
                } else if (tri < BRACO_D) {
                    float f = 1.0F + 0.018F * respira + 0.03F * esp;
                    v[0] = x * f;
                    v[1] = y;
                    v[2] = z * f;
                } else if (tri < MANTO) {
                    int lado = tri < BRACO_E ? 1 : -1;
                    v[0] = x - lado * 0.29F;
                    v[1] = y - 1.60F;
                    v[2] = z;
                    girarX(v, bx);
                    girarZ(v, lado * bz);
                    v[0] += lado * 0.29F;
                    v[1] += 1.60F + 0.010F * respira;
                } else {
                    // o manto solto: quanto mais perto da barra, mais ondula e mais se abre
                    float k = Mth.clamp((1.0F - y) / 0.8F, 0.0F, 1.0F);
                    k *= k;
                    float abre = 1.0F + k * (0.06F * Mth.sin(t * 0.06F) + 0.16F * esp);
                    v[0] = x * abre + k * 0.030F * Mth.sin(t * 0.075F + y * 4.0F + z * 6.0F);
                    v[1] = y + k * 0.022F * Mth.sin(t * 0.09F + x * 9.0F);
                    v[2] = z * abre + k * (0.050F * Mth.sin(t * 0.065F + x * 5.0F) - 0.03F);
                }
                vivos[i] = v[0];
                vivos[i + 1] = v[1];
                vivos[i + 2] = v[2];
                vivos[i + 5] = v[3];
                vivos[i + 6] = v[4];
                vivos[i + 7] = v[5];
            }
        }

        /** Gira posicao e normal (v[0..2] e v[3..5]) em volta do eixo x. */
        private static void girarX(float[] v, float a) {
            float c = Mth.cos(a), s = Mth.sin(a);
            for (int i = 0; i < 6; i += 3) {
                float y = v[i + 1], z = v[i + 2];
                v[i + 1] = y * c - z * s;
                v[i + 2] = y * s + z * c;
            }
        }

        private static void girarZ(float[] v, float a) {
            float c = Mth.cos(a), s = Mth.sin(a);
            for (int i = 0; i < 6; i += 3) {
                float x = v[i], y = v[i + 1];
                v[i] = x * c - y * s;
                v[i + 1] = x * s + y * c;
            }
        }

        /** {@code brilho}: quanto acender o corpo e a mascara (nulo: o desenho normal). */
        private void desenhar(PoseStack.Pose pose, VertexConsumer saida, int luz, int camada, float[] brilho) {
            float[] dados = this.vivos;
            for (int t = 0; t + POR_TRIANGULO <= dados.length; t += POR_TRIANGULO) {
                int tri = t / POR_TRIANGULO;
                int cor = camada == 0 ? -1 : ouro(tri >= MASCARA && tri < TRONCO ? brilho[1] : brilho[0]);
                // o desenho de entidades usa quadrados: o terceiro vertice vai duas vezes
                for (int canto = 0; canto < 4; canto++) {
                    int i = t + Math.min(canto, 2) * POR_VERTICE;
                    saida.addVertex(pose, dados[i], dados[i + 1], dados[i + 2])
                            .setColor(cor)
                            .setUv(dados[i + 3], dados[i + 4])
                            .setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(luz)
                            .setNormal(pose, dados[i + 5], dados[i + 6], dados[i + 7]);
                }
            }
        }
    }
}
