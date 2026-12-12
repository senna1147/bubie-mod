package com.bubie.client;

import com.bubie.entity.BubieEntity;
import com.bubie.entity.JobType;
import com.bubie.entity.WorkArea;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;

/**
 * The work area being drawn in the 3D "Show in world" view (Shift + drag on the ground): a box around the ground where
 * the drag started, in the job's usual shape. Only the pit jobs (Quarry, Digger) let the wheel change how deep it goes,
 * the one thing a rectangle on the ground can't show. Client only; the result is sent to the server, which checks it
 * again.
 */
public final class AreaDraft {
    /**
     * How a job's box stands around the ground: {@code below} layers from the ground block down (the ground counts),
     * {@code above} blocks over it. When {@code key} is set the wheel changes {@code below} (the depth).
     */
    public record Vertical(int below, int above, @Nullable String key) {
        public boolean editable() {
            return key != null;
        }

        public Vertical withBelow(int value) {
            return new Vertical(value, above, key);
        }
    }

    /** The defaults are those of the area a job takes around its chest (BubieEntity#areaAround). */
    public static Vertical defaults(JobType job) {
        return switch (job) {
            case QUARRY -> new Vertical(16, 1, "bubie.ui.view.depth");
            // a Lumberjack fells whole trees from their bottom log, however tall: the height changes nothing
            case LUMBERJACK -> new Vertical(3, 24, null);
            default -> new Vertical(3, 5, null);
        };
    }

    /** Whether a job's area can be drawn here at all (the Builder works around its plan, not an area). */
    public static boolean drawable(JobType job) {
        return job != JobType.BUILDER && job.works();
    }

    @Nullable
    private static BlockPos a, b;
    private static int ground;
    private static Vertical vertical = defaults(JobType.COLLECTOR);
    private static Vertical base = vertical;
    /** Whether the player changed the depth in this view (then a new drag keeps it). */
    private static boolean touched;
    private static int maxSide = 32;
    private static boolean dragging;

    private AreaDraft() {
    }

    /**
     * At the start of the view: the area the Bubie works in now, so the wheel changes it right away. That is its marked
     * area, or else the one it takes around its chest or Station; changing that one marks it.
     */
    public static void begin(BubieEntity bubie, int maxAreaSide) {
        maxSide = Math.max(4, maxAreaSide);
        dragging = false;
        touched = false;
        JobType job = bubie.getJob();
        base = vertical = defaults(job);
        WorkArea current = bubie.getMarkedArea();
        if (current == null) current = bubie.getWorkArea();
        if (current == null || !drawable(job)) {
            a = b = null;
            return;
        }
        a = new BlockPos(current.min().getX(), 0, current.min().getZ());
        b = new BlockPos(current.max().getX(), 0, current.max().getZ());
        // read the ground and the depth back from the box, keeping the job's part above the ground
        ground = current.max().getY() - vertical.above();
        vertical = vertical.withBelow(Math.max(1, ground - current.min().getY() + 1));
        if (vertical.editable()) vertical = vertical.withBelow(clampBelow(vertical.below()));
    }

    public static void end() {
        a = b = null;
        dragging = false;
    }

    public static boolean exists() {
        return a != null && b != null;
    }

    public static boolean dragging() {
        return dragging;
    }

    /** Whether the wheel (and the corner's − and +) changes this area: a pit's depth. */
    public static boolean editable() {
        return vertical.editable();
    }

    /** The name of what the wheel changes, or null. */
    @Nullable
    public static String key() {
        return vertical.key();
    }

    /** What the wheel changes: the depth in layers. */
    public static int value() {
        return vertical.below();
    }

    public static int maxSide() {
        return maxSide;
    }

    /** Shift + press on a block: a new area starts there, on that block's height. */
    public static void press(BlockPos at) {
        a = b = at.atY(0);
        ground = at.getY();
        dragging = true;
        if (touched) return;
        vertical = base;
        if (vertical.editable()) vertical = vertical.withBelow(clampBelow(vertical.below()));
    }

    /** While dragging: the opposite corner follows the mouse, never past the largest side allowed. */
    public static void drag(BlockPos at) {
        if (!dragging || a == null) return;
        int dx = Mth.clamp(at.getX() - a.getX(), -(maxSide - 1), maxSide - 1);
        int dz = Mth.clamp(at.getZ() - a.getZ(), -(maxSide - 1), maxSide - 1);
        b = new BlockPos(a.getX() + dx, 0, a.getZ() + dz);
    }

    public static void release() {
        dragging = false;
    }

    /** One step of the wheel (or of − and +); returns whether it changed. */
    public static boolean step(int delta) {
        if (!vertical.editable()) return false;
        int next = clampBelow(vertical.below() + delta);
        if (next == vertical.below()) return false;
        vertical = vertical.withBelow(next);
        touched = true;
        return true;
    }

    /** The depth stays between 1 and what still fits the largest side with the part above the ground. */
    private static int clampBelow(int value) {
        return Mth.clamp(value, 1, Math.max(1, maxSide - vertical.above()));
    }

    /** The box as it would be sent, or null while there is none. */
    @Nullable
    public static WorkArea area() {
        if (a == null || b == null) return null;
        int bottom = ground - vertical.below() + 1;
        int top = ground + vertical.above();
        return WorkArea.of(new BlockPos(a.getX(), bottom, a.getZ()), new BlockPos(b.getX(), top, b.getZ()));
    }
}
