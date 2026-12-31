package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * A mutacao do Arauto por cima da skin: 1 os olhos (no lugar em que a skin de cada um os tem, {@link OlhosDoArauto}), 2 maos e bracos, 3 veias pelo tronco e pernas, 4 o corpo todo
 * de sculk e osso, com sensores saindo da cabeca. As partes que brilham pulsam como um coracao.
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = CsmpMod.ID, value = net.neoforged.api.distmarker.Dist.CLIENT)
public class ArautoCamada extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private final String tipo;
    /** Visibilidade original das partes do modelo enquanto a skin de baixo esta escondida (nivel 4). */
    private static boolean[] guardado;

    public ArautoCamada(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> pai, PlayerSkin.Model skin) {
        super(pai);
        this.tipo = skin == PlayerSkin.Model.SLIM ? "fino" : "largo";
    }

    static ResourceLocation textura(String tipo, int nivel, boolean brilho) {
        return ResourceLocation.fromNamespaceAndPath(CsmpMod.ID,
                "textures/entity/arauto/pele/" + tipo + "_" + nivel + (brilho ? "_brilho" : "") + ".png");
    }

    /** Cor (cinza, para o desenho que brilha) do pulso: forte na batida, fraco entre elas. */
    static int pulso(float t) {
        int v = (int) (110 + 145 * NucleoRenderer.batida(t, 40.0F));
        return 0xFF000000 | v << 16 | v << 8 | v;
    }

    private static net.minecraft.client.model.geom.ModelPart[] partes(PlayerModel<?> m) {
        return new net.minecraft.client.model.geom.ModelPart[] {m.head, m.hat, m.body, m.jacket, m.leftArm, m.leftSleeve,
                m.rightArm, m.rightSleeve, m.leftLeg, m.leftPants, m.rightLeg, m.rightPants};
    }

    /** No nivel 4 a skin do jogador some por inteiro (olhos, rosto, roupa): so a pele do Arauto aparece. */
    @net.neoforged.bus.api.SubscribeEvent
    public static void antes(net.neoforged.neoforge.client.event.RenderPlayerEvent.Pre evento) {
        if (ArautoCliente.nivel(evento.getEntity()) < 4 && (!br.csmp.core.pureza.PuroCliente.soLuz(evento.getEntity())
                // virando estatua, a luz se apaga: o corpo comum volta por baixo do sculk
                || br.csmp.core.sculk.EstatuaCliente.tomado(evento.getEntity().getUUID()) > 0.0F) || evento.getEntity().isInvisible()) {
            return;
        }
        var ps = partes(evento.getRenderer().getModel());
        guardado = new boolean[ps.length];
        for (int i = 0; i < ps.length; i++) {
            guardado[i] = ps[i].visible;
            ps[i].visible = false;
        }
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void depois(net.neoforged.neoforge.client.event.RenderPlayerEvent.Post evento) {
        if (guardado == null) {
            return;
        }
        var ps = partes(evento.getRenderer().getModel());
        for (int i = 0; i < ps.length; i++) {
            ps[i].visible = guardado[i];
        }
        guardado = null;
    }

    /** Traz as partes de volta para desenhar a pele por cima; verdadeiro se depois e preciso {@link #esconder}. */
    public static boolean mostrar(PlayerModel<?> modelo) {
        if (guardado == null) {
            return false;
        }
        var ps = partes(modelo);
        for (int i = 0; i < ps.length; i++) {
            ps[i].visible = guardado[i];
        }
        return true;
    }

    public static void esconder(PlayerModel<?> modelo) {
        for (var parte : partes(modelo)) {
            parte.visible = false;
        }
    }

    /** O pulso enfraquecido pelo disfarce. */
    static int pulso(float t, float marcas) {
        int v = (int) ((pulso(t) & 255) * marcas);
        return 0xFF000000 | v << 16 | v << 8 | v;
    }

    /** A pele de sculk cheia ou, no meio do disfarce, meio transparente. */
    static RenderType pele(ResourceLocation textura, float marcas) {
        return marcas >= 1.0F ? RenderType.entityCutoutNoCullZOffset(textura) : Brilho.some(textura);
    }

    static int alfa(float marcas) {
        return (int) (marcas * 255.0F) << 24 | 0xFFFFFF;
    }

    @Override
    public void render(PoseStack pilha, MultiBufferSource buffers, int luz, AbstractClientPlayer jogador, float balanco,
                       float forcaBalanco, float parcial, float idade, float yawCabeca, float pitchCabeca) {
        int nivel = ArautoCliente.nivel(jogador);
        float marcas = ArautoCliente.marcas(jogador);
        if (nivel <= 0 || marcas <= 0.0F || jogador.isInvisible()) {
            return;
        }
        PlayerModel<AbstractClientPlayer> modelo = this.getParentModel();
        boolean escondido = mostrar(modelo);
        VertexConsumer cor = Tubo.pincel(buffers, pele(textura(tipo, nivel, false), marcas));
        modelo.renderToBuffer(pilha, cor, luz, OverlayTexture.NO_OVERLAY, alfa(marcas));
        VertexConsumer brilho = Tubo.pincel(buffers, Brilho.de(textura(tipo, nivel, true)));
        modelo.renderToBuffer(pilha, brilho, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pulso(idade, marcas));
        if (nivel < 4) {
            OlhosDoArauto.Par olhos = OlhosDoArauto.de(jogador, false);
            if (olhos != null) {
                VertexConsumer c = Tubo.pincel(buffers, pele(olhos.cor(), marcas));
                modelo.head.render(pilha, c, luz, OverlayTexture.NO_OVERLAY, alfa(marcas));
                modelo.hat.render(pilha, c, luz, OverlayTexture.NO_OVERLAY, alfa(marcas));
                VertexConsumer b = Tubo.pincel(buffers, Brilho.de(olhos.brilho()));
                modelo.head.render(pilha, b, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pulso(idade, marcas));
                modelo.hat.render(pilha, b, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pulso(idade, marcas));
            }
        }
        if (escondido) {
            esconder(modelo);
        }
        if (nivel >= 4) {
            sensores(pilha, buffers, luz, modelo, idade);
        }
    }

    /** Os sensores do Receptaculo: quatro gavinhas curvas saindo do alto da cabeca, com a ponta acesa. */
    private static void sensores(PoseStack pilha, MultiBufferSource buffers, int luz, PlayerModel<AbstractClientPlayer> modelo,
                                 float t) {
        pilha.pushPose();
        modelo.head.translateAndRotate(pilha);
        VertexConsumer tent = Tubo.pincel(buffers, RenderType.entityCutoutNoCull(NucleoRenderer.TENTACULO));
        VertexConsumer brilho = Tubo.pincel(buffers, RenderType.eyes(NucleoRenderer.TENTACULO_BRILHO));
        int cor = pulso(t);
        // no espaco da cabeca: y negativo e para cima, a cabeca vai de y=-0,5 a 0; x de -0,25 a 0,25
        float[][] bases = {{-0.2F, -0.42F, 0.02F, -1}, {0.2F, -0.42F, 0.02F, 1}, {-0.12F, -0.5F, 0.1F, -1}, {0.12F, -0.5F, 0.1F, 1}};
        for (int i = 0; i < bases.length; i++) {
            float[] b = bases[i];
            float lado = b[3];
            float grande = i < 2 ? 1.0F : 0.7F;
            List<Vector3f> pts = new ArrayList<>();
            float[] raios = new float[8];
            for (int k = 0; k < 8; k++) {
                float s = k / 7.0F;
                float bal = Mth.sin(t * 0.1F + i * 1.3F + s * 2.0F) * 0.02F * s;
                pts.add(new Vector3f(b[0] + lado * (0.08F * s + 0.12F * s * s) * grande + bal,
                        b[1] - (0.28F * s - 0.06F * s * s) * grande,
                        b[2] + 0.1F * s * s * grande));
                raios[k] = Mth.lerp(s, 0.035F, 0.012F) * (i < 2 ? 1.0F : 0.8F);
            }
            Tubo.desenhar(pilha.last(), tent, pts, raios, luz, 0xFFFFFFFF, 6.0F);
            // a ponta
            Vector3f ponta = pts.get(pts.size() - 1);
            Vector3f antes = pts.get(pts.size() - 2);
            Tubo.desenhar(pilha.last(), brilho, List.of(new Vector3f(antes).lerp(ponta, 0.3F), ponta),
                    new float[] {0.03F, 0.026F}, LightTexture.FULL_BRIGHT, cor, 6.0F);
        }
        pilha.popPose();
    }
}
