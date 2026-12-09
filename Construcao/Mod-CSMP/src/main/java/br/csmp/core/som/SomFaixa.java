package br.csmp.core.som;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

/**
 * Uma faixa do Emissor de Som: um audio (cortado entre {@code corteInicio} e {@code corteFim}) que toca com
 * volume, velocidade e atraso proprios, e se ouve em uma ou mais {@link SomZona zonas}.
 * <p>
 * Todo mundo ouve a mesma parte da musica ao mesmo tempo: a posicao no audio sai do relogio do jogo desde que a
 * redstone ligou (ver {@link #posicaoNoAudio}).
 */
public final class SomFaixa {
    /** O jogo tem poucos canais de audio longo; 8 faixas por bloco ja e o teto. */
    public static final int MAX_FAIXAS = 8;
    public static final int MAX_ZONAS = 8;
    public static final int ATRASO_MAX = 20 * 60 * 10;

    /** Identifica a faixa enquanto ela toca (sobrevive a reordenar/apagar outras). */
    public int id;
    public String arquivo = "";
    public String nome = "";
    /** 0..1 */
    public float volume = 1.0F;
    /** 0.5..2 (mais rapido tambem fica mais agudo). */
    public float velocidade = 1.0F;
    /** Ticks depois que a redstone liga. */
    public int atraso;
    /** Segundos do audio onde comeca. */
    public float corteInicio;
    /** Segundos do audio onde termina; 0 = ate o fim. */
    public float corteFim;
    /** Loop enquanto a redstone estiver ligada. */
    public boolean repetir;
    /** Para quem nao repete: corta o som quando a redstone desliga. */
    public boolean pararAoDesligar = true;
    public final List<SomZona> zonas = new ArrayList<>();

    public SomFaixa() {
    }

    public static SomFaixa nova(int id) {
        SomFaixa f = new SomFaixa();
        f.id = id;
        f.zonas.add(new SomZona());
        return f;
    }

    public SomFaixa copia() {
        SomFaixa f = new SomFaixa();
        f.id = id;
        f.arquivo = arquivo;
        f.nome = nome;
        f.volume = volume;
        f.velocidade = velocidade;
        f.atraso = atraso;
        f.corteInicio = corteInicio;
        f.corteFim = corteFim;
        f.repetir = repetir;
        f.pararAoDesligar = pararAoDesligar;
        for (SomZona z : zonas) {
            f.zonas.add(z.copia());
        }
        return f;
    }

    public SomFaixa limitar() {
        if (arquivo == null || !ServerSom.idValido(arquivo)) {
            arquivo = "";
        }
        nome = nome == null ? "" : nome.length() > 64 ? nome.substring(0, 64) : nome;
        volume = SomZona.limpo(volume, 0.0F, 1.0F, 1.0F);
        velocidade = SomZona.limpo(velocidade, 0.5F, 2.0F, 1.0F);
        atraso = Math.max(0, Math.min(ATRASO_MAX, atraso));
        corteInicio = SomZona.limpo(corteInicio, 0.0F, 3600.0F, 0.0F);
        corteFim = SomZona.limpo(corteFim, 0.0F, 3600.0F, 0.0F);
        if (corteFim > 0.0F && corteFim <= corteInicio + 0.05F) {
            corteFim = 0.0F;
        }
        while (zonas.size() > MAX_ZONAS) {
            zonas.remove(zonas.size() - 1);
        }
        if (zonas.isEmpty()) {
            zonas.add(new SomZona());
        }
        for (SomZona z : zonas) {
            z.limitar();
        }
        return this;
    }

    /** Maior distancia do bloco em que esta faixa ainda se ouve. */
    public float alcance() {
        float max = 0.0F;
        for (SomZona z : zonas) {
            max = Math.max(max, z.alcance());
        }
        return max;
    }

    public static float alcance(List<SomFaixa> faixas) {
        float max = 0.0F;
        for (SomFaixa f : faixas) {
            if (!f.arquivo.isEmpty()) {
                max = Math.max(max, f.alcance());
            }
        }
        return max;
    }

