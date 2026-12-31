package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Nivel 4, Rapina: asas de sculk. No voo estavel ele paira e anda pelo ar para qualquer lado (dois toques no pulo); no de
 * rapina ele plana livre, sem impulso, com a velocidade que a queda da. Leva nas garras um jogador com ate
 * 5 coracoes, e o solta se perder 2 coracoes enquanto o carrega.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
final class Rapina {
    static final float VIDA_DA_PRESA = 10.0F;
    private static final float DANO_QUE_SOLTA = 4.0F;
    private static final float VELOCIDADE = 0.042F, NORMAL = 0.05F;
    private static final int RECARGA = 40;
    /** Marca no jogador: a permissao de voar foi dada por nos (e so essa nos tiramos). */
    private static final String DEMOS = "csmp_rapina_voo";

    private static final class Presa {
        GarraEntity garra;
        float dano;
    }

    private static final Map<UUID, Presa> LEVANDO = new HashMap<>();
    private static final Map<UUID, Long> PRONTO = new HashMap<>();

    private Rapina() {}

    static void limpar() {
        LEVANDO.clear();
        PRONTO.clear();
    }

    // ------------------------------------------------------------------ voar

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        boolean rapina = Formas.forma(p) == Formas.RAPINA;
        boolean livre = rapina && Formas.livre(p);
        if (livre && Formas.modo(p) == 0) {
            if (!p.getAbilities().mayfly) {
                p.getAbilities().mayfly = true;
                p.getAbilities().setFlyingSpeed(VELOCIDADE);
                p.getPersistentData().putBoolean(DEMOS, true);
                p.onUpdateAbilities();
            }
        } else {
            tirarVoo(p);
        }
        Presa a = LEVANDO.get(p.getUUID());
        if (a != null) {
            if (!livre || a.garra.isRemoved() || a.garra.level() != p.level() || a.garra.getPassengers().isEmpty()) {
                soltar(p, false);
            } else {
                p.fallDistance = 0.0F;
            }
        }
    }

    private static void tirarVoo(ServerPlayer p) {
        if (!p.getPersistentData().getBoolean(DEMOS)) {
            return;
        }
        p.getPersistentData().remove(DEMOS);
        p.getAbilities().setFlyingSpeed(NORMAL);
        if (!p.isCreative() && !p.isSpectator()) {
            p.getAbilities().mayfly = false;
            p.getAbilities().flying = false;
        }
        p.onUpdateAbilities();
    }

    static void trocarModo(ServerPlayer p) {
        if (Formas.forma(p) != Formas.RAPINA || !Formas.livre(p)) {
            return;
        }
        boolean noAr = !p.onGround() && !p.isInWater() && !p.isPassenger();
        int novo = 1 - Formas.modo(p);
        p.getPersistentData().putInt(Formas.MODO, novo);
        if (novo == 1) {
            boolean pairava = p.getAbilities().flying;
            tirarVoo(p);
            if (p.isCreative()) {
                p.getAbilities().flying = false;
                p.onUpdateAbilities();
            }
            if (noAr) {
                p.startFallFlying();
                if (pairava) {
                    // sai do lugar ja com velocidade de voo
                    p.setDeltaMovement(p.getDeltaMovement().add(p.getLookAngle().scale(0.7D)));
                    p.hurtMarked = true;
                }
            }
            NucleoEntity.sussurro(p, "Voo de rapina.");
        } else {
            boolean voava = p.isFallFlying();
            if (voava) {
                p.stopFallFlying();
            }
            if (!p.getAbilities().mayfly) {
                p.getPersistentData().putBoolean(DEMOS, true);
                p.getAbilities().setFlyingSpeed(VELOCIDADE);
            }
            p.getAbilities().mayfly = true;
            p.getAbilities().flying = noAr;
            p.onUpdateAbilities();
            NucleoEntity.sussurro(p, "Voo estável.");
        }
        Formas.sincronizar(p.server, false);
    }

    /** Perdeu a forma, saiu do jogo: solta a presa e devolve o voo normal. */
    static void parar(ServerPlayer p) {
        soltar(p, false);
        tirarVoo(p);
    }

    /** Quem tem asas nao se quebra no chao nem na parede. */
    @SubscribeEvent
    public static void queda(LivingIncomingDamageEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p) {
            if ((evento.getSource().is(DamageTypes.FALL) || evento.getSource().is(DamageTypes.FLY_INTO_WALL))
                    && Formas.forma(p) == Formas.RAPINA) {
                evento.setCanceled(true);
            }
            // preso nas garras, raspar numa parede nao sufoca
            if (evento.getSource().is(DamageTypes.IN_WALL) && p.getVehicle() instanceof GarraEntity) {
                evento.setCanceled(true);
            }
        }
    }

    // ------------------------------------------------------------------ a presa

    static boolean leva(ServerPlayer p) {
        return LEVANDO.containsKey(p.getUUID());
    }

    static void capturar(ServerPlayer p, LivingEntity e) {
        if (leva(p) || !(e instanceof ServerPlayer alvo)) {
            return;
        }
        if (!Formas.presa(alvo) || alvo.getVehicle() instanceof GarraEntity || p.isPassenger()) {
            NucleoEntity.sussurro(p, "As garras não o alcançam.");
            return;
        }
        if (alvo.getHealth() > VIDA_DA_PRESA) {
            NucleoEntity.sussurro(p, "Forte demais para ser levado.");
            return;
        }
        if (PRONTO.getOrDefault(p.getUUID(), 0L) > p.level().getGameTime()) {
            return;
        }
        GarraEntity g = new GarraEntity(CsmpRegistro.GARRA.get(), p.level());
        g.dono(p);
        g.setPos(alvo.position());
        p.level().addFreshEntity(g);
        alvo.stopRiding();
        if (!alvo.startRiding(g, true)) {
            g.discard();
            return;
        }
        Presa a = new Presa();
        a.garra = g;
        LEVANDO.put(p.getUUID(), a);
        var m = p.serverLevel();
        m.playSound(null, alvo.blockPosition(), SoundEvents.PHANTOM_BITE, SoundSource.PLAYERS, 1.4F, 0.6F);
        m.playSound(null, alvo.blockPosition(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.PLAYERS, 1.2F, 0.7F);
        m.sendParticles(ParticleTypes.SCULK_CHARGE_POP, alvo.getX(), alvo.getY() + 1.4D, alvo.getZ(), 14, 0.3D, 0.3D, 0.3D, 0.03D);
        NucleoEntity.sussurro(alvo, "As garras se fecham. Só outra pessoa pode te soltar.");
        ArautoPayloads.enviar(p, new FormaPayloads.Estado(0, 0, true));
    }

    static void soltar(ServerPlayer p, boolean ferido) {
        Presa a = LEVANDO.remove(p.getUUID());
        if (a == null) {
            return;
        }
        PRONTO.put(p.getUUID(), p.level().getGameTime() + RECARGA);
        a.garra.soltar();
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 1.2F, 0.7F);
        if (ferido) {
            NucleoEntity.sussurro(p, "A dor abre as garras.");
        }
        ArautoPayloads.enviar(p, new FormaPayloads.Estado(0, 0, false));
    }

    @SubscribeEvent
    public static void feriu(LivingDamageEvent.Post evento) {
        if (evento.getEntity() instanceof ServerPlayer p) {
            Presa a = LEVANDO.get(p.getUUID());
            if (a != null) {
                a.dano += evento.getNewDamage();
                if (a.dano >= DANO_QUE_SOLTA - 0.01F) {
                    soltar(p, true);
                }
            }
        }
    }

    private static boolean levado(net.minecraft.world.entity.Entity e) {
        return e instanceof net.minecraft.world.entity.player.Player p && p.getVehicle() instanceof GarraEntity g && !g.isRemoved();
    }

    /** Quem esta nas garras nao fere quem o leva, com arma nenhuma (pedido do lider, 31/12). */
    @SubscribeEvent
    public static void presaFere(LivingIncomingDamageEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p) {
            Presa a = LEVANDO.get(p.getUUID());
            var autor = evento.getSource().getEntity();
            if (a != null && autor != null && autor.getVehicle() == a.garra) {
                evento.setCanceled(true);
            }
        }
    }

    /** Nem bate, nem usa itens (a perola e o fruto do coro soltariam). */
    @SubscribeEvent
    public static void presaBate(net.neoforged.neoforge.event.entity.player.AttackEntityEvent evento) {
        if (levado(evento.getEntity())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void presaUsa(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem evento) {
        if (levado(evento.getEntity())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void presaUsaBloco(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock evento) {
        if (levado(evento.getEntity())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void presaMexe(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract evento) {
        if (levado(evento.getEntity())) {
            evento.setCanceled(true);
        }
    }

    /** Agachar nao abre as garras (teleportes, morte e sair do jogo continuam soltando). */
    @SubscribeEvent
    public static void descer(EntityMountEvent evento) {
        if (evento.isDismounting() && !evento.getLevel().isClientSide() && evento.getEntityMounting() instanceof ServerPlayer a
                && evento.getEntityBeingMounted() instanceof GarraEntity g && g.segura() && a.isAlive() && a.isShiftKeyDown()) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void dimensao(PlayerEvent.PlayerChangedDimensionEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p) {
            soltar(p, false);
        }
    }

    /** Onde fica quem ele leva: pendurado embaixo no voo, na frente dele no chao, sempre do lado de ca das paredes. */
    static Vec3 lugar(net.minecraft.world.entity.player.Player p) {
        Vec3 frente = Vec3.directionFromRotation(0.0F, p.getYRot());
        boolean chao = p.onGround();
        Vec3 meio = p.position().add(0.0D, p.getBbHeight() * 0.5D, 0.0D);
        Vec3 quer = chao ? p.position().add(frente.scale(0.9D)) : p.position().add(frente.scale(0.15D)).add(0.0D, -1.75D, 0.0D);
        if (chao) {
            quer = quer.add(0.0D, 0.05D, 0.0D);
        }
        var bate = p.level().clip(new net.minecraft.world.level.ClipContext(meio, quer, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, p));
        if (bate.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
            return quer;
        }
        Vec3 volta = meio.subtract(quer).normalize().scale(chao ? 0.35D : 0.05D);
        return bate.getLocation().add(volta);
    }
}
