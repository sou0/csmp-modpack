package br.csmp.core.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.SleepStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Operadores do servidor nao contam na contagem de quem esta dormindo: eles ficam de fora do total de jogadores
 * (como os espectadores), entao a noite passa com a porcentagem de quem sobra, mesmo que um operador esteja acordado.
 */
@Mixin(SleepStatus.class)
public abstract class SonoOperadoresMixin {
    @Redirect(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z"))
    private boolean csmp$operadorNaoConta(ServerPlayer jogador) {
        return jogador.isSpectator() || jogador.hasPermissions(2);
    }
}
