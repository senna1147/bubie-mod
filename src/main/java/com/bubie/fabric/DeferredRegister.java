package com.bubie.fabric;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The same way of declaring registry entries as the NeoForge branch, so both read alike. Entries are made and put in
 * the registry, in the order they were declared, when {@link #register()} is called from the mod's initializer.
 */
public class DeferredRegister<T> {
    private final ResourceKey<? extends Registry<T>> key;
    protected final String namespace;
    private final List<DeferredHolder<T, ? extends T>> entries = new ArrayList<>();

    protected DeferredRegister(ResourceKey<? extends Registry<T>> key, String namespace) {
        this.key = key;
        this.namespace = namespace;
    }

    public static <T> DeferredRegister<T> create(ResourceKey<? extends Registry<T>> key, String namespace) {
        return new DeferredRegister<>(key, namespace);
    }

    public static Items createItems(String namespace) {
        return new Items(namespace);
    }

    public static Blocks createBlocks(String namespace) {
        return new Blocks(namespace);
    }

    public <I extends T> DeferredHolder<T, I> register(String name, Supplier<? extends I> factory) {
        return add(new DeferredHolder<>(id(name), factory));
    }

    protected ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(namespace, name);
    }

    protected <H extends DeferredHolder<T, ? extends T>> H add(H holder) {
        entries.add(holder);
        return holder;
    }

    /** Makes every declared entry and registers it. */
    @SuppressWarnings("unchecked")
    public void register() {
        Registry<T> registry = (Registry<T>) BuiltInRegistries.REGISTRY.get(key.location());
        if (registry == null) throw new IllegalStateException("No registry " + key.location());
        for (DeferredHolder<T, ? extends T> entry : entries) entry.register(registry);
    }

    public static final class Items extends DeferredRegister<Item> {
        private Items(String namespace) {
            super(Registries.ITEM, namespace);
        }

        @Override
        public <I extends Item> DeferredItem<I> register(String name, Supplier<? extends I> factory) {
            return add(new DeferredItem<>(id(name), factory));
        }

        public DeferredItem<BlockItem> registerSimpleBlockItem(DeferredBlock<? extends Block> block) {
            return register(block.getId().getPath(), () -> new BlockItem(block.get(), new Item.Properties()));
        }
    }

    public static final class Blocks extends DeferredRegister<Block> {
        private Blocks(String namespace) {
            super(Registries.BLOCK, namespace);
        }

        @Override
        public <I extends Block> DeferredBlock<I> register(String name, Supplier<? extends I> factory) {
            return add(new DeferredBlock<>(id(name), factory));
        }
    }
}
