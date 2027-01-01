package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.DockAssistant;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Assistant's line on every Dock. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, qualifiers = "w411dp-h891dp-xxhdpi")
public class AssistantDockLineTest {
    private final List<String> did = new ArrayList<>();
    private AssistantDockLine line;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        line = new AssistantDockLine(activity, new AssistantAskView.Answers() {
            @Override public void answer(long messageId, int step, @NonNull AssistantApprovals.Answer answer) {
                did.add(answer.name().toLowerCase(java.util.Locale.ROOT));
            }
            @Override public void choose(long messageId, int step, @NonNull String choice) { }
        }, new AssistantDockLine.Host() {
            @Override public void onStop() { did.add("stop"); }
            @Override public void onLine() { did.add("line"); }
        });
        activity.setContentView(line);
        line.wear(0xFFFFFFFF, 0xFF80D0C0);
    }

    private static View says(View in, String words) {
        if (in.getVisibility() != View.VISIBLE) return null;
        if (in instanceof TextView && ((TextView) in).getText().toString().contains(words)) return in;
        if (in.getContentDescription() != null && in.getContentDescription().toString().equals(words)) return in;
        if (in instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) {
            View found = says(((ViewGroup) in).getChildAt(i), words);
            if (found != null) return found;
        }
        return null;
    }

    private static void tap(View view) {
        for (View at = view; at != null; at = at.getParent() instanceof View ? (View) at.getParent() : null) {
            if (at.isClickable()) {
                at.performClick();
                return;
            }
        }
        throw new AssertionError("nothing to tap");
    }

    @Test
    public void atWorkItHasStopAndAtTheEndItDoesNot() {
        line.say(DockAssistant.State.WORKS, "Running tests", false, "4 of 5");
        assertTrue(says(line, "4 of 5") != null);
        tap(says(line, "Stop"));
        tap(says(line, "Running tests"));
        assertEquals(Arrays.asList("stop", "line"), did);
        line.say(DockAssistant.State.DONE, "Done", false, "");
        assertEquals(null, says(line, "Stop"));
        assertEquals(null, says(line, "4 of 5"));
    }

    @Test
    public void aTapOnWhatIsAskedOpensTheChatAndTheAnswersStayAnswers() {
        line.say(DockAssistant.State.WORKS, "Running tests", false, "");
        AssistantJob job = AssistantJob.NONE.with("rm -r build", AssistantJob.State.ASKING, null, 0, false);
        line.ask(new AssistantAskView.Question(2, 1, job.last(), "Gemma"));
        assertEquals("the question alone", null, says(line, "Running tests"));
        tap(says(line, "rm -r build"));
        assertEquals(Arrays.asList("line"), did);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        tap(says(line, "Run"));
        assertEquals(Arrays.asList("line", "run"), did);
        line.say(DockAssistant.State.WORKS, "Deleting", false, "");
        assertEquals("answered, it is gone", null, says(line, "rm -r build"));
    }
}
