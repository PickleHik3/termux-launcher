package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.view.ViewGroup;

import com.termux.app.assistant.AssistantModelStatus.Kind;
import com.termux.app.assistant.face.BotDirector;
import com.termux.app.assistant.face.FaceClock;
import com.termux.app.assistant.face.FaceDirector;
import com.termux.app.assistant.face.FaceState;
import com.termux.app.assistant.face.FaceStateMapper.RequestPhase;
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
 * The page's bot and the bar's mark: the bot draws nothing while inactive or at rest, the bar's director
 * follows what the assistant does and is never active.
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
        assertNotNull(view.faceDirector());
    }

    @Test public void theBotDrawsNothingWhileInactiveAndCancelsEverythingOnGoingInactive() {
        AssistantPageView view = page();
        BotDirector bot = view.controllerForTest().botForTest();
        assertTrue("created inactive: nothing pending", clock.frames.isEmpty() && clock.delayed.isEmpty());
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

    @Test public void theBarsDirectorFollowsTheModelAndIsNeverMadeActive() {
        AssistantPageView view = page();
        AssistantPageController c = view.controllerForTest();
        c.applyFace(Kind.READY, false, RequestPhase.NONE);
        assertEquals(FaceState.READY, view.faceDirector().state());
        assertTrue("the bar's director was never made active", clock.frames.isEmpty());
    }

    @Test public void theStateFollowsWhatTheAssistantDoes() {
        AssistantPageView view = page();
        AssistantPageController c = view.controllerForTest();
        FaceDirector d = view.faceDirector();
        c.applyFace(null, false, RequestPhase.NONE);
        assertEquals("no model sleeps", FaceState.ASLEEP, d.state());
        c.applyFace(Kind.NONE, false, RequestPhase.NONE);
        assertEquals(FaceState.ASLEEP, d.state());
        c.applyFace(Kind.READY, false, RequestPhase.NONE);
        assertEquals(FaceState.READY, d.state());
        c.applyFace(Kind.READY, true, RequestPhase.NONE);
        assertEquals("dictating listens", FaceState.LISTENING, d.state());
        c.applyFace(Kind.READY, false, RequestPhase.NONE);
        assertEquals("done or cancel returns", FaceState.READY, d.state());
        c.applyFace(Kind.READY, false, RequestPhase.WAITING);
        assertEquals("waiting thinks", FaceState.THINKING, d.state());
        c.applyFace(Kind.READY, false, RequestPhase.STREAMING);
        assertEquals("streaming is not a page loop", FaceState.READY, d.state());
        c.applyFace(Kind.READY, false, RequestPhase.FINISHED);
        assertEquals(FaceState.READY, d.state());
        c.applyFace(Kind.READY, false, RequestPhase.ERROR);
        assertEquals(FaceState.READY, d.state());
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

    @Test public void theErrorStatusRowStaysOnlyWhileItsReactionPlays() {
        java.util.List<AssistantMessage> messages = java.util.Arrays.asList(
            new AssistantMessage(1, 1, AssistantMessage.ROLE_USER, "q", AssistantMessage.STATE_COMPLETE, null, 1),
            new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "", AssistantMessage.STATE_ERROR,
                AssistantMessage.ERROR_TIMEOUT, 2));
        AssistantRows.Context held = new AssistantRows.Context();
        held.unsureRowId = 2;
        java.util.List<AssistantRows.Row> with = AssistantRows.build(messages, -1, held);
        assertEquals(AssistantRows.Type.UNSURE, with.get(1).type);
        assertEquals("no status text on the unsure row", "", with.get(1).text);
        assertEquals(AssistantRows.Type.ERROR, with.get(2).type);
        java.util.List<AssistantRows.Row> without = AssistantRows.build(messages, -1, new AssistantRows.Context());
        assertEquals(2, without.size());
        assertEquals(AssistantRows.Type.ERROR, without.get(1).type);
    }

    @Test public void theUnsureRowHasNoTextAndGoesAfterTheReaction() {
        AssistantPageView view = page();
        AssistantPageController c = view.controllerForTest();
        c.errorForFace(-1L);
        c.errorForFace(7L);
        assertEquals("the row is held through the reaction", 7L, c.unsureRowIdForTest());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            com.termux.app.assistant.face.FaceStateMapper.Reaction.UNSURE.durationMs - 100,
            java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(7L, c.unsureRowIdForTest());
        org.robolectric.shadows.ShadowLooper.idleMainLooper(200, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals("gone after the reaction's duration", 0L, c.unsureRowIdForTest());
    }

    @Test public void theUnsureRowViewReadsNoThinking() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
        AssistantThreadAdapter adapter = new AssistantThreadAdapter((AssistantThreadAdapter.Actions)
            java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {AssistantThreadAdapter.Actions.class}, (p, m, a) -> null),
            AssistantUi.Palette.read(new android.widget.FrameLayout(activity)));
        AssistantThreadAdapter.Holder holder = adapter.onCreateViewHolder(new android.widget.FrameLayout(activity),
            AssistantRows.Type.UNSURE.ordinal());
        assertTrue("no Thinking on the unsure row", !hasText(holder.itemView, "Thinking"));
        assertTrue("no text at all", !(holder.itemView instanceof ViewGroup)
            || !hasAnyText(holder.itemView));
    }

    private static boolean hasAnyText(View v) {
        if (v instanceof android.widget.TextView && v.getVisibility() == View.VISIBLE
            && ((android.widget.TextView) v).getText().length() > 0) return true;
        if (!(v instanceof ViewGroup)) return false;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) if (hasAnyText(g.getChildAt(i))) return true;
        return false;
    }
}
