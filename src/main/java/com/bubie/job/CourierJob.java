package com.bubie.job;

import com.bubie.block.StationBlockEntity;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.CourierMode;
import com.bubie.entity.JobType;
import com.bubie.entity.WorkArea;
import com.bubie.fabric.Capabilities;
import com.bubie.fabric.IItemHandler;
import com.bubie.fabric.ItemHandlerHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Courier: moves items between the containers of its area and its own chest. Two modes:
 * <p>
 * GATHER (the default) empties the containers inside its area (another Bubie's chest, a farm's hopper, a furnace's
 * output) into its own chest. When that chest is a Builder's, it carries only what the Builder's plan still needs.
 * Containers are read from below, like a hopper, so furnaces give their output and keep their fuel.
 * <p>
 * SORT turns it around, like a Copper Golem with Item Frames: it takes from its own chest and files each item into the
 * container the area has for it — the one whose Item Frame asks for that item first, then one that already holds it,
 * then an empty one. A container with an Item Frame of something else is never touched.
 */
public class CourierJob extends Job {
    /** How far to look for Builders that use the same chest. */
    private static final double BUILDER_RANGE = 96;
    private static final int RECHECK = 40;

    /** How many of one item a Sorter carries per trip (a Copper Golem's armful, and it reads well). */
    private static final int SORT_TRIP = 64;
    /** A container that refused a deposit is left alone for this long. */
    private static final int FULL_COOLDOWN = 200;
    /** Blocks inspected per tick while listing the containers of the area. */
    private static final int SCAN_BUDGET = 256;
    /** The list of containers is rebuilt at least this often. */
    private static final int RESCAN = 100;

    @Nullable
    private Map<Item, Integer> wanted;
    private long wantedAt = -RECHECK;

    // SORT: the containers of the area and what their Item Frames ask for, found a slice at a time
    private final List<BlockPos> containers = new ArrayList<>();
    private final Set<BlockPos> seenContainers = new HashSet<>();
    private final Map<BlockPos, List<ItemStack>> frames = new HashMap<>();
    private final Map<BlockPos, Long> refused = new HashMap<>();
    private boolean scanned;
    private boolean scanning;
    private long scannedAt;
    private int scanCursor, scanVolume;

    public CourierJob(BubieEntity bubie, WorkArea area) {
        super(bubie, area);
    }

    /** SORT: the chest is the source to take from, not the place everything goes. */
    public boolean isSorting() {
        return bubie.getCourierMode() == CourierMode.SORT;
    }

    @Override
    public boolean instant() {
        return true;
    }

    @Override
    public boolean plugsFluids() {
        return false;
    }

    @Override
    public boolean collectsItems() {
        return !isSorting(); // a Sorter does not chase loose items: it works from its chest
    }

