package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.res.Resources;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.assistant.agent.Risk;
import com.termux.shared.termux.TermuxConstants;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class AssistantWorkTest {
    private final Resources says = ApplicationProvider.<Application>getApplicationContext().getResources();

    /** Each {@code step}: its kind's first letter, a space, what it is; "!" before it for one that failed, "?" for one refused. */
    private String title(boolean live, String... steps) {
        AssistantJob job = AssistantJob.NONE;
        AssistantWork.Builder card = new AssistantWork.Builder();
        for (String step : steps) {
            boolean failed = step.startsWith("!"), refused = step.startsWith("?");
            String told = failed || refused ? step.substring(1) : step, what = told.substring(2);
            AssistantJob.Kind kind = kind(told.charAt(0));
            card.does(job.steps.size());
            job = job.with(what, AssistantJob.State.RUNNING, null, 0, false, kind, told.charAt(0) == 'r' ? Risk.READ : Risk.CHANGE, 0, false)
                .lastBecame(refused ? AssistantJob.State.REFUSED : AssistantJob.State.DONE, refused ? null : failed ? 1 : 0, "");
        }
        return card.build(job).title(says, live);
    }

    private static AssistantJob.Kind kind(char letter) {
        switch (letter) {
            case 'f': return AssistantJob.Kind.FILE;
            case 'l': return AssistantJob.Kind.LOOK;
            case 's': return AssistantJob.Kind.SETTING;
            case 'p': return AssistantJob.Kind.PLAN;
            default: return AssistantJob.Kind.PROGRAM;
        }
    }

    @Test
    public void aTitleSaysWhatCameOfTheWork() {
        assertEquals("Wrote index.html", title(false, "l ls", "f write site/index.html\n+ a", "c make"));
        assertEquals("Writing index.html", title(true, "f write site/index.html\n+ a", "l ls"));
        assertEquals("Changed app.js", title(false, "f edit app.js\n- a\n+ b", "f edit app.js\n- b\n+ c"));
        assertEquals("Wrote app.js, then changed it", title(false, "f write app.js\n+ a", "f edit app.js\n- a\n+ b"));
        assertEquals("Worked on 2 files", title(false, "f write app.js\n+ a", "f edit b.js\n- a\n+ b", "c make"));
        assertEquals("Ran make", title(false, "l ls", "c make"));
        assertEquals("Running 2 commands", title(true, "c make", "c make test"));
        assertEquals("Looked around", title(false, "l ls", "r cat a", "r cat b"));
        assertEquals("Ran cat a", title(false, "r cat a", "p 1/2 Look"));
        assertEquals("Text size to 105", title(false, "s Text size to 105", "l ls"));
    }

    @Test
    public void agentsAreCountedNotWhatWasDoneWithEach() {
        AssistantJob job = AssistantJob.NONE;
        AssistantWork.Builder card = new AssistantWork.Builder();
        for (long chat : new long[] {7, 7, 8}) {
            card.does(job.steps.size());
            job = job.with("Codex \u00b7 " + chat + "\nGo on", AssistantJob.State.DONE, null, 0, false, AssistantJob.Kind.AGENT, Risk.CHANGE, 0, false).about(job.steps.size(), chat);
            if (job.steps.size() == 2) assertEquals("Codex \u00b7 7", card.build(job).title(says, true));
        }
        assertEquals("Working with 2 agents", card.build(job).title(says, true));
        assertEquals("Worked with 2 agents", card.build(job).title(says, false));
    }

    /** What came to nothing is not claimed. */
    @Test
    public void aTitleClaimsNothingThatDidNotHappen() {
        assertEquals("Not run", title(false, "?c rm a", "?c rm b"));
        assertEquals("Ran make", title(false, "!f edit app.js\n- a\n+ b", "c make"));
        assertEquals("Ran make", title(false, "?c rm a", "c make"));
        assertEquals("1 step", title(false, "!f edit app.js\n- a\n+ b"));
    }

    @Test
    public void aCommandIsSaidInShort() {
        String home = TermuxConstants.TERMUX_HOME_DIR_PATH;
        assertEquals("ls ~/site", AssistantWork.inShort("ls " + home + "/site"));
        assertEquals("cd ~ && ls", AssistantWork.inShort("cd " + home + " && ls"));
        assertEquals("ls " + home + "2", AssistantWork.inShort("ls " + home + "2"));
        assertEquals("cat <<E …", AssistantWork.inShort("cat <<E\nmore\nE"));
        assertEquals("make", AssistantWork.inShort("make\n"));
    }

    @Test
    public void aRemarkIsShortAndPlain() {
        assertTrue(AssistantWork.isRemark("The build broke on **one** line, so I look at `app.js`."));
        assertTrue(AssistantWork.isRemark(""));
        assertFalse(AssistantWork.isRemark("Two ways:\n1. one\n2. two"));
        assertFalse(AssistantWork.isRemark("## Plan"));
        assertFalse(AssistantWork.isRemark("| a | b |"));
        assertFalse(AssistantWork.isRemark("x".repeat(281)));
    }
}