    /** Volume relativo (0..1, sem o volume da faixa) e a zona que manda, para quem esta em {@code ouvido}. */
    public float fator(Vec3 bloco, Vec3 ouvido) {
        float melhor = 0.0F;
        for (SomZona z : zonas) {
            melhor = Math.max(melhor, z.fator(z.centro(bloco), ouvido));
        }
        return melhor;
    }

    /** De onde o som vem: o centro da zona mais forte (empate: a mais perto). */
    public Vec3 origem(Vec3 bloco, Vec3 ouvido) {
        Vec3 melhor = null;
        float fMelhor = -1.0F;
        double dMelhor = Double.MAX_VALUE;
        for (SomZona z : zonas) {
            Vec3 c = z.centro(bloco);
            float f = z.fator(c, ouvido);
            double d = c.distanceToSqr(ouvido);
            if (f > fMelhor + 1.0E-4F || (Math.abs(f - fMelhor) <= 1.0E-4F && d < dMelhor)) {
                melhor = c;
                fMelhor = f;
                dMelhor = d;
            }
        }
        return melhor == null ? bloco : melhor;
    }

    /** Fim efetivo (segundos) para um audio de {@code duracao} segundos. */
    public double fimEfetivo(double duracao) {
        return corteFim > 0.0F ? Math.min(corteFim, duracao) : duracao;
    }

    public double inicioEfetivo(double duracao) {
        return Math.min(corteInicio, Math.max(0.0D, duracao - 0.05D));
    }

    /**
     * Onde a musica deve estar agora (segundos dentro do trecho cortado), ou -1 se nao deve tocar.
     * {@code ticks} = ticks desde que a redstone ligou.
     */
    public double posicaoNoAudio(long ticks, boolean ligado, double duracao) {
        if (arquivo.isEmpty() || duracao <= 0.0D) {
            return -1.0D;
        }
        long desde = ticks - atraso;
        if (desde < 0) {
            return -1.0D;
        }
        double trecho = fimEfetivo(duracao) - inicioEfetivo(duracao);
        if (trecho <= 0.01D) {
            return -1.0D;
        }
        double pos = desde / 20.0D * velocidade;
        if (repetir) {
            return ligado ? pos % trecho : -1.0D;
        }
        if (pos >= trecho || (pararAoDesligar && !ligado)) {
            return -1.0D;
        }
        return pos;
    }

    // ---- NBT ----

