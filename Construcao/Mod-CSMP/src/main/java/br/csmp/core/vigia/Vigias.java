package br.csmp.core.vigia;

import br.csmp.core.CsmpMod;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Uma vez por segundo (de jogo) olha o que o plugin nao consegue ver de fora. */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Vigias {
    private Vigias() {}

    private static boolean tremorComDefeito;

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        if (evento.getServer().getTickCount() % 20 != 0 || tremorComDefeito || !ModList.get().isLoaded("tremor")) {
            return;
        }
        try {
            OlhoDoTremor.olhar(evento.getServer());
        } catch (RuntimeException | LinkageError e) {
            // outra versao do tremor: melhor ficar sem o diario do que derrubar o servidor
            tremorComDefeito = true;
            Diario.alerta("tremor", "o diario do tremor parou: " + e);
        }
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        OlhoDoTremor.limpar();
    }
}
