"""Gera um aero_cam_sync que sobe no Youer (servidor hibrido).

O ClipNetMixin injeta em "clip" sem dizer qual. No NeoForge so existe um; o Youer/Paper acrescenta outras
sobrecargas de clip no BlockGetter e a injecao falha nelas. Aqui o alvo passa a ser exatamente o clip original.

Uso:  python consertar.py <aero_cam_sync-1.4.0.jar> <saida.jar>
Licenca do mod original: MIT.
"""
import struct
import sys
import zipfile

CLASSE = "com/playsi/aero_cam_sync/mixins/ClipNetMixin.class"
ANTES = b"clip"
DEPOIS = b"clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"
TAMANHOS = {3: 4, 4: 4, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}


def trocar(dados):
    total = struct.unpack(">H", dados[8:10])[0]
    pos, indice, achados = 10, 1, []
    while indice < total:
        tag = dados[pos]
        if tag == 1:
            n = struct.unpack(">H", dados[pos + 1:pos + 3])[0]
            if dados[pos + 3:pos + 3 + n] == ANTES:
                achados.append((pos, n))
            pos += 3 + n
        elif tag in (5, 6):
            pos += 9
            indice += 1
        else:
            pos += 1 + TAMANHOS[tag]
        indice += 1
    if len(achados) != 1:
        raise SystemExit(f"esperava um texto 'clip' na classe, achei {len(achados)}: outra versao do mod, nada feito")
    pos, n = achados[0]
    return dados[:pos + 1] + struct.pack(">H", len(DEPOIS)) + DEPOIS + dados[pos + 3 + n:]


def main(entrada, saida):
    with zipfile.ZipFile(entrada) as origem, zipfile.ZipFile(saida, "w", zipfile.ZIP_DEFLATED) as destino:
        for item in origem.infolist():
            dados = origem.read(item)
            if item.filename == CLASSE:
                dados = trocar(dados)
            destino.writestr(item, dados)
    print("gerado:", saida)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
