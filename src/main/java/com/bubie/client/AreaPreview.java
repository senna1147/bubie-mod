package com.bubie.client;

import com.bubie.entity.BubieEntity;
import com.bubie.entity.WorkArea;
import com.bubie.item.ClipboardItem;
import com.bubie.job.TunnelPlan;
import com.bubie.job.WorldTargets;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.OptionalDouble;

/**
 * Outlines in the world: with a clipboard in hand, the selection (amber), its chest (teal) and home (cream), plus the
 * areas of your Bubies nearby; and for ten seconds after "Show in world" in a Bubie menu, that Bubie area (all the
 * while in its 3D view, plus the block under the mouse).
 */
public final class AreaPreview {
    // Own buffer, flushed right here: Sodium and Iris wrap the shared one and may never draw lines put in it.
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));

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

    static void onRender(WorldRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        ItemStack clipboard = clipboard(player);
        long now = mc.level.getGameTime();

        Vec3 cam = context.camera().getPosition();
        PoseStack pose = context.matrixStack();
        VertexConsumer lines = BUFFERS.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        if (clipboard != null) {
            ClipboardItem.Selection s = ClipboardItem.read(clipboard);
            if (s.dimension().equals(mc.level.dimension().location().toString())) {
                WorkArea area = s.area();
                if (area != null) box(pose, lines, area.box(), 0.96F, 0.75F, 0.41F, 1.0F);
                else if (s.a() != null) box(pose, lines, new AABB(s.a()), 0.96F, 0.75F, 0.41F, 1.0F);
                if (s.chest() != null) box(pose, lines, new AABB(s.chest()).inflate(0.02), 0.36F, 0.75F, 0.75F, 1.0F);
                if (s.home() != null) box(pose, lines, new AABB(s.home()).inflate(0.03), 1.0F, 0.98F, 0.93F, 1.0F);
            }
        }
        for (BubieEntity bubie : mc.level.getEntitiesOfClass(BubieEntity.class, player.getBoundingBox().inflate(64))) {
            boolean shown = bubie.previewUntil > now;
            if (!shown && (clipboard == null || !bubie.isOwnedBy(player))) continue;
            WorkArea area = bubie.getWorkArea();
            float a = shown ? 1.0F : 0.45F;
            if (area != null) box(pose, lines, area.box().inflate(0.01), 0.95F, 0.91F, 0.84F, a);
            BlockPos chest = bubie.getChest();
            if (shown && chest != null) box(pose, lines, new AABB(chest).inflate(0.02), 0.36F, 0.75F, 0.75F, 1.0F);
            BlockPos home = bubie.getHome();
            if (shown && home != null) box(pose, lines, new AABB(home).inflate(0.03), 1.0F, 0.98F, 0.93F, 1.0F);
        }
        // the 3D "Show in world" view: the block under the mouse, thicker, in the colour of what a click would make it
        BlockPos hovered = OrbitCamera.hovered();
        if (hovered != null && OrbitCamera.phase() == OrbitCamera.Phase.ORBIT) {
            int kind = OrbitCamera.hoveredKind();
            float r = kind == WorldTargets.CHEST ? 0.36F : kind == WorldTargets.HOME ? 1.0F : 0.55F;
            float g = kind == WorldTargets.CHEST ? 0.75F : kind == WorldTargets.HOME ? 0.98F : 0.52F;
            float b = kind == WorldTargets.CHEST ? 0.75F : kind == WorldTargets.HOME ? 0.93F : 0.5F;
            float a = kind >= 0 ? 1.0F : 0.6F;
            for (int i = 0; i < 3; i++) box(pose, lines, new AABB(hovered).inflate(0.04 + i * 0.012), r, g, b, a);
        }
        // the area being drawn in the 3D view, in the Clipboard's amber; a Miner's tunnel as the tunnel itself
        WorkArea draft = OrbitCamera.isActive() ? AreaDraft.area() : null;
        TunnelPlan tunnel = OrbitCamera.isActive() ? AreaDraft.plan() : null;
        if (tunnel != null) {
            for (AABB segment : tunnel.segments()) box(pose, lines, segment.inflate(0.02), 0.96F, 0.75F, 0.41F, 1.0F);
            if (!tunnel.floors().isEmpty()) {
                // the way in, brighter
                box(pose, lines, new AABB(tunnel.floors().get(0)).expandTowards(0, 1, 0).inflate(0.08), 1.0F, 0.98F, 0.93F, 1.0F);
            }
        } else if (draft != null) {
            box(pose, lines, draft.box().inflate(0.02), 0.96F, 0.75F, 0.41F, 1.0F);
        }

        // in the 3D view the area also shows through the ground, so the bottom of a pit, or a tunnel, can be seen
        if (OrbitCamera.isActive()) {
            VertexConsumer through = BUFFERS.getBuffer(SeeThrough.LINES);
            BubieEntity shown = OrbitCamera.bubie();
            if (tunnel != null) {
                for (AABB segment : tunnel.segments()) box(pose, through, segment.inflate(0.02), 0.96F, 0.75F, 0.41F, 0.45F);
            } else {
                WorkArea area = draft != null ? draft : shown != null ? shown.getWorkArea() : null;
                if (area != null) {
                    float r = draft != null ? 0.96F : 0.95F, g = draft != null ? 0.75F : 0.91F, b = draft != null ? 0.41F : 0.84F;
                    box(pose, through, area.box().inflate(0.02), r, g, b, 0.35F);
                }
            }
        }
        pose.popPose();
        BUFFERS.endBatch();
    }

    /** Lines drawn over everything: the same as vanilla's lines, without the depth test and without writing depth. */
    private static final class SeeThrough extends RenderType {
        static final RenderType LINES = create("bubie_lines_see_through", DefaultVertexFormat.POSITION_COLOR_NORMAL,
                VertexFormat.Mode.LINES, 1536, false, false, RenderType.CompositeState.builder()
                        .setShaderState(RENDERTYPE_LINES_SHADER)
                        .setLineState(new RenderStateShard.LineStateShard(OptionalDouble.empty()))
                        .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setOutputState(ITEM_ENTITY_TARGET)
                        .setWriteMaskState(COLOR_WRITE)
                        .setCullState(NO_CULL)
                        .setDepthTestState(NO_DEPTH_TEST)
                        .createCompositeState(false));

        private SeeThrough(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbling,
                           boolean sort, Runnable setup, Runnable clear) {
            super(name, format, mode, size, crumbling, sort, setup, clear);
        }
    }

    private static void box(PoseStack pose, VertexConsumer lines, AABB box, float r, float g, float b, float a) {
        LevelRenderer.renderLineBox(pose, lines, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, r, g, b, a);
    }
}
