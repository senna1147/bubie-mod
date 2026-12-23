package com.bubie.compat;

import com.bubie.entity.BubieEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Base Blueprint, which plans what a Bubie Builder builds, has no Fabric version: here it is never there, so the
 * Builder job is not offered. The rest of the mod asks this class the same questions as on NeoForge; once Base
 * Blueprint is on Fabric, bring back this class (with BlueprintHelper and BlueprintDemo) from the main branch.
 */
public final class BlueprintCompat {
    /** One block of the plan, in the order Base Blueprint builds (foundation up, then floor, walls, roof). */
    public record Step(BlockPos pos, Block block) {
    }

    private BlueprintCompat() {
    }

    public static boolean loaded() {
        return false;
    }

    public static boolean isBlueprint(ItemStack stack) {
        return false;
    }

    public static void handOver(BubieEntity bubie, Player player, ItemStack stack) {
    }

    /** What is still left to place. */
    public static List<Step> plan(BubieEntity bubie) {
        return List.of();
    }

    /** What the client draws as see-through blocks. */
    public static List<Step> ghost(BubieEntity bubie) {
        return List.of();
    }
}
