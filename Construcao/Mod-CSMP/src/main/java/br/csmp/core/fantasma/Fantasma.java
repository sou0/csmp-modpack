package br.csmp.core.fantasma;

import br.csmp.core.CsmpMod;
import br.csmp.core.mixin.InfoDeJogadorAcessor;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Duas coisas em cima do /vanish (Vanishmod): a lista de quem continua enxergando voce, e o modo interagir, em que
 * ninguem te ve mas o teu boneco continua no jogo dos outros, entao voz, instrumento e sons saem dele.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Fantasma {
    private Fantasma() {}

    private static final String LISTA = "CsmpVanishVe";
    private static final String INTERAGIR = "CsmpVanishInteragir";
    /** Ligado enquanto o Vanishmod decide mensagens de entrar, sair e morrer: ai o modo interagir continua sumido. */
    public static final ThreadLocal<Boolean> SO_MENSAGEM = ThreadLocal.withInitial(() -> false);

    private record Estado(Map<UUID, String> veem, boolean interagir) {}

    private static final Map<UUID, Estado> ESTADOS = new ConcurrentHashMap<>();
    /** Quem saiu estando invisivel: o "saiu do jogo" e mandado quando a pessoa ja nao esta na lista. */
    private static final Map<UUID, ServerPlayer> SAINDO = new ConcurrentHashMap<>();
    /** Quem acabou de entrar no modo interagir: o servidor hibrido lista a pessoa depois de ela aparecer no mundo. */
    private static final Set<UUID> REPETIR_TAB = new HashSet<>();

    private static CompoundTag guardado(ServerPlayer j) {
        return j.getPersistentData().getCompound("PlayerPersisted");
    }

    private static Estado estado(ServerPlayer j) {
        return ESTADOS.computeIfAbsent(j.getUUID(), k -> {
            Map<UUID, String> veem = new LinkedHashMap<>();
            for (Tag t : guardado(j).getList(LISTA, Tag.TAG_COMPOUND)) {
                CompoundTag um = (CompoundTag) t;
                veem.put(um.getUUID("id"), um.getString("nome"));
            }
            return new Estado(Map.copyOf(veem), guardado(j).getBoolean(INTERAGIR));
        });
    }

    private static void gravar(ServerPlayer j, Map<UUID, String> veem, boolean interagir) {
        CompoundTag persistente = j.getPersistentData();
        CompoundTag dados = guardado(j);
        ListTag lista = new ListTag();
        veem.forEach((id, nome) -> {
            CompoundTag um = new CompoundTag();
            um.putUUID("id", id);
            um.putString("nome", nome);
            lista.add(um);
        });
        dados.put(LISTA, lista);
        dados.putBoolean(INTERAGIR, interagir);
        persistente.put("PlayerPersisted", dados);
        ESTADOS.put(j.getUUID(), new Estado(Map.copyOf(veem), interagir));
    }

    public static boolean vanished(ServerPlayer j) {
        return guardado(j).getBoolean("Vanished");
    }

    public static boolean interagindo(ServerPlayer j) {
        return vanished(j) && estado(j).interagir();
    }

    public static List<String> nomesNaLista(ServerPlayer j) {
        return new ArrayList<>(estado(j).veem().values());
    }

    private static boolean temMod(ServerPlayer j) {
        return j.connection != null && j.connection.hasChannel(FantasmaPayload.TYPE);
    }

    /** O Vanishmod vai esconder {@code alvo} de {@code quemOlha}: nos deixamos passar? */
    public static boolean liberado(Entity quemOlha, Entity alvo) {
        if (!(alvo instanceof ServerPlayer a) || !(quemOlha instanceof ServerPlayer q)) {
            return false;
        }
        Estado e = estado(a);
        return e.veem().containsKey(q.getUUID()) || e.interagir() && !SO_MENSAGEM.get() && temMod(q);
    }

    /** No modo interagir a pessoa passa para o mundo, mas nao para o /list nem para os seletores dos outros. */
    public static boolean foraDasListas(Object alvo, Entity quemPergunta) {
        return alvo instanceof ServerPlayer a && quemPergunta instanceof ServerPlayer q && a != q && interagindo(a)
                && !estado(a).veem().containsKey(q.getUUID());
    }

    /**
     * Entrar, sair, morrer e conquista de quem esta invisivel. O Vanishmod faz isso, mas no servidor hibrido a
     * mensagem chega embrulhada de outro jeito e passava direto.
     */
    public static boolean segredo(ServerPlayer quemLe, Component mensagem) {
        if (!(mensagem.getContents() instanceof TranslatableContents conteudo) || quemLe.server == null) {
            return false;
        }
        String chave = conteudo.getKey();
        if (!(chave.startsWith("multiplayer.player.joined") || chave.startsWith("multiplayer.player.left")
                || chave.startsWith("death.") || chave.startsWith("chat.type.advancement."))
                || conteudo.getArgs().length == 0 || !(conteudo.getArgs()[0] instanceof Component nome)) {
            return false;
        }
        String quem = nome.getString();
        List<ServerPlayer> candidatos = new ArrayList<>(quemLe.server.getPlayerList().getPlayers());
        candidatos.addAll(SAINDO.values());
        for (ServerPlayer p : candidatos) {
            if (p != quemLe && vanished(p) && !estado(p).veem().containsKey(quemLe.getUUID())
                    && (quem.equals(p.getDisplayName().getString()) || quem.equals(p.getGameProfile().getName()))) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ avisos para os jogos

    private static void enviar(ServerPlayer para, ServerPlayer fantasma) {
        if (para == fantasma || !temMod(para)) {
            return;
        }
        boolean esconde = interagindo(fantasma) && !estado(fantasma).veem().containsKey(para.getUUID());
        PacketDistributor.sendToPlayer(para, new FantasmaPayload(fantasma.getUUID(), esconde));
    }

    private static void enviarATodos(ServerPlayer fantasma) {
        for (ServerPlayer j : fantasma.server.getPlayerList().getPlayers()) {
            enviar(j, fantasma);
        }
    }

    /** Some da lista do TAB sem o jogo esquecer a pessoa (sem isso ele nao desenha nem ouve o boneco). */
    private static void tirarDoTab(ServerPlayer para, ServerPlayer fantasma) {
        if (para == fantasma || !interagindo(fantasma) || estado(fantasma).veem().containsKey(para.getUUID())) {
            return;
        }
        ClientboundPlayerInfoUpdatePacket pacote = new ClientboundPlayerInfoUpdatePacket(
                EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED), List.of(fantasma));
        ((InfoDeJogadorAcessor) pacote).csmp$setEntries(pacote.entries().stream()
                .map(e -> new ClientboundPlayerInfoUpdatePacket.Entry(e.profileId(), e.profile(), false, e.latency(),
                        e.gameMode(), e.displayName(), e.chatSession()))
                .toList());
        para.connection.send(pacote);
    }

    private static void tirarDoTabDeTodos(ServerPlayer fantasma) {
        for (ServerPlayer j : fantasma.server.getPlayerList().getPlayers()) {
            tirarDoTab(j, fantasma);
        }
    }

    // ------------------------------------------------------------------ comandos

    private static void chamarVanishmod(String metodo, Class<?>[] tipos, Object... argumentos) {
        try {
            Class.forName("redstonedubstep.mods.vanishmod.VanishingHandler").getMethod(metodo, tipos)
                    .invoke(null, argumentos);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Vanishmod diferente do esperado", e);
        }
    }

    /** Refaz quem ve quem; o Vanishmod manda e tira os bonecos e a lista do TAB. */
    private static void atualizar(ServerPlayer j) {
        chamarVanishmod("sendPacketsOnVanish", new Class<?>[] {ServerPlayer.class, ServerLevel.class, boolean.class},
                j, j.serverLevel(), true);
    }

    /** Devolve true se ficou no modo interagir. */
    public static boolean alternarInteragir(ServerPlayer j) {
        boolean estava = interagindo(j);
        gravar(j, estado(j).veem(), !estava);
        // o recado vai antes de o boneco aparecer, para ninguem ver um clarao
        enviarATodos(j);
        if (!vanished(j)) {
            chamarVanishmod("toggleVanish", new Class<?>[] {ServerPlayer.class}, j);
            enviarATodos(j);
        } else {
            atualizar(j);
        }
        tirarDoTabDeTodos(j);
        return !estava;
    }

    public static int mostrar(ServerPlayer j, Iterable<GameProfile> quem, boolean mostrar) {
        Map<UUID, String> veem = new LinkedHashMap<>(estado(j).veem());
        int mudaram = 0;
        for (GameProfile p : quem) {
            if (p.getId().equals(j.getUUID())) {
                continue;
            }
            boolean mudou = mostrar ? veem.put(p.getId(), p.getName()) == null : veem.remove(p.getId()) != null;
            mudaram += mudou ? 1 : 0;
        }
        gravar(j, veem, estado(j).interagir());
        if (mudaram > 0 && vanished(j)) {
            enviarATodos(j);
            atualizar(j);
            tirarDoTabDeTodos(j);
        }
        return mudaram;
    }

    public static int ocultarNome(ServerPlayer j, String nome) {
        return estado(j).veem().entrySet().stream().filter(e -> e.getValue().equalsIgnoreCase(nome)).findFirst()
                .map(e -> mostrar(j, List.of(new GameProfile(e.getKey(), e.getValue())), false)).orElse(0);
    }

    // ------------------------------------------------------------------ entradas, saidas, desligar o vanish

    /** O Vanishmod mudou a marca de alguem (comando, fila ou entrada no servidor). */
    public static void mudouOVanish(ServerPlayer j, boolean vanished) {
        if (!vanished && estado(j).interagir()) {
            gravar(j, estado(j).veem(), false);
            enviarATodos(j);
        } else if (vanished) {
            enviarATodos(j);
        }
    }

    /** Vem antes de o boneco ser mandado aos outros (entrada no servidor e troca de mundo). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void vaiAparecer(EntityJoinLevelEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer j && j.connection != null && interagindo(j)) {
            enviarATodos(j);
            tirarDoTabDeTodos(j);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void entrou(PlayerEvent.PlayerLoggedInEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer novo)) {
            return;
        }
        SAINDO.remove(novo.getUUID());
        for (ServerPlayer outro : novo.server.getPlayerList().getPlayers()) {
            if (outro != novo && interagindo(outro)) {
                enviar(novo, outro);
                tirarDoTab(novo, outro);
            }
        }
        if (interagindo(novo)) {
            enviarATodos(novo);
            tirarDoTabDeTodos(novo);
            REPETIR_TAB.add(novo.getUUID());
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        if (REPETIR_TAB.isEmpty()) {
            return;
        }
        for (UUID id : REPETIR_TAB) {
            ServerPlayer j = evento.getServer().getPlayerList().getPlayer(id);
            if (j != null) {
                tirarDoTabDeTodos(j);
            }
        }
        REPETIR_TAB.clear();
    }

    @SubscribeEvent
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer j && vanished(j)) {
            estado(j);
            SAINDO.put(j.getUUID(), j);
        } else {
            ESTADOS.remove(evento.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        ESTADOS.clear();
        SAINDO.clear();
        REPETIR_TAB.clear();
    }
}
