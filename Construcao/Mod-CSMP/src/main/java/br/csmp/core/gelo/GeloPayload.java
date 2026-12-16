package br.csmp.core.gelo;

import br.csmp.core.CsmpMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Servidor -> cliente: a entidade ficou presa no gelo por {@code ticks} (0 = o gelo quebrou). */
public record GeloPayload(int entidade, int ticks) implements CustomPacketPayload {
    public static final Type<GeloPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "gelo"));
    public static final StreamCodec<ByteBuf, GeloPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GeloPayload::entidade,
            ByteBufCodecs.VAR_INT, GeloPayload::ticks,
            GeloPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
