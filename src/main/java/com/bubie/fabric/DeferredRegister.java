package com.bubie.fabric;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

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

    public static Entities createEntities(String namespace) {
        return new Entities(namespace);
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

    protected Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(namespace, name);
    }

    protected <H extends DeferredHolder<T, ? extends T>> H add(H holder) {
        entries.add(holder);
        return holder;
    }

    /** Makes every declared entry and registers it. */
    @SuppressWarnings("unchecked")
    public void register() {
        Registry<T> registry = (Registry<T>) BuiltInRegistries.REGISTRY.getValue(key.identifier());
        if (registry == null) throw new IllegalStateException("No registry " + key.identifier());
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

        /** Items know their own id from the start now, so it goes into the properties first. */
        public <I extends Item> DeferredItem<I> registerItem(String name, Function<Item.Properties, I> make, UnaryOperator<Item.Properties> properties) {
            return register(name, () -> make.apply(properties.apply(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name))))));
        }

        public <I extends Item> DeferredItem<I> registerItem(String name, Function<Item.Properties, I> make) {
            return registerItem(name, make, p -> p);
        }

        public DeferredItem<BlockItem> registerSimpleBlockItem(DeferredBlock<? extends Block> block) {
            return registerItem(block.getId().getPath(), p -> new BlockItem(block.get(), p.useBlockDescriptionPrefix()), p -> p);
        }
    }

    public static final class Blocks extends DeferredRegister<Block> {
        private Blocks(String namespace) {
            super(Registries.BLOCK, namespace);
        }

        public <I extends Block> DeferredBlock<I> registerBlock(String name, Function<BlockBehaviour.Properties, I> make,
                                                                UnaryOperator<BlockBehaviour.Properties> properties) {
            return register(name, () -> make.apply(properties.apply(
                    BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id(name))))));
        }

        @Override
        public <I extends Block> DeferredBlock<I> register(String name, Supplier<? extends I> factory) {
            return add(new DeferredBlock<>(id(name), factory));
        }
    }

    public static final class Entities extends DeferredRegister<EntityType<?>> {
        private Entities(String namespace) {
            super(Registries.ENTITY_TYPE, namespace);
        }

        public <E extends Entity> DeferredHolder<EntityType<?>, EntityType<E>> registerEntityType(String name, EntityType.EntityFactory<E> make,
                MobCategory category, UnaryOperator<EntityType.Builder<E>> properties) {
            return register(name, () -> properties.apply(EntityType.Builder.of(make, category))
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, id(name))));
        }
    }
}
