package br.csmp.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * O lugar para onde o tremor leva (o "hollow") e uma copia do terreno. A copia vem tomada de sculk: a rocha e a
 * terra viram sculk em manchas grandes. So a copia descartavel muda; o mundo de verdade continua igual.
 */
@Pseudo
@Mixin(targets = "tremor.hollow.TerrainCopier", remap = false)
public abstract class TremorBarrigaSculkMixin {
    @WrapOperation(method = "write", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState csmp$barrigaDeSculk(LevelChunkSection secao, int x, int y, int z, BlockState estado,
            Operation<BlockState> original, @Local(argsOnly = true) LevelChunk chunk) {
        if (estado.canOcclude() && !estado.hasBlockEntity()
                && (estado.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || estado.is(net.minecraft.tags.BlockTags.DIRT)
                        || estado.is(Blocks.SAND) || estado.is(Blocks.SANDSTONE) || estado.is(Blocks.GRAVEL))) {
            int gx = chunk.getPos().getMinBlockX() + x;
            int gz = chunk.getPos().getMinBlockZ() + z;
            double onda = Math.sin(gx * 0.31D + y * 0.17D) + Math.sin(gz * 0.27D - y * 0.29D) + Math.sin((gx + gz) * 0.13D);
            long miudo = (gx * 73856093L ^ y * 19349663L ^ gz * 83492791L) & 15L;
            if (onda + miudo * 0.09D > -0.35D) {
                estado = br.csmp.core.sculk.SculkVivoBlock.em(new net.minecraft.core.BlockPos(gx, y, gz));
            }
        }
        return original.call(secao, x, y, z, estado);
    }
}
