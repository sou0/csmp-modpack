package br.csmp.core;

import com.createsky.config.SkyConfig;
import com.createsky.config.SkySettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Unico ponto que toca nas classes do Create: Skys (so carregado se o mod existir). */
final class SkysBridge {
    private static final Logger LOG = LoggerFactory.getLogger("csmp");
    private static boolean avisou;

    private SkysBridge() {}

    static double coverage() {
        return SkyConfig.CLIENT.coverage.get();
    }

    static boolean ligadas() {
        return SkyConfig.CLIENT.enabled.get();
    }

    /** Liga ou desliga as nuvens 3D do Create: Skys (na nevoa da floresta elas atravessavam as arvores). */
    static void ligar(boolean sim) {
        try {
            if (SkyConfig.CLIENT.enabled.get() != sim) {
                SkyConfig.CLIENT.enabled.set(sim);
                SkySettings.refresh();
            }
        } catch (Exception e) {
            if (!avisou) {
                avisou = true;
                LOG.warn("Nao consegui ligar/desligar as nuvens do Create: Skys", e);
            }
        }
    }

    static void setCoverage(double valor) {
        try {
            SkyConfig.CLIENT.coverage.set(Math.max(0.0, Math.min(1.0, valor)));
            SkySettings.refresh();
        } catch (Exception e) {
            if (!avisou) {
                avisou = true;
                LOG.warn("Nao consegui ajustar a cobertura de nuvens do Create: Skys", e);
            }
        }
    }
}