    CompoundTag salvar() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putString("arquivo", arquivo);
        t.putString("nome", nome);
        t.putFloat("volume", volume);
        t.putFloat("velocidade", velocidade);
        t.putInt("atraso", atraso);
        t.putFloat("corteInicio", corteInicio);
        t.putFloat("corteFim", corteFim);
        t.putBoolean("repetir", repetir);
        t.putBoolean("pararAoDesligar", pararAoDesligar);
        ListTag lista = new ListTag();
        for (SomZona z : zonas) {
            lista.add(z.salvar());
        }
        t.put("zonas", lista);
        return t;
    }

    static SomFaixa ler(CompoundTag t) {
        SomFaixa f = new SomFaixa();
        f.id = t.getInt("id");
        f.arquivo = t.getString("arquivo");
        f.nome = t.getString("nome");
        f.volume = t.contains("volume") ? t.getFloat("volume") : 1.0F;
        f.velocidade = t.contains("velocidade") ? t.getFloat("velocidade") : 1.0F;
        f.atraso = t.getInt("atraso");
        f.corteInicio = t.getFloat("corteInicio");
        f.corteFim = t.getFloat("corteFim");
        f.repetir = t.getBoolean("repetir");
        f.pararAoDesligar = !t.contains("pararAoDesligar") || t.getBoolean("pararAoDesligar");
        ListTag lista = t.getList("zonas", Tag.TAG_COMPOUND);
        for (int i = 0; i < lista.size(); i++) {
            f.zonas.add(SomZona.ler(lista.getCompound(i)));
        }
        if (f.zonas.isEmpty() && t.contains("alcance")) {
            // ponto da primeira versao do Emissor: vira uma zona redonda
            SomZona z = new SomZona();
            z.dx = t.getFloat("dx");
            z.dy = t.getFloat("dy");
            z.dz = t.getFloat("dz");
            z.rx = z.ry = z.rz = t.getFloat("alcance");
            z.cheio = t.getFloat("cheio");
            f.zonas.add(z);
        }
        return f.limitar();
    }

    public static ListTag salvarLista(List<SomFaixa> faixas) {
        ListTag lista = new ListTag();
        for (SomFaixa f : faixas) {
            lista.add(f.salvar());
        }
        return lista;
    }

    public static List<SomFaixa> lerLista(CompoundTag t) {
        List<SomFaixa> faixas = new ArrayList<>();
        // "pontos" = nome usado pela primeira versao
        ListTag lista = t.contains("faixas") ? t.getList("faixas", Tag.TAG_COMPOUND) : t.getList("pontos", Tag.TAG_COMPOUND);
        for (int i = 0; i < lista.size() && i < MAX_FAIXAS; i++) {
            faixas.add(ler(lista.getCompound(i)));
        }
        garantirIds(faixas);
        return faixas;
    }

    /** Ids unicos e diferentes de 0. */
    public static void garantirIds(List<SomFaixa> faixas) {
        java.util.Set<Integer> usados = new java.util.HashSet<>();
        int proximo = 1;
        for (SomFaixa f : faixas) {
            if (f.id <= 0 || !usados.add(f.id)) {
                while (usados.contains(proximo)) {
                    proximo++;
                }
                f.id = proximo;
                usados.add(proximo);
            }
        }
    }

    public static List<SomFaixa> copiar(List<SomFaixa> faixas) {
        List<SomFaixa> c = new ArrayList<>(faixas.size());
        for (SomFaixa f : faixas) {
            c.add(f.copia());
        }
        return c;
    }

    // ---- rede ----

    public static final StreamCodec<ByteBuf, SomFaixa> CODEC = new StreamCodec<>() {
        @Override
        public SomFaixa decode(ByteBuf buf) {
            FriendlyByteBuf b = new FriendlyByteBuf(buf);
            SomFaixa f = new SomFaixa();
            f.id = b.readVarInt();
            f.arquivo = b.readUtf(64);
            f.nome = b.readUtf(64);
            f.volume = b.readFloat();
            f.velocidade = b.readFloat();
            f.atraso = b.readVarInt();
            f.corteInicio = b.readFloat();
            f.corteFim = b.readFloat();
            f.repetir = b.readBoolean();
            f.pararAoDesligar = b.readBoolean();
            int n = Math.min(b.readVarInt(), MAX_ZONAS);
            for (int i = 0; i < n; i++) {
                f.zonas.add(SomZona.ler(b));
            }
            return f.limitar();
        }

        @Override
        public void encode(ByteBuf buf, SomFaixa f) {
            FriendlyByteBuf b = new FriendlyByteBuf(buf);
            b.writeVarInt(f.id);
            b.writeUtf(f.arquivo, 64);
            b.writeUtf(f.nome.length() > 64 ? f.nome.substring(0, 64) : f.nome, 64);
            b.writeFloat(f.volume);
            b.writeFloat(f.velocidade);
            b.writeVarInt(f.atraso);
            b.writeFloat(f.corteInicio);
            b.writeFloat(f.corteFim);
            b.writeBoolean(f.repetir);
            b.writeBoolean(f.pararAoDesligar);
            int n = Math.min(f.zonas.size(), MAX_ZONAS);
            b.writeVarInt(n);
            for (int i = 0; i < n; i++) {
                f.zonas.get(i).escrever(b);
            }
        }
    };
}
