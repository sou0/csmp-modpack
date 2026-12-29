package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * O que cada nivel de Arauto ganha e perde (os niveis somam: o 4 tem tudo dos anteriores). "Puro" e quem nao e Arauto.
 * <ul>
 *   <li>1, O Despertar: ve no escuro; os passos (e tudo que ele faz) nao chegam aos sensores de sculk nem aos Wardens.
 *       Leva +25% de dano de Puros e se queima na Luz da Pureza.</li>
 *   <li>2, O Toque: mao vazia bate forte e rouba vida e fome; quebra pedra mais rapido.</li>
 *   <li>3, A Corrupcao: ecolocalizacao (no cliente), regenera em cima de sculk. Comida comum so mata metade da fome (a
 *       experiencia tambem alimenta); viaja ate um farol de sculk da staff ({@link FarolSculk}); aldeoes fogem e nao negociam, golens atacam. Um som grave denuncia a posicao a cada 25 a 45 s.</li>
 *   <li>4, O Receptaculo: grito sonico (tecla, atravessa armadura e escudo), arena de sculk ({@link ArenaSculk}) e Resistencia II. Os Puros veem a aura
 *       (no cliente). A insanidade o fortalece e a voz dele fica demoniaca ({@link br.csmp.core.voz.VozDeNivel}).</li>
 * </ul>
 */
@EventBusSubscriber(modid = CsmpMod.ID)
public final class ArautoPoderes {
    /** Dano do soco do nivel 2 em diante (o soco normal e 1). */
    private static final float SOCO = 7.0F;
    private static final float ROUBO_DE_VIDA = 0.25F;
    private static final float MINERAR_PEDRA = 1.6F;
    private static final float DANO_DOS_PUROS = 1.25F;
    private static final int GRITO_RECARGA = 20 * 12;
    /** O som que denuncia a posicao do Arauto toca a cada 25 a 45 segundos (500 a 900 ticks). */
    private static final int SOM_MINIMO = 20 * 25;
    private static final int SOM_SORTEIO = 20 * 20;
    private static final int GRITO_CARGA = 14;
    private static final float GRITO_DANO = 10.0F;
    private static final double GRITO_ALCANCE = 16.0D;

    private static final Map<UUID, Long> RECARGA = new HashMap<>();
    private static final Map<UUID, Long> CARREGANDO = new HashMap<>();
    private static final Map<UUID, Long> PROXIMO_SOM = new HashMap<>();

    /** Feixes da Luz da Pureza ativos agora (o teleporte da Pureza avisa aqui). */
    private static final List<Luz> LUZES = new ArrayList<>();

    private record Luz(ResourceKey<Level> mundo, double x, double y, double z, double raio, long ate) {}

    private ArautoPoderes() {}

    public static MobEffectInstance oculto(net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> efeito, int ticks, int forca) {
        return new MobEffectInstance(efeito, ticks, forca, true, false, false);
    }

    /** Tira os efeitos que o nivel novo nao tem mais. */
    static void tirarEfeitos(ServerPlayer jogador, int nivel) {
        if (nivel < 1) {
            tirarSeOculto(jogador, MobEffects.NIGHT_VISION);
        }
        if (nivel < 4) {
            tirarSeOculto(jogador, MobEffects.DAMAGE_RESISTANCE);
        }
    }

    public static void tirarSeOculto(ServerPlayer jogador, net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> efeito) {
        MobEffectInstance e = jogador.getEffect(efeito);
        if (e != null && e.isAmbient() && !e.isVisible()) {
            jogador.removeEffect(efeito);
        }
    }

    // ------------------------------------------------------------------ todo segundo

