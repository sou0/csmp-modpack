package br.csmp.core.tremorsculk;

import br.csmp.core.CsmpMod;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/**
 * No Youer o ticket do Tremor nao deixa os chunks prontos, e a cratera desistia sem cavar nada ("its chunks did not
 * load"). Enquanto ela trabalha, os chunks dela ficam forcados; so soltamos os que nos mesmos forcamos.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class ChunksDoTremor {
    private record Presos(ServerLevel nivel, long[] chunks) {}

    private static final Map<Object, Presos> FORCADOS = new IdentityHashMap<>();

    private ChunksDoTremor() {}

    public static void forcar(Object dono, ServerLevel nivel, int minX, int minZ, int maxX, int maxZ) {
        if (FORCADOS.containsKey(dono)) {
            return;
        }
        var novos = new it.unimi.dsi.fastutil.longs.LongArrayList();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (nivel.setChunkForced(x, z, true)) {
                    novos.add(ChunkPos.asLong(x, z));
                }
            }
        }
        FORCADOS.put(dono, new Presos(nivel, novos.toLongArray()));
    }

    public static void soltar(Object dono) {
        Presos p = FORCADOS.remove(dono);
        if (p != null) {
            for (long c : p.chunks) {
                p.nivel.setChunkForced(ChunkPos.getX(c), ChunkPos.getZ(c), false);
            }
        }
    }

    @SubscribeEvent
    public static void parando(ServerStoppingEvent evento) {
        for (Object dono : FORCADOS.keySet().toArray()) {
            soltar(dono);
        }
    }
}
