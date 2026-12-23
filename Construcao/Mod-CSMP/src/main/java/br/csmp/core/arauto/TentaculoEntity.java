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
 * Um tentaculo de sculk (modelo do lider) que rompe o chao: durante o cerco, quando mexem numa mancha
 * de sculk e, com muito caos, sozinho perto dos Puros. Primeiro o chao treme e solta almas (aviso
 * de 1 segundo); depois ele emerge, procura, acorda, golpeia para a frente (para onde esta virado) e afunda de novo.
 * O calendario abaixo, em ticks depois do aviso, e o mesmo que o modelo usa para escolher a animacao.
 * Nao e salvo no mundo.
 */
public class TentaculoEntity extends Entity {
    public static final int AVISO = 20;
    public static final int EMERGE = 30;   // emergir
    public static final int ACORDA = 50;   // procurando alvo
    public static final int ATACA = 76;    // acordando
    public static final int GOLPE = 84;    // o golpe bate no chao
    public static final int DEPOIS = 90;   // atacando
    public static final int RECUA = 106;   // acerto ou erro
    public static final int VIDA = AVISO + RECUA + 12;
    /** O golpe pega quem esta na faixa a frente do tentaculo, de PERTO a LONGE blocos, com esta meia largura. */
    static final double PERTO = 0.5D, LONGE = 7.0D, LARGURA = 1.6D;

    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> ACERTOU =
            net.minecraft.network.syncher.SynchedEntityData.defineId(TentaculoEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);

    public TentaculoEntity(EntityType<? extends TentaculoEntity> tipo, Level mundo) {
        super(tipo, mundo);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder b) {
        b.define(ACERTOU, false);
    }

    public boolean acertou() {
        return this.entityData.get(ACERTOU);
    }

    /**
     * Faz um tentaculo sair do chao a uns 4 blocos do alvo. {@code soDoSculk}: so nasce de um bloco de sculk; senao, prefere
     * o sculk mas aceita terreno natural (nunca rompe piso de construcao). Falso se nao achou lugar.
     */
    public static boolean nascer(ServerLevel mundo, ServerPlayer alvo, boolean soDoSculk) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int n = 0; n < 60; n++) {
            double ang = mundo.random.nextDouble() * Math.PI * 2.0D;
            double longe = 3.0D + mundo.random.nextDouble() * 2.5D;
            int x = net.minecraft.util.Mth.floor(alvo.getX() + Math.cos(ang) * longe);
            int z = net.minecraft.util.Mth.floor(alvo.getZ() + Math.sin(ang) * longe);
            for (int y = alvo.getBlockY() + 2; y >= alvo.getBlockY() - 4; y--) {
                var b = mundo.getBlockState(p.set(x, y, z));
                if (b.getCollisionShape(mundo, p).isEmpty()) {
                    continue;
                }
                boolean sculk = b.is(Blocks.SCULK) || br.csmp.core.sculk.SculkVivoBlock.eh(b);
                boolean serve = sculk || (!soDoSculk && n >= 30 && b.is(net.minecraft.tags.BlockTags.SCULK_REPLACEABLE));
                for (int k = 1; k <= 4 && serve; k++) {
                    p.setY(y + k);
                    serve = mundo.getBlockState(p).getCollisionShape(mundo, p).isEmpty() && mundo.getFluidState(p).isEmpty();
                }
                if (serve) {
                    TentaculoEntity t = new TentaculoEntity(br.csmp.core.CsmpRegistro.TENTACULO.get(), mundo);
                    t.moveTo(x + 0.5D, y + 1, z + 0.5D, 0.0F, 0.0F);
                    t.mirar(alvo.position());
                    return mundo.addFreshEntity(t);
                }
                break;
            }
        }
        return false;
    }

    /** Vira o tentaculo para quem ele vai golpear. */
    void mirar(Vec3 alvo) {
        double dx = alvo.x - getX(), dz = alvo.z - getZ();
        setYRot((float) (net.minecraft.util.Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F);
    }

    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(8.0D, 9.0D, 8.0D);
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
            sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 2.0F, 1.0F);
            sm.playSound(null, getX(), getY(), getZ(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.HOSTILE, 2.0F, 0.5F);
            sm.sendParticles(ParticleTypes.SCULK_CHARGE_POP, getX(), getY() + 1.0D, getZ(), 20, 0.6D, 1.0D, 0.6D, 0.05D);
        }
        if (this.tickCount == AVISO + ACORDA) {
            sm.playSound(null, getX(), getY() + 4, getZ(), SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.HOSTILE, 2.0F, 0.6F);
        }
        if (this.tickCount == AVISO + ATACA) {
            sm.playSound(null, getX(), getY() + 4, getZ(), SoundEvents.WARDEN_ANGRY, SoundSource.HOSTILE, 2.0F, 0.8F);
        }
        if (this.tickCount == AVISO + GOLPE) {
            golpe(sm);
        }
        if (this.tickCount == AVISO + RECUA) {
            sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 1.5F, 1.4F);
        }
        if (this.tickCount >= VIDA) {
            this.discard();
        }
    }

    /** O golpe bate no chao a frente: quem esta na faixa leva dano e e jogado longe. */
    private void golpe(ServerLevel sm) {
        float giro = (float) Math.toRadians(getYRot());
        Vec3 frente = new Vec3(-net.minecraft.util.Mth.sin(giro), 0.0D, net.minecraft.util.Mth.cos(giro));
        Vec3 c = position();
        boolean pegou = false;
        net.minecraft.world.phys.AABB area = getBoundingBox().inflate(LONGE + LARGURA, 3.0D, LONGE + LARGURA);
        for (LivingEntity e : sm.getEntitiesOfClass(LivingEntity.class, area)) {
            if (e instanceof ServerPlayer p && (Arauto.eh(p) || p.isSpectator() || p.isCreative())) {
                continue;
            }
            if (e.getTags().contains(Cerco.MARCA) || Math.abs(e.getY() - getY()) > 3.0D) {
                continue;
            }
            Vec3 rel = e.position().subtract(c).multiply(1, 0, 1);
            double ao = rel.dot(frente);
            double lado = rel.subtract(frente.scale(ao)).length();
            if (ao < PERTO || ao > LONGE || lado > LARGURA) {
                continue;
            }
            e.hurt(sm.damageSources().magic(), 7.0F);
            e.push(frente.x * 0.9D, 0.75D, frente.z * 0.9D);
            e.hurtMarked = true;
            pegou = true;
        }
        this.entityData.set(ACERTOU, pegou);
        Vec3 bate = c.add(frente.scale((PERTO + LONGE) / 2.0D));
        sm.playSound(null, bate.x, bate.y, bate.z, SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 2.5F, 0.6F);
        sm.sendParticles(ParticleTypes.SCULK_CHARGE_POP, bate.x, bate.y + 0.3D, bate.z, 30, 1.2D, 0.3D, 1.2D, 0.05D);
        sm.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SCULK.defaultBlockState()), bate.x, bate.y + 0.2D, bate.z,
                40, 1.5D, 0.2D, 1.5D, 0.1D);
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
