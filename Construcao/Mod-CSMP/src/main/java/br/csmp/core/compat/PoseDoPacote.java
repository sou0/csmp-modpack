package br.csmp.core.compat;

import br.csmp.core.sculk.EstatuaCliente;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import traben.entity_model_features.EMFAnimationApi;
import traben.entity_model_features.models.parts.EMFModelPartRoot;

/**
 * A estatua de sculk endurece na pose que o resource pack de animacoes (Fresh Animations, pelo EMF) estava mostrando, e
 * nao na pose comum do jogo. A animacao do pacote continua rodando; depois dela, cada parte ja tomada pelo sculk volta
 * para o ponto guardado no instante em que travou. A cabeca so guarda o lugar: ela continua virando.
 * Quem so viu a pessoa ja como estatua nao tem o instante: guarda a pose que o pacote faz para aquele passo parado.
 */
final class PoseDoPacote extends EMFAnimationApi.EMFAnimationHook {
    /** Tempo para a animacao do pacote assentar quando nao vi a pessoa endurecer. */
    private static final long ASSENTA = 1200L;

    private static final class Guardada {
        final Map<String, float[]> ultima = new HashMap<>();
        final Map<String, float[]> presa = new HashMap<>();
        int etapa = -1;
        long desde, visto;
    }

    private final Map<UUID, Map<EMFModelPartRoot, Guardada>> todas = new HashMap<>();

    static void registrar() throws Exception {
        EMFAnimationApi.registerAnimationHook(new PoseDoPacote());
    }

    /** Em que etapa esta parte trava: 1 pernas, 2 bracos e tronco, 3 cabeca. */
    private static int etapaDe(String parte) {
        String n = parte.toLowerCase(java.util.Locale.ROOT);
        if (n.contains("head") || n.contains("hat") || n.contains("ear")) return 3;
        return n.contains("leg") || n.contains("pants") || n.equals("root") ? 1 : 2;
    }

    @Override
    public void onAnimationEnd(EMFAnimationApi.EMFAnimationHook.AnimationContext c, boolean cancelada) {
        if (c.activeState() == null) return;
        UUID id = c.activeState().uuid();
        if (id == null || !EstatuaCliente.coberto(id)) {
            if (id != null && !todas.isEmpty()) todas.remove(id);
            return;
        }
        EMFModelPartRoot raiz = c.animatingModelRoot();
        Guardada g = todas.computeIfAbsent(id, k -> new WeakHashMap<>()).computeIfAbsent(raiz, k -> new Guardada());
        int etapa = EstatuaCliente.etapa(id);
        long agora = System.currentTimeMillis();
        boolean seguido = agora - g.visto < 1000L;
        if (!seguido || g.etapa < 0) {
            g.ultima.clear();
            g.desde = agora;
        }
        if (etapa <= 0) g.presa.clear();
        for (var e : raiz.getAllVanillaPartsByNameEMF().entrySet()) {
            String nome = e.getKey();
            ModelPart p = e.getValue();
            int trava = etapaDe(nome);
            float[] presa = g.presa.get(nome);
            if (etapa >= trava && presa == null) {
                presa = g.ultima.get(nome);
                if (presa == null && agora - g.desde > ASSENTA) presa = ler(p);
                if (presa != null) g.presa.put(nome, presa);
            }
            if (etapa >= trava && presa != null) {
                p.x = presa[0];
                p.y = presa[1];
                p.z = presa[2];
                if (trava < 3) {
                    p.xRot = presa[3];
                    p.yRot = presa[4];
                    p.zRot = presa[5];
                    p.xScale = presa[6];
                    p.yScale = presa[7];
                    p.zScale = presa[8];
                }
            } else if (etapa < trava) {
                g.ultima.put(nome, ler(p));
            }
        }
        g.etapa = etapa;
        g.visto = agora;
    }

    private static float[] ler(ModelPart p) {
        return new float[] {p.x, p.y, p.z, p.xRot, p.yRot, p.zRot, p.xScale, p.yScale, p.zScale};
    }
}
