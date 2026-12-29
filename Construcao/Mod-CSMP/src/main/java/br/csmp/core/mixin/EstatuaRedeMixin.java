package br.csmp.core.mixin;

import br.csmp.core.sculk.EstatuaSculk;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Estatua de sculk nao manda nada para o jogo. Barrado na entrada da rede, antes dos plugins do servidor (os
 * comandos do Essentials, como /msg, nao passam pelos eventos do NeoForge).
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class EstatuaRedeMixin {
    @Shadow
    public ServerPlayer player;

    private boolean csmp$estatua() {
        return EstatuaSculk.preso(this.player.getUUID());
    }

    private boolean csmp$semMaos() {
        return EstatuaSculk.semMaos(this.player.getUUID());
    }

    private boolean csmp$semPernas() {
        return EstatuaSculk.semPernas(this.player.getUUID());
    }

    @Inject(method = "handleChat", at = @At("HEAD"), cancellable = true)
    private void csmp$semChat(ServerboundChatPacket p, CallbackInfo info) {
        if (EstatuaSculk.mudo(this.player.getUUID())) {
            info.cancel();
        }
    }

    @Inject(method = "handleChatCommand", at = @At("HEAD"), cancellable = true)
    private void csmp$semComando(ServerboundChatCommandPacket p, CallbackInfo info) {
        if (csmp$semPernas()) {
            info.cancel();
        }
    }

    @Inject(method = "handleSignedChatCommand", at = @At("HEAD"), cancellable = true)
    private void csmp$semComandoAssinado(ServerboundChatCommandSignedPacket p, CallbackInfo info) {
        if (csmp$semPernas()) {
            info.cancel();
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
    private void csmp$semMexer(ServerboundMovePlayerPacket p, CallbackInfo info) {
        if (csmp$estatua()) {
            info.cancel();
            // a estatua nao sai do lugar, mas a cabeca vira (se nao foi congelada)
            if (p.hasRotation() && !EstatuaSculk.cabecaDura(this.player.getUUID()) && this.player.server != null) {
                float yaw = p.getYRot(this.player.getYRot());
                float pitch = p.getXRot(this.player.getXRot());
                if (Float.isFinite(yaw) && Float.isFinite(pitch)) {
                    this.player.server.execute(() -> {
                        this.player.setYRot(net.minecraft.util.Mth.wrapDegrees(yaw));
                        this.player.setXRot(net.minecraft.util.Mth.clamp(pitch, -90.0F, 90.0F));
                    });
                }
            }
        }
    }

    @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
    private void csmp$semAcao(ServerboundPlayerActionPacket p, CallbackInfo info) {
        if (csmp$semMaos()) {
            info.cancel();
        }
    }

    @Inject(method = "handleInteract", at = @At("HEAD"), cancellable = true)
    private void csmp$semInteragir(ServerboundInteractPacket p, CallbackInfo info) {
        if (csmp$semMaos()) {
            info.cancel();
        }
    }

    @Inject(method = "handleUseItemOn", at = @At("HEAD"), cancellable = true)
    private void csmp$semUsarNoBloco(ServerboundUseItemOnPacket p, CallbackInfo info) {
        if (csmp$semMaos()) {
            info.cancel();
        }
    }

    @Inject(method = "handleUseItem", at = @At("HEAD"), cancellable = true)
    private void csmp$semUsar(ServerboundUseItemPacket p, CallbackInfo info) {
        if (csmp$semMaos()) {
            info.cancel();
        }
    }

    @Inject(method = "handleContainerClick", at = @At("HEAD"), cancellable = true)
    private void csmp$semInventario(ServerboundContainerClickPacket p, CallbackInfo info) {
        if (csmp$semMaos()) {
            info.cancel();
        }
    }

    @Inject(method = "handleSetCreativeModeSlot", at = @At("HEAD"), cancellable = true)
    private void csmp$semCriativo(ServerboundSetCreativeModeSlotPacket p, CallbackInfo info) {
        if (csmp$semMaos()) {
            info.cancel();
        }
    }

    @Inject(method = "handleSignUpdate", at = @At("HEAD"), cancellable = true)
    private void csmp$semPlaca(ServerboundSignUpdatePacket p, CallbackInfo info) {
        if (csmp$semMaos()) {
            info.cancel();
        }
    }

    @Inject(method = "handleSetCarriedItem", at = @At("HEAD"), cancellable = true)
    private void csmp$semTrocarDeItem(ServerboundSetCarriedItemPacket p, CallbackInfo info) {
        if (csmp$semMaos()) {
            info.cancel();
        }
    }

    @Inject(method = "handleAnimate", at = @At("HEAD"), cancellable = true)
    private void csmp$semBalancar(ServerboundSwingPacket p, CallbackInfo info) {
        if (csmp$semMaos()) {
            info.cancel();
        }
    }
}
