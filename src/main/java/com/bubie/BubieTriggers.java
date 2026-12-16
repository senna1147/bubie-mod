package com.bubie;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.advancements.triggers.CriterionTrigger;
import net.minecraft.advancements.triggers.SimpleCriterionTrigger;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Optional;

/** Single lightweight criterion trigger (`bubie:action`) powering the Bubie advancement tree. */
public final class BubieTriggers extends SimpleCriterionTrigger<BubieTriggers.Instance> {
    public static final DeferredRegister<CriterionTrigger<?>> TRIGGERS =
            DeferredRegister.create(Registries.TRIGGER_TYPE, Bubie.MOD_ID);

    public static final DeferredHolder<CriterionTrigger<?>, BubieTriggers> ACTION =
            TRIGGERS.register("action", BubieTriggers::new);

    @Override
    public Codec<Instance> codec() {
        return Instance.CODEC;
    }

    public static void grant(ServerPlayer player, String action) {
        if (player == null) return;
        ACTION.get().trigger(player, inst -> inst.action().equals(action));
    }

    public record Instance(Optional<Holder<LootItemCondition>> player, String action) implements SimpleInstance {
        public static final Codec<Instance> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                LootItemCondition.CODEC.optionalFieldOf("player").forGetter(Instance::player),
                Codec.STRING.fieldOf("action").forGetter(Instance::action)
        ).apply(inst, Instance::new));
    }
}
