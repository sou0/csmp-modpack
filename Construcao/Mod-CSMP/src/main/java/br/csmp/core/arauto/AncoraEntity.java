package br.csmp.core.arauto;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * A Ancora Solar cravada no chao durante um cerco: um obelisco de marfim e ouro com um cristal de sol em cima e um fio de
 * luz ate o Nucleo. Nao e salva no mundo (o cerco tambem nao sobrevive a um reinicio). Some sozinha quando o cerco acaba.
 */
public class AncoraEntity extends Entity {
    static final EntityDataAccessor<Byte> ESTADO = SynchedEntityData.defineId(AncoraEntity.class, EntityDataSerializers.BYTE);
    private static final int APAGAR = 40;

    String monolito;
    private int apagando;
    public int tempoNoEstado;
    /** So no cliente: a altura do Nucleo acima dela, conferida de vez em quando. */
    float nucleoEm = -1.0F;

    public AncoraEntity(EntityType<? extends AncoraEntity> tipo, Level mundo) {
        super(tipo, mundo);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(ESTADO, (byte) 0);
    }

    /** 0 acesa, 1 apagando. */
    public int estado() {
        return this.entityData.get(ESTADO);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> chave) {
        super.onSyncedDataUpdated(chave);
        if (ESTADO.equals(chave)) {
            this.tempoNoEstado = 0;
        }
    }

    void apagar() {
        if (estado() == 0) {
            this.entityData.set(ESTADO, (byte) 1);
            this.level().playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 3.0F, 0.7F);
        }
    }

    @Override
    public void tick() {
        super.tick();
        this.tempoNoEstado++;
        Level mundo = this.level();
        if (mundo.isClientSide()) {
            if (estado() == 0 && this.random.nextInt(3) == 0) {
                double a = this.random.nextDouble() * Math.PI * 2;
                mundo.addParticle(ParticleTypes.END_ROD, getX() + Math.cos(a) * 0.6D, getY() + 1.9D + this.random.nextDouble() * 0.5D,
                        getZ() + Math.sin(a) * 0.6D, 0.0D, 0.03D, 0.0D);
            }
            return;
        }
        ServerLevel sm = (ServerLevel) mundo;
        if (estado() == 1) {
            if (++apagando >= APAGAR) {
                sm.sendParticles(ParticleTypes.END_ROD, getX(), getY(1.0D), getZ(), 40, 0.3D, 1.0D, 0.3D, 0.08D);
                this.discard();
            }
            return;
        }
        if (this.tickCount % 20 == 0) {
            Monolito.Dados d = Monolito.dados(sm.getServer(), monolito);
            if (d == null || d.cerco == null || !d.cerco.ancoras.contains(getUUID())) {
                apagar();
            }
        }
        if (this.tickCount % 80 == 0) {
            sm.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 2.0F, 0.8F);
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
    public boolean isInvulnerable() {
        return true;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 256.0D * 256.0D;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        this.monolito = tag.getString("monolito");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (monolito != null) {
            tag.putString("monolito", monolito);
        }
    }
}
