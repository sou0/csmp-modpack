package br.csmp.core.cartas;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.comando.Msg;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * As cartas escritas nas mesas: ficam guardadas no mundo (quem nao estava online le depois) e aparecem para os
 * operadores. /csmp cartas lista, ler e apagar.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Cartas extends SavedData {
    private static final String ARQUIVO = "csmp_cartas";
    private static final int GUARDADAS = 200;
    private static final long ESPERA_MS = 30_000L;
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private static final Map<UUID, Long> ULTIMA = new ConcurrentHashMap<>();

    private static final class Carta {
        int numero;
        String autor;
        String quando;
        String texto;
        boolean lida;
    }

    private final List<Carta> cartas = new ArrayList<>();
    private int proximo = 1;

    private static Cartas de(MinecraftServer servidor) {
        return servidor.overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(Cartas::new, Cartas::carregar), ARQUIVO);
    }

    private static Cartas carregar(CompoundTag dados, HolderLookup.Provider registros) {
        Cartas c = new Cartas();
        c.proximo = Math.max(1, dados.getInt("Proximo"));
        for (Tag t : dados.getList("Cartas", Tag.TAG_COMPOUND)) {
            CompoundTag item = (CompoundTag) t;
            Carta carta = new Carta();
            carta.numero = item.getInt("Numero");
            carta.autor = item.getString("Autor");
            carta.quando = item.getString("Quando");
            carta.texto = item.getString("Texto");
            carta.lida = item.getBoolean("Lida");
            c.cartas.add(carta);
        }
        return c;
    }

    @Override
    public CompoundTag save(CompoundTag dados, HolderLookup.Provider registros) {
        ListTag lista = new ListTag();
        for (Carta carta : cartas) {
            CompoundTag item = new CompoundTag();
            item.putInt("Numero", carta.numero);
            item.putString("Autor", carta.autor);
            item.putString("Quando", carta.quando);
            item.putString("Texto", carta.texto);
            item.putBoolean("Lida", carta.lida);
            lista.add(item);
        }
        dados.put("Cartas", lista);
        dados.putInt("Proximo", proximo);
        return dados;
    }

    // ------------------------------------------------------------------ chegada

    static void receber(ServerPlayer jogador, int mao, BlockPos mesa, String bruto) {
        boolean portatil = mao == 0 || mao == 1;
        ItemStack folha = portatil
                ? jogador.getItemInHand(mao == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND) : ItemStack.EMPTY;
        ServerLevel nivel = jogador.serverLevel();
        // sem codigos de cor nem linhas vazias sobrando
        String texto = bruto.replace("§", "").replace("\r", "").strip();
        String motivo = "";
        long agora = System.currentTimeMillis();
        Long antes = ULTIMA.get(jogador.getUUID());
        if (texto.isEmpty()) {
            motivo = "A folha esta em branco.";
        } else if (texto.length() > CartaPayloads.MAXIMO) {
            motivo = "A carta esta longa demais.";
        } else if (portatil && (!folha.is(CsmpRegistro.CARTA_PORTATIL.get()) || !jogador.isAlive() || jogador.isSpectator())) {
            motivo = "A carta não está mais na sua mão.";
        } else if (!portatil && (!nivel.isLoaded(mesa) || !nivel.getBlockState(mesa).is(CsmpRegistro.MESA_DAS_CARTAS.get())
                || jogador.distanceToSqr(mesa.getCenter()) > 64.0)) {
            motivo = "Você se afastou do livro.";
        } else if (antes != null && agora - antes < ESPERA_MS) {
            motivo = "Espere " + ((ESPERA_MS - (agora - antes)) / 1000 + 1) + " s para enviar outra.";
        }
        PacketDistributor.sendToPlayer(jogador, new CartaPayloads.Resposta(motivo));
        if (!motivo.isEmpty()) return;
        ULTIMA.put(jogador.getUUID(), agora);

        Cartas guardadas = de(jogador.server);
        Carta carta = new Carta();
        carta.numero = guardadas.proximo++;
        carta.autor = jogador.getGameProfile().getName();
        carta.quando = LocalDateTime.now(ZoneId.of("America/Sao_Paulo")).format(HORA);
        carta.texto = texto;
        guardadas.cartas.add(carta);
        while (guardadas.cartas.size() > GUARDADAS) guardadas.cartas.remove(0);
        guardadas.setDirty();
        com.mojang.logging.LogUtils.getLogger().info("Carta #{} de {}: {}", carta.numero, carta.autor, texto.replace('\n', ' '));

        if (portatil) {
            folha.consume(1, jogador);
            queimar(nivel, jogador);
        } else {
            soltarDoLivro(nivel, mesa);
        }
        avisarOperadores(jogador.server, carta);
    }

    /** A carta portatil pega fogo na mao de quem enviou: chama curta, brasas e cinza subindo. */
    private static void queimar(ServerLevel nivel, ServerPlayer jogador) {
        Vec3 frente = Vec3.directionFromRotation(0, jogador.getYRot());
        double x = jogador.getX() + frente.x * 0.6;
        double y = jogador.getY() + jogador.getBbHeight() * 0.7;
        double z = jogador.getZ() + frente.z * 0.6;
        nivel.sendParticles(ParticleTypes.SMALL_FLAME, x, y, z, 18, 0.12, 0.16, 0.12, 0.01);
        nivel.sendParticles(ParticleTypes.WHITE_ASH, x, y + 0.3, z, 24, 0.2, 0.3, 0.2, 0.02);
        nivel.sendParticles(ParticleTypes.SMOKE, x, y + 0.2, z, 10, 0.1, 0.2, 0.1, 0.02);
        nivel.playSound(null, x, y, z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.5F, 1.5F);
        nivel.playSound(null, x, y, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.25F, 1.8F);
    }

    /** A folha sai do livro. */
    private static void soltarDoLivro(ServerLevel nivel, BlockPos mesa) {
        double x = mesa.getX() + 0.5;
        double z = mesa.getZ() + 0.5;
        nivel.sendParticles(ParticleTypes.ENCHANT, x, mesa.getY() + 2.2, z, 60, 0.3, 0.5, 0.3, 0.8);
        nivel.sendParticles(ParticleTypes.END_ROD, x, mesa.getY() + 1.4, z, 24, 0.12, 0.35, 0.12, 0.05);
        nivel.playSound(null, mesa, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1.0F, 1.3F);
    }

    private static void avisarOperadores(MinecraftServer servidor, Carta carta) {
        for (ServerPlayer op : servidor.getPlayerList().getPlayers()) {
            if (!op.hasPermissions(2)) continue;
            op.sendSystemMessage(aviso(carta));
            op.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 1.0F);
            op.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.4F);
        }
    }

    private static Component aviso(Carta carta) {
        String previa = carta.texto.replace('\n', ' ');
        if (previa.length() > 40) previa = previa.substring(0, 40) + "...";
        return Msg.linha("Carta {#" + carta.numero + "} de {" + carta.autor + "}: " + previa.replace("{", "(").replace("}", ")") + " ")
                .append(botao("[abrir]", "/csmp cartas ler " + carta.numero, "Ler a carta inteira", 0xE8B04B));
    }

    private static Component botao(String texto, String comando, String dica, int cor) {
        return Component.literal(texto).withStyle(s -> s.withColor(cor)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, comando))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(dica))));
    }

    @SubscribeEvent
    public static void aoEntrar(PlayerEvent.PlayerLoggedInEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer op) || !op.hasPermissions(2)) return;
        long novas = de(op.server).cartas.stream().filter(c -> !c.lida).count();
        if (novas > 0) {
            op.sendSystemMessage(Msg.linha("Cartas não lidas: {" + novas + "}. ")
                    .append(botao("[ver]", "/csmp cartas lista", "Listar as cartas", 0xE8B04B)));
        }
    }

    // ------------------------------------------------------------------ comandos

    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("cartas")
                .executes(ctx -> listar(ctx.getSource()))
                .then(Commands.literal("lista").executes(ctx -> listar(ctx.getSource())))
                .then(Commands.literal("ler").then(Commands.argument("numero", IntegerArgumentType.integer(1))
                        .executes(ctx -> ler(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "numero")))))
                .then(Commands.literal("apagar").then(Commands.argument("numero", IntegerArgumentType.integer(1))
                        .executes(ctx -> apagar(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "numero")))))
                .then(Commands.literal("mesa").executes(ctx -> dar(ctx.getSource(), CsmpRegistro.ITEM_MESA_DAS_CARTAS.get(), 1)))
                .then(Commands.literal("folha").executes(ctx -> dar(ctx.getSource(), CsmpRegistro.CARTA_PORTATIL.get(), 1))
                        .then(Commands.argument("quantidade", IntegerArgumentType.integer(1, 16))
                                .executes(ctx -> dar(ctx.getSource(), CsmpRegistro.CARTA_PORTATIL.get(),
                                        IntegerArgumentType.getInteger(ctx, "quantidade")))));
    }

    private static int listar(CommandSourceStack fonte) {
        List<Carta> todas = de(fonte.getServer()).cartas;
        if (todas.isEmpty()) {
            Msg.ok(fonte, "Nenhuma carta guardada.", false);
            return 0;
        }
        Msg.ok(fonte, "Cartas guardadas: {" + todas.size() + "} (as 10 mais novas):", false);
        for (int i = todas.size() - 1; i >= Math.max(0, todas.size() - 10); i--) {
            Carta c = todas.get(i);
            fonte.sendSuccess(() -> Component.literal("  #" + c.numero + " " + c.autor + " - " + c.quando + " ")
                    .withStyle(c.lida ? ChatFormatting.GRAY : ChatFormatting.WHITE)
                    .append(botao("[abrir]", "/csmp cartas ler " + c.numero, "Ler", 0xE8B04B))
                    .append(" ")
                    .append(botao("[apagar]", "/csmp cartas apagar " + c.numero, "Apagar esta carta", 0xF26B6B)), false);
        }
        return todas.size();
    }

    private static Carta achar(Cartas cartas, int numero) {
        return cartas.cartas.stream().filter(c -> c.numero == numero).findFirst().orElse(null);
    }

    private static int ler(CommandSourceStack fonte, int numero) throws CommandSyntaxException {
        Cartas cartas = de(fonte.getServer());
        Carta c = achar(cartas, numero);
        if (c == null) {
            Msg.erro(fonte, "Não existe a carta #" + numero + ".");
            return 0;
        }
        c.lida = true;
        cartas.setDirty();
        PacketDistributor.sendToPlayer(fonte.getPlayerOrException(), new CartaPayloads.Ler(c.autor, c.quando, c.texto));
        return 1;
    }

    private static int apagar(CommandSourceStack fonte, int numero) {
        Cartas cartas = de(fonte.getServer());
        if (!cartas.cartas.removeIf(c -> c.numero == numero)) {
            Msg.erro(fonte, "Não existe a carta #" + numero + ".");
            return 0;
        }
        cartas.setDirty();
        Msg.ok(fonte, "Carta {#" + numero + "} apagada.", false);
        return 1;
    }

    private static int dar(CommandSourceStack fonte, Item item, int quantidade) throws CommandSyntaxException {
        ServerPlayer jogador = fonte.getPlayerOrException();
        ItemStack pilha = new ItemStack(item, quantidade);
        Component nome = pilha.getHoverName();
        if (!jogador.getInventory().add(pilha)) jogador.drop(pilha, false);
        Msg.ok(fonte, "Você recebeu {" + quantidade + "x " + nome.getString() + "}.", false);
        return 1;
    }
}
