package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;

import br.csmp.core.arauto.ArautoPoderes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A Pureza toma alguem para si: a pessoa cai de joelho (ou, no nivel 4, se curva), e erguida no ar, um feixe enorme a atinge, a aparencia muda dentro da luz e ela
 * desce. Na escolha (nivel 1) o feixe e o dobro do comum; no nivel 4, tudo e maior e dura mais. O nivel ja vale (e fica
 * salvo) desde o comeco; ninguem se machuca no meio.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
final class Ascensao {
    /** Em ticks: quando sai do chao, quando chega ao alto, quando o feixe parte (leva 16 para chegar), quando muda, quando desce, quando pisa e quando acaba. */
    record Tempos(double altura, float forca, int parte, int sobe, int feixe, int muda, int desce, int pisa, int fim) {}

    static final Tempos ESCOLHA = new Tempos(6.0D, 2.0F, 28, 74, 62, 110, 146, 188, 214);
    static final Tempos FINAL = new Tempos(11.0D, 3.8F, 34, 104, 92, 137, 226, 286, 314);
    private static final int DESCIDA_DO_FEIXE = 16;

    private static final class Subida {
        ServerPlayer p;
        ServerLevel mundo;
        Vec3 chao;
        double altura;
        Tempos q;
        int de;
        int para;
        int t;
        CarregadorDeLuz luz;
    }

    private static final Map<UUID, Subida> VIVAS = new HashMap<>();

    private Ascensao() {}

    /** Qual das duas cenas dura {@code ticks} (o cliente so recebe a duracao). */
    static Tempos tempos(int ticks) {
        return ticks >= FINAL.fim ? FINAL : ESCOLHA;
    }

    static boolean subindo(ServerPlayer p) {
        return VIVAS.containsKey(p.getUUID());
    }

    /** Falso se nao da para fazer agora (morto, espectador, no meio de um teleporte). */
    static boolean comecar(ServerPlayer p, int de, int para) {
        Subida antiga = VIVAS.get(p.getUUID());
        if (antiga != null) {
            antiga.para = para;
            return antiga.t < antiga.q.muda;
        }
        if (!p.isAlive() || p.isSpectator() || p.hasDisconnected() || TeleportePureza.viajando(p)
                || br.csmp.core.mundo.TeleporteSculk.viajando(p) || br.csmp.core.sculk.EstatuaSculk.preso(p.getUUID())) {
            return false;
        }
        Subida s = new Subida();
        s.p = p;
        s.mundo = p.serverLevel();
        s.chao = p.position();
        s.q = para >= Puro.MAXIMO ? FINAL : ESCOLHA;
        s.altura = espaco(s.mundo, s.chao, s.q.altura);
        s.de = de;
        s.para = para;
        p.stopRiding();
        p.stopUsingItem();
        p.closeContainer();
        if (p.isSleeping()) {
            p.stopSleeping();
        }
        VIVAS.put(p.getUUID(), s);
        s.luz = TeleportePureza.montar(s.mundo, s.chao, p);
        PuroPoderes.mostrar(p, PuroPoderes.ASCENDE, s.q.fim);
        return true;
    }

    /** Quanto da para subir sem bater a cabeca. */
    private static double espaco(ServerLevel mundo, Vec3 chao, double quer) {
        BlockPos pes = BlockPos.containing(chao.x, chao.y + 0.01D, chao.z);
        for (int i = 2; i <= quer + 1; i++) {
            BlockPos b = pes.above(i);
            if (!mundo.getBlockState(b).getCollisionShape(mundo, b).isEmpty()) {
                return Math.max(0.0D, i - 2.2D);
            }
        }
        return quer;
    }

    /** O nivel que os outros veem: o antigo, ate a luz esconder a mudanca. */
    static int visto(ServerPlayer p, int nivel) {
        Subida s = VIVAS.get(p.getUUID());
        return s != null && s.t < s.q.muda ? s.de : nivel;
    }

    static void cancelar(ServerPlayer p) {
        Subida s = VIVAS.remove(p.getUUID());
        if (s != null) {
            soltar(s);
            PuroPoderes.mostrar(p, PuroPoderes.ASCENDE, 0);
        }
    }

    /** Tira da luz e poe no chao de onde saiu. */
    private static void soltar(Subida s) {
        if (s.luz != null) {
            s.luz.livre = true;
            s.p.stopRiding();
            s.luz.discard();
            s.luz = null;
        }
        if (s.p.isAlive() && s.p.serverLevel() == s.mundo) {
            s.p.teleportTo(s.chao.x, s.chao.y, s.chao.z);
            s.p.setDeltaMovement(Vec3.ZERO);
        }
        s.p.fallDistance = 0.0F;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        for (Subida s : new ArrayList<>(VIVAS.values())) {
            ServerPlayer p = s.p;
            if (p.isRemoved() || !p.isAlive() || p.isSpectator() || p.serverLevel() != s.mundo) {
                VIVAS.remove(p.getUUID());
                soltar(s);
                Puro.sincronizar(p.server);
                continue;
            }
            s.t++;
            passo(s);
            if (s.t >= s.q.fim) {
                VIVAS.remove(p.getUUID());
                soltar(s);
            }
        }
    }

