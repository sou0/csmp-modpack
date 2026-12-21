package br.csmp.atualizador;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Deixa a pasta do jogo igual ao pack publicado no GitHub. Mesmas regras do CSMP.exe, e o mesmo arquivo de estado
 * (csmp-estado.txt), entao os dois podem ser usados na mesma pasta:
 * - so baixa o que mudou (conferido por SHA-1);
 * - so apaga o que foi o proprio atualizador/instalador que colocou e saiu do pack;
 * - config que o jogador mudou fica a dele.
 * Tudo e baixado e conferido numa pasta separada antes de trocar qualquer coisa: se a internet cair no meio, o jogo
 * continua inteiro na versao antiga e o download continua de onde parou na proxima vez.
 * Nada aqui depende do NeoForge (da para testar sozinho).
 */
final class Sincronia {
    static final String ESTADO = "csmp-estado.txt";
    static final String OPCOES = "csmp-atualizador.properties";
    static final String PREPARO = ".csmp-atualizacao";
    private static final String PACK = "Pronto-para-Minecraft/";
    private static final String PACK_LEVE = "Pronto-Leve/";
    /** Modo ultra leve (botao no menu da versao leve): so os mods necessarios para entrar no servidor. */
    private static final String PACK_ULTRA = "Pronto-UltraLeve/";
    private static final String MANIFESTO = "csmp-manifesto.json";
    private static final int TENTATIVAS = 4;
    /** Ticks do .NET (100 ns desde o ano 1) em 1/1/1970: o csmp-estado.txt guarda a data assim. */
    private static final long TICKS_1970 = 621_355_968_000_000_000L;
    /** Jars com um destes servicos sao abertos pelo NeoForge antes de nos: so podem ser trocados com o jogo fechado. */
    private static final String[] SERVICOS_CEDO = {
            "cpw.mods.modlauncher.api.ITransformationService",
            "net.neoforged.neoforgespi.locating.IModFileCandidateLocator",
            "net.neoforged.neoforgespi.locating.IModFileReader",
            "net.neoforged.neoforgespi.locating.IDependencyLocator",
            "net.neoforged.neoforgespi.earlywindow.GraphicsBootstrapper",
            "net.neoforged.neoforgespi.earlywindow.ImmediateWindowProvider",
    };

    interface Aviso {
        void mensagem(String texto);

        void progresso(long feito, long total, String texto);

        void registro(String texto);
    }

    /** Uma troca que fica para depois que o jogo fechar. origem null = apagar o destino. */
    record Depois(Path origem, Path destino) {}

    static final class Resultado {
        boolean desligado;
        String versao;
        String neoForge;
        boolean leve;
        int baixados;
        int apagados;
        int mantidos;
        final List<Depois> depois = new ArrayList<>();
    }

    private record Entrada(String caminho, long tamanho, String hash, String origem, String link) {}

    private record Manifesto(String versao, String minecraft, String neoForge, Map<String, Entrada> arquivos) {}

    private record Marca(String hash, long tamanho, long data) {}

    private final Path jogo;
    private final Path mods;
    private final String base;
    private final String minecraft;
    private final Aviso aviso;
    private final Map<String, Marca> estado = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    /** jogo: a pasta onde o launcher esta rodando o jogo; mods: a pasta de mods dela. */
    Sincronia(Path jogo, Path mods, String base, String minecraft, Aviso aviso) {
        this.jogo = jogo.toAbsolutePath().normalize();
        this.mods = mods.toAbsolutePath().normalize();
        this.base = base.endsWith("/") ? base : base + "/";
        this.minecraft = minecraft;
        this.aviso = aviso;
    }

