package com.bubie.client;

import com.bubie.entity.BubieEntity;
import com.bubie.entity.Face;
import com.bubie.entity.Look;
import com.bubie.entity.Mode;
import com.bubie.entity.Status;
import com.bubie.item.WirelessStationItem;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;

import javax.annotation.Nullable;

/**
 * Full-screen CRT viewfinder drawn over the Bubie's live POV.
 * Esc or the top-right camera button returns to the Station screen (if opened from it),
 * the Wireless Station tracker (if opened from it), or to the game.
 */
public class BubieCamScreen extends Screen {
    private static final int ARM = 20, T = 3, M = 6, BTN = BubieUi.CAM_ICON;

    @Nullable
    private final InteractionHand hand;
    @Nullable
    private final Screen parent;
    private int ticks;

    public BubieCamScreen(@Nullable InteractionHand hand) {
        this(hand, null);
    }

    public BubieCamScreen(@Nullable InteractionHand hand, @Nullable Screen parent) {
        super(Component.empty());
        this.hand = hand;
        this.parent = parent;
    }

    private int btnX() {
        return width - M - BTN - 4;
    }

    private int btnY() {
        return M + 8;
    }

    /** The feed itself is the background: no blur and no dark tint over the live world. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void tick() {
        ticks++;
        if (minecraft == null || minecraft.player == null) {
            leave();
            return;
        }
        BubieCam.tick();
        if (!BubieCam.isActive()) leave();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int w = width, h = height;
        // Subtle 1px outer frame & CRT scanlines
        g.fill(0, 0, w, 1, BubieUi.RED);
        g.fill(0, h - 1, w, h, BubieUi.RED);
        g.fill(0, 0, 1, h, BubieUi.RED);
        g.fill(w - 1, 0, w, h, BubieUi.RED);
        for (int y = 0; y < h; y += 4) g.fill(0, y, w, y + 1, 0x0B000000);

        // Amber viewfinder corner brackets
        g.fill(M, M, M + ARM, M + T, BubieUi.AMBER);
        g.fill(M, M, M + T, M + ARM, BubieUi.AMBER);
        g.fill(w - M - ARM, M, w - M, M + T, BubieUi.AMBER);
        g.fill(w - M - T, M, w - M, M + ARM, BubieUi.AMBER);
        g.fill(M, h - M - T, M + ARM, h - M, BubieUi.AMBER);
        g.fill(M, h - M - ARM, M + T, h - M, BubieUi.AMBER);
        g.fill(w - M - ARM, h - M - T, w - M, h - M, BubieUi.AMBER);
        g.fill(w - M - T, h - M - ARM, w - M, h - M, BubieUi.AMBER);

        // Top-left CRT telemetry tag: live mini Bubie avatar + LIVE badge + name + status + battery %
        boolean blink = (ticks / 12) % 2 == 0;
        BubieEntity bubie = BubieCam.watching();
        int lx = M + 24, ly = M + 5;
        int cardW = 166, cardH = 34;
        g.fill(lx - 4, ly - 3, lx + cardW, ly + cardH, 0x991B181E);
        g.fill(lx - 4, ly - 3, lx + cardW, ly - 2, BubieUi.SCREEN_LINE);
        g.fill(lx - 4, ly + cardH - 1, lx + cardW, ly + cardH, BubieUi.SCREEN_LINE);

        int tx = lx;
        if (bubie != null) {
            Look look = bubie.getLook();
            BubieUi.Theme theme = BubieUi.Theme.of(look);
            int ax = lx, ay = ly + 5;
            g.fill(ax - 2, ay - 2, ax + LookTextures.SCREEN_W + 2, ay + LookTextures.SCREEN_H + 2, theme.casing());
            g.fill(ax - 2, ay - 2, ax + LookTextures.SCREEN_W + 2, ay - 1, theme.casingHi());
            g.fill(ax - 2, ay + LookTextures.SCREEN_H + 1, ax + LookTextures.SCREEN_W + 2, ay + LookTextures.SCREEN_H + 2, theme.casingDeep());
            g.fill(ax - 1, ay - 1, ax + LookTextures.SCREEN_W + 1, ay + LookTextures.SCREEN_H + 1, BubieUi.SCREEN_DEEP);
            g.fill(ax, ay, ax + LookTextures.SCREEN_W, ay + LookTextures.SCREEN_H, BubieUi.SCREEN);
            Identifier faceTex = liveFaceTexture(bubie);
            g.blit(RenderPipelines.GUI_TEXTURED, faceTex, ax, ay,
                    LookTextures.SCREEN_X, LookTextures.SCREEN_Y,
                    LookTextures.SCREEN_W, LookTextures.SCREEN_H,
                    LookTextures.SCREEN_W, LookTextures.SCREEN_H,
                    LookTextures.FACE_SIZE, LookTextures.FACE_SIZE);
            tx = ax + LookTextures.SCREEN_W + 7;
        }

        int rightEdge = lx + cardW - 4;
        g.text(font, Component.translatable("bubie.ui.cam.live"), tx, ly,
                blink ? BubieUi.RED : BubieUi.AMBER, false);
        if (bubie != null) {
            String pct = Math.round(bubie.energyFraction() * 100) + "%";
            g.text(font, pct, rightEdge - font.width(pct), ly,
                    bubie.energyFraction() < 0.1F ? BubieUi.RED : BubieUi.GREEN, false);

            int textW = rightEdge - tx;
            String name = font.plainSubstrByWidth(bubie.getDisplayName().getString(), textW);
            g.text(font, name, tx, ly + 11, BubieUi.AMBER_LIGHT, false);

            Status st = bubie.getStatus();
            String statusLine = statusSummary(bubie, st);
            statusLine = font.plainSubstrByWidth(statusLine, textW);
            int statusColor = st.problem ? BubieUi.AMBER : 0xFFCFC8BD;
            g.text(font, statusLine, tx, ly + 22, statusColor, false);
        }

        // Top-right close camera button
        int bx = btnX(), by = btnY();
        boolean hover = mouseX >= bx && mouseX < bx + BTN && mouseY >= by && mouseY < by + BTN;
        g.fill(bx - 1, by - 1, bx + BTN + 1, by + BTN + 1, BubieUi.SCREEN_DEEP);
        BubieUi.camIcon(g, bx, by, true, hover, true);
        if (hover) g.setTooltipForNextFrame(font, Component.translatable("bubie.ui.cam.stop"), mouseX, mouseY);

        // Bottom hint pill
        Component hint = Component.translatable("bubie.ui.cam.hint");
        int hw = font.width(hint);
        int hx = (w - hw) / 2, hy = h - M - 14;
        g.fill(hx - 5, hy - 2, hx + hw + 5, hy + 10, 0x881B181E);
        g.text(font, hint, hx, hy, BubieUi.AMBER_LIGHT, false);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == InputConstants.MOUSE_BUTTON_LEFT && mouseX >= btnX() && mouseX < btnX() + BTN && mouseY >= btnY() && mouseY < btnY() + BTN) {
            if (minecraft != null) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
            leave();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void leave() {
        BubieCam.stop();
        Minecraft mc = Minecraft.getInstance();
        if (parent != null && mc.player != null
                && (!(parent instanceof AbstractContainerScreen<?> container) || mc.player.containerMenu == container.getMenu())) {
            mc.gui.setScreen(parent);
        } else if (hand != null && mc.player != null && WirelessStationItem.link(mc.player.getItemInHand(hand)) != null) {
            mc.gui.setScreen(new TrackerScreen(hand));
        } else {
            mc.gui.setScreen(null);
        }
    }

    @Override
    public void removed() {
        BubieCam.stop();
        super.removed();
    }

    @Override
    public void onClose() {
        leave();
    }

    private Identifier liveFaceTexture(BubieEntity bubie) {
        Look look = bubie.getLook();
        if (bubie.hurtTime >= 5 || bubie.isStartleGlitch()) {
            return LookTextures.glitch(look, ticks);
        }
        Face face = bubie.getFace();
        if (face == Face.MUSIC) {
            return LookTextures.music(look, ticks / 3);
        }
        if (bubie.getStatus() == Status.CHARGING) {
            return LookTextures.charging(look, Math.round(bubie.energyFraction() * 100), ticks / 8);
        }
        if (bubie.isScreensaverActive()) {
            return LookTextures.screensaver(look, ticks / 3);
        }
        boolean faceBlink = face == Face.IDLE && (ticks % 110) < 3;
        return LookTextures.face(look, face, faceBlink);
    }

    private static String statusSummary(BubieEntity bubie, Status status) {
        String st = (status.problem ? "⚠ " : "") + bubie.statusText().getString();
        if (bubie.getMode() == Mode.WORK && bubie.getJob().works()) {
            return Component.translatable(bubie.getJob().key()).getString() + " · " + st;
        }
        return st;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
