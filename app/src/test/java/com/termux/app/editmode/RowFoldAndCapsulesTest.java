package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.view.ContextThemeWrapper;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/**
 * Edit mode's rows (2026-12-11): every row is one line, choices that do not fit beside their label
 * folding into a menu that shows the one in force; and each row stands in its own capsule.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class RowFoldAndCapsulesTest {

    private static Context context() {
        return new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            com.google.android.material.R.style.Theme_Material3_DayNight);
    }

    /** The rows the Wallpaper card's pages and the widgets' cards make: a choice ends where a switch does. */
    @Test public void aChoicesLastChipEndsWhereItsRowDoes() {
        Context context = context();
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        LinearLayout controls = new LinearLayout(context);
        TextView last = null;
        for (String rate : new String[] {"15 fps", "30 fps", "60 fps"}) {
            last = EditRows.KIT.chip(context, controls, rate, v -> { });
        }
        LabelRow row = EditRows.KIT.choiceRow(context, group, "Frame rate", controls);
        group.measure(View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        group.layout(0, 0, 4000, group.getMeasuredHeight());
        assertTrue(row.oneRow());
        assertEquals(4000, controls.getLeft() + last.getRight());
    }

    /** A view of a fixed natural size that fills whatever exact width it is given. */
    private static View box(Context context, int width, int height) {
        return new View(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                setMeasuredDimension(MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(widthSpec) : width, height);
            }
        };
    }

    private static TextView chip(Context context, LinearLayout row, String word, boolean chosen) {
        TextView chip = new TextView(context);
        chip.setText(word);
        chip.setOnClickListener(v -> {
            for (int i = 0; i < row.getChildCount(); i++) row.getChildAt(i).setSelected(row.getChildAt(i) == v);
            ChoiceMenu.chipShown(v);
        });
        chip.setSelected(chosen);
        row.addView(chip, new LinearLayout.LayoutParams(400, 40));
        return chip;
    }

    private static void lay(View view, int width) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    }

    @Test
    public void choicesThatDoNotFitFoldIntoAMenuOnTheLabelsRow() {
        Context context = context();
        LinearLayout chips = new LinearLayout(context);
        chip(context, chips, "None", false);
        chip(context, chips, "Motion blur", true);
        chip(context, chips, "Comet", false);
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.addView(chips);
        View label = box(context, 100, 20);
        LabelRow row = new LabelRow(context, label, scroll, 8, 52, 12, 4);
        ChoiceMenu menu = ChoiceMenu.offer(row, scroll);
        assertNotNull("a row of chips offers a menu", menu);
        lay(row, 300);
        assertTrue(row.folded());
        assertEquals("one line, a touch target tall", 52, row.getMeasuredHeight());
        assertEquals("the chips are laid out empty", 0, scroll.getWidth());
        assertEquals(300, menu.getRight());
        assertEquals("the menu shows the choice in force", "Motion blur", menu.getText().toString());
    }

    /** A short label leaves the menu its words, past half the row (Terminal colours: Wallpaper colours). */
    @Test
    public void theMenuTakesTheRoomAShortLabelLeaves() {
        Context context = context();
        LinearLayout chips = new LinearLayout(context);
        chip(context, chips, "Wallpaper colours", true);
        chip(context, chips, "Dracula", false);
        View label = box(context, 60, 20);
        LabelRow row = new LabelRow(context, label, chips, 8, 52, 12, 4);
        View menu = box(context, 200, 40);
        row.setMenu(menu);
        lay(row, 300);
        assertTrue(row.folded());
        assertEquals("all of its words, past half the row", 200, menu.getWidth());
        View wide = box(context, 280, 40);
        row.setMenu(wide);
        lay(row, 300);
        assertEquals("no more than the label leaves (300 - 8 - 60)", 232, wide.getWidth());
    }

    @Test
    public void choicesThatFitStayOnTheRowAndTheMenuStaysEmpty() {
        Context context = context();
        LinearLayout chips = new LinearLayout(context);
        View a = box(context, 60, 40);
        a.setClickable(true);
        chips.addView(a);
        View label = box(context, 100, 20);
        LabelRow row = new LabelRow(context, label, chips, 8, 52, 12, 4);
        ChoiceMenu.offer(row, chips);
        lay(row, 300);
        assertFalse(row.folded());
        assertTrue(row.oneRow());
        assertEquals(60, chips.getWidth());
    }

    /** TalkBack hears the row's label before the choice in force, and the choice as it changes. */
    @Test
    public void theMenuSaysItsLabelBeforeTheChoice() {
        Context context = context();
        LinearLayout chips = new LinearLayout(context);
        chip(context, chips, "None", true);
        TextView comet = chip(context, chips, "Comet", false);
        TextView label = new TextView(context);
        label.setText("Trail");
        ChoiceMenu menu = ChoiceMenu.offer(new LabelRow(context, label, chips, 8, 52, 12, 4), chips);
        assertNotNull(menu);
        assertEquals("Trail, None", menu.getContentDescription().toString());
        comet.performClick();
        assertEquals("Trail, Comet", menu.getContentDescription().toString());

        LinearLayout bare = new LinearLayout(context);
        chip(context, bare, "Off", true);
        ChoiceMenu unnamed = ChoiceMenu.offer(new LabelRow(context, box(context, 100, 20), bare, 8, 52, 12, 4), bare);
        assertNotNull(unnamed);
        assertEquals("a label that is not text leaves the choice alone", "Off",
            unnamed.getContentDescription().toString());
    }

    @Test
    public void picksInTheMenuTapTheChipAndTheMenuFollows() {
        Context context = context();
        LinearLayout chips = new LinearLayout(context);
        chip(context, chips, "None", true);
        TextView comet = chip(context, chips, "Comet", false);
        View label = box(context, 100, 20);
        LabelRow row = new LabelRow(context, label, chips, 8, 52, 12, 4);
        ChoiceMenu menu = ChoiceMenu.offer(row, chips);
        assertNotNull(menu);
        assertEquals("None", menu.getText().toString());
        List<TextView> choices = menu.choices();
        assertEquals(2, choices.size());
        comet.performClick();
        assertEquals("Comet", menu.getText().toString());
        comet.setVisibility(View.GONE);
        assertEquals("a hidden choice is not listed", 1, menu.choices().size());
    }

    @Test
    public void onlyARowOfChipsFolds() {
        Context context = context();
        LinearLayout other = new LinearLayout(context);
        other.addView(new android.widget.SeekBar(context));
        assertNull(ChoiceMenu.chipsOf(other));
        assertNull(ChoiceMenu.chipsOf(new View(context)));
    }

    @Test
    public void eachRowWearsItsOwnCapsuleAndHeadingsNone() {
        Context context = context();
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        group.addView(box(context, 100, 48));
        LinearLayout run = new LinearLayout(context);
        run.setOrientation(LinearLayout.VERTICAL);
        group.addView(run);
        TextView heading = new TextView(context);
        heading.setText("Size");
        RowCapsules.header(heading);
        group.addView(heading);
        RowCapsules.dress(group);
        // A run added after the dressing still gets the air between its rows.
        run.addView(box(context, 100, 48));
        run.addView(box(context, 100, 48));
        View gone = box(context, 100, 48);
        gone.setVisibility(View.GONE);
        run.addView(gone);
        lay(group, 400);
        assertTrue(RowCapsules.dressed(group));
        assertTrue(com.termux.app.surfaces.EditSurfaceLook.isPanel(group));
        RowCapsules capsules = (RowCapsules) group.getBackground();
        List<float[]> rows = capsules.rows();
        assertEquals("three rows and a heading; the gone row none", 4, rows.size());
        float density = context.getResources().getDisplayMetrics().density;
        float air = RowCapsules.ROW_AIR_DP * density;
        assertEquals("the run's rows have the air between them", air,
            rows.get(2)[0] - rows.get(1)[1], 1f);
        assertEquals("the group's rows too", air, rows.get(1)[0] - rows.get(0)[1], 1f);
        assertEquals("the heading wears none", 1f, rows.get(3)[2], 0f);
    }

    @Test
    public void aSingleMarkedColumnIsOneRow() {
        Context context = context();
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        LinearLayout picture = new LinearLayout(context);
        picture.setOrientation(LinearLayout.VERTICAL);
        RowCapsules.single(picture);
        picture.addView(box(context, 100, 20));
        picture.addView(box(context, 100, 48));
        group.addView(picture);
        RowCapsules.dress(group);
        lay(group, 400);
        List<float[]> rows = ((RowCapsules) group.getBackground()).rows();
        assertEquals(1, rows.size());
        assertEquals(68f, rows.get(0)[1] - rows.get(0)[0], 0.5f);
    }
}
