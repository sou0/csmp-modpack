package br.csmp.core.bau;

import br.csmp.core.CsmpMod;
import br.csmp.core.comando.Msg;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * O Bau de Oferendas: o bau do Caos ao contrario. Ele chega do mesmo jeito (/csmp bau criar oferenda, ou
 * oferenda pureza), mas fica sempre vazio: o jogador abre, poe o que quer oferecer e, ao fechar, os itens somem
 * para os Guardioes. A staff ve tudo com /csmp bau oferendas e o historico com /csmp bau oferendas quem.
 * O bau fica ate um administrador o quebrar no criativo.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Oferendas {
    private static final String ARQUIVO = "csmp_oferendas";
    private static final int HISTORICO = 200;
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    private static final String COMO = "Para pôr um baú: olhe para o chão e use {/csmp bau oferendas criar caos} ou "
            + "{/csmp bau oferendas criar pureza}. O jogador abre, põe os itens e fecha.";

    private Oferendas() {}

    // ------------------------------------------------------------------ o que ja foi oferecido

    private static final class Dados extends SavedData {
        final List<ItemStack> itens = new ArrayList<>();
        final List<String> quem = new ArrayList<>();

        static Dados ler(CompoundTag tag, HolderLookup.Provider registros) {
            Dados d = new Dados();
            for (Tag t : tag.getList("itens", Tag.TAG_COMPOUND)) {
                ItemStack.parse(registros, t).ifPresent(d.itens::add);
            }
            for (Tag t : tag.getList("quem", Tag.TAG_STRING)) {
                d.quem.add(t.getAsString());
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
            ListTag lista = new ListTag();
            for (ItemStack pilha : itens) {
                if (!pilha.isEmpty()) lista.add(pilha.save(registros));
            }
            tag.put("itens", lista);
            ListTag nomes = new ListTag();
            quem.forEach(s -> nomes.add(StringTag.valueOf(s)));
            tag.put("quem", nomes);
            return tag;
        }
    }

    private static Dados dados(MinecraftServer servidor) {
        return servidor.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Dados::new, Dados::ler), ARQUIVO);
    }

    // ------------------------------------------------------------------ o bau, para os jogadores

    /** O que o jogador poe no bau; ao fechar, vai tudo para os Guardioes. */
    private static final class Deposito extends SimpleContainer {
        private final BlockPos pos;
        private final boolean pureza;
        private boolean entregue;

        Deposito(BlockPos pos, boolean pureza) {
            super(27);
            this.pos = pos;
            this.pureza = pureza;
        }

        @Override
        public boolean stillValid(Player jogador) {
            return jogador.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0
                    && jogador.level().getBlockEntity(pos) instanceof BauSculkBE;
        }

        @Override
        public void stopOpen(Player jogador) {
            super.stopOpen(jogador);
            if (entregue || !(jogador instanceof ServerPlayer j)) return;
            entregue = true;
            entregar(j, this, pos, pureza);
        }
    }

    static void abrirDeposito(ServerPlayer jogador, BlockPos pos, boolean pureza) {
        jogador.serverLevel().playSound(null, pos, SoundEvents.ENDER_CHEST_OPEN, SoundSource.BLOCKS, 0.6F, pureza ? 1.4F : 0.75F);
        Deposito deposito = new Deposito(pos, pureza);
        jogador.openMenu(new SimpleMenuProvider((id, inventario, p) -> ChestMenu.threeRows(id, inventario, deposito),
                Component.literal("Ofereça e feche o baú")));
    }

    private static void entregar(ServerPlayer jogador, SimpleContainer deposito, BlockPos pos, boolean pureza) {
        List<ItemStack> dados = new ArrayList<>();
        int total = 0;
        for (int i = 0; i < deposito.getContainerSize(); i++) {
            ItemStack pilha = deposito.removeItemNoUpdate(i);
            if (!pilha.isEmpty()) {
                dados.add(pilha);
                total += pilha.getCount();
            }
        }
        ServerLevel nivel = jogador.serverLevel();
        nivel.playSound(null, pos, SoundEvents.ENDER_CHEST_CLOSE, SoundSource.BLOCKS, 0.6F, pureza ? 1.4F : 0.75F);
        if (dados.isEmpty()) return;

        Dados d = dados(jogador.server);
        d.itens.addAll(dados);
        StringBuilder lista = new StringBuilder();
        for (ItemStack pilha : dados) {
            if (lista.length() > 0) lista.append(", ");
            lista.append(pilha.getCount()).append("x ").append(pilha.getHoverName().getString());
        }
        String lado = pureza ? "Pureza" : "Caos";
        d.quem.add(LocalDateTime.now().format(HORA) + " [" + lado + "] " + jogador.getGameProfile().getName() + ": " + lista);
        while (d.quem.size() > HISTORICO) d.quem.remove(0);
        d.setDirty();

        double x = pos.getX() + 0.5, y = pos.getY() + 0.9, z = pos.getZ() + 0.5;
        if (pureza) {
            nivel.sendParticles(ParticleTypes.END_ROD, x, y, z, 20, 0.3, 0.4, 0.3, 0.06);
            nivel.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.2F, 1.2F);
        } else {
            nivel.sendParticles(ParticleTypes.SCULK_SOUL, x, y, z, 12, 0.3, 0.3, 0.3, 0.04);
            nivel.playSound(null, pos, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 1.2F, 0.8F);
        }
        jogador.displayClientMessage(Component.literal(pureza ? "A Pureza recebeu a sua oferenda." : "O sculk aceitou a sua oferenda.")
                .withStyle(pureza ? ChatFormatting.GOLD : ChatFormatting.DARK_AQUA), true);
        Component aviso = Component.literal("[Oferenda: " + lado + "] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(jogador.getGameProfile().getName() + " deixou " + total
                        + (total == 1 ? " item" : " itens") + ". /csmp bau oferendas").withStyle(ChatFormatting.GRAY));
        for (ServerPlayer adm : jogador.server.getPlayerList().getPlayers()) {
            if (adm.hasPermissions(2)) adm.sendSystemMessage(aviso);
        }
    }

    // ------------------------------------------------------------------ o que chegou, para a staff

    /** Ate 54 oferendas de cada vez; o que a staff nao tirar volta para a frente da fila ao fechar. */
    private static final class Vitrine extends SimpleContainer {
        private boolean devolvido;

        Vitrine() {
            super(54);
        }

        @Override
        public void stopOpen(Player jogador) {
            super.stopOpen(jogador);
            if (devolvido || jogador.getServer() == null) return;
            devolvido = true;
            List<ItemStack> sobra = new ArrayList<>();
            for (int i = 0; i < getContainerSize(); i++) {
                ItemStack pilha = removeItemNoUpdate(i);
                if (!pilha.isEmpty()) sobra.add(pilha);
            }
            Dados d = dados(jogador.getServer());
            d.itens.addAll(0, sobra);
            d.setDirty();
        }
    }

    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("oferendas")
                .executes(ctx -> ver(ctx.getSource()))
                .then(Commands.literal("criar")
                        .then(Commands.literal("caos").executes(ctx -> BauSculk.criarOferenda(ctx.getSource(), false)))
                        .then(Commands.literal("pureza").executes(ctx -> BauSculk.criarOferenda(ctx.getSource(), true))))
                .then(Commands.literal("quem").executes(ctx -> quem(ctx.getSource())));
    }

    private static int ver(CommandSourceStack fonte) throws CommandSyntaxException {
        ServerPlayer jogador = fonte.getPlayerOrException();
        Dados d = dados(fonte.getServer());
        if (d.itens.isEmpty()) {
            Msg.ok(fonte, "Nenhuma oferenda guardada. " + COMO, false);
            return 0;
        }
        int resto = Math.max(0, d.itens.size() - 54);
        Vitrine vitrine = new Vitrine();
        for (int i = 0; i < 54 && !d.itens.isEmpty(); i++) {
            vitrine.setItem(i, d.itens.remove(0));
        }
        d.setDirty();
        jogador.openMenu(new SimpleMenuProvider((id, inventario, p) -> ChestMenu.sixRows(id, inventario, vitrine),
                Component.literal("Oferendas" + (resto > 0 ? " (+" + resto + " na fila)" : ""))));
        return 1;
    }

    private static int quem(CommandSourceStack fonte) {
        Dados d = dados(fonte.getServer());
        if (d.quem.isEmpty()) {
            Msg.ok(fonte, "Ninguém deixou oferendas ainda. " + COMO, false);
            return 0;
        }
        int de = Math.max(0, d.quem.size() - 15);
        fonte.sendSuccess(() -> Component.literal("Últimas oferendas:").withStyle(ChatFormatting.GOLD), false);
        for (int i = de; i < d.quem.size(); i++) {
            String linha = d.quem.get(i);
            fonte.sendSuccess(() -> Component.literal(" " + linha).withStyle(ChatFormatting.GRAY), false);
        }
        return 1;
    }

    /** Quem sai com o bau aberto: o jogo nao fecha o menu sozinho, entao fechamos aqui (entrega ou devolve). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer j && j.containerMenu instanceof ChestMenu menu
                && (menu.getContainer() instanceof Deposito || menu.getContainer() instanceof Vitrine)) {
            j.doCloseContainer();
        }
    }
}
