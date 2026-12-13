package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Quanto mais fundo, mais dificil: um monstro que aparece abaixo da altura 48 no Overworld nasce com mais vida e bate
 * mais forte, crescendo ate o fundo do mundo (-64: o dobro de vida e 60% a mais de dano). Chefes ficam como sao.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class ProfundezaPerigosa {
    private static final double COMECA = 48.0;
    private static final double FUNDO = -64.0;
    private static final double VIDA_NO_FUNDO = 1.0;
    private static final float DANO_NO_FUNDO = 0.6F;
    /** Quem ja tem tanta vida assim e chefe (Warden, Wither, chefes de mods). */
    private static final float VIDA_DE_CHEFE = 100.0F;

    private static final String MARCA = "csmp_profundeza";
    private static final ResourceLocation MOD_VIDA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "profundeza");

    private ProfundezaPerigosa() {}

    @SubscribeEvent
    public static void aoAparecer(EntityJoinLevelEvent evento) {
        // so quem acabou de nascer: os que estavam salvos no mundo ficam como estao
        if (evento.getLevel().isClientSide() || evento.loadedFromDisk()) return;
        if (evento.getLevel().dimension() != Level.OVERWORLD) return;
        if (!(evento.getEntity() instanceof Mob mob) || !(mob instanceof Enemy)) return;
        if (mob instanceof OwnableEntity invocado && invocado.getOwnerUUID() != null) return;
        if (mob.getPersistentData().contains(MARCA)) return;

        float fundura = (float) Mth.clamp((COMECA - mob.getY()) / (COMECA - FUNDO), 0.0, 1.0);
        AttributeInstance vida = mob.getAttribute(Attributes.MAX_HEALTH);
        if (fundura <= 0.0F || vida == null || mob.getMaxHealth() >= VIDA_DE_CHEFE) return;

        mob.getPersistentData().putFloat(MARCA, fundura);
        vida.addOrReplacePermanentModifier(new AttributeModifier(MOD_VIDA, VIDA_NO_FUNDO * fundura,
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        mob.setHealth(mob.getMaxHealth());
    }

    /** O dano e aumentado na hora do golpe, para valer tambem para flecha, explosao e magia. */
    @SubscribeEvent
    public static void aoBater(LivingIncomingDamageEvent evento) {
        if (evento.getSource().getEntity() instanceof Mob mob && mob.getPersistentData().contains(MARCA)) {
            evento.setAmount(evento.getAmount() * (1.0F + DANO_NO_FUNDO * mob.getPersistentData().getFloat(MARCA)));
        }
    }
}
