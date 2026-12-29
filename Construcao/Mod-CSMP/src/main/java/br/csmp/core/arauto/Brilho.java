package br.csmp.core.arauto;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * O brilho que vai por cima da pele do jogador. O {@link RenderType#eyes} fica na profundidade da pele, e o sculk que se
 * desenha nela ({@link RenderType#entityCutoutNoCullZOffset}) fica um fio a frente: com ele o brilho nunca aparecia. Este
 * e o mesmo brilho, puxado para a frente igual ao sculk.
 */
public final class Brilho {
    private static final Function<ResourceLocation, RenderType> TIPO = Util.memoize(textura -> RenderType.create("csmp_brilho",
            DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, true, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_EYES_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(textura, false, false))
                    .setTransparencyState(RenderStateShard.ADDITIVE_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setLayeringState(RenderStateShard.VIEW_OFFSET_Z_LAYERING)
                    .createCompositeState(false)));

    /** A mesma pele de sculk, mas que aceita ficar transparente (as marcas sumindo no disfarce). */
    private static final Function<ResourceLocation, RenderType> SOME = Util.memoize(textura -> RenderType.create("csmp_marca_some",
            DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, true, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(textura, false, false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    .setLayeringState(RenderStateShard.VIEW_OFFSET_Z_LAYERING)
                    .createCompositeState(true)));

    private Brilho() {}

    public static RenderType some(ResourceLocation textura) {
        return SOME.apply(textura);
    }

    public static RenderType de(ResourceLocation textura) {
        return TIPO.apply(textura);
    }
}
