package br.csmp.core.pureza;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * O que leva a pessoa pelo feixe: uma entidade invisivel em que ela vai montada, de pe. Quem vai montado se move
 * liso (o cliente interpola) e atravessa blocos, sem o servidor precisar teleportar a cada tick.
 */
public class CarregadorDeLuz extends Entity {
    /** Enquanto false, a pessoa nao consegue descer. */
    public boolean livre;
    private double alvoX;
    private double alvoY;
    private double alvoZ;
    private int passos;

    public CarregadorDeLuz(EntityType<? extends CarregadorDeLuz> tipo, Level nivel) {
        super(tipo, nivel);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setInvisible(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    protected void positionRider(Entity passageiro, Entity.MoveFunction mover) {
        if (this.hasPassenger(passageiro)) {
            mover.accept(passageiro, this.getX(), this.getY(), this.getZ());
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        this.alvoX = x;
        this.alvoY = y;
        this.alvoZ = z;
        this.passos = steps + 1;
    }

    @Override
    public double lerpTargetX() {
        return this.passos > 0 ? this.alvoX : this.getX();
    }

    @Override
    public double lerpTargetY() {
        return this.passos > 0 ? this.alvoY : this.getY();
    }

    @Override
    public double lerpTargetZ() {
        return this.passos > 0 ? this.alvoZ : this.getZ();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            if (this.passos > 0) {
                this.lerpPositionAndRotationStep(this.passos, this.alvoX, this.alvoY, this.alvoZ, this.getYRot(), this.getXRot());
                this.passos--;
            }
        } else if (!this.isVehicle() && this.tickCount > 200) {
            this.discard();
        }
    }
}
