package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.shaders.FogShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Neblina da Floresta das Betulas: quanto mais para dentro, mais perto ela fecha e mais acinzentada fica a vista.
 * A profundidade vem do servidor ({@link NeblinaPayload}) e muda devagar aqui, sem pulos.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientNeblina {
    /** Distancia da neblina bem no fundo da floresta (em blocos). */
    private static final float DISTANCIA_NO_FUNDO = 14.0F;
    private static float alvo = 0.0F;
    private static float atual = 0.0F;
    private static float anterior = 0.0F;

    private ClientNeblina() {}

    public static void receber(float fundo) {
        alvo = fundo;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        if (Minecraft.getInstance().level == null) {
            alvo = atual = anterior = 0.0F;
            return;
        }
        anterior = atual;
        // ~3 segundos para ir de nada a neblina cheia (e para sumir ao sair)
        float passo = 0.017F;
        atual += Math.max(-passo, Math.min(passo, alvo - atual));
    }

    private static float agora(double parcial) {
        float f = anterior + (atual - anterior) * (float) parcial;
        return f * f * (3.0F - 2.0F * f); // suaviza o comeco e o fim
    }

    @SubscribeEvent
    public static void neblina(ViewportEvent.RenderFog evento) {
        float f = agora(evento.getPartialTick());
        if (f <= 0.001F || evento.getMode() != FogRenderer.FogMode.FOG_TERRAIN) {
            return;
        }
        float longe = evento.getFarPlaneDistance();
        float novoLonge = longe + (DISTANCIA_NO_FUNDO - longe) * f;
        float novoPerto = Math.min(evento.getNearPlaneDistance(), novoLonge * 0.08F) * (1.0F - f) + (-4.0F) * f;
        evento.setFarPlaneDistance(Math.max(DISTANCIA_NO_FUNDO, novoLonge));
        evento.setNearPlaneDistance(novoPerto);
        evento.setFogShape(FogShape.SPHERE);
        evento.setCanceled(true); // necessario para o NeoForge usar os valores acima
    }

    @SubscribeEvent
    public static void cor(ViewportEvent.ComputeFogColor evento) {
        float f = agora(evento.getPartialTick()) * 0.85F;
        if (f <= 0.001F) {
            return;
        }
        // cinza-azulado palido
        evento.setRed(evento.getRed() + (0.62F - evento.getRed()) * f);
        evento.setGreen(evento.getGreen() + (0.65F - evento.getGreen()) * f);
        evento.setBlue(evento.getBlue() + (0.69F - evento.getBlue()) * f);
    }
}
