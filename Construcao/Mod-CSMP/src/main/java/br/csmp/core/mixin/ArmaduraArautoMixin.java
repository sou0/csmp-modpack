package br.csmp.core.mixin;

import br.csmp.core.arauto.ArautoCliente;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No nivel 4 o Arauto e so a pele de sculk e o Puro e so luz: a armadura nao aparece (ela continua protegendo). */
@Mixin(HumanoidArmorLayer.class)
public abstract class ArmaduraArautoMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void csmp$semArmadura(PoseStack pilha, MultiBufferSource buffers, int luz, LivingEntity quem, float a, float b,
            float c, float d, float e, float f, CallbackInfo info) {
        if (quem instanceof Player p && !p.isInvisible()
                && (ArautoCliente.nivel(p) >= 4 || br.csmp.core.pureza.PuroCliente.soLuz(p))) {
            info.cancel();
        }
    }
}
