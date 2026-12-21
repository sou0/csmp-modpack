package br.csmp.core.gelo;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * O gelo que toma o corpo do Homem de Gelo, de 0 a 100%: quanto mais ele usa os poderes, mais congelado fica. E um
 * caminho sem volta e bem lento (o RP dele: ir ficando insano pelo gelo). Nunca o prende nem atrasa.
 *   sopro do cristal .... +0,007% a cada meio segundo (de 0 a 100%: umas 2 horas SO de sopro, somando todas as vezes)
 *   golpe de espada ..... +0,020%;  golpe com qualquer outra coisa .. +0,008%
 *
 * Quanto mais gelo, mais o fogo doi: em 100%, o dobro (vale em qualquer lugar). Nos BIOMAS de gelo, e so neles, o gelo
 * tambem o fortalece: em 100%, os golpes e o sopro dao 50% a mais de dano.
 * Fica salvo no jogador, inclusive ao sair e ao morrer. So a staff baixa: /csmp homemdegelo gelo &lt;jogador&gt; &lt;0-100&gt;.
 */
final class GeloNoCorpo {
    /** Em milesimos de 1% (100.000 = 100%). */
    private static final String CHAVE = "csmp_gelo_no_corpo";
    private static final int CHEIO = 100_000;

    static final int POR_SOPRO = 7;
    static final int POR_ESPADA = 20;
    static final int POR_GOLPE = 8;

    private GeloNoCorpo() {}

    private static int milesimos(ServerPlayer jogador) {
        return jogador.getPersistentData().getInt(CHAVE);
    }

    /** De 0 a 100, com fracao. */
    static float porcento(ServerPlayer jogador) {
        return milesimos(jogador) / 1000.0F;
    }

    static void usar(ServerPlayer jogador, int milesimos) {
        if (!HomemDeGelo.ehHomemDeGelo(jogador)) return;   // o cristal tambem funciona no criativo de um operador
        int antes = milesimos(jogador);
        int novo = Math.min(CHEIO, antes + milesimos);
        if (novo == antes) return;
        jogador.getPersistentData().putInt(CHAVE, novo);
        if (novo / 10_000 != antes / 10_000) {   // avisa so de 10 em 10%
            jogador.displayClientMessage(Component.literal("O gelo toma mais um pedaço de você. (" + novo / 1000 + "%)")
                    .withStyle(novo >= 70_000 ? ChatFormatting.BLUE : ChatFormatting.AQUA), true);
        }
    }

    static void definir(ServerPlayer jogador, int porcento) {
        jogador.getPersistentData().putInt(CHAVE, porcento * 1000);
    }

    /** Morreu e renasceu: o gelo vai junto. */
    static void copiar(net.minecraft.world.entity.player.Player de, net.minecraft.world.entity.player.Player para) {
        para.getPersistentData().putInt(CHAVE, de.getPersistentData().getInt(CHAVE));
    }

    /** Multiplica o dano de fogo que ele leva: 1 sem gelo, 2 com o corpo todo congelado. */
    static float fraquezaAoFogo(ServerPlayer jogador) {
        return 1.0F + milesimos(jogador) / (float) CHEIO;
    }

    /** Multiplica o dano que ele da: ate 1,5 nos biomas de gelo; fora deles, sempre 1. */
    static float forca(ServerPlayer jogador) {
        return HomemDeGelo.ehHomemDeGelo(jogador) && HomemDeGelo.noBiomaDeGelo(jogador)
                ? 1.0F + 0.5F * milesimos(jogador) / CHEIO : 1.0F;
    }
}
