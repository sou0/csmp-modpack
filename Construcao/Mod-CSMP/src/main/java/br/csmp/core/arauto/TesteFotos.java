package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** So para testes (-Dcsmp.fotos=ticks): tira uma foto da tela a cada tantos ticks, com o jogo aberto num mundo. */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class TesteFotos {
    private static final int A_CADA = Integer.getInteger("csmp.fotos", 0);
    private static int contador;
    private static int numero;

    private TesteFotos() {}

    @SubscribeEvent
    public static void aoTick(ClientTickEvent.Post evento) {
        if (A_CADA <= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String camera = System.getProperty("csmp.camera", "");
        if (!camera.isEmpty() && mc.level != null) {
            java.io.File arq = new java.io.File(mc.gameDirectory, "camera.txt");
            if (arq.exists()) {
                try {
                    camera = java.nio.file.Files.readString(arq.toPath()).trim();
                } catch (java.io.IOException ignorado) {
                }
            }
            net.minecraft.client.CameraType tipo = switch (camera) {
                case "frente" -> net.minecraft.client.CameraType.THIRD_PERSON_FRONT;
                case "tras" -> net.minecraft.client.CameraType.THIRD_PERSON_BACK;
                default -> net.minecraft.client.CameraType.FIRST_PERSON;
            };
            if (mc.options.getCameraType() != tipo) {
                mc.options.setCameraType(tipo);
            }
        }
        if (mc.level != null && mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen) {
            mc.setScreen(null); // so no teste: o menu de pausa tampa as fotos
        }
        if (mc.level == null || mc.player == null || ++contador % A_CADA != 0) {
            return;
        }
        String nome = String.format("teste-%04d.png", numero++);
        Screenshot.grab(mc.gameDirectory, nome, mc.getMainRenderTarget(), m -> {});
    }
}
