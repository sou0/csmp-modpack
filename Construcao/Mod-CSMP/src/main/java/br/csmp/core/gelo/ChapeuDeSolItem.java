package br.csmp.core.gelo;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** Chapeu de palha que vai na cabeca. Com ele o sol deixa de pesar sobre o Homem de Gelo. */
public class ChapeuDeSolItem extends Item implements Equipable {
    public ChapeuDeSolItem(Properties propriedades) {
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

    @Override
    public void appendHoverText(ItemStack pilha, TooltipContext contexto, List<Component> linhas, TooltipFlag flag) {
        linhas.add(Component.literal("Palha trançada e uma fita de gelo.").withStyle(ChatFormatting.GRAY));
        linhas.add(Component.literal("Protege o Homem de Gelo do sol e do ar quente; o fogo machuca pela metade.").withStyle(ChatFormatting.AQUA));
    }
}
