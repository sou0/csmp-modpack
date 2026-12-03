package br.csmp.core.vazio;

import br.csmp.core.CsmpMod;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Passo no chao do Vazio: um quadrado vermelho deitado no chao, que cresce um pouco e some (como o quadrado azul do
 * auroracite do The Beyond, mas vermelho). O servidor manda a particula e o cliente a desenha plana sobre o bloco.
 */
public final class PassoParticula {
    public static final DeferredRegister<ParticleType<?>> TIPOS = DeferredRegister.create(Registries.PARTICLE_TYPE, CsmpMod.ID);
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> PASSO = TIPOS.register("passo",
            () -> new SimpleParticleType(true));

    private PassoParticula() {}

    /** A particula em si (so cliente). */
    public static final class Quadrado extends TextureSheetParticle {
        private Quadrado(ClientLevel nivel, double x, double y, double z, SpriteSet sprites) {
            super(nivel, x, y, z);
            this.pickSprite(sprites);
            this.lifetime = 18;
            this.gravity = 0.0F;
            this.hasPhysics = false;
            this.quadSize = 0.22F;
            this.xd = 0.0D;
            this.yd = 0.0D;
            this.zd = 0.0D;
            this.setColor(1.0F, 1.0F, 1.0F);
        }

        @Override
        public void tick() {
            super.tick();
            float t = (float) this.age / this.lifetime;
            this.quadSize = 0.22F + 0.08F * t; // metade do lado: de 0,44 a 0,6 bloco
            this.alpha = 1.0F - t * t;
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }

        @Override
        protected int getLightColor(float parcial) {
            return 0xF000F0; // brilha no escuro
        }

        /** Desenha deitado no chao (virado para cima), e nao virado para a camera como as particulas comuns. */
        @Override
        public void render(VertexConsumer buffer, Camera camera, float parcial) {
            Vec3 cam = camera.getPosition();
            float x = (float) (Mth.lerp(parcial, this.xo, this.x) - cam.x);
            float y = (float) (Mth.lerp(parcial, this.yo, this.y) - cam.y);
            float z = (float) (Mth.lerp(parcial, this.zo, this.z) - cam.z);
            float s = this.getQuadSize(parcial);
            float u0 = this.getU0(), u1 = this.getU1(), v0 = this.getV0(), v1 = this.getV1();
            int luz = this.getLightColor(parcial);
            // de cima
            ponto(buffer, x - s, y, z - s, u0, v0, luz);
            ponto(buffer, x - s, y, z + s, u0, v1, luz);
            ponto(buffer, x + s, y, z + s, u1, v1, luz);
            ponto(buffer, x + s, y, z - s, u1, v0, luz);
        }

        private void ponto(VertexConsumer buffer, float x, float y, float z, float u, float v, int luz) {
            buffer.addVertex(x, y, z).setUv(u, v).setColor(this.rCol, this.gCol, this.bCol, this.alpha).setLight(luz);
        }

        public static final class Fabrica implements ParticleProvider<SimpleParticleType> {
            private final SpriteSet sprites;

            public Fabrica(SpriteSet sprites) {
                this.sprites = sprites;
            }

            @Override
            public Particle createParticle(SimpleParticleType tipo, ClientLevel nivel, double x, double y, double z,
                                           double dx, double dy, double dz) {
                return new Quadrado(nivel, x, y, z, sprites);
            }
        }
    }
}
