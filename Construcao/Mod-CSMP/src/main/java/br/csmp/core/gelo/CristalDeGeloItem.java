package br.csmp.core.gelo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * O Cristal de Gelo do Homem de Gelo: segurando o botao direito, ele junta o frio na mao e solta um sopro.
 * Os fragmentos saem da altura da mao e se abrem para a frente, para nunca tapar a visao de quem usa.
 */
public class CristalDeGeloItem extends Item {
    /** Ticks juntando o frio antes de o sopro sair. */
    public static final int CARGA = 7;
    private static final double ALCANCE = 11.0;
    // O sopro junta frio no alvo a cada meio segundo (o jogo tira 20 nesse tempo) e prende em 140.
    /** Fora dos biomas de gelo: 4 golpes para prender, por 1,5 s. */
    private static final int FRIO_FRACO = 50;
    private static final int PRESO_FRACO = 30;
    /** Nos biomas de gelo: 2 golpes, por 3 s (5 s na nevasca). */
    private static final int FRIO_FORTE = 80;
    private static final int PRESO_FORTE = 60;
    private static final int PRESO_NEVASCA = 100;
    /** Cosseno do meio angulo do cone que congela a agua (25 graus). */
    private static final double ABERTURA = 0.906;

    public CristalDeGeloItem(Properties propriedades) {
        super(propriedades);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level mundo, Player jogador, InteractionHand mao) {
        ItemStack pilha = jogador.getItemInHand(mao);
        // so o servidor sabe quem e o Homem de Gelo; no cliente a animacao comeca na hora
        if (!mundo.isClientSide && !HomemDeGelo.ehHomemDeGelo(jogador) && !jogador.isCreative()) {
            return InteractionResultHolder.fail(pilha);
        }
        jogador.startUsingItem(mao);
        return InteractionResultHolder.consume(pilha);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack pilha) {
        return UseAnim.NONE;   // a animacao e a nossa (ver GeloCliente)
    }

    @Override
    public int getUseDuration(ItemStack pilha, LivingEntity quem) {
        return 72000;
    }

    @Override
    public void onUseTick(Level mundo, LivingEntity quem, ItemStack pilha, int restante) {
        if (!(mundo instanceof ServerLevel nivel) || !(quem instanceof ServerPlayer jogador)) {
            return;
        }
        int t = getUseDuration(pilha, quem) - restante;
        Vec3 olhar = jogador.getLookAngle();
        Vec3 lado = olhar.cross(new Vec3(0, 1, 0));
        lado = lado.lengthSqr() < 1.0E-4 ? Vec3.ZERO : lado.normalize();
        double destro = jogador.getUsedItemHand() == InteractionHand.MAIN_HAND ? 1.0 : -1.0;
        Vec3 boca = jogador.getEyePosition().add(olhar.scale(0.9)).add(lado.scale(0.32 * destro)).add(0, -0.38, 0);

        if (t < CARGA) {   // o frio se juntando na mao
            double raio = 0.55 * (1.0 - (double) t / CARGA) + 0.1;
            for (int i = 0; i < 4; i++) {
                double a = t * 0.9 + i * Math.PI / 2;
                mostrar(nivel, ParticleTypes.SNOWFLAKE, boca.x + Math.cos(a) * raio, boca.y + Math.sin(a) * raio * 0.6,
                        boca.z + Math.sin(a) * raio, 1, 0, 0, 0, 0);
            }
            if (t == 1) {
                tocar(nivel, boca, SoundEvents.PLAYER_HURT_FREEZE, 0.8F, 0.6F);
            }
            return;
        }

        boolean nevasca = HomemDeGelo.naNevasca(jogador);
        // o sopro: flocos em cone, lascas de gelo no meio e nevoa so la na frente
        for (int i = 0; i < (nevasca ? 14 : 9); i++) {
            jato(nivel, ParticleTypes.SNOWFLAKE, boca, olhar, 0.17, 0.75);
        }
        for (int i = 0; i < 2; i++) {
            jato(nivel, ParticleTypes.ITEM_SNOWBALL, boca.add(olhar.scale(0.8)), olhar, 0.22, 0.5);
        }
        jato(nivel, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState()),
                boca.add(olhar.scale(1.2)), olhar, 0.25, 0.9);
        if (t % 2 == 0) {
            Vec3 longe = boca.add(olhar.scale(3.5 + jogador.getRandom().nextDouble() * 3.0));
            mostrar(nivel, ParticleTypes.POOF, longe.x, longe.y, longe.z, 2, 0.35, 0.3, 0.35, 0.02);
        }
        if (t % 9 == CARGA % 9) {
            tocar(nivel, boca, SoundEvents.BREEZE_SLIDE, 0.9F, 0.55F);
            tocar(nivel, boca, SoundEvents.POWDER_SNOW_BREAK, 0.8F, 1.4F);
        }
        if (t % 17 == 0) {
            tocar(nivel, boca, SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, 1.7F);
        }

