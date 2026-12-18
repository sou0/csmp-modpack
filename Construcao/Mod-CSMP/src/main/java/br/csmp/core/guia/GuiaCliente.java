package br.csmp.core.guia;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Liga o Guia ao jogo: a tecla, o /guia, o livrinho minimizado na borda da tela e no inventario/pausa, e a
 * abertura sozinha quando o pack recebeu novidades desde a ultima vez que o jogador viu.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class GuiaCliente {
    public static final KeyMapping TECLA = new KeyMapping("key.csmp.guia", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_J, "key.categories.csmp");

    private static final String PRIMEIRO_CAPITULO = "tutorial";
    private static final int ICONE = 24;
    /** Quanto tempo o livrinho fica inteiro na borda depois de fechar o guia (depois so a ponta aparece). */
    private static final long VISIVEL_MS = 9000;

    private static String ultimoCapitulo = GuiaConteudo.NOVIDADES;
    private static int ultimoEspalho;
    private static long minimizadoEm = -1;
    private static boolean conferido;
    private static int espera;
    private static boolean novidadeNestaSessao;
    private static boolean abrirNoProximoTick;
    /** Novidades ja conferidas no menu principal nesta sessao do jogo. */
    private static boolean conferidoNoMenu;
    private static int esperaMenu;

    private static Path arquivoVisto() {
        return FMLPaths.GAMEDIR.get().resolve("csmp-guia-visto.txt");
    }

    @SubscribeEvent
    public static void teclas(RegisterKeyMappingsEvent evento) {
        evento.register(TECLA);
    }

    @SubscribeEvent
    public static void camadas(RegisterGuiLayersEvent evento) {
        evento.registerAboveAll(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "guia_livrinho"), GuiaCliente::hud);
    }

    @SubscribeEvent
    public static void comandos(RegisterClientCommandsEvent evento) {
        evento.getDispatcher().register(Commands.literal("guia").executes(ctx -> {
            abrirNoProximoTick = true;
            return 1;
        }));
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        conferido = false;
        espera = 0;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (!conferidoNoMenu && mc.screen instanceof TitleScreen && mc.getOverlay() == null && ++esperaMenu >= 15) {
            conferidoNoMenu = true;
            conferido = true;
            conferirNovidades();
        }
        if (mc.player == null || mc.level == null) return;
        while (TECLA.consumeClick()) {
            if (mc.screen == null) abrir(ultimoCapitulo, null, ultimoEspalho, false);
        }
        if (abrirNoProximoTick && mc.screen == null) {
            abrirNoProximoTick = false;
            abrir(ultimoCapitulo, null, ultimoEspalho, false);
        }
        if (!conferido && mc.screen == null && mc.getOverlay() == null && ++espera >= 80) {
            conferido = true;
            conferirNovidades();
        }
        if (TESTE != null && conferido) teste(mc);
    }

    // ------------------------------------------------------------------ teste automatico (so com -Dcsmp.guia.teste)

    private static final String TESTE = System.getProperty("csmp.guia.teste");
    private static int passoTeste;
    private static int tickTeste;

    /** Roteiro: cada linha = espera em ticks, acao, argumento. Tira prints em screenshots/ sem precisar de mouse. */
    private static final String[][] ROTEIRO = {
            {"6", "foto", "01-abrindo"}, {"30", "foto", "02-aberto"},
            {"2", "proxima", ""}, {"3", "foto", "03-virando"}, {"12", "foto", "04-pagina2"},
            {"2", "proxima", ""}, {"14", "foto", "05-pagina3"},
            {"2", "capitulo", "novidades"}, {"14", "foto", "06-novidades"},
            {"2", "proxima", ""}, {"14", "foto", "07-novidades2"},
            {"2", "capitulo", "tutorial"}, {"14", "foto", "08-tutorial"},
            {"2", "capitulo", "tutorial#combate"}, {"14", "foto", "09-combate"},
            {"2", "proxima", ""}, {"14", "foto", "10-mundo2"},
            {"2", "capitulo", "tutorial#radio"}, {"14", "foto", "11-radio"},
            {"2", "capitulo", "tutorial#create"}, {"14", "foto", "12-create"},
            {"2", "proxima", ""}, {"14", "foto", "13-create2"},
            {"2", "ficha", "create:andesite_alloy"}, {"6", "foto", "14-ficha"},
            {"2", "ficha", "minecraft:torch"}, {"6", "foto", "15-ficha-tocha"},
            {"2", "ficha", "csmp:radio"}, {"6", "foto", "16-ficha-radio"},
            {"2", "fecharFicha", ""}, {"2", "capitulo", "tutorial#teclas"}, {"14", "foto", "17-teclas"},
            {"2", "fechar", ""}, {"5", "foto", "18-fechando"}, {"20", "foto", "19-fechado"},
            {"60", "foto", "20-hud"}, {"2", "inventario", ""}, {"10", "foto", "21-inventario"},
            {"2", "sair", ""},
    };

    private static void teste(Minecraft mc) {
        if (passoTeste >= ROTEIRO.length) return;
        String[] p = ROTEIRO[passoTeste];
        if (++tickTeste < Integer.parseInt(p[0])) return;
        tickTeste = 0;
        passoTeste++;
        switch (p[1]) {
            case "foto" -> net.minecraft.client.Screenshot.grab(mc.gameDirectory, "guia-" + p[2] + ".png",
                    mc.getMainRenderTarget(), c -> { });
            case "inventario" -> mc.setScreen(new InventoryScreen(mc.player));
            case "sair" -> mc.setScreen(null);
            default -> {
                if (mc.screen instanceof TelaGuia t) t.teste(p[1], p[2]);
            }
        }
    }

    private static void conferirNovidades() {
        GuiaConteudo.carregar();
        String assinatura = GuiaConteudo.assinatura();
        String visto = null;
        try {
            if (Files.isRegularFile(arquivoVisto())) visto = Files.readString(arquivoVisto(), StandardCharsets.UTF_8).trim();
        } catch (Exception ignorado) {
        }
        if (assinatura.equals(visto)) return;
        boolean primeiraVez = visto == null && GuiaConteudo.capitulo(PRIMEIRO_CAPITULO) != null;
        novidadeNestaSessao = !primeiraVez;
        try {
            Files.writeString(arquivoVisto(), assinatura, StandardCharsets.UTF_8);
        } catch (Exception ignorado) {
        }
        abrir(primeiraVez ? PRIMEIRO_CAPITULO : GuiaConteudo.NOVIDADES, null, 0, novidadeNestaSessao);
    }

    /** Abre o guia saindo do livrinho da borda da tela. */
    public static void abrir(String capitulo, String ancora, int espalho, boolean novo) {
        Minecraft mc = Minecraft.getInstance();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        if (mc.screen instanceof TitleScreen menu) {
            int[] r = livrinho(menu);
            abrirSobre(menu, new TelaGuia(capitulo, ancora, espalho, r[0] + r[2] / 2.0F, r[1] + r[2] / 2.0F,
                    novo || novidadeNestaSessao));
            return;
        }
        mc.setScreen(new TelaGuia(capitulo, ancora, espalho, w - 14, h / 2.0F, novo || novidadeNestaSessao));
    }

    private static void abrirSobre(Screen atras, TelaGuia tela) {
        // so volta para o menu principal; nas telas do mundo, fechar volta para o jogo
        if (atras instanceof TitleScreen) tela.atras = atras;
        Minecraft.getInstance().setScreen(tela);
    }

    private static void abrirDoCanto(Screen s) {
        int[] r = livrinho(s);
        abrirSobre(s, new TelaGuia(ultimoCapitulo, null, ultimoEspalho, r[0] + r[2] / 2.0F, r[1] + r[2] / 2.0F,
                novidadeNestaSessao));
    }

    /** Posicao e tamanho do livrinho clicavel: no menu principal, maior, no canto de cima a direita. */
    private static int[] livrinho(Screen s) {
        if (s instanceof TitleScreen) return new int[]{s.width - 48 - 10, 10, 48};
        return new int[]{4, 4, ICONE};
    }

    static void fechou(TelaGuia tela) {
        ultimoCapitulo = tela.capituloAtual();
        ultimoEspalho = tela.espalhoAtual();
        minimizadoEm = Util.getMillis();
    }

    // ------------------------------------------------------------------ livrinho na borda da tela

    private static void hud(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.screen instanceof TelaGuia) return;
        int w = g.guiWidth();
        int h = g.guiHeight();
        long agora = Util.getMillis();
        long desde = minimizadoEm < 0 ? Long.MAX_VALUE : agora - minimizadoEm;
        // 0 = so a ponta aparecendo; 1 = inteiro
        float mostra;
        if (desde < 250) mostra = 1.0F;
        else if (desde < VISIVEL_MS) mostra = 1.0F;
        else if (desde < VISIVEL_MS + 400) mostra = 1.0F - (desde - VISIVEL_MS) / 400.0F;
        else mostra = 0.0F;
        mostra = mostra * mostra * (3 - 2 * mostra);
        int x = (int) (w - 8 - (ICONE - 6) * mostra);
        int y = h / 2 - ICONE / 2;
        float pulo = desde < 450 ? (float) Math.sin(desde / 450.0 * Math.PI) * 4.0F : 0.0F;
        g.pose().pushPose();
        g.pose().translate(0, -pulo, 0);
        g.blit(TelaGuia.ELEMENTOS, x, y, novidadeNestaSessao && desde < VISIVEL_MS ? 66 : 40, 48, ICONE, ICONE, 256, 256);
        g.pose().popPose();
        if (desde < VISIVEL_MS) {
            float alfa = desde > VISIVEL_MS - 1500 ? (VISIVEL_MS - desde) / 1500.0F : Math.min(1.0F, desde / 300.0F);
            int a = (int) (Math.max(0.05F, alfa) * 255);
            Component dica = Component.literal("Guia ").append(Component.literal("[" + TECLA.getTranslatedKeyMessage().getString() + "]")
                    .withStyle(s -> s.withColor(0xE8C77A)));
            int tw = mc.font.width(dica);
            int tx = x - tw - 6;
            int ty = y + ICONE / 2 - 4;
            g.fill(tx - 3, ty - 2, tx + tw + 3, ty + 10, (a / 2) << 24);
            g.drawString(mc.font, dica, tx, ty, (a << 24) | 0xF0E6D0, true);
        }
    }

    private static boolean temLivrinho(Screen s) {
        return s instanceof InventoryScreen || s instanceof CreativeModeInventoryScreen || s instanceof PauseScreen
                || s instanceof ChatScreen || s instanceof TitleScreen;
    }

    @SubscribeEvent
    public static void desenharNaTela(ScreenEvent.Render.Post evento) {
        Screen s = evento.getScreen();
        if (!temLivrinho(s)) return;
        GuiGraphics g = evento.getGuiGraphics();
        Minecraft mc = Minecraft.getInstance();
        int[] r = livrinho(s);
        boolean sobre = dentro(r, evento.getMouseX(), evento.getMouseY());
        float k = r[2] / (float) ICONE;
        boolean menu = s instanceof TitleScreen;
        float pulso = (float) (Math.sin(Util.getMillis() / 260.0) * 0.5 + 0.5);
        g.pose().pushPose();
        g.pose().translate(r[0], r[1] - (sobre ? k : 0), 400);
        g.pose().scale(k, k, 1);
        g.blit(TelaGuia.ELEMENTOS, 0, 0, sobre || novidadeNestaSessao ? 66 : 40, 48, ICONE, ICONE, 256, 256);
        g.pose().popPose();
        if (menu) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            Component nome = Component.literal("Guia");
            g.drawCenteredString(mc.font, nome, r[0] + r[2] / 2, r[1] + r[2] + 3, sobre ? 0xFFE8C77A : 0xFFF0E6D0);
            if (novidadeNestaSessao) {
                int a = (int) (140 + pulso * 115);
                int cx = r[0] + r[2] - 6;
                int cy = r[1] + 4;
                g.fill(cx - 3, cy - 3, cx + 4, cy + 4, (a << 24) | 0xD8382B);
                g.fill(cx - 2, cy - 4, cx + 3, cy + 5, (a << 24) | 0xD8382B);
            }
            g.pose().popPose();
        }
        if (sobre) {
            g.renderTooltip(mc.font, Component.literal("Guia do CSMP  [" + TECLA.getTranslatedKeyMessage().getString() + "]"),
                    evento.getMouseX(), evento.getMouseY());
        }
    }

    @SubscribeEvent
    public static void clicarNaTela(ScreenEvent.MouseButtonPressed.Pre evento) {
        if (evento.getButton() != 0 || !temLivrinho(evento.getScreen())) return;
        if (!dentro(livrinho(evento.getScreen()), evento.getMouseX(), evento.getMouseY())) return;
        evento.setCanceled(true);
        abrirDoCanto(evento.getScreen());
    }

    /** No menu principal as teclas do jogo nao rodam: a tecla do guia e tratada aqui. */
    @SubscribeEvent
    public static void teclaNoMenu(ScreenEvent.KeyPressed.Post evento) {
        if (!(evento.getScreen() instanceof TitleScreen)) return;
        if (!TECLA.matches(evento.getKeyCode(), evento.getScanCode())) return;
        abrirDoCanto(evento.getScreen());
    }

    private static boolean dentro(int[] r, double mx, double my) {
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[2];
    }

    private GuiaCliente() {
    }
}
