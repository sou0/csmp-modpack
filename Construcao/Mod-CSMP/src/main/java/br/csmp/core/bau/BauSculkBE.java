package br.csmp.core.bau;

import br.csmp.core.CsmpRegistro;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.ChestLidController;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import net.minecraft.world.level.block.entity.LidBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Os itens do Bau de Sculk (guardados inteiros, com todos os dados: livro escrito continua com o texto) e a tampa.
 * Para os clientes vai so a hora em que ele nasce, nunca o conteudo.
 *
 * <p>Guarda tambem o que havia em cada lugar que o bau e o sculk dele ocuparam: quando o ultimo item sai, tudo isso
 * e devolvido e nao sobra nada.
 */
public class BauSculkBE extends BaseContainerBlockEntity implements LidBlockEntity {
    private NonNullList<ItemStack> itens = NonNullList.withSize(BauSculkMenu.TAMANHO, ItemStack.EMPTY);
    private long nasce;
    /** Bau de Oferendas: fica sempre vazio e nunca some sozinho (ver {@link Oferendas}). */
    private boolean oferenda;
    /** Sem avisar os vizinhos: a plantinha em cima da grama que virou sculk continua la para quando voltar. */
    private static final int SEM_VIZINHOS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final Map<BlockPos, BlockState> antes = new LinkedHashMap<>();
    private final ChestLidController tampa = new ChestLidController();

    private final ContainerOpenersCounter abertos = new ContainerOpenersCounter() {
        @Override
        protected void onOpen(Level mundo, BlockPos pos, BlockState estado) {
            tocar(mundo, pos, SoundEvents.ENDER_CHEST_OPEN, BauSculkBlock.pureza(estado) ? 1.4F : 0.75F);
        }

        @Override
        protected void onClose(Level mundo, BlockPos pos, BlockState estado) {
            tocar(mundo, pos, SoundEvents.ENDER_CHEST_CLOSE, BauSculkBlock.pureza(estado) ? 1.4F : 0.75F);
        }

        @Override
        protected void openerCountChanged(Level mundo, BlockPos pos, BlockState estado, int antes, int agora) {
            mundo.blockEvent(pos, estado.getBlock(), 1, agora);
        }

        @Override
        protected boolean isOwnContainer(Player jogador) {
            return jogador.containerMenu instanceof BauSculkMenu menu && menu.itens == BauSculkBE.this;
        }
    };

    public BauSculkBE(BlockPos pos, BlockState estado) {
        super(CsmpRegistro.BAU_SCULK_BE.get(), pos, estado);
    }

    private static void tocar(Level mundo, BlockPos pos, SoundEvent som, float tom) {
        mundo.playSound(null, pos, som, SoundSource.BLOCKS, 0.6F, tom);
    }

    void nascerEm(long hora) {
        nasce = hora;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    void virarOferenda() {
        oferenda = true;
        setChanged();
    }

    boolean oferenda() {
        return oferenda;
    }

    void lembrar(BlockPos pos, BlockState anterior) {
        antes.putIfAbsent(pos.immutable(), anterior);
        setChanged();
    }

    /** Troca um bloco em volta guardando o que havia ali. */
    void trocar(ServerLevel mundo, BlockPos pos, BlockState novo) {
        lembrar(pos, mundo.getBlockState(pos));
        mundo.setBlock(pos, novo, SEM_VIZINHOS);
    }

    /** Poe um bloco em volta guardando tambem a grama tampada: coberta, ela vira terra. */
    void erguer(ServerLevel mundo, BlockPos pos, BlockState novo) {
        BlockState embaixo = mundo.getBlockState(pos.below());
        if (embaixo.is(Blocks.GRASS_BLOCK) || embaixo.is(Blocks.MYCELIUM)) lembrar(pos.below(), embaixo);
        trocar(mundo, pos, novo);
    }

    static boolean doRitual(BlockState estado) {
        return estado.is(CsmpRegistro.SCULK_DO_BAU.get()) || estado.is(CsmpRegistro.VEIA_DO_BAU.get())
                || estado.is(CsmpRegistro.TERRA_DOURADA.get());
    }

    /** Devolve o chao em volta; so mexe no que ainda e o sculk do bau, ou na grama que virou terra embaixo dele. */
    void devolverChao(Level mundo) {
        antes.forEach((pos, anterior) -> {
            BlockState agora = mundo.getBlockState(pos);
            boolean tampada = agora.is(Blocks.DIRT)
                    && (anterior.is(Blocks.GRASS_BLOCK) || anterior.is(Blocks.MYCELIUM));
            if (!pos.equals(worldPosition) && (doRitual(agora) || tampada)) {
                mundo.setBlock(pos, anterior, SEM_VIZINHOS);
            }
        });
    }

    static void conferirVazio(Level mundo, BlockPos pos, BlockState estado, BauSculkBE bau) {
        // nasce == 0: colocado a mao (criativo), nunca teve oferenda, fica
        if (bau.oferenda || bau.nasce == 0 || !bau.nasceu() || !bau.isEmpty() || !(mundo instanceof ServerLevel servidor)) return;
        List<ServerPlayer> olhando = servidor.players().stream()
                .filter(p -> p.containerMenu instanceof BauSculkMenu menu && menu.itens == bau).toList();
        // o ultimo item ainda na ponta do mouse: espera ele ser guardado
        if (olhando.stream().anyMatch(p -> !p.containerMenu.getCarried().isEmpty())) return;
        olhando.forEach(ServerPlayer::closeContainer);

        double x = pos.getX() + 0.5;
        double y = pos.getY() + 0.4;
        double z = pos.getZ() + 0.5;
        if (BauSculkBlock.pureza(estado)) {
            servidor.sendParticles(ParticleTypes.END_ROD, x, y, z, 50, 0.4, 0.4, 0.4, 0.12);
            servidor.sendParticles(ParticleTypes.WAX_ON, x, y, z, 60, 1.6, 0.4, 1.6, 0.1);
            servidor.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.6F, 1.5F);
            servidor.playSound(null, pos, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 2.0F, 0.8F);
        } else {
            servidor.sendParticles(ParticleTypes.SCULK_SOUL, x, y, z, 30, 0.6, 0.3, 0.6, 0.06);
            servidor.sendParticles(ParticleTypes.SCULK_CHARGE_POP, x, y, z, 80, 1.2, 0.4, 1.2, 0.02);
            servidor.playSound(null, pos, SoundEvents.SOUL_ESCAPE.value(), SoundSource.BLOCKS, 2.0F, 0.6F);
            tocar(servidor, pos, SoundEvents.SCULK_CATALYST_BLOOM, 0.6F);
        }
        // o proprio bau por ultimo: ao sair ele devolve o resto (BauSculkBlock.onRemove)
        servidor.setBlock(pos, bau.antes.getOrDefault(pos, Blocks.AIR.defaultBlockState()), SEM_VIZINHOS);
    }

