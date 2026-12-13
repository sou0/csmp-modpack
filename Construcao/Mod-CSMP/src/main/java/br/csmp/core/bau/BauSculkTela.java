package br.csmp.core.bau;

import br.csmp.core.CsmpMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

/** A tela do bau: moldura de sculk, veias que pulsam, almas subindo e o botao Concluir. */
public class BauSculkTela extends AbstractContainerScreen<BauSculkMenu> {
    private static final ResourceLocation FUNDO =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/gui/bau_sculk.png");

    private float tempo;

    public BauSculkTela(BauSculkMenu menu, Inventory inventario, Component titulo) {
        super(menu, inventario, titulo);
        this.imageWidth = 176;
        this.imageHeight = 182;
    }

    @Override
    protected void init() {
        super.init();
        if (menu.montando()) {
            addRenderableWidget(new BotaoConcluir(leftPos + 49, topPos + 77));
        }
    }

    @Override
    protected void containerTick() {
        tempo++;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float parcial) {
        super.render(g, mouseX, mouseY, parcial);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float parcial, int mouseX, int mouseY) {
        g.blit(FUNDO, leftPos, topPos, 0, 0, imageWidth, imageHeight);
        float t = tempo + parcial;
        // almas subindo pela moldura
        for (int i = 0; i < 14; i++) {
            float passo = (i * 0.173F + t * (0.004F + (i % 4) * 0.0012F)) % 1.0F;
            int lado = i % 2 == 0 ? -1 : 1;
            float x = leftPos + (lado < 0 ? -7 - (i % 3) * 4 : imageWidth + 5 + (i % 3) * 4)
                    + Mth.sin(t * 0.06F + i) * 2.5F;
            float y = topPos + imageHeight - passo * imageHeight;
            int alfa = (int) (200 * Mth.sin(passo * Mth.PI));
            if (alfa > 10) {
                int tamanho = i % 3 == 0 ? 2 : 1;
                g.fill((int) x, (int) y, (int) x + tamanho, (int) y + tamanho, alfa << 24 | 0x2FE6E0);
                g.fill((int) x, (int) y + tamanho, (int) x + 1, (int) y + tamanho + 3, (alfa / 3) << 24 | 0x1A9C9C);
            }
        }
        // a veia debaixo do titulo pulsa
        int pulso = (int) (90 + 70 * Mth.sin(t * 0.09F));
        g.fill(leftPos + 10, topPos + 16, leftPos + imageWidth - 10, topPos + 17, pulso << 24 | 0x2FE6E0);
        if (!menu.montando()) {
            int brilho = (int) (130 + 90 * Mth.sin(t * 0.07F));
            g.drawCenteredString(font, "~ o sculk guarda ~", leftPos + imageWidth / 2, topPos + 82,
                    brilho << 24 | 0x6FD8D4);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, (imageWidth - font.width(title)) / 2, 6, 0xFFA8FFF8, true);
    }

    private final class BotaoConcluir extends Button {
        BotaoConcluir(int x, int y) {
            super(x, y, 78, 18, Component.literal("Concluir"), b -> {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SCULK_CATALYST_BLOOM, 1.2F, 1.0F));
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 0);
            }, DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float parcial) {
            boolean em = isHoveredOrFocused();
            float t = tempo + parcial;
            int x = getX();
            int y = getY();
            g.fill(x, y, x + width, y + height, em ? 0xFF0E5458 : 0xFF07292F);
            g.fillGradient(x + 1, y + 1, x + width - 1, y + height / 2, em ? 0x6040FFF4 : 0x3020C8C0, 0x00000000);
            g.renderOutline(x, y, width, height, em ? 0xFFB6FFFA : 0xFF23A7A6);
            // um clarao que atravessa o botao
            int faixa = x + (int) ((t * 1.6F) % (width + 40)) - 20;
            for (int i = 0; i < 8; i++) {
                int fx = faixa + i;
                if (fx > x && fx < x + width - 1) {
                    g.fill(fx, y + 1, fx + 1, y + height - 1, (int) (60 * Mth.sin(i / 8.0F * Mth.PI)) << 24 | 0xC8FFFB);
                }
            }
            g.drawCenteredString(font, getMessage(), x + width / 2, y + 5, em ? 0xFFFFFFFF : 0xFFA8FFF8);
        }
    }
}
