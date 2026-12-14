package com.termux.app.surfaces;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceProperty;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceSlot;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class SurfaceEditorRowsTest {

    @Test
    public void everyRealCellHasExactlyOneRowAndNoPhantomCellDoes() {
        for (SurfaceSlot slot : SurfaceSlot.values()) {
            for (SurfaceProperty property : SurfaceProperty.values()) {
                SurfaceEditorRows.Row row = SurfaceEditorRows.forCell(slot, property);
                // Corners and Margin are edit mode's alone (spec one-bar-geometry-2026-12-13).
                if (TermuxAppSharedPreferences.surfaceOverrideKey(slot, property) != null
                        && !TermuxAppSharedPreferences.isEditModeShape(property)) {
                    assertNotNull(slot + "/" + property, row);
                    assertNotNull(row.read);
                    assertNotNull(row.write);
                    assertTrue(slot + "/" + property + " has no label", row.labelRes != 0);
                } else {
                    assertNull(slot + "/" + property, row);
                }
            }
        }
    }

    @Test
    public void everyBlurRowRunsToTheSharedFortyEightDpCap() {
        for (SurfaceSlot slot : SurfaceSlot.values()) {
            SurfaceEditorRows.Row row = SurfaceEditorRows.forCell(slot, SurfaceProperty.BLUR);
            if (row != null) assertEquals(slot.name(), AppearanceLooks.BLUR_MAX_DP, row.max);
        }
    }

    @Test
    public void everySlotHasAPageNamingIt() {
        Set<Integer> seen = new HashSet<>();
        for (SurfaceSlot slot : SurfaceSlot.values()) {
            SurfaceEditorRows.Page page = SurfaceEditorRows.page(slot);
            // Widgets and Sheets have no card until the editor wave.
            if (slot == SurfaceSlot.WIDGETS || slot == SurfaceSlot.SHEETS) continue;
            assertSame(slot, page.slot);
            assertTrue("two surfaces share a name", seen.add(page.labelRes));
            assertEquals(page.labelRes, SurfaceEditorRows.slotLabel(slot));
        }
    }

}
