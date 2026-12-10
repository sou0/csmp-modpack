package br.csmp.core.som;

import br.csmp.core.CsmpMod;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.PistonEvent;

/**
 * Piston empurrando o Emissor de Som. O piston so move o estado do bloco, a entidade (faixas, id, quando ligou) se
 * perderia: antes do empurrao guardamos os dados de cada emissor que vai andar, e o bloco que aparece no destino os
 * adota. Com o mesmo id, o som continua do mesmo ponto e a zona acompanha (ela e medida a partir do bloco).
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class SomPistao {
    private SomPistao() {}

    private record Chave(ResourceKey<Level> dim, BlockPos pos) {
    }

    private record Guardado(CompoundTag dados, long tick) {
    }

    private static final Map<Chave, Guardado> GUARDADOS = new HashMap<>();
    /** O piston leva 2 ticks; folga de sobra. */
    private static final long VALIDADE = 40L;

    @SubscribeEvent
    public static void antes(PistonEvent.Pre evento) {
        if (!(evento.getLevel() instanceof ServerLevel mundo) || evento.getPistonMoveType() != PistonEvent.PistonMoveType.EXTEND) {
            return;
        }
        PistonStructureResolver resolver = evento.getStructureHelper();
        if (resolver == null || !resolver.resolve()) {
            return;
        }
        Direction direcao = evento.getDirection();
        long agora = mundo.getGameTime();
        GUARDADOS.values().removeIf(g -> agora - g.tick() > VALIDADE);
        for (BlockPos de : resolver.getToPush()) {
            if (mundo.getBlockEntity(de) instanceof EmissorSomBE emissor) {
                emissor.id(); // garante um id antes de guardar
                GUARDADOS.put(new Chave(mundo.dimension(), de.relative(direcao).immutable()),
                        new Guardado(emissor.saveWithoutMetadata(mundo.registryAccess()), agora));
            }
        }
    }

    /** Chamado quando o bloco carrega no servidor: se um piston acabou de trazer ele pra ca, pega os dados. */
    static void adotar(EmissorSomBE emissor) {
        if (!(emissor.getLevel() instanceof ServerLevel mundo) || GUARDADOS.isEmpty()) {
            return;
        }
        Guardado g = GUARDADOS.remove(new Chave(mundo.dimension(), emissor.getBlockPos()));
        if (g != null && mundo.getGameTime() - g.tick() <= VALIDADE) {
            emissor.adotar(g.dados());
        }
    }
}
