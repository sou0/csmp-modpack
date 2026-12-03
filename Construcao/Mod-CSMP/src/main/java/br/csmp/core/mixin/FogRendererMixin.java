package br.csmp.core.mixin;

import br.csmp.core.mundo.ClientNeblina;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Nevoeiro da Floresta das Betulas aplicado POR ULTIMO. Outros mods de nevoa (o Atmospherics, por exemplo) mudam a
 * nevoa no fim destes mesmos metodos e apagavam a nossa; com prioridade alta este mixin roda depois deles.
 * Vale tambem para a nevoa do Vazio. Fora desses dois lugares nao faz nada.
 */
@Mixin(value = FogRenderer.class, priority = 3000)
public abstract class FogRendererMixin {
    @Shadow private static float fogRed;
    @Shadow private static float fogGreen;
    @Shadow private static float fogBlue;

    @Inject(method = "setupFog", at = @At("TAIL"))
    private static void csmp$nevoeiroDaFloresta(Camera camera, FogRenderer.FogMode modo, float longe, boolean grossa,
                                                float parcial, CallbackInfo info) {
        float[] distancias = br.csmp.core.vazio.ClientCeuVazio.distancias(camera, parcial);
        if (distancias == null) {
            distancias = ClientNeblina.distancias(camera, modo, RenderSystem.getShaderFogStart(),
                    RenderSystem.getShaderFogEnd(), parcial);
        }
        if (distancias != null) {
            RenderSystem.setShaderFogStart(distancias[0]);
            RenderSystem.setShaderFogEnd(distancias[1]);
            RenderSystem.setShaderFogShape(com.mojang.blaze3d.shaders.FogShape.SPHERE);
        }
    }

    @Inject(method = "setupColor", at = @At("TAIL"))
    private static void csmp$corDoNevoeiro(Camera camera, float parcial, ClientLevel nivel, int distancia, float chefe,
                                           CallbackInfo info) {
        float[] cor = br.csmp.core.vazio.ClientCeuVazio.cor(camera, parcial);
        if (cor == null) {
            cor = ClientNeblina.cor(camera, fogRed, fogGreen, fogBlue, parcial);
        }
        if (cor != null) {
            fogRed = cor[0];
            fogGreen = cor[1];
            fogBlue = cor[2];
            RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0F);
        }
    }
}
