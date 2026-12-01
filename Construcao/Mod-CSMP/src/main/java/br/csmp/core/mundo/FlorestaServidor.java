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
        double borda = Double.MAX_VALUE;
        double raio = Bosques.RAIO;
        if (nivel.dimension() == Level.OVERWORLD) {
            int[] centro = Bosques.maisPerto(nivel, jogador.getBlockX(), jogador.getBlockZ());
            if (centro != null) {
                borda = Bosques.distanciaDaBorda(centro, jogador.getBlockX(), jogador.getBlockZ());
                raio = Bosques.raioNaDirecao(centro, jogador.getBlockX(), jogador.getBlockZ());
            }
        }
        // gradual: 0 na borda (um pouco antes dela) ate 1 so no centro, onde fica o cemiterio
        float fundo = borda > 8.0D ? 0.0F : (float) Math.max(0.0D, Math.min(1.0D, (8.0D - borda) / (raio + 8.0D)));
        Float antes = ENVIADO.get(jogador.getUUID());
        if (antes == null || Math.abs(antes - fundo) > 0.01F || (fundo == 0.0F && antes != 0.0F)) {
            ENVIADO.put(jogador.getUUID(), fundo);
            PacketDistributor.sendToPlayer(jogador, new NeblinaPayload(fundo));
        }
        if (borda <= 16.0D && (tempo + jogador.getId()) % 20L == 0L) {
            olhosOlhando(nivel, jogador, tempo);
        }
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
