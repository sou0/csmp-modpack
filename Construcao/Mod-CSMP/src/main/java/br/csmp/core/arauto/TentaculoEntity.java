package br.csmp.core.arauto;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Um tentaculo de sculk (modelo do lider) que rompe o chao: durante o cerco, quando mexem numa mancha
 * de sculk e, com muito caos, sozinho perto dos Puros. O chao treme (aviso de 1 segundo), ele emerge apagado e fica
 * procurando. Se um Puro chega perto, ou faz barulho ao alcance dele, ele acende, foca nessa pessoa e golpeia sem parar
 * enquanto a sente. Sem perceber ninguem por um minuto, afunda de novo, como o Warden.
 * Nao e salvo no mundo.
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = br.csmp.core.CsmpMod.ID)
public class TentaculoEntity extends Entity {
    // estados, na ordem em que acontecem; as duracoes (em ticks) sao as das animacoes do lider
    static final int TREME = 0, EMERGE = 1, PROCURA = 2, ACORDA = 3, ATACA = 4, ACERTO = 5, ERRO = 6, VIGIA = 7, RECUA = 8,
            AGARRA = 9, ESMAGA = 10;
    private static final int[] DURACAO = {20, 32, 0, 28, 13, 20, 14, 0, 12, Laco.ERGUE, 0};
    /** Esmagando: um aperto a cada tantos ticks, com este dano (armadura nao segura), ate matar (ou derrubar, com o mod de reviver). */
    static final int APERTO = 16;
    private static final float DANO_DO_APERTO = 4.0F;
    /** Teto de seguranca: solta depois disto (quem tem totem ou se cura muito). */
    private static final int SEGURA_ATE = 20 * 30;
    /** Aguenta tanto dano (pedido do lider, 31/12), e larga quem segura depois deste tanto. */
    private static final float VIDA_DELE = 250.0F, DANO_QUE_SOLTA = 25.0F;
    /** Quem acabou de ser solto nao e enrolado de novo por este tempo. */
    private static final int FOLGA = 20 * 6;
    /** E nem leva outro golpe dele por este. */
    private static final int RESPIRO = 50;
    private static final byte DOEU = 60;
    /** O golpe bate no chao neste tick da animacao de ataque. */
    private static final int GOLPE = 8;
    /** Percebe quem chega a esta distancia, mesmo agachado e em silencio. */
    static final double SENTE = 4.0D;
    /** Ouve passos, blocos, portas e o resto que o Warden ouve, ate esta distancia (agachado nao faz barulho). */
    static final double OUVE = 14.0D;
    /** Sem perceber ninguem por este tempo, vai embora (o mesmo minuto do Warden). */
    private static final int CALMA = 20 * 60;
    /** Focado, esquece a pessoa se nao a percebe por este tempo e volta a procurar. */
    private static final int ESQUECE = 20 * 8;
    /** Teto de seguranca: nenhum fica mais que isto. */
    private static final int VIDA = 20 * 60 * 5;
    /** No maximo tantos de pe a volta da mesma pessoa. */
    static final int LIMITE = 3;
    /** O golpe pega quem esta na faixa a frente do tentaculo, de PERTO a LONGE blocos, com esta meia largura. */
    static final double PERTO = 0.5D, LONGE = 7.0D, LARGURA = 1.6D;

    private static final java.util.Set<TentaculoEntity> VIVOS = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private static final net.minecraft.network.syncher.EntityDataAccessor<Byte> ESTADO =
            net.minecraft.network.syncher.SynchedEntityData.defineId(TentaculoEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.BYTE);

    /** Agarrou debaixo de um teto baixo: esmaga perto do chao. */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> BAIXO =
            net.minecraft.network.syncher.SynchedEntityData.defineId(TentaculoEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);

    /** Ticks desde a ultima troca de estado (nos dois lados). */
    int tempo;
    private java.util.UUID alvo;
    private int semPerceber;
    private int semVerAlvo;
    private float vida = VIDA_DELE, feridoSegurando;
    private java.util.UUID solto;
    private int soltoEm;
    private boolean avisouSemDano;
    /** No cliente: ticks que ainda pisca de dor. */
    int dor;
    /** No cliente: a pose desenhada, para uma animacao emendar na outra sem salto. */
    float[] poseAgora, poseAntes;

