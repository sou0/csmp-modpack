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

/** O Livro dos Guardioes (id antigo: mesa_das_cartas): uma pilha de livros, com um aberto flutuando sobre ela; quem usa escreve aos administradores. */
public class MesaDasCartasBlock extends BaseEntityBlock {
    public static final MapCodec<MesaDasCartasBlock> CODEC = simpleCodec(MesaDasCartasBlock::new);
    private static final VoxelShape FORMA = Shapes.or(
            Block.box(0, 0, 1, 16, 3, 15),
            Block.box(1, 3, 2, 15, 8, 14),
            Block.box(0.5, 8, 1.5, 15.5, 12, 14.5));

    public MesaDasCartasBlock(Properties propriedades) {
        super(propriedades);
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
        if (sorte.nextInt(3) == 0) {   // letras que sobem para o livro
            double x = pos.getX() + 0.5;
            double z = pos.getZ() + 0.5;
            mundo.addParticle(ParticleTypes.ENCHANT, x, pos.getY() + 1.9, z,
                    (sorte.nextDouble() - 0.5) * 2.0, -1.0 + sorte.nextDouble() * 0.3, (sorte.nextDouble() - 0.5) * 2.0);
        }
    }
}
