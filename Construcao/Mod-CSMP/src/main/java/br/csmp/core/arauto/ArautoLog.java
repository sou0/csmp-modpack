package br.csmp.core.arauto;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.neoforged.fml.loading.FMLPaths;

/**
 * Monitoramento para os administradores: cada coisa importante do Voto do Arauto (pactos, niveis, missoes, Coracoes de
 * Raiz, cercos, mortes criticas, o final) vai para {@code logs/csmp-arauto.log} e, se configurado, para um canal do
 * Discord.
 * <p>
 * O webhook fica em {@code config/csmp-arauto-webhook.txt}: uma linha so, com o endereco que o Discord da em
 * Configuracoes do canal &gt; Integracoes &gt; Webhooks. Sem o arquivo (ou vazio), so o log local e escrito.
 */
public final class ArautoLog {
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ExecutorService FILA = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "csmp-arauto-log");
        t.setDaemon(true);
        return t;
    });
    private static HttpClient http;

    private ArautoLog() {}

    /** Registra um evento (tipo curto, ex.: "Pacto", "Cerco", e a descricao). */
    public static void evento(String tipo, String texto) {
        String linha = "[" + LocalDateTime.now().format(HORA) + "] [" + tipo + "] " + texto;
        Arauto.LOG.info("Arauto | {}", linha);
        FILA.submit(() -> {
            escreverArquivo(linha);
            enviarDiscord(tipo, texto);
        });
    }

    private static void escreverArquivo(String linha) {
        try {
            Path arquivo = FMLPaths.GAMEDIR.get().resolve("logs").resolve("csmp-arauto.log");
            Files.createDirectories(arquivo.getParent());
            Files.writeString(arquivo, linha + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            Arauto.LOG.warn("Nao consegui escrever o log do Arauto", e);
        }
    }

    private static String webhook() {
        try {
            Path arquivo = FMLPaths.CONFIGDIR.get().resolve("csmp-arauto-webhook.txt");
            if (!Files.exists(arquivo)) {
                Files.writeString(arquivo, "", StandardCharsets.UTF_8);
                return null;
            }
            for (String l : Files.readAllLines(arquivo, StandardCharsets.UTF_8)) {
                l = l.trim();
                if (l.startsWith("https://")) {
                    return l;
                }
            }
        } catch (Exception e) {
            Arauto.LOG.warn("Nao consegui ler o arquivo do webhook do Arauto", e);
        }
        return null;
    }

    private static void enviarDiscord(String tipo, String texto) {
        String url = webhook();
        if (url == null) {
            return;
        }
        try {
            if (http == null) {
                http = HttpClient.newHttpClient();
            }
            String conteudo = "**" + tipo + "** — " + texto;
            String json = "{\"username\":\"CSMP — Arauto\",\"content\":\"" + escapar(conteudo) + "\"}";
            HttpRequest pedido = HttpRequest.newBuilder(URI.create(url))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<Void> r = http.send(pedido, HttpResponse.BodyHandlers.discarding());
            if (r.statusCode() >= 300) {
                Arauto.LOG.warn("O Discord recusou o aviso do Arauto (codigo {})", r.statusCode());
            }
        } catch (Exception e) {
            Arauto.LOG.warn("Nao consegui avisar o Discord: {}", e.toString());
        }
    }

    private static String escapar(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> { }
                default -> b.append(c < 0x20 ? ' ' : c);
            }
        }
        return b.toString();
    }
}
