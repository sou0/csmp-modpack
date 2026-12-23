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
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A tela da Voz da Pureza: pedra clara e ouro, o canto escolhido no meio de um anel de luz (a roda do mouse tambem
 * muda) e o botao que deixa a voz passar.
 */
public class TelaRadio extends Screen {
    private static final int LARGURA = 220;
    private static final int ALTURA = 190;
    private static final int RAIO = 38;

    private static final int OURO = 0xFFD9A441;
    private static final int OURO_CLARO = 0xFFFFE9A8;
    private static final int OURO_ESCURO = 0xFF8A5E1E;
    private static final int TINTA = 0xFF5B431C;

    private final BlockPos base;
    private final int outras;
    private int freq;
    private boolean aberta;
    private int esquerda;
    private int topo;
    private int tempo;
    private float brilho;

    TelaRadio(BlockPos base, int freq, int outras, boolean aberta) {
        super(Component.literal("Voz da Pureza"));
        this.base = base;
        this.freq = Frequencia.limitar(freq);
        this.outras = Math.max(0, outras);
        this.aberta = aberta;
    }

    /** Botao de pedra clara com friso de ouro. */
    private final class Botao extends Button {
        Botao(int x, int y, int w, int h, Component texto, OnPress acao) {
            super(x, y, w, h, texto, acao, DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float parcial) {
            boolean em = isHoveredOrFocused();
            int x0 = getX(), y0 = getY(), x1 = x0 + getWidth(), y1 = y0 + getHeight();
            g.fill(x0, y0, x1, y1, em ? OURO_CLARO : OURO);
            g.fillGradient(x0 + 1, y0 + 1, x1 - 1, y1 - 1, em ? 0xFFFFFFFF : 0xFFFBF7EA, em ? 0xFFFFEFC0 : 0xFFE3D9BF);
            int w = font.width(getMessage());
            g.drawString(font, getMessage(), x0 + (getWidth() - w) / 2, y0 + (getHeight() - 8) / 2, TINTA, false);
        }
    }

    @Override
    protected void init() {
        this.esquerda = (this.width - LARGURA) / 2;
        this.topo = (this.height - ALTURA) / 2;
        int y = this.topo + 62;
        int x = this.esquerda;
        addRenderableWidget(new Botao(x + 12, y, 24, 20, Component.literal("-10"), b -> mudar(-10)));
        addRenderableWidget(new Botao(x + 39, y, 20, 20, Component.literal("-1"), b -> mudar(-1)));
        addRenderableWidget(new Botao(x + LARGURA - 59, y, 20, 20, Component.literal("+1"), b -> mudar(1)));
        addRenderableWidget(new Botao(x + LARGURA - 36, y, 24, 20, Component.literal("+10"), b -> mudar(10)));
        int y2 = this.topo + 144;
        addRenderableWidget(new Botao(x + 16, y2, 118, 20, textoVoz(), b -> {
            this.aberta = !this.aberta;
            b.setMessage(textoVoz());
            som(this.aberta ? 1.4F : 0.8F);
            enviar();
        }));
        addRenderableWidget(new Botao(x + 140, y2, 64, 20, Component.literal("Pronto"), b -> onClose()));
    }

    private Component textoVoz() {
        return Component.literal(this.aberta ? "Calar o cristal" : "Falar pelo cristal");
    }

    private void mudar(int passo) {
        this.freq = Frequencia.somar(this.freq, passo);
        this.brilho = 1.0F;
        som(0.7F + Frequencia.canto(this.freq) / 220.0F);
        enviar();
    }