        if (t % 2 == 0) {
            congelarAgua(nivel, jogador.getEyePosition(), olhar);
        }
        if (t % 10 == CARGA % 10) {
            golpear(nivel, jogador, olhar, nevasca);
        }
    }

    private static void jato(ServerLevel nivel, ParticleOptions particula, Vec3 de, Vec3 olhar, double abertura,
            double forca) {
        var sorte = nivel.getRandom();
        Vec3 dir = olhar.add(sorte.nextGaussian() * abertura * 0.6, sorte.nextGaussian() * abertura * 0.6,
                sorte.nextGaussian() * abertura * 0.6).normalize();
        // quantidade 0: os tres numeros seguintes viram a direcao da particula
        mostrar(nivel, particula, de.x, de.y, de.z, 0, dir.x, dir.y, dir.z, forca);
    }

    /**
     * Manda as particulas com "forcar" ligado: sem isso, quem joga com particulas no minimo quase nao ve o sopro
     * (o jogo descarta a maior parte das particulas que vem do servidor). So para quem esta a ate 48 blocos.
     */
    static void mostrar(ServerLevel nivel, ParticleOptions particula, double x, double y, double z, int n,
            double dx, double dy, double dz, double forca) {
        for (ServerPlayer quem : nivel.players()) {
            if (quem.distanceToSqr(x, y, z) < 48 * 48) {
                nivel.sendParticles(quem, particula, true, x, y, z, n, dx, dy, dz, forca);
            }
        }
    }

    private static void golpear(ServerLevel nivel, ServerPlayer jogador, Vec3 olhar, boolean nevasca) {
        boolean forte = HomemDeGelo.noBiomaDeGelo(jogador);
        float dano = (nevasca ? 6.0F : HomemDeGelo.danoDoSopro(jogador)) * GeloNoCorpo.forca(jogador);
        GeloNoCorpo.usar(jogador, GeloNoCorpo.POR_SOPRO);
        Vec3 olhos = jogador.getEyePosition();
        for (LivingEntity alvo : nivel.getEntitiesOfClass(LivingEntity.class, jogador.getBoundingBox().inflate(ALCANCE))) {
            if (alvo == jogador || !alvo.isAlive()) continue;
            if (alvo instanceof OwnableEntity pet && jogador.getUUID().equals(pet.getOwnerUUID())) continue;
            Vec3 ate = alvo.getBoundingBox().getCenter().subtract(olhos);
            double longe = ate.length();
            if (longe > ALCANCE || longe < 1.0E-3) continue;
            // cone que abre: de perto pega quase qualquer angulo, de longe precisa estar na mira
            double folga = Math.max(0.0, olhar.dot(ate) / longe);
            if (folga < 0.86 && ate.subtract(olhar.scale(olhar.dot(ate))).length() > alvo.getBbWidth() + 0.6) continue;
            if (olhar.dot(ate) <= 0 || !jogador.hasLineOfSight(alvo)) continue;
            if (alvo instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            alvo.hurt(jogador.damageSources().source(net.minecraft.world.damagesource.DamageTypes.FREEZE, jogador), dano);
            // o frio junta mesmo quando o golpe cai na invencibilidade de meio segundo depois do anterior
            if (!alvo.isAlive() || !alvo.canFreeze() || (alvo instanceof ServerPlayer outro && HomemDeGelo.ehHomemDeGelo(outro))) continue;
            int cheio = alvo.getTicksRequiredToFreeze();
            alvo.setTicksFrozen(forte ? Math.min(alvo.getTicksFrozen() + FRIO_FORTE, cheio + 200)
                    : Math.max(alvo.getTicksFrozen(), Math.min(alvo.getTicksFrozen() + FRIO_FRACO, cheio)));
            alvo.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, forte ? 60 : 40, nevasca ? 3 : forte ? 2 : 0));
            Congelado.particulas(nivel, ParticleTypes.SNOWFLAKE, alvo, 14, 0.03);
            // depois de levar o sopro por um tempo (frio cheio) fica preso num bloco de gelo
            if (alvo.isFullyFrozen()) {
                Congelado.congelar(nivel, alvo, nevasca ? PRESO_NEVASCA : forte ? PRESO_FORTE : PRESO_FRACO, forte);
            }
        }
    }

    /**
     * Toda a agua dentro do cone do sopro vira gelo por uns segundos, como no cristal original: da para congelar
     * um caminho largo mesmo passando voando de elytra por cima.
     */
    private static void congelarAgua(ServerLevel nivel, Vec3 olhos, Vec3 olhar) {
        int r = (int) Math.ceil(ALCANCE);
        BlockPos base = BlockPos.containing(olhos);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    p.set(base.getX() + dx, base.getY() + dy, base.getZ() + dz);
                    double x = p.getX() + 0.5 - olhos.x;
                    double y = p.getY() + 1.0 - olhos.y;   // a superficie da agua
                    double z = p.getZ() + 0.5 - olhos.z;
                    double longe = Math.sqrt(x * x + y * y + z * z);
                    if (longe > ALCANCE || x * olhar.x + y * olhar.y + z * olhar.z < longe * ABERTURA) continue;
                    var estado = nivel.getBlockState(p);
                    if (estado.getBlock() != Blocks.WATER || !estado.getFluidState().isSource()
                            || !nivel.getBlockState(p.above()).isAir()) continue;
                    BlockPos fixo = p.immutable();
                    nivel.setBlockAndUpdate(fixo, Blocks.FROSTED_ICE.defaultBlockState());
                    nivel.scheduleTick(fixo, Blocks.FROSTED_ICE, 120 + nivel.getRandom().nextInt(40));
                }
            }
        }
    }

    private static void tocar(ServerLevel nivel, Vec3 onde, SoundEvent som, float volume, float tom) {
        nivel.playSound(null, onde.x, onde.y, onde.z, som, SoundSource.PLAYERS, volume, tom);
    }
}
