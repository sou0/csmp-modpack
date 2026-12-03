package br.csmp.core.menu;

import org.lwjgl.stb.STBImage;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Arquivo .csmv (feito por Construcao/gerar-video-menu.py): quadros em JPEG mais o audio em OGG. So usa a stb que
 * ja vem no Minecraft: nenhum programa de video, nada para baixar, funciona no TLauncher.
 */
final class PacoteVideo {
    final int largura;
    final int altura;
    final int fps;
    final int quadros;
    /** Audio ja decodificado (16 bits); fica na memoria para recriar o som se o dispositivo de audio mudar. */
    final ShortBuffer audio;
    final int canais;
    final int taxa;

    private final byte[] arquivo;
    private final int[] inicio;
    private final int[] tamanho;

    private PacoteVideo(byte[] arquivo) throws IOException {
        this.arquivo = arquivo;
        ByteBuffer b = ByteBuffer.wrap(arquivo);
        if (arquivo.length < 28 || b.getInt() != 0x43534D56 /* CSMV */ || b.getInt() != 1) {
            throw new IOException("arquivo de video desconhecido");
        }
        largura = b.getInt();
        altura = b.getInt();
        fps = b.getInt();
        quadros = b.getInt();
        int tamanhoAudio = b.getInt();
        if (largura <= 0 || altura <= 0 || fps <= 0 || quadros <= 0 || tamanhoAudio <= 0) {
            throw new IOException("cabecalho do video invalido");
        }
        inicio = new int[quadros];
        tamanho = new int[quadros];
        long posicao = 28L + 4L * quadros;
        for (int i = 0; i < quadros; i++) {
            tamanho[i] = b.getInt();
            inicio[i] = (int) posicao;
            posicao += tamanho[i];
        }
        if (posicao + tamanhoAudio != arquivo.length) throw new IOException("arquivo de video incompleto");

        ByteBuffer ogg = MemoryUtil.memAlloc(tamanhoAudio);
        try (MemoryStack pilha = MemoryStack.stackPush()) {
            ogg.put(arquivo, (int) posicao, tamanhoAudio).flip();
            IntBuffer c = pilha.mallocInt(1);
            IntBuffer t = pilha.mallocInt(1);
            audio = STBVorbis.stb_vorbis_decode_memory(ogg, c, t);
            if (audio == null) throw new IOException("nao deu para abrir o audio do video");
            canais = c.get(0);
            taxa = t.get(0);
        } finally {
            MemoryUtil.memFree(ogg);
        }
    }

    static PacoteVideo abrir(Path caminho) throws IOException {
        return new PacoteVideo(Files.readAllBytes(caminho));
    }

    double duracao() {
        return (double) quadros / fps;
    }

    /** Quadro decodificado em RGBA. Quem recebe libera com {@code STBImage.stbi_image_free}. */
    ByteBuffer decodificar(int numero) throws IOException {
        ByteBuffer jpeg = MemoryUtil.memAlloc(tamanho[numero]);
        try (MemoryStack pilha = MemoryStack.stackPush()) {
            jpeg.put(arquivo, inicio[numero], tamanho[numero]).flip();
            IntBuffer l = pilha.mallocInt(1);
            IntBuffer a = pilha.mallocInt(1);
            IntBuffer c = pilha.mallocInt(1);
            ByteBuffer pixels = STBImage.stbi_load_from_memory(jpeg, l, a, c, 4);
            if (pixels == null) throw new IOException("quadro " + numero + ": " + STBImage.stbi_failure_reason());
            if (l.get(0) != largura || a.get(0) != altura) {
                STBImage.stbi_image_free(pixels);
                throw new IOException("quadro " + numero + " com tamanho diferente");
            }
            return pixels;
        } finally {
            MemoryUtil.memFree(jpeg);
        }
    }
}
