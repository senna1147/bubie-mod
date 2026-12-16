package com.bubie.entity;

/**
 * A collection of outfits shown together in the editor (Christmas, Maid, and later Halloween, Summer, jobs…).
 * Lists only grow at the end: the packed look stores the {@link Outfit#ordinal()} of the chosen outfit.
 */
public enum OutfitSet {
    NONE("none"),
    CHRISTMAS("christmas"),
    /** The maid café set: a black dress, a white apron and a frilled headband. */
    MAID("maid"),
    /** Fantasy adventures: starry wizard robes and pointed hat. */
    FANTASY("fantasy"),
    /** Deep-space explorer gear with antenna and oxygen pack. */
    SPACE("space"),
    /** Cozy animal-inspired outfits. */
    CUTE("cute");

    private final String id;

    OutfitSet(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }
}
