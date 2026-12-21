package br.csmp.core.gelo;

import br.csmp.core.CsmpMod;
import br.csmp.core.comando.Msg;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * O Homem de Gelo: um jogador marcado pelo comando /csmp homemdegelo liberar &lt;jogador&gt;.
 *
 * Itens (todos marcados, nunca caem, nunca saem do inventário dele e ninguém mais pega nem usa):
 *   - Cristal de Gelo (item nosso, {@link CristalDeGeloItem}): sempre no slot 1; o sopro fere e congela
 *   - Pacote de Gelo Compactado: uma pilha de gelo compactado no slot 9 que se recarrega a cada segundo
 *   - Espada de Gelo (item nosso): só aparece no frio (slot 2) e some quando ele sai
 * Estados, conferidos a cada segundo:
 *   NEVASCA (bioma de neve/gelo E nevando) .. o mais forte: força III, resistência II, regeneração II, mais vida,
 *                                      sopro x6
 *   FRIO (bioma de neve/gelo sem nevar, ou neve/chão nevado/lago congelado em qualquer bioma) .. força II, velocidade
 *                                      II, resistência II, regeneração, vida extra, sopro x4,5
 *   NORMAL ........................... só os poderes fixos (sopro x3)
 *   SOL (céu aberto de dia) .......... o sol o derrete aos poucos (ver {@link Calor}); o chapéu de palha protege
 *   CALOR (Nether) ................... fraqueza, lentidão, 3 corações a menos, sopro x1,5, fogo x2
 * Calor (sol, fogo, lava, tochas, ar quente, Nether) dá dano conforme a fonte; gelo e frio por perto fortalecem e
 * descontam o calor. Tudo em {@link Calor}.
 * Poderes fixos: imune ao congelamento, anda sobre a água (vira gelo), aura de frio que atrasa monstros por perto,
 * cada golpe congela o alvo, fogo dói 1,5x.
 * O gelo no corpo dele cresce com o uso dos poderes: ver {@link GeloNoCorpo}. */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class HomemDeGelo {
    private static final String MARCA = "csmp_homem_gelo";
    private static final String ITEM = "csmp_gelo";
    private static final String CRISTAL = "cristal";
    private static final String PACOTE = "pacote";
    private static final String ESPADA = "espada";

    private static final int SLOT_CRISTAL = 0;
    private static final int SLOT_ESPADA = 1;
    private static final int SLOT_PACOTE = 8;

    /** Dano do sopro do cristal (a cada meio segundo): nível III = triplo. Frio e calor mudam isso. */
    private static final float DANO_CRISTAL = 3.0F;
    private static final float DANO_CRISTAL_FRIO = 4.5F;
    private static final float DANO_CRISTAL_CALOR = 1.5F;

    private static final ResourceLocation MOD_CALOR =
            ResourceLocation.fromNamespaceAndPath(CsmpMod.ID, "homem_de_gelo_calor");

    private enum Estado { NEVASCA, FRIO, NORMAL, SOL, CALOR }


    private static final Map<UUID, Estado> ULTIMO = new ConcurrentHashMap<>();
    private static final TagKey<Biome> NEVE_C = TagKey.create(Registries.BIOME, ResourceLocation.parse("c:is_snowy"));
    private static final TagKey<Biome> GELO_C = TagKey.create(Registries.BIOME, ResourceLocation.parse("c:is_icy"));

    private HomemDeGelo() {}

    // ------------------------------------------------------------------ quem é

    public static boolean ehHomemDeGelo(Player jogador) {
        return jogador.getPersistentData().getBoolean(MARCA);
    }

    private static Item itemCristal() {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse("mowziesmobs:ice_crystal"));
    }

    private static boolean ehCristalDoMowzie(ItemStack pilha) {
        Item cristal = itemCristal();
        return cristal != Items.AIR && pilha.is(cristal);
    }

    /** Qual dos nossos itens é esta pilha ("cristal", "pacote", "espada") ou "" se não for nosso. */
    private static String tipo(ItemStack pilha) {
        if (pilha.isEmpty()) return "";
        CustomData dados = pilha.get(DataComponents.CUSTOM_DATA);
        if (dados == null || !dados.contains(ITEM)) return "";
        return dados.getUnsafe().getString(ITEM);
    }

    private static boolean marcado(ItemStack pilha) {
        return !tipo(pilha).isEmpty();
    }

    // ------------------------------------------------------------------ comando

    public static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("homemdegelo")
                .then(Commands.literal("liberar").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> mudar(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador"), true))))
                .then(Commands.literal("remover").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> mudar(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador"), false))))
                .then(Commands.literal("ver").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> ver(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador")))))
                .then(Commands.literal("gelo").then(Commands.argument("jogador", EntityArgument.player())
                        .then(Commands.argument("porcento", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 100))
                                .executes(ctx -> gelo(ctx.getSource(), EntityArgument.getPlayer(ctx, "jogador"),
                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "porcento"))))))
                .then(Commands.literal("lista").executes(ctx -> listar(ctx.getSource())));
    }

    private static int mudar(CommandSourceStack fonte, ServerPlayer jogador, boolean liberar) {
        String nome = jogador.getName().getString();
        if (liberar) {
            jogador.getPersistentData().putBoolean(MARCA, true);
            ULTIMO.remove(jogador.getUUID());
            jogador.getInventory().selected = SLOT_CRISTAL;
            garantirItens(jogador, estadoDe(jogador));
            anunciar(jogador);
            Msg.ok(fonte, "{" + nome + "} agora e o Homem de Gelo.", true);
        } else {
            jogador.getPersistentData().remove(MARCA);
            ULTIMO.remove(jogador.getUUID());
            limpar(jogador);
            Msg.ok(fonte, "{" + nome + "} deixou de ser o Homem de Gelo.", true);
        }
        return 1;
    }

    private static int ver(CommandSourceStack fonte, ServerPlayer jogador) {
        boolean tem = ehHomemDeGelo(jogador);
        Msg.ok(fonte, "{" + jogador.getName().getString() + "} " + (tem
                ? "e o Homem de Gelo. Gelo no corpo: {" + String.format("%.1f", GeloNoCorpo.porcento(jogador)) + "%}." : "não é o Homem de Gelo."), false);
        return tem ? 1 : 0;
    }

    private static int gelo(CommandSourceStack fonte, ServerPlayer jogador, int porcento) {
        if (!ehHomemDeGelo(jogador)) {
            Msg.erro(fonte, jogador.getName().getString() + " não é o Homem de Gelo.");
            return 0;
        }
        GeloNoCorpo.definir(jogador, porcento);
        Msg.ok(fonte, "Gelo no corpo de {" + jogador.getName().getString() + "}: {" + porcento + "%}.", true);
        return 1;
    }

    private static int listar(CommandSourceStack fonte) {
        List<String> nomes = new ArrayList<>();
        for (ServerPlayer p : fonte.getServer().getPlayerList().getPlayers()) {
            if (ehHomemDeGelo(p)) nomes.add(p.getName().getString());
        }
        Msg.ok(fonte, nomes.isEmpty() ? "Nenhum Homem de Gelo online."
                : "Homem de Gelo (online): {" + String.join(", ", nomes) + "}.", false);
        return nomes.size();
    }

    private static void anunciar(ServerPlayer jogador) {
        jogador.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 25));
        jogador.connection.send(new ClientboundSetTitleTextPacket(
                Component.literal("Homem de Gelo").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)));
        jogador.connection.send(new ClientboundSetSubtitleTextPacket(
                Component.literal("O frio te fortalece. O sol e o fogo te derretem.").withStyle(ChatFormatting.WHITE)));
        ServerLevel nivel = jogador.serverLevel();
        nivel.playSound(null, jogador.blockPosition(), SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 1.0F, 0.8F);
        nivel.playSound(null, jogador.blockPosition(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.0F, 1.2F);
        nivel.sendParticles(ParticleTypes.SNOWFLAKE, jogador.getX(), jogador.getY() + 1.0, jogador.getZ(),
                60, 0.6, 0.9, 0.6, 0.08);
    }

    // ------------------------------------------------------------------ itens

    private static ItemStack marcar(ItemStack pilha, String qual, Component nome, List<Component> descricao) {
        CompoundTag tag = new CompoundTag();
        tag.putString(ITEM, qual);
        pilha.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        pilha.set(DataComponents.CUSTOM_NAME, nome);
        pilha.set(DataComponents.LORE, new ItemLore(descricao));
        pilha.set(DataComponents.RARITY, Rarity.EPIC);
        pilha.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, Boolean.TRUE);
        return pilha;
    }

    private static Component texto(String s, ChatFormatting cor) {
        return Component.literal(s).withStyle(e -> e.withItalic(false).applyFormat(cor));
    }

    private static ItemStack novoCristal() {
        ItemStack cristal = marcar(new ItemStack(br.csmp.core.CsmpRegistro.CRISTAL_DE_GELO.get()), CRISTAL,
                texto("Cristal de Gelo — Nivel III", ChatFormatting.AQUA),
                List.of(texto("Segure para soprar um vento congelante.", ChatFormatting.WHITE),
                        texto("Congela a agua e quem estiver na frente.", ChatFormatting.WHITE),
                        texto("Mais forte no frio e na neve.", ChatFormatting.GRAY),
                        texto("So o Homem de Gelo pode usar.", ChatFormatting.DARK_AQUA)));
        cristal.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);   // o brilho proprio esta no desenho
        return cristal;
    }

    private static ItemStack novoPacote() {
        return marcar(new ItemStack(Items.PACKED_ICE, 64), PACOTE,
                texto("Pacote de Gelo Compactado", ChatFormatting.AQUA),
                List.of(texto("Recarrega sozinho, a cada segundo.", ChatFormatting.WHITE),
                        texto("So o Homem de Gelo pode usar.", ChatFormatting.DARK_AQUA)));
    }

    private static ItemStack novaEspada() {
        ItemStack espada = marcar(new ItemStack(br.csmp.core.CsmpRegistro.ESPADA_DE_GELO.get()), ESPADA,
                texto("Espada de Gelo", ChatFormatting.AQUA),
                List.of(texto("Lamina de gelo eterno: cada golpe congela.", ChatFormatting.WHITE),
                        texto("Corta mais fundo na nevasca.", ChatFormatting.GRAY),
                        texto("Some quando o frio vai embora.", ChatFormatting.GRAY),
                        texto("So o Homem de Gelo pode usar.", ChatFormatting.DARK_AQUA)));
        espada.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
        espada.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
        return espada;
    }

    /** Põe a pilha no slot da barra; o que estava lá vai para o inventário (ou para o chão se estiver cheio). */
    private static void colocar(ServerPlayer jogador, int slot, ItemStack nova) {
        var inv = jogador.getInventory();
        ItemStack antiga = inv.getItem(slot);
        inv.setItem(slot, nova);
        if (!antiga.isEmpty() && !marcado(antiga)) {
            if (!inv.add(antiga)) jogador.drop(antiga, false);
        }
    }

    /** Garante cada item no lugar dele (e uma cópia só de cada). Chamado a cada segundo. */
    private static void garantirItens(ServerPlayer jogador, Estado estado) {
        var inv = jogador.getInventory();
        boolean temCristal = false;
        boolean temEspada = false;
        boolean frio = estado == Estado.FRIO || estado == Estado.NEVASCA;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack p = inv.getItem(i);
            String t = tipo(p);
            if (t.isEmpty()) continue;
            // versoes antigas (cristal de outro mod, espada de netherite) sao trocadas pelas novas
            if (CRISTAL.equals(t) && !p.is(br.csmp.core.CsmpRegistro.CRISTAL_DE_GELO.get())) {
                inv.setItem(i, novoCristal());
            } else if (ESPADA.equals(t) && !p.is(br.csmp.core.CsmpRegistro.ESPADA_DE_GELO.get())) {
                inv.setItem(i, novaEspada());
            }
            switch (t) {
                case CRISTAL -> {
                    if (temCristal) inv.setItem(i, ItemStack.EMPTY);
                    else temCristal = true;
                }
                case ESPADA -> {
                    if (!frio || temEspada) inv.setItem(i, ItemStack.EMPTY);
                    else temEspada = true;
                }
                case PACOTE -> { /* tratado abaixo */ }
                default -> { }
            }
        }
        if (!temCristal) colocar(jogador, SLOT_CRISTAL, novoCristal());
        if (frio && !temEspada) colocar(jogador, SLOT_ESPADA, novaEspada());

        // pacote: uma pilha só, sempre cheia
        ItemStack ja = ItemStack.EMPTY;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack p = inv.getItem(i);
            if (PACOTE.equals(tipo(p))) {
                if (ja.isEmpty()) {
                    ja = p;
                    if (p.getCount() < 64) p.setCount(64);
                } else {
                    inv.setItem(i, ItemStack.EMPTY);
                }
            }
        }
        if (ja.isEmpty()) colocar(jogador, SLOT_PACOTE, novoPacote());
    }

    /** Tira dele tudo o que é do Homem de Gelo e desfaz os efeitos. */
    private static void limpar(ServerPlayer jogador) {
        tirarMarcados(jogador);
        AttributeInstance vida = jogador.getAttribute(Attributes.MAX_HEALTH);
        if (vida != null && vida.hasModifier(MOD_CALOR)) vida.removeModifier(MOD_CALOR);
        jogador.removeEffect(MobEffects.HEALTH_BOOST);
    }

    private static void tirarMarcados(ServerPlayer jogador) {
        var inv = jogador.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (marcado(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
        }
        if (marcado(jogador.containerMenu.getCarried())) jogador.containerMenu.setCarried(ItemStack.EMPTY);
    }

    // ------------------------------------------------------------------ estado (frio / normal / calor)

    /** Está nevando em cima dele agora? */
    static boolean nevando(ServerPlayer jogador) {
        ServerLevel nivel = jogador.serverLevel();
        BlockPos pos = BlockPos.containing(jogador.getX(), jogador.getEyeY(), jogador.getZ());
        if (!nivel.canSeeSky(pos)) return false;
        if (nivel.isRaining() && nivel.getBiome(pos).value().getPrecipitationAt(pos) == Biome.Precipitation.SNOW) {
            return true;
        }
        return FrioDoClima.nevando(nivel, pos);
    }

    static boolean naNevasca(ServerPlayer jogador) {
        return ULTIMO.get(jogador.getUUID()) == Estado.NEVASCA;
    }

    /** Segundos fora do frio antes de perder a força e a espada (evita piscar na beirada de um bioma). */
    private static final int FOLGA = 3;
    private static final Map<UUID, Integer> FORA_DO_FRIO = new ConcurrentHashMap<>();

    private static Estado comFolga(ServerPlayer jogador, Estado novo) {
        UUID id = jogador.getUUID();
        Estado antes = ULTIMO.get(id);
        boolean eraFrio = antes == Estado.FRIO || antes == Estado.NEVASCA;
        if (eraFrio && novo != Estado.FRIO && novo != Estado.NEVASCA
                && FORA_DO_FRIO.merge(id, 1, Integer::sum) < FOLGA) {
            return antes;
        }
        FORA_DO_FRIO.remove(id);
        return novo;
    }

    /** Dano do sopro conforme onde ele está (a nevasca tem o dela). */
    static float danoDoSopro(ServerPlayer jogador) {
        return switch (ULTIMO.getOrDefault(jogador.getUUID(), Estado.NORMAL)) {
            case NEVASCA, FRIO -> DANO_CRISTAL_FRIO;
            case CALOR -> DANO_CRISTAL_CALOR;
            case NORMAL, SOL -> DANO_CRISTAL;
        };
    }

    /** O que ele sentiu em volta na última leitura (blocos quentes e frios, temperatura do ar). */
    private static final Map<UUID, Calor.Leitura> LEITURA = new ConcurrentHashMap<>();
    private static final Map<UUID, Double> AR = new ConcurrentHashMap<>();

    private static boolean biomaDeGelo(net.minecraft.core.Holder<Biome> bioma, BlockPos pos) {
        return bioma.value().coldEnoughToSnow(pos) || bioma.is(NEVE_C) || bioma.is(GELO_C);
    }

    /** Só o bioma conta (neve no chão ou gelo colocado em outro bioma, não). Nele os poderes têm a força toda. */
    static boolean noBiomaDeGelo(ServerPlayer jogador) {
        BlockPos pos = jogador.blockPosition();
        return biomaDeGelo(jogador.serverLevel().getBiome(pos), pos);
    }

    private static Estado estadoDe(ServerPlayer jogador) {
        ServerLevel nivel = jogador.serverLevel();
        BlockPos pos = jogador.blockPosition();
        var bioma = nivel.getBiome(pos);
        Calor.Leitura leitura = Calor.ler(nivel, jogador);
        double ar = FrioDoClima.temperatura(nivel, pos);
        LEITURA.put(jogador.getUUID(), leitura);
        AR.put(jogador.getUUID(), ar);
        if (nivel.dimensionType().ultraWarm()) return Estado.CALOR;
        boolean biomaDeGelo = biomaDeGelo(bioma, pos);
        boolean nevando = nevando(jogador);
        if (biomaDeGelo && nevando) return Estado.NEVASCA;
        // frio do bioma, da neve, do ar abaixo de zero ou de gelo e maquinas de frio em volta
        if (biomaDeGelo || nevando || FrioDoClima.neveNoChao(nivel, pos) || ar <= 0.0 || leitura.frio() >= 6) {
            return Estado.FRIO;
        }
        boolean solAberto = nivel.dimensionType().hasSkyLight() && nivel.isDay() && !nivel.isRainingAt(pos)
                && nivel.canSeeSky(BlockPos.containing(jogador.getX(), jogador.getEyeY(), jogador.getZ()));
        return solAberto ? Estado.SOL : Estado.NORMAL;
    }

    private static void efeito(ServerPlayer j, net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> e, int nivel) {
        j.addEffect(new MobEffectInstance(e, 60, nivel, true, false, true));
    }

    private static void aplicarEstado(ServerPlayer jogador, Estado estado) {
        AttributeInstance vida = jogador.getAttribute(Attributes.MAX_HEALTH);
        boolean temCalor = vida != null && vida.hasModifier(MOD_CALOR);
        switch (estado) {
            case NEVASCA -> {
                efeito(jogador, MobEffects.DAMAGE_BOOST, 2);
                efeito(jogador, MobEffects.MOVEMENT_SPEED, 1);
                efeito(jogador, MobEffects.DAMAGE_RESISTANCE, 1);
                efeito(jogador, MobEffects.REGENERATION, 1);
                efeito(jogador, MobEffects.HEALTH_BOOST, 2);
                if (temCalor) vida.removeModifier(MOD_CALOR);
            }
            case FRIO -> {
                efeito(jogador, MobEffects.DAMAGE_BOOST, 1);
                efeito(jogador, MobEffects.MOVEMENT_SPEED, 1);
                efeito(jogador, MobEffects.DAMAGE_RESISTANCE, 1);
                efeito(jogador, MobEffects.REGENERATION, 0);
                efeito(jogador, MobEffects.HEALTH_BOOST, 1);
                if (temCalor) vida.removeModifier(MOD_CALOR);
            }
            case NORMAL, SOL -> {
                if (temCalor) vida.removeModifier(MOD_CALOR);
            }
            case CALOR -> {
                efeito(jogador, MobEffects.WEAKNESS, 0);
                efeito(jogador, MobEffects.MOVEMENT_SLOWDOWN, 0);
                if (vida != null && !temCalor) {
                    vida.addTransientModifier(new AttributeModifier(MOD_CALOR, -6.0, AttributeModifier.Operation.ADD_VALUE));
                }
            }
        }
        Estado antes = ULTIMO.put(jogador.getUUID(), estado);
        // sol e sombra trocam o tempo todo: entre eles não há aviso
        if (antes != estado && !(antes != null && semAviso(antes) && semAviso(estado))) {
            String aviso = switch (estado) {
                case NEVASCA -> "A nevasca desperta todo o seu poder!";
                case FRIO -> "O frio te fortalece.";
                case CALOR -> "O calor te enfraquece.";
                case NORMAL, SOL -> "Você volta ao normal.";
            };
            ChatFormatting cor = estado == Estado.FRIO || estado == Estado.NEVASCA ? ChatFormatting.AQUA
                    : estado == Estado.CALOR ? ChatFormatting.GOLD : ChatFormatting.GRAY;
            jogador.displayClientMessage(Component.literal(aviso).withStyle(cor), true);
        }
    }

    private static boolean semAviso(Estado estado) {
        return estado == Estado.NORMAL || estado == Estado.SOL;
    }

    // ------------------------------------------------------------------ a cada tick

    @SubscribeEvent
    public static void aoTick(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador)) return;
        int t = jogador.tickCount;
        if (!ehHomemDeGelo(jogador)) {
            // quem não é: nenhum item dele pode ficar no inventário (ex.: depois de /remover com o jogador offline)
            if (t % 40 == 7) {
                var inv = jogador.getInventory();
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    if (marcado(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
                }
                AttributeInstance vida = jogador.getAttribute(Attributes.MAX_HEALTH);
                if (vida != null && vida.hasModifier(MOD_CALOR)) vida.removeModifier(MOD_CALOR);
            }
            return;
        }
        // imune ao congelamento (neve em pó, etc.)
        if (jogador.getTicksFrozen() > 0) jogador.setTicksFrozen(0);

        // os itens dele não ficam em baú nenhum
        if (jogador.containerMenu != jogador.inventoryMenu) {
            for (var slot : jogador.containerMenu.slots) {
                if (slot.container != jogador.getInventory() && marcado(slot.getItem())) slot.set(ItemStack.EMPTY);
            }
        }

        if (t % 2 == 0) andarNaAgua(jogador);
        if (t % 20 == 3) {
            Estado estado = comFolga(jogador, estadoDe(jogador));
            garantirItens(jogador, estado);
            aplicarEstado(jogador, estado);
            Calor.aplicar(jogador, LEITURA.getOrDefault(jogador.getUUID(), new Calor.Leitura(0, 0, 0, 0)),
                    estado == Estado.SOL, estado == Estado.CALOR, AR.getOrDefault(jogador.getUUID(), Double.NaN));
            aura(jogador, estado);
        }
        if (t % 6 == 0) particulas(jogador);
    }

    /** Como o Passos Gelados: a água sob os pés vira gelo que derrete depois de uns segundos. */
    private static void andarNaAgua(ServerPlayer jogador) {
        if (!jogador.onGround() || jogador.isShiftKeyDown()) return;
        ServerLevel nivel = jogador.serverLevel();
        BlockState gelo = Blocks.FROSTED_ICE.defaultBlockState();
        BlockPos base = jogador.blockPosition();
        int r = 3;
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-r, -1, -r), base.offset(r, -1, r))) {
            if (!p.closerToCenterThan(jogador.position(), r)) continue;
            if (!nivel.getBlockState(p.above()).isAir()) continue;
            BlockState atual = nivel.getBlockState(p);
            if (atual.getBlock() == Blocks.WATER && atual.getFluidState().isSource()
                    && gelo.canSurvive(nivel, p) && nivel.isUnobstructed(gelo, p, CollisionContext.empty())) {
                BlockPos fixo = p.immutable();
                nivel.setBlockAndUpdate(fixo, gelo);
                nivel.scheduleTick(fixo, Blocks.FROSTED_ICE, Mth.nextInt(jogador.getRandom(), 60, 120));
            }
        }
    }

    /** Monstros por perto sentem o frio: lentidão (e mais forte, e mais longe, nos biomas frios). */
    private static void aura(ServerPlayer jogador, Estado estado) {
        double raio = estado == Estado.NEVASCA ? 11.0 : estado == Estado.FRIO ? 8.0 : estado == Estado.CALOR ? 3.0 : 5.0;
        int nivel = estado == Estado.NEVASCA ? 2 : estado == Estado.FRIO ? 1 : 0;
        AABB caixa = jogador.getBoundingBox().inflate(raio);
        for (Monster m : jogador.serverLevel().getEntitiesOfClass(Monster.class, caixa)) {
            m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, nivel, true, false));
            m.setTicksFrozen(Math.min(m.getTicksRequiredToFreeze(), m.getTicksFrozen() + 25));
        }
    }

    /** Sem partículas no frio; só no calor ele pinga. */
    private static void particulas(ServerPlayer jogador) {
        if (ULTIMO.get(jogador.getUUID()) != Estado.CALOR) return;
        jogador.serverLevel().sendParticles(ParticleTypes.DRIPPING_WATER,
                jogador.getX(), jogador.getY() + 1.6, jogador.getZ(), 2, 0.3, 0.3, 0.3, 0.0);
    }

    // ------------------------------------------------------------------ itens: sem soltar, sem pegar, sem usar

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoSoltar(ItemTossEvent evento) {
        if (marcado(evento.getEntity().getItem())) {
            evento.setCanceled(true); // o NeoForge devolve a pilha ao inventário
        }
    }

    /** Ao morrer, nada dele cai; ele recebe tudo de novo ao renascer. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoMorrer(LivingDropsEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer) {
            evento.getDrops().removeIf(e -> marcado(e.getItem()));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoPegar(ItemEntityPickupEvent.Pre evento) {
        ItemStack pilha = evento.getItemEntity().getItem();
        if ((marcado(pilha) || ehCristalDoMowzie(pilha)) && !ehHomemDeGelo(evento.getPlayer())) {
            evento.setCanPickup(TriState.FALSE);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoComecarAUsar(LivingEntityUseItemEvent.Start evento) {
        // no cliente ninguem sabe quem e o Homem de Gelo: barrar la cortava a animacao dele
        if (evento.getEntity() instanceof ServerPlayer p && ehCristalDoMowzie(evento.getItem()) && !ehHomemDeGelo(p)) {
            evento.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aoClicar(PlayerInteractEvent.RightClickItem evento) {
        ItemStack pilha = evento.getItemStack();
        if (!evento.getEntity().level().isClientSide
                && (marcado(pilha) || ehCristalDoMowzie(pilha)) && !ehHomemDeGelo(evento.getEntity())) {
            evento.setCanceled(true);
        }
    }

    // ------------------------------------------------------------------ vida do jogador

    @SubscribeEvent
    public static void aoClonar(PlayerEvent.Clone evento) {
        if (evento.getOriginal().getPersistentData().getBoolean(MARCA)) {
            evento.getEntity().getPersistentData().putBoolean(MARCA, true);
            GeloNoCorpo.copiar(evento.getOriginal(), evento.getEntity());
        }
    }

    @SubscribeEvent
    public static void aoRenascer(PlayerEvent.PlayerRespawnEvent evento) {
        if (evento.getEntity() instanceof ServerPlayer jogador && ehHomemDeGelo(jogador)) {
            ULTIMO.remove(jogador.getUUID());
            garantirItens(jogador, estadoDe(jogador));
        }
    }

    @SubscribeEvent
    public static void aoSair(PlayerEvent.PlayerLoggedOutEvent evento) {
        ULTIMO.remove(evento.getEntity().getUUID());
        LEITURA.remove(evento.getEntity().getUUID());
        AR.remove(evento.getEntity().getUUID());
        Calor.esquecer(evento.getEntity().getUUID());
    }

    // ------------------------------------------------------------------ dano

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void aoReceberDano(LivingIncomingDamageEvent evento) {
        LivingEntity alvo = evento.getEntity();
        var fonte = evento.getSource();

        // 1) o Homem de Gelo apanhando
        if (alvo instanceof ServerPlayer gelo && ehHomemDeGelo(gelo)) {
            if (fonte.is(DamageTypes.FREEZE)) {
                evento.setCanceled(true);
            } else if (fonte.is(DamageTypeTags.IS_FIRE)) {
                Estado e = ULTIMO.getOrDefault(gelo.getUUID(), Estado.NORMAL);
                evento.setAmount(evento.getAmount() * (e == Estado.CALOR ? 2.0F : 1.5F) * GeloNoCorpo.fraquezaAoFogo(gelo));
            }
            return;
        }

        // 2) golpe de quem é Homem de Gelo: congela o alvo (a espada congela mais)
        if (fonte.getEntity() instanceof ServerPlayer atacante && ehHomemDeGelo(atacante) && alvo != atacante
                && !fonte.is(DamageTypes.FREEZE)) {
            boolean espada = ESPADA.equals(tipo(atacante.getItemBySlot(EquipmentSlot.MAINHAND)));
            if (espada && ULTIMO.get(atacante.getUUID()) == Estado.NEVASCA) evento.setAmount(evento.getAmount() + 3.0F);
            evento.setAmount(evento.getAmount() * GeloNoCorpo.forca(atacante));
            GeloNoCorpo.usar(atacante, espada ? GeloNoCorpo.POR_ESPADA : GeloNoCorpo.POR_GOLPE);
            if (noBiomaDeGelo(atacante)) {   // no bioma de gelo o golpe congela com tudo
                alvo.setTicksFrozen(alvo.getTicksFrozen() + (espada ? 140 : 70));
                alvo.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, espada ? 100 : 60, espada ? 2 : 1));
                return;
            }
            // para antes do frio cheio: o golpe esfria e atrasa, mas sozinho nao da dano de congelamento
            int teto = alvo.getTicksRequiredToFreeze() - 1;
            if (alvo.getTicksFrozen() < teto) alvo.setTicksFrozen(Math.min(teto, alvo.getTicksFrozen() + (espada ? 60 : 30)));
            alvo.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, espada ? 60 : 40, espada ? 1 : 0));
            return;
        }
    }
}
