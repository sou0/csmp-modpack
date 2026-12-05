package br.csmp.core.vazio;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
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
    /** Ultima posicao (x, z) em que cada entidade pisou num chao do Vazio (some sozinha quando a entidade some). Um
     *  mapa por lado: no mundo local o jogador do cliente e o do servidor tem o mesmo id e se confundiriam. */
    private static final java.util.Map<Entity, double[]> ULTIMA = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final java.util.Map<Entity, double[]> ULTIMA_CLIENTE = new java.util.WeakHashMap<>();
    /** Blocos que acabaram de soltar o quadrado neste cliente -> ate quando esperar. */
    private static final java.util.Map<Long, Long> RECENTES = new java.util.HashMap<>();

    public ChaoVazioBlock(Properties propriedades) {
        super(propriedades);
        this.registerDefaultState(this.stateDefinition.any().setValue(POWERED, false));
    }

    /** Sons de terra (como o bloco de terra do jogo); o passo especial toca junto, ver {@link #somEspecial}. */
    public static SoundType tipoDeSom() {
        return SoundType.GRAVEL;
    }

    /**
     * O som especial por cima da terra (passo do auroracite do The Beyond, se estiver instalado). Chamado junto com o
     * passo comum do jogo (PassoVazioMixin). O volume e baixo o bastante para a terra continuar audivel.
     */
    public static void somEspecial(Entity entidade) {
        SoundEvent piso = BuiltInRegistries.SOUND_EVENT
                .getOptional(ResourceLocation.parse("the_beyond:block.auroracite.step")).orElse(null);
        if (piso != null) {
            entidade.playSound(piso, 0.25F, 0.9F + entidade.level().random.nextFloat() * 0.2F);
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> construtor) {
        construtor.add(POWERED);
    }

    /** Quanto tempo o mesmo bloco espera para soltar outro quadrado (igual ao auroracite). */
    private static final int ESPERA = 20;

    @Override
    public void stepOn(Level nivel, BlockPos pos, BlockState estado, Entity entidade) {
        if (nivel.isClientSide) {
            // quem pisa ve o quadrado na hora, no bloco em que pisou, sem esperar a resposta do servidor
            if (entidade instanceof Player jogador && jogador.isLocalPlayer() && andou(ULTIMA_CLIENTE, entidade)
                    && liberadoNoCliente(pos, nivel.getGameTime())) {
                nivel.addParticle(PassoParticula.PASSO.get(), pos.getX() + 0.5D, pos.getY() + 1.01D, pos.getZ() + 0.5D,
                        0.0D, 0.0D, 0.0D);
            }
        } else if (nivel instanceof ServerLevel servidor && andou(ULTIMA, entidade) && !estado.getValue(POWERED)) {
            servidor.setBlockAndUpdate(pos, estado.setValue(POWERED, true));
            servidor.scheduleTick(pos, this, ESPERA);
            // os outros veem pelo servidor; quem pisou ja desenhou o proprio
            for (ServerPlayer outro : servidor.players()) {
                if (outro != entidade) {
                    servidor.sendParticles(outro, PassoParticula.PASSO.get(), false, pos.getX() + 0.5D, pos.getY() + 1.01D,
                            pos.getZ() + 0.5D, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                }
            }
        }
        super.stepOn(nivel, pos, estado, entidade);
    }

    /**
     * Anda de verdade? Compara com a ultima posicao em que a entidade pisou num chao do Vazio (xo/zo falham no servidor,
     * onde o pacote de movimento chega em momentos diferentes do tick).
     */
    private static boolean andou(java.util.Map<Entity, double[]> ultima, Entity entidade) {
        double[] antes = ultima.put(entidade, new double[] {entidade.getX(), entidade.getZ()});
        return antes == null || Math.abs(entidade.getX() - antes[0]) + Math.abs(entidade.getZ() - antes[1]) > 0.02D;
    }

    private static boolean liberadoNoCliente(BlockPos pos, long agora) {
        Long ate = RECENTES.get(pos.asLong());
        if (ate != null && agora < ate && ate - agora <= ESPERA) {
            return false;
        }
        if (RECENTES.size() > 256) {
            RECENTES.clear();
        }
        RECENTES.put(pos.asLong(), agora + ESPERA);
        return true;
    }

    @Override
    protected void tick(BlockState estado, ServerLevel nivel, BlockPos pos, RandomSource aleatorio) {
        if (estado.getValue(POWERED)) {
            nivel.setBlockAndUpdate(pos, estado.setValue(POWERED, false));
        }
    }
}
