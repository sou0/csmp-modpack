package br.csmp.core.som;

import br.csmp.core.CsmpRegistro;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Dados do Emissor de Som: as faixas, um id fixo (vai junto quando o Create ou o Sable movem o bloco) e o tick do
 * jogo em que a redstone ligou pela ultima vez (e dele que sai a sincronia: todo mundo calcula a mesma posicao).
 */
public class EmissorSomBE extends BlockEntity {
    private final List<SomFaixa> faixas = new ArrayList<>();
    private UUID id;
    private long inicio = -1L;

    public EmissorSomBE(BlockPos pos, BlockState estado) {
        super(CsmpRegistro.EMISSOR_SOM_BE.get(), pos, estado);
    }

    public UUID id() {
        if (id == null) {
            id = UUID.randomUUID();
            setChanged();
        }
        return id;
    }

    /** Servidor: um piston empurrou o bloco; o piston nao leva a entidade, entao os dados guardados voltam aqui. */
    void adotar(CompoundTag dados) {
        if (level == null) {
            return;
        }
        loadAdditional(dados, level.registryAccess());
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Servidor: este bloco era copia de outro (mesmo id): ganha um id so dele para nao se misturarem. */
    void renovarId() {
        id = UUID.randomUUID();
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    /** Id ja conhecido (no cliente nao inventa um: espera o do servidor). */
    public UUID idSalvo() {
        return id;
    }

    public List<SomFaixa> faixas() {
        return SomFaixa.copiar(faixas);
    }

    public long inicio() {
        return inicio;
    }

    public boolean ligado() {
        return getBlockState().hasProperty(EmissorSomBlock.LIGADO) && getBlockState().getValue(EmissorSomBlock.LIGADO);
    }

    /** Servidor: troca as faixas (ja validadas) e avisa todo mundo. */
    public void definir(List<SomFaixa> novas) {
        faixas.clear();
        for (int i = 0; i < novas.size() && i < SomFaixa.MAX_FAIXAS; i++) {
            faixas.add(novas.get(i).copia().limitar());
        }
        SomFaixa.garantirIds(faixas);
        mudou();
    }

    /** Servidor: a redstone mudou (o estado do bloco ja foi trocado). */
    void redstone(boolean ligou) {
        if (ligou && level != null) {
            inicio = level.getGameTime();
        }
        mudou();
    }

    private void mudou() {
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            ServerSom.atualizar(this);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registros) {
        super.saveAdditional(tag, registros);
        tag.putUUID("emissor", id());
        tag.putLong("inicio", inicio);
        tag.put("faixas", SomFaixa.salvarLista(faixas));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registros) {
        super.loadAdditional(tag, registros);
        if (tag.hasUUID("emissor")) {
            id = tag.getUUID("emissor");
        }
        inicio = tag.contains("inicio") ? tag.getLong("inicio") : -1L;
        faixas.clear();
        faixas.addAll(SomFaixa.lerLista(tag));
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
        if (level == null) {
            return;
        }
        if (level.isClientSide) {
            ClientSom.registrar(this);
        } else {
            SomPistao.adotar(this);
            ServerSom.atualizar(this);
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && !level.isClientSide && id != null) {
            ServerSom.descarregou(id, level.getGameTime());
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
