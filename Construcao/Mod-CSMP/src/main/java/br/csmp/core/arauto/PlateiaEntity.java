package br.csmp.core.arauto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** Uma criatura da plateia da arena de sculk: so assiste e torce. Nao se mexe, nao apanha e nao e salva no mundo. */
public class PlateiaEntity extends Entity {
    private static final EntityDataAccessor<Boolean> TORCENDO =
            SynchedEntityData.defineId(PlateiaEntity.class, EntityDataSerializers.BOOLEAN);
    /** No cliente: quanto ela esta animada (0 a 1), suavizado. */
    float animo;
    float animoAntes;

    public PlateiaEntity(EntityType<? extends PlateiaEntity> tipo, Level mundo) {
        super(tipo, mundo);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(TORCENDO, false);
    }

    void torcer(boolean sim) {
        this.entityData.set(TORCENDO, sim);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            animoAntes = animo;
            animo += ((this.entityData.get(TORCENDO) ? 1.0F : 0.0F) - animo) * 0.25F;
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
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
