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
    static final int TREME = 0, EMERGE = 1, PROCURA = 2, ACORDA = 3, ATACA = 4, ACERTO = 5, ERRO = 6, VIGIA = 7, RECUA = 8;
    private static final int[] DURACAO = {20, 32, 0, 28, 13, 20, 14, 0, 12};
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

    /** Ticks desde a ultima troca de estado (nos dois lados). */
    int tempo;
    private java.util.UUID alvo;
    private int semPerceber;
    private int semVerAlvo;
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
        return e >= ACORDA && e <= VIGIA;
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
            return;
        }
        ServerLevel sm = (ServerLevel) mundo;
        VIVOS.add(this);
        if (this.tickCount == 2) {
            sm.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 1.5F, 1.2F);
        }
        if (estado != RECUA && this.tickCount > VIDA) {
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
                    boolean alcanca = distancia(p) <= LONGE && Math.abs(p.getY() - getY()) <= 3.0D;
                    if (alcanca && (estado != VIGIA || this.tempo >= 4)) {
                        mudar(ATACA);
                    } else if (estado != VIGIA) {
                        mudar(VIGIA);
                    }
                }
            }
            case ATACA -> {
                // a mira trava quando o golpe comeca: da para sair da frente
                if (this.tempo == GOLPE) {
                    this.acertou = golpe(sm);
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

    /** Quem ele caca: Puros vivos, em sobrevivencia, que nao sao estatua. */
    private static boolean serve(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !p.isCreative() && !Arauto.eh(p)
                && !br.csmp.core.sculk.EstatuaSculk.semPernas(p.getUUID());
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
            e.hurt(sm.damageSources().magic(), 7.0F);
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
        return false;
    }

    @Override
    public boolean hurt(DamageSource fonte, float dano) {
        return false;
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
