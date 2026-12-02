package br.csmp.core.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * O olho do mod Olho de Betula recalcula, a cada quadro e para cada olho, uma grade de 35x33 pontos
 * (EyeSurface.sample), criando um objeto novo por ponto. O ponto so depende da posicao na grade, de quanto o olho
 * esta aberto e do tipo de olho, e e imutavel (um record): aqui ele e calculado uma vez e reaproveitado.
 * A abertura e arredondada em 64 passos (diferenca invisivel). Pseudo: sem o mod, nada acontece.
 */
@Pseudo
@Mixin(targets = "br.betula.EyeSurface", remap = false)
public abstract class OlhoGradeMixin {
    @Unique
    private static final int PASSOS = 64;
    @Unique
    private static final int COLUNAS = 40;
    @Unique
    private static final int LINHAS = 40;
    /** [vigia?][abertura][linha][coluna] */
    @Unique
    private static final Object[][][][] csmp$cache = new Object[2][PASSOS + 1][][];

    /** Passo da abertura (0 a 64), ou -1 se ela estiver fora de 0..1 (ai nao mexe em nada). */
    @Unique
    private static int csmp$passo(float abertura) {
        return abertura < 0.0F || abertura > 1.0F || Float.isNaN(abertura) ? -1 : Math.round(abertura * PASSOS);
    }

    /** Arredonda a abertura antes do calculo, para todos os pontos de uma grade guardada serem da mesma abertura. */
    @org.spongepowered.asm.mixin.injection.ModifyVariable(method = "sample(IIFZ)Lbr/betula/EyeSurface$Point;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private static float csmp$arredondar(float abertura) {
        int passo = csmp$passo(abertura);
        return passo < 0 ? abertura : passo / (float) PASSOS;
    }

    @Inject(method = "sample(IIFZ)Lbr/betula/EyeSurface$Point;", at = @At("HEAD"), cancellable = true, require = 0)
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void csmp$guardado(int coluna, int linha, float abertura, boolean vigia, CallbackInfoReturnable retorno) {
        int passo = csmp$passo(abertura);
        if (passo < 0 || coluna < 0 || coluna >= COLUNAS || linha < 0 || linha >= LINHAS) {
            return;
        }
        Object[][] grade = csmp$cache[vigia ? 1 : 0][passo];
        if (grade != null && grade[linha][coluna] != null) {
            retorno.setReturnValue(grade[linha][coluna]);
        }
    }

    @Inject(method = "sample(IIFZ)Lbr/betula/EyeSurface$Point;", at = @At("RETURN"), require = 0)
    @SuppressWarnings("rawtypes")
    private static void csmp$guardar(int coluna, int linha, float abertura, boolean vigia, CallbackInfoReturnable retorno) {
        int passo = csmp$passo(abertura);
        if (passo < 0 || coluna < 0 || coluna >= COLUNAS || linha < 0 || linha >= LINHAS) {
            return;
        }
        Object[][][] porAbertura = csmp$cache[vigia ? 1 : 0];
        if (porAbertura[passo] == null) {
            porAbertura[passo] = new Object[LINHAS][COLUNAS];
        }
        if (porAbertura[passo][linha][coluna] == null) {
            porAbertura[passo][linha][coluna] = retorno.getReturnValue();
        }
    }
}
