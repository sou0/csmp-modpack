package br.csmp.core.som;

import br.csmp.core.CsmpMod;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Lado do servidor do Emissor de Som.
 * <ul>
 *   <li><b>Sincronia:</b> guarda cada emissor que pode estar tocando ({@link Ativo}) e manda o estado completo para
 *       quem entra no alcance. O cliente calcula a posicao na musica pelo relogio do jogo, entao quem chega no meio
 *       ouve o meio, igual a quem ja estava la.</li>
 *   <li><b>Movimento:</b> bloco num elevador/contraption do Create ({@link SomCompat}) ou numa nave do Sable: a
 *       posicao e atualizada e reenviada.</li>
 *   <li><b>Audios:</b> ficam em {@code <mundo>/csmp_sons/<sha1>.<ext>} (o nome e o hash do conteudo).</li>
 * </ul>
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class ServerSom {
    private ServerSom() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    public static final int MAX_BYTES = 12 * 1024 * 1024;
    private static final Pattern ID = Pattern.compile("[0-9a-f]{40}\\.(ogg|mp3|wav)");
    private static final long INTERVALO_PEDIDO_MS = 20_000L;
    /** Depois de ligar, por quanto tempo o servidor ainda lembra do emissor fora do mundo (som de uma vez longo). */
    private static final long TEMPO_VIVO = 20L * 60 * 30;
    /** Folga alem do alcance antes de esquecer quem se afastou (evita ficar mandando e tirando na borda). */
    private static final double FOLGA = 48.0D;

    // ================= sincronia =================

    private static final class Ativo {
        final UUID id;
        ResourceKey<Level> dim;
        /** Onde o bloco esta no mundo; null enquanto esta andando num contraption. */
        BlockPos bloco;
        Vec3 pos = Vec3.ZERO;
        boolean noMundo;
        List<SomFaixa> faixas = List.of();
        boolean ligado;
        long inicio = -1L;
        long vistoAndando;
        int ausente;
        final Set<UUID> enviados = new HashSet<>();
        Vec3 posEnviada;

        Ativo(UUID id) {
            this.id = id;
        }
    }

    private static final Map<UUID, Ativo> ATIVOS = new HashMap<>();
    private static int relogio;

    /** O bloco carregou ou mudou (edicao, redstone). */
    static void atualizar(EmissorSomBE emissor) {
        if (!(emissor.getLevel() instanceof ServerLevel mundo)) {
            return;
        }
        // Blocos copiados (/clone, WorldEdit, pegar bloco com dados no criativo, estrutura) chegam com o mesmo id do
        // original e se sobrescreveriam: quem chega por ultimo ganha um id novo e vira outro emissor.
        Ativo existente = ATIVOS.get(emissor.id());
        if (existente != null && existente.noMundo && existente.bloco != null && !existente.bloco.equals(emissor.getBlockPos())
                && existente.dim == mundo.dimension() && mundo.isLoaded(existente.bloco)
                && mundo.getBlockEntity(existente.bloco) instanceof EmissorSomBE outro && outro != emissor
                && emissor.id().equals(outro.idSalvo())) {
            LOG.info("[CSMP] Emissor de Som em {} era copia do de {}: ganhou um id novo", emissor.getBlockPos(), existente.bloco);
            emissor.renovarId();
        }
        Ativo a = ATIVOS.computeIfAbsent(emissor.id(), Ativo::new);
        a.dim = mundo.dimension();
        a.bloco = emissor.getBlockPos();
        a.noMundo = true;
        a.pos = SomCompat.projetar(mundo, Vec3.atCenterOf(a.bloco));
        a.faixas = emissor.faixas();
        a.ligado = emissor.ligado();
        a.inicio = emissor.inicio();
        sincronizar(mundo, a, true);
    }

    static void descarregou(UUID id, long agora) {
        Ativo a = ATIVOS.get(id);
        if (a != null) {
            a.noMundo = false;
            if (!vivo(a, agora)) {
                esquecer(a);
            }
        }
    }

    static void removido(UUID id) {
        Ativo a = ATIVOS.get(id);
        if (a != null) {
            esquecer(a);
        }
    }

    /** O Create esta levando o bloco: posicao nova (no mundo). Os dados vem do bloco guardado no contraption. */
    static void andou(ServerLevel mundo, UUID id, CompoundTag dados, BlockState estado, Vec3 pos) {
        Ativo a = ATIVOS.get(id);
        if (a == null) {
            LOG.info("[CSMP] Create levou o Emissor de Som {} para {}", id, pos);
            a = new Ativo(id);
            a.faixas = SomFaixa.lerLista(dados);
            a.inicio = dados.contains("inicio") ? dados.getLong("inicio") : -1L;
            ATIVOS.put(id, a);
        }
        a.dim = mundo.dimension();
        a.bloco = null;
        a.noMundo = false;
        a.pos = SomCompat.projetar(mundo, pos);
        a.vistoAndando = mundo.getGameTime();
        if (estado != null && estado.hasProperty(EmissorSomBlock.LIGADO)) {
            a.ligado = estado.getValue(EmissorSomBlock.LIGADO);
        }
    }

    private static boolean vivo(Ativo a, long agora) {
        return a.ligado || (a.inicio >= 0 && agora - a.inicio < TEMPO_VIVO);
    }

    /**
     * Manda o pacote so se o jogo do jogador conhece esse canal. O registro e opcional (quem tem o mod antigo ou
     * nao tem o mod entra mesmo assim) e mandar para quem nao tem derrubava o servidor inteiro.
     */
    private static void enviar(ServerPlayer p, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        try {
            if (p.connection != null && p.connection.hasChannel(payload)) {
                PacketDistributor.sendToPlayer(p, payload);
            }
        } catch (UnsupportedOperationException e) {
            // o jogador perdeu o canal no meio do caminho: nao e motivo para derrubar o servidor
        }
    }

    private static void esquecer(Ativo a) {
        ATIVOS.remove(a.id);
        MinecraftServer servidor = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (servidor == null) {
            return;
        }
        for (UUID u : a.enviados) {
            ServerPlayer p = servidor.getPlayerList().getPlayer(u);
            if (p != null) {
                enviar(p, new SomPayloads.Remover(a.id));
            }
        }
        a.enviados.clear();
    }

    private static SomPayloads.Estado estado(Ativo a) {
        BlockPos bloco = a.bloco != null ? a.bloco : BlockPos.containing(a.pos);
        return new SomPayloads.Estado(a.id, a.dim.location(), bloco, a.pos, a.ligado, a.inicio, a.faixas);
    }

    /**
     * Manda o estado para quem esta no alcance e ainda nao tem ({@code tudo}: para todos no alcance, porque mudou),
     * a posicao nova se o bloco andou, e tira de quem se afastou.
     */
    private static void sincronizar(ServerLevel mundo, Ativo a, boolean tudo) {
        double alcance = SomFaixa.alcance(a.faixas);
        boolean temSom = alcance > 0.0D;
        alcance += 24.0D;
        boolean mexeu = a.posEnviada == null || a.posEnviada.distanceToSqr(a.pos) > 0.04D;
        MinecraftServer servidor = mundo.getServer();
        a.enviados.removeIf(u -> {
            ServerPlayer p = servidor.getPlayerList().getPlayer(u);
            return p == null || p.level() != mundo;
        });
        SomPayloads.Estado estado = null;
        for (ServerPlayer p : mundo.players()) {
            double d2 = p.distanceToSqr(a.pos);
            boolean perto = temSom && d2 <= alcance * alcance;
            boolean tem = a.enviados.contains(p.getUUID());
            if (perto && (!tem || tudo)) {
                if (estado == null) {
                    estado = estado(a);
                }
                enviar(p, estado);
                a.enviados.add(p.getUUID());
            } else if (perto && mexeu) {
                enviar(p, new SomPayloads.Posicao(a.id, a.pos));
            } else if (!perto && tem && (tudo || !temSom || d2 > (alcance + FOLGA) * (alcance + FOLGA))) {
                enviar(p, new SomPayloads.Remover(a.id));
                a.enviados.remove(p.getUUID());
            }
        }
        if (mexeu) {
            a.posEnviada = a.pos;
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        if (++relogio % 10 != 0 || ATIVOS.isEmpty()) {
            return;
        }
        MinecraftServer servidor = evento.getServer();
        for (Iterator<Ativo> it = ATIVOS.values().iterator(); it.hasNext(); ) {
            Ativo a = it.next();
            ServerLevel mundo = a.dim == null ? null : servidor.getLevel(a.dim);
            if (mundo == null) {
                continue;
            }
            long agora = mundo.getGameTime();
            boolean andando = a.bloco == null;
            if ((andando && agora - a.vistoAndando > 200 && !vivo(a, agora)) || (!andando && !a.noMundo && !vivo(a, agora))) {
                it.remove();
                avisarRemocao(servidor, a);
                continue;
            }
            if (!andando && a.noMundo) {
                // sumiu sem passar pelo onRemove (/fill, /setblock, outro mod)?
                if (mundo.isLoaded(a.bloco) && !(mundo.getBlockEntity(a.bloco) instanceof EmissorSomBE e && a.id.equals(e.id()))) {
                    // um piston leva o bloco em ~2 ticks: so desiste se continuar sumido na conferencia seguinte
                    if (++a.ausente >= 2) {
                        it.remove();
                        avisarRemocao(servidor, a);
                    }
                    continue;
                }
                a.ausente = 0;
                a.pos = SomCompat.projetar(mundo, Vec3.atCenterOf(a.bloco));
            }
            sincronizar(mundo, a, false);
        }
    }

    private static void avisarRemocao(MinecraftServer servidor, Ativo a) {
        for (UUID u : a.enviados) {
            ServerPlayer p = servidor.getPlayerList().getPlayer(u);
            if (p != null) {
                enviar(p, new SomPayloads.Remover(a.id));
            }
        }
        a.enviados.clear();
    }

    @SubscribeEvent
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        UUID u = evento.getEntity().getUUID();
        for (Ativo a : ATIVOS.values()) {
            a.enviados.remove(u);
        }
        ENVIOS.remove(u);
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        ATIVOS.clear();
        ENVIOS.clear();
        PEDIDOS.clear();
    }

    // ================= edicao =================

    public static void editar(ServerPlayer jogador, BlockPos pos, List<SomFaixa> faixas) {
        if (!EmissorSomBlock.ehOp(jogador) || !jogador.level().isLoaded(pos)
                || jogador.distanceToSqr(pos.getCenter()) > 96.0D * 96.0D) {
            return;
        }
        if (jogador.level().getBlockEntity(pos) instanceof EmissorSomBE emissor) {
            for (SomFaixa f : faixas) {
                f.limitar();
            }
            emissor.definir(faixas);
        }
    }

    // ================= arquivos =================

    private static final class Envio {
        final int id;
        final String nome;
        final int total;
        final ByteArrayOutputStream dados = new ByteArrayOutputStream();
        int proxima;

        Envio(int id, String nome, int total) {
            this.id = id;
            this.nome = nome;
            this.total = total;
        }
    }

    private static final Map<UUID, Envio> ENVIOS = new ConcurrentHashMap<>();
    private static final Map<String, Long> PEDIDOS = new ConcurrentHashMap<>();

    public static boolean idValido(String arquivo) {
        return arquivo.isEmpty() || ID.matcher(arquivo).matches();
    }

    /** Tipo do audio pelo conteudo (nao pelo nome): ogg, mp3, wav ou null. */
    public static String tipo(byte[] b) {
        if (b.length >= 4 && b[0] == 'O' && b[1] == 'g' && b[2] == 'g' && b[3] == 'S') {
            return "ogg";
        }
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'A' && b[10] == 'V' && b[11] == 'E') {
            return "wav";
        }
        if (b.length >= 3 && b[0] == 'I' && b[1] == 'D' && b[2] == '3') {
            return "mp3";
        }
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xE0) == 0xE0) {
            return "mp3";
        }
        return null;
    }

    /** {@code <sha1>.<tipo>}, ou null se nao for um audio aceito. */
    public static String idDe(byte[] dados) {
        String tipo = tipo(dados);
        if (tipo == null) {
            return null;
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(dados)) + "." + tipo;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path pasta(MinecraftServer servidor) {
        return servidor.getWorldPath(LevelResource.ROOT).resolve("csmp_sons");
    }

    public static void receberParte(ServerPlayer jogador, SomPayloads.EnvioParte p) {
        if (!EmissorSomBlock.ehOp(jogador)) {
            return;
        }
        UUID quem = jogador.getUUID();
        if (p.total() <= 0 || (long) p.total() * SomPayloads.PARTE_SUBIDA > MAX_BYTES + SomPayloads.PARTE_SUBIDA) {
            responder(jogador, p.envio(), "", "Arquivo grande demais (máximo " + MAX_BYTES / (1024 * 1024) + " MB).");
            return;
        }
        Envio envio = ENVIOS.get(quem);
        if (p.parte() == 0) {
            envio = new Envio(p.envio(), p.nome(), p.total());
            ENVIOS.put(quem, envio);
        }
        if (envio == null || envio.id != p.envio() || envio.proxima != p.parte() || envio.total != p.total()) {
            ENVIOS.remove(quem);
            responder(jogador, p.envio(), "", "O envio se perdeu no caminho. Tente de novo.");
            return;
        }
        envio.dados.writeBytes(p.dados());
        envio.proxima++;
        if (envio.dados.size() > MAX_BYTES) {
            ENVIOS.remove(quem);
            responder(jogador, p.envio(), "", "Arquivo grande demais (máximo " + MAX_BYTES / (1024 * 1024) + " MB).");
            return;
        }
        if (envio.proxima < envio.total) {
            return;
        }
        ENVIOS.remove(quem);
        byte[] dados = envio.dados.toByteArray();
        String arquivo = idDe(dados);
        if (arquivo == null) {
            responder(jogador, p.envio(), "", "Formato não aceito. Use .ogg, .mp3 ou .wav.");
            return;
        }
        try {
            Path pasta = pasta(jogador.server);
            Files.createDirectories(pasta);
            Path destino = pasta.resolve(arquivo);
            if (!Files.exists(destino)) {
                Files.write(destino, dados);
            }
            LOG.info("[CSMP] {} enviou o audio {} ({}, {} KB)", jogador.getGameProfile().getName(),
                    envio.nome, arquivo, dados.length / 1024);
            responder(jogador, p.envio(), arquivo, "");
        } catch (IOException e) {
            LOG.error("[CSMP] Nao consegui salvar o audio {}", arquivo, e);
            responder(jogador, p.envio(), "", "O servidor não conseguiu salvar o arquivo.");
        }
    }

    private static void responder(ServerPlayer jogador, int envio, String arquivo, String erro) {
        enviar(jogador, new SomPayloads.Enviado(envio, arquivo, erro));
    }

    public static void pedir(ServerPlayer jogador, String arquivo) {
        if (arquivo.isEmpty() || !ID.matcher(arquivo).matches()) {
            return;
        }
        long agora = System.currentTimeMillis();
        String chave = jogador.getUUID() + "/" + arquivo;
        Long ultimo = PEDIDOS.get(chave);
        if (ultimo != null && agora - ultimo < INTERVALO_PEDIDO_MS) {
            return;
        }
        PEDIDOS.put(chave, agora);
        if (PEDIDOS.size() > 4096) {
            PEDIDOS.values().removeIf(t -> agora - t > INTERVALO_PEDIDO_MS);
        }
        Path origem = pasta(jogador.server).resolve(arquivo);
        byte[] dados;
        try {
            if (!Files.isRegularFile(origem)) {
                return;
            }
            dados = Files.readAllBytes(origem);
        } catch (IOException e) {
            LOG.warn("[CSMP] Nao consegui ler o audio {}", arquivo, e);
            return;
        }
        int total = Math.max(1, (dados.length + SomPayloads.PARTE_DESCIDA - 1) / SomPayloads.PARTE_DESCIDA);
        for (int i = 0; i < total; i++) {
            int de = i * SomPayloads.PARTE_DESCIDA;
            byte[] parte = Arrays.copyOfRange(dados, de, Math.min(dados.length, de + SomPayloads.PARTE_DESCIDA));
            enviar(jogador, new SomPayloads.ArquivoParte(arquivo, i, total, parte));
        }
    }
}
