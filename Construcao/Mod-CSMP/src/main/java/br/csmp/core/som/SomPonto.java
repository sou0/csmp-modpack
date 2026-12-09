package br.csmp.core.som;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/**
 * Um ponto de som de um Emissor de Som: qual audio toca, onde (relativo ao bloco), quao alto, ate onde se ouve,
 * em que velocidade, depois de quanto tempo e se repete enquanto a redstone continua ligada.
 * <p>
 * O volume cai assim: ate {@code cheio * alcance} blocos o som esta no volume escolhido; dali ate {@code alcance}
 * ele cai em linha reta ate sumir. A mesma conta e usada para tocar e para desenhar as esferas.
 */
public final class SomPonto {
    /** O jogo so tem 8 canais de audio em streaming (musica e discos usam alguns); 8 pontos por bloco ja e o teto. */
    public static final int MAX_PONTOS = 8;
    public static final float DESLOCAMENTO_MAX = 32.0F;
    public static final float ALCANCE_MAX = 128.0F;
    public static final int ATRASO_MAX = 20 * 60;

    /** Arquivo no servidor: {@code <sha1>.<ogg|mp3|wav>}. Vazio = sem audio ainda. */
    public String arquivo = "";
    /** Nome original do arquivo, so para mostrar. */
    public String nome = "";
    public float dx;
    public float dy;
    public float dz;
    /** 0..1 */
    public float volume = 1.0F;
    /** Distancia (blocos) em que o som chega a 0%. */
    public float alcance = 16.0F;
    /** Parte do alcance (0..1) em que o volume ainda esta cheio. */
    public float cheio = 0.25F;
    /** 0.5..2 (o jogo nao aceita fora disso). */
    public float velocidade = 1.0F;
    /** Ticks de espera depois que a redstone liga. */
    public int atraso;
    /** Toca em loop enquanto a redstone estiver ligada (para quando desliga). */
    public boolean repetir;

    public SomPonto copia() {
        SomPonto p = new SomPonto();
        p.arquivo = arquivo;
        p.nome = nome;
        p.dx = dx;
        p.dy = dy;
        p.dz = dz;
        p.volume = volume;
        p.alcance = alcance;
        p.cheio = cheio;
        p.velocidade = velocidade;
        p.atraso = atraso;
        p.repetir = repetir;
        return p;
    }

    /** Garante que tudo esta dentro dos limites (o servidor sempre chama isso antes de salvar). */
    public SomPonto limitar() {
        if (arquivo == null || !ServerSom.idValido(arquivo)) {
            arquivo = "";
        }
        nome = nome == null ? "" : nome.length() > 64 ? nome.substring(0, 64) : nome;
        dx = Mth.clamp(dx, -DESLOCAMENTO_MAX, DESLOCAMENTO_MAX);
        dy = Mth.clamp(dy, -DESLOCAMENTO_MAX, DESLOCAMENTO_MAX);
        dz = Mth.clamp(dz, -DESLOCAMENTO_MAX, DESLOCAMENTO_MAX);
        volume = Mth.clamp(volume, 0.0F, 1.0F);
        alcance = Mth.clamp(alcance, 1.0F, ALCANCE_MAX);
        cheio = Mth.clamp(cheio, 0.0F, 1.0F);
        velocidade = Mth.clamp(velocidade, 0.5F, 2.0F);
        atraso = Mth.clamp(atraso, 0, ATRASO_MAX);
        return this;
    }

    /** Raio (blocos) em que o volume relativo ao maximo vale {@code fracao} (1 = cheio, 0 = some). */
    public float raioDoVolume(float fracao) {
        float r0 = cheio * alcance;
        return r0 + (1.0F - fracao) * (alcance - r0);
    }

    /** Volume (0..1) ouvido a {@code distancia} blocos do ponto. */
    public float volumeEm(double distancia) {
        if (distancia >= alcance) {
            return 0.0F;
        }
        float r0 = cheio * alcance;
        if (distancia <= r0) {
            return volume;
        }
        return volume * (float) (1.0D - (distancia - r0) / Math.max(0.001D, alcance - r0));
    }

    // ---- NBT ----

    public CompoundTag salvar() {
        CompoundTag t = new CompoundTag();
        t.putString("arquivo", arquivo);
        t.putString("nome", nome);
        t.putFloat("dx", dx);
        t.putFloat("dy", dy);
        t.putFloat("dz", dz);
        t.putFloat("volume", volume);
        t.putFloat("alcance", alcance);
        t.putFloat("cheio", cheio);
        t.putFloat("velocidade", velocidade);
        t.putInt("atraso", atraso);
        t.putBoolean("repetir", repetir);
        return t;
    }

    public static SomPonto ler(CompoundTag t) {
        SomPonto p = new SomPonto();
        p.arquivo = t.getString("arquivo");
        p.nome = t.getString("nome");
        p.dx = t.getFloat("dx");
        p.dy = t.getFloat("dy");
        p.dz = t.getFloat("dz");
        p.volume = t.contains("volume") ? t.getFloat("volume") : 1.0F;
        p.alcance = t.contains("alcance") ? t.getFloat("alcance") : 16.0F;
        p.cheio = t.contains("cheio") ? t.getFloat("cheio") : 0.25F;
        p.velocidade = t.contains("velocidade") ? t.getFloat("velocidade") : 1.0F;
        p.atraso = t.getInt("atraso");
        p.repetir = t.getBoolean("repetir");
        return p.limitar();
    }

    public static ListTag salvarLista(List<SomPonto> pontos) {
        ListTag lista = new ListTag();
        for (SomPonto p : pontos) {
            lista.add(p.salvar());
        }
        return lista;
    }

    public static List<SomPonto> lerLista(CompoundTag t, String chave) {
        List<SomPonto> pontos = new ArrayList<>();
        ListTag lista = t.getList(chave, Tag.TAG_COMPOUND);
        for (int i = 0; i < lista.size() && i < MAX_PONTOS; i++) {
            pontos.add(ler(lista.getCompound(i)));
        }
        return pontos;
    }

    // ---- rede ----

    public static final StreamCodec<ByteBuf, SomPonto> CODEC = new StreamCodec<>() {
        @Override
        public SomPonto decode(ByteBuf buf) {
            FriendlyByteBuf b = new FriendlyByteBuf(buf);
            SomPonto p = new SomPonto();
            p.arquivo = b.readUtf(64);
            p.nome = b.readUtf(64);
            p.dx = b.readFloat();
            p.dy = b.readFloat();
            p.dz = b.readFloat();
            p.volume = b.readFloat();
            p.alcance = b.readFloat();
            p.cheio = b.readFloat();
            p.velocidade = b.readFloat();
            p.atraso = b.readVarInt();
            p.repetir = b.readBoolean();
            return p;
        }

        @Override
        public void encode(ByteBuf buf, SomPonto p) {
            FriendlyByteBuf b = new FriendlyByteBuf(buf);
            b.writeUtf(p.arquivo, 64);
            b.writeUtf(p.nome.length() > 64 ? p.nome.substring(0, 64) : p.nome, 64);
            b.writeFloat(p.dx);
            b.writeFloat(p.dy);
            b.writeFloat(p.dz);
            b.writeFloat(p.volume);
            b.writeFloat(p.alcance);
            b.writeFloat(p.cheio);
            b.writeFloat(p.velocidade);
            b.writeVarInt(p.atraso);
            b.writeBoolean(p.repetir);
        }
    };
}
