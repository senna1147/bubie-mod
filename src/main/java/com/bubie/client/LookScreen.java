package com.bubie.client;

import com.bubie.entity.BubieEntity;
import com.bubie.entity.Face;
import com.bubie.entity.Look;
import com.bubie.entity.Outfit;
import com.bubie.entity.OutfitSet;
import com.bubie.entity.Personality;
import com.bubie.network.BubieCommandPayload;
import com.bubie.network.RenamePayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * "Edit my Bubie": the My Bubie editor from bubie.gg, in the game. The Bubie on the left wears the look being tried
 * on (drag it to turn it); Save sends it to the server so every player sees it. Two tabs share the right side:
 * Appearance (casing, hoodie, light, eyes, mouth) and Outfits (the Christmas set). The whole window follows the
 * casing colour being tried on, in real time.
 */
public class LookScreen extends Screen {
    private static final int W = 324, H = 212, STAGE_X = 8, STAGE_Y = 20, STAGE_W = 112, STAGE_H = 140, RIGHT = 130;
    private static final int NAME_Y = STAGE_Y + STAGE_H + 5, NAME_H = 14;
    private static final int TAB_Y = 4, TAB_H = 14, CONTENT_Y = 24, BOTTOM_Y = H - 24;

    private record Hit(int x, int y, int w, int h, Runnable action, Component tip) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final Screen parent;
    private final BubieEntity bubie;
    private final List<Hit> hits = new ArrayList<>();
    private final String initialName;
    private String draftName;
    private EditBox nameBox;
    private Look look;
    private Personality personality;
    private int left, top;
    private int tab;
    private int outfitScroll, outfitMaxScroll;
    private static final float DEFAULT_YAW = -25.0F;
    private float yaw = DEFAULT_YAW;
    private boolean dragging;
    private double lastX;
    private long spinPause;

    public LookScreen(Screen parent, BubieEntity bubie) {
        super(Component.translatable("bubie.look.title"));
        this.parent = parent;
        this.bubie = bubie;
        this.look = bubie.getSavedLook();
        this.personality = bubie.getPersonality();
        this.initialName = bubie.hasCustomName() ? bubie.getCustomName().getString() : "";
        this.draftName = initialName;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        bubie.previewLook = look;
        nameBox = new EditBox(font, left + STAGE_X, top + NAME_Y, STAGE_W, NAME_H, Component.translatable("bubie.ui.rename"));
        nameBox.setMaxLength(BubieEntity.MAX_NAME);
        nameBox.setHint(Component.translatable("bubie.ui.rename"));
        nameBox.setValue(draftName);
        nameBox.setResponder(s -> draftName = s);
        addWidget(nameBox);
    }

    private void set(Look next) {
        if (next.outfit() != look.outfit()) {
            yaw = DEFAULT_YAW;
            spinPause = 0;
        }
        look = next;
        bubie.previewLook = next;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        bubie.previewLook = null;
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        if (minecraft.gui.screen() != this) bubie.previewLook = null;
    }

