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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Recados do radio: abrir o painel da base, sintonizar a base e ajustar o radio de mao. */
public final class RadioPayloads {
    private RadioPayloads() {}

    /** Servidor -> cliente: abre o painel da base com a frequencia atual e quantos radios estao nela. */
    public record AbrirBase(BlockPos pos, int freq, int ouvindo) implements CustomPacketPayload {
        public static final Type<AbrirBase> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "radio_abrir_base"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AbrirBase> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, AbrirBase::pos, ByteBufCodecs.VAR_INT, AbrirBase::freq, ByteBufCodecs.VAR_INT, AbrirBase::ouvindo,
                AbrirBase::new);

        @Override
        public Type<AbrirBase> type() {
            return TYPE;
        }
    }

    /** Cliente -> servidor: nova frequencia da base. */
    public record SintonizarBase(BlockPos pos, int freq) implements CustomPacketPayload {
        public static final Type<SintonizarBase> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "radio_sintonizar_base"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SintonizarBase> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, SintonizarBase::pos, ByteBufCodecs.VAR_INT, SintonizarBase::freq, SintonizarBase::new);

        @Override
        public Type<SintonizarBase> type() {
            return TYPE;
        }
    }

    /** Cliente -> servidor: frequencia e liga/desliga do radio na mao (0 principal, 1 a outra). */
    public record AjustarRadio(int mao, int freq, boolean ligado) implements CustomPacketPayload {
        public static final Type<AjustarRadio> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "radio_ajustar"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AjustarRadio> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, AjustarRadio::mao, ByteBufCodecs.VAR_INT, AjustarRadio::freq, ByteBufCodecs.BOOL, AjustarRadio::ligado,
                AjustarRadio::new);

        @Override
        public Type<AjustarRadio> type() {
            return TYPE;
        }
    }

    public static void registrar(PayloadRegistrar registro) {
        registro.playToClient(AbrirBase.TYPE, AbrirBase.CODEC, (p, ctx) -> ctx.enqueueWork(() -> RadioCliente.abrirBase(p)));
        registro.playToServer(SintonizarBase.TYPE, SintonizarBase.CODEC, (p, ctx) -> ctx.enqueueWork(() -> sintonizarBase(p, ctx)));
        registro.playToServer(AjustarRadio.TYPE, AjustarRadio.CODEC, (p, ctx) -> ctx.enqueueWork(() -> ajustarRadio(p, ctx)));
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
        BasesDeRadio.de(jogador.getServer()).definir(nivel.dimension(), p.pos(), freq);
        nivel.playSound(null, p.pos(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.5F, 1.2F + (freq - Frequencia.MINIMA) / 400.0F);
        jogador.displayClientMessage(Component.literal("📡 Base operando em " + Frequencia.texto(freq) + ".")
                .withStyle(ChatFormatting.AQUA), true);
    }

    private static void ajustarRadio(AjustarRadio p, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer jogador)) {
            return;
        }
        ItemStack item = jogador.getItemInHand(p.mao() == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
        if (!(item.getItem() instanceof RadioItem)) {
            return;
        }
        boolean antes = RadioItem.ligado(item);
        RadioItem.definir(item, p.freq(), p.ligado());
        if (antes != p.ligado()) {
            jogador.level().playSound(null, jogador.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.4F,
                    p.ligado() ? 1.5F : 0.9F);
        }
    }
}
