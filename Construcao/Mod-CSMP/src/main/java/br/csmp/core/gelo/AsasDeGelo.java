package br.csmp.core.gelo;

import br.csmp.core.CsmpMod;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * As asas de gelo do Homem de Gelo: uma elytra que e dele mesmo, sem item e sem ocupar o peitoral. Planam como a
 * elytra (pulo de novo no ar) e, segurando o espaco, quicam no gelo sem encerrar o voo (ver QuiqueNoGelo).
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class AsasDeGelo {
    /** Modificador de valor zero: so serve para o cliente saber quem tem as asas (atributos ja sao sincronizados). */
    private static final ResourceLocation MARCA =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "asas_de_gelo");
    /** Quantos toques seguidos no gelo o servidor segura antes de deixar pousar. */
    private static final int TOQUES = 5;

    private static final Map<UUID, Integer> VOANDO = new ConcurrentHashMap<>();   // toques seguidos

    private AsasDeGelo() {}

    public static boolean tem(Player jogador) {
        AttributeInstance velocidade = jogador.getAttribute(Attributes.MOVEMENT_SPEED);
        return velocidade != null && velocidade.hasModifier(MARCA);
    }

    static boolean geloEmbaixo(Player jogador, double fundo) {
        AABB caixa = jogador.getBoundingBox();
        AABB embaixo = new AABB(caixa.minX, caixa.minY - fundo, caixa.minZ, caixa.maxX, caixa.minY - 0.01, caixa.maxZ);
        return jogador.level().getBlockStates(embaixo).anyMatch(bloco -> bloco.is(BlockTags.ICE));
    }

    @SubscribeEvent
    public static void aoTick(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador)) return;
        AttributeInstance velocidade = jogador.getAttribute(Attributes.MOVEMENT_SPEED);
        if (velocidade == null) return;
        boolean gelo = HomemDeGelo.ehHomemDeGelo(jogador);
        if (gelo != velocidade.hasModifier(MARCA)) {
            if (gelo) {
                velocidade.addTransientModifier(new AttributeModifier(MARCA, 0.0, AttributeModifier.Operation.ADD_VALUE));
            } else {
                velocidade.removeModifier(MARCA);
            }
        }

        UUID id = jogador.getUUID();
        Integer toques = VOANDO.get(id);
        if (jogador.isFallFlying()) {
            if (gelo) VOANDO.put(id, 0);
        } else if (gelo && toques != null && toques < TOQUES && !jogador.isShiftKeyDown() && !jogador.isInWater()
                && geloEmbaixo(jogador, 1.0)) {
            jogador.startFallFlying();   // o jogo desliga o voo ao tocar o chao; religa no mesmo tick
            VOANDO.put(id, toques + 1);
        } else {
            VOANDO.remove(id);
        }
    }

    @SubscribeEvent
    public static void aoCair(LivingFallEvent evento) {
        if (evento.getEntity() instanceof Player jogador && tem(jogador) && geloEmbaixo(jogador, 1.0)) {
            evento.setCanceled(true);
        }
    }
}
