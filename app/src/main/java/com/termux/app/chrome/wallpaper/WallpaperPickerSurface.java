package com.termux.app.chrome.wallpaper;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.ReducedMotion;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;
import com.termux.shared.logger.Logger;

import java.util.function.Consumer;

/**
 * The wallpaper picker on a page of its own over the launcher: what the first launch's Photo tile
 * opens. It rises from the bottom once it can draw, and rides down again as it closes.
 *
 * <p>Done applies the choice and closes. Back goes up a level inside the picker first, then
 * closes; with a choice pending it asks once (Keep editing, Discard, Save), and so does Home. A
 * configuration relaunch hands the picker to the next activity ({@link #carry}, {@link #reopen}).</p>
 */
public final class WallpaperPickerSurface {
    private static final String LOG_TAG = "WallpaperPicker";

    /** What the surface needs from the activity. */
    public interface Host {
        @NonNull Context context();

        /** The window root the picker stands in; null before it exists. */
        @Nullable ViewGroup content();

        /** Builds the picker off the main thread and hands it to {@code ready} on the main thread. */
        void build(@NonNull PickerNavigator navigator, @NonNull Consumer<PickerPage> ready);

        /** Holds or releases the wall's gestures. */
        void holdPaneWall(boolean held);

        /** The picker closed, by any path. */
        void onClosed();
    }

    /** Where the picker stood when the activity went down for a configuration relaunch. */
    public static final class Carried {
        /** The side it showed, by the page's own name; null while it was still loading. */
        @Nullable final String side;
        final int scrollX;
        final int scrollY;

        Carried(@Nullable String side, int scrollX, int scrollY) {
            this.side = side;
            this.scrollX = scrollX;
            this.scrollY = scrollY;
        }
    }

    /** How long the picker may take to be able to draw before it rises as it is. */
    static final long READY_WAIT_MS = 1_000L;
    /** How long a wallpaper apply may hold the picker before Done and Back work again. */
    private static final long COMMIT_BACKSTOP_MS = 20_000L;

    @NonNull private final Host mHost;
    private final Handler mMain = new Handler(Looper.getMainLooper());

    private boolean mOpen;
    /** Bumped on every open and close, so a late callback of an older visit does nothing. */
    private int mToken;
    @Nullable private HostView mView;
    @Nullable private PickerPage mPage;
    private boolean mUp;
    @Nullable private Animator mRising;
    /** The apply is running: Done and Back wait. */
    private boolean mApplying;
    private int mApplySeq;
    /** A page whose surface went while it was applying: it lets go once the apply answers. */
    @Nullable private PickerPage mOrphan;
    /** Told once a reopened picker is on screen as carried, or will not be; null when done. */
    @Nullable private Runnable mOnReopened;
    /** Whether Android's status icons were dark before the picker rose; null while it is not up. */
    @Nullable private Boolean mIconsWereDark;

    public WallpaperPickerSurface(@NonNull Host host) {
        mHost = host;
    }

    public boolean isOpen() {
        return mOpen;
    }

    // ------------------------------------------------------------------------------------- open

    /** Opens the picker; open already, or with no window to stand in, nothing. */
    public void open() {
        begin(null);
    }

    /**
     * Opens the picker as {@code carried} says it stood, already up. {@code onShown} runs once
     * that is on screen, or once it will not be (it closed first); not when this returns false.
     */
    public boolean reopen(@NonNull Carried carried, @Nullable Runnable onShown) {
        if (mOpen || mHost.content() == null)
            return false;
        mOnReopened = onShown;
        begin(carried);
        return true;
    }

