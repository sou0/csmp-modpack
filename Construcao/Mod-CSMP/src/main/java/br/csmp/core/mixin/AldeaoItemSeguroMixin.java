package br.csmp.core.mixin;

import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Correção de queda do servidor (crash-2026-12-12_12.27.37): o Villager Retaliation pergunta por reflexão se o item na
 * mão tem clique direito próprio. Em itens de alguns mods, a própria pergunta carrega uma classe que só existe no
 * cliente e lança NoClassDefFoundError, que o mod não trata, e o servidor inteiro cai quando o jogador clica num bloco.
 * Aqui a mesma pergunta é feita tratando esse erro: na dúvida, "o item tem clique próprio" (a conversa com o aldeão não
 * abre e o item funciona normalmente). Sem o mod instalado, o mixin não faz nada.
 */
@Pseudo
@Mixin(targets = "com.jvn.villagerretaliation.interaction.VillagerInteractionService", remap = false)
public abstract class AldeaoItemSeguroMixin {
    @Inject(method = "overridesItemMethod", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void csmp$semCair(Class<?> classeDoItem, String nome, Class<?>[] tipos,
                                     CallbackInfoReturnable<Boolean> resposta) {
        try {
            resposta.setReturnValue(classeDoItem.getMethod(nome, tipos).getDeclaringClass() != Item.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            resposta.setReturnValue(true);
        }
    }
}
