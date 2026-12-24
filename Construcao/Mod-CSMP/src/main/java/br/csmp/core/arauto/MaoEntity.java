package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

/**
 * A Mao da Entidade: um braco de ossos e tentaculos de sculk que sai do Nucleo e para na altura do peito de quem
 * entregou o coracao, com a palma aberta. Quem a toca com a mao vazia faz o pacto:
 * <pre>
 *   0 a 4 s    os dedos fecham no braco, os tentaculos sobem ate a cabeca (todos em volta veem);
 *   ~2,2 s     a tela de quem fez o pacto fica preta por 2 s, so com o som de algo crescendo;
 *   ~4,7 s     um rugido ecoa no servidor inteiro: um Arauto despertou. A Mao volta e o Monolito se desfaz.
 * </pre>
 * Fases: 0 surgindo, 1 esperando, 2 agarrando, 3 recolhendo.
 */
public class MaoEntity extends Entity {
    static final EntityDataAccessor<Byte> FASE = SynchedEntityData.defineId(MaoEntity.class, EntityDataSerializers.BYTE);
    static final EntityDataAccessor<Integer> ALVO = SynchedEntityData.defineId(MaoEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Vector3f> NUCLEO = SynchedEntityData.defineId(MaoEntity.class, EntityDataSerializers.VECTOR3);
    static final double MEIA_ALTURA = 0.25D;

    public static final int SURGIR = 30;
    public static final int RECOLHER = 34;
    private static final int ESPERA_MAXIMA = 20 * 120;
    static final int ESCURO_EM = 44;
    static final int ESCURO_TICKS = 50;
    public static final int RUGIDO_EM = 94;
    private static final ResourceLocation TRAVA = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "pacto_trava");

    UUID alvo;
    private UUID nucleo;
    private String monolito;
    private int tempo;
    private float yawTravado;
    /** No cliente: ticks desde que a fase mudou. */
    public int tempoNaFase;

