"""Gera o video do menu que o csmp-core toca (sem WaterMedia, que nao roda no TLauncher).

O .mp4 do lider vira um arquivo .csmv: os quadros em JPEG mais o audio em OGG, tudo junto. O csmp-core
decodifica com a biblioteca stb que ja vem no Minecraft e usa a posicao do audio como relogio do video.

Precisa do ffmpeg do pacote Python imageio-ffmpeg. Rode de novo quando o video mudar:
    python Construcao/gerar-video-menu.py
"""
import os
import struct
import subprocess
import tempfile

import imageio_ffmpeg

RAIZ = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(RAIZ, "Pack-Direto", "config", "fancymenu", "assets")
VIDEO = os.path.join(ASSETS, "mainmenucspm2.mp4")
# imagem parada que o FancyMenu aponta: e por ela que o csmp-core reconhece o fundo (e o que aparece se falhar)
PARADA = os.path.join(ASSETS, "csmp-menu-video.png")

# destino, largura, altura, quadros por segundo, qualidade JPEG (menor = melhor)
VERSOES = [
    (os.path.join(RAIZ, "Pack-Direto", "config", "csmp", "menu.csmv"), 1920, 1080, 30, 3),
    (os.path.join(RAIZ, "Pack-Leve", "config", "csmp", "menu.csmv"), 1280, 720, 15, 4),
]

FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()


def ffmpeg(*args):
    subprocess.run([FFMPEG, "-v", "error", "-y", *args], check=True)


def gerar(destino, largura, altura, fps, qualidade):
    with tempfile.TemporaryDirectory() as tmp:
        ffmpeg("-i", VIDEO, "-an", "-vf", f"fps={fps},scale={largura}:{altura}:flags=lanczos",
               "-q:v", str(qualidade), "-pix_fmt", "yuvj420p", os.path.join(tmp, "%05d.jpg"))
        nomes = sorted(n for n in os.listdir(tmp) if n.endswith(".jpg"))
        quadros = [open(os.path.join(tmp, n), "rb").read() for n in nomes]
        # o audio sai com exatamente a duracao dos quadros, para a volta do video e a do som coincidirem
        ogg = os.path.join(tmp, "audio.ogg")
        ffmpeg("-i", VIDEO, "-vn", "-af", "apad", "-t", f"{len(quadros) / fps:.6f}",
               "-ac", "2", "-ar", "48000", "-c:a", "libvorbis", "-q:a", "5", ogg)
        audio = open(ogg, "rb").read()
    os.makedirs(os.path.dirname(destino), exist_ok=True)
    with open(destino, "wb") as f:
        # cabecalho em big-endian (lido com ByteBuffer no Java)
        f.write(b"CSMV" + struct.pack(">6i", 1, largura, altura, fps, len(quadros), len(audio)))
        f.write(struct.pack(f">{len(quadros)}i", *map(len, quadros)))
        for q in quadros:
            f.write(q)
        f.write(audio)
    print(f"{destino}: {largura}x{altura}, {len(quadros)} quadros a {fps}/s, "
          f"{os.path.getsize(destino) / 1e6:.1f} MB")


for versao in VERSOES:
    gerar(*versao)
ffmpeg("-i", VIDEO, "-frames:v", "1", "-vf", "scale=960:540:flags=lanczos", PARADA)
print(f"{PARADA}: {os.path.getsize(PARADA) / 1e3:.0f} KB")
