package com.bubie;

import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Custom retro CRT robot sounds for the Bubie (synthesized via tools/gen_sounds.py). */
public final class BubieSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, Bubie.MOD_ID);

    public static final RegistryObject<SoundEvent> BOOT = reg("bubie.boot");
    public static final RegistryObject<SoundEvent> SHUTDOWN = reg("bubie.shutdown");
    public static final RegistryObject<SoundEvent> CHIRP_HAPPY = reg("bubie.chirp_happy");
    public static final RegistryObject<SoundEvent> CHIRP_IDLE = reg("bubie.chirp_idle");
    public static final RegistryObject<SoundEvent> ERROR = reg("bubie.error");
    public static final RegistryObject<SoundEvent> HURT = reg("bubie.hurt");
    public static final RegistryObject<SoundEvent> CHARGE = reg("bubie.charge");
    public static final RegistryObject<SoundEvent> CHIP_INSTALL = reg("bubie.chip_install");
    public static final RegistryObject<SoundEvent> PACK_UP = reg("bubie.pack_up");
    public static final RegistryObject<SoundEvent> STEP = reg("bubie.step");
    public static final RegistryObject<SoundEvent> PURR = reg("bubie.purr");
    public static final RegistryObject<SoundEvent> ALERT = reg("bubie.alert");
    public static final RegistryObject<SoundEvent> STARTLE = reg("bubie.startle");
    public static final RegistryObject<SoundEvent> CHAT = reg("bubie.chat");

    private BubieSounds() {
    }

    private static RegistryObject<SoundEvent> reg(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(Bubie.id(name)));
    }
}
