package br.csmp.core.arauto;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** O tentaculo do cerco: rompe o chao num bote, se contorce um pouco e afunda de volta. */
public class TentaculoRenderer extends EntityRenderer<TentaculoEntity> {
    public TentaculoRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(TentaculoEntity e) {
        return NucleoRenderer.TENTACULO;
    }

    @Override
    public void render(TentaculoEntity e, float yaw, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz) {
        float t = e.tickCount + parcial;
        float subiu;
        if (t < TentaculoEntity.AVISO) {
            return;
        } else if (t < TentaculoEntity.AVISO + TentaculoEntity.BOTE) {
            float f = (t - TentaculoEntity.AVISO) / TentaculoEntity.BOTE;
            subiu = 1.0F - (1.0F - f) * (1.0F - f);
        } else if (t > TentaculoEntity.VIDA - 14) {
            subiu = Mth.clamp((TentaculoEntity.VIDA - t) / 14.0F, 0.0F, 1.0F);
        } else {
            subiu = 1.0F;
        }
        float altura = 3.6F * subiu;
        float rodar = (float) Math.toRadians(e.getYRot());
        float cx = Mth.cos(rodar), cz = Mth.sin(rodar);
        var tent = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(NucleoRenderer.TENTACULO));
        var brilho = Tubo.pincel(buffers, RenderType.eyes(NucleoRenderer.TENTACULO_BRILHO));
        // o principal e dois menores em volta
        for (int i = 0; i < 3; i++) {
            float escala = i == 0 ? 1.0F : 0.5F;
            float ox = i == 0 ? 0.0F : (i == 1 ? 0.45F : -0.4F), oz = i == 0 ? 0.0F : (i == 1 ? 0.2F : -0.3F);
            List<Vector3f> pts = new ArrayList<>();
            int n = 14;
            float[] raios = new float[n];
            for (int k = 0; k < n; k++) {
                float f = k / (n - 1.0F);
                float onda = Mth.sin(t * 0.35F + f * 4.0F + i * 2.0F) * 0.45F * f * escala;
                float curva = f * f * 0.9F * escala;
                float y = -0.3F + f * altura * escala;
                pts.add(new Vector3f(ox + cx * (curva + onda), y, oz + cz * (curva + onda) + Mth.cos(t * 0.3F + f * 3.0F) * 0.2F * f));
                raios[k] = Mth.lerp(f, 0.38F, 0.04F) * escala;
            }
            Tubo.desenhar(pilha.last(), tent, pts, raios, luz, 0xFFFFFFFF, 1.5F);
            int b = (int) (120 + 100 * Mth.sin(t * 0.4F + i));
            Tubo.desenhar(pilha.last(), brilho, pts, raios, LightTexture.FULL_BRIGHT, 0xFF000000 | b << 16 | b << 8 | b, 1.5F);
        }
        super.render(e, yaw, parcial, pilha, buffers, luz);
    }
}
