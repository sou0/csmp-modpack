package br.csmp.core.arauto;

import br.csmp.core.CsmpRegistro;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Os itens do Voto do Arauto: Semente Abissal, Coracao de Raiz, Ancora Solar, Frasco de Luz Liquida e Lamina Purificadora. */
public final class ItensArauto {
    /** Coracao do Warden = o do Deeper and Darker; o nosso item antigo saiu (22/12). */
    public static net.minecraft.world.item.Item coracaoDeWarden() {
        net.minecraft.world.item.Item dd = net.minecraft.core.registries.BuiltInRegistries.ITEM
                .get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("deeperdarker", "heart_of_the_deep"));
        return dd;
    }

    private ItensArauto() {}

    private static boolean plantavel(BlockState b) {
        return b.is(BlockTags.DIRT) || b.is(BlockTags.SAND) || b.is(BlockTags.BASE_STONE_OVERWORLD) || b.is(Blocks.GRAVEL)
                || b.is(Blocks.SNOW_BLOCK) || b.is(Blocks.CLAY) || b.is(Blocks.MUD);
    }

    private static void dica(List<Component> linhas, String texto) {
        linhas.add(Component.literal(texto).withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
    }

    // ------------------------------------------------------------------ Semente Abissal

    public static class SementeItem extends Item {
        public SementeItem(Properties p) {
            super(p);
        }

        @Override
        public InteractionResult useOn(UseOnContext ctx) {
            if (ctx.getLevel().isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            if (!(ctx.getPlayer() instanceof ServerPlayer p) || !(ctx.getLevel() instanceof ServerLevel mundo)) {
                return InteractionResult.PASS;
            }
            String nao = Missao.podePlantarSemente(p);
            // a noite e o sino sao da missao; fora dela a semente pega em qualquer terra
            boolean missao = Missao.naMissao(p, 2);
            if (nao == null && missao && !mundo.isNight()) {
                nao = "A semente só aceita a escuridão da noite.";
            }
            BlockPos pos = ctx.getClickedPos();
            if (nao == null && missao && !sinoPerto(mundo, pos)) {
                nao = "Ela quer o silêncio de um sino de vila. Procure um.";
            }
            if (nao == null && (!plantavel(mundo.getBlockState(pos)) || mundo.getBlockEntity(pos) != null)) {
                nao = "Esta terra não serve.";
            }
            if (nao != null) {
                NucleoEntity.sussurro(p, nao);
                return InteractionResult.FAIL;
            }
            Raiz.plantar(mundo, pos, p.getUUID(), Raiz.TIPO_SEMENTE, missao ? 0 : Raiz.RAIO_SEMENTE);
            mundo.playSound(null, pos, SoundEvents.SCULK_CATALYST_PLACE, SoundSource.BLOCKS, 1.0F, 0.6F);
            if (!p.getAbilities().instabuild) {
                ctx.getItemInHand().shrink(1);
            }
            Missao.plantouSemente(p, pos);
            return InteractionResult.CONSUME;
        }

        private static boolean sinoPerto(ServerLevel mundo, BlockPos pos) {
            for (BlockPos b : BlockPos.betweenClosed(pos.offset(-12, -8, -12), pos.offset(12, 8, 12))) {
                if (mundo.getBlockState(b).is(Blocks.BELL)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void appendHoverText(ItemStack s, TooltipContext c, List<Component> linhas, TooltipFlag f) {
            dica(linhas, "Bebe o silêncio dos sinos.");
        }
    }

    // ------------------------------------------------------------------ Coracao de Raiz

    public static class RaizItem extends BlockItem {
        public RaizItem(Block bloco, Properties p) {
            super(bloco, p);
        }

        @Override
        public InteractionResult useOn(UseOnContext ctx) {
            if (ctx.getLevel().isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            if (!(ctx.getPlayer() instanceof ServerPlayer p) || !(ctx.getLevel() instanceof ServerLevel mundo)) {
                return InteractionResult.PASS;
            }
            String nao = Missao.podePlantarCoracao(p);
            BlockPos pos = ctx.getClickedPos();
            if (nao == null && !mundo.canSeeSky(pos.above())) {
                nao = "Ele precisa do céu aberto.";
            }
            if (nao == null && (!plantavel(mundo.getBlockState(pos)) || mundo.getBlockEntity(pos) != null)) {
                nao = "Esta terra não serve.";
            }
            if (nao != null) {
                NucleoEntity.sussurro(p, nao);
                return InteractionResult.FAIL;
            }
            Raiz.plantar(mundo, pos, p.getUUID(), Raiz.TIPO_CORACAO, Raiz.RAIO_CORACAO);
            mundo.playSound(null, pos, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 1.5F, 0.5F);
            if (!p.getAbilities().instabuild) {
                ctx.getItemInHand().shrink(1);
            }
            Missao.plantouCoracao(p, pos);
            return InteractionResult.CONSUME;
        }

        @Override
        public void appendHoverText(ItemStack s, TooltipContext c, List<Component> linhas, TooltipFlag f) {
            dica(linhas, "Ainda bate.");
        }
    }

    // ------------------------------------------------------------------ Ancora Solar

    public static class AncoraItem extends BlockItem {
        /** A ancora so vale no quadrado 3x3 bem embaixo do Nucleo (pedido do lider, 22/12). */
        private static final int LADO = 1;
        /** O obelisco tem uns 3 blocos: abaixo disto ele nao encosta no Nucleo. */
        private static final double FOLGA = 3.0D;

        public AncoraItem(Block bloco, Properties p) {
            super(bloco, p);
        }

        @Override
        public InteractionResult useOn(UseOnContext ctx) {
            if (ctx.getLevel().isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            if (!(ctx.getPlayer() instanceof ServerPlayer p) || !(ctx.getLevel() instanceof ServerLevel mundo)) {
                return InteractionResult.PASS;
            }
            if (Arauto.eh(p)) {
                p.hurt(p.damageSources().inFire(), 2.0F);
                NucleoEntity.sussurro(p, "A luz queima suas mãos.");
                return InteractionResult.FAIL;
            }
            BlockPos pos = new net.minecraft.world.item.context.BlockPlaceContext(ctx).getClickedPos();
            Monolito.Dados d = Monolito.perto(mundo, pos.getX() + 0.5D, pos.getZ() + 0.5D, 3.0D);
            if (d == null || Math.abs(pos.getX() - d.centro.getX()) > LADO || Math.abs(pos.getZ() - d.centro.getZ()) > LADO) {
                p.displayClientMessage(Component.literal("A âncora precisa ficar bem embaixo do Núcleo de um Monolito.")
                        .withStyle(ChatFormatting.GOLD), true);
                return InteractionResult.FAIL;
            }
            if (pos.getY() < d.centro.getY() || pos.getY() + FOLGA > d.centro.getY() + d.alturaNucleo) {
                p.displayClientMessage(Component.literal(pos.getY() < d.centro.getY()
                        ? "A âncora precisa ficar bem embaixo do Núcleo de um Monolito."
                        : "Alto demais: a âncora encostaria no Núcleo.").withStyle(ChatFormatting.GOLD), true);
                return InteractionResult.FAIL;
            }
            if (d.estado != Monolito.Estado.ATIVO || (d.cerco != null && d.cerco.ancorasFaltando() == 0)) {
                p.displayClientMessage(Component.literal("Este Monolito não pode ser cercado agora.").withStyle(ChatFormatting.GOLD), true);
                return InteractionResult.FAIL;
            }
            // poe o bloco (e gasta o item); se nao couber ali, nada acontece
            if (!super.useOn(ctx).consumesAction()) {
                return InteractionResult.FAIL;
            }
            AncoraEntity a = new AncoraEntity(CsmpRegistro.ANCORA.get(), mundo);
            a.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, 0.0F, 0.0F);
            a.monolito = d.nome;
            mundo.addFreshEntity(a);
            mundo.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 3.0F, 1.0F);
            mundo.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1.0F, 0.6F);
            ArautoLog.evento("Cerco", p.getGameProfile().getName() + " cravou uma Âncora Solar perto do Monolito " + d.nome + ".");
            Cerco.comecar(mundo, d, a, false);
            return InteractionResult.CONSUME;
        }

        @Override
        public boolean isFoil(ItemStack s) {
            return true;
        }

        @Override
        public void appendHoverText(ItemStack s, TooltipContext c, List<Component> linhas, TooltipFlag f) {
            linhas.add(Component.literal("Coloque bem embaixo do Núcleo de um Monolito para cercá-lo.").withStyle(ChatFormatting.GOLD));
        }
    }

    // ------------------------------------------------------------------ Juizo

    public static class FrascoItem extends Item {
        public FrascoItem(Properties p) {
            super(p);
        }

        @Override
        public InteractionResult interactLivingEntity(ItemStack s, Player quem, LivingEntity alvo, InteractionHand mao) {
            if (quem.level().isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            if (quem instanceof ServerPlayer q && alvo instanceof ServerPlayer a
                    && (br.csmp.core.sculk.EstatuaSculk.curarComFrasco(q, a.getUUID()) || Juizo.purificar(a, q))) {
                s.shrink(1);
                return InteractionResult.CONSUME;
            }
            return InteractionResult.PASS;
        }

        @Override
        public net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level mundo, Player quem, InteractionHand mao) {
            ItemStack s = quem.getItemInHand(mao);
            mundo.playSound(null, quem.getX(), quem.getY(), quem.getZ(), SoundEvents.SPLASH_POTION_THROW, SoundSource.PLAYERS,
                    0.5F, 0.4F / (mundo.getRandom().nextFloat() * 0.4F + 0.8F));
            if (!mundo.isClientSide()) {
                FrascoArremessado frasco = new FrascoArremessado(mundo, quem);
                frasco.setItem(s);
                frasco.shootFromRotation(quem, quem.getXRot(), quem.getYRot(), -10.0F, 0.6F, 1.0F);
                mundo.addFreshEntity(frasco);
            }
            quem.awardStat(net.minecraft.stats.Stats.ITEM_USED.get(this));
            if (!quem.getAbilities().instabuild) {
                s.shrink(1);
            }
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(s, mundo.isClientSide());
        }

        @Override
        public void appendHoverText(ItemStack s, TooltipContext c, List<Component> linhas, TooltipFlag f) {
            linhas.add(Component.literal("Arremesse: o sculk em volta volta a ser o que era. Numa estátua de sculk ou num Arauto caído, cura.").withStyle(ChatFormatting.GOLD));
        }
    }

    public static class LaminaItem extends SwordItem {
        public LaminaItem(Properties p) {
            super(Tiers.GOLD, p.attributes(SwordItem.createAttributes(Tiers.GOLD, 3, -2.4F)));
        }

        @Override
        public boolean isFoil(ItemStack s) {
            return true;
        }

        @Override
        public void appendHoverText(ItemStack s, TooltipContext c, List<Component> linhas, TooltipFlag f) {
            linhas.add(Component.literal("Golpeie um Arauto caído para executá-lo.").withStyle(ChatFormatting.GOLD));
        }
    }
}
