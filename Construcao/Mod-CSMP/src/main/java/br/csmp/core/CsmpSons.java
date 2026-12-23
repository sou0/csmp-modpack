package br.csmp.core;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Sons proprios do CSMP. Por enquanto cada um e um REMIX de sons do jogo (mais graves e lentos),
 * definido em assets/csmp/sounds.json. Para usar musica/audio de verdade, basta colocar os arquivos
 * .ogg em assets/csmp/sounds/ e apontar o nome no sounds.json.
 */
public final class CsmpSons {
    public static final DeferredRegister<SoundEvent> SONS = DeferredRegister.create(Registries.SOUND_EVENT, CsmpMod.ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> AMBIENTE = som("vazio.ambiente");
    public static final DeferredHolder<SoundEvent, SoundEvent> HUMOR = som("vazio.humor");
    public static final DeferredHolder<SoundEvent, SoundEvent> SUSSURRO = som("vazio.sussurro");
    public static final DeferredHolder<SoundEvent, SoundEvent> TRILHA = som("vazio.trilha");
    public static final DeferredHolder<SoundEvent, SoundEvent> SUSTO_CORACAO = som("vazio.susto.coracao");
    public static final DeferredHolder<SoundEvent, SoundEvent> SUSTO_GRITO = som("vazio.susto.grito");
    public static final DeferredHolder<SoundEvent, SoundEvent> SUSTO_PASSOS = som("vazio.susto.passos");
    public static final DeferredHolder<SoundEvent, SoundEvent> NPC_MURMURIO = som("npc.murmurio");
    public static final DeferredHolder<SoundEvent, SoundEvent> SANTUARIO_CHAMADO = som("santuario.chamado");
    public static final DeferredHolder<SoundEvent, SoundEvent> SANTUARIO_TROCA = som("santuario.troca");
    /** Sussurros da paranoia (audio mandado pelo lider, sounds/paranoia/sussurros.ogg). */
    public static final DeferredHolder<SoundEvent, SoundEvent> PARANOIA_SUSSURROS = som("paranoia.sussurros");
    /** Musicas das fases do caos do mundo (fase 1: 25-49%, 2: 50-74%, 3: 75-99%, 4: 100%). */
    public static final DeferredHolder<SoundEvent, SoundEvent> CAOS_FASE1 = som("caos.fase1");
    public static final DeferredHolder<SoundEvent, SoundEvent> CAOS_FASE2 = som("caos.fase2");
    public static final DeferredHolder<SoundEvent, SoundEvent> CAOS_FASE3 = som("caos.fase3");
    public static final DeferredHolder<SoundEvent, SoundEvent> CAOS_FASE4 = som("caos.fase4");
    /** Fase 5, o finale: so toca quando um administrador liga com /csmp finale ligar. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CAOS_FASE5 = som("caos.fase5");
    public static final DeferredHolder<SoundEvent, SoundEvent> PAZ_MUSICA = som("paz.musica");

    /** Sons da arena do Arauto (audios mandados pelo lider, sounds/arena). */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARENA_ABERTURA = som("arena.abertura");
    public static final DeferredHolder<SoundEvent, SoundEvent> ARENA_TAMBORES = som("arena.tambores");
    public static final DeferredHolder<SoundEvent, SoundEvent> ARENA_GOLPE = som("arena.golpe");
    public static final DeferredHolder<SoundEvent, SoundEvent> ARENA_CRITICO = som("arena.critico");
    public static final DeferredHolder<SoundEvent, SoundEvent> ARENA_GRANDE_GOLPE = som("arena.grande_golpe");
    public static final DeferredHolder<SoundEvent, SoundEvent> ARENA_QUASE_MORTE = som("arena.quase_morte");
    public static final DeferredHolder<SoundEvent, SoundEvent> ARENA_MORTE_JOGADOR = som("arena.morte_jogador");
    public static final DeferredHolder<SoundEvent, SoundEvent> ARENA_MORTE_INIMIGO = som("arena.morte_inimigo");

    private CsmpSons() {}

    private static DeferredHolder<SoundEvent, SoundEvent> som(String nome) {
        return SONS.register(nome, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, nome)));
    }
}
