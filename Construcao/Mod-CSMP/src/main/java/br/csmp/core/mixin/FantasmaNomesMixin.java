package br.csmp.core.mixin;

import br.csmp.core.fantasma.FantasmaCliente;
import java.util.Collection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** O nick de quem esta escondido nao aparece no TAB dos comandos. */
@Mixin(ClientSuggestionProvider.class)
public abstract class FantasmaNomesMixin {
    @Inject(method = "getOnlinePlayerNames", at = @At("RETURN"), cancellable = true)
    private void csmp$semFantasmas(CallbackInfoReturnable<Collection<String>> info) {
        var conexao = Minecraft.getInstance().getConnection();
        if (conexao == null) {
            return;
        }
        var escondidos = conexao.getOnlinePlayers().stream().map(PlayerInfo::getProfile)
                .filter(p -> FantasmaCliente.escondido(p.getId())).map(p -> p.getName()).toList();
        if (!escondidos.isEmpty()) {
            info.setReturnValue(info.getReturnValue().stream().filter(n -> !escondidos.contains(n)).toList());
        }
    }
}
