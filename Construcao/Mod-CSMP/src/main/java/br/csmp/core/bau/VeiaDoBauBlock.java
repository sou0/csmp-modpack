package br.csmp.core.bau;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A veia rasteira que o baú de sculk deixa em cima do que foi construído. */
public class VeiaDoBauBlock extends Block {
    private static final VoxelShape FORMA = Block.box(0, 0, 0, 16, 1, 16);

    public VeiaDoBauBlock(Properties propriedades) {
        super(propriedades);
    }

    @Override
    protected VoxelShape getShape(BlockState estado, BlockGetter mundo, BlockPos pos, CollisionContext contexto) {
        return FORMA;
    }
}
