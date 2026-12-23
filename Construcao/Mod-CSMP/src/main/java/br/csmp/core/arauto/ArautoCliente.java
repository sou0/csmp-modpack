package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** O lado do cliente do Voto do Arauto: quem e Arauto, a animacao do pacto, a tela preta, ecolocalizacao, aura e tecla. */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ArautoCliente {
    public static final KeyMapping GRITO = new KeyMapping("key.csmp.grito", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R,
            "key.categories.csmp");
    public static final KeyMapping FAROL = new KeyMapping("key.csmp.farol", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N,
            "key.categories.csmp");
    public static final KeyMapping ARENA = new KeyMapping("key.csmp.arena", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Y,
            "key.categories.csmp");
    private static final ResourceLocation CAMADA = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "arauto");
    private static final ResourceLocation ANIMACAO = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "arauto_pacto");
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("csmp");
    static final int COR_SCULK = 0x2DD4C8;
    private static final int COR_AURA = 0x0E7C86;
    private static final int ECO_A_CADA = 200;
    private static final int ECO_DURA = 50;
    private static final double ECO_ALCANCE = 25.0D;
    private static final double AURA_ALCANCE = 48.0D;

    private static Map<UUID, Integer> niveis = new HashMap<>();
    /** Quem esta no meio do pacto agora (id de entidade -> ate quando, em ms) e para onde olha. */
    private static final Map<Integer, Long> EM_PACTO = new ConcurrentHashMap<>();
    private static final Map<Integer, Integer> PACTO_MAO = new ConcurrentHashMap<>();
    /** Entidades que a ecolocalizacao revelou, ate que tick. */
    private static final Map<Integer, Long> ECOADAS = new HashMap<>();
    private static long proximoEco;

    private static int escuroTotal;
    private static int escuro;

    private ArautoCliente() {}

    // ------------------------------------------------------------------ niveis

    static void niveis(Map<UUID, Integer> novos) {
        niveis = new HashMap<>(novos);
    }

    public static int nivel(Player p) {
        return p == null ? 0 : niveis.getOrDefault(p.getUUID(), 0);
    }

    // ------------------------------------------------------------------ brilho atraves das paredes

    /** -1: sem brilho. Senao, a cor do contorno desta entidade para quem esta jogando. */
    public static int corDoBrilho(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        Player eu = mc.player;
        if (eu == null || e == eu) {
            return -1;
        }
        if (!ECOADAS.isEmpty()) {
            Long ate = ECOADAS.get(e.getId());
            if (ate != null && eu.level().getGameTime() <= ate) {
                return COR_SCULK;
            }
        }
        if (e instanceof Player outro && nivel(outro) >= 4 && nivel(eu) == 0 && !outro.isInvisible()
                && outro.distanceToSqr(eu) < AURA_ALCANCE * AURA_ALCANCE) {
            return COR_AURA;
        }
        return -1;
    }

    // ------------------------------------------------------------------ tick

    @SubscribeEvent
    public static void teclas(RegisterKeyMappingsEvent evento) {
        evento.register(GRITO);
        evento.register(FAROL);
        evento.register(ARENA);
    }

    /** Ticks que faltam desde que o Arauto apertou o grito: o livro de receitas usa a mesma tecla e nao pode abrir por cima. */
    private static int gritou;

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST)
    public static void aoApertar(net.neoforged.neoforge.client.event.InputEvent.Key evento) {
        if (evento.getAction() == GLFW.GLFW_PRESS && GRITO.matches(evento.getKey(), evento.getScanCode())) {
            gritar();
        }
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST)
    public static void aoClicar(net.neoforged.neoforge.client.event.InputEvent.MouseButton.Pre evento) {
        if (evento.getAction() == GLFW.GLFW_PRESS && GRITO.matchesMouse(evento.getButton())) {
            gritar();
        }
    }

    private static void gritar() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.screen == null && nivel(mc.player) >= 4) {
            gritou = 4;
            PacketDistributor.sendToServer(new ArautoPayloads.Grito());
        }
    }

    @SubscribeEvent
    public static void aoAbrirTela(net.neoforged.neoforge.client.event.ScreenEvent.Opening evento) {
        if (gritou > 0 && evento.getNewScreen() != null
                && evento.getNewScreen().getClass().getName().toLowerCase(java.util.Locale.ROOT).contains("fieldguide")) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoTick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (gritou > 0) {
            gritou--;
        }
        if (escuro > 0) {
            escuro--;
            somDoEscuro(mc);
        }
        if (mc.level == null || mc.player == null) {
            ECOADAS.clear();
            return;
        }
        int meu = nivel(mc.player);
        while (GRITO.consumeClick()) {
            // o pedido ja saiu em aoApertar
        }
        while (FAROL.consumeClick()) {
            if (meu >= 3 && mc.screen == null) {
                PacketDistributor.sendToServer(new ArautoPayloads.Poder(0));
            }
        }
        while (ARENA.consumeClick()) {
            if (meu >= 4 && mc.screen == null) {
                PacketDistributor.sendToServer(new ArautoPayloads.Poder(1));
            }
        }
        long agora = mc.level.getGameTime();
        // ecolocalizacao (nivel 3+)
        if (meu >= 3 && agora >= proximoEco) {
            proximoEco = agora + ECO_A_CADA;
            ECOADAS.clear();
            for (Entity e : mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(ECO_ALCANCE),
                    x -> x instanceof LivingEntity && x.isAlive() && !x.isSpectator())) {
                if (e.distanceToSqr(mc.player) <= ECO_ALCANCE * ECO_ALCANCE) {
                    ECOADAS.put(e.getId(), agora + ECO_DURA);
                }
            }
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SCULK_CLICKING, 0.6F, 0.5F));
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.WARDEN_TENDRIL_CLICKS, 0.8F, 0.25F));
        } else if (meu < 3 && !ECOADAS.isEmpty()) {
            ECOADAS.clear();
        }
        // ferramentas sujas de sculk (nivel 2+) e o corpo virado para a Mao durante o pacto
        for (Player p : mc.level.players()) {
            if (EM_PACTO.containsKey(p.getId())) {
                Integer mao = PACTO_MAO.get(p.getId());
                Entity m = mao == null ? null : mc.level.getEntity(mao);
                if (m != null) {
                    float yaw = (float) (Mth.atan2(m.getZ() - p.getZ(), m.getX() - p.getX()) * Mth.RAD_TO_DEG) - 90.0F;
                    p.yBodyRot = yaw;
                    p.yBodyRotO = yaw;
                }
            }
            if (nivel(p) < 2 || p.tickCount % 6 != 0 || (p == mc.player && mc.options.getCameraType().isFirstPerson())) {
                continue;
            }
            ItemStack item = p.getMainHandItem();
            if (item.getItem() instanceof TieredItem || item.getItem() instanceof DiggerItem || item.getItem() instanceof SwordItem) {
                float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
                double hx = p.getX() - Mth.cos(yaw) * 0.38D - Mth.sin(yaw) * 0.25D;
                double hz = p.getZ() - Mth.sin(yaw) * 0.38D + Mth.cos(yaw) * 0.25D;
                mc.level.addParticle(ParticleTypes.SCULK_CHARGE_POP, hx, p.getY() + 0.75D + p.getRandom().nextDouble() * 0.4D, hz,
                        0.0D, -0.01D, 0.0D);
            }
        }
        EM_PACTO.entrySet().removeIf(en -> System.currentTimeMillis() > en.getValue());
        PACTO_MAO.keySet().removeIf(k -> !EM_PACTO.containsKey(k));
    }

    // ------------------------------------------------------------------ o pacto

    static void pacto(int jogador, int mao) {
        EM_PACTO.put(jogador, System.currentTimeMillis() + 5200L);
        PACTO_MAO.put(jogador, mao);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getEntity(jogador) instanceof AbstractClientPlayer p && ModList.get().isLoaded("playeranimator")) {
            Animador.tocar(p);
        }
    }

    /** Este jogador esta no meio da animacao do pacto? (O EMF fica pausado nele enquanto isso.) */
    public static boolean emPacto(Player p) {
        Long ate = EM_PACTO.get(p.getId());
        return ate != null && System.currentTimeMillis() <= ate;
    }

    @SubscribeEvent
    public static void preparar(FMLClientSetupEvent evento) {
        evento.enqueueWork(() -> {
            if (ModList.get().isLoaded("playeranimator")) {
                Animador.registrar();
            }
        });
    }

    private static final class Animador {
        static void registrar() {
            dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(CAMADA, 1001,
                    jogador -> new dev.kosmx.playerAnim.api.layered.ModifierLayer<>());
        }

        @SuppressWarnings("unchecked")
        static void tocar(AbstractClientPlayer jogador) {
            var dados = dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess.getPlayerAssociatedData(jogador).get(CAMADA);
            var tocavel = dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry.getAnimation(ANIMACAO);
            if (tocavel == null) {
                LOG.warn("Animacao {} nao foi carregada pelo Player Animator", ANIMACAO);
                return;
            }
            if (dados instanceof dev.kosmx.playerAnim.api.layered.ModifierLayer<?> camada) {
                ((dev.kosmx.playerAnim.api.layered.ModifierLayer<dev.kosmx.playerAnim.api.layered.IAnimation>) camada)
                        .setAnimation(tocavel.playAnimation());
            }
        }
    }

    // ------------------------------------------------------------------ a tela preta

    static void escurecer(int ticks) {
        escuroTotal = ticks;
        escuro = ticks;
    }

    private static void somDoEscuro(Minecraft mc) {
        int passou = escuroTotal - escuro;
        float f = passou / (float) Math.max(1, escuroTotal);
        if (passou % 3 == 0) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SCULK_BLOCK_SPREAD, 0.6F + f * 0.9F, 0.25F + f * 0.9F));
        }
        if (passou % 5 == 0) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SCULK_VEIN_PLACE, 0.5F + f * 0.6F, 0.2F + f * 0.8F));
        }
        if (passou % Math.max(4, 14 - (int) (f * 10)) == 0) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.WARDEN_HEARTBEAT, 0.6F + f * 0.4F, 0.3F + f * 0.9F));
        }
    }

    /** Camada da tela: o preto total do pacto. */
    public static void desenharEscuro(GuiGraphics g, DeltaTracker tempo) {
        if (escuro <= 0) {
            return;
        }
        float parcial = tempo.getGameTimeDeltaPartialTick(false);
        float resta = escuro - parcial;
        float passou = escuroTotal - resta;
        float a = Math.min(1.0F, Math.min(passou / 5.0F, resta / 8.0F));
        int alfa = (int) (Mth.clamp(a, 0.0F, 1.0F) * 255);
        g.pose().pushPose();
        g.pose().translate(0, 0, 900);
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), alfa << 24);
        g.pose().popPose();
    }

    // ------------------------------------------------------------------ o braco em primeira pessoa (nivel 2+)

    private static boolean desenhandoBraco;

    @SubscribeEvent
    public static void braco(RenderArmEvent evento) {
        AbstractClientPlayer p = evento.getPlayer();
        int n = nivel(p);
        if (n < 2) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer desenho)) {
            return;
        }
        if (desenhandoBraco) {
            return; // outro mod dispara o evento de novo de dentro do renderRightHand: sem isso vira recursao infinita
        }
        evento.setCanceled(true);
        PoseStack pilha = evento.getPoseStack();
        var buffers = evento.getMultiBufferSource();
        int luz = evento.getPackedLight();
        boolean direito = evento.getArm() == HumanoidArm.RIGHT;
        desenhandoBraco = true;
        try {
            if (direito) {
                desenho.renderRightHand(pilha, buffers, luz, p);
            } else {
                desenho.renderLeftHand(pilha, buffers, luz, p);
            }
        } finally {
            desenhandoBraco = false;
        }
        var modelo = desenho.getModel();
        String tipo = p.getSkin().model() == net.minecraft.client.resources.PlayerSkin.Model.SLIM ? "fino" : "largo";
        var cor = Tubo.pincel(buffers, RenderType.entityCutoutNoCullZOffset(ArautoCamada.textura(tipo, n, false)));
        var brilho = Tubo.pincel(buffers, Brilho.de(ArautoCamada.textura(tipo, n, true)));
        var braco = direito ? modelo.rightArm : modelo.leftArm;
        var manga = direito ? modelo.rightSleeve : modelo.leftSleeve;
        braco.render(pilha, cor, luz, OverlayTexture.NO_OVERLAY);
        manga.render(pilha, cor, luz, OverlayTexture.NO_OVERLAY);
        int b = ArautoCamada.pulso(p.tickCount + mc.getTimer().getGameTimeDeltaPartialTick(false));
        braco.render(pilha, brilho, 0xF000F0, OverlayTexture.NO_OVERLAY, b);
        manga.render(pilha, brilho, 0xF000F0, OverlayTexture.NO_OVERLAY, b);
    }
}
