package br.csmp.core.comando;

import br.csmp.core.fala.FalaComando;
import br.csmp.core.fala.FalaPayload;
import br.csmp.core.mundo.CommandBlockRestricao;
import br.csmp.core.mundo.MundoComandos;
import br.csmp.core.mundo.StaffRestricao;
import br.csmp.core.mundo.TeleporteSculk;
import br.csmp.core.santuario.ServerSantuario;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Todos os comandos do CSMP debaixo de um so /csmp (operadores, nivel 2), separados por assunto:
 *  caos, pureza, teleporte, sanidade, vazio, localizar, ritual, mago e permissao.
 * /csmp (ou /csmp ajuda) mostra a lista; clicar num comando o coloca na barra do chat.
 */
public final class CsmpComandos {
    private record Uso(String comando, String descricao) {}

    private record Secao(String titulo, String descricao, List<Uso> usos) {}

    private static final Map<String, Secao> AJUDA = new LinkedHashMap<>();

    static {
        AJUDA.put("caos", new Secao("Caos", "Medidor de Caos, fala do Caos, finale e sculk", List.of(
                new Uso("caos ver", "Mostra o caos atual e o nivel"),
                new Uso("caos adicionar <quantidade>", "Soma ao caos (1 a 100)"),
                new Uso("caos remover <quantidade>", "Tira do caos (1 a 100)"),
                new Uso("caos definir <0-100>", "Coloca o caos num valor exato"),
                new Uso("caos zerar", "Volta o caos para 0"),
                new Uso("caos travar", "Para o medidor onde esta; so os comandos mexem nele"),
                new Uso("caos destravar", "O medidor volta a subir e descer sozinho"),
                new Uso("caos barra <mostrar|esconder>", "Esconde ou mostra a barra do medidor para todos"),
                new Uso("caos config", "Mostra ganho por morte, queda, intervalo, clima e finale"),
                new Uso("caos config ganho <pontos>", "Quanto cada morte que conta soma"),
                new Uso("caos config queda <pontos>", "Quanto o caos cai a cada intervalo"),
                new Uso("caos config intervalo <segundos>", "De quanto em quanto tempo o caos cai"),
                new Uso("caos config clima <ligar|desligar>", "Clima acompanhando o caos"),
                new Uso("caos falar <jogadores> <mensagem>", "O Caos fala na tela (vermelho)"),
                new Uso("caos alvos adicionar|remover <jogadores>", "Monta a sua lista de alvos (vale para Caos e Pureza)"),
                new Uso("caos alvos [limpar]", "Mostra ou apaga a sua lista de alvos"),
                new Uso("caos dizer <mensagem>", "O Caos fala com todos da sua lista de alvos"),
                new Uso("caos finale <ligar|desligar|ver>", "Musica da fase 5 para todos"),
                new Uso("caos sculk <ver|recuar>", "Sculk que o caos espalha no chao"),
                new Uso("caos sculk avancar <vezes>", "Adianta o tempo do sculk (teste)"))));
        AJUDA.put("pureza", new Secao("Pureza", "A Pureza fala na tela (branco e dourado)", List.of(
                new Uso("pureza falar <jogadores> <mensagem>", "A Pureza fala com os jogadores"),
                new Uso("pureza dizer <mensagem>", "A Pureza fala com todos da sua lista de alvos"),
                new Uso("pureza teleportar <jogadores> <x> <y> <z>", "Feixe de luz do céu leva até as coordenadas"),
                new Uso("pureza teleportar <jogadores> <destino>", "Feixe de luz do céu leva até outro jogador"))));
        AJUDA.put("teleporte", new Secao("Teleporte", "Teleporte com casulo de sculk", List.of(
                new Uso("teleporte <jogadores> <x> <y> <z>", "Casulo de sculk ate as coordenadas"),
                new Uso("teleporte <jogadores> <destino>", "Casulo de sculk ate outro jogador ou entidade"))));
        AJUDA.put("estatua", new Secao("Estátua de sculk", "O sculk toma a pessoa até ela virar estátua", List.of(
                new Uso("estatua <jogadores>", "O sculk sobe pelo corpo e prende a pessoa (ela não morre)"),
                new Uso("estatua <jogadores> rapido", "Prende na hora: a pessoa não anda mais e vira estátua em 2 segundos"),
                new Uso("estatua <jogadores> cabeca", "Solta a cabeça da estátua (olha e fala); de novo, congela"),
                new Uso("curar <jogadores>", "Solta a pessoa; vale também para quem está fora do jogo"))));
        AJUDA.put("sanidade", new Secao("Sanidade", "Insanidade, paranoia e a venda", List.of(
                new Uso("sanidade ver <jogador>", "Insanidade, paranoia e se esta preso"),
                new Uso("sanidade insanidade <jogador> <0-100>", "Define a insanidade"),
                new Uso("sanidade paranoia <jogador> <0-100>", "Define a paranoia"),
                new Uso("sanidade venda <jogador>", "Toca a animacao da venda (teste)"))));
        AJUDA.put("vazio", new Secao("Vazio", "Quem esta preso no Vazio", List.of(
                new Uso("vazio prender <jogador>", "Marca como preso no Vazio"),
                new Uso("vazio soltar <jogador>", "Tira a marca de preso"),
                new Uso("vazio libertar <jogador>", "Tira do Vazio e leva ao spawn"))));
        AJUDA.put("localizar", new Secao("Localizar", "Achar lugares do CSMP", List.of(
                new Uso("localizar bosque", "Floresta das Betulas mais perto"),
                new Uso("localizar vazio <lugar>", "Rua, casa, loja, capela, praca, ruina ou estatua no Vazio"))));
        AJUDA.put("ritual", new Secao("Ritual", "Estatuas e rituais de reviver", List.of(
                new Uso("ritual revelar", "As estatuas passam a aceitar itens"),
                new Uso("ritual esconder", "As estatuas ficam em silencio"),
                new Uso("ritual estado", "Mostra se os rituais estao revelados"),
                new Uso("ritual completar", "Monta a estatua mais perto (teste)"),
                new Uso("ritual trocar <x> <z> [vx] [vz]", "Inicia a troca de terreno (teste)"))));
        AJUDA.put("mago", new Secao("Mago", "Magia (Magos do CSMP)", List.of(
                new Uso("mago liberar <jogador>", "Libera a magia"),
                new Uso("mago remover <jogador>", "Tira a magia"),
                new Uso("mago ver <jogador>", "Mostra se tem magia"),
                new Uso("mago lista", "Quem tem magia (online)"))));
        AJUDA.put("bau", new Secao("Baús", "Baús de prêmios e de oferendas (criar só em vanish)", List.of(
                new Uso("bau ferramenta", "Pega o Selecionador Sculk; clique num bloco com ele"),
                new Uso("bau criar", "Baú de Sculk: escolha os itens e clique em Concluir"),
                new Uso("bau criar pureza", "Baú da Pureza: cai do céu num feixe de luz"),
                new Uso("bau oferendas criar <caos|pureza>", "Baú de Oferendas onde você olha: os jogadores deixam itens para a staff"),
                new Uso("bau oferendas", "Abre o que foi oferecido (o que não tirar volta para a fila)"),
                new Uso("bau oferendas quem", "Quem deixou o quê (as 15 últimas)"))));
        AJUDA.put("cartas", new Secao("Cartas", "Mensagens dos jogadores escritas no Livro dos Guardiões", List.of(
                new Uso("cartas lista", "As cartas mais novas"),
                new Uso("cartas ler <numero>", "Abre uma carta"),
                new Uso("cartas apagar <numero>", "Apaga uma carta"),
                new Uso("cartas mesa", "Pega o Livro dos Guardiões (o bloco)"),
                new Uso("cartas folha [quantidade]", "Pega cartas portateis, que queimam ao enviar"))));
        AJUDA.put("homemdegelo", new Secao("Homem de Gelo", "Jogador com poderes de gelo (Cristal de Gelo nivel III)", List.of(
                new Uso("homemdegelo liberar <jogador>", "Transforma o jogador no Homem de Gelo"),
                new Uso("homemdegelo remover <jogador>", "Tira os poderes e os itens dele"),
                new Uso("homemdegelo ver <jogador>", "Mostra se ele e o Homem de Gelo e quanto gelo tem no corpo"),
                new Uso("homemdegelo gelo <jogador> <0-100>", "Define o gelo no corpo (sobe sozinho, devagar, com o uso)"),
                new Uso("homemdegelo lista", "Quem e o Homem de Gelo (online)"))));
        AJUDA.put("arauto", new Secao("Arauto", "O Voto do Arauto: niveis 1 a 4 (0 = Puro)", List.of(
                new Uso("arauto nivel <jogadores> <0-4>", "Muda o nivel (sobe com a transformacao)"),
                new Uso("arauto ver <jogador>", "Mostra o nivel dele"),
                new Uso("arauto lista", "Arautos online"),
                new Uso("arauto cair <jogadores>", "O Arauto cai de joelhos e espera a cura"),
                new Uso("arauto forma <jogadores> rapina|carniceiro|nenhuma", "Variação do nível 4 (dá o nível 4 a quem não tem)"),
                new Uso("arauto curar <jogadores>", "Cura o Arauto caido: volta a ser Puro"),
                new Uso("arauto levantar <jogadores>", "Levanta o caido sem curar (continua Arauto)"),
                new Uso("arauto pacto <jogador>", "Faz a Mao surgir (de novo: agarra) sem gastar coracao"),
                new Uso("arauto farol pegar", "Pega um Farol de Sculk (destino do teleporte do nivel 3+, tecla N)"),
                new Uso("arauto farol lista", "Todos os farois colocados"),
                new Uso("arauto farol nome <nome>", "Da nome ao farol mais perto de voce"),
                new Uso("arauto farol recarga <jogador>", "Zera a espera do farol dele"),
                new Uso("arauto arena criar <jogador>", "Ergue a arena de sculk em volta dele"),
                new Uso("arauto arena abrir", "Abre todas as arenas agora"),
                new Uso("arauto arena recarga <jogador>", "Zera a espera da arena dele"),
                new Uso("arauto missao <jogador> ver", "Em que missao ele esta"),
                new Uso("arauto missao <jogador> avancar", "Pula a etapa atual da missao"),
                new Uso("arauto missao <jogador> cancelar", "Tira a missao (e a Vigilia)"),
                new Uso("arauto missao <jogador> reiniciar", "Recomeca a missao do nivel atual"),
                new Uso("arauto missao <jogador> plantar", "Planta a Semente ou o Coracao da missao sob ele"))));
        AJUDA.put("puro", new Secao("Puro", "O time da Pureza: niveis 1 a 4 (0 = pessoa comum)", List.of(
                new Uso("puro escolher <jogador>", "A Pureza escolhe a pessoa: animacao e nivel 1"),
                new Uso("puro nivel <jogadores> <0-4>", "Muda o nivel (o 4 tem a animacao maior; 0 tira do time)"),
                new Uso("puro ver <jogador>", "Mostra o nivel dele"),
                new Uso("puro lista", "Puros online"),
                new Uso("puro recarga <jogador>", "Zera a espera de todos os poderes dele"))));
        AJUDA.put("monolito", new Secao("Monolito", "Onde se faz o pacto (o admin escolhe o lugar)", List.of(
                new Uso("monolito criar <nome>", "Ergue um Monolito onde voce esta, virado para onde olha"),
                new Uso("monolito desfazer <nome>", "Desfaz aos poucos e devolve o terreno"),
                new Uso("monolito remover <nome>", "Tira na hora e devolve o terreno"),
                new Uso("monolito refazer <nome>", "Ergue de novo no mesmo lugar, no formato atual (mais alto)"),
                new Uso("monolito lista", "Todos os Monolitos e o estado deles"),
                new Uso("monolito ir <nome>", "Leva voce para a frente dele"),
                new Uso("monolito cerco <nome> iniciar|parar|vencer|grito", "Cerco sem ancora, para, derruba ou faz o Nucleo gritar"),
                new Uso("monolito ancora <nome>", "Crava uma Ancora Solar onde voce esta (comeca o cerco)"),
                new Uso("monolito reerguer <nome>", "Levanta de novo um Monolito derrotado"),
                new Uso("monolito progresso", "Quantos Monolitos ja cairam (de 8)"))));
        AJUDA.put("paz", new Secao("Dimensão da Paz", "A casa do Profeta: o saguão, a porta dele e a Biblioteca", List.of(
                new Uso("paz ir [jogadores]", "Leva para o saguão, de frente para a porta do Profeta"),
                new Uso("paz voltar [jogadores]", "Devolve para onde a pessoa estava antes de ir"),
                new Uso("paz confiar <jogadores>", "O Profeta confia: a porta dele abre para essas pessoas"),
                new Uso("paz desconfiar <jogadores>", "Tira a confiança do Profeta"),
                new Uso("paz confianca", "Em quem o Profeta confia"),
                new Uso("paz clima [sombria|clara|0-100]", "Muda a luz e a névoa do lugar na hora"),
                new Uso("paz portal criar", "Portal na sua frente: qualquer jogador entra e sai por ele"),
                new Uso("paz portal remover", "Tira o portal mais perto (até 8 blocos)"),
                new Uso("paz profeta", "Põe o Profeta de volta no lugar dele (um só)"),
                new Uso("paz reconstruir", "Constrói o lugar de novo"))));
        AJUDA.put("permissao", new Secao("Permissao", "Cajados e command blocks", List.of(
                new Uso("permissao cajado liberar <jogador> [cajado]", "Libera um cajado do Staff Mod"),
                new Uso("permissao cajado bloquear <jogador>", "Bloqueia os cajados"),
                new Uso("permissao commandblock liberar <jogadores>", "Libera command block"),
                new Uso("permissao commandblock bloquear <jogadores>", "Bloqueia command block"))));
    }

