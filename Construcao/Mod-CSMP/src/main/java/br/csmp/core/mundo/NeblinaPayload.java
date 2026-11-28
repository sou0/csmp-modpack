package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Servidor -> cliente: o quanto o jogador esta dentro da floresta (0 = fora, 1 = bem no fundo). */
public record NeblinaPayload(float fundo) implements CustomPacketPayload {
    public static final Type<NeblinaPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "neblina"));
    public static final StreamCodec<ByteBuf, NeblinaPayload> CODEC = ByteBufCodecs.FLOAT.map(NeblinaPayload::new, NeblinaPayload::fundo);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
