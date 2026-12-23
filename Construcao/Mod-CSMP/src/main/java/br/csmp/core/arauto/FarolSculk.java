package br.csmp.core.arauto;

import br.csmp.core.CsmpMod;
import br.csmp.core.CsmpRegistro;
import br.csmp.core.comando.Msg;
import br.csmp.core.mundo.TeleporteSculk;
import br.csmp.core.pureza.TeleportePureza;
import br.csmp.core.sculk.EstatuaSculk;
import br.csmp.core.vazio.Vazio;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Nivel 3 em diante: o Arauto viaja num casulo de sculk ate um {@link FarolBloco} que a staff colocou. A tecla mostra o
 * destino e, apertada de novo em ate 4 segundos, leva; com Shift, troca de farol. A recarga e longa, conta no tempo do
 * mundo e nao some ao morrer nem ao sair do jogo.
 */
@EventBusSubscriber(modid = CsmpMod.ID)
final class FarolSculk {
    static final int NIVEL = 3;
    static final int RECARGA = 20 * 60 * 20;      // 20 minutos
    private static final int CONFIRMAR = 20 * 4;
    static final String CHAVE = "csmp_farol_pronto";

    private record Farol(String nome, ResourceKey<Level> mundo, BlockPos pos) {}

    private static final Map<UUID, Integer> ESCOLHIDO = new HashMap<>();
    private static final Map<UUID, Long> CONFIRMA = new HashMap<>();

    private FarolSculk() {}

    // ------------------------------------------------------------------ salvo no mundo

    private static final class Salvos extends SavedData {
        private static final SavedData.Factory<Salvos> FABRICA = new SavedData.Factory<>(Salvos::new, Salvos::ler, null);
        final List<Farol> todos = new ArrayList<>();

        static Salvos de(MinecraftServer servidor) {
            return servidor.overworld().getDataStorage().computeIfAbsent(FABRICA, "csmp_farois");
        }

        private static Salvos ler(CompoundTag tag, HolderLookup.Provider registros) {
            Salvos s = new Salvos();
            for (Tag t : tag.getList("farois", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                ResourceLocation id = ResourceLocation.tryParse(c.getString("mundo"));
                if (id != null) {
                    s.todos.add(new Farol(c.getString("nome"), ResourceKey.create(Registries.DIMENSION, id),
                            BlockPos.of(c.getLong("pos"))));
                }
            }
            return s;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registros) {
            ListTag lista = new ListTag();
            for (Farol f : todos) {
                CompoundTag c = new CompoundTag();
                c.putString("nome", f.nome);
                c.putString("mundo", f.mundo.location().toString());
                c.putLong("pos", f.pos.asLong());
                lista.add(c);
            }
            tag.put("farois", lista);
            return tag;
        }

        int achar(ServerLevel mundo, BlockPos pos) {
            for (int i = 0; i < todos.size(); i++) {
                if (todos.get(i).mundo == mundo.dimension() && todos.get(i).pos.equals(pos)) {
                    return i;
                }
            }
            return -1;
        }
    }

    static void colocado(ServerLevel mundo, BlockPos pos) {
        Salvos s = Salvos.de(mundo.getServer());
        if (s.achar(mundo, pos) >= 0) {
            return;
        }
        int n = 1;
        while (temNome(s, "Farol " + n)) {
            n++;
        }
        s.todos.add(new Farol("Farol " + n, mundo.dimension(), pos.immutable()));
        s.setDirty();
    }

    private static boolean temNome(Salvos s, String nome) {
        return s.todos.stream().anyMatch(f -> f.nome.equals(nome));
    }

    static void retirado(ServerLevel mundo, BlockPos pos) {
        Salvos s = Salvos.de(mundo.getServer());
        int i = s.achar(mundo, pos);
        if (i >= 0) {
            s.todos.remove(i);
            s.setDirty();
        }
    }

    static void renomear(ServerLevel mundo, BlockPos pos, String nome) {
        Salvos s = Salvos.de(mundo.getServer());
        int i = s.achar(mundo, pos);
        if (i >= 0) {
            s.todos.set(i, new Farol(nome, mundo.dimension(), pos.immutable()));
            s.setDirty();
        }
    }

