package br.csmp.core.som;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Uma zona onde uma faixa se ouve: um elipsoide com centro deslocado do bloco e raio proprio em X, Y e Z.
 * Dentro de {@code cheio} (fracao do raio) o volume e cheio; dali ate a borda cai em linha reta ate sumir.
 */
public final class SomZona {
    public static final float DESLOCAMENTO_MAX = 512.0F;
    /** "Ilimitado" na pratica: 30 mil blocos para cada lado. */
    public static final float RAIO_MAX = 30_000.0F;
    public static final float RAIO_MIN = 0.5F;

    public float dx;
    public float dy;
    public float dz;
    public float rx = 16.0F;
    public float ry = 16.0F;
    public float rz = 16.0F;
    /** 0..1 */
    public float cheio = 0.25F;

    public SomZona copia() {
        SomZona z = new SomZona();
        z.dx = dx;
        z.dy = dy;
        z.dz = dz;
        z.rx = rx;
        z.ry = ry;
        z.rz = rz;
        z.cheio = cheio;
        return z;
    }

    public SomZona limitar() {
        dx = limpo(dx, -DESLOCAMENTO_MAX, DESLOCAMENTO_MAX, 0.0F);
        dy = limpo(dy, -DESLOCAMENTO_MAX, DESLOCAMENTO_MAX, 0.0F);
        dz = limpo(dz, -DESLOCAMENTO_MAX, DESLOCAMENTO_MAX, 0.0F);
        rx = limpo(rx, RAIO_MIN, RAIO_MAX, 16.0F);
        ry = limpo(ry, RAIO_MIN, RAIO_MAX, 16.0F);
        rz = limpo(rz, RAIO_MIN, RAIO_MAX, 16.0F);
        cheio = limpo(cheio, 0.0F, 1.0F, 0.25F);
        return this;
    }

    static float limpo(float v, float min, float max, float padrao) {
        return Float.isFinite(v) ? Mth.clamp(v, min, max) : padrao;
    }

    /** Maior distancia do bloco em que esta zona ainda tem som. */
    public float alcance() {
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + Math.max(rx, Math.max(ry, rz));
    }

    public Vec3 centro(Vec3 bloco) {
        return bloco.add(dx, dy, dz);
    }

    /** Distancia "normalizada": 0 no centro, 1 na borda do elipsoide. */
    public double distancia(Vec3 centro, Vec3 ouvido) {
        double x = (ouvido.x - centro.x) / rx;
        double y = (ouvido.y - centro.y) / ry;
        double z = (ouvido.z - centro.z) / rz;
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** Fator 0..1 desta zona para quem esta em {@code ouvido}. */
    public float fator(Vec3 centro, Vec3 ouvido) {
        return fatorDaDistancia(distancia(centro, ouvido));
    }

    public float fatorDaDistancia(double d) {
        if (d >= 1.0D) {
            return 0.0F;
        }
        if (d <= cheio) {
            return 1.0F;
        }
        return (float) ((1.0D - d) / Math.max(0.0001D, 1.0D - cheio));
    }

    /** Fracao do raio (0..1) em que o volume vale {@code fracao} (1 = cheio, 0 = some). */
    public float escalaDoVolume(float fracao) {
        return cheio + (1.0F - fracao) * (1.0F - cheio);
    }

    CompoundTag salvar() {
        CompoundTag t = new CompoundTag();
        t.putFloat("dx", dx);
        t.putFloat("dy", dy);
        t.putFloat("dz", dz);
        t.putFloat("rx", rx);
        t.putFloat("ry", ry);
        t.putFloat("rz", rz);
        t.putFloat("cheio", cheio);
        return t;
    }

    static SomZona ler(CompoundTag t) {
        SomZona z = new SomZona();
        z.dx = t.getFloat("dx");
        z.dy = t.getFloat("dy");
        z.dz = t.getFloat("dz");
        z.rx = t.contains("rx") ? t.getFloat("rx") : 16.0F;
        z.ry = t.contains("ry") ? t.getFloat("ry") : 16.0F;
        z.rz = t.contains("rz") ? t.getFloat("rz") : 16.0F;
        z.cheio = t.contains("cheio") ? t.getFloat("cheio") : 0.25F;
        return z.limitar();
    }

    void escrever(FriendlyByteBuf b) {
        b.writeFloat(dx);
        b.writeFloat(dy);
        b.writeFloat(dz);
        b.writeFloat(rx);
        b.writeFloat(ry);
        b.writeFloat(rz);
        b.writeFloat(cheio);
    }

    static SomZona ler(FriendlyByteBuf b) {
        SomZona z = new SomZona();
        z.dx = b.readFloat();
        z.dy = b.readFloat();
        z.dz = b.readFloat();
        z.rx = b.readFloat();
        z.ry = b.readFloat();
        z.rz = b.readFloat();
        z.cheio = b.readFloat();
        return z.limitar();
    }
}
