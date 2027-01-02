package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;

import com.termux.app.controlbar.DockAssistant.Tap;
import com.termux.app.controlbar.DockAssistantLayout.Shows;
import com.termux.app.controlbar.dock.model.DockBlock;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;

/** Where the parts of the Assistant's widget stand, at every size it can have. */
@RunWith(RobolectricTestRunner.class)
public class DockAssistantLayoutTest {
    private static final float[] TALL = {41f, 85f, 129f, 173f};
    private final DockAssistantLayout layout = new DockAssistantLayout();

    private static DockAssistantLayout.Words words(float type) {
        DockAssistantLayout.Words w = new DockAssistantLayout.Words();
        w.line = 18f * type;
        w.small = 15f * type;
        w.title = 21f * type;
        w.count = 38f * type;
        w.time = 34f * type;
        w.takes = 90f * type;
        w.folder = 150f * type;
        w.model = 110f * type;
        w.refuse = 48f * type;
        w.run = 30f * type;
        w.always = 80f * type;
        w.asked = w.under = true;
        return w;
    }

    private interface Each {
        void at(String where, DockItemForm.Form form, Shows shows, RectF cell, DockAssistantLayout.Words w);
    }

    /** Every size from one cell to the whole of a tablet's Dock, at three sizes of type, doing each thing. */
    private void everywhere(Each each) {
        for (float type : new float[]{.85f, 1f, 1.5f}) {
            for (float wide = 36f; wide <= 800f; wide += 13f) {
                for (int lines = 1; lines <= TALL.length; lines++) {
                    RectF cell = new RectF(7f, 5f, 7f + wide, 5f + TALL[lines - 1]);
                    DockItemForm.Form form = DockItemForm.of(DockBlock.ASSISTANT, wide, lines);
                    for (Shows shows : Shows.values()) {
                        DockAssistantLayout.Words w = words(type);
                        // It asks only where that fits; elsewhere it says that something waits.
                        if (shows == Shows.ASKS && !DockAssistantLayout.holds(form, cell, 1f, w)) continue;
                        layout.place(form, shows, cell, 1f, w);
                        each.at(form + " " + shows + " " + wide + "x" + TALL[lines - 1] + " type " + type, form, shows, cell, w);
                    }
                }
            }
        }
    }

    private List<RectF> read() {
        List<RectF> parts = new ArrayList<>();
        for (RectF part : Arrays.asList(layout.sign, layout.line, layout.detail, layout.count, layout.button, layout.title, layout.time, layout.body,
            layout.bodySign, layout.folder, layout.model, layout.command, layout.takes, layout.refuse, layout.run, layout.always, layout.chats)) {
            if (!part.isEmpty()) parts.add(part);
        }
        return parts;
    }

    @Test
    public void everyPartStaysInTheWidget() {
        everywhere((where, form, shows, cell, w) -> {
            for (RectF part : read()) {
                assertTrue(where + " " + part, part.left >= cell.left - .01f && part.right <= cell.right + .01f
                    && part.top >= cell.top - .01f && part.bottom <= cell.bottom + .01f);
            }
        });
    }

