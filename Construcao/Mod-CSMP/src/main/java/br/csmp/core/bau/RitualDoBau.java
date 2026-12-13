package br.csmp.core.bau;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SculkChargeParticleOptions;
import net.minecraft.core.particles.ShriekParticleOption;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * O que se ve quando o bau nasce: o sculk se espalha em volta, as almas descem em espiral, um estouro, e o bau sobe
 * do chao. So enfeite: os itens ja estao guardados no bloco desde o primeiro instante.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class RitualDoBau {
    /** Ticks entre concluir e o bau aparecer. */
    static final int NASCIMENTO = 45;
    private static final int FIM = 90;
    private static final int ALCANCE = 7;

    private static final List<Ritual> ATIVOS = new ArrayList<>();

    private RitualDoBau() {}

    private static final class Ritual {
        final ServerLevel nivel;
        final BlockPos bau;
        final List<BlockPos> chao;   // o topo de cada coluna em volta, do mais perto ao mais longe
        int tempo;
        int proximo;

        Ritual(ServerLevel nivel, BlockPos bau) {
            this.nivel = nivel;
            this.bau = bau;
            this.chao = escolherChao(nivel, bau);
        }
    }

    static void comecar(ServerLevel nivel, BlockPos bau) {
        ATIVOS.add(new Ritual(nivel, bau.immutable()));
        tocar(nivel, bau, SoundEvents.SCULK_CATALYST_BLOOM, 1.4F, 0.6F);
        tocar(nivel, bau, SoundEvents.BEACON_ACTIVATE, 0.8F, 0.5F);
    }

    private static List<BlockPos> escolherChao(ServerLevel nivel, BlockPos bau) {
        RandomSource sorte = nivel.getRandom();
        BlockPos base = bau.below();
        List<BlockPos> escolhidos = new ArrayList<>();
        // contorno torto: um miolo falhado e bracos de rumo e tamanho sorteados
        int bracos = 5 + sorte.nextInt(3);
        double[] rumo = new double[bracos];
        double[] comprimento = new double[bracos];
        for (int i = 0; i < bracos; i++) {
            rumo[i] = (i + sorte.nextDouble() * 0.8) * Math.PI * 2.0 / bracos;
            comprimento[i] = 3.5 + sorte.nextDouble() * 3.0;
        }
        for (int dx = -ALCANCE; dx <= ALCANCE; dx++) {
            for (int dz = -ALCANCE; dz <= ALCANCE; dz++) {
                double longe = Math.sqrt(dx * dx + dz * dz);
                float chance = longe <= 2.3 ? 0.85F : longe <= 3.3 ? 0.35F : longe <= 5.5 ? 0.05F : 0.0F;
                for (int i = 0; i < bracos; i++) {
                    double desvio = Math.atan2(dz, dx) - rumo[i];
                    boolean noBraco = longe <= comprimento[i] && Math.cos(desvio) > 0
                            && Math.abs(Math.sin(desvio)) * longe <= 0.7;
                    if (noBraco) chance = Math.max(chance, 0.9F);
                }
                if (sorte.nextFloat() >= chance) continue;
                for (int dy = 1; dy >= -2; dy--) {
                    BlockPos p = base.offset(dx, dy, dz);
                    if (p.equals(bau)) continue;
                    BlockState estado = nivel.getBlockState(p);
                    if (!estado.isAir() && estado.isFaceSturdy(nivel, p, Direction.UP)) {
                        escolhidos.add(p);
                        break;
                    }
                }
            }
        }
        escolhidos.sort(Comparator.comparingDouble(p -> p.distSqr(base)));
        return escolhidos;
    }

    /** Terra, pedra e grama viram sculk; em cima do que foi construido so nasce uma veia, sem trocar o bloco. */
    private static void infectar(ServerLevel nivel, BlockPos p, BauSculkBE dono) {
        BlockPos bau = dono.getBlockPos();
        BlockState estado = nivel.getBlockState(p);
        if (BauSculkBE.doRitual(estado)) return;
        BlockPos acima = p.above();
        boolean natural = estado.is(BlockTags.SCULK_REPLACEABLE) && nivel.getBlockEntity(p) == null
                && nivel.getRandom().nextFloat() < 0.65F;
        if (natural) {
            dono.trocar(nivel, p, CsmpRegistro.SCULK_DO_BAU.get().defaultBlockState());
        } else if (!acima.equals(bau) && nivel.getBlockState(acima).isAir()) {
            dono.trocar(nivel, acima, CsmpRegistro.VEIA_DO_BAU.get().defaultBlockState());
        } else {
            return;
        }
        // aqui e ali um caroco, longe o bastante para nao esconder o bau
        if (natural && p.distSqr(bau.below()) > 6 && nivel.getRandom().nextFloat() < 0.1F
                && nivel.getBlockState(acima).isAir() && BauSculk.vazio(nivel, acima)) {
            dono.trocar(nivel, acima, CsmpRegistro.SCULK_DO_BAU.get().defaultBlockState());
        }
        nivel.sendParticles(new SculkChargeParticleOptions(0.0F), p.getX() + 0.5, p.getY() + 1.02, p.getZ() + 0.5,
                3, 0.25, 0.02, 0.25, 0.01);
    }

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        for (Iterator<Ritual> it = ATIVOS.iterator(); it.hasNext(); ) {
            Ritual r = it.next();
            if (r.nivel.getServer() != evento.getServer()) {   // sobra de outro mundo aberto antes
                it.remove();
                continue;
            }
            // bau ja esvaziado ou tirado: o sculk para de avancar
            if (!(r.nivel.getBlockEntity(r.bau) instanceof BauSculkBE dono)) {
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
        double x = r.bau.getX() + 0.5;
        double y = r.bau.getY();
        double z = r.bau.getZ() + 0.5;

        // o sculk avanca do centro para fora
        if (t > 3 && t % 2 == 0) {
            int quantos = 1 + r.chao.size() / 24;
            for (int i = 0; i < quantos && r.proximo < r.chao.size(); i++) {
                infectar(nivel, r.chao.get(r.proximo++), dono);
            }
            if (t % 8 == 0 && r.proximo < r.chao.size()) {
                tocar(nivel, r.bau, SoundEvents.SCULK_BLOCK_SPREAD, 1.0F, 0.7F + t * 0.008F);
            }
        }

        if (t < NASCIMENTO) {   // tres bracos de almas fechando em espiral
            double f = (double) t / NASCIMENTO;
            double raio = 3.0 * (1.0 - f) + 0.25;
            for (int braco = 0; braco < 3; braco++) {
                double a = t * 0.28 + braco * Math.PI * 2.0 / 3.0;
                double px = x + Math.cos(a) * raio;
                double pz = z + Math.sin(a) * raio;
                nivel.sendParticles(ParticleTypes.SCULK_CHARGE_POP, px, y + 0.15 + f * 1.1, pz, 2, 0.04, 0.04, 0.04, 0);
                if (t % 3 == 0) {
                    nivel.sendParticles(ParticleTypes.SCULK_SOUL, px, y + 0.2 + f * 0.9, pz, 1, 0, 0, 0, 0.01);
                }
            }
            nivel.sendParticles(ParticleTypes.ENCHANT, x, y + 1.6, z, 6, 0.4, 0.3, 0.4, 0.6);
            if (t == 6 || t == 20 || t == 32 || t == 40) {
                tocar(nivel, r.bau, SoundEvents.WARDEN_HEARTBEAT, 1.6F, 0.8F + t * 0.008F);
            }
        } else if (t == NASCIMENTO) {
            nivel.sendParticles(new ShriekParticleOption(0), x, y + 0.1, z, 1, 0, 0, 0, 0);
            nivel.sendParticles(ParticleTypes.SCULK_SOUL, x, y + 0.5, z, 30, 0.5, 0.4, 0.5, 0.08);
            nivel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y + 0.2, z, 40, 0.15, 0.1, 0.15, 0.09);
            tocar(nivel, r.bau, SoundEvents.SCULK_SHRIEKER_SHRIEK, 1.0F, 0.7F);
            tocar(nivel, r.bau, SoundEvents.SOUL_ESCAPE.value(), 2.0F, 0.6F);
        } else {
            if (t < NASCIMENTO + 30 && t % 2 == 0) {   // coluna de luz enquanto ele sobe
                nivel.sendParticles(ParticleTypes.REVERSE_PORTAL, x, y + 0.4, z, 8, 0.3, 0.8, 0.3, 0.03);
                nivel.sendParticles(ParticleTypes.SCULK_CHARGE_POP, x, y + 1.3, z, 3, 0.35, 0.5, 0.35, 0.01);
            }
            if (t == NASCIMENTO + 24) {
                tocar(nivel, r.bau, SoundEvents.ENDER_CHEST_OPEN, 1.0F, 0.6F);
                tocar(nivel, r.bau, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.6F, 0.6F);
            }
        }
    }

    private static void tocar(ServerLevel nivel, BlockPos pos, SoundEvent som, float volume, float tom) {
        nivel.playSound(null, pos, som, SoundSource.BLOCKS, volume, tom);
    }
}
