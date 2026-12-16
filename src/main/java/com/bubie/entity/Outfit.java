package com.bubie.entity;

import com.bubie.Bubie;
import net.minecraft.resources.ResourceLocation;

/**
 * An outfit a Bubie can wear: a painted overlay on the body texture plus a few 3D pieces on the head/torso
 * (a hat, a pompom, a bell). Outfits are free to change in the editor and are saved by name, like the colours.
 * Lists only grow at the end: the packed look stores the ordinal.
 */
public enum Outfit {
    NONE("none", OutfitSet.NONE, false, true, "E8DEC9", "DDCBB2", "BFA586"),
    SANTA("santa", OutfitSet.CHRISTMAS, true, false, "C93434", "FFFDF8", "F4BF69"),
    ELF("elf", OutfitSet.CHRISTMAS, true, false, "2F8A4E", "C93434", "F4BF69"),
    MAID("maid", OutfitSet.MAID, true, false, "FFFDF8", "38333A", "1B181E"),
    WIZARD("wizard", OutfitSet.FANTASY, true, false, "31427A", "1D2547", "F4BF69"),
    ASTRO("astro", OutfitSet.SPACE, true, false, "F5F3EE", "E87A35", "3E6FA8"),
    CAT("cat", OutfitSet.CUTE, true, false, "4A4352", "F7A8C4", "F4BF69");

    private final String id;
    private final OutfitSet set;
    /** Whether the 3D hood at the back is hidden while wearing it (a coat replaces the hoodie). */
    private final boolean hidesHood;
    /** Whether the hoodie colour is still used by the body texture (only the bare hoodie). */
    private final boolean usesClothColor;
    /** Three representative colours for the editor's swatch, light to dark. */
    private final int[] colors;
    private final ResourceLocation bodyTexture, texture3d;

    Outfit(String id, OutfitSet set, boolean hidesHood, boolean usesClothColor, String... hex) {
        this.id = id;
        this.set = set;
        this.hidesHood = hidesHood;
        this.usesClothColor = usesClothColor;
        int[] ramp = new int[hex.length];
        for (int i = 0; i < hex.length; i++) {
            String h = hex[i].startsWith("#") ? hex[i].substring(1) : hex[i];
            ramp[i] = 0xFF000000 | Integer.parseInt(h, 16);
        }
        this.colors = ramp;
        boolean bare = id.equals("none");
        this.bodyTexture = bare ? null : Bubie.id("textures/entity/outfit/" + id + "_body.png");
        this.texture3d = bare ? null : Bubie.id("textures/entity/outfit/" + id + "_3d.png");
    }

    public String id() {
        return id;
    }

    public OutfitSet set() {
        return set;
    }

    public boolean hidesHood() {
        return hidesHood;
    }

    public boolean usesClothColor() {
        return usesClothColor;
    }

    public int[] colors() {
        return colors;
    }

    /** The 64×64 overlay painted over the body texture, or null for the bare hoodie. */
    public ResourceLocation bodyTexture() {
        return bodyTexture;
    }

    /** The 64×64 texture of the 3D pieces, or null for the bare hoodie. */
    public ResourceLocation texture3d() {
        return texture3d;
    }

    public static Outfit byIndex(int index) {
        Outfit[] all = values();
        return index >= 0 && index < all.length ? all[index] : NONE;
    }

    public static Outfit byId(String id) {
        for (Outfit outfit : values()) if (outfit.id.equals(id)) return outfit;
        return NONE;
    }

    public static int count() {
        return values().length;
    }

    /** Outfits of one set, in enum order (for the editor's sections). */
    public static Outfit[] of(OutfitSet set) {
        return java.util.Arrays.stream(values()).filter(o -> o.set == set).toArray(Outfit[]::new);
    }
}
