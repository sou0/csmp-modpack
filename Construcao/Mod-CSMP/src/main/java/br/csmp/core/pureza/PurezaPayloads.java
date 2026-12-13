package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Recados do teleporte da Pureza: onde o feixe desce e o clarao na hora do salto. */
public final class PurezaPayloads {
    private PurezaPayloads() {}

    /** Um feixe que desce do ceu ate (x, base, z), com o anel de runas no chao, por {@code ticks}. */
    public record Feixe(double x, double base, double z, int ticks) implements CustomPacketPayload {
        public static final Type<Feixe> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "pureza_feixe"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Feixe> CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, Feixe::x, ByteBufCodecs.DOUBLE, Feixe::base, ByteBufCodecs.DOUBLE, Feixe::z,
                ByteBufCodecs.VAR_INT, Feixe::ticks, Feixe::new);

        @Override
        public Type<Feixe> type() {
            return TYPE;
        }
    }

    /** A tela de quem viaja fica branca e dourada por um instante. */
    public record Clarao(int ticks) implements CustomPacketPayload {
        public static final Type<Clarao> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "pureza_clarao"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Clarao> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Clarao::ticks, Clarao::new);

        @Override
        public Type<Clarao> type() {
            return TYPE;
        }
    }

    public static void registrar(PayloadRegistrar registro) {
        registro.playToClient(Feixe.TYPE, Feixe.CODEC, (p, ctx) -> ctx.enqueueWork(() -> br.csmp.core.pureza.FeixeCliente.feixe(p)));
        registro.playToClient(Clarao.TYPE, Clarao.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> br.csmp.core.pureza.FeixeCliente.piscar(p.ticks())));
    }
}
