package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import br.csmp.core.sanidade.ServerSanidade;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

/**
 * O que acontece com quem esta dentro da Floresta das Betulas Indoceis, do lado do servidor:
 *  - a cada meio segundo manda para o cliente o quanto ele esta "fundo" na floresta (a neblina engrossa com isso);
 *  - a cada segundo confere os olhos do mod Olho de Betula por perto: os que estao olhando para ele drenam a
 *    sanidade (como o nosso tronco com olho) e soltam um brilho vermelho, como o de uma tocha de redstone.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class FlorestaServidor {
    private static final DustParticleOptions BRILHO = new DustParticleOptions(new Vector3f(1.0F, 0.08F, 0.05F), 0.9F);
    private static final Map<UUID, Float> ENVIADO = new HashMap<>();

    private FlorestaServidor() {}

    @SubscribeEvent
    public static void aoTick(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador) || !(jogador.level() instanceof ServerLevel nivel)) {
            return;
        }
        long tempo = nivel.getGameTime();
        if ((tempo + jogador.getId()) % 10L != 0L) {
            return;
        }
        // a profundidade vem do bioma que de fato esta pintado no mapa (e nao do centro calculado): se os mods de
        // terreno mudarem depois que o mundo foi gerado, o centro calculado pode mudar, mas o bioma pintado nao
        boolean dentro = nivel.dimension() == Level.OVERWORLD
                && nivel.getBiome(jogador.blockPosition()).is(Bosques.BIOMA);
        float fundo = dentro ? (float) Math.min(1.0D, distanciaAteAFora(nivel, jogador.blockPosition()) / Bosques.RAIO) : 0.0F;
        Float antes = ENVIADO.get(jogador.getUUID());
        if (antes == null || Math.abs(antes - fundo) > 0.01F || (fundo == 0.0F && antes != 0.0F)) {
            ENVIADO.put(jogador.getUUID(), fundo);
            PacketDistributor.sendToPlayer(jogador, new NeblinaPayload(fundo));
        }
        if (dentro && (tempo + jogador.getId()) % 20L == 0L) {
            olhosOlhando(nivel, jogador, tempo);
        }
    }

    /**
     * Distancia ate a borda da floresta, medida no bioma pintado: 16 direcoes, de 6 em 6 blocos, ate achar um bioma
     * que nao e o das Betulas. So olha chunks carregados (um chunk nao carregado conta como floresta seguindo).
     */
    private static double distanciaAteAFora(ServerLevel nivel, BlockPos pos) {
        double menor = Bosques.RAIO;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int d = 0; d < 16; d++) {
            double ang = d * Math.PI / 8.0D;
            double dx = Math.cos(ang), dz = Math.sin(ang);
            for (int passo = 6; passo < menor; passo += 6) {
                int x = pos.getX() + (int) Math.round(dx * passo);
                int z = pos.getZ() + (int) Math.round(dz * passo);
                if (!nivel.hasChunk(x >> 4, z >> 4)) {
                    break;
                }
                p.set(x, pos.getY(), z);
                if (!nivel.getBiome(p).is(Bosques.BIOMA)) {
                    menor = passo;
                    break;
                }
            }
        }
        return menor;
    }

    /** Olhos do mod Olho de Betula (bloco com entidade) a ate 2 chunks, que estao mirando este jogador. */
    private static void olhosOlhando(ServerLevel nivel, ServerPlayer jogador, long tempo) {
        int cx = jogador.getBlockX() >> 4;
        int cz = jogador.getBlockZ() >> 4;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (!nivel.hasChunk(cx + dx, cz + dz)) {
                    continue;
                }
                LevelChunk chunk = nivel.getChunk(cx + dx, cz + dz);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    ResourceLocation tipo = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
                    if (tipo == null || !"olho_betula".equals(tipo.getNamespace())) {
                        continue;
                    }
                    // so os olhos a ate 24 blocos (antes montava os dados de todos os olhos de 25 chunks, a cada segundo)
                    if (be.getBlockPos().distToCenterSqr(jogador.position()) > 24.0D * 24.0D
                            || be.getUpdateTag(nivel.registryAccess()).getInt("Watching") != jogador.getId()) {
                        continue;
                    }
                    ServerSanidade.drenarOlho(jogador, tempo);
                    BlockPos p = be.getBlockPos();
                    nivel.sendParticles(BRILHO, p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D, 3, 0.18D, 0.18D, 0.18D, 0.0D);
                }
            }
        }
    }

    @SubscribeEvent
    public static void aoSair(PlayerEvent.PlayerLoggedOutEvent evento) {
        ENVIADO.remove(evento.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void aoTrocarDeMundo(PlayerEvent.PlayerChangedDimensionEvent evento) {
        ENVIADO.remove(evento.getEntity().getUUID());
    }
}
