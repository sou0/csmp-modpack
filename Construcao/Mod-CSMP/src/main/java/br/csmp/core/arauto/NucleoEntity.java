package br.csmp.core.arauto;

import br.csmp.core.CsmpRegistro;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * O Nucleo flutuante no meio do arco do Monolito. Quem entrega um Coracao de Warden a ele faz a Mao surgir.
 * Estados: 0 esperando, 1 desperto (a Mao esta fora), 2 apagando (o Monolito esta caindo).
 */
public class NucleoEntity extends Entity {
    static final EntityDataAccessor<Byte> ESTADO = SynchedEntityData.defineId(NucleoEntity.class, EntityDataSerializers.BYTE);
    /** Casulo de sculk do cerco: o Nucleo se fecha e a luz para de avancar ate ele ser quebrado. */
    static final EntityDataAccessor<Boolean> ESCUDO = SynchedEntityData.defineId(NucleoEntity.class, EntityDataSerializers.BOOLEAN);
    private static final int APAGAR = 60;

    String monolito;
    private int apagando;
    /** No cliente: ticks desde a ultima mudanca de estado (para as animacoes). */
    public int tempoNoEstado;

    public NucleoEntity(EntityType<? extends NucleoEntity> tipo, Level mundo) {
        super(tipo, mundo);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(ESTADO, (byte) 0);
        b.define(ESCUDO, false);
    }

    public int estado() {
        return this.entityData.get(ESTADO);
    }

    void estado(int e) {
        this.entityData.set(ESTADO, (byte) e);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> chave) {
        super.onSyncedDataUpdated(chave);
        if (ESTADO.equals(chave)) {
            this.tempoNoEstado = 0;
        }
        if (ESCUDO.equals(chave)) {
            this.tempoNoEscudo = 0;
        }
    }

    public boolean escudo() {
        return this.entityData.get(ESCUDO);
    }

    void escudo(boolean sim) {
        this.entityData.set(ESCUDO, sim);
    }

    /** No cliente: ticks desde que o casulo mudou. */
    public int tempoNoEscudo;

    void apagar() {
        estado(2);
    }

    @Override
    public void tick() {
        super.tick();
        this.tempoNoEstado++;
        this.tempoNoEscudo++;
        Level mundo = this.level();
        if (mundo.isClientSide()) {
            particulas();
            return;
        }
        ServerLevel sm = (ServerLevel) mundo;
        if (this.tickCount % 40 == 0 && (monolito == null || !Monolito.existe(sm.getServer(), monolito))) {
            this.discard(); // o Monolito foi removido
            return;
        }
        if (estado() == 2 && ++apagando >= APAGAR) {
            sm.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY(0.5D), getZ(), 40, 0.4D, 0.4D, 0.4D, 0.08D);
            sm.playSound(null, getX(), getY(), getZ(), SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.BLOCKS, 3.0F, 0.5F);
            this.discard();
        }
    }

    private void particulas() {
        var r = this.random;
        double y = getY(0.5D);
        int estado = estado();
        if (estado == 2) {
            if (r.nextInt(2) == 0) {
                level().addParticle(ParticleTypes.SCULK_SOUL, getX() + (r.nextDouble() - 0.5D), y + (r.nextDouble() - 0.5D),
                        getZ() + (r.nextDouble() - 0.5D), 0.0D, -0.02D, 0.0D);
            }
            return;
        }
        if (r.nextInt(estado == 1 ? 3 : 9) == 0) {
            double a = r.nextDouble() * Math.PI * 2;
            double d = 0.9D + r.nextDouble() * 0.8D;
            level().addParticle(ParticleTypes.SCULK_SOUL, getX() + Math.cos(a) * d, y - 0.6D + r.nextDouble() * 1.2D,
                    getZ() + Math.sin(a) * d, -Math.cos(a) * 0.02D, 0.01D, -Math.sin(a) * 0.02D);
        }
        if (r.nextInt(5) == 0) {
            level().addParticle(ParticleTypes.SCULK_CHARGE_POP, getX() + (r.nextDouble() - 0.5D) * 0.6D,
                    y - 0.4D - r.nextDouble() * 0.6D, getZ() + (r.nextDouble() - 0.5D) * 0.6D, 0.0D, -0.03D, 0.0D);
        }
    }

    // ------------------------------------------------------------------ o pacto

    @Override
    public InteractionResult interact(Player jogador, InteractionHand mao) {
        if (this.level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(jogador instanceof ServerPlayer p) || estado() != 0 || mao != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (Monolito.fim(p.getServer())) {
            return InteractionResult.PASS;
        }
        if (Arauto.eh(p)) {
            Missao.noNucleo(p, this);
            return InteractionResult.SUCCESS;
        }
        ItemStack item = p.getItemInHand(mao);
        if (item.isEmpty() || !item.is(ItensArauto.coracaoDeWarden())) {
            sussurro(p, "Ele tem fome de um coração que já parou de bater.");
            this.level().playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 1.5F, 0.6F);
            return InteractionResult.SUCCESS;
        }
        if (!p.getAbilities().instabuild) {
            item.shrink(1);
        }
        despertar(p);
        return InteractionResult.SUCCESS;
    }

    void despertar(ServerPlayer p) {
        ServerLevel sm = (ServerLevel) this.level();
        estado(1);
        Monolito.despertou(sm.getServer(), monolito);
        sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.BLOCKS, 2.5F, 0.6F);
        sm.playSound(null, getX(), getY(), getZ(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 2.5F, 0.5F);
        sm.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY(0.5D), getZ(), 30, 0.3D, 0.3D, 0.3D, 0.06D);

        Vec3 centro = new Vec3(getX(), getY(0.5D), getZ());
        Vec3 peito = p.position().add(0.0D, 1.25D, 0.0D);
        Vec3 horizontal = new Vec3(centro.x - peito.x, 0.0D, centro.z - peito.z);
        if (horizontal.lengthSqr() < 0.09D) {
            horizontal = new Vec3(p.getLookAngle().x, 0.0D, p.getLookAngle().z);
        }
        Vec3 palma = peito.add(horizontal.normalize().scale(0.85D));
        MaoEntity m = new MaoEntity(CsmpRegistro.MAO.get(), sm);
        m.moveTo(palma.x, palma.y - MaoEntity.MEIA_ALTURA, palma.z, 0.0F, 0.0F);
        m.preparar(p, this, centro);
        sm.addFreshEntity(m);
        Arauto.LOG.info("Arauto: {} entregou um Coracao de Warden ao Monolito '{}'", p.getGameProfile().getName(), monolito);
    }

    /** A Mao voltou sem pacto: o Nucleo espera de novo. */
    void voltar() {
        if (estado() == 1) {
            estado(0);
            if (this.level() instanceof ServerLevel sm) {
                Monolito.voltou(sm.getServer(), monolito);
            }
        }
    }

    static void sussurro(ServerPlayer p, String texto) {
        p.displayClientMessage(Component.literal(texto).withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC), true);
    }

    // ------------------------------------------------------------------ entidade parada e intocavel

    @Override
    public boolean isPickable() {
        return estado() != 2;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource fonte, float dano) {
        if (!this.level().isClientSide() && escudo() && fonte.getEntity() instanceof ServerPlayer p) {
            Cerco.golpe(this, p);
        }
        return false;
    }

    @Override
    public boolean isInvulnerable() {
        return true;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 192.0D * 192.0D;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        this.monolito = tag.getString("monolito");
        estado(0);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (monolito != null) {
            tag.putString("monolito", monolito);
        }
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }

    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }

    public Entity self() {
        return this;
    }
}
