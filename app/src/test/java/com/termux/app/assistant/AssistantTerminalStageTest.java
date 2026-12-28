package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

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

/** When the AI page's terminal is open, and which word stands under the command. */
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
    private final AssistantJob runs = AssistantJob.NONE.with("make", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, -1);
    private AssistantChatView chat;
    private AssistantTerminalStage stage;
    private boolean hidden;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Context context = new android.view.ContextThemeWrapper(activity, com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        chat = new AssistantChatView(context, AssistantUi.Palette.read(new View(context)), new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void share(@NonNull String text) { }
            @Override public void retry(long messageId) { }
            @Override public void errorAction(@NonNull AssistantRows.Row row) { }
            @Override public void useE2b(@NonNull AssistantRows.Row row) { }
        });
        FrameLayout page = new FrameLayout(context);
        activity.setContentView(page);
        page.addView(chat.sheet());
        page.addView(chat);
        float d = context.getResources().getDisplayMetrics().density;
        stage = new AssistantTerminalStage(chat.sheet(), new AssistantTerminalWindow(context),
            new BotDirector(STILL, new Random(1), new MoodEngine(MoodEngine.PAGE_HALF_LIFE_SCALE)), new AssistantTerminalStage.Shells() {
                @Override public TerminalSession shellOf(long chatId) { return shell; }
                @Override public boolean showsPrograms(long chatId) { return true; }
                @Override public boolean takesPrograms(long chatId) { return true; }
                @Override public boolean isPrinting(long chatId) { return false; }
                @Override public void setOpened(@Nullable Runnable opened) { }
                @Override public boolean show(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) { return true; }
                @Override public void hide(@NonNull TerminalSession shell, @NonNull HostedFloatSlot slot) { }
            }, () -> hidden, () -> { });
        for (int i = 0; i < 2; i++) {
            page.measure(View.MeasureSpec.makeMeasureSpec(Math.round(392 * d), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Math.round(692 * d), View.MeasureSpec.EXACTLY));
            page.layout(0, 0, page.getMeasuredWidth(), page.getMeasuredHeight());
        }
        stage.onShown();
    }

    /** What the user sees of the terminal of answer {@code id}: it is open, and the word under the command. */
    private String seen(long id) {
        return (chat.sheet().isWindowOpen() ? "open" : "closed") + (stage.canHide(id) ? " Hide" : "") + (stage.canShow(id) ? " Show" : "");
    }

    @Test
    public void aHiddenTerminalStaysClosedForTheNextAnswerUntilItIsWantedBack() {
        stage.render(1, 2, runs);
        assertEquals("open Hide", seen(2));
        hidden = true;
        stage.onHiddenChanged();
        assertEquals("closed Show", seen(2));
        stage.render(1, 2, runs.lastBecame(AssistantJob.State.DONE, 0, "ok"));
        stage.render(1, 0, null);
        stage.render(1, 4, runs);
        assertEquals("closed Show", seen(4));
        assertFalse(stage.shows(4));
        hidden = false;
        stage.onHiddenChanged();
        assertEquals("open Hide", seen(4));
        assertTrue(stage.shows(4));
    }
}
