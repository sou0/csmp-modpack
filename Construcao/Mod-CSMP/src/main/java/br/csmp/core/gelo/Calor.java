package br.csmp.core.gelo;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * O calor contra o Homem de Gelo. A cada segundo soma o calor que ele sente; cada 10 pontos viram meio coração de dano.
 *
 * Chapéu de palha na cabeça: nada de sol nem de ar quente, e o calor de fogo, lava e Nether cai pela metade.
 *
 * Quanto cada coisa esquenta, por segundo (perto da fonte; cai com a distância):
 *   lava, magma, areia em chamas ............................ 8   (até 4 blocos)
 *   fogo, fogueira, fornalha/fogão/fornalha de trem acesos,
 *   blaze burner do Create, braseiros, fogo mágico ........... 4   (até 3 blocos)
 *   tocha, lanterna, vela acesa, abóbora com vela ............ 1,2 (até 2 blocos; sozinha nunca o deixa com menos de 4 corações)
 *   tocha/lanterna na mão: 0,6; balde de lava na mão: 2
 *   sol no céu aberto ........................................ 2,5 (4 em deserto, savana e terras áridas). O chapéu de palha tira tudo.
 *   ar quente (temperatura do Create: Atmospherics acima de 30 °C) até 2,5 (sem o mod: bioma quente de dia, 1,5). O chapéu tira tudo.
 *   Nether ................................................... 3
 * Molhado (chuva ou água) o calor cai para 40%. O frio por perto (gelo, neve, máquinas de frio) desconta o calor.
 *
 * O frio por perto: gelo azul, neve em pó, máquinas do Frostworks e o ventilador de frio contam 3; gelo, gelo compactado,
 * neve, água gelada, flor de gelo e minério gelado contam 1. Com 6 ou mais ele fica no estado de frio (mais forte).
 * O gelo que ele mesmo faz andando na água não conta.
 */
final class Calor {
    private static final double POR_MEIO_CORACAO = 10.0;
    private static final Map<UUID, Double> ACUMULADO = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> ULTIMO_AVISO = new ConcurrentHashMap<>();

    private static final Set<String> FORTE = Set.of("create_abyss:magma", "create_abyss:burning_sand",
            "ars_elemental:magma_upstream");
    private static final Set<String> MEDIO = Set.of("ars_nouveau:magic_fire", "ars_elemental:fire_turret",
            "create_abyss:burning_wood", "the_beyond:void_flame", "the_beyond:bonfire", "create:lit_blaze_burner");
    private static final Set<String> FRIO_FORTE = Set.of("frostworks:cold_wall", "frostworks:vent",
            "frostworks:cryo_infuser", "frostworks:frosium", "aerowarptics:cooling_vent");
    private static final Set<String> FRIO = Set.of("ars_nouveau:frostaya_pod", "deeperdarker:ice_lily",
            "aeronauticswinds:cold_water");

    /** O que ele sente em volta agora. {@code soFraco}: só tocha/lanterna/vela esquentando. */
    record Leitura(double forte, double medio, double fraco, int frio) {
        boolean soFraco() {
            return forte <= 0 && medio <= 0;
        }
    }

    private Calor() {}

