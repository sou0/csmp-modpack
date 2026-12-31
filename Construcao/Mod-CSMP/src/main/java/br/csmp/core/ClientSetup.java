package br.csmp.core;

import br.csmp.core.mob.MonstroCorruptoModel;
import br.csmp.core.mob.MonstroCorruptoRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Registros so do cliente (modelos e renderizadores). */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {}

    @SubscribeEvent
    public static void telas(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
        event.register(CsmpRegistro.MENU_BAU_SCULK.get(), br.csmp.core.bau.BauSculkTela::new);
    }

    @SubscribeEvent
    public static void maos(net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent event) {
        event.registerItem(new br.csmp.core.gelo.GeloCliente(), CsmpRegistro.CRISTAL_DE_GELO.get());
    }

    /** A fala do Caos e da Pureza fica por cima de tudo na tela. */
    @SubscribeEvent
    public static void camadasDaTela(net.neoforged.neoforge.client.event.RegisterGuiLayersEvent event) {
        event.registerAboveAll(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "fala"),
                br.csmp.core.fala.Dialogo::desenhar);
        event.registerAboveAll(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "estatua"),
                br.csmp.core.sculk.EstatuaCliente::desenharAviso);
        event.registerAboveAll(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "clarao"),
                br.csmp.core.pureza.FeixeCliente::clarao);
        event.registerAboveAll(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "arauto_escuro"),
                br.csmp.core.arauto.ArautoCliente::desenharEscuro);
    }

    @SubscribeEvent
    public static void hudDosPoderes(net.neoforged.neoforge.client.event.RegisterGuiLayersEvent event) {
        event.registerBelow(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CHAT,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "poderes"),
                br.csmp.core.arauto.HudPoderes::desenhar);
        event.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CROSSHAIR,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "vida_do_alvo"),
                br.csmp.core.arauto.AlvoHud::desenhar);
    }

    /** A casca de sculk por cima do jogador que esta virando estatua. */
    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void camadasDoJogador(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            net.minecraft.client.renderer.entity.player.PlayerRenderer desenho = event.getSkin(skin);
            if (desenho != null) {
                desenho.addLayer(new br.csmp.core.sculk.EstatuaCliente.Camada(desenho, skin));
                desenho.addLayer(new br.csmp.core.gelo.GeloCamada(desenho));
                desenho.addLayer(new br.csmp.core.pureza.PurezaCamada(desenho));
                desenho.addLayer(new br.csmp.core.arauto.ArautoCamada(desenho, skin));
                desenho.addLayer(new br.csmp.core.arauto.FormaCamada(desenho));
                desenho.addLayer(new br.csmp.core.pureza.PuroCamada(desenho));
            }
        }
        // a casca de gelo do Cristal de Gelo em todo mob que usa o desenho normal de entidade viva
        for (var tipo : event.getEntityTypes()) {
            if (event.getRenderer(tipo) instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer vivo) {
                vivo.addLayer(new br.csmp.core.gelo.GeloCamada(vivo));
            }
        }
    }

    /** Ceu proprio do Vazio (sem sol, lua, estrelas, nuvens nem chuva desenhada). */
    @SubscribeEvent
    public static void efeitosDeDimensao(net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent event) {
        event.register(br.csmp.core.vazio.Vazio.ID, new br.csmp.core.vazio.VazioEfeitos());
        event.register(br.csmp.core.paz.Paz.ID, new br.csmp.core.paz.PazEfeitos());
    }

    @SubscribeEvent
    public static void blocosComDesenho(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(CsmpRegistro.SIGILO_BE.get(), br.csmp.core.santuario.SigiloRenderer::new);
        event.registerBlockEntityRenderer(CsmpRegistro.PORTA_PROFETA_BE.get(), br.csmp.core.paz.PortaProfetaRenderer::new);
        event.registerBlockEntityRenderer(CsmpRegistro.MESA_DAS_CARTAS_BE.get(), br.csmp.core.cartas.MesaRenderer::new);
        event.registerBlockEntityRenderer(CsmpRegistro.BAU_SCULK_BE.get(), br.csmp.core.bau.BauSculkRenderer::new);
        event.registerBlockEntityRenderer(CsmpRegistro.FAROL_DE_SCULK_BE.get(), br.csmp.core.arauto.FarolRenderer::new);
        event.registerBlockEntityRenderer(CsmpRegistro.EMISSOR_SOM_BE.get(), br.csmp.core.som.EmissorSomRenderer::new);
    }

    @SubscribeEvent
    public static void particulas(net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(br.csmp.core.vazio.PassoParticula.PASSO.get(), br.csmp.core.vazio.PassoParticula.Quadrado.Fabrica::new);
        event.registerSpriteSet(br.csmp.core.mundo.NevoaParticula.NEVOA.get(), br.csmp.core.mundo.NevoaParticula.Tufo.Fabrica::new);
    }

    @SubscribeEvent
    public static void camadas(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(MonstroCorruptoModel.LAYER, MonstroCorruptoModel::createBodyLayer);
        event.registerLayerDefinition(br.csmp.core.bau.BauSculkRenderer.CAMADA,
                br.csmp.core.bau.BauSculkRenderer::criarCamada);
        event.registerLayerDefinition(br.csmp.core.arauto.PlateiaRenderer.CAMADA, br.csmp.core.arauto.PlateiaRenderer::criarCamada);
        event.registerLayerDefinition(br.csmp.core.santuario.EstatuaRenderer.CAMADA, br.csmp.core.santuario.EstatuaRenderer::criarCamada);
        event.registerLayerDefinition(br.csmp.core.arauto.TentaculoModelo.CAMADA, br.csmp.core.arauto.TentaculoModelo::criarCamada);
    }

    @SubscribeEvent
    public static void renderizadores(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(CsmpRegistro.MONSTRO_CORRUPTO.get(), MonstroCorruptoRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.HUMANO_CORROMPIDO.get(), br.csmp.core.mob.HumanoCorrompidoRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.CARREGADOR_DE_LUZ.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.GARRA.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.ESTATUA.get(), br.csmp.core.santuario.EstatuaRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.PROFETA.get(), br.csmp.core.npc.ProfetaRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.FRASCO_ARREMESSADO.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.SOMBRA.get(), br.csmp.core.npc.VazioNpcRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.CRIANCA.get(), br.csmp.core.npc.VazioNpcRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.SENTINELA.get(), br.csmp.core.npc.VazioNpcRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.NUCLEO.get(), br.csmp.core.arauto.NucleoRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.MAO.get(), br.csmp.core.arauto.MaoRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.ANCORA.get(), br.csmp.core.arauto.AncoraRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.TENTACULO.get(), br.csmp.core.arauto.TentaculoRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.PORTAL_PAZ.get(), br.csmp.core.paz.PortalPazRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.PLATEIA.get(), br.csmp.core.arauto.PlateiaRenderer::new);
        event.registerEntityRenderer(CsmpRegistro.ESTATUA_SCULK.get(), br.csmp.core.sculk.EstatuaRenderer::new);
    }
}