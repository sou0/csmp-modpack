package br.csmp.core.caos;

import br.csmp.core.CsmpMod;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * Caixa de dialogo do Caos (cliente). Abre esticando a partir do centro, o olho em cima abre junto, as letras aparecem
 * uma a uma (cada uma desce e acende ao surgir) com um estalo de sculk, fica um tempo na tela conforme o tamanho do
 * texto e fecha com a animacao ao contrario. Mensagens que chegam enquanto uma esta aberta esperam a vez.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class CaosDialogo {
    private static final int ABRIR = 12;          // ticks para abrir (e para fechar)
    private static final float LETRAS_POR_TICK = 1.25F;
    private static final int LARGURA_MAXIMA = 300;

    private enum Fase { FECHADO, ABRINDO, ESCREVENDO, LENDO, FECHANDO }

    private static final ArrayDeque<String> FILA = new ArrayDeque<>();
    private static Fase fase = Fase.FECHADO;
    private static String texto = "";
    private static int tempo;          // ticks dentro da fase atual
    private static float escritas;     // letras ja aparecidas (com fracao)
    private static int letrasTocadas;  // para o som a cada 2 letras
    private static long relogio;       // ticks desde que o jogo abriu (animacao do olho)

    private CaosDialogo() {}

    public static void receber(String mensagem) {
        if (mensagem == null || mensagem.isBlank()) {
            return;
        }
        FILA.add(mensagem.strip());
        if (fase == Fase.FECHADO) {
            proxima();
        }
    }

    private static void proxima() {
        String m = FILA.poll();
        if (m == null) {
            fase = Fase.FECHADO;
            return;
        }
        texto = m;
        fase = Fase.ABRINDO;
        tempo = 0;
        escritas = 0;
        letrasTocadas = 0;
        som(SoundEvents.SCULK_CATALYST_BLOOM, 0.55F, 0.9F);
    }

    private static int tempoDeLeitura() {
        return Mth.clamp(50 + (int) (texto.length() * 1.6F), 70, 260);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        relogio++;
        if (fase == Fase.FECHADO || Minecraft.getInstance().isPaused()) {
            return;
        }
        tempo++;
        switch (fase) {
            case ABRINDO -> {
                if (tempo >= ABRIR) {
                    fase = Fase.ESCREVENDO;
                    tempo = 0;
                }
            }
            case ESCREVENDO -> {
                escritas = Math.min(texto.length(), escritas + LETRAS_POR_TICK);
                int agora = (int) escritas;
                while (letrasTocadas < agora) {
                    char c = texto.charAt(letrasTocadas);
                    letrasTocadas++;
                    if (!Character.isWhitespace(c) && letrasTocadas % 2 == 0) {
                        som(SoundEvents.SCULK_CLICKING, 0.55F + (float) Math.random() * 0.25F, 0.35F);
                    }
                }
                if (agora >= texto.length()) {
                    fase = Fase.LENDO;
                    tempo = 0;
                }
            }
            case LENDO -> {
                if (tempo >= tempoDeLeitura()) {
                    fase = Fase.FECHANDO;
                    tempo = 0;
                    som(SoundEvents.SCULK_CATALYST_BLOOM, 0.4F, 0.6F);
                }
            }
            case FECHANDO -> {
                if (tempo >= ABRIR) {
                    proxima();
                }
            }
            default -> { }
        }
    }

    private static void som(net.minecraft.sounds.SoundEvent som, float tom, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(som, tom, volume));
    }

    /** 0 = fechado, 1 = aberto, com aceleracao suave. */
    private static float abertura(float parcial) {
        float t = switch (fase) {
            case ABRINDO -> Math.min(1.0F, (tempo + parcial) / ABRIR);
            case FECHANDO -> 1.0F - Math.min(1.0F, (tempo + parcial) / ABRIR);
            case FECHADO -> 0.0F;
            default -> 1.0F;
        };
        // sai rapido e assenta devagar (com um pequeno passo alem do fim)
        float s = 1.70158F;
        float u = t - 1.0F;
        return Mth.clamp(1.0F + (s + 1.0F) * u * u * u + s * u * u, 0.0F, 1.08F);
    }

    @SubscribeEvent
    public static void desenhar(RenderGuiEvent.Post evento) {
        if (fase == Fase.FECHADO) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        GuiGraphics g = evento.getGuiGraphics();
        Font fonte = mc.font;
        float parcial = evento.getPartialTick().getGameTimeDeltaPartialTick(false);
        float a = abertura(parcial);
        if (a <= 0.01F) {
            return;
        }
        int telaL = g.guiWidth();
        int telaA = g.guiHeight();
        int largura = Math.min(LARGURA_MAXIMA, telaL - 40);
        int interna = largura - 20;
        List<FormattedCharSequence> linhas = fonte.split(Component.literal(texto), interna);
        int altura = linhas.size() * 11 + 16;
        int cx = telaL / 2;
        int cy = (int) (telaA * 0.66F);

        // a caixa estica do centro: primeiro na largura, depois na altura
        float aL = Mth.clamp(a * 1.6F, 0.0F, 1.0F);
        float aA = Mth.clamp((a - 0.25F) / 0.75F, 0.0F, 1.08F);
        int meiaL = Math.max(2, (int) (largura / 2.0F * aL));
        int meiaA = Math.max(1, (int) (altura / 2.0F * aA));
        int x0 = cx - meiaL, x1 = cx + meiaL, y0 = cy - meiaA, y1 = cy + meiaA;
        int alfa = (int) (Mth.clamp(a, 0.0F, 1.0F) * 255);

        // brilho vermelho em volta, fundo quase preto e borda dupla
        g.fill(x0 - 3, y0 - 3, x1 + 3, y1 + 3, cor(alfa / 5, 0x8A0000));
        g.fill(x0, y0, x1, y1, cor((int) (alfa * 0.88F), 0x070103));
        g.renderOutline(x0, y0, x1 - x0, y1 - y0, cor(alfa, 0xB01414));
        if (x1 - x0 > 6 && y1 - y0 > 6) {
            g.renderOutline(x0 + 2, y0 + 2, x1 - x0 - 4, y1 - y0 - 4, cor(alfa / 2, 0x4A0608));
        }

        olho(g, cx, y0 - 13, Mth.clamp(a, 0.0F, 1.0F), alfa, parcial);

        // letras: so com a caixa aberta o bastante para caber o texto
        if (aA >= 0.98F && fase != Fase.FECHANDO || fase == Fase.FECHANDO && aA > 0.6F) {
            float mostradas = fase == Fase.ESCREVENDO ? escritas + LETRAS_POR_TICK * parcial : texto.length();
            int y = cy - altura / 2 + 9;
            int indice = 0;
            for (FormattedCharSequence linha : linhas) {
                StringBuilder sb = new StringBuilder();
                linha.accept((pos, estilo, cp) -> {
                    sb.appendCodePoint(cp);
                    return true;
                });
                String s = sb.toString();
                int x = cx - fonte.width(s) / 2;
                for (int i = 0; i < s.length(); i++) {
                    String c = String.valueOf(s.charAt(i));
                    float idade = mostradas - indice; // 0 = acabou de aparecer
                    indice++;
                    if (idade <= 0.0F) {
                        break;
                    }
                    float surgir = Mth.clamp(idade / 4.0F, 0.0F, 1.0F);
                    int alfaLetra = (int) (surgir * alfa);
                    if (alfaLetra > 8) {
                        // tremor leve e quase imperceptivel, diferente em cada letra
                        float tremor = Mth.sin((relogio + parcial) * 0.9F + indice * 1.7F) * 0.35F;
                        float queda = (1.0F - surgir) * -4.0F;
                        int vermelho = 0xE8 - (int) ((1.0F - surgir) * 0x40);
                        int corLetra = (vermelho << 16) | (0xC8 - (int) ((1.0F - surgir) * 0xA0)) << 8 | (0xC8 - (int) ((1.0F - surgir) * 0xA0));
                        g.pose().pushPose();
                        g.pose().translate(x, y + queda + tremor, 0);
                        g.drawString(fonte, c, 0, 0, cor(alfaLetra, corLetra), true);
                        g.pose().popPose();
                    }
                    x += fonte.width(c);
                }
                // espaco removido na quebra de linha tambem conta como letra ja escrita
                if (texto.length() > indice && indice < texto.length() && Character.isWhitespace(texto.charAt(indice))) {
                    indice++;
                }
                y += 11;
            }
        }
    }

    /**
     * Olho em pixels (amendoa 17x9, cada pixel 2x2 na tela) em cima da caixa. Abre junto com a caixa, pisca de vez em
     * quando e a pupila (em fenda) passeia devagar de um lado para o outro.
     */
    private static void olho(GuiGraphics g, int cx, int cy, float a, int alfa, float parcial) {
        float t = relogio + parcial;
        // piscada rapida a cada ~4 s
        float ciclo = t % 80.0F;
        float piscar = ciclo < 4.0F ? Math.abs(ciclo - 2.0F) / 2.0F : 1.0F;
        float aberto = a * piscar;
        float pupila = Mth.sin(t * 0.05F) * 3.2F;
        int px = 2;
        g.fill(cx - 21, cy - 6, cx + 21, cy + 8, cor((int) (alfa * 0.18F * aberto), 0xFF1010));
        for (int ix = -8; ix <= 8; ix++) {
            float meia = 4.6F * (1.0F - (ix / 8.6F) * (ix / 8.6F));
            float visivel = meia * aberto;
            if (visivel < 0.35F) {
                // fechado: so a linha da palpebra
                g.fill(cx + ix * px - 1, cy, cx + ix * px + 1, cy + px, cor(alfa, 0x3A0306));
                continue;
            }
            for (int iy = -4; iy <= 4; iy++) {
                float dy = Math.abs(iy);
                if (dy > visivel) {
                    continue;
                }
                int c;
                boolean borda = dy > visivel - 1.0F;
                float dx = ix - pupila;
                float r = (float) Math.sqrt(dx * dx + iy * iy * 1.3F);
                if (borda) {
                    c = 0x2A0204;
                } else if (Math.abs(dx) < 0.7F && dy < 3.2F) {
                    c = 0x050000; // pupila em fenda
                } else if (r < 3.2F) {
                    c = r < 2.0F ? 0xD41A10 : 0x8E0C0A; // iris
                } else {
                    c = 0xE3D6C6; // branco do olho, meio amarelado
                }
                int x = cx + ix * px - 1;
                int y = cy + iy * px;
                g.fill(x, y, x + px, y + px, cor(alfa, c));
            }
        }
    }

    private static int cor(int alfa, int rgb) {
        return (Mth.clamp(alfa, 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    @SubscribeEvent
    public static void aoSair(ClientPlayerNetworkEvent.LoggingOut evento) {
        FILA.clear();
        fase = Fase.FECHADO;
    }
}
