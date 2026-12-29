package br.csmp.core.pureza;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * O Puro de nivel 3 ilumina 15 blocos em volta, pelo LambDynamicLights do pack (nada e posto no mundo). Falado por
 * reflexao: sem o mod, ou se ele mudar por dentro, so nao ha luz.
 */
final class PuroLuz {
    private static final int ALCANCE = 15;
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("csmp");
    private static final Map<UUID, Fonte> FONTES = new HashMap<>();
    private static ClientLevel mundo;
    private static boolean desistiu;
    private static Class<?> tipo;
    private static Constructor<?> caixa;
    private static Object gerente;
    private static Method somar;

    private PuroLuz() {}

    /** Lida tambem pelas linhas que montam os chunks: o lugar so muda de uma vez. */
    private static final class Fonte implements InvocationHandler {
        volatile Vec3 onde;
        volatile boolean mudou = true;
        volatile boolean fim;
        long quando;

        @Override
        public Object invoke(Object eu, Method m, Object[] a) throws Throwable {
            switch (m.getName()) {
                case "lightAtPos" -> {
                    BlockPos p = (BlockPos) a[0];
                    Vec3 o = onde;
                    double dx = p.getX() + 0.5D - o.x, dy = p.getY() + 0.5D - o.y, dz = p.getZ() + 0.5D - o.z;
                    // luz cheia perto dele, caindo ate sumir a 15 blocos
                    return Math.max(0.0D, Math.min(15.0D, (ALCANCE + 0.5D - Math.sqrt(dx * dx + dy * dy + dz * dz)) * 1.15D));
                }
                case "getBoundingBox" -> {
                    int x = Mth.floor(onde.x), y = Mth.floor(onde.y), z = Mth.floor(onde.z);
                    return caixa.newInstance(x - ALCANCE, y - ALCANCE, z - ALCANCE, x + ALCANCE + 1, y + ALCANCE + 1, z + ALCANCE + 1);
                }
                case "hasChanged" -> {
                    boolean v = mudou;
                    mudou = false;
                    return v;
                }
                case "isRemoved" -> {
                    return fim;
                }
                case "equals" -> {
                    return eu == a[0];
                }
                case "hashCode" -> {
                    return System.identityHashCode(eu);
                }
                default -> {
                    return m.getName().equals("toString") ? "luz de um Puro" : null;
                }
            }
        }
    }

    private static boolean pronto() {
        if (somar == null && !desistiu) {
            try {
                Class<?> mod = Class.forName("dev.lambdaurora.lambdynlights.LambDynLights");
                tipo = Class.forName("dev.lambdaurora.lambdynlights.api.behavior.DynamicLightBehavior");
                caixa = Class.forName("dev.lambdaurora.lambdynlights.api.behavior.DynamicLightBehavior$BoundingBox")
                        .getConstructor(int.class, int.class, int.class, int.class, int.class, int.class);
                gerente = mod.getMethod("dynamicLightBehaviorManager").invoke(mod.getMethod("get").invoke(null));
                somar = Class.forName("dev.lambdaurora.lambdynlights.api.behavior.DynamicLightBehaviorManager").getMethod("add", tipo);
            } catch (ReflectiveOperationException | LinkageError e) {
                desistiu = true;
                LOG.info("Sem LambDynamicLights: o Puro nao ilumina em volta ({})", e.toString());
            }
        }
        return !desistiu;
    }

    static void tick(ClientLevel m) {
        if (mundo != m) {
            apagar();
            mundo = m;
        }
        long agora = m.getGameTime();
        for (Player p : m.players()) {
            Fonte f = FONTES.get(p.getUUID());
            boolean acende = PuroCliente.nivel(p) >= 3 && !p.isInvisible() && !p.isSpectator() && p.isAlive();
            Vec3 onde = p.position().add(0.0D, 1.0D, 0.0D);
            if (!acende) {
                continue;
            }
            if (f == null) {
                if (!pronto()) {
                    return;
                }
                f = new Fonte();
                f.onde = onde;
                try {
                    somar.invoke(gerente, Proxy.newProxyInstance(tipo.getClassLoader(), new Class<?>[] {tipo}, f));
                } catch (ReflectiveOperationException e) {
                    desistiu = true;
                    LOG.warn("O LambDynamicLights recusou a luz do Puro", e);
                    return;
                }
                FONTES.put(p.getUUID(), f);
            } else if (agora - f.quando >= 5 && f.onde.distanceToSqr(onde) > 0.8D) {
                // cada mudanca remonta os chunks em volta: no maximo quatro por segundo, e so se ele andou
                f.onde = onde;
                f.quando = agora;
                f.mudou = true;
            }
        }
        FONTES.entrySet().removeIf(e -> {
            Player p = m.getPlayerByUUID(e.getKey());
            boolean sai = p == null || PuroCliente.nivel(p) < 3 || p.isInvisible() || p.isSpectator() || !p.isAlive();
            e.getValue().fim |= sai;
            return sai;
        });
    }

    static void apagar() {
        FONTES.values().forEach(f -> f.fim = true);
        FONTES.clear();
        mundo = null;
    }
}
