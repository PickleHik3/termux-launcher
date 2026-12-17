package com.termux.app.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Set;

import org.junit.Test;

/**
 * The levels the blur cache keeps when it lets a tried Look's levels go: every level the worn Look
 * can ask for, shown or not, and nothing a Look the person left behind asked for.
 */
public class GlassRadiiTest {

    private static final String[] SHIPPED = {TrmxLooks.CLEAR, TrmxLooks.FROSTED, TrmxLooks.TINTED,
        TrmxLooks.SOLID, TrmxLooks.PRISM};

    @Test
    public void everyLevelTheWornLookResolvesIsWanted() {
        for (boolean readable : new boolean[] {false, true}) {
            TrmxLookStore look = new StoredTrmxLookStore(new MemoryLookStore());
            look.setReadableGlass(readable);
            for (String id : SHIPPED) {
                look.pick(id, true);
                Set<Integer> wanted = GlassRadii.wanted(look);
                assertTrue(id, wanted.contains(0));
                for (TrmxSurface surface : TrmxSurface.values())
                    for (TrmxGlass.Stand stand : TrmxGlass.Stand.values())
                        assertTrue(id + " " + surface + " " + stand,
                            wanted.contains(TrmxGlass.resolve(surface, stand, look).blurDp));
                assertTrue(id + " drawer", wanted.contains(TrmxGlass.resolveFloored(look).blurDp));
                assertTrue(id + " editor",
                    wanted.contains(TrmxGlass.resolveEditor(look).blurDp));
            }
        }
    }

    @Test
    public void aLookLeftBehindIsNotWanted() {
        TrmxLookStore look = new StoredTrmxLookStore(new MemoryLookStore());
        look.pick(TrmxLooks.CLEAR, true);
        int clear = look.global(TrmxProperty.BLUR);
        look.pick(TrmxLooks.FROSTED, true);
        Set<Integer> wanted = GlassRadii.wanted(look);
        assertFalse("Clear's level goes once Frosted is worn", wanted.contains(clear));
        assertTrue(wanted.contains(look.global(TrmxProperty.BLUR)));
    }

    @Test
    public void theRaisedLeastBlurIsWantedWhileTheSwitchRaisesIt() {
        TrmxLookStore look = new StoredTrmxLookStore(new MemoryLookStore());
        look.setReadableGlass(true);
        look.pick(TrmxLooks.CLEAR, true);
        assertTrue(GlassRadii.wanted(look).contains(TrmxGlass.RAISED_BLUR_DP));
    }

    @Test
    public void extraLevelsJoinAndNegativeOnesAreIgnored() {
        Set<Integer> wanted = GlassRadii.wanted(null, 17, -1);
        assertEquals(2, wanted.size());
        assertTrue(wanted.contains(0));
        assertTrue(wanted.contains(17));
    }
}
