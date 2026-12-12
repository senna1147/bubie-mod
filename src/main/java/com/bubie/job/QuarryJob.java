package com.bubie.job;

import com.bubie.entity.BubieEntity;
import com.bubie.entity.DigFilter;
import com.bubie.entity.WorkArea;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;

/**
 * The Digger (QUARRY in saves), layer by layer from the top. With "Everything" it digs out every natural block in the
 * area, leaving a staircase that winds down the walls so the Bubie (and you) can walk out; otherwise only the
 * materials turned on in its menu (sand, gravel, dirt, clay). Water and lava next to a block are plugged first with
 * cobblestone it keeps.
 */
public class QuarryJob extends Job {
    private final int filter;
    private final boolean everything;
    private final boolean stairs;
    private final int perimeter;

    public QuarryJob(BubieEntity bubie, WorkArea area, int filter) {
        super(bubie, area);
        this.filter = filter;
        everything = on(DigFilter.EVERYTHING);
        stairs = everything && area.sizeX() >= 3 && area.sizeZ() >= 3 && area.sizeY() >= 2;
        perimeter = 2 * (area.sizeX() + area.sizeZ()) - 4;
    }

    private boolean on(DigFilter f) {
        return (filter & f.bit()) != 0;
    }

    @Override
    public boolean layered() {
        return true;
    }

    @Override
    public boolean isTarget(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || !state.getFluidState().isEmpty()) return false;
        if (state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0) return false;
        if (everything) return !isProtected(pos);
        if (state.getBlock() instanceof BrushableBlock) return false; // suspicious sand/gravel: archaeology
        if (on(DigFilter.SAND) && (state.is(BlockTags.SAND) || state.is(Tags.Blocks.SANDS))) return true;
        if (on(DigFilter.GRAVEL) && (state.is(Blocks.GRAVEL) || state.is(Tags.Blocks.GRAVELS))) return true;
        if (on(DigFilter.DIRT) && (state.is(BlockTags.DIRT) || state.is(Blocks.DIRT_PATH))) return true;
        return on(DigFilter.CLAY) && state.is(Blocks.CLAY);
    }

    /** One step per layer, each next to the one above it, walking round the edge of the area. */
    @Override
    public boolean isProtected(BlockPos pos) {
        if (!stairs) return false;
        int layer = area.max().getY() - pos.getY();
        int[] cell = perimeterCell(Math.floorMod(layer, perimeter));
        return pos.getX() == area.min().getX() + cell[0] && pos.getZ() == area.min().getZ() + cell[1];
    }

    private int[] perimeterCell(int p) {
        int w = area.sizeX(), d = area.sizeZ();
        if (p < w) return new int[]{p, 0};
        p -= w;
        if (p < d - 1) return new int[]{w - 1, p + 1};
        p -= d - 1;
        if (p < w - 1) return new int[]{w - 2 - p, d - 1};
        p -= w - 1;
        return new int[]{0, d - 2 - p};
    }

    @Override
    public boolean keepsTools() {
        return true;
    }

    @Override
    public int keep(ItemStack stack) {
        if (stack.is(Items.TORCH)) return 64;
        return isFiller(stack) ? 64 : 0;
    }
}
