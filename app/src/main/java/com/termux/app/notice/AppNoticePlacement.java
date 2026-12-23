package com.termux.app.notice;

import android.annotation.SuppressLint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Keeps the notice pill in its one spot: the row under the status bar, or under the chrome a screen
 * has there (a toolbar, the launcher's top bar), centred across the window. The same on Home, over a
 * terminal and in Settings, so a message is always looked for in the same place (developer, 12-23).
 *
 * <p>The offset used to be measured once, when the host was first attached, off whatever the
 * toolbar happened to be at that moment. That is wrong more often than it is right: a notice raised
 * from a screen's {@code onCreate} measures a toolbar that has never been laid out and lands on the
 * title, and an offset that was correct at attach time survives a rotation, a multi-window resize,
 * a cutout change and a bar that shows or hides — all of which move the edge the chip is supposed
 * to be hanging from.
 *
 * <p>So the placement is derived, not remembered. It is recomputed from the real chrome and the real
 * insets whenever either moves, and once more immediately before a pill is shown, which is the only
 * moment it has to be right. Layout params are touched only when the number actually changes, so a
 * screen that never moves its chrome never lays out on this account.
 *
 * <p>The pill is parented to the window's notices layer, above everything the launcher opens.
 */
public final class AppNoticePlacement implements View.OnLayoutChangeListener {

    /**
     * The chrome a host that names none hangs from, in order of preference. The container comes
     * before the toolbar inside it: a screen that grows a second row under its title bar means the
     * bottom edge moved, and the chip belongs under the whole thing.
     */
    static final int[] DEFAULT_CHROME_IDS = {
        com.termux.shared.R.id.toolbar_container,
        com.termux.shared.R.id.toolbar,
        com.termux.R.id.terminal_window_bar_host,
    };

    /** Air between the chrome's bottom edge and the pill. */
    private static final float TOP_GAP_DP = 8f;

    @NonNull private final ViewGroup mAnchor;
    @NonNull private final FrameLayout mFrame;
    @NonNull private final AppNoticeHostView mHost;
    @NonNull private final int[] mChromeIds;

    /** The chrome we are currently listening to, so a screen that swaps it is followed. */
    @Nullable private View mChrome;

    private int mAppliedTopPx = Integer.MIN_VALUE;

    /**
     * Starts keeping {@code host}, inside {@code frame}, where the screen {@code anchor} belongs to
     * wants it.
     */
    static void attach(@NonNull ViewGroup anchor, @NonNull FrameLayout frame,
                       @NonNull AppNoticeHostView host) {
        attach(anchor, frame, host, DEFAULT_CHROME_IDS);
    }

    /**
     * As {@link #attach(ViewGroup, FrameLayout, AppNoticeHostView)}, hanging the pill from the first
     * visible view among {@code chromeIds}, looked up from the anchor's root in the order given.
     */
    static void attach(@NonNull ViewGroup anchor, @NonNull FrameLayout frame,
                       @NonNull AppNoticeHostView host, @NonNull int[] chromeIds) {
        new AppNoticePlacement(anchor, frame, host, chromeIds).install();
    }

    private AppNoticePlacement(@NonNull ViewGroup anchor, @NonNull FrameLayout frame,
                               @NonNull AppNoticeHostView host, @NonNull int[] chromeIds) {
        mAnchor = anchor;
        mFrame = frame;
        mHost = host;
        mChromeIds = chromeIds;
    }

    private void install() {
        // Insets are read at apply() time rather than remembered from this callback: with a legacy
        // target a sibling that fits system windows consumes them before they reach the chip, so
        // what arrives here is not what the screen is actually inset by. The callback is only a
        // signal that something moved.
        ViewCompat.setOnApplyWindowInsetsListener(mFrame, (view, insets) -> {
            schedule();
            return insets;
        });
        mAnchor.addOnLayoutChangeListener(this);
        mFrame.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View view) { schedule(); }
            @Override public void onViewDetachedFromWindow(@NonNull View view) { uninstall(); }
        });
        // The one moment the placement has to be right: the frame a pill becomes visible.
        mHost.setPlacementRefresh(this::apply);
        apply();
    }

    private void uninstall() {
        mAnchor.removeOnLayoutChangeListener(this);
        if (mChrome != null) {
            mChrome.removeOnLayoutChangeListener(this);
            mChrome = null;
        }
        mHost.setPlacementRefresh(null);
    }

    @Override
    public void onLayoutChange(View view, int left, int top, int right, int bottom,
                               int oldLeft, int oldTop, int oldRight, int oldBottom) {
        schedule();
    }

    /**
     * Applies, but never from inside the layout pass that told us to: writing layout params there
     * is the "requestLayout() improperly called during layout" warning, and one frame late is
     * invisible for a pill that is not on screen yet.
     */
    private void schedule() {
        if (mFrame.isInLayout() || mAnchor.isInLayout()) mFrame.post(this::apply);
        else apply();
    }

    @SuppressLint("RtlHardcoded")
    private void apply() {
        int top = placementTop(insetFloor(), chromeBottom(resolveChrome()), density());
        if (top == mAppliedTopPx) return;
        ViewGroup.LayoutParams params = mFrame.getLayoutParams();
        if (!(params instanceof FrameLayout.LayoutParams)) return;
        mAppliedTopPx = top;
        FrameLayout.LayoutParams band = (FrameLayout.LayoutParams) params;
        band.gravity = Gravity.TOP | Gravity.LEFT;
        band.leftMargin = 0;
        band.topMargin = top;
        band.width = ViewGroup.LayoutParams.MATCH_PARENT;
        mFrame.setLayoutParams(band);
    }

    /**
     * How far the status bar and any cutout reach into the anchor. Subtracting the anchor's own
     * position is what makes one rule work on both kinds of window: a screen whose content already
     * starts below the status bar needs no offset for it, and one drawn edge to edge needs the lot.
     */
    private int insetFloor() {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(mFrame);
        if (insets == null) return 0;
        Insets bars = insets.getInsets(WindowInsetsCompat.Type.statusBars()
            | WindowInsetsCompat.Type.displayCutout()
            | WindowInsetsCompat.Type.captionBar());
        return insetFloor(bars.top, anchorTopInWindow());
    }

    /** The chrome's bottom edge, in the anchor's own coordinates. */
    private int chromeBottom(@Nullable View chrome) {
        if (chrome == null || chrome.getVisibility() == View.GONE) return 0;
        int[] chromeLocation = new int[2];
        chrome.getLocationInWindow(chromeLocation);
        return chromeBottom(chromeLocation[1], chrome.getHeight(), chrome.getMinimumHeight(),
            insetFloor(), anchorTopInWindow());
    }

    private int anchorTopInWindow() {
        int[] anchorLocation = new int[2];
        mAnchor.getLocationInWindow(anchorLocation);
        return anchorLocation[1];
    }

    /** The bars' reach into the anchor: nothing for a screen whose content already starts below them. */
    public static int insetFloor(int barsTopPx, int anchorTopInWindowPx) {
        return Math.max(0, barsTopPx - anchorTopInWindowPx);
    }

    /**
     * The chrome's bottom edge in the anchor's coordinates. Raised before the first layout pass — a
     * settings page can raise a notice from onCreate — the declared minimum height below the inset
     * floor is a good enough guess to keep the chip off the title, and the anchor's first layout
     * corrects it.
     */
    static int chromeBottom(int chromeTopInWindowPx, int chromeHeightPx, int chromeMinHeightPx,
                            int insetFloorPx, int anchorTopInWindowPx) {
        if (chromeHeightPx <= 0) return insetFloorPx + chromeMinHeightPx;
        return Math.max(0, chromeTopInWindowPx + chromeHeightPx - anchorTopInWindowPx);
    }

    /** The row the pill lands in: clear of the bars and of the chrome, by a hair. */
    public static int placementTop(int insetFloorPx, int chromeBottomPx, float density) {
        return Math.max(insetFloorPx, chromeBottomPx) + Math.round(TOP_GAP_DP * density);
    }

    /** The chrome this screen has, looked up afresh: screens replace their bars. */
    @Nullable
    private View resolveChrome() {
        View root = mAnchor.getRootView();
        View found = null;
        for (int id : mChromeIds) {
            View candidate = root.findViewById(id);
            if (candidate != null && candidate.getVisibility() != View.GONE) {
                found = candidate;
                break;
            }
        }
        if (found != mChrome) {
            if (mChrome != null) mChrome.removeOnLayoutChangeListener(this);
            mChrome = found;
            // A collapsing bar changes height without the anchor moving, so the chrome is watched
            // in its own right rather than only through the container it sits in.
            if (mChrome != null) mChrome.addOnLayoutChangeListener(this);
        }
        return found;
    }

    private float density() {
        return mFrame.getResources().getDisplayMetrics().density;
    }
}
