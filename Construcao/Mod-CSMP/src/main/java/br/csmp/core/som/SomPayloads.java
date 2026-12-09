package br.csmp.core.som;

import br.csmp.core.CsmpMod;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Pacotes do Emissor de Som.
 * <ul>
 *   <li>OP -> servidor: {@link Editar} (faixas, mandado enquanto edita) e {@link EnvioParte} (o audio, em pedacos de
 *       30 KB, porque o jogo nao aceita pacote maior que 32 KB nesse sentido).</li>
 *   <li>Servidor -> OP: {@link Enviado} (o arquivo chegou, ou o motivo de nao ter chegado).</li>
 *   <li>Servidor -> quem esta no alcance: {@link Estado} (tudo que precisa para tocar sincronizado),
 *       {@link Posicao} (o bloco andou: Create, Sable) e {@link Remover}.</li>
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

    private static final StreamCodec<ByteBuf, Vec3> VEC3 = StreamCodec.of(
            (b, v) -> {
                b.writeDouble(v.x);
                b.writeDouble(v.y);
                b.writeDouble(v.z);
            },
            b -> new Vec3(b.readDouble(), b.readDouble(), b.readDouble()));

    public record Editar(BlockPos pos, List<SomFaixa> faixas) implements CustomPacketPayload {
        public static final Type<Editar> TYPE = new Type<>(id("som_editar"));
        public static final StreamCodec<ByteBuf, Editar> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Editar::pos,
                SomFaixa.CODEC.apply(ByteBufCodecs.list(SomFaixa.MAX_FAIXAS)), Editar::faixas,
                Editar::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Tudo o que o cliente precisa para tocar este emissor sincronizado com os outros. */
    public record Estado(UUID emissor, ResourceLocation dimensao, BlockPos bloco, Vec3 pos, boolean ligado, long inicio,
                         List<SomFaixa> faixas) implements CustomPacketPayload {
        public static final Type<Estado> TYPE = new Type<>(id("som_estado"));
        public static final StreamCodec<ByteBuf, Estado> CODEC = new StreamCodec<>() {
            @Override
            public Estado decode(ByteBuf buf) {
                FriendlyByteBuf b = new FriendlyByteBuf(buf);
                UUID emissor = b.readUUID();
                ResourceLocation dim = b.readResourceLocation();
                BlockPos bloco = b.readBlockPos();
                Vec3 pos = VEC3.decode(b);
                boolean ligado = b.readBoolean();
                long inicio = b.readLong();
                int n = Math.min(b.readVarInt(), SomFaixa.MAX_FAIXAS);
                List<SomFaixa> faixas = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    faixas.add(SomFaixa.CODEC.decode(b));
                }
                return new Estado(emissor, dim, bloco, pos, ligado, inicio, faixas);
            }

            @Override
            public void encode(ByteBuf buf, Estado e) {
                FriendlyByteBuf b = new FriendlyByteBuf(buf);
                b.writeUUID(e.emissor());
                b.writeResourceLocation(e.dimensao());
                b.writeBlockPos(e.bloco());
                VEC3.encode(b, e.pos());
                b.writeBoolean(e.ligado());
                b.writeLong(e.inicio());
                int n = Math.min(e.faixas().size(), SomFaixa.MAX_FAIXAS);
                b.writeVarInt(n);
                for (int i = 0; i < n; i++) {
                    SomFaixa.CODEC.encode(b, e.faixas().get(i));
                }
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Posicao(UUID emissor, Vec3 pos) implements CustomPacketPayload {
        public static final Type<Posicao> TYPE = new Type<>(id("som_posicao"));
        public static final StreamCodec<ByteBuf, Posicao> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Posicao::emissor,
                VEC3, Posicao::pos,
                Posicao::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Remover(UUID emissor) implements CustomPacketPayload {
        public static final Type<Remover> TYPE = new Type<>(id("som_remover"));
        public static final StreamCodec<ByteBuf, Remover> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Remover::emissor,
                Remover::new);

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
                ServerSom.editar(jogador, p.pos(), p.faixas());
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
        registrar.playToClient(Estado.TYPE, Estado.CODEC, (p, ctx) -> ctx.enqueueWork(() -> ClientSom.estado(p)));
        registrar.playToClient(Posicao.TYPE, Posicao.CODEC, (p, ctx) -> ctx.enqueueWork(() -> ClientSom.posicao(p.emissor(), p.pos())));
        registrar.playToClient(Remover.TYPE, Remover.CODEC, (p, ctx) -> ctx.enqueueWork(() -> ClientSom.remover(p.emissor())));
        registrar.playToClient(ArquivoParte.TYPE, ArquivoParte.CODEC, (p, ctx) -> ctx.enqueueWork(() -> ClientSom.receberParte(p)));
    }
}
