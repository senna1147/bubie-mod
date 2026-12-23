package com.bubie.client;

import com.bubie.entity.Face;
import com.bubie.entity.JobType;
import com.bubie.entity.Look;
import com.bubie.entity.Mode;
import com.bubie.entity.Status;
import com.bubie.item.WirelessStationItem;
import com.bubie.network.BubieInfoPayload;
import com.bubie.network.BubieInfoRequestPayload;
import com.bubie.network.StationBubiesPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.text.NumberFormat;
import java.util.List;
import java.util.UUID;

/**
 * Read-only Bubie inspector opened from the "i" button in the Station or Wireless Station tracker.
 * Shows live health, energy, job/status, coordinates, equipment (tool/fuel/drive/disc/chips) and storage inventory.
 */
public class BubieInfoScreen extends Screen {
    private static final int W = 186, PAD = 10;

    private final UUID bubieUuid;
    private final StationBubiesPayload.Entry fallback;
    @Nullable
    private final InteractionHand hand;
    private int left, top, panelH, ticks;
    private int backX, backY, backW, backH;

    public BubieInfoScreen(StationBubiesPayload.Entry entry, @Nullable InteractionHand hand) {
        super(Component.literal(entry.name()));
        this.bubieUuid = entry.uuid();
        this.fallback = entry;
        this.hand = hand;
        BubieInfoPayload.latest = null;
    }

