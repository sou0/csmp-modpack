package br.csmp.core.mixin;

import br.csmp.core.arauto.MundoCliente;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Perto de um Monolito (ou durante a Vigilia de um Arauto) o ceu do cliente e puxado para a noite: sol, lua, cor do
 * ceu e luz do ceu escurecem so para quem esta perto. O relogio de verdade (e o do servidor) nao muda.
 * <p>
 * O ClientLevel nao tem getTimeOfDay proprio (vem do LevelTimeAccess); este mixin acrescenta um que usa a hora ajustada.
 */
@Mixin(ClientLevel.class)
public abstract class NoiteMonolitoMixin {
    public float getTimeOfDay(float parcial) {
        ClientLevel eu = (ClientLevel) (Object) this;
        return eu.dimensionType().timeOfDay(MundoCliente.hora(eu.dayTime()));
    }
}
