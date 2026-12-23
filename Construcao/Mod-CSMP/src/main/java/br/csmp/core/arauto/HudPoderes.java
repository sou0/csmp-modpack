package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.paz.PortalPazEntity;
import br.csmp.core.pureza.CarregadorDeLuz;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/**
 * O quadro de poderes, no canto esquerdo: o que quem joga pode usar agora e como. Para os Puros, o que carregam da Pureza e
 * os teleportes (portal da Paz perto, ou a luz levando); para os Arautos, as teclas com a recarga. Cada um so ve o seu. Uma
 * tecla (virgula) esconde e mostra.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class HudPoderes {
    public static final KeyMapping QUADRO = new KeyMapping("key.csmp.quadro", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_COMMA,
            "key.categories.csmp");
    private static final int LARGURA = 136;
    private static final int LINHA = 24;
    private static final int RECARGA_GRITO = 20 * 12;
    private static final int RECARGA_FAROL = FarolSculk.RECARGA;
    private static final int RECARGA_ARENA = 20 * 60 * 30;

    /** {@code falta} em ticks (0 = pronto); {@code total}: a recarga cheia. */
    private record Linha(ItemStack icone, String tecla, String nome, String dica, int falta, int total) {}

    private static boolean visivel = true;
    private static ArautoPayloads.Recargas recargas = new ArautoPayloads.Recargas(0, 0, 0, "");
    private static int desde;
    private static List<Linha> linhas = List.of();

    private HudPoderes() {}

    static void recargas(ArautoPayloads.Recargas r) {
        recargas = r;
        desde = 0;
    }

    @SubscribeEvent
    public static void teclas(RegisterKeyMappingsEvent evento) {
        evento.register(QUADRO);
    }

    @SubscribeEvent
    public static void aoTick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            linhas = List.of();
            return;
        }
        while (QUADRO.consumeClick()) {
            visivel = !visivel;
        }
        desde++;
        if (visivel && mc.player.tickCount % 5 == 0) {
            linhas = mc.player.isSpectator() ? List.of() : ArautoCliente.nivel(mc.player) > 0 ? doArauto(mc.player) : doPuro(mc.player);
        }
    }

    // ------------------------------------------------------------------ o que mostrar

    private static List<Linha> doPuro(LocalPlayer p) {
        List<Linha> l = new ArrayList<>();
        if (p.getVehicle() instanceof CarregadorDeLuz) {
            l.add(new Linha(new ItemStack(CsmpRegistro.ITEM_MARCO_PUREZA.get()), "", "Teleporte da Pureza", "a luz está te levando", 0, 0));
        }
        PortalPazEntity portal = null;
        for (PortalPazEntity e : p.level().getEntitiesOfClass(PortalPazEntity.class, p.getBoundingBox().inflate(32.0D))) {
            if (portal == null || e.distanceToSqr(p) < portal.distanceToSqr(p)) {
                portal = e;
            }
        }
        if (portal != null) {
            l.add(new Linha(new ItemStack(CsmpRegistro.ITEM_MARCO_PUREZA.get()), "", "Portal da Paz",
                    "a " + Math.round(portal.distanceTo(p)) + " blocos: entre na luz", 0, 0));
        }
        item(l, p, CsmpRegistro.FRASCO_DE_LUZ.get(), "Frasco de Luz", "arremesse: limpa o sculk");
        item(l, p, CsmpRegistro.LAMINA_PURIFICADORA.get(), "Lâmina Purificadora", "golpeie um Arauto caído");
        item(l, p, CsmpRegistro.ANCORA_SOLAR.get(), "Âncora Solar", "ponha embaixo do Núcleo");
        if (p.getItemBySlot(EquipmentSlot.HEAD).is(CsmpRegistro.VENDA.get())) {
            l.add(new Linha(new ItemStack(CsmpRegistro.VENDA.get()), "", "Venda", "seus olhos estão vendados", 0, 0));
        } else {
            item(l, p, CsmpRegistro.VENDA.get(), "Venda", "use para vendar os olhos");
        }
        item(l, p, CsmpRegistro.CRISTAL_DE_GELO.get(), "Cristal de Gelo", "segure para soprar o frio");
        item(l, p, CsmpRegistro.ITEM_MARCO_PUREZA.get(), "Voz da Pureza", "coloque e fale à distância");
        return l;
    }

    private static void item(List<Linha> l, LocalPlayer p, Item item, String nome, String dica) {
        int n = p.getInventory().countItem(item);
        if (n > 0) {
            int falta = 0;
            if (p.getCooldowns().isOnCooldown(item)) {
                falta = Math.max(1, (int) (p.getCooldowns().getCooldownPercent(item, 0.0F) * 100));
            }
            l.add(new Linha(new ItemStack(item, n), "", nome, dica, falta, falta > 0 ? 100 : 0));
        }
    }

    private static List<Linha> doArauto(LocalPlayer p) {
        List<Linha> l = new ArrayList<>();
        int nivel = ArautoCliente.nivel(p);
        if (nivel >= FarolSculk.NIVEL) {
            String farol = recargas.nomeFarol();
            l.add(new Linha(new ItemStack(CsmpRegistro.ITEM_FAROL_DE_SCULK.get()), tecla(ArautoCliente.FAROL), "Teleporte",
                    farol.isEmpty() ? "nenhum farol te chama" : "ir para " + farol, resta(recargas.farol()), RECARGA_FAROL));
        }
        if (nivel >= 4) {
            l.add(new Linha(ItemStack.EMPTY, tecla(ArautoCliente.GRITO), "Grito sônico", "acerta quem está na mira",
                    resta(recargas.grito()), RECARGA_GRITO));
            l.add(new Linha(ItemStack.EMPTY, tecla(ArautoCliente.ARENA), "Arena", "prende quem está perto",
                    resta(recargas.arena()), RECARGA_ARENA));
        }
        return l;
    }

    private static int resta(int ticks) {
        return Math.max(0, ticks - desde);
    }

    private static String tecla(KeyMapping k) {
        return k.isUnbound() ? "?" : k.getTranslatedKeyMessage().getString();
    }

    // ------------------------------------------------------------------ desenho

    public static void desenhar(GuiGraphics g, DeltaTracker tempo) {
        Minecraft mc = Minecraft.getInstance();
        if (!visivel || linhas.isEmpty() || mc.player == null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()) {
            return;
        }
        boolean arauto = ArautoCliente.nivel(mc.player) > 0;
        int fundo = arauto ? 0xB00A1216 : 0xB0261E12;
        int borda = arauto ? 0xFF138A8C : 0xFFD9AE4C;
        int claro = arauto ? 0xFF8FF2EA : 0xFFFFF0C4;
        int fraco = arauto ? 0xFF7FA3A6 : 0xFFCDBF9E;
        Font fonte = mc.font;
        int x = 4;
        int y = Math.max(4, (g.guiHeight() - linhas.size() * (LINHA + 2)) / 2 - 10);
        for (Linha l : linhas) {
            boolean pronto = l.falta <= 0;
            g.fill(x, y, x + LARGURA, y + LINHA, fundo);
            g.fill(x, y, x + 2, y + LINHA, pronto ? borda : 0xFF555555);
            int tx = x + 24;
            if (!l.icone.isEmpty()) {
                g.renderItem(l.icone, x + 5, y + 4);
                g.renderItemDecorations(fonte, l.icone, x + 5, y + 4);
            } else {
                caixaDaTecla(g, fonte, l.tecla, x + 13, y + 7, pronto ? borda : 0xFF555555, claro);
            }
            g.drawString(fonte, l.nome, tx, y + 3, pronto ? claro : 0xFF9A9A9A, true);
            int sobra = LARGURA - 24 - 4;
            if (pronto || l.total == 100) {
                pequeno(g, fonte, l.dica, tx, y + 14, sobra, fraco);
            } else {
                int s = (l.falta + 19) / 20;
                pequeno(g, fonte, "volta em " + (s >= 60 ? s / 60 + "min " : "") + s % 60 + "s", tx, y + 14, sobra, 0xFF9A9A9A);
            }
            if (!l.icone.isEmpty() && !l.tecla.isEmpty()) {
                caixaDaTecla(g, fonte, l.tecla, x + LARGURA - 5 - fonte.width(l.tecla) / 2, y + 3, pronto ? borda : 0xFF555555, claro);
            }
            if (!pronto && l.total > 0) {
                float f = 1.0F - Math.min(1.0F, l.falta / (float) l.total);
                g.fill(x + 2, y + LINHA - 1, x + LARGURA, y + LINHA, 0xFF303030);
                g.fill(x + 2, y + LINHA - 1, x + 2 + Math.round((LARGURA - 2) * f), y + LINHA, borda);
            }
            y += LINHA + 2;
        }
    }

    private static void caixaDaTecla(GuiGraphics g, Font fonte, String tecla, int meio, int y, int borda, int cor) {
        int w = Math.max(9, fonte.width(tecla) + 4);
        g.fill(meio - w / 2 - 1, y - 2, meio - w / 2 + w, y + 10, borda);
        g.fill(meio - w / 2, y - 1, meio - w / 2 + w - 1, y + 9, 0xFF101418);
        g.drawString(fonte, tecla, meio - fonte.width(tecla) / 2, y, cor, false);
    }

    /** Texto menor, encolhido se nao couber. */
    private static void pequeno(GuiGraphics g, Font fonte, String texto, int x, int y, int cabe, int cor) {
        float e = Math.min(0.8F, cabe / (float) Math.max(1, fonte.width(texto)));
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(e, e, 1.0F);
        g.drawString(fonte, texto, 0, 0, cor, false);
        g.pose().popPose();
    }
}
