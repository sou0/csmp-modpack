package br.csmp.core;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Cliente: ajusta a cobertura de nuvens do Create: Skys conforme o caos.
 *  0-24%  poucas nuvens | 25-34% meio nublado | 35-49% nublado | 50%+ cobertura de tempestade
 * A mudanca e gradual. Ao sair do servidor o valor original do jogador volta.
 * Dentro da Floresta das Betulas as nuvens somem junto com a nevoa (elas sao desenhadas pelo Create Sky por conta
 * propria e nao entram na nevoa do jogo: ficavam blocos brancos "voando" no meio da neblina).
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientCaos {
    private static volatile int caos = -1; // -1 = ainda nao recebi do servidor
    private static double atual = Double.NaN;
    private static double original = Double.NaN;
    private static int contador;
    /** Se as nuvens 3D estavam ligadas antes de entrar na floresta (null = fora da floresta). */
    private static Boolean nuvensOriginais;

    private ClientCaos() {}

    /** Caos atual do mundo (0 a 100), ou -1 se o servidor ainda nao mandou. */
    public static int valor() {
        return caos;
    }

    public static void set(int valor) {
        // so a subida anima (e nao a primeira leitura, ao entrar no servidor)
        if (caos >= 0 && valor > caos) ClientCaosSubindo.subiu(caos, valor);
        caos = valor;
    }

    static double alvo(int c) {
        if (c < 25) return 0.35;
        if (c < 35) return 0.55;
        if (c < 50) return 0.78;
        return 0.85;
    }

    /** Nuvens escondidas pela nevoa da floresta (as 3D do Create Sky e as normais do jogo). */
    private static boolean escondidas;
    private static boolean escondidasNevoa;
    /**
     * Ticks ate refazer as imagens da tela. Ao desligar/ligar as nuvens do Create Sky, a ultima imagem das nuvens
     * ficava "colada" na tela como um png (so saia com F11); refazer a tela limpa isso.
     */
    private static int refazerTela;
    /** Mundo do tick anterior, e quantos ticks ainda contam como "acabei de chegar" nele. */
    private static net.minecraft.client.multiplayer.ClientLevel mundoAnterior;
    private static int chegando;

    private static boolean nuvensNoVazio() {
        try {
            return CsmpConfig.NUVENS_NO_VAZIO.get();
        } catch (IllegalStateException naoCarregada) {
            return false;
        }
    }

    public static boolean nuvensEscondidas() {
        return escondidas;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (refazerTela > 0 && --refazerTela == 0 && mc.getWindow() != null) {
            mc.resizeDisplay(); // o mesmo que o F11 fazia: refaz as imagens guardadas do Create Sky
        }
        // chegando a um mundo (voltando do Vazio, renascendo), as nuvens assumem logo o clima de la, sem transicao
        if (mc.level != mundoAnterior) {
            mundoAnterior = mc.level;
            chegando = 200;
        }
        if (chegando > 0 && mc.level != null) {
            chegando--;
            br.csmp.core.compat.Atmospherics.nuvensSemTransicao();
        }
        float nevoa = br.csmp.core.mundo.ClientNeblina.cheia();
        // some ao passar de 5% de nevoa e so volta abaixo de 1%: na borda da nevoa nao fica piscando
        if (nevoa > 0.05F) {
            escondidasNevoa = true;
        } else if (nevoa < 0.01F) {
            escondidasNevoa = false;
        }
        // no Vazio tambem: o Create Sky pintava o ceu de azul por cima do ceu do Vazio e tirava a nevoa vermelha
        boolean noVazio = mc.level != null && br.csmp.core.vazio.Vazio.eh(mc.level) && !nuvensNoVazio();
        // na Paz as nuvens 3D cortavam a ilha no meio: la ficam so as nuvens do jogo, abaixo da ilha
        boolean naPaz = mc.level != null && br.csmp.core.paz.Paz.eh(mc.level);
        escondidas = escondidasNevoa || noVazio || naPaz;
        if (!ModList.get().isLoaded("createsky")) return;
        // dentro da nevoa da floresta as nuvens 3D somem de vez (nao entram na nevoa e cortavam as arvores)
        if (escondidas) {
            if (nuvensOriginais == null) {
                nuvensOriginais = SkysBridge.ligadas();
                if (nuvensOriginais) refazerTela = 2;
            }
            SkysBridge.ligar(false);
        } else if (nuvensOriginais != null) {
            SkysBridge.ligar(nuvensOriginais);
            if (nuvensOriginais) refazerTela = 2;
            nuvensOriginais = null;
        }
        if (nuvensOriginais != null) return; // nuvens desligadas na floresta: nada a ajustar
        // Com o Create: Atmospherics, ele mesmo poe as nuvens do Create Sky onde o clima da regiao manda (e a chuva cai
        // dessas nuvens). Mexer na cobertura aqui brigava com ele: a chuva caia onde nao tinha nuvem.
        if (ModList.get().isLoaded("aeronauticswinds")) return;
        if (caos < 0 && Double.isNaN(atual)) return;
        // cada ajuste faz o Create Sky refazer as nuvens (pesado): no maximo um a cada 2 segundos, em passos maiores
        if (++contador % 40 != 0) return;
        if (Double.isNaN(atual)) {
            original = SkysBridge.coverage();
            atual = original;
        }
        double base = caos >= 0 ? alvo(caos) : original;
        // metade do caminho para dentro da floresta ja sem nuvens
        double alvo = base;
        double dif = alvo - atual;
        if (Math.abs(dif) < 0.02) return;
        atual += Math.signum(dif) * Math.min(Math.abs(dif), 0.08);
        SkysBridge.setCoverage(atual);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        caos = -1;
        ClientCaosSubindo.parar();
        escondidas = false;
        escondidasNevoa = false;
        refazerTela = 0;
        if (!Double.isNaN(original) && ModList.get().isLoaded("createsky")) {
            SkysBridge.setCoverage(original);
        }
        if (nuvensOriginais != null && ModList.get().isLoaded("createsky")) {
            SkysBridge.ligar(nuvensOriginais);
        }
        nuvensOriginais = null;
        atual = Double.NaN;
        original = Double.NaN;
    }
}