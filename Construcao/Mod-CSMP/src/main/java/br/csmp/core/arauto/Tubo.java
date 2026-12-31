package br.csmp.core.arauto;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

/**
 * Desenha tubos (ossos, tentaculos, dedos) ao longo de uma linha de pontos, com grossura variando. A textura da a
 * volta no tubo (u) e se repete ao longo dele (v). Tambem desenha cubos e quadrados soltos para o Nucleo.
 */
public final class Tubo {
    static final int LADOS = 6;

    private Tubo() {}

    /**
     * Um pincel que pede o buffer de novo a cada vertice: pode-se alternar entre varios tipos de desenho (osso, sculk,
     * brilho) sem que um feche o outro no meio.
     */
    public static VertexConsumer pincel(net.minecraft.client.renderer.MultiBufferSource fonte, net.minecraft.client.renderer.RenderType tipo) {
        return new VertexConsumer() {
            private VertexConsumer atual;

            @Override
            public VertexConsumer addVertex(float x, float y, float z) {
                atual = fonte.getBuffer(tipo);
                atual.addVertex(x, y, z);
                return this;
            }

            @Override
            public VertexConsumer setColor(int r, int g, int b, int a) {
                atual.setColor(r, g, b, a);
                return this;
            }

            @Override
            public VertexConsumer setUv(float u, float v) {
                atual.setUv(u, v);
                return this;
            }

            @Override
            public VertexConsumer setUv1(int u, int v) {
                atual.setUv1(u, v);
                return this;
            }

            @Override
            public VertexConsumer setUv2(int u, int v) {
                atual.setUv2(u, v);
                return this;
            }

            @Override
            public VertexConsumer setNormal(float x, float y, float z) {
                atual.setNormal(x, y, z);
                return this;
            }
        };
    }

    /**
     * @param pontos  a linha central
     * @param raios   a grossura em cada ponto
     * @param vPorBloco quantas vezes a textura se repete por bloco de comprimento
     */
    public static void desenhar(PoseStack.Pose pose, VertexConsumer vc, List<Vector3f> pontos, float[] raios, int luz, int cor,
                         float vPorBloco) {
        int n = pontos.size();
        if (n < 2) {
            return;
        }
        Vector3f[][] aneis = new Vector3f[n][LADOS];
        Vector3f[][] normais = new Vector3f[n][LADOS];
        float[] v = new float[n];
        Vector3f ref = new Vector3f(0, 1, 0);
        Vector3f lado = null;
        for (int i = 0; i < n; i++) {
            Vector3f t = new Vector3f(pontos.get(Math.min(n - 1, i + 1))).sub(pontos.get(Math.max(0, i - 1)));
            if (t.lengthSquared() < 1.0e-8F) {
                t.set(0, 1, 0);
            }
            t.normalize();
            if (lado == null) {
                if (Math.abs(t.dot(ref)) > 0.9F) {
                    ref.set(1, 0, 0);
                }
                lado = new Vector3f(t).cross(ref).normalize();
            } else {
                // transporte paralelo: o anel nao torce
                lado.sub(new Vector3f(t).mul(lado.dot(t)));
                if (lado.lengthSquared() < 1.0e-8F) {
                    lado = new Vector3f(t).cross(ref).normalize();
                }
                lado.normalize();
            }
            Vector3f cima = new Vector3f(t).cross(lado).normalize();
            for (int k = 0; k < LADOS; k++) {
                double a = Math.PI * 2 * k / LADOS;
                Vector3f nrm = new Vector3f(lado).mul((float) Math.cos(a)).add(new Vector3f(cima).mul((float) Math.sin(a)));
                normais[i][k] = nrm;
                aneis[i][k] = new Vector3f(nrm).mul(raios[i]).add(pontos.get(i));
            }
            v[i] = i == 0 ? 0 : v[i - 1] + pontos.get(i).distance(pontos.get(i - 1)) * vPorBloco;
        }
        for (int i = 0; i < n - 1; i++) {
            for (int k = 0; k < LADOS; k++) {
                int k2 = (k + 1) % LADOS;
                float u1 = k / (float) LADOS, u2 = (k + 1) / (float) LADOS;
                vertice(pose, vc, aneis[i][k], normais[i][k], u1, v[i], luz, cor);
                vertice(pose, vc, aneis[i + 1][k], normais[i + 1][k], u1, v[i + 1], luz, cor);
                vertice(pose, vc, aneis[i + 1][k2], normais[i + 1][k2], u2, v[i + 1], luz, cor);
                vertice(pose, vc, aneis[i][k2], normais[i][k2], u2, v[i], luz, cor);
            }
        }
    }