    @SubscribeEvent
    public static void aoTick(PlayerTickEvent.Post evento) {
        if (!(evento.getEntity() instanceof ServerPlayer jogador) || !jogador.isAlive()) {
            return;
        }
        int nivel = Arauto.nivel(jogador);
        if (nivel == 0) {
            return;
        }
        Long carga = CARREGANDO.get(jogador.getUUID());
        if (carga != null && jogador.level().getGameTime() >= carga) {
            CARREGANDO.remove(jogador.getUUID());
            soltarGrito(jogador);
        }
        if (jogador.tickCount % 20 != 0) {
            return;
        }
        if (nivel >= FarolSculk.NIVEL) {
            long agora = jogador.server.overworld().getGameTime();
            var dados = jogador.getPersistentData();
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(jogador, new ArautoPayloads.Recargas(
                    falta(RECARGA.getOrDefault(jogador.getUUID(), 0L), jogador.level().getGameTime()),
                    falta(dados.getLong(FarolSculk.CHAVE), agora), falta(dados.getLong(ArenaSculk.CHAVE), agora),
                    FarolSculk.escolhido(jogador)));
        }
        ServerLevel mundo = jogador.serverLevel();
        // 1: ve no escuro (e a escuridao do Warden nao pega)
        MobEffectInstance visao = jogador.getEffect(MobEffects.NIGHT_VISION);
        if (visao == null || visao.getDuration() < 260) {
            jogador.addEffect(oculto(MobEffects.NIGHT_VISION, 400, 0));
        }
        if (jogador.hasEffect(MobEffects.DARKNESS)) {
            jogador.removeEffect(MobEffects.DARKNESS);
        }
        queimarNaLuz(jogador);
        // 3: regenera em cima de sculk
        if (nivel >= 3 && sobreSculk(jogador)) {
            jogador.addEffect(oculto(MobEffects.REGENERATION, 50, 0));
        }
        if (nivel >= 3) {
            assustarAldeoes(jogador);
        }
        // 4: resistencia alta
        if (nivel >= 4) {
            jogador.addEffect(oculto(MobEffects.DAMAGE_RESISTANCE, 60, 1));
            forcaDaInsanidade(jogador);
        }
        // 3 em diante: o som grave que denuncia a posicao, a cada 25 a 45 segundos
        if (nivel >= 3) {
            long agora = mundo.getGameTime();
            long proximo = PROXIMO_SOM.computeIfAbsent(jogador.getUUID(), k -> agora + SOM_MINIMO + mundo.random.nextInt(SOM_SORTEIO));
            if (agora >= proximo) {
                PROXIMO_SOM.put(jogador.getUUID(), agora + SOM_MINIMO + mundo.random.nextInt(SOM_SORTEIO));
                mundo.playSound(null, jogador.getX(), jogador.getY(), jogador.getZ(), SoundEvents.WARDEN_HEARTBEAT,
                        SoundSource.PLAYERS, 3.0F, 0.5F);
                mundo.playSound(null, jogador.getX(), jogador.getY(), jogador.getZ(), SoundEvents.WARDEN_AMBIENT,
                        SoundSource.PLAYERS, 3.0F, 0.45F);
            }
        }
    }

    /**
     * 4: a insanidade vira forca (tabela do lider, 28/12). 25: Velocidade I. 50: Velocidade II e Pressa I. 75: Velocidade II,
     * Pressa II e Forca I. 100: Velocidade I, Resistencia I e Forca I (a Resistencia II do nivel 4 ja cobre a dele).
     */
    private static void forcaDaInsanidade(ServerPlayer jogador) {
        int faixa = br.csmp.core.sanidade.ServerSanidade.faixa(br.csmp.core.sanidade.Sanidade.efetiva(jogador));
        if (faixa >= 1) {
            jogador.addEffect(oculto(MobEffects.MOVEMENT_SPEED, 50, faixa == 2 || faixa == 3 ? 1 : 0));
        }
        if (faixa == 2 || faixa == 3) {
            jogador.addEffect(oculto(MobEffects.DIG_SPEED, 50, faixa - 2));
        }
        if (faixa >= 3) {
            jogador.addEffect(oculto(MobEffects.DAMAGE_BOOST, 50, 0));
        }
    }

    private static boolean sobreSculk(ServerPlayer jogador) {
        BlockPos pe = jogador.getOnPos();
        for (BlockPos p : new BlockPos[] {pe, pe.above()}) {
            BlockState b = jogador.level().getBlockState(p);
            String id = BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath();
            if (id.contains("sculk")) {
                return true;
            }
        }
        return false;
    }

    /** Aldeoes perto de um Arauto 3+ entram em panico (como se tivessem apanhado dele). */
    private static void assustarAldeoes(ServerPlayer jogador) {
        DamageSource susto = jogador.damageSources().playerAttack(jogador);
        for (Villager aldeao : jogador.level().getEntitiesOfClass(Villager.class, jogador.getBoundingBox().inflate(8.0D))) {
            aldeao.getBrain().setMemoryWithExpiry(MemoryModuleType.HURT_BY, susto, 100L);
            aldeao.getBrain().setMemoryWithExpiry(MemoryModuleType.HURT_BY_ENTITY, jogador, 100L);
        }
    }

    // ------------------------------------------------------------------ Luz da Pureza

    /** Uma luz da Pureza acesa em (x, y, z) por {@code ticks}: Arautos dentro do raio se queimam. */
    public static void luz(ServerLevel mundo, double x, double y, double z, double raio, int ticks) {
        LUZES.add(new Luz(mundo.dimension(), x, y, z, raio, mundo.getGameTime() + ticks));
    }

