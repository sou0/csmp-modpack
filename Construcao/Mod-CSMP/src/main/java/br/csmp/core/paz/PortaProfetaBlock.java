package br.csmp.core.paz;

import br.csmp.core.CsmpRegistro;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Porta do Profeta: uma porta de ferro e madeira de 3 x 3, com um postigo. Este bloco fica no meio da porta e
 * guarda o estado (aberta, postigo aberto); quem desenha a porta inteira, com a animacao, e o
 * {@link PortaProfetaRenderer}. As outras oito casas da porta sao {@link VaoPortaBlock}, invisiveis e solidas.
 * So se abre pelo lado de dentro: do lado do saguao nao ha macaneta nem trinco.
 */
public class PortaProfetaBlock extends BaseEntityBlock {
    public static final MapCodec<PortaProfetaBlock> CODEC = simpleCodec(PortaProfetaBlock::new);
    public static final BooleanProperty ABERTA = BooleanProperty.create("aberta");

    public PortaProfetaBlock(BlockBehaviour.Properties propriedades) {
        super(propriedades);
        registerDefaultState(this.stateDefinition.any().setValue(ABERTA, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> construtor) {
        construtor.add(ABERTA);
    }

    @Override
    protected RenderShape getRenderShape(BlockState estado) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    protected VoxelShape getShape(BlockState estado, BlockGetter nivel, BlockPos pos, CollisionContext ctx) {
        return estado.getValue(ABERTA) ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState estado, BlockGetter nivel, BlockPos pos) {
        return true;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState estado) {
        return new BE(pos, estado);
    }

    /** O estado da porta e quando ele mudou (para a animacao no cliente). */
    public static class BE extends BlockEntity {
        static final float TEMPO_PORTA = 26.0F;
        static final float TEMPO_POSTIGO = 7.0F;
        boolean aberta;
        boolean postigo;
        long quandoPorta = -1000L;
        long quandoPostigo = -1000L;

        public BE(BlockPos pos, BlockState estado) {
            super(CsmpRegistro.PORTA_PROFETA_BE.get(), pos, estado);
        }

        void definir(boolean aberta, boolean postigo) {
            if (this.level == null) return;
            long agora = this.level.getGameTime();
            if (aberta != this.aberta) this.quandoPorta = agora;
            if (postigo != this.postigo) this.quandoPostigo = agora;
            this.aberta = aberta;
            this.postigo = postigo;
            setChanged();
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }

        private static float suave(float t) {
            t = Mth.clamp(t, 0.0F, 1.0F);
            return t * t * (3.0F - 2.0F * t);
        }

        /** 0 = fechada, 1 = aberta (com a transicao). */
        public float abertura(float parcial) {
            if (this.level == null) return this.aberta ? 1.0F : 0.0F;
            float t = suave((this.level.getGameTime() + parcial - this.quandoPorta) / TEMPO_PORTA);
            return this.aberta ? t : 1.0F - t;
        }

        /** 0 = postigo fechado, 1 = aberto. */
        public float postigo(float parcial) {
            if (this.level == null) return this.postigo ? 1.0F : 0.0F;
            float t = suave((this.level.getGameTime() + parcial - this.quandoPostigo) / TEMPO_POSTIGO);
            return this.postigo ? t : 1.0F - t;
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registros) {
            super.saveAdditional(tag, registros);
            tag.putBoolean("aberta", this.aberta);
            tag.putBoolean("postigo", this.postigo);
            tag.putLong("quandoPorta", this.quandoPorta);
            tag.putLong("quandoPostigo", this.quandoPostigo);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registros) {
            super.loadAdditional(tag, registros);
            this.aberta = tag.getBoolean("aberta");
            this.postigo = tag.getBoolean("postigo");
            this.quandoPorta = tag.getLong("quandoPorta");
            this.quandoPostigo = tag.getLong("quandoPostigo");
        }

        @Override
        public CompoundTag getUpdateTag(HolderLookup.Provider registros) {
            return saveWithoutMetadata(registros);
        }

        @Override
        public Packet<ClientGamePacketListener> getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
    }
}
