package br.csmp.core.compat;

import br.csmp.core.CsmpMod;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;

/** Pedido do lider: nenhum nick aparece em cima dos jogadores, em nenhuma versao do pack. */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class SemNicks {
    private SemNicks() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void nome(RenderNameTagEvent evento) {
        if (evento.getEntity() instanceof Player) {
            evento.setCanRender(TriState.FALSE);
        }
    }
}
