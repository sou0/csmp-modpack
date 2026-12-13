package br.csmp.core.mixin;

import br.csmp.core.musica.RelogioDoServidor;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Conta ao relogio do servidor quando uma musica comeca, pausa, continua e segue tocando. */
@Pseudo
@Mixin(targets = "immersive_melodies.item.InstrumentItem", remap = false)
public abstract class MusicaInstrumentoMixin {
    @Shadow @Final public static DataComponentType<Long> START_TIME;
    @Shadow @Final public static DataComponentType<Long> PAUSED_TIME;

    @Shadow
    public static ResourceLocation getMelody(ItemStack item) {
        throw new AssertionError();
    }

    @Shadow
    public abstract boolean isPlaying(ItemStack item);

    /** O inicio guardado antes de continuar (so a thread do servidor passa aqui). */
    @Unique
    private long csmp$inicioAntigo = -1L;

    @Inject(method = "play(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/resources/ResourceLocation;JLnet/minecraft/world/entity/Entity;)V",
            at = @At("TAIL"))
    private void csmp$comecou(ItemStack item, ResourceLocation melodia, long inicio, Entity quem, CallbackInfo info) {
        if (!quem.level().isClientSide) {
            RelogioDoServidor.comecou(quem, melodia, inicio, quem.level().getGameTime());
        }
    }

    @Inject(method = "play(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;)V", at = @At("HEAD"))
    private void csmp$antesDeContinuar(ItemStack item, Level mundo, CallbackInfo info) {
        csmp$inicioAntigo = !mundo.isClientSide && item.has(PAUSED_TIME) ? item.getOrDefault(START_TIME, 0L) : -1L;
    }

    @Inject(method = "play(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;)V", at = @At("TAIL"))
    private void csmp$continuou(ItemStack item, Level mundo, CallbackInfo info) {
        if (csmp$inicioAntigo >= 0L) {
            RelogioDoServidor.continuou(getMelody(item), csmp$inicioAntigo, item.getOrDefault(START_TIME, 0L), mundo.getGameTime());
            csmp$inicioAntigo = -1L;
        }
    }

    @Inject(method = "pause", at = @At("HEAD"))
    private void csmp$pausou(ItemStack item, Level mundo, CallbackInfo info) {
        if (!mundo.isClientSide && isPlaying(item)) {
            RelogioDoServidor.pausou(getMelody(item), item.getOrDefault(START_TIME, 0L), mundo.getGameTime());
        }
    }

    @Inject(method = "inventoryServerTick", at = @At("HEAD"))
    private void csmp$segueTocando(ItemStack item, ServerLevel mundo, LivingEntity quem, CallbackInfo info) {
        if (isPlaying(item)) {
            RelogioDoServidor.tocando(quem, getMelody(item), item.getOrDefault(START_TIME, 0L), mundo.getGameTime());
        }
    }
}
