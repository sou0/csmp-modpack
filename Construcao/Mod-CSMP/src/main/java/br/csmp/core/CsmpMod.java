package br.csmp.core;

import br.csmp.core.npc.VazioNpcEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;

/** Mod proprio do CSMP: medidor de caos, clima, nuvens e mobs proprios. */
@Mod(CsmpMod.ID)
public class CsmpMod {
    public static final String ID = "csmp";

    public CsmpMod(IEventBus modBus, net.neoforged.fml.ModContainer container) {
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT, CsmpConfig.ESPECIFICACAO, "csmp-client.toml");
        CsmpSons.SONS.register(modBus);
        CsmpRegistro.BLOCOS.register(modBus);
        CsmpRegistro.FEICOES.register(modBus);
        CsmpRegistro.ENTIDADES.register(modBus);
        CsmpRegistro.BLOCOS_ENTIDADE.register(modBus);
        CsmpRegistro.ITENS.register(modBus);
        CsmpRegistro.MENUS.register(modBus);
        br.csmp.core.vazio.PassoParticula.TIPOS.register(modBus);
        br.csmp.core.mundo.NevoaParticula.TIPOS.register(modBus);
        br.csmp.core.mundo.SculkDoCaos.registrar(modBus);
        modBus.addListener(CsmpNetwork::register);
        modBus.addListener(CsmpMod::atributos);
        modBus.addListener(CsmpMod::abas);
        modBus.addListener(CsmpMod::posicoesDeSpawn);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent e) ->
                e.enqueueWork(br.csmp.core.mundo.LuzDosOlhos::aplicar));
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent e) ->
                e.enqueueWork(br.csmp.core.mundo.LuzDasTochas::aplicar));
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent e) ->
                e.enqueueWork(br.csmp.core.som.SomCompat::registrarCreate));
        NeoForge.EVENT_BUS.addListener(ServerCaos::onServerTick);
        NeoForge.EVENT_BUS.addListener(ServerCaos::onLogin);
        NeoForge.EVENT_BUS.addListener(ServerCaos::onRenascer);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, true,
                net.neoforged.neoforge.event.entity.living.LivingDeathEvent.class, ServerCaos::onMorte);
        NeoForge.EVENT_BUS.addListener(br.csmp.core.vazio.ServerLuzes::onServerTick);
        NeoForge.EVENT_BUS.addListener(br.csmp.core.vazio.ServerLuzes::onChat);
        NeoForge.EVENT_BUS.addListener(br.csmp.core.santuario.ServerSantuario::onServerTick);
        NeoForge.EVENT_BUS.addListener(br.csmp.core.comando.CsmpComandos::registrar);
    }

    private static void atributos(EntityAttributeCreationEvent event) {
        event.put(CsmpRegistro.MONSTRO_CORRUPTO.get(), br.csmp.core.mob.MonstroCorrupto.criarAtributos().build());
        event.put(CsmpRegistro.HUMANO_CORROMPIDO.get(), br.csmp.core.mob.HumanoCorrompido.criarAtributos().build());
        event.put(CsmpRegistro.ESTATUA.get(), br.csmp.core.santuario.EstatuaEntity.criarAtributos().build());
        event.put(CsmpRegistro.PROFETA.get(), br.csmp.core.npc.ProfetaEntity.criarAtributos().build());
        event.put(CsmpRegistro.SOMBRA.get(), br.csmp.core.npc.VazioNpcEntity.criarAtributos(0.0D).build());
        event.put(CsmpRegistro.CRIANCA.get(), br.csmp.core.npc.VazioNpcEntity.criarAtributos(0.22D).build());
        event.put(CsmpRegistro.SENTINELA.get(), br.csmp.core.npc.VazioNpcEntity.criarAtributos(0.0D).build());
    }

    /** Os NPCs do Vazio so nascem sobre o chao do Vazio. */
    private static void posicoesDeSpawn(RegisterSpawnPlacementsEvent event) {
        registrarSpawn(event, CsmpRegistro.SOMBRA.get());
        registrarSpawn(event, CsmpRegistro.CRIANCA.get());
        registrarSpawn(event, CsmpRegistro.SENTINELA.get());
    }

    private static void registrarSpawn(RegisterSpawnPlacementsEvent event, EntityType<VazioNpcEntity> tipo) {
        event.register(tipo, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (t, nivel, motivo, pos, aleatorio) -> nivel.getBlockState(pos.below()).is(CsmpRegistro.CHAO_VAZIO.get()),
                RegisterSpawnPlacementsEvent.Operation.OR);
    }

    private static void abas(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            event.accept(CsmpRegistro.OVO_MONSTRO_CORRUPTO.get());
            event.accept(CsmpRegistro.OVO_HUMANO_CORROMPIDO.get());
            event.accept(CsmpRegistro.OVO_PROFETA.get());
            event.accept(CsmpRegistro.OVO_SOMBRA.get());
        }
        if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) {
            event.accept(CsmpRegistro.ITEM_CHAO_VAZIO.get());
            event.accept(CsmpRegistro.ITEM_TERRA_NEGRA.get());
            event.accept(CsmpRegistro.ITEM_BASE_ESTATUA.get());
            event.accept(CsmpRegistro.ITEM_MINERIO_SCULK.get());
            event.accept(CsmpRegistro.ANCORA_SOLAR.get());
            event.accept(CsmpRegistro.ITEM_FAROL_DE_SCULK.get());
            event.accept(CsmpRegistro.SEMENTE_ABISSAL.get());
            event.accept(CsmpRegistro.ITEM_CORACAO_DE_RAIZ.get());
            event.accept(CsmpRegistro.FRASCO_DE_LUZ.get());
            event.accept(CsmpRegistro.LAMINA_PURIFICADORA.get());
            event.accept(CsmpRegistro.FRAGMENTO_SCULK.get());
            event.accept(CsmpRegistro.ALMAS_PURIFICADAS.get());
            event.accept(CsmpRegistro.ITEM_MARCO_PUREZA.get());
            event.accept(CsmpRegistro.ITEM_MESA_DAS_CARTAS.get());
            event.accept(CsmpRegistro.CARTA_PORTATIL.get());
        }
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(CsmpRegistro.PECA_RACHADA.get());
            event.accept(CsmpRegistro.AMULETO.get());
            event.accept(CsmpRegistro.REMOVEDOR.get());
            event.accept(CsmpRegistro.VENDA.get());
            event.accept(CsmpRegistro.CHAPEU_DE_SOL.get());
            event.accept(CsmpRegistro.GORRO_NATAL.get());
        }
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS && event.hasPermissions()) {
            // so aparece no criativo de quem e OP
            event.accept(CsmpRegistro.ITEM_EMISSOR_SOM.get());
        }
        if (event.getTabKey() == CreativeModeTabs.NATURAL_BLOCKS) {
            event.accept(CsmpRegistro.ITEM_TRONCO_NEGRO.get());
            event.accept(CsmpRegistro.ITEM_FOLHAS_NEGRAS.get());
            event.accept(CsmpRegistro.ITEM_BETULA_OLHO.get());
            event.accept(CsmpRegistro.ITEM_FOLHAS_CARMESIM.get());
        }
    }
}
