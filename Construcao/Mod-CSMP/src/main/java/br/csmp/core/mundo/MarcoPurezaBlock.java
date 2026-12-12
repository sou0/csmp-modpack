package br.csmp.core.mundo;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;
import java.util.UUID;

/**
 * Marco da Pureza: quem coloca o seu passa a dividir a localizacao da base com quem tambem tem um. Tocar num marco mostra
 * no chat onde estao os outros. Quem nao colocou o proprio nao ve ninguem.
 */
public class MarcoPurezaBlock extends Block {
    private static final VoxelShape FORMA = Shapes.or(
            Block.box(2, 0, 2, 14, 3, 14),
            Block.box(5, 3, 5, 11, 10, 11),
            Block.box(3, 10, 3, 13, 12, 13),
            Block.box(6, 12, 6, 10, 16, 10));

    private static final String[] RUMOS =
            {"norte", "nordeste", "leste", "sudeste", "sul", "sudoeste", "oeste", "noroeste"};

    public MarcoPurezaBlock(Properties propriedades) {
        super(propriedades);
    }

    @Override
    protected VoxelShape getShape(BlockState estado, BlockGetter mundo, BlockPos pos, CollisionContext contexto) {
        return FORMA;
    }

    @Override
    public void setPlacedBy(Level mundo, BlockPos pos, BlockState estado, LivingEntity quem, ItemStack item) {
        super.setPlacedBy(mundo, pos, estado, quem, item);
        if (!(quem instanceof ServerPlayer jogador) || jogador.getServer() == null) {
            return;
        }
        MarcosPureza dados = MarcosPureza.de(jogador.getServer());
        boolean mudou = dados.tem(jogador.getUUID());
        dados.registrar(jogador.getUUID(),
                new MarcosPureza.Marco(jogador.getGameProfile().getName(), mundo.dimension(), pos.immutable()));
        mundo.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7F, 1.6F);
        jogador.sendSystemMessage(Component.literal(mudou
                        ? "Sua base mudou para este marco."
                        : "Sua base agora é dividida com quem também tem um Marco da Pureza.")
                .withStyle(ChatFormatting.GOLD));
        for (ServerPlayer outro : jogador.getServer().getPlayerList().getPlayers()) {
            if (outro != jogador && dados.tem(outro.getUUID())) {
                outro.sendSystemMessage(Component.literal(jogador.getGameProfile().getName()
                        + " acendeu um Marco da Pureza. Toque no seu para ver onde.").withStyle(ChatFormatting.YELLOW));
            }
        }
    }

    @Override
    protected void onRemove(BlockState estado, Level mundo, BlockPos pos, BlockState novo, boolean movido) {
        if (!novo.is(this) && !mundo.isClientSide && mundo.getServer() != null) {
            MarcosPureza.de(mundo.getServer()).tirar(mundo.dimension(), pos);
        }
        super.onRemove(estado, mundo, pos, novo, movido);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState estado, Level mundo, BlockPos pos, Player quem,
                                               BlockHitResult toque) {
        if (mundo.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(quem instanceof ServerPlayer jogador) || jogador.getServer() == null) {
            return InteractionResult.PASS;
        }
        MarcosPureza dados = MarcosPureza.de(jogador.getServer());
        if (!dados.tem(jogador.getUUID())) {
            jogador.sendSystemMessage(Component.literal("Coloque o seu Marco da Pureza para ver as bases dos outros.")
                    .withStyle(ChatFormatting.GRAY));
            return InteractionResult.CONSUME;
        }
        jogador.sendSystemMessage(Component.literal("✦ Bases da Pureza ✦").withStyle(ChatFormatting.GOLD,
                ChatFormatting.BOLD));
        int quantos = 0;
        for (Map.Entry<UUID, MarcosPureza.Marco> entrada : dados.todos().entrySet()) {
            if (entrada.getKey().equals(jogador.getUUID())) {
                continue;
            }
            jogador.sendSystemMessage(linha(jogador, entrada.getValue()));
            quantos++;
        }
        if (quantos == 0) {
            jogador.sendSystemMessage(Component.literal("Ninguém mais colocou um marco ainda.")
                    .withStyle(ChatFormatting.GRAY));
        }
        mundo.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 1.0F);
        return InteractionResult.CONSUME;
    }

    private static Component linha(ServerPlayer jogador, MarcosPureza.Marco marco) {
        BlockPos p = marco.pos();
        String texto = " — X " + p.getX() + ", Y " + p.getY() + ", Z " + p.getZ() + " (" + lugar(marco.dimensao()) + ")";
        if (jogador.level().dimension() == marco.dimensao()) {
            double dx = p.getX() + 0.5 - jogador.getX();
            double dz = p.getZ() + 0.5 - jogador.getZ();
            // no jogo o norte e -Z e o leste e +X
            int rumo = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dx, -dz)) / 45.0), 8);
            texto += " · " + Math.round(Math.sqrt(dx * dx + dz * dz)) + " blocos a " + RUMOS[rumo];
        }
        return Component.literal(marco.nome()).withStyle(ChatFormatting.WHITE)
                .append(Component.literal(texto).withStyle(ChatFormatting.GRAY));
    }

    private static String lugar(ResourceKey<Level> dimensao) {
        if (dimensao == Level.OVERWORLD) {
            return "mundo normal";
        }
        if (dimensao == Level.NETHER) {
            return "Nether";
        }
        if (dimensao == Level.END) {
            return "End";
        }
        return dimensao.location().getPath().replace('_', ' ');
    }

    @Override
    public void animateTick(BlockState estado, Level mundo, BlockPos pos, RandomSource sorte) {
        if (sorte.nextInt(3) == 0) {
            mundo.addParticle(ParticleTypes.END_ROD,
                    pos.getX() + 0.3 + sorte.nextDouble() * 0.4, pos.getY() + 1.05,
                    pos.getZ() + 0.3 + sorte.nextDouble() * 0.4, 0.0, 0.015 + sorte.nextDouble() * 0.02, 0.0);
        }
    }
}
