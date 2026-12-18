package br.csmp.core.arauto;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Um tentaculo de sculk que rompe o chao durante o cerco. Primeiro o chao treme e solta almas (aviso de 1 segundo),
 * depois o tentaculo sobe de uma vez, chicoteia quem esta em cima e volta para a terra. Nao e salvo no mundo.
 */
public class TentaculoEntity extends Entity {
    public static final int AVISO = 20;
    public static final int BOTE = 6;
    public static final int VIDA = 56;

    public TentaculoEntity(EntityType<? extends TentaculoEntity> tipo, Level mundo) {
        super(tipo, mundo);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder b) {
    }

    @Override
    public void tick() {
        super.tick();
        Level mundo = this.level();
        BlockPos chao = BlockPos.containing(getX(), getY() - 0.5D, getZ());
        if (mundo.isClientSide()) {
            if (this.tickCount < AVISO) {
                var estado = mundo.getBlockState(chao);
                if (estado.isAir()) {
                    estado = Blocks.SCULK.defaultBlockState();
                }
                for (int i = 0; i < 3; i++) {
                    mundo.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, estado), getX() + (this.random.nextDouble() - 0.5D) * 1.4D,
                            getY() + 0.1D, getZ() + (this.random.nextDouble() - 0.5D) * 1.4D, 0.0D, 0.15D, 0.0D);
                }
                if (this.random.nextInt(3) == 0) {
                    mundo.addParticle(ParticleTypes.SCULK_SOUL, getX(), getY() + 0.2D, getZ(), 0.0D, 0.05D, 0.0D);
                }
            }
            return;
        }
        ServerLevel sm = (ServerLevel) mundo;
        if (this.tickCount == 2) {
            sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 1.5F, 1.2F);
        }
        if (this.tickCount == AVISO) {
            sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 2.0F, 0.6F);
            sm.playSound(null, getX(), getY(), getZ(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.HOSTILE, 2.0F, 0.5F);
            Vec3 c = position();
            for (LivingEntity e : sm.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(1.2D, 3.0D, 1.2D))) {
                if (e instanceof ServerPlayer p && (Arauto.eh(p) || p.isSpectator() || p.isCreative())) {
                    continue;
                }
                if (e.getTags().contains(Cerco.MARCA)) {
                    continue;
                }
                e.hurt(sm.damageSources().magic(), 6.0F);
                Vec3 fora = e.position().subtract(c).multiply(1, 0, 1);
                fora = fora.lengthSqr() < 1.0e-4D ? new Vec3(0.3D, 0, 0) : fora.normalize().scale(0.5D);
                e.push(fora.x, 0.85D, fora.z);
                e.hurtMarked = true;
            }
            sm.sendParticles(ParticleTypes.SCULK_CHARGE_POP, getX(), getY() + 1.0D, getZ(), 20, 0.4D, 1.0D, 0.4D, 0.05D);
        }
        if (this.tickCount >= VIDA) {
            this.discard();
        }
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource fonte, float dano) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 96.0D * 96.0D;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
