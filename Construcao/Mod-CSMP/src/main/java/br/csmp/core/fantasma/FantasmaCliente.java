package br.csmp.core.fantasma;

import br.csmp.core.CsmpMod;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/** Quem este jogo nao deve desenhar: esta aqui (som, voz e instrumento saem dele), mas nao aparece. */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class FantasmaCliente {
    private FantasmaCliente() {}

    private static final Set<UUID> ESCONDIDOS = ConcurrentHashMap.newKeySet();

    static void receber(FantasmaPayload recado) {
        if (recado.escondido()) {
            ESCONDIDOS.add(recado.quem());
        } else {
            ESCONDIDOS.remove(recado.quem());
        }
    }

    public static boolean escondido(Entity entidade) {
        return !ESCONDIDOS.isEmpty() && entidade instanceof Player && entidade.level().isClientSide
                && ESCONDIDOS.contains(entidade.getUUID());
    }

    public static boolean escondido(UUID quem) {
        return ESCONDIDOS.contains(quem);
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        ESCONDIDOS.clear();
    }
}
