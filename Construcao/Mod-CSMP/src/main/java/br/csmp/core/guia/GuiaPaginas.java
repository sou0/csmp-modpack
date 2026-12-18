package br.csmp.core.guia;

import br.csmp.core.guia.GuiaConteudo.Bloco;
import br.csmp.core.guia.GuiaConteudo.Capitulo;
import br.csmp.core.guia.GuiaConteudo.Tipo;
import br.csmp.core.guia.GuiaConteudo.Trecho;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Quebra um capitulo em paginas do livro e desenha o que vai em cada uma. */
public final class GuiaPaginas {
    public static final int LARGURA = 156;
    public static final int ALTURA = 184;
    static final int LINHA = 10;

    static final int TEXTO = 0x3B2A1C;
    static final int LINK = 0x1D5E6B;
    static final int LINK_MOUSE = 0x0B8794;
    static final int TITULO = 0x6B1A1A;
    static final int SUBTITULO = 0x7A5418;
    static final int APAGADO = 0x8C7558;

    /** Area clicavel desenhada: um link (pagina ou item) ou um item numa receita. */
    public record Alvo(String link, ItemStack item, int x0, int y0, int x1, int y1) {
        boolean dentro(double mx, double my) {
            return mx >= x0 && mx < x1 && my >= y0 && my < y1;
        }
    }

    /** O que o desenho precisa saber do mouse e do relogio. */
    public record Contexto(int mx, int my, float tempo, boolean ativo, List<Alvo> alvos, String linkSobMouse) { }

    public abstract static class Elemento {
        int y;
        int altura;
        boolean juntoDoProximo;

        abstract void desenhar(GuiGraphics g, Font f, int x, int y, Contexto c);
    }

    public static final class Pagina {
        public final List<Elemento> elementos = new ArrayList<>();
        public String secao = "";
        int usado;
    }

    public record Livro(List<Pagina> paginas, Map<String, Integer> ancoras) { }

    // ------------------------------------------------------------------ paginacao

    public static Livro paginar(Capitulo cap, Font f) {
        List<Pagina> paginas = new ArrayList<>();
        Map<String, Integer> ancoras = new HashMap<>();
        Pagina atual = new Pagina();
        paginas.add(atual);
        String secao = "";
        List<Elemento> pendentes = new ArrayList<>();

        for (Bloco b : cap.blocos) {
            if (b.tipo() == Tipo.QUEBRA) {
                atual = colocar(paginas, atual, pendentes, f);
                if (!atual.elementos.isEmpty()) {
                    atual = novaPagina(paginas, secao);
                }
                continue;
            }
            if (b.tipo() == Tipo.TITULO) {
                atual = colocar(paginas, atual, pendentes, f);
                if (!atual.elementos.isEmpty()) atual = novaPagina(paginas, secao);
                secao = b.textoPuro();
                atual.secao = secao;
                if (b.arg() != null) ancoras.putIfAbsent(b.arg(), paginas.size() - 1);
            }
            if (b.tipo() == Tipo.SUBTITULO) {
                atual = colocar(paginas, atual, pendentes, f);
                secao = b.textoPuro();
            }
            List<Elemento> els = elementos(b, f);
            if (!els.isEmpty() && b.tipo() == Tipo.SUBTITULO) {
                ((Marcador) els.get(0)).ancora = b.arg();
                ((Marcador) els.get(0)).secao = secao;
            }
            pendentes.addAll(els);
            atual = colocar(paginas, atual, pendentes, f);
        }
        colocar(paginas, atual, pendentes, f);
        // ancoras dos subtitulos: onde eles caíram
        for (int i = 0; i < paginas.size(); i++) {
            for (Elemento e : paginas.get(i).elementos) {
                if (e instanceof Marcador m && m.ancora != null) ancoras.putIfAbsent(m.ancora, i);
            }
        }
        // titulo corrente: a ultima secao vista ate a pagina
        String corrente = cap.titulo;
        for (Pagina p : paginas) {
            for (Elemento e : p.elementos) {
                if (e instanceof Marcador m && m.secao != null) {
                    corrente = m.secao;
                    if (p.secao.isEmpty()) p.secao = corrente;
                }
            }
            if (p.secao.isEmpty()) p.secao = corrente;
        }
        while (paginas.size() > 1 && paginas.get(paginas.size() - 1).elementos.isEmpty()) paginas.remove(paginas.size() - 1);
        return new Livro(paginas, ancoras);
    }

