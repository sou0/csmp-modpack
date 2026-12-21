package br.csmp.core.radio;

import net.minecraft.client.Minecraft;

/** Lado do cliente do radio: abre o painel da base. */
public final class RadioCliente {
    private RadioCliente() {}

    public static void abrirBase(RadioPayloads.AbrirBase p) {
        Minecraft.getInstance().setScreen(new TelaRadio(p.pos(), p.freq(), p.outras(), p.microfone()));
    }
}
