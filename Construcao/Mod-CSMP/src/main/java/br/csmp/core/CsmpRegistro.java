package br.csmp.core;

import br.csmp.core.mob.MonstroCorrupto;
import br.csmp.core.mundo.PontoSculkFeature;
import br.csmp.core.npc.ProfetaEntity;
import br.csmp.core.santuario.BaseEstatuaBE;
import br.csmp.core.santuario.BaseEstatuaBlock;
import br.csmp.core.santuario.EstatuaEntity;
import br.csmp.core.santuario.EstatuaFeature;
import br.csmp.core.npc.VazioNpcEntity;
import br.csmp.core.vazio.EstruturaVazioFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Tudo que o mod csmp registra (blocos, entidades e itens). */
public final class CsmpRegistro {
    public static final DeferredRegister<EntityType<?>> ENTIDADES =
            DeferredRegister.create(Registries.ENTITY_TYPE, CsmpMod.ID);
    public static final DeferredRegister.Items ITENS = DeferredRegister.createItems(CsmpMod.ID);
    public static final DeferredRegister.Blocks BLOCOS = DeferredRegister.createBlocks(CsmpMod.ID);
    public static final DeferredRegister<Feature<?>> FEICOES =
            DeferredRegister.create(Registries.FEATURE, CsmpMod.ID);

