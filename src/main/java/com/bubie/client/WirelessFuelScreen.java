package com.bubie.client;

import com.bubie.item.WirelessStationItem;
import com.bubie.menu.WirelessFuelMenu;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;

import java.text.NumberFormat;

/** The linked Station's fuel slot and energy, from the Wireless Station: refuel it from anywhere. */
public class WirelessFuelScreen extends AbstractContainerScreen<WirelessFuelMenu> {
    private static final int METER_X = 30, METER_Y = 17, METER_W = 138, METER_H = 26;
    private static final int BACK_X = 154, BACK_Y = 4, BACK_W = 14, BACK_H = 11;

    public WirelessFuelScreen(WirelessFuelMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, WirelessFuelMenu.INV_Y + 82);
        inventoryLabelY = WirelessFuelMenu.INV_Y - 11;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (overBack(mouseX, mouseY)) {
            g.setTooltipForNextFrame(font, font.split(Component.translatable("bubie.ui.wireless_fuel.back"), 160), mouseX, mouseY);
            return;
        }
        if (hoveredSlot != null && hoveredSlot.index == WirelessFuelMenu.FUEL && !hoveredSlot.hasItem()
                && menu.getCarried().isEmpty()) {
            g.setTooltipForNextFrame(font, font.split(Component.translatable("bubie.ui.hint.station_fuel"), 160), mouseX, mouseY);
            return;
        }
        extractTooltip(g, mouseX, mouseY);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
        super.extractBackground(g, mx, my, partialTick);
        int x = leftPos, y = topPos;
        BubieUi.casing(g, x, y, imageWidth, imageHeight);
        BubieUi.button(g, font, x + BACK_X, y + BACK_Y, BACK_W, BACK_H, Component.literal("‹"), false, overBack(mx, my));

        BubieUi.slot(g, x + WirelessFuelMenu.FUEL_X, y + WirelessFuelMenu.FUEL_Y);
        if (!menu.getSlot(WirelessFuelMenu.FUEL).hasItem()) drawMiniBolt(g, x + WirelessFuelMenu.FUEL_X + 5, y + WirelessFuelMenu.FUEL_Y + 3);

        int mx0 = x + METER_X, my0 = y + METER_Y;
        BubieUi.screen(g, mx0, my0, METER_W, METER_H);
        for (int sy = my0 + 2; sy < my0 + METER_H - 1; sy += 3) g.fill(mx0 + 1, sy, mx0 + METER_W - 1, sy + 1, 0x16000000);
        float frac = (float) menu.energy() / menu.capacity();
        int barX = mx0 + 5, barY = my0 + 14, barW = METER_W - 10, barH = 7;
        BubieUi.bar(g, barX, barY, barW, barH, frac, menu.charging() ? BubieUi.GREEN : BubieUi.AMBER);
        for (int sx = barX + 8; sx < barX + barW; sx += 8) g.fill(sx, barY, sx + 1, barY + barH, BubieUi.SCREEN_DEEP);

        g.fill(x + 7, y + METER_Y + METER_H + 3, x + 169, y + METER_Y + METER_H + 4, BubieUi.CREAM_DEEP);
        g.fill(x + 7, y + METER_Y + METER_H + 4, x + 169, y + METER_Y + METER_H + 5, BubieUi.CREAM_HI);

        for (int i = 0; i < 27; i++) BubieUi.slot(g, x + 8 + (i % 9) * 18, y + WirelessFuelMenu.INV_Y + (i / 9) * 18);
        for (int i = 0; i < 9; i++) BubieUi.slot(g, x + 8 + i * 18, y + WirelessFuelMenu.INV_Y + 58);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mx, int my) {
        g.text(font, title, 8, 6, BubieUi.INK, false);
        g.text(font, playerInventoryTitle, 8, inventoryLabelY, BubieUi.INK_SOFT, false);
        String where = menu.stationPos().getX() + " " + menu.stationPos().getY() + " " + menu.stationPos().getZ();
        g.text(font, where, BACK_X - 4 - font.width(where), 6, BubieUi.INK_SOFT, false);
        int pct = Math.round(100F * menu.energy() / menu.capacity());
        g.text(font, NumberFormat.getIntegerInstance().format(menu.energy()) + " FE", METER_X + 5, METER_Y + 3,
                BubieUi.AMBER, false);
        String right = menu.charging() ? Component.translatable("bubie.ui.charging").getString() : pct + "%";
        g.text(font, right, METER_X + METER_W - 5 - font.width(right), METER_Y + 3,
                menu.charging() ? BubieUi.GREEN : BubieUi.AMBER_LIGHT, false);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && overBack(event.x(), event.y()) && minecraft != null && minecraft.player != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            InteractionHand hand = linkedHand();
            minecraft.player.closeContainer();
            if (hand != null) minecraft.gui.setScreen(new TrackerScreen(hand));
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private InteractionHand linkedHand() {
        if (minecraft == null || minecraft.player == null) return null;
        for (InteractionHand hand : InteractionHand.values()) {
            if (WirelessStationItem.link(minecraft.player.getItemInHand(hand)) != null) return hand;
        }
        return null;
    }

    private boolean overBack(double mx, double my) {
        return mx >= leftPos + BACK_X && mx < leftPos + BACK_X + BACK_W && my >= topPos + BACK_Y && my < topPos + BACK_Y + BACK_H;
    }

    private void drawMiniBolt(GuiGraphicsExtractor g, int x, int y) {
        int c = 0x88C98F3A;
        g.fill(x + 3, y, x + 5, y + 2, c);
        g.fill(x + 2, y + 2, x + 4, y + 4, c);
        g.fill(x + 1, y + 4, x + 6, y + 6, c);
        g.fill(x + 2, y + 6, x + 4, y + 8, c);
        g.fill(x + 1, y + 8, x + 3, y + 10, c);
    }
}
