package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Os Arautos veem a vida de quem eles olham (pedido do lider, 29/12): o nome, uma barra fina e os coracoes, embaixo da mira.
 * O risco na barra marca a vida em que o Rapina ja leva e o Carniceiro ja morde.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class AlvoHud {
    private static final double ALCANCE = 24.0D;
    private static final int FICA = 30, LARGURA = 84;
    private static final int COR = 0xFF4FD8CE, FERIDA = 0xFFFF6B5E;
    private static LivingEntity alvo;
    private static int resta;
    private static float forca, barra;

    private AlvoHud() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || p.isSpectator() || ArautoCliente.nivel(p) < 1) {
            alvo = null;
            forca = 0.0F;
            return;
        }
        LivingEntity e = FormaCliente.mirado(p, ALCANCE, 1.0F);
        if (e != null && !(e instanceof ArmorStand) && !(e instanceof br.csmp.core.npc.ProfetaEntity)) {
            if (e != alvo) {
                barra = e.getHealth() / Math.max(1.0F, e.getMaxHealth());
            }
            alvo = e;
            resta = FICA;
        } else if (resta > 0) {
            resta--;
        }
        boolean some = alvo == null || alvo.isRemoved() || !alvo.isAlive() || alvo.isInvisibleTo(p) || resta <= 0;
        forca = Mth.clamp(forca + (some ? -0.2F : 0.25F), 0.0F, 1.0F);
        if (some && forca <= 0.0F) {
            alvo = null;
        }
        if (alvo != null) {
            barra += (alvo.getHealth() / Math.max(1.0F, alvo.getMaxHealth()) - barra) * 0.35F;
        }
    }

    public static void desenhar(GuiGraphics g, DeltaTracker tempo) {
        Minecraft mc = Minecraft.getInstance();
        LivingEntity e = alvo;
        if (e == null || forca <= 0.05F || mc.player == null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()) {
            return;
        }
        int forma = Formas.forma(mc.player);
        float limite = !(e instanceof Player) || ArautoCliente.nivel((Player) e) > 0 ? 0.0F
                : forma == Formas.RAPINA ? Rapina.VIDA_DA_PRESA : forma == Formas.CARNICEIRO ? Carniceiro.VIDA_DA_PRESA : 0.0F;
        float vida = e.getHealth(), maximo = Math.max(1.0F, e.getMaxHealth());
        boolean presa = limite > 0.0F && vida <= limite;
        int a = Math.max(8, (int) (forca * 255.0F)) << 24, cor = (presa ? FERIDA : COR) & 0xFFFFFF;
        Font fonte = mc.font;
        float escala = HudPoderes.escala(mc);
        g.pose().pushPose();
        g.pose().translate(g.guiWidth() / 2.0F, g.guiHeight() / 2.0F + 16.0F, 0.0F);
        g.pose().scale(escala, escala, 1.0F);
        int x = -LARGURA / 2;
        String quanto = numero(vida / 2.0F) + " ❤";
        int w = fonte.width(quanto);
        g.fill(x - 4, -3, x + LARGURA + 4, 17, (int) (forca * 0x88) << 24);
        String nome = fonte.plainSubstrByWidth(e.getDisplayName().getString(), LARGURA - w - 4);
        g.drawString(fonte, nome, x, 0, a | 0xFFFFFF, false);
        g.drawString(fonte, quanto, x + LARGURA - w, 0, a | cor, false);
        g.fill(x, 11, x + LARGURA, 14, (int) (forca * 0x60) << 24 | 0xFFFFFF);
        g.fill(x, 11, x + Math.round(LARGURA * Mth.clamp(barra, 0.0F, 1.0F)), 14, a | cor);
        if (limite > 0.0F && limite < maximo) {
            int m = x + Math.round(LARGURA * limite / maximo);
            g.fill(m, 10, m + 1, 15, a | 0xFFFFFF);
        }
        if (presa && br.csmp.core.sculk.EstatuaCliente.etapa(mc.player.getUUID()) < 2 && mc.player.getMainHandItem().isEmpty() && mc.player.distanceToSqr(e) < 36.0D && !FormaCliente.leva()
                && (forma == Formas.RAPINA || FormaCliente.morder() == 0)) {
            String dica = "[" + mc.options.keyUse.getTranslatedKeyMessage().getString() + "] " + (forma == Formas.RAPINA ? "Levar" : "Morder");
            g.drawString(fonte, dica, -fonte.width(dica) / 2, 20, a | 0xFFFFFF, true);
        }
        g.pose().popPose();
    }

    private static String numero(float coracoes) {
        float r = Math.max(0.5F, Math.round(coracoes * 2.0F) / 2.0F);
        return r == (int) r ? String.valueOf((int) r) : ((int) r) + ",5";
    }
}
