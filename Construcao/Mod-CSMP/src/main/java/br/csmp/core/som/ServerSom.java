package br.csmp.core.som;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Lado do servidor do Emissor de Som. Os audios ficam em {@code <mundo>/csmp_sons/<sha1>.<ext>}: o nome e o hash do
 * conteudo, entao o mesmo arquivo enviado duas vezes vira um so, e o cliente sabe se o cache dele esta certo.
 */
public final class ServerSom {
    private ServerSom() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    public static final int MAX_BYTES = 12 * 1024 * 1024;
    private static final Pattern ID = Pattern.compile("[0-9a-f]{40}\\.(ogg|mp3|wav)");
    private static final long INTERVALO_PEDIDO_MS = 20_000L;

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

    // ---- redstone ----

    public static void disparar(ServerLevel mundo, BlockPos pos, boolean ligar, float alcance) {
        if (alcance <= 0.0F) {
            return;
        }
        PacketDistributor.sendToPlayersNear(mundo, null, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                alcance + 16.0D, new SomPayloads.Tocar(pos, ligar));
    }

    // ---- edicao ----

    public static void editar(ServerPlayer jogador, BlockPos pos, List<SomPonto> pontos) {
        if (!EmissorSomBlock.ehOp(jogador) || !jogador.level().isLoaded(pos)
                || jogador.distanceToSqr(pos.getCenter()) > 64.0D * 64.0D) {
            return;
        }
        if (jogador.level().getBlockEntity(pos) instanceof EmissorSomBE emissor) {
            for (SomPonto p : pontos) {
                p.limitar();
            }
            emissor.definir(pontos);
            LOG.info("[CSMP] {} editou o Emissor de Som em {} ({} pontos)",
                    jogador.getGameProfile().getName(), pos.toShortString(), pontos.size());
        }
    }

    // ---- envio (OP -> servidor) ----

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
        PacketDistributor.sendToPlayer(jogador, new SomPayloads.Enviado(envio, arquivo, erro));
    }

    // ---- download (servidor -> quem vai ouvir) ----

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
            PacketDistributor.sendToPlayer(jogador, new SomPayloads.ArquivoParte(arquivo, i, total, parte));
        }
    }
}
