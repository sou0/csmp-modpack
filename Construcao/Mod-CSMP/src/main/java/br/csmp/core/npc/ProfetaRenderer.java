package br.csmp.core.npc;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * O modelo definitivo do Profeta (corpo e mascara de sol), enviado pelo lider como malha de triangulos. O modelo
 * inteiro vira para onde a cabeca olha, para a mascara acompanhar quem chega perto.
 */
public class ProfetaRenderer extends EntityRenderer<ProfetaEntity> {
    private final Malha[] partes;

    public ProfetaRenderer(EntityRendererProvider.Context contexto) {
        this(contexto, new Malha("profeta/corpo", "profeta_corpo"), new Malha("profeta/mascara", "profeta_mascara"));
    }

    /** O Profeta Dourado: modelo inteiro numa malha so. */
    public static ProfetaRenderer dourado(EntityRendererProvider.Context contexto) {
        return new ProfetaRenderer(contexto, new Malha("profeta_dourado/modelo", "profeta_dourado"));
    }

    private ProfetaRenderer(EntityRendererProvider.Context contexto, Malha... partes) {
        super(contexto);
        this.partes = partes;
        this.shadowRadius = 0.5F;
    }

    @Override
    public ResourceLocation getTextureLocation(ProfetaEntity entidade) {
        return partes[0].textura;
    }

    @Override
    public void render(ProfetaEntity entidade, float giro, float parcial, PoseStack pilha, MultiBufferSource buffers,
                       int luz) {
        pilha.pushPose();
        pilha.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(parcial, entidade.yHeadRotO, entidade.yHeadRot)));
        for (Malha parte : partes) {
            parte.desenhar(pilha.last(), buffers, luz);
        }
        pilha.popPose();
        super.render(entidade, giro, parcial, pilha, buffers, luz);
    }

    /** Uma parte do modelo: triangulos com 8 numeros por vertice (posicao, textura e normal). */
    private static final class Malha {
        private static final int POR_VERTICE = 8;
        private static final int POR_TRIANGULO = 3 * POR_VERTICE;

        private final ResourceLocation textura;
        private final float[] dados;

        private Malha(String malha, String nomeDaTextura) {
            this.textura = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/" + nomeDaTextura + ".png");
            String caminho = "/assets/" + CsmpMod.ID + "/model/" + malha + ".mesh";
            try (InputStream entrada = ProfetaRenderer.class.getResourceAsStream(caminho)) {
                if (entrada == null) {
                    throw new IOException("falta " + caminho);
                }
                FloatBuffer numeros = ByteBuffer.wrap(entrada.readAllBytes()).asFloatBuffer();
                this.dados = new float[numeros.remaining()];
                numeros.get(this.dados);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private void desenhar(PoseStack.Pose pose, MultiBufferSource buffers, int luz) {
            VertexConsumer saida = buffers.getBuffer(RenderType.entityCutoutNoCull(textura));
            for (int t = 0; t + POR_TRIANGULO <= dados.length; t += POR_TRIANGULO) {
                // o desenho de entidades usa quadrados: o terceiro vertice vai duas vezes
                for (int canto = 0; canto < 4; canto++) {
                    int i = t + Math.min(canto, 2) * POR_VERTICE;
                    saida.addVertex(pose, dados[i], dados[i + 1], dados[i + 2])
                            .setColor(-1)
                            .setUv(dados[i + 3], dados[i + 4])
                            .setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(luz)
                            .setNormal(pose, dados[i + 5], dados[i + 6], dados[i + 7]);
                }
            }
        }
    }
}
