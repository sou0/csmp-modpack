package br.csmp.core;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Servidor -> cliente: a barra do Medidor de Caos vai aparecer (true) ou sumir (false), com fade. */
public record BarraPayload(boolean visivel) implements CustomPacketPayload {
    public static final Type<BarraPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "barra"));
    public static final StreamCodec<ByteBuf, BarraPayload> CODEC =
            ByteBufCodecs.BOOL.map(BarraPayload::new, BarraPayload::visivel);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