    public MaoEntity(EntityType<? extends MaoEntity> tipo, Level mundo) {
        super(tipo, mundo);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    void preparar(ServerPlayer jogador, NucleoEntity n, Vec3 centro) {
        this.alvo = jogador.getUUID();
        this.nucleo = n.getUUID();
        this.monolito = n.monolito;
        this.entityData.set(ALVO, jogador.getId());
        this.entityData.set(NUCLEO, new Vector3f((float) centro.x, (float) centro.y, (float) centro.z));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(FASE, (byte) 0);
        b.define(ALVO, -1);
        b.define(NUCLEO, new Vector3f());
    }

    public int fase() {
        return this.entityData.get(FASE);
    }

    public int alvoId() {
        return this.entityData.get(ALVO);
    }

    public Vec3 nucleo() {
        Vector3f v = this.entityData.get(NUCLEO);
        return new Vec3(v.x, v.y, v.z);
    }

    private void fase(int f) {
        this.entityData.set(FASE, (byte) f);
        this.tempo = 0;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> chave) {
        super.onSyncedDataUpdated(chave);
        if (FASE.equals(chave)) {
            this.tempoNaFase = 0;
        }
    }

    /** Onde fica a mao direita de quem esta de pe com o braco esticado para a frente (a animacao do pacto). */
    public static Vec3 maoDireita(Vec3 pes, float yaw) {
        float r = yaw * Mth.DEG_TO_RAD;
        double fx = -Mth.sin(r), fz = Mth.cos(r);
        double dx = -Mth.cos(r), dz = -Mth.sin(r);
        return pes.add(fx * 0.66D + dx * 0.33D, 1.36D, fz * 0.66D + dz * 0.33D);
    }

    // ------------------------------------------------------------------ tempo

    @Override
    public void tick() {
        super.tick();
        this.tempoNaFase++;
        if (this.level().isClientSide()) {
            return;
        }
        ServerLevel sm = (ServerLevel) this.level();
        tempo++;
        ServerPlayer p = alvo == null ? null : (ServerPlayer) sm.getPlayerByUUID(alvo);
        switch (fase()) {
            case 0 -> {
                if (tempo >= SURGIR) {
                    fase(1);
                    sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.BLOCKS, 1.5F, 0.6F);
                }
            }
            case 1 -> {
                if (p == null || !p.isAlive() || p.distanceToSqr(this) > 64.0D || tempo > ESPERA_MAXIMA) {
                    recolher(true);
                } else if (tempo % 60 == 0) {
                    sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 1.0F, 0.8F);
                }
            }
            case 2 -> agarrando(sm, p);
            case 3 -> {
                if (tempo >= RECOLHER) {
                    this.discard();
                }
            }
            default -> this.discard();
        }
    }

    private void agarrando(ServerLevel sm, ServerPlayer p) {
        if (p == null || !p.isAlive() || p.hasDisconnected()) {
            if (p != null) {
                soltar(p);
            }
            recolher(true);
            return;
        }
        // a palma vai ate a mao do jogador
        Vec3 alvoMao = maoDireita(p.position(), yawTravado);
        Vec3 agora = position().add(0, MEIA_ALTURA, 0);
        Vec3 novo = agora.lerp(alvoMao, Math.min(1.0D, 0.25D));
        this.setPos(novo.x, novo.y - MEIA_ALTURA, novo.z);
        if (tempo % 7 == 0 && tempo < ESCURO_EM + 10) {
            sm.playSound(null, p.getX(), p.getY() + 1, p.getZ(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1.2F,
                    0.6F + tempo * 0.012F);
        }
        if (tempo == 20 || tempo == 40 || tempo == 56 || tempo == 70 || tempo == 82) {
            sm.playSound(null, p.getX(), p.getY() + 1, p.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 2.0F, 0.6F);
        }
        if (tempo % 4 == 0) {
            sm.sendParticles(ParticleTypes.SCULK_CHARGE_POP, p.getX(), p.getY() + 1.0D + tempo / 90.0D, p.getZ(), 3,
                    0.25D, 0.4D, 0.25D, 0.01D);
        }
        if (tempo == ESCURO_EM) {
            PacketDistributor.sendToPlayer(p, new ArautoPayloads.Escuro(ESCURO_TICKS));
        }
        if (tempo == RUGIDO_EM) {
            soltar(p);
            // quem ja era Arauto (pacto conduzido pela staff) nao passa pelo casulo de novo
            Arauto.definir(p, Math.max(1, Arauto.nivel(p)), true);
            sm.sendParticles(ParticleTypes.SCULK_SOUL, p.getX(), p.getY() + 1.0D, p.getZ(), 30, 0.4D, 0.8D, 0.4D, 0.04D);
            rugido(sm.getServer());
            // o Monolito fica de pe (so cai num cerco); o Nucleo volta a esperar o proximo
            if (nucleo != null && sm.getEntity(nucleo) instanceof NucleoEntity n) {
                n.voltar();
            }
            ArautoLog.evento("Pacto", p.getGameProfile().getName() + " fez o pacto no Monolito " + monolito + " e virou Arauto.");
            Arauto.LOG.info("Arauto: {} fez o pacto no Monolito '{}'", p.getGameProfile().getName(), monolito);
            fase(3);
        }
    }

    /** O rugido que todo o servidor ouve, onde quer que esteja. */
    private static void rugido(net.minecraft.server.MinecraftServer servidor) {
        var roar = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.WARDEN_ROAR);
        var boom = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.WARDEN_SONIC_BOOM);
        Component titulo = Component.literal("Um Arauto despertou").withStyle(ChatFormatting.DARK_AQUA);
        for (ServerPlayer j : servidor.getPlayerList().getPlayers()) {
            long semente = j.getRandom().nextLong();
            j.connection.send(new ClientboundSoundPacket(roar, SoundSource.MASTER, j.getX(), j.getY(), j.getZ(), 1.0F, 0.5F, semente));
            j.connection.send(new ClientboundSoundPacket(boom, SoundSource.MASTER, j.getX(), j.getY(), j.getZ(), 0.35F, 0.5F, semente));
            j.connection.send(new ClientboundSetTitlesAnimationPacket(15, 60, 30));
            j.connection.send(new ClientboundSetSubtitleTextPacket(Component.empty()));
            j.connection.send(new ClientboundSetTitleTextPacket(titulo));
        }
    }

    // ------------------------------------------------------------------ tocar a mao

    @Override
    public InteractionResult interact(Player jogador, InteractionHand mao) {
        if (this.level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(jogador instanceof ServerPlayer p) || mao != InteractionHand.MAIN_HAND || fase() != 1) {
            return InteractionResult.PASS;
        }
        if (!p.getUUID().equals(alvo)) {
            NucleoEntity.sussurro(p, "A mão não se abre para você.");
            return InteractionResult.SUCCESS;
        }
        if (!p.getMainHandItem().isEmpty()) {
            NucleoEntity.sussurro(p, "Ela espera uma mão vazia.");
            return InteractionResult.SUCCESS;
        }
        comecar((ServerLevel) this.level(), p);
        return InteractionResult.SUCCESS;
    }

    void comecar(ServerLevel sm, ServerPlayer p) {
        Vec3 palma = position().add(0, MEIA_ALTURA, 0);
        double dx = palma.x - p.getX(), dz = palma.z - p.getZ();
        yawTravado = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        p.teleportTo(sm, p.getX(), p.getY(), p.getZ(), java.util.Set.of(), yawTravado, 15.0F);
        p.setYBodyRot(yawTravado);
        travar(p);
        fase(2);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new ArautoPayloads.Pacto(p.getId(), this.getId()));
        sm.playSound(null, getX(), getY(), getZ(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.PLAYERS, 2.0F, 0.6F);
        sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 1.2F, 1.2F);
    }

    private void recolher(boolean semPacto) {
        if (fase() == 3) {
            return;
        }
        fase(3);
        if (semPacto && nucleo != null && this.level() instanceof ServerLevel sm && sm.getEntity(nucleo) instanceof NucleoEntity n) {
            n.voltar();
        }
        this.level().playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_DIG, SoundSource.BLOCKS, 1.2F, 0.8F);
    }

    // ------------------------------------------------------------------ prender o jogador

    static void travar(ServerPlayer p) {
        AttributeModifier parar = new AttributeModifier(TRAVA, -1.0D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        var andar = p.getAttribute(Attributes.MOVEMENT_SPEED);
        var pular = p.getAttribute(Attributes.JUMP_STRENGTH);
        if (andar != null && !andar.hasModifier(TRAVA)) {
            andar.addTransientModifier(parar);
        }
        if (pular != null && !pular.hasModifier(TRAVA)) {
            pular.addTransientModifier(parar);
        }
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked = true;
    }

    /** Garante que a trava continua (sem empurrar a pessoa a cada vez, como {@link #travar}). */
    static void manter(ServerPlayer p) {
        var andar = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (andar != null && !andar.hasModifier(TRAVA)) {
            travar(p);
        }
    }

    static void soltar(ServerPlayer p) {
        var andar = p.getAttribute(Attributes.MOVEMENT_SPEED);
        var pular = p.getAttribute(Attributes.JUMP_STRENGTH);
        if (andar != null) {
            andar.removeModifier(TRAVA);
        }
        if (pular != null) {
            pular.removeModifier(TRAVA);
        }
    }

    @Override
    public void remove(RemovalReason motivo) {
        if (!this.level().isClientSide() && fase() == 2 && alvo != null
                && ((ServerLevel) this.level()).getPlayerByUUID(alvo) instanceof ServerPlayer p) {
            soltar(p);
        }
        super.remove(motivo);
    }

    // ------------------------------------------------------------------ entidade parada e intocavel

    @Override
    public boolean isPickable() {
        return fase() == 1;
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
        return d < 128.0D * 128.0D;
    }

    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        Vec3 n = nucleo();
        return super.getBoundingBoxForCulling().minmax(new net.minecraft.world.phys.AABB(n, n).inflate(2.0D)).inflate(2.0D);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }

    @SuppressWarnings("unused")
    private static SoundEvent som(SoundEvent s) {
        return s;
    }
}
