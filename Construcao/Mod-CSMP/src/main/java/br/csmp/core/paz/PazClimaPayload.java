package br.csmp.core.paz;

import br.csmp.core.CsmpMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Servidor -> cliente: o clima da Paz (0 = sombria, 100 = clara), para a nevoa do cliente acompanhar. */
public record PazClimaPayload(int clima) implements CustomPacketPayload {
    public static final Type<PazClimaPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "paz_clima"));
    public static final StreamCodec<ByteBuf, PazClimaPayload> CODEC =
            ByteBufCodecs.VAR_INT.map(PazClimaPayload::new, PazClimaPayload::clima);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
