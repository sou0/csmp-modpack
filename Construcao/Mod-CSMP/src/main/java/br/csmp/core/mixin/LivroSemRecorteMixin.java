package br.csmp.core.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * As folhas do livro de receitas sao inclinadas, e o FancyMenu recorta de novo tudo que se desenha inclinado. No livro
 * esse recorte cai no lugar errado, nao sobra vertice nenhum e a receita vira "could not be displayed". Aqui ele fica
 * desligado so enquanto o livro esta aberto; nos menus o FancyMenu segue igual.
 */
@Pseudo
@Mixin(targets = "de.keksuccino.fancymenu.util.rendering.scissor.ScissorShapes", remap = false)
public class LivroSemRecorteMixin {

    @Inject(method = "clipToActiveShape", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void csmp$livroInteiro(BufferBuilder desenho, CallbackInfo ci) {
        var tela = Minecraft.getInstance().screen;
        if (tela != null && tela.getClass().getName().startsWith("io.github.exco9.fieldguideoverhaul.")) ci.cancel();
    }
}
