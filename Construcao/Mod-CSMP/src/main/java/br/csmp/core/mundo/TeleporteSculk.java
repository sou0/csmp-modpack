package br.csmp.core.mundo;

import br.csmp.core.CsmpMod;
import br.csmp.core.comando.Msg;
import br.csmp.core.mixin.BlockDisplayAcessor;
import br.csmp.core.mixin.DisplayAcessor;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SculkChargeParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Brightness;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Teleporte do sculk (/csmp teleporte): o jogador fica preso no lugar, um casulo de sculk cresce em volta dele de
 * baixo para cima, o coracao do Warden bate, a escuridao cai e ele e levado. No destino ja existe outro casulo,
 * fechado, com ele dentro. O casulo de origem se desfaz de cima para baixo; o de destino, de baixo para cima,
 * soltando o jogador.
 * O casulo e feito de entidades de exibicao de bloco (nao troca nenhum bloco do mundo): cada pedaco cresce e encolhe
 * com animacao suave no cliente. Pedacos que sobrarem de uma queda do servidor somem quando o chunk carregar.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class TeleporteSculk {
    private static final String MARCA = "csmp_casulo";
    private static final ResourceLocation TRAVA = ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "casulo_trava");

    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> TICKET =
            net.minecraft.server.level.TicketType.create("csmp_casulo",
                    java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), 200);

    // linha do tempo da viagem, em ticks
    private static final int FECHA_INICIO = 2;
    private static final int FECHA_DURACAO = 18;
    private static final int ESCURO = 14;
    private static final int SALTO = 42;
    private static final int ORIGEM_ABRE = 46;
    private static final int ORIGEM_DURACAO = 16;
    private static final int DESTINO_ABRE = 50;
    private static final int DESTINO_DURACAO = 18;
    private static final int SOLTA = DESTINO_ABRE + DESTINO_DURACAO + 6;
    private static final int FIM = SOLTA + 8;
    private static final int CRESCER = 6;
    private static final int ENCOLHER = 5;

    /** Centros dos pedacos do casulo em relacao aos pes do jogador (casca de um elipsoide, pedacos de meio bloco). */
    private static final List<Vector3f> FORMATO = formato();

    private static final Set<UUID> PECAS_VIVAS = new HashSet<>();
    private static final List<Viagem> VIAGENS = new ArrayList<>();

    private TeleporteSculk() {}

    private static List<Vector3f> formato() {
        List<Vector3f> saida = new ArrayList<>();
        float[] eixo = {-1.25F, -0.75F, -0.25F, 0.25F, 0.75F, 1.25F};
        float rx = 1.2F, ry = 1.55F, cy = 1.05F;
        for (float x : eixo) {
            for (float z : eixo) {
                for (int iy = 0; iy < 7; iy++) {
                    float y = 0.25F + iy * 0.5F;
                    double d = Math.sqrt((x / rx) * (x / rx) + ((y - cy) / ry) * ((y - cy) / ry) + (z / rx) * (z / rx));
                    boolean dentro = Math.abs(x) < 0.5F && Math.abs(z) < 0.5F && y < 2.1F;
                    if (d >= 0.70D && d <= 1.13D && !dentro) {
                        saida.add(new Vector3f(x, y, z));
                    }
                }
            }
        }
        return saida;
    }

    // ------------------------------------------------------------------ comando

    /** teleporte &lt;jogadores&gt; &lt;x y z&gt; | teleporte &lt;jogadores&gt; &lt;destino&gt; */
    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("teleporte")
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

    private static int iniciar(CommandSourceStack fonte, Collection<ServerPlayer> jogadores, ServerLevel nivel, Vec3 destino) {
        List<ServerPlayer> lista = new ArrayList<>();
        for (ServerPlayer j : jogadores) {
            if (viajando(j)) {
                Msg.erro(fonte, j.getName().getString() + " ja esta num casulo.");
            } else {
                lista.add(j);
            }
        }
        int n = lista.size();
        for (int i = 0; i < n; i++) {
            Vec3 alvo = destino;
            if (n > 1) {
                // varios de uma vez: os casulos ficam em roda em volta do destino
                double ang = Math.PI * 2.0D * i / n;
                alvo = destino.add(Math.cos(ang) * 2.5D, 0.0D, Math.sin(ang) * 2.5D);
            }
            VIAGENS.add(new Viagem(lista.get(i), nivel, alvo));
        }
        if (n > 0) {
            Msg.ok(fonte, "Teleporte do sculk: {" + n + "} " + (n == 1 ? "jogador" : "jogadores") + " para {"
                    + Math.round(destino.x) + " " + Math.round(destino.y) + " " + Math.round(destino.z) + "}.", true);
        }
        return n;
    }

    /** Leva um jogador no casulo sem passar pelo comando (o farol dos Arautos). false: ele ja estava viajando. */
    public static boolean levar(ServerPlayer jogador, ServerLevel nivel, Vec3 destino) {
        if (viajando(jogador)) {
            return false;
        }
        var chunk = new net.minecraft.world.level.ChunkPos(net.minecraft.core.BlockPos.containing(destino));
        nivel.getChunkSource().addRegionTicket(TICKET, chunk, 3, chunk);   // o casulo de la precisa do lugar carregado
        VIAGENS.add(new Viagem(jogador, nivel, destino));
        return true;
    }

    public static boolean viajando(ServerPlayer jogador) {
        for (Viagem v : VIAGENS) {
            if (v.id.equals(jogador.getUUID())) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ viagem

    private static final class Viagem {
        final UUID id;
        ServerPlayer jogador;
        final ServerLevel nivelDestino;
        final Vec3 destino;
        final Casulo origem;
        final Casulo chegada;
        ServerLevel nivelAncora;
        Vec3 ancora;
        int t;
        boolean saltou;

        Viagem(ServerPlayer jogador, ServerLevel nivelDestino, Vec3 destino) {
            this.id = jogador.getUUID();
            this.jogador = jogador;
            this.nivelDestino = nivelDestino;
            this.destino = destino;
            this.nivelAncora = jogador.serverLevel();
            this.ancora = jogador.position();
            RandomSource sorte = jogador.getRandom();
            this.origem = new Casulo(jogador.serverLevel(), this.ancora, true, sorte);
            this.chegada = new Casulo(nivelDestino, destino, false, sorte);
            jogador.stopRiding();
            if (jogador.isSleeping()) {
                jogador.stopSleeping();
            }
            travar(jogador, true);
        }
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
    }

    /** Um tick da viagem; false quando acabou. */
    private static boolean passo(Viagem v) {
        ServerPlayer j = v.jogador;
        if (j.isRemoved() || !j.isAlive()) {
            return false;
        }
        v.t++;
        int t = v.t;
        v.origem.tick(t);
        v.chegada.tick(t);
        if (t < SOLTA) {
            segurar(v);
        }
        Vec3 o = v.origem.base;
        Vec3 d = v.chegada.base;
        if (t == 1) {
            som(v.origem.nivel, o, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 1.4F, 0.7F);
            v.origem.nivel.sendParticles(ParticleTypes.SCULK_SOUL, o.x, o.y + 0.2D, o.z, 14, 0.7D, 0.1D, 0.7D, 0.03D);
        }
        if (t == ESCURO) {
            j.addEffect(new MobEffectInstance(MobEffects.DARKNESS, SALTO - ESCURO + 40, 0, false, false, false));
        }
        if (t == 22 || t == 32) {
            som(v.origem.nivel, o, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, t == 22 ? 1.2F : 1.8F, 0.9F);
            som(v.chegada.nivel, d, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 0.8F, 0.9F);
        }
        if (t == 36) {
            som(v.origem.nivel, o, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1.2F, 1.1F);
        }
        if (t > FECHA_INICIO + FECHA_DURACAO && t < SALTO && t % 2 == 0) {
            v.origem.faiscas(2);
            v.chegada.faiscas(1);
        }
        if (t == SALTO) {
            saltar(v);
            for (Casulo c : new Casulo[] {v.origem, v.chegada}) {
                c.nivel.sendParticles(ParticleTypes.SONIC_BOOM, c.base.x, c.base.y + 1.1D, c.base.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                c.nivel.sendParticles(ParticleTypes.SCULK_SOUL, c.base.x, c.base.y + 1.0D, c.base.z, 22, 0.9D, 1.0D, 0.9D, 0.06D);
                som(c.nivel, c.base, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 0.9F, 1.25F);
            }
        }
        if (t == SOLTA) {
            travar(j, false);
            som(v.chegada.nivel, d, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.BLOCKS, 1.0F, 1.25F);
            v.chegada.nivel.sendParticles(ParticleTypes.SCULK_CHARGE_POP, d.x, d.y + 1.0D, d.z, 30, 0.8D, 1.0D, 0.8D, 0.02D);
        }
        return t < FIM;
    }

    /** Segura o jogador no lugar (dentro do casulo) ate ser solto. */
    private static void segurar(Viagem v) {
        ServerPlayer j = v.jogador;
        j.setDeltaMovement(Vec3.ZERO);
        if (j.serverLevel() != v.nivelAncora || j.position().distanceToSqr(v.ancora) > 0.01D) {
            j.teleportTo(v.nivelAncora, v.ancora.x, v.ancora.y, v.ancora.z, j.getYRot(), j.getXRot());
        }
    }

    private static void saltar(Viagem v) {
        if (v.saltou) {
            return;
        }
        v.saltou = true;
        v.nivelAncora = v.nivelDestino;
        v.ancora = v.destino;
        ServerPlayer j = v.jogador;
        j.teleportTo(v.nivelDestino, v.destino.x, v.destino.y, v.destino.z, j.getYRot(), j.getXRot());
        j.setDeltaMovement(Vec3.ZERO);
        j.fallDistance = 0.0F;
    }

    private static void terminar(Viagem v) {
        ServerPlayer j = v.jogador;
        if (!j.isRemoved() && j.isAlive() && !v.saltou) {
            saltar(v);
        }
        travar(j, false);
        v.origem.descartar();
        v.chegada.descartar();
    }

    /** Sem andar, pular nem cair enquanto esta no casulo (modificadores temporarios: nao ficam salvos no jogador). */
    private static void travar(ServerPlayer j, boolean travar) {
        mudar(j, Attributes.MOVEMENT_SPEED, travar);
        mudar(j, Attributes.JUMP_STRENGTH, travar);
        mudar(j, Attributes.GRAVITY, travar);
        if (travar) {
            j.fallDistance = 0.0F;
        }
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

    private static void som(ServerLevel nivel, Vec3 p, SoundEvent som, SoundSource fonte, float volume, float tom) {
        nivel.playSound(null, p.x, p.y + 1.0D, p.z, som, fonte, volume, tom);
    }

    // ------------------------------------------------------------------ casulo

    private static final class Peca {
        final Vec3 centro;
        final float altura;     // 0 = embaixo, 1 = em cima
        final float tamanho;
        final Quaternionf giro;
        final BlockState bloco;
        int nasce;
        int some;
        Display.BlockDisplay entidade;

        Peca(Vec3 centro, float altura, RandomSource sorte) {
            this.centro = centro;
            this.altura = altura;
            this.tamanho = 0.56F + sorte.nextFloat() * 0.08F;
            this.giro = new Quaternionf().rotateY((sorte.nextFloat() - 0.5F) * 0.45F)
                    .rotateX((sorte.nextFloat() - 0.5F) * 0.2F);
            this.bloco = sorte.nextFloat() < 0.08F ? Blocks.SCULK_CATALYST.defaultBlockState() : Blocks.SCULK.defaultBlockState();
        }

        Transformation forma(float escala) {
            float s = Math.max(0.001F, this.tamanho * escala);
            Vector3f meio = this.giro.transform(new Vector3f(-s / 2.0F, -s / 2.0F, -s / 2.0F));
            return new Transformation(meio, new Quaternionf(this.giro), new Vector3f(s, s, s), null);
        }
    }

    private static final class Casulo {
        final ServerLevel nivel;
        final Vec3 base;
        final List<Peca> pecas = new ArrayList<>();
        final RandomSource sorte;

        Casulo(ServerLevel nivel, Vec3 base, boolean origem, RandomSource sorte) {
            this.nivel = nivel;
            this.base = base;
            this.sorte = sorte;
            for (Vector3f f : FORMATO) {
                float altura = Mth.clamp((f.y() - 0.25F) / 2.0F, 0.0F, 1.0F);
                Peca p = new Peca(base.add(f.x(), f.y(), f.z()), altura, sorte);
                // fecha de baixo para cima; a origem abre de cima para baixo, o destino de baixo para cima
                p.nasce = FECHA_INICIO + Math.round(altura * FECHA_DURACAO) + sorte.nextInt(3);
                p.some = origem
                        ? ORIGEM_ABRE + Math.round((1.0F - altura) * ORIGEM_DURACAO) + sorte.nextInt(3)
                        : DESTINO_ABRE + Math.round(altura * DESTINO_DURACAO) + sorte.nextInt(3);
                this.pecas.add(p);
            }
        }

        void tick(int t) {
            int nasceram = 0;
            int sumiram = 0;
            for (Peca p : this.pecas) {
                if (t == p.nasce) {
                    criar(p);
                    nasceram++;
                } else if (t == p.nasce + 1 && p.entidade != null) {
                    animar(p, 1.0F, CRESCER);
                } else if (t == p.some && p.entidade != null) {
                    animar(p, 0.0F, ENCOLHER);
                    this.nivel.sendParticles(ParticleTypes.SCULK_CHARGE_POP, p.centro.x, p.centro.y, p.centro.z,
                            2, 0.15D, 0.15D, 0.15D, 0.01D);
                    sumiram++;
                } else if (t == p.some + ENCOLHER + 1) {
                    apagar(p);
                }
            }
            if (nasceram > 0) {
                som(this.nivel, this.base, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.BLOCKS, 0.7F,
                        0.8F + this.sorte.nextFloat() * 0.4F);
            }
            if (sumiram > 0 && t % 2 == 0) {
                som(this.nivel, this.base, SoundEvents.SCULK_BLOCK_BREAK, SoundSource.BLOCKS, 0.6F,
                        0.85F + this.sorte.nextFloat() * 0.3F);
            }
        }

        /** Pequenas cargas de sculk correndo pela casca do casulo fechado. */
        void faiscas(int quantas) {
            for (int i = 0; i < quantas; i++) {
                Peca p = this.pecas.get(this.sorte.nextInt(this.pecas.size()));
                this.nivel.sendParticles(new SculkChargeParticleOptions(this.sorte.nextFloat() * (float) Math.PI * 2.0F),
                        p.centro.x, p.centro.y + 0.3D, p.centro.z, 1, 0.1D, 0.05D, 0.1D, 0.0D);
            }
        }

        private void criar(Peca p) {
            Display.BlockDisplay e = EntityType.BLOCK_DISPLAY.create(this.nivel);
            if (e == null) {
                return;
            }
            e.addTag(MARCA);
            ((BlockDisplayAcessor) e).csmp$bloco(p.bloco);
            DisplayAcessor d = (DisplayAcessor) e;
            d.csmp$transformacao(p.forma(0.0F));
            d.csmp$brilho(new Brightness(11, 15));
            d.csmp$alcance(2.0F);
            e.moveTo(p.centro.x, p.centro.y, p.centro.z, 0.0F, 0.0F);
            PECAS_VIVAS.add(e.getUUID());
            if (this.nivel.addFreshEntity(e)) {
                p.entidade = e;
            } else {
                PECAS_VIVAS.remove(e.getUUID());
            }
        }

        private static void animar(Peca p, float escala, int ticks) {
            DisplayAcessor d = (DisplayAcessor) p.entidade;
            d.csmp$transformacao(p.forma(escala));
            d.csmp$duracao(ticks);
            d.csmp$atraso(0);
        }

        private static void apagar(Peca p) {
            if (p.entidade != null) {
                PECAS_VIVAS.remove(p.entidade.getUUID());
                p.entidade.discard();
                p.entidade = null;
            }
        }

        void descartar() {
            for (Peca p : this.pecas) {
                apagar(p);
            }
        }
    }

    // ------------------------------------------------------------------ seguranca

    /** Dentro do casulo ninguem toma dano. */
    @SubscribeEvent
    public static void dano(LivingIncomingDamageEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer j && viajando(j)) {
            evento.setCanceled(true);
        }
    }

    /** Saiu do jogo no meio: ja vai para o destino (volta la) e o casulo some. */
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
    }

    /** Pedaco de casulo que nao pertence a nenhuma viagem (sobrou de uma queda do servidor): nao entra no mundo. */
    @SubscribeEvent
    public static void entrou(EntityJoinLevelEvent evento) {
        if (evento.getEntity() instanceof Display.BlockDisplay e && e.getTags().contains(MARCA)
                && !PECAS_VIVAS.contains(e.getUUID())) {
            evento.setCanceled(true);
        }
    }
}
