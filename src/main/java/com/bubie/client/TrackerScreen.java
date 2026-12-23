package com.bubie.client;

import com.bubie.item.WirelessStationItem;
import com.bubie.network.StationBubiesPayload;
import com.bubie.network.TrackerRequestPayload;
import com.bubie.network.WirelessFuelPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The Wireless Station in the hand: a retro pocket CRT telemetry console linked to a Station,
 * refreshed from the server once a second. Every row has an Info ("i") button and a live camera button.
 */
public class TrackerScreen extends Screen {
    private static final int W = 204, H = 224, PAD = 10, TOP = 38, FOOTER = 18;

    private final InteractionHand hand;
    private final List<TrackerList.RowHit> camHits = new ArrayList<>();
    private final List<TrackerList.RowHit> infoHits = new ArrayList<>();
    private int left, top, scroll, ticks;

    public TrackerScreen(InteractionHand hand) {
        super(Component.translatable("item.bubie.wireless_station"));
        this.hand = hand;
        StationBubiesPayload.latest = List.of();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = Math.max(18, (height - H) / 2 + 6);
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new TrackerRequestPayload());
    }

    @Override
    public void tick() {
        if (minecraft == null || minecraft.player == null || WirelessStationItem.link(minecraft.player.getItemInHand(hand)) == null) {
            onClose();
            return;
        }
        if (++ticks % 20 == 0) net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new TrackerRequestPayload());
    }

    private int listHeight() {
        return H - TOP - FOOTER - PAD;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);

        // Retro telescoping antenna on top-right of the handheld console
        int ax = left + W - 26, ay = top - 14;
        g.fill(ax + 1, ay + 4, ax + 6, top + 1, BubieUi.OUTLINE);
        g.fill(ax + 2, ay + 4, ax + 5, top + 1, 0xFF565B72);
        g.fill(ax + 2, ay + 4, ax + 3, top + 1, 0xFF8187A0);
        boolean pulse = (ticks / 10) % 2 == 0;
        g.fill(ax, ay, ax + 7, ay + 5, BubieUi.OUTLINE);
        g.fill(ax + 1, ay + 1, ax + 6, ay + 4, pulse ? BubieUi.AMBER_LIGHT : BubieUi.AMBER);
        g.fill(ax + 2, ay + 1, ax + 5, ay + 2, 0xFFFFF9EE);

        // Main pocket handheld casing
        BubieUi.casing(g, left, top, W, H);

        // Header: title + live signal strength bars
        g.text(font, title, left + PAD, top + 7, BubieUi.INK, false);
        drawSignalBars(g, left + W - PAD - 15, top + 7, pulse);

        // Compact recessed telemetry strip showing linked Station coords + Bubie count
        int stripX = left + PAD - 2, stripY = top + 19, stripW = W - PAD * 2 + 4;
        g.fill(stripX, stripY, stripX + stripW, stripY + 13, BubieUi.SCREEN_DEEP);
        g.fill(stripX + 1, stripY + 1, stripX + stripW - 1, stripY + 12, BubieUi.SCREEN);
        g.fill(stripX + 4, stripY + 5, stripX + 7, stripY + 8, pulse ? BubieUi.GREEN : 0xFF2A9480);

        WirelessStationItem.Link link = minecraft == null || minecraft.player == null ? null
                : WirelessStationItem.link(minecraft.player.getItemInHand(hand));
        if (link != null) {
            g.text(font, Component.translatable("bubie.ui.tracker.station", link.pos().getX(), link.pos().getY(),
                    link.pos().getZ()), stripX + 10, stripY + 3, BubieUi.AMBER, false);
        }
        List<StationBubiesPayload.Entry> list = StationBubiesPayload.latest;
        String countStr = String.valueOf(list.size());
        g.text(font, countStr, stripX + stripW - 4 - font.width(countStr), stripY + 3,
                list.isEmpty() ? BubieUi.DIM : BubieUi.AMBER_LIGHT, false);

        // Main recessed CRT screen with scanlines + Info ("i") & Camera buttons
        int sx = left + PAD - 2, sy = top + TOP - 2, sw = W - PAD * 2 + 4, sh = listHeight() + 4;
        BubieUi.screen(g, sx, sy, sw, sh);
        for (int lineY = sy + 2; lineY < sy + sh - 1; lineY += 4) {
            g.fill(sx + 1, lineY, sx + sw - 1, lineY + 1, 0x12000000);
        }
        scroll = Mth.clamp(scroll, 0, TrackerList.maxScroll(list, listHeight()));
        camHits.clear();
        infoHits.clear();
        Set<Integer> live = new HashSet<>();
        for (StationBubiesPayload.Entry e : list) {
            if (BubieCam.find(e) != null) live.add(e.id());
        }
        TrackerList.draw(g, font, left + PAD + 1, top + TOP + 1, W - PAD * 2 - 2, listHeight() - 2, list, scroll,
                new TrackerList.ActionColumn(mouseX, mouseY, BubieCam.watchingId(), live, camHits, infoHits));

        // Decorative handheld lower deck
        int fy = top + H - FOOTER + 2;
        int dx = left + PAD + 4;
        g.fill(dx + 3, fy + 1, dx + 6, fy + 10, BubieUi.OUTLINE);
        g.fill(dx, fy + 4, dx + 9, fy + 7, BubieUi.OUTLINE);
        g.fill(dx + 4, fy + 2, dx + 5, fy + 9, 0xFF565B72);
        g.fill(dx + 1, fy + 5, dx + 8, fy + 6, 0xFF565B72);
        int gx = left + W / 2 - 14;
        for (int i = 0; i < 4; i++) {
            g.fill(gx + i * 8, fy + 4, gx + i * 8 + 5, fy + 6, BubieUi.CREAM_DEEP);
            g.fill(gx + i * 8, fy + 6, gx + i * 8 + 5, fy + 7, BubieUi.CREAM_HI);
        }
        // Fuel: the linked Station's fuel slot, to refuel it from here
        boolean overFuel = overFuel(mouseX, mouseY);
        BubieUi.button(g, font, fuelX(), fuelY(), fuelW(), FUEL_H, Component.translatable("bubie.ui.wireless_fuel.button"),
                false, overFuel);
        if (overFuel) {
            g.setTooltipForNextFrame(font, font.split(Component.translatable("bubie.ui.wireless_fuel.tip"), 170), mouseX, mouseY);
            return;
        }

        // Tooltips over hovered action buttons
        for (TrackerList.RowHit hit : infoHits) {
            if (!hit.contains(mouseX, mouseY)) continue;
            g.setTooltipForNextFrame(font, font.split(Component.translatable("bubie.ui.info.tip"), 170), mouseX, mouseY);
            return;
        }
        for (TrackerList.RowHit hit : camHits) {
            if (!hit.contains(mouseX, mouseY)) continue;
            String key = live.contains(hit.entry().id()) ? "bubie.ui.cam.tip" : "bubie.ui.cam.tip_off";
            g.setTooltipForNextFrame(font, font.split(Component.translatable(key), 170), mouseX, mouseY);
            return;
        }
    }

    private static final int FUEL_H = 13;

    private int fuelW() {
        return font.width(Component.translatable("bubie.ui.wireless_fuel.button")) + 12;
    }

    private int fuelX() {
        return left + W - PAD - fuelW();
    }

    private int fuelY() {
        return top + H - FOOTER + 1;
    }

    private boolean overFuel(double mx, double my) {
        return mx >= fuelX() && mx < fuelX() + fuelW() && my >= fuelY() && my < fuelY() + FUEL_H;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && overFuel(mouseX, mouseY)) {
            playClick();
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new WirelessFuelPayload());
            return true;
        }
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            for (TrackerList.RowHit hit : infoHits) {
                if (!hit.contains(mouseX, mouseY)) continue;
                playClick();
                if (minecraft != null) minecraft.gui.setScreen(new BubieInfoScreen(hit.entry(), hand));
                return true;
            }
            for (TrackerList.RowHit hit : camHits) {
                if (!hit.contains(mouseX, mouseY)) continue;
                playClick();
                watch(hit.entry());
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

    private void watch(StationBubiesPayload.Entry entry) {
        if (!BubieCam.watch(entry)) {
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.sendOverlayMessage(Component.translatable("bubie.ui.cam.no_signal", entry.name()));
            }
            return;
        }
        if (minecraft != null) minecraft.gui.setScreen(new BubieCamScreen(hand));
    }

    private void drawSignalBars(GuiGraphicsExtractor g, int x, int y, boolean pulse) {
        for (int i = 0; i < 4; i++) {
            int bh = 2 + i * 2;
            int color = (i < 3 || pulse) ? BubieUi.GREEN : 0xFF2A9480;
            g.fill(x + i * 4, y + 8 - bh, x + i * 4 + 3, y + 8, BubieUi.SCREEN_DEEP);
            g.fill(x + i * 4, y + 8 - bh, x + i * 4 + 2, y + 7, color);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Mth.clamp(scroll - (int) (scrollY * TrackerList.ROW / 2), 0,
                TrackerList.maxScroll(StationBubiesPayload.latest, listHeight()));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