    private void som(float tom) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, tom, 0.8F));
    }

    private void enviar() {
        PacketDistributor.sendToServer(new RadioPayloads.SintonizarBase(this.base, this.freq, this.aberta));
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
        this.tempo++;
        this.brilho = Math.max(this.aberta ? 0.45F + 0.25F * Mth.sin(this.tempo * 0.2F) : 0.0F, this.brilho - 0.1F);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float parcial) {
        super.renderBackground(g, mx, my, parcial);
        int x0 = this.esquerda, y0 = this.topo, x1 = x0 + LARGURA, y1 = y0 + ALTURA;
        g.fill(x0 - 3, y0 - 3, x1 + 3, y1 + 3, OURO_ESCURO);
        g.fill(x0 - 2, y0 - 2, x1 + 2, y1 + 2, OURO);
        g.fillGradient(x0, y0, x1, y1, 0xFFF9F5E8, 0xFFDDD2B6);
        g.fill(x0 + 5, y0 + 5, x1 - 5, y0 + 6, OURO);
        g.fill(x0 + 5, y1 - 6, x1 - 5, y1 - 5, OURO);
        g.fill(x0 + 5, y0 + 5, x0 + 6, y1 - 5, OURO);
        g.fill(x1 - 6, y0 + 5, x1 - 5, y1 - 5, OURO);
        // losangos nos cantos
        for (int[] p : new int[][] {{x0 + 5, y0 + 5}, {x1 - 6, y0 + 5}, {x0 + 5, y1 - 6}, {x1 - 6, y1 - 6}}) {
            losango(g, p[0], p[1], 5, OURO_ESCURO);
            losango(g, p[0], p[1], 3, OURO_CLARO);
        }
        int cx = x0 + LARGURA / 2, cy = y0 + 72;
        disco(g, cx, cy, RAIO + 3, OURO_ESCURO);
        disco(g, cx, cy, RAIO + 2, OURO);
        disco(g, cx, cy, RAIO - 1, 0xFF2B2012);
        for (int i = 5; i > 0; i--) {
            disco(g, cx, cy, (RAIO - 2) * i / 5, ((int) (14 + 34 * this.brilho) << 24) | 0xFFD070);
        }
        // as doze contas do anel; as acesas dizem em que parte dos cantos se esta
        int acesas = Frequencia.canto(this.freq) * 12 / (Frequencia.CANTOS + 1);
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2.0D * i / 12 - Math.PI / 2;
            losango(g, cx + (int) Math.round(Math.cos(a) * (RAIO - 6)), cy + (int) Math.round(Math.sin(a) * (RAIO - 6)), 2,
                    i <= acesas ? OURO_CLARO : 0xFF6B4E22);
        }
    }

    private static void losango(GuiGraphics g, int x, int y, int r, int cor) {
        for (int i = -r; i <= r; i++) {
            int w = r - Math.abs(i);
            g.fill(x - w, y + i, x + w + 1, y + i + 1, cor);
        }
    }

    private static void disco(GuiGraphics g, int x, int y, int r, int cor) {
        for (int i = -r; i <= r; i++) {
            int w = (int) Math.sqrt(r * r + r - i * i);
            g.fill(x - w, y + i, x + w + 1, y + i + 1, cor);
        }
    }

    private void centro(GuiGraphics g, String texto, int y, int cor) {
        g.drawString(this.font, texto, this.esquerda + (LARGURA - this.font.width(texto)) / 2, y, cor, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float parcial) {
        super.render(g, mx, my, parcial);
        int cx = this.esquerda + LARGURA / 2;
        centro(g, this.title.getString(), this.topo + 14, OURO_ESCURO);
        centro(g, "Canto", this.topo + 50, 0xFFE8C577);
        String numero = Integer.toString(Frequencia.canto(this.freq));
        g.pose().pushPose();
        g.pose().translate(cx - this.font.width(numero) * 1.25F, this.topo + 63, 0);
        g.pose().scale(2.5F, 2.5F, 1);
        g.drawString(this.font, numero, 0, 0, 0xFFFFF4D2, false);
        g.pose().popPose();
        centro(g, this.aberta ? "Sua voz passa pela luz. Fale perto dela." : "Quem estiver no mesmo canto ouve você.",
                this.topo + 119, TINTA);
        centro(g, this.outras == 0 ? "Nenhum outro cristal neste canto" : this.outras == 1 ? "1 outro cristal neste canto"
                : this.outras + " outros cristais neste canto", this.topo + 131, 0xFF8C7443);
    }
}
