package br.csmp.core.radio;

import br.csmp.core.CsmpMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Recados do radio: abrir o painel da base, e a frequencia e o microfone dela. */
public final class RadioPayloads {
    private RadioPayloads() {}

    /** Servidor -> cliente: abre o painel da base com a frequencia atual e quantas outras bases estao nela. */
    public record AbrirBase(BlockPos pos, int freq, int outras, boolean microfone) implements CustomPacketPayload {
        public static final Type<AbrirBase> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "radio_abrir_base"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AbrirBase> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, AbrirBase::pos, ByteBufCodecs.VAR_INT, AbrirBase::freq, ByteBufCodecs.VAR_INT, AbrirBase::outras,
                ByteBufCodecs.BOOL, AbrirBase::microfone,
                AbrirBase::new);

        @Override
        public Type<AbrirBase> type() {
            return TYPE;
        }
    }

    /** Cliente -> servidor: nova frequencia da base e se o microfone dela esta aberto. */
    public record SintonizarBase(BlockPos pos, int freq, boolean microfone) implements CustomPacketPayload {
        public static final Type<SintonizarBase> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "radio_sintonizar_base"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SintonizarBase> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SintonizarBase::pos, ByteBufCodecs.VAR_INT, SintonizarBase::freq,
                ByteBufCodecs.BOOL, SintonizarBase::microfone, SintonizarBase::new);

        @Override
        public Type<SintonizarBase> type() {
            return TYPE;
        }
    }

    public static void registrar(PayloadRegistrar registro) {
        registro.playToClient(AbrirBase.TYPE, AbrirBase.CODEC, (p, ctx) -> ctx.enqueueWork(() -> RadioCliente.abrirBase(p)));
        registro.playToServer(SintonizarBase.TYPE, SintonizarBase.CODEC, (p, ctx) -> ctx.enqueueWork(() -> sintonizarBase(p, ctx)));
    }

    private static void sintonizarBase(SintonizarBase p, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer jogador) || jogador.getServer() == null) {
            return;
        }
        var nivel = jogador.serverLevel();
        if (jogador.distanceToSqr(p.pos().getCenter()) > 8.0D * 8.0D || !nivel.isLoaded(p.pos())
                || !nivel.getBlockState(p.pos()).is(br.csmp.core.CsmpRegistro.MARCO_PUREZA.get())) {
            return;
        }
        int freq = Frequencia.limitar(p.freq());
        BasesDeRadio bases = BasesDeRadio.de(jogador.getServer());
        boolean mudouFreq = bases.freqEm(nivel.dimension(), p.pos()) != freq;
        bases.definir(nivel.dimension(), p.pos(), freq);
        boolean mudouMicrofone = RedeDeRadio.microfone(nivel.dimension(), p.pos(), p.microfone());
        if (mudouFreq) {
            nivel.playSound(null, p.pos(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.5F,
                    1.2F + (freq - Frequencia.MINIMA) / 400.0F);
        }
        if (mudouMicrofone) {
            nivel.playSound(null, p.pos(), SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, p.microfone() ? 1.5F : 0.9F);
            jogador.displayClientMessage(Component.literal(p.microfone()
                    ? "Microfone aberto: quem falar perto da base sai em " + Frequencia.texto(freq) + "."
                    : "Microfone da base fechado.").withStyle(p.microfone() ? ChatFormatting.RED : ChatFormatting.GRAY), true);
        }
    }
}
