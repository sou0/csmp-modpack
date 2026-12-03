package br.csmp.core.mixin;

import br.csmp.core.vazio.ChaoVazioBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * No chao do Vazio os dois sons saem juntos: o de terra (o passo comum do bloco) e o especial por cima, no mesmo
 * instante, porque ambos nascem do mesmo passo do jogo.
 */
@Mixin(Entity.class)
public abstract class PassoVazioMixin {
    @Inject(method = "playStepSound(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V",
            at = @At("HEAD"))
    private void csmp$passoDoVazio(BlockPos pos, BlockState estado, CallbackInfo info) {
        if (estado.getBlock() instanceof ChaoVazioBlock) {
            ChaoVazioBlock.somEspecial((Entity) (Object) this);
        }
    }
}