    Resultado atualizar() throws IOException {
        Resultado r = new Resultado();
        Properties opcoes = lerOpcoes();
        if (opcoes.getProperty("ativo", "sim").trim().equalsIgnoreCase("nao")) {
            r.desligado = true;
            return r;
        }
        aviso.mensagem("CSMP: procurando atualizacao...");
        Manifesto normal = baixarManifesto(PACK);
        if (!normal.minecraft.equals(minecraft)) {
            throw new IOException("o pack e para o Minecraft " + normal.minecraft + " e este jogo e " + minecraft);
        }
        lerEstado();
        Manifesto pack = escolherVersao(opcoes.getProperty("versao", "auto").trim(), normal);
        r.leve = pack != normal;
        r.versao = pack.versao;
        r.neoForge = pack.neoForge;

        aviso.mensagem("CSMP: conferindo os arquivos...");
        List<Entrada> baixar = new ArrayList<>();
        for (Entrada e : pack.arquivos.values()) {
            Path local = local(e.caminho);
            if (Files.isRegularFile(local)) {
                Marca marca = estado.get(e.caminho);
                String atual = hashLocal(local, marca);
                if (atual.equals(e.hash)) {
                    marcar(e.caminho, e.hash, local);
                    continue;
                }
                if (e.caminho.startsWith("config/") && marca != null && !atual.equals(marca.hash)) {
                    r.mantidos++; // o jogador mudou essa config: fica a dele
                    continue;
                }
            }
            baixar.add(e);
        }
        List<String> sairam = new ArrayList<>();
        for (String caminho : new ArrayList<>(estado.keySet())) {
            if (pack.arquivos.containsKey(caminho)) continue;
            if (!permitido(caminho)) {
                estado.remove(caminho);
                continue;
            }
            Path local = local(caminho);
            if (!Files.isRegularFile(local)
                    || (caminho.startsWith("config/") && !sha1(local).equals(estado.get(caminho).hash))) {
                estado.remove(caminho); // ja nao existe, ou e uma config que o jogador mudou: deixa de ser nossa
            } else {
                sairam.add(caminho);
            }
        }

        Path preparo = jogo.resolve(PREPARO);
        if (baixar.isEmpty() && sairam.isEmpty()) {
            salvarEstado();
            apagarPasta(preparo);
            return r;
        }
        baixarTudo(baixar, preparo.resolve("arquivos"));
        aplicar(r, baixar, sairam, preparo.resolve("arquivos"));
        salvarEstado();
        if (r.depois.isEmpty()) apagarPasta(preparo);
        return r;
    }

    // ------------------------------------------------------------------ opcoes e versao

    private Properties lerOpcoes() throws IOException {
        Path arquivo = jogo.resolve(OPCOES);
        Properties p = new Properties();
        if (Files.isRegularFile(arquivo)) {
            try (var leitor = Files.newBufferedReader(arquivo, StandardCharsets.UTF_8)) {
                p.load(leitor);
            }
        } else {
            Files.writeString(arquivo, "# Atualizador do CSMP.\n"
                    + "# ativo=nao desliga a atualizacao automatica nesta pasta.\n"
                    + "# versao=auto (segue o atualizador instalado: o normal ou o leve), normal ou leve (PCs mais fracos).\n"
                    + "ativo=sim\nversao=auto\n", StandardCharsets.UTF_8);
        }
        return p;
    }

    /**
     * Cada jar do atualizador segue uma versao do pack ("normal" ou "leve"), gravada na compilacao. Um jar sem essa
     * marca fica em "auto".
     */
    static String versaoDoJar() throws IOException {
        try (InputStream entrada = Sincronia.class.getResourceAsStream("versao.txt")) {
            return entrada == null ? "auto" : new String(entrada.readAllBytes(), StandardCharsets.UTF_8).trim();
        }
    }

