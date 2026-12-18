package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A Vigilia: a ultima prova do Arauto (nivel 3 para 4). Ele precisa resistir 15 minutos perto do Monolito onde entregou
 * as reliquias. O ceu escurece para todos e o servidor inteiro e avisado de onde ele esta. Morrer, sair do jogo ou se
 * afastar mais de 48 blocos por 30 segundos acaba com a Vigilia (as reliquias ja entregues continuam valendo).
 */
@EventBusSubscriber(modid = CsmpMod.ID)
final class Vigilia {
    static final int DURACAO = 20 * 60 * 15;
    private static final double RAIO = 48.0D;
    private static final Map<UUID, Vigilia> ATIVAS = new HashMap<>();

    final String monolito;
    final long fim;
    int fora;

    private Vigilia(String monolito, long fim) {
        this.monolito = monolito;
        this.fim = fim;
    }

    static boolean ativa(MinecraftServer servidor) {
        return !ATIVAS.isEmpty();
    }

    static boolean tem(ServerPlayer p) {
        return ATIVAS.containsKey(p.getUUID());
    }

    static void comecar(ServerPlayer p, String monolito) {
        long agora = p.server.overworld().getGameTime();
        ATIVAS.put(p.getUUID(), new Vigilia(monolito, agora + DURACAO));
        Monolito.Dados d = Monolito.dados(p.server, monolito);
        String onde = d == null ? "" : " (" + d.centro.getX() + ", " + d.centro.getZ() + ")";
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) {
            Cerco.titulo(o, Component.literal("Vigília").withStyle(ChatFormatting.DARK_AQUA),
                    Component.literal("Um Arauto está ascendendo").withStyle(ChatFormatting.GRAY));
            o.sendSystemMessage(Component.literal("O céu escurece. Um Arauto está ascendendo no Monolito " + monolito + onde
                    + ". Em 15 minutos, ele estará completo.").withStyle(ChatFormatting.DARK_AQUA));
            o.playNotifySound(SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 0.8F, 0.5F);
        }
        ArautoLog.evento("Vigília", p.getGameProfile().getName() + " começou a Vigília no Monolito " + monolito + onde + ".");
    }

    /** Pelo comando: vence ou cancela a Vigilia deste jogador. */
    static void forcar(ServerPlayer p, boolean vencer) {
        Vigilia v = ATIVAS.remove(p.getUUID());
        if (v == null && !vencer) {
            return;
        }
        if (vencer) {
            acabar(p, true, "comando");
        }
    }

    static void cancelarTodas(MinecraftServer servidor) {
        ATIVAS.clear();
    }

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        MinecraftServer servidor = evento.getServer();
        if (ATIVAS.isEmpty() || servidor.getTickCount() % 20 != 0) {
            return;
        }
        long agora = servidor.overworld().getGameTime();
        Iterator<Map.Entry<UUID, Vigilia>> it = ATIVAS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Vigilia> e = it.next();
            ServerPlayer p = servidor.getPlayerList().getPlayer(e.getKey());
            Vigilia v = e.getValue();
            if (p == null) {
                it.remove();
                ArautoLog.evento("Vigília", "A Vigília no Monolito " + v.monolito + " acabou: o Arauto saiu do jogo.");
                continue;
            }
            Monolito.Dados d = Monolito.dados(servidor, v.monolito);
            if (d == null || d.estado == Monolito.Estado.DERROTADO || d.estado == Monolito.Estado.DESFAZENDO) {
                it.remove();
                acabar(p, false, "o Monolito caiu");
                continue;
            }
            boolean perto = d.mundo == p.level().dimension()
                    && p.position().distanceToSqr(Vec3.atCenterOf(d.centro)) < RAIO * RAIO;
            v.fora = perto ? 0 : v.fora + 20;
            if (v.fora >= 20 * 30) {
                it.remove();
                acabar(p, false, "o Arauto se afastou");
                continue;
            }
            long falta = v.fim - agora;
            if (falta <= 0) {
                it.remove();
                acabar(p, true, null);
                continue;
            }
            String texto = perto ? "Vigília: " + falta / 20 / 60 + ":" + String.format("%02d", falta / 20 % 60)
                    : "Volte ao Monolito! " + (30 - v.fora / 20) + " s";
            p.displayClientMessage(Component.literal(texto).withStyle(perto ? ChatFormatting.DARK_AQUA : ChatFormatting.RED), true);
            if (agora % (20 * 30) < 20) {
                ServerLevel m = p.serverLevel();
                m.playSound(null, d.centro.above(6), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 6.0F, 0.5F);
            }
        }
    }

    private static void acabar(ServerPlayer p, boolean venceu, String motivo) {
        MinecraftServer servidor = p.server;
        if (venceu) {
            for (ServerPlayer o : servidor.getPlayerList().getPlayers()) {
                Cerco.titulo(o, Component.literal("Arauto completo").withStyle(ChatFormatting.DARK_AQUA), null);
                o.playNotifySound(SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 0.8F, 0.5F);
            }
            ArautoLog.evento("Vigília", p.getGameProfile().getName() + " venceu a Vigília e chegou ao nível 4.");
        } else {
            p.sendSystemMessage(Component.literal("A Vigília se quebrou: " + motivo + ". Volte ao Monolito para tentar de novo.")
                    .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
            for (ServerPlayer o : servidor.getPlayerList().getPlayers()) {
                if (o != p) {
                    o.sendSystemMessage(Component.literal("A Vigília foi interrompida. O céu clareia.").withStyle(ChatFormatting.GOLD));
                }
            }
            ArautoLog.evento("Vigília", "A Vigília de " + p.getGameProfile().getName() + " falhou: " + motivo + ".");
        }
        Missao.vigiliaAcabou(p, venceu);
    }

    @SubscribeEvent
    public static void aoMorrer(LivingDeathEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p && ATIVAS.remove(p.getUUID()) != null) {
            acabar(p, false, "o Arauto morreu");
        }
    }

    @SubscribeEvent
    public static void aoSair(PlayerEvent.PlayerLoggedOutEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p && ATIVAS.remove(p.getUUID()) != null) {
            ArautoLog.evento("Vigília", "A Vigília de " + p.getGameProfile().getName() + " acabou: saiu do jogo.");
            Missao.vigiliaAcabou(p, false);
        }
    }
}
