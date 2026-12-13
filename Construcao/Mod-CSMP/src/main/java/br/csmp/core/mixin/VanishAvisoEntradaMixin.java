package br.csmp.core.mixin;

import br.csmp.core.fantasma.Fantasma;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** O aviso "entrou invisivel" do Vanishmod nao pode entregar quem esta no modo interagir. */
@Pseudo
@Mixin(targets = "redstonedubstep.mods.vanishmod.VanishEventListener", remap = false)
public abstract class VanishAvisoEntradaMixin {
    @WrapMethod(method = "onPlayerJoin")
    private static void csmp$soMensagem(PlayerEvent.PlayerLoggedInEvent evento, Operation<Void> original) {
        boolean antes = Fantasma.SO_MENSAGEM.get();
        Fantasma.SO_MENSAGEM.set(true);
        try {
            original.call(evento);
        } finally {
            Fantasma.SO_MENSAGEM.set(antes);
        }
    }
}
