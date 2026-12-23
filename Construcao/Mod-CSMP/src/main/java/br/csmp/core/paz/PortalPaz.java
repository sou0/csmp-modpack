package br.csmp.core.paz;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.mundo.TeleporteSculk;
import br.csmp.core.pureza.PurezaPayloads;
import br.csmp.core.pureza.TeleportePureza;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Entrar e sair da Paz sem a staff: encostar no portal da o clarao da Pureza e leva. Quem acabou de chegar em cima de
 * um portal precisa sair de perto dele antes de poder passar de novo, senao ficaria indo e voltando.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
final class PortalPaz {
    /** Do clarao comecar ate a troca de lugar: a tela ja esta toda branca. */
    private static final int ESPERA = 8;
    private static final int LONGE = 15;
    /** O portal de saida, em frente a entrada trancada do saguao, atras de quem chega. */
    private static final Vec3 SAIDA = new Vec3(0.5D, Paz.F, 39.4D);

    private static final Map<UUID, Integer> PASSANDO = new HashMap<>();
    private static final Map<UUID, Integer> ENCOSTOU = new HashMap<>();

    private PortalPaz() {}

    static void encostou(ServerPlayer j) {
        int agora = j.server.getTickCount();
        Integer antes = ENCOSTOU.put(j.getUUID(), Math.max(agora, ENCOSTOU.getOrDefault(j.getUUID(), Integer.MIN_VALUE)));
        if (antes != null && agora - antes < LONGE || PASSANDO.containsKey(j.getUUID()) || !j.isAlive() || j.isSpectator()
                || TeleportePureza.viajando(j) || TeleporteSculk.viajando(j)) {
            return;
        }
        PASSANDO.put(j.getUUID(), agora + ESPERA);
        PacketDistributor.sendToPlayer(j, new PurezaPayloads.Clarao(34));
        luz(j);
    }

    private static void luz(ServerPlayer j) {
        ServerLevel nivel = j.serverLevel();
        nivel.sendParticles(ParticleTypes.END_ROD, j.getX(), j.getY() + 1.0D, j.getZ(), 30, 0.3D, 0.8D, 0.3D, 0.1D);
        nivel.playSound(null, j.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0F, 1.4F);
        nivel.playSound(null, j.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.4F, 0.8F);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        MinecraftServer servidor = evento.getServer();
        int agora = servidor.getTickCount();
        for (Iterator<Map.Entry<UUID, Integer>> it = PASSANDO.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (agora < e.getValue()) {
                continue;
            }
            it.remove();
            ServerPlayer j = servidor.getPlayerList().getPlayer(e.getKey());
            if (j == null || !j.isAlive()) {
                continue;
            }
            j.stopRiding();
            ServerPaz.passar(j);
            // tempo para o lugar carregar; enquanto encostar no portal, a conta recomeca
            ENCOSTOU.put(j.getUUID(), agora + 40);
            luz(j);
        }
        if (agora % 200 == 0) {
            ENCOSTOU.values().removeIf(t -> agora - t > 200);
        }
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        PASSANDO.clear();
        ENCOSTOU.clear();
    }

    private static PortalPazEntity por(ServerLevel nivel, Vec3 p, float giro) {
        PortalPazEntity portal = CsmpRegistro.PORTAL_PAZ.get().create(nivel);
        if (portal == null) {
            return null;
        }
        portal.moveTo(p.x, p.y, p.z, giro, 0.0F);
        nivel.addFreshEntity(portal);
        return portal;
    }

    /** Dois passos a frente do administrador, virado para ele. */
    static boolean criar(ServerPlayer j) {
        float giro = Math.round(j.getYRot() / 90.0F) * 90.0F;
        double r = giro * Mth.DEG_TO_RAD;
        PortalPazEntity portal = por(j.serverLevel(), j.position().add(-Math.sin(r) * 2.5D, 0.0D, Math.cos(r) * 2.5D), giro + 180.0F);
        if (portal == null) {
            return false;
        }
        j.serverLevel().playSound(null, portal.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.4F, 1.3F);
        j.serverLevel().sendParticles(ParticleTypes.END_ROD, portal.getX(), portal.getY() + 1.5D, portal.getZ(), 50, 0.6D, 1.0D, 0.6D, 0.08D);
        return true;
    }

    /** Tira o portal mais perto (ate 8 blocos). */
    static boolean remover(ServerPlayer j) {
        PortalPazEntity perto = null;
        for (PortalPazEntity p : j.serverLevel().getEntitiesOfClass(PortalPazEntity.class, j.getBoundingBox().inflate(8.0D))) {
            if (perto == null || p.distanceToSqr(j) < perto.distanceToSqr(j)) {
                perto = p;
            }
        }
        if (perto == null) {
            return false;
        }
        perto.discard();
        return true;
    }

    /** Dentro da Paz ha sempre um, e um so, portal de saida. */
    static void conferirSaida(ServerLevel paz) {
        if (!paz.areEntitiesLoaded(ChunkPos.asLong(net.minecraft.core.BlockPos.containing(SAIDA)))) {
            return;
        }
        List<PortalPazEntity> l = paz.getEntitiesOfClass(PortalPazEntity.class, new AABB(SAIDA, SAIDA).inflate(3.0D));
        if (l.isEmpty()) {
            por(paz, SAIDA, 180.0F);
        }
        for (int i = 1; i < l.size(); i++) {
            l.get(i).discard();
        }
    }
}