    private void save() {
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                new BubieCommandPayload(bubie.getId(), BubieCommandPayload.SET_LOOK, look.pack()));
        if (personality != bubie.getPersonality()) {
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                    new BubieCommandPayload(bubie.getId(), BubieCommandPayload.SET_PERSONALITY, personality.ordinal()));
        }
        if (!draftName.trim().equals(initialName)) {
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                    new RenamePayload(bubie.getId(), draftName));
        }
        onClose();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        hits.clear();
        int mx = mouseX - left, my = mouseY - top;
        BubieUi.Theme theme = BubieUi.Theme.of(look);
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        BubieUi.casing(g, theme, 0, 0, W, H);
        g.text(font, title, 8, 7, theme.ink(), false);
        tabs(g, theme, mx, my);

        // stage
        BubieUi.screen(g, theme, STAGE_X, STAGE_Y, STAGE_W, STAGE_H);
        for (int i = 0; i < 6; i++) {
            int y = STAGE_Y + STAGE_H - 34 + i * 6;
            g.fill(STAGE_X + 2, y, STAGE_X + STAGE_W, y + 1, theme.stageGrid());
        }
        g.pose().popMatrix();
        if (!dragging && System.currentTimeMillis() > spinPause) yaw += partialTick * 0.8F;
        drawBubie(g, left + STAGE_X, top + STAGE_Y, STAGE_W, STAGE_H);
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        Component hint = Component.translatable("bubie.look.drag");
        g.text(font, hint, STAGE_X + (STAGE_W - font.width(hint)) / 2, STAGE_Y + STAGE_H - 11, theme.dim(), false);

        if (tab == 0) appearance(g, theme, mx, my);
        else if (tab == 1) outfits(g, theme, mx, my);
        else firmware(g, theme, mx, my);

        // bottom row
        int bw = 44;
        button(g, theme, mx, my, STAGE_X, BOTTOM_Y, 54, Component.translatable("bubie.look.random"), false,
                () -> set(Look.random(bubie.getRandom())));
        button(g, theme, mx, my, STAGE_X + 58, BOTTOM_Y, 54, Component.translatable("bubie.look.default"), false, () -> set(Look.DEFAULT));
        button(g, theme, mx, my, W - 8 - bw * 2 - 4, BOTTOM_Y, bw, Component.translatable("gui.cancel"), false, this::onClose);
        button(g, theme, mx, my, W - 8 - bw, BOTTOM_Y, bw, Component.translatable("bubie.look.save"), true, this::save);
        g.pose().popMatrix();

        if (nameBox != null) nameBox.extractRenderState(g, mouseX, mouseY, partialTick);

        for (Hit hit : hits) {
            if (hit.tip() != null && hit.contains(mx, my)) g.setTooltipForNextFrame(font, hit.tip(), mouseX, mouseY);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        extractTransparentBackground(g);
    }

    /** Appearance: casing, hoodie, light, eyes and mouth. */
    private void appearance(GuiGraphicsExtractor g, BubieUi.Theme theme, int mx, int my) {
        int y = CONTENT_Y;
        y = swatches(g, theme, mx, my, y, "bubie.look.shell", Look.SHELLS, look.shell(), i -> set(look.withShell(i)), null);
        Component note = look.outfitType() != Outfit.NONE ? Component.translatable("bubie.look.cloth_overridden") : null;
        y = swatches(g, theme, mx, my, y, "bubie.look.cloth", Look.CLOTHS, look.cloth(), i -> set(look.withCloth(i)), note);
        y = swatches(g, theme, mx, my, y, "bubie.look.glow", Look.GLOWS, look.glow(), i -> set(look.withGlow(i)), null);
        y = picker(g, theme, mx, my, y, "bubie.look.eyes", "bubie.look.eyes." + Look.EYES.get(look.eyes()),
                () -> set(look.withEyes(look.eyes() - 1)), () -> set(look.withEyes(look.eyes() + 1)));
        picker(g, theme, mx, my, y, "bubie.look.mouth", "bubie.look.mouth." + Look.MOUTHS.get(look.mouth()),
                () -> set(look.withMouth(look.mouth() - 1)), () -> set(look.withMouth(look.mouth() + 1)));
    }

    /** Outfits, grouped by set. Scrolled by the wheel when more sets arrive. */
    private void outfits(GuiGraphicsExtractor g, BubieUi.Theme theme, int mx, int my) {
        int x = RIGHT, w = W - 8 - RIGHT, bottom = H - 30;
        int cardW = w - 6;
        g.enableScissor(x - 2, CONTENT_Y - 2, W - 6, bottom);
        int y = CONTENT_Y - outfitScroll;
        y = hatToggle(g, theme, mx, my, x, y, cardW, bottom);
        y = card(g, theme, mx, my, x, y, cardW, Outfit.NONE, Component.translatable("bubie.look.outfit.none"), bottom);
        for (OutfitSet set : OutfitSet.values()) {
            if (set == OutfitSet.NONE) continue;
            Outfit[] outfits = Outfit.of(set);
            if (outfits.length == 0) continue;
            y += 5;
            if (y + 10 >= CONTENT_Y && y <= bottom) {
                g.text(font, Component.translatable("bubie.outfit.set." + set.id()), x, y, theme.accent(), false);
            }
            y += 12;
            for (Outfit outfit : outfits) {
                y = card(g, theme, mx, my, x, y, cardW, outfit, Component.translatable("bubie.outfit." + outfit.id()), bottom);
            }
        }
        Outfit worn = look.outfitType();
        if (worn != Outfit.NONE) {
            y += 4;
            for (var line : font.split(Component.translatable("bubie.outfit." + worn.id() + ".desc"), cardW)) {
                if (y + 10 >= CONTENT_Y && y <= bottom) g.text(font, line, x, y, theme.dim(), false);
                y += 10;
            }
        }
        g.disableScissor();
        int contentH = (y + outfitScroll) - CONTENT_Y;
        int viewH = bottom - CONTENT_Y;
        outfitMaxScroll = Math.max(0, contentH - viewH);
        if (outfitScroll > outfitMaxScroll) outfitScroll = outfitMaxScroll;
        if (outfitMaxScroll > 0) {
            int sx = x + w - 3;
            g.fill(sx, CONTENT_Y, sx + 3, bottom, theme.screenDeep());
            int thumbH = Math.max(16, viewH * viewH / Math.max(1, contentH));
            int thumbY = CONTENT_Y + (viewH - thumbH) * outfitScroll / outfitMaxScroll;
            g.fill(sx, thumbY, sx + 3, thumbY + thumbH, theme.accent());
            g.fill(sx, thumbY, sx + 3, thumbY + 1, theme.accentLight());
        }
    }

    /**
     * The profession hat toggle, on top of the outfit list. In the bare hoodie it turns the job hat on or off; with an
     * outfit it puts the job hat in place of the outfit's own hat. Returns the next y.
     */
    private int hatToggle(GuiGraphicsExtractor g, BubieUi.Theme theme, int mx, int my, int x, int y, int w, int bottom) {
        int h = 16, next = y + h + 4;
        if (next < CONTENT_Y || y > bottom) return next;
        boolean on = look.showsJobHat();
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, hover ? theme.screenHover() : theme.screenLine());
        g.fill(x, y + h - 1, x + w, y + h, theme.screenDeep());
        int bx = x + 4, by = y + 3, bs = 10;
        g.fill(bx - 1, by - 1, bx + bs + 1, by + bs + 1, theme.outline());
        g.fill(bx, by, bx + bs, by + bs, on ? theme.accent() : theme.screenDeep());
        if (on) g.text(font, "✔", bx + 2, by + 1, theme.screenDeep(), false);
        g.text(font, Component.translatable("bubie.look.job_hat"), x + 19, y + 4, theme.accentLight(), false);
        Component tip = !BubieJobHatModel.hasHat(bubie.getJob()) ? Component.translatable("bubie.look.job_hat.tip_no_job")
                : look.outfitType() != Outfit.NONE ? Component.translatable("bubie.look.job_hat.tip_outfit") : null;
        hits.add(new Hit(x, y, w, h, () -> set(look.withShowsJobHat(!look.showsJobHat())), tip));
        return next;
    }

    /** One outfit row: a colour swatch, the name, and the active highlight; returns the next y. */
    private int card(GuiGraphicsExtractor g, BubieUi.Theme theme, int mx, int my, int x, int y, int w, Outfit outfit, Component name, int bottom) {
        int h = 20, next = y + h + 3;
        if (next < CONTENT_Y || y > bottom) return next;
        boolean active = look.outfitType() == outfit;
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, active ? theme.accent() : hover ? theme.screenHover() : theme.screenLine());
        if (!active) g.fill(x, y + h - 1, x + w, y + h, theme.screenDeep());
        else g.fill(x, y + h - 1, x + w, y + h, theme.accentDark());
        int[] colors = outfit == Outfit.NONE ? Look.CLOTHS.get(look.cloth()).ramp() : outfit.colors();
        int sx = x + 4, sy = y + 4, sw = 12;
        g.fill(sx - 1, sy - 1, sx + sw + 1, sy + sw + 1, theme.outline());
        for (int band = 0; band < 3; band++) {
            g.fill(sx, sy + band * 4, sx + sw, sy + band * 4 + 4, 0xFF000000 | colors[Math.min(band, colors.length - 1)]);
        }
        g.text(font, name, x + 21, y + 6, active ? theme.screenDeep() : theme.accentLight(), false);
        if (active) g.text(font, "✔", x + w - 12, y + 6, theme.screenDeep(), false);
        final int index = outfit.ordinal();
        hits.add(new Hit(x, y, w, h, () -> set(look.withOutfit(index)), null));
        return next;
    }

    private void firmware(GuiGraphicsExtractor g, BubieUi.Theme theme, int mx, int my) {
        int x = RIGHT, w = W - 8 - RIGHT, y = CONTENT_Y;
        g.text(font, Component.translatable("bubie.look.firmware.hint"), x, y, theme.inkSoft(), false);
        y += 12;
        for (Personality p : Personality.values()) {
            int h = 34;
            boolean active = personality == p;
            boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
            g.fill(x, y, x + w, y + h, active ? theme.accent() : hover ? theme.screenHover() : theme.screenLine());
            g.fill(x, y + h - 1, x + w, y + h, active ? theme.accentDark() : theme.screenDeep());
            int titleColor = active ? theme.screenDeep() : theme.accentLight();
            int descColor = active ? theme.screen() : theme.dim();
            g.text(font, Component.translatable(p.key()), x + 6, y + 4, titleColor, false);
            if (active) g.text(font, "✔", x + w - 12, y + 4, theme.screenDeep(), false);
            Component fullDesc = Component.translatable(p.descKey());
            var lines = font.split(fullDesc, w - 12);
            for (int li = 0; li < Math.min(2, lines.size()); li++) {
                g.text(font, lines.get(li), x + 6, y + 14 + li * 9, descColor, false);
            }
            final Personality chosen = p;
            hits.add(new Hit(x, y, w, h, () -> personality = chosen, lines.size() > 2 ? fullDesc : null));
            y += h + 3;
        }
    }

    private void tabs(GuiGraphicsExtractor g, BubieUi.Theme theme, int mx, int my) {
        String[] keys = {"bubie.look.tab.appearance", "bubie.look.tab.outfits", "bubie.look.tab.firmware"};
        int gap = 3, x = RIGHT, total = W - 8 - RIGHT;
        int w = (total - gap * (keys.length - 1)) / keys.length;
        for (int i = 0; i < keys.length; i++) {
            int tw = i == keys.length - 1 ? total - (w + gap) * i : w;
            Component label = Component.translatable(keys[i]);
            boolean active = tab == i;
            boolean hover = mx >= x && mx < x + tw && my >= TAB_Y && my < TAB_Y + TAB_H;
            BubieUi.button(g, theme, font, x, TAB_Y, tw, TAB_H, Component.empty(), active, hover);
            int lw = font.width(label);
            float scale = lw > tw - 4 ? (tw - 4) / (float) lw : 1.0F;
            g.pose().pushMatrix();
            g.pose().translate(x + tw / 2.0F, TAB_Y + (TAB_H - 8 * scale) / 2.0F);
            g.pose().scale(scale, scale);
            int color = active ? theme.screenDeep() : hover ? theme.accentLight() : theme.accent();
            g.text(font, label, (int) (-lw / 2.0F), 0, color, false);
            g.pose().popMatrix();
            final int index = i;
            hits.add(new Hit(x, TAB_Y, tw, TAB_H, () -> {
                tab = index;
                if (index == 1) outfitScroll = 0;
            }, null));
            x += tw + gap;
        }
    }

    private void drawBubie(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        float scale = 82.0F;
        var renderer = minecraft.getEntityRenderDispatcher().getRenderer(bubie);
        var state = renderer.createRenderState(bubie, 1.0F);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        if (state instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState living) {
            living.bodyRot = 180.0F + yaw;
            living.yRot = 0.0F;
            living.xRot = 0.0F;
        }
        Quaternionf pose = new Quaternionf().rotateZ(Mth.PI).rotateX(-0.18F);
        Quaternionf camera = new Quaternionf().rotateX(-0.18F);
        // feet 24 px above the bottom of the stage (the picture's origin is its centre)
        Vector3f feet = new Vector3f(0, (h / 2.0F - 24.0F) / scale, 0);
        g.entity(state, scale, feet, pose, camera, x, y, x + w, y + h);
    }

    private int swatches(GuiGraphicsExtractor g, BubieUi.Theme theme, int mx, int my, int y, String label, List<Look.Swatch> list,
                         int selected, java.util.function.IntConsumer pick, Component note) {
        Component text = Component.translatable(label);
        g.text(font, text, RIGHT, y, theme.inkSoft(), false);
        if (note != null) g.text(font, note, W - 8 - font.width(note), y, theme.dim(), false);
        y += 11;
        int size = 13, step = 15;
        for (int i = 0; i < list.size(); i++) {
            int sx = RIGHT + i * step;
            int[] ramp = list.get(i).ramp();
            boolean on = i == selected;
            boolean hover = mx >= sx && mx < sx + size && my >= y && my < y + size;
            if (on) g.fill(sx - 2, y - 2, sx + size + 2, y + size + 2, theme.accent());
            g.fill(sx - 1, y - 1, sx + size + 1, y + size + 1, on ? theme.outline() : hover ? theme.inkSoft() : theme.casingDeep());
            g.fill(sx, y, sx + size, y + size, 0xFF000000 | ramp[1]);
            g.fill(sx, y, sx + size, y + 2, 0xFF000000 | ramp[0]);
            g.fill(sx, y + size - 3, sx + size, y + size, 0xFF000000 | ramp[2]);
            final int index = i;
            hits.add(new Hit(sx, y, size, size, () -> pick.accept(index),
                    Component.translatable("bubie.color." + list.get(i).id())));
        }
        return y + size + 6;
    }

    private int picker(GuiGraphicsExtractor g, BubieUi.Theme theme, int mx, int my, int y, String label, String nameKey, Runnable prev, Runnable next) {
        g.text(font, Component.translatable(label), RIGHT, y, theme.inkSoft(), false);
        y += 11;
        int w = W - 8 - RIGHT;
        BubieUi.screen(g, theme, RIGHT, y, w, 20);
        button(g, theme, mx, my, RIGHT + 3, y + 3, 14, Component.literal("◀"), false, prev);
        button(g, theme, mx, my, RIGHT + w - 17, y + 3, 14, Component.literal("▶"), false, next);
        BubieUi.face(g, look, Face.IDLE, RIGHT + 22, y + 3, 1);
        Component name = Component.translatable(nameKey);
        g.text(font, name, RIGHT + 56 + (w - 76 - font.width(name)) / 2, y + 6, theme.accent(), false);
        return y + 26;
    }

    private void button(GuiGraphicsExtractor g, BubieUi.Theme theme, int mx, int my, int x, int y, int w, Component text, boolean active, Runnable action) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 14;
        if (active) {
            g.fill(x - 1, y - 1, x + w + 1, y + 15, theme.accentDark());
            BubieUi.button(g, theme, font, x, y, w, 14, text, true, hover);
        } else {
            g.fill(x, y, x + w, y + 14, hover ? theme.casingHi() : theme.casingShade());
            g.fill(x, y + 13, x + w, y + 14, theme.casingDeep());
            g.text(font, text, x + (w - font.width(text)) / 2, y + 3, theme.ink(), false);
        }
        hits.add(new Hit(x, y, w, 14, action, null));
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (nameBox != null) {
            if (nameBox.mouseClicked(event, doubleClick)) {
                setFocused(nameBox);
                nameBox.setFocused(true);
                return true;
            }
            nameBox.setFocused(false);
            if (getFocused() == nameBox) setFocused(null);
        }
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        double mx = mouseX - left, my = mouseY - top;
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            for (Hit hit : List.copyOf(hits)) {
                if (hit.contains(mx, my)) {
                    hit.action().run();
                    minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    return true;
                }
            }
            if (mx >= STAGE_X && mx < STAGE_X + STAGE_W && my >= STAGE_Y && my < STAGE_Y + STAGE_H) {
                dragging = true;
                lastX = mouseX;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (nameBox != null && nameBox.isFocused()) {
            if (event.isConfirmation() || event.isEscape()) {
                nameBox.setFocused(false);
                setFocused(null);
            } else {
                nameBox.keyPressed(event);
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (tab == 1 && mouseX >= left + RIGHT) {
            outfitScroll = Mth.clamp(outfitScroll - (int) (scrollY * 12), 0, outfitMaxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        double mouseX = event.x();
        if (dragging) {
            yaw -= (float) (mouseX - lastX) * 2.0F;
            lastX = mouseX;
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        if (dragging) {
            dragging = false;
            spinPause = System.currentTimeMillis() + 3000;
            return true;
        }
        return super.mouseReleased(event);
    }

    /** For the screenshot director. */
    void setLook(Look next) {
        set(next);
    }

    /** For the screenshot director: 0 = appearance, 1 = outfits. */
    void selectTab(int index) {
        tab = Mth.clamp(index, 0, 1);
    }
}
