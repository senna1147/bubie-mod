package com.bubie.client;

import com.bubie.entity.BubieEntity;
import com.bubie.entity.WorkArea;
import com.bubie.job.TunnelPlan;
import com.bubie.job.WorldTargets;
import com.bubie.network.PickAreaPayload;
import com.bubie.network.PickTargetPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * "Show in world": the camera leaves the player's head and orbits the Bubie's area ({@link OrbitCamera}). Dragging
 * turns it, Ctrl + wheel zooms, a click on a chest or a Bubie Station makes it the Bubie's chest or home, Shift + drag
 * on the ground draws a new work area ({@link AreaDraft}) whose depth the wheel sets (or the corner's - and +), and Esc
 * flies back. Drawn over the live world, in the same CRT viewfinder as the Bubie Cam.
 */
public class WorldViewScreen extends Screen {
    private static final int ARM = 20, T = 3, M = 6, BTN = 13;
    /** A press that moves less than this (in GUI pixels) is a click, not a drag. */
    private static final double CLICK_SLOP = 3.0;
    /** A depth change waits this long for the next one before it is sent (the wheel turns many steps at once). */
    private static final long SEND_DELAY_NS = 300_000_000L;

    private enum Press { NONE, CAMERA, AREA }

    private final BubieEntity bubie;
    private final int maxAreaSide;
    private boolean started;
    private double pressX, pressY, dragged;
    private Press press = Press.NONE;
    private long sendAt;
    /** The depth control's buttons, where they were last drawn ({@code minusX < 0}: not shown). */
    private int minusX = -1, plusX, buttonsY;

    public WorldViewScreen(BubieEntity bubie, int maxAreaSide) {
        super(Component.translatable("bubie.ui.show"));
        this.bubie = bubie;
        this.maxAreaSide = maxAreaSide;
    }

    @Override
    protected void init() {
        if (!started) {
            started = true;
            AreaDraft.begin(bubie, maxAreaSide);
            OrbitCamera.start(bubie);
        }
    }

    @Override
    public void tick() {
        if (sendAt != 0 && press != Press.AREA && System.nanoTime() >= sendAt) sendArea();
        if (started && !OrbitCamera.isActive() && minecraft != null) minecraft.gui.setScreen(null);
    }

    /** The live world is the background: no blur, no tint. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    private boolean orbiting() {
        return OrbitCamera.phase() == OrbitCamera.Phase.ORBIT;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (press != Press.CAMERA || dragged < CLICK_SLOP) OrbitCamera.pick(mouseX, mouseY, width, height);
        if (press == Press.AREA && OrbitCamera.hovered() != null) AreaDraft.drag(OrbitCamera.hovered());
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int w = width, h = height;
        for (int y = 0; y < h; y += 4) g.fill(0, y, w, y + 1, 0x0B000000);
        corners(g, w, h);
        minusX = -1;
        if (OrbitCamera.phase() == OrbitCamera.Phase.IN) return;

        // top left: whose view this is, and its chest and home as the server has them (synced, so a click shows here)
        int x = M + 24, y = M + 5;
        Component chest = place("bubie.ui.view.chest", bubie.getChest());
        Component home = place("bubie.ui.view.home", bubie.getHome());
        int cardW = Math.max(110, Math.max(font.width(chest), font.width(home)) + 8);
        g.fill(x - 4, y - 2, x + cardW - 4, y + 32, 0x881B181E);
        String name = font.plainSubstrByWidth(bubie.getDisplayName().getString(), cardW - 8);
        g.text(font, name, x, y, BubieUi.AMBER, false);
        g.text(font, chest, x, y + 11, bubie.getChest() == null ? BubieUi.AMBER_DARK : 0xFF5CBFBF, false);
        g.text(font, home, x, y + 21, bubie.getHome() == null ? BubieUi.AMBER_DARK : BubieUi.AMBER_LIGHT, false);

        drawAreaPanel(g, mouseX, mouseY);

        // next to the cursor: the size of the area being drawn, or what a click would do
        Component tip = null;
        int tipColor = BubieUi.AMBER_LIGHT;
        WorkArea draft = AreaDraft.area();
        if (press == Press.AREA && draft != null) {
            TunnelPlan plan = AreaDraft.plan();
            if (plan != null) {
                tip = Component.translatable("bubie.ui.view.drag_tunnel", tunnelLength(draft, plan), AreaDraft.value());
            } else if (AreaDraft.editable()) {
                tip = Component.translatable("bubie.ui.view.drag", draft.sizeX(), draft.sizeZ(),
                        Component.translatable(AreaDraft.key()), AreaDraft.value());
            } else {
                tip = Component.literal(draft.sizeX() + " × " + draft.sizeZ());
            }
        } else if (orbiting() && press != Press.CAMERA && OrbitCamera.hovered() != null && OrbitCamera.hoveredKind() >= 0) {
            boolean near = OrbitCamera.inReach();
            tip = !near ? Component.translatable("bubie.ui.view.too_far")
                    : Component.translatable(OrbitCamera.hoveredKind() == WorldTargets.HOME ? "bubie.ui.view.pick_home" : "bubie.ui.view.pick_chest");
            if (!near) tipColor = BubieUi.RED;
        }
        if (tip != null) {
            int tw = font.width(tip);
            int tx = Math.min(mouseX + 12, w - tw - 6), ty = Math.max(mouseY - 14, 4);
            g.fill(tx - 4, ty - 2, tx + tw + 4, ty + 10, 0xCC1B181E);
            g.text(font, tip, tx, ty, tipColor, false);
        }

        // bottom: how it works
        String hintKey = !AreaDraft.drawable(bubie.getJob()) ? "bubie.ui.view.hint"
                : AreaDraft.isTunnel() ? "bubie.ui.view.hint_tunnel"
                : AreaDraft.editable() ? "bubie.ui.view.hint_area" : "bubie.ui.view.hint_area_box";
        Component hint = Component.translatable(hintKey);
        List<FormattedCharSequence> rows = font.split(hint, Math.max(120, w - 2 * (M + ARM + 150)));
        int hy = h - M - 4 - rows.size() * 10;
        for (FormattedCharSequence row : rows) {
            int hw = font.width(row), hx = (w - hw) / 2;
            g.fill(hx - 5, hy - 2, hx + hw + 5, hy + 9, 0x881B181E);
            g.text(font, row, hx, hy, BubieUi.AMBER_LIGHT, false);
            hy += 10;
        }
    }

    /**
     * Bottom right, once there is an area: its size, and what the wheel changes with − and + buttons. A pit's depth and
     * a tunnel's height are the things a rectangle on the ground can't show, so they get their own control; a tunnel
     * also says what ores are most common at its height.
     */
    private void drawAreaPanel(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        WorkArea draft = AreaDraft.area();
        if (draft == null) return;
        TunnelPlan plan = AreaDraft.plan();
        Component hint = minecraft != null && minecraft.level != null ? AreaDraft.oreHint(minecraft.level) : null;
        int pw = 140, ph = AreaDraft.editable() ? 42 : 22;
        if (hint != null) ph += 12;
        int px = width - M - 8 - pw, py = height - M - 30 - ph;
        g.fill(px, py, px + pw, py + ph, 0xCC1B181E);
        g.fill(px, py, px + pw, py + 1, BubieUi.AMBER_DARK);
        Component size = plan != null
                ? Component.translatable("bubie.ui.view.tunnel_size", tunnelLength(draft, plan), branchLength(draft, plan))
                : Component.translatable("bubie.ui.view.size", draft.sizeX() + "×" + draft.sizeY() + "×" + draft.sizeZ());
        g.text(font, font.plainSubstrByWidth(size.getString(), pw - 10), px + 6, py + 6, BubieUi.AMBER_LIGHT, false);
        if (!AreaDraft.editable() || AreaDraft.key() == null) return;

        int ry = py + 22;
        g.text(font, Component.translatable(AreaDraft.key()), px + 6, ry + 3, BubieUi.AMBER, false);
        minusX = px + pw - 6 - BTN * 2 - 30;
        plusX = px + pw - 6 - BTN;
        buttonsY = ry;
        smallButton(g, minusX, ry, "−", mouseX, mouseY);
        smallButton(g, plusX, ry, "+", mouseX, mouseY);
        String value = String.valueOf(AreaDraft.value());
        int vx = minusX + BTN + (plusX - minusX - BTN - font.width(value)) / 2;
        g.text(font, value, vx, ry + 3, BubieUi.AMBER_LIGHT, false);
        if (hint != null) g.text(font, font.plainSubstrByWidth(hint.getString(), pw - 10), px + 6, ry + 17, BubieUi.AMBER_DARK, false);
    }

    /** How long a tunnel's corridor is: the area's side along the way it goes. */
    private static int tunnelLength(WorkArea area, TunnelPlan plan) {
        return plan.forward().getAxis() == net.minecraft.core.Direction.Axis.X ? area.sizeX() : area.sizeZ();
    }

    /** How far its branches reach on each side (the wider one). */
    private static int branchLength(WorkArea area, TunnelPlan plan) {
        int width = plan.forward().getAxis() == net.minecraft.core.Direction.Axis.X ? area.sizeZ() : area.sizeX();
        return width - 1 - (width - 1) / 2;
    }

    private void smallButton(GuiGraphicsExtractor g, int x, int y, String label, int mouseX, int mouseY) {
        boolean hover = over(mouseX, mouseY, x, y);
        g.fill(x, y, x + BTN, y + BTN, hover ? BubieUi.AMBER : BubieUi.SCREEN_DEEP);
        g.fill(x, y, x + BTN, y + 1, BubieUi.AMBER_DARK);
        g.text(font, label, x + (BTN - font.width(label)) / 2 + 1, y + 3, hover ? BubieUi.SCREEN_DEEP : BubieUi.AMBER_LIGHT, false);
    }

    private static boolean over(double mx, double my, int x, int y) {
        return mx >= x && mx < x + BTN && my >= y && my < y + BTN;
    }

    private static Component place(String key, @Nullable BlockPos pos) {
        return Component.translatable(key, pos == null ? Component.translatable("bubie.ui.view.none")
                : Component.literal(pos.getX() + " " + pos.getY() + " " + pos.getZ()));
    }

    private void corners(GuiGraphicsExtractor g, int w, int h) {
        int c = BubieUi.AMBER;
        g.fill(M, M, M + ARM, M + T, c);
        g.fill(M, M, M + T, M + ARM, c);
        g.fill(w - M - ARM, M, w - M, M + T, c);
        g.fill(w - M - T, M, w - M, M + ARM, c);
        g.fill(M, h - M - T, M + ARM, h - M, c);
        g.fill(M, h - M - ARM, M + T, h - M, c);
        g.fill(w - M - ARM, h - M - T, w - M, h - M, c);
        g.fill(w - M - T, h - M - ARM, w - M, h - M, c);
    }

    // ---------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, doubleClick);
        if (minusX >= 0 && over(mx, my, minusX, buttonsY)) {
            changeDepth(-1);
            return true;
        }
        if (minusX >= 0 && over(mx, my, plusX, buttonsY)) {
            changeDepth(1);
            return true;
        }
        pressX = mx;
        pressY = my;
        dragged = 0;
        BlockPos at = OrbitCamera.hovered();
        if (event.hasShiftDown() && orbiting() && at != null && AreaDraft.drawable(bubie.getJob())) {
            press = Press.AREA;
            sendAt = 0;
            OrbitCamera.hold();
            AreaDraft.press(at);
        } else {
            press = Press.CAMERA;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        double mx = event.x(), my = event.y();
        if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT || press == Press.NONE) return super.mouseDragged(event, dx, dy);
        dragged = Math.max(dragged, Math.hypot(mx - pressX, my - pressY));
        if (press == Press.CAMERA && dragged >= CLICK_SLOP) OrbitCamera.rotate(dx, dy);
        if (press == Press.AREA) {
            OrbitCamera.pick(mx, my, width, height);
            if (OrbitCamera.hovered() != null) AreaDraft.drag(OrbitCamera.hovered());
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT || press == Press.NONE) return super.mouseReleased(event);
        Press was = press;
        press = Press.NONE;
        if (was == Press.AREA) {
            AreaDraft.release();
            sendArea();
        } else if (dragged < CLICK_SLOP) {
            choose();
        }
        return true;
    }

    /**
     * The wheel sets the depth (or height) of the area, whenever there is one whose depth can change; Ctrl + wheel
     * zooms. Without such an area the plain wheel zooms too.
     */
    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        double amount = scrollY != 0 ? scrollY : scrollX;
        if ((minecraft == null || !minecraft.hasControlDown()) && AreaDraft.exists() && AreaDraft.editable()) {
            changeDepth(amount > 0 ? 1 : amount < 0 ? -1 : 0);
        } else {
            OrbitCamera.zoom(amount);
        }
        return true;
    }

    private void changeDepth(int delta) {
        if (delta == 0 || !AreaDraft.step(delta)) return;
        OrbitCamera.hold();
        // while drawing, letting go of the button sends it; otherwise it goes once the wheel rests
        if (press != Press.AREA) sendAt = System.nanoTime() + SEND_DELAY_NS;
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.6F, 0.4F));
    }

    /** The drawn area goes to the server, which checks it again; the Bubie's outline follows once it is taken. */
    private void sendArea() {
        sendAt = 0;
        WorkArea area = AreaDraft.area();
        if (area == null || minecraft == null) return;
        if (!OrbitCamera.inReach()) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6F));
            return;
        }
        net.minecraft.core.Direction dir = AreaDraft.tunnelDir();
        ClientPacketDistributor.sendToServer(new PickAreaPayload(bubie.getId(), area.min(), area.max(),
                (byte) (dir == null ? -1 : dir.get3DDataValue())));
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    /** A click on a chest or a Station: the server checks it again and the card above shows the result. */
    private void choose() {
        if (minecraft == null || !orbiting()) return;
        BlockPos at = OrbitCamera.hovered();
        int kind = OrbitCamera.hoveredKind();
        if (at == null || kind < 0) return;
        if (!OrbitCamera.inReach()) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6F));
            return;
        }
        ClientPacketDistributor.sendToServer(new PickTargetPayload(bubie.getId(), kind, at));
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    /** Esc flies back to the player's eyes first; the screen closes itself when the camera is home. */
    @Override
    public void onClose() {
        if (sendAt != 0) sendArea();
        OrbitCamera.leave();
        if (!OrbitCamera.isActive() && minecraft != null) minecraft.gui.setScreen(null);
    }

    @Override
    public void removed() {
        if (sendAt != 0) sendArea();
        OrbitCamera.stop();
        AreaDraft.end();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
