package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import br.csmp.core.mixin.OlhoAcessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Desenho guardado dos olhos parados (mod Olho de Betula). Um olho que nao esta olhando para ninguem fica fechado e
 * imovel, mas o mod remontava os ~mil pedacos dele a cada quadro. Aqui, o olho parado e montado uma vez, guardado na
 * placa de video e so redesenhado a cada quadro. Se ele abrir, mexer ou a luz em volta mudar, volta ao desenho normal
 * (e e montado de novo quando parar). Com um pacote de shaders do Iris ligado, nao faz nada.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class OlhoCache {
    private static final int MAXIMO = 800;

    private record Peca(RenderType tipo, VertexBuffer buffer) {}

    private static final class Entrada {
        long chave;
        List<Peca> pecas = List.of();
        long ultimoQuadro;
    }

    private static final Long2ObjectOpenHashMap<Entrada> CACHE = new Long2ObjectOpenHashMap<>();
    private static final LongArrayList AGORA = new LongArrayList();
    private static long quadro;
    private static boolean gravando;

    private OlhoCache() {}

    /**
     * Chamado no comeco do desenho de um olho. Devolve true se o olho ja foi desenhado pelo cache (o desenho normal deve
     * ser cancelado), false para seguir o desenho normal do mod.
     */
    public static boolean desenhar(BlockEntityRenderer<BlockEntity> renderer, BlockEntity olho, float parcial,
                                   MultiBufferSource buffers, int luz, int sobreposicao) {
        if (gravando || shaderLigado() || !(olho instanceof OlhoAcessor a)) {
            return false;
        }
        if (a.csmp$abertura() != a.csmp$aberturaAntes() || a.csmp$x() != a.csmp$xAntes()
                || a.csmp$y() != a.csmp$yAntes() || a.csmp$distancia() != a.csmp$distanciaAntes()) {
            return false; // mexendo: desenho normal
        }
        long chave = luz;
        chave = chave * 31 + sobreposicao;
        chave = chave * 31 + System.identityHashCode(olho.getBlockState());
        chave = chave * 31 + Float.floatToIntBits(a.csmp$abertura());
        chave = chave * 31 + Float.floatToIntBits(a.csmp$x());
        chave = chave * 31 + Float.floatToIntBits(a.csmp$y());
        chave = chave * 31 + Float.floatToIntBits(a.csmp$distancia());
        long pos = olho.getBlockPos().asLong();
        Entrada e = CACHE.get(pos);
        if (e == null || e.chave != chave) {
            if (e == null && CACHE.size() >= MAXIMO) {
                return false;
            }
            if (e == null) {
                e = new Entrada();
                CACHE.put(pos, e);
            }
            liberar(e);
            e.pecas = gravar(renderer, olho, parcial, luz, sobreposicao);
            e.chave = chave;
        }
        e.ultimoQuadro = quadro;
        AGORA.add(pos);
        return true;
    }

    /** Monta o olho uma vez, no espaco do proprio bloco, e manda para a placa de video. */
    private static List<Peca> gravar(BlockEntityRenderer<BlockEntity> renderer, BlockEntity olho, float parcial,
                                     int luz, int sobreposicao) {
        Map<RenderType, BufferBuilder> construtores = new LinkedHashMap<>();
        Map<RenderType, ByteBufferBuilder> memorias = new IdentityHashMap<>();
        MultiBufferSource fonte = tipo -> construtores.computeIfAbsent(tipo, t -> {
            ByteBufferBuilder m = new ByteBufferBuilder(16384);
            memorias.put(t, m);
            return new BufferBuilder(m, t.mode(), t.format());
        });
        gravando = true;
        try {
            renderer.render(olho, parcial, new PoseStack(), fonte, luz, sobreposicao);
        } finally {
            gravando = false;
        }
        List<Peca> pecas = new ArrayList<>();
        for (Map.Entry<RenderType, BufferBuilder> c : construtores.entrySet()) {
            MeshData malha = c.getValue().build();
            if (malha != null) {
                VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
                vb.bind();
                vb.upload(malha);
                pecas.add(new Peca(c.getKey(), vb));
            }
        }
        VertexBuffer.unbind();
        memorias.values().forEach(ByteBufferBuilder::close);
        return pecas;
    }

    /** Depois dos blocos com desenho proprio: desenha os olhos guardados deste quadro, agrupados por material. */
    @SubscribeEvent
    public static void depoisDosBlocos(RenderLevelStageEvent evento) {
        if (evento.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            return;
        }
        quadro++;
        if (!AGORA.isEmpty()) {
            Matrix4f vista = evento.getModelViewMatrix();
            Matrix4f projecao = evento.getProjectionMatrix();
            Vec3 cam = evento.getCamera().getPosition();
            Map<RenderType, List<Object[]>> porTipo = new LinkedHashMap<>();
            for (int i = 0; i < AGORA.size(); i++) {
                long p = AGORA.getLong(i);
                Entrada e = CACHE.get(p);
                if (e == null) {
                    continue;
                }
                Matrix4f m = new Matrix4f(vista).translate((float) (BlockPos.getX(p) - cam.x),
                        (float) (BlockPos.getY(p) - cam.y), (float) (BlockPos.getZ(p) - cam.z));
                // distancia ate a camera: o shader calcula a nevoa pela posicao do vertice, que aqui fica dentro do bloco
                float dist = (float) Math.sqrt(Math.pow(BlockPos.getX(p) + 0.5D - cam.x, 2) + Math.pow(BlockPos.getY(p) + 0.5D - cam.y, 2)
                        + Math.pow(BlockPos.getZ(p) + 0.5D - cam.z, 2));
                for (Peca peca : e.pecas) {
                    porTipo.computeIfAbsent(peca.tipo(), t -> new ArrayList<>()).add(new Object[] {m, peca.buffer(), dist});
                }
            }
            for (Map.Entry<RenderType, List<Object[]>> g : porTipo.entrySet()) {
                RenderType tipo = g.getKey();
                tipo.setupRenderState();
                ShaderInstance shader = RenderSystem.getShader();
                if (shader != null) {
                    float inicio = RenderSystem.getShaderFogStart(), fim = RenderSystem.getShaderFogEnd();
                    for (Object[] item : g.getValue()) {
                        VertexBuffer vb = (VertexBuffer) item[1];
                        float dist = (float) item[2];
                        // desloca a nevoa pela distancia do olho: ele fica tao enevoado quanto um bloco naquela distancia
                        RenderSystem.setShaderFogStart(inicio - dist);
                        RenderSystem.setShaderFogEnd(fim - dist);
                        vb.bind();
                        vb.drawWithShader((Matrix4f) item[0], projecao, shader);
                    }
                    RenderSystem.setShaderFogStart(inicio);
                    RenderSystem.setShaderFogEnd(fim);
                }
                tipo.clearRenderState();
            }
            VertexBuffer.unbind();
            AGORA.clear();
        }
        // olhos que sairam da vista ha um tempo liberam a placa de video
        if (quadro % 120 == 0) {
            var it = CACHE.long2ObjectEntrySet().iterator();
            while (it.hasNext()) {
                Entrada e = it.next().getValue();
                if (quadro - e.ultimoQuadro > 600) {
                    liberar(e);
                    it.remove();
                }
            }
        }
    }

    @SubscribeEvent
    public static void aoSair(ClientPlayerNetworkEvent.LoggingOut evento) {
        RenderSystem.recordRenderCall(() -> {
            CACHE.values().forEach(OlhoCache::liberar);
            CACHE.clear();
            AGORA.clear();
        });
    }

    private static void liberar(Entrada e) {
        for (Peca p : e.pecas) {
            p.buffer().close();
        }
        e.pecas = List.of();
    }

    private static long quadroShader = -1;
    private static boolean shaderCache;

    /** Pacote de shaders do Iris em uso? (nesse caso o desenho normal e mantido) */
    private static boolean shaderLigado() {
        if (quadroShader != quadro) {
            quadroShader = quadro;
            shaderCache = false;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Object inst = api.getMethod("getInstance").invoke(null);
                shaderCache = (Boolean) api.getMethod("isShaderPackInUse").invoke(inst);
            } catch (Throwable ignorado) {
                // sem Iris
            }
        }
        return shaderCache;
    }
}
