package br.csmp.core.bau;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.pureza.TeleportePureza;
import br.csmp.core.santuario.TremorPayload;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A chegada do Bau da Pureza, no mesmo jeito do teleporte da Pureza: o chao vira terra dourada, o feixe desce do ceu e
 * o bau despenca por ele. No impacto a tela de quem esta perto treme e uma onda de luz empurra todos para fora (sem
 * dano). O chao dourado fica anotado no bau e volta ao que era quando ele se esvazia.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
final class RitualPureza {
    /** Ticks entre concluir e o bau bater no chao. */
    static final int IMPACTO = 52;
    private static final int FEIXE = 16;          // o feixe leva 16 ticks para chegar ao chao
    private static final int FIM = 100;
    private static final int RAIO = 3;
    private static final double EMPURRA = 7.0D;
    private static final double TREME = 28.0D;

    private static final List<Ritual> ATIVOS = new ArrayList<>();

    private RitualPureza() {}

    private static final class Ritual {
        final ServerLevel nivel;
        final BlockPos bau;
        final List<BlockPos> chao = new ArrayList<>();
        int tempo;
        int proximo;

        Ritual(ServerLevel nivel, BlockPos bau) {
            this.nivel = nivel;
            this.bau = bau;
            BlockPos base = bau.below();
            for (int dx = -RAIO; dx <= RAIO; dx++) {
                for (int dz = -RAIO; dz <= RAIO; dz++) {
                    if (Math.sqrt(dx * dx + dz * dz) > RAIO + 0.3D) continue;
                    for (int dy = 1; dy >= -2; dy--) {
                        BlockPos p = base.offset(dx, dy, dz);
                        if (p.equals(bau)) continue;
                        BlockState estado = nivel.getBlockState(p);
                        if (!estado.isFaceSturdy(nivel, p, Direction.UP)) continue;
                        // so terra, pedra e grama; o que foi construido fica como esta
                        if (estado.is(BlockTags.SCULK_REPLACEABLE) && nivel.getBlockEntity(p) == null) chao.add(p);
                        break;
                    }
                }
            }
            chao.sort(Comparator.comparingDouble(p -> p.distSqr(base)));
        }
    }

    static void comecar(ServerLevel nivel, BlockPos bau) {
        ATIVOS.add(new Ritual(nivel, bau.immutable()));
        tocar(nivel, bau, SoundEvents.BEACON_ACTIVATE, 1.4F, 1.3F);
        tocar(nivel, bau, SoundEvents.BELL_RESONATE, 1.6F, 1.2F);
    }

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        for (Iterator<Ritual> it = ATIVOS.iterator(); it.hasNext(); ) {
            Ritual r = it.next();
            if (r.nivel.getServer() != evento.getServer() || !(r.nivel.getBlockEntity(r.bau) instanceof BauSculkBE dono)) {
                it.remove();
                continue;
            }
            passo(r, dono);
            if (++r.tempo > FIM) it.remove();
        }
    }

    private static void passo(Ritual r, BauSculkBE dono) {
        ServerLevel nivel = r.nivel;
        int t = r.tempo;
        double x = r.bau.getX() + 0.5D;
        double y = r.bau.getY();
        double z = r.bau.getZ() + 0.5D;
        // o chao doura do meio para fora, antes de o feixe chegar
        int ate = Math.min(r.chao.size(), (int) Math.ceil(r.chao.size() * (t + 1) / 30.0D));
        while (r.proximo < ate) {
            BlockPos p = r.chao.get(r.proximo++);
            dono.trocar(nivel, p, CsmpRegistro.TERRA_DOURADA.get().defaultBlockState());
            nivel.sendParticles(ParticleTypes.WAX_ON, p.getX() + 0.5D, p.getY() + 1.1D, p.getZ() + 0.5D, 3, 0.35D, 0.05D,
                    0.35D, 0.1D);
        }
        if (t < IMPACTO && t % 8 == 0) {
            tocar(nivel, r.bau, SoundEvents.AMETHYST_BLOCK_CHIME, 1.6F, 0.6F + t / 60.0F);
        }
        if (t == FEIXE) {
            TeleportePureza.feixe(nivel, new Vec3(x, y, z), IMPACTO - FEIXE + 40);
            tocar(nivel, r.bau, SoundEvents.BEACON_POWER_SELECT, 2.0F, 0.8F);
            tocar(nivel, r.bau, SoundEvents.TRIDENT_THUNDER.value(), 0.7F, 1.7F);
        }
        if (t == IMPACTO - 14) {
            tocar(nivel, r.bau, SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.4F, 0.6F);
        }
        if (t == IMPACTO) {
            impacto(nivel, r.bau, x, y, z);
        }
        // a onda corre pelo chao
        int onda = t - IMPACTO;
        if (onda >= 0 && onda <= 7) {
            double raio = 1.0D + onda;
            int pontos = (int) (raio * 7);
            for (int i = 0; i < pontos; i++) {
                double a = Math.PI * 2.0D * i / pontos;
                nivel.sendParticles(i % 3 == 0 ? ParticleTypes.END_ROD : ParticleTypes.WAX_ON, x + Math.cos(a) * raio, y + 0.15D,
                        z + Math.sin(a) * raio, 1, 0.05D, 0.05D, 0.05D, 0.02D);
            }
        }
    }

    private static void impacto(ServerLevel nivel, BlockPos bau, double x, double y, double z) {
        nivel.sendParticles(ParticleTypes.FLASH, x, y + 0.6D, z, 1, 0, 0, 0, 0);
        nivel.sendParticles(ParticleTypes.EXPLOSION, x, y + 0.4D, z, 2, 0.4D, 0.1D, 0.4D, 0);
        nivel.sendParticles(ParticleTypes.END_ROD, x, y + 0.5D, z, 60, 0.3D, 0.3D, 0.3D, 0.22D);
        nivel.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, CsmpRegistro.TERRA_DOURADA.get().defaultBlockState()),
                x, y + 0.2D, z, 90, 1.2D, 0.1D, 1.2D, 0.35D);
        tocar(nivel, bau, SoundEvents.LIGHTNING_BOLT_IMPACT, 2.0F, 0.8F);
        tocar(nivel, bau, SoundEvents.MACE_SMASH_GROUND_HEAVY, 2.0F, 0.7F);
        tocar(nivel, bau, SoundEvents.BELL_BLOCK, 2.5F, 0.7F);
        for (ServerPlayer p : nivel.players()) {
            double longe = Math.sqrt(p.distanceToSqr(x, y, z));
            if (longe > TREME || p.isSpectator()) continue;
            float perto = (float) (1.0D - longe / TREME);
            PacketDistributor.sendToPlayer(p, new TremorPayload(14 + (int) (12 * perto), 0.6F + 2.6F * perto));
            if (longe > EMPURRA || p.getAbilities().flying) continue;
            Vec3 fora = p.position().subtract(x, y, z).multiply(1, 0, 1);
            fora = fora.lengthSqr() < 1.0E-4D ? new Vec3(1, 0, 0) : fora.normalize();
            double v = 1.1D * (1.0D - longe / EMPURRA) + 0.25D;
            p.push(fora.x * v, 0.25D + 0.2D * v, fora.z * v);
            p.hurtMarked = true;
        }
    }

    private static void tocar(ServerLevel nivel, BlockPos pos, SoundEvent som, float volume, float tom) {
        nivel.playSound(null, pos, som, SoundSource.BLOCKS, volume, tom);
    }
}
