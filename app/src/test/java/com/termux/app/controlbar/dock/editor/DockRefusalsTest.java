package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;

import com.termux.R;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRefusal;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.edit.DockEdit;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The model's refusals name a typed reason, and each reason has one string that takes the arguments it is given. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DockRefusalsTest {

    private static final DockLayoutKind T = DockLayoutKind.TERMINAL;

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;

    private static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, C);
    }

    /** Terminal: one row of two pages, the second page full of keys. */
    private static DockLayouts fullSecondPage() {
        List<DockItem> full = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) full.add(key("k" + i, i));
        DockRow row = new DockRow(Arrays.asList(Collections.singletonList(key("esc", 0)), full),
            DockRow.Show.ALWAYS, false);
        DockLayout home = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 8 * C)))));
        return DockLayouts.linked(home, DockLayout.of(Collections.singletonList(row)));
    }

    @Test
    public void aBlockOnAFullLaterPageNamesTheFirstPageRule() {
        DockEdit.Result result = DockEdit.add(fullSecondPage(), T, 0, 1, DockBlock.MARKS);
        assertEquals(DockEdit.BLOCK_FIRST_PAGE, result.message());
        assertEquals(DockRefusal.BLOCK_FIRST_PAGE, result.reason());
        assertEquals(R.string.dock_refusal_first_page, result.reason().res);
    }

    @Test
    public void aButtonOnAFullPageSaysNoRoom() {
        DockEdit.Result result = DockEdit.add(fullSecondPage(), T, 0, 1, DockButton.of(DockAct.key("tab")));
        assertEquals(DockRefusal.NO_ROOM, result.reason());
        assertEquals(R.string.dock_refusal_no_room, result.reason().res);
    }

    @Test
    public void numbersCarryOver() {
        DockLayouts layouts = fullSecondPage();
        DockEdit.Result wide = DockEdit.resize(layouts, T, DockEdit.Spot.of(0, 0, 0), 0, DockLayout.UNITS + 1);
        assertEquals(DockRefusal.ROW_WIDTH, wide.reason());
        // The row's width is the line, which is no number to say: the refusal takes no arguments.
        assertArrayEquals(new Object[0], wide.args());
        assertArrayEquals(new Object[0], wide.reason().wordsArgs(wide.args()));
    }

    @Test
    public void aBlockNameStaysInTheEnglishAndOutOfTheTranslatedWords() {
        assertEquals("The clock is at most 3 rows tall.", DockRefusal.MOST_ROWS_TALL.say("clock", 3));
        assertArrayEquals(new Object[] {3}, DockRefusal.MOST_ROWS_TALL.wordsArgs("clock", 3));
        assertEquals("a block's name is the English's alone", 0, DockRefusal.BLOCK_WIDTH.wordsArgs("clock").length);
        assertEquals(0, DockRefusal.BLOCK_TWICE.wordsArgs("clock", "twice in row 1").length);
        assertEquals(0, DockRefusal.ONE_ROW_TALL.wordsArgs("clock").length);
    }

    @Test
    public void growingIntoARowThatShowsApartIsTyped() {
        DockEdit.Result result = DockEdit.setHeight(fullSecondPage(), T, DockEdit.Spot.of(0, 0, 0), 2);
        assertEquals(DockEdit.NO_ROW_UNDER, result.message());
        assertEquals(DockRefusal.NO_ROW_UNDER, result.reason());
    }

    @Test
    public void everyRefusalSaysItsEnglishAndHasOneStringThatTakesItsArguments() {
        Context context = ApplicationProvider.getApplicationContext();
        for (DockRefusal reason : DockRefusal.values()) {
            // The English formats with as many arguments as it names: a title where it takes text, else a number.
            Object[] sample = new Object[reason.argCount()];
            for (int i = 0; i < sample.length; i++) {
                sample[i] = reason.english.contains("%" + (i + 1) + "$s") ? "block" : Integer.valueOf(i + 2);
            }
            assertFalse(reason.name(), reason.say(sample).isEmpty());
            // Its string resolves with the arguments it is given, and takes no more than the English has.
            int[] uses = reason.wordsUses();
            for (int use : uses) assertTrue(reason + " takes an argument its English lacks", use < sample.length);
            assertEquals(uses.length, reason.wordsArgs(sample).length);
            String words = DockRefusals.say(context, reason, sample);
            assertFalse(reason + " string", words.isEmpty());
            assertFalse(reason + " left a placeholder: " + words, words.contains("%"));
            // A string that names more arguments than it is given would throw above; one that
            // names fewer leaves some given argument unused.
            for (int i = 0; i < uses.length; i++) {
                assertTrue(reason + " string does not use argument " + (i + 1) + ": " + words,
                    words.contains(String.valueOf(sample[uses[i]])));
            }
        }
    }

    /** A refusal given too few arguments is a model bug: it says the change is not allowed instead of throwing mid-drag. */
    @Test public void aRefusalShortOfItsArgumentsStillSaysSomething() {
        Context context = ApplicationProvider.getApplicationContext();
        assertEquals(context.getString(R.string.dock_editor_not_allowed),
            DockRefusals.say(context, DockRefusal.MOST_ROWS_TALL));
    }

    /** A refused result is said in its own string with its numbers. */
    @Test public void aResultIsSaidInItsStringWithItsNumbers() {
        Context context = ApplicationProvider.getApplicationContext();
        DockEdit.Result refused = DockEdit.Result.refused(DockRefusal.MOST_ROWS_TALL, "clock", 3);
        assertEquals(context.getString(DockRefusal.MOST_ROWS_TALL.res, 3), DockRefusals.say(context, refused));
        assertTrue(DockRefusals.say(context, refused).contains("3"));
    }
}
