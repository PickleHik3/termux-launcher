package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.face.BotDirector;
import com.termux.app.assistant.face.FaceClock;
import com.termux.app.assistant.mood.MoodEngine;
import com.termux.app.terminal.HostedFloatSlot;
import com.termux.terminal.TerminalSession;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Random;

/** When the AI page's terminal is open, and when a tap on a step would open it. */
@RunWith(RobolectricTestRunner.class)
@Config(application = android.app.Application.class, qualifiers = "w392dp-h692dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantTerminalStageTest {
    private static final FaceClock STILL = new FaceClock() {
        @Override public long nowMs() { return 0L; }
        @Override public void postFrame(Runnable r) { }
        @Override public void postDelayed(Runnable r, long delayMs) { }
        @Override public void cancel(Runnable r) { }
    };

    private final TerminalSession shell = new TerminalSession("/bin/bash", "/", new String[0], new String[0], 100, null);
    private final AssistantJob runs = job(false), shown = job(true);
    private AssistantTerminalStage stage;
    private int hidden;

    private static AssistantJob job(boolean show) {
        return AssistantJob.NONE.with("make", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, -1, show);
    }

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Context context = new android.view.ContextThemeWrapper(activity, com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        stage = new AssistantTerminalStage(new AssistantTerminalWindow(context),
            new BotDirector(STILL, new Random(1), new MoodEngine(MoodEngine.PAGE_HALF_LIFE_SCALE)), new AssistantTerminalStage.Shells() {
                @Override public TerminalSession shellOf(long chatId) { return shell; }
                @Override public boolean takesPrograms(long chatId) { return true; }
                @Override public boolean isPrinting(long chatId) { return false; }
                @Override public void setOpened(@Nullable Runnable opened) { }
                @Override public boolean show(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) { return true; }
                @Override public void hide(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) { hidden++; }
            }, (x, y, out) -> { }, () -> { });
        stage.onShown();
    }

    /** What the user sees of the terminal of answer {@code id}. */
    private String seen(long id) {
        return (stage.at() != 0L ? "open" : "closed") + (stage.canShow(id) ? ", opens" : "");
    }

    @Test
    public void itOpensWhenTheModelAsksForItAndNotOtherwise() {
        stage.render(1, 2, runs);
        assertEquals("closed, opens", seen(2));
        assertFalse("nobody sees there what it prints", stage.takes());
        stage.render(1, 2, runs.lastBecame(AssistantJob.State.DONE, 0, "ok").with("make test", AssistantJob.State.RUNNING, null, 0, false,
            AssistantJob.Kind.PROGRAM, -1, true));
        assertEquals("open", seen(2));
        assertTrue(stage.takes());
    }

    @Test
    public void closedByTheUserItStaysClosedForThatAnswerOnly() {
        stage.render(1, 2, shown);
        stage.dismiss();
        assertEquals("closed, opens", seen(2));
        stage.render(1, 2, shown.lastBecame(AssistantJob.State.DONE, 0, "ok"));
        assertEquals("closed, opens", seen(2));
        stage.render(1, 0, null);
        stage.render(1, 4, shown);
        assertEquals("open", seen(4));
    }

    @Test
    public void openedByTheUserItStaysUntilTheyAreDoneWithIt() {
        stage.render(1, 2, runs);
        stage.show();
        assertEquals("open", seen(2));
        stage.render(1, 0, null);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("open", seen(0));
        stage.render(1, 4, runs);
        assertEquals("open", seen(4));
        stage.dismiss();
        stage.render(1, 4, runs);
        assertEquals("closed, opens", seen(4));
        stage.show();
        assertEquals("open", seen(4));
    }

    @Test
    public void readingOnWithTheTerminalClosedDoesNotKeepTheModelFromShowingIt() {
        stage.render(1, 2, runs);
        stage.dismiss();
        stage.render(1, 2, runs.lastBecame(AssistantJob.State.DONE, 0, "ok").with("make test", AssistantJob.State.RUNNING, null, 0, false,
            AssistantJob.Kind.PROGRAM, -1, true));
        assertEquals("open", seen(2));
    }

    @Test
    public void whatTheUserOpenedBeforeLeavingThePageIsNotOpenedInTheNextAnswer() {
        stage.render(1, 2, runs);
        stage.show();
        stage.onHidden();
        stage.onShown();
        stage.render(1, 2, runs);
        assertEquals("open", seen(2));
        stage.onHidden();
        stage.onShown();
        stage.render(1, 0, null);
        stage.render(1, 4, runs);
        assertEquals("closed, opens", seen(4));
    }

    /** Its picture is still seen while the chat closes over it. */
    @Test
    public void theShellIsLetGoOnlyOnceTheChatWasDrawnWithoutIt() {
        stage.render(1, 2, shown);
        assertEquals(2L, stage.at());
        stage.dismiss();
        assertEquals(0, hidden);
        stage.onDrawn();
        assertEquals(1, hidden);
        stage.onDrawn();
        assertEquals(1, hidden);
    }

    @Test
    public void itGoesToTheNextAnswerOnceThatWorksInIt() {
        stage.render(1, 2, runs);
        stage.show();
        stage.render(1, 0, null);
        stage.render(1, 4, AssistantJob.NONE.with("~/a.txt", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.FILE, -1, false));
        assertEquals(2L, stage.at());
        stage.render(1, 4, runs);
        assertEquals(4L, stage.at());
    }

    @Test
    public void whatTheModelOpenedClosesAfterTheAnswer() {
        stage.render(1, 2, shown);
        stage.render(1, 0, null);
        assertEquals("open", seen(0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("closed", seen(0));
    }
}
