package br.csmp.core.cartas;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.BookModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** O livro flutuando sobre a mesa, com a nossa capa. */
public class MesaRenderer implements BlockEntityRenderer<MesaDasCartasBE> {
    private static final ResourceLocation CAPA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/livro_das_cartas.png");

    private final BookModel livro;

    public MesaRenderer(BlockEntityRendererProvider.Context contexto) {
        livro = new BookModel(contexto.bakeLayer(ModelLayers.BOOK));
    }

    @Override
    public void render(MesaDasCartasBE mesa, float parcial, PoseStack pose, MultiBufferSource buffers, int luz,
            int sobreposto) {
        float t = mesa.tempo + parcial;
        float falta = mesa.giro - mesa.giroAntes;
        while (falta >= Mth.PI) falta -= Mth.TWO_PI;
        while (falta < -Mth.PI) falta += Mth.TWO_PI;
        float giro = mesa.giroAntes + falta * parcial;

        pose.pushPose();
        pose.translate(0.5F, 0.95F, 0.5F);
        pose.translate(0.0F, 0.1F + Mth.sin(t * 0.1F) * 0.02F, 0.0F);
        pose.mulPose(Axis.YP.rotation(-giro));
        pose.mulPose(Axis.ZP.rotationDegrees(70.0F));
        float folha = Mth.lerp(parcial, mesa.folhaAntes, mesa.folha);
        float esquerda = Mth.clamp(Mth.frac(folha + 0.25F) * 1.6F - 0.3F, 0.0F, 1.0F);
        float direita = Mth.clamp(Mth.frac(folha + 0.75F) * 1.6F - 0.3F, 0.0F, 1.0F);
        livro.setupAnim(t, esquerda, direita, Mth.lerp(parcial, mesa.aberturaAntes, mesa.abertura));
        // o livro tem um pouco de luz propria, para aparecer bem em sala escura
        int clara = LightTexture.pack(Math.max(11, LightTexture.block(luz)), LightTexture.sky(luz));
        livro.renderToBuffer(pose, buffers.getBuffer(RenderType.entitySolid(CAPA)), clara, sobreposto, -1);
        pose.popPose();
    }
}