    // ------------------------------------------------------------------ a tecla

    static void tecla(ServerPlayer p) {
        if (Arauto.nivel(p) < NIVEL || !p.isAlive() || p.isSpectator()) {
            return;
        }
        String nao = impedido(p);
        if (nao != null) {
            NucleoEntity.sussurro(p, nao);
            return;
        }
        List<Farol> farois = Salvos.de(p.server).todos;
        if (farois.isEmpty()) {
            NucleoEntity.sussurro(p, "Nenhum farol chama por você.");
            return;
        }
        long agora = p.server.overworld().getGameTime();
        long falta = p.getPersistentData().getLong(CHAVE) - agora;
        if (falta > 0) {
            long s = (falta + 19) / 20;
            NucleoEntity.sussurro(p, "O sculk ainda se refaz: " + s / 60 + "min " + s % 60 + "s.");
            return;
        }
        int i = Math.floorMod(ESCOLHIDO.getOrDefault(p.getUUID(), 0), farois.size());
        boolean trocar = p.isShiftKeyDown() && farois.size() > 1;
        if (trocar) {
            i = (i + 1) % farois.size();
            ESCOLHIDO.put(p.getUUID(), i);
        }
        Farol f = farois.get(i);
        Long ate = CONFIRMA.remove(p.getUUID());
        if (trocar || ate == null || agora > ate) {
            CONFIRMA.put(p.getUUID(), agora + CONFIRMAR);
            NucleoEntity.sussurro(p, f.nome + ": aperte de novo para ir." + (farois.size() > 1 ? " (Shift troca o farol)" : ""));
            return;
        }
        ServerLevel mundo = p.server.getLevel(f.mundo);
        Vec3 destino = mundo == null ? null : chegada(mundo, f.pos);
        if (destino == null) {
            NucleoEntity.sussurro(p, "Esse farol está soterrado ou se apagou.");
            return;
        }
        if (TeleporteSculk.levar(p, mundo, destino)) {
            p.getPersistentData().putLong(CHAVE, agora + RECARGA);
            ArautoLog.evento("Farol", p.getGameProfile().getName() + " viajou para o farol " + f.nome + " (" + f.pos.getX() + ", "
                    + f.pos.getY() + ", " + f.pos.getZ() + ").");
        }
    }

    /** O nome do farol para onde a tecla leva agora ("" se nao ha farol). */
    static String escolhido(ServerPlayer p) {
        List<Farol> farois = Salvos.de(p.server).todos;
        return farois.isEmpty() ? "" : farois.get(Math.floorMod(ESCOLHIDO.getOrDefault(p.getUUID(), 0), farois.size())).nome;
    }

    /** O motivo de nao poder viajar agora, ou null. */
    private static String impedido(ServerPlayer p) {
        if (TeleporteSculk.viajando(p) || TeleportePureza.viajando(p)) {
            return "Você já está sendo levado.";
        }
        if (ArenaSculk.dentro(p)) {
            return "A arena só se abre com uma morte.";
        }
        if (Juizo.caido(p) || EstatuaSculk.preso(p.getUUID())) {
            return "Seu corpo não obedece.";
        }
        if (Vazio.eh(p.level())) {
            return "Aqui nada responde.";
        }
        return null;
    }