    @Override
    public boolean isTarget(ServerLevel level, BlockPos pos, BlockState state) {
        if (isSorting()) {
            if (pos.equals(source())) return sourceHasSomething(level, pos);
            return destination(level, pos) != null && carriesSomethingFor(level, pos);
        }
        if (isDestination(level, pos, state)) return false;
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null || be instanceof StationBlockEntity) return false;
        IItemHandler source = source(level, pos);
        if (source == null) return false;
        for (int slot = 0; slot < source.getSlots(); slot++) {
            ItemStack stack = source.extractItem(slot, 64, true);
            if (!stack.isEmpty() && amountWanted(level, stack.getItem()) > 0) return true;
        }
        return false;
    }

    /** Its own chest (both halves of a double chest) and its station are where things go, never where they come from. */
    private boolean isDestination(ServerLevel level, BlockPos pos, BlockState state) {
        BlockPos chest = bubie.getChest();
        if (pos.equals(chest) || pos.equals(bubie.getHome())) return true;
        if (chest != null && state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            return pos.relative(ChestBlock.getConnectedDirection(state)).equals(chest);
        }
        return false;
    }

    @Nullable
    static IItemHandler source(ServerLevel level, BlockPos pos) {
        IItemHandler handler = Capabilities.items(level, pos, Direction.DOWN);
        return handler != null ? handler : Capabilities.items(level, pos, null);
    }

    /** Insert-side capability for sorting destinations (top/null, never bottom extract-only furnace output). */
    @Nullable
    static IItemHandler destinationHandler(ServerLevel level, BlockPos pos) {
        IItemHandler handler = Capabilities.items(level, pos, null);
        return handler != null ? handler : Capabilities.items(level, pos, Direction.UP);
    }

    /** Takes as much as it can carry (and the builder needs) from the container. */
    @Override
    public boolean perform(ServerLevel level, BlockPos pos, BlockState state, ItemStack tool) {
        if (isSorting()) {
            return pos.equals(source()) ? takeForSorting(level, pos) : sortInto(level, pos);
        }
        IItemHandler source = source(level, pos);
        if (source == null) return false;
        wantedAt = -RECHECK; // count again from scratch
        boolean took = false;
        for (int slot = 0; slot < source.getSlots(); slot++) {
            ItemStack peek = source.extractItem(slot, 64, true);
            if (peek.isEmpty()) continue;
            int want = Math.min(peek.getCount(), amountWanted(level, peek.getItem()));
            if (want <= 0) continue;
            ItemStack got = source.extractItem(slot, want, false);
            if (got.isEmpty()) continue;
            ItemStack rest = bubie.insert(got);
            if (rest.getCount() < got.getCount()) took = true;
            if (!rest.isEmpty()) {
                source.insertItem(slot, rest, false); // its storage is full: put the rest back
                break;
            }
            if (wanted != null) wanted.merge(got.getItem(), -got.getCount(), Integer::sum);
        }
        return took;
    }

    /**
     * How many of an item to carry. Everything, unless the chest belongs to Builders: then what their plans still
     * need, less what they carry, what the chest has and what this courier already holds.
     */
    private int amountWanted(ServerLevel level, Item item) {
        long now = level.getGameTime();
        if (now - wantedAt >= RECHECK) {
            wanted = builderNeeds(level);
            wantedAt = now;
        }
        if (wanted == null) return Integer.MAX_VALUE;
        return Math.max(0, wanted.getOrDefault(item, 0));
    }

    @Nullable
    private Map<Item, Integer> builderNeeds(ServerLevel level) {
        BlockPos chest = bubie.getChest();
        if (chest == null) return null;
        Map<Item, Integer> need = null;
        AABB around = new AABB(chest).inflate(BUILDER_RANGE);
        for (BubieEntity other : level.getEntitiesOfClass(BubieEntity.class, around,
                b -> b != bubie && b.getJob() == JobType.BUILDER && chest.equals(b.getChest()))) {
            if (need == null) need = new HashMap<>();
            Job job = other.runner().job();
            if (!(job instanceof BuilderJob builder)) continue;
            for (Map.Entry<Item, Integer> e : builder.shoppingList().entrySet()) {
                need.merge(e.getKey(), e.getValue() - other.count(e.getKey()), Integer::sum);
            }
        }
        if (need == null) return null;
        IItemHandler dest = Capabilities.items(level, chest, null);
        if (dest != null) {
            for (int slot = 0; slot < dest.getSlots(); slot++) {
                ItemStack s = dest.getStackInSlot(slot);
                if (!s.isEmpty() && need.containsKey(s.getItem())) need.merge(s.getItem(), -s.getCount(), Integer::sum);
            }
        }
        for (Map.Entry<Item, Integer> e : need.entrySet()) e.setValue(e.getValue() - bubie.count(e.getKey()));
        return need;
    }

    // ------------------------------------------------------------------ SORT

    /** Where a Sorter takes from: its own chest, or its Station when it has no chest. */
    @Nullable
    private BlockPos source() {
        BlockPos chest = bubie.getChest();
        return chest != null ? chest : bubie.getHome();
    }

    /** The other half of the source chest, when it is a double one. */
    private boolean isSourceHalf(ServerLevel level, BlockPos pos) {
        BlockPos src = source();
        if (src == null || pos.equals(src) || !level.isLoaded(src)) return false;
        BlockState state = level.getBlockState(src);
        if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return false;
        return pos.relative(ChestBlock.getConnectedDirection(state)).equals(src);
    }

    /**
     * The Item Frames stuck to a container ask it to hold those items (empty frames ask for nothing). A frame on
     * either half of a double chest counts for both halves.
     */
    static List<ItemStack> frameFilters(ServerLevel level, BlockPos pos) {
        List<BlockPos> parts = new ArrayList<>(2);
        parts.add(pos);
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            parts.add(pos.relative(ChestBlock.getConnectedDirection(state)));
        }
        List<ItemStack> out = new ArrayList<>();
        for (BlockPos part : parts) {
            for (ItemFrame frame : level.getEntitiesOfClass(ItemFrame.class, new AABB(part).inflate(1.1))) {
                if (frame.isRemoved() || frame.getItem().isEmpty()) continue;
                if (!frame.getPos().relative(frame.getDirection().getOpposite()).equals(part)) continue;
                out.add(frame.getItem().copy());
            }
        }
        return out;
    }

    /** The container at pos, if it is one a Sorter may put things into. */
    @Nullable
    private IItemHandler destination(ServerLevel level, BlockPos pos) {
        if (pos.equals(source()) || isSourceHalf(level, pos)) return null;
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null || be instanceof StationBlockEntity) return null;
        return destinationHandler(level, pos);
    }

    @Override
    @Nullable
    public BlockPos next(JobRunner runner) {
        if (!isSorting()) return super.next(runner);
        ServerLevel level = (ServerLevel) bubie.level();
        if (!scanContainers(level)) return null; // still listing the area: try again next tick
        long now = level.getGameTime();
        if (carrying()) {
            BlockPos best = pickDestination(level, now);
            return best == null ? JobRunner.NOTHING : best;
        }
        BlockPos src = source();
        if (src == null || !level.isLoaded(src)) return JobRunner.NOTHING;
        return sourceHasSomething(level, src) ? src : JobRunner.NOTHING;
    }

    /** Builds the list of containers of the area, a slice at a time (and again every couple of seconds). */
    private boolean scanContainers(ServerLevel level) {
        long now = level.getGameTime();
        if (scanned) {
            if (now - scannedAt < RESCAN) return true;
            startScan();
        } else if (!scanning) {
            startScan();
        }
        int sx = area.sizeX(), sz = area.sizeZ();
        long layer = (long) sx * sz;
        int budget = SCAN_BUDGET;
        while (budget-- > 0) {
            if (scanCursor >= scanVolume) {
                scanned = true;
                scanning = false;
                scannedAt = now;
                return true;
            }
            long i = scanCursor++;
            int y = (int) (i / layer);
            long r = i % layer;
            BlockPos pos = new BlockPos(area.min().getX() + (int) (r % sx), area.min().getY() + y,
                    area.min().getZ() + (int) (r / sx));
            if (!level.isLoaded(pos) || !seenContainers.add(pos.immutable())) continue;
            if (destination(level, pos) == null) continue;
            BlockPos imm = pos.immutable();
            BlockState st = level.getBlockState(imm);
            if (st.getBlock() instanceof ChestBlock && st.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                seenContainers.add(imm.relative(ChestBlock.getConnectedDirection(st)));
            }
            containers.add(imm);
            List<ItemStack> filters = frameFilters(level, imm);
            if (!filters.isEmpty()) frames.put(imm, filters);
        }
        return false;
    }

    private void startScan() {
        containers.clear();
        seenContainers.clear();
        frames.clear();
        scanCursor = 0;
        scanVolume = area.sizeX() * area.sizeY() * area.sizeZ();
        scanned = false;
        scanning = true;
    }

    private boolean carrying() {
        for (int i = 0; i < BubieEntity.STORAGE_SLOTS; i++) {
            if (!bubie.storage().getItem(i).isEmpty()) return true;
        }
        return false;
    }

    private List<ItemStack> carried() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < BubieEntity.STORAGE_SLOTS; i++) {
            ItemStack stack = bubie.storage().getItem(i);
            if (!stack.isEmpty()) out.add(stack);
        }
        return out;
    }

    /** Where the carried items should go: best rule first, then nearest. */
    @Nullable
    private BlockPos pickDestination(ServerLevel level, long now) {
        List<ItemStack> load = carried();
        BlockPos best = null;
        int bestRank = Integer.MAX_VALUE;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : containers) {
            if (isRefused(pos, now)) continue;
            IItemHandler handler = destinationHandler(level, pos);
            if (handler == null) continue;
            int rank = rank(handler, load, frames.getOrDefault(pos, List.of()));
            if (rank < 0 || rank > bestRank) continue;
            double d = bubie.distanceToSqr(Vec3.atCenterOf(pos));
            if (rank < bestRank || d < bestDist) {
                bestRank = rank;
                bestDist = d;
                best = pos;
            }
        }
        return best;
    }

    /**
     * How well a container suits the load: 1 when its Item Frame asks for one of the items, 2 when it already holds
     * one, 3 when it is empty and has no frame at all, -1 when none of the load belongs there or nothing fits.
     */
    private static int rank(IItemHandler handler, List<ItemStack> load, List<ItemStack> filters) {
        boolean framed = !filters.isEmpty();
        boolean empty = handlerEmpty(handler);
        int best = -1;
        for (ItemStack stack : load) {
            if (framed && !hasFrame(filters, stack)) continue;
            int r;
            if (hasFrame(filters, stack)) r = 1;
            else if (holds(handler, stack)) r = 2;
            else if (!framed && empty) r = 3;
            else continue;
            if (!canInsertAny(handler, stack)) continue;
            if (best == -1 || r < best) best = r;
            if (best == 1) return 1;
        }
        return best;
    }

    private static boolean canInsertAny(IItemHandler handler, ItemStack stack) {
        return ItemHandlerHelper.insertItemStacked(handler, stack.copyWithCount(1), true).isEmpty();
    }

    private static boolean hasFrame(List<ItemStack> filters, ItemStack stack) {
        for (ItemStack filter : filters) {
            if (ItemStack.isSameItem(filter, stack)) return true;
        }
        return false;
    }

    private static boolean holds(IItemHandler handler, ItemStack stack) {
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack in = handler.getStackInSlot(slot);
            if (!in.isEmpty() && ItemStack.isSameItemSameComponents(in, stack)) return true;
        }
        return false;
    }

    private static boolean handlerEmpty(IItemHandler handler) {
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            if (!handler.getStackInSlot(slot).isEmpty()) return false;
        }
        return true;
    }

    /** The source has at least one item the area has a home for. */
    private boolean sourceHasSomething(ServerLevel level, BlockPos pos) {
        IItemHandler handler = source(level, pos);
        if (handler == null) return false;
        long now = level.getGameTime();
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.extractItem(slot, 64, true);
            if (!stack.isEmpty() && hasDestination(level, stack, now)) return true;
        }
        return false;
    }

    private boolean hasDestination(ServerLevel level, ItemStack stack, long now) {
        List<ItemStack> one = List.of(stack);
        for (BlockPos pos : containers) {
            if (isRefused(pos, now)) continue;
            IItemHandler handler = destinationHandler(level, pos);
            if (handler != null && rank(handler, one, frames.getOrDefault(pos, List.of())) >= 0) return true;
        }
        return false;
    }

    /** Whether this container is somewhere any of the carried items belongs. */
    private boolean carriesSomethingFor(ServerLevel level, BlockPos pos) {
        IItemHandler handler = destinationHandler(level, pos);
        if (handler == null) return false;
        return rank(handler, carried(), frames.getOrDefault(pos, List.of())) >= 0;
    }

    private boolean isRefused(BlockPos pos, long now) {
        Long until = refused.get(pos);
        if (until == null) return false;
        if (until <= now) {
            refused.remove(pos);
            return false;
        }
        return true;
    }

    /** SORT: takes one kind of item its area can take from the source chest, an armful at a time. */
    private boolean takeForSorting(ServerLevel level, BlockPos pos) {
        IItemHandler handler = source(level, pos);
        if (handler == null) return false;
        long now = level.getGameTime();
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack peek = handler.extractItem(slot, SORT_TRIP, true);
            if (peek.isEmpty() || !hasDestination(level, peek, now)) continue;
            ItemStack got = handler.extractItem(slot, SORT_TRIP, false);
            if (got.isEmpty()) continue;
            ItemStack rest = bubie.insert(got);
            if (!rest.isEmpty()) handler.insertItem(slot, rest, false); // its storage is full: put the rest back
            return got.getCount() > rest.getCount();
        }
        return false;
    }

    /** SORT: files the load into this container, opening its lid, and remembers it when something did not fit. */
    private boolean sortInto(ServerLevel level, BlockPos pos) {
        IItemHandler handler = destinationHandler(level, pos);
        if (handler == null) return false;
        List<ItemStack> filters = frames.getOrDefault(pos, List.of());
        boolean moved = false, leftover = false;
        for (int i = 0; i < BubieEntity.STORAGE_SLOTS; i++) {
            ItemStack stack = bubie.storage().getItem(i);
            if (stack.isEmpty() || rank(handler, List.of(stack), filters) < 0) continue;
            ItemStack out = stack.copy();
            ItemStack rest = ItemHandlerHelper.insertItemStacked(handler, out, false);
            int sent = out.getCount() - rest.getCount();
            if (sent > 0) {
                stack.shrink(sent);
                moved = true;
            }
            if (!rest.isEmpty()) leftover = true;
        }
        if (moved) bubie.storage().setChanged();
        if (leftover) refused.put(pos.immutable(), level.getGameTime() + FULL_COOLDOWN);
        return moved;
    }
}
