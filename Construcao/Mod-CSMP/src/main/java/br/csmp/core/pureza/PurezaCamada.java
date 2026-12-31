package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Quem esta sendo levado pelo feixe da Pureza brilha: o proprio corpo acende dourado e uma aura de luz o envolve.
 * Vale para qualquer jogador montado no {@link CarregadorDeLuz}, entao nao precisa de recado do servidor.
 */
public final class PurezaCamada<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    private static final ResourceLocation AURA = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/aura_pureza.png");

    public PurezaCamada(RenderLayerParent<T, M> pai) {
        super(pai);
    }

    @Override
    public void render(PoseStack pilha, MultiBufferSource buffers, int luz, T quem, float balanco, float forcaBalanco,
                       float parcial, float idade, float yawCabeca, float pitchCabeca) {
        if (!(quem.getVehicle() instanceof CarregadorDeLuz)) return;
        float quanto = quem instanceof net.minecraft.world.entity.player.Player p ? LuzesCliente.brilhoDoCorpo(p, parcial) : 1.0F;
        if (quanto <= 0.02F) return;
        float pulso = 0.85F + 0.15F * Mth.sin(idade * 0.5F);
        // o corpo acende em dourado (a pele somada a luz)
        int corpo = cor(quanto, 0.86F * pulso * quanto, 0.32F * pulso * quanto);
        this.getParentModel().renderToBuffer(pilha, buffers.getBuffer(RenderType.eyes(this.getTextureLocation(quem))),
                0xF000F0, OverlayTexture.NO_OVERLAY, corpo);
        this.getParentModel().renderToBuffer(pilha, buffers.getBuffer(RenderType.eyes(AURA)),
                0xF000F0, OverlayTexture.NO_OVERLAY, cor(0.75F * pulso * quanto, 0.6F * pulso * quanto, 0.18F * pulso * quanto));
        // duas cascas de luz em volta, cada vez maiores e mais fracas
        for (int i = 1; i <= 2; i++) {
            float k = 1.0F + 0.09F * i;
            pilha.pushPose();
            pilha.translate(0.0F, 0.75F, 0.0F);
            pilha.scale(k, k * 0.98F, k);
            pilha.translate(0.0F, -0.75F, 0.0F);
            float f = (i == 1 ? 0.55F : 0.28F) * pulso * quanto;
            this.getParentModel().renderToBuffer(pilha, buffers.getBuffer(RenderType.eyes(AURA)),
                    0xF000F0, OverlayTexture.NO_OVERLAY, cor(f, f * 0.82F, f * 0.3F));
            pilha.popPose();
        }
    }

    private static int cor(float r, float g, float b) {
        return 0xFF000000 | (int) (Mth.clamp(r, 0, 1) * 255) << 16 | (int) (Mth.clamp(g, 0, 1) * 255) << 8 | (int) (Mth.clamp(b, 0, 1) * 255);
    }
}
