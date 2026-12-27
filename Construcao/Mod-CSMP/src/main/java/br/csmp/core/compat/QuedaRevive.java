package br.csmp.core.compat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;

/**
 * O mod de reviver (Ragdollified Player Revive) derruba em vez de matar. Quando o caido desiste ou o tempo acaba, a
 * morte vem como "genericKill", sem autor. Por isso guardamos quem derrubou, no momento da queda.
 */
public final class QuedaRevive {
    /** caido -> jogador que derrubou */
    private static final Map<UUID, UUID> DERRUBADOS = new ConcurrentHashMap<>();

    /** DownedManager.blocksHeal: verdadeiro para quem esta caido, esperando ser levantado. Nulo sem o mod. */
    private static final java.lang.reflect.Method CAIDO = achar();

    private QuedaRevive() {}

    private static java.lang.reflect.Method achar() {
        try {
            return Class.forName("com.raiiiden.ragdollifiedpr.DownedManager")
                    .getMethod("blocksHeal", net.minecraft.world.entity.LivingEntity.class);
        } catch (ReflectiveOperationException | LinkageError semMod) {
            return null;
        }
    }

    /** Esta caido no chao (o mod de reviver derruba em vez de matar)? */
    public static boolean caido(Player jogador) {
        try {
            return CAIDO != null && Boolean.TRUE.equals(CAIDO.invoke(null, jogador));
        } catch (ReflectiveOperationException erro) {
            return false;
        }
    }

    public static void derrubado(ServerPlayer caido, DamageSource causa) {
        Player autor = null;
        if (causa.getEntity() instanceof Player p && p != caido) {
            autor = p;
        } else if (caido.getKillCredit() instanceof Player p && p != caido) {
            autor = p;
        }
        if (autor == null) {
            DERRUBADOS.remove(caido.getUUID());
        } else {
            DERRUBADOS.put(caido.getUUID(), autor.getUUID());
        }
        br.csmp.core.arauto.ArenaSculk.derrubado(caido, autor);
    }

    public static void reerguido(ServerPlayer caido) {
        DERRUBADOS.remove(caido.getUUID());
    }

    /** Quem derrubou este jogador (ou null), esquecendo o registro: usar so quando a morte for de verdade. */
    public static UUID consumir(ServerPlayer morto) {
        return DERRUBADOS.remove(morto.getUUID());
    }
}
