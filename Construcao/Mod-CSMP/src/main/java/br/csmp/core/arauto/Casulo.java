package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A crisalida: quando alguem vira Arauto ou sobe de nivel, o sculk o enrola dos pes a cabeca num casulo colado ao corpo,
 * como o de uma lagarta. La dentro ele muda; o casulo racha pela frente e ele sai no nivel novo. O nivel ja vale (e fica
 * salvo) desde o comeco: o que espera o casulo fechar e so a aparencia. Dentro dele ninguem anda nem se machuca.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
final class Casulo {
    static final int FECHA = 55;     // o casulo termina de fechar
    static final int TROCA = 100;    // a aparencia muda, la dentro
    static final int RACHA = 112;    // comeca a abrir
    static final int FIM = 146;

    private static final class Estado {
        int de;
        int para;
        int t;
    }

    private static final Map<UUID, Estado> VIVOS = new HashMap<>();

    private Casulo() {}

    /** Falso se nao da para fazer a animacao agora (morto, espectador): quem chamou mostra a transformacao simples. */
    static boolean comecar(ServerPlayer p, int de, int para) {
        if (!p.isAlive() || p.isSpectator() || p.hasDisconnected()) {
            return false;
        }
        Estado e = VIVOS.get(p.getUUID());
        if (e != null && e.t < TROCA) {
            e.para = para;   // subiu de novo antes de mudar: o mesmo casulo serve
            return true;
        }
        e = new Estado();
        e.de = de;
        e.para = para;
        VIVOS.put(p.getUUID(), e);
        p.stopRiding();
        p.stopUsingItem();
        MaoEntity.travar(p);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new ArautoPayloads.Casca(p.getId(), true));
        return true;
    }

    static boolean dentro(ServerPlayer p) {
        return VIVOS.containsKey(p.getUUID());
    }

    static void cancelar(ServerPlayer p) {
        if (VIVOS.remove(p.getUUID()) != null) {
            MaoEntity.soltar(p);
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new ArautoPayloads.Casca(p.getId(), false));
        }
    }

    /** O nivel que os outros veem: o antigo, ate o casulo esconder a mudanca. */
    static int visto(ServerPlayer p, int nivel) {
        Estado e = VIVOS.get(p.getUUID());
        return e != null && e.t < TROCA ? e.de : nivel;
    }

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        Iterator<Map.Entry<UUID, Estado>> it = VIVOS.entrySet().iterator();
        while (it.hasNext()) {
            var en = it.next();
            Estado e = en.getValue();
            ServerPlayer p = evento.getServer().getPlayerList().getPlayer(en.getKey());
            if (p == null) {
                it.remove();
                continue;
            }
            if (!p.isAlive() || p.isSpectator()) {
                it.remove();
                MaoEntity.soltar(p);
                Arauto.sincronizar(p.server);
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new ArautoPayloads.Casca(p.getId(), false));
                continue;
            }
            e.t++;
            passo(p, e);
            if (e.t >= FIM) {
                it.remove();
                MaoEntity.soltar(p);
            }
        }
    }

    private static void passo(ServerPlayer p, Estado e) {
        ServerLevel m = p.serverLevel();
        double x = p.getX(), y = p.getY(), z = p.getZ();
        int t = e.t;
        if (t < FECHA && t % 5 == 1) {
            m.playSound(null, x, y + 1.0D, z, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1.2F, 0.6F + t * 0.008F);
            double a = y + 2.0D * t / FECHA;
            m.sendParticles(ParticleTypes.SCULK_CHARGE_POP, x, a, z, 5, 0.35D, 0.1D, 0.35D, 0.01D);
        }
        if (t == FECHA) {
            m.playSound(null, x, y + 1.0D, z, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 1.6F, 0.5F);
        }
        // o coracao la dentro, cada vez mais depressa
        if (t > FECHA - 15 && t < RACHA && t % (t < 75 ? 14 : 8) == 0) {
            m.playSound(null, x, y + 1.0D, z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.8F, 0.6F + (t - FECHA) * 0.006F);
        }
        if (t == TROCA) {
            Arauto.sincronizar(p.server);
        }
        if (t == RACHA - 10 || t == RACHA - 4) {
            m.playSound(null, x, y + 1.0D, z, SoundEvents.SCULK_BLOCK_BREAK, SoundSource.PLAYERS, 1.6F, 0.5F);
        }
        if (t == RACHA) {
            m.playSound(null, x, y + 1.0D, z, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.PLAYERS, 1.8F, 0.6F);
            m.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SCULK.defaultBlockState()), x, y + 1.1D, z, 70,
                    0.35D, 0.7D, 0.35D, 0.12D);
            Arauto.transformar(p, e.para);
        }
    }

    /** Dentro do casulo nada machuca (o que mata por comando ou no vazio continua valendo). */
    @SubscribeEvent
    public static void aoFerir(LivingIncomingDamageEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p && VIVOS.containsKey(p.getUUID())
                && !evento.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoSair(PlayerEvent.PlayerLoggedOutEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p && VIVOS.remove(p.getUUID()) != null) {
            MaoEntity.soltar(p);
        }
    }
}
