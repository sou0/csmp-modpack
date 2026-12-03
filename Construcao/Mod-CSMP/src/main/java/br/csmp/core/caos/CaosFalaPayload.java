package br.csmp.core.caos;

import br.csmp.core.CsmpMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Servidor -> cliente: o Caos fala com o jogador (caixa de dialogo com o olho, ver CaosDialogo). */
public record CaosFalaPayload(String texto) implements CustomPacketPayload {
    public static final int MAXIMO = 300;
    public static final Type<CaosFalaPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "caos_fala"));
    public static final StreamCodec<ByteBuf, CaosFalaPayload> CODEC =
            ByteBufCodecs.stringUtf8(MAXIMO * 4).map(CaosFalaPayload::new, CaosFalaPayload::texto);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
