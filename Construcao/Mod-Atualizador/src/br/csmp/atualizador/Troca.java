package br.csmp.atualizador;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Programinha a parte, aberto pelo atualizador quando um arquivo esta em uso pelo jogo (por exemplo o Sodium, ou o
 * proprio atualizador): espera o jogo fechar e faz a troca. E copiado sozinho para uma pasta, por isso nao pode
 * depender de nenhuma outra classe nem ter classes internas.
 *
 * Uso: Troca [pid do jogo] [lista]. Cada linha da lista: "D\tdestino" (apagar) ou "A\torigem\tdestino" (colocar).
 */
public final class Troca {
    private Troca() {}

    public static void main(String[] args) throws Exception {
        ProcessHandle.of(Long.parseLong(args[0])).ifPresent(jogo -> jogo.onExit().join());
        Path lista = Path.of(args[1]);
        boolean tudo = true;
        for (String linha : Files.readAllLines(lista, StandardCharsets.UTF_8)) {
            String[] p = linha.split("\t");
            boolean feito = false;
            // o Windows pode demorar um pouco para soltar o arquivo
            for (int tentativa = 0; tentativa < 60 && !feito; tentativa++) {
                try {
                    if (p[0].equals("D")) {
                        Files.deleteIfExists(Path.of(p[1]));
                    } else {
                        Path destino = Path.of(p[2]);
                        Files.createDirectories(destino.getParent());
                        Files.move(Path.of(p[1]), destino, StandardCopyOption.REPLACE_EXISTING);
                    }
                    feito = true;
                } catch (IOException preso) {
                    System.out.println("Ainda nao deu: " + linha + " (" + preso + ")");
                    Thread.sleep(500);
                }
            }
            System.out.println((feito ? "Feito: " : "FALHOU: ") + linha);
            tudo &= feito;
        }
        if (tudo) Files.deleteIfExists(lista);
    }
}
