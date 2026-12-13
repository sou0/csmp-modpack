package br.csmp.core.musica;

import br.csmp.core.CsmpMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.HandlerThread;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Recados da musica dos instrumentos (Immersive Melodies). */
public final class MusicaPayloads {
    private MusicaPayloads() {}

    /** O servidor diz em que ponto, em tempo real, esta uma musica que comecou em {@code inicio}. */
    public record Posicao(ResourceLocation melodia, long inicio, long ms) implements CustomPacketPayload {
        public static final Type<Posicao> TYPE = tipo("musica_posicao");
        public static final StreamCodec<RegistryFriendlyByteBuf, Posicao> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Posicao::melodia, ByteBufCodecs.VAR_LONG, Posicao::inicio,
                ByteBufCodecs.VAR_LONG, Posicao::ms, Posicao::new);

        @Override
        public Type<Posicao> type() {
            return TYPE;
        }
    }

    /** Uma nota tocada ao vivo; {@code quando} e o relogio de quem tocou, para manter o ritmo. */
    public record NotaAoVivo(int tom, int forca, long quando) implements CustomPacketPayload {
        public static final Type<NotaAoVivo> TYPE = tipo("musica_nota");
        public static final StreamCodec<RegistryFriendlyByteBuf, NotaAoVivo> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, NotaAoVivo::tom, ByteBufCodecs.VAR_INT, NotaAoVivo::forca,
                ByteBufCodecs.VAR_LONG, NotaAoVivo::quando, NotaAoVivo::new);

        @Override
        public Type<NotaAoVivo> type() {
            return TYPE;
        }
    }

    /** A nota repassada para quem esta perto. */
    public record NotaOuvida(int quem, int tom, int forca, long quando) implements CustomPacketPayload {
        public static final Type<NotaOuvida> TYPE = tipo("musica_nota_ouvida");
        public static final StreamCodec<RegistryFriendlyByteBuf, NotaOuvida> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, NotaOuvida::quem, ByteBufCodecs.VAR_INT, NotaOuvida::tom,
                ByteBufCodecs.VAR_INT, NotaOuvida::forca, ByteBufCodecs.VAR_LONG, NotaOuvida::quando, NotaOuvida::new);

        @Override
        public Type<NotaOuvida> type() {
            return TYPE;
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> tipo(String nome) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, nome));
    }

    public static void registrar(PayloadRegistrar registro) {
        registro.playToClient(Posicao.TYPE, Posicao.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> RelogioDaMusica.receber(p)));
        registro.playToClient(NotaOuvida.TYPE, NotaOuvida.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> NotasAoVivo.receber(p)));
        // na thread da rede: a nota e repassada na hora, sem esperar o tick de um servidor lento
        registro.executesOn(HandlerThread.NETWORK).playToServer(NotaAoVivo.TYPE, NotaAoVivo.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer jogador) {
                RepasseDeNotas.repassar(jogador, p);
            }
        });
    }
}