    public TentaculoEntity(EntityType<? extends TentaculoEntity> tipo, Level mundo) {
        super(tipo, mundo);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder b) {
        b.define(ESTADO, (byte) TREME);
        b.define(BAIXO, false);
    }

    int estado() {
        return this.entityData.get(ESTADO);
    }

    private void mudar(int estado) {
        this.entityData.set(ESTADO, (byte) estado);
        this.tempo = 0;
    }

    /** Aceso: percebeu alguem. */
    boolean aceso() {
        int e = estado();
        return e >= ACORDA && e <= VIGIA || segurando();
    }

    boolean segurando() {
        int e = estado();
        return e == AGARRA || e == ESMAGA;
    }

    boolean baixo() {
        return this.entityData.get(BAIXO);
    }

    // ------------------------------------------------------------------ agarrar e esmagar

    /** Onde a pessoa estava quando foi pega: ela vai dali para o meio do laco enquanto ele fecha. */
    private Vec3 pegaEm;

    /** Os pes de quem esta no laco neste instante. */
    private Vec3 noLaco(boolean esmagando, int tempo, boolean baixo) {
        Vec3 m = Laco.meio(Laco.angulos(esmagando, tempo, baixo));
        float giro = (float) Math.toRadians(getYRot());
        double c = net.minecraft.util.Mth.cos(giro), s = net.minecraft.util.Mth.sin(giro);
        // a cintura fica na altura do laco
        return new Vec3(getX() + m.x * c - m.z * s, Math.max(getY(), getY() + m.y - 0.95D), getZ() + m.x * s + m.z * c);
    }

    private static boolean cabe(ServerLevel sm, ServerPlayer p, Vec3 pes) {
        return sm.noCollision(p, p.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(pes));
    }

