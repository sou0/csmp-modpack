package br.csmp.core.mixin;

import br.csmp.core.arauto.SculkAmigo;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No covil do Tremor, os que dormem nao acordam com Arautos e os filhotes so escolhem quem nao e Arauto. */
@Pseudo
@Mixin(targets = "tremor.lair.WorldLairs", remap = false)
public abstract class TremorCovilArautoMixin {
    @ModifyExpressionValue(method = "nearest", require = 0, at = @At(value = "INVOKE",
            target = "Ltremor/lair/WorldLairs;party(Lnet/minecraft/server/level/ServerLevel;Ltremor/lair/WorldLairData$Lair;Ltremor/lair/WorldLairs$Live;)Ljava/util/List;"))
    private static List<ServerPlayer> csmp$semArautos(List<ServerPlayer> perto) {
        return perto.stream().filter(p -> !SculkAmigo.ignora(p)).toList();
    }

    @Inject(method = "dug", at = @At("HEAD"), cancellable = true, require = 0)
    private static void csmp$cavarNaoAcorda(ServerLevel nivel, @Coerce Object dorminhoco, ServerPlayer quem, CallbackInfo info) {
        if (SculkAmigo.ignora(quem)) {
            info.cancel();
        }
    }

    @Inject(method = "disturbed", at = @At("HEAD"), cancellable = true, require = 0)
    private static void csmp$passoNaoAcorda(ServerLevel nivel, @Coerce Object covil, @Coerce Object vivo,
            @Coerce Object dorminhoco, ServerPlayer quem, long agora, String como, String estado, CallbackInfo info) {
        if (SculkAmigo.ignora(quem)) {
            info.cancel();
        }
    }
}
