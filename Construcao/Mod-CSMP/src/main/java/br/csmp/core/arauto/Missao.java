package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.comando.Msg;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * As missoes do Arauto. Depois de cada mutacao vem a incubacao (o corpo ainda esta mudando); passada ela, o Monolito
 * sussurra a proxima missao. Cumprida, o Arauto volta a qualquer Monolito e toca o Nucleo para mutar. Ha um prazo:
 * vencido, o Monolito castiga (fraqueza, fome e escuridao) e da mais meia hora. Os tempos so correm com o jogador online.
 * <ul>
 *   <li>1 → 2: enterrar a Semente Abissal perto de um sino de vila, a noite, e ficar por perto ate ela germinar sem
 *   ferir aldeoes nem ser visto por um golem.</li>
 *   <li>2 → 3: plantar o Coracao de Raiz a ceu aberto e protege-lo ate o sculk cobrir 50 blocos em volta.</li>
 *   <li>3 → 4: entregar reliquias ao Monolito (Coracao de Warden, 8 Fragmentos de Eco, 4 Catalisadores de Sculk) e
 *   resistir 15 minutos perto dele (a Vigilia), com o servidor inteiro avisado.</li>
 * </ul>
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class Missao {
    static final String CHAVE = "csmp_missao";
    static final int INCUBACAO = 20 * 60 * 20;
    static final int PRAZO = 20 * 60 * 120;
    static final int PRAZO_EXTRA = 20 * 60 * 30;
    static final int GERMINAR = 20 * 60 * 3;
    /** etapa: 0 incubando, 1 em andamento, 2 cumprida (voltar ao Monolito), 3 Vigilia. */
    static final int INCUBANDO = 0, ANDAMENTO = 1, CUMPRIDA = 2, VIGILIA = 3;

    private Missao() {}

    static CompoundTag tag(ServerPlayer p) {
        CompoundTag dados = p.getPersistentData();
        return dados.contains(CHAVE) ? dados.getCompound(CHAVE) : null;
    }

    private static void salvar(ServerPlayer p, CompoundTag t) {
        p.getPersistentData().put(CHAVE, t);
    }

    static void limpar(ServerPlayer p) {
        p.getPersistentData().remove(CHAVE);
    }

    /** Chamado pelo Arauto.definir. */
    static void nivelMudou(ServerPlayer p, int antes, int depois) {
        if (depois <= 0 || depois >= Arauto.MAXIMO) {
            limpar(p);
            return;
        }
        // As missoes automaticas do Arauto foram desligadas a pedido do lider: subir de nivel nao inicia mais missao.
        // (O comando /csmp arauto missao ainda inicia uma a mao.)
        limpar(p);
    }

    static void iniciar(ServerPlayer p, int alvo) {
        CompoundTag t = new CompoundTag();
        t.putInt("alvo", alvo);
        t.putInt("etapa", INCUBANDO);
        t.putInt("t", INCUBACAO);
        salvar(p, t);
    }

    // ------------------------------------------------------------------ o tempo (so online)

    @SubscribeEvent
    public static void aoTick(ServerTickEvent.Post evento) {
        MinecraftServer servidor = evento.getServer();
        if (servidor.getTickCount() % 20 != 0 || Monolito.fim(servidor)) {
            return;
        }
        for (ServerPlayer p : servidor.getPlayerList().getPlayers()) {
            CompoundTag t = tag(p);
            if (t == null || !Arauto.eh(p)) {
                continue;
            }
            tick(p, t);
            salvar(p, t);
        }
    }

    private static void tick(ServerPlayer p, CompoundTag t) {
        int etapa = t.getInt("etapa");
        int alvo = t.getInt("alvo");
        if (etapa == VIGILIA) {
            if (!Vigilia.tem(p)) {
                t.putInt("etapa", ANDAMENTO);
            }
            return;
        }
        if (etapa == CUMPRIDA) {
            if (p.tickCount % (20 * 60 * 5) < 20) {
                sussurro(p, "Volte ao Monolito.");
            }
            return;
        }
        t.putInt("t", t.getInt("t") - 20);
        if (etapa == INCUBANDO) {
            if (t.getInt("t") <= 0) {
                t.putInt("etapa", ANDAMENTO);
                t.putInt("t", PRAZO);
                anunciar(p, alvo, true);
            }
            return;
        }
        // em andamento
        if (alvo == 2) {
            semente(p, t);
        } else if (alvo == 3) {
            coracao(p, t);
        }
        if (t.getInt("etapa") == ANDAMENTO && t.getInt("t") <= 0) {
            castigo(p);
            t.putInt("t", PRAZO_EXTRA);
        }
    }

    private static void semente(ServerPlayer p, CompoundTag t) {
        if (!t.getBoolean("plantou")) {
            return;
        }
        Raiz.Uma u = daMissao(p, t, Raiz.TIPO_SEMENTE);
        if (u == null) {
            t.putBoolean("plantou", false);
            t.putInt("germinou", 0);
            devolver(p, CsmpRegistro.SEMENTE_ABISSAL.get());
            sussurro(p, "A semente morreu. Tente outra noite.");
            return;
        }
        if (u.mundo == p.level().dimension() && u.pos.distSqr(p.blockPosition()) < 48 * 48) {
            int g = t.getInt("germinou") + 20;
            t.putInt("germinou", g);
            if (g % (20 * 60) == 0 && g < GERMINAR) {
                sussurro(p, "Ela está bebendo o silêncio...");
            }
            if (g >= GERMINAR) {
                Raiz.deixarCrescer(p.server, u, Raiz.RAIO_SEMENTE);
                cumprir(p, t, "A semente germinou sob o sino.");
            }
        }
    }

    private static void coracao(ServerPlayer p, CompoundTag t) {
        if (!t.getBoolean("plantou")) {
            return;
        }
        Raiz.Uma u = daMissao(p, t, Raiz.TIPO_CORACAO);
        if (u == null) {
            t.putBoolean("plantou", false);
            devolver(p, CsmpRegistro.ITEM_CORACAO_DE_RAIZ.get());
            sussurro(p, "Arrancaram o seu Coração de Raiz. Plante outro.");
            return;
        }
        int meta = Math.min(Raiz.RAIO_CORACAO, Progresso.raioMaximo(p.server));
        if (u.raio >= meta) {
            cumprir(p, t, "Suas raízes tomaram a terra.");
        }
    }

    /** A raiz que esta missao plantou (o Arauto pode ter outras, plantadas sem missao). */
    private static Raiz.Uma daMissao(ServerPlayer p, CompoundTag t, int tipo) {
        return t.contains("raiz") ? Raiz.em(p.server, p.getUUID(), tipo, BlockPos.of(t.getLong("raiz")))
                : Raiz.de(p.server, p.getUUID(), tipo);
    }

    /** O alvo da missao vale como subida de nivel? Missao de um nivel que ele ja tem nao o rebaixa. */
    private static void concluir(ServerPlayer p, int alvo) {
        if (alvo > Arauto.nivel(p)) {
            Arauto.definir(p, alvo, true);
        }
        limpar(p);
    }

    private static void cumprir(ServerPlayer p, CompoundTag t, String texto) {
        t.putInt("etapa", CUMPRIDA);
        t.putBoolean("plantou", false);
        sussurro(p, texto + " Volte ao Monolito.");
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.PLAYERS, 0.8F, 0.6F);
        ArautoLog.evento("Missão", p.getGameProfile().getName() + " cumpriu a missão do nível " + t.getInt("alvo") + ": " + texto);
    }

    private static void castigo(ServerPlayer p) {
        p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 20 * 60 * 5, 0));
        p.addEffect(new MobEffectInstance(MobEffects.HUNGER, 20 * 60, 1));
        p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 20 * 12, 0));
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.WARDEN_ANGRY, SoundSource.PLAYERS, 1.0F, 0.5F);
        sussurro(p, "O Monolito se cansa de esperar.");
        ArautoLog.evento("Missão", p.getGameProfile().getName() + " deixou o prazo da missão vencer e foi castigado.");
    }

    // ------------------------------------------------------------------ os sussurros

    static void anunciar(ServerPlayer p, int alvo, boolean primeiraVez) {
        String texto = switch (alvo) {
            case 2 -> "O Monolito quer ouvir o silêncio dos homens. Enterre a Semente Abissal perto de um sino de vila, "
                    + "à noite, e fique por perto até ela germinar. Não fira ninguém da vila; nenhum golem pode te ver.";
            case 3 -> "Dê raízes ao que você é. Plante o Coração de Raiz sob o céu aberto e proteja-o até o sculk cobrir "
                    + "cinquenta passos em volta.";
            default -> "Traga ao Monolito o que restou do fundo: um Coração de Warden, oito Fragmentos de Eco e quatro "
                    + "Catalisadores de Sculk. Depois, resista.";
        };
        p.sendSystemMessage(Component.literal(texto).withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
        if (primeiraVez) {
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2F, 0.5F);
            p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, true, false, false));
            ArautoLog.evento("Missão", p.getGameProfile().getName() + " recebeu a missão do nível " + alvo + ".");
        }
        if (alvo == 2) {
            devolver(p, CsmpRegistro.SEMENTE_ABISSAL.get());
        } else if (alvo == 3) {
            devolver(p, CsmpRegistro.ITEM_CORACAO_DE_RAIZ.get());
        }
    }

    /** Da o item da missao se o jogador nao tem um. */
    private static void devolver(ServerPlayer p, Item item) {
        if (p.getInventory().contains(new ItemStack(item))) {
            return;
        }
        ItemStack s = new ItemStack(item);
        if (!p.getInventory().add(s)) {
            p.drop(s, false);
        }
    }

    static void sussurro(ServerPlayer p, String texto) {
        NucleoEntity.sussurro(p, texto);
    }

    // ------------------------------------------------------------------ no Nucleo

    /** Um Arauto tocou um Nucleo. */
    static void noNucleo(ServerPlayer p, NucleoEntity nucleo) {
        CompoundTag t = tag(p);
        if (t == null) {
            sussurro(p, "O Núcleo já conhece você.");
            return;
        }
        int etapa = t.getInt("etapa");
        int alvo = t.getInt("alvo");
        switch (etapa) {
            case INCUBANDO -> sussurro(p, "Ainda não. Seu corpo ainda está mudando.");
            case CUMPRIDA -> {
                ArautoLog.evento("Missão", p.getGameProfile().getName() + " voltou ao Monolito " + nucleo.monolito + " com a missão cumprida.");
                nucleo.level().playSound(null, nucleo.getX(), nucleo.getY(), nucleo.getZ(), SoundEvents.WARDEN_ROAR,
                        SoundSource.HOSTILE, 3.0F, 0.6F);
                concluir(p, alvo);
            }
            case VIGILIA -> sussurro(p, "Resista.");
            default -> {
                if (alvo == 4) {
                    reliquias(p, nucleo, t);
                } else {
                    anunciar(p, alvo, false);
                }
            }
        }
    }

    private static void reliquias(ServerPlayer p, NucleoEntity nucleo, CompoundTag t) {
        if (!t.getBoolean("entregou")) {
            int coracao = contar(p, ItensArauto.coracaoDeWarden());
            int eco = contar(p, Items.ECHO_SHARD);
            int catalisador = contar(p, Items.SCULK_CATALYST);
            if (coracao < 1 || eco < 8 || catalisador < 4) {
                anunciar(p, 4, false);
                sussurro(p, "Faltam: " + Math.max(0, 1 - coracao) + " coração, " + Math.max(0, 8 - eco) + " ecos, "
                        + Math.max(0, 4 - catalisador) + " catalisadores.");
                return;
            }
            tirar(p, ItensArauto.coracaoDeWarden(), 1);
            tirar(p, Items.ECHO_SHARD, 8);
            tirar(p, Items.SCULK_CATALYST, 4);
            t.putBoolean("entregou", true);
            ArautoLog.evento("Missão", p.getGameProfile().getName() + " entregou as relíquias ao Monolito " + nucleo.monolito + ".");
        }
        if (Vigilia.ativa(p.server)) {
            sussurro(p, "Outro Arauto já está em Vigília. Espere.");
            return;
        }
        t.putInt("etapa", VIGILIA);
        salvar(p, t);
        Vigilia.comecar(p, nucleo.monolito);
    }

    private static int contar(ServerPlayer p, Item item) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) {
            if (!s.isEmpty() && s.is(item)) {
                n += s.getCount();
            }
        }
        return n;
    }

    private static void tirar(ServerPlayer p, Item item, int quantos) {
        for (ItemStack s : p.getInventory().items) {
            if (quantos <= 0) {
                return;
            }
            if (!s.isEmpty() && s.is(item)) {
                int tira = Math.min(quantos, s.getCount());
                s.shrink(tira);
                quantos -= tira;
            }
        }
    }

    /** A Vigilia acabou (venceu ou falhou). */
    static void vigiliaAcabou(ServerPlayer p, boolean venceu) {
        CompoundTag t = tag(p);
        if (t == null) {
            return;
        }
        if (venceu) {
            concluir(p, Arauto.MAXIMO);
        } else {
            t.putInt("etapa", ANDAMENTO);
            salvar(p, t);
        }
    }

    // ------------------------------------------------------------------ a semente e o coracao sendo plantados

    /** A Semente foi usada. Devolve null se pode plantar, ou o motivo de nao poder. */
    static String podePlantarSemente(ServerPlayer p) {
        if (!Arauto.eh(p)) {
            return "A semente não responde a você.";
        }
        if (naMissao(p, 2) ? tag(p).getBoolean("plantou") : Raiz.crescendo(p.server, p.getUUID(), Raiz.TIPO_SEMENTE)) {
            return "Sua semente já está na terra.";
        }
        return null;
    }

    /** Esta agora na missao deste nivel? Sem missao, a semente e o coracao tambem servem (pedido do lider, 27/12). */
    static boolean naMissao(ServerPlayer p, int alvo) {
        CompoundTag t = tag(p);
        return t != null && t.getInt("alvo") == alvo && t.getInt("etapa") == ANDAMENTO;
    }

    static void plantouSemente(ServerPlayer p, BlockPos pos) {
        if (naMissao(p, 2)) {
            CompoundTag t = tag(p);
            t.putBoolean("plantou", true);
            t.putLong("raiz", pos.asLong());
            t.putInt("germinou", 0);
            salvar(p, t);
            sussurro(p, "A semente bebe o silêncio. Fique por perto, sem ser visto.");
        } else {
            sussurro(p, "A semente bebe o silêncio.");
        }
        ArautoLog.evento("Missão", p.getGameProfile().getName() + " enterrou a Semente Abissal em " + p.blockPosition().toShortString() + ".");
    }

    static String podePlantarCoracao(ServerPlayer p) {
        if (!Arauto.eh(p)) {
            return "O coração não bate para você.";
        }
        if (naMissao(p, 3) ? tag(p).getBoolean("plantou") : Raiz.crescendo(p.server, p.getUUID(), Raiz.TIPO_CORACAO)) {
            return "Seu Coração de Raiz ainda está crescendo.";
        }
        return null;
    }

    static void plantouCoracao(ServerPlayer p, BlockPos pos) {
        if (naMissao(p, 3)) {
            CompoundTag t = tag(p);
            t.putBoolean("plantou", true);
            t.putLong("raiz", pos.asLong());
            salvar(p, t);
        }
        sussurro(p, "Suas raízes começam a beber a terra.");
        ArautoLog.evento("Raiz", p.getGameProfile().getName() + " plantou um Coração de Raiz em " + pos.toShortString() + ".");
    }

    static void raizPerdida(MinecraftServer servidor, Raiz.Uma u) {
        ArautoLog.evento("Raiz", (u.tipo == Raiz.TIPO_CORACAO ? "Um Coração de Raiz" : "Uma Semente Abissal") + " em "
                + u.pos.toShortString() + " foi destruído(a).");
    }

    /** Falha da semente: o Arauto foi visto por um golem ou feriu alguem da vila. */
    private static void semeteVista(ServerPlayer p, String motivo) {
        CompoundTag t = tag(p);
        if (t == null || t.getInt("alvo") != 2 || t.getInt("etapa") != ANDAMENTO || !t.getBoolean("plantou")) {
            return;
        }
        Raiz.Uma u = daMissao(p, t, Raiz.TIPO_SEMENTE);
        if (u != null) {
            Raiz.secar(p.server, u);
        }
        t.putBoolean("plantou", false);
        t.putInt("germinou", 0);
        salvar(p, t);
        devolver(p, CsmpRegistro.SEMENTE_ABISSAL.get());
        sussurro(p, motivo + " A semente secou. Tente outra noite.");
    }

    @SubscribeEvent
    public static void aoMirar(LivingChangeTargetEvent evento) {
        if (evento.getEntity() instanceof IronGolem && evento.getNewAboutToBeSetTarget() instanceof ServerPlayer p && Arauto.eh(p)) {
            semeteVista(p, "Um golem te viu.");
        }
    }

    @SubscribeEvent
    public static void aoFerir(LivingIncomingDamageEvent evento) {
        if (evento.getEntity() instanceof AbstractVillager && evento.getSource().getEntity() instanceof ServerPlayer p && Arauto.eh(p)) {
            semeteVista(p, "Você feriu alguém da vila.");
        }
    }

    @SubscribeEvent
    public static void aoClonar(PlayerEvent.Clone evento) {
        CompoundTag t = evento.getOriginal().getPersistentData().getCompound(CHAVE);
        if (!t.isEmpty()) {
            evento.getEntity().getPersistentData().put(CHAVE, t.copy());
        }
    }

    // ------------------------------------------------------------------ comando

    /** /csmp arauto missao <jogador> dar [semente|raiz|reliquias] | ver | avancar | cancelar | reiniciar */
    static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("missao")
                .then(Commands.argument("jogador", EntityArgument.player())
                        .then(Commands.literal("dar").executes(ctx -> dar(ctx, 0))
                                .then(Commands.literal("semente").executes(ctx -> dar(ctx, 2)))
                                .then(Commands.literal("raiz").executes(ctx -> dar(ctx, 3)))
                                .then(Commands.literal("reliquias").executes(ctx -> dar(ctx, 4))))
                        .then(Commands.literal("ver").executes(ctx -> cmd(ctx, 0)))
                        .then(Commands.literal("avancar").executes(ctx -> cmd(ctx, 1)))
                        .then(Commands.literal("cancelar").executes(ctx -> cmd(ctx, 2)))
                        .then(Commands.literal("reiniciar").executes(ctx -> cmd(ctx, 3)))
                        .then(Commands.literal("plantar").executes(ctx -> cmd(ctx, 4))));
    }

    /** Da uma missao que comeca na hora, sem incubacao. {@code alvo} 0: a do proximo nivel (no nivel 4, a da raiz). */
    private static int dar(CommandContext<CommandSourceStack> ctx, int alvo) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
        String nome = p.getGameProfile().getName();
        int nivel = Arauto.nivel(p);
        if (nivel <= 0) {
            Msg.erro(ctx.getSource(), nome + " não é Arauto. Para virar: /csmp arauto nivel " + nome + " 1");
            return 0;
        }
        if (Monolito.fim(p.server)) {
            Msg.erro(ctx.getSource(), "O século Sculk terminou: as missões não andam mais.");
            return 0;
        }
        if (alvo == 0) {
            alvo = nivel >= Arauto.MAXIMO ? 3 : nivel + 1;
        }
        if (Vigilia.tem(p)) {
            Msg.erro(ctx.getSource(), nome + " está em Vigília. Antes: /csmp arauto missao " + nome + " cancelar");
            return 0;
        }
        iniciar(p, alvo);
        CompoundTag t = tag(p);
        t.putInt("etapa", ANDAMENTO);
        t.putInt("t", PRAZO);
        salvar(p, t);
        anunciar(p, alvo, true);
        Msg.ok(ctx.getSource(), nome + " recebeu a missão " + (alvo == 2 ? "da Semente Abissal" : alvo == 3 ? "do Coração de Raiz"
                : "das relíquias") + (alvo > nivel ? " (cumprida, sobe para o nível " + alvo + ")." : " (não muda o nível dele)."), true);
        return 1;
    }

    private static int cmd(CommandContext<CommandSourceStack> ctx, int acao) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
        String nome = p.getGameProfile().getName();
        CompoundTag t = tag(p);
        switch (acao) {
            case 0 -> {
                if (t == null) {
                    Msg.ok(ctx.getSource(), nome + " não tem missão (nível " + Arauto.nivel(p) + ").", false);
                    return 0;
                }
                String etapa = switch (t.getInt("etapa")) {
                    case INCUBANDO -> "incubando";
                    case ANDAMENTO -> "em andamento" + (t.getBoolean("plantou") ? ", plantada" : "")
                            + (t.getBoolean("entregou") ? ", relíquias entregues" : "");
                    case CUMPRIDA -> "cumprida, falta voltar ao Monolito";
                    default -> "em Vigília";
                };
                Msg.ok(ctx.getSource(), nome + ": missão para o nível " + t.getInt("alvo") + ", " + etapa + ", "
                        + Math.max(0, t.getInt("t") / 20 / 60) + " min no relógio.", false);
                return 1;
            }
            case 1 -> {
                if (t == null) {
                    Msg.erro(ctx.getSource(), nome + " não tem missão.");
                    return 0;
                }
                int etapa = t.getInt("etapa");
                if (etapa == INCUBANDO) {
                    t.putInt("etapa", ANDAMENTO);
                    t.putInt("t", PRAZO);
                    salvar(p, t);
                    anunciar(p, t.getInt("alvo"), true);
                } else if (etapa == ANDAMENTO) {
                    t.putInt("etapa", CUMPRIDA);
                    salvar(p, t);
                    sussurro(p, "Volte ao Monolito.");
                } else if (etapa == CUMPRIDA) {
                    concluir(p, t.getInt("alvo"));
                } else {
                    Vigilia.forcar(p, true);
                }
                Msg.ok(ctx.getSource(), "Missão de " + nome + " avançou.", true);
                return 1;
            }
            case 2 -> {
                limpar(p);
                Vigilia.forcar(p, false);
                Msg.ok(ctx.getSource(), "Missão de " + nome + " cancelada.", true);
                return 1;
            }
            case 4 -> {
                if (t == null || t.getInt("etapa") != ANDAMENTO || (t.getInt("alvo") != 2 && t.getInt("alvo") != 3)) {
                    Msg.erro(ctx.getSource(), nome + " não está numa missão de semente ou de raiz.");
                    return 0;
                }
                if (t.getBoolean("plantou")) {
                    Msg.erro(ctx.getSource(), nome + " já plantou.");
                    return 0;
                }
                BlockPos pos = p.blockPosition().below();
                if (t.getInt("alvo") == 2) {
                    Raiz.plantar(p.serverLevel(), pos, p.getUUID(), Raiz.TIPO_SEMENTE, 0);
                    plantouSemente(p, pos);
                } else {
                    Raiz.plantar(p.serverLevel(), pos, p.getUUID(), Raiz.TIPO_CORACAO, Raiz.RAIO_CORACAO);
                    plantouCoracao(p, pos);
                }
                Msg.ok(ctx.getSource(), "Plantado sob " + nome + ".", true);
                return 1;
            }
            default -> {
                int n = Arauto.nivel(p);
                if (n <= 0 || n >= Arauto.MAXIMO) {
                    Msg.erro(ctx.getSource(), nome + " precisa ser Arauto de nível 1 a 3. Para dar uma missão a qualquer Arauto: /csmp arauto missao " + nome + " dar");
                    return 0;
                }
                iniciar(p, n + 1);
                Msg.ok(ctx.getSource(), "Missão de " + nome + " recomeçou (20 min de incubação). Para começar na hora, use dar.", true);
                return 1;
            }
        }
    }

    @SuppressWarnings("unused")
    private static ServerLevel mundo(ServerPlayer p) {
        return p.serverLevel();
    }
}
