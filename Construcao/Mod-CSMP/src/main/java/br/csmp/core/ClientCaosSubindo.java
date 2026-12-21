package br.csmp.core;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Animacao de quando o Medidor de Caos sobe: a barra treme, o pedaco ganho acende e um "+N" sai dela. Quanto maior a
 * subida, mais forte; ao mudar de nivel (25, 50, 75, 100) treme mais e bate um coracao.
 *
 * So a barra do medidor treme (as outras barras de chefe ficam paradas): o deslocamento entra logo antes de o jogo
 * desenha-la e sai antes da proxima barra ou no fim da camada.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientCaosSubindo {
    private static final float DURA_MS = 1700.0F;
    private static final float TREME_MS = 800.0F;
    private static final int LARGURA = 182;

    private static long inicio;
    private static boolean ativo;
    private static int de;
    private static int ate;
    private static boolean mudouDeNivel;

    private static boolean deslocada;
    private static int barraX;
    private static int barraY = -1;

    private ClientCaosSubindo() {}

    static void subiu(int antes, int agora) {
        long t = System.currentTimeMillis();
        // outra subida no meio da animacao: soma no mesmo "+N"
        de = ativo && t - inicio < DURA_MS ? Math.min(de, antes) : antes;
        ate = agora;
        inicio = t;
        ativo = true;
        mudouDeNivel = nivel(antes) != nivel(agora);
        if (mudouDeNivel && Minecraft.getInstance().level != null) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.WARDEN_HEARTBEAT, 0.7F, 0.9F));
        }
    }

    static void parar() {
        ativo = false;
    }

    private static int nivel(int caos) {
        return Math.min(4, caos / 25);
    }

    private static float tempo() {
        return System.currentTimeMillis() - inicio;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void antesDaBarra(CustomizeGuiOverlayEvent.BossEventProgress evento) {
        soltar(evento.getGuiGraphics());
        if (!ativo || !evento.getBossEvent().getName().getString().startsWith("MEDIDOR DE CAOS")) return;
        float t = tempo();
        if (t >= DURA_MS) {
            ativo = false;
            return;
        }
        barraX = evento.getX();
        barraY = evento.getY();
        float resto = Math.max(0.0F, 1.0F - t / TREME_MS);
        float forca = (mudouDeNivel ? 4.0F : Math.min(3.0F, 0.8F + (ate - de) * 0.2F)) * resto * resto;
        PoseStack pose = evento.getGuiGraphics().pose();
        pose.pushPose();
        pose.translate(Mth.sin(t * 0.071F) * forca, Mth.sin(t * 0.093F + 1.1F) * forca * 0.5F, 0.0F);
        deslocada = true;
    }

    /** Desenha o brilho por cima da barra ja pronta e devolve a posicao normal. */
    private static void soltar(GuiGraphics g) {
        if (!deslocada) return;
        deslocada = false;
        brilho(g, tempo());
        g.pose().popPose();
    }

    @SubscribeEvent
    public static void depois(RenderGuiLayerEvent.Post evento) {
        if (VanillaGuiLayers.BOSS_OVERLAY.equals(evento.getName())) soltar(evento.getGuiGraphics());
    }

    private static void brilho(GuiGraphics g, float t) {
        float p = Mth.clamp(t / DURA_MS, 0.0F, 1.0F);
        float some = (1.0F - p) * (1.0F - p);
        int x0 = barraX + LARGURA * de / 100;
        int x1 = Math.max(x0 + 2, barraX + LARGURA * ate / 100);
        int y = barraY;
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 1.0F);

        // o pedaco ganho: branco quente que esfria para vermelho
        float quente = Math.max(0.0F, 1.0F - t / 450.0F);
        g.fill(x0, y, x1, y + 5, cor(some, 255, (int) Mth.lerp(quente, 60, 245), (int) Mth.lerp(quente, 45, 225)));
        // contorno que se abre para fora da barra e some
        float abre = Math.min(1.0F, t / 600.0F);
        int fora = 1 + (int) (abre * (mudouDeNivel ? 4 : 2));
        int linha = cor((1.0F - abre) * 0.8F, 255, 90, 60);
        g.renderOutline(barraX - fora, y - fora, LARGURA + fora * 2, 5 + fora * 2, linha);
        // clarao que corre do comeco ate a ponta
        if (t < 500.0F) {
            int cabeca = barraX + (int) ((x1 - barraX) * (t / 500.0F));
            for (int i = 0; i < 14; i++) {
                int cx = cabeca - i;
                if (cx < barraX) break;
                g.fill(cx, y, cx + 1, y + 5, cor(0.6F * (1.0F - i / 14.0F), 255, 235, 210));
            }
        }
        // "+N" subindo da ponta
        Font fonte = Minecraft.getInstance().font;
        String mais = "+" + (ate - de);
        float entra = Math.min(1.0F, t / 140.0F);
        float alfa = entra * Mth.clamp((DURA_MS - t) / 500.0F, 0.0F, 1.0F);
        if (alfa > 0.05F) {
            float escala = 1.0F + 0.5F * Math.max(0.0F, 1.0F - t / 260.0F);
            g.pose().translate(barraX + LARGURA + 6.0F, y + 2.5F - 4.0F * p, 0.0F);
            g.pose().scale(escala, escala, 1.0F);
            g.drawString(fonte, mais, 0, -4, cor(alfa, 255, 96, 72), true);
        }
        g.pose().popPose();
    }

    private static int cor(float alfa, int r, int v, int a) {
        return (int) (Mth.clamp(alfa, 0.0F, 1.0F) * 255.0F) << 24 | r << 16 | v << 8 | a;
    }
}
