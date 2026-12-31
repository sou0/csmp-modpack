package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.sculk.EstatuaSculk;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Nivel 4, Carniceiro: garras e mandibula de sculk. A garra perfura e a ferida atrapalha qualquer cura (piora a cada
 * perfuracao, ate tres); a mandibula morde um jogador com ate 2,5 coracoes, que vira estatua de sculk em segundos.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
final class Carniceiro {
    static final float VIDA_DA_PRESA = 5.0F;
    static final int RECARGA_PERFURAR = 20 * 3, RECARGA_MORDER = 20 * 20;
    private static final int ACERTA_PERFURAR = 8, ACERTA_MORDER = 10;
    private static final float DANO = 6.0F;
    private static final int FERIDA = 20 * 15;
    /** Quanto da cura ainda passa com uma, duas e tres perfuracoes. */
    private static final float[] CURA = {0.5F, 0.25F, 0.1F};

    private record Ferida(int vezes, long ate) {}

    private record Golpe(ServerPlayer quem, LivingEntity alvo, boolean mordida, long quando) {}

    private static final Map<UUID, Ferida> FERIDOS = new HashMap<>();
    private static final Map<UUID, Long> PERFURAR = new HashMap<>(), MORDER = new HashMap<>();
    private static final List<Golpe> GOLPES = new ArrayList<>();
    /** Quem golpeia com a mao esquerda na proxima vez: as garras se revezam. */
    private static final java.util.Set<UUID> ESQUERDA = new java.util.HashSet<>();

    private Carniceiro() {}

    static void limpar() {
        FERIDOS.clear();
        PERFURAR.clear();
        MORDER.clear();
        GOLPES.clear();
        ESQUERDA.clear();
    }

    private static long agora(ServerPlayer p) {
        return p.server.overworld().getGameTime();
    }

    static int faltaPerfurar(ServerPlayer p) {
        return (int) Math.max(0L, PERFURAR.getOrDefault(p.getUUID(), 0L) - agora(p));
    }

    static int faltaMorder(ServerPlayer p) {
        return (int) Math.max(0L, MORDER.getOrDefault(p.getUUID(), 0L) - agora(p));
    }

    /** Morde se o alvo ja esta no fim; senao, perfura. */
    static void garra(ServerPlayer p, LivingEntity alvo) {
        boolean morde = Formas.presa(alvo) && alvo.getHealth() <= VIDA_DA_PRESA && faltaMorder(p) == 0;
        if (!morde && faltaPerfurar(p) > 0) {
            return;
        }
        for (Golpe g : GOLPES) {
            if (g.quem == p) {
                return;
            }
        }
        // a recarga conta desde ja; se o golpe errar, a da mordida volta
        PERFURAR.put(p.getUUID(), agora(p) + RECARGA_PERFURAR);
        if (morde) {
            MORDER.put(p.getUUID(), agora(p) + RECARGA_MORDER);
        }
        GOLPES.add(new Golpe(p, alvo, morde, agora(p) + (morde ? ACERTA_MORDER : ACERTA_PERFURAR)));
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,
                new ArautoPayloads.Gesto(p.getId(), morde ? Gestos.MORDER : ESQUERDA.add(p.getUUID()) ? Gestos.PERFURAR
                        : ESQUERDA.remove(p.getUUID()) ? Gestos.PERFURAR_E : Gestos.PERFURAR));
        p.serverLevel().playSound(null, p.blockPosition(), morde ? SoundEvents.WARDEN_AGITATED : SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 1.2F, morde ? 1.3F : 0.6F);
        ArautoPayloads.enviar(p, new FormaPayloads.Estado(faltaPerfurar(p), faltaMorder(p), false));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        long agora = evento.getServer().overworld().getGameTime();
        if (!GOLPES.isEmpty()) {
            for (Golpe g : new ArrayList<>(GOLPES)) {
                if (agora >= g.quando) {
                    GOLPES.remove(g);
                    acertar(g);
                }
            }
        }
        if (!FERIDOS.isEmpty() && evento.getServer().getTickCount() % 10 == 0) {
            FERIDOS.values().removeIf(f -> f.ate < agora);
            for (ServerPlayer p : evento.getServer().getPlayerList().getPlayers()) {
                Ferida f = FERIDOS.get(p.getUUID());
                if (f != null && p.isAlive()) {
                    p.serverLevel().sendParticles(ParticleTypes.SCULK_CHARGE_POP, p.getX(), p.getY() + 1.1D, p.getZ(),
                            1 + f.vezes, 0.2D, 0.3D, 0.2D, 0.0D);
                }
            }
        }
    }

    private static void acertar(Golpe g) {
        ServerPlayer p = g.quem;
        LivingEntity a = g.alvo;
        boolean pega = !p.hasDisconnected() && Formas.livre(p) && Formas.forma(p) == Formas.CARNICEIRO && a.isAlive() && !a.isRemoved()
                && a.level() == p.level() && p.getEyePosition().distanceToSqr(a.getBoundingBox().getCenter()) < 36.0D;
        if (g.mordida) {
            if (!pega || !Formas.presa(a) || a.getHealth() > VIDA_DA_PRESA + 0.01F || !EstatuaSculk.comecar((ServerPlayer) a, false)) {
                MORDER.remove(p.getUUID());
                return;
            }
            ServerLevel m = p.serverLevel();
            m.playSound(null, a.blockPosition(), SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.PLAYERS, 1.6F, 0.6F);
            m.playSound(null, a.blockPosition(), SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 1.4F, 0.6F);
            m.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SCULK.defaultBlockState()), a.getX(), a.getY() + 1.4D,
                    a.getZ(), 40, 0.25D, 0.3D, 0.25D, 0.15D);
            NucleoEntity.sussurro((ServerPlayer) a, "A mordida endurece por dentro.");
            return;
        }
        if (!pega || !a.hurt(p.damageSources().playerAttack(p), DANO)) {
            return;
        }
        Ferida antes = FERIDOS.get(a.getUUID());
        long agora = agora(p);
        int vezes = antes == null || antes.ate < agora ? 1 : Math.min(CURA.length, antes.vezes + 1);
        FERIDOS.put(a.getUUID(), new Ferida(vezes, agora + FERIDA));
        ServerLevel m = p.serverLevel();
        m.playSound(null, a.blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.2F, 0.6F);
        m.playSound(null, a.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.5F);
        m.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()), a.getX(), a.getY(0.65D), a.getZ(),
                14, 0.2D, 0.25D, 0.2D, 0.08D);
        m.sendParticles(ParticleTypes.DAMAGE_INDICATOR, a.getX(), a.getY(0.6D), a.getZ(), 6, 0.2D, 0.2D, 0.2D, 0.1D);
        if (a instanceof ServerPlayer j) {
            NucleoEntity.sussurro(j, vezes == 1 ? "A ferida não quer fechar." : "A ferida está mais funda.");
        }
    }

    @SubscribeEvent
    public static void curar(LivingHealEvent evento) {
        if (FERIDOS.isEmpty() || !(evento.getEntity().level() instanceof ServerLevel m)) {
            return;
        }
        Ferida f = FERIDOS.get(evento.getEntity().getUUID());
        if (f != null && f.ate >= m.getServer().overworld().getGameTime()) {
            evento.setAmount(evento.getAmount() * CURA[f.vezes - 1]);
        }
    }

    @SubscribeEvent
    public static void morreu(LivingDeathEvent evento) {
        FERIDOS.remove(evento.getEntity().getUUID());
    }
}
