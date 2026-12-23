package com.bubie.fabric;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/** The common ({@code c:}) tags Bubie looks at. Fabric API fills them in. */
public final class Tags {
    private Tags() {
    }

    private static <T> TagKey<T> tag(ResourceKey<? extends Registry<T>> registry, String path) {
        return TagKey.create(registry, ResourceLocation.fromNamespaceAndPath("c", path));
    }

    public static final class Items {
        public static final TagKey<Item> COBBLESTONES = tag(Registries.ITEM, "cobblestones");
        public static final TagKey<Item> DUSTS_REDSTONE = tag(Registries.ITEM, "dusts/redstone");
        public static final TagKey<Item> ORES = tag(Registries.ITEM, "ores");
        public static final TagKey<Item> RAW_MATERIALS = tag(Registries.ITEM, "raw_materials");
        public static final TagKey<Item> STORAGE_BLOCKS_REDSTONE = tag(Registries.ITEM, "storage_blocks/redstone");

        private Items() {
        }
    }

    public static final class Blocks {
        public static final TagKey<Block> GLASS_BLOCKS = tag(Registries.BLOCK, "glass_blocks");
        public static final TagKey<Block> GRAVELS = tag(Registries.BLOCK, "gravels");
        public static final TagKey<Block> ORES = tag(Registries.BLOCK, "ores");
        public static final TagKey<Block> SANDS = tag(Registries.BLOCK, "sands");
        public static final TagKey<Block> STONES = tag(Registries.BLOCK, "stones");

        private Blocks() {
        }
    }

    public static final class EntityTypes {
        public static final TagKey<EntityType<?>> CAPTURING_NOT_SUPPORTED = tag(Registries.ENTITY_TYPE, "capturing_not_supported");

        private EntityTypes() {
        }
    }
}
