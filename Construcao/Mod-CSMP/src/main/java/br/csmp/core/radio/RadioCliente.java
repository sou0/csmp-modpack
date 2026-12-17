package br.csmp.core.radio;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Lado do cliente do radio: abre o painel e troca o desenho do radio ligado (luz verde e visor aceso). */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class RadioCliente {
    private RadioCliente() {}

    @SubscribeEvent
    public static void iniciar(FMLClientSetupEvent evento) {
        evento.enqueueWork(() -> ItemProperties.register(CsmpRegistro.RADIO.get(),
                ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "ligado"),
                (item, nivel, quem, semente) -> RadioItem.ligado(item) ? 1.0F : 0.0F));
    }

    public static void abrirBase(RadioPayloads.AbrirBase p) {
        Minecraft.getInstance().setScreen(TelaRadio.daBase(p.pos(), p.freq(), p.ouvindo()));
    }

    public static void abrirRadio(InteractionHand mao, int freq, boolean ligado) {
        Minecraft.getInstance().setScreen(TelaRadio.doRadio(mao, freq, ligado));
    }
}