    /**
     * Normal ou leve: o que o jogador escreveu nas opcoes; em "auto", a versao do proprio jar; sem ela, o que mais
     * parece com o que ja esta na pasta.
     */
    private Manifesto escolherVersao(String escolha, Manifesto normal) throws IOException {
        if (escolha.equalsIgnoreCase("auto")) escolha = versaoDoJar();
        if (escolha.equalsIgnoreCase("normal")) return normal;
        if (escolha.equalsIgnoreCase("ultraleve")) {
            try {
                return baixarManifesto(PACK_ULTRA);
            } catch (FileNotFoundException naoExiste) {
                escolha = "leve"; // o pack nao tem (mais) modo ultra leve: fica na leve
            }
        }
        Manifesto leve;
        try {
            leve = baixarManifesto(PACK_LEVE);
        } catch (FileNotFoundException naoExiste) {
            if (escolha.equalsIgnoreCase("leve")) throw naoExiste;
            return normal; // o pack nao tem mais versao leve
        } catch (IOException e) {
            if (escolha.equalsIgnoreCase("leve")) throw e;
            if (estado.isEmpty()) return normal;
            // sem saber como e a leve, nao da para ter certeza de qual esta instalada: melhor nao mexer
            throw new IOException("nao consegui ler a versao leve (" + e.getMessage() + ")", e);
        }
        if (escolha.equalsIgnoreCase("leve")) return leve;
        int pontosNormal = 0;
        int pontosLeve = 0;
        Map<String, Entrada> todos = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        todos.putAll(normal.arquivos);
        todos.putAll(leve.arquivos);
        for (String caminho : todos.keySet()) {
            Entrada n = normal.arquivos.get(caminho);
            Entrada l = leve.arquivos.get(caminho);
            if (n != null && l != null && n.hash.equals(l.hash)) continue; // igual nas duas: nao diz nada
            String tem;
            if (!estado.isEmpty()) {
                Marca marca = estado.get(caminho);
                tem = marca == null ? null : marca.hash;
            } else {
                Path local = local(caminho);
                tem = Files.isRegularFile(local) ? sha1(local) : null; // instalado na mao (zip)
            }
            if (tem == null) continue;
            if (n != null && (l == null || tem.equals(n.hash))) pontosNormal++;
            if (l != null && (n == null || tem.equals(l.hash))) pontosLeve++;
        }
        return pontosLeve > pontosNormal ? leve : normal;
    }

    // ------------------------------------------------------------------ manifesto

    private Manifesto baixarManifesto(String pasta) throws IOException {
        String url = base + pasta + MANIFESTO;
        if (url.startsWith("http")) url += "?t=" + System.currentTimeMillis(); // sem o cache antigo do GitHub
        byte[] bytes;
        try (InputStream entrada = abrir(url)) {
            bytes = entrada.readAllBytes();
        }
        try {
            String texto = new String(bytes, StandardCharsets.UTF_8);
            if (texto.startsWith("﻿")) texto = texto.substring(1);
            JsonObject json = JsonParser.parseString(texto).getAsJsonObject();
            Map<String, Entrada> arquivos = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            int quantosMods = 0;
            for (JsonElement item : json.getAsJsonArray("arquivos")) {
                JsonObject o = item.getAsJsonObject();
                String caminho = o.get("c").getAsString();
                if (!permitido(caminho)) {
                    aviso.registro("Ignorado (fora das pastas do pack): " + caminho);
                    continue;
                }
                if (!cabeNoSistema(caminho)) {
                    // ex.: Linux sem locale UTF-8 nao aceita o "§" no nome de um pacote de texturas; pula so este
                    aviso.registro("Ignorado (o sistema nao aceita este nome de arquivo): " + caminho);
                    continue;
                }
                String origem = o.has("o") ? o.get("o").getAsString() : pasta;
                if (!origem.endsWith("/") || origem.contains("..") || origem.contains(":")) origem = pasta;
                String link = o.has("u") ? o.get("u").getAsString() : null;
                // so links https de fontes conhecidas; o SHA-1 e conferido depois de baixar de qualquer jeito
                if (link != null && !link.startsWith("https://cdn.modrinth.com/") && !link.startsWith("https://github.com/sou0/")) {
                    link = null;
                }
                arquivos.put(caminho, new Entrada(caminho, o.get("t").getAsLong(),
                        o.get("h").getAsString().toLowerCase(java.util.Locale.ROOT), origem, link));
                if (caminho.startsWith("mods/")) quantosMods++;
            }
            if (quantosMods == 0) throw new IOException("a lista do pack veio sem nenhum mod");
            return new Manifesto(json.get("versao").getAsString(), json.get("minecraft").getAsString(),
                    json.get("neoforge").getAsString(), arquivos);
        } catch (RuntimeException e) {
            throw new IOException("a lista do pack veio com defeito", e);
        }
    }

