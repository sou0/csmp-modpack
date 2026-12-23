package br.csmp.core.pureza;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.comando.Msg;
import br.csmp.core.mixin.BlockDisplayAcessor;
import br.csmp.core.mixin.DisplayAcessor;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Brightness;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Teleporte da Pureza (/csmp pureza teleportar): o chao em volta vira terra dourada, um feixe de luz desce do ceu,
 * prende a pessoa e a puxa para cima; no destino outro feixe desce e ela chega descendo por ele. Embaixo da terra,
 * um poco se abre de cima para baixo antes do feixe e se fecha depois que ela passa.
 * <p>
 * Nada do mundo muda de verdade: a terra dourada e desenho (entidades de exibicao) e o poco e so o que o jogo de
 * cada um mostra (os blocos continuam no servidor). Se o servidor cair no meio, nao sobra nada quebrado.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class TeleportePureza {
    private static final String MARCA = "csmp_pureza";
    private static final ResourceLocation TRAVA = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "pureza_trava");
    private static final TicketType<ChunkPos> TICKET = TicketType.create("csmp_pureza", Comparator.comparingLong(ChunkPos::toLong), 600);

    // linha do tempo, em ticks
    private static final int POCO_ORIGEM = 8;       // o poco de partida abre de cima para baixo
    private static final int FEIXE_ORIGEM = 40;     // o feixe desce do ceu
    private static final int PEGA = 58;             // acerta a pessoa: trava
    private static final int SOBE = 66;             // comeca a subir
    private static final int SOBE_DURA = 30;
    private static final int CLARAO = SOBE + SOBE_DURA - 6;
    private static final int SALTO = SOBE + SOBE_DURA;
    private static final int FEIXE_DESTINO = SALTO - 14;
    private static final int POCO_DESTINO = FEIXE_DESTINO - 28;
    private static final int CHAO_DESTINO = POCO_DESTINO - 8;   // o destino se prepara
    private static final int MONTA = SALTO + 8;
    private static final int DESCE = SALTO + 14;
    private static final int DESCE_DURA = 32;
    private static final int SOLTA = DESCE + DESCE_DURA + 4;
    private static final int FECHA_DESTINO = SOLTA + 10;
    private static final int FIM = FECHA_DESTINO + 40;

    private static final int ALTO = 30;             // quanto acima da superficie a pessoa vai antes do salto
    private static final int RAIO_CHAO = 3;

    private static final Set<UUID> PECAS_VIVAS = new HashSet<>();
    private static final List<Viagem> VIAGENS = new ArrayList<>();
    private static final List<Protecao> PROTEGIDOS = new ArrayList<>();

    private TeleportePureza() {}

    private static final class Protecao {
        final UUID id;
        int ticks = 80;

        Protecao(UUID id) {
            this.id = id;
        }
    }

    // ------------------------------------------------------------------ comando

    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("teleportar")
                .then(Commands.argument("jogadores", EntityArgument.players())
                        .then(Commands.argument("posicao", Vec3Argument.vec3())
                                .executes(ctx -> iniciar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"),
                                        ctx.getSource().getLevel(), Vec3Argument.getVec3(ctx, "posicao"))))
                        .then(Commands.argument("destino", EntityArgument.entity())
                                .executes(ctx -> {
                                    Entity alvo = EntityArgument.getEntity(ctx, "destino");
                                    return iniciar(ctx.getSource(), EntityArgument.getPlayers(ctx, "jogadores"),
                                            (ServerLevel) alvo.level(), alvo.position());
                                })));
    }

    private static int iniciar(CommandSourceStack fonte, Collection<ServerPlayer> jogadores, ServerLevel nivel, Vec3 pedido) {
        int n = 0;
        int i = 0;
        for (ServerPlayer j : jogadores) {
            String nome = j.getGameProfile().getName();
            if (viajando(j) || br.csmp.core.mundo.TeleporteSculk.viajando(j)) {
                Msg.erro(fonte, nome + " já está sendo levado.");
                continue;
            }
            Vec3 alvo = pedido;
            if (jogadores.size() > 1) {
                double ang = Math.PI * 2.0D * i / jogadores.size();
                alvo = pedido.add(Math.cos(ang) * 2.2D, 0.0D, Math.sin(ang) * 2.2D);
            }
            i++;
            Vec3 livre = lugarLivre(nivel, alvo);
            if (livre == null) {
                Msg.erro(fonte, "No destino não há espaço livre para " + nome + " (está dentro de blocos).");
                continue;
            }
            VIAGENS.add(new Viagem(j, nivel, livre));
            n++;
        }
        if (n > 0) {
            Msg.ok(fonte, "A Pureza leva {" + n + "} " + (n == 1 ? "jogador" : "jogadores") + " para {"
                    + Math.round(pedido.x) + " " + Math.round(pedido.y) + " " + Math.round(pedido.z) + "}.", true);
        }
        return n;
    }

    public static boolean viajando(ServerPlayer j) {
        for (Viagem v : VIAGENS) {
            if (v.id.equals(j.getUUID())) {
                return true;
            }
        }
        return false;
    }

    /** O chao firme com dois blocos de espaco mais perto do ponto pedido; null se so houver pedra. */
    private static Vec3 lugarLivre(ServerLevel nivel, Vec3 p) {
        BlockPos base = BlockPos.containing(p.x, p.y + 0.01D, p.z);
        nivel.getChunk(base);
        for (int raio = 0; raio <= 3; raio++) {
            for (int dx = -raio; dx <= raio; dx++) {
                for (int dz = -raio; dz <= raio; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != raio) {
                        continue;
                    }
                    for (int dy : new int[] {0, 1, 2, -1, 3, 4, -2, 5, 6, -3}) {
                        BlockPos q = base.offset(dx, dy, dz);
                        if (cabe(nivel, q)) {
                            // se o ponto e no ar, desce ate o chao
                            for (int k = 0; k < 96 && cabe(nivel, q.below()) && q.getY() > nivel.getMinBuildHeight() + 1; k++) {
                                q = q.below();
                            }
                            return new Vec3(q.getX() + 0.5D, q.getY(), q.getZ() + 0.5D);
                        }
                    }
                }
            }
        }
        return null;
    }

    private static boolean cabe(ServerLevel nivel, BlockPos pes) {
        return livre(nivel, pes) && livre(nivel, pes.above());
    }

    private static boolean livre(ServerLevel nivel, BlockPos p) {
        return nivel.getBlockState(p).getCollisionShape(nivel, p).isEmpty() && !nivel.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA);
    }

    // ------------------------------------------------------------------ viagem

    private static final class Viagem {
        final UUID id;
        ServerPlayer jogador;
        final ServerLevel nivelOrigem;
        final ServerLevel nivelDestino;
        final Vec3 origem;
        final Vec3 destino;
        final Poco pocoOrigem;
        final Poco pocoDestino;
        final Chao chaoOrigem;
        Chao chaoDestino;
        CarregadorDeLuz carregador;
        final double topoOrigem;
        final double topoDestino;
        int t;
        boolean saltou;

        Viagem(ServerPlayer j, ServerLevel nivelDestino, Vec3 destino) {
            this.id = j.getUUID();
            this.jogador = j;
            this.nivelOrigem = j.serverLevel();
            this.nivelDestino = nivelDestino;
            this.origem = j.position();
            this.destino = destino;
            int supOrigem = superficie(this.nivelOrigem, this.origem);
            int supDestino = superficie(nivelDestino, destino);
            this.topoOrigem = Math.max(supOrigem, this.origem.y) + ALTO;
            this.topoDestino = Math.max(supDestino, destino.y) + ALTO;
            this.pocoOrigem = new Poco(this.nivelOrigem, this.origem, supOrigem);
            this.pocoDestino = new Poco(nivelDestino, destino, supDestino);
            this.chaoOrigem = new Chao(this.nivelOrigem, this.origem, SOBE + 40);
        }
    }

    /** O y do topo do ultimo bloco da coluna (3x3); em dimensoes com teto, so olha um pouco acima. */
    private static int superficie(ServerLevel nivel, Vec3 p) {
        BlockPos base = BlockPos.containing(p.x, p.y + 0.01D, p.z);
        int topo = base.getY();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (nivel.dimensionType().hasCeiling()) {
                    for (int y = base.getY() + 2; y < base.getY() + 24; y++) {
                        BlockPos q = new BlockPos(base.getX() + dx, y, base.getZ() + dz);
                        if (!nivel.getBlockState(q).isAir()) {
                            topo = Math.max(topo, y + 1);
                        }
                    }
                } else {
                    topo = Math.max(topo, nivel.getHeight(Heightmap.Types.MOTION_BLOCKING, base.getX() + dx, base.getZ() + dz));
                }
            }
        }
        return topo;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post evento) {
        Iterator<Viagem> it = VIAGENS.iterator();
        while (it.hasNext()) {
            Viagem v = it.next();
            if (!passo(v)) {
                terminar(v);
                it.remove();
            }
        }
        PROTEGIDOS.removeIf(p -> --p.ticks <= 0);
    }

    private static boolean passo(Viagem v) {
        ServerPlayer j = v.jogador;
        if (j.isRemoved() || !j.isAlive()) {
            return false;
        }
        v.t++;
        int t = v.t;
        v.chaoOrigem.tick(t);
        if (t == 1) {
            travar(j, true);
            som(v.nivelOrigem, v.origem, SoundEvents.BEACON_ACTIVATE, 1.4F, 1.3F);
            som(v.nivelOrigem, v.origem, SoundEvents.BELL_RESONATE, 1.6F, 1.2F);
        }
        if (t < PEGA && t % 8 == 0) {
            som(v.nivelOrigem, v.origem, SoundEvents.AMETHYST_BLOCK_CHIME, 1.6F, 0.6F + t / 80.0F);
        }
        if (t < PEGA) {
            // ate o feixe pegar, a pessoa fica no lugar: se andar, volta para onde estava
            j.setDeltaMovement(Vec3.ZERO);
            if (j.serverLevel() == v.nivelOrigem && j.position().distanceToSqr(v.origem) > 0.04D) {
                j.connection.teleport(v.origem.x, v.origem.y, v.origem.z, j.getYRot(), j.getXRot());
            }
        }
        if (t == POCO_ORIGEM) {
            v.pocoOrigem.abrir(t);
        }
        v.pocoOrigem.tick(t);
        if (t == FEIXE_ORIGEM) {
            feixe(v.nivelOrigem, v.origem, SOBE + SOBE_DURA - FEIXE_ORIGEM + 24);
            som(v.nivelOrigem, v.origem, SoundEvents.BEACON_POWER_SELECT, 2.0F, 0.8F);
            som(v.nivelOrigem, v.origem, SoundEvents.TRIDENT_THUNDER.value(), 0.7F, 1.7F);
        }
        if (t == PEGA) {
            v.pocoOrigem.abrirTudo(t);
            travar(j, true);
            j.stopRiding();
            if (j.isSleeping()) {
                j.stopSleeping();
            }
            j.closeContainer();
            v.carregador = montar(v.nivelOrigem, v.origem, j);
            som(v.nivelOrigem, v.origem, SoundEvents.BEACON_AMBIENT, 3.0F, 1.6F);
            som(v.nivelOrigem, v.origem, SoundEvents.BELL_BLOCK, 2.0F, 1.5F);
            v.nivelOrigem.sendParticles(ParticleTypes.FLASH, v.origem.x, v.origem.y + 1.0D, v.origem.z, 1, 0, 0, 0, 0);
        }
        if (t > PEGA && t < SALTO) {
            double k = Mth.clamp((t - SOBE) / (double) SOBE_DURA, 0.0D, 1.0D);
            // primeiro so levanta um pouco, depois dispara para o ceu
            double levanta = Mth.clamp((t - PEGA) / 8.0D, 0.0D, 1.0D) * 0.5D;
            levar(v, v.nivelOrigem, v.origem.add(0.0D, levanta + (v.topoOrigem - v.origem.y - 0.5D) * k * k, 0.0D));
            if (v.carregador != null && v.carregador.getY() > v.pocoOrigem.topo + 1.5D) {
                v.pocoOrigem.fechar(t);
            }
        }
        if (t == SOBE) {
            som(v.nivelOrigem, v.origem, SoundEvents.ILLUSIONER_PREPARE_MIRROR, 1.4F, 1.4F);
        }
        if (t == CHAO_DESTINO) {
            manterCarregado(v);
            v.chaoDestino = new Chao(v.nivelDestino, v.destino, SOLTA + 6 - CHAO_DESTINO);
            v.chaoDestino.inicio = t;
            som(v.nivelDestino, v.destino, SoundEvents.BELL_RESONATE, 1.6F, 1.4F);
        }
        if (t == POCO_DESTINO) {
            v.pocoDestino.abrir(t);
        }
        if (v.chaoDestino != null) {
            v.chaoDestino.tick(t - v.chaoDestino.inicio + 1);
        }
        v.pocoDestino.tick(t);
        if (t == FEIXE_DESTINO) {
            manterCarregado(v);
            feixe(v.nivelDestino, v.destino, SOLTA - FEIXE_DESTINO + 20);
            som(v.nivelDestino, v.destino, SoundEvents.BEACON_POWER_SELECT, 2.0F, 1.0F);
        }
        if (t == CLARAO) {
            PacketDistributor.sendToPlayer(j, new PurezaPayloads.Clarao(30));
        }
        if (t == SALTO) {
            saltar(v);
        }
        if (t > SALTO && t < MONTA) {
            j.setDeltaMovement(Vec3.ZERO);
            j.fallDistance = 0.0F;
            Vec3 alto = new Vec3(v.destino.x, v.topoDestino, v.destino.z);
            if (j.position().distanceToSqr(alto) > 0.04D) {
                j.connection.teleport(alto.x, alto.y, alto.z, j.getYRot(), j.getXRot());
            }
        }
        if (t == MONTA) {
            v.pocoDestino.abrirTudo(t);
            v.carregador = montar(v.nivelDestino, v.destino.add(0.0D, v.topoDestino - v.destino.y, 0.0D), j);
        }
        if (t > MONTA && t < SOLTA) {
            double k = Mth.clamp((t - DESCE) / (double) DESCE_DURA, 0.0D, 1.0D);
            double falta = 1.0D - k * k;   // cai cada vez mais depressa, ate bater no chao
            levar(v, v.nivelDestino, v.destino.add(0.0D, (v.topoDestino - v.destino.y) * falta, 0.0D));
        }
        if (t == DESCE + DESCE_DURA) {
            ImpactoPureza.bater(v.nivelDestino, v.destino, v.id);
        }
        if (t == SOLTA) {
            desmontar(v);
            j.teleportTo(v.nivelDestino, v.destino.x, v.destino.y, v.destino.z, j.getYRot(), j.getXRot());
            j.setDeltaMovement(Vec3.ZERO);
            j.fallDistance = 0.0F;
            travar(j, false);
            PROTEGIDOS.add(new Protecao(v.id));
            som(v.nivelDestino, v.destino, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.6F, 0.8F);
            som(v.nivelDestino, v.destino, SoundEvents.BEACON_DEACTIVATE, 1.4F, 1.5F);
            v.nivelDestino.sendParticles(ParticleTypes.END_ROD, v.destino.x, v.destino.y + 1.0D, v.destino.z, 40, 0.3D, 0.8D, 0.3D, 0.12D);
        }
        if (t == FECHA_DESTINO) {
            v.pocoDestino.fechar(t);
        }
        return t < FIM;
    }

    public static void feixe(ServerLevel nivel, Vec3 p, int ticks) {
        PacketDistributor.sendToPlayersNear(nivel, null, p.x, p.y, p.z, 192.0D, new PurezaPayloads.Feixe(p.x, p.y, p.z, ticks));
        br.csmp.core.arauto.ArautoPoderes.luz(nivel, p.x, p.y, p.z, 2.5D, ticks); // a Luz da Pureza queima os Arautos
    }

    private static void manterCarregado(Viagem v) {
        ChunkPos c = new ChunkPos(BlockPos.containing(v.destino));
        v.nivelDestino.getChunkSource().addRegionTicket(TICKET, c, 3, c);
    }

    private static CarregadorDeLuz montar(ServerLevel nivel, Vec3 p, ServerPlayer j) {
        CarregadorDeLuz c = CsmpRegistro.CARREGADOR_DE_LUZ.get().create(nivel);
        if (c == null) {
            return null;
        }
        c.moveTo(p.x, p.y, p.z, j.getYRot(), 0.0F);
        nivel.addFreshEntity(c);
        j.startRiding(c, true);
        j.connection.send(new ClientboundSetPassengersPacket(c));
        return c;
    }

    private static void levar(Viagem v, ServerLevel nivel, Vec3 p) {
        ServerPlayer j = v.jogador;
        if (v.carregador == null || v.carregador.isRemoved()) {
            v.carregador = montar(nivel, p, j);
            return;
        }
        v.carregador.setPos(p.x, p.y, p.z);
        j.fallDistance = 0.0F;
        if (j.getVehicle() != v.carregador) {
            j.startRiding(v.carregador, true);
            j.connection.send(new ClientboundSetPassengersPacket(v.carregador));
        }
    }

    private static void desmontar(Viagem v) {
        if (v.carregador != null) {
            v.carregador.livre = true;
            v.jogador.stopRiding();
            v.carregador.discard();
            v.carregador = null;
        }
    }

    private static void saltar(Viagem v) {
        if (v.saltou) {
            return;
        }
        v.saltou = true;
        desmontar(v);
        v.pocoOrigem.restaurar();
        ServerPlayer j = v.jogador;
        double alto = v.t < SOLTA ? v.topoDestino : v.destino.y;
        j.teleportTo(v.nivelDestino, v.destino.x, alto, v.destino.z, j.getYRot(), j.getXRot());
        j.setDeltaMovement(Vec3.ZERO);
        j.fallDistance = 0.0F;
    }

    private static void terminar(Viagem v) {
        ServerPlayer j = v.jogador;
        desmontar(v);
        if (!j.isRemoved() && j.isAlive()) {
            if (v.t >= PEGA && v.t < SOLTA) {
                // interrompido no meio: termina a viagem de uma vez, no chao do destino
                j.teleportTo(v.nivelDestino, v.destino.x, v.destino.y, v.destino.z, j.getYRot(), j.getXRot());
                j.fallDistance = 0.0F;
                PROTEGIDOS.add(new Protecao(v.id));
            }
        }
        travar(j, false);
        v.chaoOrigem.descartar();
        if (v.chaoDestino != null) {
            v.chaoDestino.descartar();
        }
        v.pocoOrigem.restaurar();
        v.pocoDestino.restaurar();
    }

    private static void travar(ServerPlayer j, boolean travar) {
        mudar(j, Attributes.MOVEMENT_SPEED, travar);
        mudar(j, Attributes.JUMP_STRENGTH, travar);
        mudar(j, Attributes.GRAVITY, travar);
    }

    private static void mudar(ServerPlayer j, Holder<Attribute> atributo, boolean travar) {
        AttributeInstance inst = j.getAttribute(atributo);
        if (inst == null) {
            return;
        }
        inst.removeModifier(TRAVA);
        if (travar) {
            inst.addTransientModifier(new AttributeModifier(TRAVA, -1.0D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void som(ServerLevel nivel, Vec3 p, SoundEvent som, float volume, float tom) {
        nivel.playSound(null, p.x, p.y + 1.0D, p.z, som, SoundSource.PLAYERS, volume, tom);
    }

    // ------------------------------------------------------------------ pecas de desenho

    private static Display.BlockDisplay peca(ServerLevel nivel, double x, double y, double z, BlockState bloco, Transformation forma,
                                             int luz) {
        Display.BlockDisplay e = EntityType.BLOCK_DISPLAY.create(nivel);
        if (e == null) {
            return null;
        }
        e.addTag(MARCA);
        ((BlockDisplayAcessor) e).csmp$bloco(bloco);
        DisplayAcessor d = (DisplayAcessor) e;
        d.csmp$transformacao(forma);
        if (luz >= 0) {
            d.csmp$brilho(new Brightness(luz, 15));
        }
        d.csmp$alcance(3.0F);
        e.moveTo(x, y, z, 0.0F, 0.0F);
        PECAS_VIVAS.add(e.getUUID());
        if (!nivel.addFreshEntity(e)) {
            PECAS_VIVAS.remove(e.getUUID());
            return null;
        }
        return e;
    }

    private static void animar(Display.BlockDisplay e, Transformation forma, int ticks) {
        DisplayAcessor d = (DisplayAcessor) e;
        d.csmp$transformacao(forma);
        d.csmp$duracao(ticks);
        d.csmp$atraso(0);
    }

    private static void apagar(Display.BlockDisplay e) {
        if (e != null) {
            PECAS_VIVAS.remove(e.getUUID());
            e.discard();
        }
    }

    private static Transformation forma(float dx, float dy, float dz, float sx, float sy, float sz) {
        return new Transformation(new Vector3f(dx, dy, dz), new Quaternionf(), new Vector3f(sx, sy, sz), null);
    }

    /** O disco de terra dourada no chao: nasce do meio para fora e se desfaz de fora para dentro. */
    private static final class Chao {
        private static final class Placa {
            BlockPos pos;
            int nasce;
            int some;
            Display.BlockDisplay e;
        }

        final ServerLevel nivel;
        final List<Placa> placas = new ArrayList<>();
        int inicio;

        /** sumir: em que tick (contado do comeco do disco) as placas comecam a se desfazer. */
        Chao(ServerLevel nivel, Vec3 centro, int sumir) {
            this.nivel = nivel;
            BlockPos base = BlockPos.containing(centro.x, centro.y + 0.01D, centro.z);
            for (int dx = -RAIO_CHAO; dx <= RAIO_CHAO; dx++) {
                for (int dz = -RAIO_CHAO; dz <= RAIO_CHAO; dz++) {
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d > RAIO_CHAO + 0.3D) {
                        continue;
                    }
                    for (int dy = 0; dy >= -3; dy--) {
                        BlockPos p = base.offset(dx, dy, dz);
                        BlockState s = nivel.getBlockState(p);
                        BlockState cima = nivel.getBlockState(p.above());
                        if (s.isSolidRender(nivel, p) && !cima.isSolidRender(nivel, p.above())) {
                            Placa placa = new Placa();
                            placa.pos = p;
                            placa.nasce = 1 + (int) (d * 6.0D) + nivel.random.nextInt(3);
                            placa.some = sumir + (int) ((RAIO_CHAO - d) * 4.0D);
                            this.placas.add(placa);
                            break;
                        }
                    }
                }
            }
        }

        /** t conta a partir do comeco deste disco. */
        void tick(int t) {
            for (Placa p : this.placas) {
                if (t == p.nasce) {
                    p.e = peca(this.nivel, p.pos.getX(), p.pos.getY(), p.pos.getZ(),
                            CsmpRegistro.TERRA_DOURADA.get().defaultBlockState(), forma(0.5F, 1.004F, 0.5F, 0.001F, 0.001F, 0.001F), 15);
                } else if (t == p.nasce + 1 && p.e != null) {
                    animar(p.e, forma(-0.002F, -0.002F, -0.002F, 1.004F, 1.006F, 1.004F), 8);
                    if (this.nivel.random.nextInt(3) == 0) {
                        this.nivel.sendParticles(ParticleTypes.WAX_ON, p.pos.getX() + 0.5D, p.pos.getY() + 1.1D, p.pos.getZ() + 0.5D,
                                3, 0.35D, 0.05D, 0.35D, 0.1D);
                    }
                } else if (t == p.some && p.e != null) {
                    animar(p.e, forma(0.5F, 1.004F, 0.5F, 0.001F, 0.001F, 0.001F), 8);
                } else if (t == p.some + 10 && p.e != null) {
                    apagar(p.e);
                    p.e = null;
                }
            }
        }

        void descartar() {
            for (Placa p : this.placas) {
                apagar(p.e);
                p.e = null;
            }
        }
    }

    /**
     * O poco 3x3 da pessoa ate a superficie, camada por camada. Os blocos so somem da vista (cada jogador perto
     * recebe "ar" no lugar); no servidor continuam la, e voltam a aparecer quando o poco fecha.
     */
    private static final class Poco {
        private static final int ABRE_DURA = 28;
        private static final int FECHA_DURA = 24;
        private static final int ANIMADAS = 14;

        private static final class Peca {
            Display.BlockDisplay e;
            Transformation alvo;
            BlockPos pos;
            int quando;
            int fim;
            boolean volta;
        }

        final ServerLevel nivel;
        final List<List<BlockPos>> camadas = new ArrayList<>();   // de cima para baixo
        final Set<BlockPos> escondidos = new HashSet<>();
        final List<Peca> pecas = new ArrayList<>();
        final int topo;
        private final int cx;
        private final int cz;
        private int abre = -1;
        private int abertas;
        private int fecha = -1;
        private int fechadas;

        Poco(ServerLevel nivel, Vec3 centro, int superficie) {
            this.nivel = nivel;
            BlockPos base = BlockPos.containing(centro.x, centro.y + 0.01D, centro.z);
            this.cx = base.getX();
            this.cz = base.getZ();
            this.topo = superficie;
            boolean coberto = false;
            for (int y = superficie; y >= base.getY(); y--) {
                List<BlockPos> camada = new ArrayList<>(9);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos p = new BlockPos(this.cx + dx, y, this.cz + dz);
                        BlockState s = nivel.getBlockState(p);
                        if (!s.isAir()) {
                            camada.add(p);
                            if (y >= base.getY() + 2 && !s.getCollisionShape(nivel, p).isEmpty()) {
                                coberto = true;
                            }
                        }
                    }
                }
                if (!camada.isEmpty()) {
                    this.camadas.add(camada);
                }
            }
            if (!coberto) {
                this.camadas.clear();   // a ceu aberto nao precisa de poco
            }
        }

        void abrir(int t) {
            if (this.abre < 0 && !this.camadas.isEmpty()) {
                this.abre = t;
            }
        }

        void abrirTudo(int t) {
            while (this.abertas < this.camadas.size() && this.fecha < 0) {
                abrirCamada(this.abertas++, t);
            }
        }

        void fechar(int t) {
            if (this.fecha < 0 && this.abertas > 0) {
                this.fecha = t;
                this.fechadas = 0;
            }
        }

        void tick(int t) {
            if (this.camadas.isEmpty()) {
                return;
            }
            int n = this.camadas.size();
            if (this.abre >= 0 && this.fecha < 0) {
                int ate = Math.min(n, (int) Math.ceil((t - this.abre + 1) * n / (double) ABRE_DURA));
                while (this.abertas < ate) {
                    abrirCamada(this.abertas++, t);
                }
            }
            if (this.fecha >= 0) {
                // fecha de baixo para cima
                int ate = Math.min(this.abertas, (int) Math.ceil((t - this.fecha + 1) * this.abertas / (double) FECHA_DURA));
                while (this.fechadas < ate) {
                    fecharCamada(this.abertas - 1 - this.fechadas++, t);
                }
            }
            Iterator<Peca> it = this.pecas.iterator();
            while (it.hasNext()) {
                Peca p = it.next();
                if (t == p.quando) {
                    animar(p.e, p.alvo, 8);
                } else if (t >= p.fim) {
                    if (p.volta && this.escondidos.remove(p.pos)) {
                        mostrar(p.pos);
                    }
                    apagar(p.e);
                    it.remove();
                }
            }
            if (!this.escondidos.isEmpty() && t % 8 == 0) {
                // quem chegou agora (ou acabou de carregar o lugar) tambem ve o poco
                for (BlockPos p : this.escondidos) {
                    enviar(p, Blocks.AIR.defaultBlockState());
                }
            }
        }

        private boolean animada(int camada) {
            return camada < ANIMADAS || camada >= this.camadas.size() - 6;
        }

        private Transformation fora(BlockPos p) {
            int dx = p.getX() - this.cx;
            int dz = p.getZ() - this.cz;
            if (dx == 0 && dz == 0) {
                dx = 1;
            }
            return forma(dx * 1.15F + 0.45F, 0.45F, dz * 1.15F + 0.45F, 0.1F, 0.1F, 0.1F);
        }

        private void abrirCamada(int i, int t) {
            for (BlockPos p : this.camadas.get(i)) {
                BlockState s = this.nivel.getBlockState(p);
                this.escondidos.add(p);
                enviar(p, Blocks.AIR.defaultBlockState());
                if (animada(i) && s.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL) {
                    Peca peca = new Peca();
                    peca.pos = p;
                    peca.e = peca(this.nivel, p.getX(), p.getY(), p.getZ(), s, forma(0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F), -1);
                    if (peca.e != null) {
                        peca.alvo = fora(p);
                        peca.quando = t + 1;
                        peca.fim = t + 11;
                        this.pecas.add(peca);
                    }
                }
            }
            if (i % 3 == 0) {
                BlockPos c = new BlockPos(this.cx, this.camadas.get(i).get(0).getY(), this.cz);
                this.nivel.playSound(null, c, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 1.4F, 0.6F);
                this.nivel.playSound(null, c, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 1.4F);
            }
        }

        private void fecharCamada(int i, int t) {
            for (BlockPos p : this.camadas.get(i)) {
                if (!this.escondidos.contains(p)) {
                    continue;
                }
                BlockState s = this.nivel.getBlockState(p);
                if (animada(i) && s.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL) {
                    Peca peca = new Peca();
                    peca.pos = p;
                    peca.e = peca(this.nivel, p.getX(), p.getY(), p.getZ(), s, fora(p), -1);
                    if (peca.e != null) {
                        peca.alvo = forma(0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F);
                        peca.quando = t + 1;
                        peca.fim = t + 11;
                        peca.volta = true;
                        this.pecas.add(peca);
                        continue;
                    }
                }
                this.escondidos.remove(p);
                mostrar(p);
            }
            if (i % 3 == 0) {
                BlockPos c = new BlockPos(this.cx, this.camadas.get(i).get(0).getY(), this.cz);
                this.nivel.playSound(null, c, SoundEvents.ROOTED_DIRT_PLACE, SoundSource.BLOCKS, 1.4F, 0.7F);
            }
        }

        private void enviar(BlockPos p, BlockState estado) {
            ClientboundBlockUpdatePacket pacote = new ClientboundBlockUpdatePacket(p, estado);
            for (ServerPlayer j : this.nivel.players()) {
                if (j.blockPosition().distSqr(p) < 160.0D * 160.0D) {
                    j.connection.send(pacote);
                }
            }
        }

        private void mostrar(BlockPos p) {
            enviar(p, this.nivel.getBlockState(p));
            BlockEntity be = this.nivel.getBlockEntity(p);
            if (be != null) {
                var dados = be.getUpdatePacket();
                if (dados != null) {
                    for (ServerPlayer j : this.nivel.players()) {
                        if (j.blockPosition().distSqr(p) < 160.0D * 160.0D) {
                            j.connection.send(dados);
                        }
                    }
                }
            }
        }

        /** Mostra tudo de volta na hora (fim, saida ou parada do servidor). */
        void restaurar() {
            for (BlockPos p : this.escondidos) {
                mostrar(p);
            }
            this.escondidos.clear();
            for (Peca p : this.pecas) {
                apagar(p.e);
            }
            this.pecas.clear();
            this.abre = -1;
            this.fecha = -1;
            this.abertas = 0;
            this.camadas.clear();
        }
    }

    // ------------------------------------------------------------------ seguranca

    @SubscribeEvent
    public static void dano(LivingIncomingDamageEvent evento) {
        if (!(evento.getEntity() instanceof ServerPlayer j)) {
            return;
        }
        if (viajando(j) || PROTEGIDOS.stream().anyMatch(p -> p.id.equals(j.getUUID()))) {
            evento.setCanceled(true);
        }
    }

    /** Ninguem desce do feixe no meio da viagem (agachar nao adianta). */
    @SubscribeEvent
    public static void descer(EntityMountEvent evento) {
        if (evento.isDismounting() && evento.getEntityBeingMounted() instanceof CarregadorDeLuz c && !c.livre
                && !c.isRemoved() && evento.getEntityMounting().isAlive() && !evento.getEntityMounting().isRemoved()) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void saiu(PlayerEvent.PlayerLoggedOutEvent evento) {
        Iterator<Viagem> it = VIAGENS.iterator();
        while (it.hasNext()) {
            Viagem v = it.next();
            if (v.id.equals(evento.getEntity().getUUID())) {
                terminar(v);
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void parando(ServerStoppingEvent evento) {
        for (Viagem v : VIAGENS) {
            terminar(v);
        }
        VIAGENS.clear();
        PROTEGIDOS.clear();
    }

    @SubscribeEvent
    public static void entrou(EntityJoinLevelEvent evento) {
        if (evento.getEntity() instanceof Display.BlockDisplay e && e.getTags().contains(MARCA)
                && !PECAS_VIVAS.contains(e.getUUID())) {
            evento.setCanceled(true);
        }
    }
}
