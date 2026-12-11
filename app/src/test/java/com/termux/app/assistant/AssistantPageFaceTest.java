package com.termux.app.assistant;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.view.ViewGroup;

import com.termux.app.assistant.AssistantModelStatus.Kind;
import com.termux.app.assistant.face.BotDirector;
import com.termux.app.assistant.face.FaceClock;
import com.termux.app.page.PageHost;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

/**
 * The page's bot: it draws nothing while inactive or at rest, and sleeps without a model that can answer.
 */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantPageFaceTest {

    private static final class FakeClock implements FaceClock {
        long now = 1000;
        final List<Runnable> frames = new ArrayList<>();
        final List<Runnable> delayed = new ArrayList<>();
        @Override public long nowMs() { return now; }
        @Override public void postFrame(Runnable r) { frames.add(r); }
        @Override public void postDelayed(Runnable r, long delayMs) { delayed.add(r); }
        @Override public void cancel(Runnable r) { frames.remove(r); delayed.remove(r); }
    }

    private final FakeClock clock = new FakeClock();

    private AssistantPageView page() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        PageHost host = (page, focused) -> { };
        AssistantPageView view = new AssistantPageView(activity, host, clock);
        activity.setContentView(view, new ViewGroup.LayoutParams(1080, 1800));
        view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1080, 1800);
        return view;
    }

    private static void drain(FakeClock c) {
        for (int i = 0; i < 400 && !c.frames.isEmpty(); i++) {
            c.now += 16;
            Runnable r = c.frames.remove(0);
            r.run();
        }
    }

    @Test public void awayFromTheWallWithNoRequestNothingIsScheduled() {
        AssistantPageView view = page();
        view.setVisibility(View.GONE);
        drain(clock);
        assertTrue("no frame while the page is away", clock.frames.isEmpty());
        assertTrue("no idle timer while the page is away", clock.delayed.isEmpty());
    }

    @Test public void theBotDrawsNothingWhileInactiveAndCancelsEverythingOnGoingInactive() {
        AssistantPageView view = page();
        BotDirector bot = view.controllerForTest().botForTest();
        // A shown page makes its bot active; hidden, it goes inactive and cancels what it had.
        view.setVisibility(View.GONE);
        assertTrue("hidden: nothing pending", clock.frames.isEmpty() && clock.delayed.isEmpty());
        bot.setActive(true);
        bot.onSend();
        view.controllerForTest().botText(0);
        assertTrue("active and waiting schedules", !clock.frames.isEmpty() || !clock.delayed.isEmpty());
        bot.setActive(false);
        assertTrue(clock.frames.isEmpty());
        assertTrue(clock.delayed.isEmpty());
    }

    @Test public void theBotRestsWithNoFrameOnceItsFirstDrawIsDone() {
        AssistantPageView view = page();
        BotDirector bot = view.controllerForTest().botForTest();
        bot.setActive(true);
        drain(clock);
        assertTrue("parked at rest: no frame pending", clock.frames.isEmpty());
    }

    @Test public void theBotSleepsWithoutAModelThatCanAnswer() {
        assertFalse("no state yet keeps it as it was", AssistantPageController.botAsleep(null));
        assertTrue("no model sleeps", AssistantPageController.botAsleep(Kind.NONE));
        assertTrue(AssistantPageController.botAsleep(Kind.NOT_DOWNLOADED));
        assertTrue(AssistantPageController.botAsleep(Kind.DOWNLOADING));
        assertTrue("on the phone but not loaded sleeps", AssistantPageController.botAsleep(Kind.DOWNLOADED));
        assertFalse("loading wakes", AssistantPageController.botAsleep(Kind.LOADING));
        assertFalse(AssistantPageController.botAsleep(Kind.READY));
        assertFalse("an online model answers", AssistantPageController.botAsleep(Kind.REMOTE_READY));
        assertTrue("an online model not set up sleeps", AssistantPageController.botAsleep(Kind.REMOTE_NOT_SET_UP));
    }

    private static boolean hasText(View v, String text) {
        if (v instanceof android.widget.TextView && v.getVisibility() == View.VISIBLE
            && text.contentEquals(((android.widget.TextView) v).getText())) return true;
        if (!(v instanceof ViewGroup)) return false;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) if (hasText(g.getChildAt(i), text)) return true;
        return false;
    }

    private static void layout(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1080, 1800);
    }

    @Test public void theEmptyBlockShowsInIdleStepsAsideInComposingAndTheTitleFollows() {
        AssistantPageView view = page();
        AssistantChatView chat = view.chatForTest();
        AssistantPageController c = view.controllerForTest();
        c.onFieldFocused(false);
        layout(view);
        assertTrue("idle shows the empty block", chat.isEmptyShown());
        assertTrue(hasText(chat, "Assistant"));
        c.onFieldFocused(true);
        layout(view);
        assertTrue("composing hides the empty block", !chat.isEmptyShown());
        assertTrue(hasText(chat, "Assistant"));
        c.onFieldFocused(false);
        layout(view);
        assertTrue(chat.isEmptyShown());
    }

}
