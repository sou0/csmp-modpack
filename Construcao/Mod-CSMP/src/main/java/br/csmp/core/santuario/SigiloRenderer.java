package br.csmp.core.santuario;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Farol do simbolo aceso: um feixe fino, amarelo-claro e bem transparente (quase so o brilho de fora), como pediu o
 * lider, para ser visto de longe. O feixe IGNORA a nevoa do Vazio (que fecha a 34-70 blocos e apagava o feixe junto):
 * ele e desenhado com o mesmo shader do farol do jogo, mas com a nevoa desligada so durante o desenho dele.
 */
public class SigiloRenderer implements BlockEntityRenderer<SigiloBE> {
    /** Amarelo claro (ARGB). */
    private static final int COR = 0xFFFFEFA8;

    public SigiloRenderer(BlockEntityRendererProvider.Context contexto) {
    }

    @Override
    public void render(SigiloBE be, float parcial, PoseStack pilha, MultiBufferSource buffers, int luz, int sobreposicao) {
        if (be.getLevel() == null || !be.getBlockState().getValue(SigiloBlock.ATIVO)) {
            return;
        }
        // o desenho do farol do jogo pede os buffers do feixe comum; trocamos pelos nossos, sem nevoa
        MultiBufferSource semNevoa = tipo -> buffers.getBuffer(SemNevoa.trocar(tipo));
        BeaconRenderer.renderBeaconBeam(pilha, semNevoa, BeaconRenderer.BEAM_LOCATION, parcial, 0.6F,
                be.getLevel().getGameTime(), 1, 320, COR, 0.06F, 0.32F);
    }

    @Override
    public boolean shouldRenderOffScreen(SigiloBE be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }

    @Override
    public boolean shouldRender(SigiloBE be, Vec3 camera) {
        return Vec3.atCenterOf(be.getBlockPos()).multiply(1.0D, 0.0D, 1.0D)
                .closerThan(camera.multiply(1.0D, 0.0D, 1.0D), getViewDistance());
    }

    @Override
    public AABB getRenderBoundingBox(SigiloBE be) {
        return AABB.INFINITE;
    }

    /** Tipos de render do feixe iguais aos do farol do jogo, mas com a nevoa desligada enquanto desenham. */
    private static final class SemNevoa extends RenderType {
        private static float guardado;
        private static final TexturingStateShard SEM_NEVOA = new TexturingStateShard("csmp_sem_nevoa",
                () -> {
                    guardado = RenderSystem.getShaderFogStart();
                    RenderSystem.setShaderFogStart(Float.MAX_VALUE);
                },
                () -> RenderSystem.setShaderFogStart(guardado));
        private static final RenderType OPACO = feixe(BeaconRenderer.BEAM_LOCATION, false);
        private static final RenderType TRANSLUCIDO = feixe(BeaconRenderer.BEAM_LOCATION, true);

        private SemNevoa(String nome, VertexFormat formato, VertexFormat.Mode modo, int tamanho, boolean a, boolean b,
                         Runnable antes, Runnable depois) {
            super(nome, formato, modo, tamanho, a, b, antes, depois);
        }

        private static RenderType feixe(ResourceLocation textura, boolean translucido) {
            return create("csmp_feixe_sem_nevoa" + (translucido ? "_translucido" : ""), DefaultVertexFormat.BLOCK,
                    VertexFormat.Mode.QUADS, 1536, false, true,
                    CompositeState.builder()
                            .setShaderState(RENDERTYPE_BEACON_BEAM_SHADER)
                            .setTextureState(new TextureStateShard(textura, false, false))
                            .setTransparencyState(translucido ? TRANSLUCENT_TRANSPARENCY : NO_TRANSPARENCY)
                            .setWriteMaskState(translucido ? COLOR_WRITE : COLOR_DEPTH_WRITE)
                            .setTexturingState(SEM_NEVOA)
                            .createCompositeState(false));
        }

        static RenderType trocar(RenderType tipo) {
            if (tipo == RenderType.beaconBeam(BeaconRenderer.BEAM_LOCATION, false)) {
                return OPACO;
            }
            if (tipo == RenderType.beaconBeam(BeaconRenderer.BEAM_LOCATION, true)) {
                return TRANSLUCIDO;
            }
            return tipo;
        }
    }
}
