package com.termux.app.notice;

import android.app.Activity;
import android.os.Build;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import android.app.Application;
import com.termux.R;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@LooperMode(LooperMode.Mode.LEGACY)
public class AppNoticeTest {

    @Test
    public void kindPicksTheIconWhenTheCallerHasNoOpinion() {
        // Plain information wears the generic info mark.
        assertEquals(R.drawable.ic_rl_info, item(AppNoticeItem.Kind.INFO, null).resolvedIcon());
        assertTrue(item(AppNoticeItem.Kind.INFO, null).hasMark());
        assertEquals(R.drawable.ic_rl_success, item(AppNoticeItem.Kind.SUCCESS, null).resolvedIcon());
        assertEquals(R.drawable.ic_rl_warning, item(AppNoticeItem.Kind.WARNING, null).resolvedIcon());
        assertEquals(R.drawable.ic_rl_error, item(AppNoticeItem.Kind.ERROR, null).resolvedIcon());
    }

    @Test
    public void callerGlyphAndIconOutrankTheKind() {
        AppNoticeItem text = item(AppNoticeItem.Kind.SUCCESS, "⧉");
        assertEquals(0, text.resolvedIcon());
        assertEquals("⧉", text.resolvedGlyph());
        // An empty override is not an override: it would draw a hole where the mark belongs.
        assertEquals(R.drawable.ic_rl_success, item(AppNoticeItem.Kind.SUCCESS, "").resolvedIcon());
        AppNoticeItem icon = new AppNoticeItem(AppNoticeItem.Kind.SUCCESS, "title", null, "⧉",
            R.drawable.ic_rl_copy, AppNoticeHostView.HOLD_SHORT_MS, null, false, null, false);
        assertEquals(R.drawable.ic_rl_copy, icon.resolvedIcon());
        assertEquals("", icon.resolvedGlyph());
        // An icon marks even a plain information notice.
        assertTrue(new AppNoticeItem(AppNoticeItem.Kind.INFO, "title", null, null,
            R.drawable.ic_rl_mouse, 1000L, null, false, null, true).hasMark());
    }

