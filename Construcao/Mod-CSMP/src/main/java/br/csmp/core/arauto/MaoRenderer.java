package br.csmp.core.arauto;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A Mao da Entidade, toda desenhada com tubos: o antebraco sao dois ossos longos que saem do Nucleo, com tentaculos de
 * sculk enrolados em volta e alguns pendurados; a mao e um esqueleto (metacarpos e cinco dedos compridos de tres
 * falanges, com garras), a palma coberta por uma membrana de sculk. No pacto, tres tentaculos sobem em espiral pelo
 * braco de quem a tocou, passam pelo ombro e envolvem a cabeca.
 */
public class MaoRenderer extends EntityRenderer<MaoEntity> {
    private static final ResourceLocation OSSO = NucleoRenderer.OSSO;
    private static final ResourceLocation TENT = NucleoRenderer.TENTACULO;
    private static final ResourceLocation TENT_BRILHO = NucleoRenderer.TENTACULO_BRILHO;
    private static final float[] DEDOS_X = {-0.2F, -0.07F, 0.07F, 0.2F};
    private static final float[] DEDOS_TAM = {0.86F, 1.0F, 0.96F, 0.78F};
    /** Ate quando (ticks da fase de agarrar) os tentaculos levam para chegar na cabeca. */
    private static final float SUBIDA = 46.0F;

    public MaoRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(MaoEntity e) {
        return OSSO;
    }

    @Override
    public boolean shouldRender(MaoEntity e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
        return true;
    }

    private static float suave(float x) {
        x = Mth.clamp(x, 0.0F, 1.0F);
        return x * x * (3 - 2 * x);
    }

    private static Vector3f v(Vec3 a) {
        return new Vector3f((float) a.x, (float) a.y, (float) a.z);
    }

