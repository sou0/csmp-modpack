package br.csmp.core.bau;

import br.csmp.core.CsmpRegistro;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * O menu do Bau de Sculk: em "montagem" (o administrador escolhendo os itens, com o botao Concluir) ou aberto num
 * bau que ja existe.
 */
public class BauSculkMenu extends AbstractContainerMenu {
    public static final int TAMANHO = 27;

    final Container itens;
    private final boolean montando;
    private final boolean pureza;

    /** Cliente: recebe so o modo e de quem e o bau. */
    public BauSculkMenu(int id, Inventory inventario, boolean montando, boolean pureza) {
        this(id, inventario, new SimpleContainer(TAMANHO), montando, pureza);
    }

    /** Servidor, montando um bau novo. */
    BauSculkMenu(int id, Inventory inventario, boolean pureza) {
        this(id, inventario, new SimpleContainer(TAMANHO), true, pureza);
    }

    /** Servidor, abrindo um bau que ja existe. */
    BauSculkMenu(int id, Inventory inventario, Container bau, boolean pureza) {
        this(id, inventario, bau, false, pureza);
    }

    private BauSculkMenu(int id, Inventory inventario, Container itens, boolean montando, boolean pureza) {
        super(CsmpRegistro.MENU_BAU_SCULK.get(), id);
        this.itens = itens;
        this.montando = montando;
        this.pureza = pureza;
        itens.startOpen(inventario.player);
        for (int linha = 0; linha < 3; linha++) {
            for (int coluna = 0; coluna < 9; coluna++) {
                addSlot(new Slot(itens, coluna + linha * 9, 8 + coluna * 18, 20 + linha * 18));
            }
        }
        for (int linha = 0; linha < 3; linha++) {
            for (int coluna = 0; coluna < 9; coluna++) {
                addSlot(new Slot(inventario, coluna + linha * 9 + 9, 8 + coluna * 18, 100 + linha * 18));
            }
        }
        for (int coluna = 0; coluna < 9; coluna++) {
            addSlot(new Slot(inventario, coluna, 8 + coluna * 18, 158));
        }
    }

    public boolean pureza() {
        return pureza;
    }

    public boolean montando() {
        return montando;
    }

    @Override
    public boolean clickMenuButton(Player jogador, int botao) {
        if (botao != 0 || !montando || !(jogador instanceof ServerPlayer servidor)) return false;
        if (BauSculk.concluir(servidor, this)) {
            servidor.closeContainer();
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player jogador, int indice) {
        Slot slot = slots.get(indice);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack pilha = slot.getItem();
        ItemStack antes = pilha.copy();
        boolean moveu = indice < TAMANHO
                ? moveItemStackTo(pilha, TAMANHO, slots.size(), true)
                : moveItemStackTo(pilha, 0, TAMANHO, false);
        if (!moveu) return ItemStack.EMPTY;
        if (pilha.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return antes;
    }

    @Override
    public boolean stillValid(Player jogador) {
        return itens.stillValid(jogador);
    }

    @Override
    public void removed(Player jogador) {
        super.removed(jogador);
        // fechou sem concluir: tudo volta para o inventario dele
        if (montando && !jogador.level().isClientSide) {
            clearContainer(jogador, itens);
        }
        itens.stopOpen(jogador);
    }
}
