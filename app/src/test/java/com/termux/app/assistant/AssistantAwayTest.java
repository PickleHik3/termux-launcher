package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.assistant.face.FaceClock;
import com.termux.terminal.TerminalSession;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** The small face over the Workspace the Assistant works in, while the AI page is away. */
@RunWith(RobolectricTestRunner.class)
public class AssistantAwayTest {
    private final ConversationFakes.Runner runner = new ConversationFakes.Runner();
    private final TerminalSession pane = new TerminalSession("/bin/sh", "/", new String[0], new String[0], 100, null);
    private final List<String> did = new ArrayList<>();
    /** The second chat's pane, and the one in view; null for whichever is asked about. */
    @Nullable private TerminalSession otherPane, front;
    private boolean looked = true;
    private FrameLayout layer;
    private AssistantAway away;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).create().start().resume().visible().get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        // Robolectric shows no window.
        layer = new FrameLayout(activity) {
            @Override public int getWindowVisibility() { return View.VISIBLE; }
        };
        activity.setContentView(layer);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        away = new AssistantAway(activity, runner, new AssistantAway.Shells() {
            @Override public TerminalSession paneShell(long chatId, int number) { return chatId == 5L ? otherPane : pane; }

            @Override public boolean onScreen(@NonNull TerminalSession shell, @NonNull Rect text, @NonNull Rect corner) {
                corner.set(100, 50, 300, 400);
                return looked && (front == null || front == shell);
            }

        }, new FaceClock() {
            @Override public long nowMs() { return 0L; }

            @Override public void postFrame(Runnable r) { }

            @Override public void postDelayed(Runnable r, long delayMs) { }

            @Override public void cancel(Runnable r) { }
        }, new AssistantAway.Host() {
            @Override public ViewGroup layer() { return layer; }

            @Override public void stop(long chatId) {
                did.add("stop " + chatId);
                runner.ends();
            }

            @Override public void open(long chatId) { did.add("open " + chatId); }
        });
        runner.answering(4L, 9L);
        runner.job = AssistantJob.NONE.with("make", AssistantJob.State.DONE, null, 0, false);
    }

    private void pass(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private void inWorkspace(AssistantJob.State state) {
        runner.job = runner.job.with("htop", state, "Show", 1, false);
    }

    /** The card while it is seen, or null. */
    @Nullable
    private View card() {
        View card = layer.getChildCount() == 0 ? null : layer.getChildAt(0);
        return card == null || card.getVisibility() != View.VISIBLE ? null : card;
    }

    /** What is touched of it: inside its shadow. */
    private ViewGroup surface() {
        return (ViewGroup) ((ViewGroup) card()).getChildAt(0);
    }

    private boolean stop() {
        return surface().getChildAt(surface().getChildCount() - 1).performClick();
    }

    /** What the card says in words. */
    private String words() {
        ViewGroup words = (ViewGroup) surface().getChildAt(1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < words.getChildCount(); i++) {
            TextView each = (TextView) words.getChildAt(i);
            if (each.getVisibility() == View.VISIBLE) out.append(out.length() == 0 ? "" : ": ").append(each.getText());
        }
        return out.toString();
    }

    @Test
    public void itStandsOnlyOverTheWorkspaceItWorksInAndLeavesAfterTheAnswer() {
        away.start();
        pass(1_000);
        assertNull("its own terminal is on the page", card());
        inWorkspace(AssistantJob.State.RUNNING);
        pass(1_000);
        assertEquals("Working on it: htop", words());
        looked = false;
        pass(1_000);
        assertNull(card());
        looked = true;
        inWorkspace(AssistantJob.State.ASKING);
        pass(1_000);
        assertEquals("Waiting for your answer: htop", words());
        runner.ends();
        pass(1_000);
        assertEquals("See the answer", words());
        assertTrue(surface().performClick());
        assertEquals("[open 4]", did.toString());
        pass(AssistantAway.DONE_MS);
        assertEquals(0, layer.getChildCount());
    }

    @Test
    public void stopSaysSoAndTheCardGoes() {
        inWorkspace(AssistantJob.State.RUNNING);
        away.start();
        pass(1_000);
        assertTrue(stop());
        pass(800);
        assertEquals("[stop 4]", did.toString());
        assertEquals("Stopped", words());
        pass(3_000);
        assertEquals(0, layer.getChildCount());
    }

    /** Two chats, two Workspaces: Stop and the way back belong to the one looked at. */
    @Test
    public void theCardIsTheChatsWhoseWorkspaceIsLookedAt() {
        inWorkspace(AssistantJob.State.RUNNING);
        TerminalSession other = new TerminalSession("/bin/sh", "/", new String[0], new String[0], 100, null);
        runner.alsoAnswering(5L, 11L, AssistantJob.NONE.with("make", AssistantJob.State.ASKING, "Build", 1, false));
        otherPane = other;
        front = other;
        away.start();
        pass(1_000);
        assertEquals("Waiting for your answer: make", words());
        assertTrue(surface().performClick());
        front = pane;
        pass(1_000);
        assertEquals("Working on it: htop", words());
        assertTrue(stop());
        assertEquals("[open 5, stop 4]", did.toString());
    }

    /** An answer that ends while nobody looks at the Workspace says no goodbye there later. */
    @Test
    public void nothingComesBackForAnAnswerThatEndedUnseen() {
        inWorkspace(AssistantJob.State.RUNNING);
        away.start();
        pass(1_000);
        assertEquals("Working on it: htop", words());
        looked = false;
        pass(1_000);
        runner.ends();
        pass(1_000);
        looked = true;
        pass(1_000);
        assertNull(card());
        assertEquals(0, layer.getChildCount());
    }
}
