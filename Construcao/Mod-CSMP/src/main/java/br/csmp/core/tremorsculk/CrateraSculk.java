package br.csmp.core.tremorsculk;

import br.csmp.core.CsmpMod;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SculkChargeParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SculkShriekerBlock;
import net.minecraft.world.level.block.SculkVeinBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Quando a pessoa perde, o buraco do tremor vira um buraco de sculk: o sculk sobe do fundo pelas paredes, se
 * espalha um pouco pela borda, e no fundo ficam catalisadores, sensores e gritadores (que nao chamam o Warden).
 * Aqui os blocos sao trocados de verdade, porque o buraco ja e permanente.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class CrateraSculk {
    private static final int POR_TICK = 70;
    private static final int LIMITE = 40_000;
    private static final List<Obra> OBRAS = new ArrayList<>();

    private CrateraSculk() {}

    private static final class Obra {
        final ServerLevel nivel;
        final BlockPos topo;
        final ArrayDeque<BlockPos> fila;
        int espera;
        int passos;

        Obra(ServerLevel nivel, BlockPos topo, ArrayDeque<BlockPos> fila) {
            this.nivel = nivel;
            this.topo = topo;
            this.fila = fila;
        }
    }

    /** O buraco acabou de ser cavado em volta de {@code topo}. */
    public static void transformar(ServerLevel nivel, BlockPos topo, int raio, int fundo) {
        List<BlockPos> alvos = procurar(nivel, topo, raio, fundo);
        // do fundo para cima e de dentro para fora, com um pouco de desordem
        RandomSource sorte = nivel.random;
        alvos.sort(Comparator.comparingDouble(p -> p.getY() * 3.0D + Math.sqrt(p.distSqr(topo)) * 0.4D
                + ((p.asLong() * 31L >>> 7) & 15L) * 0.35D));
        Obra obra = new Obra(nivel, topo, new ArrayDeque<>(alvos));
        obra.espera = 10 + sorte.nextInt(5);
        OBRAS.add(obra);
        nivel.playSound(null, topo, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 2.0F, 0.5F);
    }

    private static List<BlockPos> procurar(ServerLevel nivel, BlockPos topo, int raio, int fundo) {
        int alcance = raio * 2;
        Set<BlockPos> ar = new HashSet<>();
        Set<BlockPos> solidos = new HashSet<>();
        ArrayDeque<BlockPos> ver = new ArrayDeque<>();
        for (int dy = 0; dy >= -4; dy--) {
            BlockPos p = topo.above(dy);
            if (vazio(nivel.getBlockState(p))) {
                ver.add(p);
                ar.add(p);
            }
        }
        while (!ver.isEmpty() && ar.size() + solidos.size() < LIMITE) {
            BlockPos p = ver.poll();
            for (Direction d : Direction.values()) {
                BlockPos v = p.relative(d);
                int dx = v.getX() - topo.getX();
                int dz = v.getZ() - topo.getZ();
                double plano = Math.sqrt(dx * dx + dz * dz);
                if (plano > alcance || v.getY() > topo.getY() + 1 || v.getY() < topo.getY() - fundo - 6) {
                    continue;
                }
                BlockState s = nivel.getBlockState(v);
                if (vazio(s)) {
                    if (ar.add(v.immutable())) {
                        ver.add(v.immutable());
                    }
                } else if (natural(s)) {
                    // em cima, no chao de fora, o sculk so avanca um pouco alem da borda e vai falhando
                    boolean beira = v.getY() >= topo.getY() - 2;
                    double sobra = plano - raio;
                    if (beira && sobra > 3.5D) {
                        continue;
                    }
                    if (beira && sobra > 0.0D && ((v.asLong() * 0x9E3779B97F4A7C15L >>> 40) & 255L) < sobra * 70.0D) {
                        continue;
                    }
                    solidos.add(v.immutable());
                }
            }
        }
        return new ArrayList<>(solidos);
    }

    private static boolean vazio(BlockState s) {
        return s.isAir() || s.canBeReplaced();
    }

    private static boolean natural(BlockState s) {
        return !s.hasBlockEntity() && !s.is(Blocks.SCULK) && !br.csmp.core.sculk.SculkVivoBlock.eh(s) && (s.is(BlockTags.SCULK_REPLACEABLE_WORLD_GEN)
                || s.is(BlockTags.SCULK_REPLACEABLE) || s.is(Blocks.GRAVEL) || s.is(Blocks.TUFF)
                || s.is(Blocks.COBBLED_DEEPSLATE) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.SNOW_BLOCK)
                || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        Iterator<Obra> it = OBRAS.iterator();
        while (it.hasNext()) {
            Obra o = it.next();
            if (o.espera > 0) {
                o.espera--;
                continue;
            }
            passo(o);
            if (o.fila.isEmpty()) {
                it.remove();
            }
        }
    }

    private static void passo(Obra o) {
        ServerLevel nivel = o.nivel;
        RandomSource sorte = nivel.random;
        o.passos++;
        for (int i = 0; i < POR_TICK && !o.fila.isEmpty(); i++) {
            BlockPos p = o.fila.poll();
            BlockState s = nivel.getBlockState(p);
            if (!natural(s) || !nivel.isLoaded(p)) {
                continue;
            }
            // 2 = avisa o cliente; 16 = sem atualizar vizinhos (cascalho em volta nao despenca)
            br.csmp.core.mundo.ManchasDeSculk.lembrar(nivel, p);
            nivel.setBlock(p, br.csmp.core.sculk.SculkVivoBlock.em(p), 2 | 16);
            BlockPos cima = p.above();
            if (nivel.getBlockState(cima).isAir() || nivel.getBlockState(cima).canBeReplaced() && nivel.getFluidState(cima).isEmpty()) {
                enfeitar(o, cima, sorte);
            }
            if (sorte.nextInt(18) == 0) {
                nivel.sendParticles(new SculkChargeParticleOptions(sorte.nextFloat() * (float) Math.PI * 2.0F),
                        p.getX() + 0.5D, p.getY() + 1.05D, p.getZ() + 0.5D, 1, 0.3D, 0.05D, 0.3D, 0.0D);
            }
            if (sorte.nextInt(60) == 0) {
                nivel.sendParticles(ParticleTypes.SCULK_SOUL, p.getX() + 0.5D, p.getY() + 1.2D, p.getZ() + 0.5D,
                        1, 0.2D, 0.1D, 0.2D, 0.02D);
            }
        }
        if (o.passos % 4 == 1) {
            nivel.playSound(null, o.topo, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.BLOCKS, 2.0F,
                    0.6F + sorte.nextFloat() * 0.5F);
        }
        if (o.fila.isEmpty()) {
            nivel.playSound(null, o.topo, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 2.0F, 0.5F);
        }
    }

    /** Em cima do sculk novo: veias e, de vez em quando, um sensor, um gritador ou um catalisador. */
    private static void enfeitar(Obra o, BlockPos cima, RandomSource sorte) {
        boolean fundo = cima.getY() < o.topo.getY() - 6;
        int n = sorte.nextInt(1000);
        BlockState novo = null;
        if (fundo && n < 14) {
            novo = Blocks.SCULK_SENSOR.defaultBlockState();
        } else if (fundo && n < 20) {
            novo = Blocks.SCULK_SHRIEKER.defaultBlockState().setValue(SculkShriekerBlock.CAN_SUMMON, false);
        } else if (fundo && n < 26) {
            novo = Blocks.SCULK_CATALYST.defaultBlockState();
        } else if (n < 190) {
            novo = Blocks.SCULK_VEIN.defaultBlockState().setValue(SculkVeinBlock.getFaceProperty(Direction.DOWN), true);
        }
        if (novo != null) {
            o.nivel.setBlock(cima, novo, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        OBRAS.clear();
    }
}