    boolean nasceu() {
        return level != null && level.getGameTime() >= nasce;
    }

    /** Ticks desde que nasceu (negativo: ainda nao apareceu). Bau antigo ou colocado a mao ja e adulto. */
    float idade(float parcial) {
        return nasce == 0 || level == null ? 1000.0F : (float) (level.getGameTime() - nasce) + parcial;
    }

    static void animarTampa(Level mundo, BlockPos pos, BlockState estado, BauSculkBE bau) {
        bau.tampa.tickLid();
    }

    @Override
    public float getOpenNess(float parcial) {
        return tampa.getOpenness(parcial);
    }

    @Override
    public boolean triggerEvent(int id, int valor) {
        if (id == 1) {
            tampa.shouldBeOpen(valor > 0);
            return true;
        }
        return super.triggerEvent(id, valor);
    }

    @Override
    public void startOpen(Player jogador) {
        if (!isRemoved() && !jogador.isSpectator()) {
            abertos.incrementOpeners(jogador, level, worldPosition, getBlockState());
        }
    }

    @Override
    public void stopOpen(Player jogador) {
        if (!isRemoved() && !jogador.isSpectator()) {
            abertos.decrementOpeners(jogador, level, worldPosition, getBlockState());
        }
    }

    void recontar() {
        if (!isRemoved()) {
            abertos.recheckOpeners(level, worldPosition, getBlockState());
        }
    }

    @Override
    public int getContainerSize() {
        return BauSculkMenu.TAMANHO;
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return itens;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> novos) {
        itens = novos;
    }

    @Override
    protected Component getDefaultName() {
        return Component.literal(BauSculkBlock.nome(BauSculkBlock.pureza(getBlockState())));
    }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inventario) {
        return new BauSculkMenu(id, inventario, this, BauSculkBlock.pureza(getBlockState()));
    }

    @Override
    protected void saveAdditional(CompoundTag dados, HolderLookup.Provider registros) {
        super.saveAdditional(dados, registros);
        ContainerHelper.saveAllItems(dados, itens, registros);
        dados.putLong("Nasce", nasce);
        dados.putBoolean("Oferenda", oferenda);
        ListTag lista = new ListTag();
        antes.forEach((pos, estado) -> {
            CompoundTag um = new CompoundTag();
            um.putLong("Pos", pos.asLong());
            um.put("Estado", NbtUtils.writeBlockState(estado));
            lista.add(um);
        });
        dados.put("Antes", lista);
    }

    @Override
    protected void loadAdditional(CompoundTag dados, HolderLookup.Provider registros) {
        super.loadAdditional(dados, registros);
        itens = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(dados, itens, registros);
        nasce = dados.getLong("Nasce");
        oferenda = dados.getBoolean("Oferenda");
        antes.clear();
        for (Tag item : dados.getList("Antes", Tag.TAG_COMPOUND)) {
            CompoundTag um = (CompoundTag) item;
            antes.put(BlockPos.of(um.getLong("Pos")),
                    NbtUtils.readBlockState(registros.lookupOrThrow(Registries.BLOCK), um.getCompound("Estado")));
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registros) {
        CompoundTag dados = new CompoundTag();
        dados.putLong("Nasce", nasce);
        return dados;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
