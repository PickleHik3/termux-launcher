package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.IdentityHashMap;
import java.util.Map;

import org.junit.Test;

/**
 * "One Drawable, one view" for the keyboard's material: a model of the activity's two writers (the
 * host setter and the sheet dress) driven by {@link KeyboardMaterialHost}, with the assertion that
 * no Drawable is ever on two views.
 */
public class KeyboardSheetHostingTest {

    private static final class View {
        Object background;
    }

    private final View keys = new View();
    private final View frame = new View();
    private final Object sheet = new Object();
    private final Object glass = new Object();

    /** The activity's setKeyboardHostBackground: the keys' host is bare while floating. */
    private void setBackground(View view, Object background, boolean floating) {
        if (view == keys && KeyboardMaterialHost.keysHostBare(floating)) {
            keys.background = null;
            return;
        }
        view.background = background;
    }

    private void assertOneDrawableOneView() {
        Map<Object, View> seen = new IdentityHashMap<>();
        for (View v : new View[] {keys, frame}) {
            if (v.background == null) continue;
            assertFalse("a drawable is on two views", seen.containsKey(v.background));
            seen.put(v.background, v);
        }
    }

    @Test
    public void hideAndReshowFloatingWithDrawerOpen() {
        // Floating, glass and the engaged sheet on the frame.
        frame.background = sheet;
        // Hidden-state pass clears the keys' host: it must not receive the frame's sheet.
        setBackground(keys, null, true);
        assertNull(keys.background);
        assertSame(sheet, frame.background);
        assertOneDrawableOneView();
        // Reshown: the dress sets the frame's glass, the keys' host stays bare.
        setBackground(frame, glass, true);
        setBackground(keys, glass, true);
        assertNull(keys.background);
        assertSame(glass, frame.background);
        assertOneDrawableOneView();
    }

    @Test
    public void dockedKeysHostWearsMaterialAndTheFrameNone() {
        setBackground(keys, glass, false);
        assertSame(glass, keys.background);
        assertNull(frame.background);
        assertOneDrawableOneView();
    }

    @Test
    public void exactlyOneViewMayWearInEveryForm() {
        for (boolean floating : new boolean[] {false, true}) {
            int may = 0;
            if (KeyboardMaterialHost.mayWear(keys, keys, frame, floating)) may++;
            if (KeyboardMaterialHost.mayWear(frame, keys, frame, floating)) may++;
            assertEquals(1, may);
        }
        // Floating before its card is built: nothing wears it.
        assertFalse(KeyboardMaterialHost.mayWear(keys, keys, null, true));
    }

    @Test
    public void floatingSheetUsesFrameRadius() {
        assertEquals(26f, KeyboardMaterialHost.sheetTopRadiusPx(true, 26f, 40f, 44f), 1e-4f);
        assertEquals(44f, KeyboardMaterialHost.sheetTopRadiusPx(false, 26f, 40f, 44f), 1e-4f);
        assertEquals(0f, KeyboardMaterialHost.sheetTopRadiusPx(false, 26f, -1f, -1f), 1e-4f);
        assertTrue(KeyboardMaterialHost.sheetTopRadiusPx(true, 26f, 0f, 0f) > 0f);
    }

    /**
     * A keyboard card of its own is clipped to its rounded outline: a sheet run on below it lost
     * its bottom edge and rim there (pong 2026-12-18, Floating Style). Docked's slice runs on into
     * the screen's edge.
     */
    @Test
    public void onlyADockedSliceRunsOnBelowTheHost() {
        // The Floating Style's keyboard: a card on the keys' host, not the floating frame.
        assertEquals(0, KeyboardMaterialHost.sheetExtendBelowPx(false, true, 26f));
        assertEquals(0, KeyboardMaterialHost.sheetExtendBelowPx(true, false, 26f));
        assertEquals(27, KeyboardMaterialHost.sheetExtendBelowPx(false, false, 26.3f));
        assertEquals(0, KeyboardMaterialHost.sheetExtendBelowPx(false, false, -1f));
    }
}
