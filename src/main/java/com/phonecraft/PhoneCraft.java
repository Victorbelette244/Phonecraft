package com.phonecraft;

import com.mojang.serialization.Codec;
import com.phonecraft.camera.CameraBlock;
import com.phonecraft.camera.CameraBlockEntity;
import com.phonecraft.data.PhoneSettings;
import com.phonecraft.laptop.LaptopBlock;
import com.phonecraft.laptop.LaptopItem;
import com.phonecraft.network.AiChatService;
import com.phonecraft.network.AiService;
import com.phonecraft.network.BankService;
import com.phonecraft.network.CallService;
import com.phonecraft.network.CameraService;
import com.phonecraft.network.MusicService;
import com.phonecraft.network.PartyService;
import com.phonecraft.network.PhoneNetwork;
import com.phonecraft.network.StoreService;
import com.phonecraft.network.TvService;
import com.phonecraft.tv.ScreenBlock;
import com.phonecraft.tv.ScreenBlockEntity;
import com.phonecraft.tv.TabletBlock;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(PhoneCraft.MOD_ID)
public final class PhoneCraft {
    public static final String MOD_ID = "phonecraft";

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> NUMBER =
            COMPONENTS.registerComponentType("number", builder -> builder
                    .persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PhoneSettings>> SETTINGS =
            COMPONENTS.registerComponentType("settings", builder -> builder
                    .persistent(PhoneSettings.CODEC).networkSynchronized(PhoneSettings.STREAM_CODEC));

    /** Only there while the flashlight is on. It is not among the settings, because those also go to televisions. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> FLASHLIGHT =
            COMPONENTS.registerComponentType("flashlight", builder -> builder
                    .persistent(Unit.CODEC).networkSynchronized(StreamCodec.unit(Unit.INSTANCE)));

    public static final DeferredItem<PhoneItem> PHONE =
            ITEMS.register("phone", () -> new PhoneItem(new Item.Properties().stacksTo(1)));

    /** Lies on its side when it is new. */
    public static final DeferredItem<TabletItem> TABLET = ITEMS.register("tablet", () -> new TabletItem(
            new Item.Properties().stacksTo(1).component(SETTINGS.get(), PhoneSettings.DEFAULT.withSideways(true))));
    public static final DeferredBlock<TabletBlock> TABLET_BLOCK = BLOCKS.register("tablet", () -> new TabletBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(0.4F).sound(SoundType.METAL).noOcclusion().noCollission()
                    .lightLevel(state -> state.getValue(TabletBlock.LIT) ? 5 : 0)));

    public static final DeferredBlock<ScreenBlock> SCREEN = BLOCKS.register("screen", () -> new ScreenBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5F).sound(SoundType.METAL).noOcclusion()
                    .lightLevel(state -> state.getValue(ScreenBlock.LIT) ? 9 : 0)));
    public static final DeferredItem<BlockItem> SCREEN_ITEM = ITEMS.registerSimpleBlockItem(SCREEN);
    public static final DeferredBlock<LaptopBlock> LAPTOP = BLOCKS.register("laptop", () -> new LaptopBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(0.6F).sound(SoundType.METAL).noOcclusion()
                    .lightLevel(state -> state.getValue(LaptopBlock.LIT) ? 7 : 0)));
    public static final DeferredItem<LaptopItem> LAPTOP_ITEM = ITEMS.register("laptop", () -> new LaptopItem(LAPTOP.get(), new Item.Properties().stacksTo(1)));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ScreenBlockEntity>> SCREEN_ENTITY =
            BLOCK_ENTITIES.register("screen", () -> BlockEntityType.Builder.of(ScreenBlockEntity::new, SCREEN.get(), TABLET_BLOCK.get(), LAPTOP.get()).build(null));

    public static final DeferredBlock<CameraBlock> CAMERA = BLOCKS.register("security_camera", () -> new CameraBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.5F).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<BlockItem> CAMERA_ITEM = ITEMS.registerSimpleBlockItem(CAMERA);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CameraBlockEntity>> CAMERA_ENTITY =
            BLOCK_ENTITIES.register("security_camera", () -> BlockEntityType.Builder.of(CameraBlockEntity::new, CAMERA.get()).build(null));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.phonecraft"))
                    .icon(() -> PHONE.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(PHONE.get());
                        output.accept(TABLET.get());
                        output.accept(LAPTOP_ITEM.get());
                        output.accept(SCREEN_ITEM.get());
                        output.accept(CAMERA_ITEM.get());
                    })
                    .build());

    public PhoneCraft(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, PhoneConfig.SPEC);
        COMPONENTS.register(modBus);
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        TABS.register(modBus);
        modBus.addListener(PhoneNetwork::register);
        NeoForge.EVENT_BUS.addListener(StoreService::addIncludedApps);
        NeoForge.EVENT_BUS.addListener(TvService::onServerTick);
        NeoForge.EVENT_BUS.addListener(TvService::onServerStopped);
        NeoForge.EVENT_BUS.addListener(TvService::onUse);
        NeoForge.EVENT_BUS.addListener(LaptopBlock::onUse);
        NeoForge.EVENT_BUS.addListener(MusicService::onServerTick);
        NeoForge.EVENT_BUS.addListener(MusicService::onLeave);
        NeoForge.EVENT_BUS.addListener(PartyService::onLeave);
        NeoForge.EVENT_BUS.addListener(PartyService::onServerStopped);
        NeoForge.EVENT_BUS.addListener(MusicService::onServerStopped);
        NeoForge.EVENT_BUS.addListener(CameraBlock::onUse);
        NeoForge.EVENT_BUS.addListener(CameraService::onServerTick);
        NeoForge.EVENT_BUS.addListener(CameraService::onServerStopped);
        NeoForge.EVENT_BUS.addListener(CallService::onServerTick);
        NeoForge.EVENT_BUS.addListener(CallService::onServerStopping);
        NeoForge.EVENT_BUS.addListener(CallService::onServerStopped);
        NeoForge.EVENT_BUS.addListener(AiChatService::onServerStopped);
        NeoForge.EVENT_BUS.addListener(AiService::onServerStarted);
        NeoForge.EVENT_BUS.addListener(AiService::onJoin);
        NeoForge.EVENT_BUS.addListener(BankService::onJoin);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
