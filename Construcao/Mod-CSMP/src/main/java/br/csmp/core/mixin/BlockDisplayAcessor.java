package br.csmp.core.mixin;

import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Escolhe o bloco mostrado por uma entidade de exibicao de bloco (casulo de sculk do TeleporteSculk). */
@Mixin(Display.BlockDisplay.class)
public interface BlockDisplayAcessor {
    @Invoker("setBlockState")
    void csmp$bloco(BlockState estado);
}
