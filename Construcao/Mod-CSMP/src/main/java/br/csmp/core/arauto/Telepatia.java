package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A telepatia dos Arautos (pedido do lider, 28/12): com ela ligada, a voz vai so para os outros Arautos, onde estiverem,
 * com o mesmo som da Voz da Pureza. Quem esta ao lado nao ouve nada. Os operadores ouvem todas (pedido do lider, 29/12).
 * O envio e feito pela RedeDeRadio.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Telepatia {
    private static final Set<UUID> LIGADA = ConcurrentHashMap.newKeySet();
    /** Os Arautos e os operadores no jogo (montado no tick; a linha de voz so le). */
    private static volatile Set<UUID> ouvintes = Set.of();

    private Telepatia() {}

    static void tecla(ServerPlayer p) {
        if (!Arauto.eh(p) || p.isSpectator()) {
            return;
        }
        if (LIGADA.remove(p.getUUID())) {
            NucleoEntity.sussurro(p, "Sua voz volta para a boca.");
        } else {
            LIGADA.add(p.getUUID());
            int n = outros(p);
            NucleoEntity.sussurro(p, n == 0 ? "Você chama pelo sculk. Ninguém responde."
                    : "Só os Arautos ouvem você (" + n + ").");
        }
        Disfarce.avisar(p);
    }

    static int outros(ServerPlayer p) {
        int n = 0;
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) {
            if (o != p && Arauto.eh(o)) {
                n++;
            }
        }
        return n;
    }

    public static boolean ligada(UUID id) {
        return LIGADA.contains(id);
    }

    public static Set<UUID> ouvintes() {
        return ouvintes;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        if (evento.getServer().getTickCount() % 10 != 0) {
            return;
        }
        Set<UUID> agora = new HashSet<>();
        Set<UUID> ouvem = new HashSet<>();
        for (ServerPlayer p : evento.getServer().getPlayerList().getPlayers()) {
            if (Arauto.eh(p)) {
                agora.add(p.getUUID());
                ouvem.add(p.getUUID());
            } else if (p.hasPermissions(2)) {
                ouvem.add(p.getUUID());
            }
        }
        LIGADA.retainAll(agora);
        ouvintes = Set.copyOf(ouvem);
    }

    @SubscribeEvent
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        LIGADA.remove(evento.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        LIGADA.clear();
        ouvintes = Set.of();
    }
}
