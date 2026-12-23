package br.csmp.core.compat;

import java.lang.reflect.Method;
import net.minecraft.world.damagesource.DamageSource;

/** O critico do mod Critical Strike (por chance, em qualquer arma) vem marcado no proprio dano. Sem o mod, nunca e critico. */
public final class CriticoRpg {
    private static final Method FOI = achar();

    private CriticoRpg() {}

    private static Method achar() {
        try {
            return Class.forName("net.critical_strike.api.CriticalDamageSource").getMethod("rng_isCritical");
        } catch (ReflectiveOperationException | LinkageError semOMod) {
            return null;
        }
    }

    public static boolean foi(DamageSource dano) {
        try {
            return FOI != null && FOI.getDeclaringClass().isInstance(dano) && (boolean) FOI.invoke(dano);
        } catch (ReflectiveOperationException erro) {
            return false;
        }
    }
}
