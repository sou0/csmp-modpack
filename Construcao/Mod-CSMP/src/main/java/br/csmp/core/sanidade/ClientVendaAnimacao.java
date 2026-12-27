package br.csmp.core.sanidade;

import br.csmp.core.CsmpMod;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Animacao de arrancar a venda com as unhas (feita no Blockbench pelo lider, exportada pelo GeckoLib), tocada pelo
 * Player Animator em quem chega na paranoia maxima, para todos que estao vendo.
 *
 * Com o EMF (Entity Model Features, que roda o Fresh Animations), o modelo do resourcepack brigava com o Player
 * Animator. Agora, enquanto a animacao toca, aquele jogador usa o modelo comum (API oficial do EMF), entao a versao
 * normal (cabeca, tronco e bracos) aparece limpa. A versao compativel (cabeca e braco esquerdo) fica para o caso de
 * o EMF nao aceitar.
 * As estatuas tambem ficam no modelo comum do EMF (sem as animacoes do resourcepack).
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientVendaAnimacao {
    static final ResourceLocation CAMADA = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "venda");
    private static final ResourceLocation NORMAL = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "venda_arrancar");
    private static final ResourceLocation COMPATIVEL = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "venda_arrancar_compat");
    /** Duracao da versao normal, com uma folga (a versao compativel e mais curta). */
    private static final long DURACAO_MS = 3000L;
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("csmp");
    /** Jogadores (id de entidade) tocando a animacao agora, e ate quando. */
    private static final Map<Integer, Long> TOCANDO = new ConcurrentHashMap<>();
    private static volatile boolean emfPausado = false;

    private ClientVendaAnimacao() {}

    private static boolean temAnimador() {
        return ModList.get().isLoaded("playeranimator");
    }

    @SubscribeEvent
    public static void preparar(FMLClientSetupEvent evento) {
        evento.enqueueWork(() -> {
            if (temAnimador()) {
                Real.registrarCamada();
            }
            if (ModList.get().isLoaded("entity_model_features")) {
                emfPausado = Emf.registrar();
            }
        });
    }

    /** Pacote do servidor: o jogador com este id arrancou a venda (ou o comando /csmp venda animar). */
    public static void tocar(int idEntidade) {
        var nivel = Minecraft.getInstance().level;
        if (nivel == null || !temAnimador()) {
            return;
        }
        Entity entidade = nivel.getEntity(idEntidade);
        if (entidade instanceof AbstractClientPlayer jogador) {
            TOCANDO.put(idEntidade, System.currentTimeMillis() + DURACAO_MS);
            Real.tocar(jogador, !emfPausado && usarCompativel() ? COMPATIVEL : NORMAL);
        }
    }

    /** Este jogador esta no meio da animacao da venda? (O EMF fica pausado nele enquanto isso.) */
    public static boolean tocandoEm(Player jogador) {
        Long ate = TOCANDO.get(jogador.getId());
        if (ate == null) {
            return false;
        }
        if (System.currentTimeMillis() > ate) {
            TOCANDO.remove(jogador.getId());
            return false;
        }
        return true;
    }

    /** O resourcepack de animacoes do jogador esta ligado? */
    private static boolean usarCompativel() {
        for (String id : Minecraft.getInstance().getResourcePackRepository().getSelectedIds()) {
            String nome = id.toLowerCase(Locale.ROOT);
            if (nome.contains("freshanimations") || nome.contains("fresh animations") || nome.contains("fa+")
                    || nome.contains("fresh_animations")) {
                return true;
            }
        }
        return false;
    }

    /** Tudo que toca nas classes do Player Animator fica aqui, so carregado se o mod existir. */
    private static final class Real {
        static void registrarCamada() {
            dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(CAMADA, 1000,
                    jogador -> new dev.kosmx.playerAnim.api.layered.ModifierLayer<>());
        }

        @SuppressWarnings("unchecked")
        static void tocar(AbstractClientPlayer jogador, ResourceLocation animacao) {
            var dados = dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess.getPlayerAssociatedData(jogador).get(CAMADA);
            var tocavel = dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry.getAnimation(animacao);
            if (tocavel == null) {
                LOG.warn("Animacao {} nao foi carregada pelo Player Animator", animacao);
                return;
            }
            if (dados instanceof dev.kosmx.playerAnim.api.layered.ModifierLayer<?> camada) {
                ((dev.kosmx.playerAnim.api.layered.ModifierLayer<dev.kosmx.playerAnim.api.layered.IAnimation>) camada)
                        .setAnimation(tocavel.playAnimation());
            } else {
                LOG.warn("Camada {} da animacao nao existe no jogador", CAMADA);
            }
        }
    }

    /** Integracao com o EMF, so carregada se ele estiver instalado. */
    private static final class Emf {
        static boolean registrar() {
            boolean pausa = false;
            try {
                // durante a animacao o jogador usa o modelo comum (sem as pecas e animacoes do Fresh Animations),
                // que e o que o Player Animator sabe mexer; so pausar o EMF deixava o modelo dele "glitchando"
                pausa = traben.entity_model_features.EMFAnimationApi.registerVanillaModelCondition(
                        e -> e instanceof br.csmp.core.santuario.EstatuaEntity || (e instanceof Player p && (tocandoEm(p) || br.csmp.core.arauto.ArautoCliente.emPacto(p)
                                || br.csmp.core.arauto.Gestos.mexendo(p))));
            } catch (Throwable t) {
                LOG.warn("Nao consegui registrar a pausa do EMF para a animacao da venda", t);
            }
            return pausa;
        }
    }
}
