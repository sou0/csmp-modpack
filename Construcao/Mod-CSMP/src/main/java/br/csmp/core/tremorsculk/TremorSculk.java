package br.csmp.core.tremorsculk;

import br.csmp.core.CsmpMod;
import br.csmp.core.sculk.SculkPayloads;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import tremor.hollow.HollowEvent;
import tremor.hollow.HollowManager;

/**
 * O lado do servidor do tema de sculk no tremor: quem esta sendo engolido ve o sculk fechar a tela, e o chao em
 * volta vira sculk. Cobre tambem a espera enquanto o tremor copia o terreno (num servidor lento leva quase um
 * minuto, e antes a pessoa ficava parada achando que tinha falhado).
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class TremorSculk {
    /** Engolidos pela animacao, antes de o evento do hollow existir: jogador -> ticks de folga. */
    private static final Map<UUID, Integer> ENGOLINDO = new HashMap<>();
    private static final Set<UUID> COM_TELA = new HashSet<>();

    private TremorSculk() {}

    /** Chamado pelo mixin quando o chao comeca a engolir. */
    public static void engolindo(ServerPlayer jogador, int ticks) {
        ENGOLINDO.put(jogador.getUUID(), ticks + 40);
        var nivel = jogador.serverLevel();
        PacketDistributor.sendToPlayersNear(nivel, null, jogador.getX(), jogador.getY(), jogador.getZ(), 96.0D,
                new SculkPayloads.Chao(jogador.getX(), jogador.getY() - 0.5D, jogador.getZ(), 9.0F, ticks + 100));
        nivel.playSound(null, jogador.blockPosition(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 1.4F, 0.6F);
        nivel.playSound(null, jogador.blockPosition(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 1.6F, 0.6F);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        if (!ModList.get().isLoaded("tremor")) {
            return;
        }
        Iterator<Map.Entry<UUID, Integer>> it = ENGOLINDO.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> e = it.next();
            if (e.getValue() <= 1) {
                it.remove();
            } else {
                e.setValue(e.getValue() - 1);
            }
        }
        for (ServerPlayer j : evento.getServer().getPlayerList().getPlayers()) {
            boolean quer = ENGOLINDO.containsKey(j.getUUID());
            HollowEvent ev = HollowManager.event(j);
            if (ev != null) {
                HollowEvent.Phase fase = ev.phase();
                if (fase == HollowEvent.Phase.COPYING || fase == HollowEvent.Phase.ENTERING) {
                    quer = true;
                    if (j.tickCount % 30 == 0) {
                        j.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 1.0F, 0.85F);
                    }
                } else {
                    // ja chegou (ou esta saindo): a tela abre
                    quer = false;
                    ENGOLINDO.remove(j.getUUID());
                }
            }
            if (quer && COM_TELA.add(j.getUUID())) {
                PacketDistributor.sendToPlayer(j, new SculkPayloads.Tela(true));
            } else if (!quer && COM_TELA.remove(j.getUUID())) {
                PacketDistributor.sendToPlayer(j, new SculkPayloads.Tela(false));
            }
        }
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        ENGOLINDO.clear();
        COM_TELA.clear();
    }

    @SubscribeEvent
    public static void saiu(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent evento) {
        ENGOLINDO.remove(evento.getEntity().getUUID());
        COM_TELA.remove(evento.getEntity().getUUID());
    }
}
