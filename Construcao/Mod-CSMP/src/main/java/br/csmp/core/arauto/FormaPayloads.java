package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Recados das variacoes do nivel 4 (Rapina e Carniceiro). */
public final class FormaPayloads {
    private FormaPayloads() {}

    /** A forma, o modo e se voa, de cada um que tem forma ({@link Formas#juntar}). Vai sempre a lista inteira. */
    public record Lista(Map<UUID, Integer> formas) implements CustomPacketPayload {
        public static final Type<Lista> TYPE = tipo("forma_lista");
        public static final StreamCodec<FriendlyByteBuf, Lista> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeMap(p.formas, (b, id) -> b.writeUUID(id), (b, n) -> b.writeVarInt(n)),
                buf -> new Lista(buf.readMap(HashMap::new, b -> b.readUUID(), b -> b.readVarInt())));

        @Override
        public Type<Lista> type() {
            return TYPE;
        }
    }

    /** So para o quadro de quem tem a forma: ticks de recarga da perfuracao e da mordida, e se leva alguem. */
    public record Estado(int perfurar, int morder, boolean leva) implements CustomPacketPayload {
        public static final Type<Estado> TYPE = tipo("forma_estado");
        public static final StreamCodec<FriendlyByteBuf, Estado> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Estado::perfurar, ByteBufCodecs.VAR_INT, Estado::morder,
                ByteBufCodecs.BOOL, Estado::leva, Estado::new);

        @Override
        public Type<Estado> type() {
            return TYPE;
        }
    }

    /** Cliente -> servidor: trocar entre o voo estavel e o de rapina. */
    public record Modo() implements CustomPacketPayload {
        public static final Type<Modo> TYPE = tipo("forma_modo");
        public static final StreamCodec<FriendlyByteBuf, Modo> CODEC = StreamCodec.unit(new Modo());

        @Override
        public Type<Modo> type() {
            return TYPE;
        }
    }

    /** Cliente -> servidor: as garras em cima desta entidade (-1: soltar quem esta preso nelas). O servidor confere tudo. */
    public record Garra(int alvo) implements CustomPacketPayload {
        public static final Type<Garra> TYPE = tipo("forma_garra");
        public static final StreamCodec<FriendlyByteBuf, Garra> CODEC =
                StreamCodec.composite(ByteBufCodecs.INT, Garra::alvo, Garra::new);

        @Override
        public Type<Garra> type() {
            return TYPE;
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> tipo(String nome) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, nome));
    }

    public static void registrar(PayloadRegistrar registro) {
        registro.playToClient(Lista.TYPE, Lista.CODEC, (p, ctx) -> ctx.enqueueWork(() -> Formas.receber(p.formas())));
        registro.playToClient(Estado.TYPE, Estado.CODEC, (p, ctx) -> ctx.enqueueWork(() -> FormaCliente.estado(p)));
        registro.playToServer(Modo.TYPE, Modo.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer j) {
                Rapina.trocarModo(j);
            }
        }));
        registro.playToServer(Garra.TYPE, Garra.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer j) {
                Formas.garra(j, p.alvo());
            }
        }));
    }
}
