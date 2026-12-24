package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.santuario.TremorPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * O grito do Nucleo durante o cerco: ele arranca blocos do chao em volta, puxa todos para um cubo grande em volta de si,
 * treme e grita. O cubo explode, os blocos voam para todo lado (e caem como blocos) e quem esta perto e jogado longe.
 * <p>
 * Os blocos em voo sao block displays do jogo. Cada um leva na marca a posicao de onde saiu: se o cerco acabar no
 * meio, ou o servidor fechar, o bloco volta para o lugar.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
final class Grito {
    static final String MARCA = "csmp_grito";
    private static final String ORIGEM = "csmp_grito_de:";

    private static final int LADO = 4;               // o cubo tem 4 x 4 x 3
    private static final int ALTURA = 3;
    private static final int VOO = 34;               // ticks de cada bloco voando ate o cubo
    private static final int ESPALHA = 26;           // os blocos saem do chao em ate tantos ticks
    private static final int TREME = 46;             // o cubo pronto treme por tanto tempo antes do grito
    private static final double RAIO_MIN = 7.0D, RAIO_MAX = 17.0D;
    private static final double EMPURRA = 18.0D;

    private record Pedaco(BlockState estado, BlockPos origem, Vec3 alvo, int atraso, Display.BlockDisplay mostra) {}

    private final List<Pedaco> pedacos = new ArrayList<>();
    private final Vec3 nucleo;
    private int t;

    private final double altura;

    private Grito(Vec3 nucleo, double altura) {
        this.altura = altura;
        this.nucleo = nucleo;
    }

    /** Comeca um grito; devolve null se nao achou blocos para arrancar. */
    static Grito comecar(ServerLevel mundo, Monolito.Dados d) {
        Vec3 n = new Vec3(d.centro.getX() + 0.5D, d.centro.getY() + d.alturaNucleo, d.centro.getZ() + 0.5D);
        Grito g = new Grito(n, d.alturaNucleo);
        List<Vec3> vagas = new ArrayList<>();
        for (int y = 0; y < ALTURA; y++) {
            for (int x = 0; x < LADO; x++) {
                for (int z = 0; z < LADO; z++) {
                    vagas.add(new Vec3(n.x - LADO / 2.0D + x, n.y - ALTURA / 2.0D + y, n.z - LADO / 2.0D + z));
                }
            }
        }
        java.util.Collections.shuffle(vagas, new java.util.Random(mundo.random.nextLong()));
        Set<Long> protegidos = d.protegidos();
        int tentativas = 0;
        while (g.pedacos.size() < vagas.size() && tentativas++ < 400) {
            double a = mundo.random.nextDouble() * Math.PI * 2.0D;
            double r = RAIO_MIN + mundo.random.nextDouble() * (RAIO_MAX - RAIO_MIN) + (d.alturaNucleo > 10.0D ? 8.0D : 0.0D);
            int x = Mth.floor(n.x + Math.cos(a) * r), z = Mth.floor(n.z + Math.sin(a) * r);
            BlockPos topo = mundo.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below();
            if (Math.abs(topo.getY() - d.centro.getY()) > 8 || protegidos.contains(topo.asLong())) {
                continue;
            }
            BlockState b = mundo.getBlockState(topo);
            if (!arrancavel(mundo, topo, b)) {
                continue;
            }
            Vec3 alvo = vagas.get(g.pedacos.size());
            Display.BlockDisplay mostra = mostrar(mundo, b, topo);
            if (mostra == null) {
                break;
            }
            mundo.setBlock(topo, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            int atraso = mundo.random.nextInt(ESPALHA);
            g.pedacos.add(new Pedaco(b, topo, alvo, atraso, mostra));
        }
        if (g.pedacos.isEmpty()) {
            return null;
        }
        mundo.playSound(null, n.x, n.y, n.z, SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.HOSTILE, 5.0F, 0.5F);
        mundo.playSound(null, n.x, n.y, n.z, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 5.0F, 0.6F);
        return g;
    }

    /** So terreno natural, sem nada guardado dentro e sem ser parte do Monolito. */
    private static boolean arrancavel(ServerLevel mundo, BlockPos pos, BlockState b) {
        if (b.isAir() || b.hasBlockEntity() || !b.getFluidState().isEmpty() || b.getDestroySpeed(mundo, pos) < 0) {
            return false;
        }
        return b.is(BlockTags.DIRT) || b.is(BlockTags.SAND) || b.is(BlockTags.BASE_STONE_OVERWORLD) || b.is(Blocks.GRAVEL)
                || b.is(Blocks.SCULK) || b.is(Blocks.COBBLESTONE) || b.is(Blocks.MOSSY_COBBLESTONE) || b.is(Blocks.COBBLED_DEEPSLATE)
                || b.is(Blocks.CLAY) || b.is(Blocks.SNOW_BLOCK) || b.is(Blocks.TERRACOTTA) || b.is(BlockTags.TERRACOTTA);
    }

    private static Display.BlockDisplay mostrar(ServerLevel mundo, BlockState b, BlockPos de) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:block_display");
        tag.put("block_state", NbtUtils.writeBlockState(b));
        tag.putInt("teleport_duration", 2);
        Entity e = EntityType.loadEntityRecursive(tag, mundo, x -> {
            x.moveTo(de.getX(), de.getY(), de.getZ(), 0.0F, 0.0F);
            return x;
        });
        if (!(e instanceof Display.BlockDisplay m)) {
            return null;
        }
        m.addTag(MARCA);
        m.addTag(ORIGEM + de.asLong());
        mundo.addFreshEntity(m);
        return m;
    }

