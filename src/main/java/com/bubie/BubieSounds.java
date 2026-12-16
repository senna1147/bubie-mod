package com.bubie;

import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Custom retro CRT robot sounds for the Bubie (synthesized via tools/gen_sounds.py). */
public final class BubieSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, Bubie.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> BOOT = reg("bubie.boot");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHUTDOWN = reg("bubie.shutdown");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHIRP_HAPPY = reg("bubie.chirp_happy");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHIRP_IDLE = reg("bubie.chirp_idle");
    public static final DeferredHolder<SoundEvent, SoundEvent> ERROR = reg("bubie.error");
    public static final DeferredHolder<SoundEvent, SoundEvent> HURT = reg("bubie.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHARGE = reg("bubie.charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHIP_INSTALL = reg("bubie.chip_install");
    public static final DeferredHolder<SoundEvent, SoundEvent> PACK_UP = reg("bubie.pack_up");
    public static final DeferredHolder<SoundEvent, SoundEvent> STEP = reg("bubie.step");
    public static final DeferredHolder<SoundEvent, SoundEvent> PURR = reg("bubie.purr");
    public static final DeferredHolder<SoundEvent, SoundEvent> ALERT = reg("bubie.alert");
    public static final DeferredHolder<SoundEvent, SoundEvent> STARTLE = reg("bubie.startle");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHAT = reg("bubie.chat");

    private BubieSounds() {
    }

    private static DeferredHolder<SoundEvent, SoundEvent> reg(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(Bubie.id(name)));
    }
}
