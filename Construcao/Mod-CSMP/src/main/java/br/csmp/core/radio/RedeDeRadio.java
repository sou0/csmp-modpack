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
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A rede de radio por cima do Simple Voice Chat.
 * <ul>
 *   <li>Transmite quem segura um radio ligado na mao, a ate {@link #ALCANCE} blocos (no plano) de uma base da mesma
 *       frequencia.</li>
 *   <li>Recebe quem tem um radio ligado em qualquer lugar do inventario, tambem perto de uma base da frequencia. Quem
 *       esta perto de quem fala ja ouve a voz normal e nao recebe de novo.</li>
 *   <li>Cada base da frequencia toca o que passa no alto-falante (som de posicao, ate 14 blocos).</li>
 * </ul>
 * A voz passa por um efeito de radio: faixa estreita (300 a 3000 Hz), saturacao leve, chiado e eco. Ao abrir o
 * microfone sai um chiado curto e, ao soltar, o eco termina e toca o bipe de fim de transmissao.
 * <p>
 * O inventario so e lido no tick do servidor (num retrato); a linha de voz so le o retrato.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class RedeDeRadio {
    public static final int ALCANCE = 512;
    private static final double PERTO_DE_QUEM_FALA = 20.0D;
    private static final float ALCANCE_DO_ALTO_FALANTE = 14.0F;
    private static final String CATEGORIA = "csmp_radio";
    private static final int AMOSTRAS = 960;          // 20 ms a 48 kHz
    private static final long SILENCIO_MS = 160L;     // sem pacote ha tanto tempo: a transmissao acabou
    private static final int ECO = 7680;              // 160 ms

    private record Ouvinte(UUID id, ResourceKey<Level> dim, double x, double y, double z, Set<Integer> recebe, int transmite) {
    }

    private record Antena(ResourceKey<Level> dim, BlockPos pos, int freq, boolean ouvida) {
    }

    private record Retrato(Map<UUID, Ouvinte> jogadores, List<Antena> bases) {
    }

    private static volatile Retrato retrato = new Retrato(Map.of(), List.of());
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
        float passaBaixa1;
        float passaBaixa2;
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

    private RedeDeRadio() {}

    // ------------------------------------------------------------------ retrato (tick do servidor)

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        MinecraftServer s = evento.getServer();
        servidor = s;
        if (s.getTickCount() % 5 != 0) {
            fecharSilenciosas();
            return;
        }
        Map<UUID, Ouvinte> jogadores = new HashMap<>();
        for (ServerPlayer j : s.getPlayerList().getPlayers()) {
            if (j.isSpectator()) {
                continue;
            }
            Set<Integer> recebe = new HashSet<>();
            var inv = j.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack item = inv.getItem(i);
                if (item.getItem() instanceof RadioItem && RadioItem.ligado(item)) {
                    recebe.add(RadioItem.freq(item));
                }
            }
            if (recebe.isEmpty()) {
                continue;
            }
            int transmite = -1;
            for (InteractionHand mao : InteractionHand.values()) {
                ItemStack item = j.getItemInHand(mao);
                if (item.getItem() instanceof RadioItem && RadioItem.ligado(item)) {
                    transmite = RadioItem.freq(item);
                    break;
                }
            }
            jogadores.put(j.getUUID(), new Ouvinte(j.getUUID(), j.level().dimension(), j.getX(), j.getEyeY(), j.getZ(),
                    Set.copyOf(recebe), transmite));
        }
        List<Antena> bases = new ArrayList<>();
        if (!jogadores.isEmpty()) {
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
        retrato = new Retrato(Map.copyOf(jogadores), List.copyOf(bases));
        fecharSilenciosas();
    }

    /** Quantos jogadores estao com um radio ligado nessa frequencia agora. */
    public static int radiosNaFrequencia(int freq) {
        int n = 0;
        for (Ouvinte o : retrato.jogadores().values()) {
            if (o.recebe().contains(freq)) {
                n++;
            }
        }
        return n;
    }

    private static boolean temBase(Retrato r, ResourceKey<Level> dim, double x, double z, int freq) {
        for (Antena a : r.bases()) {
            if (a.freq() == freq && a.dim() == dim) {
                double dx = a.pos().getX() + 0.5D - x;
                double dz = a.pos().getZ() + 0.5D - z;
                if (dx * dx + dz * dz <= (double) ALCANCE * ALCANCE) {
                    return true;
                }
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void parou(ServerStoppedEvent evento) {
        for (Transmissao t : TRANSMISSOES.values()) {
            fechar(t);
        }
        TRANSMISSOES.clear();
        retrato = new Retrato(Map.of(), List.of());
        servidor = null;
        categoriaRegistrada = false;
    }

    public static void esquecer(UUID jogador) {
        Transmissao t = TRANSMISSOES.remove(jogador);
        if (t != null) {
            fechar(t);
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
        if (quem == null || quem.transmite() < 0 || !temBase(r, quem.dim(), quem.x(), quem.z(), quem.transmite())) {
            return;
        }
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
            enviar(voz, s, r, t, quem, pronto);
            if (agora - t.avisouMs > 1500L) {
                t.avisouMs = agora;
                int freq = t.freq;
                s.execute(() -> {
                    ServerPlayer j = s.getPlayerList().getPlayer(id);
                    if (j != null) {
                        j.displayClientMessage(Component.literal("📻 Transmitindo · " + Frequencia.texto(freq))
                                .withStyle(ChatFormatting.RED), true);
                    }
                });
            }
        }
    }

    private static void enviar(VoicechatServerApi voz, MinecraftServer s, Retrato r, Transmissao t, Ouvinte quem, byte[] opus) {
        int freq = t.freq;
        t.destinos.clear();
        // radios de mao
        for (Ouvinte o : r.jogadores().values()) {
            if (o.id().equals(t.id) || !o.recebe().contains(freq) || !temBase(r, o.dim(), o.x(), o.z(), freq)) {
                continue;
            }
            if (o.dim() == quem.dim()) {
                double dx = o.x() - quem.x(), dy = o.y() - quem.y(), dz = o.z() - quem.z();
                if (dx * dx + dy * dy + dz * dz < PERTO_DE_QUEM_FALA * PERTO_DE_QUEM_FALA) {
                    continue;
                }
            }
            String chave = "j:" + o.id();
            t.destinos.add(chave);
            AudioChannel canal = t.canais.get(chave);
            if (canal == null || canal.isClosed()) {
                VoicechatConnection conexao = voz.getConnectionOf(o.id());
                ServerLevel nivel = s.getLevel(o.dim());
                if (conexao == null || !conexao.isConnected() || nivel == null) {
                    continue;
                }
                canal = voz.createStaticAudioChannel(idDoCanal(t.id, chave), voz.fromServerLevel(nivel), conexao);
                if (canal == null) {
                    continue;
                }
                canal.setCategory(CATEGORIA);
                t.canais.put(chave, canal);
            }
            canal.send(opus);
        }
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
                    .setName("Rádio")
                    .setDescription("Rádios e alto-falantes das Bases de Rádio")
                    .build());
        } catch (Throwable ignorado) {
            // versao antiga do voice chat: toca sem categoria propria
        }
    }

    // ------------------------------------------------------------------ fim da transmissao

    /** Quem parou de falar: o eco termina e toca o bipe de fim (6 quadros = 120 ms). */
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
                for (int q = 0; q < 6; q++) {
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

    // ------------------------------------------------------------------ o som do radio

    private static short[] efeito(Transmissao t, short[] entrada, boolean comeco) {
        ThreadLocalRandom sorte = ThreadLocalRandom.current();
        short[] saida = new short[entrada.length];
        for (int i = 0; i < entrada.length; i++) {
            float x = entrada[i] / 32768.0F;
            // passa-altas em ~300 Hz (tira o grave) e dois passa-baixas em ~3 kHz (tira o agudo): voz de radio
            float alta = 0.962F * (t.passaAltaY + x - t.passaAltaX);
            t.passaAltaX = x;
            t.passaAltaY = alta;
            t.passaBaixa1 += 0.33F * (alta - t.passaBaixa1);
            t.passaBaixa2 += 0.33F * (t.passaBaixa1 - t.passaBaixa2);
            // saturacao leve e chiado de fundo
            float s = (float) Math.tanh(t.passaBaixa2 * 2.6F) * 0.78F + (sorte.nextFloat() - 0.5F) * 0.014F;
            if (comeco && i < 1440 / 2) {
                // chiado de abertura (squelch), 10 ms forte que se apaga
                float k = 1.0F - i / 720.0F;
                s += (sorte.nextFloat() - 0.5F) * 0.5F * k * k;
            }
            saida[i] = paraAmostra(comEco(t, s));
        }
        return saida;
    }

    /** O eco: o som volta 160 ms depois, mais fraco, algumas vezes. */
    private static float comEco(Transmissao t, float s) {
        float volta = t.eco[t.ecoPos];
        t.eco[t.ecoPos] = s + volta * 0.38F;
        t.ecoPos = (t.ecoPos + 1) % ECO;
        return s + volta * 0.42F;
    }

    /** Quadros finais: o resto do eco, o bipe de fim de transmissao (1,2 kHz) e um ultimo chiado. */
    private static short[] rabo(Transmissao t, int quadro) {
        ThreadLocalRandom sorte = ThreadLocalRandom.current();
        short[] saida = new short[AMOSTRAS];
        for (int i = 0; i < AMOSTRAS; i++) {
            int n = quadro * AMOSTRAS + i;
            float s = 0.0F;
            if (n >= 960 && n < 960 + 3360) {
                // bipe de 70 ms com as pontas suaves
                int b = n - 960;
                float env = Math.min(1.0F, Math.min(b, 3360 - b) / 240.0F);
                s += (float) Math.sin(2.0D * Math.PI * 1200.0D * b / 48000.0D) * 0.22F * env;
            }
            if (n >= 4800 && n < 4800 + 720) {
                float k = 1.0F - (n - 4800) / 720.0F;
                s += (sorte.nextFloat() - 0.5F) * 0.4F * k;
            }
            float decai = 1.0F - n / (6.0F * AMOSTRAS);
            saida[i] = paraAmostra(comEco(t, s) * Math.max(0.0F, decai));
        }
        return saida;
    }

    private static short paraAmostra(float v) {
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v * 32767.0F)));
    }
}
