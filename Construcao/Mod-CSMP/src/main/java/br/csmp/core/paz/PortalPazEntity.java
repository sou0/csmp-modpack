package br.csmp.core.paz;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * O portal da Dimensao da Paz: so a luz do portal, plana, sem moldura nem blocos. No mundo leva ate a casa do Profeta;
 * la dentro leva de volta para onde a pessoa estava. Quem encosta nele passa (ver {@link PortalPaz}).
 */
public class PortalPazEntity extends Entity {
    static final float LARGURA = 2.0F;
    static final float ALTURA = 3.0F;

    public PortalPazEntity(EntityType<? extends PortalPazEntity> tipo, Level mundo) {
        super(tipo, mundo);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
    }

    /** A pessoa esta atravessando a luz (perto do plano do portal e dentro da largura dele). */
    boolean encosta(Entity e) {
        double dx = e.getX() - getX(), dz = e.getZ() - getZ();
        double cos = Mth.cos(getYRot() * Mth.DEG_TO_RAD), sen = Mth.sin(getYRot() * Mth.DEG_TO_RAD);
        double lado = dx * cos + dz * sen, frente = -dx * sen + dz * cos;
        return Math.abs(lado) < LARGURA * 0.5D && Math.abs(frente) < 0.45D
                && e.getY() < getY() + ALTURA - 0.5D && e.getY() + e.getBbHeight() > getY() + 0.2D;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            if (this.random.nextInt(3) == 0) {
                double lado = (this.random.nextDouble() - 0.5D) * LARGURA;
                double cos = Mth.cos(getYRot() * Mth.DEG_TO_RAD), sen = Mth.sin(getYRot() * Mth.DEG_TO_RAD);
                double sai = (this.random.nextDouble() - 0.5D) * 0.04D;
                level().addParticle(this.random.nextInt(4) == 0 ? ParticleTypes.END_ROD : ParticleTypes.WAX_ON,
                        getX() + lado * cos, getY() + 0.2D + this.random.nextDouble() * 2.6D, getZ() + lado * sen,
                        -sen * sai, 0.015D, cos * sai);
            }
            if (this.random.nextInt(90) == 0) {
                level().playLocalSound(getX(), getY() + 1.5D, getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT,
                        0.6F, 0.6F + this.random.nextFloat() * 0.3F, false);
            }
            return;
        }
        for (ServerPlayer j : level().getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(0.6D))) {
            if (encosta(j)) {
                PortalPaz.encostou(j);
            }
        }
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource fonte, float dano) {
        return false;
    }

    @Override
    public boolean ignoreExplosion(net.minecraft.world.level.Explosion explosao) {
        return true;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
