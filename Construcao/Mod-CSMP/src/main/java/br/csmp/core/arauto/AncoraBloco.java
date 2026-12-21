package br.csmp.core.arauto;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * O bloco da Ancora Solar: da corpo e luz ao obelisco, que quem desenha e a {@link AncoraEntity}. Nao se quebra durante
 * o cerco. Como a entidade nao e salva no mundo, o bloco confere de segundo em segundo se ela ainda existe e some
 * sozinho quando o cerco acaba ou o servidor reinicia.
 */
public class AncoraBloco extends Block {
    private static final VoxelShape FORMA = Block.box(2, 0, 2, 14, 16, 14);
    private static final int CONFERIR = 20;

    public AncoraBloco(Properties p) {
        super(p);
    }

    @Override
    protected RenderShape getRenderShape(BlockState estado) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState estado, BlockGetter mundo, BlockPos pos, CollisionContext ctx) {
        return FORMA;
    }

    @Override
    protected void onPlace(BlockState estado, Level mundo, BlockPos pos, BlockState antes, boolean movido) {
        super.onPlace(estado, mundo, pos, antes, movido);
        mundo.scheduleTick(pos, this, CONFERIR);
    }

    @Override
    protected void tick(BlockState estado, ServerLevel mundo, BlockPos pos, RandomSource sorte) {
        if (mundo.getEntitiesOfClass(AncoraEntity.class, new AABB(pos)).isEmpty()) {
            mundo.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        } else {
            mundo.scheduleTick(pos, this, CONFERIR);
        }
    }
}
