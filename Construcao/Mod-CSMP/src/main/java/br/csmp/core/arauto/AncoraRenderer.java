package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

/**
 * A Ancora Solar (refeita em 31/12, na cara da Pureza): um obelisco de marfim com veios de ouro e runas acesas, quatro
 * bracos de ancora cravados no chao e, em cima, um cristal de sol preso por garras, com um anel de raios girando em
 * volta. Do cristal sai um fio de luz ate o Nucleo. Ao apagar, tudo encolhe.
 */
public class AncoraRenderer extends EntityRenderer<AncoraEntity> {
    private static final ResourceLocation CORPO = tex("ancora_solar"), LUZES = tex("ancora_solar_brilho"), OURO = tex("ancora_ouro"),
            FEIXE = tex("feixe_pureza");
    private static final ResourceLocation HALO = NucleoRenderer.tex("halo");
    private static final float SOL = 2.12F;

    public AncoraRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.5F;
    }

    private static ResourceLocation tex(String nome) {
        return ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/" + nome + ".png");
    }

    @Override
    public ResourceLocation getTextureLocation(AncoraEntity e) {
        return CORPO;
    }

    @Override
    public void render(AncoraEntity e, float yaw, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz) {
        float t = e.tickCount + parcial;
        float vida = e.estado() == 1 ? Math.max(0.0F, 1.0F - (e.tempoNoEstado + parcial) / 40.0F) : Mth.clamp(t / 20.0F, 0.0F, 1.0F);
        if (vida <= 0.0F) {
            return;
        }
        vida = Laco.suave(vida);
        int cheio = LightTexture.FULL_BRIGHT;
        int pulsa = tom(vida * (0.75F + 0.25F * Mth.sin(t * 0.12F)));
        pilha.pushPose();
        // o corpo sobe do chao ao ser cravado e afunda ao apagar
        pilha.translate(0.0F, -1.6F * (1.0F - vida), 0.0F);
        VertexConsumer corpo = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(CORPO));
        degrau(pilha.last(), corpo, 0.0F, 0.47F, 0.17F, luz);
        degrau(pilha.last(), corpo, 0.17F, 0.35F, 0.14F, luz);
        coluna(pilha.last(), corpo, 0.31F, 1.46F, 0.235F, 0.145F, 0, 16, 12, 48, luz, 0xFFFFFFFF);
        coluna(pilha.last(), corpo, 1.46F, 1.60F, 0.200F, 0.225F, 16, 16, 32, 24, luz, 0xFFFFFFFF);
        tampa(pilha.last(), corpo, 1.60F, 0.225F, luz);
        // as runas acesas, um fio a frente do marfim
        coluna(pilha.last(), Tubo.pincel(buffers, RenderType.eyes(LUZES)), 0.31F, 1.46F, 0.238F, 0.148F, 0, 16, 12, 48, cheio, pulsa);
        VertexConsumer ouro = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(OURO));
        for (int i = 0; i < 4; i++) {
            pilha.pushPose();
            pilha.mulPose(Axis.YP.rotationDegrees(45.0F + 90.0F * i));
            // o braco: sai do colar, abre e crava no chao com a pata para fora
            curva(pilha.last(), ouro, new float[][] {{0.17F, 1.50F}, {0.52F, 1.32F}, {0.78F, 0.72F}, {0.70F, 0.02F}}, 0.055F, 0.040F, luz);
            curva(pilha.last(), ouro, new float[][] {{0.735F, 0.30F}, {0.84F, 0.32F}, {0.96F, 0.24F}, {1.02F, 0.03F}}, 0.040F, 0.004F, luz);
            // a garra que segura o cristal
            curva(pilha.last(), ouro, new float[][] {{0.14F, 1.58F}, {0.40F, 1.74F}, {0.36F, 2.06F}, {0.17F, 2.28F}}, 0.036F, 0.006F, luz);
            pilha.popPose();
        }
        // o anel de raios
        float sol = SOL + Mth.sin(t * 0.06F) * 0.035F;
        pilha.pushPose();
        pilha.translate(0.0F, sol, 0.0F);
        pilha.mulPose(Axis.YP.rotation(t * 0.02F));
        pilha.mulPose(Axis.ZP.rotation(t * 0.011F));
        List<Vector3f> volta = new ArrayList<>();
        float[] grosso = new float[25];
        for (int k = 0; k <= 24; k++) {
            double a = Math.PI * 2.0D * k / 24;
            volta.add(new Vector3f((float) Math.cos(a) * 0.58F, (float) Math.sin(a) * 0.58F, 0.0F));
            grosso[k] = 0.026F;
        }
        Tubo.desenhar(pilha.last(), ouro, volta, grosso, cheio, 0xFFFFFFFF, 3.0F);
        for (int k = 0; k < 8; k++) {
            float a = Mth.TWO_PI * k / 8, longe = k % 2 == 0 ? 0.90F : 0.76F;
            Vector3f d = new Vector3f(Mth.cos(a), Mth.sin(a), 0.0F);
            Tubo.desenhar(pilha.last(), ouro, List.of(new Vector3f(d).mul(0.57F), new Vector3f(d).mul(0.66F), new Vector3f(d).mul(longe)),
                    new float[] {0.030F, 0.036F, 0.001F}, cheio, 0xFFFFFFFF, 3.0F);
        }
        pilha.popPose();
        // o cristal
        pilha.pushPose();
        pilha.translate(0.0F, sol, 0.0F);
        pilha.pushPose();
        pilha.mulPose(Axis.YP.rotation(-t * 0.045F));
        cristal(pilha.last(), corpo, 0.17F, 0.29F, cheio, 0xFFFFFFFF);
        cristal(pilha.last(), Tubo.pincel(buffers, RenderType.eyes(LUZES)), 0.20F, 0.33F, cheio, pulsa);
        pilha.popPose();
        pilha.mulPose(this.entityRenderDispatcher.cameraOrientation());
        int h = (int) (130 * vida * (0.85F + 0.15F * Mth.sin(t * 0.1F)));
        Tubo.quadro(pilha.last(), Tubo.pincel(buffers, RenderType.eyes(HALO)), 0.85F, cheio,
                0xFF000000 | h << 16 | (h * 4 / 5) << 8 | (h * 2 / 5));
        pilha.popPose();
        // o fio de luz ate o Nucleo
        float alto = ateONucleo(e) - sol - 0.25F;
        if (alto > 0.2F) {
            pilha.translate(0.0F, sol + 0.25F, 0.0F);
            VertexConsumer fio = Tubo.pincel(buffers, RenderType.eyes(FEIXE));
            for (int k = 0; k < 2; k++) {
                float largo = (k == 0 ? 0.07F : 0.17F) * vida, corre = -t * (k == 0 ? 0.06F : 0.03F);
                int cor = tom(vida * (k == 0 ? 0.95F : 0.35F));
                for (int i = 0; i < 4; i++) {
                    float a = i * Mth.PI / 4.0F + t * 0.02F, x = Mth.cos(a) * largo, z = Mth.sin(a) * largo;
                    Vector3f p1 = new Vector3f(-x, 0, -z), p2 = new Vector3f(x, 0, z), p3 = new Vector3f(x, alto, z), p4 = new Vector3f(-x, alto, -z);
                    float v1 = corre % 1.0F + 1.0F, v0 = v1 + alto / 3.0F;
                    face(pilha.last(), fio, p1, p2, p3, p4, 0.0F, v1, 1.0F, v0, cheio, cor);
                    face(pilha.last(), fio, p2, p1, p4, p3, 0.0F, v1, 1.0F, v0, cheio, cor);
                }
            }
        }
        pilha.popPose();
        super.render(e, yaw, parcial, pilha, buffers, luz);
    }

    private static int tom(float f) {
        int v = (int) (255 * Mth.clamp(f, 0.0F, 1.0F));
        return 0xFF000000 | v << 16 | v << 8 | v;
    }

    /** Altura do meio do Nucleo acima da ancora; sem Nucleo por perto (ancora posta por comando), um fio curto. */
    private static float ateONucleo(AncoraEntity e) {
        if (e.tickCount % 20 == 0 || e.nucleoEm < 0.0F) {
            e.nucleoEm = 4.0F;
            for (NucleoEntity n : e.level().getEntitiesOfClass(NucleoEntity.class, new AABB(e.position(), e.position()).inflate(2.0D, 0.0D, 2.0D)
                    .expandTowards(0.0D, 24.0D, 0.0D))) {
                e.nucleoEm = (float) (n.getY(0.5D) - e.getY());
            }
        }
        return e.nucleoEm;
    }

    // ------------------------------------------------------------------ pecas

    private static void degrau(PoseStack.Pose pose, VertexConsumer vc, float y, float m, float alto, int luz) {
        coluna(pose, vc, y, y + alto, m, m - 0.02F, 16, 0, 32, 5, luz, 0xFFFFFFFF);
        tampa(pose, vc, y + alto, m - 0.02F, luz);
    }

    private static void tampa(PoseStack.Pose pose, VertexConsumer vc, float y, float m, int luz) {
        face(pose, vc, new Vector3f(-m, y, m), new Vector3f(m, y, m), new Vector3f(m, y, -m), new Vector3f(-m, y, -m),
                0.0F, 0.25F, 0.25F, 0.0F, luz, 0xFFFFFFFF);
    }

    /** Um tronco de piramide de quatro lados; o desenho vai de (u0, v0) a (u1, v1), em pixels da folha de 64. */
    private static void coluna(PoseStack.Pose pose, VertexConsumer vc, float baixo, float cima, float a, float b, int u0, int v0, int u1, int v1,
                               int luz, int cor) {
        for (int i = 0; i < 4; i++) {
            float s = i == 0 ? 0 : i == 1 ? 1 : i == 2 ? 0 : -1, c = i == 0 ? 1 : i == 2 ? -1 : 0;
            // (s, c): para fora; (c, -s): para o lado
            face(pose, vc, new Vector3f(s * a - c * a, baixo, c * a + s * a), new Vector3f(s * a + c * a, baixo, c * a - s * a),
                    new Vector3f(s * b + c * b, cima, c * b - s * b), new Vector3f(s * b - c * b, cima, c * b + s * b),
                    u0 / 64.0F, v1 / 64.0F, u1 / 64.0F, v0 / 64.0F, luz, cor);
        }
    }

    /** Um cristal de oito lados, alongado para cima. */
    private static void cristal(PoseStack.Pose pose, VertexConsumer vc, float raio, float alto, int luz, int cor) {
        for (int i = 0; i < 4; i++) {
            float a = i * Mth.HALF_PI, b = a + Mth.HALF_PI;
            Vector3f p = new Vector3f(Mth.cos(a) * raio, 0.0F, Mth.sin(a) * raio), q = new Vector3f(Mth.cos(b) * raio, 0.0F, Mth.sin(b) * raio);
            for (int lado = -1; lado <= 1; lado += 2) {
                Vector3f ponta = new Vector3f(0.0F, alto * lado, 0.0F);
                Vector3f x = lado > 0 ? q : p, y = lado > 0 ? p : q;
                face(pose, vc, x, y, ponta, ponta, 40 / 64.0F, 12 / 64.0F, 48 / 64.0F, 0.0F, luz, cor);
            }
        }
    }

    /** Um tubo por quatro pontos [para fora, altura], que afina de {@code r0} a {@code r1}. */
    private static void curva(PoseStack.Pose pose, VertexConsumer vc, float[][] p, float r0, float r1, int luz) {
        List<Vector3f> linha = new ArrayList<>();
        float[] raios = new float[9];
        for (int k = 0; k <= 8; k++) {
            float s = k / 8.0F, n = 1.0F - s;
            float a = n * n * n, b = 3 * n * n * s, c = 3 * n * s * s, d = s * s * s;
            linha.add(new Vector3f(a * p[0][0] + b * p[1][0] + c * p[2][0] + d * p[3][0], a * p[0][1] + b * p[1][1] + c * p[2][1] + d * p[3][1], 0.0F));
            raios[k] = Mth.lerp(s, r0, r1);
        }
        Tubo.desenhar(pose, vc, linha, raios, luz, 0xFFFFFFFF, 3.0F);
    }

    private static void face(PoseStack.Pose pose, VertexConsumer vc, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float u0, float v0, float u1,
                             float v1, int luz, int cor) {
        Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
        n = n.lengthSquared() < 1.0e-9F ? new Vector3f(0, 1, 0) : n.normalize();
        ponto(pose, vc, a, n, u0, v0, luz, cor);
        ponto(pose, vc, b, n, u1, v0, luz, cor);
        ponto(pose, vc, c, n, u1, v1, luz, cor);
        ponto(pose, vc, d, n, u0, v1, luz, cor);
    }

    private static void ponto(PoseStack.Pose pose, VertexConsumer vc, Vector3f p, Vector3f n, float u, float v, int luz, int cor) {
        vc.addVertex(pose, p.x, p.y, p.z).setColor(cor).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(luz)
                .setNormal(pose, n.x, n.y, n.z);
    }

    @Override
    public boolean shouldRender(AncoraEntity e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
        return true;
    }
}
