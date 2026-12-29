package br.csmp.core.sculk;

import br.csmp.core.CsmpMod;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Recados do servidor para o cliente sobre o sculk: mancha no chao, tela da viagem e quem e estatua. */
public final class SculkPayloads {
    private SculkPayloads() {}

    /** Uma mancha de sculk que cresce ate {@code raio} blocos, dura {@code ticks} e some sozinha. */
    public record Chao(double x, double y, double z, float raio, int ticks) implements CustomPacketPayload {
        public static final Type<Chao> TYPE = tipo("sculk_chao");
        public static final StreamCodec<RegistryFriendlyByteBuf, Chao> CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, Chao::x, ByteBufCodecs.DOUBLE, Chao::y, ByteBufCodecs.DOUBLE, Chao::z,
                ByteBufCodecs.FLOAT, Chao::raio, ByteBufCodecs.VAR_INT, Chao::ticks, Chao::new);

        @Override
        public Type<Chao> type() {
            return TYPE;
        }
    }

    /** O sculk fecha a tela (a pessoa esta sendo engolida) ou abre de novo. */
    public record Tela(boolean ligada) implements CustomPacketPayload {
        public static final Type<Tela> TYPE = tipo("sculk_tela");
        public static final StreamCodec<RegistryFriendlyByteBuf, Tela> CODEC =
                StreamCodec.composite(ByteBufCodecs.BOOL, Tela::ligada, Tela::new);

        @Override
        public Type<Tela> type() {
            return TYPE;
        }
    }

    /**
     * Quanto do corpo de um jogador ja virou sculk (fase 0 a 15, ou -1 quando nao e mais estatua) e o que ja travou:
     * etapa 0 nada, 1 pernas, 2 bracos, 3 cabeca. {@code gravada} e a ate que etapa a pose guardada vale.
     */
    public record Estatua(UUID jogador, int fase, int etapa, int gravada, Optional<PoseDeEstatua> pose) implements CustomPacketPayload {
        public static final Type<Estatua> TYPE = tipo("sculk_estatua");
        public static final StreamCodec<FriendlyByteBuf, Estatua> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUUID(p.jogador);
                    buf.writeVarInt(p.fase);
                    buf.writeVarInt(p.etapa);
                    buf.writeVarInt(p.gravada);
                    buf.writeOptional(p.pose, PoseDeEstatua.CODEC);
                },
                buf -> new Estatua(buf.readUUID(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                        buf.readOptional(PoseDeEstatua.CODEC)));

        @Override
        public Type<Estatua> type() {
            return TYPE;
        }
    }

    /** O jogo de quem esta endurecendo conta a pose exata em que cada parte travou. */
    public record MinhaPose(int etapa, PoseDeEstatua pose) implements CustomPacketPayload {
        public static final Type<MinhaPose> TYPE = tipo("sculk_minha_pose");
        public static final StreamCodec<FriendlyByteBuf, MinhaPose> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.etapa);
                    PoseDeEstatua.CODEC.encode(buf, p.pose);
                },
                buf -> new MinhaPose(buf.readVarInt(), PoseDeEstatua.CODEC.decode(buf)));

        @Override
        public Type<MinhaPose> type() {
            return TYPE;
        }
    }

    /** A cabeca da estatua: 0 olha, 1 solta (olha e fala), 2 congelada. {@code animar}: mudou agora. */
    public record Cabeca(UUID jogador, int modo, boolean animar) implements CustomPacketPayload {
        public static final Type<Cabeca> TYPE = tipo("sculk_cabeca");
        public static final StreamCodec<FriendlyByteBuf, Cabeca> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUUID(p.jogador);
                    buf.writeVarInt(p.modo);
                    buf.writeBoolean(p.animar);
                },
                buf -> new Cabeca(buf.readUUID(), buf.readVarInt(), buf.readBoolean()));

        @Override
        public Type<Cabeca> type() {
            return TYPE;
        }
    }

    /** A libertacao desta estatua comecou. */
    public record Cura(UUID jogador) implements CustomPacketPayload {
        public static final Type<Cura> TYPE = tipo("sculk_cura");
        public static final StreamCodec<FriendlyByteBuf, Cura> CODEC =
                StreamCodec.of((buf, p) -> buf.writeUUID(p.jogador), buf -> new Cura(buf.readUUID()));

        @Override
        public Type<Cura> type() {
            return TYPE;
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> tipo(String nome) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, nome));
    }

    public static void registrar(PayloadRegistrar registro) {
        registro.playToClient(Chao.TYPE, Chao.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> br.csmp.core.sculk.SculkNoChao.mancha(p)));
        registro.playToClient(Tela.TYPE, Tela.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> br.csmp.core.sculk.TelaSculk.definir(p.ligada())));
        registro.playToClient(Estatua.TYPE, Estatua.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> br.csmp.core.sculk.EstatuaCliente.receber(p)));
        registro.playToClient(Cabeca.TYPE, Cabeca.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> br.csmp.core.sculk.EstatuaCliente.cabeca(p)));
        registro.playToClient(Cura.TYPE, Cura.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> br.csmp.core.sculk.EstatuaCliente.cura(p.jogador())));
        registro.playToServer(MinhaPose.TYPE, MinhaPose.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof net.minecraft.server.level.ServerPlayer jogador) {
                br.csmp.core.sculk.EstatuaSculk.guardarPose(jogador, p.etapa(), p.pose());
            }
        }));
    }
}