    @Test
    public void hostIsAttachedOnceAndReusedForTheSameActivity() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView first = AppNotice.hostFor(activity);
        assertNotNull(first);
        assertSame(first, AppNotice.hostFor(activity));
    }

    @Test
    public void chipStaysOutOfTheWayUntilSomethingIsRaised() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        assertEquals(View.GONE, host.getVisibility());
        host.enqueue(item(AppNoticeItem.Kind.INFO, null));
        assertEquals(View.VISIBLE, host.getVisibility());
    }

    @Test
    public void aScreenReadersClickRunsTheUndo() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        AtomicBoolean undone = new AtomicBoolean();
        AppNotice.undoable(activity, "one", "Tap to undo", () -> undone.set(true));
        host.performClick();
        assertTrue(undone.get());
        assertNull(host.activeItem());
    }

    @Test
    public void aNoticeTakenDownEarlyLeavesTheNextItsWholeHold() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        Runnable first = () -> { };
        AppNotice.undoable(activity, "one", "Tap to undo", first);
        Robolectric.getForegroundThreadScheduler().advanceBy(6000L, TimeUnit.MILLISECONDS);
        AppNotice.withdraw(activity, first);
        AppNotice.undoable(activity, "two", "Tap to undo", () -> { });
        Robolectric.getForegroundThreadScheduler().advanceBy(6000L, TimeUnit.MILLISECONDS);
        assertNotNull("past the end of the first, the second still holds", host.activeItem());
        assertEquals("two", host.activeItem().title);
    }

    @Test
    @LooperMode(LooperMode.Mode.PAUSED)
    public void anUndoThatIsOverIsTakenDownWhetherItShowsOrWaits() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        Runnable first = () -> { }, second = () -> { };
        AppNotice.undoable(activity, "one", "Tap to undo", first);
        AppNotice.undoable(activity, "two", "Tap to undo", second);
        host.enqueue(item(AppNoticeItem.Kind.INFO, null));
        AppNotice.withdraw(activity, second);
        assertEquals("the one that shows stays", "one", host.activeItem().title);
        AppNotice.withdraw(activity, first);
        assertNull("it no longer answers a tap", host.activeItem());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1000L, TimeUnit.MILLISECONDS);
        assertNotNull("the notice behind them comes up", host.activeItem());
        assertEquals("the one that waited never shows", "title", host.activeItem().title);
    }

    /**
     * The CPU and RAM widgets are opt-in: both lean on the privileged backend, and switching them
     * on runs a Shizuku check first. A regression here would silently re-enable a readout that can
     * be permanently blank on ROMs that deny the unprivileged /proc fallback.
     */
    @Test
    public void statusWidgetsThatNeedShizukuDefaultOff() {
        assertFalse(TERMUX_APP.DEFAULT_STATUS_WIDGET_CPU);
        assertFalse(TERMUX_APP.DEFAULT_STATUS_WIDGET_GPU);
        assertFalse(TERMUX_APP.DEFAULT_STATUS_WIDGET_FONT_TOGGLE);
        assertFalse(TERMUX_APP.DEFAULT_STATUS_WIDGET_RAM);
    }

    /**
     * The hold hairline used to be a MATCH_PARENT child, and View.getDefaultSize hands back the
     * full spec size under AT_MOST, so that one child dragged the WRAP_CONTENT chip out to the
     * screen edge — a short notice rendered as a banner the whole width of the status bar.
     */
    @Test
    public void shortNoticeStaysAChipRatherThanSpanningTheScreen() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        host.enqueue(item(AppNoticeItem.Kind.INFO, null));
        int parentWidth = 1080;
        host.measure(
            View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        assertTrue("chip measured " + host.getMeasuredWidth() + "px of " + parentWidth,
            host.getMeasuredWidth() < parentWidth / 2);
    }

    @Test
    public void attentionOutranksTheKindWhenPickingTheGlyph() {
        AppNoticeItem attention = new AppNoticeItem(AppNoticeItem.Kind.INFO, "title", null, null,
            AppNoticeHostView.HOLD_SHORT_MS, null, true);
        assertEquals("!", attention.resolvedGlyph());
        assertEquals(0, attention.resolvedIcon());
    }

    @Test
    public void aNoticeAboutSomewhereCarriesTheWayThere() {
        AtomicBoolean opened = new AtomicBoolean(false);
        AppNoticeItem targeted = new AppNoticeItem(AppNoticeItem.Kind.INFO, "title", null, null,
            AppNoticeHostView.HOLD_SHORT_MS, () -> opened.set(true), false);
        assertNotNull(targeted.onActivate);
        targeted.onActivate.run();
        assertTrue(opened.get());
    }

    /**
     * The "what did that key just do" read-out used to be its own chip in the terminal's corner.
     * On the shared pill it has to behave like a read-out, not a message: a second one replaces the
     * first in place rather than queueing a {@code +1} behind it.
     */
    @Test
    public void aReadoutReplacesTheOneBeforeItInsteadOfQueueing() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNotice.readout(activity, "Copy");
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        assertEquals("Copy", String.valueOf(host.activeItem().title));
        assertTrue(host.activeItem().fleeting);
        assertEquals(AppNoticeItem.Hold.READOUT.ms, host.activeItem().durationMs);

        AppNotice.readout(activity, "Paste");
        assertEquals("Paste", String.valueOf(host.activeItem().title));
        assertEquals("Paste", String.valueOf(host.getContentDescription()));
        assertEquals(View.GONE, ((LinearLayout) host).getChildAt(3).getVisibility());
    }

    /** A read-out never delays a real message, and never shows up late behind one. */
    @Test
    public void aReadoutYieldsToRealNotices() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        AppNotice.show(activity, "Saved");
        AppNotice.readout(activity, "Copy");
        // Dropped: by the time the pill is free it would describe an action long forgotten.
        assertEquals("Saved", String.valueOf(host.activeItem().title));
        assertEquals(View.GONE, ((LinearLayout) host).getChildAt(3).getVisibility());

        host.clear();
        AppNotice.readout(activity, "Copy");
        AppNotice.show(activity, "Saved");
        // The message takes the pill at once rather than waiting out the read-out's hold.
        assertEquals("Saved", String.valueOf(host.activeItem().title));
        assertEquals(View.GONE, ((LinearLayout) host).getChildAt(3).getVisibility());
    }

    /**
     * A read-out leaves in one frame, not through the fade: on pong the fade redrew the whole
     * page for 16 frames after every divider drag (ADR 0019 follow-up B).
     */
    @Test
    public void aClearedReadoutGoesAtOnceWithoutAFade() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNotice.readout(activity, "80×12 · 80×20", 10_000L);
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        assertEquals(View.VISIBLE, host.getVisibility());

        AppNotice.clearReadout(activity);
        assertEquals(null, host.activeItem());
        assertEquals(View.GONE, host.getVisibility());
        assertEquals(1f, host.getAlpha(), 0f);
        assertEquals(0f, host.getTranslationY(), 0f);
    }

    /**
     * The preset-applied confirmation is a notice with an Undo, replacing a snackbar that landed
     * on the keyboard and could not be swiped away. Two things have to survive: the hold is long
     * enough to decide (a confirmation's few seconds are not), and the chip's node says what the
     * tap does — "tap to open" would be a lie about a tap that reverts a bulk write.
     */
    @Test
    public void anUndoNoticeHoldsLongEnoughAndAnnouncesWhatTheTapDoes() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNotice.undoable(activity, "Glass applied", "Tap to undo", () -> {});
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        assertEquals("Glass applied — Tap to undo", String.valueOf(host.getContentDescription()));
        assertTrue(AppNoticeHostView.HOLD_UNDO_MS > AppNoticeHostView.HOLD_LONG_MS * 2);
    }

    /** With no hint of its own, an actionable notice keeps the generic wording. */
    @Test
    public void aNoticeWithoutItsOwnHintFallsBackToTapToOpen() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        host.enqueue(new AppNoticeItem(AppNoticeItem.Kind.INFO, "title", null, null,
            AppNoticeHostView.HOLD_SHORT_MS, () -> {}, false));
        assertEquals("title — " + activity.getString(com.termux.R.string.notice_tap_to_open),
            String.valueOf(host.getContentDescription()));
    }

    /**
     * The offset used to be measured once, when the host was attached, off a toolbar that a screen
     * raising a notice from onCreate has not laid out yet — and it never changed again, so a
     * rotation or a bar that grew left the chip floating in the wrong place. It is derived now, and
     * the derivation has to survive the chrome moving.
     */
    @Test
    public void theChipFollowsTheChromeItHangsFromWhenThatChromeMoves() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View chrome = chromeScreen(activity, 80);
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        layoutContent(activity);
        assertEquals(80 + gapPx(activity), bandTopOf(host));

        chrome.getLayoutParams().height = 40;
        chrome.requestLayout();
        layoutContent(activity);
        assertEquals(40 + gapPx(activity), bandTopOf(host));
    }

    /** No chrome to clear: the pill sits at the top of the content it was given. */
    @Test
    public void aScreenWithoutChromeGetsTheChipAtItsTopEdge() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        layoutContent(activity);
        assertEquals(gapPx(activity), bandTopOf(host));
    }

    /**
     * The reveal is a clip, not a measurement. It used to be the latter — the height was a fraction
     * of the natural height, so every animation frame called requestLayout() and walked a layout
     * pass up through the whole activity. Measuring the chip must not depend on how far out it is.
     */
    @Test
    public void measuringTheChipDoesNotDependOnHowFarItHasCome() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        host.enqueue(item(AppNoticeItem.Kind.INFO, null));
        int outHeight = measuredHeightOf(host);
        assertTrue("chip measured " + outHeight + "px", outHeight > 0);

        host.clear();
        assertEquals(View.GONE, host.getVisibility());
        assertEquals(outHeight, measuredHeightOf(host));
    }

    /**
     * The column under the chip animates its own slide to whatever height it is handed, so it wants
     * one target per notice. It used to be handed one per animation frame, which cancelled and
     * restarted that slide sixty times a second.
     */
    @Test
    public void theColumnBelowIsToldTheHeightOnceRatherThanEveryFrame() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        chromeScreen(activity, 80);
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        List<Integer> reported = new ArrayList<>();
        host.setOccupancyListener(reported::add);
        host.enqueue(item(AppNoticeItem.Kind.INFO, null));
        layoutContent(activity);
        assertTrue("occupancy reported " + reported, reported.contains(measuredHeightOf(host)));
        assertTrue("occupancy reported " + reported.size() + " times: " + reported,
            reported.size() <= 3);
    }

    /**
     * The pill is centred: it is a notice about what just happened, not a label belonging to the
     * corner it used to hang in, and it reads the same on every screen — over the whole terminal
     * area when there is one, over the whole window when there is not.
     */
    @Test
    public void thePillIsCentredInTheRowItLandsIn() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) host.getLayoutParams();
        assertEquals(Gravity.TOP | Gravity.CENTER_HORIZONTAL, params.gravity);
    }

    /** A screen with a title bar and a content area under it, as the settings screens have. */
    private static View chromeScreen(Activity activity, int chromeHeightPx) {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        View chrome = new View(activity);
        chrome.setId(com.termux.shared.R.id.toolbar);
        root.addView(chrome, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, chromeHeightPx));
        root.addView(new FrameLayout(activity), new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        activity.setContentView(root);
        return chrome;
    }

    private static void layoutContent(Activity activity) {
        View content = activity.findViewById(android.R.id.content);
        content.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, 1080, 2400);
    }

    private static int gapPx(Activity activity) {
        return Math.round(8f * activity.getResources().getDisplayMetrics().density);
    }

    /**
     * Where the pill's band sits. The pill hangs inside a frame rather than straight in the content
     * root, because inside the terminal that frame is what clips its entrance at the rim.
     */
    private static int bandTopOf(View host) {
        View band = (View) host.getParent();
        return ((ViewGroup.MarginLayoutParams) band.getLayoutParams()).topMargin;
    }

    private static int measuredHeightOf(AppNoticeHostView host) {
        host.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.AT_MOST));
        return host.getMeasuredHeight();
    }

    private static AppNoticeItem item(AppNoticeItem.Kind kind, String glyph) {
        return new AppNoticeItem(kind, "title", null, glyph, AppNoticeHostView.HOLD_SHORT_MS);
    }

    /** The bell notice for a window somewhere else carries the bell mark, and the pill binds it. */
    @Test
    public void theAttentionNoticeCarriesTheBellMark() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNotice.shell(activity, "[1] wants attention", null, R.drawable.ic_rl_bell, true, () -> {});
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        AppNoticeItem shown = host.activeItem();
        assertNotNull(shown);
        assertEquals(R.drawable.ic_rl_bell, shown.resolvedIcon());
        assertTrue(shown.hasMark());
        android.widget.TextView mark = (android.widget.TextView) ((LinearLayout) host).getChildAt(0);
        assertEquals(View.VISIBLE, mark.getVisibility());
        assertEquals(1, mark.getText().length());
    }

    @Test
    public void anErrorWithAnIconOfItsOwnReachesThePill() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AppNotice.show(activity, AppNoticeItem.Kind.ERROR, R.drawable.ic_rl_file,
            "Could not open", null, false);
        AppNoticeHostView host = AppNotice.hostFor(activity);
        assertNotNull(host);
        assertEquals("Could not open", String.valueOf(host.activeItem().title));
        assertEquals(AppNoticeItem.Kind.ERROR, host.activeItem().kind);
        assertEquals(R.drawable.ic_rl_file, host.activeItem().resolvedIcon());
        assertEquals(AppNoticeHostView.HOLD_SHORT_MS, host.activeItem().durationMs);
    }

    @Test
    public void withNoActivityUpTheNoticeFallsBackToAStockToast() {
        // The settings pages and the widgets raise notices with whatever context they hold; with
        // no window of ours to draw into, the words still reach the user.
        Application app = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        AppNotice.install(app);
        AppNotice.show(app, AppNoticeItem.Kind.ERROR, R.drawable.ic_rl_file, "Fallback words",
            null, true);
        assertEquals("Fallback words",
            org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
    }
}
