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
    private static final float DISTANCIA_NO_FUNDO = 18.0F;
    private static float alvo = 0.0F;
    private static float atual = 0.0F;
    private static float anterior = 0.0F;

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

    /**
     * Nevoa, nao "corte" de distancia: comeca quase no jogador e vai apagando as coisas aos poucos ate
     * {@link #DISTANCIA_NO_FUNDO} blocos, entao as arvores vao sumindo no branco em vez de aparecerem do nada.
     * O ceu tambem entra na nevoa (antes ele ficava limpo e as arvores pareciam recortadas contra ele).
     */
    @SubscribeEvent
    public static void neblina(ViewportEvent.RenderFog evento) {
        float f = agora(evento.getPartialTick());
        if (f <= 0.001F) {
            return;
        }
        float longe = evento.getFarPlaneDistance();
        float perto = evento.getNearPlaneDistance();
        if (evento.getMode() == FogRenderer.FogMode.FOG_SKY) {
            // o ceu vai ficando da cor da nevoa
            evento.setNearPlaneDistance(perto * (1.0F - f));
            evento.setFarPlaneDistance(Math.max(1.0F, longe + (2.0F - longe) * f));
        } else {
            float novoLonge = Math.max(DISTANCIA_NO_FUNDO, longe + (DISTANCIA_NO_FUNDO - longe) * f);
            evento.setFarPlaneDistance(novoLonge);
            evento.setNearPlaneDistance(Math.min(perto, novoLonge * 0.9F) * (1.0F - f));
        }
        evento.setFogShape(FogShape.SPHERE);
        evento.setCanceled(true); // necessario para o NeoForge usar os valores acima
    }

    @SubscribeEvent
    public static void cor(ViewportEvent.ComputeFogColor evento) {
        float f = agora(evento.getPartialTick()) * 0.9F;
        if (f <= 0.001F) {
            return;
        }
        // cinza-azulado palido de dia, escurecendo junto com o ceu (sem nevoa "acesa" no escuro nem salto no por do sol)
        var nivel = Minecraft.getInstance().level;
        float dia = nivel == null ? 1.0F : Math.max(0.0F, Math.min(1.0F, (nivel.getSkyDarken(1.0F) - 0.2F) / 0.8F));
        float luz = 0.12F + 0.88F * dia;
        evento.setRed(evento.getRed() + (0.50F * luz - evento.getRed()) * f);
        evento.setGreen(evento.getGreen() + (0.53F * luz - evento.getGreen()) * f);
        evento.setBlue(evento.getBlue() + (0.57F * luz - evento.getBlue()) * f);
    }
}
