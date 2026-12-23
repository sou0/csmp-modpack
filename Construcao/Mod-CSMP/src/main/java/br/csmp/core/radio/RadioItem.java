package br.csmp.core.radio;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * O antigo radio de mao. Saiu de uso: agora so a Base de Radio (o bloco) fala e ouve. O item continua registrado, sem
 * funcao e sem receita, para nao sumir do inventario e dos baus de quem ja tinha.
 */
public class RadioItem extends Item {
    public RadioItem(Properties propriedades) {
        super(propriedades);
    }

    @Override
    public void appendHoverText(ItemStack item, TooltipContext contexto, List<Component> linhas, TooltipFlag bandeira) {
        linhas.add(Component.literal("Mudo. Agora quem carrega a voz é a Voz da Pureza.").withStyle(ChatFormatting.GRAY));
    }
}
