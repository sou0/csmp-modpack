package br.csmp.core.mixin;

import java.util.List;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Para mandar "continua no jogo, mas fora do TAB" (o pacote so se monta a partir de um jogador listado). */
@Mixin(ClientboundPlayerInfoUpdatePacket.class)
public interface InfoDeJogadorAcessor {
    @Mutable
    @Accessor("entries")
    void csmp$setEntries(List<ClientboundPlayerInfoUpdatePacket.Entry> entradas);
}
