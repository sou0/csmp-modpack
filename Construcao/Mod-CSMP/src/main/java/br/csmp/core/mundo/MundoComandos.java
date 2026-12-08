package br.csmp.core.mundo;

import br.csmp.core.comando.Msg;
import br.csmp.core.sanidade.Paranoia;
import br.csmp.core.sanidade.Sanidade;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Partes da arvore /csmp ligadas ao mundo e aos jogadores (montada em {@link br.csmp.core.comando.CsmpComandos}):
 * sanidade, vazio, localizar e mago.
 */
public final class MundoComandos {
    private static final String MAGO = "csmp_mago.habilitado";
    private static final String[] LUGARES_DO_VAZIO = {"rua", "casa", "loja", "capela", "praca", "ruina", "estatua"};

    private MundoComandos() {}

    // ------------------------------------------------------------------ /csmp sanidade

    public static LiteralArgumentBuilder<CommandSourceStack> sanidade() {
        return Commands.literal("sanidade")
                .then(Commands.literal("ver").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> ver(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador")))))
                .then(Commands.literal("insanidade").then(Commands.argument("jogador", EntityArgument.player())
                        .then(Commands.argument("valor", FloatArgumentType.floatArg(0.0F, 100.0F))
                                .executes(ctx -> insanidade(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador"),
                                        FloatArgumentType.getFloat(ctx, "valor"))))))
                .then(Commands.literal("paranoia").then(Commands.argument("jogador", EntityArgument.player())
                        .then(Commands.argument("valor", FloatArgumentType.floatArg(0.0F, 100.0F))
                                .executes(ctx -> paranoia(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador"),
                                        FloatArgumentType.getFloat(ctx, "valor"))))))
                .then(Commands.literal("venda").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> animarVenda(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador")))));
    }

    private static String um(float v) {
        return String.valueOf(Math.round(v * 10.0F) / 10.0F);
    }

    private static int ver(CommandSourceStack fonte, ServerPlayer jogador) {
        boolean preso = jogador.getPersistentData().getBoolean(Sanidade.PRESO);
        Msg.ok(fonte, "{" + jogador.getName().getString() + "}: insanidade {" + um(Sanidade.obter(jogador))
                + "}, paranoia {" + um(Paranoia.obter(jogador)) + "}" + (preso ? ", {preso no Vazio}" : "") + ".", false);
        return 1;
    }

    private static int insanidade(CommandSourceStack fonte, ServerPlayer jogador, float valor) {
        Sanidade.definir(jogador, valor);
        Msg.ok(fonte, "Insanidade de {" + jogador.getName().getString() + "} agora e {" + um(valor) + "}.", true);
        return 1;
    }

    private static int paranoia(CommandSourceStack fonte, ServerPlayer jogador, float valor) {
        Paranoia.definir(jogador, valor);
        Msg.ok(fonte, "Paranoia de {" + jogador.getName().getString() + "} agora e {" + um(valor) + "}"
                + (valor >= 100.0F ? " (com a venda na cabeca, ela e arrancada em ate 5 s)." : "."), true);
        return 1;
    }

    /** So a animacao de arrancar a venda (sem dano nem bloqueio), para conferir como fica. */
    private static int animarVenda(CommandSourceStack fonte, ServerPlayer jogador) {
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingEntityAndSelf(jogador,
                new br.csmp.core.sanidade.VendaAnimPayload(jogador.getId()));
        Msg.ok(fonte, "Animacao da venda tocada em {" + jogador.getName().getString() + "}.", false);
        return 1;
    }

    // ------------------------------------------------------------------ /csmp vazio

    public static LiteralArgumentBuilder<CommandSourceStack> vazio() {
        return Commands.literal("vazio")
                .then(Commands.literal("prender").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> marcarPreso(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador"), true))))
                .then(Commands.literal("soltar").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> marcarPreso(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador"), false))))
                .then(Commands.literal("libertar").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> libertar(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador")))));
    }

    /** Marca (ou solta) alguem como preso no Vazio: aura vermelha e aparece no menu de reviver. */
    private static int marcarPreso(CommandSourceStack fonte, ServerPlayer jogador, boolean preso) {
        jogador.getPersistentData().putBoolean(Sanidade.PRESO, preso);
        if (preso) {
            jogador.getPersistentData().putFloat(Sanidade.INSANIDADE_AO_CAIR, Sanidade.obter(jogador));
        }
        Msg.ok(fonte, "{" + jogador.getName().getString() + "} " + (preso ? "agora conta como preso no Vazio."
                : "nao conta mais como preso no Vazio."), true);
        return 1;
    }

    /** Saida de emergencia: tira alguem do Vazio sem ritual e o leva ao ponto de renascer do overworld. */
    private static int libertar(CommandSourceStack fonte, ServerPlayer jogador) {
        ServerLevel overworld = fonte.getServer().overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        jogador.getPersistentData().putBoolean(Sanidade.PRESO, false);
        Sanidade.definir(jogador, Math.min(Sanidade.obter(jogador), 25.0F));
        jogador.teleportTo(overworld, spawn.getX() + 0.5D, overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                spawn.getX(), spawn.getZ()), spawn.getZ() + 0.5D, jogador.getYRot(), 0.0F);
        jogador.sendSystemMessage(Component.literal("Uma forca de fora te puxa de volta.")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        Msg.ok(fonte, "{" + jogador.getName().getString() + "} foi tirado do Vazio.", true);
        return 1;
    }

    // ------------------------------------------------------------------ /csmp localizar

    public static LiteralArgumentBuilder<CommandSourceStack> localizar() {
        return Commands.literal("localizar")
                .then(Commands.literal("bosque").executes(ctx -> bosque(ctx.getSource())))
                .then(Commands.literal("vazio").then(Commands.argument("lugar", StringArgumentType.word())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(LUGARES_DO_VAZIO, b))
                        .executes(ctx -> lugarDoVazio(ctx.getSource(), StringArgumentType.getString(ctx, "lugar")))));
    }

    private static int bosque(CommandSourceStack fonte) {
        ServerLevel overworld = fonte.getServer().overworld();
        int[] centro = Bosques.maisPerto(overworld, (int) fonte.getPosition().x, (int) fonte.getPosition().z);
        if (centro == null) {
            Msg.erro(fonte, "Nenhuma Floresta das Betulas perto daqui (em volta so tem agua).");
            return 0;
        }
        Msg.ok(fonte, "Floresta das Betulas mais perto: centro em {x " + centro[0] + ", z " + centro[1]
                + "} (raio medio de " + Bosques.RAIO + " blocos).", false);
        return 1;
    }

    /** Coordenadas (no Vazio) da rua ou do lugar desse tipo mais perto de quem digitou. */
    private static int lugarDoVazio(CommandSourceStack fonte, String tipo) {
        boolean conhecido = false;
        for (String l : LUGARES_DO_VAZIO) {
            conhecido |= l.equals(tipo);
        }
        if (!conhecido) {
            Msg.erro(fonte, "Lugar desconhecido: " + tipo + ". Use: " + String.join(", ", LUGARES_DO_VAZIO) + ".");
            return 0;
        }
        long semente = fonte.getServer().overworld().getSeed();
        int x = (int) fonte.getPosition().x;
        int z = (int) fonte.getPosition().z;
        int[] alvo = tipo.equals("rua")
                ? br.csmp.core.vazio.VazioConsultas.ruaMaisPerto(semente, x, z, 400)
                : br.csmp.core.vazio.VazioConsultas.loteMaisPerto(semente, x, z, tipo.equals("estatua") ? 1300 : 500, tipo);
        if (alvo == null) {
            Msg.erro(fonte, "Nao achei " + tipo + " por perto.");
            return 0;
        }
        Msg.ok(fonte, "No Vazio, " + tipo + " mais perto: {x " + alvo[0] + ", z " + alvo[1] + "}.", false);
        return 1;
    }

    // ------------------------------------------------------------------ /csmp mago

    /** Magos do CSMP: liberar, remover, ver e listar quem tem magia (a mesma marca do /mago set do mod). */
    public static LiteralArgumentBuilder<CommandSourceStack> mago() {
        return Commands.literal("mago")
                .then(Commands.literal("liberar").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> mudarMago(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador"), true))))
                .then(Commands.literal("remover").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> mudarMago(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador"), false))))
                .then(Commands.literal("ver").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> verMago(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador")))))
                .then(Commands.literal("lista").executes(ctx -> listarMagos(ctx.getSource())));
    }

    private static boolean magosInstalado(CommandSourceStack fonte) {
        if (!net.neoforged.fml.ModList.get().isLoaded("csmp_mago")) {
            Msg.erro(fonte, "O mod Magos do CSMP nao esta instalado.");
            return false;
        }
        return true;
    }

    /** Liga ou desliga a marca de mago e pede ao mod para avisar o cliente (receitas, livros, curios). */
    private static int mudarMago(CommandSourceStack fonte, ServerPlayer jogador, boolean liberar) {
        if (!magosInstalado(fonte)) {
            return 0;
        }
        jogador.getPersistentData().putBoolean(MAGO, liberar);
        String nome = jogador.getName().getString();
        try {
            java.lang.reflect.Method sync = Class.forName("br.mago.Gate").getDeclaredMethod("sync", ServerPlayer.class);
            sync.setAccessible(true);
            sync.invoke(null, jogador);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Msg.erro(fonte, "Magia " + (liberar ? "liberada" : "removida") + " para " + nome
                    + ", mas o cliente dele nao foi avisado. Peca para ele entrar de novo.");
            return 1;
        }
        Msg.ok(fonte, liberar ? "Magia liberada para {" + nome + "}." : "Magia removida de {" + nome + "}.", true);
        return 1;
    }

    private static int verMago(CommandSourceStack fonte, ServerPlayer jogador) {
        boolean tem = jogador.getPersistentData().getBoolean(MAGO);
        Msg.ok(fonte, "{" + jogador.getName().getString() + "} " + (tem ? "tem magia." : "nao tem magia."), false);
        return tem ? 1 : 0;
    }

    /** Jogadores online com magia (quem esta offline nao aparece). */
    private static int listarMagos(CommandSourceStack fonte) {
        java.util.List<String> nomes = new java.util.ArrayList<>();
        for (ServerPlayer p : fonte.getServer().getPlayerList().getPlayers()) {
            if (p.getPersistentData().getBoolean(MAGO)) {
                nomes.add(p.getName().getString());
            }
        }
        Msg.ok(fonte, nomes.isEmpty() ? "Nenhum jogador online tem magia."
                : "Com magia (online): {" + String.join(", ", nomes) + "}.", false);
        return nomes.size();
    }
}
