package br.csmp.core.som;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

/**
 * Mini visualizador 3D dos blocos em volta do Emissor, para o editor.
 * <p>
 * Feito para pesar pouco: tira uma "foto" da regiao uma vez (em pedacos de 16x16x16, um pedaco por quadro, para
 * nao travar) e guarda na placa de video. Depois so redesenha; a foto so e refeita quando o OP pede
 * ("Atualizar blocos"). Luz sempre cheia, sem nevoa.
 * <p>
 * Coordenadas: tudo relativo a {@link #origem} (o bloco do emissor). Cada pedaco guarda vertices relativos ao
 * proprio canto (igual ao jogo), e e deslocado na hora de desenhar.
 */
final class VisaoBlocos implements AutoCloseable {
    private static final RenderType[] CAMADAS = {RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout(),
            RenderType.translucent()};

    private record Pedaco(BlockPos canto, Map<RenderType, VertexBuffer> buffers) {}

    final BlockPos origem;
    final int raio;
    private final List<BlockPos> faltam = new ArrayList<>();
    private final List<Pedaco> prontos = new ArrayList<>();
    private int total;

    // camera (orbita)
    float giro = 225.0F;
    float inclinacao = 30.0F;
    float distancia;
    Vec3 foco = new Vec3(0.5D, 0.5D, 0.5D);

    // ultimo quadro desenhado (para clicar e arrastar)
    private Matrix4f projecao = new Matrix4f();
    private Matrix4f vista = new Matrix4f();
    private float rx;
    private float ry;
    private float rw;
    private float rh;

    VisaoBlocos(BlockPos origem, int raio) {
        this.origem = origem;
        this.raio = raio;
        this.distancia = raio * 1.6F;
        recomecar();
    }

