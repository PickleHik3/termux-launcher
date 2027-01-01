package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class AssistantJobTest {
    @Test
    public void aCommandCutShortWithTheAppHasNoTime() {
        AssistantJob runs = AssistantJob.NONE.with("make", AssistantJob.State.RUNNING, null, 0, false);
        AssistantJob.Step back = AssistantJob.fromJson(runs.toJson()).ended().last();
        assertEquals(AssistantJob.State.STOPPED, back.state);
        assertEquals(-1L, back.tookMs);
    }

    @Test
    public void aCommandStoppedByTheUserHasItsTime() {
        AssistantJob runs = AssistantJob.NONE.with("make", AssistantJob.State.RUNNING, null, 0, false);
        // Ended once: each ending reads the clock, and two of them can fall a millisecond apart.
        AssistantJob ended = runs.ended();
        AssistantJob.Step last = ended.last();
        assertTrue(last.tookMs >= 0L);
        assertEquals(last.tookMs, AssistantJob.fromJson(ended.toJson()).last().tookMs);
    }

    private static AssistantJob file(AssistantJob job, String command, String path, AssistantJob.State state, int plus, int minus) {
        return job.with(command, AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.FILE, 0, false).lastIn(path)
            .lastCounts(plus, minus).lastBecame(state, state == AssistantJob.State.DONE ? 0 : null, "");
    }

    private static String said(AssistantJob job) {
        StringBuilder out = new StringBuilder();
        for (AssistantJob.Change each : AssistantJob.fromJson(job.toJson()).changes()) {
            out.append(each.path).append(" +").append(each.plus).append(" -").append(each.minus).append(each.isUndone() ? " undone " : " ").append(each.turns())
                .append('\n').append(each.diff).append('\n');
        }
        return out.toString();
    }

    @Test
    public void eachFileStandsOnceWithAllThatCameAndWentInIt() {
        AssistantJob job = file(AssistantJob.NONE, "write a.md\n+ one", "/h/a.md", AssistantJob.State.DONE, 5, 0);
        job = file(job, "edit b.md\n- x\n+ y", "/h/b.md", AssistantJob.State.DONE, 1, 1);
        job = file(job, "edit a.md\n- x\n+ y\n+ z", "/h/a.md", AssistantJob.State.DONE, 2, 1);
        job = file(job, "write c.md", "/h/c.md", AssistantJob.State.REFUSED, 3, 0);
        job = job.with("ls", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.LOOK, 0, false).lastBecame(AssistantJob.State.DONE, 0, "");
        assertEquals("/h/a.md +7 -1 []\n+ one\n- x\n+ y\n+ z\n/h/b.md +1 -1 []\n- x\n+ y\n", said(job));
    }

    /** The whole of a change stands in the view, numbered, and is there again after a restart; one without it adds what its step says. */
    @Test
    public void aFilesChangeIsShownWhole() {
        AssistantJob job = AssistantJob.NONE.with("write a.md\n+ 1\n+ … 1 more lines", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.FILE, 0, false)
            .lastIn("/h/a.md").lastCounts(2, 0, "@ 1 1\n+ 1\n+ 2").lastBecame(AssistantJob.State.DONE, 0, "");
        job = file(job, "edit a.md\n- 2\n+ two", "/h/a.md", AssistantJob.State.DONE, 1, 1);
        assertEquals("/h/a.md +3 -1 []\n@ 1 1\n+ 1\n+ 2\n@\n- 2\n+ two\n", said(job));

        String large = "@ 1 1\n+ " + new String(new char[AssistantJob.WHOLES_CHARS]).replace('\0', 'x');
        job = job.with("write b.md\n+ x", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.FILE, 0, false).lastIn("/h/b.md").lastCounts(1, 0, large);
        assertEquals("an answer keeps so much and no more", null, job.last().whole);
    }

    /** Each change was made on the one before it: they are put back from the last on, and made again from the first on. */
    @Test
    public void aFileGoesBackFromItsLastChangeAndComesAgainFromItsFirst() {
        AssistantJob job = AssistantJob.NONE;
        for (int i = 0; i < 3; i++) {
            job = file(job, "edit a.md\n+ " + i, "/h/a.md", AssistantJob.State.DONE, 1, 0).earlier(i, new AssistantJob.Earlier("/h/a.md", "" + i, "", false));
        }
        assertEquals("[2, 1, 0]", job.changes().get(0).turns().toString());
        AssistantJob some = job.earlier(2, new AssistantJob.Earlier("/h/a.md", "2", "", true));
        assertFalse("put back in part it still stands changed", some.changes().get(0).isUndone());
        assertEquals("[1, 0]", some.changes().get(0).turns().toString());
        for (int i = 0; i < 2; i++) some = some.earlier(i, new AssistantJob.Earlier("/h/a.md", "" + i, "", true));
        assertTrue(some.changes().get(0).isUndone());
        assertEquals("[0, 1, 2]", some.changes().get(0).turns().toString());
    }
}
