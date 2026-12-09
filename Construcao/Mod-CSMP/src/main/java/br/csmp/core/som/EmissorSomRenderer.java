package br.csmp.core.som;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Desenha o Emissor de Som so para OP (para os outros o bloco e invisivel). Sempre aceso, para achar no escuro. */
public class EmissorSomRenderer implements BlockEntityRenderer<EmissorSomBE> {
    public EmissorSomRenderer(BlockEntityRendererProvider.Context contexto) {
    }

    @Override
    public void render(EmissorSomBE emissor, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz, int sobreposicao) {
        if (!ClientSom.podeVer()) {
            return;
        }
        BlockState estado = emissor.getBlockState();
        BlockRenderDispatcher blocos = Minecraft.getInstance().getBlockRenderer();
        blocos.getModelRenderer().renderModel(pilha.last(), buffers.getBuffer(RenderType.cutout()), estado,
                blocos.getBlockModel(estado), 1.0F, 1.0F, 1.0F, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                ModelData.EMPTY, RenderType.cutout());
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
