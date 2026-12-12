package br.csmp.core.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Conserto dos radios do Simple Radio (4.6.7.10): o radio de mao guarda o OBJETO do jogador, mas so compara o UUID.
 * Depois de relogar ou morrer o jogador e um objeto novo, o radio continua "ativo" no antigo (a voz fica presa no lugar
 * onde a pessoa estava, ou nao chega) e so voltava soltando e pegando o item. A limpeza do proprio mod roda a cada
 * segundo: aqui ela passa a descartar tambem o radio cujo dono ja saiu do mundo, e o item se registra de novo sozinho.
 * Sem o mod instalado, o mixin nao faz nada.
 */
@Pseudo
@Mixin(targets = "com.codinglitch.simpleradio.radio.RadioRouter", remap = false)
public abstract class RadioDonoSaiuMixin {
    @Shadow
    public Entity owner;

    @Shadow
    public abstract void invalidate();

    @Inject(method = "validate()Z", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void csmp$donoSaiu(CallbackInfoReturnable<Boolean> resposta) {
        if (owner != null && owner.isRemoved()) {
            invalidate();
            resposta.setReturnValue(false);
        }
    }
}
