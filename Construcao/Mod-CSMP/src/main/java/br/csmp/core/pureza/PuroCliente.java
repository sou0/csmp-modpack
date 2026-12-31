package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;
import br.csmp.core.arauto.Gestos;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;

/** O lado do cliente dos Puros: quem e, o que cada um esta fazendo, o que o Puro enxerga, as poses e o raio das maos. */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class PuroCliente {
    private static final int COR_AURA = 0xFFD36B;
    private static final int COR_HOSTIL = 0xFF7A4A;
    private static final double AURA_ALCANCE = 24.0D;
    private static final long ACENDE_MS = 2500L;

    /** O corpo se acende: de que nivel veio e quando comecou. */
    private record Subiu(int de, long quando) {}

    private record Fazendo(int qual, int comecou, int ticks) {}

    private static Map<UUID, Integer> niveis = new HashMap<>();
    private static final Map<UUID, Subiu> SUBIU = new HashMap<>();
    private static final Map<Integer, Fazendo> FAZENDO = new HashMap<>();
    private static boolean primeiro = true;

    private static List<Integer> recargas = List.of();
    private static List<Integer> ativos = List.of();
    private static int desde;

    private PuroCliente() {}

    // ------------------------------------------------------------------ recados

    static void niveis(Map<UUID, Integer> novos) {
        long agora = System.currentTimeMillis();
        novos.forEach((id, n) -> {
            int antes = niveis.getOrDefault(id, 0);
            if (n > antes && !primeiro) {
                SUBIU.put(id, new Subiu(antes, agora));
            }
        });
        SUBIU.keySet().removeIf(id -> !novos.containsKey(id));
        niveis = new HashMap<>(novos);
        primeiro = false;
    }

    static void acao(PuroPayloads.Acao a) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null ? null : mc.level.getEntity(a.jogador());
        if (e == null || a.ticks() <= 0) {
            FAZENDO.remove(a.jogador());
        } else {
            FAZENDO.put(a.jogador(), new Fazendo(a.qual(), e.tickCount, a.ticks()));
        }
    }

    static void estado(PuroPayloads.Estado e) {
        recargas = e.recargas();
        ativos = e.ativos();
        desde = 0;
    }

    public static int nivel(Player p) {
        return p == null ? 0 : niveis.getOrDefault(p.getUUID(), 0);
    }

    /** Quanto ja apareceu o que o {@code nivel} da ao corpo: 0 nada, 1 tudo. */
    static float forca(Player p, int nivel) {
        if (nivel(p) < nivel) {
            return 0.0F;
        }
        Subiu s = SUBIU.get(p.getUUID());
        if (s == null || s.de >= nivel) {
            return 1.0F;
        }
        float f = Mth.clamp((System.currentTimeMillis() - s.quando) / (float) ACENDE_MS, 0.0F, 1.0F);
        return f * f * (3.0F - 2.0F * f);
    }

    /** Ticks de recarga que faltam. */
    public static int recarga(int qual) {
        return qual < recargas.size() ? Math.max(0, recargas.get(qual) - desde) : 0;
    }

    /** Ticks que o poder ainda dura. */
    public static int ativo(int qual) {
        return qual < ativos.size() ? Math.max(0, ativos.get(qual) - desde) : 0;
    }

    public static void usar(int qual) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.screen == null && nivel(mc.player) >= PuroPoderes.NIVEL[qual]
                && mc.player.connection.hasChannel(PuroPayloads.Poder.TYPE)) {
            PacketDistributor.sendToServer(new PuroPayloads.Poder(qual));
        }
    }

    // ------------------------------------------------------------------ o que o Puro enxerga

    /** -1: nada. Senao, a cor do contorno: a aura dos bichos pacificos (1) e, na visao (4), todos os mobs. */
    public static int corDoBrilho(Entity e) {
        Player eu = Minecraft.getInstance().player;
        if (niveis.isEmpty() || eu == null || !(e instanceof Mob) || nivel(eu) < 1) {
            return -1;
        }
        double d = e.distanceToSqr(eu);
        boolean manso = manso(e);
        if (ativo(PuroPoderes.VISAO) > 0 && nivel(eu) >= 4 && d < PuroPoderes.ALCANCE_DA_VISAO * PuroPoderes.ALCANCE_DA_VISAO) {
            return manso ? COR_AURA : COR_HOSTIL;
        }
        return manso && d < AURA_ALCANCE * AURA_ALCANCE && !e.isInvisible() ? COR_AURA : -1;
    }

    private static boolean manso(Entity e) {
        if (e instanceof Enemy || PuroPoderes.deSculk(e)) {
            return false;
        }
        MobCategory c = e.getType().getCategory();
        return e instanceof AbstractVillager || c != MobCategory.MONSTER && c != MobCategory.MISC;
    }

    // ------------------------------------------------------------------ tick

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            FAZENDO.clear();
            PuroLuz.apagar();
            return;
        }
        desde++;
        FAZENDO.entrySet().removeIf(f -> {
            Entity e = mc.level.getEntity(f.getKey());
            return e == null || e.tickCount - f.getValue().comecou > f.getValue().ticks || e.tickCount < f.getValue().comecou;
        });
        PuroLuz.tick(mc.level);
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        niveis = new HashMap<>();
        SUBIU.clear();
        FAZENDO.clear();
        recargas = List.of();
        ativos = List.of();
        primeiro = true;
        PuroLuz.apagar();
    }

    // ------------------------------------------------------------------ poses

    /** Quantos ticks dura a transformacao que ele vive agora; 0 se nenhuma. */
    static int duraAscensao(Player p) {
        Fazendo f = FAZENDO.isEmpty() ? null : FAZENDO.get(p.getId());
        return f != null && f.qual == PuroPoderes.ASCENDE ? f.ticks : 0;
    }

    static boolean ascendendo(Player p) {
        return duraAscensao(p) > 0;
    }

    static float tempoAscensao(Player p, float parcial) {
        Fazendo f = FAZENDO.get(p.getId());
        return f == null ? 0.0F : Math.max(0.0F, p.tickCount + parcial - f.comecou);
    }

    public static boolean agindo(Player p) {
        return !FAZENDO.isEmpty() && FAZENDO.containsKey(p.getId());
    }

    /** Mesma ordem de {@link Gestos}: quadril y z, tronco, cabeca, bracos direito e esquerdo, pernas. */
    public static boolean posar(HumanoidModel<?> m, Player p, float idade) {
        Fazendo f = FAZENDO.isEmpty() ? null : FAZENDO.get(p.getId());
        if (f == null) {
            return false;
        }
        float t = Math.max(0.0F, idade - f.comecou);
        float peso = Gestos.peso(t, f.ticks, 8.0F, 10.0F);
        float olhaX = m.head.xRot, olhaY = m.head.yRot;
        float onda = Mth.sin(idade * 0.09F);
        float[] v;
        if (f.qual == PuroPoderes.ASCENDE) {
            v = LuzesCliente.pose(f.ticks, t, idade);
        } else if (f.qual == PuroPoderes.RAIO) {
            // as duas maos juntas apontam para onde ele olha; o coice empurra o corpo
            float treme = Mth.sin(t * 2.9F) * 0.03F;
            v = new float[] {0, 12.4F, 0.6F, 0.10F + treme * 0.5F, olhaX, olhaY,
                    -1.57F + olhaX + treme, -0.32F + olhaY, 0, -1.57F + olhaX - treme, 0.32F + olhaY, 0,
                    -0.38F, 0.08F, 0.36F, -0.08F};
        } else {
            // canalizando: as maos sobem devagar na frente do peito
            float sobe = Mth.clamp(t / f.ticks, 0.0F, 1.0F);
            v = new float[] {0, 12, 0, -0.05F * sobe, olhaX * 0.5F + 0.25F - 0.55F * sobe, olhaY,
                    -0.9F - 1.3F * sobe, -0.45F + 0.4F * sobe, 0.1F * onda, -0.9F - 1.3F * sobe, 0.45F - 0.4F * sobe, -0.1F * onda,
                    0, 0.05F, 0, -0.05F};
        }
        Gestos.por(m, v, peso);
        return true;
    }

    // ------------------------------------------------------------------ o raio das maos

    @SubscribeEvent
    public static void desenhar(RenderLevelStageEvent evento) {
        if (evento.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || FAZENDO.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        float parcial = evento.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = evento.getCamera().getPosition();
        for (Map.Entry<Integer, Fazendo> e : new ArrayList<>(FAZENDO.entrySet())) {
            Fazendo f = e.getValue();
            if (f.qual != PuroPoderes.RAIO || !(mc.level.getEntity(e.getKey()) instanceof Player p) || p.isInvisible()) {
                continue;
            }
            float t = p.tickCount + parcial - f.comecou;
            float forte = Mth.clamp(Math.min(t / 6.0F, (f.ticks - t) / 8.0F), 0.0F, 1.0F);
            if (forte <= 0.0F) {
                continue;
            }
            Vec3 olho = p.getEyePosition(parcial);
            Vec3 dir = p.getViewVector(parcial);
            Vec3 fim = mc.level.clip(new ClipContext(olho, olho.add(dir.scale(PuroPoderes.ALCANCE_DO_RAIO)), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, p)).getLocation();
            boolean eu = p == mc.player && mc.options.getCameraType().isFirstPerson();
            Vec3 maos = olho.add(dir.scale(eu ? 0.9D : 0.75D)).add(0.0D, eu ? -0.32D : -0.28D, 0.0D);
            Vec3 linha = fim.subtract(maos);
            float longe = (float) linha.length();
            if (longe < 0.3F) {
                continue;
            }
            linha = linha.scale(1.0D / longe);
            PoseStack pilha = evento.getPoseStack();
            pilha.pushPose();
            pilha.translate(maos.x - cam.x, maos.y - cam.y, maos.z - cam.z);
            pilha.mulPose(new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, (float) linha.x, (float) linha.y, (float) linha.z));
            FeixeCliente.raio(pilha, mc.renderBuffers().bufferSource(), longe, t, forte, eu ? 0.75F : 1.0F);
            pilha.popPose();
        }
    }

    // ------------------------------------------------------------------ o braco em primeira pessoa (3 e 4)

    private static boolean desenhandoBraco;

    @SubscribeEvent
    public static void braco(RenderArmEvent evento) {
        AbstractClientPlayer p = evento.getPlayer();
        float f = Math.max(forca(p, 3) * 0.8F, forca(p, 4));
        if (f <= 0.0F || desenhandoBraco
                || !(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer desenho)) {
            return;
        }
        evento.setCanceled(true);
        PoseStack pilha = evento.getPoseStack();
        MultiBufferSource buffers = evento.getMultiBufferSource();
        boolean direito = evento.getArm() == HumanoidArm.RIGHT;
        desenhandoBraco = true;
        try {
            if (direito) {
                desenho.renderRightHand(pilha, buffers, evento.getPackedLight(), p);
            } else {
                desenho.renderLeftHand(pilha, buffers, evento.getPackedLight(), p);
            }
        } finally {
            desenhandoBraco = false;
        }
        var m = desenho.getModel();
        PuroCamada.braco(pilha, buffers, direito ? m.rightArm : m.leftArm, direito ? m.rightSleeve : m.leftSleeve, nivel(p), f,
                p.tickCount + Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
    }

    /** O nivel 4 ja tomou o corpo todo (a skin de baixo e a armadura somem)? */
    public static boolean soLuz(LivingEntity quem) {
        return quem instanceof Player p && nivel(p) >= 4 && forca(p, 4) >= 1.0F;
    }
}
