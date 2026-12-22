package br.csmp.core.paz;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Efeitos da Paz (cliente). O lugar e todo fechado, entao nao ha ceu para desenhar. A luz segue o clima
 * (/csmp paz clima): sombria = luz das velas mais quente e mais fraca, cantos no escuro; clara = um piso de
 * claridade em tudo, como uma sala com as cortinas abertas.
 */
public class PazEfeitos extends DimensionSpecialEffects {

    public PazEfeitos() {
        super(Float.NaN, false, SkyType.NONE, false, false);
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 cor, float brilho) {
        return cor;
    }

    @Override
    public boolean isFoggyAt(int x, int z) {
        return false;
    }

    @Override
    public boolean renderSky(ClientLevel nivel, int ticks, float parcial, Matrix4f modelo, Camera camera,
                             Matrix4f projecao, boolean nevoa, Runnable preparar) {
        return true;
    }

    @Override
    public void adjustLightmapColors(ClientLevel nivel, float parcial, float escurecer, float tremor, float luzDoCeu,
                                     int x, int y, Vector3f cores) {
        float t = ClientPaz.claridade();
        float forca = 0.78F + 0.22F * t;
        cores.set(cores.x() * forca, cores.y() * forca * (0.93F + 0.07F * t), cores.z() * forca * (0.80F + 0.20F * t));
        float piso = 0.02F + 0.30F * t;
        cores.set(Math.max(cores.x(), piso), Math.max(cores.y(), piso * 0.92F), Math.max(cores.z(), piso * 0.80F));
    }
}
