package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.mob.MonstroCorrupto;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/**
 * O cerco a um Monolito. Um Puro crava uma Ancora Solar perto dele e a luz comeca a empurrar o Monolito: a barra sobe
 * enquanto houver Puros por perto. O Monolito se defende sozinho (tentaculos, pulsos sonicos, ondas de corrompidos e
 * um escudo de sculk que congela o avanco ate ser quebrado a golpes). A defesa cresce com o numero de Puros.
 * <ul>
 *   <li>Puro morre perto: o Monolito se recupera 10%.</li>
 *   <li>Arauto morre perto: o Monolito perde 15%.</li>
 *   <li>100%: o Monolito cai e se desfaz aos poucos; o sculk em volta seca.</li>
 *   <li>O tempo acaba, as ancoras somem ou ninguem segura a luz por 1 minuto: o cerco fracassa.</li>
 * </ul>
 * O ultimo Monolito (7 ja derrotados) pede duas ancoras e o dobro de tempo; se esse cerco fracassar, um ou dois dos
 * antigos se reerguem.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
final class Cerco {
    static final double RAIO = 40.0D;
    /** Quem esta a esta distancia ve a barra do cerco e conta para as mortes. */
    static final double RAIO_BARRA = 96.0D;
    static final String MARCA = "csmp_cerco";

    final List<UUID> ancoras = new ArrayList<>();
    final int ancorasPrecisa;
    final boolean admin;
    final long criado;
    final float porTick;
    final int duracao;
    float progresso;
    boolean comecou;
    long fim;
    boolean escudo;
    long escudoAte;
    int golpes;
    int golpesPrecisa;
    long proximoEscudo;
    long proximoTentaculo;
    long proximoPulso;
    long proximaOnda;
    long proximoGrito;
    Grito grito;
    int semPuros;
    /** Ao menos um Puro tem de ficar a esta distancia de uma ancora para a luz funcionar (pedido do lider, 22/12). */
    static final double PERTO_DA_ANCORA = 6.0D;

    private Cerco(ServerLevel mundo, boolean ultimo, boolean admin) {
        this.admin = admin;
        this.ancorasPrecisa = ultimo ? 2 : 1;
        this.duracao = 20 * 60 * (ultimo ? 20 : 10);
        this.porTick = 100.0F / duracao;
        this.criado = mundo.getGameTime();
    }

    // ------------------------------------------------------------------ comeco

    /** Comeca um cerco (ou soma a ancora a um que ja esta esperando a segunda). */
    static void comecar(ServerLevel mundo, Monolito.Dados d, AncoraEntity ancora, boolean admin) {
        MinecraftServer servidor = mundo.getServer();
        if (d.cerco == null) {
            boolean ultimo = Monolito.derrotados(servidor) >= Monolito.TOTAL - 1;
            d.cerco = new Cerco(mundo, ultimo, admin);
            if (ultimo && !admin) {
                avisarPerto(mundo, d, Component.literal("O último Monolito resiste: ele pede uma segunda Âncora Solar.")
                        .withStyle(ChatFormatting.GOLD));
            }
        }
        if (ancora != null) {
            d.cerco.ancoras.add(ancora.getUUID());
        }
        d.cerco.tentarComecar(mundo, d);
    }

    private void tentarComecar(ServerLevel mundo, Monolito.Dados d) {
        if (comecou || ancorasFaltando() > 0) {
            return;
        }
        comecou = true;
        long agora = mundo.getGameTime();
        fim = agora + duracao * 2L;
        proximoEscudo = agora + 20 * 90;
        proximoTentaculo = agora + 60;
        proximoPulso = agora + 200;
        proximaOnda = agora + 100;
        proximoGrito = agora + 20 * 45;
        MinecraftServer servidor = mundo.getServer();
        for (ServerPlayer p : servidor.getPlayerList().getPlayers()) {
            p.sendSystemMessage(Component.literal("☀ A luz cerca o Monolito " + d.nome + " (" + d.centro.getX() + ", "
                    + d.centro.getZ() + ").").withStyle(ChatFormatting.GOLD));
        }
        mundo.playSound(null, d.centro.above(6), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 6.0F, 0.6F);
        mundo.playSound(null, d.centro.above(6), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 6.0F, 0.5F);
        ArautoLog.evento("Cerco", "Cerco ao Monolito " + d.nome + " começou" + (admin ? " (comando)" : "") + ". Derrotados até agora: "
                + Monolito.derrotados(servidor) + "/" + Monolito.TOTAL + ".");
    }

    int ancorasFaltando() {
        return admin ? 0 : Math.max(0, ancorasPrecisa - ancoras.size());
    }

    int segundosRestantes(ServerLevel mundo) {
        return comecou ? (int) Math.max(0, (fim - mundo.getGameTime()) / 20) : 0;
    }

    // ------------------------------------------------------------------ o tempo

    void tick(ServerLevel mundo, Monolito.Dados d) {
        long agora = mundo.getGameTime();
        ancoras.removeIf(id -> !(mundo.getEntity(id) instanceof AncoraEntity a) || !a.isAlive());
        if (!admin && ancoras.isEmpty()) {
            falhar(mundo, d, "A luz das âncoras se apagou.");
            return;
        }
        if (grito != null && grito.tick(mundo)) {
            grito = null;
        }
        List<ServerPlayer> puros = puros(mundo, d);
        List<ServerPlayer> naLuz = naLuz(mundo, d, puros);
        if (!comecou) {
            if (agora - criado > 20 * 60 * 5) {
                falhar(mundo, d, "A segunda âncora não veio a tempo.");
            }
            return;
        }
        if (naLuz.isEmpty()) {
            if (++semPuros > 20 * 60) {
                falhar(mundo, d, "Ninguém sustentou a luz.");
                return;
            }
        } else {
            semPuros = 0;
        }
        if (naLuz.isEmpty() && agora % 40 == 0) {
            for (ServerPlayer p : puros) {
                p.displayClientMessage(Component.literal("Fique perto da Âncora Solar: sem ninguém nela, a luz não avança.")
                        .withStyle(ChatFormatting.GOLD), true);
            }
        }
        if (agora >= fim) {
            falhar(mundo, d, "O tempo da luz acabou.");
            return;
        }
        // escudo de sculk
        if (escudo && (agora >= escudoAte || golpes >= golpesPrecisa)) {
            quebrarEscudo(mundo, d, golpes >= golpesPrecisa);
        } else if (!escudo && agora >= proximoEscudo) {
            levantarEscudo(mundo, d, puros.size());
        }
        if (!escudo && !naLuz.isEmpty()) {
            progresso = Math.min(100.0F, progresso + porTick);
        }
        if (progresso >= 100.0F) {
            vencer(mundo, d);
            return;
        }
        defender(mundo, d, puros, agora);
        if (agora % 4 == 0) {
            raios(mundo, d);
        }
    }

    /** Os Puros perto de alguma ancora (num cerco por comando, sem ancora, vale estar perto do Monolito). */
    private List<ServerPlayer> naLuz(ServerLevel mundo, Monolito.Dados d, List<ServerPlayer> puros) {
        if (ancoras.isEmpty()) {
            return puros;
        }
        List<ServerPlayer> l = new ArrayList<>();
        for (ServerPlayer p : puros) {
            for (UUID id : ancoras) {
                if (mundo.getEntity(id) instanceof AncoraEntity a
                        && p.position().distanceToSqr(a.position()) < PERTO_DA_ANCORA * PERTO_DA_ANCORA) {
                    l.add(p);
                    break;
                }
            }
        }
        return l;
    }

    private static List<ServerPlayer> puros(ServerLevel mundo, Monolito.Dados d) {
        List<ServerPlayer> l = new ArrayList<>();
        Vec3 c = Vec3.atCenterOf(d.centro);
        for (ServerPlayer p : mundo.players()) {
            if (p.isAlive() && !p.isSpectator() && !Arauto.eh(p) && p.position().distanceToSqr(c) < RAIO * RAIO) {
                l.add(p);
            }
        }
        return l;
    }

    /** Fios de luz das ancoras ate o Nucleo. */
    private void raios(ServerLevel mundo, Monolito.Dados d) {
        Vec3 nucleo = new Vec3(d.centro.getX() + 0.5D, d.centro.getY() + MonolitoPlanta.NUCLEO_Y, d.centro.getZ() + 0.5D);
        for (UUID id : ancoras) {
            if (mundo.getEntity(id) instanceof AncoraEntity a) {
                Vec3 de = a.position().add(0.0D, 2.6D, 0.0D);
                Vec3 passo = nucleo.subtract(de);
                for (int i = 0; i < 10; i++) {
                    double t = (i + mundo.random.nextDouble()) / 10.0D;
                    Vec3 p = de.add(passo.scale(t));
                    mundo.sendParticles(escudo ? ParticleTypes.SCULK_SOUL : ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0.05D, 0.05D,
                            0.05D, 0.0D);
                }
            }
        }
    }

    // ------------------------------------------------------------------ defesas

    private void defender(ServerLevel mundo, Monolito.Dados d, List<ServerPlayer> puros, long agora) {
        int n = puros.size();
        if (n == 0) {
            return;
        }
        if (agora >= proximoTentaculo) {
            proximoTentaculo = agora + Math.max(30, 140 - 15 * n) + mundo.random.nextInt(40);
            int quantos = n >= 4 ? 2 : 1;
            for (int i = 0; i < quantos; i++) {
                ServerPlayer alvo = puros.get(mundo.random.nextInt(n));
                TentaculoEntity t = new TentaculoEntity(CsmpRegistro.TENTACULO.get(), mundo);
                // nasce a uns 4 blocos do alvo e golpeia na direcao dele
                double ang = mundo.random.nextDouble() * Math.PI * 2.0D;
                double ox = Math.cos(ang) * 4.0D, oz = Math.sin(ang) * 4.0D;
                BlockPos chao = mundo.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        BlockPos.containing(alvo.getX() + ox, alvo.getY(), alvo.getZ() + oz));
                double y = Math.abs(chao.getY() - alvo.getY()) < 4 ? chao.getY() : Math.floor(alvo.getY());
                t.moveTo(alvo.getX() + ox, y, alvo.getZ() + oz, 0.0F, 0.0F);
                t.mirar(alvo.position());
                mundo.addFreshEntity(t);
            }
        }
        if (agora >= proximoPulso) {
            proximoPulso = agora + Math.max(160, 320 - 25 * n);
            pulso(mundo, d);
        }
        if (agora >= proximaOnda) {
            proximaOnda = agora + 20 * 40;
            // ondas de corrompidos desligadas a pedido do lider (22/12): os modelos nao estao prontos
        }
        if (grito == null && !escudo && agora >= proximoGrito) {
            proximoGrito = agora + 20 * Math.max(40, 75 - 5 * n) + mundo.random.nextInt(20 * 15);
            gritar(mundo, d);
        }
    }

    /** O Nucleo junta os blocos em volta num cubo e grita (ver {@link Grito}). */
    boolean gritar(ServerLevel mundo, Monolito.Dados d) {
        if (grito != null) {
            return false;
        }
        grito = Grito.comecar(mundo, d);
        return grito != null;
    }

    /** Um pulso sonico sai do Nucleo e empurra quem esta perto do arco. */
    private static void pulso(ServerLevel mundo, Monolito.Dados d) {
        Vec3 c = new Vec3(d.centro.getX() + 0.5D, d.centro.getY() + 1.5D, d.centro.getZ() + 0.5D);
        mundo.playSound(null, c.x, c.y + 5, c.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 5.0F, 0.6F);
        for (int r = 3; r <= 15; r += 3) {
            int pontos = r * 4;
            for (int i = 0; i < pontos; i++) {
                double a = Math.PI * 2 * i / pontos;
                mundo.sendParticles(ParticleTypes.SONIC_BOOM, c.x + Math.cos(a) * r, c.y, c.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
            }
        }
        Entity fonte = d.nucleo == null ? null : mundo.getEntity(d.nucleo);
        for (ServerPlayer p : mundo.players()) {
            if (Arauto.eh(p) || p.isSpectator() || p.position().distanceToSqr(c) > 15.0D * 15.0D) {
                continue;
            }
            p.hurt(fonte != null ? mundo.damageSources().sonicBoom(fonte) : mundo.damageSources().magic(), 5.0F);
            Vec3 fora = p.position().subtract(c).multiply(1, 0, 1).normalize();
            p.push(fora.x * 1.4D, 0.45D, fora.z * 1.4D);
            p.hurtMarked = true;
        }
    }

    /** Corrompidos sobem da terra em volta do Monolito. */
    private static void onda(ServerLevel mundo, Monolito.Dados d, int puros) {
        AABB area = new AABB(d.centro).inflate(RAIO_BARRA);
        int vivos = mundo.getEntitiesOfClass(MonstroCorrupto.class, area, m -> m.getTags().contains(MARCA)).size();
        int alvo = Math.min(14, 3 + 2 * puros);
        for (int i = vivos; i < alvo; i++) {
            double a = mundo.random.nextDouble() * Math.PI * 2;
            double r = 9.0D + mundo.random.nextDouble() * 10.0D;
            int x = Mth.floor(d.centro.getX() + Math.cos(a) * r), z = Mth.floor(d.centro.getZ() + Math.sin(a) * r);
            BlockPos p = mundo.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
            MonstroCorrupto m = CsmpRegistro.MONSTRO_CORRUPTO.get().create(mundo);
            if (m == null) {
                continue;
            }
            m.moveTo(p.getX() + 0.5D, p.getY(), p.getZ() + 0.5D, mundo.random.nextFloat() * 360.0F, 0.0F);
            m.finalizeSpawn(mundo, mundo.getCurrentDifficultyAt(p), MobSpawnType.EVENT, null);
            m.addTag(MARCA);
            m.setPersistenceRequired();
            mundo.addFreshEntity(m);
            mundo.sendParticles(ParticleTypes.SCULK_SOUL, p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D, 12, 0.4D, 0.4D,
                    0.4D, 0.04D);
            mundo.playSound(null, p, SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 1.2F, 1.0F);
        }
    }

    // ------------------------------------------------------------------ escudo

    private void levantarEscudo(ServerLevel mundo, Monolito.Dados d, int puros) {
        escudo = true;
        golpes = 0;
        golpesPrecisa = Math.min(16, 4 + 2 * puros);
        escudoAte = mundo.getGameTime() + 20 * 30;
        if (d.nucleo != null && mundo.getEntity(d.nucleo) instanceof NucleoEntity n) {
            n.escudo(true);
        }
        Vec3 c = new Vec3(d.centro.getX() + 0.5D, d.centro.getY() + MonolitoPlanta.NUCLEO_Y, d.centro.getZ() + 0.5D);
        mundo.playSound(null, c.x, c.y, c.z, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 5.0F, 0.4F);
        mundo.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_ANGRY, SoundSource.HOSTILE, 5.0F, 0.5F);
        mundo.sendParticles(ParticleTypes.SCULK_SOUL, c.x, c.y, c.z, 60, 1.6D, 1.6D, 1.6D, 0.02D);
        avisarPerto(mundo, d, Component.literal("O Núcleo se fechou num casulo de sculk. Golpeie-o!").withStyle(ChatFormatting.DARK_AQUA));
    }

    private void quebrarEscudo(ServerLevel mundo, Monolito.Dados d, boolean quebrado) {
        escudo = false;
        proximoEscudo = mundo.getGameTime() + 20 * (100 + mundo.random.nextInt(50));
        if (d.nucleo != null && mundo.getEntity(d.nucleo) instanceof NucleoEntity n) {
            n.escudo(false);
        }
        Vec3 c = new Vec3(d.centro.getX() + 0.5D, d.centro.getY() + MonolitoPlanta.NUCLEO_Y, d.centro.getZ() + 0.5D);
        mundo.playSound(null, c.x, c.y, c.z, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 4.0F, 0.5F);
        mundo.playSound(null, c.x, c.y, c.z, quebrado ? SoundEvents.WARDEN_HURT : SoundEvents.SCULK_BLOCK_BREAK,
                SoundSource.HOSTILE, 5.0F, 0.6F);
        mundo.sendParticles(ParticleTypes.SCULK_CHARGE_POP, c.x, c.y, c.z, 80, 1.5D, 1.5D, 1.5D, 0.1D);
        if (quebrado) {
            progresso = Math.min(100.0F, progresso + 3.0F);
        }
    }

    /** Um Puro golpeou o Nucleo. */
    static void golpe(NucleoEntity nucleo, ServerPlayer quem) {
        Monolito.Dados d = Monolito.dados(quem.getServer(), nucleo.monolito);
        if (d == null || d.cerco == null || !d.cerco.escudo || Arauto.eh(quem)) {
            return;
        }
        d.cerco.golpes++;
        ServerLevel mundo = quem.serverLevel();
        mundo.playSound(null, nucleo.getX(), nucleo.getY(), nucleo.getZ(), SoundEvents.SCULK_BLOCK_HIT, SoundSource.HOSTILE, 2.5F,
                0.6F + 0.05F * d.cerco.golpes);
        mundo.sendParticles(ParticleTypes.SCULK_CHARGE_POP, nucleo.getX(), nucleo.getY(0.5D), nucleo.getZ(), 10, 0.6D, 0.6D, 0.6D,
                0.05D);
        quem.displayClientMessage(Component.literal("Casulo: " + Math.min(d.cerco.golpes, d.cerco.golpesPrecisa) + "/"
                + d.cerco.golpesPrecisa).withStyle(ChatFormatting.DARK_AQUA), true);
    }

    // ------------------------------------------------------------------ fim

    void vencer(ServerLevel mundo, Monolito.Dados d) {
        MinecraftServer servidor = mundo.getServer();
        encerrar(mundo, d);
        d.caiu = true;
        Monolito.comecarAQueda(mundo, d);
        Monolito.marcar(servidor);
        int n = Monolito.derrotados(servidor);
        for (ServerPlayer p : servidor.getPlayerList().getPlayers()) {
            titulo(p, Component.literal("Monolito derrotado").withStyle(ChatFormatting.GOLD),
                    Component.literal(d.nome + " · " + n + "/" + Monolito.TOTAL).withStyle(ChatFormatting.YELLOW));
            p.playNotifySound(SoundEvents.BEACON_POWER_SELECT, SoundSource.MASTER, 0.8F, 0.6F);
        }
        Vec3 c = new Vec3(d.centro.getX() + 0.5D, d.centro.getY() + MonolitoPlanta.NUCLEO_Y, d.centro.getZ() + 0.5D);
        mundo.sendParticles(ParticleTypes.FLASH, c.x, c.y, c.z, 3, 0.0D, 0.0D, 0.0D, 0.0D);
        mundo.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 200, 3.0D, 6.0D, 3.0D, 0.15D);
        mundo.playSound(null, c.x, c.y, c.z, SoundEvents.TOTEM_USE, SoundSource.MASTER, 5.0F, 0.6F);
        Raiz.secarPerto(mundo, d.centro, 96);
        ArautoLog.evento("Cerco", "O Monolito " + d.nome + " foi derrotado (" + n + "/" + Monolito.TOTAL + ").");
        Arauto.LOG.info("Monolito '{}' derrotado ({}/{})", d.nome, n, Monolito.TOTAL);
        if (n >= Monolito.TOTAL) {
            Juizo.comecar(servidor);
        } else {
            Progresso.aoDerrotar(servidor, n);
        }
    }

    void falhar(ServerLevel mundo, Monolito.Dados d, String motivo) {
        MinecraftServer servidor = mundo.getServer();
        boolean ultimo = ancorasPrecisa > 1;
        encerrar(mundo, d);
        avisarPerto(mundo, d, Component.literal("O cerco fracassou. " + motivo).withStyle(ChatFormatting.DARK_RED));
        mundo.playSound(null, d.centro.above(6), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 6.0F, 0.45F);
        ArautoLog.evento("Cerco", "O cerco ao Monolito " + d.nome + " fracassou (" + (int) progresso + "%): " + motivo);
        if (ultimo && comecou && Monolito.derrotados(servidor) >= Monolito.TOTAL - 1) {
            List<Monolito.Dados> caidos = new ArrayList<>();
            for (Monolito.Dados o : Monolito.todos(servidor)) {
                if (o.estado == Monolito.Estado.DERROTADO) {
                    caidos.add(o);
                }
            }
            java.util.Collections.shuffle(caidos, new java.util.Random(mundo.random.nextLong()));
            int volta = Math.min(caidos.size(), 1 + mundo.random.nextInt(2));
            for (int i = 0; i < volta; i++) {
                Monolito.reerguer(servidor, caidos.get(i));
            }
        }
    }

    /** Tira tudo o que o cerco pos no mundo (ancoras, tentaculos, corrompidos) e solta o Monolito. */
    void encerrar(ServerLevel mundo, Monolito.Dados d) {
        d.cerco = null;
        if (grito != null) {
            grito.cancelar(mundo);
            grito = null;
        }
        for (UUID id : ancoras) {
            if (mundo.getEntity(id) instanceof AncoraEntity a) {
                a.apagar();
            }
        }
        AABB area = new AABB(d.centro).inflate(RAIO_BARRA);
        for (MonstroCorrupto m : mundo.getEntitiesOfClass(MonstroCorrupto.class, area, m -> m.getTags().contains(MARCA))) {
            mundo.sendParticles(ParticleTypes.SCULK_SOUL, m.getX(), m.getY(0.5D), m.getZ(), 8, 0.3D, 0.5D, 0.3D, 0.02D);
            m.discard();
        }
        for (TentaculoEntity t : mundo.getEntitiesOfClass(TentaculoEntity.class, area)) {
            t.discard();
        }
        if (d.nucleo != null && mundo.getEntity(d.nucleo) instanceof NucleoEntity n) {
            n.escudo(false);
        }
    }

    private static void avisarPerto(ServerLevel mundo, Monolito.Dados d, Component texto) {
        Vec3 c = Vec3.atCenterOf(d.centro);
        for (ServerPlayer p : mundo.players()) {
            if (p.position().distanceToSqr(c) < RAIO_BARRA * RAIO_BARRA) {
                p.sendSystemMessage(texto);
            }
        }
    }

    static void titulo(ServerPlayer p, Component titulo, Component sub) {
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 80, 30));
        if (sub != null) {
            p.connection.send(new ClientboundSetSubtitleTextPacket(sub));
        }
        p.connection.send(new ClientboundSetTitleTextPacket(titulo));
    }

    // ------------------------------------------------------------------ mortes e alvos

    @SubscribeEvent
    public static void aoMorrer(LivingDeathEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        ServerLevel mundo = p.serverLevel();
        Monolito.Dados d = Monolito.perto(mundo, p.getX(), p.getZ(), RAIO_BARRA);
        if (d == null || d.cerco == null || !d.cerco.comecou) {
            return;
        }
        boolean arauto = Arauto.eh(p);
        Cerco c = d.cerco;
        c.progresso = Mth.clamp(c.progresso + (arauto ? 15.0F : -10.0F), 0.0F, 100.0F);
        Component aviso = arauto
                ? Component.literal("Um Arauto caiu: o Monolito perde força (+15%).").withStyle(ChatFormatting.GOLD)
                : Component.literal("Um Puro caiu: o Monolito se recupera (-10%).").withStyle(ChatFormatting.DARK_AQUA);
        Vec3 centro = Vec3.atCenterOf(d.centro);
        for (ServerPlayer o : mundo.players()) {
            if (o.position().distanceToSqr(centro) < RAIO_BARRA * RAIO_BARRA) {
                o.displayClientMessage(aviso, true);
            }
        }
        if (arauto && Arauto.nivel(p) >= 4) {
            ArautoLog.evento("Morte", "Arauto nível 4 " + p.getGameProfile().getName() + " caiu no cerco ao Monolito " + d.nome + ".");
        }
        if (c.progresso >= 100.0F) {
            c.vencer(mundo, d);
        }
    }

    /** Os corrompidos do cerco nao atacam os Arautos. */
    @SubscribeEvent
    public static void aoMirar(LivingChangeTargetEvent evento) {
        if (evento.getNewAboutToBeSetTarget() instanceof ServerPlayer p && Arauto.eh(p)
                && evento.getEntity().getTags().contains(MARCA)) {
            evento.setCanceled(true);
        }
    }
}
