package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * O sculk ignora os Arautos. Criatura nova de sculk: basta por na tag csmp:sculk_ignora_arautos
 * (data/csmp/tags/entity_type). O Tremor nao e um mob comum, entao usa este arquivo pelos mixins Tremor*ArautoMixin.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class SculkAmigo {
    private static final TagKey<EntityType<?>> CRIATURAS = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "sculk_ignora_arautos"));

    private SculkAmigo() {}

    /** Uma das criaturas de sculk da lista. */
    public static boolean criatura(Entity e) {
        return e.getType().is(CRIATURAS) || e.getType().is(br.csmp.core.sanidade.ServerSanidade.SCULK_FORTE)
                || e.getType().is(br.csmp.core.sanidade.ServerSanidade.SCULK_FRACO);
    }

    public static boolean ignora(Entity e) {
        return e instanceof Player p && Arauto.eh(p);
    }

    /** O barulho e de um Arauto: ele mesmo, a montaria em que esta, ou o que ele atirou. */
    public static boolean barulhoDeArauto(Entity causa) {
        if (causa == null) {
            return false;
        }
        if (ignora(causa) || causa instanceof TraceableEntity t && ignora(t.getOwner())) {
            return true;
        }
        for (Entity quem : causa.getRootVehicle().getIndirectPassengers()) {
            if (ignora(quem)) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void aoMirar(LivingChangeTargetEvent evento) {
        if (ignora(evento.getNewAboutToBeSetTarget()) && evento.getEntity().getType().is(CRIATURAS)
                && !(evento.getEntity() instanceof TamableAnimal bicho && bicho.isTame())) {
            evento.setCanceled(true);
        }
    }

    /** Garantia: nem a batida do Tremor nem a mordida dos filhotes machucam um Arauto. */
    @SubscribeEvent
    public static void aoMachucar(LivingIncomingDamageEvent evento) {
        if (ignora(evento.getEntity()) && evento.getSource().typeHolder().unwrapKey().map(k ->
                k.location().getNamespace().equals("tremor")
                        && (k.location().getPath().equals("tremor") || k.location().getPath().equals("mini_bite"))).orElse(false)) {
            evento.setCanceled(true);
        }
    }
}