    /** Um lugar firme com espaco ao lado do farol; se nao houver, em cima dele. */
    private static Vec3 chegada(ServerLevel mundo, BlockPos farol) {
        mundo.getChunk(farol);
        if (!mundo.getBlockState(farol).is(CsmpRegistro.FAROL_DE_SCULK.get())) {
            return null;
        }
        for (int raio = 2; raio <= 3; raio++) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                for (int dy : new int[] {0, 1, -1}) {
                    BlockPos p = farol.relative(d, raio).above(dy);
                    if (livre(mundo, p) && livre(mundo, p.above())
                            && mundo.getBlockState(p.below()).isFaceSturdy(mundo, p.below(), Direction.UP)) {
                        return Vec3.atBottomCenterOf(p);
                    }
                }
            }
        }
        BlockPos cima = farol.above();
        return livre(mundo, cima) && livre(mundo, cima.above()) ? Vec3.atBottomCenterOf(cima) : null;
    }

    private static boolean livre(ServerLevel mundo, BlockPos p) {
        return mundo.getBlockState(p).getCollisionShape(mundo, p).isEmpty() && mundo.getFluidState(p).isEmpty();
    }

    // ------------------------------------------------------------------ comandos

    /** /csmp arauto farol pegar | lista | nome &lt;nome&gt; | recarga &lt;jogador&gt; */
    static LiteralArgumentBuilder<CommandSourceStack> comando() {
        return Commands.literal("farol")
                .then(Commands.literal("pegar").executes(ctx -> pegar(ctx.getSource())))
                .then(Commands.literal("lista").executes(ctx -> lista(ctx.getSource())))
                .then(Commands.literal("nome").then(Commands.argument("nome", StringArgumentType.greedyString())
                        .executes(ctx -> nome(ctx.getSource(), StringArgumentType.getString(ctx, "nome")))))
                .then(Commands.literal("recarga").then(Commands.argument("jogador", EntityArgument.player())
                        .executes(ctx -> {
                            ServerPlayer p = EntityArgument.getPlayer(ctx, "jogador");
                            p.getPersistentData().remove(CHAVE);
                            Msg.ok(ctx.getSource(), "Farol liberado de novo para {" + p.getGameProfile().getName() + "}.", true);
                            return 1;
                        })));
    }

    private static int pegar(CommandSourceStack fonte) throws CommandSyntaxException {
        ServerPlayer p = fonte.getPlayerOrException();
        ItemStack pilha = new ItemStack(CsmpRegistro.ITEM_FAROL_DE_SCULK.get());
        if (!p.getInventory().add(pilha)) {
            p.drop(pilha, false);
        }
        Msg.ok(fonte, "Coloque o {Farol de Sculk} onde os Arautos devem chegar. Para dar nome: {/csmp arauto farol nome}.", false);
        return 1;
    }

    private static int lista(CommandSourceStack fonte) {
        List<Farol> farois = Salvos.de(fonte.getServer()).todos;
        if (farois.isEmpty()) {
            Msg.ok(fonte, "Nenhum farol de sculk colocado.", false);
            return 0;
        }
        for (Farol f : farois) {
            Msg.ok(fonte, "{" + f.nome + "}: " + f.pos.getX() + " " + f.pos.getY() + " " + f.pos.getZ() + " ("
                    + f.mundo.location().getPath() + ")", false);
        }
        return farois.size();
    }

    private static int nome(CommandSourceStack fonte, String nome) {
        Farol perto = null;
        double melhor = 16.0D * 16.0D;
        for (Farol f : Salvos.de(fonte.getServer()).todos) {
            double d = f.pos.getCenter().distanceToSqr(fonte.getPosition());
            if (f.mundo == fonte.getLevel().dimension() && d < melhor) {
                melhor = d;
                perto = f;
            }
        }
        if (perto == null) {
            Msg.erro(fonte, "Nenhum farol de sculk a até 16 blocos de você.");
            return 0;
        }
        renomear(fonte.getLevel(), perto.pos, nome);
        Msg.ok(fonte, "{" + perto.nome + "} agora se chama {" + nome + "}.", true);
        return 1;
    }

    // ------------------------------------------------------------------ a recarga acompanha o jogador

    @SubscribeEvent
    public static void aoClonar(PlayerEvent.Clone evento) {
        for (String chave : new String[] {CHAVE, ArenaSculk.CHAVE}) {
            long v = evento.getOriginal().getPersistentData().getLong(chave);
            if (v > 0) {
                evento.getEntity().getPersistentData().putLong(chave, v);
            }
        }
    }

    @SubscribeEvent
    public static void aoSair(PlayerEvent.PlayerLoggedOutEvent evento) {
        CONFIRMA.remove(evento.getEntity().getUUID());
    }
}
