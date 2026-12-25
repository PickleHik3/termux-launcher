package com.termux.app.setup;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.ReducedMotion;
import com.termux.app.chrome.LiveBlurSwitch;
import com.termux.app.controlbar.DockSwipePolicy;
import com.termux.app.controlbar.JoystickSteps;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.fonts.TerminalSampleView;
import com.termux.app.launcher.popup.PopupGlass;
import com.termux.app.launcher.popup.PopupGlassPolicy;
import com.termux.app.launcher.widget.builtin.CalendarWidgetView;
import com.termux.app.launcher.widget.builtin.ClockWidgetView;
import com.termux.app.look.TrmxLookSource;
import com.termux.app.look.TrmxLooks;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;


/**
 * The launcher as the draft would make it, laid on the wallpaper itself: Home with its clock, or a
 * Workspace with a terminal, over the Dock with the pins picked. It is drawn from the draft alone,
 * never from the launcher that runs underneath, and stands still between changes.
 */
@SuppressLint("ViewConstructor")
final class FlowPreview extends LinearLayout {

    enum Place { HOME, WORKSPACE }

    private static final int TERMINAL_MIN_DP = 132;
    private static final int HOME_MIN_DP = 230;
    private static final int CARD_DP = 116;
    private static final int FLOAT_DP = 96;
    private static final long TURN_MS = 220L;

    @NonNull private final SetupState mState;
    @NonNull private final FrameLayout mPlaceHost;
    @NonNull private final FrameLayout mDockHost;
    @NonNull private Place mPlace;
    @Nullable private TerminalSampleView mSample;
    @Nullable private Runnable mOnMoved;
    private boolean mShowsFont;

