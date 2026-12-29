package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** O feixe de luz que desce do ceu, o anel de runas no chao e o clarao na tela. */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class FeixeCliente {
    private static final ResourceLocation FEIXE = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/feixe_pureza.png");
    private static final ResourceLocation ANEL = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/misc/anel_pureza.png");
    private static final int DESCIDA = 16;
    private static final int SUMINDO = 18;
    private static final float ALTURA = 160.0F;
    private static final int LADOS = 14;

    private static final List<Feixe> FEIXES = new ArrayList<>();
    private static int clarao;
    private static int claraoTotal;

    private FeixeCliente() {}

    private static final class Feixe {
        final PurezaPayloads.Feixe p;
        final float grosso;
        int idade;

        Feixe(PurezaPayloads.Feixe p, float grosso) {
            this.p = p;
            this.grosso = grosso;
        }
    }

    public static void feixe(PurezaPayloads.Feixe p) {
        feixe(p, 1.0F);
    }

    /** {@code grosso}: quantas vezes mais largo que o do teleporte. */
    static void feixe(PurezaPayloads.Feixe p, float grosso) {
        FEIXES.add(new Feixe(p, grosso));
    }

    public static void piscar(int ticks) {
        clarao = claraoTotal = Math.max(1, ticks);
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        FEIXES.clear();
        clarao = 0;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            FEIXES.clear();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        if (clarao > 0) {
            clarao--;
        }
        // montado no feixe o jogo avisaria "aperte Shift para descer"; aqui nao se desce
        if (mc.player != null && mc.player.getVehicle() instanceof CarregadorDeLuz) {
            mc.gui.setOverlayMessage(Component.empty(), false);
        }
        RandomSource sorte = mc.level.random;
        Iterator<Feixe> it = FEIXES.iterator();
        while (it.hasNext()) {
            Feixe f = it.next();
            if (++f.idade > f.p.ticks()) {
                it.remove();
                continue;
            }
            if (f.idade >= DESCIDA) {
                for (int i = 0; i < Math.max(3, Math.round(f.grosso * 4.0F)); i++) {
                    double a = sorte.nextDouble() * Math.PI * 2.0D;
                    double r = (0.7D + sorte.nextDouble() * 2.4D) * f.grosso;
                    mc.level.addParticle(i == 0 ? ParticleTypes.WAX_ON : ParticleTypes.END_ROD,
                            f.p.x() + Math.cos(a) * r, f.p.base() + 0.1D, f.p.z() + Math.sin(a) * r,
                            0.0D, 0.05D + sorte.nextDouble() * 0.12D, 0.0D);
                }
            }
        }
    }

    @SubscribeEvent
    public static void desenhar(RenderLevelStageEvent evento) {
        if (evento.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || FEIXES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = evento.getCamera().getPosition();
        float parcial = evento.getPartialTick().getGameTimeDeltaPartialTick(false);
        PoseStack pilha = evento.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (Feixe f : FEIXES) {
            float idade = f.idade + parcial;
            float some = Mth.clamp((f.p.ticks() - idade) / SUMINDO, 0.0F, 1.0F);
            float desceu = Mth.clamp(idade / DESCIDA, 0.0F, 1.0F);
            desceu = desceu * desceu;
            float base = ALTURA * (1.0F - desceu);
            pilha.pushPose();
            pilha.translate(f.p.x() - cam.x, f.p.base() - cam.y, f.p.z() - cam.z);
            float pulso = f.grosso * (1.0F + 0.06F * Mth.sin(idade * 0.45F));
            // quem esta dentro (ou colado) ve o feixe mais transparente, para nao ficar tudo branco
            float perto = (float) Math.hypot(cam.x - f.p.x(), cam.z - f.p.z());
            float forte = some * Mth.clamp(perto / (8.0F * Math.max(1.0F, f.grosso)), 0.55F, 1.0F);
            // o miolo gira num sentido e o halo no outro; a textura corre para baixo
            RenderType luz = RenderType.eyes(FEIXE);
            VertexConsumer vc = buffers.getBuffer(luz);
            // brilho forte: miolo quase cheio, duas camadas por cima e um halo largo
            cilindro(pilha.last(), vc, 0.55F * pulso * some, base, ALTURA, idade * 0.11F, idade * 0.045F, 1.0F * forte);
            cilindro(pilha.last(), vc, 0.62F * pulso * some, base, ALTURA, -idade * 0.09F, idade * 0.05F, 0.8F * forte);
            cilindro(pilha.last(), vc, 1.05F * pulso * some, base, ALTURA, -idade * 0.06F, idade * 0.028F, 0.65F * forte);
            cilindro(pilha.last(), vc, 1.75F * f.grosso * some, base, ALTURA, idade * 0.02F, idade * 0.012F, 0.35F * forte);
            cilindro(pilha.last(), vc, 2.6F * f.grosso * some, base, ALTURA, -idade * 0.015F, idade * 0.01F, 0.14F * forte);
            buffers.endBatch(luz);
            RenderType chao = RenderType.eyes(ANEL);
            VertexConsumer anel = buffers.getBuffer(chao);
            float cresce = Mth.clamp(idade / 26.0F, 0.0F, 1.0F) * f.grosso;
            anel(pilha.last(), anel, 3.6F * cresce, 0.06F, idade * 0.025F, some);
            anel(pilha.last(), anel, 3.6F * cresce, 0.07F, idade * 0.025F, some);
            anel(pilha.last(), anel, 2.0F * cresce, 0.09F, -idade * 0.055F, some * 0.8F);
            buffers.endBatch(chao);
            pilha.popPose();
        }
    }

    /** O raio das maos de um Puro: a pilha ja esta na mao, com o y apontado para o alvo. */
    static void raio(PoseStack pilha, MultiBufferSource.BufferSource buffers, float longe, float t, float forte, float grosso) {
        RenderType luz = RenderType.eyes(FEIXE);
        VertexConsumer vc = buffers.getBuffer(luz);
        float g = grosso * forte * (1.0F + 0.08F * Mth.sin(t * 1.3F));
        cilindro(pilha.last(), vc, 0.10F * g, 0.0F, longe, t * 0.30F, t * 0.09F, forte);
        cilindro(pilha.last(), vc, 0.17F * g, 0.0F, longe, -t * 0.24F, t * 0.12F, 0.8F * forte);
        cilindro(pilha.last(), vc, 0.30F * g, 0.0F, longe, t * 0.15F, t * 0.07F, 0.45F * forte);
        cilindro(pilha.last(), vc, 0.52F * g, 0.0F, longe, -t * 0.10F, t * 0.05F, 0.18F * forte);
        buffers.endBatch(luz);
        // o clarao no ponto em que bate
        RenderType fim = RenderType.eyes(ANEL);
        VertexConsumer a = buffers.getBuffer(fim);
        anel(pilha.last(), a, 0.9F * g, longe - 0.06F, t * 0.2F, forte);
        anel(pilha.last(), a, 0.5F * g, longe - 0.08F, -t * 0.3F, forte);
        buffers.endBatch(fim);
    }

    private static void cilindro(PoseStack.Pose pose, VertexConsumer vc, float raio, float base, float topo,
                                 float giro, float corre, float forca) {
        if (topo - base < 0.05F || raio < 0.02F) {
            return;
        }
        int tom = (int) (255 * Mth.clamp(forca, 0.0F, 1.0F));
        float v0 = corre % 1.0F;
        float v1 = v0 + (topo - base) / 6.0F;
        for (int i = 0; i < LADOS; i++) {
            float a = giro + i * Mth.TWO_PI / LADOS;
            float b = giro + (i + 1) * Mth.TWO_PI / LADOS;
            float ax = Mth.cos(a) * raio, az = Mth.sin(a) * raio;
            float bx = Mth.cos(b) * raio, bz = Mth.sin(b) * raio;
            float u0 = i * 2.0F / LADOS, u1 = (i + 1) * 2.0F / LADOS;
            // as duas faces (o tipo de desenho esconde as costas)
            vertice(pose, vc, ax, base, az, u0, v1, tom);
            vertice(pose, vc, bx, base, bz, u1, v1, tom);
            vertice(pose, vc, bx, topo, bz, u1, v0, tom);
            vertice(pose, vc, ax, topo, az, u0, v0, tom);
            vertice(pose, vc, ax, topo, az, u0, v0, tom);
            vertice(pose, vc, bx, topo, bz, u1, v0, tom);
            vertice(pose, vc, bx, base, bz, u1, v1, tom);
            vertice(pose, vc, ax, base, az, u0, v1, tom);
        }
    }

    private static void anel(PoseStack.Pose pose, VertexConsumer vc, float raio, float y, float giro, float forca) {
        if (raio < 0.05F) {
            return;
        }
        int tom = (int) (255 * Mth.clamp(forca, 0.0F, 1.0F));
        float[][] uv = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
        float[][] c = new float[4][];
        for (int i = 0; i < 4; i++) {
            float a = giro - i * Mth.HALF_PI;
            c[i] = new float[] {Mth.cos(a) * raio * 1.414F, Mth.sin(a) * raio * 1.414F};
        }
        for (int i = 0; i < 4; i++) {
            vertice(pose, vc, c[i][0], y, c[i][1], uv[i][0], uv[i][1], tom);
        }
        for (int i = 3; i >= 0; i--) {
            vertice(pose, vc, c[i][0], y, c[i][1], uv[i][0], uv[i][1], tom);
        }
    }

    private static void vertice(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z, float u, float v, int tom) {
        vc.addVertex(pose, x, y, z)
                .setColor(tom, tom, tom, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0)
                .setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    public static void clarao(GuiGraphics g, DeltaTracker delta) {
        if (clarao <= 0) {
            return;
        }
        float resto = Mth.clamp((clarao - delta.getGameTimeDeltaPartialTick(false)) / claraoTotal, 0.0F, 1.0F);
        // sobe depressa e apaga devagar
        float alfa = resto > 0.75F ? (1.0F - resto) * 4.0F : resto / 0.75F;
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), (int) (Mth.clamp(alfa, 0.0F, 1.0F) * 245) << 24 | 0xFFF3D0);
    }
}