    private void begin(@Nullable Carried carried) {
        ViewGroup content = mHost.content();
        if (mOpen || content == null)
            return;
        mOpen = true;
        final int token = ++mToken;
        mHost.holdPaneWall(true);
        final HostView view = new HostView(mHost.context());
        view.setId(R.id.wallpaper_picker_surface);
        // Loading, it already has the screen: nothing under it takes a touch meant for the picker.
        view.setClickable(true);
        view.setFocusable(true);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        WindowLayers.hostIn(content, WindowLayer.EDITOR).addView(view, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            pad(insets);
            return insets;
        });
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> padFromRoot());
        mView = view;
        mHost.build(new PickerNavigator() {
            @Override public void close() {
                if (isLive()) closeNow();
            }

            @Override public void done() {
                if (isLive()) onDone();
            }

            @Override public void back() {
                if (isLive()) onBack();
            }

            @Override public boolean isLive() {
                return mOpen && token == mToken;
            }
        }, page -> built(token, page, carried));
    }

    private void built(int token, @NonNull PickerPage page, @Nullable Carried carried) {
        HostView view = mView;
        if (!mOpen || token != mToken || view == null) {
            page.release();
            return;
        }
        mPage = page;
        View root = page.root();
        root.setVisibility(View.INVISIBLE);
        if (root.getParent() instanceof ViewGroup)
            ((ViewGroup) root.getParent()).removeView(root);
        view.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        ViewCompat.requestApplyInsets(view);
        padFromRoot();
        page.onShown();
        // A framed video taken as the page was built stands on Video: a carried side must not turn it away.
        if (carried != null && carried.side != null && !page.tookFramedVideo())
            page.restoreSide(carried.side, carried.scrollX, carried.scrollY);
        Runnable raise = () -> {
            if (mOpen && token == mToken)
                raise(carried != null);
        };
        page.whenReady(raise);
        if (!mUp)
            mMain.postDelayed(raise, READY_WAIT_MS);
    }

    /** The picker comes up over the launcher: {@code inPlace} at once, else rising from the bottom. */
    private void raise(boolean inPlace) {
        final PickerPage page = mPage;
        final HostView view = mView;
        if (mUp || page == null || view == null)
            return;
        mUp = true;
        WindowLayers.raiseWithin(view);
        View root = page.root();
        root.setVisibility(View.VISIBLE);
        darkenIconsFor(view);
        if (inPlace || ReducedMotion.isEnabled(mHost.context())) {
            // Posted: the page made visible above is placed in this same message.
            mMain.post(this::reopened);
            return;
        }
        float below = below(root);
        root.setTranslationY(below);
        mRising = slide(root, below, 0f, () -> mRising = null);
    }

    /** The reopened picker is on screen as carried (or never will be): the activity is told. */
    private void reopened() {
        Runnable told = mOnReopened;
        mOnReopened = null;
        if (told != null)
            told.run();
    }

    // ------------------------------------------------------------------------------------ leave

    /** Back, from the overlay registry. True when it was spent here. */
    public boolean onBack() {
        if (!mOpen)
            return false;
        PickerPage page = mPage;
        if (mApplying || (mUp && page != null && page.consumeBack()))
            return true;
        askBeforeLeaving(this::closeNow, () -> {});
        return true;
    }

    /** Whether leaving now would lose a choice nothing has applied. */
    public boolean holdsUnsavedChanges() {
        return mOpen && mPage != null && mPage.hasPendingChanges();
    }

    /**
     * Runs {@code leave} at once with nothing pending, else once the question was answered with
     * Save (applied first) or Discard; Keep editing runs {@code stay}, nothing else.
     */
    public void askBeforeLeaving(@NonNull Runnable leave, @NonNull Runnable stay) {
        if (mApplying) {
            stay.run();
            return;
        }
        if (!holdsUnsavedChanges()) {
            leave.run();
            return;
        }
        // Every way out answers once: a button, or a dismissal with none (Back, a tap outside),
        // which keeps editing.
        SingleAnswer question = new SingleAnswer();
        Runnable keep = question.answer(stay);
        Runnable discard = question.answer(leave);
        Runnable save = question.answer(() -> applyThen(leave, stay));
        new MaterialAlertDialogBuilder(mHost.context())
            .setTitle(R.string.termux_surface_tuning_unsaved_title)
            .setMessage(R.string.termux_layout_editor_unsaved_message)
            .setOnDismissListener(dialog -> question.dismissed(stay))
            .setNeutralButton(R.string.termux_surface_tuning_unsaved_keep_editing,
                (dialog, which) -> keep.run())
            .setNegativeButton(R.string.termux_surface_tuning_unsaved_discard,
                (dialog, which) -> discard.run())
            .setPositiveButton(R.string.termux_surface_tuning_unsaved_save,
                (dialog, which) -> save.run())
            .show();
    }

    /** The picker's view, for a Home exit's group. */
    public void exitViews(@NonNull java.util.List<View> out) {
        if (mOpen && mView != null) out.add(mView);
    }

    /** Done: the choice applied, then the picker closed. */
    private void onDone() {
        if (mOpen && !mApplying)
            applyThen(this::closeNow, () -> {});
    }

    /**
     * Applies the pending choice, then runs {@code then}. The picker waits while it runs; a
     * failure leaves everything as it was, the page having told the person, and runs {@code stay}.
     */
    private void applyThen(@NonNull Runnable then, @NonNull Runnable stay) {
        final PickerPage page = mPage;
        if (!mOpen || page == null || !page.hasPendingChanges()) {
            then.run();
            return;
        }
        mApplying = true;
        final int token = mToken;
        final int apply = ++mApplySeq;
        mMain.postDelayed(() -> {
            if (!mApplying || apply != mApplySeq || !mOpen || token != mToken)
                return;
            Logger.logWarn(LOG_TAG, "Applying the wallpaper did not answer; the picker is usable again");
            mApplying = false;
        }, COMMIT_BACKSTOP_MS);
        page.commit(() -> {
            if (letGoAfterApply(page) || !mOpen || token != mToken)
                return;
            mApplying = false;
            then.run();
        }, () -> {
            if (letGoAfterApply(page) || !mOpen || token != mToken)
                return;
            mApplying = false;
            stay.run();
        });
    }

    /** The apply of a page whose surface went meanwhile has answered: that page lets go now. */
    private boolean letGoAfterApply(@NonNull PickerPage page) {
        if (mOrphan != page)
            return false;
        mOrphan = null;
        page.release();
        return true;
    }

    /** Closes at once, asking nothing: the picker rides down and lets go. */
    public void closeNow() {
        if (!mOpen)
            return;
        final PickerPage page = mPage;
        final HostView view = mView;
        boolean ride = mUp && page != null && view != null
            && !ReducedMotion.isEnabled(mHost.context());
        restoreIcons(view);
        final boolean applying = letGo();
        // Before onClosed: whoever opened the picker reads the wallpaper in use then.
        if (page != null && !applying)
            page.onLeaving();
        Runnable takeOff = () -> {
            if (page != null) {
                page.onHidden();
                if (!applying)
                    page.release();
            }
            if (view != null && view.getParent() instanceof ViewGroup)
                ((ViewGroup) view.getParent()).removeView(view);
        };
        if (ride) {
            view.mLeaving = true;
            slide(page.root(), page.root().getTranslationY(), below(page.root()), takeOff);
        } else {
            takeOff.run();
        }
        mHost.holdPaneWall(false);
        reopened();
        mHost.onClosed();
    }

    /**
     * The visit is over: nothing late answers for it. A wallpaper apply still running finishes
     * first (its Lock slot may not be set yet), and only then does its page let go; whether one
     * is running is returned.
     */
    private boolean letGo() {
        boolean applying = mApplying;
        if (applying)
            mOrphan = mPage;
        mOpen = false;
        mToken++;
        mApplying = false;
        mUp = false;
        mPage = null;
        mView = null;
        if (mRising != null)
            mRising.cancel();
        mRising = null;
        return applying;
    }

    // -------------------------------------------------------------------------------- relaunch

    /**
     * Where the picker stands, for the activity a relaunch builds next; null while closed, and
     * while Done is being applied: the person is through with it, and a page built anew would
     * delete the photo the lock screen still waits for.
     */
    @Nullable
    public Carried carry() {
        if (!mOpen || mApplying)
            return null;
        PickerPage page = mPage;
        return page == null ? new Carried(null, 0, 0)
            : new Carried(page.shownSide(), page.sideScrollX(), page.sideScrollY());
    }

    /** The activity went down, a relaunch having carried the picker on: it lets go without a trace. */
    public void onHostDestroyed() {
        mOnReopened = null;
        if (!mOpen)
            return;
        PickerPage page = mPage;
        if (!letGo() && page != null)
            page.release();
    }

    // ------------------------------------------------------------------------------- the views

    /** How far down {@code page} is off the screen. */
    private static float below(@NonNull View page) {
        return page.getHeight() > 0 ? page.getHeight()
            : page.getResources().getDisplayMetrics().heightPixels;
    }

    /** Slides {@code page}; {@code end} runs once it is there, or at once when the slide is cut short. */
    @NonNull
    private static Animator slide(@NonNull View page, float from, float to, @NonNull Runnable end) {
        ValueAnimator animator = ValueAnimator.ofFloat(from, to);
        animator.setDuration(PickerMotion.PAGE_RISE.durationMs());
        animator.setInterpolator(PickerMotion.PAGE_RISE.curve());
        animator.addUpdateListener(a -> page.setTranslationY((Float) a.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                end.run();
            }
        });
        animator.start();
        return animator;
    }

    private void padFromRoot() {
        WindowInsetsCompat insets = mView == null ? null : ViewCompat.getRootWindowInsets(mView);
        if (insets != null) pad(insets);
    }

    /** The system bars over the picker, as its page's padding. */
    private void pad(@NonNull WindowInsetsCompat insets) {
        HostView host = mView;
        View page = host == null || host.getChildCount() == 0 ? null : host.getChildAt(0);
        if (page == null)
            return;
        Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
            | WindowInsetsCompat.Type.displayCutout());
        int[] at = new int[2];
        host.getLocationInWindow(at);
        int under = Math.max(0, host.getRootView().getHeight() - (at[1] + host.getHeight()));
        int top = Math.max(0, bars.top - at[1]);
        int bottom = Math.max(0, bars.bottom - under);
        if (page.getPaddingLeft() != bars.left || page.getPaddingTop() != top
            || page.getPaddingRight() != bars.right || page.getPaddingBottom() != bottom)
            page.setPadding(bars.left, top, bars.right, bottom);
    }

    /** Android's status icons read on the picker's own ground while it is up. */
    private void darkenIconsFor(@NonNull View view) {
        WindowInsetsControllerCompat bars = bars(view);
        if (bars == null)
            return;
        if (mIconsWereDark == null)
            mIconsWereDark = bars.isAppearanceLightStatusBars();
        int ground = MaterialColors.getColor(mHost.context(),
            com.google.android.material.R.attr.colorSurface, Color.BLACK);
        bars.setAppearanceLightStatusBars(ColorUtils.calculateLuminance(ground) > 0.5);
    }

    private void restoreIcons(@Nullable View view) {
        WindowInsetsControllerCompat bars = view == null ? null : bars(view);
        if (bars != null && mIconsWereDark != null)
            bars.setAppearanceLightStatusBars(mIconsWereDark);
        mIconsWereDark = null;
    }

    @Nullable
    private WindowInsetsControllerCompat bars(@NonNull View view) {
        Context context = mHost.context();
        return context instanceof Activity
            ? WindowCompat.getInsetsController(((Activity) context).getWindow(), view) : null;
    }

    @VisibleForTesting
    @Nullable
    PickerPage page() {
        return mPage;
    }

    /** The picker's host: riding down it takes every touch, so nothing on the leaving page answers one. */
    private static final class HostView extends FrameLayout {
        boolean mLeaving;

        HostView(@NonNull Context context) {
            super(context);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            return mLeaving || super.onInterceptTouchEvent(event);
        }

        @Override
        @SuppressLint("ClickableViewAccessibility")
        public boolean onTouchEvent(MotionEvent event) {
            return mLeaving || super.onTouchEvent(event);
        }
    }
}
