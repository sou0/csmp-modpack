package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.shaders.FogShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Nevoeiro da Floresta das Betulas. Duas partes:
 *  - tufos de nevoa de verdade ({@link NevoaParticula}) espalhados perto do chao em volta do jogador: o nevoeiro esta
 *    no mundo, entre as arvores, e fica mais cheio quanto mais para dentro da floresta;
 *  - uma nevoa de distancia leve, so no terreno, para as arvores la longe irem sumindo no cinza. O ceu nao e mexido.
 * A profundidade vem do servidor ({@link NeblinaPayload}) e muda devagar aqui, sem pulos.
 */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class ClientNeblina {
    /** Ate onde se enxerga no fundo da floresta (em blocos): as arvores alem disso somem no cinza. */
    private static final float DISTANCIA_NO_FUNDO = 40.0F;
    /** Maximo de tufos de nevoa vivos ao mesmo tempo. */
    private static final int MAXIMO_DE_TUFOS = 420;
    /** Distancia (em blocos) ate onde nascem tufos em volta do jogador. */
    private static final float RAIO_DOS_TUFOS = 34.0F;

    private static float alvo = 0.0F;
    private static float atual = 0.0F;
    private static float anterior = 0.0F;
    private static final RandomSource SORTE = RandomSource.create();

    private ClientNeblina() {}

    public static void receber(float fundo) {
        alvo = fundo;
    }

    /** O quanto a nevoa esta cheia agora (0 a 1). As nuvens do Create Sky somem junto (ClientCaos). */
    public static float cheia() {
        return atual;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            alvo = atual = anterior = 0.0F;
            NevoaParticula.vivos = 0;
            return;
        }
        anterior = atual;
        // ~3 segundos para ir de nada a neblina cheia (e para sumir ao sair)
        float passo = 0.017F;
        atual += Math.max(-passo, Math.min(passo, alvo - atual));
        if (!mc.isPaused()) {
            soltarTufos(mc, agora(1.0D));
        }
    }

    /** Solta tufos novos em volta do jogador, perto do chao, ate o limite (que cresce com a profundidade). */
    private static void soltarTufos(Minecraft mc, float f) {
        if (f <= 0.02F) {
            return;
        }
        int limite = (int) (MAXIMO_DE_TUFOS * f);
        int porTick = 2 + (int) (6 * f);
        var nivel = mc.level;
        var jogador = mc.player;
        for (int i = 0; i < porTick && NevoaParticula.vivos < limite; i++) {
            double ang = SORTE.nextDouble() * Math.PI * 2.0D;
            // mais tufos longe do que colado na camera (um tufo na cara so embranquece a tela)
            double dist = 4.0D + Math.sqrt(SORTE.nextDouble()) * (RAIO_DOS_TUFOS - 4.0D);
            double x = jogador.getX() + Math.cos(ang) * dist;
            double z = jogador.getZ() + Math.sin(ang) * dist;
            int chao = nivel.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
            double y = chao + 0.4D + SORTE.nextDouble() * SORTE.nextDouble() * 6.0D;
            if (Math.abs(y - jogador.getY()) > 24.0D) {
                continue;
            }
            nivel.addParticle(NevoaParticula.NEVOA.get(), x, y, z, f, 0.0D, 0.0D);
        }
    }

    private static float agora(double parcial) {
        float f = anterior + (atual - anterior) * (float) parcial;
        return f * f * (3.0F - 2.0F * f); // suaviza o comeco e o fim
    }

    /** Nevoa de distancia leve so no terreno; o ceu fica como esta (sem o ceu "lavado" de antes). */
    @SubscribeEvent
    public static void neblina(ViewportEvent.RenderFog evento) {
        float f = agora(evento.getPartialTick());
        if (f <= 0.001F || evento.getMode() != FogRenderer.FogMode.FOG_TERRAIN) {
            return;
        }
        float longe = evento.getFarPlaneDistance();
        if (longe <= DISTANCIA_NO_FUNDO) {
            return; // outra nevoa (agua, cegueira, escuridao) ja e mais forte
        }
        float novoLonge = longe + (DISTANCIA_NO_FUNDO - longe) * f;
        evento.setFarPlaneDistance(novoLonge);
        evento.setNearPlaneDistance(Math.min(evento.getNearPlaneDistance(), novoLonge * 0.15F));
        evento.setFogShape(FogShape.SPHERE);
        evento.setCanceled(true); // necessario para o NeoForge usar os valores acima
    }

    @SubscribeEvent
    public static void cor(ViewportEvent.ComputeFogColor evento) {
        float f = agora(evento.getPartialTick()) * 0.55F;
        if (f <= 0.001F) {
            return;
        }
        // cinza-azulado palido de dia, escurecendo junto com o ceu (sem nevoa "acesa" no escuro)
        var nivel = Minecraft.getInstance().level;
        float dia = nivel == null ? 1.0F : Math.max(0.0F, Math.min(1.0F, (nivel.getSkyDarken(1.0F) - 0.2F) / 0.8F));
        float luz = 0.12F + 0.88F * dia;
        evento.setRed(evento.getRed() + (0.60F * luz - evento.getRed()) * f);
        evento.setGreen(evento.getGreen() + (0.63F * luz - evento.getGreen()) * f);
        evento.setBlue(evento.getBlue() + (0.67F * luz - evento.getBlue()) * f);
    }
}
