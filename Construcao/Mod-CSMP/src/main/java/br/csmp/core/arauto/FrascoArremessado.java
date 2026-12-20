package br.csmp.core.arauto;

import br.csmp.core.CsmpRegistro;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;

/**
 * O Frasco de Luz Liquida arremessado: quando quebra, purifica os Arautos caidos que estiverem por perto (Juizo) e
 * cura o sculk em volta (blocos de sculk voltam a ser pedra ou ardosia, e o resto some).
 */
public class FrascoArremessado extends ThrowableItemProjectile {
    /** Raio em que o frasco purifica Arautos caidos. */
    private static final double RAIO_PURIFICAR = 4.0D;
    /** Raio em que o frasco cura o sculk. */
    private static final int RAIO_SCULK = 3;

    public FrascoArremessado(EntityType<? extends FrascoArremessado> tipo, Level mundo) {
        super(tipo, mundo);
    }

    public FrascoArremessado(Level mundo, LivingEntity dono) {
        super(CsmpRegistro.FRASCO_ARREMESSADO.get(), dono, mundo);
    }

    @Override
    protected Item getDefaultItem() {
        return CsmpRegistro.FRASCO_DE_LUZ.get();
    }

    @Override
    protected double getDefaultGravity() {
        return 0.05D;
    }

    @Override
    protected void onHit(HitResult resultado) {
        super.onHit(resultado);
        if (!(level() instanceof ServerLevel mundo)) {
            return;
        }
        ServerPlayer quem = getOwner() instanceof ServerPlayer p ? p : null;
        for (ServerPlayer alvo : mundo.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(RAIO_PURIFICAR))) {
            if (Juizo.caido(alvo)) {
                Juizo.purificar(alvo, quem);
            }
        }
        curarSculk(mundo, blockPosition());
        mundo.sendParticles(ParticleTypes.END_ROD, getX(), getY(), getZ(), 40, 0.6D, 0.6D, 0.6D, 0.08D);
        mundo.sendParticles(ParticleTypes.GLOW, getX(), getY(), getZ(), 25, 0.8D, 0.8D, 0.8D, 0.05D);
        mundo.playSound(null, blockPosition(), SoundEvents.SPLASH_POTION_BREAK, SoundSource.PLAYERS, 1.0F, 1.1F);
        mundo.playSound(null, blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8F, 1.4F);
        discard();
    }

    /** O sculk vira pedra (ardosia abaixo de Y 0) e os outros blocos de sculk somem, dentro de uma esfera. */
    private static void curarSculk(ServerLevel mundo, BlockPos centro) {
        for (BlockPos p : BlockPos.betweenClosed(centro.offset(-RAIO_SCULK, -RAIO_SCULK, -RAIO_SCULK),
                centro.offset(RAIO_SCULK, RAIO_SCULK, RAIO_SCULK))) {
            if (p.distSqr(centro) > RAIO_SCULK * RAIO_SCULK) {
                continue;
            }
            BlockState b = mundo.getBlockState(p);
            if (b.is(Blocks.SCULK)) {
                mundo.setBlock(p.immutable(), (p.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState(), 3);
            } else if (b.is(Blocks.SCULK_VEIN) || b.is(Blocks.SCULK_CATALYST) || b.is(Blocks.SCULK_SENSOR)
                    || b.is(Blocks.CALIBRATED_SCULK_SENSOR) || b.is(Blocks.SCULK_SHRIEKER)) {
                mundo.setBlock(p.immutable(), Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }
}
