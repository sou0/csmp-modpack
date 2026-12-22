package br.csmp.core.paz;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

/**
 * Desenha a porta do Profeta (3 x 3) a partir do bloco do meio: a folha de madeira pintada com ferragens, o
 * buraco do postigo com duas grades, e do lado de dentro a placa do postigo que corre na guia, o ferrolho e as
 * dobradicas. A porta gira na dobradica (oeste) para dentro da Biblioteca; a placa corre para o lado.
 *
 * <p>Coordenadas relativas ao bloco do meio: a porta vai de x -1 a 2 e de y -1 a 2; a folha fica entre z 0,40
 * (lado de dentro, a Biblioteca) e z 0,60 (lado de fora, o saguao). Na textura, cada face tem 48 x 48 pixels.
 */
public class PortaProfetaRenderer implements BlockEntityRenderer<PortaProfetaBlock.BE> {
    private static final ResourceLocation TEXTURA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/porta_profeta.png");
    private static final float X0 = -1.0F, X1 = 2.0F, Y1 = 2.0F;
    private static final float ZD = 0.40F, ZF = 0.60F;
    /** O buraco do postigo, em pixels da face (i para a direita de quem olha, j para baixo). */
    private static final int HI0 = 20, HI1 = 28, HJ0 = 16, HJ1 = 24;

    public PortaProfetaRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    private static float xf(float i) { return X0 + i / 16.0F; }   // face de fora
    private static float xd(float i) { return X1 - i / 16.0F; }   // face de dentro
    private static float yy(float j) { return Y1 - j / 16.0F; }

    private int luz;

    private void quad(VertexConsumer vc, PoseStack.Pose p,
                      float ax, float ay, float az, float bx, float by, float bz,
                      float cx, float cy, float cz, float dx, float dy, float dz,
                      float u0, float v0, float u1, float v1, float nx, float ny, float nz) {
        vertice(vc, p, ax, ay, az, u0, v0, nx, ny, nz);
        vertice(vc, p, bx, by, bz, u1, v0, nx, ny, nz);
        vertice(vc, p, cx, cy, cz, u1, v1, nx, ny, nz);
        vertice(vc, p, dx, dy, dz, u0, v1, nx, ny, nz);
    }

    private void vertice(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float u, float v,
                         float nx, float ny, float nz) {
        vc.addVertex(p, x, y, z).setColor(0xFFFFFFFF).setUv(u / 128.0F, v / 128.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(this.luz).setNormal(p, nx, ny, nz);
    }

    /** Um retangulo da face de fora (i0..i1, j0..j1 em pixels da face). */
    private void fora(VertexConsumer vc, PoseStack.Pose p, int i0, int j0, int i1, int j1) {
        quad(vc, p, xf(i0), yy(j0), ZF, xf(i1), yy(j0), ZF, xf(i1), yy(j1), ZF, xf(i0), yy(j1), ZF,
                i0, j0, i1, j1, 0, 0, 1);
    }

    private void dentro(VertexConsumer vc, PoseStack.Pose p, int i0, int j0, int i1, int j1) {
        quad(vc, p, xd(i0), yy(j0), ZD, xd(i1), yy(j0), ZD, xd(i1), yy(j1), ZD, xd(i0), yy(j1), ZD,
                48 + i0, j0, 48 + i1, j1, 0, 0, -1);
    }

    /** Uma caixa com a mesma regiao da textura em todas as faces. */
    private void caixa(VertexConsumer vc, PoseStack.Pose p, float x0, float y0, float z0, float x1, float y1, float z1,
                       float u0, float v0, float u1, float v1) {
        quad(vc, p, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, u0, v0, u1, v1, 0, 0, -1);
        quad(vc, p, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, u0, v0, u1, v1, 0, 0, 1);
        quad(vc, p, x0, y1, z1, x0, y1, z0, x0, y0, z0, x0, y0, z1, u0, v0, u1, v1, -1, 0, 0);
        quad(vc, p, x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0, u0, v0, u1, v1, 1, 0, 0);
        quad(vc, p, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, u0, v0, u1, v1, 0, 1, 0);
        quad(vc, p, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, u0, v0, u1, v1, 0, -1, 0);
    }

    private void ferro(VertexConsumer vc, PoseStack.Pose p, float x0, float y0, float z0, float x1, float y1, float z1) {
        caixa(vc, p, Math.min(x0, x1), Math.min(y0, y1), z0, Math.max(x0, x1), Math.max(y0, y1), z1, 16, 64, 20, 68);
    }

    @Override
    public void render(PortaProfetaBlock.BE porta, float parcial, PoseStack pilha, MultiBufferSource buffers,
                       int luz, int sobreposto) {
        this.luz = luz;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURA));
        pilha.pushPose();
        // gira na dobradica (canto oeste) para dentro da Biblioteca
        float angulo = 92.0F * porta.abertura(parcial);
        pilha.translate(X0, 0.0F, 0.5F);
        pilha.mulPose(Axis.YP.rotationDegrees(angulo));
        pilha.translate(-X0, 0.0F, -0.5F);
        PoseStack.Pose p = pilha.last();

