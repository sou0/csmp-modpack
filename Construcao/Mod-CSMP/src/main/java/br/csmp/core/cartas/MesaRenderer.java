package br.csmp.core.cartas;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * O tomo dos Guardioes, deitado no pulpito: um livro grosso de couro vinho com cantoneiras de ouro. Sem ninguem perto
 * ele fica fechado, com o fecho; quem chega faz o livro abrir, as folhas virarem e a escrita dourada brilhar.
 * Desenhado a mao (em pixels, com a lombada no eixo z e o leitor do lado -z), depois inclinado como a tampa do pulpito.
 */
public class MesaRenderer implements BlockEntityRenderer<MesaDasCartasBE> {
    private static final ResourceLocation TEXTURA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/tomo_guardioes.png");
    private static final ResourceLocation BRILHO =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/tomo_guardioes_brilho.png");
    /** Altura do tampo do pulpito (pixels) e a inclinacao dele. */
    static final float TAMPO = 13.0F;
    static final float INCLINACAO = 22.5F;

    // regioes da textura (texels de 64)
    private static final float[] CAPA_FORA = {0, 0, 12, 18};
    private static final float[] CAPA_DENTRO = {12, 0, 24, 18};
    private static final float[] PAGINA_E = {24, 0, 35, 17};
    private static final float[] PAGINA_D = {36, 0, 47, 17};
    private static final float[] BORDA_FOLHAS = {48, 0, 64, 4};
    private static final float[] BORDA_CAPA = {48, 4, 64, 6};
    private static final float[] OURO = {48, 6, 52, 10};

    private static final float CAPA = 0.5F;        // espessura da capa
    private static final float FOLHAS = 1.2F;      // espessura do bloco de folhas de cada lado
    private static final float LARG = 6.2F, COMP = 4.6F;

    private int luz;
    private int cor = 0xFFFFFFFF;

    public MesaRenderer(BlockEntityRendererProvider.Context contexto) {
    }

