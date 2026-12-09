package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import br.csmp.core.mixin.EstadoLuzAcessor;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Os olhos da Floresta das Betulas (mod Olho de Betula) brilham com luz fraca (5, menos que a tocha de redstone), pedido do lider;
 * o tom branco avermelhado vem do Contraption Lights (assets/csmp/contraptionlights/light_colors/olhos_betula.json).
 * O mod deles nao tem luz: aqui a luz e colocada nos blocos dele depois do registro. Olhos de chunks gerados antes
 * desta mudanca tem a luz recalculada quando o chunk carrega.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class LuzDosOlhos {
    public static final int LUZ = 5; // menos que a tocha de redstone (7)
    private static final String MOD = "olho_betula";
    private static final ConcurrentLinkedQueue<Object[]> FILA = new ConcurrentLinkedQueue<>();

    private LuzDosOlhos() {}

    /** Chamado no FMLCommonSetupEvent (registros ja fechados). Sem o mod Olho de Betula, nao faz nada. */
    public static void aplicar() {
        for (String nome : new String[] {"vigia_da_betula", "olho_de_betula"}) {
            Block bloco = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(MOD, nome)).orElse(null);
            if (bloco == null) continue;
            for (BlockState estado : bloco.getStateDefinition().getPossibleStates()) {
                ((EstadoLuzAcessor) (Object) estado).csmp$luz(LUZ);
            }
        }
    }

    private static boolean ehOlho(BlockState estado) {
        return MOD.equals(BuiltInRegistries.BLOCK.getKey(estado.getBlock()).getNamespace());
    }

    @SubscribeEvent
    public static void aoCarregar(ChunkEvent.Load evento) {
        if (!(evento.getLevel() instanceof ServerLevel nivel) || !(evento.getChunk() instanceof LevelChunk chunk)) return;
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (ehOlho(be.getBlockState())) {
                FILA.add(new Object[] {nivel, be.getBlockPos().immutable(), nivel.getGameTime() + 40L});
            }
        }
    }

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        for (int i = 0; i < 200; i++) {
            Object[] item = FILA.peek();
            if (item == null || ((ServerLevel) item[0]).getGameTime() < (long) item[2]) return;
            FILA.poll();
            ServerLevel nivel = (ServerLevel) item[0];
            BlockPos pos = (BlockPos) item[1];
            if (nivel.isLoaded(pos) && ehOlho(nivel.getBlockState(pos))) {
                nivel.getChunkSource().getLightEngine().checkBlock(pos);
            }
        }
    }
}
