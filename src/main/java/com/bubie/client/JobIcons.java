package com.bubie.client;

import com.bubie.entity.JobType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.EnumMap;
import java.util.Map;

/** The picture of each job in the menu: a plain Minecraft item that says what the job does, so no text is needed to pick one. */
public final class JobIcons {
    private static final Map<JobType, ItemStack> ICONS = new EnumMap<>(JobType.class);

    private JobIcons() {
    }

    public static ItemStack of(JobType job) {
        return ICONS.computeIfAbsent(job, j -> new ItemStack(item(j)));
    }

    private static Item item(JobType job) {
        return switch (job) {
            case NONE -> Items.LEAD;
            case LUMBERJACK -> Items.IRON_AXE;
            case DIGGER, QUARRY -> Items.IRON_SHOVEL;
            case FARMER -> Items.IRON_HOE;
            case MINER -> Items.IRON_PICKAXE;
            case COLLECTOR -> Items.HOPPER;
            case BUILDER -> Items.BRICKS;
            case COURIER -> Items.CHEST;
            case GUARD -> Items.IRON_SWORD;
            case RANCHER -> Items.SHEARS;
            case DUMMY -> Items.TARGET;
        };
    }
}
