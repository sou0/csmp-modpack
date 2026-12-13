package br.csmp.core.bau;

import br.csmp.core.CsmpRegistro;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * O bau que brota do sculk. Ninguem quebra; some sozinho quando fica vazio. Se um administrador o tirar no criativo
 * ou por comando, solta o que tem dentro e leva o sculk junto.
 */
public class BauSculkBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final MapCodec<BauSculkBlock> CODEC = simpleCodec(BauSculkBlock::new);
    private static final VoxelShape FORMA = Block.box(1, 0, 1, 15, 14, 15);

    public BauSculkBlock(Properties propriedades) {
        super(propriedades);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> estado) {
        estado.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext contexto) {
        return defaultBlockState().setValue(FACING, contexto.getHorizontalDirection().getOpposite());
    }

    @Override
    protected RenderShape getRenderShape(BlockState estado) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    protected VoxelShape getShape(BlockState estado, BlockGetter mundo, BlockPos pos, CollisionContext contexto) {
        return FORMA;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState estado) {
        return new BauSculkBE(pos, estado);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level mundo, BlockState estado,
            BlockEntityType<T> tipo) {
        return createTickerHelper(tipo, CsmpRegistro.BAU_SCULK_BE.get(),
                mundo.isClientSide ? BauSculkBE::animarTampa : BauSculkBE::conferirVazio);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState estado, Level mundo, BlockPos pos, Player jogador,
            BlockHitResult acerto) {
        if (jogador instanceof ServerPlayer servidor && mundo.getBlockEntity(pos) instanceof BauSculkBE bau
                && bau.nasceu()) {
            servidor.openMenu(new SimpleMenuProvider((id, inventario, p) -> new BauSculkMenu(id, inventario, bau),
                    Component.literal("Baú de Sculk")), dados -> dados.writeBoolean(false));
        }
        return InteractionResult.sidedSuccess(mundo.isClientSide);
    }

    @Override
    protected void tick(BlockState estado, ServerLevel mundo, BlockPos pos, RandomSource sorte) {
        if (mundo.getBlockEntity(pos) instanceof BauSculkBE bau) {
            bau.recontar();
        }
    }

    @Override
    protected void onRemove(BlockState estado, Level mundo, BlockPos pos, BlockState novo, boolean movido) {
        if (!estado.is(novo.getBlock()) && mundo.getBlockEntity(pos) instanceof BauSculkBE bau) {
            bau.devolverChao(mundo);
        }
        Containers.dropContentsOnDestroy(estado, novo, mundo, pos);
        super.onRemove(estado, mundo, pos, novo, movido);
    }

    @Override
    public void animateTick(BlockState estado, Level mundo, BlockPos pos, RandomSource sorte) {
        if (sorte.nextInt(3) == 0) {
            mundo.addParticle(ParticleTypes.SCULK_CHARGE_POP, pos.getX() + sorte.nextDouble(),
                    pos.getY() + 0.7 + sorte.nextDouble() * 0.5, pos.getZ() + sorte.nextDouble(), 0, 0.02, 0);
        }
        if (sorte.nextInt(14) == 0) {
            mundo.addParticle(ParticleTypes.SCULK_SOUL, pos.getX() + 0.3 + sorte.nextDouble() * 0.4, pos.getY() + 0.9,
                    pos.getZ() + 0.3 + sorte.nextDouble() * 0.4, 0, 0.03, 0);
        }
        if (sorte.nextInt(60) == 0) {
            mundo.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.SCULK_CLICKING,
                    SoundSource.BLOCKS, 0.4F, 0.6F + sorte.nextFloat() * 0.3F, false);
        }
    }
}