    private CsmpComandos() {}

    public static void registrar(RegisterCommandsEvent evento) {
        evento.getDispatcher().register(Commands.literal("csmp").requires(fonte -> fonte.hasPermission(2))
                .executes(ctx -> ajuda(ctx.getSource()))
                .then(Commands.literal("ajuda")
                        .executes(ctx -> ajuda(ctx.getSource()))
                        .then(Commands.argument("assunto", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(AJUDA.keySet(), b))
                                .executes(ctx -> ajuda(ctx.getSource(), StringArgumentType.getString(ctx, "assunto")))))
                .then(CaosComandos.arvore())
                .then(Commands.literal("pureza").then(FalaComando.falar(FalaPayload.PUREZA))
                        .then(FalaComando.dizer(FalaPayload.PUREZA)).then(FalaComando.alvos())
                        .then(br.csmp.core.pureza.TeleportePureza.comando()))
                .then(TeleporteSculk.comando())
                .then(br.csmp.core.sculk.EstatuaSculk.comandoEstatua())
                .then(br.csmp.core.sculk.EstatuaSculk.comandoCurar())
                .then(MundoComandos.sanidade())
                .then(MundoComandos.vazio())
                .then(MundoComandos.localizar())
                .then(ServerSantuario.comando())
                .then(MundoComandos.mago())
                .then(br.csmp.core.gelo.HomemDeGelo.comando())
                .then(br.csmp.core.bau.BauSculk.comando())
                .then(br.csmp.core.cartas.Cartas.comando())
                .then(br.csmp.core.arauto.Arauto.comando())
                .then(br.csmp.core.pureza.Puro.comando())
                .then(br.csmp.core.arauto.Monolito.comando())
                .then(br.csmp.core.paz.ServerPaz.comando())
                .then(Commands.literal("permissao")
                        .then(StaffRestricao.comando())
                        .then(CommandBlockRestricao.comando())));
    }

