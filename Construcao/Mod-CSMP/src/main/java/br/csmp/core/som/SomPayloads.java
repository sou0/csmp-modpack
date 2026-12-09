package br.csmp.core.som;

import br.csmp.core.CsmpMod;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Pacotes do Emissor de Som.
 * <ul>
 *   <li>OP -> servidor: {@link Editar} (salva os pontos) e {@link EnvioParte} (o arquivo de audio, em pedacos de 30 KB,
 *       porque o jogo nao aceita pacote maior que 32 KB nesse sentido).</li>
 *   <li>Servidor -> OP: {@link Enviado} (o arquivo chegou, ou o motivo de nao ter chegado).</li>
 *   <li>Servidor -> todos perto: {@link Tocar} (a redstone ligou ou desligou).</li>
 *   <li>Cliente -> servidor -> cliente: {@link Pedir} e {@link ArquivoParte} (baixa um audio que ainda nao esta no
 *       cache do jogador).</li>
 * </ul>
 */
public final class SomPayloads {
    private SomPayloads() {}

    public static final int PARTE_SUBIDA = 30_000;
    public static final int PARTE_DESCIDA = 256 * 1024;

    private static ResourceLocation id(String nome) {
        return ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, nome);
    }

    public record Editar(BlockPos pos, List<SomPonto> pontos) implements CustomPacketPayload {
        public static final Type<Editar> TYPE = new Type<>(id("som_editar"));
        public static final StreamCodec<ByteBuf, Editar> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Editar::pos,
                SomPonto.CODEC.apply(ByteBufCodecs.list(SomPonto.MAX_PONTOS)), Editar::pontos,
                Editar::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record EnvioParte(int envio, String nome, int parte, int total, byte[] dados) implements CustomPacketPayload {
        public static final Type<EnvioParte> TYPE = new Type<>(id("som_envio"));
        public static final StreamCodec<ByteBuf, EnvioParte> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, EnvioParte::envio,
                ByteBufCodecs.stringUtf8(64), EnvioParte::nome,
                ByteBufCodecs.VAR_INT, EnvioParte::parte,
                ByteBufCodecs.VAR_INT, EnvioParte::total,
                ByteBufCodecs.byteArray(PARTE_SUBIDA), EnvioParte::dados,
                EnvioParte::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** {@code arquivo} vazio = falhou, e {@code erro} diz por que. */
    public record Enviado(int envio, String arquivo, String erro) implements CustomPacketPayload {
        public static final Type<Enviado> TYPE = new Type<>(id("som_enviado"));
        public static final StreamCodec<ByteBuf, Enviado> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Enviado::envio,
                ByteBufCodecs.stringUtf8(64), Enviado::arquivo,
                ByteBufCodecs.stringUtf8(256), Enviado::erro,
                Enviado::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Tocar(BlockPos pos, boolean ligar) implements CustomPacketPayload {
        public static final Type<Tocar> TYPE = new Type<>(id("som_tocar"));
        public static final StreamCodec<ByteBuf, Tocar> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Tocar::pos,
                ByteBufCodecs.BOOL, Tocar::ligar,
                Tocar::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Pedir(String arquivo) implements CustomPacketPayload {
        public static final Type<Pedir> TYPE = new Type<>(id("som_pedir"));
        public static final StreamCodec<ByteBuf, Pedir> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), Pedir::arquivo,
                Pedir::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ArquivoParte(String arquivo, int parte, int total, byte[] dados) implements CustomPacketPayload {
        public static final Type<ArquivoParte> TYPE = new Type<>(id("som_arquivo"));
        public static final StreamCodec<ByteBuf, ArquivoParte> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(64), ArquivoParte::arquivo,
                ByteBufCodecs.VAR_INT, ArquivoParte::parte,
                ByteBufCodecs.VAR_INT, ArquivoParte::total,
                ByteBufCodecs.byteArray(PARTE_DESCIDA), ArquivoParte::dados,
                ArquivoParte::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void registrar(PayloadRegistrar registrar) {
        registrar.playToServer(Editar.TYPE, Editar.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer jogador) {
                ServerSom.editar(jogador, p.pos(), p.pontos());
            }
        }));
        registrar.playToServer(EnvioParte.TYPE, EnvioParte.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer jogador) {
                ServerSom.receberParte(jogador, p);
            }
        }));
        registrar.playToServer(Pedir.TYPE, Pedir.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer jogador) {
                ServerSom.pedir(jogador, p.arquivo());
            }
        }));
        registrar.playToClient(Enviado.TYPE, Enviado.CODEC, (p, ctx) -> ctx.enqueueWork(() -> ClientSom.enviado(p)));
        registrar.playToClient(Tocar.TYPE, Tocar.CODEC, (p, ctx) -> ctx.enqueueWork(() -> ClientSom.tocar(p.pos(), p.ligar())));
        registrar.playToClient(ArquivoParte.TYPE, ArquivoParte.CODEC, (p, ctx) -> ctx.enqueueWork(() -> ClientSom.receberParte(p)));
    }
}
