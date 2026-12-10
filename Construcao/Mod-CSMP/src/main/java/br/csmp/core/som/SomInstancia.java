package br.csmp.core.som;

import java.nio.ByteBuffer;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;

/**
 * Uma faixa tocando. Nao passa pelo sistema de recursos do jogo: entrega o PCM direto ao OpenAL (por streaming),
 * a partir do ponto certo da musica (sincronia) e so dentro do corte. A cada tick le a faixa e a posicao do bloco
 * ao vivo, entao mexer no editor ou o bloco andar (Create, Sable) muda o som na hora.
 * Categoria "Discos/Blocos musicais" no menu de volume.
 */
public final class SomInstancia extends AbstractTickableSoundInstance {
    private static final ResourceLocation LOCAL = ResourceLocation.fromNamespaceAndPath("csmp", "emissor_som");
    private static final SoundEvent EVENTO = SoundEvent.createVariableRangeEvent(LOCAL);

    /** Emissor (null = previa do editor, que toca sem posicao). */
    final UUID emissor;
    final int faixaId;
    final AudioDecodificado audio;
    private final Fluxo fluxo;
    /** Ticks tocando (so conta com canal). */
    int vida;
    /** Ticks desde que foi criado; o ClientSom desiste de quem nunca ganhou canal. */
    int idade;

    /**
     * @param inicioSeg segundo do audio onde o trecho comeca
     * @param fimSeg segundo do audio onde o trecho termina
     * @param posSeg onde comecar, em segundos dentro do trecho
     */
    SomInstancia(UUID emissor, int faixaId, AudioDecodificado audio, double inicioSeg, double fimSeg, double posSeg,
                 boolean repetir, float velocidade, float volumeInicial) {
        super(EVENTO, SoundSource.RECORDS, SoundInstance.createUnseededRandom());
        this.emissor = emissor;
        this.faixaId = faixaId;
        this.audio = audio;
        int total = audio.pcm.length / 2;
        int de = (int) Math.max(0, Math.min(total - 1, Math.round(inicioSeg * audio.taxa)));
        int ate = (int) Math.max(de + 1, Math.min(total, Math.round(fimSeg * audio.taxa)));
        int comeco = de + (int) Math.max(0, Math.min(ate - de - 1, Math.round(posSeg * audio.taxa)));
        this.fluxo = new Fluxo(audio, de, ate, comeco, repetir);
        this.pitch = velocidade;
        this.looping = false; // o loop e feito no proprio stream, sem buraco
        this.delay = 0;
        this.attenuation = SoundInstance.Attenuation.NONE; // a queda com a distancia e nossa
        this.volume = volumeInicial;
        // Sempre relativa ao ouvinte: a posicao e dada no referencial de quem ouve (0,0,0 = "de todo lado"). Assim
        // andar ou girar nao desloca a fonte entre um tick e outro (antes, ao circular o ponto o som pulava para um ouvido).
        this.relative = true;
        this.x = 0.0D;
        this.y = 0.0D;
        this.z = 0.0D;
        if (emissor != null) {
            ClientSom.ajustar(this);
        }
    }

    /** {@code onde} e um ponto do mundo; vira coordenadas do ouvinte (x direita, y cima, z atras). */
    void posicionar(Vec3 onde, float volume) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 o = camera.getPosition();
        double dx = onde.x - o.x;
        double dy = onde.y - o.y;
        double dz = onde.z - o.z;
        Vector3f frente = camera.getLookVector();
        Vector3f cima = camera.getUpVector();
        Vector3f esquerda = camera.getLeftVector();
        this.x = -(dx * esquerda.x() + dy * esquerda.y() + dz * esquerda.z());
        this.y = dx * cima.x() + dy * cima.y() + dz * cima.z();
        this.z = -(dx * frente.x() + dy * frente.y() + dz * frente.z());
        this.volume = volume;
    }

    void volume(float volume) {
        this.volume = volume;
    }

    /** Segundos do audio que ja foram entregues (aproximado: o OpenAL guarda um pouco a frente). */
    double segundoEntregue() {
        return fluxo.posicao / (double) audio.taxa;
    }

    @Override
    public WeighedSoundEvents resolve(SoundManager gerenciador) {
        this.sound = new Sound(LOCAL, ConstantFloat.of(1.0F), ConstantFloat.of(1.0F), 1, Sound.Type.FILE,
                true, false, 16);
        return new WeighedSoundEvents(LOCAL, null);
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary biblioteca, Sound som, boolean emLoop) {
        return CompletableFuture.completedFuture(fluxo);
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        vida++;
        if (emissor != null) {
            ClientSom.ajustar(this);
        }
    }

    void parar() {
        stop();
    }

    /** Entrega o PCM (mono, 16 bits) em pedacos, so entre {@code de} e {@code ate}; em loop emenda o fim no comeco. */
    private static final class Fluxo implements AudioStream {
        private final AudioDecodificado audio;
        private final int de;
        private final int ate;
        private final boolean loop;
        private final AudioFormat formato;
        /** Em amostras. */
        volatile int posicao;

        Fluxo(AudioDecodificado audio, int de, int ate, int comeco, boolean loop) {
            this.audio = audio;
            this.de = de;
            this.ate = ate;
            this.loop = loop;
            this.posicao = comeco;
            this.formato = new AudioFormat(audio.taxa, 16, 1, true, false);
        }

        @Override
        public AudioFormat getFormat() {
            return formato;
        }

        @Override
        public synchronized ByteBuffer read(int tamanho) {
            byte[] pcm = audio.pcm;
            int amostras = Math.max(1, tamanho / 2);
            if (!loop) {
                int resta = ate - posicao;
                if (resta <= 0) {
                    return null;
                }
                int n = Math.min(resta, amostras);
                ByteBuffer b = BufferUtils.createByteBuffer(n * 2);
                b.put(pcm, posicao * 2, n * 2).flip();
                posicao += n;
                return b;
            }
            ByteBuffer b = BufferUtils.createByteBuffer(amostras * 2);
            while (b.hasRemaining()) {
                if (posicao >= ate) {
                    posicao = de;
                }
                int n = Math.min(b.remaining() / 2, ate - posicao);
                b.put(pcm, posicao * 2, n * 2);
                posicao += n;
            }
            return b.flip();
        }

        @Override
        public void close() {
        }
    }
}
