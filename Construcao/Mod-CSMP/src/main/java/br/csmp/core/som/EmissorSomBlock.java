package br.csmp.core.som;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Emissor de Som: quando a redstone liga, toca os audios que um OP configurou. Para quem nao e OP o bloco nao
 * existe: nao aparece, nao da para mirar, nao da para quebrar nem colocar (e um {@link GameMasterBlock}, como o
 * bloco de comando). So o som chega.
 */
public class EmissorSomBlock extends BaseEntityBlock implements GameMasterBlock {
    public static final MapCodec<EmissorSomBlock> CODEC = simpleCodec(EmissorSomBlock::new);
    public static final BooleanProperty LIGADO = BlockStateProperties.POWERED;

    public EmissorSomBlock(Properties propriedades) {
        super(propriedades);
        registerDefaultState(this.stateDefinition.any().setValue(LIGADO, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> construtor) {
        construtor.add(LIGADO);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState estado) {
        return new EmissorSomBE(pos, estado);
    }

    /** O modelo e desenhado pelo {@link EmissorSomRenderer}, e so para OPs. */
    @Override
    protected RenderShape getRenderShape(BlockState estado) {
        return RenderShape.INVISIBLE;
    }

    /** OP (nivel 2+) ve, mira e edita. Vale nos dois lados: no cliente o jogo sabe o nivel do proprio jogador. */
    public static boolean ehOp(Player jogador) {
        return jogador != null && jogador.hasPermissions(2);
    }

    @Override
    protected VoxelShape getShape(BlockState estado, BlockGetter mundo, BlockPos pos, CollisionContext contexto) {
        if (contexto instanceof EntityCollisionContext e && e.getEntity() instanceof Player jogador && ehOp(jogador)) {
            return Shapes.block();
        }
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState estado, BlockGetter mundo, BlockPos pos, CollisionContext contexto) {
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getVisualShape(BlockState estado, BlockGetter mundo, BlockPos pos, CollisionContext contexto) {
        return Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState estado, BlockGetter mundo, BlockPos pos) {
        return true;
    }

    @Override
    protected float getShadeBrightness(BlockState estado, BlockGetter mundo, BlockPos pos) {
        return 1.0F;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext contexto) {
        // ja nasce no estado da redstone em volta, sem disparar
        return defaultBlockState().setValue(LIGADO, contexto.getLevel().hasNeighborSignal(contexto.getClickedPos()));
    }

    @Override
    protected void neighborChanged(BlockState estado, Level mundo, BlockPos pos, Block vizinho, BlockPos posVizinho,
                                   boolean movido) {
        if (mundo.isClientSide) {
            return;
        }
        boolean sinal = mundo.hasNeighborSignal(pos);
        if (sinal != estado.getValue(LIGADO)) {
            mundo.setBlock(pos, estado.setValue(LIGADO, sinal), Block.UPDATE_CLIENTS);
            if (mundo.getBlockEntity(pos) instanceof EmissorSomBE emissor) {
                emissor.redstone(sinal);
            }
        }
    }

    @Override
    protected void onRemove(BlockState estado, Level mundo, BlockPos pos, BlockState novo, boolean movido) {
        // movido = o Create (ou outro mod) levou o bloco junto: o som continua e acompanha
        if (!estado.is(novo.getBlock()) && !movido && mundo instanceof ServerLevel
                && mundo.getBlockEntity(pos) instanceof EmissorSomBE emissor) {
            ServerSom.removido(emissor.id());
        }
        super.onRemove(estado, mundo, pos, novo, movido);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState estado, Level mundo, BlockPos pos, Player jogador,
                                               BlockHitResult mira) {
        if (!ehOp(jogador)) {
            return InteractionResult.PASS;
        }
        if (mundo.isClientSide) {
            ClientSom.abrirEditor(pos);
        }
        return InteractionResult.sidedSuccess(mundo.isClientSide);
    }
}
