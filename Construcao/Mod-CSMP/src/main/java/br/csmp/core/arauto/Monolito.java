package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.comando.Msg;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Os Monolitos do Voto do Arauto. Nao nascem sozinhos: um administrador escolhe o lugar e chama
 * {@code /csmp monolito criar <nome>}; a construcao sobe da terra em alguns segundos, de baixo para cima, e o Nucleo
 * acende no meio do arco. Cada Monolito guarda o que havia antes em cada bloco, entao quando ele se desfaz (depois
 * do pacto, ou por comando) o lugar volta a ser como era. Enquanto esta de pe, ninguem quebra os blocos dele.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Monolito {
    enum Estado { SUBINDO, ATIVO, DESPERTO, DESFAZENDO, DERROTADO }

    private static final int SUBIDA_TICKS = 20 * 9;
    private static final int QUEDA_TICKS = 20 * 30;
    private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** Um Monolito salvo. */
    static final class Dados {
        String nome;
        ResourceKey<Level> mundo;
        BlockPos centro;
        Direction frente;
        long semente;
        Estado estado = Estado.SUBINDO;
        long[] posicoes;
        int[] originais;
        int[] novos;
        List<BlockState> paleta = new ArrayList<>();
        int feitos;
        UUID nucleo;
        long proximoChamado;
        long desfazerEm = -1;
        int chamados;
        /** Altura do Nucleo acima do centro (os Monolitos antigos eram mais baixos). */
        double alturaNucleo = MonolitoPlanta.NUCLEO_Y;
        /** Caiu num cerco: quando terminar de se desfazer, fica guardado como derrotado (conta no progresso). */
        boolean caiu;
        /** O cerco em andamento (nao sobrevive a um reinicio). */
        transient Cerco cerco;
        transient Set<Long> protegidos;

        /** O meio do Nucleo no mundo. */
        net.minecraft.world.phys.Vec3 nucleoNoMundo() {
            return new net.minecraft.world.phys.Vec3(centro.getX() + 0.5D, centro.getY() + alturaNucleo, centro.getZ() + 0.5D);
        }

        Set<Long> protegidos() {
            if (protegidos == null) {
                protegidos = new HashSet<>();
                for (int i = 0; i < posicoes.length; i++) {
                    if (!paleta.get(novos[i]).isAir()) {
                        protegidos.add(posicoes[i]);
                    }
                }
            }
            return protegidos;
        }
    }

    // ------------------------------------------------------------------ salvo no mundo

    static final class Salvos extends SavedData {
        private static final String NOME = "csmp_monolitos";
        private static final SavedData.Factory<Salvos> FABRICA = new SavedData.Factory<>(Salvos::new, Salvos::ler, null);
        final Map<String, Dados> todos = new LinkedHashMap<>();
        /** O ultimo Monolito caiu: o seculo Sculk terminou. */
        boolean fim;

        static Salvos de(MinecraftServer servidor) {
            return servidor.overworld().getDataStorage().computeIfAbsent(FABRICA, NOME);
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
            ListTag lista = new ListTag();
            for (Dados d : todos.values()) {
                CompoundTag t = new CompoundTag();
                t.putString("nome", d.nome);
                t.putString("mundo", d.mundo.location().toString());
                t.putLong("centro", d.centro.asLong());
                t.putInt("frente", d.frente.get2DDataValue());
                t.putLong("semente", d.semente);
                t.putString("estado", d.estado.name());
                t.put("posicoes", new LongArrayTag(d.posicoes));
                t.put("originais", new IntArrayTag(d.originais));
                t.put("novos", new IntArrayTag(d.novos));
                ListTag paleta = new ListTag();
                for (BlockState b : d.paleta) {
                    paleta.add(NbtUtils.writeBlockState(b));
                }
                t.put("paleta", paleta);
                t.putInt("feitos", d.feitos);
                if (d.nucleo != null) {
                    t.putUUID("nucleo", d.nucleo);
                }
                t.putLong("desfazerEm", d.desfazerEm);
                t.putBoolean("caiu", d.caiu);
                t.putDouble("alturaNucleo", d.alturaNucleo);
                lista.add(t);
            }
            tag.put("monolitos", lista);
            tag.putBoolean("fim", fim);
            return tag;
        }

        static Salvos ler(CompoundTag tag, HolderLookup.Provider registros) {
            Salvos s = new Salvos();
            var blocos = registros.lookupOrThrow(Registries.BLOCK);
            ListTag lista = tag.getList("monolitos", Tag.TAG_COMPOUND);
            for (int i = 0; i < lista.size(); i++) {
                CompoundTag t = lista.getCompound(i);
                Dados d = new Dados();
                d.nome = t.getString("nome");
                d.mundo = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.getString("mundo")));
                d.centro = BlockPos.of(t.getLong("centro"));
                d.frente = Direction.from2DDataValue(t.getInt("frente"));
                d.semente = t.getLong("semente");
                try {
                    d.estado = Estado.valueOf(t.getString("estado"));
                } catch (IllegalArgumentException e) {
                    d.estado = Estado.ATIVO;
                }
                if (d.estado == Estado.DESPERTO) {
                    d.estado = Estado.ATIVO; // o pacto nao sobrevive a um reinicio
                }
                d.posicoes = t.getLongArray("posicoes");
                d.originais = t.getIntArray("originais");
                d.novos = t.getIntArray("novos");
                ListTag paleta = t.getList("paleta", Tag.TAG_COMPOUND);
                for (int k = 0; k < paleta.size(); k++) {
                    d.paleta.add(NbtUtils.readBlockState(blocos, paleta.getCompound(k)));
                }
                d.feitos = t.getInt("feitos");
                if (t.hasUUID("nucleo")) {
                    d.nucleo = t.getUUID("nucleo");
                }
                d.desfazerEm = t.contains("desfazerEm") ? t.getLong("desfazerEm") : -1;
                d.caiu = t.getBoolean("caiu");
                d.alturaNucleo = t.contains("alturaNucleo") ? t.getDouble("alturaNucleo") : MonolitoPlanta.NUCLEO_Y_ANTIGO;
                if (d.caiu && d.estado != Estado.DERROTADO) {
                    d.estado = Estado.DESFAZENDO;
                }
                s.todos.put(d.nome, d);
            }
            s.fim = tag.getBoolean("fim");
            return s;
        }
    }

    private Monolito() {}

    // ------------------------------------------------------------------ criar

    static Dados criar(ServerLevel mundo, String nome, BlockPos centro, Direction frente) {
        long semente = mundo.getSeed() ^ nome.hashCode() * 0x5DEECE66DL ^ centro.asLong();
        MonolitoPlanta planta = new MonolitoPlanta(mundo, centro, frente, semente).desenhar();
        List<BlockPos> ordem = planta.ordem();
        Dados d = new Dados();
        d.nome = nome;
        d.mundo = mundo.dimension();
        d.centro = centro;
        d.frente = frente;
        d.semente = semente;
        Map<BlockState, Integer> indice = new LinkedHashMap<>();
        List<Long> pos = new ArrayList<>();
        List<Integer> orig = new ArrayList<>();
        List<Integer> novo = new ArrayList<>();
        for (BlockPos p : ordem) {
            BlockState antes = mundo.getBlockState(p);
            BlockState depois = planta.blocos.get(p);
            if (antes == depois || mundo.getBlockEntity(p) != null || antes.is(Blocks.BEDROCK)) {
                continue; // nao mexe em baus, fornalhas, etc.
            }
            pos.add(p.asLong());
            orig.add(indice.computeIfAbsent(antes, k -> indice.size()));
            novo.add(indice.computeIfAbsent(depois, k -> indice.size()));
        }
        d.paleta.addAll(indice.keySet());
        d.posicoes = pos.stream().mapToLong(Long::longValue).toArray();
        d.originais = orig.stream().mapToInt(Integer::intValue).toArray();
        d.novos = novo.stream().mapToInt(Integer::intValue).toArray();
        d.proximoChamado = mundo.getGameTime() + 400;
        Salvos s = Salvos.de(mundo.getServer());
        s.todos.put(nome, d);
        s.setDirty();
        Arauto.LOG.info("Monolito '{}' criado em {} ({} blocos)", nome, centro, d.posicoes.length);
        mundo.playSound(null, centro, SoundEvents.WARDEN_EMERGE, SoundSource.BLOCKS, 4.0F, 0.5F);
        return d;
    }

    // ------------------------------------------------------------------ o tempo passando

    @SubscribeEvent
    public static void aoTick(LevelTickEvent.Post evento) {
        if (!(evento.getLevel() instanceof ServerLevel mundo)) {
            return;
        }
        Salvos s = Salvos.de(mundo.getServer());
        if (s.todos.isEmpty()) {
            return;
        }
        List<String> acabaram = new ArrayList<>();
        for (Dados d : s.todos.values()) {
            if (d.mundo != mundo.dimension() || !mundo.isLoaded(d.centro)) {
                continue;
            }
            switch (d.estado) {
                case SUBINDO -> subir(mundo, d, s);
                case ATIVO, DESPERTO -> {
                    chamar(mundo, d);
                    if (d.cerco != null) {
                        d.cerco.tick(mundo, d);
                    }
                }
                case DERROTADO -> {
                }
                case DESFAZENDO -> {
                    if (desfazer(mundo, d, s, Math.max(4, d.posicoes.length / QUEDA_TICKS + 1))) {
                        acabaram.add(d.nome);
                    }
                }
            }
            if (d.desfazerEm >= 0 && mundo.getGameTime() >= d.desfazerEm && d.estado != Estado.DESFAZENDO) {
                comecarAQueda(mundo, d);
                s.setDirty();
            }
        }
        for (String nome : acabaram) {
            Dados d = s.todos.get(nome);
            if (d != null && d.caiu) {
                d.estado = Estado.DERROTADO;
                d.nucleo = null;
                d.protegidos = null;
            } else {
                s.todos.remove(nome);
            }
            s.setDirty();
            Arauto.LOG.info("Monolito '{}' se desfez", nome);
        }
    }

    private static void subir(ServerLevel mundo, Dados d, Salvos s) {
        int lote = Math.max(6, d.posicoes.length / SUBIDA_TICKS + 1);
        for (int i = 0; i < lote && d.feitos < d.posicoes.length; i++, d.feitos++) {
            BlockPos p = BlockPos.of(d.posicoes[d.feitos]);
            BlockState novo = d.paleta.get(d.novos[d.feitos]);
            mundo.setBlock(p, novo, UPDATE);
            if (!novo.isAir() && mundo.random.nextInt(6) == 0) {
                mundo.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, novo), p.getX() + 0.5D, p.getY() + 0.5D,
                        p.getZ() + 0.5D, 4, 0.3D, 0.3D, 0.3D, 0.05D);
            }
        }
        if (mundo.getGameTime() % 8 == 0) {
            BlockPos c = d.centro;
            mundo.playSound(null, c, SoundEvents.DEEPSLATE_BRICKS_PLACE, SoundSource.BLOCKS, 3.0F, 0.5F + mundo.random.nextFloat() * 0.2F);
            if (mundo.random.nextInt(3) == 0) {
                mundo.playSound(null, c, SoundEvents.WARDEN_DIG, SoundSource.BLOCKS, 3.0F, 0.6F);
            }
        }
        if (d.feitos >= d.posicoes.length) {
            d.estado = Estado.ATIVO;
            acenderNucleo(mundo, d);
            mundo.playSound(null, d.centro, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 4.0F, 0.5F);
            mundo.playSound(null, d.centro, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 6.0F, 0.5F);
        }
        s.setDirty();
    }

    static void acenderNucleo(ServerLevel mundo, Dados d) {
        if (d.nucleo != null && mundo.getEntity(d.nucleo) != null) {
            return;
        }
        NucleoEntity n = new NucleoEntity(CsmpRegistro.NUCLEO.get(), mundo);
        n.moveTo(d.centro.getX() + 0.5D, d.centro.getY() + d.alturaNucleo - n.getBbHeight() / 2.0D, d.centro.getZ() + 0.5D,
                0.0F, 0.0F);
        n.monolito = d.nome;
        mundo.addFreshEntity(n);
        d.nucleo = n.getUUID();
    }

    /** O chamado: de 30 a 45 segundos, um coracao bate fundo e, as vezes, um grito longe. Ouve-se a ~100 blocos. */
    private static void chamar(ServerLevel mundo, Dados d) {
        if (mundo.getGameTime() < d.proximoChamado) {
            return;
        }
        d.proximoChamado = mundo.getGameTime() + 600 + mundo.random.nextInt(300);
        BlockPos c = BlockPos.containing(d.nucleoNoMundo());
        mundo.playSound(null, c, SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 6.0F, 0.5F);
        mundo.playSound(null, c, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.AMBIENT, 5.0F, 0.5F);
        if (d.chamados++ % 3 == 2) {
            mundo.playSound(null, c, SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.AMBIENT, 6.0F, 0.45F);
        }
    }

    /** Desfaz um lote, do ultimo bloco colocado para o primeiro. Devolve true quando terminou. */
    private static boolean desfazer(ServerLevel mundo, Dados d, Salvos s, int lote) {
        for (int i = 0; i < lote && d.feitos > 0; i++) {
            d.feitos--;
            BlockPos p = BlockPos.of(d.posicoes[d.feitos]);
            BlockState novo = d.paleta.get(d.novos[d.feitos]);
            BlockState original = d.paleta.get(d.originais[d.feitos]);
            BlockState agora = mundo.getBlockState(p);
            if (agora == novo || (agora.isAir() && !novo.isAir())) {
                mundo.setBlock(p, original, UPDATE);
                if (!novo.isAir() && lote < 1000 && mundo.random.nextInt(3) == 0) {
                    mundo.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, novo), p.getX() + 0.5D, p.getY() + 0.5D,
                            p.getZ() + 0.5D, 6, 0.3D, 0.3D, 0.3D, 0.05D);
                    if (mundo.random.nextInt(4) == 0) {
                        mundo.sendParticles(ParticleTypes.SCULK_SOUL, p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D,
                                1, 0.2D, 0.2D, 0.2D, 0.02D);
                    }
                }
            }
        }
        if (lote < 1000 && mundo.getGameTime() % 6 == 0) {
            mundo.playSound(null, d.centro.above(4), SoundEvents.DEEPSLATE_BRICKS_BREAK, SoundSource.BLOCKS, 3.0F,
                    0.5F + mundo.random.nextFloat() * 0.3F);
            if (mundo.random.nextInt(4) == 0) {
                mundo.playSound(null, d.centro.above(4), SoundEvents.BONE_BLOCK_BREAK, SoundSource.BLOCKS, 3.0F, 0.6F);
            }
        }
        s.setDirty();
        return d.feitos <= 0;
    }

    static void comecarAQueda(ServerLevel mundo, Dados d) {
        d.estado = Estado.DESFAZENDO;
        d.desfazerEm = -1;
        d.protegidos = null;
        if (d.nucleo != null && mundo.getEntity(d.nucleo) instanceof NucleoEntity n) {
            n.apagar();
        }
        mundo.playSound(null, d.centro, SoundEvents.WARDEN_DEATH, SoundSource.BLOCKS, 5.0F, 0.5F);
        mundo.playSound(null, d.centro, SoundEvents.ANCIENT_DEBRIS_BREAK, SoundSource.BLOCKS, 4.0F, 0.5F);
    }

    // ------------------------------------------------------------------ o Nucleo avisa

    static Dados dados(MinecraftServer servidor, String nome) {
        return nome == null ? null : Salvos.de(servidor).todos.get(nome);
    }

    static void despertou(MinecraftServer servidor, String nome) {
        Dados d = dados(servidor, nome);
        if (d != null && d.estado == Estado.ATIVO) {
            d.estado = Estado.DESPERTO;
        }
    }

    static void voltou(MinecraftServer servidor, String nome) {
        Dados d = dados(servidor, nome);
        if (d != null && d.estado == Estado.DESPERTO) {
            d.estado = Estado.ATIVO;
        }
    }

    /** O pacto foi feito: o Monolito comeca a se desfazer em alguns segundos. */
    static void cumprido(ServerLevel mundo, String nome) {
        Dados d = dados(mundo.getServer(), nome);
        if (d != null && d.estado != Estado.DESFAZENDO) {
            d.desfazerEm = mundo.getGameTime() + 60;
            Salvos.de(mundo.getServer()).setDirty();
        }
    }

    // ------------------------------------------------------------------ protecao

    static Dados dono(Level mundo, BlockPos p) {
        if (!(mundo instanceof ServerLevel sm)) {
            return null;
        }
        for (Dados d : Salvos.de(sm.getServer()).todos.values()) {
            if (d.mundo == sm.dimension() && d.estado != Estado.DESFAZENDO && d.estado != Estado.DERROTADO
                    && d.centro.distManhattan(p) < 120
                    && d.protegidos().contains(p.asLong())) {
                return d;
            }
        }
        return null;
    }

    @SubscribeEvent
    public static void aoQuebrar(BlockEvent.BreakEvent evento) {
        if (evento.getPlayer() != null && evento.getPlayer().isCreative()) {
            return;
        }
        if (evento.getLevel() instanceof Level mundo && dono(mundo, evento.getPos()) != null) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoExplodir(ExplosionEvent.Detonate evento) {
        evento.getAffectedBlocks().removeIf(p -> dono(evento.getLevel(), p) != null);
    }

    // ------------------------------------------------------------------ comandos

    /** /csmp monolito criar|desfazer|remover|lista|ir */
    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("monolito")
                .then(Commands.literal("criar")
                        .then(Commands.argument("nome", StringArgumentType.word())
                                .executes(Monolito::cmdCriar)))
                .then(Commands.literal("desfazer")
                        .then(nome().executes(ctx -> {
                            Dados d = achar(ctx);
                            if (d == null) {
                                return 0;
                            }
                            ServerLevel mundo = ctx.getSource().getServer().getLevel(d.mundo);
                            if (mundo != null) {
                                if (d.estado == Estado.SUBINDO) {
                                    d.estado = Estado.ATIVO;
                                }
                                comecarAQueda(mundo, d);
                                Salvos.de(ctx.getSource().getServer()).setDirty();
                            }
                            Msg.ok(ctx.getSource(), "O Monolito " + d.nome + " começou a se desfazer.", true);
                            return 1;
                        })))
                .then(Commands.literal("remover")
                        .then(nome().executes(ctx -> {
                            Dados d = achar(ctx);
                            if (d == null) {
                                return 0;
                            }
                            ServerLevel mundo = ctx.getSource().getServer().getLevel(d.mundo);
                            Salvos s = Salvos.de(ctx.getSource().getServer());
                            if (d.cerco != null && mundo != null) {
                                d.cerco.encerrar(mundo, d);
                            }
                            if (mundo != null && d.estado != Estado.DERROTADO) {
                                if (d.nucleo != null && mundo.getEntity(d.nucleo) != null) {
                                    mundo.getEntity(d.nucleo).discard();
                                }
                                desfazer(mundo, d, s, Integer.MAX_VALUE);
                            }
                            s.todos.remove(d.nome);
                            s.setDirty();
                            Msg.ok(ctx.getSource(), "Monolito " + d.nome + " removido. O lugar voltou a ser como era.", true);
                            return 1;
                        })))
                .then(Commands.literal("refazer")
                        .then(nome().executes(ctx -> {
                            Dados d = achar(ctx);
                            if (d == null) {
                                return 0;
                            }
                            MinecraftServer servidor = ctx.getSource().getServer();
                            ServerLevel mundo = servidor.getLevel(d.mundo);
                            if (mundo == null || d.estado != Estado.ATIVO || d.cerco != null) {
                                Msg.erro(ctx.getSource(), "O Monolito " + d.nome + " precisa estar de pé, sem cerco e sem pacto.");
                                return 0;
                            }
                            // so com o lugar carregado: senao o Nucleo antigo ficaria para tras
                            mundo.getChunkAt(d.centro);
                            if (nucleo(mundo, d) == null) {
                                Msg.erro(ctx.getSource(), "Vá até o Monolito " + d.nome + " antes de refazer (o Núcleo não está carregado).");
                                return 0;
                            }
                            nucleo(mundo, d).discard();
                            Salvos s = Salvos.de(servidor);
                            desfazer(mundo, d, s, Integer.MAX_VALUE);
                            s.todos.remove(d.nome);
                            criar(mundo, d.nome, d.centro, d.frente);
                            Msg.ok(ctx.getSource(), "O Monolito " + d.nome + " está subindo de novo, no formato atual.", true);
                            return 1;
                        })))
                .then(Commands.literal("cerco")
                        .then(nome()
                                .then(Commands.literal("iniciar").executes(ctx -> cmdCerco(ctx, 0)))
                                .then(Commands.literal("parar").executes(ctx -> cmdCerco(ctx, 1)))
                                .then(Commands.literal("vencer").executes(ctx -> cmdCerco(ctx, 2)))
                                .then(Commands.literal("grito").executes(ctx -> cmdCerco(ctx, 3)))))
                .then(Commands.literal("ancora")
                        .then(nome().executes(ctx -> {
                            Dados d = achar(ctx);
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            if (d == null) {
                                return 0;
                            }
                            if (d.estado != Estado.ATIVO || (d.cerco != null && d.cerco.ancorasFaltando() == 0)) {
                                Msg.erro(ctx.getSource(), "O Monolito " + d.nome + " não pode receber âncora agora.");
                                return 0;
                            }
                            AncoraEntity a = new AncoraEntity(CsmpRegistro.ANCORA.get(), p.serverLevel());
                            a.moveTo(p.getX(), p.getY(), p.getZ(), 0.0F, 0.0F);
                            a.monolito = d.nome;
                            p.serverLevel().addFreshEntity(a);
                            Cerco.comecar(p.serverLevel(), d, a, false);
                            Msg.ok(ctx.getSource(), "Âncora Solar cravada para o Monolito " + d.nome + ".", true);
                            return 1;
                        })))
                .then(Commands.literal("reerguer")
                        .then(nome().executes(ctx -> {
                            Dados d = achar(ctx);
                            if (d == null) {
                                return 0;
                            }
                            if (d.estado != Estado.DERROTADO) {
                                Msg.erro(ctx.getSource(), "O Monolito " + d.nome + " não está derrotado.");
                                return 0;
                            }
                            reerguer(ctx.getSource().getServer(), d);
                            Msg.ok(ctx.getSource(), "O Monolito " + d.nome + " está se reerguendo.", true);
                            return 1;
                        })))
                .then(Commands.literal("progresso").executes(ctx -> {
                    Salvos s = Salvos.de(ctx.getSource().getServer());
                    Msg.ok(ctx.getSource(), "Monolitos derrotados: " + derrotados(ctx.getSource().getServer()) + "/" + TOTAL
                            + (s.fim ? " (o século Sculk terminou)" : "") + ".", false);
                    return derrotados(ctx.getSource().getServer());
                }))
                .then(Commands.literal("lista").executes(ctx -> {
                    var todos = Salvos.de(ctx.getSource().getServer()).todos.values();
                    if (todos.isEmpty()) {
                        Msg.ok(ctx.getSource(), "Nenhum Monolito no mundo.", false);
                        return 0;
                    }
                    for (Dados d : todos) {
                        Msg.ok(ctx.getSource(), d.nome + ": " + d.centro.toShortString() + " (" + d.mundo.location().getPath()
                                + ", " + (d.cerco != null ? "sob cerco, " + (int) d.cerco.progresso + "%" : estadoLegivel(d.estado)) + ")", false);
                    }
                    return todos.size();
                }))
                .then(Commands.literal("ir")
                        .then(nome().executes(ctx -> {
                            Dados d = achar(ctx);
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            if (d == null) {
                                return 0;
                            }
                            ServerLevel mundo = ctx.getSource().getServer().getLevel(d.mundo);
                            BlockPos alvo = d.centro.relative(d.frente.getOpposite(), 21).above(1);
                            float yaw = d.frente.toYRot();
                            p.teleportTo(mundo, alvo.getX() + 0.5D, alvo.getY(), alvo.getZ() + 0.5D, java.util.Set.of(), yaw, 0.0F);
                            return 1;
                        })));
    }

    private static String estadoLegivel(Estado e) {
        return switch (e) {
            case SUBINDO -> "subindo";
            case ATIVO -> "esperando";
            case DESPERTO -> "pacto acontecendo";
            case DESFAZENDO -> "se desfazendo";
            case DERROTADO -> "derrotado";
        };
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> nome() {
        return Commands.argument("nome", StringArgumentType.word())
                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(Salvos.de(ctx.getSource().getServer()).todos.keySet(), b));
    }

    private static Dados achar(CommandContext<CommandSourceStack> ctx) {
        String nome = StringArgumentType.getString(ctx, "nome");
        Dados d = Salvos.de(ctx.getSource().getServer()).todos.get(nome);
        if (d == null) {
            Msg.erro(ctx.getSource(), "Não existe Monolito chamado " + nome + ".");
        }
        return d;
    }

    private static int cmdCriar(CommandContext<CommandSourceStack> ctx) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        String nome = StringArgumentType.getString(ctx, "nome");
        Salvos s = Salvos.de(ctx.getSource().getServer());
        if (s.todos.containsKey(nome)) {
            Msg.erro(ctx.getSource(), "Já existe um Monolito chamado " + nome + ".");
            return 0;
        }
        BlockPos centro = p.blockPosition().below();
        if (!p.serverLevel().getBlockState(centro).isSolidRender(p.serverLevel(), centro)) {
            Msg.erro(ctx.getSource(), "Fique em pé no chão (num bloco sólido) para erguer o Monolito.");
            return 0;
        }
        Direction frente = p.getDirection();
        Dados d = criar(p.serverLevel(), nome, centro, frente);
        Msg.ok(ctx.getSource(), "O Monolito " + nome + " está subindo (" + d.posicoes.length + " blocos). Afaste-se do centro.", true);
        // quem esta no meio sai do caminho
        int fx = (int) Math.floor(p.getX() - frente.getStepX() * 21.0D), fz = (int) Math.floor(p.getZ() - frente.getStepZ() * 21.0D);
        int fy = p.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, fx, fz);
        p.teleportTo(p.serverLevel(), fx + 0.5D, fy, fz + 0.5D, java.util.Set.of(), frente.toYRot(), 10.0F);
        return 1;
    }

    /** Quantos Monolitos o servidor precisa derrubar para o seculo Sculk acabar. */
    public static final int TOTAL = 8;

    public static int derrotados(MinecraftServer servidor) {
        int n = 0;
        for (Dados d : Salvos.de(servidor).todos.values()) {
            if (d.caiu) {
                n++;
            }
        }
        return Math.min(TOTAL, n);
    }

    public static boolean fim(MinecraftServer servidor) {
        return Salvos.de(servidor).fim;
    }

    static Iterable<Dados> todos(MinecraftServer servidor) {
        return Salvos.de(servidor).todos.values();
    }

    static void marcar(MinecraftServer servidor) {
        Salvos.de(servidor).setDirty();
    }

    /** O Monolito de pe mais perto (no mesmo mundo), dentro de {@code raio} blocos na horizontal. */
    static Dados perto(ServerLevel mundo, double x, double z, double raio) {
        Dados melhor = null;
        double md = raio * raio;
        for (Dados d : Salvos.de(mundo.getServer()).todos.values()) {
            if (d.mundo != mundo.dimension() || d.estado == Estado.DERROTADO || d.estado == Estado.DESFAZENDO) {
                continue;
            }
            double dx = d.centro.getX() + 0.5D - x, dz = d.centro.getZ() + 0.5D - z;
            double dd = dx * dx + dz * dz;
            if (dd <= md) {
                md = dd;
                melhor = d;
            }
        }
        return melhor;
    }

    /** Um Monolito derrotado volta a subir no mesmo lugar (cerco final perdido, ou comando). */
    static void reerguer(MinecraftServer servidor, Dados velho) {
        ServerLevel mundo = servidor.getLevel(velho.mundo);
        if (mundo == null) {
            return;
        }
        Salvos s = Salvos.de(servidor);
        s.todos.remove(velho.nome);
        criar(mundo, velho.nome, velho.centro, velho.frente);
        s.fim = false;
        s.setDirty();
        for (ServerPlayer p : servidor.getPlayerList().getPlayers()) {
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(10, 70, 30));
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(
                    net.minecraft.network.chat.Component.literal("Monolito reerguido").withStyle(net.minecraft.ChatFormatting.DARK_AQUA)));
            p.playNotifySound(SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 1.0F, 0.5F);
        }
        ArautoLog.evento("Monolito", "O Monolito " + velho.nome + " se reergueu em " + velho.centro.toShortString() + ".");
    }

    private static int cmdCerco(CommandContext<CommandSourceStack> ctx, int acao) {
        Dados d = achar(ctx);
        if (d == null) {
            return 0;
        }
        ServerLevel mundo = ctx.getSource().getServer().getLevel(d.mundo);
        if (mundo == null) {
            return 0;
        }
        switch (acao) {
            case 0 -> {
                if (d.estado != Estado.ATIVO || d.cerco != null) {
                    Msg.erro(ctx.getSource(), "O Monolito " + d.nome + " não pode ser cercado agora.");
                    return 0;
                }
                Cerco.comecar(mundo, d, null, true);
                Msg.ok(ctx.getSource(), "Cerco ao Monolito " + d.nome + " começou (sem âncora).", true);
            }
            case 1 -> {
                if (d.cerco == null) {
                    Msg.erro(ctx.getSource(), "O Monolito " + d.nome + " não está sob cerco.");
                    return 0;
                }
                d.cerco.encerrar(mundo, d);
                Msg.ok(ctx.getSource(), "Cerco ao Monolito " + d.nome + " parado.", true);
            }
            case 3 -> {
                if (d.cerco == null || !d.cerco.gritar(mundo, d)) {
                    Msg.erro(ctx.getSource(), "O Monolito " + d.nome + " precisa estar sob cerco (e sem outro grito).");
                    return 0;
                }
                Msg.ok(ctx.getSource(), "O Núcleo do Monolito " + d.nome + " vai gritar.", true);
            }
            default -> {
                if (d.cerco == null) {
                    Cerco.comecar(mundo, d, null, true);
                }
                d.cerco.vencer(mundo, d);
                Msg.ok(ctx.getSource(), "O Monolito " + d.nome + " foi derrotado.", true);
            }
        }
        return 1;
    }

    // ------------------------------------------------------------------ os jogadores sabem onde estao os Monolitos

    @SubscribeEvent
    public static void aoTickServidor(net.neoforged.neoforge.event.tick.ServerTickEvent.Post evento) {
        MinecraftServer servidor = evento.getServer();
        if (servidor.getTickCount() % 10 != 0) {
            return;
        }
        Salvos s = Salvos.de(servidor);
        for (ServerPlayer p : servidor.getPlayerList().getPlayers()) {
            List<ArautoPayloads.Monolitos.Ponto> pontos = new ArrayList<>();
            for (Dados d : s.todos.values()) {
                if (d.mundo != p.level().dimension() || d.estado == Estado.DERROTADO) {
                    continue;
                }
                Cerco c = d.cerco;
                pontos.add(new ArautoPayloads.Monolitos.Ponto(d.nome, d.centro.getX() + 0.5F,
                        d.centro.getY() + (float) d.alturaNucleo, d.centro.getZ() + 0.5F, (float) d.alturaNucleo, d.estado.ordinal(),
                        c == null ? -1.0F : c.progresso, c == null ? 0 : c.segundosRestantes(p.serverLevel()),
                        c != null && c.escudo, c == null ? 0 : c.ancorasFaltando()));
            }
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new ArautoPayloads.Monolitos(pontos,
                    derrotados(servidor), Vigilia.ativa(servidor) ? 1 : 0));
        }
    }

    /** Usado pelo Nucleo carregado do disco para achar os dados dele. */
    static boolean existe(MinecraftServer servidor, String nome) {
        return dados(servidor, nome) != null;
    }

    static Entity nucleo(ServerLevel mundo, Dados d) {
        return d.nucleo == null ? null : mundo.getEntity(d.nucleo);
    }

    @SuppressWarnings("unused")
    private static String id(BlockState b) {
        return BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString();
    }
}
