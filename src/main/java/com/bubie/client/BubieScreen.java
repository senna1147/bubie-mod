package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.BubieClientConfig;
import com.bubie.entity.BubieEntity;
import com.bubie.entity.CourierMode;
import com.bubie.entity.DigFilter;
import com.bubie.entity.DamageLog;
import com.bubie.entity.JobType;
import com.bubie.entity.Mode;
import com.bubie.entity.Status;
import com.bubie.entity.WorkArea;
import com.bubie.compat.BlueprintCompat;
import com.bubie.item.ChipType;
import com.bubie.menu.BubieMenu;
import com.bubie.network.BubieCommandPayload;
import com.bubie.network.DummyLogPayload;
import com.bubie.network.RenamePayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.util.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The Bubie's menu. Left: a dark "screen" with four tabs (Job, Area, Status, DJ). Right: the Bubie's storage, its tool,
 * fuel and chips, and the player's inventory, on the casing themed after the Bubie.
 */
public class BubieScreen extends AbstractContainerScreen<BubieMenu> {
    /** Status first: the menu opens on the Bubie itself, with its mode one click away. */
    private enum Tab { STATUS, JOB, AREA, DJ }

    private static final int PANEL_X = 7, PANEL_Y = 7, PANEL_W = 108, PANEL_H = 214;
    private static Tab tab = Tab.STATUS;

    /** For the screenshot director. */
    static void selectTab(int index) {
        tab = Tab.values()[index];
    }

    private record Hit(int x, int y, int w, int h, Runnable action, Component tip) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private int mouseX, mouseY;

