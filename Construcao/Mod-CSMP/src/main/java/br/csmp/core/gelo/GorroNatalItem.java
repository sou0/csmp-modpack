package br.csmp.core.gelo;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Gorro de Natal: um enfeite que vai na cabeca, sem protecao nem efeito. */
public class GorroNatalItem extends Item implements Equipable {
    public GorroNatalItem(Properties propriedades) {
        super(propriedades);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level nivel, Player jogador, InteractionHand mao) {
        return swapWithEquipmentSlot(this, nivel, jogador, mao);
    }
}