    private static double suave(double x) {
        x = Mth.clamp(x, 0.0D, 1.0D);
        return x * x * (3.0D - 2.0D * x);
    }

    /** Um tick do grito; devolve true quando acabou. */
    boolean tick(ServerLevel mundo) {
        t++;
        int pronto = ESPALHA + VOO;
        for (Pedaco p : pedacos) {
            if (!p.mostra.isAlive()) {
                continue;
            }
            double k = (t - p.atraso) / (double) VOO;
            Vec3 de = Vec3.atLowerCornerOf(p.origem);
            Vec3 pos;
            if (k <= 0.0D) {
                pos = de;
            } else if (k < 1.0D) {
                double s = suave(k);
                pos = de.lerp(p.alvo, s).add(0.0D, Math.sin(Math.PI * k) * 3.5D, 0.0D);
                if (t == p.atraso + 1) {
                    mundo.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, p.estado), de.x + 0.5D, de.y + 0.6D,
                            de.z + 0.5D, 12, 0.3D, 0.2D, 0.3D, 0.05D);
                    mundo.playSound(null, de.x, de.y, de.z, p.estado.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.8F, 0.6F);
                }
            } else {
                double tremor = t > pronto ? 0.03D + 0.1D * (t - pronto) / TREME : 0.0D;
                pos = p.alvo.add((mundo.random.nextDouble() - 0.5D) * tremor, (mundo.random.nextDouble() - 0.5D) * tremor,
                        (mundo.random.nextDouble() - 0.5D) * tremor);
            }
            p.mostra.teleportTo(pos.x, pos.y, pos.z);
        }
        if (t > pronto && t % 10 == 0) {
            mundo.playSound(null, nucleo.x, nucleo.y, nucleo.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 5.0F, 0.5F);
            mundo.sendParticles(ParticleTypes.SCULK_SOUL, nucleo.x, nucleo.y, nucleo.z, 10, 1.6D, 1.2D, 1.6D, 0.02D);
        }
        if (t == pronto + TREME / 2) {
            mundo.playSound(null, nucleo.x, nucleo.y, nucleo.z, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 6.0F, 0.5F);
        }
        if (t >= pronto + TREME) {
            gritar(mundo);
            return true;
        }
        return false;
    }

    private void gritar(ServerLevel mundo) {
        mundo.playSound(null, nucleo.x, nucleo.y, nucleo.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 6.0F, 0.5F);
        mundo.playSound(null, nucleo.x, nucleo.y, nucleo.z, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 6.0F, 0.45F);
        mundo.playSound(null, nucleo.x, nucleo.y, nucleo.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 4.0F, 0.6F);
        mundo.sendParticles(ParticleTypes.EXPLOSION_EMITTER, nucleo.x, nucleo.y, nucleo.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        for (int r = 2; r <= 14; r += 3) {
            int pontos = r * 4;
            for (int i = 0; i < pontos; i++) {
                double a = Math.PI * 2 * i / pontos;
                mundo.sendParticles(ParticleTypes.SONIC_BOOM, nucleo.x + Math.cos(a) * r, nucleo.y - 1.0D, nucleo.z + Math.sin(a) * r,
                        1, 0, 0, 0, 0);
            }
        }
        for (Pedaco p : pedacos) {
            if (!p.mostra.isAlive()) {
                continue;
            }
            Vec3 de = p.mostra.position();
            p.mostra.discard();
            Vec3 fora = de.add(0.5D, 0.5D, 0.5D).subtract(nucleo);
            Vec3 h = new Vec3(fora.x, 0.0D, fora.z);
            if (h.lengthSqr() < 0.01D) {
                double a = mundo.random.nextDouble() * Math.PI * 2;
                h = new Vec3(Math.cos(a), 0.0D, Math.sin(a));
            }
            h = h.normalize().scale(0.55D + mundo.random.nextDouble() * 0.6D);
            Vec3 v = new Vec3(h.x, 0.35D + mundo.random.nextDouble() * 0.45D + (fora.y > 0 ? 0.15D : 0.0D), h.z);
            cair(mundo, p.estado, de, v);
        }
        Vec3 chao = nucleo.subtract(0.0D, altura - 1.0D, 0.0D);
        for (ServerPlayer p : mundo.players()) {
            // o Nucleo fica no alto: vale a distancia no plano, do chao ate um pouco acima dele
            double longe = Math.hypot(p.getX() - nucleo.x, p.getZ() - nucleo.z);
            if (p.isSpectator() || longe > EMPURRA || p.getY() < chao.y - 7.0D || p.getY() > nucleo.y + 12.0D) {
                continue;
            }
            PacketDistributor.sendToPlayer(p, new TremorPayload(20, 2.6F));
            if (Arauto.eh(p)) {
                continue;
            }
            Vec3 fora = p.position().subtract(chao).multiply(1, 0, 1);
            fora = fora.lengthSqr() < 0.01D ? new Vec3(1, 0, 0) : fora.normalize();
            double forca = 1.2D + 1.4D * (1.0D - Math.min(1.0D, longe / EMPURRA));
            p.hurt(mundo.damageSources().magic(), 4.0F);
            p.push(fora.x * forca, 0.7D, fora.z * forca);
            p.hurtMarked = true;
        }
        pedacos.clear();
    }

    private static void cair(ServerLevel mundo, BlockState b, Vec3 de, Vec3 v) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:falling_block");
        tag.put("BlockState", NbtUtils.writeBlockState(b));
        tag.putInt("Time", 1);
        tag.putBoolean("DropItem", false);
        ListTag pos = new ListTag();
        pos.add(DoubleTag.valueOf(de.x + 0.5D));
        pos.add(DoubleTag.valueOf(de.y));
        pos.add(DoubleTag.valueOf(de.z + 0.5D));
        tag.put("Pos", pos);
        Entity e = EntityType.loadEntityRecursive(tag, mundo, x -> x);
        if (e != null) {
            e.setDeltaMovement(v);
            e.addTag(MARCA);
            mundo.addFreshEntity(e);
        }
    }

    /** Os blocos do grito nao se empilham em cima do Monolito: os que caem nele se desfazem. */
    @SubscribeEvent
    public static void aoCair(net.neoforged.neoforge.event.tick.EntityTickEvent.Pre evento) {
        if (!(evento.getEntity() instanceof net.minecraft.world.entity.item.FallingBlockEntity b) || !b.getTags().contains(MARCA)
                || !(b.level() instanceof ServerLevel mundo) || b.getDeltaMovement().y > 0.0D
                || Monolito.perto(mundo, b.getX(), b.getZ(), MonolitoPlanta.RAIO + 5.0D) == null) {
            return;
        }
        BlockPos p = b.blockPosition();
        int fundo = 1 + Mth.ceil(-b.getDeltaMovement().y);
        for (int i = 0; i <= fundo; i++) {
            if (!mundo.getBlockState(p.below(i)).getCollisionShape(mundo, p.below(i)).isEmpty()) {
                mundo.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, b.getBlockState()), b.getX(), b.getY() + 0.5D,
                        b.getZ(), 16, 0.3D, 0.3D, 0.3D, 0.05D);
                b.discard();
                evento.setCanceled(true);
                return;
            }
        }
    }

    /** O cerco acabou no meio do grito: cada bloco volta para o lugar de onde saiu. */
    void cancelar(ServerLevel mundo) {
        for (Pedaco p : pedacos) {
            if (p.mostra.isAlive()) {
                p.mostra.discard();
            }
            devolver(mundo, p.origem, p.estado);
        }
        pedacos.clear();
    }

    private static void devolver(ServerLevel mundo, BlockPos origem, BlockState b) {
        if (mundo.getBlockState(origem).canBeReplaced()) {
            mundo.setBlock(origem, b, Block.UPDATE_ALL);
        }
    }

    /** Um bloco em voo que ficou salvo no mundo (o servidor fechou no meio do grito): volta para o chao. */
    @SubscribeEvent
    public static void aoEntrar(EntityJoinLevelEvent evento) {
        if (evento.getLevel().isClientSide() || evento.loadedFromDisk() == false
                || !(evento.getEntity() instanceof Display.BlockDisplay m) || !m.getTags().contains(MARCA)) {
            return;
        }
        ServerLevel mundo = (ServerLevel) evento.getLevel();
        for (String s : m.getTags()) {
            if (s.startsWith(ORIGEM)) {
                try {
                    BlockPos de = BlockPos.of(Long.parseLong(s.substring(ORIGEM.length())));
                    CompoundTag salvo = new CompoundTag();
                    m.saveWithoutId(salvo);
                    BlockState b = NbtUtils.readBlockState(mundo.holderLookup(net.minecraft.core.registries.Registries.BLOCK),
                            salvo.getCompound("block_state"));
                    mundo.getServer().execute(() -> devolver(mundo, de, b));
                } catch (NumberFormatException ignorado) {
                    // marca estragada: so some
                }
            }
        }
        evento.setCanceled(true);
    }
}
