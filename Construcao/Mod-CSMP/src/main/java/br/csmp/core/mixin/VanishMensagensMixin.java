package br.csmp.core.mixin;

import br.csmp.core.fantasma.Fantasma;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;

/** Entrar, sair, morrer e conquista continuam escondidos no modo interagir. */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class VanishMensagensMixin {
    @WrapMethod(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V")
    private void csmp$soMensagem(Packet<?> pacote, PacketSendListener ouvinte, Operation<Void> original) {
        if (!(pacote instanceof ClientboundSystemChatPacket sistema)) {
            original.call(pacote, ouvinte);
            return;
        }
        if ((Object) this instanceof ServerGamePacketListenerImpl jogo && ModList.get().isLoaded("vmod")
                && Fantasma.segredo(jogo.player, sistema.content())) {
            return;
        }
        boolean antes = Fantasma.SO_MENSAGEM.get();
        Fantasma.SO_MENSAGEM.set(true);
        try {
            original.call(pacote, ouvinte);
        } finally {
            Fantasma.SO_MENSAGEM.set(antes);
        }
    }
}
