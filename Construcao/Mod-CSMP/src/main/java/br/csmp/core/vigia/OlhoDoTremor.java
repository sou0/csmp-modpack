package br.csmp.core.vigia;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import tremor.hollow.HollowEvent;
import tremor.hollow.HollowManager;

/** Acompanha cada envio do tremor: em que etapa esta, quanto cada uma levou e como acabou (em tempo de relogio). */
final class OlhoDoTremor {
    private OlhoDoTremor() {}

    private static final long DEMORA = 45_000_000_000L;

    private static final class Visto {
        String nome;
        String fase;
        String fim;
        long inicio;
        long desde;
        boolean avisado;
    }

    private static final Map<UUID, Visto> VISTOS = new HashMap<>();

    static void olhar(MinecraftServer servidor) {
        long agora = System.nanoTime();
        Set<UUID> ativos = new HashSet<>();
        for (HollowEvent e : HollowManager.events(servidor)) {
            ativos.add(e.player());
            String fase = e.phase().id();
            Visto v = VISTOS.get(e.player());
            if (v == null) {
                v = new Visto();
                v.nome = e.playerName();
                v.fase = fase;
                v.inicio = v.desde = agora;
                VISTOS.put(e.player(), v);
                Diario.anotar("tremor: " + v.nome + " tem um evento, na etapa " + fase);
            } else if (!v.fase.equals(fase)) {
                Diario.anotar("tremor: " + v.nome + " passou de " + v.fase + " para " + fase + " (" + v.fase + " levou "
                        + segundos(agora - v.desde) + ")");
                v.fase = fase;
                v.desde = agora;
                v.avisado = false;
            }
            if (e.end() != null) v.fim = e.end().id();
            boolean aCaminho = e.phase() == HollowEvent.Phase.COPYING || e.phase() == HollowEvent.Phase.ENTERING
                    || e.phase() == HollowEvent.Phase.RETURNING;
            if (aCaminho && !v.avisado && agora - v.desde > DEMORA) {
                v.avisado = true;
                Diario.alerta("tremor", "o envio de " + v.nome + " esta ha " + segundos(agora - v.desde) + " na etapa " + fase);
            }
        }
        VISTOS.entrySet().removeIf(entrada -> {
            if (ativos.contains(entrada.getKey())) return false;
            Visto v = entrada.getValue();
            Diario.anotar("tremor: acabou o evento de " + v.nome + " (" + (v.fim == null ? "fim nao visto" : v.fim) + ", "
                    + segundos(agora - v.inicio) + " ao todo)");
            if ("error".equals(v.fim) || "cancelled".equals(v.fim)) {
                Diario.alerta("tremor", "o envio de " + v.nome + " falhou (" + v.fim + ")");
            }
            return true;
        });
    }

    static void limpar() {
        VISTOS.clear();
    }

    private static String segundos(long nanos) {
        return String.format(Locale.ROOT, "%.1f s", nanos / 1e9);
    }
}
