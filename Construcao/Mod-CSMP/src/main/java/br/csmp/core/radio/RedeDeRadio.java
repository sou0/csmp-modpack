package br.csmp.core.radio;

import br.csmp.core.CsmpMod;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.AudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.LocationalAudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.StaticAudioChannel;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A rede de radio por cima do Simple Voice Chat.
 * <ul>
 *   <li>Transmite quem fala a ate {@link #PERTO_DO_MICROFONE} blocos de uma base com o microfone aberto. O microfone
 *       e aberto no painel da base e fecha sozinho quando nao ha ninguem perto dela (nem depois de reiniciar).</li>
 *   <li>Cada base da frequencia toca o que passa no alto-falante (som de posicao, ate 14 blocos).</li>
 *   <li>Os operadores ouvem todas as frequencias, onde estiverem (pedido do lider, 29/12).</li>
 * </ul>
 * A voz sai limpa e clara, com um eco longo de templo. Ao comecar toca um sininho e, ao soltar, o eco termina com
 * outro, mais grave.
 * <p>
 * As posicoes so sao lidas no tick do servidor (num retrato); a linha de voz so le o retrato.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class RedeDeRadio {
    private static final double PERTO_DO_MICROFONE = 6.0D;
    /** Sem ninguem a esta distancia, o microfone fecha sozinho. */
    private static final double ABANDONADA = 16.0D;
    private static final double PERTO_DE_QUEM_FALA = 20.0D;
    private static final float ALCANCE_DO_ALTO_FALANTE = 14.0F;
    private static final String CATEGORIA = "csmp_radio";
    private static final int AMOSTRAS = 960;          // 20 ms a 48 kHz
    private static final long SILENCIO_MS = 160L;     // sem pacote ha tanto tempo: a transmissao acabou
    private static final int ECO = 10560;             // 220 ms
    private static final int QUADROS_FINAIS = 25;     // 500 ms

    private record Ouvinte(UUID id, ResourceKey<Level> dim, double x, double y, double z, int transmite) {
    }

    private record Antena(ResourceKey<Level> dim, BlockPos pos, int freq, boolean ouvida) {
    }

    private record Retrato(Map<UUID, Ouvinte> jogadores, List<Antena> bases, List<Ouvinte> operadores) {
    }

    private static volatile Retrato retrato = new Retrato(Map.of(), List.of(), List.of());
    private static volatile MinecraftServer servidor;
    private static volatile boolean categoriaRegistrada;

    /** O estado de quem esta transmitindo (a voz e processada em sequencia, entao cada um tem o seu). */
    private static final class Transmissao {
        final UUID id;
        OpusDecoder decodificador;
        OpusEncoder codificador;
        final float[] eco = new float[ECO];
        int ecoPos;
        float passaAltaX;
        float passaAltaY;
        int sino;
        volatile long ultimo;
        int freq;
        boolean aberta;
        final Map<String, AudioChannel> canais = new HashMap<>();
        final Set<String> destinos = new HashSet<>();
        long avisouMs;

        Transmissao(UUID id) {
            this.id = id;
        }
    }

    private static final Map<UUID, Transmissao> TRANSMISSOES = new ConcurrentHashMap<>();

    /** Bases com o microfone aberto agora (dimensao + posicao). So na memoria: ao reiniciar, todas voltam fechadas. */
    private static final Set<String> MICROFONES = ConcurrentHashMap.newKeySet();

    private RedeDeRadio() {}

    /** Abre ou fecha o microfone de uma base. Devolve true se mudou. */
    public static boolean microfone(ResourceKey<Level> dim, BlockPos pos, boolean aberto) {
        String chave = BasesDeRadio.chave(dim, pos);
        return aberto ? MICROFONES.add(chave) : MICROFONES.remove(chave);
    }

    public static boolean microfoneAberto(ResourceKey<Level> dim, BlockPos pos) {
        return MICROFONES.contains(BasesDeRadio.chave(dim, pos));
    }

    // ------------------------------------------------------------------ retrato (tick do servidor)

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        MinecraftServer s = evento.getServer();
        servidor = s;
        if (s.getTickCount() % 5 != 0) {
            fecharSilenciosas();
            return;
        }
        Map<UUID, Ouvinte> jogadores = MICROFONES.isEmpty() ? Map.of() : quemTransmite(s);
        List<Antena> bases = new ArrayList<>();
        List<Ouvinte> operadores = new ArrayList<>();
        if (!jogadores.isEmpty()) {
            for (ServerPlayer j : s.getPlayerList().getPlayers()) {
                if (j.hasPermissions(2)) {
                    operadores.add(new Ouvinte(j.getUUID(), j.level().dimension(), j.getX(), j.getEyeY(), j.getZ(), -1));
                }
            }
            for (BasesDeRadio.Base b : BasesDeRadio.de(s).todas()) {
                ServerLevel nivel = s.getLevel(b.dimensao());
                boolean ouvida = false;
                if (nivel != null) {
                    double raio = ALCANCE_DO_ALTO_FALANTE + 2.0D;
                    for (ServerPlayer j : nivel.players()) {
                        if (j.distanceToSqr(b.pos().getCenter()) < raio * raio) {
                            ouvida = true;
                            break;
                        }
                    }
                }
                bases.add(new Antena(b.dimensao(), b.pos(), b.freq(), ouvida));
            }
        }
        retrato = new Retrato(Map.copyOf(jogadores), List.copyOf(bases), List.copyOf(operadores));
        fecharSilenciosas();
    }

    /** Quem esta ao lado de uma base com o microfone aberto; de quebra, fecha o das bases abandonadas. */
    private static Map<UUID, Ouvinte> quemTransmite(MinecraftServer s) {
        Map<UUID, Ouvinte> jogadores = new HashMap<>();
        for (BasesDeRadio.Base b : BasesDeRadio.de(s).todas()) {
            if (!microfoneAberto(b.dimensao(), b.pos())) {
                continue;
            }
            ServerLevel nivel = s.getLevel(b.dimensao());
            boolean alguem = false;
            if (nivel != null) {
                for (ServerPlayer j : nivel.players()) {
                    double longe = j.distanceToSqr(b.pos().getCenter());
                    if (j.isSpectator() || longe > ABANDONADA * ABANDONADA) {
                        continue;
                    }
                    alguem = true;
                    if (longe <= PERTO_DO_MICROFONE * PERTO_DO_MICROFONE) {
                        jogadores.putIfAbsent(j.getUUID(), new Ouvinte(j.getUUID(), j.level().dimension(), j.getX(), j.getEyeY(),
                                j.getZ(), b.freq()));
                    }
                }
            }
            if (!alguem) {
                microfone(b.dimensao(), b.pos(), false);
            }
        }
        return jogadores;
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        for (Transmissao t : TRANSMISSOES.values()) {
            fechar(t);
        }
        TRANSMISSOES.clear();
        MICROFONES.clear();
        retrato = new Retrato(Map.of(), List.of(), List.of());
        servidor = null;
        categoriaRegistrada = false;
    }

    public static void esquecer(UUID jogador) {
        Transmissao t = TRANSMISSOES.remove(jogador);
        if (t != null) {
            fechar(t);
        }
        // quem saiu volta com outra conexao: os canais que iam para ele nao servem mais
        for (Transmissao outra : TRANSMISSOES.values()) {
            synchronized (outra) {
                outra.canais.remove("m:" + jogador);
            }
        }
    }

    private static void fechar(Transmissao t) {
        synchronized (t) {
            if (t.decodificador != null) {
                t.decodificador.close();
            }
            if (t.codificador != null) {
                t.codificador.close();
            }
            t.canais.clear();
        }
    }

    // ------------------------------------------------------------------ voz (linha do voice chat)

    /** Chamado para cada pacote de microfone. Nao cancela a voz normal: o radio e um caminho a mais. */
    public static void microfone(VoicechatServerApi voz, MicrophonePacketEvent evento) {
        VoicechatConnection origem = evento.getSenderConnection();
        MinecraftServer s = servidor;
        if (voz == null || origem == null || s == null) {
            return;
        }
        Retrato r = retrato;
        UUID id = origem.getPlayer().getUuid();
        Ouvinte quem = r.jogadores().get(id);
        if (quem == null || quem.transmite() < 0) {
            return;
        }
        falar(voz, s, r, quem, evento);
    }

    /** No lugar da frequencia: a telepatia dos Arautos. */
    private static final int MENTE = -7;

    /** A voz de um Arauto com a telepatia ligada vai so para os outros Arautos. Devolve true se foi por aqui. */
    public static boolean telepatia(VoicechatServerApi voz, MicrophonePacketEvent evento) {
        VoicechatConnection origem = evento.getSenderConnection();
        MinecraftServer s = servidor;
        if (voz == null || origem == null || s == null) {
            return false;
        }
        UUID id = origem.getPlayer().getUuid();
        if (!br.csmp.core.arauto.Telepatia.ligada(id)) {
            return false;
        }
        falar(voz, s, retrato, new Ouvinte(id, Level.OVERWORLD, 0.0D, 0.0D, 0.0D, MENTE), evento);
        return true;
    }

    private static void falar(VoicechatServerApi voz, MinecraftServer s, Retrato r, Ouvinte quem, MicrophonePacketEvent evento) {
        UUID id = quem.id();
        byte[] opus = evento.getPacket().getOpusEncodedData();
        if (opus == null || opus.length == 0) {
            return;
        }
        registrarCategoria(voz);
        Transmissao t = TRANSMISSOES.computeIfAbsent(id, Transmissao::new);
        synchronized (t) {
            if (t.decodificador == null || t.decodificador.isClosed()) {
                t.decodificador = voz.createDecoder();
            }
            if (t.codificador == null || t.codificador.isClosed()) {
                t.codificador = voz.createEncoder();
            }
            long agora = System.currentTimeMillis();
            boolean comeco = !t.aberta || t.freq != quem.transmite();
            t.aberta = true;
            t.freq = quem.transmite();
            t.ultimo = agora;
            short[] entrada = t.decodificador.decode(opus);
            if (entrada == null || entrada.length == 0) {
                return;
            }
            short[] saida = efeito(t, entrada, comeco);
            byte[] pronto = t.codificador.encode(saida);
            if (t.freq == MENTE) {
                enviarMente(voz, t, pronto);
            } else {
                enviar(voz, s, r, t, quem, pronto);
            }
            if (agora - t.avisouMs > 1500L) {
                t.avisouMs = agora;
                int freq = t.freq;
                s.execute(() -> {
                    ServerPlayer j = s.getPlayerList().getPlayer(id);
                    if (j != null) {
                        j.displayClientMessage(freq == MENTE
                                ? Component.literal("Só os Arautos ouvem você.").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC)
                                : Component.literal("✦ Sua voz passa pela luz · " + Frequencia.texto(freq)).withStyle(ChatFormatting.GOLD), true);
                    }
                });
            }
        }
    }

    private static void enviar(VoicechatServerApi voz, MinecraftServer s, Retrato r, Transmissao t, Ouvinte quem, byte[] opus) {
        int freq = t.freq;
        t.destinos.clear();
        // alto-falantes das bases
        int bases = 0;
        for (Antena a : r.bases()) {
            if (a.freq() != freq || bases >= 12) {
                continue;
            }
            if (a.dim() == quem.dim()) {
                double dx = a.pos().getX() + 0.5D - quem.x(), dz = a.pos().getZ() + 0.5D - quem.z();
                if (dx * dx + dz * dz < PERTO_DE_QUEM_FALA * PERTO_DE_QUEM_FALA) {
                    continue;
                }
            }
            ServerLevel nivel = s.getLevel(a.dim());
            if (nivel == null || !a.ouvida()) {
                continue;
            }
            bases++;
            String chave = "b:" + BasesDeRadio.chave(a.dim(), a.pos());
            t.destinos.add(chave);
            AudioChannel canal = t.canais.get(chave);
            if (canal == null || canal.isClosed()) {
                LocationalAudioChannel alto = voz.createLocationalAudioChannel(idDoCanal(t.id, chave), voz.fromServerLevel(nivel),
                        voz.createPosition(a.pos().getX() + 0.5D, a.pos().getY() + 0.6D, a.pos().getZ() + 0.5D));
                if (alto == null) {
                    continue;
                }
                alto.setDistance(ALCANCE_DO_ALTO_FALANTE);
                alto.setCategory(CATEGORIA);
                canal = alto;
                t.canais.put(chave, canal);
            }
            canal.send(opus);
        }
        for (Ouvinte op : r.operadores()) {
            if (!jaOuve(r, freq, quem, op)) {
                paraCabeca(voz, t, op.id(), opus);
            }
        }
    }

    /** O operador ao lado de quem fala, ou de um cristal que toca esta fala, ja ouve: direto na cabeca ficaria dobrado. */
    private static boolean jaOuve(Retrato r, int freq, Ouvinte quem, Ouvinte op) {
        if (op.dim() == quem.dim() && perto(op, quem.x(), quem.y(), quem.z(), PERTO_DE_QUEM_FALA)) {
            return true;
        }
        for (Antena a : r.bases()) {
            if (a.freq() == freq && a.dim() == op.dim() && perto(op, a.pos().getX() + 0.5D, a.pos().getY() + 0.6D,
                    a.pos().getZ() + 0.5D, ALCANCE_DO_ALTO_FALANTE)) {
                return true;
            }
        }
        return false;
    }

    private static boolean perto(Ouvinte o, double x, double y, double z, double raio) {
        double dx = o.x() - x, dy = o.y() - y, dz = o.z() - z;
        return dx * dx + dy * dy + dz * dz < raio * raio;
    }

    /** Direto na cabeca de cada Arauto (e dos operadores), sem lugar de onde vem. */
    private static void enviarMente(VoicechatServerApi voz, Transmissao t, byte[] opus) {
        t.destinos.clear();
        for (UUID outro : br.csmp.core.arauto.Telepatia.ouvintes()) {
            paraCabeca(voz, t, outro, opus);
        }
    }

    private static void paraCabeca(VoicechatServerApi voz, Transmissao t, UUID outro, byte[] opus) {
        if (outro.equals(t.id)) {
            return;
        }
        VoicechatConnection conexao = voz.getConnectionOf(outro);
        if (conexao == null || !conexao.isConnected() || conexao.isDisabled()) {
            return;
        }
        String chave = "m:" + outro;
        t.destinos.add(chave);
        AudioChannel canal = t.canais.get(chave);
        if (canal == null || canal.isClosed()) {
            StaticAudioChannel mente = voz.createStaticAudioChannel(idDoCanal(t.id, chave));
            if (mente == null) {
                return;
            }
            mente.addTarget(conexao);
            mente.setBypassGroupIsolation(true);
            mente.setCategory(CATEGORIA);
            canal = mente;
            t.canais.put(chave, canal);
        }
        canal.send(opus);
    }

    private static UUID idDoCanal(UUID fonte, String destino) {
        return UUID.nameUUIDFromBytes(("csmp-radio|" + fonte + "|" + destino).getBytes(StandardCharsets.UTF_8));
    }

    private static void registrarCategoria(VoicechatServerApi voz) {
        if (categoriaRegistrada) {
            return;
        }
        categoriaRegistrada = true;
        try {
            voz.registerVolumeCategory(voz.volumeCategoryBuilder()
                    .setId(CATEGORIA)
                    .setName("Voz da Pureza")
                    .setDescription("Vozes que chegam pelos cristais")
                    .build());
        } catch (Throwable ignorado) {
            // versao antiga do voice chat: toca sem categoria propria
        }
    }

    // ------------------------------------------------------------------ fim da transmissao

    /** Quem parou de falar: o eco termina e toca o sino (ou, na telepatia, o grito) de fim (25 quadros = 500 ms). */
    private static void fecharSilenciosas() {
        if (TRANSMISSOES.isEmpty()) {
            return;
        }
        long agora = System.currentTimeMillis();
        for (Transmissao t : TRANSMISSOES.values()) {
            if (!t.aberta || agora - t.ultimo < SILENCIO_MS) {
                continue;
            }
            synchronized (t) {
                if (!t.aberta || t.codificador == null || t.codificador.isClosed()) {
                    t.aberta = false;
                    continue;
                }
                t.aberta = false;
                for (int q = 0; q < QUADROS_FINAIS; q++) {
                    short[] quadro = rabo(t, q);
                    byte[] pronto = t.codificador.encode(quadro);
                    for (String chave : t.destinos) {
                        AudioChannel canal = t.canais.get(chave);
                        if (canal != null && !canal.isClosed()) {
                            canal.send(pronto);
                        }
                    }
                }
                t.codificador.resetState();
                for (String chave : t.destinos) {
                    AudioChannel canal = t.canais.get(chave);
                    if (canal != null && !canal.isClosed()) {
                        canal.flush();
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ o som da luz

    private static short[] efeito(Transmissao t, short[] entrada, boolean comeco) {
        short[] saida = new short[entrada.length];
        if (comeco) {
            t.sino = 0;
        }
        for (int i = 0; i < entrada.length; i++) {
            float x = entrada[i] / 32768.0F;
            // passa-altas em ~180 Hz: a voz fica leve, sem perder o brilho
            float alta = 0.977F * (t.passaAltaY + x - t.passaAltaX);
            t.passaAltaX = x;
            t.passaAltaY = alta;
            float s = (float) Math.tanh(alta * 1.15F) * 0.82F;
            if (t.freq == MENTE) {
                if (t.sino < GRITO) {
                    s += grito(t.sino++, false);
                }
            } else if (t.sino < SINO) {
                s += sino(t.sino++, 1320.0D) * 0.5F;
            }
            saida[i] = paraAmostra(comEco(t, s));
        }
        return saida;
    }

    private static final int SINO = 9600;   // 200 ms

    /** Um sininho: a nota e dois harmonicos que se apagam depressa. */
    private static float sino(int n, double nota) {
        double s = n / 48000.0D, w = 2.0D * Math.PI * nota * s;
        double v = Math.sin(w) * Math.exp(-s * 16.0D) + 0.5D * Math.sin(w * 2.76D) * Math.exp(-s * 28.0D)
                + 0.3D * Math.sin(w * 5.4D) * Math.exp(-s * 45.0D);
        return (float) (v * 0.2D * Math.min(1.0D, n / 96.0D) * Math.min(1.0D, (SINO - n) / 480.0D));
    }

    private static final int GRITO = 21600;  // 450 ms
    private static final float[] GRITO_ABRE = gritar(false), GRITO_FECHA = gritar(true);

    /** A telepatia dos Arautos abre e fecha com um grito abafado de sculk (pedido do lider, 31/12; antes era o sino). */
    private static float grito(int n, boolean fim) {
        return (fim ? GRITO_FECHA : GRITO_ABRE)[n];
    }

    /**
     * O grito, feito de contas: tres vozes rasgadas que nao se afinam entre si, tremendo como a garganta do Shrieker, mais
     * um sopro de ar. O de abrir sobe; o de fechar despenca para o grave.
     */
    private static float[] gritar(boolean fim) {
        float[] s = new float[GRITO];
        java.util.Random sorte = new java.util.Random(fim ? 72L : 71L);
        double[] fase = new double[3];
        double[] razao = {1.0D, 1.067D, 1.498D};
        double b1 = 0.0D, b2 = 0.0D, ar = 0.0D, treme = 0.0D;
        for (int i = 0; i < GRITO; i++) {
            double f = i / (double) GRITO, seg = i / 48000.0D;
            double nota = fim ? 620.0D * Math.pow(0.27D, f) : 250.0D + 520.0D * Math.pow(Math.sin(Math.PI * Math.min(1.0D, f * 0.72D)), 1.4D);
            treme += (sorte.nextDouble() * 2.0D - 1.0D - treme) * 0.004D;
            nota *= 1.0D + 0.05D * Math.sin(2.0D * Math.PI * 31.0D * seg) + treme * 1.6D;
            double v = 0.0D;
            for (int k = 0; k < 3; k++) {
                fase[k] += nota * razao[k] / 48000.0D;
                double dente = 2.0D * (fase[k] - Math.floor(fase[k] + 0.5D));
                v += dente * (k == 2 ? 0.30D : 0.5D);
            }
            ar += (sorte.nextDouble() * 2.0D - 1.0D - ar) * 0.35D;
            v = Math.tanh((v + ar * 0.9D) * 1.8D) * (0.72D + 0.28D * Math.sin(2.0D * Math.PI * 23.0D * seg));
            // uma boca: ressoa perto de 1 kHz
            b1 += 0.13D * (v - b1 - 0.35D * b2);
            b2 += 0.13D * b1;
            double volume = Math.min(1.0D, f / 0.10D) * Math.pow(1.0D - f, 1.3D);
            s[i] = (float) (b1 * volume * 0.42D);
        }
        return s;
    }

    /** O eco: o som volta 220 ms depois, mais fraco, algumas vezes. */
    private static float comEco(Transmissao t, float s) {
        float volta = t.eco[t.ecoPos];
        t.eco[t.ecoPos] = s + volta * 0.45F;
        t.ecoPos = (t.ecoPos + 1) % ECO;
        return s + volta * 0.5F;
    }

    /** Quadros finais: o resto do eco e o sino mais grave que fecha a fala. */
    private static short[] rabo(Transmissao t, int quadro) {
        short[] saida = new short[AMOSTRAS];
        for (int i = 0; i < AMOSTRAS; i++) {
            int n = quadro * AMOSTRAS + i;
            float decai = 1.0F - n / (float) (QUADROS_FINAIS * AMOSTRAS);
            float fim = t.freq == MENTE ? n < GRITO ? grito(n, true) : 0.0F : n < SINO ? sino(n, 880.0D) : 0.0F;
            saida[i] = paraAmostra(comEco(t, fim) * Math.max(0.0F, decai));
        }
        return saida;
    }

    private static short paraAmostra(float v) {
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v * 32767.0F)));
    }
}
