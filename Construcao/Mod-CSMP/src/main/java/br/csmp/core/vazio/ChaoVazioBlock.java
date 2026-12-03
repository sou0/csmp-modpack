package br.csmp.core.vazio;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Chao do Vazio: se comporta como o auroracite do The Beyond (particula e brilho ao andar), sem exigir a bota
 * especial. Som combinado com o lider: de terra, misturado com o som de passo do auroracite por cima. A particula e o
 * som do auroracite vem do The Beyond se ele estiver instalado; sem ele, so terra e esporos.
 */
public class ChaoVazioBlock extends Block {
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    /** Ultima posicao (x, z) em que cada entidade pisou num chao do Vazio (some sozinha quando a entidade some). */
    private static final java.util.Map<Entity, double[]> ULTIMA = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    public ChaoVazioBlock(Properties propriedades) {
        super(propriedades);
        this.registerDefaultState(this.stateDefinition.any().setValue(POWERED, false));
    }

    /** Sons de terra (como o bloco de terra do jogo); o passo do auroracite toca junto em stepOn. */
    public static SoundType tipoDeSom() {
        return SoundType.GRAVEL;
    }

    private static SoundEvent som(String id, SoundEvent padrao) {
        return BuiltInRegistries.SOUND_EVENT.getOptional(ResourceLocation.parse(id)).orElse(padrao);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> construtor) {
        construtor.add(POWERED);
    }

    @Override
    public void stepOn(Level nivel, BlockPos pos, BlockState estado, Entity entidade) {
        // anda de verdade. Antes comparava com xo/zo (posicao do tick anterior), mas no servidor o pacote de movimento
        // do jogador chega em momentos diferentes do tick e as vezes xo ja era igual a posicao: o efeito falhava.
        // Agora guarda a ultima posicao em que cada entidade pisou aqui.
        double andou = 1.0D;
        if (nivel instanceof ServerLevel) {
            double[] antes = ULTIMA.get(entidade);
            andou = antes == null ? 1.0D : Math.abs(entidade.getX() - antes[0]) + Math.abs(entidade.getZ() - antes[1]);
            ULTIMA.put(entidade, new double[] {entidade.getX(), entidade.getZ()});
        }
        if (nivel instanceof ServerLevel servidor && !estado.getValue(POWERED) && andou > 0.02D) {
            servidor.setBlockAndUpdate(pos, estado.setValue(POWERED, true));
            servidor.scheduleTick(pos, this, 12);
            // quadrado vermelho deitado no chao (o do auroracite e azul)
            servidor.sendParticles(PassoParticula.PASSO.get(), pos.getX() + 0.5D, pos.getY() + 1.02D, pos.getZ() + 0.5D,
                    1, 0.0D, 0.0D, 0.0D, 0.0D);
            // o "piso" por cima da terra: passo do auroracite mais baixo, procurado agora (registro ja completo)
            SoundEvent piso = som("the_beyond:block.auroracite.step", null);
            if (piso != null && !entidade.isSteppingCarefully()) {
                servidor.playSound(null, pos, piso, net.minecraft.sounds.SoundSource.BLOCKS, 0.45F,
                        0.9F + servidor.random.nextFloat() * 0.2F);
            }
        }
        super.stepOn(nivel, pos, estado, entidade);
    }

    @Override
    protected void tick(BlockState estado, ServerLevel nivel, BlockPos pos, RandomSource aleatorio) {
        if (estado.getValue(POWERED)) {
            nivel.setBlockAndUpdate(pos, estado.setValue(POWERED, false));
        }
    }
}
