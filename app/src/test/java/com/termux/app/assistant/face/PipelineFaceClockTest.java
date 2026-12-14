package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;

import com.termux.app.window.FramePipeline;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The clock's two frame slots: the bar's director and the bot share the one pipeline step. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class PipelineFaceClockTest {

    private FramePipeline frames;
    private PipelineFaceClock clock;
    private int a, b, c;
    private final Runnable ra = () -> a++;
    private final Runnable rb = () -> b++;
    private final Runnable rc = () -> c++;

    @Before
    public void setUp() {
        frames = new FramePipeline();
        clock = new PipelineFaceClock(frames);
    }

    @Test
    public void twoClientsPendingRunInOneStep() {
        clock.postFrame(ra);
        clock.postFrame(rb);
        frames.flush("test");
        assertEquals(1, a);
        assertEquals(1, b);
        frames.flush("test");
        assertEquals("a slot runs once per post", 1, a);
        assertEquals(1, b);
    }

    @Test
    public void cancellingOneLeavesTheOther() {
        clock.postFrame(ra);
        clock.postFrame(rb);
        clock.cancel(ra);
        frames.flush("test");
        assertEquals(0, a);
        assertEquals(1, b);
    }

    @Test
    public void postingTheSameTaskTwiceKeepsOneSlot() {
        clock.postFrame(ra);
        clock.postFrame(ra);
        clock.postFrame(rb);
        frames.flush("test");
        assertEquals(1, a);
        assertEquals("the second client still has its slot", 1, b);
    }

    @Test
    public void aTaskThatPostsAgainRunsInTheNextStepNotThisOne() {
        int[] runs = {0};
        Runnable[] again = new Runnable[1];
        again[0] = () -> {
            runs[0]++;
            if (runs[0] < 3) clock.postFrame(again[0]);
        };
        clock.postFrame(again[0]);
        clock.postFrame(rb);
        frames.flush("test");
        assertEquals(1, runs[0]);
        assertEquals(1, b);
        frames.flush("test");
        assertEquals(2, runs[0]);
        assertEquals("the other slot did not run again", 1, b);
    }

    @Test
    public void aThirdClientIsDroppedNotQueued() {
        clock.postFrame(ra);
        clock.postFrame(rb);
        clock.postFrame(rc);
        frames.flush("test");
        assertEquals(1, a);
        assertEquals(1, b);
        assertEquals(0, c);
    }
}
