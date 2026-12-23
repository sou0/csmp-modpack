package br.csmp.core;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Trilha do caos do mundo (no overworld), obrigatoria: so o volume Geral (Master) do jogo abaixa ela.
 *  fase 1: 25-49% | fase 2: 50-74% | fase 3: 75-99% | fase 4: 100%.
 * Abaixo de 25% fica a musica normal do Minecraft. Trocar de fase faz uma passagem suave (uma some, a outra entra)
 * e, enquanto uma fase toca, a musica normal do jogo fica calada. A fase 5 (finale) so toca quando um administrador
 * liga com /csmp finale ligar: ai ela toca em qualquer dimensao, no lugar das outras.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientMusicaCaos {
    private static Faixa tocando;
    private static Faixa saindo;
    private static volatile boolean finale;
    /** A musica da Dimensao da Paz: comeca assim que a pessoa chega e toca sem parar. */
    private static final int PAZ = 6;
    /** Os tambores da arena do Arauto, no lugar das outras trilhas. */
    private static final int TAMBORES = 7;
    /** 0 fora da arena, 1 silencio, 2 tambores. O servidor repete a cada segundo; se parar de repetir, acabou. */
    private static int arena;
    private static int arenaAte;

    private ClientMusicaCaos() {}

    public static void finale(boolean ligado) {
        finale = ligado;
    }

    public static void arena(int qual) {
        arena = qual;
        arenaAte = 60;
    }

    static int fasePara(int caos) {
        if (caos < 25) return 0;
        if (caos < 50) return 1;
        if (caos < 75) return 2;
        if (caos < 100) return 3;
        return 4;
    }

    private static SoundEvent somDa(int fase) {
        return switch (fase) {
            case 1 -> CsmpSons.CAOS_FASE1.get();
            case 2 -> CsmpSons.CAOS_FASE2.get();
            case 3 -> CsmpSons.CAOS_FASE3.get();
            case 5 -> CsmpSons.CAOS_FASE5.get();
            case PAZ -> CsmpSons.PAZ_MUSICA.get();
            case TAMBORES -> CsmpSons.ARENA_TAMBORES.get();
            default -> CsmpSons.CAOS_FASE4.get();
        };
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        int caos = ClientCaos.valor();
        if (arenaAte > 0 && --arenaAte == 0) {
            arena = 0;
        }
        int fase = mc.level == null ? 0 : arena > 0 && !finale ? (arena == 2 ? TAMBORES : 0) : !finale && br.csmp.core.paz.Paz.eh(mc.level) ? PAZ : finale || br.csmp.core.arauto.MundoCliente.musicaDoCerco() ? 5
                : caos < 0 || mc.level.dimension() != Level.OVERWORLD ? 0 : fasePara(caos);
        if (tocando != null && (tocando.fase != fase || tocando.isStopped())) {
            if (saindo != null) {
                saindo.parar();
            }
            saindo = tocando;
            saindo.sumir();
            tocando = null;
        }
        if (tocando == null && fase > 0) {
            tocando = new Faixa(somDa(fase), fase);
            mc.getSoundManager().play(tocando);
        }
        if (saindo != null && saindo.isStopped()) {
            saindo = null;
        }
        if (tocando != null || arena > 0) {
            mc.getMusicManager().stopPlaying(); // a musica normal do jogo nao toca por cima
        }
    }

    @SubscribeEvent
    public static void sair(ClientPlayerNetworkEvent.LoggingOut evento) {
        if (tocando != null) {
            tocando.parar();
        }
        if (saindo != null) {
            saindo.parar();
        }
        tocando = null;
        saindo = null;
        finale = false;
        arena = 0;
    }

    /** Volume das fases (1 = cheio). Estava alto demais em cima dos sons do jogo; 0,45 fica de fundo. */
    private static final float VOLUME = 0.45F;

    /** Uma fase tocando em loop, com entrada e saida suaves (~4 s). */
    private static final class Faixa extends AbstractTickableSoundInstance {
        final int fase;
        private final float cheio;
        private float alvo;
        private float nivel = 0.0F;

        Faixa(SoundEvent som, int fase) {
            // categoria MASTER: so o volume Geral do jogo mexe nela (a trilha do caos e obrigatoria no grupo)
            super(som, SoundSource.MASTER, SoundInstance.createUnseededRandom());
            this.fase = fase;
            // a da Paz foi gravada bem mais baixa que as do caos
            this.cheio = fase == PAZ ? 1.0F : VOLUME;
            this.alvo = this.cheio;
            this.looping = true;
            this.delay = 0;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.volume = 0.001F;
        }

        void sumir() {
            this.alvo = 0.0F;
        }

        void parar() {
            this.stop();
        }

        @Override
        public void tick() {
            float passo = this.cheio / 80.0F;
            this.nivel += Math.max(-passo, Math.min(passo, this.alvo - this.nivel));
            this.volume = Math.max(0.001F, this.nivel);
            if (this.alvo == 0.0F && this.nivel <= 0.0F) {
                this.stop();
            }
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
