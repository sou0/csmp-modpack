package br.csmp.core.mixin;

import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * O Villager Retaliation olha os metodos do item na mao para saber se ele tem clique direito proprio. Se o item tem
 * algum metodo que fala de classe so do cliente, no servidor essa olhada estoura NoClassDefFoundError, que o mod nao
 * captura, e o servidor inteiro cai (crash de 12/12/2026 ao clicar numa cama). Aqui o estouro vira "nao consegui ler",
 * que o proprio mod ja trata: considera que o item tem uso e nao abre a conversa.
 */
@Pseudo
@Mixin(targets = "com.jvn.villagerretaliation.interaction.VillagerInteractionService", remap = false)
public class VillagerItemDeClienteMixin {

    @Redirect(method = "overridesItemMethod", require = 0, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Ljava/lang/Class;getMethod(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;"))
    private static Method csmp$semDerrubarOServidor(Class<?> item, String nome, Class<?>[] tipos)
            throws NoSuchMethodException {
        try {
            return item.getMethod(nome, tipos);
        } catch (LinkageError e) {
            throw new NoSuchMethodException(item.getName() + "." + nome + ": " + e);
        }
    }
}
