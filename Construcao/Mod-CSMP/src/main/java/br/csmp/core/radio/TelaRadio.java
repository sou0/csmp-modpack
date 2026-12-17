package br.csmp.core.radio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Painel de sintonia, o mesmo para a Base de Radio e para o radio de mao: visor de cristal liquido com a frequencia,
 * botoes de ajuste fino (0,1) e grosso (1,0), a roda do mouse tambem sintoniza. No radio ha ainda o botao de ligar.
 */
public class TelaRadio extends Screen {
    private static final int LARGURA = 236;
    private static final int ALTURA = 150;

    private final BlockPos base;
    private final InteractionHand mao;
    private final int ouvindo;
    private int freq;
    private boolean ligado;
    private int esquerda;
    private int topo;
    private Button botaoLigar;
    private int tremor;

    private TelaRadio(BlockPos base, InteractionHand mao, int freq, boolean ligado, int ouvindo) {
        super(Component.literal(base != null ? "Base de Rádio" : "Rádio"));
        this.base = base;
        this.mao = mao;
        this.freq = Frequencia.limitar(freq);
        this.ligado = ligado;
        this.ouvindo = ouvindo;
    }

    public static TelaRadio daBase(BlockPos pos, int freq, int ouvindo) {
        return new TelaRadio(pos, null, freq, true, ouvindo);
    }

    public static TelaRadio doRadio(InteractionHand mao, int freq, boolean ligado) {
        return new TelaRadio(null, mao, freq, ligado, -1);
    }

