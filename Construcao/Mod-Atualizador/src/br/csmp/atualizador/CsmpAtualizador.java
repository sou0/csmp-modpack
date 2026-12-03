package br.csmp.atualizador;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.progress.ProgressMeter;
import net.neoforged.fml.loading.progress.StartupNotificationManager;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Atualiza o modpack sozinho quando o jogo abre, sem CSMP.exe. O NeoForge roda isto ANTES de olhar a pasta mods
 * (somos um "localizador de mods" com a maior prioridade), entao o que for baixado ja carrega na mesma abertura.
 *
 * A pasta e a que o proprio launcher disse que e a do jogo (qualquer launcher, qualquer lugar): nada de caminho fixo.
 * Sem internet ou com qualquer erro, o jogo abre normalmente com o que ja tem.
 */
public final class CsmpAtualizador implements IModFileCandidateLocator {
    private static final Logger LOG = LoggerFactory.getLogger("csmp-atualizador");
    private static final String REPOSITORIO = "https://raw.githubusercontent.com/sou0/csmp-modpack/main/";
    /** Depois de tantas aberturas sem conseguir trocar os mesmos arquivos, deixa o jogador entrar assim mesmo. */
    private static final int MAXIMO_DE_REABERTURAS = 2;

    @Override
    public int getPriority() {
        return HIGHEST_SYSTEM_PRIORITY + 1000;
    }

    @Override
    public void findCandidates(ILaunchContext contexto, IDiscoveryPipeline mods) {
        // no servidor quem manda nos arquivos e quem cuida dele (o "servidor=true" e so para teste)
        if (FMLLoader.getDist() == Dist.DEDICATED_SERVER && !Boolean.getBoolean("csmp.atualizador.servidor")) return;
        Tela tela = new Tela();
        try {
            rodar(mods, tela);
        } catch (IOException | RuntimeException | LinkageError e) {
            LOG.warn("Nao deu para atualizar agora; o jogo abre com o que ja tem. Motivo: {}", e.getMessage(), e);
            tela.mensagem("CSMP: sem atualizacao agora (veja o log)");
        } finally {
            tela.fechar();
        }
    }

    private void rodar(IDiscoveryPipeline mods, Tela tela) throws IOException {
        Path jogo = FMLPaths.GAMEDIR.get().toAbsolutePath().normalize();
        Path pastaMods = FMLPaths.MODSDIR.get().toAbsolutePath().normalize();
        LOG.info("Pasta do jogo: {} | mods: {}", jogo, pastaMods);
        var versoes = FMLLoader.versionInfo();
        String base = System.getProperty("csmp.atualizador.base", REPOSITORIO);
        Sincronia.Resultado r = new Sincronia(jogo, pastaMods, base, versoes.mcVersion(), tela).atualizar();
        if (r.desligado) {
            LOG.info("Atualizacao desligada em {}", jogo.resolve(Sincronia.OPCOES));
            return;
        }
        LOG.info("Pack {}{}: {} baixado(s), {} apagado(s), {} config(s) suas mantidas.", r.versao,
                r.leve ? " (leve)" : "", r.baixados, r.apagados, r.mantidos);
        if (menor(versoes.neoForgeVersion(), r.neoForge)) {
            mods.addIssue(ModLoadingIssue.warning("CSMP: este pack pede o NeoForge " + r.neoForge + " ou mais novo, e voce esta no "
                    + versoes.neoForgeVersion() + ". Troque a versao no launcher."));
        }
        Path tentativas = jogo.resolve(Sincronia.PREPARO).resolve("tentativas.txt");
        if (r.depois.isEmpty()) return;

        String quais = String.join(", ", r.depois.stream().map(d -> d.destino().getFileName().toString()).sorted().distinct().toList());
        int vezes = vezes(tentativas, quais);
        agendar(jogo, r.depois);
        LOG.info("Ficaram para quando o jogo fechar ({}a vez): {}", vezes, quais);
        if (vezes <= MAXIMO_DE_REABERTURAS) {
            mods.addIssue(ModLoadingIssue.error("CSMP atualizado! Feche o jogo e abra de novo para terminar a atualizacao."));
        } else {
            mods.addIssue(ModLoadingIssue.warning("CSMP: nao consegui trocar estes arquivos: " + quais
                    + ". Rode o CSMP.exe com o jogo fechado ou avise o pessoal do CSMP."));
        }
    }

