package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.joml.Vector3f;

/** Recados do time da Pureza entre servidor e cliente. */
public final class PuroPayloads {
    private PuroPayloads() {}

    /** O nivel de cada Puro escolhido (1 a 4). Vai sempre a lista inteira. */
    public record Niveis(Map<UUID, Integer> niveis) implements CustomPacketPayload {
        public static final Type<Niveis> TYPE = tipo("puro_niveis");
        public static final StreamCodec<FriendlyByteBuf, Niveis> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeMap(p.niveis, (b, id) -> b.writeUUID(id), (b, n) -> b.writeVarInt(n)),
                buf -> new Niveis(buf.readMap(HashMap::new, b -> b.readUUID(), b -> b.readVarInt())));

        @Override
        public Type<Niveis> type() {
            return TYPE;
        }
    }

    /** Um feixe do ceu mais grosso que o do teleporte ({@code forca} vezes). */
    public record FeixeForte(double x, double base, double z, int ticks, float forca) implements CustomPacketPayload {
        public static final Type<FeixeForte> TYPE = tipo("puro_feixe");
        public static final StreamCodec<FriendlyByteBuf, FeixeForte> CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, FeixeForte::x, ByteBufCodecs.DOUBLE, FeixeForte::base, ByteBufCodecs.DOUBLE, FeixeForte::z,
                ByteBufCodecs.VAR_INT, FeixeForte::ticks, ByteBufCodecs.FLOAT, FeixeForte::forca, FeixeForte::new);

        @Override
        public Type<FeixeForte> type() {
            return TYPE;
        }
    }

    /** A estrela cadente que traz quem chega: do ceu (dx, alto, dz a partir do chao) ate (x, base, z) em {@code ticks}. */
    public record Cadente(double x, double base, double z, Vector3f ceu, int ticks, int quem) implements CustomPacketPayload {
        public static final Type<Cadente> TYPE = tipo("puro_cadente");
        public static final StreamCodec<FriendlyByteBuf, Cadente> CODEC = StreamCodec.of(
                (b, p) -> b.writeDouble(p.x).writeDouble(p.base).writeDouble(p.z).writeFloat(p.ceu.x).writeFloat(p.ceu.y).writeFloat(p.ceu.z).writeInt(p.ticks).writeInt(p.quem),
                b -> new Cadente(b.readDouble(), b.readDouble(), b.readDouble(), new Vector3f(b.readFloat(), b.readFloat(), b.readFloat()), b.readInt(), b.readInt()));

        /** Onde ela esta no tick {@code t}: cai cada vez mais depressa. */
        public Vec3 em(float t) {
            double k = Math.max(0.0D, Math.min(1.0D, t / ticks)), falta = 1.0D - k * k;
            return new Vec3(x + ceu.x * falta, base + ceu.y * falta, z + ceu.z * falta);
        }

        @Override
        public Type<Cadente> type() {
            return TYPE;
        }
    }

    /** O que um Puro esta fazendo com o corpo: {@link PuroPoderes#ASCENDE}, RAIO ou CANALIZA, por {@code ticks} (0 = parou). */
    public record Acao(int jogador, int qual, int ticks) implements CustomPacketPayload {
        public static final Type<Acao> TYPE = tipo("puro_acao");
        public static final StreamCodec<FriendlyByteBuf, Acao> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Acao::jogador, ByteBufCodecs.VAR_INT, Acao::qual, ByteBufCodecs.VAR_INT, Acao::ticks, Acao::new);

        @Override
        public Type<Acao> type() {
            return TYPE;
        }
    }

    /** So para o proprio Puro: ticks de recarga e ticks ainda ativos de cada poder, na ordem de {@link PuroPoderes}. */
    public record Estado(List<Integer> recargas, List<Integer> ativos) implements CustomPacketPayload {
        public static final Type<Estado> TYPE = tipo("puro_estado");
        public static final StreamCodec<FriendlyByteBuf, Estado> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)), Estado::recargas,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)), Estado::ativos, Estado::new);

        @Override
        public Type<Estado> type() {
            return TYPE;
        }
    }

    /** Um lugar para onde o Puro pode ir. {@code tipo}: 0 Voz da Pureza, 1 jogador. */
    public record Destino(int tipo, String id, String nome, String onde) {
        static final StreamCodec<FriendlyByteBuf, Destino> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Destino::tipo, ByteBufCodecs.STRING_UTF8, Destino::id,
                ByteBufCodecs.STRING_UTF8, Destino::nome, ByteBufCodecs.STRING_UTF8, Destino::onde, Destino::new);
    }

    /** Abre a tela de destinos. */
    public record Destinos(List<Destino> todos) implements CustomPacketPayload {
        public static final Type<Destinos> TYPE = PuroPayloads.tipo("puro_destinos");
        public static final StreamCodec<FriendlyByteBuf, Destinos> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeCollection(p.todos, (b, d) -> Destino.CODEC.encode(b, d)),
                buf -> new Destinos(buf.readCollection(ArrayList::new, b -> Destino.CODEC.decode(b))));

        @Override
        public Type<Destinos> type() {
            return TYPE;
        }
    }

    /** Cliente -> servidor: a tecla de um poder. O servidor confere nivel e recarga. */
    public record Poder(int qual) implements CustomPacketPayload {
        public static final Type<Poder> TYPE = tipo("puro_poder");
        public static final StreamCodec<FriendlyByteBuf, Poder> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Poder::qual, Poder::new);

        @Override
        public Type<Poder> type() {
            return TYPE;
        }
    }

    /** Cliente -> servidor: o destino escolhido na tela. */
    public record Ir(int tipo, String id) implements CustomPacketPayload {
        public static final Type<Ir> TYPE = PuroPayloads.tipo("puro_ir");
        public static final StreamCodec<FriendlyByteBuf, Ir> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ir::tipo, ByteBufCodecs.STRING_UTF8, Ir::id, Ir::new);

        @Override
        public Type<Ir> type() {
            return TYPE;
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> tipo(String nome) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, nome));
    }

    public static void registrar(PayloadRegistrar registro) {
        registro.playToClient(Niveis.TYPE, Niveis.CODEC, (p, ctx) -> ctx.enqueueWork(() -> PuroCliente.niveis(p.niveis())));
        registro.playToClient(FeixeForte.TYPE, FeixeForte.CODEC, (p, ctx) -> ctx.enqueueWork(() ->
                FeixeCliente.feixe(new PurezaPayloads.Feixe(p.x(), p.base(), p.z(), p.ticks()), p.forca())));
        registro.playToClient(Cadente.TYPE, Cadente.CODEC, (p, ctx) -> ctx.enqueueWork(() -> LuzesCliente.cadente(p)));
        registro.playToClient(Acao.TYPE, Acao.CODEC, (p, ctx) -> ctx.enqueueWork(() -> PuroCliente.acao(p)));
        registro.playToClient(Estado.TYPE, Estado.CODEC, (p, ctx) -> ctx.enqueueWork(() -> PuroCliente.estado(p)));
        registro.playToClient(Destinos.TYPE, Destinos.CODEC, (p, ctx) -> ctx.enqueueWork(() -> PuroTela.abrir(p.todos())));
        registro.playToServer(Poder.TYPE, Poder.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer jogador) {
                PuroPoderes.tecla(jogador, p.qual());
            }
        }));
        registro.playToServer(Ir.TYPE, Ir.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer jogador) {
                PuroPoderes.ir(jogador, p.tipo(), p.id());
            }
        }));
    }
}
