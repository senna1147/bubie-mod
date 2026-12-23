package com.bubie;

import com.bubie.block.StationBlock;
import com.bubie.block.StationBlockEntity;
import com.bubie.block.StationChunks;
import com.bubie.command.BubieCommands;
import com.bubie.entity.BubieBackpack;
import com.bubie.entity.BubieEntity;
import com.bubie.fabric.Capabilities;
import com.bubie.fabric.DeferredHolder;
import com.bubie.fabric.DeferredRegister;
import com.bubie.fabric.Menus;
import com.bubie.fabric.SimpleChannel;
import com.bubie.item.BubieItem;
import com.bubie.item.ChipItem;
import com.bubie.item.ChipType;
import com.bubie.item.ClipboardItem;
import com.bubie.item.DriveItem;
import com.bubie.item.EmptyDriveIngredient;
import com.bubie.item.WirelessStationItem;
import com.bubie.menu.BubieMenu;
import com.bubie.menu.StationMenu;
import com.bubie.menu.WirelessFuelMenu;
import com.bubie.network.BackpackSyncPayload;
import com.bubie.network.BubieCommandPayload;
import com.bubie.network.BubieInfoPayload;
import com.bubie.network.BubieInfoRequestPayload;
import com.bubie.network.CarryBubiePayload;
import com.bubie.network.ConfigSyncPayload;
import com.bubie.network.DummyLogPayload;
import com.bubie.network.PetBubiePayload;
import com.bubie.network.PickAreaPayload;
import com.bubie.network.PickTargetPayload;
import com.bubie.network.RenamePayload;
import com.bubie.network.StationBubiesPayload;
import com.bubie.network.TrackerRequestPayload;
import com.bubie.network.WirelessFuelPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredientSerializer;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

