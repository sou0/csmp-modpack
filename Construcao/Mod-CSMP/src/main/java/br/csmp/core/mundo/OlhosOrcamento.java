package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Orcamento de olhos por quadro (so cliente). Conta quantos olhos foram desenhados no quadro e, no fim dele,
 * aproxima ou afasta a distancia de desenho para ficar perto de {@link #ALVO}. O teto e a distancia que a nevoa
 * deixa ver ({@link ClientNeblina#distanciaDosOlhos()}); o piso e {@link #MINIMO} blocos.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class OlhosOrcamento {
    /** Quantos olhos (cada olho, nao cada bloco) desenhar por quadro, no maximo (aproximado). */
    public static final int ALVO = 12;
    private static final float MINIMO = 8.0F;

    private static float raio = 32.0F;
    private static int contados = 0;
    private static int ultimo = 0;

    private OlhosOrcamento() {}

    public static int distancia() {
        return Math.round(Math.min(raio, ClientNeblina.distanciaDosOlhos()));
    }

    public static void desenhou() {
        contados++;
    }

    @SubscribeEvent
    public static void fimDoQuadro(RenderLevelStageEvent evento) {
        if (evento.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        float teto = ClientNeblina.distanciaDosOlhos();
        if (contados > ALVO) {
            raio -= contados > ALVO * 2 ? 2.0F : 0.75F;
        } else if (contados < ALVO * 0.7F) {
            raio += 0.25F;
        }
        raio = Math.max(MINIMO, Math.min(teto, raio));
        ultimo = contados;
        contados = 0;
    }

    /** Linha no F3 para conferir o orcamento: quantos olhos foram desenhados no ultimo quadro e ate que distancia. */
    @SubscribeEvent
    public static void f3(net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent.DebugText evento) {
        if (net.minecraft.client.Minecraft.getInstance().getDebugOverlay().showDebugScreen()) {
            evento.getLeft().add("CSMP olhos: " + ultimo + " desenhados (alvo " + ALVO + "), ate " + distancia()
                    + " blocos; nevoa " + Math.round(ClientNeblina.cheia() * 100) + "%");
        }
    }
}
