package com.bubie.fabric;

import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

import java.util.function.Supplier;

/** One registry entry that is made when its {@link DeferredRegister} registers, and read with {@link #get()}. */
public class DeferredHolder<R, T extends R> implements Supplier<T> {
    private final Identifier id;
    private Supplier<? extends T> factory;
    private T value;

    protected DeferredHolder(Identifier id, Supplier<? extends T> factory) {
        this.id = id;
        this.factory = factory;
    }

    void register(Registry<R> registry) {
        T made = factory.get();
        factory = null;
        value = made;
        Registry.register(registry, id, made);
    }

    public Identifier getId() {
        return id;
    }

    @Override
    public T get() {
        if (value == null) throw new IllegalStateException(id + " is not registered yet");
        return value;
    }
}
