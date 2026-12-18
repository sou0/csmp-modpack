package br.csmp.core.arauto;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * A Ancora Solar: um obelisco de ouro em degraus, aneis girando em volta e um pequeno sol no topo, de onde sobe um
 * feixe de luz dourada. Ao apagar, encolhe e o feixe some.
 */
public class AncoraRenderer extends EntityRenderer<AncoraEntity> {
    static final ResourceLocation OURO = ResourceLocation.withDefaultNamespace("textures/block/gold_block.png");
    static final ResourceLocation PEDRA = ResourceLocation.withDefaultNamespace("textures/block/chiseled_quartz_block.png");
    static final ResourceLocation SOL = ResourceLocation.withDefaultNamespace("textures/block/glowstone.png");
    static final ResourceLocation HALO = NucleoRenderer.tex("halo");

    public AncoraRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.5F;
    }

    @Override
    public ResourceLocation getTextureLocation(AncoraEntity e) {
        return OURO;
    }

    @Override
    public void render(AncoraEntity e, float yaw, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz) {
        float t = e.tickCount + parcial;
        float vida = e.estado() == 1 ? Math.max(0.0F, 1.0F - (e.tempoNoEstado + parcial) / 40.0F) : Mth.clamp(t / 20.0F, 0.0F, 1.0F);
        if (vida <= 0.0F) {
            return;
        }
        int cheio = LightTexture.FULL_BRIGHT;
        var ouro = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(OURO));
        var pedra = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(PEDRA));
        pilha.pushPose();
        // degraus de quartzo e o corpo de ouro, afinando para cima
        pilha.pushPose();
        pilha.translate(0.0D, 0.12D, 0.0D);
        Tubo.cubo(pilha.last(), pedra, 0.5F, 0.12F, 0.5F, luz, 0xFFFFFFFF);
        pilha.translate(0.0D, 0.22D, 0.0D);
        Tubo.cubo(pilha.last(), pedra, 0.36F, 0.1F, 0.36F, luz, 0xFFFFFFFF);
        pilha.translate(0.0D, 0.6D, 0.0D);
        pilha.mulPose(Axis.YP.rotationDegrees(45.0F));
        Tubo.cubo(pilha.last(), ouro, 0.17F, 0.5F, 0.17F, luz, 0xFFFFFFFF);
        pilha.translate(0.0D, 0.62D, 0.0D);
        Tubo.cubo(pilha.last(), ouro, 0.11F, 0.12F, 0.11F, luz, 0xFFFFFFFF);
        pilha.popPose();
        // tres aneis de ouro girando em volta do sol
        float topo = 2.25F + Mth.sin(t * 0.06F) * 0.08F;
        for (int i = 0; i < 3; i++) {
            pilha.pushPose();
            pilha.translate(0.0D, topo, 0.0D);
            pilha.mulPose(Axis.YP.rotation(t * (0.03F + i * 0.015F) + i));
            pilha.mulPose(Axis.XP.rotation(0.6F + i * 0.5F));
            int pedacos = 14;
            float r = (0.42F + i * 0.1F) * vida;
            for (int k = 0; k < pedacos; k++) {
                double a = Math.PI * 2 * k / pedacos;
                pilha.pushPose();
                pilha.translate(Math.cos(a) * r, 0.0D, Math.sin(a) * r);
                pilha.mulPose(Axis.YP.rotation((float) -a));
                Tubo.cubo(pilha.last(), ouro, 0.025F, 0.025F, 0.1F * vida, cheio, 0xFFFFFFFF);
                pilha.popPose();
            }
            pilha.popPose();
        }
        // o sol
        pilha.pushPose();
        pilha.translate(0.0D, topo, 0.0D);
        pilha.mulPose(Axis.YP.rotation(t * 0.05F));
        pilha.mulPose(Axis.XP.rotation(t * 0.03F));
        float s = 0.2F * vida * (1.0F + 0.08F * Mth.sin(t * 0.2F));
        Tubo.cubo(pilha.last(), Tubo.pincel(buffers, RenderType.eyes(SOL)), s, s, s, cheio, 0xFFFFFFFF);
        pilha.popPose();
        pilha.pushPose();
        pilha.translate(0.0D, topo, 0.0D);
        pilha.mulPose(this.entityRenderDispatcher.cameraOrientation());
        int a = (int) (180 * vida);
        Tubo.quadro(pilha.last(), Tubo.pincel(buffers, RenderType.eyes(HALO)), 0.9F * vida + 0.1F * Mth.sin(t * 0.1F), cheio,
                0xFF000000 | a << 16 | (a * 3 / 4) << 8 | (a / 4));
        pilha.popPose();
        // o feixe
        if (e.level() != null) {
            pilha.pushPose();
            pilha.translate(-0.5D, topo, -0.5D);
            BeaconRenderer.renderBeaconBeam(pilha, buffers, BeaconRenderer.BEAM_LOCATION, parcial, 1.0F, e.level().getGameTime(), 0,
                    320, 0xFFFFD36B, 0.12F * vida, 0.22F * vida);
            pilha.popPose();
        }
        pilha.popPose();
        super.render(e, yaw, parcial, pilha, buffers, luz);
    }

    @Override
    public boolean shouldRender(AncoraEntity e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
        return true;
    }
}
