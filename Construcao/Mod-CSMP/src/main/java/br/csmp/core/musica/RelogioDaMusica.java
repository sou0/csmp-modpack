package br.csmp.core.musica;

import br.csmp.core.CsmpMod;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * O relogio da musica no computador de cada um: anda em tempo real, sem olhar os ticks do servidor depois que a
 * musica comeca. O servidor so corrige quando a diferenca passa de {@link #TOLERANCIA}.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class RelogioDaMusica {
    private RelogioDaMusica() {}

    private static final class Marca {
        long ancora;
        boolean doServidor;
        long vista;
    }

    private static final long TOLERANCIA = 300_000_000L;
    private static final Map<RelogioDoServidor.Execucao, Marca> MARCAS = new HashMap<>();
    private static long ultimoTick;

    /** Quantos milissegundos a musica ja andou. */
    public static long posicao(ResourceLocation melodia, long inicio, long tickAtual) {
        long agora = System.nanoTime();
        Marca m = MARCAS.computeIfAbsent(new RelogioDoServidor.Execucao(melodia, inicio), k -> {
            Marca nova = new Marca();
            nova.ancora = agora - Math.max(0L, tickAtual - inicio) * 50_000_000L;
            return nova;
        });
        m.vista = agora;
        return Math.max(0L, (agora - m.ancora) / 1_000_000L);
    }

    public static void receber(MusicaPayloads.Posicao p) {
        long agora = System.nanoTime();
        long ancora = agora - (p.ms() + meioPing()) * 1_000_000L;
        Marca m = MARCAS.computeIfAbsent(new RelogioDoServidor.Execucao(p.melodia(), p.inicio()), k -> new Marca());
        if (!m.doServidor || Math.abs(ancora - m.ancora) > TOLERANCIA) {
            m.ancora = ancora;
            m.doServidor = true;
        }
        m.vista = agora;
    }

    private static long meioPing() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) {
            return 0L;
        }
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 0L : Math.min(500, Math.max(0, info.getLatency())) / 2L;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        long agora = System.nanoTime();
        // jogo pausado (um jogador so): a musica espera
        if (ultimoTick != 0L && Minecraft.getInstance().isPaused()) {
            long parado = agora - ultimoTick;
            MARCAS.values().forEach(m -> m.ancora += parado);
        }
        ultimoTick = agora;
        if (!MARCAS.isEmpty()) {
            MARCAS.values().removeIf(m -> agora - m.vista > 600_000_000_000L);
        }
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        MARCAS.clear();
        NotasAoVivo.limpar();
    }
}
