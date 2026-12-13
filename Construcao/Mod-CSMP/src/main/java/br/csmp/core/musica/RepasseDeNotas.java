package br.csmp.core.musica;

import br.csmp.core.sculk.EstatuaSculk;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Repassa as notas tocadas ao vivo (teclado ou MIDI) direto da thread da rede. */
public final class RepasseDeNotas {
    private RepasseDeNotas() {}

    private static final double ALCANCE = 64.0D;
    private static final int POR_SEGUNDO = 200;
    /** Copia feita no tick: a thread da rede nao pode percorrer a lista viva do servidor. */
    private static volatile List<ServerPlayer> jogadores = List.of();
    private static final Map<UUID, long[]> CONTAGEM = new ConcurrentHashMap<>();

    private static final AtomicInteger REPASSADAS = new AtomicInteger();
    private static final AtomicInteger DESCARTADAS = new AtomicInteger();

    /** Notas repassadas e descartadas desde a ultima pergunta. */
    static int[] contar() {
        return new int[] {REPASSADAS.getAndSet(0), DESCARTADAS.getAndSet(0)};
    }

    static void atualizar(MinecraftServer servidor) {
        jogadores = List.copyOf(servidor.getPlayerList().getPlayers());
    }

    static void limpar() {
        jogadores = List.of();
        CONTAGEM.clear();
    }

    static void repassar(ServerPlayer quem, MusicaPayloads.NotaAoVivo nota) {
        if (nota.tom() < 0 || nota.tom() > 127 || nota.forca() < 0 || nota.forca() > 127
                || EstatuaSculk.semMaos(quem.getUUID()) || demais(quem.getUUID())) {
            DESCARTADAS.incrementAndGet();
            return;
        }
        REPASSADAS.incrementAndGet();
        MusicaPayloads.NotaOuvida ouvida = new MusicaPayloads.NotaOuvida(quem.getId(), nota.tom(), nota.forca(), nota.quando());
        for (ServerPlayer j : jogadores) {
            if (j != quem && j.level() == quem.level() && j.distanceToSqr(quem.position()) < ALCANCE * ALCANCE
                    && j.connection.hasChannel(MusicaPayloads.NotaOuvida.TYPE)) {
                PacketDistributor.sendToPlayer(j, ouvida);
            }
        }
        if (nota.forca() > 0) {
            // a vibracao (sculk, allay) so pode ser disparada na thread do servidor
            quem.server.execute(() -> quem.gameEvent(GameEvent.INSTRUMENT_PLAY));
        }
    }

    private static boolean demais(UUID quem) {
        long segundo = System.nanoTime() / 1_000_000_000L;
        long[] c = CONTAGEM.computeIfAbsent(quem, k -> new long[2]);
        if (c[0] != segundo) {
            c[0] = segundo;
            c[1] = 0L;
        }
        return ++c[1] > POR_SEGUNDO;
    }
}
