package com.bubie.gametest;

import com.bubie.entity.Look;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

import java.io.DataInputStream;
import java.io.InputStream;

/** The profession hat: the look flag that turns it off, and its atlas. */
public class JobHatGameTests {

    /**
     * The flag rides in bit 27 of the packed look and in the save, and an older int without it reads as "show the hat",
     * which is what every existing Bubie gets.
     */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_5", timeoutTicks = 20)
    public static void jobHatFlagSurvivesPackAndSave(GameTestHelper helper) {
        Look plain = new Look(2, 3, 1, 4, 5);
        helper.assertTrue(!plain.hideJobHat(), "a fresh look shows the hat of its job");
        helper.assertTrue(Look.unpack(plain.pack()).equals(plain), "and packs into the same look");
        Look hidden = plain.withJobHat(false);
        helper.assertTrue(hidden.hideJobHat(), "the toggle hides it");
        Look read = Look.unpack(hidden.pack());
        helper.assertTrue(read.equals(hidden), "the flag packs in bit 27 without moving the rest: " + read);
        helper.assertTrue(Look.load(hidden.save()).hideJobHat(), "and survives a save");
        helper.assertTrue(!Look.load(plain.save()).hideJobHat(), "while the default saves nothing");
        helper.assertTrue(Look.unpack(hidden.pack() & ~(1 << 27)).equals(plain), "an int from before the flag shows the hat");
        helper.succeed();
    }

    /** Changing any colour, the face or the outfit in the editor keeps the hat hidden. */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_5", timeoutTicks = 20)
    public static void editingTheLookKeepsTheHatHidden(GameTestHelper helper) {
        Look hidden = new Look(2, 3, 1, 4, 5).withJobHat(false);
        Look[] edits = {hidden.withShell(1), hidden.withCloth(1), hidden.withGlow(2), hidden.withEyes(1),
                hidden.withMouth(2), hidden.withOutfit(1).withOutfit(0)};
        for (Look edit : edits) helper.assertTrue(edit.hideJobHat(), "the hat stays hidden after " + edit);
        helper.assertTrue(!hidden.withJobHat(true).hideJobHat(), "and the toggle brings it back");
        helper.succeed();
    }

    /**
     * With an outfit on, the job hat can take the place of the outfit's hat: the flag rides in bit 28 and the save, an
     * older int keeps the outfit's hat, and each case (hoodie, outfit) keeps its own choice.
     */
    @GameTest(template = BubieGameTests.FIELD, timeoutTicks = 20)
    public static void jobHatOverOutfitSurvivesPackAndSave(GameTestHelper helper) {
        Look maid = new Look(2, 3, 1, 4, 5).withOutfit(com.bubie.entity.Outfit.MAID);
        helper.assertTrue(!maid.showsJobHat(), "an outfit wears its own hat by default");
        Look over = maid.withShowsJobHat(true);
        helper.assertTrue(over.showsJobHat() && over.jobHatOverOutfit(), "the toggle puts the job hat over the outfit");
        helper.assertTrue(!over.hideJobHat(), "without touching the hoodie's choice");
        Look read = Look.unpack(over.pack());
        helper.assertTrue(read.equals(over), "the flag packs in bit 28 without moving the rest: " + read);
        helper.assertTrue(Look.load(over.save()).equals(over), "and survives a save");
        helper.assertTrue(Look.unpack(over.pack() & ~(1 << 28)).equals(maid), "an int from before the flag keeps the outfit's hat");

        Look hiddenInHoodie = new Look(2, 3, 1, 4, 5).withJobHat(false);
        Look dressed = hiddenInHoodie.withOutfit(com.bubie.entity.Outfit.SANTA).withShowsJobHat(true);
        helper.assertTrue(dressed.showsJobHat(), "the job hat over Santa's hat");
        helper.assertTrue(!dressed.withOutfit(0).showsJobHat(), "back in the hoodie the hat is still off");
        helper.succeed();
    }

    /** The atlas the hat model maps into is there and 128x128 (BubieJobHatModel's texture size). */
    @GameTest(template = BubieGameTests.FIELD, batch = "bubie_2_5", timeoutTicks = 20)
    public static void jobHatAtlasIs128(GameTestHelper helper) throws Exception {
        try (InputStream in = JobHatGameTests.class.getResourceAsStream("/assets/bubie/textures/entity/outfit/job_hats.png")) {
            helper.assertTrue(in != null, "job_hats.png is in the jar");
            DataInputStream data = new DataInputStream(in);
            data.skipNBytes(16); // PNG signature, IHDR length and type
            int w = data.readInt(), h = data.readInt();
            helper.assertTrue(w == 128 && h == 128, "the atlas is 128x128, is " + w + "x" + h);
        }
        helper.succeed();
    }
}
