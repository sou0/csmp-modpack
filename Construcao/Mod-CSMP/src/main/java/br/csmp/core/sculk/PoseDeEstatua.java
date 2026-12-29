package br.csmp.core.sculk;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * A pose exata em que a pessoa endureceu: para onde o corpo e a cabeca olhavam, o ponto do passo, o ponto do golpe,
 * se estava agachada e como segurava o que tinha nas maos.
 */
public record PoseDeEstatua(float corpo, float cabeca, float inclinacao, float passo, float forcaDoPasso, float golpe,
                            boolean golpeNaOutraMao, int postura, int bracoDireito, int bracoEsquerdo, float idade,
                            float passoBracos, float forcaBracos) {

    public static final StreamCodec<FriendlyByteBuf, PoseDeEstatua> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeFloat(p.corpo);
                buf.writeFloat(p.cabeca);
                buf.writeFloat(p.inclinacao);
                buf.writeFloat(p.passo);
                buf.writeFloat(p.forcaDoPasso);
                buf.writeFloat(p.golpe);
                buf.writeBoolean(p.golpeNaOutraMao);
                buf.writeVarInt(p.postura);
                buf.writeVarInt(p.bracoDireito);
                buf.writeVarInt(p.bracoEsquerdo);
                buf.writeFloat(p.idade);
                buf.writeFloat(p.passoBracos);
                buf.writeFloat(p.forcaBracos);
            },
            buf -> new PoseDeEstatua(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat()));

    /** Descarta numeros impossiveis vindos do cliente. */
    public boolean valida() {
        return Float.isFinite(corpo) && Float.isFinite(cabeca) && Float.isFinite(inclinacao) && Float.isFinite(passo)
                && Float.isFinite(forcaDoPasso) && Float.isFinite(golpe) && Float.isFinite(idade)
                && Float.isFinite(passoBracos) && Float.isFinite(forcaBracos)
                && postura >= 0 && postura < 32 && bracoDireito >= 0 && bracoDireito < 32 && bracoEsquerdo >= 0 && bracoEsquerdo < 32;
    }

    /**
     * Junta o que ja estava travado com o que trava agora: pernas na etapa 1, bracos na 2, cabeca na 3.
     * {@code feita} e a ultima etapa que ja foi registrada.
     */
    public PoseDeEstatua juntar(PoseDeEstatua agora, int feita, int etapa) {
        boolean pernas = feita < 1 && etapa >= 1;
        boolean bracos = feita < 2 && etapa >= 2;
        boolean cabecaNova = feita < 3 && etapa >= 3;
        return new PoseDeEstatua(pernas ? agora.corpo : corpo, cabecaNova ? agora.cabeca : cabeca,
                cabecaNova ? agora.inclinacao : inclinacao, pernas ? agora.passo : passo, pernas ? agora.forcaDoPasso : forcaDoPasso,
                bracos ? agora.golpe : golpe, bracos ? agora.golpeNaOutraMao : golpeNaOutraMao, pernas ? agora.postura : postura,
                bracos ? agora.bracoDireito : bracoDireito, bracos ? agora.bracoEsquerdo : bracoEsquerdo,
                bracos ? agora.idade : idade, bracos ? agora.passoBracos : passoBracos, bracos ? agora.forcaBracos : forcaBracos);
    }

    /** A mesma pose com a cabeca virada para outro lado. */
    public PoseDeEstatua comCabeca(float yaw, float pitch) {
        return new PoseDeEstatua(corpo, yaw, pitch, passo, forcaDoPasso, golpe, golpeNaOutraMao, postura, bracoDireito,
                bracoEsquerdo, idade, passoBracos, forcaBracos);
    }

    public CompoundTag salvar() {
        CompoundTag t = new CompoundTag();
        t.putFloat("corpo", corpo);
        t.putFloat("cabeca", cabeca);
        t.putFloat("inclinacao", inclinacao);
        t.putFloat("passo", passo);
        t.putFloat("forca", forcaDoPasso);
        t.putFloat("golpe", golpe);
        t.putBoolean("outraMao", golpeNaOutraMao);
        t.putInt("postura", postura);
        t.putInt("direito", bracoDireito);
        t.putInt("esquerdo", bracoEsquerdo);
        t.putFloat("idade", idade);
        t.putFloat("passoBracos", passoBracos);
        t.putFloat("forcaBracos", forcaBracos);
        return t;
    }

    public static PoseDeEstatua ler(CompoundTag t) {
        return new PoseDeEstatua(t.getFloat("corpo"), t.getFloat("cabeca"), t.getFloat("inclinacao"), t.getFloat("passo"),
                t.getFloat("forca"), t.getFloat("golpe"), t.getBoolean("outraMao"), t.getInt("postura"), t.getInt("direito"),
                t.getInt("esquerdo"), t.getFloat("idade"), t.getFloat("passoBracos"), t.getFloat("forcaBracos"));
    }
}