    /** Lê os blocos em volta (raio 4). Usado também para saber se ele está no frio. */
    static Leitura ler(ServerLevel nivel, ServerPlayer jogador) {
        double forte = 0, medio = 0, fraco = 0;
        int frio = 0;
        double cx = jogador.getX(), cy = jogador.getY() + 0.9, cz = jogador.getZ();
        BlockPos base = jogador.blockPosition();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    p.set(base.getX() + dx, base.getY() + dy, base.getZ() + dz);
                    if (!nivel.isLoaded(p)) continue;
                    BlockState s = nivel.getBlockState(p);
                    if (s.isAir()) continue;
                    int tipo = tipo(s);
                    if (tipo == 0) continue;
                    double ddx = p.getX() + 0.5 - cx, ddy = p.getY() + 0.5 - cy, ddz = p.getZ() + 0.5 - cz;
                    double d = Math.sqrt(ddx * ddx + ddy * ddy + ddz * ddz);
                    switch (tipo) {
                        case 3 -> { if (d <= 4.5) forte += 8.0 * (1.0 - d / 5.5); }
                        case 2 -> { if (d <= 3.5) medio += 4.0 * (1.0 - d / 4.5); }
                        case 1 -> { if (d <= 2.5) fraco += 1.2 * (1.0 - d / 3.5); }
                        case -1 -> { if (d <= 3.5) frio += 1; }
                        case -2 -> { if (d <= 3.5) frio += 3; }
                        default -> { }
                    }
                }
            }
        }
        for (InteractionHand mao : InteractionHand.values()) {
            ItemStack item = jogador.getItemInHand(mao);
            if (item.is(Items.LAVA_BUCKET)) medio += 2.0;
            else if (item.is(Items.TORCH) || item.is(Items.SOUL_TORCH) || item.is(Items.LANTERN) || item.is(Items.SOUL_LANTERN)) fraco += 0.6;
        }
        return new Leitura(Math.min(forte, 12.0), Math.min(medio, 7.0), Math.min(fraco, 2.5), Math.min(frio, 30));
    }

    /** 3 forte, 2 médio, 1 fraco, 0 nada, -1 frio, -2 frio forte. */
    private static int tipo(BlockState s) {
        if (s.getFluidState().is(FluidTags.LAVA) || s.is(Blocks.LAVA_CAULDRON) || s.is(Blocks.MAGMA_BLOCK)) return 3;
        if (s.is(Blocks.FROSTED_ICE)) return 0;   // o gelo que ele mesmo faz na água
        if (s.is(Blocks.BLUE_ICE) || s.is(Blocks.POWDER_SNOW)) return -2;
        if (s.is(Blocks.ICE) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SNOW)) return -1;
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
        if (FORTE.contains(id)) return 3;
        if (FRIO_FORTE.contains(id)) return -2;
        if (FRIO.contains(id) || id.startsWith("frostworks:chilled_")) return -1;
        if (s.hasProperty(BlockStateProperties.LIT) && !s.getValue(BlockStateProperties.LIT)) return 0;
        if (id.equals("create:blaze_burner")) return chamaDoBlaze(s);
        String nome = id.substring(id.indexOf(':') + 1);
        if (s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.getBlock() instanceof AbstractFurnaceBlock
                || MEDIO.contains(id) || nome.contains("stove") || nome.contains("firebox")
                || (nome.contains("brazier") && !nome.contains("relay"))) return 2;
        if (id.equals("aeronauticswinds:hot_water")) return 1;
        if (nome.contains("magelight")) return 0;   // luz mágica não esquenta
        if (s.is(BlockTags.CANDLES) || s.is(BlockTags.CANDLE_CAKES) || s.is(Blocks.JACK_O_LANTERN)
                || nome.endsWith("torch") || nome.contains("lantern")) return 1;
        return 0;
    }

    /** O blaze burner do Create: apagado não esquenta, em brasa esquenta pouco, aceso esquenta como fogo. */
    private static int chamaDoBlaze(BlockState s) {
        for (Property<?> prop : s.getProperties()) {
            if (!prop.getName().equals("blaze")) continue;
            String v = s.getValue(prop).toString().toLowerCase();
            return v.equals("none") ? 0 : v.equals("smouldering") ? 1 : 2;
        }
        return 2;
    }

    /** Aplica o calor do segundo. {@code sol}: céu aberto de dia; {@code nether}: na dimensão quente. */
    static void aplicar(ServerPlayer jogador, Leitura l, boolean sol, boolean nether, double ar) {
        UUID id = jogador.getUUID();
        ServerLevel nivel = jogador.serverLevel();
        boolean chapeu = jogador.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)
                .is(br.csmp.core.CsmpRegistro.CHAPEU_DE_SOL.get());
        BlockPos pos = jogador.blockPosition();
        boolean biomaQuente = nivel.getBiome(pos).value().getBaseTemperature() > 1.0F;

        double doSol = sol && !chapeu ? (biomaQuente ? 4.0 : 2.5) : 0.0;
        double doAr;
        if (chapeu) doAr = 0.0;
        else if (!Double.isNaN(ar)) doAr = Math.max(0.0, Math.min(2.5, (ar - 30.0) / 4.0));
        else doAr = biomaQuente && nivel.isDay() && !nether ? 1.5 : 0.0;
        double doNether = nether ? 3.0 : 0.0;

        // quanto mais gelo no corpo, mais o fogo e a lava por perto o derretem
        double total = (l.forte() + l.medio()) * GeloNoCorpo.fraquezaAoFogo(jogador) + l.fraco() + doNether;
        if (chapeu) total *= 0.5;
        total += doSol + doAr;
        if (jogador.isInWaterRainOrBubble()) total *= 0.4;
        total = Math.max(0.0, total - l.frio() * 0.25);
        if (total <= 0.05) {
            ACUMULADO.computeIfPresent(id, (k, v) -> v > 2.0 ? v - 2.0 : null);
            return;
        }
        if (jogador.isCreative() || jogador.isSpectator()) return;

        double acumulado = ACUMULADO.merge(id, total, Double::sum);
        if (acumulado < POR_MEIO_CORACAO) return;
        ACUMULADO.put(id, acumulado - POR_MEIO_CORACAO);

        // tocha, lanterna e vela sozinhas so incomodam: nunca o deixam com menos de 4 coracoes
        boolean soFraco = l.soFraco() && doSol <= 0 && doAr <= 0 && doNether <= 0;
        if (soFraco && jogador.getHealth() <= 8.0F) return;
        jogador.hurt(jogador.damageSources().dryOut(), 1.0F);

        nivel.sendParticles(ParticleTypes.FALLING_WATER, jogador.getX(), jogador.getY() + 1.4, jogador.getZ(),
                6, 0.3, 0.4, 0.3, 0.0);
        nivel.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.35F, 1.7F);
        int agora = jogador.tickCount;
        if (agora - ULTIMO_AVISO.getOrDefault(id, -1000) > 200) {
            ULTIMO_AVISO.put(id, agora);
            String causa = l.forte() > 0 ? "O calor da lava te derrete!"
                    : l.medio() > 0 ? "O fogo por perto te derrete!"
                    : doSol > 0 ? "O sol te derrete... um chapéu de palha ajudaria."
                    : doNether > 0 ? "O calor do Nether te derrete!"
                    : doAr > 0 ? "O ar quente te derrete... um chapéu de palha ajudaria." : "O calor da chama te incomoda.";
            jogador.displayClientMessage(Component.literal(causa).withStyle(ChatFormatting.GOLD), true);
        }
    }

    static void esquecer(UUID id) {
        ACUMULADO.remove(id);
        ULTIMO_AVISO.remove(id);
    }
}
