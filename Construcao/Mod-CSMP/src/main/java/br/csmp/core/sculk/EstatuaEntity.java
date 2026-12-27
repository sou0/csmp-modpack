package br.csmp.core.sculk;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * A estatua de sculk de quem saiu do jogo: fica no lugar dele, com a mesma pose e o mesmo sculk, e guarda os itens
 * dele (ver {@link EstatuaNoMundo}). Some sozinha quando o dono volta ou e curado. Nao apanha nem se mexe.
 */
public class EstatuaEntity extends Entity {
    private static final EntityDataAccessor<Optional<UUID>> DONO =
            SynchedEntityData.defineId(EstatuaEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> NOME =
            SynchedEntityData.defineId(EstatuaEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> TEXTURA =
            SynchedEntityData.defineId(EstatuaEntity.class, EntityDataSerializers.STRING);
    /** Para onde a cabeca ficou virada: giro (em relacao ao corpo) e inclinacao. */
    private static final EntityDataAccessor<Float> GIRO =
            SynchedEntityData.defineId(EstatuaEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> INCLINA =
            SynchedEntityData.defineId(EstatuaEntity.class, EntityDataSerializers.FLOAT);

    public EstatuaEntity(EntityType<? extends EstatuaEntity> tipo, Level mundo) {
        super(tipo, mundo);
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(DONO, Optional.empty());
        b.define(NOME, "");
        b.define(TEXTURA, "");
        b.define(GIRO, 0.0F);
        b.define(INCLINA, 0.0F);
    }

    void cabeca(float giro, float inclina) {
        this.entityData.set(GIRO, net.minecraft.util.Mth.clamp(giro, -75.0F, 75.0F));
        this.entityData.set(INCLINA, net.minecraft.util.Mth.clamp(inclina, -90.0F, 90.0F));
    }

    float giro() {
        return this.entityData.get(GIRO);
    }

    float inclina() {
        return this.entityData.get(INCLINA);
    }

    void dono(UUID id, String nome, String textura) {
        this.entityData.set(DONO, Optional.of(id));
        this.entityData.set(NOME, nome);
        this.entityData.set(TEXTURA, textura == null ? "" : textura);
    }

    public UUID dono() {
        return this.entityData.get(DONO).orElse(null);
    }

    public String nome() {
        return this.entityData.get(NOME);
    }

    /** A skin do dono como o servidor a conhecia (propriedade "textures"); vazio se nao havia. */
    public String textura() {
        return this.entityData.get(TEXTURA);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && this.tickCount % 20 == 0 && level() instanceof ServerLevel nivel
                && !EstatuaNoMundo.continua(nivel.getServer(), this)) {
            this.discard();
        }
    }

    @Override
    public InteractionResult interact(Player jogador, InteractionHand mao) {
        if (mao != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!level().isClientSide()) {
            net.minecraft.world.item.ItemStack item = jogador.getItemInHand(mao);
            if (item.is(br.csmp.core.CsmpRegistro.FRASCO_DE_LUZ.get()) && jogador instanceof net.minecraft.server.level.ServerPlayer j
                    && dono() != null && EstatuaSculk.curarComFrasco(j, dono())) {
                item.consume(1, jogador);
                return InteractionResult.CONSUME;
            }
            EstatuaNoMundo.saquear(jogador, this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean skipAttackInteraction(Entity quem) {
        return true;
    }

    @Override
    public boolean hurt(DamageSource fonte, float dano) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Dono")) {
            dono(tag.getUUID("Dono"), tag.getString("Nome"), tag.getString("Textura"));
        }
        cabeca(tag.getFloat("Giro"), tag.getFloat("Inclina"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        UUID id = dono();
        if (id != null) {
            tag.putUUID("Dono", id);
            tag.putString("Nome", nome());
            tag.putString("Textura", textura());
            tag.putFloat("Giro", giro());
            tag.putFloat("Inclina", inclina());
        }
    }
}
