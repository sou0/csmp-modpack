package br.csmp.core.bau;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

/** A ferramenta que marca onde o Bau de Sculk vai brotar. */
public class SelecionadorSculkItem extends Item {
    public SelecionadorSculkItem(Properties propriedades) {
        super(propriedades);
    }

    /** Antes do bloco: assim da para marcar um bau ou uma bancada sem abri-los. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack pilha, UseOnContext contexto) {
        if (contexto.getPlayer() instanceof ServerPlayer jogador) {
            if (BauSculk.pode(jogador)) {
                BauSculk.marcar(jogador, contexto.getClickedPos());
            } else {
                BauSculk.recusar(jogador);
            }
        }
        return InteractionResult.sidedSuccess(contexto.getLevel().isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack pilha, TooltipContext contexto, java.util.List<Component> linhas,
            TooltipFlag modo) {
        linhas.add(Component.literal("Clique num bloco e use /csmp bau criar").withStyle(ChatFormatting.GRAY));
        linhas.add(Component.literal("So para administradores em vanish").withStyle(ChatFormatting.DARK_AQUA));
    }
}
