package br.csmp.core.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SculkVeinBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * O corpo do tremor e feito dos blocos do chao, desenhados deslocados no cliente. Aqui eles sao desenhados como
 * sculk: o monstro fica com cara de sculk e, como o mundo nao muda, nada fica para tras quando ele passa.
 */
@Pseudo
@Mixin(targets = "tremor.client.render.DeformationRenderer", remap = false)
public abstract class TremorBlocoSculkMixin {
    @ModifyVariable(method = "bakeInto", at = @At("HEAD"), argsOnly = true, require = 0)
    private static BlockState csmp$viraSculk(BlockState estado, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) BlockPos pos) {
        if (estado == null || estado.isAir() || !estado.getFluidState().isEmpty()) {
            return estado;
        }
        if (estado.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                || !estado.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) {
            long h = pos.asLong() * 0x9E3779B97F4A7C15L >>> 56;
            return h < 9 ? Blocks.SCULK_CATALYST.defaultBlockState() : Blocks.SCULK.defaultBlockState();
        }
        // capim, flores e o que mais estiver em cima vira veia de sculk
        return Blocks.SCULK_VEIN.defaultBlockState().setValue(SculkVeinBlock.getFaceProperty(Direction.DOWN), true);
    }
}
