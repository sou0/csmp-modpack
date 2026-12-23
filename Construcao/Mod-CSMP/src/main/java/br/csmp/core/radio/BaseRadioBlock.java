package br.csmp.core.radio;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Voz da Pureza: um cristal de luz num anel de ouro (o id continua marco_pureza, o mesmo dos blocos ja colocados). Cada
 * um fica num canto: com o cristal aberto, a voz de quem esta perto sai em todos os outros do mesmo canto, a qualquer
 * distancia. Clicar abre a tela, com o canto e o botao de falar.
 */
public class BaseRadioBlock extends HorizontalDirectionalBlock {
    public static final com.mojang.serialization.MapCodec<BaseRadioBlock> CODEC = simpleCodec(BaseRadioBlock::new);

    private static final VoxelShape PEDESTAL = Shapes.or(Block.box(2, 0, 2, 14, 3, 14), Block.box(5, 3, 5, 11, 7, 11),
            Block.box(3, 7, 3, 13, 9, 13));
    private static final VoxelShape ANEL_X = Shapes.or(PEDESTAL, Block.box(2, 9, 6, 14, 21, 10));
    private static final VoxelShape ANEL_Z = Shapes.or(PEDESTAL, Block.box(6, 9, 2, 10, 21, 14));

    public BaseRadioBlock(Properties propriedades) {
        super(propriedades);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected com.mojang.serialization.MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> construtor) {
        construtor.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext contexto) {
        return defaultBlockState().setValue(FACING, contexto.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState estado, Rotation giro) {
        return estado.setValue(FACING, giro.rotate(estado.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState estado, Mirror espelho) {
        return estado.rotate(espelho.getRotation(estado.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState estado, BlockGetter mundo, BlockPos pos, CollisionContext contexto) {
        return estado.getValue(FACING).getAxis() == Direction.Axis.Z ? ANEL_X : ANEL_Z;
    }

    @Override
    public void setPlacedBy(Level mundo, BlockPos pos, BlockState estado, LivingEntity quem, ItemStack item) {
        super.setPlacedBy(mundo, pos, estado, quem, item);
        if (mundo.getServer() == null) {
            return;
        }
        BasesDeRadio.de(mundo.getServer()).definir(mundo.dimension(), pos, Frequencia.PADRAO);
        mundo.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.5F, 1.8F);
    }

    @Override
    protected void onRemove(BlockState estado, Level mundo, BlockPos pos, BlockState novo, boolean movido) {
        if (!novo.is(this) && !mundo.isClientSide && mundo.getServer() != null) {
            BasesDeRadio.de(mundo.getServer()).tirar(mundo.dimension(), pos);
            RedeDeRadio.microfone(mundo.dimension(), pos, false);
            br.csmp.core.mundo.MarcosPureza.de(mundo.getServer()).tirar(mundo.dimension(), pos);
        }
        super.onRemove(estado, mundo, pos, novo, movido);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState estado, Level mundo, BlockPos pos, Player quem, BlockHitResult toque) {
        if (mundo.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (quem instanceof ServerPlayer jogador && jogador.getServer() != null) {
            int freq = BasesDeRadio.de(jogador.getServer()).freqEm(mundo.dimension(), pos);
            // a base passa a existir no registro mesmo que tenha sido colocada antes do radio
            BasesDeRadio.de(jogador.getServer()).definir(mundo.dimension(), pos, freq);
            int outras = BasesDeRadio.de(jogador.getServer()).quantasNa(freq) - 1;
            PacketDistributor.sendToPlayer(jogador, new RadioPayloads.AbrirBase(pos, freq, outras, RedeDeRadio.microfoneAberto(mundo.dimension(), pos)));
            mundo.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 1.2F);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void animateTick(BlockState estado, Level mundo, BlockPos pos, RandomSource sorte) {
        // luz subindo do cristal
        if (sorte.nextInt(3) == 0) {
            mundo.addParticle(sorte.nextInt(3) == 0 ? ParticleTypes.END_ROD : ParticleTypes.WAX_ON,
                    pos.getX() + 0.5D + (sorte.nextDouble() - 0.5D) * 0.5D, pos.getY() + 0.75D + sorte.nextDouble() * 0.4D,
                    pos.getZ() + 0.5D + (sorte.nextDouble() - 0.5D) * 0.5D, 0.0D, 0.012D, 0.0D);
        }
    }
}
