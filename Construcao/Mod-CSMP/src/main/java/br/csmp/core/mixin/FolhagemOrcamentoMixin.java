package br.csmp.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Interactive Foliage: a cada quadro ele pode gastar ate 16 ms (e 24 ms nas plantas "urgentes", perto do jogador)
 * remontando a malha das plantas que balancam. 16 ms e o quadro inteiro a 60 fps: andando, os quadros em que ele
 * remonta ficam lentos. Aqui o tempo maximo por quadro cai para alguns milissegundos; as plantas novas comecam a
 * balancar um pouco depois, mas sem roubar o quadro. Pseudo: sem o mod, nada acontece.
 */
@Pseudo
@Mixin(targets = "net.karto.mc2.mc2_interactivefoliage.gpu.GpuFoliageRenderer", remap = false)
public abstract class FolhagemOrcamentoMixin {
    @ModifyConstant(method = "*", constant = @Constant(longValue = 4000000L), require = 0)
    private static long csmp$orcamento(long original) {
        return 2000000L; // 4 ms -> 2 ms
    }

    @ModifyConstant(method = "*", constant = @Constant(longValue = 16000000L), require = 0)
    private static long csmp$orcamentoMaximo(long original) {
        return 5000000L; // 16 ms -> 5 ms
    }

    @ModifyConstant(method = "*", constant = @Constant(longValue = 8000000L), require = 0)
    private static long csmp$urgenteMinimo(long original) {
        return 3000000L; // 8 ms -> 3 ms
    }

    @ModifyConstant(method = "*", constant = @Constant(longValue = 24000000L), require = 0)
    private static long csmp$urgenteMaximo(long original) {
        return 8000000L; // 24 ms -> 8 ms
    }
}