    @Override
    public void render(MaoEntity e, float yaw, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz) {
        float t = e.tickCount + parcial;
        float tf = e.tempoNaFase + parcial;
        int fase = e.fase();
        Vec3 origem = e.getPosition(parcial);
        Vector3f nucleo = v(e.nucleo().subtract(origem));
        Vector3f palmaFinal = new Vector3f(0, (float) MaoEntity.MEIA_ALTURA, 0);

        float saida = switch (fase) {
            case 0 -> suave(tf / MaoEntity.SURGIR);
            case 3 -> 1.0F - suave(tf / MaoEntity.RECOLHER);
            default -> 1.0F;
        };
        float fechar = switch (fase) {
            case 0 -> 1.0F - saida;
            case 1 -> 0.12F + 0.1F * Mth.sin(t * 0.08F);
            case 2 -> suave(tf / 8.0F);
            default -> 0.75F;
        };
        Vector3f palma = new Vector3f(nucleo).lerp(palmaFinal, saida);
        palma.y += (fase == 1 ? Mth.sin(t * 0.1F) * 0.03F : 0.0F);
        if (palma.distance(nucleo) < 0.05F) {
            return;
        }
        // o referencial da mao: f aponta do Nucleo para a palma; u e "cima" (a palma fica virada para cima)
        Vector3f f = new Vector3f(palmaFinal).sub(nucleo).normalize();
        Vector3f cimaMundo = new Vector3f(0, 1, 0);
        Vector3f r = new Vector3f(f).cross(cimaMundo);
        if (r.lengthSquared() < 1.0e-4F) {
            r.set(1, 0, 0);
        }
        r.normalize();
        Vector3f u = new Vector3f(r).cross(f).normalize();

        VertexConsumer osso = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(OSSO));
        VertexConsumer tent = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(TENT));
        VertexConsumer brilho = Tubo.pincel(buffers, RenderType.eyes(TENT_BRILHO));
        int cheio = LightTexture.FULL_BRIGHT;
        int pulso = (int) (150 + 100 * NucleoRenderer.batida(t, fase == 2 ? 10.0F : 22.0F));
        int corBrilho = 0xFF000000 | pulso << 16 | pulso << 8 | pulso;
        PoseStack.Pose pose = pilha.last();

        // ---------------- antebraco: dois ossos, cotovelo, tentaculos
        Vector3f pulso3 = new Vector3f(palma).sub(new Vector3f(f).mul(0.3F));
        float comp = pulso3.distance(nucleo);
        Vector3f meio = new Vector3f(nucleo).add(pulso3).mul(0.5F).sub(new Vector3f(u).mul(0.12F * comp)).add(new Vector3f(r).mul(0.06F));
        int amostras = 18;
        List<Vector3f> linha = new ArrayList<>();
        for (int i = 0; i <= amostras; i++) {
            float s = i / (float) amostras;
            float a = (1 - s) * (1 - s), b = 2 * (1 - s) * s, c = s * s;
            linha.add(new Vector3f(nucleo).mul(a).add(new Vector3f(meio).mul(b)).add(new Vector3f(pulso3).mul(c)));
        }
        for (int lado = -1; lado <= 1; lado += 2) {
            List<Vector3f> pts = new ArrayList<>();
            float[] raios = new float[linha.size()];
            for (int i = 0; i < linha.size(); i++) {
                float s = i / (float) amostras;
                pts.add(new Vector3f(linha.get(i)).add(new Vector3f(r).mul(lado * 0.045F)).add(new Vector3f(u).mul(lado * 0.01F)));
                raios[i] = (lado < 0 ? 0.045F : 0.037F) + 0.03F * (float) (Math.exp(-Math.pow(s / 0.07D, 2))
                        + Math.exp(-Math.pow((1 - s) / 0.07D, 2))) + 0.022F * (float) Math.exp(-Math.pow((s - 0.5D) / 0.05D, 2));
            }
            Tubo.desenhar(pose, osso, pts, raios, luz, 0xFFFFFFFF, 1.5F);
        }
        // tentaculos enrolados no antebraco (e dois que seguem pelo dorso da mao)
        for (int k = 0; k < 4; k++) {
            List<Vector3f> pts = new ArrayList<>();
            float[] raios = new float[linha.size() + (k < 2 ? 3 : 0)];
            float fase0 = k * Mth.HALF_PI;
            for (int i = 0; i < linha.size(); i++) {
                float s = i / (float) amostras;
                float ang = fase0 + s * comp * 5.0F + t * 0.03F;
                float raio = 0.1F + 0.025F * Mth.sin(t * 0.09F + k + s * 6.0F);
                Vector3f off = new Vector3f(r).mul(Mth.cos(ang) * raio).add(new Vector3f(u).mul(Mth.sin(ang) * raio));
                pts.add(new Vector3f(linha.get(i)).add(off));
                raios[i] = Mth.lerp(s, 0.038F, 0.024F);
            }
            if (k < 2) {
                for (int i = 1; i <= 3; i++) {
                    float s = i / 3.0F;
                    pts.add(new Vector3f(pulso3).add(new Vector3f(f).mul(0.08F * i)).add(new Vector3f(u).mul(0.035F))
                            .add(new Vector3f(r).mul((k == 0 ? -0.05F : 0.06F) * (1 - s * 0.3F))));
                    raios[linha.size() - 1 + i] = Mth.lerp(s, 0.022F, 0.006F);
                }
            }
            Tubo.desenhar(pose, tent, pts, raios, luz, 0xFFFFFFFF, 3.0F);
            Tubo.desenhar(pose, brilho, pts, raios, cheio, corBrilho, 3.0F);
        }
        // tentaculos pendurados do antebraco
        for (int k = 0; k < 3; k++) {
            float s0 = 0.25F + k * 0.22F;
            Vector3f base = linha.get((int) (s0 * amostras));
            List<Vector3f> pts = new ArrayList<>();
            float[] raios = new float[7];
            for (int i = 0; i < 7; i++) {
                float s = i / 6.0F;
                float bal = Mth.sin(t * 0.08F + k * 2.1F + s * 2.0F) * 0.12F * s;
                pts.add(new Vector3f(base).add(new Vector3f(r).mul(bal)).add(0, -s * (0.32F + k * 0.06F), 0));
                raios[i] = Mth.lerp(s, 0.028F, 0.004F);
            }
            Tubo.desenhar(pose, tent, pts, raios, luz, 0xFFFFFFFF, 3.0F);
            Tubo.desenhar(pose, brilho, pts, raios, cheio, corBrilho, 3.0F);
        }

        // ---------------- a mao: metacarpos, membrana, dedos e polegar
        Vector3f[] juntas = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            juntas[i] = new Vector3f(palma).add(new Vector3f(f).mul(0.12F)).add(new Vector3f(r).mul(DEDOS_X[i]))
                    .add(new Vector3f(u).mul(0.02F));
            List<Vector3f> pts = List.of(new Vector3f(pulso3).add(new Vector3f(r).mul(DEDOS_X[i] * 0.35F)),
                    new Vector3f(pulso3).lerp(juntas[i], 0.5F).add(new Vector3f(u).mul(0.012F)), juntas[i]);
            Tubo.desenhar(pose, osso, pts, new float[] {0.042F, 0.03F, 0.042F}, luz, 0xFFFFFFFF, 4.0F);
        }
        Vector3f baixo = new Vector3f(u).mul(-0.02F);
        Tubo.membrana(pose, tent, new Vector3f(pulso3).add(new Vector3f(r).mul(-0.1F)).add(baixo),
                new Vector3f(pulso3).add(new Vector3f(r).mul(0.1F)).add(baixo),
                new Vector3f(juntas[3]).add(baixo), new Vector3f(juntas[0]).add(baixo), luz, 0xFFFFFFFF);

        for (int i = 0; i < 4; i++) {
            float abre = DEDOS_X[i] * 1.3F;
            Vector3f dir = new Vector3f(f).add(new Vector3f(r).mul(abre)).normalize();
            Vector3f nu = new Vector3f(u);
            float ondula = fase == 1 ? Mth.sin(t * 0.12F + i * 0.9F) * 0.12F : 0.0F;
            dedo(pose, osso, brilho, juntas[i], dir, nu, DEDOS_TAM[i], fechar, ondula, luz, cheio, corBrilho);
        }
        Vector3f basePolegar = new Vector3f(pulso3).add(new Vector3f(f).mul(0.08F)).add(new Vector3f(r).mul(-0.23F));
        Vector3f dirPolegar = new Vector3f(f).mul(0.55F).add(new Vector3f(r).mul(-0.75F)).add(new Vector3f(u).mul(0.25F)).normalize();
        dedo(pose, osso, brilho, basePolegar, dirPolegar, new Vector3f(u), 0.7F, fechar * 0.9F, 0.0F, luz, cheio, corBrilho);

        // ---------------- o pacto: tentaculos subindo pelo braco de quem tocou
        Entity alvo = e.level().getEntity(e.alvoId());
        if (alvo instanceof Player jogador && (fase == 2 || fase == 3)) {
            float sobe = fase == 2 ? suave(tf / SUBIDA) : (ArautoCliente.nivel(jogador) > 0 ? 1.0F - suave(tf / 16.0F) : 0.0F);
            if (sobe > 0.01F) {
                tentaculosNoJogador(pose, tent, brilho, palma, origem, jogador, parcial, sobe, t, luz, cheio, corBrilho);
            }
        }
        super.render(e, yaw, parcial, pilha, buffers, luz);
    }

    /** Um dedo de tres falanges (ou dois no polegar, pelo tamanho), dobrando para o lado da palma. */
    private static void dedo(PoseStack.Pose pose, VertexConsumer osso, VertexConsumer brilho, Vector3f base, Vector3f dir,
                             Vector3f nu, float tamanho, float fechar, float ondula, int luz, int cheio, int corBrilho) {
        float[] comp = {0.36F, 0.28F, 0.22F};
        float[] aberto = {10.0F, 8.0F, 6.0F};
        float[] fechado = {72.0F, 82.0F, 64.0F};
        Vector3f p = new Vector3f(base);
        Vector3f d = new Vector3f(dir);
        Vector3f n = new Vector3f(nu);
        for (int j = 0; j < 3; j++) {
            float ang = (Mth.lerp(fechar, aberto[j], fechado[j]) + ondula * 30.0F) * Mth.DEG_TO_RAD;
            Vector3f nd = new Vector3f(d).mul(Mth.cos(ang)).add(new Vector3f(n).mul(Mth.sin(ang)));
            Vector3f nn = new Vector3f(n).mul(Mth.cos(ang)).sub(new Vector3f(d).mul(Mth.sin(ang)));
            d = nd.normalize();
            n = nn.normalize();
            Vector3f q = new Vector3f(p).add(new Vector3f(d).mul(comp[j] * tamanho));
            boolean ponta = j == 2;
            List<Vector3f> pts = List.of(p, new Vector3f(p).lerp(q, 0.5F), q);
            float[] raios = ponta ? new float[] {0.034F, 0.022F, 0.003F} : new float[] {0.038F, 0.026F, 0.034F};
            Tubo.desenhar(pose, osso, pts, raios, luz, 0xFFFFFFFF, 5.0F);
            if (!ponta) {
                // um anel de sculk em cada junta
                List<Vector3f> anel = List.of(new Vector3f(q).sub(new Vector3f(d).mul(0.035F)), new Vector3f(q).add(new Vector3f(d).mul(0.035F)));
                Tubo.desenhar(pose, brilho, anel, new float[] {0.044F, 0.044F}, cheio, corBrilho, 5.0F);
            }
            p = q;
        }
    }

    private void tentaculosNoJogador(PoseStack.Pose pose, VertexConsumer tent, VertexConsumer brilho, Vector3f palma, Vec3 origem,
                                     Player jogador, float parcial, float sobe, float t, int luz, int cheio, int corBrilho) {
        Vec3 pes = jogador.getPosition(parcial).subtract(origem);
        float yaw = Mth.rotLerp(parcial, jogador.yBodyRotO, jogador.yBodyRot) * Mth.DEG_TO_RAD;
        Vector3f fr = new Vector3f(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vector3f di = new Vector3f(-Mth.cos(yaw), 0, -Mth.sin(yaw));
        Vector3f cima = new Vector3f(0, 1, 0);
        Vector3f p = v(pes);
        Vector3f mao = new Vector3f(p).add(new Vector3f(fr).mul(0.66F)).add(new Vector3f(di).mul(0.33F)).add(0, 1.36F, 0);
        Vector3f ombro = new Vector3f(p).add(new Vector3f(di).mul(0.33F)).add(0, 1.38F, 0);
        Vector3f pescoco = new Vector3f(p).add(0, 1.52F, 0);
        Vector3f topo = new Vector3f(p).add(0, 2.02F, 0);

        for (int k = 0; k < 3; k++) {
            float fase0 = k * Mth.TWO_PI / 3.0F;
            List<Vector3f> caminho = new ArrayList<>();
            caminho.add(new Vector3f(palma));
            // espiral no braco, da mao ao ombro
            for (int i = 0; i <= 16; i++) {
                float s = i / 16.0F;
                float ang = fase0 + s * 2.5F * Mth.TWO_PI;
                float raio = 0.17F + 0.015F * Mth.sin(t * 0.3F + k + s * 9.0F);
                Vector3f c = new Vector3f(mao).lerp(ombro, s);
                caminho.add(c.add(new Vector3f(di).mul(Mth.cos(ang) * raio)).add(new Vector3f(cima).mul(Mth.sin(ang) * raio)));
            }
            // do ombro ao pescoco
            for (int i = 1; i <= 6; i++) {
                float s = i / 6.0F;
                float ang = fase0 + s * Mth.PI;
                Vector3f c = new Vector3f(ombro).lerp(pescoco, s).add(0, 0.12F * Mth.sin(s * Mth.PI), 0);
                caminho.add(c.add(new Vector3f(fr).mul(Mth.cos(ang) * 0.13F)).add(new Vector3f(di).mul(Mth.sin(ang) * 0.06F)));
            }
            // em volta da cabeca, ate o alto
            for (int i = 1; i <= 16; i++) {
                float s = i / 16.0F;
                float ang = fase0 + s * 1.6F * Mth.TWO_PI;
                float raio = Mth.lerp(s, 0.3F, 0.14F);
                Vector3f c = new Vector3f(pescoco).lerp(topo, s);
                caminho.add(c.add(new Vector3f(fr).mul(Mth.cos(ang) * raio)).add(new Vector3f(di).mul(Mth.sin(ang) * raio)));
            }
            // so o que ja subiu (cada um um pouco atras do outro)
            float esta = Mth.clamp(sobe * 1.15F - k * 0.07F, 0.0F, 1.0F);
            int n = Math.max(2, Math.round(esta * (caminho.size() - 1)) + 1);
            if (esta <= 0.0F) {
                continue;
            }
            List<Vector3f> pts = caminho.subList(0, Math.min(n, caminho.size()));
            float[] raios = new float[pts.size()];
            for (int i = 0; i < pts.size(); i++) {
                float s = i / (float) Math.max(1, pts.size() - 1);
                raios[i] = Mth.lerp(s, 0.05F, 0.014F);
            }
            Tubo.desenhar(pose, tent, pts, raios, luz, 0xFFFFFFFF, 3.0F);
            Tubo.desenhar(pose, brilho, pts, raios, cheio, corBrilho, 3.0F);
        }
    }
}
