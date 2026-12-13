package br.csmp.core.vigia;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * O que o nosso mod conta para a caixa-preta (o plugin separa tudo que sai no registro "csmp-vigia" e, quando a
 * linha comeca com "ALERTA ", avisa no Discord).
 */
public final class Diario {
    private Diario() {}

    private static final Logger REGISTRO = LoggerFactory.getLogger("csmp-vigia");

    public static void anotar(String texto) {
        REGISTRO.info(texto);
    }

    public static void alerta(String assunto, String texto) {
        REGISTRO.warn("ALERTA {}: {}", assunto, texto);
    }
}
