package br.csmp.core.radio;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Radio de mao. Ligado e segurado na mao, a voz da pessoa sai em todos os radios e bases da mesma frequencia;
 * ligado em qualquer lugar do inventario, ela ouve o que passa na frequencia. So funciona perto (512 blocos) de uma
 * Base de Radio da frequencia. Clicar com ele numa base sintoniza na frequencia dela; clicar no ar abre o painel.
 */
public class RadioItem extends Item {
    private static final String FREQ = "csmp_radio_freq";
    private static final String LIGADO = "csmp_radio_ligado";

    public RadioItem(Properties propriedades) {
        super(propriedades);
    }

    public static int freq(ItemStack item) {
        CompoundTag tag = item.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.contains(FREQ) ? Frequencia.limitar(tag.getInt(FREQ)) : Frequencia.PADRAO;
    }

    public static boolean ligado(ItemStack item) {
        CompoundTag tag = item.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.getBoolean(LIGADO);
    }

    public static void definir(ItemStack item, int freq, boolean ligado) {
        CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, item, tag -> {
            tag.putInt(FREQ, Frequencia.limitar(freq));
            tag.putBoolean(LIGADO, ligado);
        });
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level mundo, Player quem, InteractionHand mao) {
        ItemStack item = quem.getItemInHand(mao);
        if (mundo.isClientSide) {
            RadioCliente.abrirRadio(mao, freq(item), ligado(item));
        }
        return InteractionResultHolder.sidedSuccess(item, mundo.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext contexto) {
        Level mundo = contexto.getLevel();
        if (!mundo.getBlockState(contexto.getClickedPos()).is(br.csmp.core.CsmpRegistro.MARCO_PUREZA.get())) {
            return InteractionResult.PASS;
        }
        if (!mundo.isClientSide && contexto.getPlayer() instanceof ServerPlayer jogador && jogador.getServer() != null) {
            int freq = BasesDeRadio.de(jogador.getServer()).freqEm(mundo.dimension(), contexto.getClickedPos());
            definir(contexto.getItemInHand(), freq, true);
            mundo.playSound(null, contexto.getClickedPos(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.6F, 1.6F);
            mundo.playSound(null, contexto.getClickedPos(), SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, 1.4F);
            jogador.displayClientMessage(Component.literal("📻 Rádio sintonizado em " + Frequencia.texto(freq) + " e ligado.")
                    .withStyle(ChatFormatting.GREEN), true);
        }
        return InteractionResult.sidedSuccess(mundo.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack item, TooltipContext contexto, List<Component> linhas, TooltipFlag bandeira) {
        boolean liga = ligado(item);
        linhas.add(Component.literal((liga ? "● Ligado" : "○ Desligado") + " · " + Frequencia.texto(freq(item)))
                .withStyle(liga ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
        linhas.add(Component.literal("Segure na mão e fale para transmitir.").withStyle(ChatFormatting.GRAY));
        linhas.add(Component.literal("Ligado no inventário, você ouve a frequência.").withStyle(ChatFormatting.GRAY));
        linhas.add(Component.literal("Precisa estar a até " + RedeDeRadio.ALCANCE + " blocos de uma Base de Rádio da frequência.")
                .withStyle(ChatFormatting.DARK_GRAY));
        linhas.add(Component.literal("Clique numa base para sintonizar nela.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
