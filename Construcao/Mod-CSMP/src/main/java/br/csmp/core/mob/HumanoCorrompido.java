package br.csmp.core.mob;

import br.csmp.core.arauto.Arauto;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Humano Corrompido (teste pedido pelo lider, 31/12): gente comum que o sculk tomou, com seis rostos. Caca os Puros e as
 * pessoas comuns, em bando, e deixa os Arautos em paz. So nasce por ovo ou /summon.
 */
public class HumanoCorrompido extends Monster {
    public static final int ROSTOS = 6;
    private static final EntityDataAccessor<Integer> ROSTO = SynchedEntityData.defineId(HumanoCorrompido.class, EntityDataSerializers.INT);

    public HumanoCorrompido(EntityType<? extends HumanoCorrompido> type, Level level) {
        super(type, level);
        this.xpReward = 8;
    }

    public static AttributeSupplier.Builder criarAtributos() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 30.0)
                .add(Attributes.ATTACK_DAMAGE, 5.0)
                .add(Attributes.MOVEMENT_SPEED, 0.27)
                .add(Attributes.FOLLOW_RANGE, 32.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.2)
                .add(Attributes.ARMOR, 2.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, false));
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 12.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, HumanoCorrompido.class).setAlertOthers());
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
    }

    /** Nunca um Arauto, nem outro corrompido. */
    @Override
    public boolean canAttack(LivingEntity alvo) {
        return !(alvo instanceof Player p && Arauto.eh(p)) && !(alvo instanceof HumanoCorrompido) && super.canAttack(alvo);
    }

    @Override
    public boolean doHurtTarget(Entity alvo) {
        boolean pegou = super.doHurtTarget(alvo);
        if (pegou && alvo instanceof LivingEntity v) {
            // o toque do sculk turva a vista por um instante
            v.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false), this);
            if (this.level() instanceof ServerLevel m) {
                m.sendParticles(ParticleTypes.SCULK_CHARGE_POP, v.getX(), v.getY(0.6D), v.getZ(), 8, 0.25D, 0.3D, 0.25D, 0.03D);
            }
        }
        return pegou;
    }

    @Override
    public void die(DamageSource causa) {
        super.die(causa);
        if (this.level() instanceof ServerLevel m) {
            m.sendParticles(ParticleTypes.SCULK_SOUL, this.getX(), this.getY() + 1.0D, this.getZ(), 6, 0.2D, 0.4D, 0.2D, 0.03D);
        }
    }

    // ------------------------------------------------------------------ o rosto

    public int rosto() {
        return Math.floorMod(this.entityData.get(ROSTO), ROSTOS);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ROSTO, 0);
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor mundo, DifficultyInstance dificuldade, MobSpawnType como, SpawnGroupData grupo) {
        this.entityData.set(ROSTO, mundo.getRandom().nextInt(ROSTOS));
        return super.finalizeSpawn(mundo, dificuldade, como, grupo);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Rosto", rosto());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Rosto")) {
            this.entityData.set(ROSTO, tag.getInt("Rosto"));
        }
    }

    // ------------------------------------------------------------------ a voz

    @Override
    protected SoundEvent getAmbientSound() {
        return this.getTarget() != null ? SoundEvents.WARDEN_AGITATED : SoundEvents.WARDEN_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.PLAYER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SCULK_SHRIEKER_SHRIEK;
    }

    @Override
    protected float getSoundVolume() {
        return 0.6F;
    }

    @Override
    public float getVoicePitch() {
        return 0.75F + this.rosto() * 0.04F + this.random.nextFloat() * 0.08F;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        this.playSound(SoundEvents.SCULK_BLOCK_STEP, 0.3F, 0.8F);
    }
}
