package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Brilho vermelho fraco em volta de cada olho da Floresta das Betulas, pedido do lider (a luz do bloco e branca, nao
 * da para tingir). E um borrao redondo virado para a camera, somado a cor do que esta atras (como os olhos da aranha),
 * entao some na nevoa junto com o resto. Um quadrado por bloco de olho: custo desprezivel.
 */
public final class BrilhoDosOlhos {
    private static final RenderType TIPO = RenderType.eyes(
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/misc/brilho_olho.png"));
    /** Raio do brilho em blocos. */
    private static final float RAIO = 1.3F;
    /** Cor somada no centro do brilho (vermelho fraco). */
    private static final float R = 0.28F, G = 0.035F, B = 0.02F;

    private BrilhoDosOlhos() {}

    /** Chamado no desenho de cada olho, com a pose ja na origem do bloco. */
    public static void desenhar(BlockEntity olho, PoseStack pose, MultiBufferSource buffers) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        var pos = olho.getBlockPos();
        Vec3 centro = new Vec3(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
        Vec3 paraCamera = camera.getPosition().subtract(centro);
        double dist = paraCamera.length();
        if (dist < 0.8D) {
            return;
        }
        // um pouco para fora do tronco, do lado da camera, para o brilho nao ficar escondido dentro do bloco
        Vec3 meio = paraCamera.scale(0.7D / dist).add(0.5D, 0.5D, 0.5D);
        Vector3f esquerda = camera.getLeftVector().mul(RAIO, new Vector3f());
        Vector3f cima = camera.getUpVector().mul(RAIO, new Vector3f());
        Matrix4f m = pose.last().pose();
        VertexConsumer v = buffers.getBuffer(TIPO);
        canto(v, m, meio, esquerda, cima, -1, -1, 0, 1);
        canto(v, m, meio, esquerda, cima, -1, 1, 0, 0);
        canto(v, m, meio, esquerda, cima, 1, 1, 1, 0);
        canto(v, m, meio, esquerda, cima, 1, -1, 1, 1);
    }

    private static void canto(VertexConsumer v, Matrix4f m, Vec3 meio, Vector3f esquerda, Vector3f cima,
                              int lado, int alto, float u, float vv) {
        float x = (float) meio.x + esquerda.x() * lado + cima.x() * alto;
        float y = (float) meio.y + esquerda.y() * lado + cima.y() * alto;
        float z = (float) meio.z + esquerda.z() * lado + cima.z() * alto;
        v.addVertex(m, x, y, z).setColor(R, G, B, 1.0F).setUv(u, vv).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0).setNormal(0.0F, 1.0F, 0.0F);
    }
}