    public BubieScreen(BubieMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, BubieMenu.GRID_X + 162 + 7, 228);
        inventoryLabelX = BubieMenu.GRID_X;
        inventoryLabelY = BubieMenu.INV_Y - 11;
    }

    private void send(int command, int value) {
        BubieEntity bubie = menu.bubie();
        if (bubie != null) net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new BubieCommandPayload(bubie.getId(), command, value));
    }

    /** The window follows the shell colour of the Bubie it shows. */
    private BubieUi.Theme theme() {
        BubieEntity bubie = menu.bubie();
        return bubie != null ? BubieUi.Theme.of(bubie.getLook()) : BubieUi.Theme.DEFAULT;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        BubieMenu.djTabOpen = tab == Tab.DJ;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        // what a panel button does
        double rx = mouseX - leftPos, ry = mouseY - topPos;
        for (Hit hit : hits) {
            if (hit.tip() != null && hit.contains(rx, ry)) {
                g.setTooltipForNextFrame(font, font.split(hit.tip(), 170), mouseX, mouseY);
                break;
            }
        }
        // a hit in the Dummy's log, in full
        if (tab == Tab.JOB) {
            for (DummyRow row : dummyRows) {
                if (row.contains(rx, ry)) {
                    g.setTooltipForNextFrame(font, row.tip().stream().map(Component::getVisualOrderText).toList(), mouseX, mouseY);
                    break;
                }
            }
        }
        // what goes in an empty equipment slot
        if (hoveredSlot != null && !hoveredSlot.hasItem() && menu.getCarried().isEmpty()) {
            int index = hoveredSlot.index;
            String key = index == BubieMenu.TOOL ? "bubie.ui.hint.tool" : index == BubieMenu.FUEL ? "bubie.ui.hint.fuel"
                    : index == BubieMenu.DRIVE ? "bubie.ui.hint.drive"
                    : index >= BubieMenu.CHIPS && index < BubieMenu.DISC ? "bubie.ui.hint.chip"
                    : index == BubieMenu.DISC ? "bubie.ui.hint.disc" : null;
            if (key != null) g.setTooltipForNextFrame(font, font.split(Component.translatable(key), 160), mouseX, mouseY);
        }
    }

    private int chips(ChipType type) {
        int n = 0;
        for (int i = BubieMenu.CHIPS; i < BubieMenu.DISC; i++) {
            if (menu.getSlot(i).getItem().getItem() instanceof com.bubie.item.ChipItem chip && chip.type() == type) n++;
        }
        return n;
    }

    private int maxAreaSide() {
        return com.bubie.BubieConfig.AREA_SIZE.get() * (1 + chips(ChipType.RANGE));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
        super.extractBackground(g, mx, my, partialTick);
        int x = leftPos, y = topPos;
        BubieUi.casing(g, theme(), x, y, imageWidth, imageHeight);
        BubieUi.screen(g, theme(), x + PANEL_X, y + PANEL_Y, PANEL_W, PANEL_H);
        int open = menu.openSlots();
        for (int i = 0; i < BubieEntity.STORAGE_SLOTS; i++) {
            int sx = x + BubieMenu.GRID_X + (i % 9) * 18, sy = y + BubieMenu.GRID_Y + (i / 9) * 18;
            if (i < open) BubieUi.slot(g, theme(), sx, sy);
            else BubieUi.lockedSlot(g, theme(), sx, sy);
        }
        if (tab == Tab.DJ) BubieUi.slot(g, theme(), x + BubieMenu.DISC_X, y + BubieMenu.DISC_Y);
        BubieUi.slot(g, theme(), x + BubieMenu.GRID_X, y + BubieMenu.EQUIP_Y);
        BubieUi.slot(g, theme(), x + BubieMenu.GRID_X + 24, y + BubieMenu.EQUIP_Y);
        BubieUi.slot(g, theme(), x + BubieMenu.GRID_X + BubieMenu.DRIVE_X, y + BubieMenu.EQUIP_Y);
        for (int i = 0; i < BubieEntity.CHIP_SLOTS; i++) BubieUi.slot(g, theme(), x + BubieMenu.GRID_X + 72 + i * 18, y + BubieMenu.EQUIP_Y);
        for (int i = 0; i < 27; i++) BubieUi.slot(g, theme(), x + BubieMenu.GRID_X + (i % 9) * 18, y + BubieMenu.INV_Y + (i / 9) * 18);
        for (int i = 0; i < 9; i++) BubieUi.slot(g, theme(), x + BubieMenu.GRID_X + i * 18, y + BubieMenu.INV_Y + 58);
        BubieEntity bubie = menu.bubie();
        // energy bar
        if (bubie != null) {
            int bx = x + BubieMenu.GRID_X + 44, by = y + 126;
            BubieUi.bar(g, theme(), bx, by, 90, 5, bubie.energyFraction(), bubie.energyFraction() < 0.1F ? BubieUi.RED : theme().accent());
        }
    }

    // ------------------------------------------------------------- renaming (click the name over the storage)

    /** The name being typed; hidden unless renaming. */
    @Nullable
    private EditBox nameBox;

    @Override
    protected void init() {
        super.init();
        nameBox = new EditBox(font, leftPos + BubieMenu.GRID_X - 2, topPos + 4, 140, 13, Component.translatable("bubie.ui.rename"));
        nameBox.setMaxLength(BubieEntity.MAX_NAME);
        nameBox.setVisible(false);
        addRenderableWidget(nameBox);
    }

    private boolean renaming() {
        return nameBox != null && nameBox.isVisible();
    }

    private void startRename() {
        BubieEntity bubie = menu.bubie();
        if (bubie == null || nameBox == null) return;
        nameBox.setValue(bubie.hasCustomName() ? bubie.getCustomName().getString() : "");
        nameBox.setVisible(true);
        setFocused(nameBox);
        nameBox.setFocused(true);
    }

    private void endRename(boolean save) {
        if (!renaming()) return;
        BubieEntity bubie = menu.bubie();
        if (save && bubie != null) {
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new RenamePayload(bubie.getId(), nameBox.getValue()));
        }
        nameBox.setFocused(false);
        nameBox.setVisible(false);
        setFocused(null);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (renaming()) {
            // typing a name: Enter keeps it, Esc drops it, and no key closes the menu (E is the inventory key)
            if (event.isConfirmation()) endRename(true);
            else if (event.isEscape()) endRename(false);
            else nameBox.keyPressed(event);
            return true;
        }
        return super.keyPressed(event);
    }

    /** Its name now (it changes while the menu is open), with a pencil: click to rename. */
    private void drawName(GuiGraphicsExtractor g, @Nullable BubieEntity bubie) {
        if (renaming()) return;
        Component name = bubie != null ? bubie.getDisplayName() : title;
        g.text(font, name, BubieMenu.GRID_X, 7, theme().ink(), false);
        if (bubie == null) return;
        int w = font.width(name);
        boolean hover = hover(BubieMenu.GRID_X - 1, 5, w + 13, 11);
        g.text(font, "✎", BubieMenu.GRID_X + w + 4, 7, hover ? theme().accentDark() : theme().inkMuted(), false);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mx, int my) {
        drawName(g, menu.bubie());
        g.text(font, Component.translatable("bubie.ui.tool"), BubieMenu.GRID_X, BubieMenu.EQUIP_Y - 10, theme().inkSoft(), false);
        g.text(font, Component.translatable("bubie.ui.chips"), BubieMenu.GRID_X + 72, BubieMenu.EQUIP_Y - 10, theme().inkSoft(), false);
        g.text(font, Component.translatable("bubie.ui.energy"), BubieMenu.GRID_X, 124, theme().inkSoft(), false);
        g.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, theme().inkSoft(), false);
        BubieEntity bubie = menu.bubie();
        if (bubie != null) {
            String pct = Math.round(bubie.energyFraction() * 100) + "%";
            g.text(font, pct, BubieMenu.GRID_X + 162 - font.width(pct), 124, theme().inkSoft(), false);
            int open = menu.openSlots();
            if (open < BubieEntity.STORAGE_SLOTS) {
                int rowY = BubieMenu.GRID_Y + (open / 9) * 18 + 4;
                Component lock = Component.translatable(bubie.drive().isEmpty() ? "bubie.ui.locked.no_drive" : "bubie.ui.locked");
                g.text(font, lock, BubieMenu.GRID_X + (162 - font.width(lock)) / 2, rowY, theme().inkMuted(), false);
            }
        }
        hits.clear();
        if (bubie == null) return;
        if (!renaming()) {
            hits.add(new Hit(BubieMenu.GRID_X - 1, 5, font.width(bubie.getDisplayName()) + 13, 11, this::startRename,
                    Component.translatable("bubie.ui.rename.tip")));
        }
        drawModes(g, bubie);
        drawTabs(g);
        int cx = PANEL_X + 4, cy = PANEL_Y + 38;
        switch (tab) {
            case JOB -> drawJob(g, bubie, cx, cy);
            case AREA -> drawArea(g, bubie, cx, cy);
            case STATUS -> drawStatus(g, bubie, cx, cy);
            case DJ -> drawDj(g, bubie, cx, cy);
        }
    }

    // ------------------------------------------------------------- panel parts (coordinates relative to the GUI)

    private boolean hover(int x, int y, int w, int h) {
        int mx = mouseX - leftPos, my = mouseY - topPos;
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, Component text, boolean active, Runnable action) {
        button(g, x, y, w, h, text, active, action, null);
    }

    private void button(GuiGraphicsExtractor g, int x, int y, int w, int h, Component text, boolean active, Runnable action, Component tip) {
        BubieUi.button(g, theme(), font, x, y, w, h, text, active, hover(x, y, w, h));
        hits.add(new Hit(x, y, w, h, action, tip));
    }

    /**
     * A narrow button (the tab row, the mode row): the frame fills the width it is given and the label is shrunk just
     * enough to fit inside it, so a longer word (Trabalhar, Trabajar) never runs over its neighbours.
     */
    private void fittedButton(GuiGraphicsExtractor g, int x, int y, int w, int h, Component label, boolean active,
                              Runnable action, Component tip) {
        boolean hover = hover(x, y, w, h);
        BubieUi.button(g, theme(), font, x, y, w, h, Component.empty(), active, hover);
        int tw = font.width(label);
        float scale = tw > w - 4 ? (w - 4) / (float) tw : 1.0F;
        g.pose().pushMatrix();
        g.pose().translate(x + w / 2.0F, y + (h - 8 * scale) / 2.0F);
        g.pose().scale(scale, scale);
        int color = active ? theme().screenDeep() : hover ? theme().accentLight() : theme().accent();
        g.text(font, label, (int) (-tw / 2.0F), 0, color, false);
        g.pose().popMatrix();
        hits.add(new Hit(x, y, w, h, action, tip));
    }

    private static Component tip(String key, Object... args) {
        return Component.translatable("bubie.ui.tip." + key, args);
    }

    /** A tooltip over a spot of the panel that is not a button. */
    private void tipArea(int x, int y, int w, int h, Component tip) {
        hits.add(new Hit(x, y, w, h, null, tip));
    }

    /**
     * "Show in world": closes the menu and flies the camera out around the Bubie's area, where a click picks its chest
     * or Station (WorldViewScreen). With the 3D view off in the client config, only outlines it for ten seconds.
     */
    private void showInWorld(BubieEntity bubie) {
        if (!BubieClientConfig.WORLD_VIEW.get() || minecraft == null || minecraft.player == null) {
            preview(bubie);
            return;
        }
        minecraft.player.closeContainer();
        minecraft.gui.setScreen(new WorldViewScreen(bubie, maxAreaSide()));
    }

    /** Shows the work area in the world for ten seconds. */
    private static void preview(BubieEntity bubie) {
        bubie.previewUntil = bubie.level().getGameTime() + 200;
    }

    private void label(GuiGraphicsExtractor g, Component text, int x, int y) {
        g.text(font, text, x, y, theme().dim(), false);
    }

    private int paragraph(GuiGraphicsExtractor g, Component text, int x, int y, int color) {
        for (FormattedCharSequence line : font.split(text, PANEL_W - 8)) {
            g.text(font, line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    /** A how-to at the bottom of a tab, left out when it would run past the panel. */
    private void helpIfFits(GuiGraphicsExtractor g, Component help, int x, int y) {
        if (y + font.split(help, PANEL_W - 8).size() * 10 <= PANEL_Y + PANEL_H - 2) paragraph(g, help, x, y, theme().dim());
    }

    /** When a job was picked in this menu (the Work button lights up for a moment if it is not working yet). */
    private long jobPickedAt;

    /**
     * Follow / Stay / Work on top of every tab: what the Bubie does is the first thing you reach for, whichever tab is
     * open. Work is always there; without a job it is greyed out and a click opens the Job tab instead. The Miner works
     * by following: its Work is greyed out too, and a click sets it to follow.
     */
    private void drawModes(GuiGraphicsExtractor g, BubieEntity bubie) {
        int x = PANEL_X + 3, w = PANEL_W - 6, y = PANEL_Y + 4;
        JobType job = bubie.getJob();
        boolean hasJob = job.works(), miner = job == JobType.MINER;
        Mode[] modes = Mode.values();
        int bw = (w - (modes.length - 1)) / modes.length;
        // for a few seconds after a job is picked, the mode that puts it to work blinks
        Mode toWork = hasJob ? Mode.WORK : miner ? Mode.FOLLOW : null;
        boolean pulse = toWork != null && bubie.getMode() != toWork && Util.getMillis() - jobPickedAt < 4000
                && (Util.getMillis() / 300) % 2 == 0;
        for (int i = 0; i < modes.length; i++) {
            Mode mode = modes[i];
            int bx = x + i * (bw + 1), bwi = i == modes.length - 1 ? x + w - bx : bw;
            if (mode == Mode.WORK && !hasJob) {
                // greyed out: a click goes where a job is picked
                g.fill(bx, y, bx + bwi, y + 13, 0x30FFFFFF);
                Component label = Component.translatable(mode.key());
                int tw = font.width(label);
                float scale = tw > bwi - 4 ? (bwi - 4) / (float) tw : 1.0F;
                g.pose().pushMatrix();
                g.pose().translate(bx + bwi / 2.0F, y + (13 - 8 * scale) / 2.0F);
                g.pose().scale(scale, scale);
                g.text(font, label, -tw / 2, 0, theme().dim(), false);
                g.pose().popMatrix();
                if (miner) hits.add(new Hit(bx, y, bwi, 13, () -> send(BubieCommandPayload.SET_MODE, Mode.FOLLOW.ordinal()), tip("mode.work.miner")));
                else hits.add(new Hit(bx, y, bwi, 13, () -> tab = Tab.JOB, tip("mode.work.no_job")));
                continue;
            }
            fittedButton(g, bx, y, bwi, 13, Component.translatable(mode.key()),
                    bubie.getMode() == mode || mode == toWork && pulse, () -> send(BubieCommandPayload.SET_MODE, mode.ordinal()),
                    tip("mode." + mode.name().toLowerCase() + (mode == Mode.FOLLOW && minesWhileFollowing(bubie) ? ".miner" : "")));
        }
    }

    private void drawTabs(GuiGraphicsExtractor g) {
        // Tabs as wide as their labels plus a little air. Four words are wider than the panel in some languages, so
        // the whole row is shrunk together instead of letting the labels touch: same padding everywhere.
        Tab[] tabs = Tab.values();
        int n = tabs.length, gap = 1, pad = 4;
        Component[] labels = new Component[n];
        int text = 0;
        for (int i = 0; i < n; i++) {
            labels[i] = Component.translatable("bubie.ui.tab." + tabs[i].name().toLowerCase());
            text += font.width(labels[i]);
        }
        int avail = PANEL_W - 6 - (n - 1) * gap;
        int needed = text + n * pad * 2;
        float scale = Math.min(1.0F, avail / (float) needed);
        int x = PANEL_X + 3, left = avail;
        for (int i = 0; i < n; i++) {
            Tab t = tabs[i];
            int w = i == n - 1 ? left : Math.max(12, Math.round((font.width(labels[i]) + pad * 2) * scale));
            left -= w;
            fittedButton(g, x, PANEL_Y + 20, w, 13, labels[i], tab == t, () -> tab = t, null);
            x += w + gap;
        }
    }

    private static final int STAGE_H = 40, CELL_H = 20, COLS = 4;

    /** The Bubie the Job tab shows, made on the client and never added to the world. */
    @Nullable
    private BubieEntity stage;

    /** Every job the menu offers, in its order: no job first. The Builder only where Base Blueprint is installed. */
    private static List<JobType> pickable() {
        List<JobType> list = new ArrayList<>();
        JobType j = JobType.NONE;
        do {
            if (j != JobType.BUILDER || BlueprintCompat.loaded()) list.add(j);
            j = j.step(1);
        } while (j != JobType.NONE);
        return list;
    }

    /**
     * The Bubie, big and in 3D, wearing the hat of {@code job} and looking at the mouse. Hovering a job in the grid
     * shows it on the Bubie before it is picked.
     */
    private void drawStage(GuiGraphicsExtractor g, BubieEntity bubie, JobType job, int x, int y, int w, int h) {
        if (minecraft == null || minecraft.level == null) return;
        if (stage == null || stage.level() != minecraft.level) {
            stage = Bubie.BUBIE_ENTITY.get().create(minecraft.level, net.minecraft.world.entity.EntitySpawnReason.LOAD);
            if (stage == null) return;
        }
        stage.showAsItem(bubie.getLook(), job, bubie.getMainHandItem());
        stage.tickCount = (int) (Util.getMillis() / 50L);
        g.fill(x, y, x + w, y + h, 0x40000000);
        g.fill(x + 12, y + h - 6, x + w - 12, y + h - 5, 0x30FFFFFF);
        float look = (float) Math.atan((x + w / 2.0F - (mouseX - leftPos)) / 40.0F);
        var renderer = minecraft.getEntityRenderDispatcher().getRenderer(stage);
        var state = renderer.createRenderState(stage, 1.0F);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        if (state instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState living) {
            living.bodyRot = 180.0F + look * 40.0F;
            living.yRot = 0.0F;
            living.xRot = 0.0F;
        }
        float scale = (h - 12) * 0.85F;
        Quaternionf pose = new Quaternionf().rotateZ(Mth.PI).rotateX(-0.12F);
        Quaternionf camera = new Quaternionf().rotateX(-0.12F);
        // the picture is drawn in screen space (the labels' offset does not apply to it); feet 7 px above the bottom
        int sx = leftPos + x, sy = topPos + y;
        Vector3f feet = new Vector3f(0, (h / 2.0F - 7.0F) / scale, 0);
        g.entity(state, scale, feet, pose, camera, sx, sy, sx + w, sy + h);
    }

    /**
     * The job: the Bubie in 3D on top, then one picture per job to pick from (hover to see it on the Bubie, the
     * tooltip says what it does), then the options that belong to the picked job.
     */
    private void drawJob(GuiGraphicsExtractor g, BubieEntity bubie, int x, int y) {
        int w = PANEL_W - 8;
        y += 4;
        dummyRows.clear();
        JobType job = bubie.getJob();
        // the Dummy's log needs the room, so it gets no 3D stage
        int stageH = job == JobType.DUMMY ? 0 : STAGE_H;
        // the job's name sits on the floor of the stage, so the grid starts right under it
        int nameY = stageH > 0 ? y + stageH - 11 : y;
        int gridY = stageH > 0 ? y + stageH + 3 : y + 13;
        List<JobType> jobs = pickable();
        int cw = (w - (COLS - 1)) / COLS;
        JobType shown = job;
        for (int i = 0; i < jobs.size(); i++) {
            if (hover(x + (i % COLS) * (cw + 1), gridY + (i / COLS) * (CELL_H + 1), cw, CELL_H)) shown = jobs.get(i);
        }
        if (stageH > 0) drawStage(g, bubie, shown, x, y, w, stageH);
        Component name = Component.translatable(shown.key());
        g.text(font, name, x + (w - font.width(name)) / 2, nameY + 2, shown == job ? theme().accentLight() : theme().accent(), false);
        for (int i = 0; i < jobs.size(); i++) {
            JobType j = jobs.get(i);
            int cx = x + (i % COLS) * (cw + 1), cy = gridY + (i / COLS) * (CELL_H + 1);
            BubieUi.button(g, theme(), font, cx, cy, cw, CELL_H, Component.empty(), j == job, hover(cx, cy, cw, CELL_H));
            g.item(JobIcons.of(j), cx + (cw - 16) / 2, cy + (CELL_H - 16) / 2);
            Component tip = Component.translatable(j.key()).append("\n").append(Component.translatable(j.descriptionKey()));
            hits.add(new Hit(cx, cy, cw, CELL_H, () -> {
                send(BubieCommandPayload.SET_JOB, j.ordinal());
                jobPickedAt = Util.getMillis();
            }, tip));
        }
        y = gridY + ((jobs.size() + COLS - 1) / COLS) * (CELL_H + 1) + 3;
        if (job == JobType.DUMMY) {
            drawDummyLog(g, bubie, x, y, w);
            return;
        }
        if (job == JobType.QUARRY) {
            // Everything (the whole pit, with stairs) on its own row, or only the materials ticked below it
            int mask = bubie.getDigFilter();
            boolean all = (mask & DigFilter.EVERYTHING.bit()) != 0;
            button(g, x, y, w, 13, Component.literal(all ? "✔ " : "  ").append(Component.translatable(DigFilter.EVERYTHING.key())), all,
                    () -> send(BubieCommandPayload.TOGGLE_FILTER, DigFilter.EVERYTHING.ordinal()), tip("filter.everything"));
            y += 15;
            int half = (w - 2) / 2;
            DigFilter[] materials = {DigFilter.SAND, DigFilter.GRAVEL, DigFilter.DIRT, DigFilter.CLAY};
            for (int i = 0; i < materials.length; i++) {
                DigFilter f = materials[i];
                boolean on = !all && (mask & f.bit()) != 0;
                button(g, x + (i % 2) * (half + 2), y + (i / 2) * 15, half, 13,
                        Component.literal(on ? "✔ " : "  ").append(Component.translatable(f.key())), on,
                        () -> send(BubieCommandPayload.TOGGLE_FILTER, f.ordinal()));
            }
            y += (materials.length + 1) / 2 * 15;
        } else if (job == JobType.COURIER) {
            // Gather / Sort, side by side like the Digger's materials
            int half = (w - 2) / 2;
            CourierMode[] modes = CourierMode.values();
            for (int i = 0; i < modes.length; i++) {
                CourierMode m = modes[i];
                button(g, x + (i % 2) * (half + 2), y + (i / 2) * 15, half, 13, Component.translatable(m.key()),
                        bubie.getCourierMode() == m, () -> send(BubieCommandPayload.SET_COURIER_MODE, m.ordinal()),
                        Component.translatable(m.tipKey()));
            }
            y += (modes.length + 1) / 2 * 15;
        }
        // what the picked job does, when there is room left under its options
        helpIfFits(g, Component.translatable(job.descriptionKey()), x, y + 2);
    }

    /** Rows of the Dummy's log the mouse is over, with their tooltips (filled while drawing). */
    private final java.util.List<DummyRow> dummyRows = new java.util.ArrayList<>();

    private record DummyRow(int x, int y, int w, int h, java.util.List<Component> tip) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /**
     * The Dummy's log: the current streak (hits, total, damage per second, biggest hit), then every hit, newest first
     * (damage, who, with what), and a button to start over. Hovering a hit shows all of it.
     */
    private void drawDummyLog(GuiGraphicsExtractor g, BubieEntity bubie, int x, int y, int w) {

        java.util.List<DamageLog.Hit> hits = DummyLogPayload.hitsOf(bubie.getId());
        long now = bubie.level().getGameTime();
        DamageLog.Streak streak = DamageLog.streak(hits, now);
        int bottom = PANEL_Y + PANEL_H - 4;
        int clearY = bottom - 13;

        label(g, Component.translatable("bubie.ui.dummy.streak"), x, y);
        y += 10;
        g.text(font, Component.translatable("bubie.ui.dummy.total", DamageLog.format(streak.total()), streak.hits()),
                x, y, theme().accent(), false);
        y += 10;
        g.text(font, Component.translatable("bubie.ui.dummy.dps", DamageLog.format(streak.dps()),
                DamageLog.format(streak.biggest())), x, y, theme().accentLight(), false);
        y += 13;

        label(g, Component.translatable("bubie.ui.dummy.log"), x, y);
        y += 10;
        if (hits.isEmpty()) {
            paragraph(g, Component.translatable("bubie.ui.dummy.empty"), x, y, theme().dim());
        }
        for (DamageLog.Hit hit : hits) {
            if (y + 10 > clearY - 2) break;
            String amount = DamageLog.format(hit.amount());
            int aw = font.width(amount);
            g.text(font, amount, x, y, hit.amount() > 0 ? theme().accent() : theme().dim(), false);
            String who = hit.attacker().isEmpty() ? Component.translatable("bubie.ui.dummy.world").getString() : hit.attacker();
            String line = hit.weapon().isEmpty() ? who : who + " · " + hit.weapon();
            int room = w - aw - 4;
            if (font.width(line) > room) line = font.plainSubstrByWidth(line, room - font.width("…")) + "…";
            g.text(font, line, x + aw + 4, y, theme().accentLight(), false);
            long ago = Math.max(0, (now - hit.time()) / 20);
            dummyRows.add(new DummyRow(x, y - 1, w, 10, java.util.List.of(
                    Component.translatable("bubie.ui.dummy.tip.amount", amount, DamageLog.format(hit.raw())),
                    Component.literal(who),
                    Component.literal(hit.weapon().isEmpty() ? "—" : hit.weapon()),
                    Component.translatable("bubie.ui.dummy.tip.type", hit.type()),
                    Component.translatable("bubie.ui.dummy.tip.ago", ago))));
            y += 10;
        }
        button(g, x, clearY, w, 13, Component.translatable("bubie.ui.dummy.clear"), false,
                () -> send(BubieCommandPayload.CLEAR_DUMMY_LOG, 0), tip("dummy_clear"));
    }

    private static Component pos(BlockPos pos) {
        return Component.literal(pos.getX() + " " + pos.getY() + " " + pos.getZ());
    }

    private void drawArea(GuiGraphicsExtractor g, BubieEntity bubie, int x, int y) {
        int w = PANEL_W - 8;
        WorkArea marked = bubie.getMarkedArea();
        WorkArea work = bubie.getWorkArea();
        boolean miner = bubie.getJob() == JobType.MINER;
        label(g, Component.translatable("bubie.ui.area"), x, y);
        y += 10;
        if (miner) {
            // it works where its owner goes: no area, no radius
            y = paragraph(g, Component.translatable("bubie.ui.area.miner"), x, y, theme().dim()) + 4;
        } else if (marked != null) {
            g.text(font, marked.describe(), x, y, theme().accent(), false);
            y += 10;
            g.text(font, Component.translatable("bubie.ui.area_max", maxAreaSide()), x, y, theme().dim(), false);
            y += 14;
        } else if (bubie.getWorkCenter() != null) {
            // no marked area: it works around its chest or station, as far as the radius
            int r = bubie.getWorkRadius();
            g.text(font, Component.translatable(bubie.getChest() != null ? "bubie.ui.around_chest" : "bubie.ui.around_home"),
                    x, y, theme().accent(), false);
            y += 11;
            // changing it shows the new area in the world right away
            Component radiusTip = tip("radius", Math.max(2, Math.min(60, (maxAreaSide() - 1) / 2)));
            button(g, x, y, 13, 13, Component.literal("-"), false, () -> {
                send(BubieCommandPayload.SET_RADIUS, r - 1);
                preview(bubie);
            }, radiusTip);
            button(g, x + w - 13, y, 13, 13, Component.literal("+"), false, () -> {
                send(BubieCommandPayload.SET_RADIUS, r + 1);
                preview(bubie);
            }, radiusTip);
            tipArea(x + 14, y, w - 28, 13, radiusTip);
            Component radius = Component.translatable("bubie.ui.radius", r);
            g.text(font, radius, x + (w - font.width(radius)) / 2, y + 3, theme().accentLight(), false);
            y += 16;
            if (bubie.getJob() == JobType.QUARRY) {
                y = paragraph(g, Component.translatable("bubie.ui.pit_in_front"), x, y, theme().dim());
                y += 2;
            }
        } else {
            g.text(font, Component.translatable("bubie.ui.none"), x, y, theme().accentDark(), false);
            y += 24;
        }
        label(g, Component.translatable("bubie.ui.chest"), x, y);
        y += 10;
        BlockPos chest = bubie.getChest();
        g.text(font, chest == null ? Component.translatable("bubie.ui.chest_none") : pos(chest), x, y,
                chest == null ? theme().accentDark() : theme().accent(), false);
        y += 14;
        label(g, Component.translatable("bubie.ui.home"), x, y);
        y += 10;
        BlockPos home = bubie.getHome();
        g.text(font, home == null ? Component.translatable("bubie.ui.none") : pos(home), x, y,
                home == null ? theme().accentDark() : theme().accent(), false);
        y += 16;
        boolean view = BubieClientConfig.WORLD_VIEW.get();
        button(g, x, y, w, 13, Component.translatable("bubie.ui.show"), false, () -> showInWorld(bubie), tip(view ? "show_3d" : "show"));
        y += 15;
        if (marked != null) {
            button(g, x, y, w, 13, Component.translatable("bubie.ui.clear_area"), false, () -> send(BubieCommandPayload.CLEAR_AREA, 0), tip("clear_area"));
            y += 15;
        }
        if (chest != null) {
            button(g, x, y, w, 13, Component.translatable("bubie.ui.clear_chest"), false, () -> send(BubieCommandPayload.CLEAR_CHEST, 0), tip("clear_chest"));
            y += 15;
        }
        if (home != null) {
            button(g, x, y, w, 13, Component.translatable("bubie.ui.clear_home"), false, () -> send(BubieCommandPayload.CLEAR_HOME, 0), tip("clear_home"));
            y += 15;
        }
        y += 4;
        // the how-to, when it fits under the buttons (with an area, a chest and a home set, the player knows it already)
        if (!miner) helpIfFits(g, Component.translatable("bubie.ui.area_help"), x, y);
    }

    /** A Miner that will take the ores it sees when it follows (the Follow button says so). */
    private static boolean minesWhileFollowing(BubieEntity bubie) {
        return bubie.getJob() == JobType.MINER && com.bubie.BubieConfig.ESCORT_MINING.get();
    }

    private void drawStatus(GuiGraphicsExtractor g, BubieEntity bubie, int x, int y) {
        int w = PANEL_W - 8;
        // the face, big
        int fw = LookTextures.SCREEN_W * 2, fh = LookTextures.SCREEN_H * 2;
        BubieUi.face(g, bubie.getLook(), bubie.getFace(), x + (w - fw) / 2, y + 2, 2);
        y += fh + 8;
        button(g, x, y, w, 13, Component.translatable("bubie.ui.edit_look"), false,
                () -> minecraft.gui.setScreen(new LookScreen(this, bubie)));
        y += 17;

        readyMissing = false;
        y = drawReady(g, bubie, x, y) + 4;

        // deliver what it carries to its Station, without leaving the home tab
        if (bubie.getMode() != Mode.WORK && bubie.getHome() != null) {
            button(g, x, y, w, 13, Component.translatable("bubie.ui.deliver_home"), false,
                    () -> send(BubieCommandPayload.DELIVER_HOME, 0), tip("deliver_home"));
            y += 15;
        }

        Status status = bubie.getStatus();
        // with nothing to do, say what its job is looking for and where, instead of the plain "nothing to do"
        Component text = status == Status.NOTHING_TO_DO ? idleReason(bubie) : bubie.statusText();
        y = paragraph(g, text, x, y, status.problem ? BubieUi.RED : theme().accentLight());
        // the how-to of a problem, unless the list above already points at the fix (a red line opens its tab)
        if (status.problem && !readyMissing) y = paragraph(g, Component.translatable(status.key() + ".help"), x, y, theme().dim());
        if (bubie.getJob() == JobType.BUILDER && bubie.getBuildTotal() > 0) {
            int total = bubie.getBuildTotal(), placed = total - bubie.getBuildLeft();
            y += 6;
            label(g, Component.translatable("bubie.ui.build", placed, total), x, y);
            y += 10;
            BubieUi.bar(g, theme(), x + 1, y, w - 2, 5, placed / (float) total, theme().accent());
            y += 7;
        }
        y += 6;

        // vitals: health here, and how long the battery still lasts (the bar itself is always on the right panel)
        if (y + 28 > PANEL_Y + PANEL_H - 4) return;
        label(g, Component.translatable("bubie.ui.health"), x, y);
        y += 10;
        BubieUi.bar(g, theme(), x + 1, y, w - 2, 5, bubie.getHealth() / bubie.getMaxHealth(), BubieUi.GREEN);
        y += 8;
        g.text(font, bubie.getEnergy() / 20 / 60 + " min", x, y, theme().accent(), false);
        y += 13;

        // the chips, when the list still fits inside the panel
        if (y + 18 > PANEL_Y + PANEL_H - 4) return;
        label(g, Component.translatable("bubie.ui.chips"), x, y);
        y += 10;
        boolean any = false;
        for (ChipType chip : ChipType.values()) {
            int n = chips(chip);
            if (n == 0) continue;
            any = true;
            Component name = Component.translatable("item.bubie." + chip.id()).append(n > 1 ? " ×" + n : "");
            g.text(font, name, x, y, theme().accent(), false);
            tipArea(x, y - 1, font.width(name), 10, Component.translatable("item.bubie." + chip.id() + ".desc"));
            y += 10;
        }
        if (!any) g.text(font, Component.translatable("bubie.ui.none"), x, y, theme().accentDark(), false);
    }

    /**
     * What the mode it is in takes, ticked off. To work: a job, the tool it cannot do without, and somewhere to work.
     * Following: nothing but the owner, so only what a following Miner needs (a pickaxe, room for the ores) and how
     * many torches it has to light the way. A missing one is red and a click opens the tab where it is fixed.
     */
    private int drawReady(GuiGraphicsExtractor g, BubieEntity bubie, int x, int y) {
        JobType job = bubie.getJob();
        if (bubie.getMode() == Mode.FOLLOW) {
            if (minesWhileFollowing(bubie)) {
                y = readyRow(g, x, y, true, Component.translatable("bubie.ui.ready.escort"), Tab.JOB);
                boolean tool = !bubie.getTool().isEmpty();
                y = readyRow(g, x, y, tool, Component.translatable(tool ? "bubie.ui.ready.tool" : "bubie.ui.ready.no_tool"), null);
                if (!hasRoom()) y = readyRow(g, x, y, false, Component.translatable("bubie.ui.ready.full"), null);
            }
            int torches = torches();
            Component light = torches > 0 ? Component.translatable("bubie.ui.ready.torches", torches)
                    : Component.translatable("bubie.ui.ready.no_torches");
            g.text(font, Component.literal(torches > 0 ? "✔ " : "– ").append(light), x, y, torches > 0 ? theme().accent() : theme().dim(), false);
            tipArea(x, y - 1, PANEL_W - 8, 10, Component.translatable("bubie.ui.ready.torches.tip"));
            return y + 10;
        }
        // a Miner left to stay: it only mines while it follows
        if (job == JobType.MINER) return readyRow(g, x, y, false, Component.translatable("bubie.ui.ready.miner_follow"), null);
        if (!job.works()) return readyRow(g, x, y, false, Component.translatable("bubie.ui.ready.no_job"), Tab.JOB);
        y = readyRow(g, x, y, true, Component.translatable(job.key()), Tab.JOB);
        if (job == JobType.QUARRY) {
            boolean tool = !bubie.getTool().isEmpty();
            y = readyRow(g, x, y, tool, Component.translatable(tool ? "bubie.ui.ready.tool" : "bubie.ui.ready.no_tool"), null);
        }
        String place = bubie.getMarkedArea() != null ? "area" : bubie.getChest() != null ? "chest" : bubie.getHome() != null ? "home" : null;
        return readyRow(g, x, y, place != null, Component.translatable(place != null ? "bubie.ui.ready.place." + place : "bubie.ui.ready.no_place"), Tab.AREA);
    }

    /** Torches in its storage, as the menu shows it. */
    private int torches() {
        int n = 0;
        for (int i = 0; i < menu.openSlots(); i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (stack.is(Items.TORCH)) n += stack.getCount();
        }
        return n;
    }

    /** An empty slot left in its storage. */
    private boolean hasRoom() {
        for (int i = 0; i < menu.openSlots(); i++) {
            if (menu.getSlot(i).getItem().isEmpty()) return true;
        }
        return false;
    }

    /** A line of the list above was red this frame. */
    private boolean readyMissing;

    private int readyRow(GuiGraphicsExtractor g, int x, int y, boolean ok, Component text, @Nullable Tab fix) {
        if (!ok) readyMissing = true;
        Component row = Component.literal(ok ? "✔ " : "✖ ").append(text);
        int w = font.width(row);
        boolean hover = fix != null && hover(x, y - 1, w, 10);
        g.text(font, row, x, y, ok ? (hover ? theme().accentLight() : theme().accent()) : (hover ? 0xFFFF8080 : BubieUi.RED), false);
        if (fix != null) hits.add(new Hit(x, y - 1, w, 10, () -> tab = fix, null));
        return y + 10;
    }

    /** Why a Bubie with nothing to do is waiting: what its job looks for, and where. */
    private static Component idleReason(BubieEntity bubie) {
        Component where;
        if (bubie.getMarkedArea() != null) where = Component.translatable("bubie.status.where.area");
        else if (bubie.getChest() != null) where = Component.translatable("bubie.status.where.chest", bubie.getWorkRadius());
        else where = Component.translatable("bubie.status.where.home", bubie.getWorkRadius());
        // a Digger on some materials only says it is out of those
        String job = bubie.getJob() == JobType.QUARRY && (bubie.getDigFilter() & DigFilter.EVERYTHING.bit()) == 0
                ? "digger" : bubie.getJob().name().toLowerCase();
        return Component.translatable("bubie.status.nothing_to_do." + job, where);
    }

    private void drawDj(GuiGraphicsExtractor g, BubieEntity bubie, int x, int y) {
        int w = PANEL_W - 8;
        com.bubie.entity.Dj.Track track = bubie.getDjTrack();
        label(g, Component.translatable("bubie.ui.dj.now"), x, y);
        y += 10;
        // one line, so the disc slot below stays put
        if (track.isNone()) {
            g.text(font, Component.translatable("bubie.ui.dj.stopped"), x, y, theme().accentDark(), false);
        } else {
            String title = "♪ " + track.title();
            if (font.width(title) > w) title = font.plainSubstrByWidth(title, w - font.width("…")) + "…";
            g.text(font, title, x, y, theme().accentLight(), false);
        }
        y += 14;
        button(g, x, y, w, 13, Component.literal(track.isNone() ? "▶" : "■"), !track.isNone(),
                () -> send(BubieCommandPayload.DJ_TOGGLE, 0), tip(track.isNone() ? "dj.play" : "dj.stop"));
        y += 19;
        int volume = bubie.getDjVolume();
        label(g, Component.translatable("bubie.ui.dj.volume", volume), x, y);
        y += 10;
        button(g, x, y, 13, 11, Component.literal("-"), false, () -> send(BubieCommandPayload.DJ_VOLUME, Math.max(0, volume - 10)));
        button(g, x + w - 13, y, 13, 11, Component.literal("+"), false, () -> send(BubieCommandPayload.DJ_VOLUME, Math.min(100, volume + 10)));
        BubieUi.bar(g, theme(), x + 16, y + 3, w - 32, 5, volume / 100F, theme().accent());
        // the disc slot itself is a menu slot at DISC_X, DISC_Y (its frame is drawn in extractBackground)
        y = BubieMenu.DISC_Y;
        g.text(font, Component.translatable("bubie.ui.dj.disc"), BubieMenu.DISC_X + 22, y + 5, theme().dim(), false);
        y += 22;
        helpIfFits(g, Component.translatable("bubie.ui.dj.help"), x, y);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        // a click anywhere but on the name being typed keeps that name
        if (renaming() && !nameBox.isMouseOver(event.x(), event.y())) endRename(true);
        double mx = event.x(), my = event.y();
        int button = event.button();
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            double rx = mx - leftPos, ry = my - topPos;
            for (Hit hit : List.copyOf(hits)) {
                if (hit.action() != null && hit.contains(rx, ry)) {
                    hit.action().run();
                    playClick();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void playClick() {
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }
}
