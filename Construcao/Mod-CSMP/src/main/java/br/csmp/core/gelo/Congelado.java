package br.csmp.core.gelo;

import br.csmp.core.CsmpMod;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Quem leva o sopro do Cristal de Gelo ate congelar de vez fica preso no gelo por uns segundos: nao anda, nao pula e
 * nao voa. O gelo e so desenho no cliente ({@link GeloCamada}: uma casca no formato do proprio mob); o servidor avisa
 * quem esta vendo. Nada fica salvo no mundo: os modificadores de atributo sao transitorios.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Congelado {
    private static final ResourceLocation PRESO = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "congelado");
    /**
     * Depois de descongelar, um tempo sem poder congelar de novo: 8 segundos (da para fugir ou revidar), ou so 2 se o
     * gelo foi feito num bioma de gelo.
     */
    private static final int FOLGA = 160;
    private static final int FOLGA_BIOMA_DE_GELO = 40;

    private record Gelo(ServerLevel nivel, UUID alvo, long fim, boolean forte) {}

    private static final Map<UUID, Gelo> PRESOS = new HashMap<>();
    /** Quem acabou de descongelar -> tick em que pode congelar de novo. */
    private static final Map<UUID, Long> SOLTOS = new HashMap<>();

    private Congelado() {}

    public static boolean preso(LivingEntity alvo) {
        return PRESOS.containsKey(alvo.getUUID());
    }

    /** Prende o alvo no gelo por {@code ticks}. {@code forte}: feito num bioma de gelo. Se ja estiver preso, so estica o tempo. */
    public static void congelar(ServerLevel nivel, LivingEntity alvo, int ticks, boolean forte) {
        long agora = nivel.getGameTime();
        Gelo atual = PRESOS.get(alvo.getUUID());
        if (atual != null) {
            if (atual.fim() < agora + ticks) {
                PRESOS.put(alvo.getUUID(), new Gelo(nivel, alvo.getUUID(), agora + ticks, forte));
                avisar(alvo, ticks);
            }
            return;
        }
        Long solto = SOLTOS.get(alvo.getUUID());
        if (solto != null && agora < solto) return;

        PRESOS.put(alvo.getUUID(), new Gelo(nivel, alvo.getUUID(), agora + ticks, forte));
        prender(alvo, true);
        if (alvo instanceof Mob mob) mob.getNavigation().stop();
        alvo.setDeltaMovement(0, Math.min(0, alvo.getDeltaMovement().y), 0);
        alvo.hurtMarked = true;
        avisar(alvo, ticks);

        nivel.playSound(null, alvo.getX(), alvo.getY(), alvo.getZ(), SoundEvents.GLASS_PLACE, SoundSource.PLAYERS, 1.0F, 0.7F);
        nivel.playSound(null, alvo.getX(), alvo.getY(), alvo.getZ(), SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 1.0F, 0.8F);
        particulas(nivel, ParticleTypes.SNOWFLAKE, alvo, 24, 0.05);
    }

    /** Conta para quem esta vendo o alvo (e para ele mesmo, se for jogador) que o gelo apareceu ou quebrou. */
    private static void avisar(LivingEntity alvo, int ticks) {
        // so para quem tem o pacote: um jogo sem ele (versao antiga) derrubava o servidor inteiro
        if (!(alvo.level() instanceof net.minecraft.server.level.ServerLevel nivel)) return;
        GeloPayload aviso = new GeloPayload(alvo.getId(), ticks);
        for (net.minecraft.server.level.ServerPlayer j : nivel.players()) {
            if ((j == alvo || j.distanceToSqr(alvo) < 160 * 160)
                    && j.connection != null && j.connection.hasChannel(GeloPayload.TYPE)) {
                PacketDistributor.sendToPlayer(j, aviso);
            }
        }
    }

    /** Velocidade, pulo e voo zerados enquanto estiver preso (modificadores transitorios: nao ficam salvos). */
    private static void prender(LivingEntity alvo, boolean preso) {
        for (Holder<Attribute> atributo : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH, Attributes.FLYING_SPEED)) {
            AttributeInstance a = alvo.getAttribute(atributo);
            if (a == null) continue;
            a.removeModifier(PRESO);
            if (preso) a.addTransientModifier(new AttributeModifier(PRESO, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void soltar(Gelo g, LivingEntity alvo, boolean quebrou) {
        SOLTOS.put(g.alvo(), g.nivel().getGameTime() + (g.forte() ? FOLGA_BIOMA_DE_GELO : FOLGA));
        if (alvo == null) return;
        prender(alvo, false);
        if (!g.forte()) alvo.setTicksFrozen(0);   // sai sem frio acumulado: nao continua levando dano de congelamento
        avisar(alvo, 0);
        if (quebrou) {
            g.nivel().playSound(null, alvo.getX(), alvo.getY(), alvo.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 1.0F);
            particulas(g.nivel(), new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), alvo, 30, 0.1);
        }
    }

    /** Partículas que aparecem mesmo para quem joga com partículas no mínimo. */
    static void particulas(ServerLevel nivel, ParticleOptions p, LivingEntity alvo, int n, double forca) {
        CristalDeGeloItem.mostrar(nivel, p, alvo.getX(), alvo.getY() + alvo.getBbHeight() * 0.5, alvo.getZ(), n,
                alvo.getBbWidth() * 0.4, alvo.getBbHeight() * 0.35, alvo.getBbWidth() * 0.4, forca);
    }

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        if (PRESOS.isEmpty()) {
            if (!SOLTOS.isEmpty() && evento.getServer().getTickCount() % 200 == 0) {
                long agora = evento.getServer().overworld().getGameTime();
                SOLTOS.values().removeIf(fim -> agora >= fim);
            }
            return;
        }
        for (Iterator<Gelo> it = PRESOS.values().iterator(); it.hasNext(); ) {
            Gelo g = it.next();
            Entity e = g.nivel().getServer() == evento.getServer() ? g.nivel().getEntity(g.alvo()) : null;
            LivingEntity alvo = e instanceof LivingEntity v && v.isAlive() && v.level() == g.nivel() ? v : null;
            if (alvo == null || g.nivel().getGameTime() >= g.fim()
                    || (alvo instanceof ServerPlayer j && (j.isCreative() || j.isSpectator()))) {
                it.remove();
                soltar(g, alvo, alvo != null);
                continue;
            }
            alvo.setTicksFrozen(Math.max(alvo.getTicksFrozen(), alvo.getTicksRequiredToFreeze()));
            if (alvo instanceof Mob mob) mob.getNavigation().stop();
        }
    }
}
