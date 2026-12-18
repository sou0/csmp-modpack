package br.csmp.core.compat;

import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * Pedido do lider: o Jade nao mostra nada de entidades (nome, vida, status...), so de blocos. Trava aqui em vez de
 * so na config porque o jogador poderia religar no menu do Jade. O Jade acha esta classe sozinho pelo @WailaPlugin;
 * sem o Jade ela nunca e carregada.
 */
@WailaPlugin("csmp")
public final class JadeSemEntidades implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registro) {
        registro.addRayTraceCallback(Integer.MAX_VALUE, (mira, atual, original) -> atual instanceof EntityAccessor ? null : atual);
    }
}
