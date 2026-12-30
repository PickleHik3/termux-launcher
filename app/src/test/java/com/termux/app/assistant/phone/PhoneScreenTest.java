package com.termux.app.assistant.phone;

import static com.termux.app.assistant.phone.PhoneFixtures.at;
import static com.termux.app.assistant.phone.PhoneFixtures.node;
import static com.termux.app.assistant.phone.PhoneFixtures.screen;
import static com.termux.app.assistant.phone.PhoneFixtures.shows;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/** A screen as a list for a model. */
public class PhoneScreenTest {
    @Test
    public void aLineForEachThingToUseAndTheTextsBetween() throws Exception {
        PhoneScreen screen = new PhoneScreen(shows("a.b", "Alarm",
            node("TextView", "", "Tomorrow"),
            node("LinearLayout", "c", ""), node("TextView", "", "8:30", "in", 1), node("Switch", "x", "", "in", 1),
            node("EditText", "ef", "Bread", "hint", "Name"),
            node("Button", "cd", "Save"),
            node("RecyclerView", "s", "")));
        assertEquals("App: Clock — Alarm\nTomorrow\n[1] switch \"8:30\", off\n[4] field \"Name\", holds \"Bread\", has the cursor\n"
            + "[5] button \"Save\", cannot be used now\n(It scrolls.)", screen.forModel("Clock"));
    }

    @Test
    public void aPasswordIsNeverTold() throws Exception {
        PhoneScreen screen = screen("a.b", node("EditText", "ep", "hunter2", "hint", "Password"));
        assertFalse(screen.forModel("Shop").contains("hunter2"));
        assertFalse(screen.allWords().contains("hunter2"));
        assertTrue(screen.filled().isEmpty());
    }

    /** What turns the reading direction round could show the user another text than the one that is sent. */
    @Test
    public void whatOnlyMovesTheTextIsLeftOut() throws Exception {
        PhoneScreen screen = screen("a.b", node("Button", "c", "\u202eSend\u200b\n  now\u2069"));
        assertEquals("Send now", screen.label(screen.nodes.get(0)));
    }

    @Test
    public void aScreenWithNothingToReadSaysSo() throws Exception {
        assertTrue(screen("a.b", node("SurfaceView", "", "")).forModel("Game").contains("Take a picture"));
    }

    @Test
    public void aLongScreenEnds() throws Exception {
        JSONObject[] many = new JSONObject[300];
        for (int i = 0; i < many.length; i++) many[i] = node("TextView", "", "Line " + i);
        String said = screen("a.b", many).forModel("Reader");
        assertTrue(said.contains("left out"));
        assertFalse(said.contains("Line 200"));
    }

    @Test
    public void aPointFindsTheSmallestThingAndTheButtonItIsPartOf() throws Exception {
        PhoneScreen screen = screen("a.b",
            node("FrameLayout", "c", "", "at", at(0, 0, 1000, 1000)),
            node("Button", "c", "Send", "at", at(100, 100, 300, 200)),
            node("TextView", "", "now", "at", at(120, 120, 200, 180), "in", 1));
        assertEquals(1, java.util.Objects.requireNonNull(screen.at(150, 150)).number);
        assertEquals(0, java.util.Objects.requireNonNull(screen.at(900, 900)).number);
        assertNull(screen.at(2000, 2000));
    }
}
