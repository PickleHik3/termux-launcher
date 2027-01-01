package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.journal.StepStack;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;

/** What a visit to edit mode changed is handed on, and ends, as a whole. */
@RunWith(RobolectricTestRunner.class)
@Config(application = android.app.Application.class)
public class HomeEditsTest {

    private static EditSnapshot layout(int page) {
        return new EditSnapshot(Collections.emptyList(), Collections.singletonList(page), Collections.emptySet());
    }

    private static HomeEdits full() {
        HomeEdits edits = new HomeEdits();
        edits.pagesOpened = layout(1);
        edits.changed(layout(2));
        edits.adds.add(7);
        edits.replaced.put(-8, LauncherWidgetRecord.builtin(-8, "clock", new WidgetCellRect(0, 0, 1, 1), 0, null));
        edits.held.add(9);
        return edits;
    }

    private static Object read(Field field, HomeEdits edits) throws IllegalAccessException {
        field.setAccessible(true);
        Object value = field.get(edits);
        return value instanceof StepStack ? ((StepStack<?>) value).steps() : value;
    }

    private static boolean holdsNothing(Object value) {
        return value == null || value instanceof Collection && ((Collection<?>) value).isEmpty()
            || value instanceof Map && ((Map<?, ?>) value).isEmpty();
    }

    /** A new field has to be filled in {@link #full}, and then it is asked whether a rebuilt window gets it. */
    @Test public void aRebuiltWindowGetsEverything() throws IllegalAccessException {
        HomeEdits edits = full();
        HomeEdits copy = edits.copy();
        HomeEdits after = edits.next();
        for (Field field : HomeEdits.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) continue;
            assertFalse("fill " + field.getName() + " in full()", holdsNothing(read(field, edits)));
            assertEquals("handed on: " + field.getName(), read(field, edits), read(field, copy));
            assertTrue("ended: " + field.getName(), holdsNothing(read(field, after)));
        }
        edits.adds.clear();
        edits.steps.clear();
        assertEquals("what happens to one later is not the other's", Collections.singleton(7), copy.adds);
        assertEquals(1, copy.steps.size());
        assertNotSame(edits.steps, copy.steps);
    }

    /** The journal knows a step by its token: one given before the edits ended never names a step after them. */
    @Test public void noTokenIsGivenTwice() {
        HomeEdits edits = new HomeEdits();
        long last = edits.changed(layout(1));
        HomeEdits after = edits.next();
        assertNull(after.opening);
        assertTrue("a later token", after.changed(layout(2)) > last);
        assertFalse(after.steps.has(last));
        assertTrue("the rebuilt window counts on too", edits.copy().changed(layout(3)) > last);
    }

    @Test public void theFirstChangeIsWhatRevertGoesBackTo() {
        HomeEdits edits = new HomeEdits();
        assertTrue(edits.untouched());
        EditSnapshot first = layout(1);
        edits.changed(first);
        edits.changed(layout(2));
        assertEquals(first, edits.opening);
        assertEquals(2, edits.steps.size());
    }
}
