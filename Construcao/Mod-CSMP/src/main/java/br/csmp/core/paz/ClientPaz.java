package br.csmp.core.paz;

import br.csmp.core.CsmpMod;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Cliente na Paz: a nevoa segue o clima que a staff escolhe (/csmp paz clima). Sombria = nevoa escura e perto,
 * cantos que somem no escuro; clara = nevoa quente e longe. A troca e suave. Tambem zera a chuva, que vem do clima
 * do mundo normal.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientPaz {
    private static int alvo = 20;
    private static float atual = 20.0F;

    private ClientPaz() {}

    /** 0 (sombria) a 1 (clara), ja com a transicao suave. */
    public static float claridade() {
        return atual / 100.0F;
    }

    public static void receber(int clima) {
        alvo = Math.max(0, Math.min(100, clima));
    }

    private static boolean aqui() {
        var nivel = Minecraft.getInstance().level;
        return nivel != null && Paz.eh(nivel);
    }

    @SubscribeEvent
    public static void aoTick(ClientTickEvent.Pre evento) {
        var nivel = Minecraft.getInstance().level;
        if (nivel != null && Paz.eh(nivel)) {
            nivel.setRainLevel(0.0F);
            nivel.setThunderLevel(0.0F);
        }
        if (nivel != null) {
            atual += (alvo - atual) * 0.05F;
            if (Math.abs(alvo - atual) < 0.05F) atual = alvo;
        }
    }

    @SubscribeEvent
    public static void nevoa(ViewportEvent.RenderFog evento) {
        if (!aqui() || evento.getType() != FogType.NONE) return;
        float t = atual / 100.0F;
        float longe = 12.0F + t * t * 140.0F;
        evento.setFarPlaneDistance(Math.min(longe, evento.getFarPlaneDistance()));
        evento.setNearPlaneDistance(longe * 0.3F * t);
        evento.setCanceled(true);
    }

    @SubscribeEvent
    public static void corDaNevoa(ViewportEvent.ComputeFogColor evento) {
        if (!aqui()) return;
        float t = atual / 100.0F;
        evento.setRed(0.035F + t * 0.32F);
        evento.setGreen(0.025F + t * 0.25F);
        evento.setBlue(0.02F + t * 0.17F);
    }
}