    @Test
    public void noTwoPartsAreOverEachOther() {
        everywhere((where, form, shows, cell, w) -> {
            List<RectF> parts = read();
            for (int i = 0; i < parts.size(); i++) {
                for (int j = i + 1; j < parts.size(); j++) {
                    RectF a = parts.get(i), b = parts.get(j);
                    // The step stands over what it runs in one bar: the drawer splits that room between them.
                    if (a == layout.line && b == layout.detail && form != DockItemForm.Form.ASSISTANT_HALF) continue;
                    float over = Math.min(Math.min(a.right, b.right) - Math.max(a.left, b.left), Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top));
                    assertTrue(where + " " + a + " " + b, over <= .01f);
                }
            }
        });
    }

    @Test
    public void aButtonIsWhereItIsDrawn() {
        everywhere((where, form, shows, cell, w) -> {
            // An arrow does what the rest of the widget does.
            boolean arrow = shows == Shows.WAITS || shows == Shows.ENDED && form != DockItemForm.Form.ASSISTANT_CARD && form != DockItemForm.Form.ASSISTANT_FULL;
            for (Tap tap : EnumSet.of(Tap.TALK, Tap.STOP, Tap.CHATS, Tap.FOLDER, Tap.MODEL, Tap.REFUSE, Tap.RUN, Tap.ALWAYS)) {
                RectF at = layout.rectOf(tap);
                if (at.isEmpty() || at == layout.button && (arrow || tap != (shows == Shows.REST || shows == Shows.ENDED ? Tap.TALK : Tap.STOP))) continue;
                assertEquals(where, tap, layout.tapAt(at.centerX(), at.centerY()));
                assertEquals(where, tap, layout.tapAt(at.left + 1f, at.centerY()));
                assertEquals(where, tap, layout.tapAt(at.right - 1f, at.centerY()));
            }
        });
    }

    @Test
    public void itAlwaysShowsItsSign() {
        everywhere((where, form, shows, cell, w) -> assertFalse(where, layout.sign.isEmpty() && layout.bodySign.isEmpty()));
    }

    @Test
    public void stopIsThereWhileAJobRunsAndNothingElseIsUnderTheStep() {
        layout.place(DockItemForm.Form.ASSISTANT_LINE, Shows.WORKS, new RectF(0f, 0f, 240f, 41f), 1f, words(1f));
        assertEquals(Tap.STOP, layout.tapAt(layout.button.centerX(), 20f));
        assertEquals(Tap.JOB, layout.tapAt(80f, 20f));
        layout.place(DockItemForm.Form.ASSISTANT_SIGN, Shows.WORKS, new RectF(0f, 0f, 44f, 41f), 1f, words(1f));
        assertEquals("too small to say the step: the tap is the widget's own", Tap.ELSEWHERE, layout.tapAt(22f, 20f));
    }

    @Test
    public void theLargeOneSaysMoreTheTallerItIs() {
        RectF two = new RectF(0f, 0f, 380f, 85f), three = new RectF(0f, 0f, 380f, 129f);
        layout.place(DockItemForm.Form.ASSISTANT_CARD, Shows.REST, two, 1f, words(1f));
        assertTrue(layout.title.isEmpty());
        assertFalse(layout.folder.isEmpty() || layout.model.isEmpty() || layout.chats.isEmpty());
        layout.place(DockItemForm.Form.ASSISTANT_FULL, Shows.REST, three, 1f, words(1f));
        assertFalse(layout.title.isEmpty() || layout.folder.isEmpty());
        layout.place(DockItemForm.Form.ASSISTANT_CARD, Shows.WORKS, two, 1f, words(1f));
        assertFalse(layout.title.isEmpty() || layout.time.isEmpty());
        assertTrue(layout.body.isEmpty());
        layout.place(DockItemForm.Form.ASSISTANT_FULL, Shows.WORKS, three, 1f, words(1f));
        assertFalse(layout.body.isEmpty());
        layout.place(DockItemForm.Form.ASSISTANT_CARD, Shows.ENDED, two, 1f, words(1f));
        assertTrue("two lines of the answer", layout.body.height() >= 2f * 18f);
    }

    @Test
    public void itAsksOnlyWhereTheCommandAndEveryAnswerFit() {
        RectF two = new RectF(0f, 0f, 380f, 85f);
        DockAssistantLayout.Words w = words(1f);
        assertTrue(DockAssistantLayout.holds(DockItemForm.Form.ASSISTANT_CARD, two, 1f, w));
        assertFalse(DockAssistantLayout.holds(DockItemForm.Form.ASSISTANT_HALF, two, 1f, w));
        w.command = 3;
        assertFalse("a command cut off would be answered unread", DockAssistantLayout.holds(DockItemForm.Form.ASSISTANT_CARD, two, 1f, w));
        w.command = 1;
        w.always = 320f;
        assertFalse(DockAssistantLayout.holds(DockItemForm.Form.ASSISTANT_CARD, two, 1f, w));
    }

    @Test
    public void halfADockHasASecondLineUnderTheStepAndUnderTheAnswer() {
        RectF half = new RectF(0f, 0f, 190f, 85f);
        DockAssistantLayout.Words w = words(1f);
        w.line = 19.05f;
        w.small = 16.51f;
        layout.place(DockItemForm.Form.ASSISTANT_HALF, Shows.WORKS, half, 1f, w);
        assertFalse(layout.detail.isEmpty());
        w.under = false;
        layout.place(DockItemForm.Form.ASSISTANT_HALF, Shows.ENDED, half, 1f, w);
        assertEquals(2f * w.line, layout.line.height(), .01f);
        layout.place(DockItemForm.Form.ASSISTANT_CARD, Shows.ENDED, new RectF(0f, 0f, 380f, 85f), 1f, w);
        assertEquals(2f * w.line, layout.body.height(), .01f);
        layout.place(DockItemForm.Form.ASSISTANT_FULL, Shows.ENDED, new RectF(0f, 0f, 380f, 129f), 1f, w);
        assertTrue(layout.body.height() >= 2f * w.line - .01f);
    }
}
