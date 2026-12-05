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
 * Passo no chao do Vazio: o quadrado do auroracite do The Beyond, em vermelho. Nasce no bloco pisado, cresce, sobe e
 * some. Quem pisa cria o proprio na hora; o servidor manda para os outros.
 */
public final class PassoParticula {
    public static final DeferredRegister<ParticleType<?>> TIPOS = DeferredRegister.create(Registries.PARTICLE_TYPE, CsmpMod.ID);
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> PASSO = TIPOS.register("passo",
            () -> new SimpleParticleType(true));

    private PassoParticula() {}

    /** A particula em si (so cliente): os mesmos tempos e movimentos do passo do auroracite, em vermelho. */
    public static final class Quadrado extends TextureSheetParticle {
        private Quadrado(ClientLevel nivel, double x, double y, double z, SpriteSet sprites) {
            super(nivel, x, y, z);
            this.pickSprite(sprites);
            this.lifetime = 50;
            this.gravity = 0.0F;
            this.hasPhysics = false;
            this.quadSize *= 0.5F; // nasce pequeno
            this.xd = 0.0D;
            this.yd = 0.0D;
            this.zd = 0.0D;
            this.alpha = 0.0F;
        }

        /** Cresce ate o tamanho do bloco, sobe meio bloco, vai do claro ao vermelho e some. */
        @Override
        public void tick() {
            super.tick();
            float t = (float) this.age / this.lifetime;
            this.quadSize += 0.01F;
            this.y += 0.01D;
            this.rCol = Mth.lerp(t, 1.0F, 0.78F);
            this.gCol = Mth.lerp(t, 0.82F, 0.03F);
            this.bCol = Mth.lerp(t, 0.80F, 0.07F);
            this.alpha = t <= 0.2F ? t * 5.0F : Math.max(0.0F, 1.0F - (t - 0.2F) / 0.8F);
        }

        @Override
        public net.minecraft.world.phys.AABB getRenderBoundingBox(float parcial) {
            return new net.minecraft.world.phys.AABB(this.x - 2.0D, this.y - 2.0D, this.z - 2.0D,
                    this.x + 2.0D, this.y + 2.0D, this.z + 2.0D);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }

        @Override
        protected int getLightColor(float parcial) {
            return 0xF000F0; // brilha no escuro
        }

        /** Desenha deitado no chao, visivel por cima e por baixo, e nao virado para a camera como as comuns. */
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
            // de baixo
            ponto(buffer, x + s, y, z - s, u1, v0, luz);
            ponto(buffer, x + s, y, z + s, u1, v1, luz);
            ponto(buffer, x - s, y, z + s, u0, v1, luz);
            ponto(buffer, x - s, y, z - s, u0, v0, luz);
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
