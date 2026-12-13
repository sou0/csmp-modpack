package br.csmp.core.gelo;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.ElytraModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Desenha as asas de gelo nas costas de quem as tem, por cima ou nao de um peitoral. */
public class AsasDeGeloCamada extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation TEXTURA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/asas_de_gelo.png");
    private static final ResourceLocation BRILHO =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/entity/asas_de_gelo_brilho.png");

    private static final ModelLayerLocation MODELO =
            new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "asas_de_gelo"), "main");

    private final ElytraModel<AbstractClientPlayer> asas;

    /** A forma da elytra, com o mesmo desenho, mas em lâmina: menos de 1 pixel de espessura em vez de 4. */
    static LayerDefinition criarModelo() {
        MeshDefinition malha = new MeshDefinition();
        PartDefinition raiz = malha.getRoot();
        CubeDeformation lamina = new CubeDeformation(1.0F, 1.0F, -0.7F);
        raiz.addOrReplaceChild("left_wing", CubeListBuilder.create().texOffs(22, 0)
                .addBox(-10.0F, 0.0F, -0.4F, 10.0F, 20.0F, 2.0F, lamina),
                PartPose.offsetAndRotation(5.0F, 0.0F, 0.0F, Mth.PI / 12.0F, 0.0F, -Mth.PI / 12.0F));
        raiz.addOrReplaceChild("right_wing", CubeListBuilder.create().texOffs(22, 0).mirror()
                .addBox(0.0F, 0.0F, -0.4F, 10.0F, 20.0F, 2.0F, lamina),
                PartPose.offsetAndRotation(-5.0F, 0.0F, 0.0F, Mth.PI / 12.0F, 0.0F, Mth.PI / 12.0F));
        return LayerDefinition.create(malha, 64, 32);
    }

    public AsasDeGeloCamada(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> dono,
            EntityModelSet modelos) {
        super(dono);
        this.asas = new ElytraModel<>(modelos.bakeLayer(MODELO));
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int luz, AbstractClientPlayer jogador,
            float passo, float forcaDoPasso, float parcial, float idade, float cabecaY, float cabecaX) {
        ItemStack peito = jogador.getItemBySlot(EquipmentSlot.CHEST);
        if (!AsasDeGelo.tem(jogador) || jogador.isInvisible() || peito.getItem() instanceof ElytraItem) return;
        pose.pushPose();
        pose.translate(0.0F, 0.0F, peito.isEmpty() ? 0.125F : 0.19F);   // um pouco atras da armadura
        this.getParentModel().copyPropertiesTo(this.asas);
        this.asas.setupAnim(jogador, passo, forcaDoPasso, idade, cabecaY, cabecaX);
        this.asas.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(TEXTURA)), luz,
                OverlayTexture.NO_OVERLAY);
        this.asas.renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(BRILHO)), 15728880, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registro {
        private Registro() {}

        @SubscribeEvent
        public static void modelos(EntityRenderersEvent.RegisterLayerDefinitions evento) {
            evento.registerLayerDefinition(MODELO, AsasDeGeloCamada::criarModelo);
        }

        @SubscribeEvent
        public static void camadas(EntityRenderersEvent.AddLayers evento) {
            for (PlayerSkin.Model pele : evento.getSkins()) {
                if (evento.getSkin(pele) instanceof PlayerRenderer desenho) {
                    desenho.addLayer(new AsasDeGeloCamada(desenho, evento.getEntityModels()));
                }
            }
        }
    }
}
