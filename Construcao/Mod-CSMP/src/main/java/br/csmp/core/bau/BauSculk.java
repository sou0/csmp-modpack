package br.csmp.core.bau;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.comando.Msg;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SculkChargeParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * O Bau de Sculk do administrador: marca um bloco com a ferramenta, escolhe os itens num bau e, ao concluir, sai em
 * cima do bloco uma base de sculk 3x3 e o bau brota no meio dela. So OP em vanish.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class BauSculk {
    /** Bloco marcado por cada administrador (some quando o servidor reinicia). */
    static final Map<UUID, GlobalPos> MARCADO = new ConcurrentHashMap<>();

    private BauSculk() {}

    /** OP em vanish. Sem o Vanishmod instalado (mundo de teste) basta ser OP. */
    static boolean pode(Player jogador) {
        if (!jogador.hasPermissions(2)) return false;
        try {
            Class<?> vanish = Class.forName("redstonedubstep.mods.vanishmod.VanishUtil");
            return (Boolean) vanish.getMethod("isVanished", Player.class).invoke(null, jogador);
        } catch (ClassNotFoundException e) {
            return true;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    static void recusar(Player jogador) {
        aviso(jogador, jogador.hasPermissions(2)
                ? "Entre em vanish para usar o baú de sculk." : "So administradores usam isto.", ChatFormatting.RED);
    }

    private static void aviso(Player jogador, String texto, ChatFormatting cor) {
        jogador.displayClientMessage(Component.literal(texto).withStyle(cor), true);
    }

    static void marcar(ServerPlayer jogador, BlockPos pos) {
        MARCADO.put(jogador.getUUID(), GlobalPos.of(jogador.level().dimension(), pos.immutable()));
        jogador.playNotifySound(SoundEvents.SCULK_CLICKING, SoundSource.PLAYERS, 1.0F, 1.2F);
        aviso(jogador, "Bloco marcado (" + pos.getX() + " " + pos.getY() + " " + pos.getZ()
                + "). Agora use /csmp bau criar", ChatFormatting.AQUA);
    }

    // ------------------------------------------------------------------ comando

    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("bau")
                .then(Commands.literal("ferramenta").executes(ctx -> ferramenta(ctx.getSource())))
                .then(Commands.literal("criar").executes(ctx -> criar(ctx.getSource(), false))
                        .then(Commands.literal("caos").executes(ctx -> criar(ctx.getSource(), false)))
                        .then(Commands.literal("pureza").executes(ctx -> criar(ctx.getSource(), true)))
                        .then(Commands.literal("oferenda").executes(ctx -> criarOferenda(ctx.getSource(), false))
                                .then(Commands.literal("caos").executes(ctx -> criarOferenda(ctx.getSource(), false)))
                                .then(Commands.literal("pureza").executes(ctx -> criarOferenda(ctx.getSource(), true)))))
                .then(Oferendas.comando());
    }

    private static int ferramenta(CommandSourceStack fonte) throws CommandSyntaxException {
        ServerPlayer jogador = fonte.getPlayerOrException();
        ItemStack pilha = new ItemStack(CsmpRegistro.SELECIONADOR_SCULK.get());
        if (!jogador.getInventory().add(pilha)) jogador.drop(pilha, false);
        Msg.ok(fonte, "Clique num bloco com o {Selecionador Sculk} e depois use {/csmp bau criar} (ou {/csmp bau criar pureza}). Para receber itens dos jogadores: {/csmp bau oferendas criar caos} ou {pureza}.", false);
        return 1;
    }

    private static int criar(CommandSourceStack fonte, boolean pureza) throws CommandSyntaxException {
        ServerPlayer jogador = fonte.getPlayerOrException();
        if (!pode(jogador)) {
            Msg.erro(fonte, "Você precisa estar em vanish.");
            return 0;
        }
        String problema = conferirLugar(jogador);
        if (problema != null) {
            Msg.erro(fonte, problema);
            return 0;
        }
        jogador.openMenu(new SimpleMenuProvider((id, inventario, p) -> new BauSculkMenu(id, inventario, pureza),
                Component.literal("Novo " + BauSculkBlock.nome(pureza))), dados -> {
                    dados.writeBoolean(true);
                    dados.writeBoolean(pureza);
                });
        return 1;
    }

    /** O motivo de o bau nao poder nascer no lugar marcado, ou null se esta tudo certo. */
    private static String conferirLugar(ServerPlayer jogador) {
        GlobalPos marcado = MARCADO.get(jogador.getUUID());
        if (marcado == null && jogador.pick(8.0D, 1.0F, false) instanceof net.minecraft.world.phys.BlockHitResult olhando
                && olhando.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            // sem a ferramenta vale o bloco para onde ele esta olhando
            marcado = GlobalPos.of(jogador.level().dimension(), olhando.getBlockPos().immutable());
            MARCADO.put(jogador.getUUID(), marcado);
        }
        if (marcado == null) return "Olhe para o bloco onde o baú vai ficar (ou marque com /csmp bau ferramenta).";
        if (!marcado.dimension().equals(jogador.level().dimension())) return "O bloco marcado esta em outra dimensao.";
        BlockPos base = marcado.pos().above();
        ServerLevel nivel = jogador.serverLevel();
        if (!nivel.isLoaded(base) || nivel.isOutsideBuildHeight(base.above())) return "O bloco marcado esta longe demais.";
        if (!livre(nivel, base) || !livre(nivel, base.above())) MARCADO.remove(jogador.getUUID());
        if (!livre(nivel, base) || !livre(nivel, base.above())) return "Já há algo em cima do bloco marcado.";
        return null;
    }

    private static boolean livre(ServerLevel nivel, BlockPos pos) {
        var estado = nivel.getBlockState(pos);
        return estado.canBeReplaced() && estado.getFluidState().isEmpty();
    }

    /**
     * A base de sculk: um miolo 3x3 cheio (o bau em cima do meio) e em volta uma borda esfarrapada, com pedacos
     * soltos, montinhos e veias, para nao parecer um quadrado.
     */
    private static void erguerBase(ServerLevel nivel, BlockPos meio, BauSculkBE bau) {
        RandomSource sorte = nivel.getRandom();
        var sculk = CsmpRegistro.SCULK_DO_BAU.get().defaultBlockState();
        var veia = CsmpRegistro.VEIA_DO_BAU.get().defaultBlockState();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int anel = Math.max(Math.abs(dx), Math.abs(dz));
                float chance = anel <= 1 ? 1.0F
                        : anel == 2 ? (Math.abs(dx) == Math.abs(dz) ? 0.2F : 0.55F)
                        : Math.min(Math.abs(dx), Math.abs(dz)) <= 1 ? 0.18F : 0.03F;
                if (sorte.nextFloat() >= chance) continue;

                BlockPos p = meio.offset(dx, 0, dz);
                var estado = nivel.getBlockState(p);
                boolean natural = estado.is(BlockTags.SCULK_REPLACEABLE) && nivel.getBlockEntity(p) == null;
                if (anel <= 1) {
                    if (!p.equals(meio) && !livre(nivel, p) && !natural) continue;
                } else if (!natural && !(livre(nivel, p) && apoiado(nivel, p)) || !vazio(nivel, p)) {
                    continue;   // fora do miolo nada flutua nem nasce dentro de alguem
                }
                bau.erguer(nivel, p, sculk);
                nivel.sendParticles(new SculkChargeParticleOptions(0.0F), p.getX() + 0.5, p.getY() + 1.02,
                        p.getZ() + 0.5, 4, 0.3, 0.02, 0.3, 0.01);

                BlockPos acima = p.above();
                if (p.equals(meio) || !nivel.getBlockState(acima).isAir()) continue;
                if (anel == 2 && sorte.nextFloat() < 0.3F && vazio(nivel, acima)) {
                    bau.trocar(nivel, acima, sculk);
                } else if (sorte.nextFloat() < 0.35F) {
                    bau.trocar(nivel, acima, veia);
                }
            }
        }
    }

    private static boolean apoiado(ServerLevel nivel, BlockPos pos) {
        return nivel.getBlockState(pos.below()).isFaceSturdy(nivel, pos.below(), Direction.UP);
    }

    static boolean vazio(ServerLevel nivel, BlockPos pos) {
        return nivel.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty();
    }

    /** Botao Concluir: passa os itens (as proprias pilhas, com tudo o que tem dentro) para o bau e comeca o ritual. */
    static boolean concluir(ServerPlayer jogador, BauSculkMenu menu) {
        if (!pode(jogador)) {
            recusar(jogador);
            return false;
        }
        String problema = conferirLugar(jogador);
        if (problema != null) {
            aviso(jogador, problema, ChatFormatting.RED);
            return false;
        }
        if (menu.itens.isEmpty()) {
            aviso(jogador, "Coloque pelo menos um item no bau.", ChatFormatting.RED);
            return false;
        }
        return nascer(jogador, menu.pureza(), menu);
    }

    /** O bau chega no bloco marcado: com os itens do menu (premios) ou vazio, como Bau de Oferendas (menu null). */
    private static boolean nascer(ServerPlayer jogador, boolean pureza, BauSculkMenu menu) {
        ServerLevel nivel = jogador.serverLevel();
        BlockPos meio = MARCADO.get(jogador.getUUID()).pos().above();
        // o do Caos brota em cima de um monte de sculk; o da Pureza pousa direto no bloco marcado
        BlockPos pos = pureza ? meio : meio.above();
        var estado = (pureza ? CsmpRegistro.BAU_PUREZA : CsmpRegistro.BAU_SCULK).get().defaultBlockState()
                .setValue(BauSculkBlock.FACING, jogador.getDirection().getOpposite());
        var anterior = nivel.getBlockState(pos);
        nivel.setBlockAndUpdate(pos, estado);
        if (!(nivel.getBlockEntity(pos) instanceof BauSculkBE bau)) {
            return false;   // os itens continuam no menu e voltam para ele
        }
        MARCADO.remove(jogador.getUUID());
        bau.lembrar(pos, anterior);
        if (!pureza) erguerBase(nivel, meio, bau);
        if (menu == null) {
            bau.virarOferenda();
        } else {
            for (int i = 0; i < BauSculkMenu.TAMANHO; i++) {
                bau.setItem(i, menu.itens.removeItemNoUpdate(i));
            }
        }
        if (pureza) {
            bau.nascerEm(nivel.getGameTime() + RitualPureza.IMPACTO);
            RitualPureza.comecar(nivel, pos);
            aviso(jogador, "A Pureza ouviu. Olhe para o céu...", ChatFormatting.GOLD);
        } else {
            bau.nascerEm(nivel.getGameTime() + RitualDoBau.NASCIMENTO);
            RitualDoBau.comecar(nivel, pos);
            aviso(jogador, menu == null ? "O sculk quer oferendas..." : "O sculk aceitou a oferenda...", ChatFormatting.DARK_AQUA);
        }
        return true;
    }

    static int criarOferenda(CommandSourceStack fonte, boolean pureza) throws CommandSyntaxException {
        ServerPlayer jogador = fonte.getPlayerOrException();
        if (!pode(jogador)) {
            Msg.erro(fonte, "Você precisa estar em vanish.");
            return 0;
        }
        String problema = conferirLugar(jogador);
        if (problema != null) {
            Msg.erro(fonte, problema);
            return 0;
        }
        if (!nascer(jogador, pureza, null)) {
            Msg.erro(fonte, "O baú não conseguiu nascer ali.");
            return 0;
        }
        Msg.ok(fonte, "Baú de Oferendas a caminho. O que deixarem nele aparece em {/csmp bau oferendas}; "
                + "para tirar o baú, quebre-o no criativo.", false);
        return 1;
    }

    /** Segurando a ferramenta, o bloco marcado fica contornado (so o proprio administrador ve). */
    @SubscribeEvent
    public static void mostrarMarcado(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador) || jogador.tickCount % 8 != 0) return;
        if (!jogador.getMainHandItem().is(CsmpRegistro.SELECIONADOR_SCULK.get())) return;
        GlobalPos marcado = MARCADO.get(jogador.getUUID());
        if (marcado == null || !marcado.dimension().equals(jogador.level().dimension())) return;
        BlockPos p = marcado.pos();
        for (int i = 0; i <= 4; i++) {
            double a = i / 4.0;
            for (double[] ponto : new double[][] {{a, 0}, {a, 1}, {0, a}, {1, a}}) {
                jogador.serverLevel().sendParticles(jogador, ParticleTypes.SCULK_CHARGE_POP, true,
                        p.getX() + ponto[0], p.getY() + 1.05, p.getZ() + ponto[1], 1, 0, 0, 0, 0);
            }
        }
    }
}
