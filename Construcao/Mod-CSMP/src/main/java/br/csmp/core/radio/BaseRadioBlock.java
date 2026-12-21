package br.csmp.core.radio;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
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
import org.joml.Vector3f;

/**
 * Base de Radio (era o Marco da Pureza; o id continua o mesmo, entao os marcos ja colocados viraram bases). Opera numa
 * frequencia: com o microfone aberto, a voz de quem esta perto sai em todas as outras bases da mesma frequencia, a
 * qualquer distancia. Clicar abre o painel, com a sintonia e o microfone.
 */
public class BaseRadioBlock extends HorizontalDirectionalBlock {
    public static final com.mojang.serialization.MapCodec<BaseRadioBlock> CODEC = simpleCodec(BaseRadioBlock::new);

    private static final VoxelShape NORTE = Shapes.or(Block.box(1, 0, 3, 15, 9, 13), Block.box(11.5, 9, 9, 13.5, 16, 11));
    private static final VoxelShape SUL = Shapes.or(Block.box(1, 0, 3, 15, 9, 13), Block.box(2.5, 9, 5, 4.5, 16, 7));
    private static final VoxelShape LESTE = Shapes.or(Block.box(3, 0, 1, 13, 9, 15), Block.box(5, 9, 11.5, 7, 16, 13.5));
    private static final VoxelShape OESTE = Shapes.or(Block.box(3, 0, 1, 13, 9, 15), Block.box(9, 9, 2.5, 11, 16, 4.5));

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
        return switch (estado.getValue(FACING)) {
            case SOUTH -> SUL;
            case EAST -> LESTE;
            case WEST -> OESTE;
            default -> NORTE;
        };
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
            mundo.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4F, 1.6F);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void animateTick(BlockState estado, Level mundo, BlockPos pos, RandomSource sorte) {
        // a luz da ponta da antena pisca
        if (mundo.getGameTime() % 40L < 3L) {
            Direction frente = estado.getValue(FACING);
            Vector3f antena = ponta(frente);
            mundo.addParticle(new DustParticleOptions(new Vector3f(1.0F, 0.15F, 0.1F), 0.6F),
                    pos.getX() + antena.x(), pos.getY() + antena.y(), pos.getZ() + antena.z(), 0, 0, 0);
        }
    }

    /** A ponta da antena (no modelo virado para o norte fica em x 12,5, z 10). */
    private static Vector3f ponta(Direction frente) {
        float x = 12.5F / 16F, z = 10F / 16F, y = 1.62F;
        return switch (frente) {
            case SOUTH -> new Vector3f(1 - x, y, 1 - z);
            case EAST -> new Vector3f(1 - z, y, x);
            case WEST -> new Vector3f(z, y, 1 - x);
            default -> new Vector3f(x, y, z);
        };
    }
}