    /** Abre o programinha Troca, que espera este jogo fechar e coloca os arquivos que estavam em uso. */
    private static void agendar(Path jogo, List<Sincronia.Depois> depois) throws IOException {
        Path preparo = jogo.resolve(Sincronia.PREPARO);
        Path classe = preparo.resolve("troca/br/csmp/atualizador/Troca.class");
        Files.createDirectories(classe.getParent());
        try (InputStream entrada = Troca.class.getResourceAsStream("Troca.class")) {
            if (entrada == null) throw new IOException("nao achei o programa de troca dentro do atualizador");
            Files.copy(entrada, classe, StandardCopyOption.REPLACE_EXISTING);
        }
        List<String> linhas = new ArrayList<>();
        for (Sincronia.Depois d : depois) {
            if (d.origem() == null) linhas.add("D\t" + d.destino());
        }
        for (Sincronia.Depois d : depois) {
            if (d.origem() != null) linhas.add("A\t" + d.origem() + "\t" + d.destino());
        }
        Path lista = preparo.resolve("troca.txt");
        Files.write(lista, linhas, StandardCharsets.UTF_8);
        String java = ProcessHandle.current().info().command().orElse("java");
        ProcessBuilder processo = new ProcessBuilder(java, "-Xmx64m", "-cp", preparo.resolve("troca").toString(),
                "br.csmp.atualizador.Troca", Long.toString(ProcessHandle.current().pid()), lista.toString());
        processo.directory(jogo.toFile());
        processo.redirectErrorStream(true);
        processo.redirectOutput(preparo.resolve("troca.log").toFile());
        processo.start();
    }

    private static int vezes(Path arquivo, String quais) throws IOException {
        int antes = 0;
        if (Files.isRegularFile(arquivo)) {
            List<String> linhas = Files.readAllLines(arquivo, StandardCharsets.UTF_8);
            if (linhas.size() >= 2 && linhas.get(1).equals(quais)) {
                try {
                    antes = Integer.parseInt(linhas.get(0).trim());
                } catch (NumberFormatException estragado) {
                    antes = 0;
                }
            }
        }
        Files.createDirectories(arquivo.getParent());
        Files.write(arquivo, List.of(Integer.toString(antes + 1), quais), StandardCharsets.UTF_8);
        return antes + 1;
    }

    /** "21.1.200" e menor que "21.1.267". */
    static boolean menor(String tem, String precisa) {
        String[] a = tem.split("[.\\-]");
        String[] b = precisa.split("[.\\-]");
        for (int i = 0; i < Math.min(3, Math.min(a.length, b.length)); i++) {
            try {
                int x = Integer.parseInt(a[i]);
                int y = Integer.parseInt(b[i]);
                if (x != y) return x < y;
            } catch (NumberFormatException estranho) {
                return false;
            }
        }
        return false;
    }

    /** O que aparece na tela de carregamento do NeoForge. */
    private static final class Tela implements Sincronia.Aviso {
        private ProgressMeter barra;

        @Override
        public void mensagem(String texto) {
            StartupNotificationManager.addModMessage(texto);
        }

        @Override
        public synchronized void progresso(long feito, long total, String texto) {
            if (barra == null) barra = StartupNotificationManager.addProgressBar("CSMP", 1000);
            barra.setAbsolute((int) Math.min(1000, feito * 1000 / Math.max(1, total)));
            barra.label(texto);
        }

        @Override
        public void registro(String texto) {
            LOG.info(texto);
        }

        synchronized void fechar() {
            if (barra != null) {
                barra.complete();
                barra = null;
            }
        }
    }
}
