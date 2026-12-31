package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;
import br.csmp.core.arauto.Gestos;
import br.csmp.core.arauto.Tubo;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

/**
 * As luzes novas da Pureza (pedido do lider, 31/12): a estrela cadente que traz quem chega pelo teleporte, e a cena da
 * transformacao nos niveis 1 e 4 (as estrelas que procuram a pessoa, os raios que rasgam do peito, os aros que revelam o
 * corpo novo e, no nivel 4, as asas de luz), com as poses do corpo.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
final class LuzesCliente {
    private static final ResourceLocation HALO = tex("halo_pureza"), FEIXE = tex("feixe_pureza");
    private static final int APAGA = 9;

    private static final class Estrela {
        final PuroPayloads.Cadente p;
        int idade;
        int chegou = -1;

        Estrela(PuroPayloads.Cadente p) {
            this.p = p;
        }
    }

    private static final List<Estrela> ESTRELAS = new ArrayList<>();
    private static CameraType cameraAntes;

    private LuzesCliente() {}

    private static ResourceLocation tex(String nome) {
        return ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/" + nome + ".png");
    }

    static void cadente(PuroPayloads.Cadente p) {
        ESTRELAS.add(new Estrela(p));
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        ESTRELAS.clear();
        devolverCamera(Minecraft.getInstance());
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            ESTRELAS.clear();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        ESTRELAS.removeIf(e -> ++e.idade > e.p.ticks() + APAGA + 12);
        for (Estrela e : ESTRELAS) {
            Vec3 c = onde(e, 1.0F);
            if (e.chegou < 0 && (e.idade > e.p.ticks() + 8 || c.distanceToSqr(e.p.x(), e.p.base(), e.p.z()) < 0.8D)) {
                e.chegou = e.idade;
            }
            if (e.chegou < 0) {
                for (int i = 0; i < 4; i++) {
                    mc.level.addParticle(i == 0 ? ParticleTypes.WAX_ON : ParticleTypes.END_ROD, true, c.x + sorte(mc) * 0.6D, c.y + 1.0D + sorte(mc) * 0.6D,
                            c.z + sorte(mc) * 0.6D, sorte(mc) * 0.05D, 0.03D, sorte(mc) * 0.05D);
                }
            }
        }
        // quem se transforma se ve de fora, de frente
        boolean sobe = PuroCliente.ascendendo(mc.player);
        if (sobe && cameraAntes == null && mc.options.getCameraType().isFirstPerson()) {
            cameraAntes = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        } else if (!sobe) {
            devolverCamera(mc);
        }
    }

    private static double sorte(Minecraft mc) {
        return mc.level.random.nextDouble() * 2.0D - 1.0D;
    }

    private static void devolverCamera(Minecraft mc) {
        if (cameraAntes != null) {
            mc.options.setCameraType(cameraAntes);
            cameraAntes = null;
        }
    }

    /** Quanto o corpo de quem vai no feixe brilha: na transformacao, so perto da mudanca, para a pose e o corpo novo aparecerem. */
    static float brilhoDoCorpo(Player p, float parcial) {
        int dura = PuroCliente.duraAscensao(p);
        if (dura == 0) {
            return 1.0F;
        }
        Ascensao.Tempos q = Ascensao.tempos(dura);
        float t = PuroCliente.tempoAscensao(p, parcial), bate = q.feixe() + 16;
        return t < bate ? 0.22F * Mth.clamp(t / bate, 0.0F, 1.0F) : t < q.muda() ? 0.22F + 0.78F * (t - bate) / (q.muda() - bate)
                : 1.0F - Mth.clamp((t - q.muda()) / 34.0F, 0.0F, 1.0F);
    }

    // ------------------------------------------------------------------ poses da transformacao

    /** Colunas como em {@link Gestos}; a ultima e o giro do tronco. */
    private static final float[][] Q_ESCOLHA = {
            {0, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0, 0},
            // a luz o encontra: ele cambaleia, leva as maos ao peito e cai de joelho
            {11, 12.8F, 0.5F, 0.30F, 0.45F, 0.15F, -1.20F, -0.65F, 0, -1.20F, 0.65F, 0, -0.25F, 0.06F, 0.30F, -0.06F, 0.12F},
            {24, 18.0F, 1.5F, 0.55F, 0.75F, 0, -1.05F, -0.75F, 0, -1.05F, 0.75F, 0, 1.05F, 0.05F, -1.05F, -0.05F, 0},
            {30, 18.0F, 1.5F, 0.50F, 0.70F, 0, -1.05F, -0.72F, 0, -1.05F, 0.72F, 0, 1.05F, 0.05F, -1.05F, -0.05F, 0},
            // e puxado pelo peito: os bracos e as pernas ficam para tras, moles
            {46, 12.0F, 0, -0.30F, -0.20F, 0.10F, 0.45F, 0, 0.35F, 0.45F, 0, -0.35F, 0.35F, 0.06F, 0.60F, -0.06F, 0.06F},
            {74, 12.0F, 0, -0.50F, -0.85F, 0, 0.75F, 0, 0.80F, 0.75F, 0, -0.80F, 0.50F, 0.10F, 0.78F, -0.08F, -0.06F},
            // o feixe bate
            {80, 12.0F, 0, -0.80F, -1.15F, 0, -0.15F, 0, 1.75F, -0.15F, 0, -1.75F, 0.20F, 0.40F, 0.20F, -0.40F, 0},
            // fecha-se em volta da luz
            {95, 12.0F, 0, 0.75F, 0.90F, 0, -1.45F, -0.95F, 0, -1.45F, 0.95F, 0, -1.50F, 0.06F, -1.25F, -0.06F, 0},
            {108, 12.0F, 0, 0.82F, 0.95F, 0, -1.55F, -1.00F, 0, -1.55F, 1.00F, 0, -1.60F, 0.06F, -1.35F, -0.06F, 0},
            // e se abre, outro
            {114, 12.0F, 0, -0.38F, -0.65F, 0, 0.10F, 0, 1.70F, 0.10F, 0, -1.70F, 0.15F, 0.28F, 0.25F, -0.28F, 0},
            {146, 12.0F, 0, -0.12F, -0.15F, 0, -0.20F, 0, 1.05F, -0.20F, 0, -1.05F, 0.10F, 0.05F, 0.38F, -0.05F, 0},
            {184, 12.0F, 0, 0.05F, 0.30F, 0, -0.10F, 0, 0.40F, -0.10F, 0, -0.40F, -0.25F, 0.05F, 0.15F, -0.05F, 0},
            // pousa de joelho, um punho no chao, e levanta a cabeca
            {192, 18.0F, 1.0F, 0.65F, 0.70F, 0, -0.75F, 0.10F, 0.05F, 0.60F, 0, -0.45F, 1.05F, 0.05F, -1.05F, -0.05F, 0.12F},
            {202, 17.6F, 1.0F, 0.50F, -0.20F, 0, -0.70F, 0.10F, 0.05F, 0.50F, 0, -0.40F, 1.05F, 0.05F, -1.05F, -0.05F, 0.10F},
            {214, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0, 0}};

    private static final float[][] Q_FINAL = {
            {0, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0, 0},
            // ja nao tem medo: a mao no coracao, uma reverencia
            {14, 12.5F, 0.6F, 0.45F, 0.55F, 0, -1.10F, -0.85F, 0, 0.25F, 0, -0.40F, -0.18F, 0.04F, 0.24F, -0.04F, -0.12F},
            {22, 12.5F, 0.6F, 0.45F, 0.55F, 0, -1.10F, -0.85F, 0, 0.25F, 0, -0.40F, -0.18F, 0.04F, 0.24F, -0.04F, -0.12F},
            // ergue o rosto, oferece as maos e sobe
            {36, 12.0F, 0, -0.12F, -0.60F, 0, -0.55F, 0, 0.85F, -0.55F, 0, -0.85F, 0.05F, 0.05F, 0.12F, -0.05F, 0},
            {70, 12.0F, 0, -0.25F, -0.55F, 0, 0, 0, 1.50F, 0, 0, -1.50F, 0.10F, 0.02F, 0.28F, -0.02F, 0},
            {104, 12.0F, 0, -0.30F, -0.95F, 0, -2.85F, 0, 0.38F, -2.85F, 0, -0.38F, 0.15F, 0.02F, 0.32F, -0.02F, 0},
            {110, 12.0F, 0, -0.85F, -1.15F, 0, 0.85F, 0, 1.20F, 0.85F, 0, -1.20F, 0.55F, 0.25F, 0.75F, -0.22F, 0},
            {124, 12.0F, 0, 0.75F, 0.90F, 0, -1.45F, -0.95F, 0, -1.45F, 0.95F, 0, -1.50F, 0.06F, -1.25F, -0.06F, 0},
            {135, 12.0F, 0, 0.85F, 1.00F, 0, -1.60F, -1.05F, 0, -1.60F, 1.05F, 0, -1.65F, 0.06F, -1.45F, -0.06F, 0},
            {142, 12.0F, 0, -0.42F, -0.70F, 0, -0.15F, 0, 2.00F, -0.15F, 0, -2.00F, 0.10F, 0.30F, 0.28F, -0.30F, 0},
            {175, 12.0F, 0, -0.15F, -0.20F, 0, -0.30F, 0, 1.25F, -0.30F, 0, -1.25F, 0.08F, 0.04F, 0.36F, -0.04F, 0},
            {226, 12.0F, 0, -0.12F, 0.10F, 0, -0.35F, 0, 1.05F, -0.35F, 0, -1.05F, 0.06F, 0.04F, 0.32F, -0.04F, 0},
            {280, 12.0F, 0, 0, 0.35F, 0, -0.20F, 0, 0.55F, -0.20F, 0, -0.55F, -0.10F, 0.03F, 0.20F, -0.03F, 0},
            // pousa de leve, na ponta dos pes, sem se curvar
            {288, 12.9F, 0.4F, 0.12F, 0.20F, 0, -0.15F, 0, 0.45F, -0.15F, 0, -0.45F, -0.35F, 0.05F, 0.36F, -0.05F, 0},
            {300, 12.0F, 0, -0.05F, -0.10F, 0, -0.10F, 0, 0.30F, -0.10F, 0, -0.30F, 0, 0.03F, 0, -0.03F, 0},
            {314, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0, 0}};

    static float[] pose(int dura, float t, float idade) {
        Ascensao.Tempos q = Ascensao.tempos(dura);
        float[] v = Gestos.quadro(q == Ascensao.FINAL ? Q_FINAL : Q_ESCOLHA, t);
        float bate = q.feixe() + 16;
        if (t > q.parte() && t < q.pisa()) {
            // solto no ar, nada fica parado
            float onda = Mth.sin(idade * 0.09F);
            v[3] += 0.03F * onda;
            v[8] += 0.06F * onda;
            v[11] -= 0.06F * onda;
            v[12] += 0.05F * Mth.sin(idade * 0.07F + 1.0F);
            v[14] -= 0.05F * Mth.sin(idade * 0.07F);
        }
        if (t > bate && t < q.muda()) {
            // a luz o sacode por dentro, cada vez mais forte
            float s = Mth.sin(idade * 2.6F) * 0.09F * (t - bate) / (q.muda() - bate);
            v[3] += s * 0.5F;
            v[5] += s;
            v[7] += s;
            v[10] += s;
        }
        return v;
    }

    // ------------------------------------------------------------------ desenho

    @SubscribeEvent
    public static void desenhar(RenderLevelStageEvent evento) {
        Minecraft mc = Minecraft.getInstance();
        if (evento.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || mc.level == null) {
            return;
        }
        float parcial = evento.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = evento.getCamera().getPosition();
        PoseStack pilha = evento.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        boolean algo = false;
        for (Estrela e : ESTRELAS) {
            estrela(e, parcial, cam, pilha, buffers);
            algo = true;
        }
        for (Player p : mc.level.players()) {
            int dura = PuroCliente.duraAscensao(p);
            if (dura > 0 && !p.isInvisible()) {
                Vec3 o = p.getPosition(parcial).subtract(cam);
                pilha.pushPose();
                pilha.translate(o.x, o.y, o.z);
                cena(pilha, buffers, Ascensao.tempos(dura), PuroCliente.tempoAscensao(p, parcial), p.getPreciseBodyRotation(parcial));
                pilha.popPose();
                algo = true;
            }
        }
        if (algo) {
            buffers.endBatch();
        }
    }

    /** A cabeca acesa, sempre em volta de quem cai, e a cauda que ela deixa no ceu. */
    private static void estrela(Estrela e, float parcial, Vec3 cam, PoseStack pilha, MultiBufferSource buffers) {
        float t = e.idade + parcial;
        float some = e.chegou < 0 ? 1.0F : 1.0F - Mth.clamp((t - e.chegou) / APAGA, 0.0F, 1.0F);
        if (some <= 0.0F) {
            return;
        }
        Vec3 pe = onde(e, parcial), rumo = new Vec3(e.p.ceu().x, e.p.ceu().y, e.p.ceu().z);
        // a cauda cresce com a queda e, no fim, e engolida pelo chao
        double caiu = rumo.length() - pe.distanceTo(new Vec3(e.p.x(), e.p.base(), e.p.z()));
        Vec3 cauda = rumo.normalize().scale(Math.min(17.0D, Math.max(0.0D, caiu)) * some);
        pilha.pushPose();
        pilha.translate(pe.x - cam.x, pe.y + 0.9D - cam.y, pe.z - cam.z);
        VertexConsumer luz = Tubo.pincel(buffers, RenderType.eyes(FEIXE));
        if (cauda.lengthSqr() > 0.25D) {
            for (int camada = 0; camada < 4; camada++) {
                List<Vector3f> linha = new ArrayList<>();
                float[] raios = new float[11];
                float longe = 1.0F - 0.22F * camada, grosso = new float[] {0.20F, 0.45F, 0.80F, 1.25F}[camada];
                for (int k = 0; k <= 10; k++) {
                    float s = k / 10.0F;
                    linha.add(cauda.scale(s * longe).toVector3f());
                    raios[k] = grosso * (1.0F - s) * (0.35F + 0.65F * some) + 0.004F;
                }
                Tubo.desenhar(pilha.last(), luz, linha, raios, LightTexture.FULL_BRIGHT, cinza(some * new float[] {1.0F, 0.75F, 0.45F, 0.25F}[camada]), 0.4F);
            }
        }
        halo(pilha, buffers, 4.2F * some, some);
        halo(pilha, buffers, 2.0F * some, some);
        pilha.popPose();
    }

    /** Onde esta quem cai (o proprio jogador, para a luz nunca se separar dele). */
    private static Vec3 onde(Estrela e, float parcial) {
        var quem = Minecraft.getInstance().level.getEntity(e.p.quem());
        return quem != null ? quem.getPosition(parcial) : e.p.em(e.idade + parcial);
    }

    private static void cena(PoseStack pilha, MultiBufferSource buffers, Ascensao.Tempos q, float t, float corpo) {
        boolean grande = q == Ascensao.FINAL;
        float bate = q.feixe() + 16, muda = q.muda();
        VertexConsumer fio = Tubo.pincel(buffers, RenderType.eyes(FEIXE));
        // as estrelas que descem em volta dele e entram no peito quando o feixe bate
        int n = grande ? 7 : 1;
        if (t < bate) {
            for (int i = 0; i < n; i++) {
                List<Vector3f> linha = new ArrayList<>();
                float[] raios = new float[13];
                for (int k = 0; k <= 12; k++) {
                    linha.add(orbita(Math.max(0.0F, t - k * 1.1F) / bate, i, n, grande));
                    raios[k] = (grande ? 0.05F : 0.075F) * (1.0F - k / 12.5F);
                }
                float acende = Mth.clamp(t / 10.0F, 0.0F, 1.0F);
                Tubo.desenhar(pilha.last(), fio, linha, raios, LightTexture.FULL_BRIGHT, cinza(acende), 0.8F);
                Vector3f c = linha.get(0);
                pilha.pushPose();
                pilha.translate(c.x, c.y, c.z);
                halo(pilha, buffers, grande ? 0.32F : 0.50F, acende);
                pilha.popPose();
            }
        }
        // o peito aceso e os raios que rasgam para fora ate ele mudar
        float dentro = t < bate ? 0.0F : t < muda ? 0.25F + 0.75F * (t - bate) / (muda - bate) : 1.0F - Mth.clamp((t - muda) / 16.0F, 0.0F, 1.0F);
        if (dentro > 0.0F) {
            pilha.pushPose();
            pilha.translate(0.0F, 1.1F, 0.0F);
            halo(pilha, buffers, (grande ? 2.1F : 1.4F) * (0.5F + 0.5F * dentro), dentro);
            VertexConsumer raio = Tubo.pincel(buffers, RenderType.dragonRays());
            int raios = grande ? 22 : 13;
            for (int i = 0; i < raios; i++) {
                // cada um rompe na sua hora
                float f = Mth.clamp(dentro * 1.5F - 0.5F * i / raios, 0.0F, 1.0F);
                if (f <= 0.05F) {
                    continue;
                }
                float a = i * 2.39996F + t * 0.012F, y = 1.0F - 2.0F * (i + 0.5F) / raios, r = Mth.sqrt(1.0F - y * y);
                Vector3f d = new Vector3f(Mth.cos(a) * r, y, Mth.sin(a) * r);
                Vector3f lado = new Vector3f(d).cross(i % 2 == 0 ? new Vector3f(0, 1, 0.3F) : new Vector3f(1, 0.2F, 0)).normalize();
                float longe = (grande ? 6.5F : 3.8F) * f * (0.75F + 0.25F * Mth.sin(t * 0.31F + i * 1.7F)), largo = longe * 0.075F;
                Vector3f alto = new Vector3f(d).cross(lado).normalize();
                for (Vector3f eixo : new Vector3f[] {lado, alto}) {
                    Vector3f p1 = new Vector3f(d).mul(longe).add(new Vector3f(eixo).mul(largo)), p2 = new Vector3f(d).mul(longe).sub(new Vector3f(eixo).mul(largo));
                    chapa(pilha.last(), raio, new Vector3f(), 0.55F * f, new Vector3f(), 0.55F * f, p2, 0.0F, p1, 0.0F);
                }
            }
            pilha.popPose();
        }
        // a onda: tres aros que se abrem quando ele muda
        float onda = (t - muda) / (grande ? 22.0F : 16.0F);
        if (onda > 0.0F && onda < 1.0F) {
            float raio = (grande ? 11.0F : 6.0F) * (1.0F - (1.0F - onda) * (1.0F - onda)), forca = 1.0F - onda;
            for (int i = 0; i < 3; i++) {
                pilha.pushPose();
                pilha.translate(0.0F, 1.1F, 0.0F);
                pilha.mulPose(Axis.YP.rotationDegrees(60.0F * i));
                pilha.mulPose(Axis.ZP.rotationDegrees(i == 0 ? 8.0F : 62.0F));
                aro(pilha.last(), fio, raio, 0.10F * forca + 0.01F, 0.0F, forca);
                pilha.popPose();
            }
        }
        // os aros que passam pelo corpo, dos pes a cabeca, revelando o que ele virou
        for (int i = 0; i < (grande ? 3 : 2); i++) {
            float f = (t - muda - 4.0F - i * 9.0F) / 26.0F;
            if (f > 0.0F && f < 1.0F) {
                float forca = Mth.sin(f * Mth.PI);
                aro(pilha.last(), fio, 0.85F - 0.15F * forca, 0.035F * forca + 0.004F, 2.3F * f - 0.1F, forca);
            }
        }
        // nivel 4: as asas de luz se abrem, o trazem de volta e se desfazem no chao
        if (grande && t > muda && t < q.pisa() + 8) {
            float abre = Mth.clamp((t - muda) / 20.0F, 0.0F, 1.0F), some = Mth.clamp((q.pisa() + 8 - t) / 26.0F, 0.0F, 1.0F);
            abre = 1.0F - (1.0F - abre) * (1.0F - abre) * (1.0F - abre);
            pilha.pushPose();
            pilha.mulPose(Axis.YP.rotationDegrees(180.0F - corpo));
            asas(pilha.last(), Tubo.pincel(buffers, RenderType.dragonRays()), abre, some, t);
            pilha.popPose();
        }
    }

    /** Onde esta a estrela {@code i}: vem do alto, girando, e fecha no peito em s = 1. */
    private static Vector3f orbita(float s, int i, int n, boolean grande) {
        s = Mth.clamp(s, 0.0F, 1.0F);
        float fora = 1.0F - s * s * s, a = i * Mth.TWO_PI / n + s * (grande ? 13.0F : 16.0F);
        float raio = (grande ? 3.6F : 2.2F) * fora * (0.75F + 0.25F * Mth.sin(s * 9.0F + i));
        float y = 1.1F + (grande ? 5.5F : 6.5F) * (1.0F - s) * (1.0F - s) + (grande ? 0.9F * fora * Mth.sin(i * 1.9F + s * 6.0F) : 0.0F);
        return new Vector3f(Mth.cos(a) * raio, y, Mth.sin(a) * raio);
    }

    /** Duas fileiras de penas compridas de cada lado; x para o lado, z para tras (o corpo olha para -z). */
    private static void asas(PoseStack.Pose pose, VertexConsumer vc, float abre, float forca, float t) {
        float bate = Mth.sin(t * 0.10F) * 0.13F;
        for (int lado = -1; lado <= 1; lado += 2) {
            for (int fila = 0; fila < 2; fila++) {
                int penas = fila == 0 ? 10 : 7;
                for (int k = 0; k < penas; k++) {
                    float s = k / (penas - 1.0F);
                    // fechada, aponta para baixo; aberta, um leque do alto ate quase o chao
                    float ang = Mth.lerp(abre, -1.45F, Mth.lerp(s, 1.12F, -0.95F) + bate * (1.0F - 0.6F * s));
                    float longe = (fila == 0 ? 3.1F : 1.8F) * (1.0F - 0.55F * s) * (0.3F + 0.7F * abre);
                    Vector3f raiz = new Vector3f(lado * (0.12F + 0.55F * abre * (1.0F - s)), 1.32F + 0.42F * abre * (1.0F - s) - 0.18F * s, 0.17F + 0.03F * fila);
                    Vector3f d = new Vector3f(lado * Mth.cos(ang), Mth.sin(ang), 0.30F + 0.10F * s).normalize();
                    Vector3f l = new Vector3f(-lado * Mth.sin(ang), Mth.cos(ang), 0.0F).mul(0.15F);
                    Vector3f meio = new Vector3f(raiz).add(new Vector3f(d).mul(longe * 0.6F));
                    Vector3f ponta = new Vector3f(raiz).add(new Vector3f(d).mul(longe));
                    float a = forca * (fila == 0 ? 0.62F : 0.45F);
                    Vector3f m1 = new Vector3f(meio).add(l), m2 = new Vector3f(meio).sub(l);
                    chapa(pose, vc, raiz, a, raiz, a, m2, a * 0.75F, m1, a * 0.75F);
                    chapa(pose, vc, m1, a * 0.75F, m2, a * 0.75F, ponta, 0.05F * forca, ponta, 0.05F * forca);
                }
            }
        }
    }

    private static void aro(PoseStack.Pose pose, VertexConsumer vc, float raio, float grosso, float y, float forca) {
        List<Vector3f> linha = new ArrayList<>();
        float[] raios = new float[33];
        for (int k = 0; k <= 32; k++) {
            float a = Mth.TWO_PI * k / 32;
            linha.add(new Vector3f(Mth.cos(a) * raio, y, Mth.sin(a) * raio));
            raios[k] = grosso;
        }
        Tubo.desenhar(pose, vc, linha, raios, LightTexture.FULL_BRIGHT, cinza(forca), 1.0F);
    }

    /** Um quadrado de luz visto dos dois lados, com a forca de cada ponta. */
    private static void chapa(PoseStack.Pose pose, VertexConsumer vc, Vector3f a, float fa, Vector3f b, float fb, Vector3f c, float fc, Vector3f d, float fd) {
        Vector3f[] p = {a, b, c, d};
        float[] f = {fa, fb, fc, fd};
        // em triangulos: este tipo de desenho so soma luz, sem tapar o que vem depois
        for (int i : new int[] {0, 1, 2, 0, 2, 3, 2, 1, 0, 3, 2, 0}) {
            vc.addVertex(pose, p[i].x, p[i].y, p[i].z).setColor(1.0F, 0.86F, 0.48F, Mth.clamp(f[i], 0.0F, 1.0F));
        }
    }

    private static void halo(PoseStack pilha, MultiBufferSource buffers, float m, float forca) {
        pilha.pushPose();
        pilha.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        int v = (int) (255 * Mth.clamp(forca, 0.0F, 1.0F));
        Tubo.quadro(pilha.last(), Tubo.pincel(buffers, RenderType.eyes(HALO)), m, LightTexture.FULL_BRIGHT, 0xFF000000 | v << 16 | v << 8 | v);
        pilha.popPose();
    }

    private static int cinza(float f) {
        int v = (int) (255 * Mth.clamp(f, 0.0F, 1.0F));
        return 0xFF000000 | v << 16 | v << 8 | v;
    }
}
