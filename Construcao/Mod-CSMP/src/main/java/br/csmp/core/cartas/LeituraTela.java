package br.csmp.core.cartas;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/** O operador lendo uma carta: o mesmo livro, com a tinta aparecendo aos poucos. */
public class LeituraTela extends Screen {
    private final String autor;
    private final String quando;
    private final String texto;
    private int tempo;

    private LeituraTela(String autor, String quando, String texto) {
        super(Component.literal("Carta de " + autor));
        this.autor = autor;
        this.quando = quando;
        this.texto = texto;
    }

    static void abrir(String autor, String quando, String texto) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new LeituraTela(autor, quando, texto));
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F, 0.9F));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        tempo++;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float parcial) {
        g.fillGradient(0, 0, width, height, 0xC0100A14, 0xD8050308);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float parcial) {
        renderBackground(g, mx, my, parcial);
        float t = tempo + parcial;
        float abre = Mth.clamp(t / 8.0F, 0.0F, 1.0F);
        float escala = 0.85F + 0.15F * (1.0F - (1.0F - abre) * (1.0F - abre));
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(width / 2.0F, height / 2.0F, 0.0F);
        pose.scale(escala, escala, 1.0F);
        int x = -Pergaminho.LARGURA / 2;
        int y = -Pergaminho.ALTURA / 2;
        Pergaminho.livro(g, x, y);

        String titulo = "Carta de " + autor;
        g.drawString(font, titulo, x + 20 + (Pergaminho.TEXTO_L - font.width(titulo)) / 2, y + 16, 0xFF6A2A1A, false);
        g.fill(x + 30, y + 28, x + 126, y + 29, 0xA08A6A44);

        List<int[]> linhas = Pergaminho.quebrar(font, texto);
        int visiveis = (int) Math.max(0, (t - 6.0F) * 5.0F);   // letras ja escritas
        for (int i = 0; i < linhas.size() && i < Pergaminho.MAXIMO_LINHAS; i++) {
            int[] l = linhas.get(i);
            int ate = Math.min(l[1], Math.max(l[0], visiveis));
            g.drawString(font, texto.substring(l[0], ate), Pergaminho.linhaX(x, i), Pergaminho.linhaY(y, i),
                    Pergaminho.TINTA, false);
        }
        g.drawString(font, quando, x + 20, y + 170, Pergaminho.TINTA_FRACA, false);
        Pergaminho.selo(g, x + 246, y + 150);
        pose.popPose();
    }
}
