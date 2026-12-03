package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.MobSpawnType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;

/**
 * Os mobs dos mods do Ars Nouveau nao nascem sozinhos no mundo (nem na geracao dos chunks, nem em estruturas, nem por
 * spawner/patrulha). Continuam existindo quando vem de magia, ovo, item ou comando. Os spawns naturais tambem sao
 * tirados pelos biome modifiers do nosso datapack; isto aqui pega o que eles registram por codigo.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class ArsSemSpawn {
    private static final Set<String> MODS = Set.of("ars_nouveau", "ars_additions", "ars_elemental", "ars_elemancy",
            "ars_caelum", "ars_controle", "ars_creo", "ars_ocultas", "ars_zero", "not_enough_glyphs");
    private static final Set<MobSpawnType> SOZINHO = Set.of(MobSpawnType.NATURAL, MobSpawnType.CHUNK_GENERATION,
            MobSpawnType.STRUCTURE, MobSpawnType.SPAWNER, MobSpawnType.PATROL, MobSpawnType.REINFORCEMENT, MobSpawnType.JOCKEY);

    private ArsSemSpawn() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoNascer(FinalizeSpawnEvent evento) {
        if (SOZINHO.contains(evento.getSpawnType())
                && MODS.contains(BuiltInRegistries.ENTITY_TYPE.getKey(evento.getEntity().getType()).getNamespace())) {
            evento.setSpawnCancelled(true);
        }
    }
}
