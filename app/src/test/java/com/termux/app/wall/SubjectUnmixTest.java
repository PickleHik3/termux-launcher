package com.termux.app.wall;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The old background taken out of the subject's edge. */
public class SubjectUnmixTest {
    /** The photo's pixel where the subject {@code f} covers {@code a} of the background {@code b}. */
    private static int mixed(int f, int b, int a) {
        return Math.round((f * a + b * (255 - a)) / 255f);
    }

    @Test
    public void anEdgePixelGivesBackTheSubjectsOwnColourAtItsCover() {
        int f = 40;
        int b = 230;
        for (int a = 1; a < 255; a += 17) {
            int image = mixed(f, b, a);
            int premultiplied = SubjectUnmix.premultiplied(image, b, a);
            assertTrue("alpha " + a, Math.abs(premultiplied - Math.round(f * a / 255f)) <= 1);
        }
    }

    @Test
    public void overThePlateTheEdgeAddsUpToThePhoto() {
        // a F + (1 - a) B == I: at rest the subject over its plate is the photo exactly.
        int b = 180;
        int a = 100;
        int image = 120;
        int subject = SubjectUnmix.premultiplied(image, b, a);
        int drawn = Math.round(subject + b * (255 - a) / 255f);
        assertTrue(Math.abs(drawn - image) <= 1);
    }

    @Test
    public void theAnswerIsHeldBetweenNothingAndTheCover() {
        assertEquals(0, SubjectUnmix.premultiplied(10, 255, 100));
        assertEquals(100, SubjectUnmix.premultiplied(255, 0, 100));
        assertEquals(0, SubjectUnmix.premultiplied(200, 50, 0));
    }

    @Test
    public void toStraightLeavesSolidAndEmptyPixelsAndUnmixesTheEdge() {
        int plate = 0xFFFFFFFF;
        int[] image = {0xFF102030, 0xFF808080, 0xFF405060};
        int[] plates = {plate, plate, plate};
        int[] alpha = {255, 128, 0};
        SubjectUnmix.toStraight(image, plates, alpha, 3);
        assertEquals(0xFF102030, image[0]);
        assertEquals(0xFF405060, image[2]);
        // Grey over white at half cover is a darker subject: (128 - 127) / 0.5 rounds near 2.
        assertTrue(((image[1] >> 16) & 0xFF) < 10);
    }

    @Test
    public void aPlateWithNothingThereLeavesTheImage() {
        int[] image = {0xFF808080};
        SubjectUnmix.toStraight(image, new int[] {0}, new int[] {128}, 1);
        assertEquals(0xFF808080, image[0]);
        assertEquals(64, SubjectUnmix.premultiplied(128, 0, 0, 128));
    }

    @Test
    public void theShaderReadsThePlatesCoverAsTheJavaDoes() {
        assertTrue(SubjectUnmix.AGSL.contains("b.rgb + (1.0 - b.a) * i"));
    }
}
