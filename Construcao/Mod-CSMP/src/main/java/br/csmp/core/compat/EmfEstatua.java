package br.csmp.core.compat;

import br.csmp.core.CsmpMod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Liga {@link PoseDoPacote} se o Entity Model Features (que roda os resource packs de animacao) estiver instalado. */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class EmfEstatua {
    private EmfEstatua() {}

    @SubscribeEvent
    public static void iniciar(FMLClientSetupEvent evento) {
        if (!ModList.get().isLoaded("entity_model_features")) return;
        evento.enqueueWork(() -> {
            try {
                PoseDoPacote.registrar();
                com.mojang.logging.LogUtils.getLogger().info("Estatua de sculk: endurece na pose do resource pack de animacoes");
            } catch (Throwable erro) {
                com.mojang.logging.LogUtils.getLogger().warn("Estatua de sculk: nao deu para avisar o Entity Model Features ({})", erro.toString());
            }
        });
    }
}
