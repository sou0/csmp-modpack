package br.csmp.core.paz;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.comando.Msg;
import br.csmp.core.npc.AbrirProfetaPayload;
import br.csmp.core.npc.ProfetaEntity;
import br.csmp.core.npc.ServerProfeta;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Regras da Dimensao da Paz: entrar e sair (pelo portal ou pela staff), a porta do Profeta (quem nao tem a confianca dele so fala
 * pelo postigo; quem tem, ve a porta se abrir), o Profeta sempre no lugar e sozinho, o clima do lugar (/csmp paz
 * clima, muda na hora para quem esta la) e o lugar protegido (ninguem quebra, poe ou mexe em nada, ninguem se
 * machuca).
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class ServerPaz {
    private static final String ARQUIVO = "csmp_paz";
    private static final String VOLTA = "csmp_paz_volta";
    private static final int CLIMA_PADRAO = 20;
    /** Ate quando (tick do servidor) o postigo fica aberto depois que alguem bateu. */
    private static long postigoAte;
    /** Quando (tick do servidor) a porta termina de destrancar e comeca a abrir; -1 = nada pendente. */
    private static long abrirEm = -1L;
    private static final int DESTRANCAR = 14;

    private ServerPaz() {}

    // ------------------------------------------------------------------ dados

    private static final class Dados extends SavedData {
        int versao;
        /** 0 = sombria (nevoa escura e perto), 100 = clara. */
        int clima = CLIMA_PADRAO;
        final Map<UUID, String> confiados = new LinkedHashMap<>();
        /** Quem ja falou com o Profeta. */
        final java.util.Set<UUID> conhecidos = new java.util.HashSet<>();

        static Dados ler(CompoundTag tag, HolderLookup.Provider registros) {
            Dados d = new Dados();
            d.versao = tag.getInt("versao");
            d.clima = tag.contains("clima") ? tag.getInt("clima") : CLIMA_PADRAO;
            for (net.minecraft.nbt.Tag t : tag.getList("conhecidos", net.minecraft.nbt.Tag.TAG_INT_ARRAY)) {
                d.conhecidos.add(net.minecraft.nbt.NbtUtils.loadUUID(t));
            }
            CompoundTag c = tag.getCompound("confiados");
            for (String chave : c.getAllKeys()) {
                try {
                    d.confiados.put(UUID.fromString(chave), c.getString(chave));
                } catch (IllegalArgumentException invalido) {
                    // ignora
                }
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
            tag.putInt("versao", this.versao);
            tag.putInt("clima", this.clima);
            CompoundTag c = new CompoundTag();
            this.confiados.forEach((id, nome) -> c.putString(id.toString(), nome));
            tag.put("confiados", c);
            net.minecraft.nbt.ListTag conhece = new net.minecraft.nbt.ListTag();
            this.conhecidos.forEach(id -> conhece.add(net.minecraft.nbt.NbtUtils.createUUID(id)));
            tag.put("conhecidos", conhece);
            return tag;
        }
    }

    private static Dados dados(MinecraftServer servidor) {
        return servidor.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Dados::new, Dados::ler), ARQUIVO);
    }

    private static boolean staff(Player jogador) {
        return jogador.hasPermissions(2) || jogador.isCreative() || jogador.isSpectator();
    }

    public static boolean confia(Player jogador) {
        return jogador.getServer() != null && dados(jogador.getServer()).confiados.containsKey(jogador.getUUID());
    }

    private static ServerLevel nivel(MinecraftServer servidor) {
        return servidor.getLevel(Paz.DIMENSAO);
    }

    /** Garante a construcao na versao atual. Devolve false se a dimensao nao existe neste mundo. */
    private static boolean pronta(MinecraftServer servidor) {
        ServerLevel paz = nivel(servidor);
        if (paz == null) {
            return false;
        }
        Dados d = dados(servidor);
        if (d.versao < Paz.VERSAO) {
            construir(paz, d);
        }
        return true;
    }

    private static void construir(ServerLevel paz, Dados d) {
        long inicio = System.currentTimeMillis();
        ConstrutorPaz.construir(paz);
        ConstrutorPaz.aplicarClima(paz, d.clima);
        d.versao = Paz.VERSAO;
        d.setDirty();
        colocarProfeta(paz);
        com.mojang.logging.LogUtils.getLogger().info("[CSMP] Dimensao da Paz construida em {} ms", System.currentTimeMillis() - inicio);
    }

    // ------------------------------------------------------------------ o Profeta

    private static final AABB AREA = new AABB(-30, Paz.PISO - 10, -45, 30, 250, 50);

    private static List<ProfetaEntity> profetas(ServerLevel paz) {
        return paz.getEntitiesOfClass(ProfetaEntity.class, AREA);
    }

    /** Quem pode ficar na Biblioteca: quem tem a confianca dele, ou a staff no criativo ou espectador. */
    private static boolean podeEntrar(Player jogador) {
        return confia(jogador) || jogador.isCreative() || jogador.isSpectator();
    }

    /** Com a porta aberta (ou alguem na Biblioteca) ele fica perto da mesa; senao, atras da porta. */
    private static boolean naMesa(ServerLevel paz) {
        return abrirEm >= 0 || ConstrutorPaz.portaAberta(paz)
                || paz.players().stream().anyMatch(j -> !j.isSpectator() && Paz.noSalao(j.getX(), j.getY(), j.getZ()));
    }

    /** Deixa um Profeta so, parado no lugar dele (atras da porta ou perto da mesa). */
    private static void colocarProfeta(ServerLevel paz) {
        double px = Paz.PROFETA_X, py = Paz.PROFETA_Y, pz = naMesa(paz) ? Paz.PROFETA_MESA_Z : Paz.PROFETA_Z;
        List<ProfetaEntity> lista = profetas(paz);
        ProfetaEntity profeta = lista.isEmpty() ? null : lista.get(0);
        for (int i = 1; i < lista.size(); i++) {
            lista.get(i).discard();
        }
        if (profeta == null) {
            profeta = CsmpRegistro.PROFETA.get().create(paz);
            if (profeta == null) {
                return;
            }
            profeta.moveTo(px, py, pz, 0.0F, 0.0F);
            profeta.setYHeadRot(0.0F);
            profeta.setYBodyRot(0.0F);
            paz.addFreshEntity(profeta);
        } else if (profeta.distanceToSqr(px, py, pz) > 0.25D) {
            profeta.teleportTo(px, py, pz);
            profeta.setYRot(0.0F);
            profeta.setYHeadRot(0.0F);
            profeta.setYBodyRot(0.0F);
        }
    }

    private static void conversar(ServerPlayer jogador, ServerLevel paz) {
        if (!ConstrutorPaz.portaAberta(paz)) {
            if (!ConstrutorPaz.postigoAberto(paz)) {
                ConstrutorPaz.postigo(paz, true);
                paz.playSound(null, Paz.POSTIGO, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.8F, 1.3F);
            }
            postigoAte = paz.getServer().getTickCount() + 160L;
        }
        List<ProfetaEntity> lista = profetas(paz);
        if (lista.isEmpty()) {
            jogador.displayClientMessage(Component.literal("Ninguém responde do outro lado da porta.")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
            return;
        }
        abrirConversa(jogador, lista.get(0).getId());
    }

    /** Abre a tela do Profeta. Quem fala com ele pela primeira vez ouve outra saudacao, uma vez so. */
    public static void abrirConversa(ServerPlayer jogador, int profeta) {
        Dados d = dados(jogador.server);
        boolean primeira = d.conhecidos.add(jogador.getUUID());
        if (primeira) {
            d.setDirty();
        }
        PacketDistributor.sendToPlayer(jogador,
                new AbrirProfetaPayload(ServerProfeta.eruditosLibertados(jogador.server), profeta, primeira));
    }

    // ------------------------------------------------------------------ entrar e sair

    /** Pelo portal: do mundo para a Paz, ou da Paz para onde a pessoa estava. */
    static void passar(ServerPlayer jogador) {
        if (Paz.eh(jogador.level())) {
            sair(jogador);
        } else if (pronta(jogador.server)) {
            entrar(jogador, nivel(jogador.server));
            jogador.removeEffect(MobEffects.BLINDNESS);   // o clarao ja cobre a troca
        }
    }

    private static void entrar(ServerPlayer jogador, ServerLevel paz) {
        if (!Paz.eh(jogador.level())) {
            CompoundTag volta = new CompoundTag();
            volta.putString("dim", jogador.level().dimension().location().toString());
            volta.putDouble("x", jogador.getX());
            volta.putDouble("y", jogador.getY());
            volta.putDouble("z", jogador.getZ());
            volta.putFloat("yaw", jogador.getYRot());
            jogador.getPersistentData().put(VOLTA, volta);
        }
        jogador.teleportTo(paz, Paz.CHEGADA_X, Paz.CHEGADA_Y, Paz.CHEGADA_Z, 180.0F, 0.0F);
        jogador.fallDistance = 0.0F;
        jogador.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0, false, false));
        mandarClima(jogador);
        jogador.connection.send(new ClientboundSetTitlesAnimationPacket(30, 70, 30));
        jogador.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("a casa do Profeta")
                .withStyle(s -> s.withColor(0xF2E6C4).withItalic(true))));
        jogador.connection.send(new ClientboundSetTitleTextPacket(Component.literal("Dimensão da Paz")
                .withStyle(s -> s.withColor(0xFFF4D6))));
        paz.playSound(null, jogador.blockPosition(), SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.AMBIENT, 1.0F, 0.6F);
    }

    private static void sair(ServerPlayer jogador) {
        MinecraftServer servidor = jogador.server;
        CompoundTag volta = jogador.getPersistentData().getCompound(VOLTA);
        ServerLevel destino = null;
        if (volta.contains("dim")) {
            ResourceLocation id = ResourceLocation.tryParse(volta.getString("dim"));
            if (id != null) {
                destino = servidor.getLevel(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, id));
            }
        }
        if (destino == null || Paz.eh(destino)) {
            ServerLevel mundo = servidor.overworld();
            BlockPos spawn = mundo.getSharedSpawnPos();
            int y = mundo.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    spawn.getX(), spawn.getZ());
            jogador.teleportTo(mundo, spawn.getX() + 0.5D, y, spawn.getZ() + 0.5D, jogador.getYRot(), 0.0F);
        } else {
            jogador.teleportTo(destino, volta.getDouble("x"), volta.getDouble("y"), volta.getDouble("z"),
                    volta.getFloat("yaw"), 0.0F);
        }
        jogador.getPersistentData().remove(VOLTA);
        jogador.fallDistance = 0.0F;
    }

    // ------------------------------------------------------------------ comandos

    private static int semDimensao(CommandSourceStack fonte) {
        Msg.erro(fonte, "A Dimensão da Paz não existe neste mundo (o csmp-core do servidor está atualizado?).");
        return 0;
    }

    private static Collection<ServerPlayer> alvos(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return EntityArgument.getPlayers(ctx, "jogadores");
    }

    private static int ir(CommandSourceStack fonte, Collection<ServerPlayer> quem) {
        if (!pronta(fonte.getServer())) return semDimensao(fonte);
        ServerLevel paz = nivel(fonte.getServer());
        for (ServerPlayer j : quem) entrar(j, paz);
        Msg.ok(fonte, quem.size() == 1 ? quem.iterator().next().getGameProfile().getName() + " foi para a Dimensão da Paz."
                : quem.size() + " jogadores foram para a Dimensão da Paz.", true);
        return quem.size();
    }

    private static int voltar(CommandSourceStack fonte, Collection<ServerPlayer> quem) {
        int n = 0;
        for (ServerPlayer j : quem) {
            if (Paz.eh(j.level())) {
                sair(j);
                n++;
            }
        }
        Msg.ok(fonte, n + " jogador(es) voltaram da Dimensão da Paz.", true);
        return n;
    }

    private static int confiar(CommandSourceStack fonte, Collection<ServerPlayer> quem, boolean sim) {
        Dados d = dados(fonte.getServer());
        for (ServerPlayer j : quem) {
            if (sim) {
                d.confiados.put(j.getUUID(), j.getGameProfile().getName());
                j.displayClientMessage(Component.literal("O Profeta confia em você agora. A porta dele está aberta.")
                        .withStyle(s -> s.withColor(0xF2E6C4)), false);
            } else {
                d.confiados.remove(j.getUUID());
            }
        }
        d.setDirty();
        Msg.ok(fonte, (sim ? "O Profeta passou a confiar em " : "O Profeta deixou de confiar em ") + quem.size()
                + " jogador(es).", true);
        return quem.size();
    }

    private static int listarConfianca(CommandSourceStack fonte) {
        Dados d = dados(fonte.getServer());
        if (d.confiados.isEmpty()) {
            Msg.ok(fonte, "O Profeta ainda não confia em ninguém.", false);
        } else {
            Msg.ok(fonte, "O Profeta confia em: " + String.join(", ", d.confiados.values()), false);
        }
        return d.confiados.size();
    }

    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("paz")
                .then(Commands.literal("ir")
                        .executes(ctx -> ir(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("jogadores", EntityArgument.players())
                                .executes(ctx -> ir(ctx.getSource(), alvos(ctx)))))
                .then(Commands.literal("voltar")
                        .executes(ctx -> voltar(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("jogadores", EntityArgument.players())
                                .executes(ctx -> voltar(ctx.getSource(), alvos(ctx)))))
                .then(Commands.literal("confiar")
                        .then(Commands.argument("jogadores", EntityArgument.players())
                                .executes(ctx -> confiar(ctx.getSource(), alvos(ctx), true))))
                .then(Commands.literal("desconfiar")
                        .then(Commands.argument("jogadores", EntityArgument.players())
                                .executes(ctx -> confiar(ctx.getSource(), alvos(ctx), false))))
                .then(Commands.literal("confianca").executes(ctx -> listarConfianca(ctx.getSource())))
                .then(Commands.literal("clima")
                        .executes(ctx -> {
                            Msg.ok(ctx.getSource(), "Clima da Paz: " + dados(ctx.getSource().getServer()).clima
                                    + " (0 = sombria, 100 = clara).", false);
                            return 1;
                        })
                        .then(Commands.literal("sombria").executes(ctx -> clima(ctx.getSource(), 15)))
                        .then(Commands.literal("clara").executes(ctx -> clima(ctx.getSource(), 85)))
                        .then(Commands.argument("valor", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 100))
                                .executes(ctx -> clima(ctx.getSource(),
                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "valor")))))
                .then(Commands.literal("portal")
                        .then(Commands.literal("criar").executes(ctx -> {
                            ServerPlayer j = ctx.getSource().getPlayerOrException();
                            if (nivel(j.server) == null) return semDimensao(ctx.getSource());
                            if (Paz.eh(j.level())) {
                                Msg.erro(ctx.getSource(), "Aqui dentro já existe o portal de saída. Crie este no mundo.");
                                return 0;
                            }
                            if (!PortalPaz.criar(j)) return 0;
                            Msg.ok(ctx.getSource(), "Portal da Paz criado. Qualquer jogador que encostar nele entra e sai sozinho.", true);
                            return 1;
                        }))
                        .then(Commands.literal("remover").executes(ctx -> {
                            if (!PortalPaz.remover(ctx.getSource().getPlayerOrException())) {
                                Msg.erro(ctx.getSource(), "Nenhum portal da Paz a menos de 8 blocos.");
                                return 0;
                            }
                            Msg.ok(ctx.getSource(), "Portal da Paz removido.", true);
                            return 1;
                        })))
                .then(Commands.literal("profeta").executes(ctx -> {
                    if (!pronta(ctx.getSource().getServer())) return semDimensao(ctx.getSource());
                    colocarProfeta(nivel(ctx.getSource().getServer()));
                    Msg.ok(ctx.getSource(), "O Profeta está no lugar dele, atrás da porta.", false);
                    return 1;
                }))
                .then(Commands.literal("reconstruir").executes(ctx -> {
                    MinecraftServer servidor = ctx.getSource().getServer();
                    ServerLevel paz = nivel(servidor);
                    if (paz == null) return semDimensao(ctx.getSource());
                    construir(paz, dados(servidor));
                    Msg.ok(ctx.getSource(), "A casa do Profeta foi reconstruída.", true);
                    return 1;
                }));
    }

    /** Ele puxa o ferrolho, se afasta ate a mesa e a porta se abre. */
    private static void destrancar(ServerLevel paz) {
        if (ConstrutorPaz.postigoAberto(paz)) ConstrutorPaz.postigo(paz, false);
        abrirEm = paz.getServer().getTickCount() + DESTRANCAR;
        paz.playSound(null, Paz.PORTA, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.6F);
        colocarProfeta(paz);
    }

    private static void fechar(ServerLevel paz) {
        ConstrutorPaz.porta(paz, false);
        paz.playSound(null, Paz.PORTA, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.55F);
        colocarProfeta(paz);
    }

    private static boolean ninguemNoVao(ServerLevel paz) {
        return paz.getEntitiesOfClass(Player.class, new AABB(-1, Paz.F, 0, 2, Paz.F + 3, 1)).isEmpty();
    }

    // ------------------------------------------------------------------ clima

    /** O clima e a forca da Pureza: os Puros o veem na barra deles onde estiverem; os outros, so dentro da Paz. */
    public static void mandarClima(ServerPlayer jogador) {
        br.csmp.core.arauto.ArautoPayloads.enviar(jogador, new PazClimaPayload(dados(jogador.server).clima));
    }

    private static int clima(CommandSourceStack fonte, int valor) {
        Dados d = dados(fonte.getServer());
        d.clima = Math.max(0, Math.min(100, valor));
        d.setDirty();
        ServerLevel paz = nivel(fonte.getServer());
        if (paz != null) {
            if (d.versao >= Paz.VERSAO) ConstrutorPaz.aplicarClima(paz, d.clima);
        }
        for (ServerPlayer j : fonte.getServer().getPlayerList().getPlayers()) {
            if (Paz.eh(j.level()) || br.csmp.core.pureza.Puro.eh(j)) mandarClima(j);
        }
        String nome = d.clima <= 30 ? "sombria" : d.clima >= 70 ? "clara" : "meio-termo";
        Msg.ok(fonte, "O clima da Paz agora é " + d.clima + " (" + nome + ").", true);
        return d.clima;
    }

    @SubscribeEvent
    public static void aoMudarDeDimensao(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent evento) {
        if (evento.getTo().equals(Paz.DIMENSAO) && evento.getEntity() instanceof ServerPlayer j) mandarClima(j);
    }

    @SubscribeEvent
    public static void aoEntrarNoServidor(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer j && (Paz.eh(j.level()) || br.csmp.core.pureza.Puro.eh(j))) mandarClima(j);
    }

    // ------------------------------------------------------------------ regras do lugar

    private static void avisar(Player jogador, String texto) {
        long agora = jogador.level().getGameTime();
        if (agora - jogador.getPersistentData().getLong("csmp_paz_aviso") > 40L) {
            jogador.getPersistentData().putLong("csmp_paz_aviso", agora);
            jogador.displayClientMessage(Component.literal(texto).withStyle(s -> s.withColor(0xE8DCC0).withItalic(true)), true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoClicarBloco(PlayerInteractEvent.RightClickBlock evento) {
        Player jogador = evento.getEntity();
        if (!Paz.eh(jogador.level())) return;
        BlockPos pos = evento.getPos();
        if (Paz.naPorta(pos)) {
            evento.setCanceled(true);
            if (jogador.level().isClientSide || !(jogador instanceof ServerPlayer sj)
                    || evento.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) {
                return;
            }
            ServerLevel paz = sj.serverLevel();
            // so a confianca dele abre a porta (nem a staff passa sem ela); por dentro qualquer um sai
            if (confia(sj) || Paz.noSalao(sj.getX(), sj.getY(), sj.getZ())) {
                if (abrirEm >= 0) return;
                if (!ConstrutorPaz.portaAberta(paz)) {
                    destrancar(paz);
                } else if (ninguemNoVao(paz)) {
                    fechar(paz);
                }
                return;
            }
            // os outros so falam com ele pelo postigo
            conversar(sj, paz);
            return;
        }
        if (!staff(jogador)) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoQuebrar(BlockEvent.BreakEvent evento) {
        if (evento.getLevel() instanceof Level n && Paz.eh(n) && !staff(evento.getPlayer())) {
            evento.setCanceled(true);
            avisar(evento.getPlayer(), "Nada se desfaz aqui.");
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoColocar(BlockEvent.EntityPlaceEvent evento) {
        if (evento.getLevel() instanceof Level n && Paz.eh(n)
                && !(evento.getEntity() instanceof Player p && staff(p))) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoMobQuebrar(LivingDestroyBlockEvent evento) {
        if (Paz.eh(evento.getEntity().level())) evento.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoExplodir(ExplosionEvent.Detonate evento) {
        if (Paz.eh(evento.getLevel())) evento.getAffectedBlocks().clear();
    }

    /** Na Paz ninguem se machuca (so o /kill e o fundo do mundo passam). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoLevarDano(LivingIncomingDamageEvent evento) {
        if (evento.getEntity() instanceof Player && Paz.eh(evento.getEntity().level())
                && !evento.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        MinecraftServer servidor = evento.getServer();
        int tick = servidor.getTickCount();
        ServerLevel paz = nivel(servidor);
        if (paz != null && abrirEm >= 0 && tick >= abrirEm) {
            abrirEm = -1L;
            if (paz.isLoaded(Paz.PORTA)) {
                ConstrutorPaz.porta(paz, true);
                paz.playSound(null, Paz.PORTA, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.55F);
            }
        }
        if (tick % 10 != 0 || paz == null || paz.players().isEmpty()) return;

        boolean portaComAlguem = false;
        for (ServerPlayer j : paz.players()) {
            if (j.getY() < Paz.PISO - 20) {
                // saiu do lugar por baixo (so com a staff mexendo): volta para a chegada
                j.teleportTo(paz, Paz.CHEGADA_X, Paz.CHEGADA_Y, Paz.CHEGADA_Z, 180.0F, 0.0F);
                j.fallDistance = 0.0F;
                continue;
            }
            boolean livre = podeEntrar(j);
            boolean noSalao = Paz.noSalao(j.getX(), j.getY(), j.getZ());
            if (!livre && noSalao) {
                j.teleportTo(paz, Paz.ANTESSALA_X, Paz.ANTESSALA_Y, Paz.ANTESSALA_Z, 180.0F, 0.0F);
                avisar(j, "O Profeta ainda não abriu a porta para você.");
            }
            // enquanto alguem conversa com ele na Biblioteca, a porta continua aberta
            if (livre && !j.isSpectator() && noSalao) portaComAlguem = true;
            if (livre && j.distanceToSqr(Paz.PORTA.getX() + 0.5D, Paz.PORTA.getY(), Paz.PORTA.getZ() + 0.5D) < 40.0D) {
                portaComAlguem = true;
            }
        }
        // a porta se fecha sozinha quando quem tem a confianca se afasta; o postigo, pouco depois da conversa
        if (paz.isLoaded(Paz.PORTA)) {
            if (!portaComAlguem && ConstrutorPaz.portaAberta(paz) && ninguemNoVao(paz)) {
                fechar(paz);
            }
            if (tick > postigoAte && ConstrutorPaz.postigoAberto(paz)) {
                ConstrutorPaz.postigo(paz, false);
                paz.playSound(null, Paz.POSTIGO, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.8F, 1.3F);
            }
        }
        // o Profeta: um so, no lugar dele
        if (tick % 100 == 0 && dados(servidor).versao >= Paz.VERSAO
                && paz.areEntitiesLoaded(ChunkPos.asLong(BlockPos.containing(Paz.PROFETA_X, Paz.PROFETA_Y, Paz.PROFETA_Z)))) {
            colocarProfeta(paz);
        }
        if (tick % 40 == 0 && dados(servidor).versao >= Paz.VERSAO) PortalPaz.conferirSaida(paz);
    }
}
