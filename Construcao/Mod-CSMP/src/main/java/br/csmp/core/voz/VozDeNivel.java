package br.csmp.core.voz;

import br.csmp.core.CsmpMod;
import br.csmp.core.arauto.Arauto;
import br.csmp.core.pureza.Puro;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.EntityAudioChannel;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Arauto e Puro de nivel 4 falam com outra voz. O pacote do microfone e trocado antes de seguir, entao todos os caminhos
 * (perto, grupo, Voz da Pureza, telepatia) ja levam a voz mudada. Quem fala continua ouvindo a propria voz normal.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class VozDeNivel {
    private static final long SILENCIO_MS = 160L;
    private static final int AMOSTRAS = 960;
    private static final int QUADROS_FINAIS = 40;      // 800 ms de eco depois que a pessoa para de falar

    private static final class Fala {
        final int qual;
        EfeitoDeVoz efeito;
        OpusDecoder decodificador;
        OpusEncoder codificador;
        volatile long ultimo;
        volatile boolean aberta;

        Fala(int qual) {
            this.qual = qual;
        }
    }

    /** Quem tem a voz mudada agora (montado no tick do servidor; a linha de voz so le). */
    private static volatile Map<UUID, Integer> quem = Map.of();
    private static final Map<UUID, Fala> FALAS = new ConcurrentHashMap<>();
    private static volatile VoicechatServerApi api;

    private VozDeNivel() {}

    /** Troca a voz deste pacote, se quem fala tem outra voz. */
    public static void microfone(VoicechatServerApi voz, MicrophonePacketEvent evento) {
        VoicechatConnection origem = evento.getSenderConnection();
        if (voz == null || origem == null) {
            return;
        }
        api = voz;
        UUID id = origem.getPlayer().getUuid();
        int qual = quem.getOrDefault(id, 0);
        byte[] opus = evento.getPacket().getOpusEncodedData();
        if (qual == 0 || opus == null || opus.length == 0) {
            return;
        }
        Fala f = FALAS.compute(id, (k, v) -> {
            if (v != null && v.qual != qual) {
                fechar(v);
                v = null;
            }
            return v == null ? new Fala(qual) : v;
        });
        synchronized (f) {
            if (f.decodificador == null || f.decodificador.isClosed()) {
                f.decodificador = voz.createDecoder();
            }
            if (f.codificador == null || f.codificador.isClosed()) {
                f.codificador = voz.createEncoder();
            }
            if (!f.aberta) {
                f.efeito = new EfeitoDeVoz(qual);      // fala nova: sem resto do eco antigo
                f.decodificador.resetState();
                f.codificador.resetState();
            }
            f.aberta = true;
            f.ultimo = System.currentTimeMillis();
            short[] amostras = f.decodificador.decode(opus);
            if (amostras != null && amostras.length > 0) {
                evento.getPacket().setOpusEncodedData(f.codificador.encode(f.efeito.passar(amostras)));
            }
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        MinecraftServer s = evento.getServer();
        if (s.getTickCount() % 20 == 0) {
            Map<UUID, Integer> novos = new HashMap<>();
            for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                if (Arauto.nivel(p) >= 4) {
                    novos.put(p.getUUID(), EfeitoDeVoz.DEMONIO);
                } else if (Puro.nivel(p) >= 4) {
                    novos.put(p.getUUID(), EfeitoDeVoz.PURO);
                }
            }
            quem = Map.copyOf(novos);
        }
        long agora = System.currentTimeMillis();
        for (Map.Entry<UUID, Fala> e : FALAS.entrySet()) {
            if (e.getValue().aberta && agora - e.getValue().ultimo > SILENCIO_MS) {
                rabo(s.getPlayerList().getPlayer(e.getKey()), e.getValue());
            }
        }
    }

    /** O resto do eco, que sai do corpo de quem falou. Em grupo de voz, na telepatia ou calado por outro mod, nao toca. */
    private static void rabo(ServerPlayer p, Fala f) {
        VoicechatServerApi voz = api;
        synchronized (f) {
            f.aberta = false;
            if (p == null || voz == null || f.codificador == null || f.codificador.isClosed() || p.isSpectator()
                    || br.csmp.core.arauto.Telepatia.ligada(p.getUUID()) || br.csmp.core.fantasma.Fantasma.vanished(p)
                    || br.csmp.core.sculk.EstatuaSculk.preso(p.getUUID())) {
                return;
            }
            VoicechatConnection c = voz.getConnectionOf(p.getUUID());
            if (c == null || c.isInGroup()) {
                return;
            }
            EntityAudioChannel canal = voz.createEntityAudioChannel(UUID.randomUUID(), voz.fromEntity(p));
            if (canal == null) {
                return;
            }
            UUID eu = p.getUUID();
            canal.setDistance((float) voz.getBroadcastRange());
            canal.setFilter(o -> !o.getUuid().equals(eu));
            short[] nada = new short[AMOSTRAS];
            for (int q = 0; q < QUADROS_FINAIS; q++) {
                short[] quadro = f.efeito.passar(nada);
                for (int i = 0; i < AMOSTRAS; i++) {
                    quadro[i] = (short) (quadro[i] * (1.0F - (q * AMOSTRAS + i) / (float) (QUADROS_FINAIS * AMOSTRAS)));
                }
                canal.send(f.codificador.encode(quadro));
            }
            canal.flush();
        }
    }

    private static void fechar(Fala f) {
        synchronized (f) {
            if (f.decodificador != null) {
                f.decodificador.close();
            }
            if (f.codificador != null) {
                f.codificador.close();
            }
        }
    }

    public static void esquecer(UUID jogador) {
        Fala f = FALAS.remove(jogador);
        if (f != null) {
            fechar(f);
        }
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        FALAS.values().forEach(VozDeNivel::fechar);
        FALAS.clear();
        quem = Map.of();
        api = null;
    }
}
