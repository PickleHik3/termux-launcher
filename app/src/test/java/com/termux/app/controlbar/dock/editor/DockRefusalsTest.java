package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.termux.R;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.edit.DockEdit;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The model's refusals reach the user translated, and a full later page names the first-page rule. */
public class DockRefusalsTest {

    private static final DockLayoutKind T = DockLayoutKind.TERMINAL;

    private static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first);
    }

    /** Terminal: one row of two pages, the second page full of keys. */
    private static DockLayouts fullSecondPage() {
        List<DockItem> full = new java.util.ArrayList<>();
        for (int i = 0; i < DockLayout.DEFAULT_CELLS; i++) full.add(key("k" + i, i));
        DockRow row = new DockRow(Arrays.asList(Collections.singletonList(key("esc", 0)), full),
            DockRow.Show.ALWAYS, false);
        DockLayout home = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 8)))));
        return DockLayouts.linked(home, DockLayout.of(Collections.singletonList(row)));
    }

    @Test
    public void aBlockOnAFullLaterPageNamesTheFirstPageRule() {
        DockEdit.Result result = DockEdit.add(fullSecondPage(), T, 0, 1, DockBlock.MARKS);
        assertEquals(DockEdit.BLOCK_FIRST_PAGE, result.message());
        assertEquals(R.string.dock_refusal_first_page, DockRefusals.of(result.message()).res);
    }

    @Test
    public void aButtonOnAFullPageSaysNoRoom() {
        DockEdit.Result result = DockEdit.add(fullSecondPage(), T, 0, 1, DockButton.of(DockAct.key("tab")));
        assertEquals(R.string.dock_refusal_no_room, DockRefusals.of(result.message()).res);
    }

    @Test
    public void numbersCarryOver() {
        DockLayouts layouts = fullSecondPage();
        DockEdit.Result wide = DockEdit.resize(layouts, T, DockEdit.Spot.of(0, 0, 0), 0, 40);
        DockRefusals.Words words = DockRefusals.of(wide.message());
        assertNotNull(wide.message(), words);
        assertEquals(R.string.dock_refusal_row_width, words.res);
        assertArrayEquals(new Object[] {layouts.of(T).cells()}, words.args);
    }

    @Test
    public void growingIntoARowThatShowsApartIsTranslated() {
        assertEquals(R.string.dock_refusal_rows_show_apart, DockRefusals.of(DockEdit.ROWS_SHOW_APART).res);
    }

    @Test
    public void everyRefusalOfATallerHeightIsTranslated() {
        assertEquals(R.string.dock_refusal_no_row_under, DockRefusals.of(DockEdit.NO_ROW_UNDER).res);
        assertEquals(R.string.dock_refusal_no_room_height,
            DockRefusals.of("There is no room to make it that tall.").res);
        assertEquals(R.string.dock_refusal_one_row_least, DockRefusals.of("It must be at least one row tall.").res);
        assertEquals(R.string.dock_refusal_one_row_tall, DockRefusals.of("The Status is one row tall.").res);
        assertEquals(R.string.dock_refusal_most_rows_tall, DockRefusals.of("The clock is at most 3 rows tall.").res);
    }

    @Test
    public void aBottomRowButtonTallerSaysThereIsNoRowUnder() {
        DockEdit.Result result = DockEdit.setHeight(fullSecondPage(), T, DockEdit.Spot.of(0, 0, 0), 2);
        assertEquals(DockEdit.NO_ROW_UNDER, result.message());
        assertNotNull(DockRefusals.of(result.message()));
    }

    @Test
    public void anUnknownSentenceIsLeftAsItIs() {
        assertNull(DockRefusals.of("Something else entirely."));
        assertNull(DockRefusals.of(null));
    }
}