        // as duas faces, em volta do buraco do postigo
        int[][] partes = {{0, 0, 48, HJ0}, {0, HJ1, 48, 48}, {0, HJ0, HI0, HJ1}, {HI1, HJ0, 48, HJ1}};
        for (int[] r : partes) {
            fora(vc, p, r[0], r[1], r[2], r[3]);
            dentro(vc, p, r[0], r[1], r[2], r[3]);
        }
        // bordas da folha (madeira)
        quad(vc, p, X0, Y1, ZD, X0, Y1, ZF, X0, -1, ZF, X0, -1, ZD, 96, 0, 99, 48, -1, 0, 0);
        quad(vc, p, X1, Y1, ZF, X1, Y1, ZD, X1, -1, ZD, X1, -1, ZF, 96, 0, 99, 48, 1, 0, 0);
        quad(vc, p, X0, Y1, ZD, X1, Y1, ZD, X1, Y1, ZF, X0, Y1, ZF, 96, 0, 99, 48, 0, 1, 0);
        quad(vc, p, X0, -1, ZF, X1, -1, ZF, X1, -1, ZD, X0, -1, ZD, 96, 0, 99, 48, 0, -1, 0);
        // dentro do buraco: ferro
        float hx0 = xf(HI0), hx1 = xf(HI1), hy0 = yy(HJ1), hy1 = yy(HJ0);
        quad(vc, p, hx0, hy1, ZD, hx1, hy1, ZD, hx1, hy1, ZF, hx0, hy1, ZF, 16, 64, 20, 68, 0, -1, 0);
        quad(vc, p, hx0, hy0, ZF, hx1, hy0, ZF, hx1, hy0, ZD, hx0, hy0, ZD, 16, 64, 20, 68, 0, 1, 0);
        quad(vc, p, hx0, hy1, ZF, hx0, hy1, ZD, hx0, hy0, ZD, hx0, hy0, ZF, 16, 64, 20, 68, 1, 0, 0);
        quad(vc, p, hx1, hy1, ZD, hx1, hy1, ZF, hx1, hy0, ZF, hx1, hy0, ZD, 16, 64, 20, 68, -1, 0, 0);
        // duas grades finas no buraco
        ferro(vc, p, xf(22), hy0, 0.47F, xf(23), hy1, 0.53F);
        ferro(vc, p, xf(25), hy0, 0.47F, xf(26), hy1, 0.53F);

        // lado de dentro: a placa do postigo corre na guia (12 x 10 pixels)
        float corre = 14.0F * porta.postigo(parcial);
        float pi0 = 18 + corre, pi1 = 30 + corre;
        float px0 = xd(pi1), px1 = xd(pi0), py0 = yy(25), py1 = yy(15);
        float pz0 = ZD - 0.045F;
        quad(vc, p, px1, py1, pz0, px0, py1, pz0, px0, py0, pz0, px1, py0, pz0, 0, 64, 12, 74, 0, 0, -1);
        quad(vc, p, px0, py1, pz0, px1, py1, pz0, px1, py1, ZD, px0, py1, ZD, 16, 64, 20, 68, 0, 1, 0);
        quad(vc, p, px0, py0, ZD, px1, py0, ZD, px1, py0, pz0, px0, py0, pz0, 16, 64, 20, 68, 0, -1, 0);
        quad(vc, p, px0, py1, ZD, px0, py1, pz0, px0, py0, pz0, px0, py0, ZD, 16, 64, 20, 68, -1, 0, 0);
        quad(vc, p, px1, py1, pz0, px1, py1, ZD, px1, py0, ZD, px1, py0, pz0, 16, 64, 20, 68, 1, 0, 0);
        // guias da placa
        ferro(vc, p, xd(15), yy(14), ZD - 0.06F, xd(44), yy(13), ZD);
        ferro(vc, p, xd(15), yy(26), ZD - 0.06F, xd(44), yy(25), ZD);
        // ferrolho e puxador
        ferro(vc, p, xd(4), yy(33), ZD - 0.05F, xd(24), yy(30), ZD);
        ferro(vc, p, xd(12), yy(30), ZD - 0.09F, xd(14), yy(27), ZD - 0.05F);
        // dobradicas (no canto oeste, do lado de dentro)
        ferro(vc, p, X0 - 0.03F, yy(12), ZD - 0.07F, X0 + 0.08F, yy(7), ZD);
        ferro(vc, p, X0 - 0.03F, yy(39), ZD - 0.07F, X0 + 0.08F, yy(34), ZD);
        pilha.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(PortaProfetaBlock.BE porta) {
        return new AABB(porta.getBlockPos()).inflate(4.0D);
    }
}
