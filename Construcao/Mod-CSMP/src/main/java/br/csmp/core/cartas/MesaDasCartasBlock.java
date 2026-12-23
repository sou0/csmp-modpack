package br.csmp.core.cartas;

import br.csmp.core.CsmpRegistro;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * O Livro dos Guardioes (id antigo: mesa_das_cartas): um pulpito de madeira escura sobre base de pedra, com velas e uma
 * corrente, e um tomo grosso deitado no tampo (desenhado pelo {@link MesaRenderer}). Quem usa escreve aos administradores.
 */
public class MesaDasCartasBlock extends BaseEntityBlock {
    public static final MapCodec<MesaDasCartasBlock> CODEC = simpleCodec(MesaDasCartasBlock::new);
    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING =
            net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
    private static final VoxelShape FORMA = Shapes.or(
            Block.box(1, 0, 1, 15, 3, 15),
            Block.box(4.5, 3, 4.5, 11.5, 11, 11.5),
            Block.box(1, 11, 1, 15, 15, 15));

    public MesaDasCartasBlock(Properties propriedades) {
        super(propriedades);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    /** O lado baixo do tampo fica virado para quem pos o bloco. */
    @Override
    public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState estado, net.minecraft.world.level.block.Rotation r) {
        return estado.setValue(FACING, r.rotate(estado.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState estado, net.minecraft.world.level.block.Mirror m) {
        return estado.rotate(m.getRotation(estado.getValue(FACING)));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState estado) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState estado, BlockGetter mundo, BlockPos pos, CollisionContext contexto) {
        return FORMA;
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState estado) {
        return true;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState estado) {
        return new MesaDasCartasBE(pos, estado);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level mundo, BlockState estado,
            BlockEntityType<T> tipo) {
        return mundo.isClientSide
                ? createTickerHelper(tipo, CsmpRegistro.MESA_DAS_CARTAS_BE.get(), MesaDasCartasBE::animar)
                : null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState estado, Level mundo, BlockPos pos, Player jogador,
            BlockHitResult acerto) {
        if (mundo.isClientSide) {
            EscritaTela.abrir(pos);   // a tela so existe no computador de quem usa
        }
        return InteractionResult.sidedSuccess(mundo.isClientSide);
    }

    @Override
    public void animateTick(BlockState estado, Level mundo, BlockPos pos, RandomSource sorte) {
        // as chamas das duas velas da base (no modelo, nos cantos de tras: x 2..4 e 12..14, z 12..14, pavio em y 7,5)
        net.minecraft.core.Direction f = estado.getValue(FACING);
        for (double lx : new double[] {3.0, 13.0}) {
            double[] w = girar(lx / 16.0, 13.0 / 16.0, f);
            if (sorte.nextInt(3) == 0) {
                mundo.addParticle(ParticleTypes.SMALL_FLAME, pos.getX() + w[0], pos.getY() + 7.6 / 16.0, pos.getZ() + w[1], 0, 0, 0);
            }
            if (sorte.nextInt(12) == 0) {
                mundo.addParticle(ParticleTypes.SMOKE, pos.getX() + w[0], pos.getY() + 8.0 / 16.0, pos.getZ() + w[1], 0, 0.01, 0);
            }
        }
        if (sorte.nextInt(4) == 0 && mundo.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3.5, false) != null) {
            mundo.addParticle(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 1.6, pos.getZ() + 0.5,
                    (sorte.nextDouble() - 0.5) * 1.5, -1.0 + sorte.nextDouble() * 0.3, (sorte.nextDouble() - 0.5) * 1.5);
        }
    }

    /** Um ponto do modelo virado para o norte, levado para a direcao do bloco (como o blockstate gira o modelo). */
    private static double[] girar(double x, double z, net.minecraft.core.Direction f) {
        return switch (f) {
            case SOUTH -> new double[] {1 - x, 1 - z};
            case EAST -> new double[] {1 - z, x};
            case WEST -> new double[] {z, 1 - x};
            default -> new double[] {x, z};
        };
    }
}