    private static Pagina novaPagina(List<Pagina> paginas, String secao) {
        Pagina p = new Pagina();
        p.secao = "";
        paginas.add(p);
        return p;
    }

    /** Coloca os elementos pendentes; um titulo nao fica sozinho no pe da pagina. */
    private static Pagina colocar(List<Pagina> paginas, Pagina atual, List<Elemento> pendentes, Font f) {
        while (!pendentes.isEmpty()) {
            Elemento e = pendentes.get(0);
            int espaco = atual.elementos.isEmpty() ? 0 : espacoAntes(e);
            int precisa = espaco + e.altura;
            // um titulo precisa caber com o que vem logo depois
            if (e.juntoDoProximo && pendentes.size() > 1) precisa += espacoAntes(pendentes.get(1)) + Math.min(pendentes.get(1).altura, 30);
            if (atual.usado + precisa > ALTURA && !atual.elementos.isEmpty()) {
                atual = novaPagina(paginas, "");
                continue;
            }
            e.y = atual.usado + espaco;
            atual.usado = e.y + e.altura;
            atual.elementos.add(e);
            pendentes.remove(0);
        }
        return atual;
    }

    private static int espacoAntes(Elemento e) {
        if (e instanceof LinhaTexto l) return l.primeira ? (l.lista ? 2 : 5) : 0;
        if (e instanceof Marcador) return 7;
        return 5;
    }

    private static List<Elemento> elementos(Bloco b, Font f) {
        List<Elemento> out = new ArrayList<>();
        switch (b.tipo()) {
            case TITULO -> out.add(new Titulo(quebrar(negrito(b.trechos()), (int) (LARGURA / 1.5F) - (b.arg() != null && b.arg().equals("novo") ? 22 : 0), f),
                    "novo".equals(b.arg())));
            case SUBTITULO -> {
                Marcador m = new Marcador(quebrar(negrito(b.trechos()), LARGURA, f));
                out.add(m);
            }
            case PARAGRAFO, CENTRO -> {
                List<List<Peca>> linhas = quebrar(b.trechos(), LARGURA, f);
                for (int i = 0; i < linhas.size(); i++) {
                    out.add(new LinhaTexto(linhas.get(i), i == 0, false, false, 0, b.tipo() == Tipo.CENTRO));
                }
            }
            case LISTA -> {
                int recuo = 9 + b.nivel() * 8;
                List<List<Peca>> linhas = quebrar(b.trechos(), LARGURA - recuo, f);
                for (int i = 0; i < linhas.size(); i++) {
                    out.add(new LinhaTexto(linhas.get(i), i == 0, true, i == 0, recuo, false));
                }
            }
            case DICA, CUIDADO, LORE -> out.add(new Caixa(b.tipo(), quebrar(b.trechos(), LARGURA - 14, f)));
            case DIVISOR -> out.add(new Divisor());
            case IMAGEM -> {
                Imagem i = Imagem.de(b.arg(), f);
                if (i != null) out.add(i);
            }
            case RECEITA -> {
                ItemStack s = item(b.arg());
                if (!s.isEmpty()) out.add(new ReceitaNaPagina(s));
            }
            case ITENS -> {
                List<ItemStack> itens = new ArrayList<>();
                for (String id : b.arg().split("[,\\s]+")) {
                    ItemStack s = item(id);
                    if (!s.isEmpty()) itens.add(s);
                }
                if (!itens.isEmpty()) out.add(new FileiraDeItens(itens));
            }
            default -> { }
        }
        if (!out.isEmpty() && (b.tipo() == Tipo.TITULO || b.tipo() == Tipo.SUBTITULO)) out.get(0).juntoDoProximo = true;
        return out;
    }

    private static List<Trecho> negrito(List<Trecho> t) {
        List<Trecho> out = new ArrayList<>();
        for (Trecho x : t) out.add(new Trecho(x.texto(), true, x.italico(), x.cor(), x.link(), x.tecla()));
        return out;
    }

