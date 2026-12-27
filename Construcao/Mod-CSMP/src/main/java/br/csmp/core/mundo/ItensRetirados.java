package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Itens de outros mods que o lider tirou do servidor (27/12): os terminais sem fio do Tom's Storage e o girodino do
 * Immersive Aircraft. As receitas saem pelo nosso datapack e a tag c:hidden_from_recipe_viewers os esconde do JEI/EMI;
 * aqui eles somem do criativo e quem ainda tiver um nao consegue usar. O que ja esta no mundo nao e apagado.
 */
public final class ItensRetirados {
    private static final Set<String> IDS = Set.of("toms_storage:wireless_terminal", "toms_storage:adv_wireless_terminal",
            "immersive_aircraft:gyrodyne");

    private ItensRetirados() {}

    private static boolean eh(ItemStack item) {
        return !item.isEmpty() && IDS.contains(BuiltInRegistries.ITEM.getKey(item.getItem()).toString());
    }

    @EventBusSubscriber(modid = CsmpMod.ID, bus = EventBusSubscriber.Bus.MOD)
    public static final class Abas {
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void tirar(BuildCreativeModeTabContentsEvent evento) {
            for (ItemStack item : java.util.List.copyOf(evento.getParentEntries())) {
                if (eh(item)) evento.remove(item, CreativeModeTab.TabVisibility.PARENT_TAB_ONLY);
            }
            for (ItemStack item : java.util.List.copyOf(evento.getSearchEntries())) {
                if (eh(item)) evento.remove(item, CreativeModeTab.TabVisibility.SEARCH_TAB_ONLY);
            }
        }
    }

    @EventBusSubscriber(modid = CsmpMod.ID)
    public static final class Uso {
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void usar(PlayerInteractEvent.RightClickItem evento) {
            if (barrar(evento.getEntity(), evento.getItemStack())) evento.setCanceled(true);
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void noBloco(PlayerInteractEvent.RightClickBlock evento) {
            if (eh(evento.getItemStack()) && !evento.getEntity().isCreative()) {
                evento.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);
                barrar(evento.getEntity(), evento.getItemStack());
            }
        }

        private static boolean barrar(Player quem, ItemStack item) {
            if (!eh(item) || quem.isCreative()) return false;
            if (!quem.level().isClientSide()) {
                quem.displayClientMessage(Component.literal("Este item não funciona no CSMP.").withStyle(ChatFormatting.GRAY), true);
            }
            return true;
        }
    }
}
