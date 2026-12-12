package br.csmp.core.mundo;

import br.csmp.core.mixin.EstadoLuzAcessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Tochas e lanternas mais fortes, pedido do lider. O jogo vai ate 15: a lanterna comum ja e 15, a tocha era 14 e as de
 * alma eram 10. Tocha que ja estava colocada passa a valer quando a luz daquele ponto for recalculada (recolocar, ou
 * mexer num bloco ao lado).
 */
public final class LuzDasTochas {
    private LuzDasTochas() {}

    /** Chamado no FMLCommonSetupEvent, no cliente e no servidor. */
    public static void aplicar() {
        mudar(15, Blocks.TORCH, Blocks.WALL_TORCH, Blocks.SOUL_LANTERN);
        mudar(14, Blocks.SOUL_TORCH, Blocks.SOUL_WALL_TORCH);
    }

    private static void mudar(int luz, Block... blocos) {
        for (Block bloco : blocos) {
            for (BlockState estado : bloco.getStateDefinition().getPossibleStates()) {
                ((EstadoLuzAcessor) (Object) estado).csmp$luz(luz);
            }
        }
    }
}
