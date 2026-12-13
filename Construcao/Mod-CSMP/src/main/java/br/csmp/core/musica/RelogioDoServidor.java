package br.csmp.core.musica;

import br.csmp.core.CsmpMod;
import br.csmp.core.vigia.Diario;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * O mod dos instrumentos conta o tempo da musica em ticks do servidor, entao um servidor lento tocava devagar e
 * aos solavancos. Aqui o servidor guarda quando cada musica comecou em tempo de relogio e avisa quem esta perto;
 * cada jogo toca sozinho e so se ajusta por esses avisos.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class RelogioDoServidor {
    private RelogioDoServidor() {}

    /** Uma execucao: a musica e o tick em que ela comecou (e o que o instrumento guarda). */
    public record Execucao(ResourceLocation melodia, long inicio) {}

    private static final class Marca {
        long ancora;
        long pausadaEm = -1L;
        long usadaEm;
    }

    private static final double ALCANCE = 64.0D;
    private static final long REAVISAR = 2_000_000_000L;
    private static final Map<Execucao, Marca> MARCAS = new HashMap<>();
    private static final Map<LivingEntity, Execucao> TOCANDO = new HashMap<>();
    private static final Map<UUID, Map<Execucao, Long>> AVISADOS = new HashMap<>();

    private static long proximoResumo;
    private static int avisosNoMinuto;
    private static int tocandoNoMinuto;

    private static Marca marca(Execucao e, long tickAtual) {
        long agora = System.nanoTime();
        Marca m = MARCAS.get(e);
        if (m == null) {
            m = new Marca();
            // sem registro (musica de antes de o servidor reiniciar): o melhor palpite sao os ticks
            m.ancora = agora - Math.max(0L, tickAtual - e.inicio()) * 50_000_000L;
            MARCAS.put(e, m);
        }
        m.usadaEm = agora;
        return m;
    }

    /** Alguem apertou tocar numa musica. */
    public static void comecou(Entity quem, ResourceLocation melodia, long inicio, long tickAtual) {
        if (quem instanceof Player) {
            Diario.anotar("musica: " + quem.getName().getString() + " comecou " + melodia);
        }
        Execucao e = new Execucao(melodia, inicio);
        if (inicio == tickAtual) {
            MARCAS.remove(e);
        }
        marca(e, tickAtual);
    }

    public static void pausou(ResourceLocation melodia, long inicio, long tickAtual) {
        Marca m = marca(new Execucao(melodia, inicio), tickAtual);
        m.pausadaEm = System.nanoTime() - m.ancora;
        Diario.anotar("musica: pausada " + melodia + " aos " + m.pausadaEm / 1_000_000_000L + " s");
    }

    /** Continuar muda o tick de inicio guardado no instrumento; o ponto em que parou vai junto, em tempo real. */
    public static void continuou(ResourceLocation melodia, long inicioAntigo, long inicioNovo, long tickAtual) {
        Marca antiga = MARCAS.get(new Execucao(melodia, inicioAntigo));
        if (antiga == null || antiga.pausadaEm < 0L) {
            return;
        }
        long parou = antiga.pausadaEm;
        antiga.pausadaEm = -1L;
        Diario.anotar("musica: continuou " + melodia + " aos " + parou / 1_000_000_000L + " s");
        Marca nova = marca(new Execucao(melodia, inicioNovo), tickAtual);
        nova.ancora = System.nanoTime() - parou;
        AVISADOS.values().forEach(m -> m.remove(new Execucao(melodia, inicioNovo)));
    }

    /** Chamado a cada tick para quem segura um instrumento tocando. */
    public static void tocando(LivingEntity quem, ResourceLocation melodia, long inicio, long tickAtual) {
        Execucao e = new Execucao(melodia, inicio);
        marca(e, tickAtual);
        TOCANDO.put(quem, e);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        MinecraftServer servidor = evento.getServer();
        RepasseDeNotas.atualizar(servidor);
        // um jogador sozinho no proprio mundo nao precisa (e a pausa do ESC atrapalharia a conta)
        if (!TOCANDO.isEmpty() && (servidor.isDedicatedServer() || servidor.isPublished())) {
            avisar(servidor);
        }
        tocandoNoMinuto = Math.max(tocandoNoMinuto, TOCANDO.size());
        TOCANDO.clear();
        resumir();
        if (servidor.getTickCount() % 1200 == 0) {
            long velho = System.nanoTime() - 1_800_000_000_000L;
            MARCAS.values().removeIf(m -> m.usadaEm < velho);
            AVISADOS.values().forEach(m -> m.keySet().retainAll(MARCAS.keySet()));
        }
    }

    private static void avisar(MinecraftServer servidor) {
        long agora = System.nanoTime();
        TOCANDO.forEach((quem, execucao) -> {
            Marca m = MARCAS.get(execucao);
            if (m == null || quem.isRemoved()) {
                return;
            }
            long ms = (agora - m.ancora) / 1_000_000L;
            for (ServerPlayer j : servidor.getPlayerList().getPlayers()) {
                if (j.level() != quem.level() || j.distanceToSqr(quem) > ALCANCE * ALCANCE
                        || !j.connection.hasChannel(MusicaPayloads.Posicao.TYPE)) {
                    continue;
                }
                Map<Execucao, Long> avisos = AVISADOS.computeIfAbsent(j.getUUID(), k -> new HashMap<>());
                Long ultimo = avisos.get(execucao);
                if (ultimo == null || agora - ultimo >= REAVISAR) {
                    avisos.put(execucao, agora);
                    avisosNoMinuto++;
                    PacketDistributor.sendToPlayer(j, new MusicaPayloads.Posicao(execucao.melodia(), execucao.inicio(), ms));
                }
            }
        });
    }

    /** Uma linha por minuto na caixa-preta, so quando houve musica. */
    private static void resumir() {
        long agora = System.nanoTime();
        if (agora < proximoResumo) {
            return;
        }
        proximoResumo = agora + 60_000_000_000L;
        int[] notas = RepasseDeNotas.contar();
        if (tocandoNoMinuto > 0 || notas[0] > 0) {
            Diario.anotar("musica: no ultimo minuto ate " + tocandoNoMinuto + " tocando, " + avisosNoMinuto
                    + " avisos de ponto, " + notas[0] + " notas ao vivo (" + notas[1] + " descartadas)");
        }
        tocandoNoMinuto = 0;
        avisosNoMinuto = 0;
    }

    @SubscribeEvent
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        AVISADOS.remove(evento.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        MARCAS.clear();
        TOCANDO.clear();
        AVISADOS.clear();
        RepasseDeNotas.limpar();
    }
}
