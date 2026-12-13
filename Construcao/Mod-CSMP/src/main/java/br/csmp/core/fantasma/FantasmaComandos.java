package br.csmp.core.fantasma;

import br.csmp.core.CsmpMod;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /vanish mostrar, ocultar, lista e interagir (o /vanish em si continua sendo o do Vanishmod). */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class FantasmaComandos {
    private FantasmaComandos() {}

    @SubscribeEvent
    public static void registrar(RegisterCommandsEvent evento) {
        if (!ModList.get().isLoaded("vmod")) {
            return;
        }
        evento.getDispatcher().register(comandos("vanish"));
        evento.getDispatcher().register(comandos("v"));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> comandos(String nome) {
        return Commands.literal(nome).requires(f -> f.hasPermission(2))
                .then(Commands.literal("mostrar")
                        .then(Commands.argument("jogadores", GameProfileArgument.gameProfile())
                                .executes(c -> mostrar(c.getSource(),
                                        GameProfileArgument.getGameProfiles(c, "jogadores")))))
                .then(Commands.literal("ocultar")
                        .then(Commands.argument("nick", StringArgumentType.word())
                                .suggests((c, s) -> SharedSuggestionProvider.suggest(
                                        Fantasma.nomesNaLista(c.getSource().getPlayerOrException()), s))
                                .executes(c -> ocultar(c.getSource(), StringArgumentType.getString(c, "nick")))))
                .then(Commands.literal("lista").executes(c -> lista(c.getSource())))
                .then(Commands.literal("interagir").executes(c -> interagir(c.getSource())));
    }

    private static int mostrar(CommandSourceStack fonte, java.util.Collection<com.mojang.authlib.GameProfile> quem)
            throws CommandSyntaxException {
        ServerPlayer j = fonte.getPlayerOrException();
        int mudaram = Fantasma.mostrar(j, quem, true);
        responder(j, mudaram == 0 ? "Nada mudou." : "Agora te enxergam no vanish: " + nomes(j));
        return mudaram;
    }

    private static int ocultar(CommandSourceStack fonte, String nick) throws CommandSyntaxException {
        ServerPlayer j = fonte.getPlayerOrException();
        int mudaram = Fantasma.ocultarNome(j, nick);
        responder(j, mudaram == 0 ? nick + " não estava na lista." : nick + " não te enxerga mais no vanish.");
        return mudaram;
    }

    private static int lista(CommandSourceStack fonte) throws CommandSyntaxException {
        ServerPlayer j = fonte.getPlayerOrException();
        List<String> na = Fantasma.nomesNaLista(j);
        String modo = Fantasma.interagindo(j) ? "modo interagir" : Fantasma.vanished(j) ? "vanish total" : "sem vanish";
        responder(j, "Você está em " + modo + ". " + (na.isEmpty() ? "Ninguém na lista de quem te enxerga."
                : "Te enxergam no vanish: " + String.join(", ", na)));
        return na.size();
    }

    private static int interagir(CommandSourceStack fonte) throws CommandSyntaxException {
        ServerPlayer j = fonte.getPlayerOrException();
        boolean ligou = Fantasma.alternarInteragir(j);
        responder(j, ligou ? "Modo interagir: ninguém te vê, mas te ouvem (voz, instrumento, chat e sons)."
                : "Vanish total: ninguém te vê nem te ouve. /vanish para aparecer.");
        return ligou ? 1 : 0;
    }

    private static String nomes(ServerPlayer j) {
        return String.join(", ", Fantasma.nomesNaLista(j));
    }

    private static void responder(ServerPlayer j, String texto) {
        j.sendSystemMessage(Component.literal("[Vanish] ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(texto).withStyle(ChatFormatting.WHITE)));
    }
}