    /** Joga fora a foto e tira de novo (em pedacos, ao longo dos proximos quadros). */
    void recomecar() {
        liberar();
        faltam.clear();
        int x0 = Math.floorDiv(origem.getX() - raio, 16);
        int x1 = Math.floorDiv(origem.getX() + raio, 16);
        int y0 = Math.floorDiv(origem.getY() - raio, 16);
        int y1 = Math.floorDiv(origem.getY() + raio, 16);
        int z0 = Math.floorDiv(origem.getZ() - raio, 16);
        int z1 = Math.floorDiv(origem.getZ() + raio, 16);
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    faltam.add(new BlockPos(x * 16, y * 16, z * 16));
                }
            }
        }
        // os pedacos mais perto do bloco primeiro
        faltam.sort((a, b) -> Double.compare(a.offset(8, 8, 8).distSqr(origem), b.offset(8, 8, 8).distSqr(origem)));
        total = faltam.size();
    }

    float progresso() {
        return total == 0 ? 1.0F : 1.0F - faltam.size() / (float) total;
    }

    private boolean dentro(BlockPos p) {
        return Math.abs(p.getX() - origem.getX()) <= raio && Math.abs(p.getY() - origem.getY()) <= raio
                && Math.abs(p.getZ() - origem.getZ()) <= raio;
    }

    /** Monta ate {@code orcamentoMs} de pedacos neste quadro (pelo menos um). */
    void montar(long orcamentoMs) {
        ClientLevel mundo = Minecraft.getInstance().level;
        if (mundo == null || faltam.isEmpty()) {
            return;
        }
        long fim = System.nanoTime() + orcamentoMs * 1_000_000L;
        do {
            prontos.add(montarPedaco(mundo, faltam.remove(0)));
        } while (!faltam.isEmpty() && System.nanoTime() < fim);
    }

    private Pedaco montarPedaco(ClientLevel mundo, BlockPos canto) {
        Regiao regiao = new Regiao(mundo);
        BlockRenderDispatcher blocos = Minecraft.getInstance().getBlockRenderer();
        Map<RenderType, BufferBuilder> construtores = new LinkedHashMap<>();
        Map<RenderType, ByteBufferBuilder> memorias = new IdentityHashMap<>();
        RandomSource aleatorio = RandomSource.create();
        PoseStack pilha = new PoseStack();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = 0; dx < 16; dx++) {
            for (int dy = 0; dy < 16; dy++) {
                for (int dz = 0; dz < 16; dz++) {
                    p.set(canto.getX() + dx, canto.getY() + dy, canto.getZ() + dz);
                    if (!dentro(p)) {
                        continue;
                    }
                    BlockState estado = mundo.getBlockState(p);
                    if (estado.isAir()) {
                        continue;
                    }
                    FluidState fluido = estado.getFluidState();
                    if (!fluido.isEmpty()) {
                        RenderType tipo = ItemBlockRenderTypes.getRenderLayer(fluido);
                        try {
                            blocos.renderLiquid(p.immutable(), regiao, construtor(construtores, memorias, tipo), estado, fluido);
                        } catch (RuntimeException ignorado) {
                            // fluido de mod que nao gosta de ser desenhado fora do mundo: fica sem
                        }
                    }
                    if (estado.getRenderShape() != RenderShape.MODEL) {
                        continue;
                    }
                    BakedModel modelo = blocos.getBlockModel(estado);
                    BlockPos imutavel = p.immutable();
                    ModelData dados = modelo.getModelData(regiao, imutavel, estado, mundo.getModelData(imutavel));
                    long semente = estado.getSeed(imutavel);
                    aleatorio.setSeed(semente);
                    for (RenderType tipo : modelo.getRenderTypes(estado, aleatorio, dados)) {
                        pilha.pushPose();
                        pilha.translate(dx, dy, dz);
                        try {
                            blocos.getModelRenderer().tesselateBlock(regiao, modelo, estado, imutavel, pilha,
                                    construtor(construtores, memorias, tipo), true, aleatorio, semente,
                                    net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, dados, tipo);
                        } catch (RuntimeException ignorado) {
                            // modelo de mod que quebra fora do mundo: pula o bloco
                        }
                        pilha.popPose();
                    }
                }
            }
        }
        Map<RenderType, VertexBuffer> buffers = new IdentityHashMap<>();
        for (Map.Entry<RenderType, BufferBuilder> c : construtores.entrySet()) {
            MeshData malha = c.getValue().build();
            if (malha != null) {
                VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
                vb.bind();
                vb.upload(malha);
                buffers.put(c.getKey(), vb);
            }
        }
        VertexBuffer.unbind();
        memorias.values().forEach(ByteBufferBuilder::close);
        return new Pedaco(canto, buffers);
    }

    private static BufferBuilder construtor(Map<RenderType, BufferBuilder> construtores,
                                            Map<RenderType, ByteBufferBuilder> memorias, RenderType tipo) {
        RenderType camada = tipo;
        boolean conhecida = false;
        for (RenderType c : CAMADAS) {
            conhecida |= c == tipo;
        }
        if (!conhecida) {
            camada = RenderType.cutout();
        }
        return construtores.computeIfAbsent(camada, t -> {
            ByteBufferBuilder m = new ByteBufferBuilder(32768);
            memorias.put(t, m);
            return new BufferBuilder(m, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        });
    }

    // ================= camera =================

    void girar(float dGiro, float dInclinacao) {
        giro = (giro + dGiro) % 360.0F;
        inclinacao = Math.max(-89.0F, Math.min(89.0F, inclinacao + dInclinacao));
    }

    void aproximar(boolean perto) {
        distancia = Math.max(2.0F, Math.min(raio * 6.0F, distancia * (perto ? 0.85F : 1.18F)));
    }

    private Matrix4f montarVista() {
        return new Matrix4f()
                .translate(0.0F, 0.0F, -distancia)
                .rotateX((float) Math.toRadians(inclinacao))
                .rotateY((float) Math.toRadians(giro))
                .translate((float) -foco.x, (float) -foco.y, (float) -foco.z);
    }

    // ================= desenho =================

    /** Linhas (em coordenadas relativas a origem) para desenhar por cima dos blocos. */
    interface Desenhista {
        void linhas(BufferBuilder construtor);
    }

    /**
     * Desenha dentro do retangulo (coordenadas reais da GUI, ja com escala). Chamar com o GuiGraphics descarregado
     * ({@code flush}).
     */
    void desenhar(float x, float y, float w, float h, Desenhista extra) {
        Minecraft mc = Minecraft.getInstance();
        Window janela = mc.getWindow();
        double escala = janela.getGuiScale();
        int px = (int) Math.round(x * escala);
        int pw = (int) Math.round(w * escala);
        int ph = (int) Math.round(h * escala);
        int py = janela.getHeight() - (int) Math.round((y + h) * escala);
        rx = x;
        ry = y;
        rw = w;
        rh = h;
        if (pw <= 2 || ph <= 2) {
            return;
        }
        projecao = new Matrix4f().setPerspective((float) Math.toRadians(60.0D), pw / (float) ph, 0.05F, raio * 12.0F + 64.0F);
        vista = montarVista();

        float nevoaInicio = RenderSystem.getShaderFogStart();
        float nevoaFim = RenderSystem.getShaderFogEnd();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.viewport(px, py, pw, ph);
        RenderSystem.enableScissor(px, py, pw, ph);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        try {
            for (RenderType camada : CAMADAS) {
                boolean algum = false;
                for (Pedaco pedaco : prontos) {
                    algum |= pedaco.buffers().containsKey(camada);
                }
                if (!algum) {
                    continue;
                }
                camada.setupRenderState();
                ShaderInstance shader = RenderSystem.getShader();
                if (shader != null) {
                    for (Pedaco pedaco : prontos) {
                        VertexBuffer vb = pedaco.buffers().get(camada);
                        if (vb == null) {
                            continue;
                        }
                        Matrix4f m = new Matrix4f(vista).translate(pedaco.canto().getX() - origem.getX(),
                                pedaco.canto().getY() - origem.getY(), pedaco.canto().getZ() - origem.getZ());
                        if (shader.CHUNK_OFFSET != null) {
                            shader.CHUNK_OFFSET.set(0.0F, 0.0F, 0.0F);
                        }
                        vb.bind();
                        vb.drawWithShader(m, projecao, shader);
                    }
                }
                camada.clearRenderState();
            }
            VertexBuffer.unbind();

            // linhas: uma vez fraca atravessando os blocos, outra forte so onde aparece
            RenderSystem.setProjectionMatrix(projecao, VertexSorting.DISTANCE_TO_ORIGIN);
            var mv = RenderSystem.getModelViewStack();
            mv.pushMatrix();
            mv.identity();
            mv.mul(vista);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.lineWidth(2.0F);
            for (int passe = 0; passe < 2; passe++) {
                if (passe == 0) {
                    RenderSystem.disableDepthTest();
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 0.28F);
                } else {
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthFunc(GL11.GL_LEQUAL);
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                }
                BufferBuilder linhas = Tesselator.getInstance().begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
                extra.linhas(linhas);
                MeshData malha = linhas.build();
                if (malha != null) {
                    BufferUploader.drawWithShader(malha);
                }
            }
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.lineWidth(1.0F);
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
        } finally {
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.setShaderFogStart(nevoaInicio);
            RenderSystem.setShaderFogEnd(nevoaFim);
            RenderSystem.disableScissor();
            RenderSystem.viewport(0, 0, janela.getWidth(), janela.getHeight());
            // o que a GUI desenhar depois nao pode ficar escondido atras da profundidade dos blocos
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
        }
    }

    /** Ponto relativo -> tela (GUI); null se atras da camera. [x, y, profundidade]. */
    float[] naTela(double x, double y, double z) {
        Vector4f v = new Vector4f((float) x, (float) y, (float) z, 1.0F);
        vista.transform(v);
        projecao.transform(v);
        if (v.w <= 0.01F) {
            return null;
        }
        float nx = v.x / v.w;
        float ny = v.y / v.w;
        return new float[] {rx + (nx * 0.5F + 0.5F) * rw, ry + (1.0F - (ny * 0.5F + 0.5F)) * rh, v.z / v.w};
    }

    /** Raio do mouse (GUI) em coordenadas relativas: [origem, direcao]. */
    Vec3[] raioDoMouse(double mx, double my) {
        float nx = (float) ((mx - rx) / rw * 2.0D - 1.0D);
        float ny = (float) (1.0D - (my - ry) / rh * 2.0D);
        Matrix4f inv = new Matrix4f(projecao).mul(vista).invert();
        Vector4f perto = new Vector4f(nx, ny, -1.0F, 1.0F);
        Vector4f longe = new Vector4f(nx, ny, 1.0F, 1.0F);
        inv.transform(perto);
        inv.transform(longe);
        Vec3 a = new Vec3(perto.x / perto.w, perto.y / perto.w, perto.z / perto.w);
        Vec3 b = new Vec3(longe.x / longe.w, longe.y / longe.w, longe.z / longe.w);
        return new Vec3[] {a, b.subtract(a).normalize()};
    }

    /** Direcao "para frente" da camera, no chao (para arrastar na vertical). */
    Vec3 frenteNoChao() {
        double g = Math.toRadians(giro);
        return new Vec3(-Math.sin(g), 0.0D, Math.cos(g));
    }

    private void liberar() {
        for (Pedaco p : prontos) {
            p.buffers().values().forEach(VertexBuffer::close);
        }
        prontos.clear();
    }

    @Override
    public void close() {
        liberar();
        faltam.clear();
    }

    // ================= mundo visto pela foto =================

    /** O mundo de verdade, mas so dentro da regiao (fora e ar, para as bordas aparecerem) e com luz cheia. */
    private final class Regiao implements BlockAndTintGetter {
        private final ClientLevel mundo;

        Regiao(ClientLevel mundo) {
            this.mundo = mundo;
        }

        @Override
        public float getShade(Direction direcao, boolean sombra) {
            return mundo.getShade(direcao, sombra);
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return mundo.getLightEngine();
        }

        @Override
        public int getBrightness(LightLayer camada, BlockPos pos) {
            return 15;
        }

        @Override
        public int getRawBrightness(BlockPos pos, int escuro) {
            return 15;
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver cor) {
            return mundo.getBlockTint(pos, cor);
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return dentro(pos) ? mundo.getBlockEntity(pos) : null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return dentro(pos) ? mundo.getBlockState(pos) : Blocks.AIR.defaultBlockState();
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return dentro(pos) ? mundo.getFluidState(pos) : Fluids.EMPTY.defaultFluidState();
        }

        @Override
        public int getHeight() {
            return mundo.getHeight();
        }

        @Override
        public int getMinBuildHeight() {
            return mundo.getMinBuildHeight();
        }

        @Override
        public ModelData getModelData(BlockPos pos) {
            return mundo.getModelData(pos);
        }
    }
}
