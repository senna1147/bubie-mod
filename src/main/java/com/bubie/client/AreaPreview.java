package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.WorkArea;
import com.bubie.item.ClipboardItem;
import com.bubie.job.TunnelPlan;
import com.bubie.job.WorldTargets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;

/**
 * Outlines in the world: with a clipboard in hand, the selection (amber), its chest (teal) and home (cream), plus the
 * areas of your Bubies nearby; and for ten seconds after "Show in world" in a Bubie menu, that Bubie area (all the
 * while in its 3D view, plus the block under the mouse).
 */
public final class AreaPreview {
    private AreaPreview() {
    }

    @Nullable
    private static ItemStack clipboard(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof ClipboardItem) return stack;
        }
        return null;
    }

    /** Once a tick, as gizmos: the game keeps drawing them every frame until the next tick. */
    static void onTick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        ItemStack clipboard = clipboard(player);
        long now = mc.level.getGameTime();

        if (clipboard != null) {
            ClipboardItem.Selection s = ClipboardItem.read(clipboard);
            if (s.dimension().equals(mc.level.dimension().identifier().toString())) {
                WorkArea area = s.area();
                if (area != null) box(area.box(), 0.96F, 0.75F, 0.41F, 1.0F);
                else if (s.a() != null) box(new AABB(s.a()), 0.96F, 0.75F, 0.41F, 1.0F);
                if (s.chest() != null) box(new AABB(s.chest()).inflate(0.02), 0.36F, 0.75F, 0.75F, 1.0F);
                if (s.home() != null) box(new AABB(s.home()).inflate(0.03), 1.0F, 0.98F, 0.93F, 1.0F);
            }
        }
        for (BubieEntity bubie : mc.level.getEntitiesOfClass(BubieEntity.class, player.getBoundingBox().inflate(64))) {
            boolean shown = bubie.previewUntil > now;
            if (!shown && (clipboard == null || !bubie.isOwnedBy(player))) continue;
            WorkArea area = bubie.getWorkArea();
            float a = shown ? 1.0F : 0.45F;
            if (area != null) box(area.box().inflate(0.01), 0.95F, 0.91F, 0.84F, a);
            BlockPos chest = bubie.getChest();
            if (shown && chest != null) box(new AABB(chest).inflate(0.02), 0.36F, 0.75F, 0.75F, 1.0F);
            BlockPos home = bubie.getHome();
            if (shown && home != null) box(new AABB(home).inflate(0.03), 1.0F, 0.98F, 0.93F, 1.0F);
        }
        // the 3D "Show in world" view: the block under the mouse, thicker, in the colour of what a click would make it
        BlockPos hovered = OrbitCamera.hovered();
        if (hovered != null && OrbitCamera.phase() == OrbitCamera.Phase.ORBIT) {
            int kind = OrbitCamera.hoveredKind();
            float r = kind == WorldTargets.CHEST ? 0.36F : kind == WorldTargets.HOME ? 1.0F : 0.55F;
            float g = kind == WorldTargets.CHEST ? 0.75F : kind == WorldTargets.HOME ? 0.98F : 0.52F;
            float b = kind == WorldTargets.CHEST ? 0.75F : kind == WorldTargets.HOME ? 0.93F : 0.5F;
            float a = kind >= 0 ? 1.0F : 0.6F;
            Gizmos.cuboid(new AABB(hovered).inflate(0.04), GizmoStyle.stroke(ARGB.colorFromFloat(a, r, g, b), 4.0F));
        }
        // the area being drawn in the 3D view, in the Clipboard's amber; a Miner's tunnel as the tunnel itself
        WorkArea draft = OrbitCamera.isActive() ? AreaDraft.area() : null;
        TunnelPlan tunnel = OrbitCamera.isActive() ? AreaDraft.plan() : null;
        if (tunnel != null) {
            for (AABB segment : tunnel.segments()) box(segment.inflate(0.02), 0.96F, 0.75F, 0.41F, 1.0F);
            if (!tunnel.floors().isEmpty()) {
                // the way in, brighter
                box(new AABB(tunnel.floors().get(0)).expandTowards(0, 1, 0).inflate(0.08), 1.0F, 0.98F, 0.93F, 1.0F);
            }
        } else if (draft != null) {
            box(draft.box().inflate(0.02), 0.96F, 0.75F, 0.41F, 1.0F);
        }

        // in the 3D view the area also shows through the ground, so the bottom of a pit, or a tunnel, can be seen
        if (OrbitCamera.isActive()) {
            BubieEntity shown = OrbitCamera.bubie();
            if (tunnel != null) {
                for (AABB segment : tunnel.segments()) through(segment.inflate(0.02), 0.96F, 0.75F, 0.41F, 0.45F);
            } else {
                WorkArea area = draft != null ? draft : shown != null ? shown.getWorkArea() : null;
                if (area != null) {
                    float r = draft != null ? 0.96F : 0.95F, g = draft != null ? 0.75F : 0.91F, b = draft != null ? 0.41F : 0.84F;
                    through(area.box().inflate(0.02), r, g, b, 0.35F);
                }
            }
        }
    }

    /** Lines drawn over everything, without the depth test. */
    private static void through(AABB box, float r, float g, float b, float a) {
        Gizmos.cuboid(box, GizmoStyle.stroke(ARGB.colorFromFloat(a, r, g, b), 2.0F)).setAlwaysOnTop();
    }

    private static void box(AABB box, float r, float g, float b, float a) {
        Gizmos.cuboid(box, GizmoStyle.stroke(ARGB.colorFromFloat(a, r, g, b), 2.0F));
    }
}
