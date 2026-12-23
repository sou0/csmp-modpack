package br.csmp.core.caos;

import br.csmp.core.CsmpMod;
import br.csmp.core.ServerCaos;
import br.csmp.core.mob.MonstroCorrupto;
import net.minecraft.core.BlockPos;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.AnimalTameEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.BlockGrowFeatureEvent;

/**
 * Ações dos jogadores que mexem no Medidor de Caos (além das mortes de jogador e de aldeão, que ficam no ServerCaos).
 * Os valores são em centésimos de ponto (o placar só guarda inteiros; a fração fica em {@link CaosExtra}); o do
 * sculk é em milésimos.
 *
 * Sobem o caos:
 *   matar um golem de ferro ............................ +0,5
 * Descem o caos:
 *   uma muda plantada por jogador virar árvore .......... -1
 *   quebrar um bloco de sculk ........................... -0,001
 *   curar um aldeão-zumbi (virar aldeão de novo) ........ -2
 *   domar um animal ..................................... -0,25
 *   matar o Monstro Corrupto (do CSMP) .................. -3
 *   matar um Warden ..................................... -5
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class CaosAjustes {
    static final int GOLEM_MORTO = 50;
    static final int ARVORE_CRESCEU = -100;
    /** Em MILÉSIMOS de ponto (-1 = -0,001); os outros valores são em centésimos. */
    static final int SCULK_QUEBRADO_MILESIMOS = -1;
    static final int ALDEAO_CURADO = -200;
    static final int ANIMAL_DOMADO = -25;
    static final int MONSTRO_CORRUPTO_MORTO = -300;
    static final int WARDEN_MORTO = -500;

    private CaosAjustes() {}

    private static String chave(ServerLevel nivel, BlockPos pos) {
        return nivel.dimension().location() + "|" + pos.asLong();
    }

    /** Mortes que mexem no caos quando um jogador é o autor (golpe direto, magia ou o último que bateu). */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void aoMorrer(LivingDeathEvent evento) {
        var morto = evento.getEntity();
        if (evento.isCanceled() || morto.getServer() == null) return;
        int mudanca;
        if (morto instanceof IronGolem) {
            mudanca = GOLEM_MORTO;
        } else if (morto instanceof MonstroCorrupto) {
            mudanca = MONSTRO_CORRUPTO_MORTO;
        } else if (morto instanceof Warden) {
            mudanca = WARDEN_MORTO;
        } else {
            return;
        }
        boolean porJogador = evento.getSource().getEntity() instanceof Player || morto.getKillCredit() instanceof Player;
        if (porJogador) {
            ServerCaos.ajustar(morto.getServer(), mudanca);
        }
    }

    /** Jogador plantou uma muda: só anota o lugar. O caos desce quando ela virar árvore. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void aoPlantar(BlockEvent.EntityPlaceEvent evento) {
        if (!(evento.getLevel() instanceof ServerLevel nivel) || !(evento.getEntity() instanceof ServerPlayer)) return;
        if (!evento.getPlacedBlock().is(BlockTags.SAPLINGS)) return;
        CaosExtra.obter(nivel.getServer()).lembrarMuda(chave(nivel, evento.getPos()));
    }

    /** Quebrou um bloco: muda (esquece o registro) ou sculk (-0,001). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void aoQuebrar(BlockEvent.BreakEvent evento) {
        if (!(evento.getLevel() instanceof ServerLevel nivel) || !(evento.getPlayer() instanceof ServerPlayer)) return;
        if (evento.getState().is(BlockTags.SAPLINGS)) {
            CaosExtra.obter(nivel.getServer()).esquecerMuda(chave(nivel, evento.getPos()));
        } else if (ehSculk(evento.getState().getBlock())) {
            ServerCaos.ajustarMilesimos(nivel.getServer(), SCULK_QUEBRADO_MILESIMOS);
        }
    }

    /**
     * A muda tenta virar árvore (o evento vem ANTES de a árvore ser colocada). Se foi um jogador que plantou, confere
     * no tick seguinte: se a muda sumiu (virou árvore), o caos desce; se ainda é muda (sem espaço), o registro volta.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void aoCrescer(BlockGrowFeatureEvent evento) {
        if (evento.isCanceled() || !(evento.getLevel() instanceof ServerLevel nivel)) return;
        BlockPos pos = evento.getPos().immutable();
        String chave = chave(nivel, pos);
        var servidor = nivel.getServer();
        CaosExtra extra = CaosExtra.obter(servidor);
        if (!extra.consumirMuda(chave)) return;
        servidor.tell(new TickTask(servidor.getTickCount() + 1, () -> {
            if (nivel.getBlockState(pos).is(BlockTags.SAPLINGS)) {
                extra.lembrarMuda(chave);
            } else {
                ServerCaos.ajustar(servidor, ARVORE_CRESCEU);
            }
        }));
    }

    /** Aldeão-zumbi curado por jogador (maçã dourada + fraqueza) voltou a ser aldeão. */
    @SubscribeEvent
    public static void aoConverter(LivingConversionEvent.Post evento) {
        if (evento.getEntity() instanceof ZombieVillager && evento.getOutcome() instanceof Villager
                && evento.getEntity().getServer() != null) {
            ServerCaos.ajustar(evento.getEntity().getServer(), ALDEAO_CURADO);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void aoDomar(AnimalTameEvent evento) {
        if (evento.isCanceled() || !(evento.getTamer() instanceof ServerPlayer jogador)) return;
        ServerCaos.ajustar(jogador.server, ANIMAL_DOMADO);
    }

    private static boolean ehSculk(Block bloco) {
        return bloco == Blocks.SCULK || bloco == br.csmp.core.CsmpRegistro.SCULK_VIVO.get() || bloco == Blocks.SCULK_CATALYST || bloco == Blocks.SCULK_SENSOR
                || bloco == Blocks.CALIBRATED_SCULK_SENSOR || bloco == Blocks.SCULK_SHRIEKER;
    }
}
