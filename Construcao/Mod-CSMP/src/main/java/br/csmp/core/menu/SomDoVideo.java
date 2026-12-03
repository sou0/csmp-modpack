package br.csmp.core.menu;

import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;

/**
 * O audio do video numa fonte OpenAL propria, em repeticao. A posicao dela e o relogio do video, entao imagem e som
 * nao tem como se separar. Se o jogo trocar de dispositivo de audio (contexto novo), a fonte e recriada do ponto.
 */
final class SomDoVideo {
    private final PacoteVideo video;
    private long contexto;
    private int fonte;
    private int buffer;
    private boolean falhou;

    SomDoVideo(PacoteVideo video) {
        this.video = video;
    }

    /** Toca (ou continua) com o volume dado. Devolve a posicao em segundos, ou -1 se nao ha som agora. */
    double tocar(float volume, double retomarEm) {
        long atual = ALC10.alcGetCurrentContext();
        if (atual == 0L) return -1;
        if (atual != contexto) {
            // os numeros antigos pertenciam a outro contexto: so esquece
            contexto = atual;
            fonte = 0;
            falhou = false;
        }
        if (falhou) return -1;
        if (fonte == 0 && !criar(retomarEm)) return -1;
        AL10.alSourcef(fonte, AL10.AL_GAIN, volume);
        if (AL10.alGetSourcei(fonte, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) AL10.alSourcePlay(fonte);
        return AL10.alGetSourcef(fonte, AL11.AL_SEC_OFFSET);
    }

    void pausar() {
        if (fonte != 0 && ALC10.alcGetCurrentContext() == contexto) AL10.alSourcePause(fonte);
    }

    private boolean criar(double retomarEm) {
        AL10.alGetError();
        buffer = AL10.alGenBuffers();
        AL10.alBufferData(buffer, video.canais == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16,
                video.audio, video.taxa);
        fonte = AL10.alGenSources();
        AL10.alSourcei(fonte, AL10.AL_BUFFER, buffer);
        AL10.alSourcei(fonte, AL10.AL_LOOPING, AL10.AL_TRUE);
        AL10.alSourcei(fonte, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
        AL10.alSource3f(fonte, AL10.AL_POSITION, 0F, 0F, 0F);
        AL10.alSourcef(fonte, AL11.AL_SEC_OFFSET, (float) (retomarEm % video.duracao()));
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            falhou = true;
            fonte = 0;
            return false;
        }
        return true;
    }
}
