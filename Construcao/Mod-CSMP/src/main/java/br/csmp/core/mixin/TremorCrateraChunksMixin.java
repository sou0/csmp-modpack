package br.csmp.core.mixin;

import br.csmp.core.tremorsculk.ChunksDoTremor;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A cratera do Tremor no Youer: segura os chunks dela carregados enquanto cava (ver {@link ChunksDoTremor}). */
@Pseudo
@Mixin(targets = "tremor.awakening.RealArea", remap = false)
public abstract class TremorCrateraChunksMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private int minChunkX;
    @Shadow @Final private int maxChunkX;
    @Shadow @Final private int minChunkZ;
    @Shadow @Final private int maxChunkZ;

    @Inject(method = "ready", at = @At("HEAD"), require = 0)
    private void csmp$forcaChunks(CallbackInfoReturnable<Boolean> ci) {
        ChunksDoTremor.forcar(this, this.level, this.minChunkX, this.minChunkZ, this.maxChunkX, this.maxChunkZ);
    }

    @Inject(method = "release", at = @At("HEAD"), require = 0)
    private void csmp$soltaChunks(CallbackInfo ci) {
        ChunksDoTremor.soltar(this);
    }
}
