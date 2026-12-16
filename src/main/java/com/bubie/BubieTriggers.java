package com.bubie;

import com.google.gson.JsonObject;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.critereon.AbstractCriterionTriggerInstance;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.DeserializationContext;
import net.minecraft.advancements.critereon.SerializationContext;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;

/** Single lightweight criterion trigger (`bubie:action`) powering the Bubie advancement tree. */
public final class BubieTriggers extends SimpleCriterionTrigger<BubieTriggers.Instance> {
    public static final ResourceLocation ID = Bubie.id("action");
    private static BubieTriggers INSTANCE;

    public static void register() {
        if (INSTANCE == null) {
            INSTANCE = CriteriaTriggers.register(new BubieTriggers());
        }
    }

    public static void grant(ServerPlayer player, String action) {
        if (player == null || INSTANCE == null) return;
        INSTANCE.trigger(player, inst -> inst.action.equals(action));
    }

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    protected Instance createInstance(JsonObject json, ContextAwarePredicate player, DeserializationContext context) {
        return new Instance(player, GsonHelper.getAsString(json, "action", ""));
    }

    public static final class Instance extends AbstractCriterionTriggerInstance {
        final String action;

        public Instance(ContextAwarePredicate player, String action) {
            super(ID, player);
            this.action = action;
        }

        @Override
        public JsonObject serializeToJson(SerializationContext context) {
            JsonObject obj = super.serializeToJson(context);
            obj.addProperty("action", action);
            return obj;
        }
    }
}
