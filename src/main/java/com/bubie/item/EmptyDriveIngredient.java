package com.bubie.item;

import com.bubie.Bubie;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredient;
import net.fabricmc.fabric.api.recipe.v1.ingredient.CustomIngredientSerializer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Matches only an empty Hard Drive (no items stored on it), so crafting a Bubie never swallows cargo.
 */
public final class EmptyDriveIngredient implements CustomIngredient {
    public static final EmptyDriveIngredient INSTANCE = new EmptyDriveIngredient();
    public static final CustomIngredientSerializer<EmptyDriveIngredient> SERIALIZER = new CustomIngredientSerializer<>() {
        @Override
        public ResourceLocation getIdentifier() {
            return Bubie.id("empty_drive");
        }

        @Override
        public EmptyDriveIngredient read(JsonObject json) {
            return INSTANCE;
        }

        @Override
        public void write(JsonObject json, EmptyDriveIngredient ingredient) {
        }

        @Override
        public EmptyDriveIngredient read(FriendlyByteBuf buffer) {
            return INSTANCE;
        }

        @Override
        public void write(FriendlyByteBuf buffer, EmptyDriveIngredient ingredient) {
        }
    };

    private EmptyDriveIngredient() {
    }

    @Override
    public boolean test(ItemStack stack) {
        return stack.is(Bubie.HARD_DRIVE.get()) && !DriveItem.hasContents(stack);
    }

    @Override
    public List<ItemStack> getMatchingStacks() {
        return List.of(new ItemStack(Bubie.HARD_DRIVE.get()));
    }

    @Override
    public boolean requiresTesting() {
        return true;
    }

    @Override
    public CustomIngredientSerializer<?> getSerializer() {
        return SERIALIZER;
    }
}