    /** O pack so escreve em mods, config e resourcepacks, e nunca sai delas. */
    static boolean permitido(String caminho) {
        if (!(caminho.startsWith("mods/") || caminho.startsWith("config/") || caminho.startsWith("resourcepacks/"))) {
            return false;
        }
        if (caminho.contains("\\") || caminho.contains(":") || caminho.indexOf('\t') >= 0 || caminho.indexOf('|') >= 0) {
            return false;
        }
        for (String parte : caminho.split("/", -1)) {
            if (parte.isEmpty() || parte.equals(".") || parte.equals("..") || parte.endsWith(".") || parte.endsWith(" ")) {
                return false;
            }
        }
        return true;
    }

    /** O nome do arquivo pode existir neste sistema (o Java recusa caracteres que a codificacao dele nao tem). */
    private boolean cabeNoSistema(String caminho) {
        try {
            local(caminho);
            jogo.resolve(PREPARO).resolve("arquivos").resolve(caminho);
            return true;
        } catch (java.nio.file.InvalidPathException e) {
            return false;
        }
    }

    private Path local(String caminho) {
        return caminho.startsWith("mods/") ? mods.resolve(caminho.substring(5)) : jogo.resolve(caminho);
    }

    // ------------------------------------------------------------------ download

    private void baixarTudo(List<Entrada> baixar, Path preparo) throws IOException {
        long total = 0;
        for (Entrada e : baixar) total += e.tamanho;
        if (baixar.isEmpty()) return;
        aviso.registro("Baixando " + baixar.size() + " arquivo(s), " + mb(total) + ".");
        long tudo = total;
        AtomicLong feito = new AtomicLong();
        ExecutorService turma = Executors.newFixedThreadPool(6, tarefa -> {
            Thread t = new Thread(tarefa, "csmp-download");
            t.setDaemon(true);
            return t;
        });
        try {
            CompletionService<Entrada> fila = new ExecutorCompletionService<>(turma);
            for (Entrada e : baixar) {
                fila.submit(() -> {
                    baixar(e, preparo.resolve(e.caminho), feito);
                    return e;
                });
            }
            // a barra anda enquanto baixa (varias vezes por segundo), nao so quando um arquivo termina: com arquivos
            // grandes e internet lenta ela parecia travada
            int prontos = 0;
            while (prontos < baixar.size()) {
                var terminou = fila.poll(250, TimeUnit.MILLISECONDS);
                if (terminou != null) {
                    terminou.get();
                    prontos++;
                }
                long agora = Math.min(tudo, Math.max(0, feito.get()));
                aviso.progresso(agora, tudo, "CSMP: baixando " + prontos + " de " + baixar.size() + " (" + mb(agora) + " de " + mb(tudo) + ")");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("download interrompido", e);
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IOException(e.getCause().getMessage(), e.getCause());
        } finally {
            turma.shutdownNow();
            try {
                turma.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** feito: soma, de todos os arquivos, dos bytes ja baixados (a barra de progresso le daqui). */
    private void baixar(Entrada e, Path destino, AtomicLong feito) throws IOException {
        if (Files.isRegularFile(destino) && sha1(destino).equals(e.hash)) { // sobrou de uma vez anterior
            feito.addAndGet(e.tamanho);
            return;
        }
        Files.createDirectories(destino.getParent());
        Path parte = destino.resolveSibling(destino.getFileName() + ".baixando");
        String url = e.link != null ? e.link : base + e.origem + escapar(e.caminho);
        for (int tentativa = 1; ; tentativa++) {
            long destaTentativa = 0;
            try {
                // a partir da 2a tentativa pula o cache do GitHub, que pode estar com a versao anterior
                boolean semCache = tentativa > 1 && url.startsWith("http");
                try (InputStream entrada = abrir(semCache ? url + "?t=" + System.currentTimeMillis() : url);
                     var saida = Files.newOutputStream(parte)) {
                    byte[] bloco = new byte[1 << 16];
                    for (int n; (n = entrada.read(bloco)) > 0; ) {
                        saida.write(bloco, 0, n);
                        destaTentativa += n;
                        feito.addAndGet(n);
                    }
                }
                if (!sha1(parte).equals(e.hash)) throw new IOException("o arquivo veio diferente do esperado");
                Files.move(parte, destino, StandardCopyOption.REPLACE_EXISTING);
                if (e.tamanho > 5_000_000) aviso.registro("Baixado " + e.caminho + " (" + mb(e.tamanho) + ").");
                return;
            } catch (IOException erro) {
                aviso.registro("Tentativa " + tentativa + " de " + TENTATIVAS + " falhou em " + e.caminho + ": " + erro);
                feito.addAndGet(-destaTentativa); // vai baixar de novo desde o comeco
                Files.deleteIfExists(parte);
                if (tentativa >= TENTATIVAS || Thread.currentThread().isInterrupted()) {
                    throw new IOException("falhou ao baixar " + e.caminho + ": " + erro.getMessage(), erro);
                }
                try {
                    Thread.sleep(1500L * tentativa);
                } catch (InterruptedException parar) {
                    Thread.currentThread().interrupt();
                    throw erro;
                }
            }
        }
    }

    private static InputStream abrir(String url) throws IOException {
        URLConnection ligacao = URI.create(url).toURL().openConnection();
        ligacao.setConnectTimeout(8_000);
        ligacao.setReadTimeout(30_000);
        ligacao.setUseCaches(false);
        ligacao.setRequestProperty("User-Agent", "csmp-atualizador");
        if (ligacao instanceof HttpURLConnection http && http.getResponseCode() != 200) {
            if (http.getResponseCode() == 404) throw new FileNotFoundException("nao existe: " + url);
            throw new IOException("o servidor respondeu " + http.getResponseCode());
        }
        return ligacao.getInputStream();
    }

    private static String escapar(String caminho) {
        StringBuilder s = new StringBuilder();
        for (String parte : caminho.split("/")) {
            if (s.length() > 0) s.append('/');
            s.append(URLEncoder.encode(parte, StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return s.toString();
    }

    // ------------------------------------------------------------------ troca dos arquivos

    private void aplicar(Resultado r, List<Entrada> baixados, List<String> sairam, Path preparo) throws IOException {
        // primeiro os que saem: um mod trocado de versao nao fica duas vezes na pasta
        for (String caminho : sairam) {
            Path local = local(caminho);
            if (caminho.startsWith("mods/") && carregadoCedo(local)) {
                r.depois.add(new Depois(null, local));
                continue; // continua no estado: se a troca falhar, tentamos de novo
            }
            try {
                Files.delete(local);
                estado.remove(caminho);
                r.apagados++;
            } catch (IOException preso) {
                r.depois.add(new Depois(null, local));
            }
        }
        for (Entrada e : baixados) {
            Path pronto = preparo.resolve(e.caminho);
            Path local = local(e.caminho);
            r.baixados++;
            if (e.caminho.startsWith("mods/") && (carregadoCedo(pronto) || carregadoCedo(local))) {
                r.depois.add(new Depois(pronto, local));
                continue;
            }
            try {
                Files.createDirectories(local.getParent());
                Files.move(pronto, local, StandardCopyOption.REPLACE_EXISTING);
                marcar(e.caminho, e.hash, local);
            } catch (IOException preso) {
                r.depois.add(new Depois(pronto, local));
            }
        }
    }

    static boolean carregadoCedo(Path jar) {
        if (!Files.isRegularFile(jar) || !jar.getFileName().toString().endsWith(".jar")) return false;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> itens = zip.entries();
            while (itens.hasMoreElements()) {
                String nome = itens.nextElement().getName();
                if (!nome.startsWith("META-INF/services/")) continue;
                for (String servico : SERVICOS_CEDO) {
                    if (nome.equals("META-INF/services/" + servico)) return true;
                }
            }
        } catch (IOException naoAbriu) {
            return false;
        }
        return false;
    }

    // ------------------------------------------------------------------ estado (igual ao do CSMP.exe)

    private void lerEstado() throws IOException {
        Path arquivo = jogo.resolve(ESTADO);
        estado.clear();
        if (!Files.isRegularFile(arquivo)) return;
        for (String linha : Files.readAllLines(arquivo, StandardCharsets.UTF_8)) {
            String[] p = linha.split("\\|");
            if (p.length < 4) continue;
            try {
                estado.put(p[0], new Marca(p[1], Long.parseLong(p[2].trim()), Long.parseLong(p[3].trim())));
            } catch (NumberFormatException linhaRuim) {
                // linha estragada: o arquivo sera conferido de novo pelo SHA-1
            }
        }
    }

    private void salvarEstado() throws IOException {
        Map<String, Marca> copia = new LinkedHashMap<>(estado);
        StringBuilder s = new StringBuilder("# arquivos colocados pelo instalador do CSMP (caminho|sha1|tamanho|data). Nao edite.\n");
        copia.forEach((c, m) -> s.append(c).append('|').append(m.hash).append('|').append(m.tamanho).append('|').append(m.data).append('\n'));
        Path temporario = jogo.resolve(ESTADO + ".tmp");
        Files.writeString(temporario, s, StandardCharsets.UTF_8);
        Files.move(temporario, jogo.resolve(ESTADO), StandardCopyOption.REPLACE_EXISTING);
    }

    private void marcar(String caminho, String hash, Path local) throws IOException {
        estado.put(caminho, new Marca(hash, Files.size(local), ticks(Files.getLastModifiedTime(local))));
    }

    private static long ticks(FileTime data) {
        var instante = data.toInstant();
        return TICKS_1970 + instante.getEpochSecond() * 10_000_000L + instante.getNano() / 100;
    }

    /** Se tamanho e data nao mudaram desde a ultima vez, nao precisa ler o arquivo inteiro de novo. */
    private static String hashLocal(Path local, Marca marca) throws IOException {
        if (marca != null && marca.tamanho == Files.size(local) && marca.data == ticks(Files.getLastModifiedTime(local))) {
            return marca.hash;
        }
        return sha1(local);
    }

    static String sha1(Path arquivo) throws IOException {
        try (InputStream entrada = Files.newInputStream(arquivo)) {
            MessageDigest d = MessageDigest.getInstance("SHA-1");
            byte[] bloco = new byte[1 << 16];
            for (int n; (n = entrada.read(bloco)) > 0; ) d.update(bloco, 0, n);
            return HexFormat.of().formatHex(d.digest());
        } catch (NoSuchAlgorithmException impossivel) {
            throw new IllegalStateException(impossivel);
        }
    }

    /** Apaga a nossa pasta de preparo (so ela). */
    private static void apagarPasta(Path pasta) {
        if (!Files.isDirectory(pasta) || !pasta.getFileName().toString().equals(PREPARO)) return;
        try (Stream<Path> tudo = Files.walk(pasta)) {
            for (Path p : tudo.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        } catch (IOException deixaPraDepois) {
            // sobras nao atrapalham
        }
    }

    private static String mb(long bytes) {
        return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0);
    }
}
