package br.csmp.core.mixin;

import net.minecraft.client.CloudStatus;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Na nevoa da Floresta das Betulas as nuvens 3D do Create Sky sao desligadas (ClientCaos), e ai apareciam as nuvens
 * normais do jogo no lugar: blocos brancos que nao entram na nevoa, aparecendo e sumindo na borda dela. Aqui as
 * nuvens normais tambem somem enquanto a nevoa estiver presente.
 */
@Mixin(Options.class)
public abstract class NuvensNevoaMixin {
    @Inject(method = "getCloudsType", at = @At("RETURN"), cancellable = true)
    private void csmp$semNuvensNaNevoa(CallbackInfoReturnable<CloudStatus> retorno) {
        if (br.csmp.core.ClientCaos.nuvensEscondidas()) {
            retorno.setReturnValue(CloudStatus.OFF);
        }
    }
}
