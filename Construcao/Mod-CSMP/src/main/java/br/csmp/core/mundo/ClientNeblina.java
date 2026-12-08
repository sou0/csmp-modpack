package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Nevoeiro da Floresta das Betulas. Duas partes:
 *  - tufos de nevoa de verdade ({@link NevoaParticula}) espalhados perto do chao em volta do jogador: o nevoeiro esta
 *    no mundo, entre as arvores, e fica mais cheio quanto mais para dentro da floresta;
 *  - a nevoa de distancia, estilo Silent Hill: no fundo da floresta so se ve uns 16 blocos e o ceu some no cinza.
 *    Ela e aplicada pelo FogRendererMixin depois dos outros mods de nevoa (o Atmospherics apagava a nossa).
 * A profundidade vem do servidor ({@link NeblinaPayload}) e muda devagar aqui, sem pulos.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientNeblina {
    /** Ate onde se enxerga no fundo da floresta (em blocos): as arvores alem disso somem no cinza. */
    private static final float DISTANCIA_NO_FUNDO = 16.0F;
    /** Maximo de tufos de nevoa vivos ao mesmo tempo. */
    private static final int MAXIMO_DE_TUFOS = 160;
    /** Distancia (em blocos) ate onde nascem tufos em volta do jogador. */
    private static final float RAIO_DOS_TUFOS = 22.0F;

    private static float alvo = 0.0F;
    private static float atual = 0.0F;
    private static float anterior = 0.0F;
    private static final RandomSource SORTE = RandomSource.create();

    private ClientNeblina() {}

    public static void receber(float fundo) {
        alvo = fundo;
    }

    /** O quanto a nevoa esta cheia agora (0 a 1). As nuvens do Create Sky somem junto (ClientCaos). */
    public static float cheia() {
        return atual;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            alvo = atual = anterior = 0.0F;
            NevoaParticula.vivos = 0;
            return;
        }
        anterior = atual;
        // ~3 segundos para ir de nada a neblina cheia (e para sumir ao sair)
        float passo = 0.017F;
        atual += Math.max(-passo, Math.min(passo, alvo - atual));
        if (!mc.isPaused()) {
            soltarTufos(mc, agora(1.0D));
        }
    }

    /** Solta tufos novos em volta do jogador, perto do chao, ate o limite (que cresce com a profundidade). */
    private static void soltarTufos(Minecraft mc, float f) {
        if (f <= 0.02F) {
            return;
        }
        int limite = (int) (MAXIMO_DE_TUFOS * f);
        int porTick = 1 + (int) (3 * f);
        var nivel = mc.level;
        var jogador = mc.player;
        for (int i = 0; i < porTick && NevoaParticula.vivos < limite; i++) {
            double ang = SORTE.nextDouble() * Math.PI * 2.0D;
            // mais tufos longe do que colado na camera (um tufo na cara so embranquece a tela)
            double dist = 4.0D + Math.sqrt(SORTE.nextDouble()) * (RAIO_DOS_TUFOS - 4.0D);
            double x = jogador.getX() + Math.cos(ang) * dist;
            double z = jogador.getZ() + Math.sin(ang) * dist;
            int chao = nivel.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            double y = chao + 0.4D + SORTE.nextDouble() * SORTE.nextDouble() * 6.0D;
            if (Math.abs(y - jogador.getY()) > 24.0D) {
                continue;
            }
            nivel.addParticle(NevoaParticula.NEVOA.get(), x, y, z, f, 0.0D, 0.0D);
        }
    }

    private static float agora(double parcial) {
        float f = anterior + (atual - anterior) * (float) parcial;
        return f * f * (3.0F - 2.0F * f); // suaviza o comeco e o fim
    }

    /** Teto da distancia dos olhos: 48 blocos fora da nevoa, 24 no fundo dela (o resto e ajustado pelo OlhosOrcamento). */
    public static int distanciaDosOlhos() {
        return 48 - (int) (24.0F * atual);
    }

    /** A floresta nao entra embaixo d'agua, na lava, na neve em po, nem com cegueira ou escuridao. */
    private static boolean nevoaPropria(net.minecraft.client.Camera camera) {
        if (camera.getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) {
            return false;
        }
        return !(camera.getEntity() instanceof net.minecraft.world.entity.LivingEntity vivo)
                || (!vivo.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                && !vivo.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS));
    }

    /**
     * Distancias da nevoa (comeco, fim) na floresta, estilo Silent Hill: no fundo dela so se enxerga uns
     * {@link #DISTANCIA_NO_FUNDO} blocos e o ceu some no mesmo cinza. Chamado pelo FogRendererMixin depois de todos
     * os outros mods de nevoa. Devolve null fora da floresta (nao mexe em nada).
     */
    public static float[] distancias(net.minecraft.client.Camera camera, FogRenderer.FogMode modo, float comeco, float fim,
                                     float parcial) {
        float f = agora(parcial);
        if (f <= 0.001F || !nevoaPropria(camera)) {
            return null;
        }
        if (modo == FogRenderer.FogMode.FOG_SKY) {
            float c = ceu(f);
            return new float[] {comeco * (1.0F - c), Math.max(0.5F, fim + (0.5F - fim) * c)};
        }
        // a visao encolhe aos poucos (curva exponencial): na borda quase nada, no meio do caminho uns 60 blocos,
        // e so no centro chega a DISTANCIA_NO_FUNDO
        float novoFim = fim <= DISTANCIA_NO_FUNDO ? fim
                : DISTANCIA_NO_FUNDO * (float) Math.pow(fim / DISTANCIA_NO_FUNDO, 1.0F - f);
        return new float[] {Math.min(comeco, novoFim * 0.05F) * (1.0F - f), novoFim};
    }

    /** O ceu so fica cinza mais para dentro (na borda ainda se ve o ceu). */
    private static float ceu(float f) {
        return f * f;
    }

    /** Cor da nevoa na floresta: cinza claro de dia, escurecendo junto com o ceu. Null fora da floresta. */
    public static float[] cor(net.minecraft.client.Camera camera, float r, float g, float b, float parcial) {
        float f = agora(parcial);
        if (f <= 0.001F || !nevoaPropria(camera)) {
            return null;
        }
        var nivel = Minecraft.getInstance().level;
        float dia = nivel == null ? 1.0F : Math.max(0.0F, Math.min(1.0F, (nivel.getSkyDarken(1.0F) - 0.2F) / 0.8F));
        float luz = 0.10F + 0.90F * dia;
        CINZA[0] = 0.72F * luz;
        CINZA[1] = 0.74F * luz;
        CINZA[2] = 0.77F * luz;
        return new float[] {
                r + (CINZA[0] - r) * f,
                g + (CINZA[1] - g) * f,
                b + (CINZA[2] - b) * f};
    }

    /** Ultimo cinza calculado para a nevoa (usado para pintar o ceu). */
    private static final float[] CINZA = {0.72F, 0.74F, 0.77F};

    /**
     * Pinta o ceu (o desenhado por qualquer mod: Atmospherics, Create Sky...) com o cinza da nevoa, logo depois dele e
     * antes do terreno. Sem isso, os chunks que o Sodium deixa de desenhar atras da nevoa (ele economiza o que a nevoa
     * esconde) viravam "buracos" azuis com o ceu aparecendo.
     */
    @SubscribeEvent
    public static void pintarCeu(net.neoforged.neoforge.client.event.RenderLevelStageEvent evento) {
        if (evento.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_SKY) {
            return;
        }
        float f = agora(evento.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (f <= 0.001F || !nevoaPropria(evento.getCamera())) {
            return;
        }
        pintarTela(CINZA[0], CINZA[1], CINZA[2], ceu(f));
    }

    /** Cobre a tela inteira com uma cor; chamado depois do ceu e antes do terreno. */
    public static void pintarTela(float r, float g, float b, float a) {
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        com.mojang.blaze3d.systems.RenderSystem.backupProjectionMatrix();
        com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(new org.joml.Matrix4f(), com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
        var pilha = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
        pilha.pushMatrix();
        pilha.identity();
        com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
        var pincel = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(
                com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        pincel.addVertex(-1.0F, -1.0F, 0.0F).setColor(r, g, b, a);
        pincel.addVertex(1.0F, -1.0F, 0.0F).setColor(r, g, b, a);
        pincel.addVertex(1.0F, 1.0F, 0.0F).setColor(r, g, b, a);
        pincel.addVertex(-1.0F, 1.0F, 0.0F).setColor(r, g, b, a);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(pincel.buildOrThrow());
        pilha.popMatrix();
        com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
        com.mojang.blaze3d.systems.RenderSystem.restoreProjectionMatrix();
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
    }
}
