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
    private static int itemTravado = -1;
    /** A cabeca de cada estatua (0 olha, 1 solta, 2 congelada) e quando mudou, em ms. */
    private static final Map<UUID, Integer> CABECAS = new HashMap<>();
    private static final Map<UUID, Long> MUDOU = new HashMap<>();
    /** Quem esta se libertando, desde quando (ms). */
    private static final Map<UUID, Long> CURAS = new HashMap<>();
    private static final float CABECA_MS = 900.0F, CURA_MS = EstatuaSculk.LIVRE * 50.0F;

    private EstatuaCliente() {}

    static void cabeca(SculkPayloads.Cabeca p) {
        CABECAS.put(p.jogador(), p.modo());
        MUDOU.put(p.jogador(), p.animar() ? System.currentTimeMillis() : 0L);
    }

    static void cura(UUID id) {
        CURAS.put(id, System.currentTimeMillis());
    }

    /** De 0 (acabou de comecar) a 1 (vai estourar); -1 se nao esta se libertando. */
    private static float cura(UUID id, long agora) {
        Long desde = CURAS.isEmpty() ? null : CURAS.get(id);
        return desde == null ? -1.0F : Math.min(1.0F, (agora - desde) / CURA_MS);
    }

    private static int modoDaCabeca(UUID id) {
        return CABECAS.getOrDefault(id, 0);
    }

    /** Quanto da cabeca esta sem sculk: 0 coberta, 1 livre. */
    private static float cabecaLivre(UUID id) {
        if (CABECAS.isEmpty() || !CABECAS.containsKey(id)) {
            return 0.0F;
        }
        float f = Mth.clamp((System.currentTimeMillis() - MUDOU.getOrDefault(id, 0L)) / CABECA_MS, 0.0F, 1.0F);
        return switch (modoDaCabeca(id)) {
            case 1 -> f;
            case 2 -> 1.0F - f;
            default -> 0.0F;
        };
    }

    /** Quanto do corpo o sculk ja cobre, para a luz dos Puros se apagar por baixo dele: 0 nada, 1 tudo. */
    public static float tomado(UUID id) {
        SculkPayloads.Estatua e = ESTATUAS.get(id);
        return e == null ? 0.0F : Mth.clamp(e.fase() / 13.0F, 0.0F, 1.0F);
    }

    /** O mesmo, para a cabeca (que o comando pode deixar livre). */
    public static float cabecaCoberta(UUID id) {
        return Math.min(tomado(id), 1.0F - cabecaLivre(id));
    }

    /** Estatua completa? */
    public static boolean inteira(UUID id) {
        return etapa(id) >= 3;
    }

    public static void receber(SculkPayloads.Estatua p) {
        UUID id = p.jogador();
        if (p.fase() < 0) {
            CABECAS.remove(id);
            MUDOU.remove(id);
            CURAS.remove(id);
        }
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
        CABECAS.clear();
        MUDOU.clear();
        CURAS.clear();
    }

    /** Com os bracos tomados, o que esta na mao nao troca. */
    @SubscribeEvent
    public static void olhar(ClientTickEvent.Pre evento) {
        Minecraft mc = Minecraft.getInstance();
        if (minhaEtapa() >= 2) {
            if (itemTravado < 0) {
                itemTravado = mc.player.getInventory().selected;
            }
            mc.player.getInventory().selected = itemTravado;
        } else {
            itemTravado = -1;
        }
        limitarPescoco();
    }

    @SubscribeEvent
    public static void quadro(RenderFrameEvent.Pre evento) {
        limitarPescoco();
    }

    /** Com o corpo duro (mesmo a estatua completa), so o pescoco vira: ate 75 graus para cada lado. */
    private static void limitarPescoco() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        PoseDeEstatua p = pose(mc.player.getUUID(), 1);
        if (p == null) {
            return;
        }
        if (euPreso() && modoDaCabeca(mc.player.getUUID()) == 2) {
            float yaw = mc.player.getYRot() + Mth.wrapDegrees(p.cabeca() - mc.player.getYRot());
            mc.player.setYRot(yaw);
            mc.player.yRotO = yaw;
            mc.player.setXRot(p.inclinacao());
            mc.player.xRotO = p.inclinacao();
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
        if (euPreso() && modoDaCabeca(Minecraft.getInstance().player.getUUID()) != 1 && evento.getNewScreen() instanceof ChatScreen
                || minhaEtapa() >= 2 && evento.getNewScreen() instanceof AbstractContainerScreen<?>) {
            evento.setCanceled(true);
        }
    }

    /** O tronco para com as pernas; os golpes com os bracos; a cabeca continua virando. (Braços e pernas: no modelo.) */
    @SubscribeEvent
    public static void corpo(RenderPlayerEvent.Pre evento) {
        PoseDeEstatua p = pose(evento.getEntity().getUUID(), 1);
        if (p == null || !(evento.getEntity() instanceof AbstractClientPlayer j)) {
            return;
        }
        int etapa = etapa(j.getUUID());
        float solta = cura(j.getUUID(), System.currentTimeMillis());
        // se libertando, a estatua treme cada vez mais
        float treme = solta < 0.0F ? 0.0F : Mth.sin(System.currentTimeMillis() * 0.09F) * 3.5F * solta * solta;
        j.yBodyRot = j.yBodyRotO = p.corpo() + treme;
        var passo = (br.csmp.core.mixin.PassoAcessor) (Object) j.walkAnimation;
        passo.csmp$velocidadeAntes(p.forcaDoPasso());
        passo.csmp$velocidade(p.forcaDoPasso());
        passo.csmp$posicao(p.passo());
        var modelo = evento.getRenderer().getModel();
        modelo.crouching = p.postura() == Pose.CROUCHING.ordinal();
        if (etapa >= 2) {
            j.attackAnim = j.oAttackAnim = p.golpe();
            j.swingingArm = p.golpeNaOutraMao() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            HumanoidModel.ArmPose[] bracos = HumanoidModel.ArmPose.values();
            modelo.rightArmPose = bracos[Math.min(p.bracoDireito(), bracos.length - 1)];
            modelo.leftArmPose = bracos[Math.min(p.bracoEsquerdo(), bracos.length - 1)];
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
        boolean fala = modoDaCabeca(mc.player.getUUID()) == 1;
        g.setColor(1.0F, 1.0F, 1.0F, fala ? 0.35F : 0.75F);
        g.blit(ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "textures/gui/tela_sculk.png"),
                -w / 10, -h / 10, w + w / 5, h + h / 5, 0.0F, 0.0F, 384, 216, 384, 216);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        g.drawCenteredString(mc.font, fala ? "Sua cabeça está livre: você pode falar" : "Você virou uma estátua de sculk", w / 2, h / 5, 0xFF6FE6E0);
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
            var m = this.getParentModel();
            float livre = cabecaLivre(jogador.getUUID());
            // um Puro de luz tem o corpo comum escondido: o sculk precisa dele de volta para cobrir
            boolean escondido = br.csmp.core.arauto.ArautoCamada.mostrar(m);
            boolean cabeca = m.head.visible, chapeu = m.hat.visible;
            if (livre > 0.0F) {
                m.head.visible = m.hat.visible = false;
            }
            VertexConsumer cor = buffers.getBuffer(RenderType.entityCutoutNoCullZOffset(textura("", fase)));
            m.renderToBuffer(pilha, cor, luz, OverlayTexture.NO_OVERLAY);
            VertexConsumer brilho = buffers.getBuffer(br.csmp.core.arauto.Brilho.de(textura("brilho_", fase)));
            m.renderToBuffer(pilha, brilho, 0xF000F0, OverlayTexture.NO_OVERLAY);
            m.head.visible = cabeca;
            m.hat.visible = chapeu;
            if (livre > 0.0F && livre < 1.0F) {
                // o sculk recua da cabeca (ou volta a subir) pelas mesmas fases do desenho
                int f = Math.max(8, Math.round(Mth.lerp(livre, fase, 8.0F)));
                for (boolean luzes : new boolean[] {false, true}) {
                    VertexConsumer vc = buffers.getBuffer(luzes ? br.csmp.core.arauto.Brilho.de(textura("brilho_", f))
                            : RenderType.entityCutoutNoCullZOffset(textura("", f)));
                    m.head.render(pilha, vc, luzes ? 0xF000F0 : luz, OverlayTexture.NO_OVERLAY);
                    m.hat.render(pilha, vc, luzes ? 0xF000F0 : luz, OverlayTexture.NO_OVERLAY);
                }
            }
            float solta = cura(jogador.getUUID(), System.currentTimeMillis());
            if (solta >= 0.0F) {
                // a luz atravessa o sculk: pulsa mais forte e mais depressa ate estourar
                float v = solta * (0.55F + 0.45F * Mth.sin(solta * solta * 60.0F));
                int q = (int) (255 * Mth.clamp(0.15F + v, 0.0F, 1.0F));
                VertexConsumer clarao = buffers.getBuffer(br.csmp.core.arauto.Brilho.de(textura("", fase)));
                int tinta = 0xFF000000 | q << 16 | q * 235 / 255 << 8 | q * 170 / 255;
                m.renderToBuffer(pilha, clarao, 0xF000F0, OverlayTexture.NO_OVERLAY, tinta);
                m.renderToBuffer(pilha, clarao, 0xF000F0, OverlayTexture.NO_OVERLAY, tinta);
            }
            if (escondido) {
                br.csmp.core.arauto.ArautoCamada.esconder(m);
            }
        }

        private ResourceLocation textura(String tipo, int fase) {
            return ResourceLocation.fromNamespaceAndPath(CsmpMod.ID,
                    "textures/entity/sculk_estatua/" + this.modelo + "_" + tipo + fase + ".png");
        }
    }
}
