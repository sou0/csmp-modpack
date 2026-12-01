package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Nevoeiro de verdade da Floresta das Betulas: grandes tufos de nevoa, meio transparentes, que ficam parados no ar
 * perto do chao e vao derivando devagar. Ficam no mundo (da para andar no meio deles e ver um atras do outro), em vez
 * de ser so um "corte" de distancia na camera. Quem cria os tufos e o {@link ClientNeblina}, so no cliente.
 */
public final class NevoaParticula {
    public static final DeferredRegister<ParticleType<?>> TIPOS = DeferredRegister.create(Registries.PARTICLE_TYPE, CsmpMod.ID);
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> NEVOA = TIPOS.register("nevoa",
            () -> new SimpleParticleType(true));

    /** Quantos tufos existem agora (para nao passar do limite). */
    static int vivos = 0;

    private NevoaParticula() {}

    public static final class Tufo extends TextureSheetParticle {
        private final float alfaMaximo;
        private final float giro;

        private Tufo(ClientLevel nivel, double x, double y, double z, double forca, SpriteSet sprites) {
            super(nivel, x, y, z);
            this.pickSprite(sprites);
            this.lifetime = 180 + this.random.nextInt(140);
            this.gravity = 0.0F;
            this.hasPhysics = false;
            this.friction = 1.0F;
            this.quadSize = 2.2F + this.random.nextFloat() * 2.6F;
            this.xd = (this.random.nextDouble() - 0.5D) * 0.025D;
            this.yd = (this.random.nextDouble() - 0.5D) * 0.004D;
            this.zd = (this.random.nextDouble() - 0.5D) * 0.025D;
            float cinza = 0.86F + this.random.nextFloat() * 0.1F;
            this.setColor(cinza, cinza + 0.01F, cinza + 0.03F);
            this.alfaMaximo = (float) Math.max(0.0D, Math.min(1.0D, forca)) * (0.55F + this.random.nextFloat() * 0.25F);
            this.alpha = 0.0F;
            this.roll = this.random.nextFloat() * (float) (Math.PI * 2.0D);
            this.oRoll = this.roll;
            this.giro = (this.random.nextFloat() - 0.5F) * 0.004F;
            vivos++;
        }

        @Override
        public void tick() {
            super.tick();
            this.oRoll = this.roll;
            this.roll += this.giro;
            float t = (float) this.age / this.lifetime;
            // aparece devagar, fica, e some devagar (nunca "pisca")
            float entrada = Math.min(1.0F, t / 0.25F);
            float saida = Math.min(1.0F, (1.0F - t) / 0.35F);
            this.alpha = this.alfaMaximo * entrada * saida;
        }

        @Override
        public void remove() {
            if (!this.removed) {
                vivos = Math.max(0, vivos - 1);
            }
            super.remove();
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }

        public static final class Fabrica implements ParticleProvider<SimpleParticleType> {
            private final SpriteSet sprites;

            public Fabrica(SpriteSet sprites) {
                this.sprites = sprites;
            }

            @Override
            public Particle createParticle(SimpleParticleType tipo, ClientLevel nivel, double x, double y, double z,
                                           double forca, double dy, double dz) {
                return new Tufo(nivel, x, y, z, forca, sprites);
            }
        }
    }
}
