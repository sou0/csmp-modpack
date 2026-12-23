package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.santuario.TremorPayload;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * O impacto da Pureza batendo no chao: clarao, terra dourada voando, a tela de quem esta perto treme e uma onda de luz
 * corre pelo chao empurrando todos para fora, sem dano. Usado pelo Bau da Pureza e por quem chega pelo teleporte.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class ImpactoPureza {
    private static final double EMPURRA = 7.0D;
    private static final double TREME = 28.0D;
    private static final int ONDA = 7;

    private static final class Onda {
        final ServerLevel nivel;
        final Vec3 p;
        int t;

        Onda(ServerLevel nivel, Vec3 p) {
            this.nivel = nivel;
            this.p = p;
        }
    }

    private static final List<Onda> ONDAS = new ArrayList<>();

    private ImpactoPureza() {}

    /** quemChega: nao e empurrado pelo proprio impacto (null se nao for uma pessoa chegando). */
    public static void bater(ServerLevel nivel, Vec3 p, UUID quemChega) {
        double x = p.x, y = p.y, z = p.z;
        nivel.sendParticles(ParticleTypes.FLASH, x, y + 0.6D, z, 1, 0, 0, 0, 0);
        nivel.sendParticles(ParticleTypes.EXPLOSION, x, y + 0.4D, z, 2, 0.4D, 0.1D, 0.4D, 0);
        nivel.sendParticles(ParticleTypes.END_ROD, x, y + 0.5D, z, 60, 0.3D, 0.3D, 0.3D, 0.22D);
        nivel.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, CsmpRegistro.TERRA_DOURADA.get().defaultBlockState()),
                x, y + 0.2D, z, 90, 1.2D, 0.1D, 1.2D, 0.35D);
        tocar(nivel, p, SoundEvents.LIGHTNING_BOLT_IMPACT, 2.0F, 0.8F);
        tocar(nivel, p, SoundEvents.MACE_SMASH_GROUND_HEAVY, 2.0F, 0.7F);
        tocar(nivel, p, SoundEvents.BELL_BLOCK, 2.5F, 0.7F);
        for (ServerPlayer j : nivel.players()) {
            double longe = Math.sqrt(j.distanceToSqr(x, y, z));
            if (longe > TREME || j.isSpectator()) continue;
            float perto = (float) (1.0D - longe / TREME);
            PacketDistributor.sendToPlayer(j, new TremorPayload(14 + (int) (12 * perto), 0.6F + 2.6F * perto));
            if (longe > EMPURRA || j.getAbilities().flying || j.getUUID().equals(quemChega) || TeleportePureza.viajando(j)) continue;
            Vec3 fora = j.position().subtract(x, y, z).multiply(1, 0, 1);
            fora = fora.lengthSqr() < 1.0E-4D ? new Vec3(1, 0, 0) : fora.normalize();
            double v = 1.1D * (1.0D - longe / EMPURRA) + 0.25D;
            j.push(fora.x * v, 0.25D + 0.2D * v, fora.z * v);
            j.hurtMarked = true;
        }
        ONDAS.add(new Onda(nivel, p));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        for (Iterator<Onda> it = ONDAS.iterator(); it.hasNext(); ) {
            Onda o = it.next();
            if (o.nivel.getServer() != evento.getServer() || o.t > ONDA) {
                it.remove();
                continue;
            }
            double raio = 1.0D + o.t++;
            int pontos = (int) (raio * 7);
            for (int i = 0; i < pontos; i++) {
                double a = Math.PI * 2.0D * i / pontos;
                o.nivel.sendParticles(i % 3 == 0 ? ParticleTypes.END_ROD : ParticleTypes.WAX_ON, o.p.x + Math.cos(a) * raio,
                        o.p.y + 0.15D, o.p.z + Math.sin(a) * raio, 1, 0.05D, 0.05D, 0.05D, 0.02D);
            }
        }
    }

    private static void tocar(ServerLevel nivel, Vec3 p, SoundEvent som, float volume, float tom) {
        nivel.playSound(null, p.x, p.y, p.z, som, SoundSource.BLOCKS, volume, tom);
    }
}
