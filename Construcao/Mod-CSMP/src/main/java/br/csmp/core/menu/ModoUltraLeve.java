package br.csmp.core.menu;

import br.csmp.core.CsmpMod;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.client.ParticleStatus;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Modo ultra leve, so na versao leve do pack: um botao no menu principal que liga (ou desliga) o modo. Ao ligar,
 * deixa as opcoes de video no minimo (com distancia de visao 8), marca "versao=ultraleve" para o atualizador e
 * fecha o jogo. Na proxima abertura o atualizador deixa so os mods necessarios para entrar no servidor
 * (Pronto-UltraLeve no GitHub). Desligar volta a "versao=leve"; as opcoes de video ficam como o jogador deixar.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ModoUltraLeve {
    private static final Logger LOG = LoggerFactory.getLogger("csmp-ultraleve");
    private static final String OPCOES = "csmp-atualizador.properties";
    /** No topo, no centro: o painel do menu fica na esquerda e o livrinho do Guia na direita. */
    private static final int Y = 6;
    private static final int ALTURA = 20;

    /** null = ainda nao conferido nesta sessao; "" = nao e a versao leve (sem botao). */
    private static String estado;

    private ModoUltraLeve() {
    }

    private static Path jogo() {
        return FMLPaths.GAMEDIR.get();
    }

    /** "leve", "ultraleve" ou "" (versao normal ou sem atualizador: sem botao). */
    private static String estado() {
        if (estado != null) return estado;
        estado = "";
        try (Stream<Path> mods = Files.list(FMLPaths.MODSDIR.get())) {
            boolean leve = mods.anyMatch(p -> p.getFileName().toString().startsWith("csmp-atualizador-leve"));
            if (leve) estado = "ultraleve".equalsIgnoreCase(versaoEscolhida()) ? "ultraleve" : "leve";
        } catch (IOException e) {
            LOG.warn("Nao deu para ver a pasta de mods: {}", e.getMessage());
        }
        return estado;
    }

    private static String versaoEscolhida() {
        Path arq = jogo().resolve(OPCOES);
        if (!Files.isRegularFile(arq)) return "auto";
        try {
            for (String l : Files.readAllLines(arq, StandardCharsets.UTF_8)) {
                String t = l.trim();
                if (t.startsWith("versao=")) return t.substring(7).trim();
            }
        } catch (IOException e) {
            LOG.warn("Nao deu para ler {}: {}", arq, e.getMessage());
        }
        return "auto";
    }

    /** Troca so a linha versao=, mantendo o resto do arquivo (ativo=, comentarios). */
    private static void escolherVersao(String versao) throws IOException {
        Path arq = jogo().resolve(OPCOES);
        List<String> linhas = Files.isRegularFile(arq) ? new ArrayList<>(Files.readAllLines(arq, StandardCharsets.UTF_8))
                : new ArrayList<>(List.of("# Atualizador do CSMP.", "ativo=sim"));
        boolean achou = false;
        for (int i = 0; i < linhas.size(); i++) {
            if (linhas.get(i).trim().startsWith("versao=")) {
                linhas.set(i, "versao=" + versao);
                achou = true;
            }
        }
        if (!achou) linhas.add("versao=" + versao);
        Files.write(arq, linhas, StandardCharsets.UTF_8);
    }

    private static Component texto() {
        return Component.literal("ultraleve".equals(estado()) ? "Modo ultra leve ligado: voltar ao modo leve"
                : "Meu PC é uma batata: ativar modo ultra leve");
    }

    private static int[] botao(Screen s) {
        int largura = Minecraft.getInstance().font.width(texto()) + 16;
        return new int[]{(s.width - largura) / 2, Y, largura, ALTURA};
    }

    private static boolean dentro(int[] r, double mx, double my) {
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    @SubscribeEvent
    public static void desenhar(ScreenEvent.Render.Post evento) {
        if (!(evento.getScreen() instanceof TitleScreen) || estado().isEmpty()) return;
        GuiGraphics g = evento.getGuiGraphics();
        Minecraft mc = Minecraft.getInstance();
        int[] r = botao(evento.getScreen());
        boolean sobre = dentro(r, evento.getMouseX(), evento.getMouseY());
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], sobre ? 0xD0302A22 : 0xA0141210);
        int borda = sobre ? 0xFFE8C77A : 0xFF8A7A5A;
        g.fill(r[0], r[1], r[0] + r[2], r[1] + 1, borda);
        g.fill(r[0], r[1] + r[3] - 1, r[0] + r[2], r[1] + r[3], borda);
        g.fill(r[0], r[1], r[0] + 1, r[1] + r[3], borda);
        g.fill(r[0] + r[2] - 1, r[1], r[0] + r[2], r[1] + r[3], borda);
        g.drawCenteredString(mc.font, texto(), r[0] + r[2] / 2, r[1] + (r[3] - 8) / 2, sobre ? 0xFFE8C77A : 0xFFF0E6D0);
        g.pose().popPose();
    }

    @SubscribeEvent
    public static void clicar(ScreenEvent.MouseButtonPressed.Pre evento) {
        if (evento.getButton() != 0 || !(evento.getScreen() instanceof TitleScreen) || estado().isEmpty()) return;
        if (!dentro(botao(evento.getScreen()), evento.getMouseX(), evento.getMouseY())) return;
        evento.setCanceled(true);
        Minecraft mc = Minecraft.getInstance();
        Screen menu = evento.getScreen();
        boolean ligar = !"ultraleve".equals(estado());
        Component titulo = Component.literal(ligar ? "Ativar o modo ultra leve?" : "Voltar ao modo leve?");
        Component mensagem = Component.literal(ligar
                ? "Seu Minecraft precisará ser reiniciado.\n\nEle vai fechar agora. Quando você abrir de novo, ficam só os mods "
                        + "necessários para entrar no servidor, com a configuração mais leve possível (distância de visão 8)."
                : "Seu Minecraft precisará ser reiniciado.\n\nEle vai fechar agora. Quando você abrir de novo, os mods da versão "
                        + "leve voltam (o download pode demorar um pouco). Suas opções de vídeo continuam como estão.");
        mc.setScreen(new ConfirmScreen(sim -> {
            if (!sim) {
                mc.setScreen(menu);
                return;
            }
            try {
                if (ligar) deixarLeve(mc.options);
                escolherVersao(ligar ? "ultraleve" : "leve");
                LOG.info("Modo ultra leve {}: fechando o jogo", ligar ? "ligado" : "desligado");
                mc.stop();
            } catch (IOException | RuntimeException e) {
                LOG.error("Nao deu para trocar o modo ultra leve", e);
                mc.setScreen(menu);
            }
        }, titulo, mensagem, Component.literal(ligar ? "Ativar e fechar" : "Voltar e fechar"), Component.literal("Cancelar")));
    }

    /** Opcoes de video no minimo, mas com distancia de visao 8 (abaixo disso o jogo fica ruim). */
    private static void deixarLeve(Options o) {
        o.renderDistance().set(8);
        o.simulationDistance().set(5);
        o.graphicsMode().set(GraphicsStatus.FAST);
        o.ambientOcclusion().set(false);
        o.particles().set(ParticleStatus.MINIMAL);
        o.cloudStatus().set(CloudStatus.OFF);
        o.entityShadows().set(false);
        o.biomeBlendRadius().set(0);
        o.mipmapLevels().set(0);
        o.entityDistanceScaling().set(0.75);
        // os pacotes de textura saem no modo ultra leve
        o.resourcePacks.removeIf(p -> p.startsWith("file/"));
        o.incompatibleResourcePacks.removeIf(p -> p.startsWith("file/"));
        o.save();
        sodiumLeve();
    }

    /** O Sodium guarda as opcoes dele num arquivo proprio: chuva e folhas simples, sem vinheta. */
    private static void sodiumLeve() {
        Path arq = jogo().resolve("config/sodium-options.json");
        try {
            JsonObject json = Files.isRegularFile(arq)
                    ? JsonParser.parseString(Files.readString(arq, StandardCharsets.UTF_8)).getAsJsonObject() : new JsonObject();
            JsonObject q = json.has("quality") ? json.getAsJsonObject("quality") : new JsonObject();
            q.addProperty("weather_quality", "FAST");
            q.addProperty("leaves_quality", "FAST");
            q.addProperty("enable_vignette", false);
            json.add("quality", q);
            JsonObject p = json.has("performance") ? json.getAsJsonObject("performance") : new JsonObject();
            p.addProperty("animate_only_visible_textures", true);
            p.addProperty("use_entity_culling", true);
            p.addProperty("use_fog_occlusion", true);
            p.addProperty("use_block_face_culling", true);
            json.add("performance", p);
            Files.writeString(arq, new GsonBuilder().setPrettyPrinting().create().toJson(json), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Nao deu para deixar o Sodium mais leve: {}", e.getMessage());
        }
    }
}
