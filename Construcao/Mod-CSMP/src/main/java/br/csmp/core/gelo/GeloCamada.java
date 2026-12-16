package br.csmp.core.gelo;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * A casca de gelo de quem foi congelado pelo Cristal de Gelo: o proprio modelo da entidade desenhado de novo, um
 * pouco maior e com textura de gelo translucida. Assim o gelo segue o formato de cada mob (e do jogador).
 */
public final class GeloCamada<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    private static final ResourceLocation TEXTURA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/casca_de_gelo.png");
    /** id da entidade -> tick do mundo do cliente em que o gelo quebra */
    private static final Map<Integer, Long> PRESOS = new HashMap<>();

    public GeloCamada(RenderLayerParent<T, M> pai) {
        super(pai);
    }

    public static void receber(GeloPayload p) {
        var nivel = Minecraft.getInstance().level;
        if (nivel == null) return;
        if (p.ticks() <= 0) PRESOS.remove(p.entidade());
        else PRESOS.put(p.entidade(), nivel.getGameTime() + p.ticks() + 10);
    }

    private static boolean preso(LivingEntity e) {
        Long fim = PRESOS.get(e.getId());
        if (fim == null) return false;
        if (e.level().getGameTime() > fim || !e.isAlive()) {
            PRESOS.remove(e.getId());
            return false;
        }
        return true;
    }

    @Override
    public void render(PoseStack pilha, MultiBufferSource buffers, int luz, T quem, float balanco, float forcaBalanco,
                       float parcial, float idade, float yawCabeca, float pitchCabeca) {
        if (quem.isInvisible() || !preso(quem)) return;
        pilha.pushPose();
        // o modelo vai de y=0 (cabeca) a y=1,5 (pes); cresce a partir do meio para cobrir tudo
        pilha.translate(0.0F, 0.75F, 0.0F);
        pilha.scale(1.1F, 1.08F, 1.1F);
        pilha.translate(0.0F, -0.75F, 0.0F);
        this.getParentModel().renderToBuffer(pilha, buffers.getBuffer(RenderType.entityTranslucent(TEXTURA)), luz,
                OverlayTexture.NO_OVERLAY, 0xD8FFFFFF);
        pilha.popPose();
    }
}
