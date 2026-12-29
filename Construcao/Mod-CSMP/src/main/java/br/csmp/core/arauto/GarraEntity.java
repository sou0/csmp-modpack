package br.csmp.core.arauto;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** As garras do Arauto Rapina: invisivel, segue quem voa (nos dois lados, para nao ficar para tras) e leva a presa. */
public class GarraEntity extends Entity {
    private static final EntityDataAccessor<Integer> DONO = SynchedEntityData.defineId(GarraEntity.class, EntityDataSerializers.INT);
    /** So no cliente: quem leva alguem agora (id) e ate que tick do mundo isso vale; e para a pose e os tentaculos. */
    private static final java.util.Map<Integer, Long> LEVANDO = new java.util.HashMap<>();
    private UUID dono;
    private boolean segura = true;

    public GarraEntity(EntityType<? extends GarraEntity> tipo, Level mundo) {
        super(tipo, mundo);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    /** No cliente: este jogador leva alguem nas garras? */
    static boolean levando(Player p) {
        Long ate = LEVANDO.get(p.getId());
        return ate != null && ate >= p.level().getGameTime() && ate <= p.level().getGameTime() + 3L;
    }

    void dono(Player p) {
        this.dono = p.getUUID();
        this.entityData.set(DONO, p.getId());
    }

    boolean segura() {
        return segura;
    }

    /** Quem leva (nulo se saiu de perto). */
    Player quemLeva() {
        return this.level().getEntity(this.entityData.get(DONO)) instanceof Player p ? p : null;
    }

    void soltar() {
        this.segura = false;
        this.ejectPassengers();
        this.discard();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(DONO, -1);
    }

    @Override
    public void tick() {
        super.tick();
        Player p = quemLeva();
        if (!this.level().isClientSide()) {
            if (p == null || !p.getUUID().equals(dono) || !p.isAlive() || this.tickCount > 5 && this.getPassengers().isEmpty()) {
                soltar();
                return;
            }
        }
        if (p != null) {
            if (this.level().isClientSide() && !this.getPassengers().isEmpty()) {
                LEVANDO.put(p.getId(), this.level().getGameTime() + 3L);
            }
            Vec3 quer = Rapina.lugar(p);
            // o deslocamento em relacao a quem voa muda aos poucos; a velocidade dele, na hora
            Vec3 aqui = this.position().add(p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo);
            this.setPos(aqui.distanceToSqr(quer) > 36.0D ? quer : aqui.lerp(quer, 0.45D));
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int passos) {
        if (quemLeva() == null) {
            this.setPos(x, y, z);
        }
    }

    @Override
    protected void positionRider(Entity quem, MoveFunction mover) {
        if (this.hasPassenger(quem)) {
            mover.accept(quem, this.getX(), this.getY(), this.getZ());
            quem.fallDistance = 0.0F;
        }
    }

    /** Sai onde esta, se couber; se nao, no lugar de quem o levava, que com certeza cabe. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity quem) {
        var caixa = quem.getDimensions(quem.getPose()).makeBoundingBox(this.position()).deflate(1.0E-4D);
        Player p = quemLeva();
        return p == null || this.level().noCollision(quem, caixa) ? this.position() : p.position();
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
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
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
