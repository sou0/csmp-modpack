package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;
import br.csmp.core.arauto.Arauto;
import br.csmp.core.arauto.ArautoPayloads;
import br.csmp.core.arauto.ArautoPoderes;
import br.csmp.core.arauto.SculkAmigo;
import br.csmp.core.fantasma.Fantasma;
import br.csmp.core.mundo.ManchasDeSculk;
import br.csmp.core.radio.BasesDeRadio;
import br.csmp.core.radio.Frequencia;
import br.csmp.core.sculk.EstatuaSculk;
import br.csmp.core.vazio.Vazio;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * O que cada nivel de Puro ganha (os niveis somam), na tabela do lider de 28/12:
 * <ul>
 *   <li>1: ve no escuro e ve a aura dos bichos pacificos (no cliente).</li>
 *   <li>2: Velocidade I; rastro de luz por 25 s, que cura o sculk por onde passa (recarga de 5 min).</li>
 *   <li>3: Resistencia I; ilumina 15 blocos (no cliente); raio que cai do ceu e poe fogo em criatura de sculk e em Arauto;
 *       teleporte ate uma Voz da Pureza ou ate um jogador, com 4 s de canalizacao que um ataque interrompe.</li>
 *   <li>4: nao precisa comer; ve todos os mobs a 50 blocos por 5 s (recarga de 15 s); raio das maos por 5 s, 20 de dano no
 *       total em tudo que nao e Puro, com Wither no que e de sculk e cura no sculk que ele toca (recarga de 2 min).</li>
 * </ul>
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class PuroPoderes {
    /** Os poderes, na ordem das recargas e do quadro. */
    public static final int RASTRO = 0, CEU = 1, TELEPORTE = 2, VISAO = 3, RAIO = 4;
    /** Poses que os outros veem ({@link PuroPayloads.Acao}). */
    public static final int ASCENDE = 10, CANALIZA = 11;

    static final int[] NIVEL = {2, 3, 3, 4, 4};
    /** Recarga de cada poder, contada desde que ele comeca. */
    static final int[] RECARGA = {20 * 60 * 5, 20 * 30, 20 * 60, 20 * 15, 20 * 60 * 2};
    /** Quanto dura (no teleporte, a canalizacao). */
    static final int[] DURA = {20 * 25, 0, 20 * 4, 20 * 5, 20 * 5};
    static final double ALCANCE_DO_RAIO = 40.0D;
    static final double ALCANCE_DA_VISAO = 50.0D;
    private static final double ALCANCE_DO_CEU = 64.0D;
    private static final double RAIO_DO_CEU = 3.5D;
    private static final int FEIXE_DESCE = 16;
    private static final int FOGO = 20 * 8;
    private static final float DANO_DO_RAIO = 20.0F;
    private static final int GOLPES_DO_RAIO = 10;
    private static final int INTERROMPIDO = 20 * 10;
    private static final String CHAVE = "csmp_puro_pronto_";

    private static final class Ativo {
        final int[] resta = new int[DURA.length];
        int tipo;
        String destino = "";
    }

    /** O feixe do ceu que ainda vai bater. */
    private record Golpe(ServerLevel mundo, Vec3 p, UUID quem, long quando) {}

    /** Criatura que o fogo comum nao queima (o Warden): sente a luz do mesmo jeito. */
    private static final class Queima {
        final LivingEntity quem;
        int ticks = FOGO;

        Queima(LivingEntity quem) {
            this.quem = quem;
        }
    }

    private static final Map<UUID, Ativo> ATIVOS = new HashMap<>();
    private static final List<Golpe> GOLPES = new ArrayList<>();
    private static final List<Queima> QUEIMANDO = new ArrayList<>();

    private PuroPoderes() {}

    public static int nivelDe(int qual) {
        return NIVEL[qual];
    }

    public static int recargaDe(int qual) {
        return RECARGA[qual];
    }

    public static int duraDe(int qual) {
        return DURA[qual];
    }

    // ------------------------------------------------------------------ recados

    static void feixe(ServerLevel mundo, Vec3 p, int ticks, float forca) {
        perto(mundo, p, 192.0D, new PuroPayloads.FeixeForte(p.x, p.y, p.z, ticks, forca));
    }

    /** Conta para quem esta perto (e para ele mesmo) o que o Puro esta fazendo. */
    static void mostrar(ServerPlayer p, int qual, int ticks) {
        perto(p.serverLevel(), p.position(), 128.0D, new PuroPayloads.Acao(p.getId(), qual, ticks));
    }

    private static void perto(ServerLevel mundo, Vec3 p, double raio, CustomPacketPayload recado) {
        for (ServerPlayer j : mundo.players()) {
            if (j.distanceToSqr(p) <= raio * raio) {
                ArautoPayloads.enviar(j, recado);
            }
        }
    }

    private static void estado(ServerPlayer p) {
        Ativo a = ATIVOS.get(p.getUUID());
        List<Integer> recargas = new ArrayList<>();
        List<Integer> ativos = new ArrayList<>();
        for (int i = 0; i < RECARGA.length; i++) {
            recargas.add(falta(p, i));
            ativos.add(a == null ? 0 : a.resta[i]);
        }
        ArautoPayloads.enviar(p, new PuroPayloads.Estado(recargas, ativos));
    }

    // ------------------------------------------------------------------ recargas (no jogador, em tempo do mundo)

    private static long agora(ServerPlayer p) {
        return p.server.overworld().getGameTime();
    }

    private static int falta(ServerPlayer p, int qual) {
        return (int) Math.max(0L, Math.min(RECARGA[qual], p.getPersistentData().getLong(CHAVE + qual) - agora(p)));
    }

    private static void recarregar(ServerPlayer p, int qual, int ticks) {
        p.getPersistentData().putLong(CHAVE + qual, agora(p) + ticks);
    }

    static void zerarRecargas(ServerPlayer p) {
        for (int i = 0; i < RECARGA.length; i++) {
            p.getPersistentData().remove(CHAVE + i);
        }
        estado(p);
    }

    static void tirarEfeitos(ServerPlayer p, int nivel) {
        if (nivel < 1) {
            ArautoPoderes.tirarSeOculto(p, MobEffects.NIGHT_VISION);
        }
        if (nivel < 2) {
            ArautoPoderes.tirarSeOculto(p, MobEffects.MOVEMENT_SPEED);
        }
        if (nivel < 3) {
            ArautoPoderes.tirarSeOculto(p, MobEffects.DAMAGE_RESISTANCE);
        }
        Ativo a = ATIVOS.get(p.getUUID());
        if (a != null) {
            for (int i = 0; i < NIVEL.length; i++) {
                if (nivel < NIVEL[i]) {
                    parar(p, a, i);
                }
            }
        }
        estado(p);
    }

    // ------------------------------------------------------------------ as teclas

    static void tecla(ServerPlayer p, int qual) {
        if (qual < 0 || qual >= NIVEL.length || Puro.nivel(p) < NIVEL[qual] || !p.isAlive() || p.isSpectator()) {
            return;
        }
        Ativo a = ATIVOS.computeIfAbsent(p.getUUID(), k -> new Ativo());
        if (qual == TELEPORTE && a.resta[TELEPORTE] > 0) {
            parar(p, a, TELEPORTE);
            Puro.sussurro(p, "Você desiste da viagem.");
            estado(p);
            return;
        }
        if (a.resta[qual] > 0) {
            return;
        }
        String nao = impedido(p, a, qual);
        if (nao != null) {
            Puro.sussurro(p, nao);
            return;
        }
        switch (qual) {
            case TELEPORTE -> {
                List<PuroPayloads.Destino> todos = destinos(p);
                if (todos.isEmpty()) {
                    Puro.sussurro(p, "Nenhuma voz chama por você.");
                } else {
                    ArautoPayloads.enviar(p, new PuroPayloads.Destinos(todos));
                }
                return;
            }
            case CEU -> {
                Vec3 alvo = mira(p);
                if (alvo == null) {
                    Puro.sussurro(p, "Mire no chão ou numa criatura.");
                    return;
                }
                GOLPES.add(new Golpe(p.serverLevel(), alvo, p.getUUID(), p.serverLevel().getGameTime() + FEIXE_DESCE));
                feixe(p.serverLevel(), alvo, 44, 1.5F);
                som(p.serverLevel(), alvo, SoundEvents.BEACON_POWER_SELECT, 2.5F, 1.3F);
            }
            case RASTRO -> som(p.serverLevel(), p.position(), SoundEvents.BEACON_ACTIVATE, 1.2F, 1.6F);
            case VISAO -> p.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2F, 1.4F);
            case RAIO -> {
                som(p.serverLevel(), p.position(), SoundEvents.BEACON_POWER_SELECT, 2.5F, 0.7F);
                som(p.serverLevel(), p.position(), SoundEvents.TRIDENT_THUNDER.value(), 1.4F, 1.6F);
                mostrar(p, RAIO, DURA[RAIO]);
            }
            default -> { }
        }
        recarregar(p, qual, RECARGA[qual]);
        a.resta[qual] = DURA[qual];
        estado(p);
    }

    /** O motivo de nao poder agora, ou null. */
    private static String impedido(ServerPlayer p, Ativo a, int qual) {
        if (EstatuaSculk.preso(p.getUUID())) {
            return "Seu corpo não obedece.";
        }
        if (Ascensao.subindo(p) || TeleportePureza.viajando(p) || br.csmp.core.mundo.TeleporteSculk.viajando(p)) {
            return "A luz já está com você.";
        }
        if (a.resta[TELEPORTE] > 0) {
            return "Você está canalizando.";
        }
        if (p.getVehicle() instanceof br.csmp.core.arauto.GarraEntity || p.getVehicle() instanceof br.csmp.core.arauto.TentaculoEntity) {
            return "Algo te prende.";
        }
        if (qual == TELEPORTE && Vazio.eh(p.level())) {
            return "Aqui nada responde.";
        }
        if (qual == TELEPORTE && br.csmp.core.arauto.ArenaSculk.dentro(p)) {
            return "A arena só se abre com uma morte.";
        }
        int falta = falta(p, qual);
        if (falta > 0) {
            int s = (falta + 19) / 20;
            return "A luz ainda se junta: " + (s >= 60 ? s / 60 + "min " : "") + s % 60 + "s.";
        }
        return null;
    }

    private static void parar(ServerPlayer p, Ativo a, int qual) {
        if (a.resta[qual] <= 0) {
            return;
        }
        a.resta[qual] = 0;
        if (qual == RAIO || qual == TELEPORTE) {
            mostrar(p, qual == RAIO ? RAIO : CANALIZA, 0);
        }
    }

    // ------------------------------------------------------------------ todo tick

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof ServerPlayer p) || !p.isAlive()) {
            return;
        }
        int nivel = Puro.nivel(p);
        if (nivel == 0) {
            return;
        }
        Ativo a = ATIVOS.get(p.getUUID());
        if (a != null && !p.isSpectator()) {
            if (a.resta[RASTRO] > 0) {
                rastro(p, a.resta[RASTRO]);
            }
            if (a.resta[RAIO] > 0) {
                raio(p, DURA[RAIO] - a.resta[RAIO]);
            }
            if (a.resta[TELEPORTE] > 0) {
                canalizar(p, a);
            }
            for (int i = 0; i < a.resta.length; i++) {
                a.resta[i] = Math.max(0, a.resta[i] - 1);
            }
        }
        if (p.tickCount % 20 != 0) {
            return;
        }
        estado(p);
        MobEffectInstance visao = p.getEffect(MobEffects.NIGHT_VISION);
        if (visao == null || visao.getDuration() < 260) {
            p.addEffect(ArautoPoderes.oculto(MobEffects.NIGHT_VISION, 400, 0));
        }
        if (nivel >= 2) {
            p.addEffect(ArautoPoderes.oculto(MobEffects.MOVEMENT_SPEED, 50, 0));
        }
        if (nivel >= 3) {
            p.addEffect(ArautoPoderes.oculto(MobEffects.DAMAGE_RESISTANCE, 50, 0));
        }
        if (nivel >= 4) {
            p.getFoodData().setFoodLevel(20);
            p.getFoodData().setSaturation(Math.max(5.0F, p.getFoodData().getSaturationLevel()));
        }
    }

    private static void som(ServerLevel m, Vec3 p, SoundEvent som, float volume, float tom) {
        m.playSound(null, p.x, p.y, p.z, som, SoundSource.PLAYERS, volume, tom);
    }

    /** Tudo que e do sculk: as criaturas da lista do mod e qualquer outra com sculk no nome. */
    static boolean deSculk(Entity e) {
        return SculkAmigo.criatura(e) || BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().contains("sculk");
    }

    // ------------------------------------------------------------------ 2: o rastro

    private static void rastro(ServerPlayer p, int resta) {
        ServerLevel m = p.serverLevel();
        m.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 0.1D, p.getZ(), 2, 0.25D, 0.05D, 0.25D, 0.01D);
        if (resta % 4 == 0) {
            m.sendParticles(ParticleTypes.WAX_ON, p.getX(), p.getY() + 0.1D, p.getZ(), 3, 0.5D, 0.05D, 0.5D, 0.05D);
            if (ManchasDeSculk.purificarPerto(m, p.position(), 2.6D) > 0) {
                som(m, p.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 0.8F, 0.9F + m.random.nextFloat() * 0.5F);
            }
        }
    }

    // ------------------------------------------------------------------ 3: o raio que cai do ceu

    /** O ponto para onde ele olha: a criatura na mira ou o chao. */
    private static Vec3 mira(ServerPlayer p) {
        Vec3 olho = p.getEyePosition();
        Vec3 dir = p.getLookAngle();
        BlockHitResult bloco = p.level().clip(new ClipContext(olho, olho.add(dir.scale(ALCANCE_DO_CEU)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        Vec3 fim = bloco.getLocation();
        LivingEntity perto = null;
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(olho, fim).inflate(1.5D),
                x -> x != p && x.isAlive() && !x.isSpectator())) {
            if (e.getBoundingBox().inflate(0.5D).clip(olho, fim).isPresent()
                    && (perto == null || e.distanceToSqr(p) < perto.distanceToSqr(p))) {
                perto = e;
            }
        }
        if (perto != null) {
            return perto.position();
        }
        return bloco.getType() == HitResult.Type.MISS ? null : fim;
    }

    private static void bater(Golpe g) {
        ServerLevel m = g.mundo;
        m.sendParticles(ParticleTypes.FLASH, g.p.x, g.p.y + 0.6D, g.p.z, 1, 0, 0, 0, 0);
        m.sendParticles(ParticleTypes.FLAME, g.p.x, g.p.y + 0.3D, g.p.z, 60, 1.2D, 0.2D, 1.2D, 0.06D);
        m.sendParticles(ParticleTypes.END_ROD, g.p.x, g.p.y + 0.5D, g.p.z, 40, 0.3D, 0.3D, 0.3D, 0.2D);
        som(m, g.p, SoundEvents.LIGHTNING_BOLT_IMPACT, 2.0F, 1.2F);
        som(m, g.p, SoundEvents.FIRECHARGE_USE, 1.6F, 0.8F);
        AABB area = new AABB(g.p, g.p).inflate(RAIO_DO_CEU, 5.0D, RAIO_DO_CEU);
        for (LivingEntity e : m.getEntitiesOfClass(LivingEntity.class, area, LivingEntity::isAlive)) {
            double dx = e.getX() - g.p.x, dz = e.getZ() - g.p.z;
            double alcance = RAIO_DO_CEU + e.getBbWidth() / 2.0D;
            if (dx * dx + dz * dz > alcance * alcance || e.isSpectator()
                    || !(e instanceof Player j ? Arauto.eh(j) && !j.isCreative() : deSculk(e))) {
                continue;
            }
            if (e.fireImmune()) {
                QUEIMANDO.removeIf(q -> q.quem == e);
                QUEIMANDO.add(new Queima(e));
            } else {
                e.setRemainingFireTicks(Math.max(e.getRemainingFireTicks(), FOGO));
            }
            // a criatura sabe quem mandou a luz
            ServerPlayer quem = m.getServer().getPlayerList().getPlayer(g.quem);
            if (quem != null) {
                e.setLastHurtByMob(quem);
            }
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        for (Iterator<Golpe> it = GOLPES.iterator(); it.hasNext(); ) {
            Golpe g = it.next();
            if (g.mundo.getGameTime() >= g.quando) {
                it.remove();
                bater(g);
            }
        }
        for (Iterator<Queima> it = QUEIMANDO.iterator(); it.hasNext(); ) {
            Queima q = it.next();
            if (--q.ticks <= 0 || !q.quem.isAlive() || q.quem.isRemoved() || !(q.quem.level() instanceof ServerLevel m)) {
                it.remove();
                continue;
            }
            if (q.ticks % 4 == 0) {
                m.sendParticles(ParticleTypes.FLAME, q.quem.getX(), q.quem.getY(0.5D), q.quem.getZ(), 4, q.quem.getBbWidth() * 0.4D,
                        q.quem.getBbHeight() * 0.3D, q.quem.getBbWidth() * 0.4D, 0.01D);
            }
            if (q.ticks % 20 == 0) {
                q.quem.hurt(m.damageSources().magic(), 1.0F);
            }
        }
    }

    // ------------------------------------------------------------------ 3: o teleporte

    private static String lugar(ServerLevel m, Vec3 p) {
        String mundo = switch (m.dimension().location().getPath()) {
            case "overworld" -> "";
            case "the_nether" -> "Nether · ";
            case "the_end" -> "End · ";
            default -> m.dimension().location().getPath().replace('_', ' ') + " · ";
        };
        return mundo + Math.round(p.x) + " " + Math.round(p.y) + " " + Math.round(p.z);
    }

    /**
     * As Vozes da Pureza e os jogadores. Arautos e estatuas tambem aparecem: se faltassem, a lista entregaria quem e Arauto.
     * A luz so descobre que nao pode chegar neles no fim do caminho. Quem esta em vanish nao aparece.
     */
    private static List<PuroPayloads.Destino> destinos(ServerPlayer p) {
        List<PuroPayloads.Destino> todos = new ArrayList<>();
        for (BasesDeRadio.Base b : BasesDeRadio.de(p.server).todas()) {
            ServerLevel m = p.server.getLevel(b.dimensao());
            if (m != null && !Vazio.eh(m)) {
                todos.add(new PuroPayloads.Destino(0, b.dimensao().location() + "|" + b.pos().asLong(),
                        "Voz da Pureza · " + Frequencia.texto(b.freq()), lugar(m, b.pos().getCenter())));
            }
        }
        for (ServerPlayer j : p.server.getPlayerList().getPlayers()) {
            if (j != p && visivel(j)) {
                todos.add(new PuroPayloads.Destino(1, j.getUUID().toString(), j.getGameProfile().getName(), ""));
            }
        }
        return todos.size() > 200 ? todos.subList(0, 200) : todos;
    }

    private static boolean visivel(ServerPlayer j) {
        return !j.isSpectator() && !Fantasma.vanished(j);
    }

    /** O destino escolhido na tela: comeca a canalizar. */
    static void ir(ServerPlayer p, int tipo, String id) {
        if (Puro.nivel(p) < NIVEL[TELEPORTE] || !p.isAlive() || p.isSpectator() || id.length() > 200) {
            return;
        }
        Ativo a = ATIVOS.computeIfAbsent(p.getUUID(), k -> new Ativo());
        String nao = impedido(p, a, TELEPORTE);
        if (nao != null) {
            Puro.sussurro(p, nao);
            return;
        }
        a.tipo = tipo;
        a.destino = id;
        parar(p, a, RAIO);
        a.resta[TELEPORTE] = DURA[TELEPORTE];
        mostrar(p, CANALIZA, DURA[TELEPORTE]);
        som(p.serverLevel(), p.position(), SoundEvents.BEACON_ACTIVATE, 1.4F, 1.2F);
        Puro.sussurro(p, "A luz se junta em volta de você.");
        estado(p);
    }

    private static void canalizar(ServerPlayer p, Ativo a) {
        ServerLevel m = p.serverLevel();
        int passou = DURA[TELEPORTE] - a.resta[TELEPORTE];
        double f = passou / (double) DURA[TELEPORTE];
        for (int i = 0; i < 3; i++) {
            double ang = passou * 0.35D + i * Math.PI * 2.0D / 3.0D;
            double raio = 1.6D - f;
            m.sendParticles(ParticleTypes.END_ROD, p.getX() + Math.cos(ang) * raio, p.getY() + 0.1D + f * 2.0D, p.getZ() + Math.sin(ang) * raio,
                    1, 0, 0, 0, 0.0D);
        }
        if (passou % 10 == 0) {
            som(m, p.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.4F, 0.7F + (float) f * 0.9F);
        }
        if (a.resta[TELEPORTE] == 1) {
            chegar(p, a);
        }
    }

    private static void chegar(ServerPlayer p, Ativo a) {
        ServerLevel mundo = null;
        Vec3 onde = null;
        if (a.tipo == 1) {
            ServerPlayer j = null;
            try {
                j = p.server.getPlayerList().getPlayer(UUID.fromString(a.destino));
            } catch (IllegalArgumentException ignorado) {
                // um id que nao saiu da nossa tela
            }
            if (j != null && j != p && j.isAlive() && visivel(j) && !Arauto.eh(j) && !EstatuaSculk.preso(j.getUUID())
                    && !Vazio.eh(j.level()) && !br.csmp.core.arauto.ArenaSculk.dentro(j)) {
                mundo = j.serverLevel();
                Vec3 costas = j.position().subtract(Vec3.directionFromRotation(0.0F, j.getYRot()).scale(1.5D));
                onde = TeleportePureza.lugarLivre(mundo, Math.abs(costas.y - j.getY()) < 1.0D ? costas : j.position());
                if (onde != null && onde.distanceToSqr(j.position()) > 25.0D) {
                    onde = TeleportePureza.lugarLivre(mundo, j.position());
                }
            }
        } else {
            for (BasesDeRadio.Base b : BasesDeRadio.de(p.server).todas()) {
                if (a.destino.equals(b.dimensao().location() + "|" + b.pos().asLong())) {
                    mundo = p.server.getLevel(b.dimensao());
                    onde = mundo == null ? null : TeleportePureza.lugarLivre(mundo, b.pos().getCenter().add(1.0D, -0.5D, 0.0D));
                }
            }
        }
        mostrar(p, CANALIZA, 0);
        recarregar(p, TELEPORTE, RECARGA[TELEPORTE]);
        if (mundo == null || onde == null) {
            Puro.sussurro(p, "A luz se perdeu no caminho.");
            som(p.serverLevel(), p.position(), SoundEvents.BEACON_DEACTIVATE, 1.4F, 0.8F);
            return;
        }
        clarao(p);
        p.stopRiding();
        p.teleportTo(mundo, onde.x, onde.y, onde.z, p.getYRot(), p.getXRot());
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0.0F;
        clarao(p);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new PurezaPayloads.Clarao(16));
    }

    private static void clarao(ServerPlayer p) {
        ServerLevel m = p.serverLevel();
        feixe(m, p.position(), 34, 0.8F);
        m.sendParticles(ParticleTypes.FLASH, p.getX(), p.getY() + 1.0D, p.getZ(), 1, 0, 0, 0, 0);
        m.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1.0D, p.getZ(), 50, 0.3D, 0.8D, 0.3D, 0.12D);
        som(m, p.position(), SoundEvents.BEACON_POWER_SELECT, 1.8F, 1.4F);
        som(m, p.position(), SoundEvents.AMETHYST_CLUSTER_BREAK, 1.6F, 0.8F);
    }

    /** Um ataque interrompe a canalizacao. */
    @SubscribeEvent
    public static void ferido(LivingDamageEvent.Post evento) {
        if (evento.getEntity() instanceof ServerPlayer p && evento.getNewDamage() > 0.0F && evento.getSource().getEntity() != null
                && evento.getSource().getEntity() != p) {
            Ativo a = ATIVOS.get(p.getUUID());
            if (a != null && a.resta[TELEPORTE] > 0) {
                parar(p, a, TELEPORTE);
                recarregar(p, TELEPORTE, INTERROMPIDO);
                Puro.sussurro(p, "O golpe apaga a luz.");
                som(p.serverLevel(), p.position(), SoundEvents.BEACON_DEACTIVATE, 1.4F, 1.4F);
                estado(p);
            }
        }
    }

    // ------------------------------------------------------------------ 4: o raio das maos

    private static void raio(ServerPlayer p, int passou) {
        ServerLevel m = p.serverLevel();
        Vec3 olho = p.getEyePosition();
        Vec3 dir = p.getLookAngle();
        BlockHitResult bloco = m.clip(new ClipContext(olho, olho.add(dir.scale(ALCANCE_DO_RAIO)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        Vec3 fim = bloco.getLocation();
        if (passou % 10 == 0) {
            som(m, p.position(), SoundEvents.BEACON_AMBIENT, 2.0F, 1.8F);
            for (LivingEntity e : m.getEntitiesOfClass(LivingEntity.class, new AABB(olho, fim).inflate(2.0D), e -> atinge(p, e))) {
                AABB caixa = e.getBoundingBox().inflate(0.6D);
                if (caixa.contains(olho) || caixa.clip(olho, fim).isPresent()) {
                    // Arauto apanha 25% mais de quem e Puro: aqui o total tem de ser o mesmo para todos
                    float dano = DANO_DO_RAIO / GOLPES_DO_RAIO / (e instanceof Player j && Arauto.eh(j) ? 1.25F : 1.0F);
                    Vec3 andava = e.getDeltaMovement();
                    e.invulnerableTime = 0;
                    e.hurt(m.damageSources().indirectMagic(p, p), dano);
                    e.setDeltaMovement(andava);
                    if (deSculk(e)) {
                        e.addEffect(new MobEffectInstance(MobEffects.WITHER, 100, 1), p);
                    }
                    m.sendParticles(ParticleTypes.END_ROD, e.getX(), e.getY(0.6D), e.getZ(), 6, 0.3D, 0.4D, 0.3D, 0.05D);
                }
            }
        }
        if (bloco.getType() != HitResult.Type.MISS) {
            m.sendParticles(ParticleTypes.END_ROD, fim.x, fim.y, fim.z, 2, 0.1D, 0.1D, 0.1D, 0.08D);
            if (passou % 3 == 0) {
                ManchasDeSculk.purificarPerto(m, bloco.getBlockPos().getCenter(), 2.4D);
            }
        }
    }

    /** Tudo que nao e Puro. Ficam de fora os suportes de armadura, os bichos do proprio Puro e os personagens da historia. */
    private static boolean atinge(ServerPlayer p, LivingEntity e) {
        if (e == p || !e.isAlive() || e.isSpectator() || e instanceof ArmorStand || e instanceof Player j && Puro.eh(j)
                || e instanceof OwnableEntity bicho && p.getUUID().equals(bicho.getOwnerUUID())) {
            return false;
        }
        return !CsmpMod.ID.equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace()) || deSculk(e);
    }

    // ------------------------------------------------------------------ limpeza

    @SubscribeEvent
    public static void clonou(PlayerEvent.Clone evento) {
        for (int i = 0; i < RECARGA.length; i++) {
            long v = evento.getOriginal().getPersistentData().getLong(CHAVE + i);
            if (v > 0) {
                evento.getEntity().getPersistentData().putLong(CHAVE + i, v);
            }
        }
        ATIVOS.remove(evento.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        ATIVOS.remove(evento.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        ATIVOS.clear();
        GOLPES.clear();
        QUEIMANDO.clear();
    }
}
