package br.csmp.core;

import com.mojang.blaze3d.systems.RenderSystem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Fade da barra do Medidor de Caos (/csmp caos barra esconder|mostrar).
 *
 * A barra e uma bossbar do jogo, que so liga e desliga. O servidor avisa antes (BarraPayload) e este lado desenha as
 * barras de chefe com transparencia durante a transicao. Para esconder, o servidor so desliga a bossbar de verdade um
 * pouco depois do fade; passado esse tempo o cliente volta a desenhar normalmente (outras barras de chefe nao somem).
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientBarra {
    private static final long FADE_MS = 900;
    /** Depois disto o servidor ja desligou a bossbar; o cliente para de mexer na transparencia. */
    private static final long SEGURA_MS = 3000;

    private enum Fase { PARADA, SUMINDO, APARECENDO }

    private static Fase fase = Fase.PARADA;
    private static long inicio;
    /** Transparencia em que a transicao comecou (0 a 1). */
    private static float de = 1.0F;
    private static boolean modulando;

    private ClientBarra() {}

    /** Chamado quando o servidor manda mostrar (true) ou esconder (false) a barra. */
    public static void definir(boolean visivel) {
        float agora = alfa();
        if (visivel) {
            de = fase == Fase.SUMINDO ? agora : 0.0F;
            fase = Fase.APARECENDO;
        } else {
            de = fase == Fase.APARECENDO ? agora : 1.0F;
            fase = Fase.SUMINDO;
        }
        inicio = System.currentTimeMillis();
    }

    /** 1 = opaca, 0 = invisivel. */
    private static float alfa() {
        long t = System.currentTimeMillis() - inicio;
        switch (fase) {
            case SUMINDO -> {
                if (t >= SEGURA_MS) {
                    fase = Fase.PARADA;
                    return 1.0F;
                }
                float p = Math.min(1.0F, (float) t / FADE_MS);
                return de * (1.0F - suave(p));
            }
            case APARECENDO -> {
                if (t >= FADE_MS) {
                    fase = Fase.PARADA;
                    return 1.0F;
                }
                return de + (1.0F - de) * suave((float) t / FADE_MS);
            }
            default -> {
                return 1.0F;
            }
        }
    }

    /**
     * Cor das letras das barras de chefe durante a transicao. As letras saem num lote desenhado mais tarde (o
     * ImmediatelyFast junta o texto da tela), quando a transparencia do desenho ja voltou ao normal: por isso ela vai
     * dentro da propria cor. Chamado pelo BarraTextoMixin.
     */
    public static int corDoTexto(int cor) {
        float a = alfa();
        if (a >= 0.999F) return cor;
        // abaixo de 4 o jogo entende "sem transparencia informada" e desenha opaco
        int alfa = Math.max(4, (int) (a * 255.0F));
        return (alfa << 24) | (cor & 0x00FFFFFF);
    }

    private static float suave(float p) {
        return p * p * (3.0F - 2.0F * p);
    }

    @SubscribeEvent
    public static void antes(RenderGuiLayerEvent.Pre evento) {
        if (!VanillaGuiLayers.BOSS_OVERLAY.equals(evento.getName())) return;
        float a = alfa();
        if (a >= 0.999F) return;
        if (a <= 0.01F) {
            evento.setCanceled(true);
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, a);
        modulando = true;
    }

    @SubscribeEvent
    public static void depois(RenderGuiLayerEvent.Post evento) {
        if (!modulando || !VanillaGuiLayers.BOSS_OVERLAY.equals(evento.getName())) return;
        evento.getGuiGraphics().flush(); // o texto so e desenhado aqui: sai ainda com a transparencia
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        modulando = false;
    }
}
