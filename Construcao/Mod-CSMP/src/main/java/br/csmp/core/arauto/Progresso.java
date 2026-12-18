package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * O que muda no servidor conforme os Monolitos caem (de 0 a 8):
 * <ul>
 *   <li>1-2: as raizes crescem na metade da velocidade.</li>
 *   <li>3-4 (Furia): as raizes crescem mais rapido e descem pelas cavernas; sculk quebrado nao da XP; o grito do Arauto
 *   recarrega mais rapido; a luz queima 15% mais.</li>
 *   <li>5-6: as bordas da infeccao secam (raio maximo 30); Arautos de nivel 3 e 4 brilham de vez em quando de dia.</li>
 *   <li>7: o ultimo Monolito pede duas Ancoras e 20 minutos (ver {@link Cerco}).</li>
 *   <li>8: o seculo Sculk termina ({@link Juizo}).</li>
 * </ul>
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Progresso {
    private Progresso() {}

    static int n(MinecraftServer s) {
        return Monolito.derrotados(s);
    }

    static double fatorRaiz(MinecraftServer s) {
        int n = n(s);
        if (n == 0) return 1.0D;
        if (n <= 2) return 0.5D;
        if (n <= 4) return 1.5D;
        return 1.0D;
    }

    static int raioMaximo(MinecraftServer s) {
        return n(s) >= 5 ? 30 : Raiz.RAIO_CORACAO;
    }

    static boolean furia(MinecraftServer s) {
        int n = n(s);
        return n >= 3 && n <= 4;
    }

    static float danoDaLuz(MinecraftServer s) {
        return furia(s) ? 1.15F : 1.0F;
    }

    static int recargaDoGrito(MinecraftServer s, int base) {
        return furia(s) ? base * 2 / 3 : base;
    }

    /** Um Monolito acabou de cair: avisa quando o servidor entra numa fase nova. */
    static void aoDerrotar(MinecraftServer s, int n) {
        String texto = switch (n) {
            case 3 -> "A Fúria: o sculk se debate. As raízes descem pelas cavernas.";
            case 5 -> "As bordas da infecção começam a secar.";
            case 7 -> "Resta um.";
            default -> null;
        };
        if (texto == null) {
            return;
        }
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            p.sendSystemMessage(Component.literal(texto).withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
        }
        ArautoLog.evento("Progresso", n + "/" + Monolito.TOTAL + ": " + texto);
    }

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        MinecraftServer s = evento.getServer();
        if (s.getTickCount() % 20 != 0) {
            return;
        }
        int n = n(s);
        if (n < 5 || Monolito.fim(s)) {
            return;
        }
        // de dia, os Arautos mais fundos brilham por 3 s a cada 30 s
        if ((s.getTickCount() / 20) % 30 != 0) {
            return;
        }
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (Arauto.nivel(p) >= 3 && p.level().dimension() == Level.OVERWORLD && p.level().isDay()) {
                p.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, true, false, false));
            }
        }
    }

    @SubscribeEvent
    public static void aoSoltar(BlockDropsEvent evento) {
        if (evento.getState().is(Blocks.SCULK) && furia(evento.getLevel().getServer())) {
            evento.setDroppedExperience(0);
        }
    }
}
