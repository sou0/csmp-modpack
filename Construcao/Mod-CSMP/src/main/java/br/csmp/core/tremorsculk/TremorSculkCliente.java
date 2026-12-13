package br.csmp.core.tremorsculk;

import br.csmp.core.CsmpMod;
import br.csmp.core.sculk.SculkNoChao;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SculkChargeParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import tremor.client.ClientTremor;

/** Onde o tremor esta passando: sculk se espalhando em volta, cargas correndo pelo chao e almas subindo. */
@EventBusSubscriber(modid = CsmpMod.ID, value = Dist.CLIENT)
public final class TremorSculkCliente {
    private TremorSculkCliente() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post evento) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused() || !ModList.get().isLoaded("tremor")) {
            return;
        }
        ClientTremor.Presence p = ClientTremor.presence();
        if (p == null || Math.abs(p.amplitude()) < 0.12D) {
            return;
        }
        Vec3 centro = new Vec3(p.center().x(), p.center().y(), p.center().z());
        if (mc.player != null && mc.player.position().distanceToSqr(centro) > 128.0D * 128.0D) {
            return;
        }
        float tamanho = (float) Math.min(1.0D, Math.abs(p.amplitude()) / 2.0D);
        float raio = 3.0F + 4.0F * tamanho;
        SculkNoChao.fonte(centro, raio, 1.0F);
        // um pouco a frente, para o sculk chegar antes do corpo
        Vec3 v = new Vec3(p.velocity().x(), 0.0D, p.velocity().z());
        if (v.lengthSqr() > 0.0004D) {
            SculkNoChao.fonte(centro.add(v.normalize().scale(raio * 0.8D)), raio * 0.55F, 0.8F);
        }
        RandomSource sorte = mc.level.random;
        for (int i = 0; i < 3; i++) {
            double ang = sorte.nextDouble() * Math.PI * 2.0D;
            double dist = sorte.nextDouble() * raio;
            double x = centro.x + Math.cos(ang) * dist;
            double z = centro.z + Math.sin(ang) * dist;
            double y = centro.y + 1.0D + sorte.nextDouble() * 0.4D;
            if (i == 0 && sorte.nextInt(3) == 0) {
                mc.level.addParticle(ParticleTypes.SCULK_SOUL, x, y, z, 0.0D, 0.06D, 0.0D);
            } else if (sorte.nextInt(2) == 0) {
                mc.level.addParticle(new SculkChargeParticleOptions((float) ang), x, y, z, 0.0D, 0.02D, 0.0D);
            }
        }
    }
}
