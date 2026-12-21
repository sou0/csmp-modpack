package br.csmp.core.cartas;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * A carta que se leva no bolso: escreve aos Guardioes de qualquer lugar e queima ao ser enviada (uma por mensagem).
 * Abrir e fechar sem enviar nao gasta. Quem gasta e o servidor, em {@link Cartas#receber}.
 */
public class CartaPortatilItem extends Item {
    public CartaPortatilItem(Properties propriedades) {
        super(propriedades);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level mundo, Player jogador, InteractionHand mao) {
        if (mundo.isClientSide) {
            EscritaTela.abrirPortatil(mao);   // a tela so existe no computador de quem usa
        }
        return InteractionResultHolder.sidedSuccess(jogador.getItemInHand(mao), mundo.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack item, TooltipContext contexto, List<Component> linhas, TooltipFlag bandeira) {
        linhas.add(Component.literal("Escreva aos Guardiões de qualquer lugar.").withStyle(ChatFormatting.GRAY));
        linhas.add(Component.literal("Queima ao ser enviada.").withStyle(ChatFormatting.GOLD));
    }
}
