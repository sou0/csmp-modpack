package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.paz.PortalPazEntity;
import br.csmp.core.pureza.CarregadorDeLuz;
import br.csmp.core.pureza.PuroCliente;
import br.csmp.core.pureza.PuroPoderes;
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
 * os teleportes (portal da Paz perto, ou a luz levando); para os dois times escolhidos, um quadro com o nivel e, em cada
 * tecla, quanto falta para voltar ou quanto ainda dura. Cada um so ve o seu. Uma
 * tecla (virgula) esconde e mostra.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class HudPoderes {
    public static final KeyMapping QUADRO = new KeyMapping("key.csmp.quadro", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_COMMA,
            "key.categories.csmp");
    private static final int RECARGA_GRITO = 20 * 12;
    private static final int RECARGA_FAROL = FarolSculk.RECARGA;
    private static final int RECARGA_ARENA = 20 * 60 * 30;

    /** Um item: {@code falta} em ticks (0 = pronto); {@code total}: a recarga cheia. */
    private record Linha(ItemStack icone, String tecla, String nome, String dica, int falta, int total) {}

    /** Um poder de tecla. {@code ativo}: ticks que ainda dura. {@code estado}: o que dizer quando esta pronto. */
    private record Poder(String tecla, String nome, int falta, int total, int ativo, int dura, String estado) {}


    private static boolean visivel = true;
    private static ArautoPayloads.Recargas recargas = new ArautoPayloads.Recargas(0, 0, 0, "");
    private static int desde;
    private static List<Linha> linhas = List.of();
    private static List<Poder> poderes = List.of();
    private static final String[] ROMANO = {"", "I", "II", "III", "IV"};
    private static String titulo = "";
    private static ArautoPayloads.Oculto oculto = new ArautoPayloads.Oculto(0, 0, false, 0);
    private static int desdeOculto;

    private HudPoderes() {}

    static void recargas(ArautoPayloads.Recargas r) {
        recargas = r;
        desde = 0;
    }

    static void oculto(ArautoPayloads.Oculto o) {
        oculto = o;
        desdeOculto = 0;
    }

    @SubscribeEvent
    public static void saiu(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut evento) {
        oculto = new ArautoPayloads.Oculto(0, 0, false, 0);
        recargas = new ArautoPayloads.Recargas(0, 0, 0, "");
        poderes = List.of();
        linhas = List.of();
        titulo = "";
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
            poderes = List.of();
            titulo = "";
            return;
        }
        while (QUADRO.consumeClick()) {
            visivel = !visivel;
        }
        desde++;
        desdeOculto++;
        if (visivel && mc.player.tickCount % 5 == 0) {
            int arauto = ArautoCliente.nivel(mc.player), puro = PuroCliente.nivel(mc.player);
            boolean ve = !mc.player.isSpectator();
            linhas = ve && arauto == 0 ? doPuro(mc.player) : List.of();
            poderes = !ve ? List.of() : arauto > 0 ? doArauto(arauto) : puro > 0 ? daPureza(puro) : List.of();
            titulo = !ve ? "" : arauto > 0 ? "Arauto " + ROMANO[arauto] : puro > 0 ? "Pureza " + ROMANO[puro] : "";
        }
    }

    // ------------------------------------------------------------------ o que mostrar

    private static List<Linha> doPuro(LocalPlayer p) {
        List<Linha> l = new ArrayList<>();
        if (p.getVehicle() instanceof CarregadorDeLuz && !PuroCliente.agindo(p)) {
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

    private static List<Poder> doArauto(int nivel) {
        List<Poder> l = new ArrayList<>();
        if (nivel <= Disfarce.NIVEL_MAXIMO) {
            int ativo = Math.max(0, oculto.disfarce() - desdeOculto);
            l.add(new Poder(tecla(ArautoCliente.DISFARCE), ativo > 0 ? "Escondido" : "Esconder marcas",
                    Math.max(0, oculto.recarga() - desdeOculto), Disfarce.RECARGA, ativo, Disfarce.DURA, ""));
        }
        l.add(new Poder(tecla(ArautoCliente.MENTE), "Telepatia", 0, 0, oculto.telepatia() ? 1 : 0, 0,
                oculto.telepatia() ? "ligada" : ""));
        if (nivel >= FarolSculk.NIVEL) {
            String farol = recargas.nomeFarol();
            l.add(new Poder(tecla(ArautoCliente.FAROL), farol.isEmpty() ? "Farol" : "Farol: " + farol, resta(recargas.farol()),
                    RECARGA_FAROL, 0, 0, farol.isEmpty() ? "nenhum" : ""));
        }
        if (nivel >= 4) {
            l.add(new Poder(tecla(ArautoCliente.GRITO), "Grito sônico", resta(recargas.grito()), RECARGA_GRITO, 0, 0, ""));
            l.add(new Poder(tecla(ArautoCliente.ARENA), "Arena", resta(recargas.arena()), RECARGA_ARENA, 0, 0, ""));
        }
        return l;
    }

    private static List<Poder> daPureza(int nivel) {
        List<Poder> l = new ArrayList<>();
        KeyMapping[] teclas = {ArautoCliente.DISFARCE, ArautoCliente.ARENA, ArautoCliente.FAROL, ArautoCliente.MENTE, ArautoCliente.GRITO};
        String[] nomes = {"Rastro de luz", "Raio do céu", "Teleporte", "Visão", "Raio de luz"};
        for (int i = 0; i < nomes.length; i++) {
            if (nivel >= PuroPoderes.nivelDe(i)) {
                l.add(new Poder(tecla(teclas[i]), nomes[i], PuroCliente.recarga(i), PuroPoderes.recargaDe(i), PuroCliente.ativo(i),
                        PuroPoderes.duraDe(i), ""));
            }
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

    /** Medidas em pixels do quadro (ele tem a propria escala, menor que a da tela). */
    private static final int LARGURA = 104, MARGEM = 5, LINHA_PODER = 12, LINHA_ITEM = 19, TITULO = 12;

    /** Uma folha so, sem caixas: o time, uma linha por poder e o tempo so quando ha tempo correndo. */
    public static void desenhar(GuiGraphics g, DeltaTracker tempo) {
        Minecraft mc = Minecraft.getInstance();
        if (!visivel || linhas.isEmpty() && titulo.isEmpty() || mc.player == null || mc.options.hideGui
                || mc.getDebugOverlay().showDebugScreen()) {
            return;
        }
        boolean arauto = ArautoCliente.nivel(mc.player) > 0;
        int cor = arauto ? 0xFF4FD8CE : 0xFFF0C868;
        Font fonte = mc.font;
        int alto = 6 + (titulo.isEmpty() ? 0 : TITULO + poderes.size() * LINHA_PODER) + linhas.size() * LINHA_ITEM;
        // metade da interface, sempre em pixels inteiros da tela para a letra ficar nitida
        double tela = mc.getWindow().getGuiScale();
        float escala = (float) (Math.max(Math.min(2.0D, tela), Math.ceil(tela * 0.5D)) / tela);
        escala = Math.min(escala, (g.guiHeight() - 8) / (float) alto);
        g.pose().pushPose();
        g.pose().translate(4.0F, (g.guiHeight() - alto * escala) / 2.0F, 0.0F);
        g.pose().scale(escala, escala, 1.0F);
        g.fill(0, 0, LARGURA, alto, 0x98000000);
        g.fill(0, 0, 1, alto, cor);
        int y = 4;
        if (!titulo.isEmpty()) {
            g.drawString(fonte, titulo, MARGEM, y, cor, false);
            y += TITULO;
            for (Poder p : poderes) {
                poder(g, fonte, p, y, cor);
                y += LINHA_PODER;
            }
        }
        for (Linha l : linhas) {
            item(g, fonte, l, y, cor);
            y += LINHA_ITEM;
        }
        g.pose().popPose();
    }

    private static void poder(GuiGraphics g, Font fonte, Poder p, int y, int cor) {
        boolean ligado = p.ativo > 0, espera = !ligado && p.falta > 0;
        String estado = ligado && p.dura > 0 ? tempo(p.ativo) : espera ? tempo(p.falta) : p.estado;
        int w = fonte.width(estado);
        g.fill(MARGEM - 1, y - 1, MARGEM + 9, y + 9, 0x30FFFFFF);
        g.drawString(fonte, p.tecla, MARGEM + 4 - fonte.width(p.tecla) / 2, y, espera ? 0xFFB4B4B4 : cor, false);
        texto(g, fonte, p.nome, MARGEM + 12, y, LARGURA - MARGEM * 2 - 14 - w, espera ? 0xFFB4B4B4 : 0xFFFFFFFF);
        g.drawString(fonte, estado, LARGURA - 4 - w, y, ligado ? cor : 0xFFB4B4B4, false);
        if (ligado && p.dura > 0) {
            // so o que esta ligado tem barra: ela encurta ate acabar
            int cheio = LARGURA - MARGEM - 16;
            g.fill(MARGEM + 12, y + 9, MARGEM + 12 + Math.round(cheio * Math.min(1.0F, p.ativo / (float) p.dura)), y + 10, cor);
        }
    }

    private static void item(GuiGraphics g, Font fonte, Linha l, int y, int cor) {
        boolean pronto = l.falta <= 0;
        g.pose().pushPose();
        g.pose().translate(MARGEM - 1.0F, y + 1.0F, 0.0F);
        g.pose().scale(0.75F, 0.75F, 0.75F);
        g.renderItem(l.icone, 0, 0);
        g.renderItemDecorations(fonte, l.icone, 0, 0);
        g.pose().popPose();
        int x = MARGEM + 15, cabe = LARGURA - x - 4;
        texto(g, fonte, l.nome, x, y, cabe, pronto ? 0xFFFFFFFF : 0xFFB4B4B4);
        texto(g, fonte, l.dica, x, y + 9, cabe, 0xFFC8C8C8);
        if (!pronto && l.total > 0) {
            g.fill(x, y + 17, x + Math.round(cabe * (1.0F - Math.min(1.0F, l.falta / (float) l.total))), y + 18, cor);
        }
    }

    private static String tempo(int ticks) {
        int s = (ticks + 19) / 20;
        return s >= 60 ? s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60 : s + "s";
    }

    /** Encolhe so se nao couber. */
    private static void texto(GuiGraphics g, Font fonte, String texto, int x, int y, int cabe, int cor) {
        float e = Math.min(1.0F, cabe / (float) Math.max(1, fonte.width(texto)));
        g.pose().pushPose();
        g.pose().translate(x, y + (1.0F - e) * 4.0F, 0.0F);
        g.pose().scale(e, e, 1.0F);
        g.drawString(fonte, texto, 0, 0, cor, false);
        g.pose().popPose();
    }
}
