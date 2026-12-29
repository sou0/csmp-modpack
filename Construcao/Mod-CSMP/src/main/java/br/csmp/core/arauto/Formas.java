package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.comando.Msg;
import br.csmp.core.compat.QuedaRevive;
import br.csmp.core.sculk.EstatuaSculk;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * As variacoes do Arauto de nivel 4 (pedido do lider, 29/12): Rapina, que ganha asas ({@link Rapina}), e Carniceiro, que
 * ganha garras e mandibula ({@link Carniceiro}). A forma fica no jogador e so existe no nivel 4; quem escolhe e a staff
 * (/csmp arauto forma). Ao ganhar uma, o corpo muda numa animacao em que ninguem anda nem se machuca.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Formas {
    public static final int NENHUMA = 0, RAPINA = 1, CARNICEIRO = 2;
    static final String[] NOMES = {"nenhuma", "Rapina", "Carniceiro"};
    static final String CHAVE = "csmp_arauto_forma", MODO = "csmp_rapina_modo";
    /** Duracao da mutacao e o instante em que as asas (ou garras) rompem a pele. */
    static final int MUTACAO = 100, ROMPE = 62;

    private static final Map<UUID, Integer> CLIENTE = new HashMap<>();
    /** Quem esta mudando: ha quantos ticks (-1 espera o casulo do nivel 4 terminar). */
    private static final Map<UUID, Integer> MUDANDO = new HashMap<>();
    private static Map<UUID, Integer> enviado = Map.of();

    private Formas() {}

    // ------------------------------------------------------------------ consultar (vale nos dois lados)

    private static int juntar(int forma, int modo, boolean voa) {
        return forma | modo << 4 | (voa ? 32 : 0);
    }

    private static int dados(Player p) {
        if (p == null) {
            return 0;
        }
        if (p.level().isClientSide()) {
            return CLIENTE.getOrDefault(p.getUUID(), 0);
        }
        if (Arauto.nivel(p) < 4) {
            return 0;
        }
        var d = p.getPersistentData();
        return juntar(d.getInt(CHAVE) & 3, d.getInt(MODO) & 1, p.getAbilities().flying || p.isFallFlying());
    }

    public static int forma(Player p) {
        return dados(p) & 3;
    }

    /** 0 voo estavel, 1 voo de rapina. */
    static int modo(Player p) {
        return dados(p) >> 4 & 1;
    }

    static boolean voa(Player p) {
        return (dados(p) & 32) != 0;
    }

    /** As asas planam agora como as de uma elytra? (Chamado pelos mixins de voo, nos dois lados.) */
    public static boolean plana(Player p) {
        int d = dados(p);
        return (d & 3) == RAPINA && (d >> 4 & 1) == 1 && (p.level().isClientSide() || livre(p));
    }

    static void receber(Map<UUID, Integer> novas) {
        CLIENTE.clear();
        CLIENTE.putAll(novas);
    }

    /** Pode usar os poderes da forma agora (no servidor). */
    static boolean livre(Player p) {
        return p instanceof ServerPlayer s && s.isAlive() && !s.isSpectator() && !MUDANDO.containsKey(s.getUUID()) && !Juizo.caido(s)
                && !EstatuaSculk.semPernas(s.getUUID()) && !QuedaRevive.caido(s) && !Casulo.dentro(s);
    }

    /** Um jogador que as garras podem levar ou morder. */
    static boolean presa(LivingEntity e) {
        return e instanceof ServerPlayer a && a.isAlive() && !a.isCreative() && !a.isSpectator() && !Arauto.eh(a)
                && !EstatuaSculk.semPernas(a.getUUID()) && !QuedaRevive.caido(a) && !Casulo.dentro(a)
                && !br.csmp.core.paz.Paz.eh(a.level());
    }

    // ------------------------------------------------------------------ mudar

    static void definir(ServerPlayer p, int forma) {
        int antes = p.getPersistentData().getInt(CHAVE);
        if (forma > 0 && Arauto.nivel(p) < 4) {
            Arauto.definir(p, 4, true);
        }
        if (antes == forma) {
            return;
        }
        Rapina.parar(p);
        p.getPersistentData().putInt(CHAVE, forma);
        p.getPersistentData().putInt(MODO, 0);
        if (MUDANDO.remove(p.getUUID()) != null) {
            MaoEntity.soltar(p);
        }
        if (forma > 0) {
            MUDANDO.put(p.getUUID(), -1);
        }
        ArautoLog.evento("Forma", p.getGameProfile().getName() + ": " + NOMES[antes] + " → " + NOMES[forma]);
        sincronizar(p.server, false);
    }

    /** O jogador deixou o nivel 4. */
    static void perder(ServerPlayer p) {
        if (p.getPersistentData().getInt(CHAVE) != 0) {
            definir(p, 0);
        }
    }

    static void sincronizar(MinecraftServer s, boolean sempre) {
        Map<UUID, Integer> m = new HashMap<>();
        for (ServerPlayer j : s.getPlayerList().getPlayers()) {
            int d = dados(j);
            // enquanto o casulo do nivel 4 nao abre, ninguem ve a forma
            if ((d & 3) != 0 && MUDANDO.getOrDefault(j.getUUID(), 0) >= 0) {
                m.put(j.getUUID(), d);
            }
        }
        if (!sempre && m.equals(enviado)) {
            return;
        }
        enviado = m;
        for (ServerPlayer j : s.getPlayerList().getPlayers()) {
            ArautoPayloads.enviar(j, new FormaPayloads.Lista(m));
        }
    }

    // ------------------------------------------------------------------ as garras

    static void garra(ServerPlayer p, int alvo) {
        int forma = forma(p);
        if (forma == 0 || !livre(p)) {
            return;
        }
        if (alvo < 0) {
            Rapina.soltar(p, false);
            return;
        }
        Entity e = p.level().getEntity(alvo);
        if (!(e instanceof LivingEntity vivo) || e == p || !vivo.isAlive() || !p.getMainHandItem().isEmpty()
                || p.getEyePosition().distanceToSqr(e.getBoundingBox().getCenter()) > 36.0D || !p.hasLineOfSight(e)) {
            return;
        }
        if (forma == RAPINA) {
            Rapina.capturar(p, vivo);
        } else {
            Carniceiro.garra(p, vivo);
        }
    }

    // ------------------------------------------------------------------ a mutacao

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        MinecraftServer s = evento.getServer();
        for (Iterator<Map.Entry<UUID, Integer>> it = MUDANDO.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ServerPlayer p = s.getPlayerList().getPlayer(e.getKey());
            if (p == null) {
                it.remove();
                continue;
            }
            if (!p.isAlive() || p.isSpectator() || Juizo.caido(p) || EstatuaSculk.semPernas(p.getUUID())) {
                it.remove();
                if (e.getValue() >= 0 && !Juizo.caido(p)) {
                    MaoEntity.soltar(p);
                }
                continue;
            }
            if (Casulo.dentro(p)) {
                continue;
            }
            int t = e.getValue() + 1;
            e.setValue(t);
            int forma = p.getPersistentData().getInt(CHAVE);
            if (t == 0) {
                p.stopRiding();
                p.stopUsingItem();
                MaoEntity.travar(p);
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,
                        new ArautoPayloads.Gesto(p.getId(), forma == RAPINA ? Gestos.MUTA_RAPINA : Gestos.MUTA_CARNICEIRO));
            }
            passo(p, forma, t);
            if (t >= MUTACAO) {
                it.remove();
                MaoEntity.soltar(p);
                NucleoEntity.sussurro(p, forma == RAPINA ? "O céu também é dele agora." : "A fome tem dentes.");
            }
        }
        sincronizar(s, false);
        if (s.getTickCount() % 10 == 0) {
            for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                if (forma(p) != 0) {
                    ArautoPayloads.enviar(p, new FormaPayloads.Estado(Carniceiro.faltaPerfurar(p), Carniceiro.faltaMorder(p), Rapina.leva(p)));
                }
            }
        }
    }

    /** Ossos estalando por baixo da pele, o sculk pingando, e no fim tudo se rompe de uma vez. */
    private static void passo(ServerPlayer p, int forma, int t) {
        ServerLevel m = p.serverLevel();
        double x = p.getX(), y = p.getY(), z = p.getZ();
        double alto = forma == RAPINA ? 1.0D : 1.3D;
        var sculk = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SCULK.defaultBlockState());
        if (t < ROMPE) {
            if (t % 9 == 4) {
                m.playSound(null, x, y + 1.0D, z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 1.3F, 0.5F + m.random.nextFloat() * 0.3F);
                m.playSound(null, x, y + 1.0D, z, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.PLAYERS, 1.2F, 0.5F + t * 0.006F);
                m.sendParticles(sculk, x, y + alto, z, 8, 0.25D, 0.25D, 0.25D, 0.05D);
            }
            if (t % 14 == 0) {
                m.playSound(null, x, y + 1.0D, z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.6F, 0.6F + t * 0.006F);
            }
        }
        if (t == ROMPE) {
            m.playSound(null, x, y + 1.0D, z, SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.PLAYERS, 2.0F, 0.5F);
            m.playSound(null, x, y + 1.0D, z, SoundEvents.WARDEN_ROAR, SoundSource.PLAYERS, 2.0F, forma == RAPINA ? 1.5F : 1.1F);
            m.sendParticles(sculk, x, y + alto, z, 90, 0.45D, 0.45D, 0.45D, 0.25D);
            m.sendParticles(ParticleTypes.SCULK_SOUL, x, y + alto, z, 16, 0.5D, 0.5D, 0.5D, 0.05D);
        }
    }

    @SubscribeEvent
    public static void ferir(LivingIncomingDamageEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p && MUDANDO.getOrDefault(p.getUUID(), -1) >= 0
                && !evento.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            evento.setCanceled(true);
        }
    }

    // ------------------------------------------------------------------ entrar, sair, renascer

    @SubscribeEvent
    public static void entrou(PlayerEvent.PlayerLoggedInEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p) {
            sincronizar(p.server, true);
        }
    }

    @SubscribeEvent
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p) {
            Rapina.parar(p);
            if (MUDANDO.remove(p.getUUID()) != null) {
                MaoEntity.soltar(p);
            }
        }
    }

    @SubscribeEvent
    public static void clonou(PlayerEvent.Clone evento) {
        for (String k : new String[] {CHAVE, MODO}) {
            int v = evento.getOriginal().getPersistentData().getInt(k);
            if (v > 0) {
                evento.getEntity().getPersistentData().putInt(k, v);
            }
        }
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        MUDANDO.clear();
        enviado = Map.of();
        Rapina.limpar();
        Carniceiro.limpar();
    }

    // ------------------------------------------------------------------ comando

    /** /csmp arauto forma (jogadores) rapina|carniceiro|nenhuma */
    static LiteralArgumentBuilder<CommandSourceStack> comando() {
        var quem = Commands.argument("jogadores", EntityArgument.players());
        String[] nomes = {"nenhuma", "rapina", "carniceiro"};
        for (int i = 0; i < nomes.length; i++) {
            int forma = i;
            quem = quem.then(Commands.literal(nomes[i])
                    .executes(ctx -> mudar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), forma)));
        }
        return Commands.literal("forma").then(quem);
    }

    private static int mudar(CommandSourceStack fonte, Collection<ServerPlayer> jogadores, int forma) {
        int n = 0;
        for (ServerPlayer p : jogadores) {
            String nome = p.getGameProfile().getName();
            if (forma > 0 && (Juizo.caido(p) || EstatuaSculk.semPernas(p.getUUID()) || !p.isAlive())) {
                Msg.erro(fonte, nome + " está caído, morto ou virou estátua.");
                continue;
            }
            if (p.getPersistentData().getInt(CHAVE) == forma) {
                Msg.erro(fonte, nome + (forma == 0 ? " não tem forma nenhuma." : " já é " + NOMES[forma] + "."));
                continue;
            }
            definir(p, forma);
            Msg.ok(fonte, nome + (forma == 0 ? " perdeu a forma e continua Arauto nível 4." : " está virando Arauto nível 4: " + NOMES[forma] + "."), true);
            n++;
        }
        return n;
    }
}
