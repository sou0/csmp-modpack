package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import br.csmp.core.ServerCaos;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * O sculk acompanha o Medidor de Caos no overworld. Acima de 20% de caos ele se espalha pelo chao a partir do sculk
 * que ja existe (o natural e o que ele mesmo espalhou), ate uma quantidade por chunk que cresce com o caos (cerca de
 * 2/3 do chao do chunk em 100%). Quando o caos desce, ele recua pelo mesmo caminho: cada bloco que virou sculk fica
 * anotado no proprio chunk com o bloco que era antes, e volta na ordem contraria (o ultimo a virar sculk e o primeiro a
 * voltar). Sculk quebrado ou trocado por um jogador no meio do caminho e so esquecido. So mexe nos chunks perto dos
 * jogadores; os outros ficam como estao ate alguem chegar perto.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class SculkDoCaos {
    /** Um bloco mudado pelo caos: onde, o que era antes e se ali ficou sculk (true) ou ar (planta tirada de cima). */
    record Mudanca(long pos, BlockState antes, boolean sculk) {
        static final Codec<Mudanca> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("p").forGetter(Mudanca::pos),
                BlockState.CODEC.fieldOf("a").forGetter(Mudanca::antes),
                Codec.BOOL.fieldOf("s").forGetter(Mudanca::sculk)).apply(i, Mudanca::new));
    }

    /** As mudancas de um chunk, na ordem em que aconteceram. */
    public static final class Registro {
        final List<Mudanca> lista;
        int blocosSculk;

        Registro() {
            this(new ArrayList<>());
        }

        Registro(List<Mudanca> lista) {
            this.lista = new ArrayList<>(lista);
            for (Mudanca m : this.lista) {
                if (m.sculk()) blocosSculk++;
            }
        }

        static final Codec<Registro> CODEC = Mudanca.CODEC.listOf().xmap(Registro::new, r -> r.lista);
    }

    public static final DeferredRegister<AttachmentType<?>> ANEXOS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CsmpMod.ID);
    public static final Supplier<AttachmentType<Registro>> REGISTRO = ANEXOS.register("sculk_do_caos",
            () -> AttachmentType.builder(() -> new Registro()).serialize(Registro.CODEC).build());

    private static final int RAIO_CHUNKS = 3;      // chunks em volta de cada jogador
    private static final int CHUNKS_POR_VEZ = 3;   // chunks sorteados por jogador a cada passo
    private static final int MUDANCAS_POR_CHUNK = 3;
    private static final int INTERVALO = 4;        // ticks entre passos
    private static final int MAXIMO_POR_CHUNK = 170;

    private SculkDoCaos() {}

    public static void registrar(IEventBus modBus) {
        ANEXOS.register(modBus);
    }

    /** Quantos blocos de chao viram sculk por chunk neste nivel de caos (0 ate 20%, sobe mais rapido perto de 100%). */
    public static int alvo(int caos) {
        if (caos <= 20) return 0;
        double t = Math.min(1.0D, (caos - 20) / 80.0D);
        return (int) Math.round(Math.pow(t, 1.2D) * MAXIMO_POR_CHUNK);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        var servidor = evento.getServer();
        if (servidor.getTickCount() % INTERVALO != 0) return;
        ServerLevel mundo = servidor.overworld();
        if (mundo.players().isEmpty()) return;
        int alvo = alvo(ServerCaos.ler(servidor));
        RandomSource r = mundo.getRandom();
        for (ServerPlayer jogador : mundo.players()) {
            if (jogador.isSpectator()) continue;
            ChunkPos centro = jogador.chunkPosition();
            for (int i = 0; i < CHUNKS_POR_VEZ; i++) {
                int cx = centro.x + r.nextInt(RAIO_CHUNKS * 2 + 1) - RAIO_CHUNKS;
                int cz = centro.z + r.nextInt(RAIO_CHUNKS * 2 + 1) - RAIO_CHUNKS;
                processar(mundo, cx, cz, alvo, r);
            }
        }
    }

    /** Algumas mudancas num chunk: cresce se tem menos sculk do que o caos pede, recua se tem mais. */
    private static void processar(ServerLevel mundo, int cx, int cz, int alvo, RandomSource r) {
        LevelChunk chunk = mundo.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) return;
        Registro reg = chunk.getData(REGISTRO);
        for (int k = 0; k < MUDANCAS_POR_CHUNK; k++) {
            if (reg.blocosSculk < alvo) {
                crescer(mundo, chunk, reg, alvo, r);
            } else if (reg.blocosSculk > alvo) {
                recuar(mundo, chunk, reg);
            } else {
                break;
            }
        }
    }

    private static BlockPos chao(ServerLevel mundo, int x, int z) {
        return new BlockPos(x, mundo.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
    }

    /** Uma tentativa de espalhar: acha um sculk no chao deste chunk e passa para uma coluna vizinha. */
    private static void crescer(ServerLevel mundo, LevelChunk chunk, Registro reg, int alvo, RandomSource r) {
        BlockPos semente;
        if (!reg.lista.isEmpty() && r.nextFloat() < 0.75F) {
            // do sculk que o caos ja espalhou (a frente que avanca)
            Mudanca m = reg.lista.get(reg.lista.size() - 1 - r.nextInt(Math.min(reg.lista.size(), 48)));
            BlockPos p = BlockPos.of(m.pos());
            semente = chao(mundo, p.getX(), p.getZ());
        } else {
            // procura sculk natural (manchas da geracao, catalisadores) numa coluna qualquer do chunk
            semente = chao(mundo, chunk.getPos().getMinBlockX() + r.nextInt(16), chunk.getPos().getMinBlockZ() + r.nextInt(16));
        }
        if (!mundo.getBlockState(semente).is(Blocks.SCULK)) return;
        int dx = r.nextInt(3) - 1, dz = r.nextInt(3) - 1;
        if (dx == 0 && dz == 0) return;
        BlockPos alvoPos = chao(mundo, semente.getX() + dx, semente.getZ() + dz);
        if (Math.abs(alvoPos.getY() - semente.getY()) > 2) return; // nao sobe parede nem desce barranco
        LevelChunk destino = mundo.getChunkSource().getChunkNow(alvoPos.getX() >> 4, alvoPos.getZ() >> 4);
        if (destino == null) return;
        Registro regDestino = destino == chunk ? reg : destino.getData(REGISTRO);
        if (regDestino.blocosSculk >= alvo) return;
        BlockState antes = mundo.getBlockState(alvoPos);
        if (antes.is(Blocks.SCULK) || !antes.is(BlockTags.SCULK_REPLACEABLE) || antes.hasBlockEntity()) return;
        BlockPos cima = alvoPos.above();
        BlockState planta = mundo.getBlockState(cima);
        if (!planta.isAir()) {
            // so plantas baixas (grama, flores pequenas, neve fina); a planta sai e volta junto no recuo
            if (!planta.canBeReplaced() || !planta.getFluidState().isEmpty() || planta.hasBlockEntity()
                    || planta.getBlock() instanceof DoublePlantBlock || !mundo.getBlockState(cima.above()).isAir()) {
                return;
            }
            mundo.setBlock(cima, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            regDestino.lista.add(new Mudanca(cima.asLong(), planta, false));
        }
        mundo.setBlock(alvoPos, Blocks.SCULK.defaultBlockState(), Block.UPDATE_CLIENTS);
        regDestino.lista.add(new Mudanca(alvoPos.asLong(), antes, true));
        regDestino.blocosSculk++;
        destino.setUnsaved(true);
        if (r.nextInt(3) == 0) {
            mundo.playSound(null, alvoPos, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.BLOCKS, 0.6F, 0.8F + r.nextFloat() * 0.3F);
        }
        mundo.sendParticles(ParticleTypes.SCULK_CHARGE_POP, alvoPos.getX() + 0.5D, alvoPos.getY() + 1.05D,
                alvoPos.getZ() + 0.5D, 3, 0.3D, 0.0D, 0.3D, 0.01D);
    }

    /** Desfaz a ultima mudanca do chunk (se o bloco ainda estiver como o caos deixou). */
    private static boolean recuar(ServerLevel mundo, LevelChunk chunk, Registro reg) {
        if (reg.lista.isEmpty()) {
            reg.blocosSculk = 0;
            return false;
        }
        Mudanca m = reg.lista.remove(reg.lista.size() - 1);
        BlockPos p = BlockPos.of(m.pos());
        BlockState agora = mundo.getBlockState(p);
        if (m.sculk()) {
            reg.blocosSculk--;
            if (agora.is(Blocks.SCULK)) {
                mundo.setBlock(p, m.antes(), Block.UPDATE_CLIENTS);
                mundo.sendParticles(ParticleTypes.SCULK_SOUL, p.getX() + 0.5D, p.getY() + 1.1D, p.getZ() + 0.5D, 1, 0.2D, 0.0D, 0.2D, 0.02D);
            }
            // a planta que estava em cima desse bloco volta junto
            if (!reg.lista.isEmpty()) {
                Mudanca planta = reg.lista.get(reg.lista.size() - 1);
                if (!planta.sculk() && planta.pos() == p.above().asLong()) {
                    reg.lista.remove(reg.lista.size() - 1);
                    if (mundo.getBlockState(p.above()).isAir() && planta.antes().canSurvive(mundo, p.above())) {
                        mundo.setBlock(p.above(), planta.antes(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        } else if (agora.isAir() && m.antes().canSurvive(mundo, p)) {
            mundo.setBlock(p, m.antes(), Block.UPDATE_CLIENTS);
        }
        chunk.setUnsaved(true);
        return true;
    }

    // ------------------------------------------------------------------ comando

    /** /csmp sculk (ver) e /csmp sculk recuar (desfaz na hora tudo o que o caos espalhou perto de quem digitou). */
    public static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("sculk")
                .executes(ctx -> ver(ctx.getSource()))
                .then(Commands.literal("recuar").executes(ctx -> recuarTudo(ctx.getSource())))
                .then(Commands.literal("passo").then(Commands.argument("vezes", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 2000))
                        .executes(ctx -> passos(ctx.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "vezes")))));
    }

    private static int ver(CommandSourceStack fonte) {
        ServerLevel mundo = fonte.getServer().overworld();
        int caos = ServerCaos.ler(fonte.getServer());
        BlockPos p = BlockPos.containing(fonte.getPosition());
        LevelChunk chunk = mundo.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
        int aqui = chunk == null || fonte.getLevel() != mundo ? 0 : chunk.getData(REGISTRO).blocosSculk;
        fonte.sendSuccess(() -> Component.literal("Caos " + caos + "%: o sculk do caos vai ate " + alvo(caos)
                + " blocos por chunk. Neste chunk: " + aqui + "."), false);
        return 1;
    }

    /** Adianta o tempo do sculk: roda varias passadas em todos os chunks carregados num raio de 3 (testes e admin). */
    private static int passos(CommandSourceStack fonte, int vezes) {
        ServerLevel mundo = fonte.getServer().overworld();
        int alvo = alvo(ServerCaos.ler(fonte.getServer()));
        BlockPos p = BlockPos.containing(fonte.getPosition());
        for (int v = 0; v < vezes; v++) {
            for (int cx = (p.getX() >> 4) - RAIO_CHUNKS; cx <= (p.getX() >> 4) + RAIO_CHUNKS; cx++) {
                for (int cz = (p.getZ() >> 4) - RAIO_CHUNKS; cz <= (p.getZ() >> 4) + RAIO_CHUNKS; cz++) {
                    processar(mundo, cx, cz, alvo, mundo.getRandom());
                }
            }
        }
        fonte.sendSuccess(() -> Component.literal("Sculk do caos adiantado " + vezes + " passadas."), true);
        return vezes;
    }

    private static int recuarTudo(CommandSourceStack fonte) {
        ServerLevel mundo = fonte.getServer().overworld();
        BlockPos p = BlockPos.containing(fonte.getPosition());
        int desfeitos = 0;
        for (int cx = (p.getX() >> 4) - 8; cx <= (p.getX() >> 4) + 8; cx++) {
            for (int cz = (p.getZ() >> 4) - 8; cz <= (p.getZ() >> 4) + 8; cz++) {
                LevelChunk chunk = mundo.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                Registro reg = chunk.getData(REGISTRO);
                while (recuar(mundo, chunk, reg)) {
                    desfeitos++;
                }
            }
        }
        int n = desfeitos;
        fonte.sendSuccess(() -> Component.literal("Sculk do caos desfeito: " + n + " blocos (chunks carregados num raio de 8)."
                + " Ele volta a crescer se o caos estiver acima de 20%."), true);
        return n;
    }
}
