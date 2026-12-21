package br.csmp.core.arauto;

import br.csmp.core.CsmpRegistro;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * O Farol de Sculk: so a staff coloca e tira. Todo farol colocado entra na lista de destinos dos Arautos de nivel 3 em
 * diante ({@link FarolSculk}); renomeado na bigorna, o nome do item vira o nome dele.
 */
public class FarolBloco extends BaseEntityBlock {
    public static final MapCodec<FarolBloco> CODEC = simpleCodec(FarolBloco::new);

    public FarolBloco(Properties p) {
        super(p);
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
    public BlockEntity newBlockEntity(BlockPos pos, BlockState estado) {
        return new BE(pos, estado);
    }

    @Override
    protected void onPlace(BlockState estado, Level mundo, BlockPos pos, BlockState antes, boolean movido) {
        super.onPlace(estado, mundo, pos, antes, movido);
        if (mundo instanceof ServerLevel sm && !antes.is(this)) {
            FarolSculk.colocado(sm, pos);
        }
    }

    @Override
    public void setPlacedBy(Level mundo, BlockPos pos, BlockState estado, LivingEntity quem, ItemStack pilha) {
        super.setPlacedBy(mundo, pos, estado, quem, pilha);
        if (mundo instanceof ServerLevel sm) {
            var nome = pilha.get(DataComponents.CUSTOM_NAME);
            if (nome != null) {
                FarolSculk.renomear(sm, pos, nome.getString());
            }
            mundo.playSound(null, pos, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 1.5F, 0.6F);
        }
    }

    @Override
    protected void onRemove(BlockState estado, Level mundo, BlockPos pos, BlockState novo, boolean movido) {
        if (mundo instanceof ServerLevel sm && !estado.is(novo.getBlock())) {
            FarolSculk.retirado(sm, pos);
        }
        super.onRemove(estado, mundo, pos, novo, movido);
    }

    @Override
    public void animateTick(BlockState estado, Level mundo, BlockPos pos, RandomSource r) {
        mundo.addParticle(ParticleTypes.SCULK_CHARGE_POP, pos.getX() + r.nextDouble(), pos.getY() + 0.4D + r.nextDouble() * 0.6D,
                pos.getZ() + r.nextDouble(), 0.0D, 0.03D, 0.0D);
        if (r.nextInt(4) == 0) {
            mundo.addParticle(ParticleTypes.SCULK_SOUL, pos.getX() + 0.5D, pos.getY() + 1.1D, pos.getZ() + 0.5D, 0.0D, 0.06D, 0.0D);
        }
        if (r.nextInt(50) == 0) {
            mundo.playLocalSound(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, SoundEvents.WARDEN_HEARTBEAT,
                    SoundSource.BLOCKS, 0.7F, 0.6F, false);
        }
    }

    /** Sem dados: existe so para o feixe ser desenhado. */
    public static class BE extends BlockEntity {
        public BE(BlockPos pos, BlockState estado) {
            super(CsmpRegistro.FAROL_DE_SCULK_BE.get(), pos, estado);
        }
    }

    public static class ItemDoFarol extends BlockItem {
        public ItemDoFarol(Block bloco, Properties p) {
            super(bloco, p);
        }

        @Override
        public InteractionResult place(BlockPlaceContext ctx) {
            if (ctx.getPlayer() instanceof ServerPlayer p && !p.hasPermissions(2)) {
                NucleoEntity.sussurro(p, "Ele não responde a você.");
                return InteractionResult.FAIL;
            }
            return super.place(ctx);
        }
    }
}