    @Override
    public void render(MesaDasCartasBE mesa, float parcial, PoseStack pose, MultiBufferSource buffers, int luz, int sobreposto) {
        float t = mesa.tempo + parcial;
        float a = Mth.lerp(parcial, mesa.aberturaAntes, mesa.abertura);
        a = a * a * (3.0F - 2.0F * a);
        Direction frente = mesa.getBlockState().hasProperty(MesaDasCartasBlock.FACING)
                ? mesa.getBlockState().getValue(MesaDasCartasBlock.FACING) : Direction.NORTH;
        this.luz = LightTexture.pack(Math.max(7, LightTexture.block(luz)), LightTexture.sky(luz));

        pose.pushPose();
        pose.translate(0.5F, TAMPO / 16.0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - frente.toYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(-INCLINACAO));
        pose.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        pose.translate(0.0F, 0.02F, 0.6F);

        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURA));
        PoseStack.Pose p = pose.last();
        float topoFolhas = CAPA + FOLHAS;
        // metade esquerda, sempre deitada
        caixa(vc, p, -LARG, 0, -COMP, 0, CAPA, COMP, CAPA_DENTRO, CAPA_FORA, BORDA_CAPA, BORDA_CAPA);
        caixa(vc, p, -LARG + 0.4F, CAPA, -COMP + 0.3F, -0.15F, topoFolhas, COMP - 0.3F, PAGINA_E, BORDA_FOLHAS, BORDA_FOLHAS, BORDA_FOLHAS);
        // lombada
        caixa(vc, p, -0.6F, -0.25F, -COMP, 0.6F, CAPA, COMP, BORDA_CAPA, BORDA_CAPA, BORDA_CAPA, BORDA_CAPA);
        // metade direita: gira por cima da esquerda quando o livro fecha
        pose.pushPose();
        pose.translate(0.0F, topoFolhas, 0.0F);
        pose.mulPose(Axis.ZP.rotation((1.0F - a) * Mth.PI));
        pose.translate(0.0F, -topoFolhas, 0.0F);
        p = pose.last();
        caixa(vc, p, 0, 0, -COMP, LARG, CAPA, COMP, CAPA_DENTRO, CAPA_FORA, BORDA_CAPA, BORDA_CAPA);
        caixa(vc, p, 0.15F, CAPA, -COMP + 0.3F, LARG - 0.4F, topoFolhas, COMP - 0.3F, PAGINA_D, BORDA_FOLHAS, BORDA_FOLHAS, BORDA_FOLHAS);
        pose.popPose();
        p = pose.last();
        // fecho de ouro, so com o livro fechado
        if (a < 0.25F) {
            float h = 2.0F * topoFolhas;
            caixa(vc, p, -LARG - 0.4F, 0, -0.7F, -LARG, h, 0.7F, OURO, OURO, OURO, OURO);
        }
        // fita marcadora saindo do lado do leitor
        caixa(vc, p, -0.4F, topoFolhas + 0.01F, -COMP - 1.6F, 0.4F, topoFolhas + 0.06F, -COMP + 1.0F, OURO_FITA, OURO_FITA, OURO_FITA, OURO_FITA);
        // a folha que vira
        float virando = 0.0F;
        if (a > 0.9F) {
            float folha = Mth.lerp(parcial, mesa.folhaAntes, mesa.folha);
            virando = Mth.clamp(Mth.frac(folha) * 1.4F - 0.2F, 0.0F, 1.0F);
            if (virando > 0.0F && virando < 1.0F) {
                pose.pushPose();
                pose.translate(0.0F, topoFolhas + 0.03F, 0.0F);
                pose.mulPose(Axis.ZP.rotation(virando * Mth.PI));
                p = pose.last();
                caixa(vc, p, 0.15F, 0, -COMP + 0.35F, LARG - 0.5F, 0.05F, COMP - 0.35F, PAGINA_D, PAGINA_E, BORDA_FOLHAS, BORDA_FOLHAS);
                pose.popPose();
                p = pose.last();
            }
        }
        // a escrita dourada brilha (so com o livro aberto)
        if (a > 0.05F) {
            int b = (int) (255 * a * (0.65F + 0.35F * Mth.sin(t * 0.08F)));
            VertexConsumer brilho = buffers.getBuffer(RenderType.eyes(BRILHO));
            this.cor = 0xFF000000 | b << 16 | b << 8 | b;
            int luzAntes = this.luz;
            this.luz = LightTexture.FULL_BRIGHT;
            topo(brilho, p, -LARG + 0.4F, topoFolhas + 0.02F, -COMP + 0.3F, -0.15F, COMP - 0.3F, PAGINA_E);
            if (a > 0.98F) {
                topo(brilho, p, 0.15F, topoFolhas + 0.02F, -COMP + 0.3F, LARG - 0.4F, COMP - 0.3F, PAGINA_D);
            }
            this.cor = 0xFFFFFFFF;
            this.luz = luzAntes;
        }
        pose.popPose();
    }

    private static final float[] OURO_FITA = {52, 6, 54, 10};

    /** Uma caixa: topo e fundo com as suas regioes; os lados +-x com "lados" e os lados +-z com "pontas". */
    private void caixa(VertexConsumer vc, PoseStack.Pose p, float x0, float y0, float z0, float x1, float y1, float z1,
                       float[] topo, float[] fundo, float[] lados, float[] pontas) {
        quad(vc, p, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, topo, 0, 1, 0);
        quad(vc, p, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, fundo, 0, -1, 0);
        quad(vc, p, x1, y1, z0, x1, y0, z0, x1, y0, z1, x1, y1, z1, lados, 1, 0, 0);
        quad(vc, p, x0, y1, z1, x0, y0, z1, x0, y0, z0, x0, y1, z0, lados, -1, 0, 0);
        quad(vc, p, x0, y1, z0, x0, y0, z0, x1, y0, z0, x1, y1, z0, pontas, 0, 0, -1);
        quad(vc, p, x1, y1, z1, x1, y0, z1, x0, y0, z1, x0, y1, z1, pontas, 0, 0, 1);
    }

    private void topo(VertexConsumer vc, PoseStack.Pose p, float x0, float y, float z0, float x1, float z1, float[] uv) {
        quad(vc, p, x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1, uv, 0, 1, 0);
    }

    private void quad(VertexConsumer vc, PoseStack.Pose p, float ax, float ay, float az, float bx, float by, float bz,
                      float cx, float cy, float cz, float dx, float dy, float dz, float[] uv, float nx, float ny, float nz) {
        float u0 = uv[0] / 64.0F, v0 = uv[1] / 64.0F, u1 = uv[2] / 64.0F, v1 = uv[3] / 64.0F;
        vertice(vc, p, ax, ay, az, u0, v0, nx, ny, nz);
        vertice(vc, p, bx, by, bz, u1, v0, nx, ny, nz);
        vertice(vc, p, cx, cy, cz, u1, v1, nx, ny, nz);
        vertice(vc, p, dx, dy, dz, u0, v1, nx, ny, nz);
    }

    private void vertice(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float u, float v, float nx, float ny, float nz) {
        vc.addVertex(p, x, y, z).setColor(this.cor).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(this.luz)
                .setNormal(p, nx, ny, nz);
    }
}
