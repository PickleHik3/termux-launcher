package com.termux.app.controlbar.dock.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.core.content.ContextCompat;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

/**
 * Every kind of Dock block is whole: a saved name, a sentence title, an editor name and a glyph,
 * and its rules agree. A kind added without one of them fails here instead of
 * standing in the editor as "Search" with a house for a face (review 12-10, A-item-model).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DockBlockKindsTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Test public void everyKindHasItsNamesAndItsGlyph() {
        Map<String, DockBlock> names = new HashMap<>();
        Map<Integer, DockBlock> glyphs = new HashMap<>();
        for (DockBlock block : DockBlock.values()) {
            assertFalse(block + " saved name", block.id().isEmpty());
            assertEquals(block + " is found by its saved name", block, DockBlock.ofId(block.id()));
            assertFalse(block + " title", block.title().isEmpty());
            String name = mContext.getString(block.nameRes());
            assertFalse(block + " editor name", name.isEmpty());
            assertNotNull(block + " glyph", ContextCompat.getDrawable(mContext, block.glyphRes()));
            DockBlock before = names.put(name, block);
            assertEquals("two kinds share the name " + name, null, before);
            before = glyphs.put(block.glyphRes(), block);
            assertEquals(block + " wears " + before + "'s glyph", null, before);
            assertTrue(block + " least width", block.leastWidth() >= 1 && block.addWidth() >= block.leastWidth());
        }
    }

    @Test public void theKindsRulesAgree() {
        for (DockBlock block : DockBlock.values()) {
            if (block.isReading()) assertTrue(block + ": a reading is an item", block.isItem());
            if (block.isItem()) assertTrue(block + ": an item is a status item", block.isStatus());
            if (block.isSized()) assertTrue(block + ": a sized kind is an item", block.isItem());
            assertEquals(block + ": a reading opens a page", block.isReading(), block.page() != null);
            assertFalse(block + ": tall as the rows or sized, not both", block.isSized() && block.isTallAsRows());
        }
    }

    private static EnumSet<DockBlock> which(java.util.function.Predicate<DockBlock> test) {
        EnumSet<DockBlock> out = EnumSet.noneOf(DockBlock.class);
        for (DockBlock block : DockBlock.values()) if (test.test(block)) out.add(block);
        return out;
    }
}
