package br.csmp.core.mixin;

import br.csmp.core.mago.PergaminhoDesconhecido;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Troca o nome e a descrição dos papéis mágicos para quem não os entende (ver {@link PergaminhoDesconhecido}). */
@Mixin(ItemStack.class)
public abstract class PergaminhoDesconhecidoMixin {

    @Inject(method = "getHoverName", at = @At("RETURN"), cancellable = true)
    private void csmp$nome(CallbackInfoReturnable<Component> retorno) {
        ItemStack item = (ItemStack) (Object) this;
        if (PergaminhoDesconhecido.esconder(item) && !PergaminhoDesconhecido.temNomeProprio(item)) {
            retorno.setReturnValue(Component.translatable("item.csmp.pergaminho_desconhecido"));
        }
    }

    /** Roda depois de todos os mods montarem a descrição: sobra o nome e uma frase. */
    @Inject(method = "getTooltipLines", at = @At("RETURN"), cancellable = true)
    private void csmp$descricao(Item.TooltipContext contexto, Player jogador, TooltipFlag flag,
                                CallbackInfoReturnable<List<Component>> retorno) {
        List<Component> linhas = retorno.getReturnValue();
        if (linhas.isEmpty() || !PergaminhoDesconhecido.esconder((ItemStack) (Object) this)) {
            return;
        }
        List<Component> novas = new ArrayList<>();
        novas.add(linhas.get(0));
        novas.add(Component.translatable("tooltip.csmp.pergaminho_desconhecido")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        retorno.setReturnValue(novas);
    }

    /** O Ars desenha os símbolos do feitiço na descrição: some junto. */
    @Inject(method = "getTooltipImage", at = @At("RETURN"), cancellable = true)
    private void csmp$imagem(CallbackInfoReturnable<Optional<TooltipComponent>> retorno) {
        if (PergaminhoDesconhecido.esconder((ItemStack) (Object) this)) {
            retorno.setReturnValue(Optional.empty());
        }
    }
}
