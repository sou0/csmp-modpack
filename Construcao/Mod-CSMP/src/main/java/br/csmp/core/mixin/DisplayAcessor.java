package br.csmp.core.mixin;

import com.mojang.math.Transformation;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Acesso aos ajustes das entidades de exibicao (usado no casulo de sculk do TeleporteSculk). */
@Mixin(Display.class)
public interface DisplayAcessor {
    @Invoker("setTransformation")
    void csmp$transformacao(Transformation transformacao);

    @Invoker("setTransformationInterpolationDuration")
    void csmp$duracao(int ticks);

    @Invoker("setTransformationInterpolationDelay")
    void csmp$atraso(int ticks);

    @Invoker("setBrightnessOverride")
    void csmp$brilho(Brightness brilho);

    @Invoker("setViewRange")
    void csmp$alcance(float alcance);
}
