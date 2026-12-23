package br.csmp.core.sculk;

import net.minecraft.util.Mth;
import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** No cliente: o sculk cobrindo o corpo, a pose parada da estatua e os controles travados. */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class EstatuaCliente {
    private static final Map<UUID, SculkPayloads.Estatua> ESTATUAS = new HashMap<>();

    private static final Map<UUID, PoseDeEstatua> POSES = new HashMap<>();
    private static final Map<UUID, Integer> GRAVADAS = new HashMap<>();
    private static float[] olharTravado;
    private static int itemTravado = -1;

    private EstatuaCliente() {}

    public static void receber(SculkPayloads.Estatua p) {
        UUID id = p.jogador();
        if (p.fase() < 0 || p.etapa() == 0) {
            if (p.fase() < 0) {
                ESTATUAS.remove(id);
            } else {
                ESTATUAS.put(id, p);
            }
            POSES.remove(id);
            GRAVADAS.remove(id);
            return;
        }
        ESTATUAS.put(id, p);
        Minecraft mc = Minecraft.getInstance();
        boolean eu = mc.player != null && id.equals(mc.player.getUUID());
        if (p.pose().isPresent() && (!eu || p.gravada() >= GRAVADAS.getOrDefault(id, 0))) {
            POSES.put(id, p.pose().get());
            GRAVADAS.put(id, p.gravada());
        }
        int feita = GRAVADAS.getOrDefault(id, 0);
        if (eu && p.etapa() > feita) {
            // mais uma parte travou agora: registro como ela esta antes de qualquer trava mexer nela
            PoseDeEstatua agora = fotografar(mc.player);
            PoseDeEstatua antes = POSES.get(id);
            PoseDeEstatua pose = antes == null ? agora : antes.juntar(agora, feita, p.etapa());
            POSES.put(id, pose);
            GRAVADAS.put(id, p.etapa());
            PacketDistributor.sendToServer(new SculkPayloads.MinhaPose(p.etapa(), pose));
        }
    }

    /** A pose guardada, se essa pessoa ja chegou na etapa pedida (1 pernas, 2 bracos, 3 cabeca). */
    public static PoseDeEstatua pose(UUID id, int etapa) {
        return etapa(id) >= etapa ? POSES.get(id) : null;
    }

    private static PoseDeEstatua fotografar(AbstractClientPlayer j) {
        boolean destro = j.getMainArm() == HumanoidArm.RIGHT;
        int principal = braco(j, InteractionHand.MAIN_HAND).ordinal();
        int outro = braco(j, InteractionHand.OFF_HAND).ordinal();
        // o mesmo ponto entre um tick e outro que o jogo usa para desenhar: a pose fica como estava na tela
        float parcial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        return new PoseDeEstatua(Mth.rotLerp(parcial, j.yBodyRotO, j.yBodyRot), Mth.rotLerp(parcial, j.yHeadRotO, j.yHeadRot),
                Mth.lerp(parcial, j.xRotO, j.getXRot()), j.walkAnimation.position(parcial),
                Math.min(1.0F, j.walkAnimation.speed(parcial)), j.getAttackAnim(parcial), j.swingingArm == InteractionHand.OFF_HAND, j.getPose().ordinal(),
                destro ? principal : outro, destro ? outro : principal, j.tickCount + parcial,
                j.walkAnimation.position(parcial), Math.min(1.0F, j.walkAnimation.speed(parcial)));
    }

    private static HumanoidModel.ArmPose braco(AbstractClientPlayer j, InteractionHand mao) {
        ItemStack item = j.getItemInHand(mao);
        if (item.isEmpty()) {
            return HumanoidModel.ArmPose.EMPTY;
        }
        if (j.isUsingItem() && j.getUsedItemHand() == mao) {
            UseAnim uso = item.getUseAnimation();
            if (uso == UseAnim.BLOCK) {
                return HumanoidModel.ArmPose.BLOCK;
            }
            if (uso == UseAnim.BOW) {
                return HumanoidModel.ArmPose.BOW_AND_ARROW;
            }
            if (uso == UseAnim.SPEAR) {
                return HumanoidModel.ArmPose.THROW_SPEAR;
            }
            if (uso == UseAnim.CROSSBOW) {
                return HumanoidModel.ArmPose.CROSSBOW_CHARGE;
            }
            if (uso == UseAnim.SPYGLASS) {
                return HumanoidModel.ArmPose.SPYGLASS;
            }
        }
        return HumanoidModel.ArmPose.ITEM;
    }

    /** O sculk ja aparece em cima desta pessoa (subindo, completo ou descendo). */
    public static boolean coberto(UUID id) {
        return ESTATUAS.containsKey(id);
    }

    public static int etapa(UUID id) {
        SculkPayloads.Estatua e = ESTATUAS.get(id);
        return e == null ? 0 : e.etapa();
    }

    /** O que ja travou em mim: 0 nada, 1 pernas, 2 bracos, 3 tudo. */
    private static int minhaEtapa() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? 0 : etapa(mc.player.getUUID());
    }

    private static boolean euPreso() {
        return minhaEtapa() >= 3;
    }

    @SubscribeEvent
    public static void saiuDoServidor(ClientPlayerNetworkEvent.LoggingOut evento) {
        ESTATUAS.clear();
        POSES.clear();
        GRAVADAS.clear();
    }

    /** O mouse nao vira a camera nem a cabeca: sensibilidade que da giro zero. */
    @SubscribeEvent
    public static void mouse(CalculatePlayerTurnEvent evento) {
        if (euPreso()) {
            evento.setMouseSensitivity(-1.0D / 3.0D);
            evento.setCinematicCameraEnabled(false);
        }
    }

    /** Garantia: o olhar fica onde estava quando endureceu (contra o que mais tente girar a camera). */
    @SubscribeEvent
    public static void olhar(ClientTickEvent.Pre evento) {
        Minecraft mc = Minecraft.getInstance();
        int minha = minhaEtapa();
        // com os bracos tomados, o que esta na mao nao troca
        if (minha >= 2) {
            if (itemTravado < 0) {
                itemTravado = mc.player.getInventory().selected;
            }
            mc.player.getInventory().selected = itemTravado;
        } else {
            itemTravado = -1;
        }
        if (minha < 3) {
            olharTravado = null;
            limitarPescoco();
            return;
        }
        if (olharTravado == null) {
            olharTravado = new float[] {mc.player.getYRot(), mc.player.getXRot()};
        }
        mc.player.setYRot(olharTravado[0]);
        mc.player.setXRot(olharTravado[1]);
        mc.player.yRotO = olharTravado[0];
        mc.player.xRotO = olharTravado[1];
    }

    @SubscribeEvent
    public static void quadro(RenderFrameEvent.Pre evento) {
        if (minhaEtapa() < 3) {
            limitarPescoco();
        }
    }

    /** Com o corpo duro, so o pescoco vira: ate 75 graus para cada lado. */
    private static void limitarPescoco() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        PoseDeEstatua p = pose(mc.player.getUUID(), 1);
        if (p == null) {
            return;
        }
        float fora = Mth.wrapDegrees(mc.player.getYRot() - p.corpo());
        if (Math.abs(fora) > 75.0F) {
            float volta = fora - Mth.clamp(fora, -75.0F, 75.0F);
            mc.player.setYRot(mc.player.getYRot() - volta);
            mc.player.yRotO -= volta;
        }
    }

    @SubscribeEvent
    public static void movimento(MovementInputUpdateEvent evento) {
        if (etapa(evento.getEntity().getUUID()) < 1) {
            return;
        }
        var i = evento.getInput();
        PoseDeEstatua pose = POSES.get(evento.getEntity().getUUID());
        boolean agachado = pose != null && pose.postura() == Pose.CROUCHING.ordinal();
        i.forwardImpulse = 0.0F;
        i.leftImpulse = 0.0F;
        i.up = i.down = i.left = i.right = false;
        i.jumping = false;
        i.shiftKeyDown = agachado;
    }

    /** A postura (em pe, agachado, nadando, planando) tambem fica a mesma. */
    @SubscribeEvent
    public static void posturas(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || POSES.isEmpty()) {
            return;
        }
        for (var j : mc.level.players()) {
            PoseDeEstatua pose = pose(j.getUUID(), 1);
            if (pose != null && pose.postura() < Pose.values().length) {
                j.setPose(Pose.values()[pose.postura()]);
            }
        }
    }

    @SubscribeEvent
    public static void clique(InputEvent.InteractionKeyMappingTriggered evento) {
        if (minhaEtapa() >= 2) {
            evento.setSwingHand(false);
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void roda(InputEvent.MouseScrollingEvent evento) {
        if (minhaEtapa() >= 2 && Minecraft.getInstance().screen == null) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void telaAbrindo(ScreenEvent.Opening evento) {
        if (euPreso() && evento.getNewScreen() instanceof ChatScreen
                || minhaEtapa() >= 2 && evento.getNewScreen() instanceof AbstractContainerScreen<?>) {
            evento.setCanceled(true);
        }
    }

    /** O tronco para com as pernas; os golpes com os bracos; a cabeca por ultimo. (Braços e pernas: no modelo.) */
    @SubscribeEvent
    public static void corpo(RenderPlayerEvent.Pre evento) {
        PoseDeEstatua p = pose(evento.getEntity().getUUID(), 1);
        if (p == null || !(evento.getEntity() instanceof AbstractClientPlayer j)) {
            return;
        }
        int etapa = etapa(j.getUUID());
        j.yBodyRot = j.yBodyRotO = p.corpo();
        var modelo = evento.getRenderer().getModel();
        modelo.crouching = p.postura() == Pose.CROUCHING.ordinal();
        if (etapa >= 2) {
            j.attackAnim = j.oAttackAnim = p.golpe();
            j.swingingArm = p.golpeNaOutraMao() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            HumanoidModel.ArmPose[] bracos = HumanoidModel.ArmPose.values();
            modelo.rightArmPose = bracos[Math.min(p.bracoDireito(), bracos.length - 1)];
            modelo.leftArmPose = bracos[Math.min(p.bracoEsquerdo(), bracos.length - 1)];
        }
        if (etapa >= 3) {
            j.yHeadRot = j.yHeadRotO = p.cabeca();
        }
    }

    /** Aviso e vinheta de sculk na tela de quem virou estatua. */
    public static void desenharAviso(GuiGraphics g, DeltaTracker delta) {
        if (!euPreso()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int w = g.guiWidth();
        int h = g.guiHeight();
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.setColor(1.0F, 1.0F, 1.0F, 0.75F);
        g.blit(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/gui/tela_sculk.png"),
                -w / 10, -h / 10, w + w / 5, h + h / 5, 0.0F, 0.0F, 384, 216, 384, 216);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        g.drawCenteredString(mc.font, "Você virou uma estátua de sculk", w / 2, h / 5, 0xFF6FE6E0);
    }

    /** O sculk por cima da pele, na fase em que a pessoa esta. */
    public static final class Camada extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        private final String modelo;

        public Camada(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> pai, PlayerSkin.Model skin) {
            super(pai);
            this.modelo = skin == PlayerSkin.Model.SLIM ? "fino" : "largo";
        }

        @Override
        public void render(PoseStack pilha, MultiBufferSource buffers, int luz, AbstractClientPlayer jogador, float balanco,
                           float forcaBalanco, float parcial, float idade, float yawCabeca, float pitchCabeca) {
            SculkPayloads.Estatua e = ESTATUAS.get(jogador.getUUID());
            if (e == null || jogador.isInvisible()) {
                return;
            }
            int fase = Math.max(0, Math.min(15, e.fase()));
            VertexConsumer cor = buffers.getBuffer(RenderType.entityCutoutNoCullZOffset(textura("", fase)));
            this.getParentModel().renderToBuffer(pilha, cor, luz, OverlayTexture.NO_OVERLAY);
            VertexConsumer brilho = buffers.getBuffer(br.csmp.core.arauto.Brilho.de(textura("brilho_", fase)));
            this.getParentModel().renderToBuffer(pilha, brilho, 0xF000F0, OverlayTexture.NO_OVERLAY);
        }

        private ResourceLocation textura(String tipo, int fase) {
            return ResourceLocation.fromNamespaceAndPath(CsmpMod.ID,
                    "textures/entity/sculk_estatua/" + this.modelo + "_" + tipo + fase + ".png");
        }
    }
}
