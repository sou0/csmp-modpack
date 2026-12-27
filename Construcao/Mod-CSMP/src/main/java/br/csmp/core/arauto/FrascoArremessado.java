package br.csmp.core.arauto;

import br.csmp.core.CsmpRegistro;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/**
 * O Frasco de Luz Liquida arremessado: quando quebra, purifica os Arautos caidos que estiverem por perto (Juizo) e
 * cura o sculk em volta: cada bloco volta a ser o que era ({@link br.csmp.core.mundo.ManchasDeSculk}).
 */
public class FrascoArremessado extends ThrowableItemProjectile {
    /** Raio em que o frasco purifica Arautos caidos. */
    private static final double RAIO_PURIFICAR = 4.0D;

    public FrascoArremessado(EntityType<? extends FrascoArremessado> tipo, Level mundo) {
        super(tipo, mundo);
    }

    public FrascoArremessado(Level mundo, LivingEntity dono) {
        super(CsmpRegistro.FRASCO_ARREMESSADO.get(), dono, mundo);
    }

    @Override
    protected Item getDefaultItem() {
        return CsmpRegistro.FRASCO_DE_LUZ.get();
    }

    @Override
    protected double getDefaultGravity() {
        return 0.05D;
    }

    @Override
    protected void onHit(HitResult resultado) {
        super.onHit(resultado);
        if (!(level() instanceof ServerLevel mundo)) {
            return;
        }
        ServerPlayer quem = getOwner() instanceof ServerPlayer p ? p : null;
        for (ServerPlayer alvo : mundo.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(RAIO_PURIFICAR))) {
            if (Juizo.caido(alvo)) {
                Juizo.purificar(alvo, quem);
            }
        }
        // estatuas de sculk, de quem esta no jogo ou nao
        for (ServerPlayer alvo : mundo.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(RAIO_PURIFICAR))) {
            br.csmp.core.sculk.EstatuaSculk.curarComFrasco(quem, alvo.getUUID());
        }
        for (var estatua : mundo.getEntitiesOfClass(br.csmp.core.sculk.EstatuaEntity.class, getBoundingBox().inflate(RAIO_PURIFICAR))) {
            if (estatua.dono() != null) {
                br.csmp.core.sculk.EstatuaSculk.curarComFrasco(quem, estatua.dono());
            }
        }
        br.csmp.core.mundo.ManchasDeSculk.purificar(mundo, blockPosition(), quem);
        // a onda de luz no chao, ate onde a cura e na hora
        for (int i = 0; i < 72; i++) {
            double a = Math.PI * 2.0D * i / 72.0D;
            mundo.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 0.3D, getZ(), 0, Math.cos(a), 0.02D, Math.sin(a), 0.42D);
        }
        mundo.sendParticles(ParticleTypes.END_ROD, getX(), getY(), getZ(), 40, 0.6D, 0.6D, 0.6D, 0.08D);
        mundo.sendParticles(ParticleTypes.GLOW, getX(), getY(), getZ(), 25, 0.8D, 0.8D, 0.8D, 0.05D);
        mundo.playSound(null, blockPosition(), SoundEvents.SPLASH_POTION_BREAK, SoundSource.PLAYERS, 1.0F, 1.1F);
        mundo.playSound(null, blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8F, 1.4F);
        discard();
    }
}
