package br.csmp.core.paz;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/** Uma casa da porta do Profeta: invisivel (quem desenha e o renderizador da porta) e solida enquanto ela fecha. */
public class VaoPortaBlock extends Block {
    public VaoPortaBlock(BlockBehaviour.Properties propriedades) {
        super(propriedades);
    }

    @Override
    protected RenderShape getRenderShape(BlockState estado) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState estado, BlockGetter nivel, BlockPos pos) {
        return true;
    }

    @Override
    protected float getShadeBrightness(BlockState estado, BlockGetter nivel, BlockPos pos) {
        return 1.0F;
    }
}
