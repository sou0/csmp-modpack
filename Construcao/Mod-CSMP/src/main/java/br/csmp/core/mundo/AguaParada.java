package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Conserta a "agua voando" das margens de rios e lagos. As cavernas formadas junto com o terreno (com o Terralith
 * muito mais) abrem buracos de ar encostados na agua; pelas regras do jogo essa agua nao escorre para eles e fica
 * com a lateral a mostra, como um bloco pendurado. Aqui, em chunks que ninguem visitou ainda (tempo habitado zero:
 * nunca mexe em construcao de jogador), o buraco de ar encostado na agua perto da superficie e fechado com o mesmo
 * chao de volta (terra, areia, cascalho ou pedra). A agua fica fechada, como uma margem normal.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class AguaParada {
    private static final ConcurrentLinkedQueue<Object[]> FILA = new ConcurrentLinkedQueue<>();
    /** Espera ~2 s depois de carregar, para os chunks vizinhos tambem estarem prontos. */
    private static final long ESPERA = 40L;
    /** Faixa de altura das margens de rios e lagos (abaixo disso sao aquiferos e cavernas fundas). */
    private static final int Y_MIN = 45, Y_MAX = 120;
    /**
     * So conta a agua ate esta profundidade abaixo do chao daquela coluna (folhas nao contam): e a de rio e lago, que se
     * ve. A de caverna e aquifero fica como esta; fechar tudo pesava no servidor, porque a fisica das naves (Sable) se
     * recalcula a cada bloco colocado.
     */
    private static final int FUNDO_MAXIMO = 6;

    private AguaParada() {}

    @SubscribeEvent
    public static void aoCarregar(ChunkEvent.Load evento) {
        if (evento.getLevel() instanceof ServerLevel nivel && evento.getChunk() instanceof LevelChunk chunk
                && chunk.getInhabitedTime() == 0L) {
            FILA.add(new Object[] {nivel, chunk.getPos(), nivel.getGameTime() + ESPERA});
            // os vizinhos sao conferidos de novo: o buraco na borda entre dois chunks so aparece quando os dois existem
            ChunkPos c = chunk.getPos();
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                LevelChunk viz = nivel.getChunkSource().getChunkNow(c.x + d[0], c.z + d[1]);
                if (viz != null && viz.getInhabitedTime() == 0L) {
                    FILA.add(new Object[] {nivel, viz.getPos(), nivel.getGameTime() + ESPERA});
                }
            }
        }
    }

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        for (int i = 0; i < 12; i++) {
            Object[] item = FILA.peek();
            if (item == null || ((ServerLevel) item[0]).getGameTime() < (long) item[2]) {
                return;
            }
            FILA.poll();
            ServerLevel nivel = (ServerLevel) item[0];
            ChunkPos pos = (ChunkPos) item[1];
            LevelChunk chunk = nivel.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk != null && chunk.getInhabitedTime() == 0L) {
                fecharMargens(nivel, chunk);
            }
        }
    }

    /** Fecha os buracos de ar encostados na agua deste chunk. Devolve quantos blocos foram fechados. */
    static int fecharMargens(ServerLevel nivel, LevelChunk chunk) {
        List<BlockPos> buracos = new ArrayList<>();
        LevelChunkSection[] secoes = chunk.getSections();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int s = 0; s < secoes.length; s++) {
            LevelChunkSection secao = secoes[s];
            int baseY = chunk.getSectionYFromSectionIndex(s) << 4;
            if (secao == null || secao.hasOnlyAir() || baseY + 15 < Y_MIN || baseY > Y_MAX
                    || !secao.getStates().maybeHas(e -> e.getFluidState().is(FluidTags.WATER))) {
                continue;
            }
            for (int y = 0; y < 16; y++) {
                int wy = baseY + y;
                if (wy < Y_MIN || wy > Y_MAX) {
                    continue;
                }
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        FluidState agua = secao.getFluidState(x, y, z);
                        if (agua.isEmpty() || !agua.is(FluidTags.WATER)
                                || (agua.hasProperty(FlowingFluid.FALLING) && agua.getValue(FlowingFluid.FALLING))
                                || (!agua.isSource() && agua.getAmount() <= 1)) {
                            continue; // agua caindo (cachoeira) e a ponta fina de um riacho sao normais
                        }
                        p.set(chunk.getPos().getMinBlockX() + x, wy, chunk.getPos().getMinBlockZ() + z);
                        if (chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - wy > FUNDO_MAXIMO) {
                            continue;
                        }
                        for (Direction d : Direction.Plane.HORIZONTAL) {
                            BlockPos lado = p.relative(d);
                            BlockState estado = estadoSeCarregado(nivel, lado);
                            if (estado != null && estado.isAir()) {
                                buracos.add(lado);
                            }
                        }
                    }
                }
            }
        }
        int fechados = 0;
        for (BlockPos b : buracos) {
            if (nivel.getBlockState(b).isAir()) {
                nivel.setBlock(b, chaoParecido(nivel, b), Block.UPDATE_CLIENTS);
                fechados++;
            }
        }
        return fechados;
    }

    /** O chao que fecha o buraco: o mesmo que esta embaixo ou em volta (terra, areia, cascalho...), senao pedra. */
    private static BlockState chaoParecido(ServerLevel nivel, BlockPos b) {
        for (BlockPos q : new BlockPos[] {b.below(), b.north(), b.south(), b.east(), b.west(), b.below(2)}) {
            BlockState e = estadoSeCarregado(nivel, q);
            if (e == null || e.isAir() || !e.getFluidState().isEmpty() || !e.isCollisionShapeFullBlock(nivel, q)
                    || e.hasBlockEntity()) {
                continue;
            }
            if (e.is(Blocks.GRASS_BLOCK) || e.is(Blocks.PODZOL) || e.is(Blocks.MYCELIUM)) {
                return Blocks.DIRT.defaultBlockState();
            }
            return e;
        }
        return Blocks.STONE.defaultBlockState();
    }

    private static BlockState estadoSeCarregado(ServerLevel nivel, BlockPos pos) {
        LevelChunk c = nivel.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return c == null ? null : c.getBlockState(pos);
    }
}
