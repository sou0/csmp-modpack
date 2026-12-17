package br.csmp.core.compat;

import br.csmp.core.CsmpMod;
import br.csmp.core.sculk.EstatuaCliente;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Resource packs de animacao (Fresh Animations + FA Player, pelo Entity Model Features) mexem no jogador por cima do
 * desenho normal, e a estatua de sculk respirava e balancava. Aqui o EMF e avisado: estatua completa nao anima nada,
 * e enquanto so as pernas (ou pernas e bracos) travaram, essas partes param.
 * Tudo por reflexao: sem o EMF instalado nada disso roda.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class EmfEstatua {
    private static Map<UUID, ModelPart[]> partesPausadas;
    private static boolean ligado;

    private EmfEstatua() {}

    @SubscribeEvent
    @SuppressWarnings("unchecked")
    public static void iniciar(FMLClientSetupEvent evento) {
        if (!ModList.get().isLoaded("entity_model_features")) return;
        evento.enqueueWork(() -> {
            try {
                Class<?> api = Class.forName("traben.entity_model_features.EMFAnimationApi");
                Method registrar = api.getMethod("registerPauseCondition", Function.class);
                Function<Object, Boolean> condicao = e -> e instanceof Entity quem && EstatuaCliente.etapa(quem.getUUID()) >= 3;
                registrar.invoke(null, condicao);
                Class<?> pausa = Class.forName("traben.entity_model_features.utils.EMFAnimationPauseHandler");
                Field campo = pausa.getField("entitiesPausedParts");
                partesPausadas = (Map<UUID, ModelPart[]>) campo.get(null);
                ligado = true;
                com.mojang.logging.LogUtils.getLogger().info("Estatua de sculk: animacoes do Entity Model Features param na estatua");
            } catch (Throwable erro) {
                com.mojang.logging.LogUtils.getLogger().warn("Estatua de sculk: nao deu para avisar o Entity Model Features ({})", erro.toString());
            }
        });
    }

    /** Chamado a cada desenho do jogador: para as partes ja tomadas pelo sculk (ou solta todas). */
    public static void partes(UUID id, ModelPart... partes) {
        if (!ligado || partesPausadas == null) return;
        try {
            if (partes.length == 0) partesPausadas.remove(id);
            else partesPausadas.put(id, partes);
        } catch (Throwable ignorado) {
            ligado = false;
        }
    }
}
