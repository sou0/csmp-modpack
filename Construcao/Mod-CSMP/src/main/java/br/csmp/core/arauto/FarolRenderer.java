package br.csmp.core.arauto;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;

/** O feixe do Farol de Sculk: curto de proposito, para nao entregar o lugar de longe. */
public class FarolRenderer implements BlockEntityRenderer<FarolBloco.BE> {
    private static final int ALTURA = 10;

    public FarolRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public void render(FarolBloco.BE farol, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz, int sobreposto) {
        if (farol.getLevel() == null) {
            return;
        }
        BeaconRenderer.renderBeaconBeam(pilha, buffers, BeaconRenderer.BEAM_LOCATION, parcial, 1.0F,
                farol.getLevel().getGameTime(), 1, ALTURA, 0xFF1C9FA8, 0.12F, 0.2F);
    }

    @Override
    public AABB getRenderBoundingBox(FarolBloco.BE farol) {
        return new AABB(farol.getBlockPos()).expandTowards(0.0D, ALTURA + 1.0D, 0.0D);
    }
}