    /** Enrola em {@code p}; falso se nao ha espaco nem rente ao chao. */
    private boolean agarrar(ServerLevel sm, ServerPlayer p) {
        boolean baixo = !cabe(sm, p, noLaco(true, 0, false));
        if (baixo && !cabe(sm, p, noLaco(true, 0, true))) {
            return false;
        }
        p.stopRiding();
        if (!p.startRiding(this, true)) {
            return false;
        }
        this.feridoSegurando = 0.0F;
        this.entityData.set(BAIXO, baixo);
        sm.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.HOSTILE, 2.0F, 0.5F);
        sm.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.HOSTILE, 2.0F, 0.5F);
        mudar(AGARRA);
        return true;
    }

    private void apertar(ServerLevel sm, Entity preso) {
        machucar(sm, (LivingEntity) preso, DANO_DO_APERTO);
        sm.playSound(null, preso.getX(), preso.getY(), preso.getZ(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.HOSTILE, 1.6F, 0.5F);
        sm.playSound(null, preso.getX(), preso.getY(), preso.getZ(), SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 1.0F, 0.5F);
        sm.sendParticles(ParticleTypes.SCULK_CHARGE_POP, preso.getX(), preso.getY() + 0.9D, preso.getZ(), 10, 0.4D, 0.3D, 0.4D, 0.03D);
    }

    /**
     * Fere de verdade: o dano de magia passa pela armadura. Se alguma regra do servidor o barra, tenta os outros tipos, e
     * o log diz quem nao pode ser ferido.
     */
    private void machucar(ServerLevel sm, LivingEntity e, float dano) {
        float antes = e.getHealth() + e.getAbsorptionAmount();
        for (DamageSource fonte : new DamageSource[] {sm.damageSources().source(net.minecraft.world.damagesource.DamageTypes.MAGIC, this),
                sm.damageSources().cramming(), sm.damageSources().generic()}) {
            e.invulnerableTime = 0;
            if (e.hurt(fonte, dano) || !e.isAlive() || e.getHealth() + e.getAbsorptionAmount() < antes) {
                return;
            }
        }
        if (!this.avisouSemDano) {
            this.avisouSemDano = true;
            Arauto.LOG.warn("Tentáculo de sculk: algo no servidor barrou o dano em {} (invulnerável: {}, dimensão {})",
                    e.getName().getString(), e.isInvulnerable(), sm.dimension().location());
        }
    }

    @Override
    protected void addPassenger(Entity quem) {
        this.pegaEm = quem.position();
        super.addPassenger(quem);
    }

    @Override
    protected void positionRider(Entity quem, Entity.MoveFunction mover) {
        boolean esmagando = estado() == ESMAGA;
        Vec3 v = noLaco(esmagando, this.tempo, baixo());
        if (!esmagando && this.pegaEm != null && this.tempo < Laco.FECHA) {
            v = this.pegaEm.lerp(v, Laco.suave(this.tempo / (float) Laco.FECHA));
        }
        mover.accept(quem, v.x, v.y, v.z);
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    /** Solta onde a pessoa esta, e nao em cima do tentaculo. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity quem) {
        return quem.position();
    }

    /** Agachar nao solta do laco. */
    @net.neoforged.bus.api.SubscribeEvent
    public static void aoDescer(net.neoforged.neoforge.event.entity.EntityMountEvent evento) {
        if (evento.isDismounting() && evento.getEntityBeingMounted() instanceof TentaculoEntity t && !t.isRemoved() && t.segurando()
                && !t.level().isClientSide() && evento.getEntityMounting() instanceof ServerPlayer p && p.isShiftKeyDown() && serve(p)) {
            evento.setCanceled(true);
        }
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void aoBater(net.neoforged.neoforge.event.entity.player.AttackEntityEvent evento) {
        if (evento.getEntity().getVehicle() instanceof TentaculoEntity) {
            evento.setCanceled(true);
        }
    }

    /** Preso no laco nao usa nada nem bate. */
    @net.neoforged.bus.api.SubscribeEvent
    public static void aoUsar(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem evento) {
        if (evento.getEntity().getVehicle() instanceof TentaculoEntity) {
            evento.setCanceled(true);
        }
    }

    @Override
    public void onSyncedDataUpdated(net.minecraft.network.syncher.EntityDataAccessor<?> chave) {
        super.onSyncedDataUpdated(chave);
        if (ESTADO.equals(chave) && this.level().isClientSide()) {
            this.tempo = 0;
            this.poseAntes = this.poseAgora == null ? null : this.poseAgora.clone();
        }
    }

    /** Ja ha tentaculos demais em volta deste ponto? */
    static boolean cheio(ServerLevel mundo, Vec3 onde, int limite) {
        return mundo.getEntitiesOfClass(TentaculoEntity.class, net.minecraft.world.phys.AABB.ofSize(onde, 32, 16, 32)).size() >= limite;
    }

    /**
     * Faz um tentaculo sair do chao a uns 4 blocos do alvo. {@code soDoSculk}: so nasce de um bloco de sculk; senao, prefere
     * o sculk mas aceita terreno natural (nunca rompe piso de construcao). Falso se nao achou lugar.
     */
    public static boolean nascer(ServerLevel mundo, ServerPlayer alvo, boolean soDoSculk) {
        if (cheio(mundo, alvo.position(), LIMITE)) {
            return false;
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int n = 0; n < 60; n++) {
            double ang = mundo.random.nextDouble() * Math.PI * 2.0D;
            double longe = 3.0D + mundo.random.nextDouble() * 2.5D;
            int x = net.minecraft.util.Mth.floor(alvo.getX() + Math.cos(ang) * longe);
            int z = net.minecraft.util.Mth.floor(alvo.getZ() + Math.sin(ang) * longe);
            for (int y = alvo.getBlockY() + 2; y >= alvo.getBlockY() - 4; y--) {
                var b = mundo.getBlockState(p.set(x, y, z));
                if (b.getCollisionShape(mundo, p).isEmpty()) {
                    continue;
                }
                boolean sculk = b.is(Blocks.SCULK) || br.csmp.core.sculk.SculkVivoBlock.eh(b);
                boolean serve = sculk || (!soDoSculk && n >= 30 && b.is(net.minecraft.tags.BlockTags.SCULK_REPLACEABLE));
                for (int k = 1; k <= 4 && serve; k++) {
                    p.setY(y + k);
                    serve = mundo.getBlockState(p).getCollisionShape(mundo, p).isEmpty() && mundo.getFluidState(p).isEmpty();
                }
                if (serve) {
                    TentaculoEntity t = new TentaculoEntity(br.csmp.core.CsmpRegistro.TENTACULO.get(), mundo);
                    t.moveTo(x + 0.5D, y + 1, z + 0.5D, 0.0F, 0.0F);
                    t.mirar(alvo.position());
                    return mundo.addFreshEntity(t);
                }
                break;
            }
        }
        return false;
    }

    /** No cerco: a 4 blocos do alvo, no piso em que ele esta (serve o terreno, o estrado e a ponte do Monolito). */
    static boolean nascerNoPiso(ServerLevel mundo, ServerPlayer alvo) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int n = 0; n < 16; n++) {
            double ang = mundo.random.nextDouble() * Math.PI * 2.0D;
            int x = net.minecraft.util.Mth.floor(alvo.getX() + Math.cos(ang) * 4.0D);
            int z = net.minecraft.util.Mth.floor(alvo.getZ() + Math.sin(ang) * 4.0D);
            for (int y = alvo.getBlockY() + 1; y >= alvo.getBlockY() - 3; y--) {
                if (!mundo.getBlockState(p.set(x, y, z)).isFaceSturdy(mundo, p, net.minecraft.core.Direction.UP)) {
                    continue;
                }
                if (mundo.getBlockState(p.setY(y + 1)).getCollisionShape(mundo, p).isEmpty()
                        && mundo.getBlockState(p.setY(y + 2)).getCollisionShape(mundo, p).isEmpty()) {
                    TentaculoEntity t = new TentaculoEntity(br.csmp.core.CsmpRegistro.TENTACULO.get(), mundo);
                    t.moveTo(x + 0.5D, y + 1, z + 0.5D, 0.0F, 0.0F);
                    t.mirar(alvo.position());
                    return mundo.addFreshEntity(t);
                }
                break;
            }
        }
        return false;
    }

    /** Vira o tentaculo para quem ele vai golpear. */
    void mirar(Vec3 alvo) {
        double dx = alvo.x - getX(), dz = alvo.z - getZ();
        setYRot((float) (net.minecraft.util.Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F);
    }

    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(8.0D, 9.0D, 8.0D);
    }

    @Override
    public void tick() {
        super.tick();
        this.tempo++;
        Level mundo = this.level();
        int estado = estado();
        if (mundo.isClientSide()) {
            if (estado == TREME) {
                tremerNoCliente(mundo);
            }
            if (this.dor > 0) {
                this.dor--;
            }
            return;
        }
        ServerLevel sm = (ServerLevel) mundo;
        VIVOS.add(this);
        if (this.tickCount == 2) {
            sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 1.5F, 1.2F);
        }
        if (estado != RECUA && this.tickCount > VIDA && !segurando()) {
            recuar(sm);
            return;
        }
        boolean acabou = this.tempo >= DURACAO[estado];
        switch (estado) {
            case TREME -> {
                if (acabou) {
                    sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 2.0F, 1.0F);
                    sm.playSound(null, getX(), getY(), getZ(), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.HOSTILE, 2.0F, 0.5F);
                    sm.sendParticles(ParticleTypes.SCULK_CHARGE_POP, getX(), getY() + 1.0D, getZ(), 20, 0.6D, 1.0D, 0.6D, 0.05D);
                    mudar(EMERGE);
                }
            }
            case EMERGE -> {
                if (acabou) {
                    mudar(PROCURA);
                }
            }
            case PROCURA -> {
                if (this.tempo % 40 == 10) {
                    sm.playSound(null, getX(), getY() + 4, getZ(), SoundEvents.WARDEN_SNIFF, SoundSource.HOSTILE, 1.4F, 0.7F);
                }
                if (this.tempo % 5 == 0) {
                    ServerPlayer perto = maisPerto(sm, SENTE);
                    if (perto != null) {
                        focar(sm, perto);
                        return;
                    }
                }
                if (++this.semPerceber >= CALMA) {
                    recuar(sm);
                }
            }
            case ACORDA, VIGIA, ACERTO, ERRO -> {
                ServerPlayer p = alvo(sm);
                if (p != null) {
                    girar(p.position());
                }
                if (p == null || ++this.semVerAlvo > ESQUECE) {
                    this.alvo = null;
                    this.semPerceber = 0;
                    mudar(PROCURA);
                    return;
                }
                if (this.tempo % 5 == 0 && distancia(p) <= SENTE) {
                    this.semVerAlvo = 0;
                }
                if (acabou) {
                    // quem acabou de ser solto tem um respiro para fugir
                    boolean respiro = p.getUUID().equals(this.solto) && this.tickCount - this.soltoEm < RESPIRO;
                    boolean alcanca = !respiro && distancia(p) <= LONGE && Math.abs(p.getY() - getY()) <= 3.0D;
                    if (alcanca && (estado != VIGIA || this.tempo >= 4)) {
                        mudar(ATACA);
                    } else if (estado != VIGIA) {
                        mudar(VIGIA);
                    }
                }
            }
            case AGARRA, ESMAGA -> {
                Entity preso = getFirstPassenger();
                if (!(preso instanceof ServerPlayer p) || !serve(p) || this.tempo > SEGURA_ATE) {
                    mudar(ACERTO);
                    ejectPassengers();
                    return;
                }
                this.semVerAlvo = 0;
                if (estado == AGARRA && acabou) {
                    mudar(ESMAGA);
                } else if (estado == ESMAGA && this.tempo % APERTO == 0) {
                    apertar(sm, p);
                }
            }
            case ATACA -> {
                // a mira trava quando o golpe comeca: da para sair da frente
                if (this.tempo == GOLPE) {
                    this.acertou = golpe(sm);
                    if (segurando()) {
                        return;
                    }
                }
                if (acabou) {
                    if (this.acertou) {
                        this.semVerAlvo = 0;
                    }
                    mudar(this.acertou ? ACERTO : ERRO);
                }
            }
            default -> {
                if (acabou) {
                    this.discard();
                }
            }
        }
    }

    private boolean acertou;

    private void tremerNoCliente(Level mundo) {
        var estado = mundo.getBlockState(BlockPos.containing(getX(), getY() - 0.5D, getZ()));
        if (estado.isAir()) {
            estado = Blocks.SCULK.defaultBlockState();
        }
        for (int i = 0; i < 3; i++) {
            mundo.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, estado), getX() + (this.random.nextDouble() - 0.5D) * 1.4D,
                    getY() + 0.1D, getZ() + (this.random.nextDouble() - 0.5D) * 1.4D, 0.0D, 0.15D, 0.0D);
        }
        if (this.random.nextInt(3) == 0) {
            mundo.addParticle(ParticleTypes.SCULK_SOUL, getX(), getY() + 0.2D, getZ(), 0.0D, 0.05D, 0.0D);
        }
    }

    private void recuar(ServerLevel sm) {
        sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 1.5F, 1.4F);
        mudar(RECUA);
    }

    // ------------------------------------------------------------------ perceber

    private double distancia(Entity e) {
        return Math.hypot(e.getX() - getX(), e.getZ() - getZ());
    }

    /** Quem ele caca: Puros vivos, em sobrevivencia, que nao sao estatua nem estao caidos (o mod de reviver derruba em vez de matar). */
    private static boolean serve(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !p.isCreative() && !Arauto.eh(p)
                && !br.csmp.core.sculk.EstatuaSculk.semPernas(p.getUUID()) && !br.csmp.core.compat.QuedaRevive.caido(p);
    }

    private ServerPlayer maisPerto(ServerLevel sm, double raio) {
        ServerPlayer melhor = null;
        double menor = raio;
        for (ServerPlayer p : sm.players()) {
            double d = distancia(p);
            if (d <= menor && Math.abs(p.getY() - getY()) <= 5.0D && serve(p)) {
                menor = d;
                melhor = p;
            }
        }
        return melhor;
    }

    private ServerPlayer alvo(ServerLevel sm) {
        return this.alvo != null && sm.getPlayerByUUID(this.alvo) instanceof ServerPlayer p && serve(p) && distancia(p) < 32.0D ? p : null;
    }

    private void focar(ServerLevel sm, ServerPlayer p) {
        this.alvo = p.getUUID();
        this.semPerceber = 0;
        this.semVerAlvo = 0;
        sm.playSound(null, getX(), getY() + 4, getZ(), SoundEvents.WARDEN_TENDRIL_CLICKS, SoundSource.HOSTILE, 2.0F, 0.6F);
        sm.playSound(null, getX(), getY() + 4, getZ(), SoundEvents.WARDEN_ANGRY, SoundSource.HOSTILE, 2.0F, 0.8F);
        mudar(ACORDA);
    }

    /** Os mesmos barulhos que o Warden escuta (quem anda agachado ou pisa em la nao faz nenhum). */
    @net.neoforged.bus.api.SubscribeEvent
    public static void aoBarulho(net.neoforged.neoforge.event.VanillaGameEvent evento) {
        if (VIVOS.isEmpty() || !(evento.getLevel() instanceof ServerLevel sm) || !(evento.getCause() instanceof ServerPlayer p)
                || !evento.getVanillaEvent().is(net.minecraft.tags.GameEventTags.WARDEN_CAN_LISTEN)) {
            return;
        }
        if (p.isSteppingCarefully() && evento.getVanillaEvent().is(net.minecraft.tags.GameEventTags.IGNORE_VIBRATIONS_SNEAKING)) {
            return;
        }
        for (TentaculoEntity t : VIVOS) {
            if (t.isRemoved() || t.level() != sm || t.position().distanceToSqr(evento.getEventPosition()) > OUVE * OUVE || !serve(p)) {
                continue;
            }
            if (t.estado() == PROCURA) {
                t.focar(sm, p);
            } else if (p.getUUID().equals(t.alvo)) {
                t.semVerAlvo = 0;
            }
        }
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!this.level().isClientSide()) {
            VIVOS.remove(this);
        }
    }

    /** Vira aos poucos para o alvo. */
    private void girar(Vec3 para) {
        float quer = (float) (net.minecraft.util.Mth.atan2(para.z - getZ(), para.x - getX()) * (180.0D / Math.PI)) - 90.0F;
        setYRot(net.minecraft.util.Mth.approachDegrees(getYRot(), quer, 12.0F));
    }

    /** O golpe bate no chao a frente: quem esta na faixa leva dano e e jogado longe. */
    private boolean golpe(ServerLevel sm) {
        float giro = (float) Math.toRadians(getYRot());
        Vec3 frente = new Vec3(-net.minecraft.util.Mth.sin(giro), 0.0D, net.minecraft.util.Mth.cos(giro));
        Vec3 c = position();
        boolean pegou = false;
        net.minecraft.world.phys.AABB area = getBoundingBox().inflate(LONGE + LARGURA, 3.0D, LONGE + LARGURA);
        for (LivingEntity e : sm.getEntitiesOfClass(LivingEntity.class, area)) {
            if (e instanceof ServerPlayer p && (Arauto.eh(p) || p.isSpectator() || p.isCreative())) {
                continue;
            }
            if (e.getTags().contains(Cerco.MARCA) || Math.abs(e.getY() - getY()) > 3.0D) {
                continue;
            }
            Vec3 rel = e.position().subtract(c).multiply(1, 0, 1);
            double ao = rel.dot(frente);
            double lado = rel.subtract(frente.scale(ao)).length();
            if (ao < PERTO || ao > LONGE || lado > LARGURA) {
                continue;
            }
            // o primeiro Puro que ele alcanca fica no laco; os outros sao jogados longe
            boolean folga = e.getUUID().equals(this.solto) && this.tickCount - this.soltoEm < FOLGA;
            if (!folga && getPassengers().isEmpty() && e instanceof ServerPlayer p && serve(p) && agarrar(sm, p)) {
                pegou = true;
                continue;
            }
            if (e instanceof ServerPlayer p && !serve(p)) {
                continue;
            }
            machucar(sm, e, 7.0F);
            e.push(frente.x * 0.9D, 0.75D, frente.z * 0.9D);
            e.hurtMarked = true;
            pegou = true;
        }
        Vec3 bate = c.add(frente.scale((PERTO + LONGE) / 2.0D));
        sm.playSound(null, bate.x, bate.y, bate.z, SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 2.5F, 0.6F);
        sm.sendParticles(ParticleTypes.SCULK_CHARGE_POP, bate.x, bate.y + 0.3D, bate.z, 30, 1.2D, 0.3D, 1.2D, 0.05D);
        sm.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SCULK.defaultBlockState()), bate.x, bate.y + 0.2D, bate.z,
                40, 1.5D, 0.2D, 1.5D, 0.1D);
        return pegou;
    }

    @Override
    public boolean isPickable() {
        int e = estado();
        return !this.isRemoved() && e != TREME && e != RECUA;
    }

    /** Armas, flechas e poderes o ferem. Largar quem segura custa 25 de dano; matar, 250. Arauto nao fere o que e dele. */
    @Override
    public boolean hurt(DamageSource fonte, float dano) {
        if (!(this.level() instanceof ServerLevel sm) || !isPickable() || dano <= 0.0F) {
            return false;
        }
        boolean mata = fonte.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
        Entity autor = fonte.getEntity();
        if (!mata && (autor == null || autor == this || autor instanceof TentaculoEntity || autor.getVehicle() == this
                || autor instanceof net.minecraft.world.entity.player.Player p && Arauto.eh(p))) {
            return false;
        }
        this.vida -= dano;
        sm.broadcastEntityEvent(this, DOEU);
        double y = getY() + 1.2D + this.random.nextDouble() * 1.6D;
        sm.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SCULK.defaultBlockState()), getX(), y, getZ(),
                8 + (int) Math.min(20.0F, dano), 0.3D, 0.4D, 0.3D, 0.1D);
        sm.playSound(null, getX(), getY() + 1.5D, getZ(), SoundEvents.SCULK_BLOCK_HIT, SoundSource.HOSTILE, 1.6F, 0.6F);
        sm.playSound(null, getX(), getY() + 1.5D, getZ(), SoundEvents.WARDEN_HURT, SoundSource.HOSTILE, 0.8F, 1.3F);
        if (this.vida <= 0.0F) {
            morrer(sm);
            return true;
        }
        if (segurando()) {
            this.feridoSegurando += dano;
            if (this.feridoSegurando >= DANO_QUE_SOLTA) {
                largar(sm);
            }
        } else if (estado() == PROCURA && autor instanceof ServerPlayer p && serve(p) && distancia(p) < 32.0D) {
            focar(sm, p);
        }
        return true;
    }

    /** A dor abre o laco. */
    private void largar(ServerLevel sm) {
        Entity preso = getFirstPassenger();
        if (preso != null) {
            this.solto = preso.getUUID();
            this.soltoEm = this.tickCount;
        }
        mudar(ERRO); // antes de soltar: quem segura barra a descida
        ejectPassengers();
        if (preso != null) {
            preso.fallDistance = 0.0F;
        }
        sm.playSound(null, getX(), getY() + 3.0D, getZ(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 1.4F, 1.5F);
    }

    private void morrer(ServerLevel sm) {
        largar(sm);
        sm.playSound(null, getX(), getY() + 2.0D, getZ(), SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 1.6F, 1.3F);
        for (int i = 0; i < 5; i++) {
            sm.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SCULK.defaultBlockState()), getX(), getY() + 0.5D + i * 0.9D,
                    getZ(), 25, 0.35D, 0.4D, 0.35D, 0.12D);
        }
        sm.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY() + 1.5D, getZ(), 16, 0.4D, 1.2D, 0.4D, 0.04D);
        recuar(sm);
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == DOEU) {
            this.dor = 8;
        } else {
            super.handleEntityEvent(id);
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 96.0D * 96.0D;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
