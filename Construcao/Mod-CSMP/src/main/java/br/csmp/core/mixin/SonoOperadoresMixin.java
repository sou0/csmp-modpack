package br.csmp.core.mixin;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.SleepStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Operadores do servidor nao contam na contagem de quem esta dormindo: saem da lista de jogadores que o SleepStatus
 * conta, entao a noite passa com a porcentagem de quem sobra. Filtra a lista na entrada do metodo, sem depender do que
 * ele chama por dentro (o Youer muda isso), e com require = 0 para nunca impedir o servidor de subir.
 */
@Mixin(SleepStatus.class)
public abstract class SonoOperadoresMixin {
    @ModifyVariable(method = "update", at = @At("HEAD"), argsOnly = true, require = 0)
    private List<ServerPlayer> csmp$semOperadores(List<ServerPlayer> jogadores) {
        return jogadores.stream().filter(p -> !p.hasPermissions(2)).toList();
    }
}
