package br.csmp.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * So desligar as nuvens nas opcoes (NuvensNevoaMixin) nao bastava: o Create Sky troca o "nuvens desligadas" do jogo
 * para poder desenhar as dele, e com elas desligadas o Sodium acabava desenhando as nuvens normais (quadrados
 * grandes no ceu, por cima da nevoa). Aqui o desenho das nuvens e cortado na entrada, antes do Sodium e do Create Sky,
 * enquanto estiver na nevoa da floresta ou no Vazio.
 */
@Mixin(value = LevelRenderer.class, priority = 100)
public abstract class NuvensDesenhoMixin {
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true, require = 0)
    private void csmp$semNuvens(PoseStack pose, Matrix4f modelo, Matrix4f projecao, float parcial, double x, double y,
                                double z, CallbackInfo ci) {
        if (br.csmp.core.ClientCaos.nuvensEscondidas()) {
            ci.cancel();
        }
    }
}
