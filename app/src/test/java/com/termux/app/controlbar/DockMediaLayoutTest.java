package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.RectF;
import android.os.Build;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.DockItemForm.Form;
import com.termux.app.controlbar.DockMediaLayout.Target;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Now playing's parts stand inside the item, apart, each button big enough for a thumb, and a tap reads them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DockMediaLayoutTest {

    private static final float DENSITY = 2.75f;
    private static final float CELL = 46f * DENSITY;
    private static final float LINE = 44f * DENSITY;
    private static final float VALUE = 16f * DENSITY;
    private static final float CAPTION = 13f * DENSITY;

    @NonNull
    private static DockMediaLayout place(@NonNull Form form, int cells, int lines) {
        DockMediaLayout layout = new DockMediaLayout();
        layout.place(form, new RectF(10f, 20f, 10f + cells * CELL, 20f + lines * LINE), DENSITY, VALUE, CAPTION);
        return layout;
    }

    private static void inside(@NonNull String what, @NonNull RectF part, int cells, int lines) {
        RectF cell = new RectF(10f, 20f, 10f + cells * CELL, 20f + lines * LINE);
        assertTrue(what + " " + part + " inside " + cell, part.isEmpty() || (part.left >= cell.left - 0.01f
            && part.top >= cell.top - 0.01f && part.right <= cell.right + 0.01f && part.bottom <= cell.bottom + 0.01f));
    }

    private static void thumb(@NonNull String what, @NonNull RectF button) {
        assertFalse(what + " shown", button.isEmpty());
        assertTrue(what + " big enough for a thumb", button.width() >= DockMediaLayout.LEAST_BUTTON_DP * DENSITY - 0.01f);
    }

    private static void apart(@NonNull RectF a, @NonNull RectF b) {
        assertTrue(a + " and " + b + " apart", a.isEmpty() || b.isEmpty() || !RectF.intersects(a, b)
            || a.right <= b.left + 0.01f || b.right <= a.left + 0.01f || a.bottom <= b.top + 0.01f || b.bottom <= a.top + 0.01f);
    }

    private static void sound(@NonNull DockMediaLayout l, int cells, int lines) {
        RectF[] parts = {l.cover, l.title, l.artist, l.progress, l.previous, l.play, l.next};
        for (RectF part : parts) inside("part", part, cells, lines);
        RectF[] buttons = {l.previous, l.play, l.next};
        for (int i = 0; i < buttons.length; i++) {
            apart(buttons[i], l.cover);
            apart(buttons[i], l.title);
            for (int k = i + 1; k < buttons.length; k++) apart(buttons[i], buttons[k]);
        }
    }

    @Test public void oneLineThreeCellsIsTheTitleThenPlay() {
        DockMediaLayout l = place(Form.MEDIA_LINE, 3, 1);
        sound(l, 3, 1);
        thumb("play", l.play);
        assertTrue(l.previous.isEmpty() && l.next.isEmpty() && l.cover.isEmpty());
        assertTrue("the title before the button", l.title.right <= l.play.left);
        assertEquals(Target.PLAY, l.targetAt(l.play.centerX(), l.play.centerY()));
        assertEquals(Target.ELSEWHERE, l.targetAt(l.title.centerX(), l.title.centerY()));
    }

    @Test public void oneLineFiveCellsHasTheThreeButtons() {
        DockMediaLayout l = place(Form.MEDIA_LINE_BUTTONS, 5, 1);
        sound(l, 5, 1);
        thumb("previous", l.previous);
        thumb("play", l.play);
        thumb("next", l.next);
        assertTrue(l.previous.right <= l.play.left + 0.01f && l.play.right <= l.next.left + 0.01f);
        assertEquals(Target.PREVIOUS, l.targetAt(l.previous.centerX(), l.previous.centerY()));
        assertEquals(Target.NEXT, l.targetAt(l.next.centerX(), l.next.centerY()));
    }

    @Test public void theCoverAloneIsASquare() {
        DockMediaLayout l = place(Form.MEDIA_COVER, 2, 2);
        sound(l, 2, 2);
        assertEquals(l.cover.width(), l.cover.height(), 0.01f);
        assertTrue(l.play.isEmpty() && l.title.isEmpty());
        assertEquals(Target.ELSEWHERE, l.targetAt(l.cover.centerX(), l.cover.centerY()));
    }

    @Test public void threeCellsTwoLinesIsCoverTitleAndPlay() {
        DockMediaLayout l = place(Form.MEDIA_COVER_TITLE, 3, 2);
        sound(l, 3, 2);
        assertFalse(l.cover.isEmpty());
        assertFalse(l.title.isEmpty());
        thumb("play", l.play);
        assertTrue(l.previous.isEmpty() && l.artist.isEmpty());
        assertTrue("the words beside the cover", l.title.left > l.cover.right);
    }

    @Test public void fiveCellsTwoLinesAddsArtistAndButtons() {
        DockMediaLayout l = place(Form.MEDIA_CARD, 5, 2);
        sound(l, 5, 2);
        assertFalse(l.artist.isEmpty());
        thumb("previous", l.previous);
        thumb("play", l.play);
        thumb("next", l.next);
        assertTrue(l.progress.isEmpty());
    }

    @Test public void sixCellsThreeLinesAddsTheProgressAndALargerCover() {
        DockMediaLayout full = place(Form.MEDIA_FULL, 6, 3);
        sound(full, 6, 3);
        assertFalse(full.progress.isEmpty());
        thumb("play", full.play);
        assertTrue("the progress over the buttons", full.progress.bottom <= full.play.top);
        assertTrue("a larger cover", full.cover.width() > place(Form.MEDIA_CARD, 5, 2).cover.width());
    }

    @Test public void aPlainItemHasNoButtons() {
        DockMediaLayout l = place(Form.PLAIN, 2, 1);
        assertEquals(Target.ELSEWHERE, l.targetAt(30f, 40f));
    }
}
