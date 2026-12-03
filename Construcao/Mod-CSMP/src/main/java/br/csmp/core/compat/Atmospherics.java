package br.csmp.core.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

/**
 * Ponte com o Create: Atmospherics (mod id aeronauticswinds). So toca nas classes dele se o mod estiver carregado;
 * sem ele, nada aqui roda.
 */
public final class Atmospherics {
    private static Boolean presente;

    private Atmospherics() {}

    public static boolean presente() {
        if (presente == null) {
            presente = ModList.get() != null && ModList.get().isLoaded("aeronauticswinds");
        }
        return presente;
    }

    /** Um bloco mudou: descarta o cache da costa do chunk (e dos vizinhos) para a agua ser redesenhada certa. */
    public static void blocoMudou(Level nivel, BlockPos pos) {
        int y = pos.getY();
        if (y < 30 || y > 90) {
            return; // a costa so importa perto do nivel do mar
        }
        try {
            Real.invalidar(nivel, pos.getX() >> 4, pos.getZ() >> 4);
        } catch (LinkageError mudou) {
            presente = false; // outra versao do mod, sem esse metodo: para de tentar
        }
    }

    /**
     * Manda para o jogador o clima do mundo onde ele esta. O Atmospherics ja faz isso ao entrar e ao trocar de
     * dimensao, mas nao ao renascer: quem morria no Vazio chegava ao mundo normal sem o clima por alguns segundos.
     */
    public static void sincronizar(ServerPlayer jogador) {
        if (!presente()) {
            return;
        }
        try {
            Real.sincronizar(jogador);
        } catch (LinkageError mudou) {
            presente = false;
        }
    }

    private static java.lang.reflect.Field cobertura;
    private static boolean semCobertura;

    /**
     * Cliente: as nuvens do Atmospherics andam so 1,5% por segundo ate o clima atual, e a chuva cai delas. Chegando a
     * um mundo com o tempo fechado, ele parecia normal por quase um minuto. Esquecendo a cobertura anterior, a proxima
     * leitura dele ja assume a do clima do lugar.
     */
    public static void nuvensSemTransicao() {
        if (semCobertura || !presente()) {
            return;
        }
        try {
            if (cobertura == null) {
                java.lang.reflect.Field campo = Class.forName("com.enzonic.aeronauticswinds.client.CreateSkysClouds")
                        .getDeclaredField("cover");
                campo.setAccessible(true);
                cobertura = campo;
            }
            cobertura.setDouble(null, Double.NaN);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError mudou) {
            semCobertura = true; // outra versao do mod: fica a transicao normal dele
            com.mojang.logging.LogUtils.getLogger().warn("[CSMP clima] nao consegui adiantar as nuvens do Atmospherics", mudou);
        }
    }

    /** Separado para a classe do Atmospherics so ser carregada quando o mod existe. */
    private static final class Real {
        static void invalidar(Level nivel, int chunkX, int chunkZ) {
            com.enzonic.aeronauticswinds.ocean.waves.CoastField.forLevel(nivel).invalidate(chunkX, chunkZ);
        }

        static void sincronizar(ServerPlayer jogador) {
            com.enzonic.aeronauticswinds.network.ServerOverrideTracker.syncArrival(jogador);
        }
    }
}
