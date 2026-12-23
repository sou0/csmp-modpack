package br.csmp.core.guia;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * O texto do Guia, lido de {@code config/csmp-guia}. Fica fora do mod para que novidades e tutoriais mudem sem
 * recompilar nada: o atualizador do pack traz os arquivos novos.
 *
 * <p>Formato dos capitulos (um .md por capitulo, em {@code capitulos/}): veja o LEIA-ME.md da pasta.
 */
public final class GuiaConteudo {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    public static Path pasta() {
        return FMLPaths.CONFIGDIR.get().resolve("csmp-guia");
    }

    public enum Tipo { TITULO, SUBTITULO, PARAGRAFO, LISTA, DICA, CUIDADO, LORE, IMAGEM, RECEITA, ITENS, QUEBRA, DIVISOR, CENTRO }

    /** Um pedaco de texto com o mesmo jeito. {@code link}: "item:mod:id", "pagina:capitulo#ancora" ou null. */
    public record Trecho(String texto, boolean negrito, boolean italico, int cor, String link, String tecla) {
        Trecho com(String novo) {
            return new Trecho(novo, negrito, italico, cor, link, tecla);
        }
    }

    /** {@code arg}: ancora do subtitulo, arquivo da imagem, item da receita, lista de itens ou "novo" no titulo. */
    public record Bloco(Tipo tipo, List<Trecho> trechos, String arg, int nivel) {
        String textoPuro() {
            StringBuilder s = new StringBuilder();
            for (Trecho t : trechos) s.append(t.texto());
            return s.toString();
        }
    }

    public static final class Capitulo {
        public String id = "";
        public String titulo = "";
        public String descricao = "";
        public ResourceLocation icone = ResourceLocation.withDefaultNamespace("book");
        public int cor = 0x8A5A2B;
        public int ordem = 100;
        public final List<Bloco> blocos = new ArrayList<>();
    }

    public static final String NOVIDADES = "novidades";

    private static List<Capitulo> capitulos = List.of();
    private static String assinatura = "";

    public static List<Capitulo> capitulos() {
        return capitulos;
    }

    public static Capitulo capitulo(String id) {
        for (Capitulo c : capitulos) if (c.id.equals(id)) return c;
        return null;
    }

    /** Muda quando sai uma novidade nova ou o pack troca mods: e o que faz o Guia abrir sozinho. */
    public static String assinatura() {
        return assinatura;
    }

