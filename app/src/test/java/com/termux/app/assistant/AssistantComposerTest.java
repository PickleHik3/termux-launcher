package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The composer's per-screen layout: which buttons, their sizes, the focus border, setScreen. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantComposerTest {

    private static Context themed() {
        return new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
    }

    private static AssistantComposer composer() {
        Context c = themed();
        AssistantComposer composer = new AssistantComposer(c, AssistantUi.Palette.read(new View(c)));
        composer.setScreen(AssistantComposer.Screen.IDLE);
        return composer;
    }

    private static void layout(View view, int widthPx) {
        view.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    }

    private static View button(AssistantComposer composer, int description) {
        return find(composer, composer.getContext().getString(description));
    }

    private static View find(View v, String description) {
        if (description.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = find(g.getChildAt(i), description);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static int dp(View v, float dp) {
        return AssistantUi.dp(v, dp);
    }

    @Test
    public void idleHasTheFieldOnTopAndAnAccentDictateUnderIt() {
        AssistantComposer c = composer();
        layout(c, dp(c, 358));
        View mic = button(c, com.termux.R.string.assistant_dictate);
        View send = button(c, com.termux.R.string.assistant_send);
        assertEquals(dp(c, 48), mic.getWidth());
        assertEquals(dp(c, 48), mic.getHeight());
        org.junit.Assert.assertNull("Idle has no Send", send);
        assertTrue("Dictate sits under the field", ((View) mic.getParent()).getTop() >= c.field().getBottom());
        assertEquals("Dictate is on the right", mic.getParent() == null ? -1 : ((View) mic.getParent()).getRight(), mic.getRight());
    }

    @Test
    public void composingHasFieldDictateAndSendInOneRow() {
        AssistantComposer c = composer();
        c.setScreen(AssistantComposer.Screen.COMPOSING);
        layout(c, dp(c, 358));
        View mic = button(c, com.termux.R.string.assistant_dictate);
        View send = button(c, com.termux.R.string.assistant_send);
        assertEquals(dp(c, 44), mic.getWidth());
        assertEquals(dp(c, 48), send.getWidth());
        assertEquals(dp(c, 48), send.getHeight());
        assertEquals(View.VISIBLE, send.getVisibility());
        assertTrue("one row", c.field().getRight() <= mic.getLeft() && mic.getRight() <= send.getLeft());
        assertTrue("two rows showing", c.field().getMinLines() >= 2);
    }

    @Test
    public void conversationHasFieldAndOneButtonThatStopsWhileStreaming() {
        AssistantComposer c = composer();
        c.setScreen(AssistantComposer.Screen.CONVERSATION);
        c.setGenerating(true);
        layout(c, dp(c, 358));
        View stop = button(c, com.termux.R.string.assistant_stop);
        assertEquals(dp(c, 48), stop.getWidth());
        assertEquals(dp(c, 48), stop.getHeight());
        assertEquals(View.GONE, button(c, com.termux.R.string.assistant_dictate).getVisibility());
        assertTrue(stop.isEnabled());
    }

    @Test
    public void aSharedTerminalStandsOverTheFieldAndIsTakenBackThere() {
        AssistantComposer c = composer();
        int[] taken = {-1};
        c.setListener(new AssistantComposer.Listener() {
            @Override public void onSend(String text) { }
            @Override public void onStop() { }
            @Override public void onMic() { }
            @Override public void onCancelDictation() { }
            @Override public void onDoneDictation() { }
            @Override public void onFieldFocused(boolean focused) { }
            @Override public void onUnshare(int index) { taken[0] = index; }
        });
        String stop = c.getContext().getString(com.termux.R.string.assistant_share_stop, "~/site");
        java.util.List<OpenTerminal> shared = java.util.Collections.singletonList(new OpenTerminal(
            new com.termux.terminal.TerminalSession("/bin/bash", "/", new String[0], new String[0], 10, null), "~/site", 2, null));
        c.setShares(false, shared);
        org.junit.Assert.assertNull("No model that could see it", button(c, com.termux.R.string.assistant_share_terminal));
        org.junit.Assert.assertNull(find(c, stop));
        for (AssistantComposer.Screen screen : AssistantComposer.Screen.values()) {
            c.setScreen(screen);
            c.setShares(true, shared);
            layout(c, dp(c, 358));
            View share = button(c, com.termux.R.string.assistant_share_terminal);
            assertEquals(dp(c, 44), share.getWidth());
            assertTrue(onScreenTop(c, find(c, stop)) < onScreenTop(c, c.field()));
        }
        find(c, stop).performClick();
        assertEquals(0, taken[0]);
        c.setShares(true, java.util.Collections.emptyList());
        org.junit.Assert.assertNull(find(c, stop));
    }

    private static int onScreenTop(View root, View v) {
        int top = 0;
        for (View at = v; at != root; at = (View) at.getParent()) top += at.getTop();
        return top;
    }

    @Test
    public void sendIsEnabledOnlyWithText() {
        AssistantComposer c = composer();
        c.setScreen(AssistantComposer.Screen.COMPOSING);
        View send = button(c, com.termux.R.string.assistant_send);
        assertTrue(!send.isEnabled());
        c.setText("hello");
        assertTrue(send.isEnabled());
    }

    @Test
    public void focusDrawsTheAccentBorderOnlyWhileComposing() {
        AssistantComposer c = composer();
        c.setScreen(AssistantComposer.Screen.COMPOSING);
        layout(c, dp(c, 358));
        // The stroke is the background's own, so the composer's size does not change with focus.
        int before = c.getMeasuredHeight();
        c.field().requestFocus();
        layout(c, dp(c, 358));
        assertEquals(before, c.getMeasuredHeight());
    }

    @Test
    public void theFieldKeepsItsParentAndFocusThroughEverySwitch() {
        AssistantComposer c = composer();
        android.widget.FrameLayout host = new android.widget.FrameLayout(c.getContext());
        host.addView(c);
        android.widget.EditText field = c.field();
        ViewGroup parent = (ViewGroup) field.getParent();
        field.requestFocus();
        assertTrue(field.hasFocus());
        c.setScreen(AssistantComposer.Screen.COMPOSING);
        c.setScreen(AssistantComposer.Screen.CONVERSATION);
        c.setScreen(AssistantComposer.Screen.IDLE);
        assertSame(parent, field.getParent());
        assertTrue(field.hasFocus());
    }

    @Test
    public void focusingTheFieldWhileIdleEndsComposingWithFocus() {
        AssistantComposer c = composer();
        android.widget.FrameLayout host = new android.widget.FrameLayout(c.getContext());
        host.addView(c);
        c.setListener(new AssistantComposer.Listener() {
            @Override public void onSend(String text) { }
            @Override public void onStop() { }
            @Override public void onMic() { }
            @Override public void onCancelDictation() { }
            @Override public void onDoneDictation() { }
            @Override public void onFieldFocused(boolean focused) {
                c.setScreen(focused ? AssistantComposer.Screen.COMPOSING : AssistantComposer.Screen.IDLE);
            }
        });
        c.field().requestFocus();
        assertEquals(AssistantComposer.Screen.COMPOSING, c.screen());
        assertTrue(c.field().hasFocus());
    }
}
