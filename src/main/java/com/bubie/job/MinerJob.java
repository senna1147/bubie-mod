package com.bubie.job;

import com.bubie.entity.BubieEntity;
import com.bubie.entity.MineMode;
import com.bubie.entity.WorkArea;
import com.bubie.fabric.Tags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Miner. VEIN: mines ores in the area that are open to the air (each one mined opens the next, so whole veins go).
 * TUNNEL: digs a 1×2 tunnel at the bottom of the area ({@link TunnelPlan}: the way it was drawn in the 3D view, or
 * along the long side), with side branches every 4 blocks (branch mining), takes every ore it uncovers along the way,
 * and lights the tunnel with torches it carries.
 * Which ores it can take depends on the pickaxe it holds; ores come from the c:ores tag, so modded ores count.
 */
public class MinerJob extends Job {
    private static final int MAX_VEIN_QUEUE = 128;

    private final MineMode mode;
    private final List<BlockPos> plan = new ArrayList<>();
    private final Set<BlockPos> planned = new HashSet<>();
    private final Set<BlockPos> torchSpots = new HashSet<>();
    private final ArrayDeque<BlockPos> ores = new ArrayDeque<>();
    private int planIndex;

    public MinerJob(BubieEntity bubie, WorkArea area, MineMode mode) {
        super(bubie, area);
        this.mode = mode;
        if (mode == MineMode.TUNNEL) buildPlan();
    }

    @Override
    public boolean isDone() {
        return tunnelDone();
    }

    public boolean tunnelDone() {
        return mode == MineMode.TUNNEL && planIndex >= plan.size() && ores.isEmpty();
    }

    private void buildPlan() {
        TunnelPlan tunnel = TunnelPlan.of(area, bubie.getTunnelDir());
        for (BlockPos floor : tunnel.floors()) addCell(floor);
        torchSpots.addAll(tunnel.torches());
    }

    /** Upper block first, so gravel above can't fall into the gap the Bubie stands in. */
    private void addCell(BlockPos floor) {
        for (BlockPos pos : new BlockPos[]{floor.above(), floor}) {
            if (planned.add(pos)) plan.add(pos);
        }
    }

    private static boolean isOre(BlockState state) {
        return state.is(Tags.Blocks.ORES);
    }

    private boolean exposed(ServerLevel level, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            BlockState side = level.getBlockState(pos.relative(dir));
            if (side.isAir() || !side.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    @Override
    public boolean isTarget(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || !state.getFluidState().isEmpty() || state.getDestroySpeed(level, pos) < 0) return false;
        if (isOre(state)) return mode == MineMode.TUNNEL || exposed(level, pos);
        // tunnel blocks: anything in the way that isn't a block entity
        return mode == MineMode.TUNNEL && planned.contains(pos) && !state.hasBlockEntity()
                && !state.getCollisionShape(level, pos).isEmpty(); // torches and grass can stay
    }

    @Override
    public BlockPos next(JobRunner runner) {
        if (mode == MineMode.VEIN) return runner.scanNext();
        ServerLevel level = (ServerLevel) bubie.level();
        while (!ores.isEmpty()) {
            BlockPos ore = ores.peek();
            if (isOre(level.getBlockState(ore)) && !runner.isBlacklisted(ore)) return ore;
            ores.poll();
        }
        while (planIndex < plan.size()) {
            BlockPos pos = plan.get(planIndex);
            if (isTarget(level, pos, level.getBlockState(pos))) {
                return runner.isBlacklisted(pos) ? JobRunner.NOTHING : pos; // waits (e.g. for a pickaxe)
            }
            planIndex++;
            lightUp(level, pos);
        }
        return JobRunner.NOTHING;
    }

    @Override
    public boolean perform(ServerLevel level, BlockPos pos, BlockState state, ItemStack tool) {
        if (!super.perform(level, pos, state, tool)) {
            ores.remove(pos);
            return false;
        }
        if (mode == MineMode.TUNNEL) {
            ores.remove(pos);
            // ores uncovered around this block join the queue (whole veins, one block at a time)
            for (Direction dir : Direction.values()) {
                BlockPos side = pos.relative(dir);
                if (ores.size() < MAX_VEIN_QUEUE && !ores.contains(side) && isOre(level.getBlockState(side))) ores.add(side);
            }
            lightUp(level, pos);
        }
        return true;
    }

    private void lightUp(ServerLevel level, BlockPos pos) {
        if (!torchSpots.contains(pos) || !level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()) return;
        ItemStack torch = bubie.takeOne(s -> s.is(Items.TORCH));
        if (!torch.isEmpty()) BlockBreaker.place(bubie, pos, torch);
        torchSpots.remove(pos);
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
