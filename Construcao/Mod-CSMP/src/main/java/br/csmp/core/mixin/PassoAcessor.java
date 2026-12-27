package br.csmp.core.mixin;

import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Para a estatua de sculk parar no meio do passo tambem para os resource packs de animacao. */
@Mixin(WalkAnimationState.class)
public interface PassoAcessor {
    @Accessor("speedOld")
    void csmp$velocidadeAntes(float v);

    @Accessor("speed")
    void csmp$velocidade(float v);

    @Accessor("position")
    void csmp$posicao(float v);
}
