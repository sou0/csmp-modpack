package br.csmp.core.mixin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tremor no Youer: o ticket de regiao do mod nao deixa os chunks do slot do Hollow em FULL, e a viagem desistia
 * ("copying did not load"). Aqui, ao esperar o slot, os chunks da area dele tambem sao marcados como forcados
 * (o forceload a mao carrega na hora no Youer); soltamos quando o mod solta o ticket.
 * Tudo por reflexao, porque o mod nao esta no classpath de compilacao.
 */
@Pseudo
@Mixin(targets = "tremor.hollow.HollowManager$State", remap = false)
public abstract class TremorForcaChunksMixin {
    private static final Map<Object, int[]> csmp$forcados = new WeakHashMap<>();

    @Inject(method = "slotReady", at = @At("HEAD"), require = 0)
    private void csmp$forcaChunks(@Coerce Object evento, CallbackInfoReturnable<Boolean> ci) {
        try {
            synchronized (csmp$forcados) {
                if (csmp$forcados.containsKey(evento)) return;
            }
            ServerLevel hollow = csmp$hollow();
            int[] c = csmp$area(evento, hollow);
            for (int x = c[0]; x <= c[2]; x++) for (int z = c[1]; z <= c[3]; z++) hollow.setChunkForced(x, z, true);
            synchronized (csmp$forcados) {
                csmp$forcados.put(evento, c);
            }
        } catch (Throwable t) {
            // nunca derruba o mod por causa disto
        }
    }

    @Inject(method = "releaseTicket", at = @At("HEAD"), require = 0)
    private void csmp$soltaChunks(@Coerce Object evento, CallbackInfo ci) {
        try {
            int[] c;
            synchronized (csmp$forcados) {
                c = csmp$forcados.remove(evento);
            }
            if (c == null) return;
            ServerLevel hollow = csmp$hollow();
            for (int x = c[0]; x <= c[2]; x++) for (int z = c[1]; z <= c[3]; z++) hollow.setChunkForced(x, z, false);
        } catch (Throwable t) {
        }
    }

    private ServerLevel csmp$hollow() throws Exception {
        Field f = ((Object) this).getClass().getDeclaredField("hollow");
        f.setAccessible(true);
        return (ServerLevel) f.get(this);
    }

    private int[] csmp$area(Object evento, ServerLevel hollow) throws Exception {
        Method m = ((Object) this).getClass().getDeclaredMethod("slotArea", evento.getClass());
        m.setAccessible(true);
        Object box = m.invoke(this, evento);
        int minX = csmp$int(box, "minX"), minZ = csmp$int(box, "minZ"), maxX = csmp$int(box, "maxX"), maxZ = csmp$int(box, "maxZ");
        return new int[] {minX >> 4, minZ >> 4, maxX >> 4, maxZ >> 4};
    }

    private static int csmp$int(Object box, String nome) throws Exception {
        Method m = box.getClass().getDeclaredMethod(nome);
        m.setAccessible(true);
        return (Integer) m.invoke(box);
    }
}
