package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Command blocks so para quem um admin liberar (o "dono"):
 *  - dono: tem sempre um, e so um (o que estiver dentro do cajado conta). Nao joga, nao guarda em bau, bancada,
 *    quadro ou pote, e na morte o dele some do corpo e outro aparece ao renascer. Ninguem mais fica com ele.
 *  - OP e criativo sem permissao: nada muda (podem ter quantos quiserem).
 *  - o resto: nao pega do chao e, se um entrar no inventario, ele some.
 * Command block solto no chao so existe se um OP jogar. Para usar com o Command Block Staff, libere tambem o cajado
 * (/csmp permissao cajado liberar).
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class CommandBlockRestricao {
    public static final String LIBERADO = "csmp_cb_liberado";
    private static final String ULTIMO_AVISO = "csmp_cb_aviso";
    private static final Set<String> BLOCOS = Set.of("minecraft:command_block", "minecraft:chain_command_block",
            "minecraft:repeating_command_block", "minecraft:command_block_minecart");

    private CommandBlockRestricao() {}

    public static boolean liberado(net.minecraft.world.entity.player.Player jogador) {
        return jogador.getPersistentData().getBoolean(LIBERADO);
    }

    private static boolean commandBlock(ItemStack item) {
        return !item.isEmpty() && BLOCOS.contains(BuiltInRegistries.ITEM.getKey(item.getItem()).toString());
    }

    /** Um item (cajado) que guarda um command block dentro. */
    private static boolean temDentro(ItemStack item) {
        return !item.isEmpty() && !commandBlock(item) && !item.getComponentsPatch().isEmpty()
                && item.getComponentsPatch().toString().contains("command_block");
    }

    /** O dono jogando de verdade: e a ele que vale o "um e so um". */
    private static boolean dono(ServerPlayer jogador) {
        return liberado(jogador) && !jogador.isCreative() && !jogador.isSpectator();
    }

    /** Admin sem ser dono: pode ter o que quiser. */
    private static boolean admin(net.minecraft.world.entity.player.Player jogador) {
        return !liberado(jogador) && (jogador.hasPermissions(2) || jogador.isCreative() || jogador.isSpectator());
    }

    private static void avisar(ServerPlayer jogador, String texto) {
        long agora = jogador.level().getGameTime();
        if (agora - jogador.getPersistentData().getLong(ULTIMO_AVISO) > 60L) {
            jogador.getPersistentData().putLong(ULTIMO_AVISO, agora);
            jogador.displayClientMessage(Component.literal(texto).withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), true);
        }
    }

    @SubscribeEvent
    public static void aoTick(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador) || !jogador.isAlive() || admin(jogador)) {
            return;
        }
        boolean dono = dono(jogador);
        if (dono) {
            tirarDeFora(jogador); // a cada tick: o que ele tentar guardar some antes de outro pegar
        }
        if (liberado(jogador) && !dono) {
            return; // dono no criativo: admin testando
        }
        if (jogador.tickCount % 5 != 0) {
            return;
        }
        Guardados.limparPorDentro(jogador, CommandBlockRestricao::commandBlock);
        Inventory inv = jogador.getInventory();
        List<ItemStack> soltos = new ArrayList<>();
        boolean noCajado = false;
        for (int i = 0; i <= inv.getContainerSize(); i++) {
            ItemStack item = i < inv.getContainerSize() ? inv.getItem(i) : jogador.containerMenu.getCarried();
            if (commandBlock(item)) {
                soltos.add(item);
            } else if (temDentro(item)) {
                noCajado = true;
            }
        }
        if (!dono) {
            if (!soltos.isEmpty()) {
                soltos.forEach(s -> s.setCount(0));
                avisar(jogador, "O bloco se apaga nas suas maos. Ele nao e seu.");
            }
            return;
        }
        // dono: fica um solto (nenhum, se o cajado ja guarda o dele)
        boolean sobrou = false;
        for (int i = 0; i < soltos.size(); i++) {
            ItemStack s = soltos.get(i);
            if (noCajado || i > 0) {
                s.setCount(0);
                sobrou = true;
            } else if (s.getCount() > 1) {
                s.setCount(1);
                sobrou = true;
            }
        }
        if (sobrou) {
            avisar(jogador, "So existe um. Os outros se apagaram.");
        }
        if (soltos.isEmpty() && !noCajado && inv.add(new ItemStack(Items.COMMAND_BLOCK))) {
            avisar(jogador, "O command block volta para voce.");
        }
    }

    /** Bau, bancada, mochila, fornalha...: nos espacos que nao sao o inventario dele, o command block some. */
    private static void tirarDeFora(ServerPlayer jogador) {
        for (Slot slot : jogador.containerMenu.slots) {
            if (slot.container != jogador.getInventory() && commandBlock(slot.getItem())) {
                slot.set(ItemStack.EMPTY);
                slot.setChanged();
            }
        }
    }

    @SubscribeEvent
    public static void aoFechar(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close evento) {
        if (evento.getEntity() instanceof ServerPlayer jogador && dono(jogador)) {
            for (Slot slot : evento.getContainer().slots) {
                if (slot.container != jogador.getInventory() && commandBlock(slot.getItem())) {
                    slot.set(ItemStack.EMPTY);
                    slot.setChanged();
                }
            }
        }
    }

    @SubscribeEvent
    public static void aoPegar(ItemEntityPickupEvent.Pre evento) {
        if (evento.getPlayer() instanceof ServerPlayer jogador && !admin(jogador)
                && commandBlock(evento.getItemEntity().getItem())) {
            evento.setCanPickup(TriState.FALSE);
        }
    }

    /** Jogar (Q, ou fechar o inventario com ele no mouse): nao sai; o tick devolve um. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoJogar(ItemTossEvent evento) {
        if (evento.getPlayer() instanceof ServerPlayer jogador && !admin(jogador)
                && commandBlock(evento.getEntity().getItem())) {
            evento.setCanceled(true);
            if (liberado(jogador)) {
                avisar(jogador, "O command block se recusa a sair das suas maos.");
            }
        }
    }

    /** Qualquer command block solto no mundo (morte, sobra de antes) some, a nao ser que um OP tenha jogado. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void aoAparecer(EntityJoinLevelEvent evento) {
        if (evento.getLevel().isClientSide() || !(evento.getEntity() instanceof ItemEntity item)
                || !commandBlock(item.getItem())) {
            return;
        }
        Entity quem = item.getOwner();
        if (quem instanceof ServerPlayer jogador && admin(jogador)) {
            return;
        }
        evento.setCanceled(true);
    }

    /** Na morte, o do dono sai do inventario antes de cair; outro aparece quando ele renasce. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void aoMorrer(LivingDeathEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador) || admin(jogador)) {
            return;
        }
        Inventory inv = jogador.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (commandBlock(inv.getItem(i))) {
                inv.setItem(i, ItemStack.EMPTY);
            }
        }
        if (commandBlock(jogador.containerMenu.getCarried())) {
            jogador.containerMenu.setCarried(ItemStack.EMPTY);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoCair(LivingDropsEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer jogador && !admin(jogador)) {
            evento.getDrops().removeIf(e -> commandBlock(e.getItem()));
        }
    }

    /** Quadro, armadura, mob: nao da para por o command block na mao de ninguem. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoClicarEntidade(PlayerInteractEvent.EntityInteract evento) {
        if (commandBlock(evento.getItemStack()) && !admin(evento.getEntity())) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoClicarEmParte(PlayerInteractEvent.EntityInteractSpecific evento) {
        if (commandBlock(evento.getItemStack()) && !admin(evento.getEntity())) {
            evento.setCanceled(true);
        }
    }

    /** Potes e depositos que recebem item no clique, sem abrir tela. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoClicarBloco(PlayerInteractEvent.RightClickBlock evento) {
        if (!commandBlock(evento.getItemStack()) || admin(evento.getEntity())) {
            return;
        }
        BlockEntity alvo = evento.getLevel().getBlockEntity(evento.getPos());
        if (alvo != null && !(alvo instanceof MenuProvider)) {
            evento.setUseBlock(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void aoClonar(PlayerEvent.Clone evento) {
        CompoundTag velho = evento.getOriginal().getPersistentData();
        if (velho.contains(LIBERADO)) {
            evento.getEntity().getPersistentData().put(LIBERADO, velho.get(LIBERADO).copy());
        }
    }

    // ------------------------------------------------------------------ /csmp permissao commandblock

    public static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("commandblock")
                .then(Commands.literal("liberar").then(Commands.argument("jogadores", EntityArgument.players())
                        .executes(ctx -> mudar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), true))))
                .then(Commands.literal("bloquear").then(Commands.argument("jogadores", EntityArgument.players())
                        .executes(ctx -> mudar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"), false))));
    }

    private static int mudar(CommandSourceStack fonte, java.util.Collection<ServerPlayer> jogadores, boolean liberar) {
        java.util.List<String> nomes = new java.util.ArrayList<>();
        for (ServerPlayer jogador : jogadores) {
            jogador.getPersistentData().putBoolean(LIBERADO, liberar);
            nomes.add(jogador.getName().getString());
        }
        String quem = String.join(", ", nomes);
        br.csmp.core.comando.Msg.ok(fonte, liberar
                ? "Command block liberado para {" + quem + "}. Sempre vai ter um, e so um, no inventario."
                : "Command blocks bloqueados para {" + quem + "}. Os que tiver somem (OP continua podendo ter).", true);
        return jogadores.size();
    }
}
