package br.csmp.core.fala;

import br.csmp.core.CsmpMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Servidor -> cliente: uma entidade (o Caos ou a Pureza) fala com o jogador. Ver {@link Dialogo}. */
public record FalaPayload(int voz, String texto) implements CustomPacketPayload {
    public static final int CAOS = 0;
    public static final int PUREZA = 1;
    public static final int MAXIMO = 300;
    public static final Type<FalaPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "fala"));
    public static final StreamCodec<ByteBuf, FalaPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FalaPayload::voz,
            ByteBufCodecs.stringUtf8(MAXIMO * 4), FalaPayload::texto,
            FalaPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
