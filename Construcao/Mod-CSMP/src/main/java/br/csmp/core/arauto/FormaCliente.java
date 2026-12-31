package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** O lado do cliente das variacoes do nivel 4: o botao direito com a mao vazia usa as garras; a camera na mutacao. */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
final class FormaCliente {
    static final double ALCANCE = 5.0D;
    private static FormaPayloads.Estado estado = new FormaPayloads.Estado(0, 0, false);
    private static int desde;
    /** O botao foi solto desde que ele pegou alguem: so um clique novo abre as garras. */
    private static boolean botaoSolto = true;
    private static CameraType cameraAntes;

    private FormaCliente() {}

    static void estado(FormaPayloads.Estado e) {
        if (e.leva() && !estado.leva()) {
            botaoSolto = false;
        }
        estado = e;
        desde = 0;
    }

    static boolean leva() {
        return estado.leva();
    }

    static int perfurar() {
        return Math.max(0, estado.perfurar() - desde);
    }

    static int morder() {
        return Math.max(0, estado.morder() - desde);
    }

    /** A entidade viva para onde ele olha, ate {@code alcance} blocos, sem parede no meio. */
    static LivingEntity mirado(LocalPlayer p, double alcance, float parcial) {
        Vec3 olho = p.getEyePosition(parcial), rumo = p.getViewVector(parcial);
        Vec3 fim = olho.add(rumo.scale(alcance));
        var parede = p.level().clip(new ClipContext(olho, fim, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p));
        double ate = parede.getLocation().distanceToSqr(olho);
        EntityHitResult r = ProjectileUtil.getEntityHitResult(p, olho, fim, p.getBoundingBox().expandTowards(rumo.scale(alcance)).inflate(1.0D),
                e -> e instanceof LivingEntity v && v.isAlive() && !e.isSpectator() && e.isPickable() && !e.isInvisibleTo(p), ate);
        return r != null && r.getEntity() instanceof LivingEntity v ? v : null;
    }

    private static boolean serve(int forma, Entity e) {
        if (e instanceof Player p) {
            return ArautoCliente.nivel(p) == 0 && !br.csmp.core.sculk.EstatuaCliente.inteira(p.getUUID());
        }
        return forma == Formas.CARNICEIRO && (e instanceof Enemy || e instanceof NeutralMob);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void clicou(InputEvent.InteractionKeyMappingTriggered evento) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        int forma = Formas.forma(p);
        if (!evento.isUseItem() || forma == 0 || p.isSpectator() || !p.getMainHandItem().isEmpty()
                || !p.connection.hasChannel(FormaPayloads.Garra.TYPE)) {
            return;
        }
        if (estado.leva()) {
            evento.setCanceled(true);
            evento.setSwingHand(false);
            if (botaoSolto) {
                PacketDistributor.sendToServer(new FormaPayloads.Garra(-1));
            }
            return;
        }
        LivingEntity alvo = mirado(p, ALCANCE, 1.0F);
        if (alvo == null || !serve(forma, alvo)) {
            return;
        }
        evento.setCanceled(true);
        evento.setSwingHand(false);
        if (evento.getHand() == InteractionHand.MAIN_HAND) {
            PacketDistributor.sendToServer(new FormaPayloads.Garra(alvo.getId()));
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.isPaused()) {
            return;
        }
        desde++;
        if (!mc.options.keyUse.isDown()) {
            botaoSolto = true;
        }
        // quem muda se ve de fora
        boolean muta = Gestos.tempo(mc.player, Gestos.MUTA_RAPINA, 0.0F) >= 0.0F || Gestos.tempo(mc.player, Gestos.MUTA_CARNICEIRO, 0.0F) >= 0.0F;
        if (muta && cameraAntes == null && mc.options.getCameraType().isFirstPerson()) {
            cameraAntes = mc.options.getCameraType();
            mc.options.setCameraType(Gestos.tempo(mc.player, Gestos.MUTA_RAPINA, 0.0F) >= 0.0F ? CameraType.THIRD_PERSON_BACK
                    : CameraType.THIRD_PERSON_FRONT);
        } else if (!muta) {
            devolverCamera(mc);
        }
        for (Player p : mc.level.players()) {
            if (Gestos.pairando(p) && p.tickCount % FormaCamada.BATIDA == 1) {
                mc.level.playLocalSound(p.getX(), p.getY() + 1.0D, p.getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 0.55F,
                        0.65F + p.getRandom().nextFloat() * 0.12F, false);
            }
        }
    }

    @SubscribeEvent
    public static void desenhar(net.neoforged.neoforge.client.event.RenderLevelStageEvent evento) {
        Minecraft mc = Minecraft.getInstance();
        if (evento.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_PARTICLES || mc.player == null
                || !mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != mc.player) {
            return;
        }
        var buffers = mc.renderBuffers().bufferSource();
        FormaCamada.rasgoNaTela(evento.getPoseStack(), buffers, evento.getCamera(), mc.player, evento.getPartialTick().getGameTimeDeltaPartialTick(false));
        buffers.endBatch();
    }

    private static void devolverCamera(Minecraft mc) {
        if (cameraAntes != null) {
            mc.options.setCameraType(cameraAntes);
            cameraAntes = null;
        }
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        estado = new FormaPayloads.Estado(0, 0, false);
        Formas.receber(java.util.Map.of());
        FormaCamada.limpar();
        devolverCamera(Minecraft.getInstance());
    }
}
