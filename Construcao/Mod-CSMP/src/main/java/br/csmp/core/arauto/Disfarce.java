package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Niveis 1 a 3: o Arauto esconde as marcas do sculk (pedido do lider, 27/12). Elas somem aos poucos e voltam sozinhas
 * quando o tempo acaba; a tecla de novo as traz antes. O tempo que falta aparece no quadro de poderes. So muda a
 * aparencia: o som que denuncia o nivel 3 e tudo o mais continuam.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
final class Disfarce {
    static final int NIVEL_MAXIMO = 3;
    static final int DURA = 20 * 60 * 5;
    static final int RECARGA = 20 * 60 * 2;
    private static final String CHAVE = "csmp_disfarce_pronto";
    /** Quem esta disfarcado e ate quando (tempo do mundo). */
    private static final Map<UUID, Long> ATE = new HashMap<>();

    private Disfarce() {}

    private static long agora(MinecraftServer s) {
        return s.overworld().getGameTime();
    }

    static void tecla(ServerPlayer p) {
        int nivel = Arauto.nivel(p);
        if (nivel == 0 || !p.isAlive() || p.isSpectator()) {
            return;
        }
        if (nivel > NIVEL_MAXIMO) {
            NucleoEntity.sussurro(p, "Não resta nada humano para mostrar.");
            return;
        }
        if (ATE.containsKey(p.getUUID())) {
            mostrar(p);
            return;
        }
        long falta = p.getPersistentData().getLong(CHAVE) - agora(p.server);
        if (falta > 0) {
            long s = (falta + 19) / 20;
            NucleoEntity.sussurro(p, "A pele ainda não obedece: " + (s >= 60 ? s / 60 + "min " : "") + s % 60 + "s.");
            return;
        }
        ATE.put(p.getUUID(), agora(p.server) + DURA);
        p.playNotifySound(SoundEvents.SCULK_BLOCK_BREAK, SoundSource.PLAYERS, 0.7F, 0.6F);
        NucleoEntity.sussurro(p, "As marcas afundam na pele.");
        enviarATodos(p.server);
        avisar(p);
    }

    /** As marcas voltam (tempo esgotado, tecla ou subida de nivel). */
    private static void mostrar(ServerPlayer p) {
        if (ATE.remove(p.getUUID()) == null) {
            return;
        }
        p.getPersistentData().putLong(CHAVE, agora(p.server) + RECARGA);
        p.playNotifySound(SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 0.8F, 0.7F);
        NucleoEntity.sussurro(p, "As marcas voltam.");
        enviarATodos(p.server);
        avisar(p);
    }

    private static ArautoPayloads.Disfarces lista() {
        return new ArautoPayloads.Disfarces(new ArrayList<>(ATE.keySet()));
    }

    private static void enviarATodos(MinecraftServer s) {
        for (ServerPlayer j : s.getPlayerList().getPlayers()) {
            ArautoPayloads.enviar(j, lista());
        }
    }

    /** O que o quadro deste Arauto mostra: disfarce e telepatia. */
    static void avisar(ServerPlayer p) {
        long agora = agora(p.server);
        ArautoPayloads.enviar(p, new ArautoPayloads.Oculto((int) Math.max(0L, ATE.getOrDefault(p.getUUID(), 0L) - agora),
                (int) Math.max(0L, Math.min(RECARGA, p.getPersistentData().getLong(CHAVE) - agora)),
                Telepatia.ligada(p.getUUID()), Telepatia.outros(p)));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        MinecraftServer s = evento.getServer();
        if (s.getTickCount() % 20 != 3) {
            return;
        }
        long agora = agora(s);
        List<ServerPlayer> voltam = new ArrayList<>();
        for (Iterator<Map.Entry<UUID, Long>> it = ATE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Long> e = it.next();
            ServerPlayer p = s.getPlayerList().getPlayer(e.getKey());
            int nivel = Arauto.nivel(p);
            if (p == null) {
                if (e.getValue() <= agora) {
                    it.remove();
                }
            } else if (nivel == 0) {
                it.remove();
                enviarATodos(s);
            } else if (e.getValue() <= agora || nivel > NIVEL_MAXIMO) {
                voltam.add(p);
            }
        }
        voltam.forEach(Disfarce::mostrar);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (Arauto.eh(p)) {
                avisar(p);
            }
        }
    }

    @SubscribeEvent
    public static void entrou(PlayerEvent.PlayerLoggedInEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p) {
            ArautoPayloads.enviar(p, lista());
        }
    }

    @SubscribeEvent
    public static void clonou(PlayerEvent.Clone evento) {
        long v = evento.getOriginal().getPersistentData().getLong(CHAVE);
        if (v > 0) {
            evento.getEntity().getPersistentData().putLong(CHAVE, v);
        }
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        ATE.clear();
    }
}
