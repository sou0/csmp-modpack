package br.csmp.core.arauto;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** O que cresce no corpo das variacoes do nivel 4: as asas do Rapina; as garras e a mandibula do Carniceiro. */
public class FormaCamada extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation ASA = NucleoRenderer.tex("asa");
    private static final ResourceLocation ASA_BRILHO = NucleoRenderer.tex("asa_brilho");
    /** Ticks de uma batida de asas. */
    static final int BATIDA = 16;
    /** Dobrada e aberta, em graus a partir do lado, para cima: braco, antebraco e os quatro dedos da asa. */
    private static final float[] DOBRADA = {-62, 98, -78, -83, -88, -94}, ABERTA = {34, 12, 24, -12, -42, -72};
    private static final float[] OSSOS = {0.55F, 0.78F, 1.35F, 1.30F, 1.12F, 0.92F};
    private static final int PASSOS = 6;

    /** Por jogador: quanto a asa esta aberta, quanto bate, e a idade do ultimo quadro. */
    private static final Map<Integer, float[]> ASAS = new HashMap<>();

    public FormaCamada(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> pai) {
        super(pai);
    }

    static void limpar() {
        ASAS.clear();
    }

    /** -1 a 1: desce depressa, sobe devagar. */
    static float batida(float idade) {
        float f = Mth.positiveModulo(idade, BATIDA) / BATIDA;
        return f < 0.4F ? Mth.cos(f / 0.4F * Mth.PI) : -Mth.cos((f - 0.4F) / 0.6F * Mth.PI);
    }

    /** Quanto do que cresce ja saiu do corpo: um calombo que lateja, e rompe passando um pouco do tamanho. */
    private static float cresce(AbstractClientPlayer p, int gesto, float parcial) {
        float t = Gestos.tempo(p, gesto, parcial);
        if (t < 0.0F) {
            return 1.0F;
        }
        if (t < Formas.ROMPE - 2) {
            return t < 20.0F ? 0.0F : 0.10F * Mth.clamp((t - 20.0F) / 30.0F, 0.0F, 1.0F) * (1.0F + 0.35F * Mth.sin(t * 0.9F));
        }
        float f = Mth.clamp((t - Formas.ROMPE + 2) / 22.0F, 0.0F, 1.0F) - 1.0F;
        return Mth.lerp(1.0F + 2.7F * f * f * f + 1.7F * f * f, 0.10F, 1.0F);
    }

    @Override
    public void render(PoseStack pilha, MultiBufferSource buffers, int luz, AbstractClientPlayer p, float balanco,
                       float forcaBalanco, float parcial, float idade, float yawCabeca, float pitchCabeca) {
        int forma = Formas.forma(p);
        if (forma == 0 || p.isInvisible()) {
            return;
        }
        PlayerModel<AbstractClientPlayer> m = this.getParentModel();
        if (forma == Formas.RAPINA) {
            float c = cresce(p, Gestos.MUTA_RAPINA, parcial);
            if (c > 0.01F) {
                pilha.pushPose();
                m.body.translateAndRotate(pilha);
                asas(pilha.last(), buffers, luz, p, idade, c);
                pilha.popPose();
            }
            if (GarraEntity.levando(p)) {
                garrasQueLevam(pilha.last(), buffers, luz, p, idade);
            }
            return;
        }
        float c = cresce(p, Gestos.MUTA_CARNICEIRO, parcial);
        if (c <= 0.01F) {
            return;
        }
        float[] fura = {Gestos.tempo(p, Gestos.PERFURAR, parcial), Gestos.tempo(p, Gestos.PERFURAR_E, parcial)};
        float morde = Gestos.tempo(p, Gestos.MORDER, parcial);
        for (int lado = -1; lado <= 1; lado += 2) {
            pilha.pushPose();
            (lado < 0 ? m.rightArm : m.leftArm).translateAndRotate(pilha);
            float t = fura[lado < 0 ? 0 : 1];
            garras(pilha.last(), buffers, luz, lado, idade, c, estica(t));
            pilha.popPose();
            if (t >= 0.0F) {
                rasgo(pilha.last(), buffers, lado, t);
            }
        }
        pilha.pushPose();
        m.head.translateAndRotate(pilha);
        float abre = 0.10F + 0.05F * Mth.sin(idade * 0.09F);
        if (morde >= 0.0F) {
            abre = morde < 7.0F ? Mth.lerp(Laco.suave(morde / 7.0F), abre, 1.0F)
                    : morde < 10.0F ? Mth.lerp((morde - 7.0F) / 3.0F, 1.0F, 0.0F) : 0.02F;
        }
        float muta = Gestos.tempo(p, Gestos.MUTA_CARNICEIRO, parcial);
        if (muta >= Formas.ROMPE) {
            abre = Math.max(abre, Mth.clamp((86.0F - muta) / 14.0F, 0.0F, 1.0F));
        }
        mandibula(pilha.last(), buffers, luz, idade, c, abre);
        pilha.popPose();
    }

    // ------------------------------------------------------------------ as asas

    private static void asas(PoseStack.Pose pose, MultiBufferSource buffers, int luz, AbstractClientPlayer p, float idade, float cresce) {
        boolean plana = p.isFallFlying(), paira = Gestos.pairando(p);
        boolean muta = cresce != 1.0F;
        float[] e = ASAS.computeIfAbsent(p.getId(), k -> new float[] {0.0F, 0.0F, idade});
        float dt = Mth.clamp(idade - e[2], 0.0F, 4.0F);
        e[2] = idade;
        e[0] = Mth.lerp(1.0F - (float) Math.pow(0.78D, dt), e[0], plana || paira || muta ? 1.0F : 0.0F);
        e[1] = Mth.lerp(1.0F - (float) Math.pow(0.80D, dt), e[1], paira ? 1.0F : 0.0F);
        float abre = Laco.suave(e[0]), bate = e[1];
        float solta = Mth.sin(idade * 0.07F);
        VertexConsumer osso = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(NucleoRenderer.TENTACULO));
        VertexConsumer pele = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(ASA));
        VertexConsumer brilho = Tubo.pincel(buffers, RenderType.eyes(ASA_BRILHO));
        int pulso = ArautoCamada.pulso(idade);
        for (int lado = -1; lado <= 1; lado += 2) {
            Vector3f ombro = new Vector3f(lado * 0.09F, 0.16F, 0.12F);
            float[] ang = new float[6];
            for (int i = 0; i < 6; i++) {
                // cada osso responde a batida um pouco depois do anterior
                float atraso = i < 2 ? i * 1.2F : 2.4F + (i - 2) * 0.35F;
                ang[i] = Mth.lerp(abre, DOBRADA[i], ABERTA[i]) + batida(idade - atraso) * bate * (i < 2 ? 24.0F : 17.0F)
                        + solta * (1.0F - bate) * (1.0F + i * 0.5F);
            }
            // para tras: dobrada fica junto das costas; planando, um V aberto; batendo, varre para tras e para a frente
            float varre = Mth.lerp(abre, 0.10F, plana ? 0.16F + 0.03F * solta : 0.30F + 0.32F * bate * batida(idade - 1.5F));
            Vector3f cotovelo = ponta(ombro, ang[0], OSSOS[0] * cresce, lado, varre);
            Vector3f pulsoAsa = ponta(cotovelo, ang[1], OSSOS[1] * cresce, lado, varre);
            Vector3f[][] dedos = new Vector3f[4][];
            for (int d = 0; d < 4; d++) {
                Vector3f fim = ponta(pulsoAsa, ang[2 + d], OSSOS[2 + d] * cresce, lado, varre * (1.0F + d * 0.12F));
                dedos[d] = curva(pulsoAsa, fim, 0.10F * cresce * lado);
            }
            Vector3f quadril = new Vector3f(lado * 0.07F, 0.16F + 0.50F * Math.min(1.0F, cresce), 0.13F);
            Vector3f meio = new Vector3f(dedos[3][PASSOS]).lerp(quadril, 0.5F).lerp(cotovelo, 0.16F);
            Vector3f[] colunaMeio = curva(cotovelo, meio, 0.0F), colunaCorpo = curva(ombro, quadril, 0.0F);
            for (VertexConsumer vc : new VertexConsumer[] {pele, brilho}) {
                int l = vc == pele ? luz : LightTexture.FULL_BRIGHT, cor = vc == pele ? 0xFFFFFFFF : pulso;
                for (int d = 0; d < 3; d++) {
                    pano(pose, vc, dedos[d], dedos[d + 1], pulsoAsa, 0.16F, d * 0.25F, l, cor);
                }
                pano(pose, vc, dedos[3], colunaMeio, cotovelo, 0.10F, 0.75F, l, cor);
                pano(pose, vc, colunaMeio, colunaCorpo, ombro, 0.05F, 0.0F, l, cor);
            }
            float g = Math.min(1.0F, cresce * 1.4F);
            Tubo.desenhar(pose, osso, List.of(ombro, new Vector3f(ombro).lerp(cotovelo, 0.5F), cotovelo),
                    new float[] {0.060F * g, 0.048F * g, 0.052F * g}, luz, 0xFFFFFFFF, 5.0F);
            Tubo.desenhar(pose, osso, List.of(cotovelo, new Vector3f(cotovelo).lerp(pulsoAsa, 0.5F), pulsoAsa),
                    new float[] {0.050F * g, 0.036F * g, 0.044F * g}, luz, 0xFFFFFFFF, 5.0F);
            float[] raios = new float[PASSOS + 1];
            for (int k = 0; k <= PASSOS; k++) {
                raios[k] = Mth.lerp(k / (float) PASSOS, 0.030F, 0.007F) * g;
            }
            for (Vector3f[] dedo : dedos) {
                Tubo.desenhar(pose, osso, List.of(dedo), raios, luz, 0xFFFFFFFF, 5.0F);
            }
            // a garra do pulso
            Vector3f garra = ponta(pulsoAsa, ang[1] + 35.0F, 0.20F * cresce, lado, -0.6F);
            Tubo.desenhar(pose, Tubo.pincel(buffers, RenderType.entityCutoutNoCull(NucleoRenderer.OSSO)),
                    List.of(pulsoAsa, new Vector3f(pulsoAsa).lerp(garra, 0.6F), garra), new float[] {0.032F * g, 0.020F * g, 0.003F}, luz,
                    0xFFFFFFFF, 3.0F);
        }
    }

    /** No espaco do tronco, y cresce para baixo e z para as costas. */
    private static Vector3f ponta(Vector3f de, float graus, float tamanho, int lado, float varre) {
        float a = graus * Mth.DEG_TO_RAD;
        float fora = Mth.cos(a) * tamanho;
        return new Vector3f(de.x + lado * fora * Mth.cos(varre), de.y - Mth.sin(a) * tamanho, de.z + Math.abs(fora) * Mth.sin(varre) + 0.015F);
    }

    private static Vector3f[] curva(Vector3f a, Vector3f b, float barriga) {
        Vector3f[] r = new Vector3f[PASSOS + 1];
        for (int k = 0; k <= PASSOS; k++) {
            float s = k / (float) PASSOS;
            r[k] = new Vector3f(a).lerp(b, s).add(barriga * 4.0F * s * (1.0F - s), 0.0F, 0.0F);
        }
        return r;
    }

    /** A pele entre dois ossos, com a borda de tras em arco (recolhida para {@code centro}). */
    private static void pano(PoseStack.Pose pose, VertexConsumer vc, Vector3f[] a, Vector3f[] b, Vector3f centro, float arco, float u0,
                             int luz, int cor) {
        final int colunas = 4;
        Vector3f[] antes = a;
        for (int c = 1; c <= colunas; c++) {
            float f = c / (float) colunas;
            Vector3f[] agora = new Vector3f[PASSOS + 1];
            for (int k = 0; k <= PASSOS; k++) {
                float s = k / (float) PASSOS;
                agora[k] = new Vector3f(a[k]).lerp(b[k], f);
                agora[k].lerp(centro, arco * 4.0F * f * (1.0F - f) * s * s);
            }
            float u1 = u0 + (f - 1.0F / colunas) * 0.25F, u2 = u0 + f * 0.25F;
            for (int k = 0; k < PASSOS; k++) {
                float v1 = k / (float) PASSOS, v2 = (k + 1) / (float) PASSOS;
                Vector3f n = new Vector3f(antes[k + 1]).sub(agora[k]).cross(new Vector3f(agora[k + 1]).sub(antes[k]));
                if (n.lengthSquared() < 1.0e-10F) {
                    continue;
                }
                n.normalize();
                vertice(pose, vc, antes[k], n, u1, v1, luz, cor);
                vertice(pose, vc, antes[k + 1], n, u1, v2, luz, cor);
                vertice(pose, vc, agora[k + 1], n, u2, v2, luz, cor);
                vertice(pose, vc, agora[k], n, u2, v1, luz, cor);
            }
            antes = agora;
        }
    }

    private static void vertice(PoseStack.Pose pose, VertexConsumer vc, Vector3f p, Vector3f n, float u, float v, int luz, int cor) {
        vc.addVertex(pose, p.x, p.y, p.z).setColor(cor).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(luz)
                .setNormal(pose, n.x, n.y, n.z);
    }

    /** Os tentaculos que descem das pernas dele e seguram os ombros de quem ele leva. */
    private static void garrasQueLevam(PoseStack.Pose pose, MultiBufferSource buffers, int luz, AbstractClientPlayer p, float idade) {
        VertexConsumer tent = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(NucleoRenderer.TENTACULO));
        boolean deitado = p.isFallFlying(), chao = p.onGround();
        for (int i = 0; i < 4; i++) {
            int lado = i % 2 == 0 ? -1 : 1;
            float atras = i < 2 ? -0.08F : 0.10F;
            Vector3f de = chao ? new Vector3f(lado * 0.36F, 0.60F, -0.1F) : new Vector3f(lado * 0.12F, 1.15F, atras);
            Vector3f ate = chao ? new Vector3f(lado * 0.26F, 0.45F + i / 2 * 0.25F, -0.95F)
                    : deitado ? new Vector3f(lado * 0.26F, 1.45F + atras, -0.55F) : new Vector3f(lado * 0.26F, 1.95F, atras);
            List<Vector3f> pts = new ArrayList<>();
            float[] raios = new float[8];
            for (int k = 0; k < 8; k++) {
                float s = k / 7.0F;
                float barriga = 0.16F * Mth.sin(s * Mth.PI) + 0.015F * Mth.sin(idade * 0.3F + i + s * 4.0F);
                pts.add(new Vector3f(de).lerp(ate, s).add(lado * barriga, 0.0F, 0.0F));
                raios[k] = Mth.lerp(s, 0.045F, 0.022F);
            }
            Tubo.desenhar(pose, tent, pts, raios, luz, 0xFFFFFFFF, 6.0F);
        }
    }

    // ------------------------------------------------------------------ garras e mandibula

    /** Quanto as laminas estao esticadas neste momento do golpe. */
    private static float estica(float t) {
        return t < 0.0F ? 0.0F : t < 8.0F ? Laco.suave((t - 3.0F) / 4.0F) : Laco.suave((19.0F - t) / 7.0F);
    }

    /** Os quatro riscos de luz que as laminas deixam no ar, de cima do ombro ate o outro lado do quadril. */
    private static void rasgo(PoseStack.Pose pose, MultiBufferSource buffers, int lado, float t) {
        float frente = Mth.clamp((t - 5.6F) / 3.6F, 0.0F, 1.0F), tras = Mth.clamp((t - 7.4F) / 5.6F, 0.0F, 1.0F);
        if (frente - tras < 0.04F) {
            return;
        }
        VertexConsumer vc = Tubo.pincel(buffers, RenderType.eyes(NucleoRenderer.OSSO));
        float forca = 1.0F - tras * tras;
        for (int i = 0; i < 4; i++) {
            float f = (i - 1.5F) * 0.105F;
            Vector3f a = new Vector3f(lado * (0.72F - f), -0.42F - f * 0.6F, -0.30F), b = new Vector3f(lado * (0.30F - f * 0.6F), 0.02F + f, -1.75F),
                    c = new Vector3f(-lado * (0.70F + f * 0.4F), 0.78F + f, -0.42F);
            List<Vector3f> linha = new ArrayList<>();
            float[] raios = new float[9];
            for (int k = 0; k <= 8; k++) {
                float s = Mth.lerp(k / 8.0F, tras, frente), n = 1.0F - s;
                linha.add(new Vector3f(a).mul(n * n).add(new Vector3f(b).mul(2.0F * n * s)).add(new Vector3f(c).mul(s * s)));
                raios[k] = 0.004F + 0.026F * Mth.sin(k / 8.0F * Mth.PI * 0.82F) * forca * (i == 0 || i == 3 ? 0.75F : 1.0F);
            }
            int g = (int) (225 * forca);
            Tubo.desenhar(pose, vc, linha, raios, LightTexture.FULL_BRIGHT, 0xFF000000 | g / 4 << 16 | g << 8 | g * 19 / 20, 2.0F);
        }
    }

    /**
     * O rasgo na tela de quem golpeia, em primeira pessoa: o braco dali e de outro mod (Punchy), entao os riscos sao
     * desenhados soltos, na frente dos olhos.
     */
    static void rasgoNaTela(PoseStack pilha, MultiBufferSource buffers, net.minecraft.client.Camera camera, AbstractClientPlayer p, float parcial) {
        float direita = Gestos.tempo(p, Gestos.PERFURAR, parcial), esquerda = Gestos.tempo(p, Gestos.PERFURAR_E, parcial);
        if (Math.max(direita, esquerda) < 0.0F || Formas.forma(p) != Formas.CARNICEIRO) {
            return;
        }
        pilha.pushPose();
        pilha.mulPose(camera.rotation());
        pilha.scale(-0.85F, -0.85F, 0.85F);
        pilha.translate(0.0F, -0.05F, -0.55F);
        rasgo(pilha.last(), buffers, direita >= 0.0F ? -1 : 1, Math.max(direita, esquerda));
        pilha.popPose();
    }

    /** As garras na propria mao, em primeira pessoa. */
    static void naMao(PoseStack pilha, MultiBufferSource buffers, int luz, AbstractClientPlayer p, net.minecraft.client.model.geom.ModelPart braco,
                      boolean direito, float parcial) {
        if (Formas.forma(p) != Formas.CARNICEIRO) {
            return;
        }
        float c = cresce(p, Gestos.MUTA_CARNICEIRO, parcial);
        if (c <= 0.01F) {
            return;
        }
        pilha.pushPose();
        braco.translateAndRotate(pilha);
        float t = Math.max(Gestos.tempo(p, Gestos.PERFURAR, parcial), Gestos.tempo(p, Gestos.PERFURAR_E, parcial));
        garras(pilha.last(), buffers, luz, direito ? -1 : 1, p.tickCount + parcial, c, estica(t));
        pilha.popPose();
    }

    /** Quatro laminas de osso saindo da mao, com sculk na raiz, e dois espinhos no antebraco. */
    private static void garras(PoseStack.Pose pose, MultiBufferSource buffers, int luz, int lado, float idade, float cresce, float estica) {
        VertexConsumer osso = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(NucleoRenderer.OSSO));
        VertexConsumer sculk = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(NucleoRenderer.TENTACULO));
        VertexConsumer brilho = Tubo.pincel(buffers, RenderType.eyes(NucleoRenderer.TENTACULO_BRILHO));
        float meio = lado * 0.0625F;
        for (int i = 0; i < 4; i++) {
            float z = -0.115F + i * 0.077F;
            float vivo = Mth.sin(idade * 0.11F + i * 0.9F + lado) * 0.02F;
            float longo = (0.46F - 0.05F * Math.abs(i - 1.3F)) * cresce * (1.0F + 1.15F * estica);
            // curvam para dentro; esticadas para furar, ficam retas e juntas
            float curva = Mth.lerp(estica, 0.20F, 0.02F);
            Vector3f raiz = new Vector3f(meio + lado * 0.05F, 0.56F, z);
            List<Vector3f> pts = new ArrayList<>();
            float[] raios = new float[6];
            for (int k = 0; k < 6; k++) {
                float s = k / 5.0F;
                pts.add(new Vector3f(raiz.x - lado * curva * s * s + lado * 0.05F * Mth.sin(s * Mth.PI) * (1.0F - estica),
                        raiz.y + longo * s, raiz.z * (1.0F + (0.5F - estica) * s) + vivo * s));
                raios[k] = Mth.lerp(s, 0.034F, 0.002F) * Math.min(1.0F, cresce * 1.3F);
            }
            Tubo.desenhar(pose, osso, pts, raios, luz, 0xFFF2F6F0, 3.0F);
            Vector3f cima = new Vector3f(raiz).add(0.0F, -0.14F, 0.0F);
            Tubo.desenhar(pose, sculk, List.of(cima, new Vector3f(raiz), pts.get(1)),
                    new float[] {0.020F * cresce, 0.046F * cresce, 0.036F * cresce}, luz, 0xFFFFFFFF, 6.0F);
            Tubo.desenhar(pose, brilho, List.of(new Vector3f(raiz).add(0.0F, 0.02F, 0.0F), new Vector3f(pts.get(1)).lerp(raiz, 0.3F)),
                    new float[] {0.048F * cresce, 0.040F * cresce}, LightTexture.FULL_BRIGHT, ArautoCamada.pulso(idade), 6.0F);
        }
        for (int i = 0; i < 2; i++) {
            Vector3f base = new Vector3f(meio + lado * 0.11F, 0.22F + i * 0.16F, 0.03F);
            Vector3f fim = new Vector3f(base).add(lado * 0.17F * cresce, -0.13F * cresce, 0.06F * cresce);
            Tubo.desenhar(pose, osso, List.of(base, new Vector3f(base).lerp(fim, 0.55F).add(0.0F, 0.025F, 0.0F), fim),
                    new float[] {0.032F, 0.020F, 0.002F}, luz, 0xFFF2F6F0, 3.0F);
        }
    }

    /** A boca rasga em duas mandibulas que se abrem para os lados e para baixo, cheias de dentes. {@code abre} de 0 a 1. */
    private static void mandibula(PoseStack.Pose pose, MultiBufferSource buffers, int luz, float idade, float cresce, float abre) {
        VertexConsumer osso = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(NucleoRenderer.OSSO));
        VertexConsumer sculk = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(NucleoRenderer.TENTACULO));
        VertexConsumer pele = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(ASA));
        VertexConsumer brilho = Tubo.pincel(buffers, RenderType.eyes(ASA_BRILHO));
        // a garganta acesa, que so aparece com a boca aberta
        Vector3f goela = new Vector3f(0.0F, -0.02F, -0.235F);
        for (int lado = -1; lado <= 1; lado += 2) {
            Vector3f junta = new Vector3f(lado * 0.255F, -0.12F, -0.06F);
            Vector3f queixo = new Vector3f(lado * (0.035F + 0.20F * abre), 0.03F + 0.24F * abre, -0.33F - 0.05F * abre);
            Vector3f canto = new Vector3f(lado * (0.27F + 0.09F * abre), 0.02F + 0.10F * abre, -0.24F);
            Vector3f[] linha = new Vector3f[8];
            float[] raios = new float[8];
            for (int k = 0; k < 8; k++) {
                float s = k / 7.0F;
                Vector3f p = new Vector3f(junta).lerp(canto, s).lerp(new Vector3f(canto).lerp(queixo, s), s);
                linha[k] = new Vector3f(junta).lerp(p, Math.min(1.0F, cresce));
                raios[k] = Mth.lerp(s, 0.050F, 0.030F) * Math.min(1.0F, cresce * 1.3F);
            }
            Tubo.desenhar(pose, sculk, List.of(linha), raios, luz, 0xFFFFFFFF, 6.0F);
            for (int k = 3; k < 8; k++) {
                float maior = (k == 7 ? 0.17F : k == 5 ? 0.13F : 0.09F) * cresce;
                Vector3f fim = new Vector3f(linha[k]).add(-lado * 0.02F, -maior, -0.015F);
                Tubo.desenhar(pose, osso, List.of(new Vector3f(linha[k]), new Vector3f(linha[k]).lerp(fim, 0.6F).add(0.0F, 0.0F, -0.012F), fim),
                        new float[] {0.020F, 0.013F, 0.001F}, luz, 0xFFF2F6F0, 3.0F);
            }
            // as presas de cima
            for (int k = 0; k < 2; k++) {
                Vector3f de = new Vector3f(lado * (0.07F + 0.11F * k), -0.09F, -0.262F);
                Vector3f fim = new Vector3f(de).add(0.0F, (0.13F - 0.04F * k) * cresce, -0.015F);
                Tubo.desenhar(pose, osso, List.of(de, new Vector3f(de).lerp(fim, 0.5F).add(0.0F, 0.0F, -0.014F), fim),
                        new float[] {0.020F, 0.014F, 0.001F}, luz, 0xFFF2F6F0, 3.0F);
            }
            // a pele esticada entre a mandibula e a garganta
            Vector3f[] garganta = new Vector3f[PASSOS + 1], borda = new Vector3f[PASSOS + 1];
            for (int k = 0; k <= PASSOS; k++) {
                float s = k / (float) PASSOS;
                garganta[k] = new Vector3f(goela).lerp(new Vector3f(0.0F, 0.02F + 0.10F * abre, -0.29F), s);
                borda[k] = linha[Math.min(7, 1 + k)];
            }
            pano(pose, pele, borda, garganta, goela, 0.0F, 0.0F, luz, 0xFFFFFFFF);
            int v = (int) (Mth.clamp(0.25F + abre, 0.0F, 1.0F) * (ArautoCamada.pulso(idade) & 255));
            pano(pose, brilho, borda, garganta, goela, 0.0F, 0.0F, LightTexture.FULL_BRIGHT, 0xFF000000 | v << 16 | v << 8 | v);
        }
    }
}