    FlowPreview(@NonNull Context context, @NonNull SetupState state, @NonNull Place place) {
        super(context);
        mState = state;
        mPlace = place;
        setOrientation(VERTICAL);
        // The launcher is placed by geometry, so it never mirrors.
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        mPlaceHost = new FrameLayout(context);
        addView(mPlaceHost, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        mDockHost = new FrameLayout(context);
        addView(mDockHost, SetupUi.matchWrap(dp(10)));
        // The glass finds the picture behind it through the window.
        addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View view) {
                post(FlowPreview.this::refresh);
            }

            @Override public void onViewDetachedFromWindow(@NonNull View view) { }
        });
        refresh();
    }

    @NonNull
    Place place() {
        return mPlace;
    }

    /** Where the draft's layout opens. */
    @NonNull
    static Place opensOn(@NonNull com.termux.app.wall.UseAs useAs) {
        return useAs == com.termux.app.wall.UseAs.HOME ? Place.HOME : Place.WORKSPACE;
    }

    /** Goes to {@code place}, moving as the launcher does: Workspaces stand under Home. */
    void show(@NonNull Place place) {
        if (place == mPlace) return;
        mPlace = place;
        refresh();
        if (mOnMoved != null) mOnMoved.run();
        if (ReducedMotion.isEnabled(getContext())) return;
        mPlaceHost.setTranslationY((place == Place.HOME ? -1 : 1) * dp(64));
        mPlaceHost.setAlpha(0f);
        mPlaceHost.animate().translationY(0f).alpha(1f).setDuration(TURN_MS).start();
    }

    /** The page is about the terminal's font: the sample also shows how it joins code symbols. */
    void showFont() {
        mShowsFont = true;
        refresh();
    }

    /** Lets a swipe on the Dock's empty part move between Home and the Workspace. */
    void setSwipes(@Nullable Runnable onMoved) {
        mOnMoved = onMoved;
    }

    /** The draft changed: everything is drawn again from it. */
    void refresh() {
        mPlaceHost.removeAllViews();
        mSample = null;
        mPlaceHost.addView(mPlace == Place.HOME ? home() : workspace(), fill());
        LinearLayout rows = new LinearLayout(getContext());
        rows.setOrientation(VERTICAL);
        rows.setPadding(dp(6), dp(4), dp(6), dp(4));
        FlowDock.fill(rows, dock(), mState.picks().pins);
        mDockHost.removeAllViews();
        mDockHost.addView(glass(rows, floats() ? 26 : 18), new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** The draft's font and text size alone, for a slider that moves. */
    void refreshText() {
        if (mSample != null) dressText(mSample);
    }

    @NonNull
    private DockLayout dock() {
        return FlowDock.layout(getContext(), mState.useAs(),
            mPlace == Place.HOME ? DockLayoutKind.HOME : DockLayoutKind.TERMINAL);
    }

    private boolean floats() {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(getContext());
        return prefs != null && TERMUX_APP.APP_LAUNCHER_DOCK_STYLE_FLOATING.equals(prefs.getAppLauncherDockStyle());
    }

    // ---- what stands on it --------------------------------------------------------------------

    @NonNull
    private View home() {
        LinearLayout home = new LinearLayout(getContext());
        home.setOrientation(VERTICAL);
        home.setMinimumHeight(dp(HOME_MIN_DP));
        home.setContentDescription(getContext().getString(R.string.practice_home));
        // Someone's own Home holds their own things; only a new one is known to start with this.
        if (!mState.picks().homeStart) return home;
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(getContext());
        LinearLayout cards = new LinearLayout(getContext());
        cards.setBaselineAligned(false);
        FrameLayout date = new FrameLayout(getContext());
        date.addView(CalendarWidgetView.stillDate(getContext(), SetupUi.onSurface(this), SetupUi.accent(this)));
        cards.addView(glass(date, 20), new LayoutParams(0, dp(CARD_DP), 1f));
        FrameLayout clock = new FrameLayout(getContext());
        clock.setPadding(dp(12), dp(12), dp(12), dp(12));
        clock.addView(ClockWidgetView.still(getContext(), FirstHome.clock(prefs)));
        LayoutParams beside = new LayoutParams(0, dp(CARD_DP), 1f);
        beside.setMarginStart(dp(8));
        cards.addView(glass(clock, 20), beside);
        home.addView(cards, SetupUi.matchWrap(0));
        // The floating terminal stands over the cards' lower edge, off to the side, as it does on Home.
        TerminalSampleView sample = new TerminalSampleView(getContext());
        sample.setTextColor(SetupUi.onSurface(this));
        if (!mShowsFont) sample.showPlain();
        sample.setPadding(dp(12), dp(10), dp(12), dp(10));
        mSample = sample;
        dressText(sample);
        LayoutParams under = new LayoutParams(LayoutParams.MATCH_PARENT, dp(FLOAT_DP));
        under.topMargin = dp(8);
        under.setMarginStart(dp(36));
        home.addView(glass(sample, 14), under);
        return home;
    }

    @NonNull
    private View workspace() {
        LinearLayout workspace = new LinearLayout(getContext());
        workspace.setOrientation(VERTICAL);
        View top = FlowDock.top(getContext(), dock());
        if (top != null) workspace.addView(top, SetupUi.matchWrap(0));
        TerminalSampleView sample = new TerminalSampleView(getContext());
        sample.setTextColor(SetupUi.onSurface(this));
        if (!mShowsFont) sample.showPlain();
        sample.setPadding(dp(16), dp(14), dp(16), dp(14));
        sample.setMinHeight(dp(TERMINAL_MIN_DP));
        mSample = sample;
        dressText(sample);
        View pane = glass(sample, 20);
        pane.setContentDescription(getContext().getString(R.string.practice_terminal));
        workspace.addView(pane, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        return workspace;
    }

    private void dressText(@NonNull TerminalSampleView sample) {
        FlowPicks picks = mState.picks();
        sample.showStock(picks.shellSeeded && !picks.trmxShell);
        FirstFont.show(sample, LookSection.picked(getContext(), picks));
        if (picks.textDp > 0)
            sample.setTerminalSize(Math.round(picks.textDp * getResources().getDisplayMetrics().density));
    }

    /** {@code content} on the glass of the draft's Look, or of the one worn while none is picked. */
    @NonNull
    private View glass(@NonNull View content, int cornerDp) {
        FrameLayout glass = new PopupGlass(getContext(), this, look(cornerDp), kind()).root();
        glass.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        return glass;
    }

    @NonNull
    private PopupGlassPolicy.Kind kind() {
        PopupGlassPolicy.Kind kind = PopupGlassPolicy.kind(isAttachedToWindow(), look(0).blurDp);
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(getContext());
        SetupState.Actions actions = mState.actions();
        // Without Live blur a popup is solid, but the launcher still wears its Look over a
        // wallpaper it can read: the preview lets that one through.
        if (kind == PopupGlassPolicy.Kind.LIVE && prefs != null && actions != null
                && !actions.wallpaperRefused() && !LiveBlurSwitch.on(getContext(), prefs))
            return PopupGlassPolicy.Kind.CLEAR;
        return kind;
    }

    @NonNull
    private PopupGlass.Look look(int cornerDp) {
        int surface = SetupUi.surface(this);
        String id = mState.picks().lookId;
        TrmxLookSource.Look picked = id == null ? null : TrmxLooks.shipped().find(id);
        if (picked == null) {
            PopupGlass.Look worn = PopupGlass.trmxLook(getContext(), surface);
            return worn == null ? new PopupGlass.Look(100, 0, 0, dp(cornerDp), surface)
                : new PopupGlass.Look(worn.opacityPercent, worn.blurDp, 0, dp(cornerDp), worn.tintRgb);
        }
        return new PopupGlass.Look(picked.opacity, picked.blur, 0, dp(cornerDp),
            ColorUtils.blendARGB(surface, SetupUi.accent(this), picked.tintPercent / 100f));
    }

    // ---- the swipe ------------------------------------------------------------------------------

    private float mDownX, mDownY;
    private boolean mOnDock;
    private final Rect mDockAt = new Rect();

    /** The preview is looked at, not used: only the Dock's own swipe is answered. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        return mOnMoved != null;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mOnMoved == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = event.getX();
                mDownY = event.getY();
                mDockHost.getHitRect(mDockAt);
                mOnDock = mDockAt.contains((int) mDownX, (int) mDownY);
                // The page scrolls; a finger that lands on the Dock is the Dock's.
                if (mOnDock) getParent().requestDisallowInterceptTouchEvent(true);
                return mOnDock;
            case MotionEvent.ACTION_MOVE:
                if (!mOnDock) return false;
                JoystickSteps.Dir way = DockSwipePolicy.wayOf(event.getX() - mDownX, event.getY() - mDownY,
                    dp(DockSwipePolicy.FIRE_DP));
                if (way == JoystickSteps.Dir.NONE) return true;
                mOnDock = false;
                TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(getContext());
                JoystickSteps.Dir to = DockSwipePolicy.step(way, prefs == null || prefs.isTrmxDockSwipeFollows());
                if (to == JoystickSteps.Dir.DOWN) post(() -> show(Place.WORKSPACE));
                else if (to == JoystickSteps.Dir.UP) post(() -> show(Place.HOME));
                return true;
            default:
                return true;
        }
    }

    @NonNull
    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int dp(float dp) {
        return SetupUi.dp(getContext(), dp);
    }
}