    public static synchronized void carregar() {
        List<Capitulo> lidos = new ArrayList<>();
        Path dir = pasta().resolve("capitulos");
        if (Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.list(dir)) {
                for (Path p : s.filter(f -> f.toString().endsWith(".md")).sorted().toList()) {
                    try {
                        Capitulo c = lerCapitulo(Files.readAllLines(p, StandardCharsets.UTF_8));
                        if (c.id.isEmpty()) {
                            String nome = p.getFileName().toString();
                            c.id = nome.substring(0, nome.length() - 3).replaceFirst("^\\d+-", "");
                        }
                        lidos.add(c);
                    } catch (Exception e) {
                        LOG.warn("Guia: nao consegui ler {}", p, e);
                    }
                }
            } catch (IOException e) {
                LOG.warn("Guia: nao consegui listar {}", dir, e);
            }
        }
        lidos.sort(Comparator.comparingInt(c -> c.ordem));
        lidos.add(0, novidades());
        capitulos = List.copyOf(lidos);
    }

    /** Indice com todos os capitulos, um link para cada. */
    private static Capitulo sumario(List<Capitulo> lidos) {
        Capitulo c = new Capitulo();
        c.id = "sumario";
        c.titulo = "Sumário";
        c.descricao = "Todos os capítulos do guia.";
        c.icone = ResourceLocation.withDefaultNamespace("compass");
        c.cor = 0x6E5A42;
        c.ordem = -1;
        c.blocos.add(new Bloco(Tipo.TITULO, trechos("Sumário"), null, 0));
        c.blocos.add(new Bloco(Tipo.PARAGRAFO, trechos("Clique num capítulo para ir até ele. Os marcadores do lado do "
                + "livro também levam a cada um."), null, 0));
        c.blocos.add(new Bloco(Tipo.PARAGRAFO, List.of(new Trecho("Novidades", true, false, 0, "pagina:" + NOVIDADES, null),
                new Trecho("\n", false, false, 0, null, null),
                new Trecho("O que mudou nas últimas atualizações.", false, true, 0x8C7558, null, null)), null, 0));
        for (Capitulo k : lidos) {
            List<Trecho> t = new ArrayList<>();
            t.add(new Trecho(k.titulo.isEmpty() ? k.id : k.titulo, true, false, 0, "pagina:" + k.id, null));
            if (!k.descricao.isEmpty()) {
                t.add(new Trecho("\n", false, false, 0, null, null));
                t.add(new Trecho(k.descricao, false, true, 0x8C7558, null, null));
            }
            c.blocos.add(new Bloco(Tipo.PARAGRAFO, t, null, 0));
        }
        return c;
    }

    // ------------------------------------------------------------------ capitulos

    static Capitulo lerCapitulo(List<String> linhas) {
        Capitulo c = new Capitulo();
        int i = 0;
        while (i < linhas.size() && linhas.get(i).isBlank()) i++;
        if (i < linhas.size() && linhas.get(i).trim().equals("---")) {
            for (i++; i < linhas.size() && !linhas.get(i).trim().equals("---"); i++) {
                String l = linhas.get(i);
                int dois = l.indexOf(':');
                if (dois < 0) continue;
                String k = l.substring(0, dois).trim().toLowerCase(Locale.ROOT);
                String v = l.substring(dois + 1).trim();
                switch (k) {
                    case "id" -> c.id = v;
                    case "titulo" -> c.titulo = v;
                    case "descricao" -> c.descricao = v;
                    case "icone" -> {
                        ResourceLocation r = ResourceLocation.tryParse(v);
                        if (r != null) c.icone = r;
                    }
                    case "cor" -> c.cor = cor(v, c.cor);
                    case "ordem" -> {
                        try {
                            c.ordem = Integer.parseInt(v);
                        } catch (NumberFormatException ignorado) {
                        }
                    }
                    default -> { }
                }
            }
            i++;
        }
        lerBlocos(linhas.subList(Math.min(i, linhas.size()), linhas.size()), c.blocos);
        return c;
    }

    static void lerBlocos(List<String> linhas, List<Bloco> saida) {
        StringBuilder paragrafo = new StringBuilder();
        Tipo caixa = null;
        StringBuilder textoCaixa = new StringBuilder();
        for (String cru : linhas) {
            String l = cru.stripTrailing();
            String t = l.trim();
            Tipo novaCaixa = t.startsWith("!>") ? Tipo.CUIDADO : t.startsWith("?>") ? Tipo.LORE
                    : t.startsWith(">") ? Tipo.DICA : null;
            if (caixa != null && novaCaixa != caixa) {
                saida.add(new Bloco(caixa, trechos(textoCaixa.toString().trim()), null, 0));
                caixa = null;
                textoCaixa.setLength(0);
            }
            if (novaCaixa != null) {
                fecharParagrafo(paragrafo, saida);
                caixa = novaCaixa;
                String resto = t.substring(novaCaixa == Tipo.DICA ? 1 : 2).trim();
                if (resto.isEmpty()) {
                    textoCaixa.append("\n");
                } else {
                    textoCaixa.append(textoCaixa.isEmpty() || textoCaixa.toString().endsWith("\n") ? "" : " ").append(resto);
                }
                continue;
            }
            if (t.isEmpty()) {
                fecharParagrafo(paragrafo, saida);
                continue;
            }
            if (t.startsWith("# ") || t.startsWith("## ")) {
                fecharParagrafo(paragrafo, saida);
                boolean grande = t.startsWith("# ");
                String texto = t.substring(grande ? 2 : 3).trim();
                String ancora = null;
                int a = texto.lastIndexOf("{#");
                if (a >= 0 && texto.endsWith("}")) {
                    ancora = texto.substring(a + 2, texto.length() - 1).trim();
                    texto = texto.substring(0, a).trim();
                }
                if (ancora == null) ancora = ancora(texto);
                saida.add(new Bloco(grande ? Tipo.TITULO : Tipo.SUBTITULO, trechos(texto), ancora, 0));
                continue;
            }
            if (t.equals("===")) {
                fecharParagrafo(paragrafo, saida);
                saida.add(new Bloco(Tipo.QUEBRA, List.of(), null, 0));
                continue;
            }
            if (t.equals("---")) {
                fecharParagrafo(paragrafo, saida);
                saida.add(new Bloco(Tipo.DIVISOR, List.of(), null, 0));
                continue;
            }
            if (t.startsWith("@")) {
                fecharParagrafo(paragrafo, saida);
                int esp = t.indexOf(' ');
                String cmd = (esp < 0 ? t.substring(1) : t.substring(1, esp)).toLowerCase(Locale.ROOT);
                String arg = esp < 0 ? "" : t.substring(esp + 1).trim();
                switch (cmd) {
                    case "receita" -> saida.add(new Bloco(Tipo.RECEITA, List.of(), arg, 0));
                    case "itens" -> saida.add(new Bloco(Tipo.ITENS, List.of(), arg, 0));
                    case "imagem" -> saida.add(new Bloco(Tipo.IMAGEM, List.of(), arg, 0));
                    case "centro" -> saida.add(new Bloco(Tipo.CENTRO, trechos(arg), null, 0));
                    default -> LOG.warn("Guia: comando desconhecido @{}", cmd);
                }
                continue;
            }
            if (t.startsWith("- ") || t.startsWith("* ")) {
                fecharParagrafo(paragrafo, saida);
                int recuo = (l.length() - l.stripLeading().length()) / 2;
                saida.add(new Bloco(Tipo.LISTA, trechos(t.substring(2).trim()), null, Math.min(recuo, 2)));
                continue;
            }
            // continuacao de item de lista (linha recuada logo depois de um item)
            if (paragrafo.isEmpty() && !saida.isEmpty() && saida.get(saida.size() - 1).tipo() == Tipo.LISTA
                    && l.startsWith("  ")) {
                Bloco ult = saida.remove(saida.size() - 1);
                List<Trecho> junta = new ArrayList<>(ult.trechos());
                junta.addAll(trechos(" " + t));
                saida.add(new Bloco(Tipo.LISTA, junta, null, ult.nivel()));
                continue;
            }
            if (!paragrafo.isEmpty()) paragrafo.append(' ');
            paragrafo.append(t);
        }
        if (caixa != null) saida.add(new Bloco(caixa, trechos(textoCaixa.toString().trim()), null, 0));
        fecharParagrafo(paragrafo, saida);
    }

    private static void fecharParagrafo(StringBuilder p, List<Bloco> saida) {
        if (!p.isEmpty()) {
            saida.add(new Bloco(Tipo.PARAGRAFO, trechos(p.toString()), null, 0));
            p.setLength(0);
        }
    }

    static String ancora(String texto) {
        String s = java.text.Normalizer.normalize(texto.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "-");
        return s.replaceAll("^-+|-+$", "");
    }

    /** Le **negrito**, *italico*, [[item:...|rotulo]], [[pagina:...|rotulo]], {tecla:...} e {cor:#rrggbb|texto}. */
    static List<Trecho> trechos(String s) {
        List<Trecho> out = new ArrayList<>();
        StringBuilder atual = new StringBuilder();
        boolean negrito = false;
        boolean italico = false;
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '\n') {
                fechar(out, atual, negrito, italico);
                out.add(new Trecho("\n", false, false, 0, null, null));
                i++;
                continue;
            }
            if (s.startsWith("**", i)) {
                fechar(out, atual, negrito, italico);
                negrito = !negrito;
                i += 2;
                continue;
            }
            if (c == '*' && (i + 1 < s.length() && s.charAt(i + 1) != ' ' || italico)) {
                fechar(out, atual, negrito, italico);
                italico = !italico;
                i++;
                continue;
            }
            if (s.startsWith("[[", i)) {
                int fim = s.indexOf("]]", i);
                if (fim > 0) {
                    fechar(out, atual, negrito, italico);
                    String dentro = s.substring(i + 2, fim);
                    int barra = dentro.indexOf('|');
                    String alvo = (barra < 0 ? dentro : dentro.substring(0, barra)).trim();
                    String rotulo = barra < 0 ? "" : dentro.substring(barra + 1);
                    if (!alvo.startsWith("pagina:") && !alvo.startsWith("item:")) alvo = "item:" + alvo;
                    if (alvo.startsWith("item:") && alvo.indexOf(':', 5) < 0) alvo = "item:minecraft:" + alvo.substring(5);
                    out.add(new Trecho(rotulo, negrito, italico, 0, alvo, null));
                    i = fim + 2;
                    continue;
                }
            }
            if (s.startsWith("{tecla:", i)) {
                int fim = s.indexOf('}', i);
                if (fim > 0) {
                    fechar(out, atual, negrito, italico);
                    out.add(new Trecho("", true, false, 0, null, s.substring(i + 7, fim).trim()));
                    i = fim + 1;
                    continue;
                }
            }
            if (s.startsWith("{cor:", i)) {
                int fim = s.indexOf('}', i);
                int barra = s.indexOf('|', i);
                if (fim > 0 && barra > 0 && barra < fim) {
                    fechar(out, atual, negrito, italico);
                    out.add(new Trecho(s.substring(barra + 1, fim), negrito, italico, cor(s.substring(i + 5, barra), 0), null, null));
                    i = fim + 1;
                    continue;
                }
            }
            atual.append(c);
            i++;
        }
        fechar(out, atual, negrito, italico);
        return out;
    }

    private static void fechar(List<Trecho> out, StringBuilder atual, boolean negrito, boolean italico) {
        if (!atual.isEmpty()) {
            out.add(new Trecho(atual.toString(), negrito, italico, 0, null, null));
            atual.setLength(0);
        }
    }

    static int cor(String v, int padrao) {
        try {
            return Integer.parseInt(v.trim().replace("#", ""), 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return padrao;
        }
    }

    // ------------------------------------------------------------------ novidades

    private record Entrada(String data, String titulo, List<String> linhas) { }

    private record Mudanca(String versao, List<String> entraram, List<String> sairam, List<String> atualizados) { }

    private static Capitulo novidades() {
        Capitulo c = new Capitulo();
        c.id = NOVIDADES;
        c.titulo = "Novidades";
        c.descricao = "O que mudou nas últimas atualizações do pack.";
        c.icone = ResourceLocation.withDefaultNamespace("writable_book");
        c.cor = 0xC9A04A;
        c.ordem = -1;

        List<Entrada> entradas = new ArrayList<>();
        Path arq = pasta().resolve("novidades.md");
        if (Files.isRegularFile(arq)) {
            try {
                Entrada atual = null;
                for (String l : Files.readAllLines(arq, StandardCharsets.UTF_8)) {
                    if (l.startsWith("# ")) {
                        String cab = l.substring(2).trim();
                        int barra = cab.indexOf('|');
                        String data = barra < 0 ? cab : cab.substring(0, barra).trim();
                        String titulo = barra < 0 ? "" : cab.substring(barra + 1).trim();
                        atual = new Entrada(dataIso(data), titulo, new ArrayList<>());
                        entradas.add(atual);
                    } else if (atual != null) {
                        atual.linhas().add(l);
                    }
                }
            } catch (IOException e) {
                LOG.warn("Guia: nao consegui ler {}", arq, e);
            }
        }
        List<Mudanca> mudancas = mudancas();
        entradas.sort(Comparator.comparing(Entrada::data).reversed());

        // junta as notas e as trocas de mods do mesmo dia, do mais novo para o mais velho
        Map<String, List<Object>> porDia = new LinkedHashMap<>();
        List<String> dias = new ArrayList<>();
        for (Entrada e : entradas) if (!dias.contains(e.data())) dias.add(e.data());
        for (Mudanca m : mudancas) {
            String d = m.versao().length() >= 10 ? m.versao().substring(0, 10) : m.versao();
            if (!dias.contains(d)) dias.add(d);
        }
        dias.sort(Comparator.reverseOrder());
        for (String d : dias) porDia.put(d, new ArrayList<>());
        for (Entrada e : entradas) porDia.get(e.data()).add(e);
        for (Mudanca m : mudancas) porDia.get(m.versao().length() >= 10 ? m.versao().substring(0, 10) : m.versao()).add(m);

        boolean primeiro = true;
        for (Map.Entry<String, List<Object>> dia : porDia.entrySet()) {
            List<Entrada> notas = dia.getValue().stream().filter(o -> o instanceof Entrada).map(o -> (Entrada) o).toList();
            List<Mudanca> trocas = dia.getValue().stream().filter(o -> o instanceof Mudanca).map(o -> (Mudanca) o).toList();
            String titulo = notas.isEmpty() ? "Atualização do pack" : notas.get(0).titulo();
            String cab = dataBr(dia.getKey()) + (titulo.isEmpty() ? "" : " · " + titulo);
            c.blocos.add(new Bloco(Tipo.TITULO, trechos(cab), primeiro ? "novo" : null, 0));
            for (int n = 0; n < notas.size(); n++) {
                if (n > 0 && !notas.get(n).titulo().isEmpty()) {
                    c.blocos.add(new Bloco(Tipo.SUBTITULO, trechos(notas.get(n).titulo()), null, 0));
                }
                lerBlocos(notas.get(n).linhas(), c.blocos);
            }
            List<String> entraram = new ArrayList<>();
            List<String> sairam = new ArrayList<>();
            List<String> atualizados = new ArrayList<>();
            for (Mudanca m : trocas) {
                entraram.addAll(m.entraram());
                sairam.addAll(m.sairam());
                atualizados.addAll(m.atualizados());
            }
            if (!entraram.isEmpty() || !sairam.isEmpty() || !atualizados.isEmpty()) {
                c.blocos.add(new Bloco(Tipo.SUBTITULO, trechos("Mods do pack"), null, 0));
                for (String m : entraram) {
                    c.blocos.add(new Bloco(Tipo.LISTA, List.of(new Trecho("Entrou: ", true, false, 0x2E7D32, null, null),
                            new Trecho(m, false, false, 0, null, null)), null, 0));
                }
                for (String m : sairam) {
                    c.blocos.add(new Bloco(Tipo.LISTA, List.of(new Trecho("Saiu: ", true, false, 0xB3261E, null, null),
                            new Trecho(m, false, false, 0, null, null)), null, 0));
                }
                if (!atualizados.isEmpty()) {
                    c.blocos.add(new Bloco(Tipo.LISTA, List.of(new Trecho("Atualizados: ", true, false, 0x1F5F8A, null, null),
                            new Trecho(String.join(", ", atualizados), false, false, 0, null, null)), null, 0));
                }
            }
            primeiro = false;
        }
        if (porDia.isEmpty()) {
            c.blocos.add(new Bloco(Tipo.TITULO, trechos("Novidades"), null, 0));
            c.blocos.add(new Bloco(Tipo.PARAGRAFO, trechos("Nenhuma novidade por enquanto."), null, 0));
        }
        String nota = entradas.isEmpty() ? "" : entradas.get(0).data() + entradas.get(0).titulo();
        String mods = mudancas.isEmpty() ? "" : mudancas.get(0).versao();
        assinatura = nota + "|" + mods;
        return c;
    }

    /** Historico gerado pelo gerar-pasta-pronta.ps1 a cada publicacao em que os mods mudam. */
    private static List<Mudanca> mudancas() {
        List<Mudanca> out = new ArrayList<>();
        Path arq = pasta().resolve("mods-historico.json");
        if (!Files.isRegularFile(arq)) return out;
        try {
            JsonElement raiz = JsonParser.parseString(Files.readString(arq, StandardCharsets.UTF_8));
            JsonArray lista = raiz.isJsonArray() ? raiz.getAsJsonArray() : raiz.getAsJsonObject().getAsJsonArray("versoes");
            lerMudancas(lista, out);
        } catch (Exception e) {
            LOG.warn("Guia: nao consegui ler {}", arq, e);
        }
        out.sort(Comparator.comparing(Mudanca::versao).reversed());
        return out;
    }

    /** O PowerShell do Windows as vezes embrulha as versoes antigas em {"value": [...], "Count": n}; aceita os dois jeitos. */
    private static void lerMudancas(JsonArray lista, List<Mudanca> out) {
        for (JsonElement e : lista) {
            JsonObject o = e.getAsJsonObject();
            if (o.has("versao")) {
                out.add(new Mudanca(o.get("versao").getAsString(), nomes(o, "entraram"), nomes(o, "sairam"), nomes(o, "atualizados")));
            } else if (o.has("value") && o.get("value").isJsonArray()) {
                lerMudancas(o.getAsJsonArray("value"), out);
            }
        }
    }

    private static List<String> nomes(JsonObject o, String chave) {
        List<String> out = new ArrayList<>();
        if (!o.has(chave) || o.get(chave).isJsonNull()) return out;
        JsonElement v = o.get(chave);
        if (v.isJsonArray()) {
            for (JsonElement e : v.getAsJsonArray()) out.add(e.getAsString());
        } else {
            out.add(v.getAsString());
        }
        return out;
    }

    /** "17/12/2026" vira "2026-12-17"; o que ja estiver em ISO fica igual. */
    static String dataIso(String d) {
        String[] p = d.trim().split("/");
        if (p.length == 3) {
            return p[2].trim() + "-" + (p[1].trim().length() == 1 ? "0" : "") + p[1].trim() + "-"
                    + (p[0].trim().length() == 1 ? "0" : "") + p[0].trim();
        }
        return d.trim();
    }

    static String dataBr(String iso) {
        String[] p = iso.split("-");
        return p.length == 3 ? p[2] + "/" + p[1] + "/" + p[0] : iso;
    }

    private GuiaConteudo() {
    }
}
