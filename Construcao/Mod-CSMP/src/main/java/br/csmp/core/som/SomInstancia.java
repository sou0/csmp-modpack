package br.csmp.core.som;

import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;

/**
 * Um ponto de som tocando. Nao passa pelo sistema de recursos do jogo: entrega o PCM direto ao OpenAL (por streaming)
 * e calcula o volume a cada tick com a mesma curva que as esferas mostram, entao o que o OP ve e o que se ouve.
 * Categoria "Discos/Blocos musicais" no menu de volume.
 */
public final class SomInstancia extends AbstractTickableSoundInstance {
    private static final ResourceLocation LOCAL = ResourceLocation.fromNamespaceAndPath("csmp", "emissor_som");
    private static final SoundEvent EVENTO = SoundEvent.createVariableRangeEvent(LOCAL);

    final BlockPos bloco;
    final SomPonto ponto;
    final boolean teste;
    /** Ticks sem canal (esperando o atraso ou recusado pelo jogo); o ClientSom descarta depois de um tempo. */
    int semCanal;
    /** Ticks tocando. O aviso de "tocar" chega antes de o bloco aparecer ligado; da um respiro antes de conferir. */
    private int vida;
    private final AudioDecodificado audio;
    private final Vec3 centro;

    SomInstancia(BlockPos bloco, SomPonto ponto, AudioDecodificado audio, boolean teste) {
        super(EVENTO, SoundSource.RECORDS, SoundInstance.createUnseededRandom());
        this.bloco = bloco;
        this.ponto = ponto;
        this.audio = audio;
        this.teste = teste;
        this.centro = new Vec3(bloco.getX() + 0.5D + ponto.dx, bloco.getY() + 0.5D + ponto.dy, bloco.getZ() + 0.5D + ponto.dz);
        this.x = centro.x;
        this.y = centro.y;
        this.z = centro.z;
        this.pitch = ponto.velocidade;
        this.looping = false; // o loop e feito no proprio stream, sem buraco
        this.delay = 0;
        this.attenuation = SoundInstance.Attenuation.NONE; // a queda com a distancia e nossa
        this.volume = volumeAgora();
    }

    private float volumeAgora() {
        Minecraft mc = Minecraft.getInstance();
        Vec3 ouvido = mc.gameRenderer.getMainCamera().getPosition();
        return ponto.volumeEm(ouvido.distanceTo(centro));
    }

    @Override
    public WeighedSoundEvents resolve(SoundManager gerenciador) {
        this.sound = new Sound(LOCAL, ConstantFloat.of(1.0F), ConstantFloat.of(1.0F), 1, Sound.Type.FILE,
                true, false, 16);
        return new WeighedSoundEvents(LOCAL, null);
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary biblioteca, Sound som, boolean emLoop) {
        return CompletableFuture.completedFuture(new Fluxo(audio, ponto.repetir));
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        vida++;
        if (ponto.repetir && !teste && vida > 20 && !ClientSom.deveRepetir(bloco)) {
            stop();
            return;
        }
        this.volume = volumeAgora();
    }

    void parar() {
        stop();
    }

    /** Entrega o PCM em pedacos ao OpenAL; em loop, emenda o fim com o comeco. */
    private static final class Fluxo implements AudioStream {
        private final AudioDecodificado audio;
        private final boolean loop;
        private final AudioFormat formato;
        private int posicao;

        Fluxo(AudioDecodificado audio, boolean loop) {
            this.audio = audio;
            this.loop = loop;
            this.formato = new AudioFormat(audio.taxa, 16, 1, true, false);
        }

        @Override
        public AudioFormat getFormat() {
            return formato;
        }

        @Override
        public synchronized ByteBuffer read(int tamanho) {
            byte[] pcm = audio.pcm;
            if (pcm.length < 2) {
                return null;
            }
            tamanho = Math.max(2, tamanho & ~1);
            if (!loop) {
                int resta = pcm.length - posicao;
                if (resta <= 0) {
                    return null;
                }
                int n = Math.min(resta, tamanho) & ~1;
                ByteBuffer b = BufferUtils.createByteBuffer(n);
                b.put(pcm, posicao, n).flip();
                posicao += n;
                return b;
            }
            ByteBuffer b = BufferUtils.createByteBuffer(tamanho);
            while (b.hasRemaining()) {
                if (posicao >= pcm.length) {
                    posicao = 0;
                }
                int n = Math.min(b.remaining(), pcm.length - posicao);
                b.put(pcm, posicao, n);
                posicao += n;
            }
            return b.flip();
        }

        @Override
        public void close() {
        }
    }
}
