package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/**
 * Animacoes do corpo feitas em codigo (pedido do lider, 27/12): erguer a arena, o canhao sonico, o Arauto que cai e que
 * levanta, e quem esta sendo esmagado pelo tentaculo. Chamado no fim da pose do modelo (EstatuaPoseMixin); enquanto uma
 * delas toca, o resource pack de animacoes nao mexe naquele jogador (ver ClientVendaAnimacao).
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class Gestos {
    static final int ARENA = 0, CANHAO = 1, MUTA_RAPINA = 2, MUTA_CARNICEIRO = 3, PERFURAR = 4, MORDER = 5, PERFURAR_E = 6;
    private static final Map<Integer, int[]> TOCANDO = new HashMap<>();

    /**
     * Um quadro: tick; quadril y e z; curva do tronco (positivo = para a frente); cabeca rx, ry; braco direito rx, ry, rz;
     * braco esquerdo rx, ry, rz; perna direita rx, rz; perna esquerda rx, rz. O chao e y = 24.
     */
    private static final float[][] EM_PE = {{0, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0}};

    private static final float[][] Q_ARENA = {
            {0, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0},
            {8, 14, 2, 0.75F, 0.35F, 0, -0.55F, -0.45F, -0.15F, -0.55F, 0.45F, 0.15F, -0.35F, 0.45F, 0.35F, -0.45F},
            {14, 14.2F, 2, 0.8F, 0.4F, 0, -0.6F, -0.5F, -0.2F, -0.6F, 0.5F, 0.2F, -0.35F, 0.45F, 0.35F, -0.45F},
            {30, 12.6F, 0.5F, -0.05F, -0.25F, 0, -1.6F, 0, 0.35F, -1.6F, 0, -0.35F, -0.15F, 0.28F, 0.15F, -0.28F},
            {46, 12.4F, 0, -0.30F, -0.60F, 0, -2.85F, 0, 0.40F, -2.85F, 0, -0.40F, -0.10F, 0.25F, 0.10F, -0.25F},
            {53, 12.4F, 0, -0.34F, -0.65F, 0, -2.95F, 0, 0.45F, -2.95F, 0, -0.45F, -0.10F, 0.25F, 0.10F, -0.25F},
            {57, 14, 1.5F, 0.60F, 0.10F, 0, -0.55F, 0.2F, 0.75F, -0.55F, -0.2F, -0.75F, -0.35F, 0.45F, 0.35F, -0.45F},
            {63, 13.7F, 1.3F, 0.50F, 0.05F, 0, -0.45F, 0.2F, 0.85F, -0.45F, -0.2F, -0.85F, -0.35F, 0.42F, 0.35F, -0.42F},
            {74, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0}};

    private static final float[][] Q_CANHAO = {
            {0, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0},
            {9, 12.6F, 1, -0.42F, -0.35F, 0, 0.75F, 0, 0.75F, 0.75F, 0, -0.75F, -0.35F, 0.05F, 0.30F, -0.05F},
            {14, 12.7F, 1.2F, -0.50F, -0.45F, 0, 0.95F, 0, 0.90F, 0.95F, 0, -0.90F, -0.38F, 0.05F, 0.32F, -0.05F},
            {16, 13, -1, 0.55F, 0.05F, 0, 1.25F, 0, 0.70F, 1.25F, 0, -0.70F, -0.55F, 0.08F, 0.55F, -0.08F},
            {27, 12.9F, -0.8F, 0.45F, 0.05F, 0, 1.10F, 0, 0.75F, 1.10F, 0, -0.75F, -0.50F, 0.08F, 0.50F, -0.08F},
            {38, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0}};

    /** Cai: cambaleia para tras, leva a mao ao peito, os joelhos batem no chao e o corpo tomba sobre as maos. */
    private static final float[][] Q_CAIR = {
            {0, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0},
            {6, 12.6F, 1.5F, -0.38F, -0.55F, 0.15F, -0.75F, 0, 0.95F, -0.55F, 0, -1.05F, 0.35F, 0.06F, -0.30F, -0.06F},
            {13, 12.8F, 0, 0.30F, 0.45F, -0.15F, -1.15F, -0.65F, 0, 0.25F, 0, -0.45F, -0.35F, 0.06F, 0.35F, -0.06F},
            {19, 21.6F, 2, 0.02F, 0.15F, 0, -0.95F, -0.55F, 0, 0.10F, 0, -0.25F, 1.50F, 0.08F, 1.50F, -0.08F},
            {22, 20.9F, 2, 0.12F, 0.30F, 0, -0.85F, -0.45F, 0.05F, 0.05F, 0, -0.30F, 1.45F, 0.08F, 1.45F, -0.08F},
            {26, 21.5F, 2, 0.14F, 0.45F, 0.05F, -0.55F, -0.2F, 0.08F, -0.10F, 0, -0.20F, 1.50F, 0.05F, 1.50F, -0.05F},
            {33, 21.5F, 2, 0.74F, 1.10F, 0, -0.22F, 0, 0.16F, -0.32F, 0, -0.14F, 1.50F, 0, 1.50F, 0},
            {38, 21.5F, 2, 0.62F, 0.95F, 0, -0.12F, 0, 0.12F, -0.22F, 0, -0.10F, 1.50F, 0, 1.50F, 0}};

    /** Levanta: o tronco sobe, um pe se firma, empurra o joelho com a mao e fica de pe. */
    private static final float[][] Q_LEVANTAR = {
            {0, 21.5F, 2, 0.62F, 0.95F, 0, -0.12F, 0, 0.12F, -0.22F, 0, -0.10F, 1.50F, 0, 1.50F, 0},
            {9, 21.5F, 2, 0.12F, -0.15F, 0, 0.05F, 0, 0.25F, 0.05F, 0, -0.25F, 1.50F, 0, 1.50F, 0},
            {17, 15.4F, 1, 0.45F, 0.10F, 0, -0.75F, -0.10F, 0, 0.35F, 0, -0.30F, -0.76F, 0.05F, 0.92F, 0},
            {22, 14.6F, 0.6F, 0.40F, 0.15F, 0, -0.70F, -0.10F, 0, 0.30F, 0, -0.30F, -0.62F, 0.05F, 0.70F, 0},
            {29, 12.1F, 0, -0.14F, -0.30F, 0, 0.30F, 0, 0.45F, 0.30F, 0, -0.45F, 0.05F, 0.05F, -0.05F, -0.05F},
            {36, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0}};
    static final int CAIR = 38, LEVANTAR = 36;

    /** As asas: ele se dobra abracando o peito, um joelho cede, convulsiona, e o corpo se arqueia quando elas rompem (62). */
    private static final float[][] Q_MUTA_RAPINA = {
            {0, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0},
            {10, 12.7F, 1.5F, 0.42F, 0.45F, 0.1F, -0.95F, -0.75F, 0, -0.95F, 0.75F, 0, -0.32F, 0.08F, 0.30F, -0.08F},
            {24, 14.6F, 1.5F, 0.62F, 0.70F, -0.1F, -1.05F, -0.85F, 0, -1.05F, 0.85F, 0, -0.72F, 0.08F, 0.72F, -0.05F},
            {40, 15.0F, 1.6F, 0.78F, 0.35F, 0.25F, -0.35F, -0.2F, 0.45F, -1.05F, 0.75F, 0, -0.78F, 0.08F, 0.76F, -0.05F},
            {58, 15.4F, 1.8F, 0.98F, 0.85F, 0, -0.85F, -0.55F, 0.1F, -0.85F, 0.55F, -0.1F, -0.86F, 0.10F, 0.80F, -0.06F},
            {63, 13.0F, 0, -0.45F, -0.85F, 0, 0.95F, 0.2F, 1.10F, 0.95F, -0.2F, -1.10F, -0.30F, 0.16F, 0.32F, -0.16F},
            {80, 12.6F, 0.4F, -0.30F, -0.60F, 0, 0.55F, 0.1F, 0.85F, 0.55F, -0.1F, -0.85F, -0.20F, 0.14F, 0.22F, -0.14F},
            {90, 12.2F, 0, 0.12F, 0.15F, 0, 0.10F, 0, 0.30F, 0.10F, 0, -0.30F, -0.06F, 0.08F, 0.06F, -0.08F},
            {100, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0}};

    /** Garras e mandibula: agarra o rosto, a cabeca se debate, e no fim (62) ele se abre inteiro, de garras para fora. */
    private static final float[][] Q_MUTA_CARNICEIRO = {
            {0, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0},
            {8, 12.4F, 0.5F, 0.25F, 0.40F, 0.2F, -0.70F, -0.35F, 0.1F, -0.70F, 0.35F, -0.1F, -0.22F, 0.08F, 0.22F, -0.08F},
            {20, 13.2F, 1.4F, 0.48F, 0.65F, -0.25F, -2.05F, -0.55F, 0, -2.05F, 0.55F, 0, -0.45F, 0.12F, 0.45F, -0.12F},
            {34, 13.4F, 1.4F, 0.35F, 0.15F, 0.45F, -2.20F, -0.50F, 0, -2.10F, 0.60F, 0, -0.48F, 0.12F, 0.48F, -0.12F},
            {46, 13.6F, 1.5F, 0.55F, 0.70F, -0.45F, -2.10F, -0.60F, 0, -2.25F, 0.50F, 0, -0.50F, 0.12F, 0.50F, -0.12F},
            {58, 14.2F, 1.8F, 0.80F, 0.95F, 0, -1.30F, -0.60F, 0, -1.30F, 0.60F, 0, -0.60F, 0.16F, 0.60F, -0.16F},
            {63, 12.8F, 0, -0.35F, -0.80F, 0, -0.35F, 0.45F, 1.25F, -0.35F, -0.45F, -1.25F, -0.28F, 0.22F, 0.28F, -0.22F},
            {76, 12.7F, 0.2F, -0.22F, -0.55F, 0, -0.45F, 0.35F, 1.05F, -0.45F, -0.35F, -1.05F, -0.24F, 0.20F, 0.24F, -0.20F},
            {88, 12.7F, 1, 0.32F, 0.35F, 0, -0.65F, -0.1F, 0.30F, -0.65F, 0.1F, -0.30F, -0.25F, 0.12F, 0.25F, -0.12F},
            {100, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0}};

    /**
     * A garra do Carniceiro (refeita em 31/12): torce o corpo para tras com a mao la em cima, avanca e rasga de cima para
     * baixo atravessando a frente (o golpe pega no tick 8), segura um instante e puxa a mao de volta. A ultima coluna e o
     * giro do tronco. A outra mao usa o mesmo golpe espelhado.
     */
    private static final float[][] Q_PERFURAR = {
            {0, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0, 0},
            {3, 12.6F, 0.8F, 0.12F, 0, 0, -1.10F, 0.25F, 0.60F, -0.55F, 0.10F, -0.20F, -0.20F, 0.06F, 0.22F, -0.06F, 0.38F},
            {6, 13.0F, 1.4F, -0.16F, 0, 0, -2.60F, 0.30F, 0.62F, -1.05F, 0.40F, -0.15F, -0.36F, 0.10F, 0.44F, -0.10F, 0.74F},
            {8, 13.1F, -1.8F, 0.46F, 0, 0, -1.45F, -0.50F, -0.10F, 0.60F, 0, -0.45F, 0.46F, 0.10F, -0.44F, -0.10F, -0.55F},
            {10, 13.3F, -2.0F, 0.60F, 0, 0, -0.50F, -0.85F, -0.32F, 0.85F, 0, -0.60F, 0.48F, 0.10F, -0.46F, -0.10F, -0.88F},
            {13, 13.3F, -1.8F, 0.56F, 0, 0, -0.62F, -0.80F, -0.28F, 0.78F, 0, -0.55F, 0.46F, 0.10F, -0.44F, -0.10F, -0.82F},
            {17, 12.7F, -0.6F, 0.26F, 0, 0, -0.95F, -0.10F, 0.45F, 0.20F, 0, -0.28F, 0.22F, 0.06F, -0.22F, -0.06F, -0.18F},
            {27, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0, 0}};

    private static float[][] espelho(float[][] q) {
        float[][] r = new float[q.length][];
        for (int i = 0; i < q.length; i++) {
            float[] a = q[i];
            r[i] = new float[] {a[0], a[1], a[2], a[3], a[4], -a[5], a[9], -a[10], -a[11], a[6], -a[7], -a[8], a[14], -a[15], a[12], -a[13], -a[16]};
        }
        return r;
    }

    private static final float[][] Q_MORDER = {
            {0, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0},
            {6, 12.2F, 1, -0.28F, -0.35F, 0, -1.10F, 0.55F, 0.45F, -1.10F, -0.55F, -0.45F, 0, 0, 0, 0},
            {10, 12.6F, -1.5F, 0.55F, 0.10F, 0, -1.45F, -0.30F, 0, -1.45F, 0.30F, 0, 0, 0, 0, 0},
            {13, 12.6F, -1.5F, 0.58F, 0.05F, 0.3F, -1.45F, -0.35F, 0, -1.45F, 0.35F, 0, 0, 0, 0, 0},
            {16, 12.6F, -1.5F, 0.55F, 0.05F, -0.3F, -1.45F, -0.35F, 0, -1.45F, 0.35F, 0, 0, 0, 0, 0},
            {26, 12, 0, 0, 0, 0, 0, 0, 0.05F, 0, 0, -0.05F, 0, 0, 0, 0}};

    private static final float[][][] TODOS = {Q_ARENA, Q_CANHAO, Q_MUTA_RAPINA, Q_MUTA_CARNICEIRO, Q_PERFURAR, Q_MORDER, espelho(Q_PERFURAR)};

    private Gestos() {}

    static void receber(int id, int qual) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null ? null : mc.level.getEntity(id);
        if (e != null && qual >= 0 && qual < TODOS.length) {
            TOCANDO.put(id, new int[] {qual, e.tickCount});
            if (e == mc.player && (qual == PERFURAR || qual == PERFURAR_E || qual == MORDER) && mc.options.getCameraType().isFirstPerson()) {
                // na propria tela o braco golpeia (o resto do corpo so os outros veem)
                mc.player.swinging = true;
                mc.player.swingTime = -1;
                mc.player.swingingArm = net.minecraft.world.InteractionHand.MAIN_HAND;
            }
        }
    }

    @SubscribeEvent
    public static void saiu(ClientPlayerNetworkEvent.LoggingOut evento) {
        TOCANDO.clear();
    }

    private static int dura(int qual) {
        float[][] q = TODOS[qual];
        return (int) q[q.length - 1][0];
    }

    /** Ha quantos ticks este gesto toca neste jogador; -1 se nao toca. */
    static float tempo(Player p, int qual, float parcial) {
        int[] g = TOCANDO.get(p.getId());
        float t = g == null || g[0] != qual ? -1.0F : p.tickCount - g[1] + parcial;
        return t > dura(qual) ? -1.0F : t;
    }

    /** O voo estavel do Rapina: no ar, sem planar. */
    static boolean pairando(Player p) {
        return Formas.forma(p) == Formas.RAPINA && Formas.modo(p) == 0 && Formas.voa(p) && !p.isFallFlying() && !p.onGround()
                && !p.isPassenger() && !p.isInWater();
    }

    /** Alguma destas animacoes esta mexendo neste jogador? */
    public static boolean mexendo(Player p) {
        if (agarrado(p) != null || QuedaCliente.ativa(p)) {
            return true;
        }
        if (br.csmp.core.pureza.PuroCliente.agindo(p)) {
            return true;
        }
        if (p.getVehicle() instanceof GarraEntity || pairando(p)) {
            return true;
        }
        int[] g = TOCANDO.get(p.getId());
        if (g == null) {
            return false;
        }
        int t = p.tickCount - g[1];
        if (t < 0 || t > dura(g[0])) {
            TOCANDO.remove(p.getId());
            return false;
        }
        return true;
    }

    private static TentaculoEntity agarrado(LivingEntity p) {
        return p.getVehicle() instanceof TentaculoEntity t ? t : null;
    }

    /** Poe a pose do momento por cima da que o jogo montou. */
    public static void posar(HumanoidModel<?> m, LivingEntity quem, float idade) {
        if (!(quem instanceof Player p)) {
            return;
        }
        TentaculoEntity t = agarrado(p);
        if (t != null) {
            esmagado(m, p, t, idade);
            return;
        }
        if (p.getVehicle() instanceof GarraEntity) {
            levado(m, p, idade);
            return;
        }
        if (QuedaCliente.ativa(p)) {
            QuedaCliente.posar(m, p, idade);
            return;
        }
        if (br.csmp.core.pureza.PuroCliente.posar(m, p, idade)) {
            return;
        }
        int[] g = TOCANDO.get(p.getId());
        if (pairando(p)) {
            pairar(m, p, idade);
        }
        if (g != null && idade - g[1] <= dura(g[0])) {
            float tempo = Math.max(0.0F, idade - g[1]);
            float[][] q = TODOS[g[0]];
            float[] v = quadro(q, tempo);
            float peso = peso(tempo, dura(g[0]), g[0] == PERFURAR || g[0] == PERFURAR_E ? 2.0F : 4.0F, 8.0F);
            // o esforco: os bracos tremem enquanto a arena sobe e enquanto o canhao carrega
            boolean muta = g[0] == MUTA_RAPINA || g[0] == MUTA_CARNICEIRO, rasga = g[0] == PERFURAR || g[0] == PERFURAR_E, golpe = rasga || g[0] == MORDER;
            float treme = muta ? (tempo < 63 ? 1.6F * tempo / 63.0F : Math.max(0.0F, 1.0F - (tempo - 63) / 20.0F))
                    : golpe ? 0.0F : g[0] == ARENA ? (tempo > 14 && tempo < 55 ? (tempo - 14) / 41.0F : 0.0F)
                    : tempo < 15 ? tempo / 15.0F : tempo < 28 ? 0.8F : 0.0F;
            float s = Mth.sin(tempo * 2.7F) * 0.07F * treme;
            v[6] += s;
            v[9] -= s;
            v[8] += s * 0.6F;
            v[11] += s * 0.6F;
            if (muta) {
                v[3] += s * 0.7F;
                v[5] += Mth.sin(tempo * 1.9F) * 0.10F * treme;
            }
            // no canhao e nos golpes a cabeca continua apontando para onde ele mira
            boolean mirado = g[0] == CANHAO || golpe;
            float mira = mirado ? m.head.xRot : 0.0F;
            v[4] += mira;
            v[5] += mirado ? m.head.yRot : 0.0F;
            if (golpe) {
                // andando, as pernas seguem andando; parado, ele avanca a perna no golpe
                float anda = rasga ? Mth.clamp(p.walkAnimation.speed() * 3.0F, 0.0F, 1.0F) : 1.0F;
                v[12] = Mth.lerp(anda, v[12], m.rightLeg.xRot);
                v[13] = Mth.lerp(anda, v[13], m.rightLeg.zRot);
                v[14] = Mth.lerp(anda, v[14], m.leftLeg.xRot);
                v[15] = Mth.lerp(anda, v[15], m.leftLeg.zRot);
                if (rasga) {
                    v[1] = Mth.lerp(anda, v[1], 12.0F + (v[1] - 12.0F) * 0.2F);
                }
            }
            por(m, v, peso);
        }
    }

    /** Parado no ar: o corpo sobe e desce com a batida das asas, inclina para onde vai, e as pernas ficam para tras. */
    private static void pairar(HumanoidModel<?> m, Player p, float idade) {
        double vx = p.getX() - p.xo, vz = p.getZ() - p.zo;
        float corpo = p.yBodyRot * Mth.DEG_TO_RAD;
        float frente = Mth.clamp((float) (-Mth.sin(corpo) * vx + Mth.cos(corpo) * vz) * 1.6F, -0.35F, 0.75F);
        float bate = FormaCamada.batida(idade);
        boolean leva = GarraEntity.levando(p);
        float[] v = EM_PE[0].clone();
        v[1] = 12.0F + 0.9F * bate;
        v[3] = 0.12F + frente;
        v[4] = m.head.xRot;
        v[5] = m.head.yRot;
        v[6] = 0.20F + 0.35F * frente + 0.06F * bate;
        v[8] = 0.30F + 0.10F * bate;
        v[9] = v[6];
        v[11] = -v[8];
        v[12] = leva ? 0.10F + frente * 0.5F : 0.30F + frente * 0.9F + 0.06F * bate;
        v[14] = leva ? v[12] : v[12] + 0.18F;
        v[13] = leva ? 0.22F : 0.06F;
        v[15] = -v[13];
        por(m, v, 1.0F);
    }

    /** Pendurado nas garras do Rapina: puxa o que o prende e chuta o ar. */
    private static void levado(HumanoidModel<?> m, Player p, float idade) {
        float s1 = Mth.sin(idade * 0.62F), s2 = Mth.sin(idade * 0.62F + 2.3F), s3 = Mth.sin(idade * 0.17F);
        float[] v = EM_PE[0].clone();
        v[3] = 0.10F * s3;
        v[4] = m.head.xRot;
        v[5] = m.head.yRot;
        v[6] = -2.75F + 0.22F * s1;
        v[8] = -0.25F;
        v[9] = -2.75F + 0.22F * s2;
        v[11] = 0.25F;
        v[12] = 0.55F * s1;
        v[13] = 0.08F;
        v[14] = -0.55F * s1;
        v[15] = -0.08F;
        por(m, v, 1.0F);
    }

    public static float peso(float t, float dura, float entra, float sai) {
        return Laco.suave(Math.min(t / entra, (dura - t) / sai));
    }

    static float[] cair(float t) {
        return quadro(Q_CAIR, t);
    }

    static float[] levantar(float t) {
        return quadro(Q_LEVANTAR, t);
    }

    public static float[] quadro(float[][] q, float t) {
        int i = 0;
        while (i < q.length - 1 && q[i + 1][0] <= t) {
            i++;
        }
        if (i == q.length - 1) {
            return q[i].clone();
        }
        float f = Laco.suave((t - q[i][0]) / (q[i + 1][0] - q[i][0]));
        float[] v = new float[q[i].length];
        for (int k = 0; k < v.length; k++) {
            v[k] = Mth.lerp(f, q[i][k], q[i + 1][k]);
        }
        return v;
    }

    /** Preso no laco: empurra o tentaculo, chuta o ar, a cabeca vai para tras a cada aperto, e vai perdendo a forca. */
    private static void esmagado(HumanoidModel<?> m, Player p, TentaculoEntity t, float idade) {
        float parcial = idade - p.tickCount;
        float tempo = t.tempo + parcial;
        boolean aperta = t.estado() == TentaculoEntity.ESMAGA;
        float a = aperta ? Laco.aperto(tempo) : 0.0F;
        float vida = p.getHealth() / Math.max(1.0F, p.getMaxHealth());
        float forca = p.isDeadOrDying() ? 0.0F : Mth.clamp((vida - 0.08F) / 0.45F, 0.12F, 1.0F);
        float s1 = Mth.sin(idade * 0.75F), s2 = Mth.sin(idade * 0.75F + 2.1F), s3 = Mth.sin(idade * 0.41F);
        float mole = 1.0F - forca;
        float[] v = EM_PE[0].clone();
        v[1] = 12.0F;
        v[3] = -0.10F * forca + 0.18F * mole - 0.16F * a;
        v[4] = -0.15F * forca + 0.75F * mole - 0.75F * a * (0.4F + 0.6F * forca) + 0.10F * s3 * forca;
        v[5] = 0.35F * s3 * forca;
        // as maos empurram o laco na altura da cintura, uma de cada vez
        v[6] = (-0.75F - 0.35F * s1) * forca - 0.10F * mole - 0.5F * a * forca;
        v[7] = -0.25F * forca;
        v[8] = 0.45F * forca + 0.10F * mole + 0.35F * a;
        v[9] = (-0.75F - 0.35F * s2) * forca - 0.10F * mole - 0.5F * a * forca;
        v[10] = 0.25F * forca;
        v[11] = -0.45F * forca - 0.10F * mole - 0.35F * a;
        v[12] = 0.65F * s1 * forca + 0.08F * mole + 0.25F * a;
        v[13] = 0.10F;
        v[14] = -0.65F * s1 * forca + 0.02F + 0.25F * a;
        v[15] = -0.10F;
        por(m, v, 1.0F);
    }

    public static void por(HumanoidModel<?> m, float[] v, float f) {
        float quadrilY = v[1], quadrilZ = v[2], curva = v[3];
        float cos = Mth.cos(curva), sen = Mth.sin(curva);
        float ombroY = quadrilY - 12.0F * cos, ombroZ = quadrilZ - 12.0F * sen;
        float giro = v.length > 16 ? v[16] : 0.0F, gc = 5.0F * Mth.cos(giro), gs = 5.0F * Mth.sin(giro);
        por(m.body, f, 0.0F, ombroY, ombroZ, curva, giro, 0.0F);
        por(m.head, f, 0.0F, ombroY, ombroZ, v[4], v[5], 0.0F);
        float bracoY = ombroY + 2.0F * cos, bracoZ = ombroZ + 2.0F * sen;
        por(m.rightArm, f, -gc, bracoY, bracoZ + gs, v[6], v[7] + giro * 0.5F, v[8]);
        por(m.leftArm, f, gc, bracoY, bracoZ - gs, v[9], v[10] + giro * 0.5F, v[11]);
        por(m.rightLeg, f, -1.9F, quadrilY, quadrilZ, v[12], 0.0F, v[13]);
        por(m.leftLeg, f, 1.9F, quadrilY, quadrilZ, v[14], 0.0F, v[15]);
        m.hat.copyFrom(m.head);
    }

    private static void por(ModelPart p, float f, float x, float y, float z, float rx, float ry, float rz) {
        p.x = Mth.lerp(f, p.x, x);
        p.y = Mth.lerp(f, p.y, y);
        p.z = Mth.lerp(f, p.z, z);
        p.xRot = Mth.lerp(f, p.xRot, rx);
        p.yRot = Mth.lerp(f, Mth.wrapDegrees(p.yRot * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD, ry);
        p.zRot = Mth.lerp(f, p.zRot, rz);
    }
}