    private static void vertice(PoseStack.Pose pose, VertexConsumer vc, Vector3f p, Vector3f n, float u, float v, int luz, int cor) {
        vc.addVertex(pose, p.x, p.y, p.z).setColor(cor).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(luz)
                .setNormal(pose, n.x, n.y, n.z);
    }

    /** Um cubo centrado na origem, com a textura inteira em cada face. */
    static void cubo(PoseStack.Pose pose, VertexConsumer vc, float mx, float my, float mz, int luz, int cor) {
        float[][] faces = {
                {0, 0, 1}, {0, 0, -1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
        for (float[] f : faces) {
            Vector3f n = new Vector3f(f[0], f[1], f[2]);
            Vector3f a, b;
            if (f[1] != 0) {
                a = new Vector3f(1, 0, 0);
                b = new Vector3f(0, 0, 1);
            } else if (f[0] != 0) {
                a = new Vector3f(0, 0, 1);
                b = new Vector3f(0, 1, 0);
            } else {
                a = new Vector3f(1, 0, 0);
                b = new Vector3f(0, 1, 0);
            }
            Vector3f c = new Vector3f(n.x * mx, n.y * my, n.z * mz);
            Vector3f ea = new Vector3f(a.x * mx, a.y * my, a.z * mz);
            Vector3f eb = new Vector3f(b.x * mx, b.y * my, b.z * mz);
            Vector3f p1 = new Vector3f(c).sub(ea).sub(eb);
            Vector3f p2 = new Vector3f(c).add(ea).sub(eb);
            Vector3f p3 = new Vector3f(c).add(ea).add(eb);
            Vector3f p4 = new Vector3f(c).sub(ea).add(eb);
            vertice(pose, vc, p1, n, 0, 1, luz, cor);
            vertice(pose, vc, p2, n, 1, 1, luz, cor);
            vertice(pose, vc, p3, n, 1, 0, luz, cor);
            vertice(pose, vc, p4, n, 0, 0, luz, cor);
        }
    }

    /** Um quadrado virado para a camera (o pose ja deve estar virado), de lado {@code 2*m}. */
    public static void quadro(PoseStack.Pose pose, VertexConsumer vc, float m, int luz, int cor) {
        Vector3f n = new Vector3f(0, 0, 1);
        vertice(pose, vc, new Vector3f(-m, -m, 0), n, 0, 1, luz, cor);
        vertice(pose, vc, new Vector3f(m, -m, 0), n, 1, 1, luz, cor);
        vertice(pose, vc, new Vector3f(m, m, 0), n, 1, 0, luz, cor);
        vertice(pose, vc, new Vector3f(-m, m, 0), n, 0, 0, luz, cor);
    }

    /** Quadrado entre quatro pontos (uma membrana). */
    static void membrana(PoseStack.Pose pose, VertexConsumer vc, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int luz, int cor) {
        Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
        vertice(pose, vc, a, n, 0, 0, luz, cor);
        vertice(pose, vc, b, n, 1, 0, luz, cor);
        vertice(pose, vc, c, n, 1, 1, luz, cor);
        vertice(pose, vc, d, n, 0, 1, luz, cor);
    }
}
