package br.csmp.core.som;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import net.minecraft.client.sounds.JOrbisAudioStream;

/**
 * Um audio ja decodificado: PCM 16 bits, mono (o OpenAL so posiciona no espaco sons mono), na taxa original.
 * OGG usa o decodificador do proprio jogo; MP3 o do Simple Voice Chat (ja esta no pack); WAV o do Java.
 */
public final class AudioDecodificado {
    /** Ate 10 minutos: mais que isso pesa demais na memoria (cada minuto a 48 kHz sao ~5,5 MB). */
    private static final int SEGUNDOS_MAX = 10 * 60;

    /** Amostras de 16 bits, little-endian, mono. */
    final byte[] pcm;
    final int taxa;

    private AudioDecodificado(byte[] pcm, int taxa) {
        this.pcm = pcm;
        this.taxa = taxa;
    }

    public double segundos() {
        return pcm.length / 2.0D / taxa;
    }

    private float[] picos;

    /** Onda resumida para o editor: 1024 picos (0..1), calculados uma vez. */
    synchronized float[] picos() {
        if (picos == null) {
            int n = 1024;
            float[] p = new float[n];
            int total = pcm.length / 2;
            float max = 1.0F;
            for (int i = 0; i < n; i++) {
                int de = (int) ((long) total * i / n);
                int ate = (int) ((long) total * (i + 1) / n);
                int pico = 0;
                // nao precisa de toda amostra para achar o pico de um pedaco
                int passo = Math.max(1, (ate - de) / 256);
                for (int s = de; s < ate; s += passo) {
                    int v = Math.abs((short) ((pcm[s * 2] & 0xFF) | (pcm[s * 2 + 1] << 8)));
                    if (v > pico) {
                        pico = v;
                    }
                }
                p[i] = pico;
                max = Math.max(max, pico);
            }
            for (int i = 0; i < n; i++) {
                p[i] /= max;
            }
            picos = p;
        }
        return picos;
    }

    public static AudioDecodificado de(byte[] dados) throws IOException {
        String tipo = ServerSom.tipo(dados);
        if (tipo == null) {
            throw new IOException("formato desconhecido");
        }
        return switch (tipo) {
            case "ogg" -> ogg(dados);
            case "mp3" -> mp3(dados);
            default -> wav(dados);
        };
    }

    private static AudioDecodificado ogg(byte[] dados) throws IOException {
        try (JOrbisAudioStream ogg = new JOrbisAudioStream(new ByteArrayInputStream(dados))) {
            ByteBuffer bruto = ogg.readAll();
            AudioFormat f = ogg.getFormat();
            bruto.order(f.isBigEndian() ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
            short[] amostras = new short[bruto.remaining() / 2];
            bruto.asShortBuffer().get(amostras);
            return mono(amostras, f.getChannels(), (int) f.getSampleRate());
        }
    }

    /** Usa o lame4j que vem dentro do Simple Voice Chat (a mesma biblioteca nativa que ele usa para MP3). */
    private static AudioDecodificado mp3(byte[] dados) throws IOException {
        de.maxhenkel.lame4j.DecodedAudio audio;
        try {
            audio = de.maxhenkel.lame4j.Mp3Decoder.decode(new ByteArrayInputStream(dados));
        } catch (de.maxhenkel.lame4j.UnknownPlatformException | LinkageError e) {
            throw new IOException("MP3 nao suportado neste computador (use .ogg)", e);
        }
        return mono(audio.getSamples(), audio.getChannelCount(), audio.getSampleRate());
    }

    private static AudioDecodificado wav(byte[] dados) throws IOException {
        try (AudioInputStream original = AudioSystem.getAudioInputStream(new BufferedInputStream(new ByteArrayInputStream(dados)))) {
            AudioFormat f = original.getFormat();
            AudioFormat alvo = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, f.getSampleRate(), 16,
                    f.getChannels(), f.getChannels() * 2, f.getSampleRate(), false);
            try (AudioInputStream convertido = AudioSystem.getAudioInputStream(alvo, original)) {
                byte[] bytes = convertido.readAllBytes();
                short[] amostras = new short[bytes.length / 2];
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(amostras);
                return mono(amostras, f.getChannels(), (int) f.getSampleRate());
            }
        } catch (UnsupportedAudioFileException | IllegalArgumentException e) {
            throw new IOException("WAV nao suportado (use PCM 8 ou 16 bits)", e);
        }
    }

    private static AudioDecodificado mono(short[] amostras, int canais, int taxa) throws IOException {
        if (canais < 1 || taxa < 1000) {
            throw new IOException("audio invalido");
        }
        int quadros = Math.min(amostras.length / canais, SEGUNDOS_MAX * taxa);
        ByteBuffer saida = ByteBuffer.allocate(quadros * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < quadros; i++) {
            int soma = 0;
            for (int c = 0; c < canais; c++) {
                soma += amostras[i * canais + c];
            }
            saida.putShort((short) (soma / canais));
        }
        return new AudioDecodificado(saida.array(), taxa);
    }
}
