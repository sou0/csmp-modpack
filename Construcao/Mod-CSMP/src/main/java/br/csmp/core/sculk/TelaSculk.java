package br.csmp.core.sculk;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** O sculk fechando sobre a tela enquanto a pessoa e engolida (cobre a espera quando o servidor esta lento). */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class TelaSculk {
    private static final ResourceLocation COR = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/gui/tela_sculk.png");
    private static final ResourceLocation BRILHO = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/gui/tela_sculk_brilho.png");
    private static final int LARGURA = 384;
    private static final int ALTURA = 216;
    private static final int FECHAR = 90;
    private static final int ABRIR = 30;
    private static final int LIMITE = 20 * 120;

    private static boolean ligada;
    private static float quanto;
    private static float antes;
    private static int tempo;

    private TelaSculk() {}

    public static void definir(boolean nova) {
        if (nova && !ligada) {
            tempo = 0;
        }
        ligada = nova;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        antes = quanto;
        if (ligada && ++tempo > LIMITE) {
            ligada = false;
        }
        quanto = Mth.clamp(quanto + (ligada ? 1.0F / FECHAR : -1.0F / ABRIR), 0.0F, 1.0F);
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        ligada = false;
        quanto = antes = 0.0F;
    }

    // por cima de tudo: o tremor escurece a tela depois do HUD, entao desenhamos depois dele
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void depoisDoHud(RenderGuiEvent.Post evento) {
        desenhar(evento.getGuiGraphics(), evento.getPartialTick());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void naTrocaDeDimensao(ScreenEvent.Render.Post evento) {
        if (evento.getScreen() instanceof ReceivingLevelScreen) {
            desenhar(evento.getGuiGraphics(), Minecraft.getInstance().getTimer());
        }
    }

    private static void desenhar(GuiGraphics g, DeltaTracker delta) {
        float p = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), antes, quanto);
        if (p <= 0.001F) {
            return;
        }
        int w = g.guiWidth();
        int h = g.guiHeight();
        float suave = p * p * (3.0F - 2.0F * p);
        // o centro escurece; as bordas de sculk vem de fora para dentro
        g.fill(0, 0, w, h, (int) (suave * suave * 235) << 24 | 0x03090C);
        float escala = 1.9F - 0.9F * suave;
        float batida = 1.0F + 0.025F * Mth.sin((tempo + delta.getGameTimeDeltaPartialTick(false)) * 0.42F) * suave;
        int lw = (int) (w * escala * batida);
        int lh = (int) (h * escala * batida);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1.0F, 1.0F, 1.0F, Math.min(1.0F, suave * 1.4F));
        g.blit(COR, (w - lw) / 2, (h - lh) / 2, lw, lh, 0.0F, 0.0F, LARGURA, ALTURA, LARGURA, ALTURA);
        float aceso = suave * (0.65F + 0.35F * Mth.sin(tempo * 0.21F));
        g.setColor(1.0F, 1.0F, 1.0F, Mth.clamp(aceso, 0.0F, 1.0F));
        g.blit(BRILHO, (w - lw) / 2, (h - lh) / 2, lw, lh, 0.0F, 0.0F, LARGURA, ALTURA, LARGURA, ALTURA);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        if (ligada && p > 0.6F) {
            Minecraft mc = Minecraft.getInstance();
            String frase = "O sculk est\u00e1 te engolindo...";
            int alfa = (int) (Mth.clamp((p - 0.6F) * 2.5F, 0.0F, 1.0F) * (190 + 60 * Mth.sin(tempo * 0.15F)));
            if (alfa > 8) {
                g.drawCenteredString(mc.font, frase, w / 2, h * 3 / 4, alfa << 24 | 0x6FE6E0);
            }
        }
        RenderSystem.disableBlend();
    }
}
