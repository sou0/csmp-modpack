package br.csmp.core.arauto;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * O tentaculo enrolado em alguem (pedido do lider, 27/12): os angulos de cada osso ao agarrar, erguer e apertar, e onde
 * fica o meio do laco. O modelo e o servidor usam a mesma conta, entao a pessoa sempre esta dentro do laco desenhado.
 */
final class Laco {
    /** Os ossos do modelo, da base para a ponta; [rx, rz] de cada um. */
    static final String[] OSSOS = {"base", "bone2", "bone", "bone3", "bone4", "bone5", "bone6"};
    private static final float[] TAMANHO = {0, 29, 17, 20, 17, 14, 7, 9};
    /** Ticks: fechar o laco no chao e depois erguer. */
    static final int FECHA = 7, ERGUE = 22;
    private static final float[][] ABERTO = {{0.9F, 0}, {0.45F, 0}, {0.25F, -0.35F}, {-0.05F, -0.45F}, {0, 0.35F}, {0, 0.3F}, {0, 0.2F}};
    private static final float[][] BAIXO = {{0.9F, 0}, {0.45F, 0}, {0.25F, -0.35F}, {-0.05F, -0.45F}, {0, 1.15F}, {0, 1.2F}, {0, 1.2F}};
    private static final float[][] ALTO = {{0.35F, 0}, {0.4F, 0}, {0.4F, -0.35F}, {0.42F, -0.45F}, {0, 1.15F}, {0, 1.2F}, {0, 1.2F}};

    private Laco() {}

    /** O aperto agora: 0 frouxo, 1 no auge. Um a cada {@link TentaculoEntity#APERTO} ticks, no tick em que doi. */
    static float aperto(float tempo) {
        float f = (tempo % TentaculoEntity.APERTO) / TentaculoEntity.APERTO;
        return f > 0.7F ? Mth.sin((f - 0.7F) / 0.3F * Mth.HALF_PI) : f < 0.35F ? Mth.cos(f / 0.35F * Mth.HALF_PI) : 0.0F;
    }

    static float[][] angulos(boolean esmagando, float tempo, boolean baixo) {
        float[][] alto = baixo ? BAIXO : ALTO;
        float[][] r;
        if (esmagando) {
            r = mistura(alto, alto, 0.0F);
            float a = aperto(tempo);
            for (int i = 4; i < 7; i++) {
                r[i][1] += 0.16F * a;
            }
            // balanca a pessoa no ar
            r[0][1] += 0.07F * Mth.sin(tempo * 0.13F);
            r[1][0] += 0.05F * Mth.sin(tempo * 0.21F) + 0.05F * a;
            return r;
        }
        if (tempo < FECHA) {
            return mistura(ABERTO, BAIXO, suave(tempo / FECHA));
        }
        return mistura(BAIXO, alto, suave((tempo - FECHA) / (ERGUE - FECHA)));
    }

    private static float[][] mistura(float[][] a, float[][] b, float f) {
        float[][] r = new float[7][2];
        for (int i = 0; i < 7; i++) {
            r[i][0] = Mth.lerp(f, a[i][0], b[i][0]);
            r[i][1] = Mth.lerp(f, a[i][1], b[i][1]);
        }
        return r;
    }

    static float suave(float f) {
        f = Mth.clamp(f, 0.0F, 1.0F);
        return f * f * (3.0F - 2.0F * f);
    }

    /** O meio do laco, em blocos, visto do pe do tentaculo: x para o lado esquerdo dele, y para cima, z para a frente. */
    static Vec3 meio(float[][] angulos) {
        Matrix3f giro = new Matrix3f();
        Vector3f p = new Vector3f();
        Vector3f soma = new Vector3f();
        for (int i = 0; i < 8; i++) {
            p.add(giro.transform(new Vector3f(0.0F, -TAMANHO[i], 0.0F)));
            if (i < 7) {
                giro.rotateZ(angulos[i][1]).rotateX(angulos[i][0]);
            }
            if (i >= 3) {
                soma.add(p);
            }
        }
        soma.div(5.0F * 16.0F);
        return new Vec3(soma.x, -soma.y, -soma.z);
    }
}
