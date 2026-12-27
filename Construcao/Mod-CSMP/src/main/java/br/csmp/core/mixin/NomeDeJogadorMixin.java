package br.csmp.core.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Nenhum nick em cima dos jogadores, venha de onde vier: o EntityCulling desenha o nome de quem esta atras da parede
 * chamando este metodo direto, sem passar pelo evento que {@link br.csmp.core.compat.SemNicks} cancela.
 */
@Mixin(PlayerRenderer.class)
public abstract class NomeDeJogadorMixin {
    @Inject(method = "renderNameTag(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V",
            at = @At("HEAD"), cancellable = true)
    private void csmp$semNome(AbstractClientPlayer jogador, Component nome, PoseStack pilha, MultiBufferSource buffers, int luz,
                              float parcial, CallbackInfo info) {
        info.cancel();
    }
}