    @Override
    protected void init() {
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new BubieInfoRequestPayload(bubieUuid));
    }

    @Override
    public void tick() {
        if (++ticks % 20 == 0) {
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new BubieInfoRequestPayload(bubieUuid));
        }
    }

    @Nullable
    private BubieInfoPayload data() {
        BubieInfoPayload p = BubieInfoPayload.latest;
        return p != null && bubieUuid.equals(p.uuid()) ? p : null;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        BubieInfoPayload info = data();
        boolean online = info != null && info.online();
        int storageRows = online ? Math.max(2, (Math.max(18, info.unlockedSlots()) + 8) / 9) : 0;
        panelH = online ? (144 + storageRows * 18) : 114;
        left = (width - W) / 2;
        top = Math.max(8, (height - panelH) / 2);

        Look look = Look.unpack(info != null ? info.look() : fallback.look());
        Face face = Face.byId(info != null ? info.face() : fallback.face());
        Status status = Status.byId(info != null ? info.status() : fallback.status());
        int doing = info != null ? info.doing() : fallback.job();
        String name = info != null ? info.name() : fallback.name();
        BlockPos pos = info != null ? info.blockPos() : fallback.blockPos();
        BubieUi.Theme theme = BubieUi.Theme.of(look);

        // Main Bubie-themed casing
        BubieUi.casing(g, theme, left, top, W, panelH);

        // Header: Back button + title + read-only tag
        Component backLabel = Component.literal("←");
        backW = 16;
        backH = 12;
        backX = left + PAD - 2;
        backY = top + 5;
        boolean backHover = mouseX >= backX && mouseX < backX + backW && mouseY >= backY && mouseY < backY + backH;
        BubieUi.button(g, theme, font, backX, backY, backW, backH, backLabel, false, backHover);

        String titleText = font.plainSubstrByWidth(name, W - 78);
        g.text(font, titleText, backX + backW + 5, top + 7, theme.ink(), false);

        Component roTag = Component.translatable("bubie.ui.info.readonly");
        int roW = font.width(roTag);
        g.text(font, roTag, left + W - PAD - roW + 2, top + 7, theme.inkSoft(), false);

        // Top CRT telemetry block: face + job + status + coords + vitals bars
        int sx = left + PAD - 2, sy = top + 21, sw = W - PAD * 2 + 4, sh = online ? 70 : 68;
        BubieUi.screen(g, theme, sx, sy, sw, sh);
        for (int ly = sy + 2; ly < sy + sh - 1; ly += 4) {
            g.fill(sx + 1, ly, sx + sw - 1, ly + 1, 0x12000000);
        }

        // Bubie CRT face (2x scale)
        int fx = sx + 6, fy = sy + 6;
        BubieUi.face(g, look, face, fx, fy, 2);
        int tx = fx + LookTextures.SCREEN_W * 2 + 7;
        int tw = sx + sw - tx - 5;

        Component doingComp = doing >= 0 ? Component.translatable(JobType.byId(doing).key())
                : Component.translatable(Mode.byId(-1 - doing).key());
        g.text(font, font.plainSubstrByWidth(doingComp.getString(), tw), tx, sy + 5, theme.accentLight(), false);
        g.text(font, font.plainSubstrByWidth(Component.translatable(status.key()).getString(), tw),
                tx, sy + 15, status.problem ? BubieUi.RED : BubieUi.DIM, false);
        String coordStr = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        g.text(font, font.plainSubstrByWidth(coordStr, tw), tx, sy + 25, BubieUi.DIM, false);

        // Health + Energy bars
        int barX = sx + 6, barW = sw - 12;
        if (online) {
            NumberFormat nf = NumberFormat.getIntegerInstance();
            float hpFrac = info.health() / Math.max(1F, info.maxHealth());
            int hpColor = hpFrac < 0.35F ? BubieUi.RED : BubieUi.GREEN;
            String hpLabel = Component.translatable("bubie.ui.info.health").getString();
            String hpVal = Math.round(info.health()) + " / " + Math.round(info.maxHealth());
            g.text(font, hpLabel, barX, sy + 37, BubieUi.DIM, false);
            g.text(font, hpVal, barX + barW - font.width(hpVal), sy + 37, hpColor, false);
            BubieUi.bar(g, theme, barX, sy + 46, barW, 3, hpFrac, hpColor);

            float enFrac = (float) info.energy() / Math.max(1, info.maxEnergy());
            int enPct = Math.round(enFrac * 100);
            String enLabel = Component.translatable("bubie.ui.info.energy").getString();
            String enVal = nf.format(info.energy()) + " FE (" + enPct + "%)";
            g.text(font, enLabel, barX, sy + 52, BubieUi.DIM, false);
            g.text(font, enVal, barX + barW - font.width(enVal), sy + 52,
                    enPct < 10 ? BubieUi.RED : theme.accent(), false);
            BubieUi.bar(g, theme, barX, sy + 61, barW, 3, enFrac, enPct < 10 ? BubieUi.RED : theme.accent());
        } else {
            int pct = info != null ? info.energy() : fallback.energy();
            String enLabel = Component.translatable("bubie.ui.info.energy").getString();
            String enVal = pct + "%";
            g.text(font, enLabel, barX, sy + 39, BubieUi.DIM, false);
            g.text(font, enVal, barX + barW - font.width(enVal), sy + 39,
                    pct < 10 ? BubieUi.RED : theme.accent(), false);
            BubieUi.bar(g, theme, barX, sy + 48, barW, 3, pct / 100F, pct < 10 ? BubieUi.RED : theme.accent());
            Component offlineMsg = Component.translatable(info == null ? "bubie.ui.info.loading" : "bubie.ui.info.offline");
            g.text(font, font.plainSubstrByWidth(offlineMsg.getString(), barW), barX, sy + 56, BubieUi.AMBER, false);
            return;
        }

        // Equipment section (Tool, Fuel, Drive, DJ Disc, 4 Chips = 8 read-only slots)
        ItemStack hoveredStack = ItemStack.EMPTY;
        int eqLabelY = sy + sh + 6;
        g.text(font, Component.translatable("bubie.ui.info.equipment"), left + PAD, eqLabelY, theme.inkSoft(), false);
        int eqY = eqLabelY + 10;
        int gridX = left + (W - 9 * 18) / 2;

        ItemStack[] eq = new ItemStack[8];
        eq[0] = info.tool();
        eq[1] = info.fuel();
        eq[2] = info.drive();
        eq[3] = info.disc();
        List<ItemStack> chips = info.chips();
        for (int i = 0; i < 4; i++) eq[4 + i] = i < chips.size() ? chips.get(i) : ItemStack.EMPTY;

        // Slots 0..3 on left, small gap, 4 chips on right (fits cleanly inside 9-slot width)
        int[] eqXs = {
                gridX, gridX + 18, gridX + 36, gridX + 54,
                gridX + 90, gridX + 108, gridX + 126, gridX + 144
        };
        for (int i = 0; i < eq.length; i++) {
            int slotX = eqXs[i];
            BubieUi.slot(g, theme, slotX, eqY);
            if (!eq[i].isEmpty()) {
                g.item(eq[i], slotX, eqY);
                g.itemDecorations(font, eq[i], slotX, eqY);
                if (mouseX >= slotX && mouseX < slotX + 16 && mouseY >= eqY && mouseY < eqY + 16) {
                    hoveredStack = eq[i];
                }
            }
        }

        // Storage section (Read-Only)
        int stLabelY = eqY + 21;
        g.text(font, Component.translatable("bubie.ui.info.inventory"), left + PAD, stLabelY, theme.inkSoft(), false);
        int used = 0;
        int unlocked = Math.min(36, Math.max(0, info.unlockedSlots()));
        List<ItemStack> storage = info.storage();
        for (int i = 0; i < Math.min(unlocked, storage.size()); i++) {
            if (!storage.get(i).isEmpty()) used++;
        }
        String capStr = used + "/" + unlocked;
        g.text(font, capStr, left + W - PAD - font.width(capStr) + 2, stLabelY, theme.inkSoft(), false);

        int stY = stLabelY + 10;
        int totalSlots = storageRows * 9;
        for (int i = 0; i < totalSlots; i++) {
            int slotX = gridX + (i % 9) * 18;
            int slotY = stY + (i / 9) * 18;
            if (i < unlocked) {
                BubieUi.slot(g, theme, slotX, slotY);
                ItemStack stack = i < storage.size() ? storage.get(i) : ItemStack.EMPTY;
                if (!stack.isEmpty()) {
                    g.item(stack, slotX, slotY);
                    g.itemDecorations(font, stack, slotX, slotY);
                    if (mouseX >= slotX && mouseX < slotX + 16 && mouseY >= slotY && mouseY < slotY + 16) {
                        hoveredStack = stack;
                    }
                }
            } else {
                BubieUi.lockedSlot(g, theme, slotX, slotY);
            }
        }

        if (!hoveredStack.isEmpty()) {
            g.setTooltipForNextFrame(font, hoveredStack, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && mouseX >= backX && mouseX < backX + backW && mouseY >= backY && mouseY < backY + backH) {
            if (minecraft != null) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
            leave();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void leave() {
        Minecraft mc = Minecraft.getInstance();
        if (hand != null && mc.player != null && WirelessStationItem.link(mc.player.getItemInHand(hand)) != null) {
            mc.gui.setScreen(new TrackerScreen(hand));
        } else {
            mc.gui.setScreen(null);
        }
    }

    @Override
    public void onClose() {
        leave();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
