package br.csmp.core.musica;

import immersive_melodies.Client;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Notas ao vivo no computador de quem toca e de quem ouve. Quem ouve toca com o mesmo espacamento de quem tocou
 * (um pequeno atraso fixo), mesmo que a rede entregue varias notas de uma vez.
 */
public final class NotasAoVivo {
    private NotasAoVivo() {}

    private static final long FOLGA = 150L;

    private static final class Fila {
        long diferenca = Long.MAX_VALUE;
        long ultima;
        long tocarEm;
    }

    private static final Map<Integer, Fila> FILAS = new HashMap<>();
    private static final ScheduledExecutorService AGENDA = Executors.newSingleThreadScheduledExecutor(tarefa -> {
        Thread t = new Thread(tarefa, "CSMP notas ao vivo");
        t.setDaemon(true);
        return t;
    });

    private static long agora() {
        return System.nanoTime() / 1_000_000L;
    }

    /** Manda a nota que acabei de tocar; false se o servidor nao conhece o nosso recado. */
    public static boolean enviar(int tom, int forca) {
        var conexao = Minecraft.getInstance().getConnection();
        if (conexao == null || !conexao.hasChannel(MusicaPayloads.NotaAoVivo.TYPE)) {
            return false;
        }
        PacketDistributor.sendToServer(new MusicaPayloads.NotaAoVivo(tom, forca, agora()));
        return true;
    }

    public static void receber(MusicaPayloads.NotaOuvida n) {
        long agora = agora();
        Fila fila = FILAS.computeIfAbsent(n.quem(), k -> new Fila());
        if (agora - fila.ultima > 2000L) {
            fila.diferenca = Long.MAX_VALUE;
        }
        fila.ultima = agora;
        fila.diferenca = Math.min(fila.diferenca, agora - n.quando());
        // nunca antes da nota anterior, para o soltar nao passar na frente do apertar
        fila.tocarEm = Math.max(fila.tocarEm, n.quando() + fila.diferenca + FOLGA);
        long espera = Math.clamp(fila.tocarEm - agora, 0L, 1000L);
        AGENDA.schedule(() -> Minecraft.getInstance().execute(() -> tocar(n)), espera, TimeUnit.MILLISECONDS);
    }

    private static void tocar(MusicaPayloads.NotaOuvida n) {
        var nivel = Minecraft.getInstance().level;
        if (nivel != null && nivel.getEntity(n.quem()) instanceof LivingEntity quem) {
            Client.playNote(quem, n.tom(), n.forca());
        }
    }

    static void limpar() {
        FILAS.clear();
    }
}