public class Bubie implements ModInitializer {
    public static final String MOD_ID = "bubie";

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD_ID);
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<BubieEntity>> BUBIE_ENTITY = ENTITIES.register("bubie",
            () -> EntityType.Builder.of(BubieEntity::new, MobCategory.MISC)
                    .sized(0.6F, 0.98F)
                    .clientTrackingRange(10)
                    .build(MOD_ID + ":bubie"));

    public static final DeferredHolder<Block, StationBlock> STATION = BLOCKS.register("bubie_station",
            () -> new StationBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_WHITE)
                    .strength(2.5F, 6.0F)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.COPPER)
                    .noOcclusion()
                    .lightLevel(state -> 4)));

    public static final DeferredHolder<Item, BubieItem> BUBIE_ITEM = ITEMS.register("bubie",
            () -> new BubieItem(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, ClipboardItem> CLIPBOARD = ITEMS.register("bubie_clipboard",
            () -> new ClipboardItem(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<Item, BlockItem> STATION_ITEM = ITEMS.register("bubie_station",
            () -> new BlockItem(STATION.get(), new Item.Properties()));
    /** A Bubie's storage: what it carries lives on the drive (every Bubie comes with a Hard Drive). */
    public static final DeferredHolder<Item, DriveItem> HARD_DRIVE = ITEMS.register("hard_drive",
            () -> new DriveItem(18, new Item.Properties()));
    public static final DeferredHolder<Item, DriveItem> SOLID_STATE_DRIVE = ITEMS.register("solid_state_drive",
            () -> new DriveItem(36, new Item.Properties()));
    public static final DeferredHolder<Item, WirelessStationItem> WIRELESS_STATION = ITEMS.register("wireless_station",
            () -> new WirelessStationItem(new Item.Properties().stacksTo(1)));
    public static final Map<ChipType, DeferredHolder<Item, ChipItem>> CHIPS = new EnumMap<>(ChipType.class);

    static {
        for (ChipType type : ChipType.values()) {
            CHIPS.put(type, ITEMS.register(type.id(), () -> new ChipItem(type, new Item.Properties().stacksTo(16))));
        }
    }

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StationBlockEntity>> STATION_BE = BLOCK_ENTITIES.register("bubie_station",
            () -> BlockEntityType.Builder.of(StationBlockEntity::new, STATION.get()).build(null));

    public static final Supplier<MenuType<BubieMenu>> BUBIE_MENU = MENUS.register("bubie",
            () -> Menus.create(BubieMenu::fromNetwork));
    public static final Supplier<MenuType<StationMenu>> STATION_MENU = MENUS.register("bubie_station",
            () -> Menus.create(StationMenu::fromNetwork));
    /** The Station's fuel slot, opened from the Wireless Station however far away it is. */
    public static final Supplier<MenuType<WirelessFuelMenu>> WIRELESS_FUEL_MENU = MENUS.register("wireless_fuel",
            () -> Menus.create(WirelessFuelMenu::fromNetwork));

    public static final Supplier<CreativeModeTab> TAB = TABS.register("bubie", () -> FabricItemGroup.builder()
            .title(Component.translatable("itemGroup.bubie"))
            .icon(() -> new ItemStack(BUBIE_ITEM.get()))
            .displayItems((params, out) -> {
                out.accept(BUBIE_ITEM.get());
                out.accept(CLIPBOARD.get());
                out.accept(STATION_ITEM.get());
                out.accept(WIRELESS_STATION.get());
                out.accept(HARD_DRIVE.get());
                out.accept(SOLID_STATE_DRIVE.get());
                // the Storage Chip is only an ingredient now (of the SSD): not offered on its own
                for (ChipType type : ChipType.values()) if (type != ChipType.STORAGE) out.accept(CHIPS.get(type).get());
            })
            .build());

    /** Menu buttons to the server; what menus show, and the server's config, to the client. */
    public static final SimpleChannel CHANNEL = new SimpleChannel(MOD_ID);

    @Override
    public void onInitialize() {
        BubieConfig.load();
        // blocks before the items and block entities made from them
        BLOCKS.register();
        ITEMS.register();
        ENTITIES.register();
        BLOCK_ENTITIES.register();
        MENUS.register();
        TABS.register();
        BubieSounds.SOUNDS.register();
        BubieTriggers.register();
        BubieBackpack.init();
        CustomIngredientSerializer.register(EmptyDriveIngredient.SERIALIZER);

        FabricDefaultAttributeRegistry.register(BUBIE_ENTITY.get(), BubieEntity.createAttributes());
        Capabilities.register(STATION_BE.get());
        packets();
        StationChunks.register();
        BubieEvents.register();
        CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> BubieCommands.register(dispatcher));
    }

    private static void packets() {
        CHANNEL.toServer("command", BubieCommandPayload.class, BubieCommandPayload::write, BubieCommandPayload::read, BubieCommandPayload::handle);
        CHANNEL.toServer("rename", RenamePayload.class, RenamePayload::write, RenamePayload::read, RenamePayload::handle);
        CHANNEL.toServer("tracker_request", TrackerRequestPayload.class, TrackerRequestPayload::write, TrackerRequestPayload::read, TrackerRequestPayload::handle);
        CHANNEL.toServer("info_request", BubieInfoRequestPayload.class, BubieInfoRequestPayload::write, BubieInfoRequestPayload::read, BubieInfoRequestPayload::handle);
        CHANNEL.toServer("wireless_fuel", WirelessFuelPayload.class, WirelessFuelPayload::write, WirelessFuelPayload::read, WirelessFuelPayload::handle);
        CHANNEL.toServer("pick_target", PickTargetPayload.class, PickTargetPayload::write, PickTargetPayload::read, PickTargetPayload::handle);
        CHANNEL.toServer("pick_area", PickAreaPayload.class, PickAreaPayload::write, PickAreaPayload::read, PickAreaPayload::handle);
        CHANNEL.toServer("pet", PetBubiePayload.class, PetBubiePayload::write, PetBubiePayload::read, PetBubiePayload::handle);
        CHANNEL.toServer("carry", CarryBubiePayload.class, CarryBubiePayload::write, CarryBubiePayload::read, CarryBubiePayload::handle);
        CHANNEL.toClient("station_bubies", StationBubiesPayload.class, StationBubiesPayload::write, StationBubiesPayload::read, StationBubiesPayload::handle);
        CHANNEL.toClient("info", BubieInfoPayload.class, BubieInfoPayload::write, BubieInfoPayload::read, BubieInfoPayload::handle);
        CHANNEL.toClient("dummy_log", DummyLogPayload.class, DummyLogPayload::write, DummyLogPayload::read, DummyLogPayload::handle);
        CHANNEL.toClient("backpack_sync", BackpackSyncPayload.class, BackpackSyncPayload::write, BackpackSyncPayload::read, BackpackSyncPayload::handle);
        CHANNEL.toClient("config", ConfigSyncPayload.class, ConfigSyncPayload::write, ConfigSyncPayload::read, ConfigSyncPayload::handle);
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
