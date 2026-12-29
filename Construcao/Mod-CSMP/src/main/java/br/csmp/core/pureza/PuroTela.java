package br.csmp.core.pureza;

import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** Para onde a luz leva o Puro: as Vozes da Pureza primeiro, depois as pessoas. O jogo nao para enquanto ela esta aberta. */
final class PuroTela extends Screen {
    private static final int LARGURA = 220, LINHA = 22, OURO = 0xFFD9AE4C;
    private final List<PuroPayloads.Destino> todos;
    private double rolou;

    private PuroTela(List<PuroPayloads.Destino> todos) {
        super(Component.literal("Para onde a luz leva você?"));
        this.todos = todos;
    }

    static void abrir(List<PuroPayloads.Destino> todos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null && mc.player != null) {
            mc.setScreen(new PuroTela(todos));
        }
    }

    private int esquerda() {
        return (width - LARGURA) / 2;
    }

    private int altura() {
        return Math.min(todos.size() * LINHA, Math.max(LINHA * 2, height - 90));
    }

    private int topo() {
        return (height - altura()) / 2 + 8;
    }

    /** O destino embaixo do mouse, ou -1. */
    private int em(double x, double y) {
        if (x < esquerda() || x >= esquerda() + LARGURA || y < topo() || y >= topo() + altura()) {
            return -1;
        }
        int i = (int) ((y - topo() + rolou) / LINHA);
        return i < todos.size() ? i : -1;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float parcial) {
        g.fill(0, 0, width, height, 0x90140E04);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float parcial) {
        super.render(g, mx, my, parcial);
        int x = esquerda(), y0 = topo(), alto = altura(), perto = em(mx, my);
        g.drawCenteredString(font, title, width / 2, y0 - 20, 0xFFFFF0C4);
        g.fill(x - 3, y0 - 3, x + LARGURA + 3, y0 + alto + 3, OURO);
        g.fill(x - 2, y0 - 2, x + LARGURA + 2, y0 + alto + 2, 0xF0261E12);
        g.enableScissor(x, y0, x + LARGURA, y0 + alto);
        for (int i = 0; i < todos.size(); i++) {
            int y = y0 + i * LINHA - (int) rolou;
            if (y + LINHA < y0 || y > y0 + alto) {
                continue;
            }
            PuroPayloads.Destino d = todos.get(i);
            g.fill(x, y, x + LARGURA, y + LINHA - 1, i == perto ? 0xFF5A4520 : i % 2 == 0 ? 0xFF30261A : 0xFF2A2115);
            if (d.tipo() == 0) {
                g.renderItem(new ItemStack(br.csmp.core.CsmpRegistro.ITEM_MARCO_PUREZA.get()), x + 3, y + 2);
            } else {
                PlayerInfo info = rosto(d.id());
                if (info != null) {
                    PlayerFaceRenderer.draw(g, info.getSkin(), x + 3, y + 3, 15);
                }
            }
            boolean onde = !d.onde().isEmpty();
            g.drawString(font, d.nome(), x + 24, y + (onde ? 2 : 6), 0xFFFFF0C4, true);
            if (onde) {
                g.drawString(font, d.onde(), x + 24, y + 11, 0xFFB9A67E, false);
            }
        }
        g.disableScissor();
        int total = todos.size() * LINHA;
        if (total > alto) {
            int barra = Math.max(12, alto * alto / total);
            int y = y0 + (int) ((alto - barra) * rolou / (total - alto));
            g.fill(x + LARGURA - 3, y, x + LARGURA - 1, y + barra, OURO);
        }
        g.drawCenteredString(font, "4 segundos canalizando · um golpe interrompe", width / 2, y0 + alto + 9, 0xFFB9A67E);
    }

    private PlayerInfo rosto(String id) {
        try {
            return minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int botao) {
        int i = em(x, y);
        if (i >= 0 && botao == 0) {
            PuroPayloads.Destino d = todos.get(i);
            PacketDistributor.sendToServer(new PuroPayloads.Ir(d.tipo(), d.id()));
            onClose();
            return true;
        }
        return super.mouseClicked(x, y, botao);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double lados, double cima) {
        rolou = Mth.clamp(rolou - cima * LINHA, 0.0D, Math.max(0, todos.size() * LINHA - altura()));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
