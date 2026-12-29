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
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Recados do Voto do Arauto entre servidor e cliente. */
public final class ArautoPayloads {
    private ArautoPayloads() {}

    /** O nivel de cada Arauto (1 a 4). Quem nao esta na lista e Puro. Vai sempre a lista inteira. */
    public record Niveis(Map<UUID, Integer> niveis) implements CustomPacketPayload {
        public static final Type<Niveis> TYPE = tipo("arauto_niveis");
        public static final StreamCodec<FriendlyByteBuf, Niveis> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeMap(p.niveis, (b, id) -> b.writeUUID(id), (b, n) -> b.writeVarInt(n)),
                buf -> new Niveis(buf.readMap(HashMap::new, b -> b.readUUID(), b -> b.readVarInt())));

        @Override
        public Type<Niveis> type() {
            return TYPE;
        }
    }

    /** Os tentaculos da Mao comecam a subir pelo braco deste jogador (animacao do corpo para quem estiver perto). */
    public record Pacto(int jogador, int mao) implements CustomPacketPayload {
        public static final Type<Pacto> TYPE = tipo("arauto_pacto");
        public static final StreamCodec<FriendlyByteBuf, Pacto> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Pacto::jogador, ByteBufCodecs.VAR_INT, Pacto::mao, Pacto::new);

        @Override
        public Type<Pacto> type() {
            return TYPE;
        }
    }

    /** A tela de quem fez o pacto fica preta, so com o som de algo crescendo. */
    public record Escuro(int ticks) implements CustomPacketPayload {
        public static final Type<Escuro> TYPE = tipo("arauto_escuro");
        public static final StreamCodec<FriendlyByteBuf, Escuro> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Escuro::ticks, Escuro::new);

        @Override
        public Type<Escuro> type() {
            return TYPE;
        }
    }

    /** Cliente -> servidor: o Arauto de nivel 4 apertou a tecla do grito sonico. */
    public record Grito() implements CustomPacketPayload {
        public static final Type<Grito> TYPE = tipo("arauto_grito");
        public static final StreamCodec<FriendlyByteBuf, Grito> CODEC = StreamCodec.unit(new Grito());

        @Override
        public Type<Grito> type() {
            return TYPE;
        }
    }

    /** Cliente -> servidor: a tecla do farol (0), da arena (1), do disfarce (2) ou da telepatia (3). O servidor confere nivel e recarga. */
    public record Poder(int qual) implements CustomPacketPayload {
        public static final Type<Poder> TYPE = tipo("arauto_poder");
        public static final StreamCodec<FriendlyByteBuf, Poder> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Poder::qual, Poder::new);

        @Override
        public Type<Poder> type() {
            return TYPE;
        }
    }

    /**
     * Os Monolitos de pe no mundo de quem recebe (para a noite em volta, o feixe, a cupula e a barra do cerco), quantos
     * ja cairam e se ha uma Vigilia (ceu escurecido) acontecendo.
     */
    public record Monolitos(java.util.List<Ponto> pontos, int derrotados, int vigilia) implements CustomPacketPayload {
        public record Ponto(String nome, float x, float y, float z, float altura, int estado, float cerco, int segundos, boolean escudo,
                            int ancoras) {
            static final StreamCodec<FriendlyByteBuf, Ponto> CODEC = StreamCodec.of((buf, p) -> {
                buf.writeUtf(p.nome);
                buf.writeFloat(p.x);
                buf.writeFloat(p.y);
                buf.writeFloat(p.z);
                buf.writeFloat(p.altura);
                buf.writeVarInt(p.estado);
                buf.writeFloat(p.cerco);
                buf.writeVarInt(p.segundos);
                buf.writeBoolean(p.escudo);
                buf.writeVarInt(p.ancoras);
            }, buf -> new Ponto(buf.readUtf(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(),
                    buf.readFloat(), buf.readVarInt(), buf.readBoolean(), buf.readVarInt()));
        }

        public static final Type<Monolitos> TYPE = tipo("arauto_monolitos");
        public static final StreamCodec<FriendlyByteBuf, Monolitos> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.pontos.size());
            for (Ponto o : p.pontos) {
                Ponto.CODEC.encode(buf, o);
            }
            buf.writeVarInt(p.derrotados);
            buf.writeVarInt(p.vigilia);
        }, buf -> {
            int n = buf.readVarInt();
            java.util.List<Ponto> l = new java.util.ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                l.add(Ponto.CODEC.decode(buf));
            }
            return new Monolitos(l, buf.readVarInt(), buf.readVarInt());
        });

        @Override
        public Type<Monolitos> type() {
            return TYPE;
        }
    }

    /** O ultimo Monolito caiu: aurora no ceu por {@code ticks}. */
    public record Aurora(int ticks) implements CustomPacketPayload {
        public static final Type<Aurora> TYPE = tipo("arauto_aurora");
        public static final StreamCodec<FriendlyByteBuf, Aurora> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Aurora::ticks, Aurora::new);

        @Override
        public Type<Aurora> type() {
            return TYPE;
        }
    }

    /** Os Arautos caidos no Juizo (ids de entidade): o cliente os deita no chao. Lista vazia: ninguem. */
    public record Caidos(java.util.List<Integer> ids) implements CustomPacketPayload {
        public static final Type<Caidos> TYPE = tipo("arauto_caidos");
        public static final StreamCodec<FriendlyByteBuf, Caidos> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Caidos::ids, Caidos::new);

        @Override
        public Type<Caidos> type() {
            return TYPE;
        }
    }

    /** Animacao do corpo de um Arauto: 0 erguer a arena, 1 canhao sonico. */
    public record Gesto(int jogador, int qual) implements CustomPacketPayload {
        public static final Type<Gesto> TYPE = tipo("arauto_gesto");
        public static final StreamCodec<FriendlyByteBuf, Gesto> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Gesto::jogador, ByteBufCodecs.VAR_INT, Gesto::qual, Gesto::new);

        @Override
        public Type<Gesto> type() {
            return TYPE;
        }
    }

    /** O casulo da transformacao comeca neste jogador ({@code comeca} falso: foi interrompido). */
    public record Casca(int jogador, boolean comeca) implements CustomPacketPayload {
        public static final Type<Casca> TYPE = tipo("arauto_casulo");
        public static final StreamCodec<FriendlyByteBuf, Casca> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Casca::jogador, ByteBufCodecs.BOOL, Casca::comeca, Casca::new);

        @Override
        public Type<Casca> type() {
            return TYPE;
        }
    }

    /** Quanto falta (ticks) para cada poder do Arauto, e o farol escolhido ("" se nao ha nenhum). So para a HUD dele. */
    public record Recargas(int grito, int farol, int arena, String nomeFarol) implements CustomPacketPayload {
        public static final Type<Recargas> TYPE = tipo("arauto_recargas");
        public static final StreamCodec<FriendlyByteBuf, Recargas> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Recargas::grito, ByteBufCodecs.VAR_INT, Recargas::farol,
                ByteBufCodecs.VAR_INT, Recargas::arena, ByteBufCodecs.STRING_UTF8, Recargas::nomeFarol, Recargas::new);

        @Override
        public Type<Recargas> type() {
            return TYPE;
        }
    }

    /** A trilha para quem esta na arena: 1 = so silencio (abertura, morte), 2 = tambores. Repetido a cada segundo. */
    public record TrilhaArena(int qual) implements CustomPacketPayload {
        public static final Type<TrilhaArena> TYPE = tipo("arauto_trilha_arena");
        public static final StreamCodec<FriendlyByteBuf, TrilhaArena> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, TrilhaArena::qual, TrilhaArena::new);

        @Override
        public Type<TrilhaArena> type() {
            return TYPE;
        }
    }

    /** Quem esta com as marcas escondidas agora. Vai sempre a lista inteira. */
    public record Disfarces(java.util.List<UUID> quem) implements CustomPacketPayload {
        public static final Type<Disfarces> TYPE = tipo("arauto_disfarces");
        public static final StreamCodec<FriendlyByteBuf, Disfarces> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeCollection(p.quem, (b, id) -> b.writeUUID(id)),
                buf -> new Disfarces(buf.readList(b -> b.readUUID())));

        @Override
        public Type<Disfarces> type() {
            return TYPE;
        }
    }

    /** So para o quadro do proprio Arauto: ticks de disfarce que restam, da recarga dele, e a telepatia. */
    public record Oculto(int disfarce, int recarga, boolean telepatia, int ouvintes) implements CustomPacketPayload {
        public static final Type<Oculto> TYPE = tipo("arauto_oculto");
        public static final StreamCodec<FriendlyByteBuf, Oculto> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Oculto::disfarce, ByteBufCodecs.VAR_INT, Oculto::recarga,
                ByteBufCodecs.BOOL, Oculto::telepatia, ByteBufCodecs.VAR_INT, Oculto::ouvintes, Oculto::new);

        @Override
        public Type<Oculto> type() {
            return TYPE;
        }
    }

    /** Manda so a quem ja tem uma versao do mod que conhece este recado. */
    public static void enviar(net.minecraft.server.level.ServerPlayer p, CustomPacketPayload recado) {
        if (p.connection != null && p.connection.hasChannel(recado.type())) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, recado);
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> tipo(String nome) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, nome));
    }

    public static void registrar(PayloadRegistrar registro) {
        registro.playToClient(Niveis.TYPE, Niveis.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ArautoCliente.niveis(p.niveis())));
        registro.playToClient(Pacto.TYPE, Pacto.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ArautoCliente.pacto(p.jogador(), p.mao())));
        registro.playToClient(Escuro.TYPE, Escuro.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ArautoCliente.escurecer(p.ticks())));
        registro.playToClient(Monolitos.TYPE, Monolitos.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> MundoCliente.monolitos(p)));
        registro.playToClient(Aurora.TYPE, Aurora.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> MundoCliente.aurora(p.ticks())));
        registro.playToClient(Gesto.TYPE, Gesto.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> Gestos.receber(p.jogador(), p.qual())));
        registro.playToClient(Caidos.TYPE, Caidos.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> MundoCliente.caidos(p.ids())));
        registro.playToClient(Casca.TYPE, Casca.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> CasuloCliente.casulo(p.jogador(), p.comeca())));
        registro.playToClient(Recargas.TYPE, Recargas.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> HudPoderes.recargas(p)));
        registro.playToClient(TrilhaArena.TYPE, TrilhaArena.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> br.csmp.core.ClientMusicaCaos.arena(p.qual())));
        registro.playToClient(Disfarces.TYPE, Disfarces.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> ArautoCliente.disfarces(p.quem())));
        registro.playToClient(Oculto.TYPE, Oculto.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> HudPoderes.oculto(p)));
        registro.playToServer(Poder.TYPE, Poder.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof net.minecraft.server.level.ServerPlayer jogador) {
                switch (p.qual()) {
                    case 0 -> FarolSculk.tecla(jogador);
                    case 1 -> ArenaSculk.tecla(jogador);
                    case 2 -> Disfarce.tecla(jogador);
                    case 3 -> Telepatia.tecla(jogador);
                    default -> { }
                }
            }
        }));
        registro.playToServer(Grito.TYPE, Grito.CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof net.minecraft.server.level.ServerPlayer jogador) {
                ArautoPoderes.grito(jogador);
            }
        }));
    }
}