    public static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCOS_ENTIDADE =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CsmpMod.ID);

    /** Cemiterio com a estatua (mesma construcao nas duas dimensoes, blocos diferentes). */
    /** A floresta das betulas indoceis (bioma pintado chunk a chunk). */
    public static final DeferredHolder<Feature<?>, br.csmp.core.mundo.BosqueFeature> BOSQUE_FEATURE =
            FEICOES.register("bosque", () -> new br.csmp.core.mundo.BosqueFeature(
                    net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));

    /** O Vazio inteiro (ruas, arvores e construcoes sem sobreposicao), chunk a chunk. */
    public static final DeferredHolder<Feature<?>, br.csmp.core.vazio.VazioMundoFeature> VAZIO_MUNDO =
            FEICOES.register("vazio_mundo", () -> new br.csmp.core.vazio.VazioMundoFeature(
                    net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));

    public static final DeferredHolder<Feature<?>, EstatuaFeature> ESTATUA_FEATURE =
            FEICOES.register("estatua", () -> new EstatuaFeature(EstatuaFeature.Config.CODEC));

    /** Estruturas soltas do Vazio (poste, portas, casinha, escada, sala, monolito, balanco, fonte). */
    public static final DeferredHolder<Feature<?>, EstruturaVazioFeature> ESTRUTURA_VAZIO =
            FEICOES.register("estrutura_vazio", () -> new EstruturaVazioFeature(EstruturaVazioFeature.Config.CODEC));

    /** Ponto de sculk que seca arvores e grama em volta. */
    public static final DeferredHolder<Feature<?>, PontoSculkFeature> PONTO_SCULK =
            FEICOES.register("ponto_sculk", () -> new PontoSculkFeature(PontoSculkFeature.Config.CODEC));

    // ---- Dimensao Vazio ----
    /**
     * Chao de folhas vermelhas por cima da terra preta. Emite uma luz fraca: o Vazio e iluminado "de baixo",
     * e o bloco e escuro, entao o chao em si nao parece brilhar.
     */
    public static final DeferredBlock<Block> CHAO_VAZIO = BLOCOS.register("chao_vazio",
            () -> new br.csmp.core.vazio.ChaoVazioBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .strength(1.5F, 6.0F)
                    .sound(br.csmp.core.vazio.ChaoVazioBlock.tipoDeSom())
                    .lightLevel(estado -> estado.getValue(br.csmp.core.vazio.ChaoVazioBlock.POWERED) ? 9 : 6)));

    /**
     * Chao falso das armadilhas do Vazio: igual ao chao (mesmo modelo e som), mas sem colisao. Quem pisa cai.
     * Nao tem item nem drop.
     */
    public static final DeferredBlock<Block> CHAO_FALSO = BLOCOS.register("chao_falso",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .strength(1.5F, 6.0F)
                    .noCollission()
                    .sound(br.csmp.core.vazio.ChaoVazioBlock.tipoDeSom())
                    .lightLevel(estado -> 6)
                    .noLootTable()));

    /** Assoalho falso das casas do Vazio: igual ao carvalho escuro, sem colisao (armadilha). */
    public static final DeferredBlock<Block> ASSOALHO_FALSO = BLOCOS.register("assoalho_falso",
            () -> new Block(BlockBehaviour.Properties.ofFullCopy(Blocks.DARK_OAK_PLANKS).noCollission().noLootTable()));

    /** Lajota falsa das pracas do Vazio: igual ao tijolo de pedra, sem colisao (armadilha). */
    public static final DeferredBlock<Block> PEDRA_FALSA = BLOCOS.register("pedra_falsa",
            () -> new Block(BlockBehaviour.Properties.ofFullCopy(Blocks.STONE_BRICKS).noCollission().noLootTable()));

    /** Terra preta: as camadas debaixo do chao do Vazio. */
    public static final DeferredBlock<Block> TERRA_NEGRA = BLOCOS.registerSimpleBlock("terra_negra",
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(1.0F, 6.0F)
                    .sound(SoundType.GRAVEL));

    public static final DeferredBlock<RotatedPillarBlock> TRONCO_NEGRO = BLOCOS.register("tronco_negro",
            () -> new RotatedPillarBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.DARK_OAK_LOG)
                    .mapColor(MapColor.COLOR_BLACK)));

    public static final DeferredBlock<LeavesBlock> FOLHAS_NEGRAS = BLOCOS.register("folhas_negras",
            () -> new LeavesBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.DARK_OAK_LEAVES)
                    .mapColor(MapColor.COLOR_BLACK)));

    /** Base da estatua (mesmo bloco nas duas dimensoes). Inquebravel em sobrevivencia. */
    public static final DeferredBlock<BaseEstatuaBlock> BASE_ESTATUA = BLOCOS.register("base_estatua",
            () -> new BaseEstatuaBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(-1.0F, 3600000.0F)
                    .sound(SoundType.DEEPSLATE_BRICKS)
                    .lightLevel(estado -> 7)
                    .noLootTable()));

    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>,
            net.minecraft.world.level.block.entity.BlockEntityType<BaseEstatuaBE>> BASE_ESTATUA_BE =
            BLOCOS_ENTIDADE.register("base_estatua", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(BaseEstatuaBE::new, BASE_ESTATUA.get()).build(null));

    /** Tronco de betula com olho (abre quando um jogador chega perto). */
    public static final DeferredBlock<br.csmp.core.mundo.BetulaOlhoBlock> BETULA_OLHO = BLOCOS.register("betula_olho",
            () -> new br.csmp.core.mundo.BetulaOlhoBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.BIRCH_LOG)
                    .strength(-1.0F, 3600000.0F)   // inquebravel em sobrevivencia: so admin no criativo tira
                    .lightLevel(estado -> estado.getValue(br.csmp.core.mundo.BetulaOlhoBlock.ABERTO) ? 7 : 0)));
    public static final DeferredItem<BlockItem> ITEM_BETULA_OLHO = ITENS.registerSimpleBlockItem(BETULA_OLHO);

    /** Simbolo no chao do Vazio: acende um farol quando ha estatua completa no overworld ao alcance. */
    public static final DeferredBlock<br.csmp.core.santuario.SigiloBlock> SIGILO = BLOCOS.register("sigilo",
            () -> new br.csmp.core.santuario.SigiloBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .strength(-1.0F, 3600000.0F)
                    .sound(SoundType.DEEPSLATE_BRICKS)
                    .lightLevel(estado -> estado.getValue(br.csmp.core.santuario.SigiloBlock.ATIVO) ? 15 : 5)
                    .noLootTable()));
    public static final DeferredItem<BlockItem> ITEM_SIGILO = ITENS.registerSimpleBlockItem(SIGILO);
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>,
            net.minecraft.world.level.block.entity.BlockEntityType<br.csmp.core.santuario.SigiloBE>> SIGILO_BE =
            BLOCOS_ENTIDADE.register("sigilo", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(br.csmp.core.santuario.SigiloBE::new, SIGILO.get()).build(null));

    /** Porta do Profeta (Dimensao da Paz): o bloco do meio guarda o estado; as outras casas sao o vao. */
    public static final DeferredBlock<br.csmp.core.paz.PortaProfetaBlock> PORTA_PROFETA = BLOCOS.register("porta_profeta",
            () -> new br.csmp.core.paz.PortaProfetaBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(-1.0F, 3600000.0F)
                    .sound(SoundType.WOOD)
                    .noOcclusion()
                    .noLootTable()));
    public static final DeferredBlock<br.csmp.core.paz.VaoPortaBlock> PORTA_PROFETA_VAO = BLOCOS.register("porta_profeta_vao",
            () -> new br.csmp.core.paz.VaoPortaBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(-1.0F, 3600000.0F)
                    .sound(SoundType.WOOD)
                    .noOcclusion()
                    .noLootTable()));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>,
            net.minecraft.world.level.block.entity.BlockEntityType<br.csmp.core.paz.PortaProfetaBlock.BE>> PORTA_PROFETA_BE =
            BLOCOS_ENTIDADE.register("porta_profeta", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(br.csmp.core.paz.PortaProfetaBlock.BE::new, PORTA_PROFETA.get()).build(null));

    /** Voz da Pureza, o cristal que leva a voz (o id continua "marco_pureza", o dos blocos ja colocados). */
    public static final DeferredBlock<br.csmp.core.radio.BaseRadioBlock> MARCO_PUREZA = BLOCOS.register("marco_pureza",
            () -> new br.csmp.core.radio.BaseRadioBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.QUARTZ)
                    .strength(3.0F, 1200.0F)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.AMETHYST)
                    .noOcclusion()
                    .lightLevel(estado -> 9)));
    public static final DeferredItem<BlockItem> ITEM_MARCO_PUREZA = ITENS.registerSimpleBlockItem(MARCO_PUREZA);

    /** Folhas vermelho-escuras das arvores do Vazio (o tronco continua preto). */
    public static final DeferredBlock<LeavesBlock> FOLHAS_CARMESIM = BLOCOS.register("folhas_carmesim",
            () -> new LeavesBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.DARK_OAK_LEAVES)
                    .mapColor(MapColor.CRIMSON_STEM)));
    public static final DeferredItem<BlockItem> ITEM_FOLHAS_CARMESIM = ITENS.registerSimpleBlockItem(FOLHAS_CARMESIM);

    /** Emissor de Som: toca audios (enviados por um OP) quando a redstone liga. So OP ve, edita, coloca e quebra. */
    public static final DeferredBlock<br.csmp.core.som.EmissorSomBlock> EMISSOR_SOM = BLOCOS.register("emissor_som",
            () -> new br.csmp.core.som.EmissorSomBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.NONE)
                    // nao e -1 (inquebravel): o Create nao carrega blocos assim em elevadores e contraptions
                    .strength(50.0F, 3600000.0F)
                    // o piston empurra (nao puxa): sem isso nao empurra bloco com entidade; o SomPistao leva os dados junto
                    .pushReaction(net.minecraft.world.level.material.PushReaction.PUSH_ONLY)
                    .noCollission()
                    .noOcclusion()
                    .sound(SoundType.EMPTY)
                    .isRedstoneConductor((estado, mundo, pos) -> false)
                    .isSuffocating((estado, mundo, pos) -> false)
                    .isViewBlocking((estado, mundo, pos) -> false)
                    .noLootTable()));
    public static final DeferredItem<net.minecraft.world.item.GameMasterBlockItem> ITEM_EMISSOR_SOM = ITENS.register("emissor_som",
            () -> new net.minecraft.world.item.GameMasterBlockItem(EMISSOR_SOM.get(),
                    new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>,
            net.minecraft.world.level.block.entity.BlockEntityType<br.csmp.core.som.EmissorSomBE>> EMISSOR_SOM_BE =
            BLOCOS_ENTIDADE.register("emissor_som", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(br.csmp.core.som.EmissorSomBE::new, EMISSOR_SOM.get()).build(null));

    /** Minerio sculk: carrega o artefato (so o item por enquanto; nasce nas cavernas com sculk). */
    public static final DeferredBlock<Block> MINERIO_SCULK = BLOCOS.registerSimpleBlock("minerio_sculk",
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(3.0F, 3.0F)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.SCULK));

    public static final DeferredItem<BlockItem> ITEM_BASE_ESTATUA = ITENS.registerSimpleBlockItem(BASE_ESTATUA);
    public static final DeferredItem<BlockItem> ITEM_MINERIO_SCULK = ITENS.registerSimpleBlockItem(MINERIO_SCULK);
    /** O que o minerio sculk solta ao ser quebrado (sem toque de seda). */
    public static final DeferredItem<Item> FRAGMENTO_SCULK = ITENS.registerSimpleItem("fragmento_sculk");
    /** Vai em cima do suporte de pocoes para virar Frasco de Luz Liquida (ver arauto/Fermentacao). */
    public static final DeferredItem<Item> ALMAS_PURIFICADAS = ITENS.registerSimpleItem("almas_purificadas");
    public static final DeferredItem<Item> PECA_RACHADA = ITENS.registerSimpleItem("peca_rachada");
    public static final DeferredItem<br.csmp.core.gelo.ChapeuDeSolItem> CHAPEU_DE_SOL = ITENS.register("chapeu_de_sol",
            () -> new br.csmp.core.gelo.ChapeuDeSolItem(new Item.Properties().stacksTo(1)));
    /** Gorro de Natal: so enfeite, vai na cabeca (a staff distribui; nao tem receita). */
    public static final DeferredItem<br.csmp.core.gelo.GorroNatalItem> GORRO_NATAL = ITENS.register("gorro_natal",
            () -> new br.csmp.core.gelo.GorroNatalItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<br.csmp.core.sanidade.VendaItem> VENDA = ITENS.register("venda",
            () -> new br.csmp.core.sanidade.VendaItem(new Item.Properties().stacksTo(1)));
    /** Removedor de entidades: so administrador (permissao 2) usa; tira do mundo a entidade clicada (nao jogadores). */
    public static final DeferredItem<Item> REMOVEDOR = ITENS.registerItem("removedor",
            propriedades -> new Item(propriedades.stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC)));
    /** Radio de mao: saiu de uso (sem receita). Continua registrado so para nao sumir dos baus de quem ja tinha. */
    public static final DeferredItem<br.csmp.core.radio.RadioItem> RADIO = ITENS.registerItem("radio",
            propriedades -> new br.csmp.core.radio.RadioItem(propriedades.stacksTo(1)));
    public static final DeferredItem<Item> AMULETO = ITENS.registerItem("amuleto",
            propriedades -> new Item(propriedades.stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC)));
    public static final DeferredItem<BlockItem> ITEM_CHAO_VAZIO = ITENS.registerSimpleBlockItem(CHAO_VAZIO);
    public static final DeferredItem<BlockItem> ITEM_TERRA_NEGRA = ITENS.registerSimpleBlockItem(TERRA_NEGRA);
    public static final DeferredItem<BlockItem> ITEM_TRONCO_NEGRO = ITENS.registerSimpleBlockItem(TRONCO_NEGRO);
    public static final DeferredItem<BlockItem> ITEM_FOLHAS_NEGRAS = ITENS.registerSimpleBlockItem(FOLHAS_NEGRAS);

    public static final DeferredHolder<EntityType<?>, EntityType<MonstroCorrupto>> MONSTRO_CORRUPTO =
            ENTIDADES.register("monstro_corrupto", () -> EntityType.Builder
                    .of(MonstroCorrupto::new, MobCategory.MONSTER)
                    .sized(3.0F, 3.4F)
                    .eyeHeight(2.6F)
                    .clientTrackingRange(10)
                    .build("monstro_corrupto"));

    public static final DeferredHolder<EntityType<?>, EntityType<br.csmp.core.mob.HumanoCorrompido>> HUMANO_CORROMPIDO =
            ENTIDADES.register("humano_corrompido", () -> EntityType.Builder
                    .of(br.csmp.core.mob.HumanoCorrompido::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.8F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(8)
                    .build("humano_corrompido"));

    // ---- NPCs do Vazio (estilo Yume Nikki) ----
    public static final DeferredHolder<EntityType<?>, EntityType<VazioNpcEntity>> SOMBRA =
            ENTIDADES.register("sombra", () -> EntityType.Builder
                    .of(VazioNpcEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.95F).eyeHeight(1.7F).clientTrackingRange(10).build("sombra"));
    public static final DeferredHolder<EntityType<?>, EntityType<VazioNpcEntity>> CRIANCA =
            ENTIDADES.register("crianca", () -> EntityType.Builder
                    .of(VazioNpcEntity::new, MobCategory.CREATURE)
                    .sized(0.4F, 1.3F).eyeHeight(1.1F).clientTrackingRange(10).build("crianca"));
    public static final DeferredHolder<EntityType<?>, EntityType<VazioNpcEntity>> SENTINELA =
            ENTIDADES.register("sentinela", () -> EntityType.Builder
                    .of(VazioNpcEntity::new, MobCategory.CREATURE)
                    .sized(0.9F, 2.9F).eyeHeight(2.6F).clientTrackingRange(12).build("sentinela"));

    public static final DeferredItem<DeferredSpawnEggItem> OVO_SOMBRA =
            ITENS.register("sombra_spawn_egg",
                    () -> new DeferredSpawnEggItem(SOMBRA, 0x0A0A0E, 0xEDEDED, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> OVO_CRIANCA =
            ITENS.register("crianca_spawn_egg",
                    () -> new DeferredSpawnEggItem(CRIANCA, 0xE8D6C8, 0x961E28, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> OVO_SENTINELA =
            ITENS.register("sentinela_spawn_egg",
                    () -> new DeferredSpawnEggItem(SENTINELA, 0x5A5A62, 0xC81818, new Item.Properties()));

    /** A estatua de pedra do ritual. */
    public static final DeferredHolder<EntityType<?>, EntityType<EstatuaEntity>> ESTATUA =
            ENTIDADES.register("estatua", () -> EntityType.Builder
                    .of(EstatuaEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.95F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(16)
                    .build("estatua"));

    // ---- NPC Profeta ----
    public static final DeferredHolder<EntityType<?>, EntityType<ProfetaEntity>> PROFETA =
            ENTIDADES.register("profeta", () -> EntityType.Builder
                    .of(ProfetaEntity::new, MobCategory.MISC)
                    .sized(0.85F, 2.4F)
                    .eyeHeight(1.9F)
                    .clientTrackingRange(10)
                    .build("profeta"));

    public static final DeferredItem<DeferredSpawnEggItem> OVO_PROFETA =
            ITENS.register("profeta_spawn_egg",
                    () -> new DeferredSpawnEggItem(PROFETA, 0xE8D9A8, 0x5B3A8C, new Item.Properties()));

    public static final DeferredItem<DeferredSpawnEggItem> OVO_HUMANO_CORROMPIDO =
            ITENS.register("humano_corrompido_spawn_egg",
                    () -> new DeferredSpawnEggItem(HUMANO_CORROMPIDO, 0x8F8A84, 0x0B3A44, new Item.Properties()));
    public static final DeferredItem<DeferredSpawnEggItem> OVO_MONSTRO_CORRUPTO =
            ITENS.register("monstro_corrupto_spawn_egg",
                    () -> new DeferredSpawnEggItem(MONSTRO_CORRUPTO, 0x2A0A3A, 0xB01030, new Item.Properties()));

    // ---- Homem de Gelo ----
    public static final DeferredItem<br.csmp.core.gelo.CristalDeGeloItem> CRISTAL_DE_GELO = ITENS.register("cristal_de_gelo",
            () -> new br.csmp.core.gelo.CristalDeGeloItem(new Item.Properties().stacksTo(1)
                    .rarity(net.minecraft.world.item.Rarity.EPIC)));
    public static final DeferredItem<net.minecraft.world.item.SwordItem> ESPADA_DE_GELO = ITENS.register("espada_de_gelo",
            () -> new net.minecraft.world.item.SwordItem(net.minecraft.world.item.Tiers.NETHERITE,
                    new Item.Properties().fireResistant().rarity(net.minecraft.world.item.Rarity.EPIC)
                            .attributes(net.minecraft.world.item.SwordItem.createAttributes(
                                    net.minecraft.world.item.Tiers.NETHERITE, 3, -2.4F))));

    // ---- Bau de Sculk do administrador ----
    public static final DeferredRegister<net.minecraft.world.inventory.MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, CsmpMod.ID);
    /** O sculk que o baú espalha: igual ao do jogo na cara, mas inquebrável, e some junto com o baú. */
    // ---- teleporte da Pureza: a terra dourada so existe como desenho (nunca e colocada no mundo) ----
    public static final DeferredBlock<Block> TERRA_DOURADA = BLOCOS.register("terra_dourada",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.GOLD)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .lightLevel(s -> 15)
                    .sound(SoundType.AMETHYST)));
    public static final DeferredHolder<EntityType<?>, EntityType<br.csmp.core.pureza.CarregadorDeLuz>> CARREGADOR_DE_LUZ =
            ENTIDADES.register("carregador_de_luz", () -> EntityType.Builder
                    .<br.csmp.core.pureza.CarregadorDeLuz>of(br.csmp.core.pureza.CarregadorDeLuz::new, MobCategory.MISC)
                    .sized(0.2F, 0.2F)
                    .noSave()
                    .noSummon()
                    .fireImmune()
                    .updateInterval(1)
                    .clientTrackingRange(12)
                    .build("carregador_de_luz"));

    /** As garras invisiveis em que o Arauto Rapina leva alguem. */
    public static final DeferredHolder<EntityType<?>, EntityType<br.csmp.core.arauto.GarraEntity>> GARRA =
            ENTIDADES.register("garra_rapina", () -> EntityType.Builder
                    .<br.csmp.core.arauto.GarraEntity>of(br.csmp.core.arauto.GarraEntity::new, MobCategory.MISC)
                    .sized(0.2F, 0.2F)
                    .noSave()
                    .noSummon()
                    .fireImmune()
                    .updateInterval(1)
                    .clientTrackingRange(12)
                    .build("garra_rapina"));

    /** O sculk do Tremor e da estatua, com o desenho do corpo da estatua. */
    public static final DeferredBlock<br.csmp.core.sculk.SculkVivoBlock> SCULK_VIVO = BLOCOS.register("sculk_vivo",
            () -> new br.csmp.core.sculk.SculkVivoBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(0.2F)
                    .noLootTable()
                    .sound(SoundType.SCULK)));
    public static final DeferredBlock<Block> SCULK_DO_BAU = BLOCOS.register("sculk_do_bau",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                    .sound(SoundType.SCULK)));
    public static final DeferredBlock<br.csmp.core.bau.VeiaDoBauBlock> VEIA_DO_BAU = BLOCOS.register("veia_do_bau",
            () -> new br.csmp.core.bau.VeiaDoBauBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                    .noCollission()
                    .forceSolidOn()   // a água não leva embora
                    .noOcclusion()
                    .sound(SoundType.SCULK_VEIN)));
    public static final DeferredBlock<br.csmp.core.bau.BauSculkBlock> BAU_SCULK = BLOCOS.register("bau_sculk",
            () -> new br.csmp.core.bau.BauSculkBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .strength(-1.0F, 3600000.0F)   // inquebrável, como a rocha-mãe
                    .noLootTable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                    .sound(SoundType.SCULK_CATALYST)
                    .noOcclusion()
                    .lightLevel(estado -> 7)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                    .noLootTable(), false));
    public static final DeferredBlock<br.csmp.core.bau.BauSculkBlock> BAU_PUREZA = BLOCOS.register("bau_pureza",
            () -> new br.csmp.core.bau.BauSculkBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.GOLD)
                    .strength(-1.0F, 3600000.0F)
                    .sound(SoundType.AMETHYST)
                    .noOcclusion()
                    .lightLevel(estado -> 12)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                    .noLootTable(), true));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>,
            net.minecraft.world.level.block.entity.BlockEntityType<br.csmp.core.bau.BauSculkBE>> BAU_SCULK_BE =
            BLOCOS_ENTIDADE.register("bau_sculk", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(br.csmp.core.bau.BauSculkBE::new, BAU_SCULK.get(), BAU_PUREZA.get()).build(null));
    public static final DeferredHolder<net.minecraft.world.inventory.MenuType<?>,
            net.minecraft.world.inventory.MenuType<br.csmp.core.bau.BauSculkMenu>> MENU_BAU_SCULK =
            MENUS.register("bau_sculk", () -> net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create(
                    (id, inventario, dados) -> new br.csmp.core.bau.BauSculkMenu(id, inventario, dados.readBoolean(),
                            dados.readBoolean())));
    public static final DeferredItem<br.csmp.core.bau.SelecionadorSculkItem> SELECIONADOR_SCULK =
            ITENS.register("selecionador_sculk", () -> new br.csmp.core.bau.SelecionadorSculkItem(
                    new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC)));

    // ---- Livro dos Guardioes (id antigo: mesa_das_cartas) e a carta portatil: mensagens dos jogadores aos operadores ----
    public static final DeferredBlock<br.csmp.core.cartas.MesaDasCartasBlock> MESA_DAS_CARTAS =
            BLOCOS.register("mesa_das_cartas", () -> new br.csmp.core.cartas.MesaDasCartasBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(2.5F, 1200.0F)
                    .sound(SoundType.WOOD)
                    .noOcclusion()
                    .lightLevel(estado -> 9)));
    public static final DeferredItem<BlockItem> ITEM_MESA_DAS_CARTAS = ITENS.registerSimpleBlockItem(MESA_DAS_CARTAS);
    public static final DeferredItem<br.csmp.core.cartas.CartaPortatilItem> CARTA_PORTATIL = ITENS.registerItem("carta_portatil",
            propriedades -> new br.csmp.core.cartas.CartaPortatilItem(propriedades.stacksTo(16)));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>,
            net.minecraft.world.level.block.entity.BlockEntityType<br.csmp.core.cartas.MesaDasCartasBE>> MESA_DAS_CARTAS_BE =
            BLOCOS_ENTIDADE.register("mesa_das_cartas", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(br.csmp.core.cartas.MesaDasCartasBE::new, MESA_DAS_CARTAS.get()).build(null));

    // ---- Voto do Arauto: o Nucleo dos Monolitos, a Mao da Entidade e o Coracao de Warden ----
    public static final DeferredHolder<EntityType<?>, EntityType<br.csmp.core.arauto.NucleoEntity>> NUCLEO =
            ENTIDADES.register("nucleo", () -> EntityType.Builder
                    .<br.csmp.core.arauto.NucleoEntity>of(br.csmp.core.arauto.NucleoEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F)
                    .noSummon()
                    .fireImmune()
                    .clientTrackingRange(12)
                    .updateInterval(20)
                    .build("nucleo"));
    public static final DeferredHolder<EntityType<?>, EntityType<br.csmp.core.arauto.MaoEntity>> MAO =
            ENTIDADES.register("mao_da_entidade", () -> EntityType.Builder
                    .<br.csmp.core.arauto.MaoEntity>of(br.csmp.core.arauto.MaoEntity::new, MobCategory.MISC)
                    .sized(0.7F, 0.5F)
                    .noSave()
                    .noSummon()
                    .fireImmune()
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("mao_da_entidade"));

    // ---- Voto do Arauto: missoes, cerco e o Juizo ----
    public static final DeferredHolder<EntityType<?>, EntityType<br.csmp.core.arauto.AncoraEntity>> ANCORA =
            ENTIDADES.register("ancora_solar", () -> EntityType.Builder
                    .<br.csmp.core.arauto.AncoraEntity>of(br.csmp.core.arauto.AncoraEntity::new, MobCategory.MISC)
                    .sized(0.8F, 2.4F)
                    .noSave()
                    .noSummon()
                    .fireImmune()
                    .clientTrackingRange(16)
                    .updateInterval(20)
                    .build("ancora_solar"));
    public static final DeferredHolder<EntityType<?>, EntityType<br.csmp.core.arauto.TentaculoEntity>> TENTACULO =
            ENTIDADES.register("tentaculo_sculk", () -> EntityType.Builder
                    .<br.csmp.core.arauto.TentaculoEntity>of(br.csmp.core.arauto.TentaculoEntity::new, MobCategory.MISC)
                    .sized(1.5F, 4.2F)
                    .noSave()
                    .noSummon()
                    .fireImmune()
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build("tentaculo_sculk"));
    public static final DeferredBlock<br.csmp.core.arauto.RaizBloco> CORACAO_DE_RAIZ =
            BLOCOS.register("coracao_de_raiz", () -> new br.csmp.core.arauto.RaizBloco(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .strength(4.0F, 6.0F)
                    .lightLevel(s -> 6)
                    .sound(SoundType.SCULK_CATALYST)));
    public static final DeferredItem<br.csmp.core.arauto.ItensArauto.RaizItem> ITEM_CORACAO_DE_RAIZ = ITENS.register("coracao_de_raiz",
            () -> new br.csmp.core.arauto.ItensArauto.RaizItem(CORACAO_DE_RAIZ.get(),
                    new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.RARE)));
    public static final DeferredItem<br.csmp.core.arauto.ItensArauto.SementeItem> SEMENTE_ABISSAL = ITENS.register("semente_abissal",
            () -> new br.csmp.core.arauto.ItensArauto.SementeItem(new Item.Properties().stacksTo(1)
                    .rarity(net.minecraft.world.item.Rarity.RARE)));
    public static final DeferredBlock<br.csmp.core.arauto.AncoraBloco> BLOCO_ANCORA_SOLAR =
            BLOCOS.register("ancora_solar", () -> new br.csmp.core.arauto.AncoraBloco(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.GOLD)
                    .strength(-1.0F, 3600000.0F)
                    .lightLevel(s -> 15)
                    .noOcclusion()
                    .noLootTable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)
                    .sound(SoundType.METAL)));
    public static final DeferredItem<br.csmp.core.arauto.ItensArauto.AncoraItem> ANCORA_SOLAR = ITENS.register("ancora_solar",
            () -> new br.csmp.core.arauto.ItensArauto.AncoraItem(BLOCO_ANCORA_SOLAR.get(), new Item.Properties().stacksTo(4)
                    .rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant()));
    public static final DeferredBlock<br.csmp.core.arauto.FarolBloco> FAROL_DE_SCULK =
            BLOCOS.register("farol_de_sculk", () -> new br.csmp.core.arauto.FarolBloco(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .strength(-1.0F, 3600000.0F)
                    .sound(SoundType.SCULK_CATALYST)
                    .lightLevel(s -> 10)
                    .noOcclusion()
                    .noLootTable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    public static final DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>,
            net.minecraft.world.level.block.entity.BlockEntityType<br.csmp.core.arauto.FarolBloco.BE>> FAROL_DE_SCULK_BE =
            BLOCOS_ENTIDADE.register("farol_de_sculk", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
                    .of(br.csmp.core.arauto.FarolBloco.BE::new, FAROL_DE_SCULK.get()).build(null));
    public static final DeferredItem<br.csmp.core.arauto.FarolBloco.ItemDoFarol> ITEM_FAROL_DE_SCULK =
            ITENS.register("farol_de_sculk", () -> new br.csmp.core.arauto.FarolBloco.ItemDoFarol(FAROL_DE_SCULK.get(),
                    new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.EPIC)));
    public static final DeferredHolder<EntityType<?>, EntityType<br.csmp.core.sculk.EstatuaEntity>> ESTATUA_SCULK =
            ENTIDADES.register("estatua_sculk", () -> EntityType.Builder
                    .<br.csmp.core.sculk.EstatuaEntity>of(br.csmp.core.sculk.EstatuaEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F)
                    .noSummon()
                    .fireImmune()
                    .clientTrackingRange(10)
                    .updateInterval(40)
                    .build("estatua_sculk"));
    public static final DeferredHolder<EntityType<?>, EntityType<br.csmp.core.paz.PortalPazEntity>> PORTAL_PAZ =
            ENTIDADES.register("portal_da_paz", () -> EntityType.Builder
                    .<br.csmp.core.paz.PortalPazEntity>of(br.csmp.core.paz.PortalPazEntity::new, MobCategory.MISC)
                    .sized(2.0F, 3.0F)
                    .fireImmune()
                    .clientTrackingRange(8)
                    .updateInterval(40)
                    .build("portal_da_paz"));
    public static final DeferredHolder<EntityType<?>, EntityType<br.csmp.core.arauto.PlateiaEntity>> PLATEIA =
            ENTIDADES.register("plateia_sculk", () -> EntityType.Builder
                    .<br.csmp.core.arauto.PlateiaEntity>of(br.csmp.core.arauto.PlateiaEntity::new, MobCategory.MISC)
                    .sized(1.1F, 2.6F)
                    .noSave()
                    .noSummon()
                    .fireImmune()
                    .clientTrackingRange(4)
                    .updateInterval(20)
                    .build("plateia_sculk"));
    public static final DeferredItem<br.csmp.core.arauto.ItensArauto.FrascoItem> FRASCO_DE_LUZ = ITENS.register("frasco_de_luz_liquida",
            () -> new br.csmp.core.arauto.ItensArauto.FrascoItem(new Item.Properties().stacksTo(1)
                    .rarity(net.minecraft.world.item.Rarity.EPIC)));
    public static final DeferredHolder<EntityType<?>, EntityType<br.csmp.core.arauto.FrascoArremessado>> FRASCO_ARREMESSADO =
            ENTIDADES.register("frasco_arremessado", () -> EntityType.Builder
                    .<br.csmp.core.arauto.FrascoArremessado>of(br.csmp.core.arauto.FrascoArremessado::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F)
                    .clientTrackingRange(4)
                    .updateInterval(10)
                    .build("frasco_arremessado"));
    public static final DeferredItem<br.csmp.core.arauto.ItensArauto.LaminaItem> LAMINA_PURIFICADORA = ITENS.register("lamina_purificadora",
            () -> new br.csmp.core.arauto.ItensArauto.LaminaItem(new Item.Properties().stacksTo(1)
                    .rarity(net.minecraft.world.item.Rarity.EPIC)));

    private CsmpRegistro() {}
}