    private static void queimarNaLuz(ServerPlayer jogador) {
        long agora = jogador.level().getGameTime();
        for (Iterator<Luz> it = LUZES.iterator(); it.hasNext(); ) {
            Luz l = it.next();
            if (l.ate < agora) {
                it.remove();
                continue;
            }
            if (l.mundo != jogador.level().dimension()) {
                continue;
            }
            double dx = jogador.getX() - l.x;
            double dz = jogador.getZ() - l.z;
            if (dx * dx + dz * dz <= l.raio * l.raio && jogador.getY() > l.y - 3.0D) {
                jogador.hurt(jogador.damageSources().inFire(), 3.0F * Progresso.danoDaLuz(jogador.server));
                jogador.serverLevel().sendParticles(ParticleTypes.END_ROD, jogador.getX(), jogador.getY() + 1.0D,
                        jogador.getZ(), 6, 0.3D, 0.6D, 0.3D, 0.02D);
                jogador.displayClientMessage(Component.literal("A luz queima.")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC), true);
            }
        }
    }

    // ------------------------------------------------------------------ dano

    @SubscribeEvent
    public static void aoLevarDano(LivingIncomingDamageEvent evento) {
        LivingEntity alvo = evento.getEntity();
        Entity autor = evento.getSource().getEntity();
        // 1: Puros batem 25% mais forte no Arauto
        if (alvo instanceof Player p && Arauto.eh(p) && autor instanceof Player puro && !Arauto.eh(puro)) {
            evento.setAmount(evento.getAmount() * DANO_DOS_PUROS);
        }
        // 2: soco do Arauto
        if (autor instanceof ServerPlayer arauto && Arauto.nivel(arauto) >= 2 && evento.getSource().getDirectEntity() == arauto
                && arauto.getMainHandItem().isEmpty() && !evento.getSource().is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)) {
            float dano = Math.max(evento.getAmount(), SOCO);
            evento.setAmount(dano);
            arauto.heal(dano * ROUBO_DE_VIDA);
            arauto.getFoodData().eat(1, 0.3F);
            if (alvo instanceof Player vitima) {
                vitima.causeFoodExhaustion(4.0F);
            }
            arauto.serverLevel().sendParticles(ParticleTypes.SCULK_CHARGE_POP, alvo.getX(), alvo.getY(0.6D), alvo.getZ(),
                    8, 0.25D, 0.3D, 0.25D, 0.02D);
        }
    }

    /** 2: pedra quebra mais rapido. */
    @SubscribeEvent
    public static void velocidade(PlayerEvent.BreakSpeed evento) {
        if (Arauto.nivel(evento.getEntity()) >= 2) {
            BlockState b = evento.getState();
            if (b.is(BlockTags.BASE_STONE_OVERWORLD) || b.is(BlockTags.BASE_STONE_NETHER) || b.is(Tags.Blocks.STONES)
                    || b.is(Tags.Blocks.COBBLESTONES) || b.is(BlockTags.STONE_ORE_REPLACEABLES)
                    || b.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)) {
                evento.setNewSpeed(evento.getNewSpeed() * MINERAR_PEDRA);
            }
        }
    }

    // ------------------------------------------------------------------ silencio

    /** 1: nada que o Arauto faz chega aos sensores de sculk, aos gritadores nem aos Wardens. */
    @SubscribeEvent
    public static void silencio(VanillaGameEvent evento) {
        if (evento.getCause() instanceof Player p && Arauto.eh(p)) {
            evento.setCanceled(true);
        }
    }

    // ------------------------------------------------------------------ comida

    /** 3: a comida comum mata so metade da fome (chamado pelo ArautoComidaMixin). */
    public static net.minecraft.world.food.FoodProperties comida(Player p, net.minecraft.world.food.FoodProperties inteira) {
        if (Arauto.nivel(p) < 3 || inteira.nutrition() <= 0) {
            return inteira;
        }
        return new net.minecraft.world.food.FoodProperties(Math.max(1, inteira.nutrition() / 2), inteira.saturation() / 2.0F,
                inteira.canAlwaysEat(), inteira.eatSeconds(), inteira.usingConvertsTo(), inteira.effects());
    }

    /** 3: a experiencia vira alimento. */
    @SubscribeEvent
    public static void absorver(PlayerXpEvent.PickupXp evento) {
        Player p = evento.getEntity();
        if (Arauto.nivel(p) >= 3) {
            int valor = evento.getOrb().getValue();
            p.getFoodData().eat(Math.max(1, (valor + 1) / 2), 0.4F);
        }
    }

    // ------------------------------------------------------------------ aldeoes e golens

    @SubscribeEvent
    public static void golens(EntityJoinLevelEvent evento) {
        if (evento.getLevel().isClientSide()) {
            return;
        }
        if (evento.getEntity() instanceof IronGolem golem) {
            golem.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(golem, Player.class, 10, true, false,
                    p -> p instanceof Player j && Arauto.nivel(j) >= 3 && !j.isCreative() && !j.isSpectator()));
        } else if (evento.getEntity() instanceof SnowGolem golem) {
            golem.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(golem, Player.class, 10, true, false,
                    p -> p instanceof Player j && Arauto.nivel(j) >= 3 && !j.isCreative() && !j.isSpectator()));
        }
    }

    /** 3: aldeao nao negocia com Arauto. */
    @SubscribeEvent
    public static void negociar(PlayerInteractEvent.EntityInteract evento) {
        if (evento.getTarget() instanceof Villager aldeao && Arauto.nivel(evento.getEntity()) >= 3) {
            evento.setCanceled(true);
            if (!evento.getLevel().isClientSide()) {
                aldeao.setUnhappyCounter(40);
                aldeao.playSound(SoundEvents.VILLAGER_NO, 1.0F, 0.8F);
            }
        }
    }

    // ------------------------------------------------------------------ grito sonico (4)

    /** A tecla do grito chegou do cliente. */
    static void grito(ServerPlayer jogador) {
        if (Arauto.nivel(jogador) < 4 || !jogador.isAlive() || jogador.isSpectator() || Juizo.caido(jogador)) {
            return;
        }
        long agora = jogador.level().getGameTime();
        if (CARREGANDO.containsKey(jogador.getUUID())) {
            return;
        }
        long pronto = RECARGA.getOrDefault(jogador.getUUID(), 0L);
        if (agora < pronto) {
            jogador.displayClientMessage(Component.literal("O grito ainda se forma.")
                    .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC), true);
            return;
        }
        RECARGA.put(jogador.getUUID(), agora + Progresso.recargaDoGrito(jogador.server, GRITO_RECARGA));
        CARREGANDO.put(jogador.getUUID(), agora + GRITO_CARGA);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingEntityAndSelf(jogador,
                new ArautoPayloads.Gesto(jogador.getId(), 1));
        jogador.serverLevel().playSound(null, jogador.getX(), jogador.getY(), jogador.getZ(), SoundEvents.WARDEN_SONIC_CHARGE,
                SoundSource.PLAYERS, 2.0F, 1.1F);
    }

    private static int falta(long quando, long agora) {
        return (int) Math.max(0L, quando - agora);
    }

    private static void soltarGrito(ServerPlayer jogador) {
        ServerLevel mundo = jogador.serverLevel();
        Vec3 olho = jogador.getEyePosition();
        Vec3 dir = jogador.getLookAngle();
        mundo.playSound(null, jogador.getX(), jogador.getY(), jogador.getZ(), SoundEvents.WARDEN_SONIC_BOOM,
                SoundSource.PLAYERS, 3.0F, 1.0F);
        for (double d = 1.0D; d <= GRITO_ALCANCE; d += 1.0D) {
            Vec3 p = olho.add(dir.scale(d));
            mundo.sendParticles(ParticleTypes.SONIC_BOOM, p.x, p.y, p.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
        AABB area = jogador.getBoundingBox().expandTowards(dir.scale(GRITO_ALCANCE)).inflate(1.5D);
        Vec3 fim = olho.add(dir.scale(GRITO_ALCANCE));
        for (LivingEntity alvo : mundo.getEntitiesOfClass(LivingEntity.class, area, e -> e != jogador && e.isAlive())) {
            AABB caixa = alvo.getBoundingBox().inflate(1.0D);
            if (caixa.contains(olho) || caixa.clip(olho, fim).isPresent()) {
                if (alvo.hurt(mundo.damageSources().sonicBoom(jogador), GRITO_DANO)) {
                    double resiste = alvo.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
                    double v = 2.0D * (1.0D - resiste);
                    alvo.push(dir.x * v, dir.y * 0.5D * v + 0.2D, dir.z * v);
                    alvo.hurtMarked = true;
                }
            }
        }
    }

    // ------------------------------------------------------------------ o Coracao de Warden

    // O coracao do Warden agora e o do Deeper and Darker (heart_of_the_deep), que o proprio mod ja solta do Warden.

    @SubscribeEvent
    public static void limpar(ServerTickEvent.Post evento) {
        if (evento.getServer().getTickCount() % 6000 == 0) {
            long agora = evento.getServer().overworld().getGameTime();
            RECARGA.values().removeIf(t -> t < agora);
        }
    }
}
