package br.csmp.core.sculk;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2FloatMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Sculk passageiro no chao. So desenho: nenhum bloco do mundo e trocado. Quem quiser sculk num lugar chama
 * {@link #fonte} a cada tick; o bloco vai cobrindo aos poucos e, quando ninguem mais pede, apaga sozinho. Por isso
 * o rastro aparece na frente e some atras sem nada ficar para tras.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class SculkNoChao {
    private static final float SOBE = 0.16F;
    private static final float DESCE = 0.055F;
    private static final int LIMITE = 2600;

    private static final Long2FloatOpenHashMap FORCA = new Long2FloatOpenHashMap();
    private static final Long2FloatOpenHashMap PEDIDO = new Long2FloatOpenHashMap();
    private static final List<Mancha> MANCHAS = new ArrayList<>();
    private static ClientLevel mundo;
    private static int relogio;

    private SculkNoChao() {}

    private static final class Mancha {
        final SculkPayloads.Chao p;
        int idade;

        Mancha(SculkPayloads.Chao p) {
            this.p = p;
        }
    }

    public static void mancha(SculkPayloads.Chao p) {
        MANCHAS.add(new Mancha(p));
    }

    /** Pede sculk num disco em volta de um ponto (vale so por este tick). */
    public static void fonte(Vec3 centro, float raio, float forca) {
        ClientLevel nivel = Minecraft.getInstance().level;
        if (nivel == null || raio <= 0.3F) {
            return;
        }
        int r = Mth.ceil(raio);
        int cx = Mth.floor(centro.x);
        int cz = Mth.floor(centro.z);
        int cy = Mth.floor(centro.y + 0.5D);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double x = cx + dx + 0.5D - centro.x;
                double z = cz + dz + 0.5D - centro.z;
                float borda = raio + ruido(cx + dx, cz + dz) * 1.6F - 0.8F;
                float d = (float) Math.sqrt(x * x + z * z);
                if (d > borda) {
                    continue;
                }
                float quer = forca * Mth.clamp((borda - d) / 1.6F, 0.25F, 1.0F);
                // o topo de cada coluna perto da altura pedida (degraus e barrancos tambem)
                for (int y = cy + 3; y >= cy - 5; y--) {
                    p.set(cx + dx, y, cz + dz);
                    BlockState s = nivel.getBlockState(p);
                    if (s.isSolidRender(nivel, p) && !nivel.getBlockState(p.above()).isSolidRender(nivel, p.above())) {
                        long chave = p.asLong();
                        if (quer > PEDIDO.get(chave)) {
                            PEDIDO.put(chave, quer);
                        }
                        break;
                    }
                }
            }
        }
    }

    static float ruido(int x, int z) {
        long h = x * 341873128712L + z * 132897987541L;
        h ^= h >>> 29;
        h *= 0x5DEECE66DL;
        return ((h >>> 17) & 1023L) / 1023.0F;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != mundo) {
            mundo = mc.level;
            limpar();
        }
        if (mc.level == null || mc.isPaused()) {
            return;
        }
        relogio++;
        Iterator<Mancha> it = MANCHAS.iterator();
        while (it.hasNext()) {
            Mancha m = it.next();
            m.idade++;
            if (m.idade > m.p.ticks()) {
                it.remove();
                continue;
            }
            float cresce = Math.min(1.0F, m.idade / 40.0F);
            fonte(new Vec3(m.p.x(), m.p.y(), m.p.z()), m.p.raio() * (0.2F + 0.8F * cresce), 1.0F);
        }
        for (Long2FloatMap.Entry e : PEDIDO.long2FloatEntrySet()) {
            if (FORCA.size() >= LIMITE && !FORCA.containsKey(e.getLongKey())) {
                continue;
            }
            float atual = FORCA.get(e.getLongKey());
            if (atual < e.getFloatValue()) {
                FORCA.put(e.getLongKey(), Math.min(e.getFloatValue(), atual + SOBE));
            }
        }
        var chaves = FORCA.long2FloatEntrySet().fastIterator();
        while (chaves.hasNext()) {
            Long2FloatMap.Entry e = chaves.next();
            if (PEDIDO.get(e.getLongKey()) < e.getFloatValue()) {
                float novo = e.getFloatValue() - DESCE;
                if (novo <= 0.0F) {
                    chaves.remove();
                } else {
                    e.setValue(novo);
                }
            }
        }
        PEDIDO.clear();
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        limpar();
    }

    private static void limpar() {
        FORCA.clear();
        PEDIDO.clear();
        MANCHAS.clear();
    }

    /**
     * Desenha como no corpo do Tremor: o bloco de cima de cada coluna aparece como o nosso sculk
     * ({@link SculkVivoBlock}), um pouquinho maior que o bloco do mundo. Cada bloco aparece quando a forca passa do limiar dele,
     * entao o sculk se espalha e recua aos poucos, bloco a bloco.
     */
    @SubscribeEvent
    public static void desenhar(RenderLevelStageEvent evento) {
        if (evento.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || FORCA.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel nivel = mc.level;
        if (nivel == null) {
            return;
        }
        Vec3 cam = evento.getCamera().getPosition();
        PoseStack pilha = evento.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        var blocos = mc.getBlockRenderer();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (Long2FloatMap.Entry e : FORCA.long2FloatEntrySet()) {
            p.set(e.getLongKey());
            float limiar = 0.12F + 0.7F * ruido(p.getX() * 5 + p.getY(), p.getZ() * 11);
            if (e.getFloatValue() < limiar) {
                continue;
            }
            BlockState s = SculkVivoBlock.em(p);
            pilha.pushPose();
            pilha.translate(p.getX() - cam.x + 0.5D, p.getY() - cam.y + 0.5D, p.getZ() - cam.z + 0.5D);
            pilha.scale(1.004F, 1.004F, 1.004F);
            pilha.translate(-0.5F, -0.5F, -0.5F);
            int luz = LevelRenderer.getLightColor(nivel, p.above());
            blocos.renderSingleBlock(s, pilha, buffers, luz, OverlayTexture.NO_OVERLAY,
                    net.neoforged.neoforge.client.model.data.ModelData.EMPTY, RenderType.solid());
            pilha.popPose();
        }
        buffers.endBatch(RenderType.solid());
    }
}
