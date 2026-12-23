package br.csmp.core.sculk;

import br.csmp.core.CsmpRegistro;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * O sculk do CSMP, com o mesmo desenho do corpo da estatua: escuro, com raizes acesas por onde corre a luz. E o que o
 * Tremor e a estatua espalham, no lugar do sculk comum do jogo. Tres desenhos de raiz (0 a 2) e um no que pulsa (3).
 */
public class SculkVivoBlock extends Block {
    public static final IntegerProperty DESENHO = IntegerProperty.create("desenho", 0, 3);

    public SculkVivoBlock(BlockBehaviour.Properties propriedades) {
        super(propriedades);
        registerDefaultState(this.stateDefinition.any().setValue(DESENHO, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> construtor) {
        construtor.add(DESENHO);
    }

    /** O desenho de cada lugar e sempre o mesmo, para nao piscar de um quadro para o outro. */
    public static BlockState em(BlockPos pos) {
        int n = (int) (pos.asLong() * 0x9E3779B97F4A7C15L >>> 56);
        return CsmpRegistro.SCULK_VIVO.get().defaultBlockState().setValue(DESENHO, n < 9 ? 3 : n % 3);
    }

    public static boolean eh(BlockState estado) {
        return estado.is(CsmpRegistro.SCULK_VIVO.get());
    }
}
