package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * O que o cliente ve dos Monolitos:
 * <ul>
 *   <li>Noite em volta: perto de um Monolito de pe o ceu escurece (noite cheia a 48 blocos, some aos 110).</li>
 *   <li>Durante a Vigilia de um Arauto, o ceu escurece em todo o mundo.</li>
 *   <li>Um feixe ciano sobe do Nucleo ate o ceu (visivel de longe).</li>
 *   <li>No cerco: uma cupula de luz dourada em volta do Monolito, a barra do cerco no lugar da barra do Caos e a
 *   musica do finale.</li>
 *   <li>No fim do seculo Sculk: aurora no ceu.</li>
 * </ul>
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class MundoCliente {
    static final ResourceLocation CUPULA = NucleoRenderer.tex("cupula");
    static final ResourceLocation AURORA = NucleoRenderer.tex("aurora");

    private static List<ArautoPayloads.Monolitos.Ponto> pontos = List.of();
    private static int derrotados;
    private static boolean vigilia;
    private static int auroraTotal;
    private static int auroraFalta;
    private static float noite;
    private static float noiteAntes;
    private static float barraMostrada;
    private static float barraAlvo = -1.0F;
    private static int flash;
    private static String barraDe;

    private MundoCliente() {}

    static void monolitos(ArautoPayloads.Monolitos p) {
        pontos = List.copyOf(p.pontos());
        derrotados = p.derrotados();
        vigilia = p.vigilia() != 0;
    }

    private static java.util.Set<Integer> caidos = java.util.Set.of();

    static void caidos(List<Integer> ids) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            for (int id : caidos) {
                if (!ids.contains(id) && mc.level.getEntity(id) instanceof net.minecraft.world.entity.player.Player p) {
                    p.setForcedPose(null);
                }
            }
        }
        caidos = java.util.Set.copyOf(ids);
    }

    static void aurora(int ticks) {
        auroraTotal = ticks;
        auroraFalta = ticks;
    }

    // ------------------------------------------------------------------ noite

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        float alvo = 0.0F;
        Vec3 eu = mc.player.position();
        for (var o : pontos) {
            if (o.estado() > Monolito.Estado.DESPERTO.ordinal()) {
                continue;
            }
            double d = Math.hypot(o.x() - eu.x, o.z() - eu.z);
            float f = 1.0F - Mth.clamp((float) ((d - 48.0D) / 62.0D), 0.0F, 1.0F);
            alvo = Math.max(alvo, f * f * (3.0F - 2.0F * f));
        }
        if (vigilia && mc.level.dimension() == Level.OVERWORLD) {
            alvo = Math.max(alvo, 0.75F);
        }
        if (auroraFalta > 0 && mc.level.dimension() == Level.OVERWORLD) {
            alvo = Math.max(alvo, 0.9F * Mth.clamp(auroraFalta / 400.0F, 0.0F, 1.0F)); // a aurora precisa de ceu escuro
        }
        for (int id : caidos) {
            if (mc.level.getEntity(id) instanceof net.minecraft.world.entity.player.Player p) {
                p.setForcedPose(net.minecraft.world.entity.Pose.SWIMMING);
            }
        }
        noiteAntes = noite;
        noite += (alvo - noite) * 0.04F;
        if (Math.abs(alvo - noite) < 0.001F) {
            noite = alvo;
        }
        if (auroraFalta > 0) {
            auroraFalta--;
        }
        // barra do cerco
        ArautoPayloads.Monolitos.Ponto c = cercoPerto();
        if (c == null) {
            barraAlvo = -1.0F;
            barraDe = null;
        } else {
            if (barraAlvo >= 0.0F && Math.abs(c.cerco() - barraAlvo) > 4.0F) {
                flash = 20;
            }
            if (!c.nome().equals(barraDe)) {
                barraMostrada = c.cerco();
                barraDe = c.nome();
            }
            barraAlvo = c.cerco();
            barraMostrada += (barraAlvo - barraMostrada) * 0.12F;
        }
        if (flash > 0) {
            flash--;
        }
    }

    /** Usado pelo mixin do relogio do cliente: puxa a hora para a meia-noite conforme a noite em volta. */
    public static long hora(long original) {
        Minecraft mc = Minecraft.getInstance();
        float f = Mth.lerp(mc.getTimer().getGameTimeDeltaPartialTick(false), noiteAntes, noite);
        if (f <= 0.001F) {
            return original;
        }
        long dia = Math.floorMod(original, 24000L);
        long base = original - dia;
        // vai pelo caminho do por do sol: de manha (antes das 6h) conta como depois da meia-noite
        double de = dia < 6000 ? dia + 24000 : dia;
        double para = 18000.0D;
        if (de > 18000.0D) {
            para = de; // ja passou da meia-noite: segura onde esta ate a madrugada
            para = Math.max(18000.0D, Math.min(de, 22000.0D));
        }
        return base + (long) Mth.lerp(f, de, para);
    }

    private static ArautoPayloads.Monolitos.Ponto cercoPerto() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        ArautoPayloads.Monolitos.Ponto melhor = null;
        double md = Cerco.RAIO_BARRA * Cerco.RAIO_BARRA;
        for (var o : pontos) {
            if (o.cerco() < 0.0F) {
                continue;
            }
            double dx = o.x() - mc.player.getX(), dz = o.z() - mc.player.getZ();
            double d = dx * dx + dz * dz;
            if (d < md) {
                md = d;
                melhor = o;
            }
        }
        return melhor;
    }

    /** A musica do finale toca para quem esta num cerco que ja comecou. */
    public static boolean musicaDoCerco() {
        var c = cercoPerto();
        return c != null && c.ancoras() == 0;
    }

    // ------------------------------------------------------------------ feixe e cupula

    @SubscribeEvent
    public static void desenhar(RenderLevelStageEvent evento) {
        if (evento.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            aurora(evento);
            return;
        }
        if (evento.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || pontos.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Vec3 cam = evento.getCamera().getPosition();
        float parcial = evento.getPartialTick().getGameTimeDeltaPartialTick(false);
        float t = mc.level.getGameTime() + parcial;
        PoseStack pilha = evento.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (var o : pontos) {
            double dx = o.x() - cam.x, dz = o.z() - cam.z;
            if (dx * dx + dz * dz > 640.0D * 640.0D) {
                continue;
            }
            if (o.estado() == Monolito.Estado.ATIVO.ordinal() || o.estado() == Monolito.Estado.DESPERTO.ordinal()) {
                pilha.pushPose();
                pilha.translate(o.x() - cam.x - 0.5D, o.y() + 1.0D - cam.y, o.z() - cam.z - 0.5D);
                int cor = o.escudo() ? 0xFF2DD4C8 : 0xFF0E7C86;
                BeaconRenderer.renderBeaconBeam(pilha, buffers, BeaconRenderer.BEAM_LOCATION, parcial, 0.6F, mc.level.getGameTime(), 0,
                        320, cor, 0.16F, 0.3F);
                pilha.popPose();
            }
            if (o.cerco() >= 0.0F) {
                pilha.pushPose();
                pilha.translate(o.x() - cam.x, o.y() - MonolitoPlanta.NUCLEO_Y - cam.y, o.z() - cam.z);
                cupula(pilha.last(), Tubo.pincel(buffers, RenderType.eyes(CUPULA)), (float) Cerco.RAIO, t, o);
                pilha.popPose();
            }
        }
        buffers.endBatch();
    }

    /** Meia esfera de luz (um pouco abaixo do chao tambem), com a textura correndo devagar. */
    private static void cupula(PoseStack.Pose pose, VertexConsumer vc, float r, float t, ArautoPayloads.Monolitos.Ponto o) {
        int lat = 16, lon = 56;
        float pulso = 0.75F + 0.25F * Mth.sin(t * 0.08F);
        float forca = 0.7F * (0.35F + 0.65F * Mth.clamp(o.cerco() / 100.0F, 0.0F, 1.0F)) * pulso;
        int cr, cg, cb;
        if (o.escudo()) {
            cr = 30; cg = 150; cb = 145;
        } else {
            cr = 150; cg = 110; cb = 40;
        }
        if (o.ancoras() > 0) {
            forca *= 0.35F;
        }
        int cor = 0xFF000000 | (int) (cr * forca) << 16 | (int) (cg * forca) << 8 | (int) (cb * forca);
        float desliza = t * 0.0015F;
        for (int i = 0; i < lat; i++) {
            float a1 = -0.15F + (i / (float) lat) * ((float) Math.PI / 2 + 0.15F);
            float a2 = -0.15F + ((i + 1) / (float) lat) * ((float) Math.PI / 2 + 0.15F);
            for (int j = 0; j < lon; j++) {
                float b1 = j / (float) lon * (float) Math.PI * 2, b2 = (j + 1) / (float) lon * (float) Math.PI * 2;
                Vector p1 = ponto(r, a1, b1), p2 = ponto(r, a1, b2), p3 = ponto(r, a2, b2), p4 = ponto(r, a2, b1);
                float u1 = j / (float) lon * 28.0F + desliza, u2 = (j + 1) / (float) lon * 28.0F + desliza;
                float v1 = i / (float) lat * 8.0F - desliza, v2 = (i + 1) / (float) lat * 8.0F - desliza;
                quad(pose, vc, p1, p2, p3, p4, u1, u2, v1, v2, cor);
                quad(pose, vc, p4, p3, p2, p1, u1, u2, v2, v1, cor);
            }
        }
    }

    private record Vector(float x, float y, float z) {}

    private static Vector ponto(float r, float a, float b) {
        return new Vector(Mth.cos(a) * Mth.cos(b) * r, Mth.sin(a) * r, Mth.cos(a) * Mth.sin(b) * r);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer vc, Vector a, Vector b, Vector c, Vector d, float u1, float u2,
                             float v1, float v2, int cor) {
        v(pose, vc, a, u1, v1, cor);
        v(pose, vc, b, u2, v1, cor);
        v(pose, vc, c, u2, v2, cor);
        v(pose, vc, d, u1, v2, cor);
    }

    private static void v(PoseStack.Pose pose, VertexConsumer vc, Vector p, float u, float v, int cor) {
        vc.addVertex(pose, p.x, p.y, p.z).setColor(cor).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    // ------------------------------------------------------------------ aurora

    private static void aurora(RenderLevelStageEvent evento) {
        Minecraft mc = Minecraft.getInstance();
        if (auroraFalta <= 0 || mc.level == null || mc.level.dimension() != Level.OVERWORLD) {
            return;
        }
        float parcial = evento.getPartialTick().getGameTimeDeltaPartialTick(false);
        float t = mc.level.getGameTime() + parcial;
        float passou = auroraTotal - auroraFalta;
        float forca = Mth.clamp(passou / 200.0F, 0.0F, 1.0F) * Mth.clamp(auroraFalta / 400.0F, 0.0F, 1.0F);
        PoseStack pilha = evento.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = Tubo.pincel(buffers, RenderType.eyes(AURORA));
        PoseStack.Pose pose = pilha.last();
        int[][] cores = {{40, 255, 140}, {60, 200, 255}, {150, 90, 255}, {40, 255, 180}};
        for (int fita = 0; fita < 4; fita++) {
            float z0 = 70.0F + fita * 22.0F;
            float base = 16.0F + fita * 6.0F;
            int segs = 48;
            for (int k = 0; k < segs; k++) {
                float x1 = -220.0F + k * (440.0F / segs), x2 = x1 + 440.0F / segs;
                float z1 = z0 + 18.0F * Mth.sin(x1 * 0.02F + t * 0.01F + fita);
                float z2 = z0 + 18.0F * Mth.sin(x2 * 0.02F + t * 0.01F + fita);
                float h1 = 30.0F + 12.0F * Mth.sin(x1 * 0.05F - t * 0.03F + fita * 2);
                float h2 = 30.0F + 12.0F * Mth.sin(x2 * 0.05F - t * 0.03F + fita * 2);
                float brilho = forca * (0.55F + 0.45F * Mth.sin(x1 * 0.03F + t * 0.05F + fita));
                int[] c = cores[fita];
                int cor = 0xFF000000 | (int) (c[0] * brilho) << 16 | (int) (c[1] * brilho) << 8 | (int) (c[2] * brilho);
                Vector a = new Vector(x1, base, -z1), b = new Vector(x2, base, -z2);
                Vector cc = new Vector(x2, base + h2, -z2), d = new Vector(x1, base + h1, -z1);
                float u1 = k / (float) segs, u2 = (k + 1) / (float) segs;
                quad(pose, vc, a, b, cc, d, u1, u2, 1.0F, 0.0F, cor);
                quad(pose, vc, d, cc, b, a, u1, u2, 0.0F, 1.0F, cor);
            }
        }
        // a aurora fica longe: sem isto a nevoa (distancia de visao curta) apaga ela
        float nevoa = com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart();
        com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        buffers.endBatch();
        com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(nevoa);
    }

    // ------------------------------------------------------------------ barra do cerco

    @SubscribeEvent
    public static void barra(RenderGuiLayerEvent.Pre evento) {
        if (!VanillaGuiLayers.BOSS_OVERLAY.equals(evento.getName())) {
            return;
        }
        var c = cercoPerto();
        if (c == null) {
            return;
        }
        evento.setCanceled(true); // a barra do cerco toma o lugar da barra do Caos
        Minecraft mc = Minecraft.getInstance();
        GuiGraphics g = evento.getGuiGraphics();
        Font fonte = mc.font;
        float t = (mc.level == null ? 0 : mc.level.getGameTime()) + evento.getPartialTick().getGameTimeDeltaPartialTick(false);
        int largura = 232;
        int x = g.guiWidth() / 2 - largura / 2;
        int y = 4;
        // moldura
        g.fill(x - 1, y - 1, x + largura + 1, y + 31, 0xFF6B5420);
        g.fill(x, y, x + largura, y + 30, 0xE0101418);
        // icone do Monolito: arco de ardosia com o Nucleo no meio
        int ix = x + 6, iy = y + 5;
        int pedra = 0xFF3A3F47;
        g.fill(ix, iy + 4, ix + 3, iy + 20, pedra);
        g.fill(ix + 13, iy + 4, ix + 16, iy + 20, pedra);
        g.fill(ix + 2, iy + 1, ix + 6, iy + 5, pedra);
        g.fill(ix + 10, iy + 1, ix + 14, iy + 5, pedra);
        g.fill(ix + 5, iy, ix + 11, iy + 2, pedra);
        g.fill(ix - 1, iy + 19, ix + 17, iy + 21, 0xFF23272D);
        int nucleo = c.escudo() ? 0xFF2DD4C8 : (int) (t / 6) % 2 == 0 ? 0xFF1FB5B0 : 0xFF0E7C86;
        g.fill(ix + 6, iy + 8, ix + 10, iy + 12, nucleo);
        // titulo
        String titulo = "CERCO · MONOLITO " + c.nome().toUpperCase(Locale.ROOT);
        g.drawString(fonte, titulo, x + 28, y + 4, 0xFFE8B84A, true);
        String direita;
        if (c.ancoras() > 0) {
            direita = "falta " + c.ancoras() + " âncora";
        } else {
            direita = (int) Math.floor(barraMostrada) + "%  " + c.segundos() / 60 + ":" + String.format("%02d", c.segundos() % 60);
        }
        g.drawString(fonte, direita, x + largura - 6 - fonte.width(direita), y + 4, 0xFFD9D2C0, true);
        // a barra
        int bx = x + 28, by = y + 17, bl = largura - 34, ba = 8;
        g.fill(bx - 1, by - 1, bx + bl + 1, by + ba + 1, 0xFF000000);
        g.fill(bx, by, bx + bl, by + ba, 0xFF1A2228);
        int cheio = (int) (bl * Mth.clamp(barraMostrada / 100.0F, 0.0F, 1.0F));
        if (cheio > 0) {
            int corA = c.escudo() ? 0xFF0E7C86 : 0xFFB07A1E;
            int corB = c.escudo() ? 0xFF2DD4C8 : 0xFFF2CE6B;
            g.fillGradient(bx, by, bx + cheio, by + ba, corB, corA);
            // brilho correndo pela barra
            int brilho = (int) ((t * 2.2F) % (bl + 30)) - 15;
            int b1 = Math.max(bx, bx + brilho), b2 = Math.min(bx + cheio, bx + brilho + 12);
            if (b2 > b1) {
                g.fill(b1, by, b2, by + ba, 0x55FFFFFF);
            }
            g.fill(bx + cheio - 1, by, bx + cheio, by + ba, 0xFFFFFFFF);
        }
        // marcas a cada 25%
        for (int k = 1; k < 4; k++) {
            int mx = bx + bl * k / 4;
            g.fill(mx, by, mx + 1, by + ba, 0x66000000);
        }
        if (c.escudo() && (int) (t / 10) % 2 == 0) {
            String s = "CASULO";
            g.drawString(fonte, s, bx + bl / 2 - fonte.width(s) / 2, by, 0xFF2DD4C8, true);
        }
        if (flash > 0) {
            int a = (int) (flash / 20.0F * 120);
            g.fill(x, y, x + largura, y + 30, a << 24 | 0xFFFFFF);
        }
        // contagem dos derrotados
        String placar = derrotados + "/" + Monolito.TOTAL;
        g.drawString(fonte, placar, x + largura / 2 - fonte.width(placar) / 2, y + 33, 0xFF8A8270, true);
    }

    @SubscribeEvent
    public static void sair(ClientPlayerNetworkEvent.LoggingOut evento) {
        pontos = List.of();
        caidos = java.util.Set.of();
        vigilia = false;
        noite = 0.0F;
        noiteAntes = 0.0F;
        auroraFalta = 0;
        barraAlvo = -1.0F;
        barraDe = null;
    }

    @SuppressWarnings("unused")
    private static List<String> nomes() {
        List<String> l = new ArrayList<>();
        for (var o : pontos) {
            l.add(o.nome());
        }
        return l;
    }
}