    // ------------------------------------------------------------------ ajuda

    private static final int OURO = 0xE8B04B;
    private static final int CINZA = 0x8A8A8A;
    private static final int TEXTO = 0xC9C9C9;

    private static MutableComponent regua() {
        return Component.literal("                                                  ")
                .withStyle(s -> s.withColor(0x5A4A2A).withStrikethrough(true));
    }

    private static int ajuda(CommandSourceStack fonte) {
        fonte.sendSuccess(CsmpComandos::regua, false);
        fonte.sendSuccess(() -> Msg.prefixo().append(Component.literal("Comandos do servidor")
                .withStyle(s -> s.withColor(0xFFFFFF))), false);
        for (Map.Entry<String, Secao> e : AJUDA.entrySet()) {
            String chave = e.getKey();
            Secao secao = e.getValue();
            fonte.sendSuccess(() -> Component.literal("  ")
                    .append(Component.literal(secao.titulo()).withStyle(s -> s.withColor(OURO)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/csmp ajuda " + chave))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    Component.literal("Ver os comandos de " + secao.titulo())))))
                    .append(Component.literal(" - " + secao.descricao()).withStyle(s -> s.withColor(CINZA))), false);
        }
        fonte.sendSuccess(() -> Component.literal("  Clique num assunto ou use /csmp ajuda <assunto>.")
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), false);
        fonte.sendSuccess(CsmpComandos::regua, false);
        return AJUDA.size();
    }

    private static int ajuda(CommandSourceStack fonte, String assunto) {
        Secao secao = AJUDA.get(assunto.toLowerCase(java.util.Locale.ROOT));
        if (secao == null) {
            Msg.erro(fonte, "Assunto desconhecido: " + assunto + ". Use: " + String.join(", ", AJUDA.keySet()) + ".");
            return 0;
        }
        fonte.sendSuccess(CsmpComandos::regua, false);
        fonte.sendSuccess(() -> Msg.prefixo().append(Component.literal(secao.titulo()).withStyle(s -> s.withColor(0xFFFFFF)))
                .append(Component.literal(" - " + secao.descricao()).withStyle(s -> s.withColor(CINZA))), false);
        for (Uso uso : secao.usos()) {
            String sugestao = "/csmp " + sugerir(uso.comando());
            fonte.sendSuccess(() -> Component.literal("  /csmp " + uso.comando()).withStyle(s -> s.withColor(OURO)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, sugestao))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    Component.literal("Clique para escrever no chat").withStyle(ChatFormatting.GRAY))))
                    .append(Component.literal("  " + uso.descricao()).withStyle(s -> s.withColor(TEXTO))), false);
        }
        fonte.sendSuccess(() -> Component.literal("  < voltar").withStyle(s -> s.withColor(CINZA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/csmp ajuda"))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Todos os assuntos")))), false);
        fonte.sendSuccess(CsmpComandos::regua, false);
        return secao.usos().size();
    }

    /** Ao clicar, o chat recebe so a parte fixa do comando (ate o primeiro argumento &lt;...&gt; ou [...]). */
    private static String sugerir(String comando) {
        int corte = comando.length();
        for (char c : new char[] {'<', '['}) {
            int i = comando.indexOf(c);
            if (i >= 0 && i < corte) corte = i;
        }
        return comando.substring(0, corte);
    }
}
