package br.csmp.core.mixin;

import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Muda a luz que um bloco de outro mod emite (usado nos olhos do Olho de Betula, ver LuzDosOlhos). */
@Mixin(BlockBehaviour.BlockStateBase.class)
public interface EstadoLuzAcessor {
    @Mutable
    @Accessor("lightEmission")
    void csmp$luz(int luz);
}
