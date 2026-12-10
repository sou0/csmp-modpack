package br.csmp.core.som;

import br.csmp.core.CsmpRegistro;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/**
 * Emissor de Som andando junto com o mundo:
 * <ul>
 *   <li><b>Sable</b> (naves, fisica): o bloco fica numa "sub-level" com coordenadas proprias; a API publica do Sable
 *       ({@code SableCompanion.projectOutOfSubLevel}) devolve onde ele esta de verdade no mundo.</li>
 *   <li><b>Create</b> (elevadores, contraptions): registra um comportamento de movimento para o bloco, que a cada
 *       tick conta onde ele esta.</li>
 * </ul>
 * Tudo por reflexao: o csmp-core nao depende desses mods para compilar nem para abrir sem eles.
 */
public final class SomCompat {
    private SomCompat() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    // ---- Sable ----

    private static boolean sableTentado;
    private static Object sable;
    private static Method projetar;

    /** Posicao real no mundo (fora de uma nave do Sable); sem Sable, a propria posicao. */
    public static Vec3 projetar(Level mundo, Vec3 pos) {
        if (!sableTentado) {
            sableTentado = true;
            if (ModList.get().isLoaded("sable")) {
                try {
                    Class<?> c = Class.forName("dev.ryanhcode.sable.companion.SableCompanion");
                    sable = c.getField("INSTANCE").get(null);
                    projetar = c.getMethod("projectOutOfSubLevel", Level.class, Vec3.class);
                } catch (ReflectiveOperationException | LinkageError e) {
                    LOG.warn("[CSMP] Sable presente, mas nao achei a API de posicao; o Emissor de Som nao acompanha naves", e);
                }
            }
        }
        if (projetar == null || mundo == null) {
            return pos;
        }
        try {
            Object r = projetar.invoke(sable, mundo, pos);
            return r instanceof Vec3 v ? v : pos;
        } catch (ReflectiveOperationException | RuntimeException e) {
            projetar = null;
            LOG.warn("[CSMP] A API de posicao do Sable falhou; o Emissor de Som para de acompanhar naves", e);
            return pos;
        }
    }

    // ---- Create ----

    private static Field fPosicao;
    private static Field fMundo;
    private static Field fDados;
    private static Field fEstado;

    /** Chamado no setup comum: ensina o Create a carregar o Emissor e contar onde ele esta. */
    public static void registrarCreate() {
        if (!ModList.get().isLoaded("create")) {
            return;
        }
        try {
            Class<?> comportamento = Class.forName("com.simibubi.create.api.behaviour.movement.MovementBehaviour");
            Class<?> contexto = Class.forName("com.simibubi.create.content.contraptions.behaviour.MovementContext");
            fPosicao = contexto.getField("position");
            fMundo = contexto.getField("world");
            fDados = contexto.getField("blockEntityData");
            fEstado = contexto.getField("state");
            InvocationHandler manipulador = (proxy, metodo, args) -> {
                switch (metodo.getName()) {
                    case "tick":
                        andou(args[0]);
                        return null;
                    case "mustTickWhileDisabled":
                        return true;
                    case "hashCode":
                        return System.identityHashCode(proxy);
                    case "equals":
                        return proxy == args[0];
                    case "toString":
                        return "CSMP Emissor de Som (movimento)";
                    default:
                        return metodo.isDefault() ? InvocationHandler.invokeDefault(proxy, metodo, args) : null;
                }
            };
            Object instancia = Proxy.newProxyInstance(comportamento.getClassLoader(), new Class<?>[] {comportamento}, manipulador);
            Object registro = comportamento.getField("REGISTRY").get(null);
            Class<?> simples = Class.forName("com.simibubi.create.api.registry.SimpleRegistry");
            simples.getMethod("register", Object.class, Object.class).invoke(registro, CsmpRegistro.EMISSOR_SOM.get(), instancia);
            registrarNecessario();
            LOG.info("[CSMP] Emissor de Som registrado no Create (acompanha elevadores e contraptions)");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            LOG.warn("[CSMP] Nao consegui registrar o Emissor de Som no Create; ele toca, mas nao acompanha contraptions", e);
        }
    }

    /**
     * O Create so leva um bloco "se mover for necessario", e para ele nao e quando o bloco nao tem colisao (como o
     * Emissor de Som): o contraption passava e deixava o emissor para tras. Esta regra diz que o emissor sempre vai junto.
     */
    private static void registrarNecessario() throws ReflectiveOperationException {
        Class<?> checks = Class.forName("com.simibubi.create.api.contraption.BlockMovementChecks");
        Class<?> verificacao = Class.forName("com.simibubi.create.api.contraption.BlockMovementChecks$MovementNecessaryCheck");
        Class<?> resultado = Class.forName("com.simibubi.create.api.contraption.BlockMovementChecks$CheckResult");
        Object sucesso = resultado.getField("SUCCESS").get(null);
        Object passa = resultado.getField("PASS").get(null);
        Object regra = Proxy.newProxyInstance(verificacao.getClassLoader(), new Class<?>[] {verificacao}, (proxy, metodo, args) -> {
            if (metodo.getName().equals("isMovementNecessary")) {
                return args[0] instanceof BlockState estado && estado.is(CsmpRegistro.EMISSOR_SOM.get()) ? sucesso : passa;
            }
            if (metodo.getName().equals("hashCode")) {
                return System.identityHashCode(proxy);
            }
            if (metodo.getName().equals("equals")) {
                return proxy == args[0];
            }
            return null;
        });
        checks.getMethod("registerMovementNecessaryCheck", verificacao).invoke(null, regra);
    }

    private static boolean avisouErroCreate;

    private static void andou(Object contexto) {
        try {
            Vec3 pos = (Vec3) fPosicao.get(contexto);
            Level mundo = (Level) fMundo.get(contexto);
            CompoundTag dados = (CompoundTag) fDados.get(contexto);
            if (pos == null || mundo == null || dados == null || !dados.hasUUID("emissor")) {
                return;
            }
            UUID id = dados.getUUID("emissor");
            if (mundo.isClientSide) {
                ClientSom.andouAqui(id, SomCompat.projetar(mundo, pos));
            } else if (mundo instanceof ServerLevel servidor) {
                ServerSom.andou(servidor, id, dados, (BlockState) fEstado.get(contexto), pos);
            }
        } catch (IllegalAccessException | RuntimeException e) {
            // nunca derruba o contraption por causa do som (so avisa uma vez no log)
            if (!avisouErroCreate) {
                avisouErroCreate = true;
                LOG.warn("[CSMP] Erro ao acompanhar o Emissor de Som no Create", e);
            }
        }
    }
}
