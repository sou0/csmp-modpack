package br.csmp.core.mixin;

import br.csmp.core.musica.RelogioDaMusica;
import immersive_melodies.resources.Melody;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** O ponto da musica vem do relogio do computador, nao dos ticks do mundo (que voltam para tras com lag). */
@Pseudo
@Mixin(targets = "immersive_melodies.client.MelodyProgress", remap = false)
public abstract class MusicaRelogioMixin {
    @Shadow long time;
    @Shadow long loop;
    @Shadow @Final Map<Integer, Integer> lastIndex;

    @Shadow
    abstract long getStartTime();

    @Shadow
    public abstract ResourceLocation getCurrentlyPlaying();

    @Shadow
    public abstract Melody getMelody();

    @Inject(method = "updateTime", at = @At("HEAD"), cancellable = true)
    private void csmp$tempoReal(long tickAtual, CallbackInfo info) {
        long decorrido = RelogioDaMusica.posicao(getCurrentlyPlaying(), getStartTime(), tickAtual);
        int duracao = getMelody().getLength();
        if (duracao > 0) {
            long volta = decorrido / duracao;
            if (this.loop != volta) {
                this.loop = volta;
                this.lastIndex.clear();
            }
            this.time = decorrido % duracao;
        } else {
            this.time = decorrido;
        }
        info.cancel();
    }
}