    private static void passo(Subida s) {
        Tempos q = s.q;
        int t = s.t;
        boolean grande = q == FINAL;
        double sobe = suave((t - q.parte) / (double) (q.sobe - q.parte)) - suave((t - q.desce) / (double) (q.pisa - q.desce));
        double balanco = t > q.sobe && t < q.desce ? 0.12D * Math.sin((t - q.sobe) * 0.11D) : 0.0D;
        Vec3 onde = s.chao.add(0.0D, Math.max(0.0D, s.altura * sobe + Math.min(balanco, s.altura)), 0.0D);
        if (s.luz == null || s.luz.isRemoved()) {
            s.luz = TeleportePureza.montar(s.mundo, onde, s.p);
        } else {
            s.luz.setPos(onde.x, onde.y, onde.z);
            if (s.p.getVehicle() != s.luz) {
                s.p.startRiding(s.luz, true);
            }
        }
        s.p.fallDistance = 0.0F;
        int bate = q.feixe + DESCIDA_DO_FEIXE;
        if (t == 1) {
            som(s, SoundEvents.BEACON_ACTIVATE, 1.8F, 0.9F);
            som(s, SoundEvents.BELL_RESONATE, 2.0F, 0.9F);
        }
        if (t < q.feixe && t % 6 == 0) {
            som(s, SoundEvents.AMETHYST_BLOCK_CHIME, 1.8F, 0.6F + 0.9F * t / q.feixe);
        }
        if (t < bate) {
            // fios de luz sobem girando em volta dele, cada vez mais juntos
            double raio = Mth.lerp(t / (double) bate, grande ? 4.0D : 2.6D, 0.7D);
            for (int i = 0; i < (grande ? 5 : 3); i++) {
                double a = t * 0.24D + i * Math.PI * 2.0D / (grande ? 5 : 3);
                s.mundo.sendParticles(ParticleTypes.END_ROD, s.chao.x + Math.cos(a) * raio,
                        s.chao.y + (onde.y - s.chao.y + 2.0D) * ((t * 0.045D + i * 0.21D) % 1.0D), s.chao.z + Math.sin(a) * raio, 1, 0, 0, 0, 0.005D);
            }
        }
        if (t == q.feixe) {
            PuroPoderes.feixe(s.mundo, s.chao, q.muda - q.feixe + 22, q.forca);   // apaga logo depois de ele mudar, para se ver o corpo novo
            ArautoPoderes.luz(s.mundo, s.chao.x, s.chao.y, s.chao.z, 2.5D * q.forca, q.desce - q.feixe);
            som(s, SoundEvents.BEACON_POWER_SELECT, 3.0F, 0.6F);
            som(s, SoundEvents.TRIDENT_THUNDER.value(), 2.0F, grande ? 0.9F : 1.3F);
        }
        if (t == bate) {
            ImpactoPureza.bater(s.mundo, s.chao, s.p.getUUID());
            som(s, SoundEvents.BEACON_AMBIENT, 3.0F, 1.5F);
        }
        if (grande && t > bate && t < q.desce && (t - bate) % 24 == 0) {
            // no ultimo nivel o feixe pulsa: mais uma batida de luz a cada segundo
            som(s, SoundEvents.BELL_BLOCK, 3.0F, 0.5F + (t - bate) * 0.006F);
            s.mundo.sendParticles(ParticleTypes.END_ROD, onde.x, onde.y + 1.0D, onde.z, 60, 0.2D, 0.4D, 0.2D, 0.35D);
        }
        if (t == q.muda - 8) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(s.p, new PurezaPayloads.Clarao(grande ? 50 : 30));
        }
        if (t > bate && t < q.muda && t % Math.max(2, 9 - (t - bate) / 5) == 0) {
            // o coracao dele, cada vez mais depressa
            som(s, SoundEvents.WARDEN_HEARTBEAT, 1.6F, 1.2F + 0.6F * (t - bate) / (q.muda - bate));
        }
        if (t == q.pisa) {
            if (grande) {
                ImpactoPureza.bater(s.mundo, s.chao, s.p.getUUID());
            } else {
                som(s, SoundEvents.AMETHYST_BLOCK_RESONATE, 2.0F, 0.7F);
                s.mundo.sendParticles(ParticleTypes.WAX_ON, s.chao.x, s.chao.y + 0.15D, s.chao.z, 30, 0.7D, 0.05D, 0.7D, 0.3D);
            }
        }
        if (t == q.muda) {
            som(s, SoundEvents.TOTEM_USE, grande ? 1.6F : 1.1F, grande ? 0.8F : 1.3F);
            som(s, SoundEvents.BELL_BLOCK, 3.0F, grande ? 0.5F : 0.9F);
            s.mundo.sendParticles(ParticleTypes.END_ROD, onde.x, onde.y + 1.0D, onde.z, grande ? 160 : 80, 0.2D, 0.4D, 0.2D, 0.4D);
            Puro.sincronizar(s.p.server);
            Puro.acender(s.p, s.para);
        }
        if (t > q.desce && t < q.pisa && t % 5 == 0) {
            som(s, SoundEvents.AMETHYST_BLOCK_CHIME, 1.4F, 1.5F - 0.6F * (t - q.desce) / (q.pisa - q.desce));
            s.mundo.sendParticles(ParticleTypes.END_ROD, onde.x, onde.y, onde.z, 5, 0.3D, 0.1D, 0.3D, 0.02D);
        }
    }

    private static double suave(double f) {
        f = Mth.clamp(f, 0.0D, 1.0D);
        return f * f * (3.0D - 2.0D * f);
    }

    private static void som(Subida s, SoundEvent som, float volume, float tom) {
        s.mundo.playSound(null, s.p.getX(), s.p.getY() + 1.0D, s.p.getZ(), som, SoundSource.PLAYERS, volume, tom);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void ferir(LivingIncomingDamageEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p && subindo(p)
                && !evento.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p) {
            cancelar(p);
        }
    }

    @SubscribeEvent
    public static void parando(ServerStoppingEvent evento) {
        List.copyOf(VIVAS.values()).forEach(s -> cancelar(s.p));
    }
}
