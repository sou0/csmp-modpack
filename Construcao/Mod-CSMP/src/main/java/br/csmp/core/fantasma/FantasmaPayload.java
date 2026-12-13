package br.csmp.core.fantasma;

import br.csmp.core.CsmpMod;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Diz ao jogo de cada um se deve desenhar ou nao quem esta no modo interagir. */
public record FantasmaPayload(UUID quem, boolean escondido) implements CustomPacketPayload {
    public static final Type<FantasmaPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "fantasma"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FantasmaPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, FantasmaPayload::quem,
            ByteBufCodecs.BOOL, FantasmaPayload::escondido,
            FantasmaPayload::new);

    @Override
    public Type<FantasmaPayload> type() {
        return TYPE;
    }

    public static void registrar(PayloadRegistrar registro) {
        registro.playToClient(TYPE, CODEC,
                (recado, contexto) -> contexto.enqueueWork(() -> FantasmaCliente.receber(recado)));
    }
}
