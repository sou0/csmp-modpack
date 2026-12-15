package br.csmp.core.mundo;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

/** Tira um item proibido de dentro de trouxas e caixas de shulker que o jogador carrega. */
final class Guardados {
    private Guardados() {}

    static void limparPorDentro(ServerPlayer jogador, Predicate<ItemStack> proibido) {
        Inventory inv = jogador.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            limpar(inv.getItem(i), proibido);
        }
        limpar(jogador.containerMenu.getCarried(), proibido);
    }

    private static void limpar(ItemStack item, Predicate<ItemStack> proibido) {
        if (item.isEmpty()) {
            return;
        }
        BundleContents trouxa = item.get(DataComponents.BUNDLE_CONTENTS);
        if (trouxa != null) {
            List<ItemStack> ficam = new ArrayList<>();
            boolean tirou = false;
            for (ItemStack dentro : trouxa.items()) {
                if (proibido.test(dentro)) {
                    tirou = true;
                } else {
                    ficam.add(dentro.copy());
                }
            }
            if (tirou) {
                item.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(ficam));
            }
        }
        ItemContainerContents caixa = item.get(DataComponents.CONTAINER);
        if (caixa != null && caixa.stream().anyMatch(proibido)) {
            item.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(
                    caixa.stream().map(s -> proibido.test(s) ? ItemStack.EMPTY : s).toList()));
        }
    }
}
