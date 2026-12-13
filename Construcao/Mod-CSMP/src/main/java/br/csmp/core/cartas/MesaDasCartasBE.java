package br.csmp.core.cartas;

import br.csmp.core.CsmpRegistro;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** So a animacao do livro (no cliente): flutua, vira para quem chega perto, abre e folheia. */
public class MesaDasCartasBE extends BlockEntity {
    int tempo;
    float abertura;
    float aberturaAntes;
    float giro;
    float giroAntes;
    float folha;
    float folhaAntes;
    private float folhaAlvo;
    private float folhaForca;
    private float giroAlvo;

    public MesaDasCartasBE(BlockPos pos, BlockState estado) {
        super(CsmpRegistro.MESA_DAS_CARTAS_BE.get(), pos, estado);
    }

    static void animar(Level mundo, BlockPos pos, BlockState estado, MesaDasCartasBE mesa) {
        mesa.aberturaAntes = mesa.abertura;
        mesa.giroAntes = mesa.giro;
        mesa.folhaAntes = mesa.folha;
        Player perto = mundo.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3.5, false);
        var sorte = mundo.getRandom();
        if (perto != null) {
            mesa.giroAlvo = (float) Mth.atan2(perto.getZ() - (pos.getZ() + 0.5), perto.getX() - (pos.getX() + 0.5));
            mesa.abertura += 0.08F;
            if (mesa.abertura < 0.5F || sorte.nextInt(30) == 0) {
                mesa.folhaAlvo += sorte.nextInt(4) - sorte.nextInt(4);
            }
        } else {
            mesa.giroAlvo += 0.015F;
            mesa.abertura -= 0.06F;
        }
        mesa.abertura = Mth.clamp(mesa.abertura, 0.0F, 1.0F);

        // gira pelo caminho mais curto
        float falta = mesa.giroAlvo - mesa.giro;
        while (falta >= Mth.PI) falta -= Mth.TWO_PI;
        while (falta < -Mth.PI) falta += Mth.TWO_PI;
        mesa.giro += falta * 0.3F;

        float passo = Mth.clamp((mesa.folhaAlvo - mesa.folha) * 0.4F, -0.2F, 0.2F);
        mesa.folhaForca += (passo - mesa.folhaForca) * 0.9F;
        mesa.folha += mesa.folhaForca;
        mesa.tempo++;
    }
}
