package br.csmp.core.caos;

import br.csmp.core.CsmpMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Servidor -> cliente: o finale (musica da fase 5) esta ligado ou desligado. */
public record FinalePayload(boolean ligado) implements CustomPacketPayload {
    public static final Type<FinalePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "finale"));
    public static final StreamCodec<ByteBuf, FinalePayload> CODEC =
            ByteBufCodecs.BOOL.map(FinalePayload::new, FinalePayload::ligado);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
