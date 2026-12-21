package br.csmp.core.cartas;

import br.csmp.core.CsmpMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** As mensagens de rede das cartas. */
public final class CartaPayloads {
    public static final int MAXIMO = 400;

    private CartaPayloads() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> tipo(String nome) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, nome));
    }

    /** Cliente -> servidor: a carta escrita. {@code mao}: -1 = no livro em {@code mesa}; 0 ou 1 = carta portatil nessa mao. */
    public record Enviar(int mao, BlockPos mesa, String texto) implements CustomPacketPayload {
        public static final Type<Enviar> TYPE = tipo("carta_enviar");
        public static final StreamCodec<ByteBuf, Enviar> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Enviar::mao,
                BlockPos.STREAM_CODEC, Enviar::mesa,
                ByteBufCodecs.stringUtf8(MAXIMO * 4), Enviar::texto,
                Enviar::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Servidor -> cliente: a carta foi aceita (motivo vazio) ou recusada. */
    public record Resposta(String motivo) implements CustomPacketPayload {
        public static final Type<Resposta> TYPE = tipo("carta_resposta");
        public static final StreamCodec<ByteBuf, Resposta> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Resposta::motivo, Resposta::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Servidor -> cliente: abrir uma carta para um operador ler. */
    public record Ler(String autor, String quando, String texto) implements CustomPacketPayload {
        public static final Type<Ler> TYPE = tipo("carta_ler");
        public static final StreamCodec<ByteBuf, Ler> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Ler::autor,
                ByteBufCodecs.STRING_UTF8, Ler::quando,
                ByteBufCodecs.stringUtf8(MAXIMO * 4), Ler::texto,
                Ler::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void registrar(PayloadRegistrar registrar) {
        registrar.playToServer(Enviar.TYPE, Enviar.CODEC, (carta, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer jogador) {
                Cartas.receber(jogador, carta.mao(), carta.mesa(), carta.texto());
            }
        }));
        registrar.playToClient(Resposta.TYPE, Resposta.CODEC,
                (resposta, ctx) -> ctx.enqueueWork(() -> EscritaTela.resposta(resposta.motivo())));
        registrar.playToClient(Ler.TYPE, Ler.CODEC,
                (carta, ctx) -> ctx.enqueueWork(() -> LeituraTela.abrir(carta.autor(), carta.quando(), carta.texto())));
    }
}