    static ItemStack item(String id) {
        if (id == null || id.isBlank()) return ItemStack.EMPTY;
        String limpo = id.trim();
        if (limpo.startsWith("item:")) limpo = limpo.substring(5);
        ResourceLocation r = ResourceLocation.tryParse(limpo.contains(":") ? limpo : "minecraft:" + limpo);
        if (r == null) return ItemStack.EMPTY;
        return BuiltInRegistries.ITEM.getOptional(r).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    // ------------------------------------------------------------------ quebra de linha

    /** Um pedaco de linha ja posicionado. */
    record Peca(int x, int largura, Component texto, int cor, String link, ItemStack icone, boolean tecla) { }

    private record Palavra(String texto, Style estilo, int cor, String link, ItemStack icone, boolean tecla,
            boolean espacoAntes, boolean quebra) { }

    static List<List<Peca>> quebrar(List<Trecho> trechos, int largura, Font f) {
        List<Palavra> palavras = new ArrayList<>();
        boolean espaco = false;
        for (Trecho t : trechos) {
            if ("\n".equals(t.texto()) && t.link() == null && t.tecla() == null) {
                palavras.add(new Palavra("", Style.EMPTY, 0, null, null, false, false, true));
                espaco = false;
                continue;
            }
            Style estilo = Style.EMPTY.withBold(t.negrito()).withItalic(t.italico());
            if (t.tecla() != null) {
                palavras.add(new Palavra(nomeDaTecla(t.tecla()), Style.EMPTY, 0x2A1C10, null, null, true, espaco, false));
                espaco = false;
                continue;
            }
            String texto = t.texto();
            ItemStack icone = null;
            String link = t.link();
            if (link != null && link.startsWith("item:")) {
                ItemStack s = item(link);
                if (s.isEmpty()) {
                    link = null;
                    if (texto.isBlank()) texto = t.link().substring(5);
                } else {
                    icone = s;
                    if (texto.isBlank()) texto = s.getHoverName().getString();
                }
            }
            if (link != null && link.startsWith("pagina:") && texto.isBlank()) texto = link.substring(7);
            // separa em palavras, lembrando se havia espaco antes
            int i = 0;
            boolean primeiraDoTrecho = true;
            while (i < texto.length()) {
                if (texto.charAt(i) == ' ') {
                    espaco = true;
                    i++;
                    continue;
                }
                int fim = texto.indexOf(' ', i);
                if (fim < 0) fim = texto.length();
                palavras.add(new Palavra(texto.substring(i, fim), estilo, t.cor(), link,
                        primeiraDoTrecho ? icone : null, false, espaco, false));
                primeiraDoTrecho = false;
                espaco = false;
                i = fim;
            }
            if (primeiraDoTrecho && icone != null) {
                palavras.add(new Palavra("", estilo, t.cor(), link, icone, false, espaco, false));
                espaco = false;
            }
        }

        List<List<Peca>> linhas = new ArrayList<>();
        List<Peca> linha = new ArrayList<>();
        int x = 0;
        int larguraEspaco = f.width(" ");
        for (Palavra p : palavras) {
            if (p.quebra()) {
                linhas.add(linha);
                linha = new ArrayList<>();
                x = 0;
                continue;
            }
            Component c = Component.literal(p.texto()).withStyle(p.estilo());
            int w = f.width(c) + (p.icone() != null ? 10 : 0) + (p.tecla() ? 6 : 0);
            int antes = p.espacoAntes() && x > 0 ? larguraEspaco : 0;
            if (x > 0 && x + antes + w > largura) {
                linhas.add(linha);
                linha = new ArrayList<>();
                x = 0;
                antes = 0;
            }
            x += antes;
            linha.add(new Peca(x, w, c, p.cor(), p.link(), p.icone(), p.tecla()));
            x += w;
        }
        if (!linha.isEmpty() || linhas.isEmpty()) linhas.add(linha);
        return linhas;
    }

    static String nomeDaTecla(String nome) {
        for (KeyMapping k : Minecraft.getInstance().options.keyMappings) {
            if (k.getName().equals(nome)) {
                return k.isUnbound() ? "sem tecla" : k.getTranslatedKeyMessage().getString();
            }
        }
        return "?";
    }

    static int larguraDe(List<Peca> linha) {
        if (linha.isEmpty()) return 0;
        Peca u = linha.get(linha.size() - 1);
        return u.x() + u.largura();
    }

    static void desenharLinha(GuiGraphics g, Font f, List<Peca> linha, int x, int y, int corPadrao, Contexto c) {
        for (Peca p : linha) {
            int px = x + p.x();
            boolean sobre = p.link() != null && p.link().equals(c.linkSobMouse());
            int cor = p.cor() != 0 ? p.cor() : p.link() != null ? (sobre ? LINK_MOUSE : LINK) : corPadrao;
            if (p.tecla()) {
                g.fill(px, y - 1, px + p.largura(), y + 9, 0xFF6E5A42);
                g.fill(px + 1, y - 1, px + p.largura() - 1, y + 8, 0xFFF3E8D0);
                g.fill(px + 1, y + 7, px + p.largura() - 1, y + 8, 0xFFC9B48C);
                g.drawString(f, p.texto(), px + 3, y, 0xFF000000 | cor, false);
                continue;
            }
            int tx = px;
            if (p.icone() != null) {
                g.pose().pushPose();
                g.pose().translate(px, y - 0.5F, 0);
                g.pose().scale(0.5F, 0.5F, 1.0F);
                g.renderItem(p.icone(), 0, 0);
                g.pose().popPose();
                tx += 10;
            }
            if (sobre) g.fill(px - 1, y - 1, px + p.largura() + 1, y + 9, 0x2A1D8A96);
            g.drawString(f, p.texto(), tx, y, 0xFF000000 | cor, false);
            if (p.link() != null) {
                int ux0 = tx;
                int ux1 = px + p.largura();
                int corLinha = sobre ? 0xFF000000 | LINK_MOUSE : 0x7F000000 | LINK;
                for (int ux = ux0; ux < ux1; ux += sobre ? 1 : 2) g.fill(ux, y + 8, ux + 1, y + 9, corLinha);
                if (c.ativo()) c.alvos().add(new Alvo(p.link(), p.icone(), px - 1, y - 1, px + p.largura() + 1, y + 9));
            }
        }
    }

    // ------------------------------------------------------------------ elementos

    static final class LinhaTexto extends Elemento {
        final List<Peca> pecas;
        final boolean primeira;
        final boolean lista;
        final boolean marcador;
        final int recuo;
        final boolean centro;

        LinhaTexto(List<Peca> pecas, boolean primeira, boolean lista, boolean marcador, int recuo, boolean centro) {
            this.pecas = pecas;
            this.primeira = primeira;
            this.lista = lista;
            this.marcador = marcador;
            this.recuo = recuo;
            this.centro = centro;
            this.altura = LINHA;
        }

        @Override
        void desenhar(GuiGraphics g, Font f, int x, int y, Contexto c) {
            if (marcador) {
                int bx = x + recuo - 7;
                g.fill(bx, y + 3, bx + 3, y + 6, 0xFFA87A2E);
                g.fill(bx + 1, y + 2, bx + 2, y + 7, 0xFFA87A2E);
            }
            int dx = centro ? (LARGURA - larguraDe(pecas)) / 2 : recuo;
            desenharLinha(g, f, pecas, x + dx, y, TEXTO, c);
        }
    }

    static final class Titulo extends Elemento {
        final List<List<Peca>> linhas;
        final boolean novo;

        Titulo(List<List<Peca>> linhas, boolean novo) {
            this.linhas = linhas;
            this.novo = novo;
            this.altura = linhas.size() * 14 + 10;
        }

        @Override
        void desenhar(GuiGraphics g, Font f, int x, int y, Contexto c) {
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(1.5F, 1.5F, 1.0F);
            int ly = 0;
            for (List<Peca> l : linhas) {
                for (Peca p : l) {
                    g.drawString(f, p.texto(), p.x(), ly, 0xFF000000 | TITULO, false);
                }
                ly += 9;
            }
            g.pose().popPose();
            int oy = y + linhas.size() * 14 + 2;
            g.blit(TelaGuia.ELEMENTOS, x + (LARGURA - 120) / 2, oy - 1, 0, 90, 120, 7, 256, 256);
            if (novo && TelaGuia.mostrarSeloNovo()) {
                float pulso = 1.0F + (float) Math.sin(c.tempo() * 0.12F) * 0.05F;
                int sx = x + LARGURA - 34;
                int sy = y - 6;
                g.pose().pushPose();
                g.pose().translate(sx + 17, sy + 17, 0);
                g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-12.0F));
                g.pose().scale(pulso, pulso, 1.0F);
                g.pose().translate(-17, -17, 0);
                g.blit(TelaGuia.ELEMENTOS, 0, 0, 0, 48, 34, 34, 256, 256);
                Component novoTxt = Component.literal("NOVO").withStyle(s -> s.withBold(true));
                g.drawString(f, novoTxt, 17 - f.width(novoTxt) / 2, 13, 0xFFF6D8C8, false);
                g.pose().popPose();
            }
        }
    }

    /** Subtitulo: guarda a ancora e muda o cabecalho da pagina. */
    static final class Marcador extends Elemento {
        final List<List<Peca>> linhas;
        String ancora;
        String secao;

        Marcador(List<List<Peca>> linhas) {
            this.linhas = linhas;
            this.altura = linhas.size() * LINHA + 4;
        }

        @Override
        void desenhar(GuiGraphics g, Font f, int x, int y, Contexto c) {
            int ly = y;
            int maior = 0;
            for (List<Peca> l : linhas) {
                for (Peca p : l) {
                    g.drawString(f, p.texto(), x + p.x(), ly, 0xFF000000 | SUBTITULO, false);
                }
                maior = Math.max(maior, larguraDe(l) + 2);
                ly += LINHA;
            }
            g.fill(x, ly, x + Math.min(LARGURA, maior + 10), ly + 1, 0xFFC9A04A);
            g.fill(x + Math.min(LARGURA, maior + 10), ly, x + LARGURA, ly + 1, 0x40C9A04A);
        }
    }

    static final class Caixa extends Elemento {
        final Tipo tipo;
        final List<List<Peca>> linhas;

        Caixa(Tipo tipo, List<List<Peca>> linhas) {
            this.tipo = tipo;
            this.linhas = linhas;
            this.altura = linhas.size() * LINHA + 16;
        }

        @Override
        void desenhar(GuiGraphics g, Font f, int x, int y, Contexto c) {
            int fundo;
            int barra;
            String rotulo;
            int corTexto;
            switch (tipo) {
                case CUIDADO -> {
                    fundo = 0x40C0392B;
                    barra = 0xFFB3261E;
                    rotulo = "CUIDADO";
                    corTexto = 0x4A1410;
                }
                case LORE -> {
                    fundo = 0x30402060;
                    barra = 0xFF5A3A86;
                    rotulo = "SUSSURRO";
                    corTexto = 0x30204A;
                }
                default -> {
                    fundo = 0x352E7D6B;
                    barra = 0xFF2E7D6B;
                    rotulo = "DICA";
                    corTexto = 0x173E34;
                }
            }
            g.fill(x, y, x + LARGURA, y + altura, fundo);
            g.fill(x, y, x + 2, y + altura, barra);
            g.drawString(f, Component.literal(rotulo).withStyle(s -> s.withBold(true)), x + 7, y + 3, barra, false);
            int ly = y + 13;
            for (List<Peca> l : linhas) {
                desenharLinha(g, f, l, x + 7, ly, corTexto, c);
                ly += LINHA;
            }
        }
    }

    static final class Divisor extends Elemento {
        Divisor() {
            this.altura = 7;
        }

        @Override
        void desenhar(GuiGraphics g, Font f, int x, int y, Contexto c) {
            g.blit(TelaGuia.ELEMENTOS, x + (LARGURA - 120) / 2, y, 0, 90, 120, 7, 256, 256);
        }
    }

    static final class ReceitaNaPagina extends Elemento {
        final ItemStack item;
        final List<GuiaReceitas.Receita> receitas;

        ReceitaNaPagina(ItemStack item) {
            this.item = item;
            this.receitas = GuiaReceitas.de(item);
            this.altura = receitas.isEmpty() ? LINHA + 4 : GuiaReceitas.ALTURA + 12;
        }

        @Override
        void desenhar(GuiGraphics g, Font f, int x, int y, Contexto c) {
            if (receitas.isEmpty()) {
                g.drawString(f, "(sem receita de criação)", x, y + 2, 0xFF000000 | APAGADO, false);
                return;
            }
            GuiaReceitas.Receita r = receitas.get((int) (c.tempo() / 60.0F) % receitas.size());
            g.fill(x, y, x + LARGURA, y + altura, 0x22000000);
            g.fill(x, y, x + LARGURA, y + 1, 0x55A87A2E);
            g.fill(x, y + altura - 1, x + LARGURA, y + altura, 0x55A87A2E);
            Component nome = Component.literal(r.nome());
            g.drawString(f, nome, x + (LARGURA - f.width(nome)) / 2, y + 2, 0xFF000000 | APAGADO, false);
            GuiaReceitas.desenhar(g, f, r, x + (LARGURA - GuiaReceitas.LARGURA) / 2, y + 11, c);
        }
    }

    static final class FileiraDeItens extends Elemento {
        final List<ItemStack> itens;
        static final int POR_LINHA = 8;

        FileiraDeItens(List<ItemStack> itens) {
            this.itens = itens;
            this.altura = ((itens.size() + POR_LINHA - 1) / POR_LINHA) * 19;
        }

        @Override
        void desenhar(GuiGraphics g, Font f, int x, int y, Contexto c) {
            int n = Math.min(POR_LINHA, itens.size());
            int x0 = x + (LARGURA - n * 19) / 2;
            for (int i = 0; i < itens.size(); i++) {
                int sx = x0 + (i % POR_LINHA) * 19;
                int sy = y + (i / POR_LINHA) * 19;
                GuiaReceitas.casa(g, sx, sy);
                g.renderItem(itens.get(i), sx + 1, sy + 1);
                if (c.ativo()) c.alvos().add(new Alvo(null, itens.get(i), sx, sy, sx + 18, sy + 18));
                if (c.mx() >= sx && c.mx() < sx + 18 && c.my() >= sy && c.my() < sy + 18) {
                    g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x55FFFFFF);
                }
            }
        }
    }

    /** Imagem de config/csmp-guia/imagens, com legenda opcional: "@imagem arquivo.png [largura] [legenda]". */
    static final class Imagem extends Elemento {
        private static final Map<String, int[]> TAMANHOS = new HashMap<>();
        private static final Map<String, ResourceLocation> TEXTURAS = new HashMap<>();

        final ResourceLocation textura;
        final int w;
        final int h;
        final int lw;
        final int lh;
        final List<List<Peca>> legenda;

        private Imagem(ResourceLocation textura, int lw, int lh, int w, int h, List<List<Peca>> legenda) {
            this.textura = textura;
            this.lw = lw;
            this.lh = lh;
            this.w = w;
            this.h = h;
            this.legenda = legenda;
            this.altura = h + 4 + legenda.size() * 9;
        }

        static Imagem de(String arg, Font f) {
            String[] p = arg.split("\\s+", 3);
            if (p.length == 0 || p[0].isBlank()) return null;
            String arquivo = p[0];
            int largura = LARGURA;
            String legenda = "";
            if (p.length > 1) {
                try {
                    largura = Math.min(LARGURA, Integer.parseInt(p[1]));
                    legenda = p.length > 2 ? p[2] : "";
                } catch (NumberFormatException e) {
                    legenda = arg.substring(arquivo.length()).trim();
                }
            }
            ResourceLocation tex = carregar(arquivo);
            if (tex == null) return null;
            int[] t = TAMANHOS.get(arquivo);
            int h = Math.max(1, Math.round(largura * (float) t[1] / t[0]));
            if (h > ALTURA - 20) {
                h = ALTURA - 20;
                largura = Math.round(h * (float) t[0] / t[1]);
            }
            List<List<Peca>> leg = legenda.isEmpty() ? List.of()
                    : quebrar(List.of(new Trecho(legenda, false, true, APAGADO, null, null)), LARGURA, f);
            return new Imagem(tex, t[0], t[1], largura, h, leg);
        }

        private static ResourceLocation carregar(String arquivo) {
            if (TEXTURAS.containsKey(arquivo)) return TEXTURAS.get(arquivo);
            ResourceLocation rl = null;
            Path caminho = GuiaConteudo.pasta().resolve("imagens").resolve(arquivo);
            if (Files.isRegularFile(caminho)) {
                try (InputStream in = Files.newInputStream(caminho)) {
                    NativeImage img = NativeImage.read(in);
                    TAMANHOS.put(arquivo, new int[] {img.getWidth(), img.getHeight()});
                    rl = ResourceLocation.fromNamespaceAndPath("csmp", "guia_img/" + GuiaConteudo.ancora(arquivo));
                    Minecraft.getInstance().getTextureManager().register(rl, new DynamicTexture(img));
                } catch (Exception e) {
                    rl = null;
                }
            }
            TEXTURAS.put(arquivo, rl);
            return rl;
        }

        @Override
        void desenhar(GuiGraphics g, Font f, int x, int y, Contexto c) {
            int ix = x + (LARGURA - w) / 2;
            g.fill(ix - 2, y - 1, ix + w + 2, y + h + 3, 0xFF8A6A30);
            g.fill(ix - 1, y, ix + w + 1, y + h + 2, 0xFFD9B970);
            g.blit(textura, ix, y + 1, w, h, 0, 0, lw, lh, lw, lh);
            int ly = y + h + 5;
            for (List<Peca> l : legenda) {
                desenharLinha(g, f, l, x + (LARGURA - larguraDe(l)) / 2, ly, APAGADO, c);
                ly += 9;
            }
        }
    }

    private GuiaPaginas() {
    }
}
