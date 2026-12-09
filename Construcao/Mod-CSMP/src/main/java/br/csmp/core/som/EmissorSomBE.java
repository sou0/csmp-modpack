package br.csmp.core.som;

import br.csmp.core.CsmpRegistro;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Guarda os pontos de som do Emissor. Vai inteiro para o cliente (ele precisa saber o que tocar e desenhar). */
public class EmissorSomBE extends BlockEntity {
    private final List<SomPonto> pontos = new ArrayList<>();

    public EmissorSomBE(BlockPos pos, BlockState estado) {
        super(CsmpRegistro.EMISSOR_SOM_BE.get(), pos, estado);
    }

    /** Copia dos pontos (quem mexe na copia nao muda o bloco). */
    public List<SomPonto> pontos() {
        List<SomPonto> copia = new ArrayList<>(pontos.size());
        for (SomPonto p : pontos) {
            copia.add(p.copia());
        }
        return copia;
    }

    public boolean ligado() {
        return getBlockState().hasProperty(EmissorSomBlock.LIGADO) && getBlockState().getValue(EmissorSomBlock.LIGADO);
    }

    /** Maior distancia em que alguem ainda ouve algum ponto (contando o deslocamento do ponto). */
    public float alcanceMaximo() {
        float max = 0.0F;
        for (SomPonto p : pontos) {
            float desloc = (float) Math.sqrt(p.dx * p.dx + p.dy * p.dy + p.dz * p.dz);
            max = Math.max(max, p.alcance + desloc);
        }
        return max;
    }

    /** Servidor: troca os pontos (ja validados) e avisa os clientes. */
    public void definir(List<SomPonto> novos) {
        pontos.clear();
        for (int i = 0; i < novos.size() && i < SomPonto.MAX_PONTOS; i++) {
            pontos.add(novos.get(i).copia().limitar());
        }
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registros) {
        super.saveAdditional(tag, registros);
        tag.put("pontos", SomPonto.salvarLista(pontos));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registros) {
        super.loadAdditional(tag, registros);
        pontos.clear();
        pontos.addAll(SomPonto.lerLista(tag, "pontos"));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registros) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registros);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) {
            ClientSom.registrar(this);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide) {
            ClientSom.esquecer(this);
        }
    }
}
