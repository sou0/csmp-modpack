package br.csmp.core.mixin;

import br.csmp.core.tremorsculk.CrateraSculk;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tremor.config.TremorConfig;
import tremor.hollow.HollowEvent;

/** A pessoa perdeu e o buraco ficou pronto: ele vira um buraco de sculk. */
@Pseudo
@Mixin(targets = "tremor.awakening.Outcomes", remap = false)
public abstract class TremorCrateraMixin {
    @Inject(method = "takeIn", at = @At("HEAD"), require = 0)
    private static void csmp$buracoDeSculk(MinecraftServer servidor, UUID id, HollowEvent evento, @Coerce Object buraco,
            CallbackInfo info) {
        if (buraco == null) {
            return;
        }
        ServerLevel nivel = servidor.getLevel(evento.origin().dimension());
        if (nivel != null) {
            CrateraSculk.transformar(nivel, evento.origin().blockPos(),
                    TremorConfig.COMMON.awakening.craterRadius.get(), TremorConfig.COMMON.awakening.craterDepth.get());
        }
    }
}