    @Override
    protected void init() {
        this.esquerda = (this.width - LARGURA) / 2;
        this.topo = (this.height - ALTURA) / 2;
        int y = this.topo + 86;
        int x = this.esquerda + 14;
        addRenderableWidget(Button.builder(Component.literal("«  1,0"), b -> mudar(-10)).bounds(x, y, 48, 20).build());
        addRenderableWidget(Button.builder(Component.literal("‹  0,1"), b -> mudar(-1)).bounds(x + 52, y, 48, 20).build());
        addRenderableWidget(Button.builder(Component.literal("0,1  ›"), b -> mudar(1)).bounds(x + 108, y, 48, 20).build());
        addRenderableWidget(Button.builder(Component.literal("1,0  »"), b -> mudar(10)).bounds(x + 160, y, 48, 20).build());
        int y2 = this.topo + 114;
        if (this.base == null) {
            this.botaoLigar = addRenderableWidget(Button.builder(textoLigar(), b -> {
                this.ligado = !this.ligado;
                b.setMessage(textoLigar());
                clique(this.ligado ? 1.5F : 0.9F);
                enviar();
            }).bounds(x, y2, 100, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Pronto"), b -> onClose()).bounds(x + 108, y2, 100, 20).build());
        } else {
            addRenderableWidget(Button.builder(Component.literal("Pronto"), b -> onClose()).bounds(x + 54, y2, 100, 20).build());
        }
    }

    private Component textoLigar() {
        return Component.literal(this.ligado ? "⏻  Desligar" : "⏻  Ligar");
    }

    private void mudar(int passo) {
        this.freq = Frequencia.somar(this.freq, passo);
        this.tremor = 4;
        clique(0.8F + (this.freq - Frequencia.MINIMA) / 250.0F);
        enviar();
    }

    private void clique(float tom) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), tom, 0.35F));
    }

    private void enviar() {
        if (this.base != null) {
            PacketDistributor.sendToServer(new RadioPayloads.SintonizarBase(this.base, this.freq));
        } else {
            PacketDistributor.sendToServer(new RadioPayloads.AjustarRadio(this.mao == InteractionHand.MAIN_HAND ? 0 : 1, this.freq, this.ligado));
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical != 0) {
            mudar(vertical > 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public void tick() {
        if (this.tremor > 0) {
            this.tremor--;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float parcial) {
        super.renderBackground(g, mx, my, parcial);
        int x0 = this.esquerda, y0 = this.topo, x1 = x0 + LARGURA, y1 = y0 + ALTURA;
        // gabinete: metal escuro com borda e parafusos
        g.fill(x0 - 2, y0 - 2, x1 + 2, y1 + 2, 0xFF0B0D10);
        g.fillGradient(x0, y0, x1, y1, 0xFF3A4048, 0xFF23272D);
        g.fill(x0, y0, x1, y0 + 1, 0xFF5A626C);
        g.fill(x0, y1 - 1, x1, y1, 0xFF15181C);
        for (int[] p : new int[][] {{x0 + 4, y0 + 4}, {x1 - 7, y0 + 4}, {x0 + 4, y1 - 7}, {x1 - 7, y1 - 7}}) {
            g.fill(p[0], p[1], p[0] + 3, p[1] + 3, 0xFF8A929C);
            g.fill(p[0] + 1, p[1] + 1, p[0] + 2, p[1] + 2, 0xFF2A2E33);
        }
        // grade do alto-falante a direita do titulo
        for (int i = 0; i < 9; i++) {
            g.fill(x1 - 64 + i * 6, y0 + 10, x1 - 61 + i * 6, y0 + 20, 0xFF16191D);
        }
        // visor
        int vx0 = x0 + 14, vy0 = y0 + 26, vx1 = x1 - 14, vy1 = y0 + 76;
        g.fill(vx0 - 2, vy0 - 2, vx1 + 2, vy1 + 2, 0xFF0A0C0E);
        boolean aceso = this.base != null || this.ligado;
        g.fillGradient(vx0, vy0, vx1, vy1, aceso ? 0xFF1C3A22 : 0xFF161A17, aceso ? 0xFF0F2414 : 0xFF0E110F);
        // linhas de varredura do cristal liquido
        for (int y = vy0 + 1; y < vy1; y += 2) {
            g.fill(vx0, y, vx1, y + 1, 0x18000000);
        }
        // escala da faixa com o ponteiro
        int ex0 = vx0 + 10, ex1 = vx1 - 10, ey = vy1 - 10;
        for (int f = Frequencia.MINIMA; f <= Frequencia.MAXIMA; f += 10) {
            int px = ex0 + (ex1 - ex0) * (f - Frequencia.MINIMA) / (Frequencia.MAXIMA - Frequencia.MINIMA);
            g.fill(px, ey - (f % 50 == 0 ? 4 : 2), px + 1, ey, aceso ? 0xFF5FD37A : 0xFF2F3A31);
        }
        int pont = ex0 + (ex1 - ex0) * (this.freq - Frequencia.MINIMA) / (Frequencia.MAXIMA - Frequencia.MINIMA);
        g.fill(pont, ey - 7, pont + 1, ey + 2, aceso ? 0xFFFF5A4A : 0xFF4A2A28);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float parcial) {
        super.render(g, mx, my, parcial);
        int x0 = this.esquerda, y0 = this.topo;
        g.drawString(this.font, this.title.copy().withStyle(s -> s.withBold(true)), x0 + 14, y0 + 11, 0xFFE6E9ED, true);
        boolean aceso = this.base != null || this.ligado;
        int verde = aceso ? 0xFF8CFFA6 : 0xFF2E3A30;
        // a frequencia, grande
        String numero = (this.freq / 10) + "," + (this.freq % 10);
        g.pose().pushPose();
        float escala = 2.6F;
        int largura = this.font.width(numero);
        float desloca = this.tremor > 0 ? Mth.sin(this.tremor * 2.0F) * 0.6F : 0.0F;
        g.pose().translate(x0 + LARGURA / 2.0F - largura * escala / 2.0F - 10 + desloca, y0 + 33, 0);
        g.pose().scale(escala, escala, 1);
        if (aceso) {
            g.drawString(this.font, numero, 1, 1, 0x4032C850, false);
        }
        g.drawString(this.font, numero, 0, 0, verde, false);
        g.pose().popPose();
        g.drawString(this.font, "MHz", x0 + LARGURA / 2 + (int) (largura * escala / 2) - 4, y0 + 46, verde, false);
        // estado
        String info;
        if (this.base != null) {
            info = "Alcance " + RedeDeRadio.ALCANCE + " blocos · " + this.ouvindo + (this.ouvindo == 1 ? " rádio ligado" : " rádios ligados");
        } else {
            info = this.ligado ? "● LIGADO · segure e fale para transmitir" : "○ DESLIGADO";
        }
        g.drawCenteredString(this.font, info, x0 + LARGURA / 2, y0 + 136, this.base != null || this.ligado ? 0xFFB8C2CC : 0xFF7A828C);
    }
}
