package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * O fim do seculo Sculk: o oitavo Monolito caiu. Aurora no ceu, todo o sculk das raizes seca, e os Arautos caem no
 * chao queimando, sem conseguir se mexer. Comeca o Juizo (2 minutos): cada Puro recebe um Frasco de Luz Liquida
 * (purifica: o Arauto volta a ser Puro) e uma Lamina Purificadora (executa: o Arauto morre e volta como Puro).
 * Quem nao for julgado em 2 minutos e purificado. Quem estava fora do jogo e purificado ao entrar.
 * Fora do Juizo, a staff tambem derruba um Arauto (/csmp arauto cair): ele fica de joelhos, sem se machucar, ate ser
 * curado (comando ou Frasco de Luz) ou levantado. Isso fica salvo: sair e entrar nao levanta.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Juizo {
    static final int DURACAO = 20 * 120;
    static final int AURORA = 20 * 60 * 10;

    private static long fim = -1;
    private static final Set<UUID> CAIDOS = new HashSet<>();

    private Juizo() {}

    static boolean ativo() {
        return fim > 0;
    }

    /** Marca, no jogador, de quem foi derrubado por comando. */
    private static final String CHAVE_CAIDO = "csmp_arauto_caido";

    public static boolean caido(ServerPlayer p) {
        return CAIDOS.contains(p.getUUID());
    }

    static void comecar(MinecraftServer servidor) {
        Monolito.Salvos s = Monolito.Salvos.de(servidor);
        s.fim = true;
        s.setDirty();
        Vigilia.cancelarTodas(servidor);
        Raiz.secarTudo(servidor);
        fim = servidor.overworld().getGameTime() + DURACAO;
        PacketDistributor.sendToAllPlayers(new ArautoPayloads.Aurora(AURORA));
        for (ServerPlayer p : servidor.getPlayerList().getPlayers()) {
            Cerco.titulo(p, Component.literal("O fim do Sculk").withStyle(ChatFormatting.GOLD),
                    Component.literal("Juízo: 2 minutos").withStyle(ChatFormatting.YELLOW));
            p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.MASTER, 1.0F, 0.8F);
            p.sendSystemMessage(Component.literal("Os Arautos caíram. Puros: o Frasco de Luz Líquida purifica, a Lâmina "
                    + "Purificadora executa. Quem não for julgado em 2 minutos será purificado.").withStyle(ChatFormatting.GOLD));
            if (Arauto.eh(p)) {
                derrubar(p);
            } else {
                dar(p, new ItemStack(CsmpRegistro.FRASCO_DE_LUZ.get()));
                dar(p, new ItemStack(CsmpRegistro.LAMINA_PURIFICADORA.get()));
            }
        }
        ArautoLog.evento("Juízo", "O último Monolito caiu. O século Sculk terminou e o Juízo começou ("
                + CAIDOS.size() + " Arautos caídos).");
    }

    private static void dar(ServerPlayer p, ItemStack s) {
        if (!p.getInventory().add(s)) {
            p.drop(s, false);
        }
    }

    private static void derrubar(ServerPlayer p) {
        CAIDOS.add(p.getUUID());
        MaoEntity.travar(p);
        p.stopRiding();
        p.stopUsingItem();
        p.closeContainer();
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.WARDEN_DEATH, SoundSource.PLAYERS, 1.2F, 0.8F);
        NucleoEntity.sussurro(p, "A luz queima. Você não consegue se levantar.");
        avisar(p.server);
    }

    /** /csmp arauto cair: o Arauto cai de joelhos ate ser curado ou levantado. Falso se nao e Arauto ou ja caiu. */
    static boolean derrubarPorComando(ServerPlayer p) {
        if (!Arauto.eh(p) || caido(p) || !p.isAlive() || p.isSpectator()
                || br.csmp.core.sculk.EstatuaSculk.semPernas(p.getUUID())) {
            return false;
        }
        Casulo.cancelar(p);
        Arauto.sincronizar(p.server); // o casulo escondia o nivel novo
        p.getPersistentData().putBoolean(CHAVE_CAIDO, true);
        derrubar(p);
        ArautoLog.evento("Queda", p.getGameProfile().getName() + " caiu.");
        return true;
    }

    /** Cura um Arauto caido (volta a ser Puro). Falso se ele nao esta caido. */
    public static boolean curar(ServerPlayer alvo, ServerPlayer quem) {
        return purificar(alvo, quem);
    }

    /** Diz a todos quem esta caido agora. */
    private static void avisar(MinecraftServer servidor) {
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        for (UUID id : CAIDOS) {
            ServerPlayer p = servidor.getPlayerList().getPlayer(id);
            if (p != null) {
                ids.add(p.getId());
            }
        }
        PacketDistributor.sendToAllPlayers(new ArautoPayloads.Caidos(ids));
    }

    /** Voltou a ser Puro por outro caminho (comando): levanta. */
    static void liberar(ServerPlayer p) {
        if (caido(p)) {
            soltar(p);
        }
    }

    private static void soltar(ServerPlayer p) {
        CAIDOS.remove(p.getUUID());
        p.getPersistentData().remove(CHAVE_CAIDO);
        MaoEntity.soltar(p);
        p.clearFire();
        avisar(p.server);
    }

    /** Frasco de Luz Liquida usado num Arauto caido. */
    static boolean purificar(ServerPlayer alvo, ServerPlayer quem) {
        if (!caido(alvo)) {
            return false;
        }
        soltar(alvo);
        Arauto.definir(alvo, 0, false);
        ServerLevel m = alvo.serverLevel();
        m.sendParticles(ParticleTypes.END_ROD, alvo.getX(), alvo.getY() + 1.0D, alvo.getZ(), 60, 0.4D, 0.8D, 0.4D, 0.08D);
        m.playSound(null, alvo.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.5F, 1.2F);
        NucleoEntity.sussurro(alvo, "A luz te devolve.");
        ArautoLog.evento(ativo() ? "Juízo" : "Cura", alvo.getGameProfile().getName() + " foi purificado"
                + (quem != null ? " por " + quem.getGameProfile().getName() : ativo() ? " (tempo esgotado)" : " (comando)") + ".");
        return true;
    }

    /** Lamina Purificadora num Arauto caido: morre e volta como Puro. */
    static void executar(ServerPlayer alvo, ServerPlayer quem) {
        soltar(alvo);
        Arauto.definir(alvo, 0, false);
        ServerLevel m = alvo.serverLevel();
        m.sendParticles(ParticleTypes.FLASH, alvo.getX(), alvo.getY() + 1.0D, alvo.getZ(), 1, 0, 0, 0, 0);
        m.playSound(null, alvo.blockPosition(), SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 1.0F, 1.4F);
        ArautoLog.evento("Juízo", alvo.getGameProfile().getName() + " foi executado por " + quem.getGameProfile().getName() + ".");
        alvo.kill();
    }

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        if (fim < 0 && CAIDOS.isEmpty()) {
            return;
        }
        MinecraftServer servidor = evento.getServer();
        long agora = servidor.overworld().getGameTime();
        if (agora % 10 == 0) {
            avisar(servidor);
            for (UUID id : CAIDOS) {
                ServerPlayer p = servidor.getPlayerList().getPlayer(id);
                if (p != null) {
                    if (fim > 0) {
                        p.setRemainingFireTicks(40);
                    }
                    MaoEntity.manter(p);
                    p.serverLevel().sendParticles(ParticleTypes.SCULK_SOUL, p.getX(), p.getY() + 0.4D, p.getZ(), 2, 0.4D, 0.2D,
                            0.4D, 0.03D);
                }
            }
        }
        if (fim > 0 && agora >= fim) {
            fim = -1;
            for (UUID id : Set.copyOf(CAIDOS)) {
                ServerPlayer p = servidor.getPlayerList().getPlayer(id);
                if (p != null) {
                    purificar(p, null);
                }
            }
            CAIDOS.clear();
            PacketDistributor.sendToAllPlayers(new ArautoPayloads.Caidos(java.util.List.of()));
            for (ServerPlayer p : servidor.getPlayerList().getPlayers()) {
                recolher(p);
                p.sendSystemMessage(Component.literal("O Juízo terminou. A luz voltou.").withStyle(ChatFormatting.GOLD));
            }
            ArautoLog.evento("Juízo", "O Juízo terminou.");
        }
    }

    /** O Frasco e a Lamina so existem durante o Juizo. */
    private static void recolher(ServerPlayer p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(CsmpRegistro.FRASCO_DE_LUZ.get()) || s.is(CsmpRegistro.LAMINA_PURIFICADORA.get())) {
                inv.setItem(i, ItemStack.EMPTY);
            }
        }
    }

    @SubscribeEvent
    public static void aoEntrar(PlayerEvent.PlayerLoggedInEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer p) || !Monolito.fim(p.server)) {
            return;
        }
        if (fim < 0) {
            recolher(p);
        }
        if (!Arauto.eh(p)) {
            return;
        }
        if (fim > 0) {
            derrubar(p);
        } else {
            Arauto.definir(p, 0, false);
            NucleoEntity.sussurro(p, "Enquanto você dormia, a luz te devolveu.");
            ArautoLog.evento("Juízo", p.getGameProfile().getName() + " entrou depois do Juízo e foi purificado.");
        }
    }

    @SubscribeEvent
    public static void aoSair(PlayerEvent.PlayerLoggedOutEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p && CAIDOS.contains(p.getUUID())) {
            boolean porComando = p.getPersistentData().getBoolean(CHAVE_CAIDO);
            soltar(p);
            if (porComando) {
                p.getPersistentData().putBoolean(CHAVE_CAIDO, true); // cai de novo quando voltar
            }
        }
    }

    /** Quem saiu caido (por comando) volta caido. */
    @SubscribeEvent
    public static void aoVoltar(PlayerEvent.PlayerLoggedInEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p && p.getPersistentData().getBoolean(CHAVE_CAIDO) && !caido(p)) {
            if (Arauto.eh(p)) {
                derrubar(p);
            } else {
                p.getPersistentData().remove(CHAVE_CAIDO);
            }
        }
    }

    @SubscribeEvent
    public static void aoRenascer(PlayerEvent.PlayerRespawnEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p && caido(p)) {
            soltar(p);
        }
    }

    @SubscribeEvent
    public static void aoParar(net.neoforged.neoforge.event.server.ServerStoppedEvent evento) {
        CAIDOS.clear();
        fim = -1;
    }

    // caido nao ataca, nao usa nada e nao quebra blocos

    @SubscribeEvent
    public static void aoAtacar(net.neoforged.neoforge.event.entity.player.AttackEntityEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer p && caido(p)) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoUsarItem(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem evento) {
        if (evento.getEntity() instanceof ServerPlayer p && caido(p)) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoUsarBloco(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock evento) {
        if (evento.getEntity() instanceof ServerPlayer p && caido(p)) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoBaterNoBloco(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock evento) {
        if (evento.getEntity() instanceof ServerPlayer p && caido(p)) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoFerir(LivingIncomingDamageEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer alvo) || !caido(alvo)) {
            return;
        }
        if (evento.getSource().is(net.minecraft.tags.DamageTypeTags.IS_FIRE)) {
            evento.setCanceled(true); // o fogo do Juizo nao mata
            return;
        }
        if (evento.getSource().getEntity() instanceof ServerPlayer quem
                && quem.getMainHandItem().is(CsmpRegistro.LAMINA_PURIFICADORA.get())) {
            evento.setCanceled(true);
            executar(alvo, quem);
            return;
        }
        if (fim < 0 && !evento.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            evento.setCanceled(true); // caido por comando: espera a cura sem se machucar
        }
    }
}
