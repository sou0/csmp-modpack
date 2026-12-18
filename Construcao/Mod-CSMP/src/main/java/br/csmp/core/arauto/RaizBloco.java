package br.csmp.core.arauto;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** O Coracao de Raiz plantado: pulsa e solta almas. Quebrado, a raiz inteira seca. */
public class RaizBloco extends Block {
    public RaizBloco(Properties propriedades) {
        super(propriedades);
    }

    @Override
    protected void onRemove(BlockState estado, Level mundo, BlockPos pos, BlockState novo, boolean movendo) {
        if (!mundo.isClientSide() && !estado.is(novo.getBlock()) && mundo instanceof ServerLevel sm) {
            Raiz.centroQuebrado(sm, pos);
        }
        super.onRemove(estado, mundo, pos, novo, movendo);
    }

    @Override
    public void animateTick(BlockState estado, Level mundo, BlockPos pos, RandomSource r) {
        if (r.nextInt(3) == 0) {
            mundo.addParticle(ParticleTypes.SCULK_SOUL, pos.getX() + 0.2D + r.nextDouble() * 0.6D, pos.getY() + 1.05D,
                    pos.getZ() + 0.2D + r.nextDouble() * 0.6D, 0.0D, 0.03D, 0.0D);
        }
        if (r.nextInt(5) == 0) {
            mundo.addParticle(ParticleTypes.SCULK_CHARGE_POP, pos.getX() + r.nextDouble(), pos.getY() + r.nextDouble(),
                    pos.getZ() + r.nextDouble(), 0.0D, 0.0D, 0.0D);
        }
    }
}
