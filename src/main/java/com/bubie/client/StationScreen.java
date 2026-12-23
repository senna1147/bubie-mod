package com.bubie.client;

import com.bubie.menu.StationMenu;
import com.bubie.network.StationBubiesPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class StationScreen extends AbstractContainerScreen<StationMenu> {
    /** The tracker, to the right of the slots: where each Bubie living here is and what it is doing. */
    private static final int LIST_X = 178, LIST_W = 172;
    private final List<TrackerList.RowHit> camHits = new ArrayList<>();
    private final List<TrackerList.RowHit> infoHits = new ArrayList<>();
    private final Set<Integer> liveCams = new HashSet<>();
    private int scroll;

    public StationScreen(StationMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, LIST_X + LIST_W, 204);
        StationBubiesPayload.latest = List.of();
        inventoryLabelY = StationMenu.INV_Y - 11;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        extractTooltip(g, mouseX, mouseY);
        if (hoveredSlot != null && hoveredSlot.index == 27 && !hoveredSlot.hasItem() && menu.getCarried().isEmpty()) {
            g.setTooltipForNextFrame(font, font.split(Component.translatable("bubie.ui.hint.station_fuel"), 160), mouseX, mouseY);
            return;
        }
        for (TrackerList.RowHit hit : infoHits) {
            if (!hit.contains(mouseX, mouseY)) continue;
            g.setTooltipForNextFrame(font, font.split(Component.translatable("bubie.ui.info.tip"), 170), mouseX, mouseY);
            return;
        }
        for (TrackerList.RowHit hit : camHits) {
            if (!hit.contains(mouseX, mouseY)) continue;
            String key = liveCams.contains(hit.entry().id()) ? "bubie.ui.cam.tip" : "bubie.ui.cam.tip_off";
            g.setTooltipForNextFrame(font, font.split(Component.translatable(key), 170), mouseX, mouseY);
            return;
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
        super.extractBackground(g, mx, my, partialTick);
        int x = leftPos, y = topPos;
        BubieUi.casing(g, x, y, 176, imageHeight);
        BubieUi.casing(g, x + LIST_X, y, LIST_W, imageHeight);

        int led = menu.charging() ? BubieUi.GREEN : menu.energy() > 0 ? BubieUi.AMBER : BubieUi.DIM;
        drawLed(g, x + 162, y + 7, led);

        g.fill(x + 7, y + 75, x + 169, y + 76, BubieUi.CREAM_DEEP);
        g.fill(x + 7, y + 76, x + 169, y + 77, BubieUi.CREAM_HI);

        for (int i = 0; i < 27; i++) BubieUi.slot(g, x + 8 + (i % 9) * 18, y + 18 + (i / 9) * 18);

        g.fill(x + 6, y + 81, x + 26, y + 89, BubieUi.SCREEN);
        g.fill(x + 7, y + 82, x + 25, y + 88, BubieUi.SCREEN_DEEP);
        int stripColor = menu.charging() ? BubieUi.GREEN : BubieUi.AMBER;
        g.fill(x + 9, y + 84, x + 23, y + 86, stripColor);
        BubieUi.slot(g, x + StationMenu.FUEL_X, y + StationMenu.FUEL_Y);
        if (!menu.getSlot(27).hasItem()) {
            drawMiniBolt(g, x + StationMenu.FUEL_X + 5, y + StationMenu.FUEL_Y + 3);
        }

        for (int i = 0; i < 27; i++) BubieUi.slot(g, x + 8 + (i % 9) * 18, y + StationMenu.INV_Y + (i / 9) * 18);
        for (int i = 0; i < 9; i++) BubieUi.slot(g, x + 8 + i * 18, y + StationMenu.INV_Y + 58);

        int mx0 = x + 30, my0 = y + 81, mw = 138, mh = 28;
        BubieUi.screen(g, mx0, my0, mw, mh);
        for (int sy = my0 + 2; sy < my0 + mh - 1; sy += 3) {
            g.fill(mx0 + 1, sy, mx0 + mw - 1, sy + 1, 0x16000000);
        }
        float frac = (float) menu.energy() / menu.capacity();
        int barX = mx0 + 5, barY = my0 + 16, barW = mw - 10, barH = 7;
        BubieUi.bar(g, barX, barY, barW, barH, frac, menu.charging() ? BubieUi.GREEN : BubieUi.AMBER);
        for (int sx = barX + 8; sx < barX + barW; sx += 8) {
            g.fill(sx, barY, sx + 1, barY + barH, BubieUi.SCREEN_DEEP);
        }

        List<StationBubiesPayload.Entry> list = tracked();
        drawCountBadge(g, x + LIST_X + LIST_W - 26, y + 5, list.size());
        int tx = x + LIST_X + 5, ty = y + 18, tw = LIST_W - 10, th = imageHeight - 24;
        BubieUi.screen(g, tx, ty, tw, th);
        for (int sy = ty + 2; sy < ty + th - 1; sy += 4) {
            g.fill(tx + 1, sy, tx + tw - 1, sy + 1, 0x12000000);
        }
        scroll = Mth.clamp(scroll, 0, TrackerList.maxScroll(list, listHeight()));
        camHits.clear();
        infoHits.clear();
        liveCams.clear();
        for (StationBubiesPayload.Entry e : list) {
            if (BubieCam.find(e) != null) liveCams.add(e.id());
        }
        TrackerList.draw(g, font, x + LIST_X + 9, y + 21, LIST_W - 18, listHeight(), list, scroll,
                new TrackerList.ActionColumn(mx, my, BubieCam.watchingId(), liveCams, camHits, infoHits));
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            for (TrackerList.RowHit hit : infoHits) {
                if (!hit.contains(mouseX, mouseY)) continue;
                playClick();
                if (minecraft != null) minecraft.gui.setScreen(new BubieInfoScreen(hit.entry(), null));
                return true;
            }
            for (TrackerList.RowHit hit : camHits) {
                if (!hit.contains(mouseX, mouseY)) continue;
                playClick();
                if (BubieCam.watch(hit.entry())) {
                    if (minecraft != null) minecraft.gui.setScreen(new BubieCamScreen(null, this));
                } else if (minecraft != null && minecraft.player != null) {
                    minecraft.player.sendOverlayMessage(Component.translatable("bubie.ui.cam.no_signal", hit.entry().name()));
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void playClick() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    private void drawLed(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x - 1, y - 1, x + 6, y + 6, BubieUi.CREAM_DEEP);
        g.fill(x, y, x + 5, y + 5, BubieUi.SCREEN_DEEP);
        g.fill(x + 1, y + 1, x + 4, y + 4, color);
        g.fill(x + 1, y + 1, x + 2, y + 2, 0x99FFFFFF);
    }

    private void drawMiniBolt(GuiGraphicsExtractor g, int x, int y) {
        int c = 0x88C98F3A;
        g.fill(x + 3, y, x + 5, y + 2, c);
        g.fill(x + 2, y + 2, x + 4, y + 4, c);
        g.fill(x + 1, y + 4, x + 6, y + 6, c);
        g.fill(x + 2, y + 6, x + 4, y + 8, c);
        g.fill(x + 1, y + 8, x + 3, y + 10, c);
    }

    private void drawCountBadge(GuiGraphicsExtractor g, int x, int y, int count) {
        g.fill(x, y, x + 20, y + 10, BubieUi.SCREEN_DEEP);
        g.fill(x + 1, y + 1, x + 19, y + 9, BubieUi.SCREEN);
        g.fill(x + 3, y + 4, x + 5, y + 6, count > 0 ? BubieUi.GREEN : BubieUi.DIM);
        String s = String.valueOf(count);
        g.text(font, s, x + 18 - font.width(s), y + 1, count > 0 ? BubieUi.AMBER_LIGHT : BubieUi.DIM, false);
    }

    private int listHeight() {
        return imageHeight - 30;
    }

    private List<StationBubiesPayload.Entry> tracked() {
        return StationBubiesPayload.latest;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= leftPos + LIST_X) {
            scroll = Mth.clamp(scroll - (int) (scrollY * TrackerList.ROW / 2), 0,
                    TrackerList.maxScroll(tracked(), listHeight()));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mx, int my) {
        g.text(font, title, 8, 6, BubieUi.INK, false);
        g.text(font, playerInventoryTitle, 8, inventoryLabelY, BubieUi.INK_SOFT, false);
        NumberFormat nf = NumberFormat.getIntegerInstance();
        int pct = Math.round(100F * menu.energy() / menu.capacity());
        String fe = nf.format(menu.energy()) + " FE";
        g.text(font, fe, 35, 84, BubieUi.AMBER, false);
        String rightText = menu.charging()
                ? Component.translatable("bubie.ui.charging").getString()
                : pct + "%";
        int rightColor = menu.charging() ? BubieUi.GREEN : BubieUi.AMBER_LIGHT;
        g.text(font, rightText, 163 - font.width(rightText), 84, rightColor, false);
        g.text(font, Component.translatable("bubie.ui.tracker"), LIST_X + 7, 6, BubieUi.INK, false);
    }
}
