package com.termux.app.editmode;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.termux.app.surfaces.AppearanceSurfaceController;

import java.util.function.Consumer;

/**
 * The wallpaper picker under Terl (#8): it stands over edit mode's Wallpaper card, in the editor
 * layer, and Done or Back puts it down over that card, never the Appearance editor. Back goes one
 * layer at a time: the picker's own page first (a scene back to the grid), then the picker, then
 * the card ({@link EditModeController#onBack}).
 *
 * <p>Done applies the pending choice and then puts the picker down; Back drops it. A failed apply
 * keeps the picker up (the picker has told the person). The picker's page is the one the
 * Appearance editor hosts ({@link AppearanceSurfaceController.OverviewPage}); the activity builds
 * it ({@link Host#build}).
 */
public final class EditModeWallpaperPicker {

    /** What the picker asks of the activity. */
    public interface Host {
        /** The editor layer's host, where the picker stands over edit mode; null when none. */
        @Nullable
        ViewGroup layer();

        /**
         * Builds the picker's page (off the main thread where it reads), handing it to
         * {@code ready} on the main thread; never when it could not be built.
         */
        void build(@NonNull AppearanceSurfaceController.Navigator navigator,
                   @NonNull Consumer<AppearanceSurfaceController.OverviewPage> ready);

        /** The picker went down. */
        void onClosed();
    }

    /** How long the picker takes to fade in, as the Appearance editor's does. */
    static final long FADE_MS = 180L;
    /** How long an apply may hold the picker before Done and Back work again. */
    static final long COMMIT_BACKSTOP_MS = 20_000L;

    @NonNull private final Host mHost;
    @NonNull private final AppearanceSurfaceController.Navigator mNavigator =
        new AppearanceSurfaceController.Navigator() {
            @Override public void close() {
                EditModeWallpaperPicker.this.close();
            }

            @Override public void done() {
                EditModeWallpaperPicker.this.done();
            }

            @Override public void back() {
                onBack();
            }
        };

    @Nullable private AppearanceSurfaceController.OverviewPage mPage;
    /** Asked for and not built yet. */
    private boolean mLoading;
    /** Done's apply is running: Done and Back wait. */
    private boolean mCommitting;
    /** A page put down mid-apply: it lets go once the apply answers. */
    @Nullable private AppearanceSurfaceController.OverviewPage mOrphan;
    /** Bumped on every show and close, so a late callback of an older picker does nothing. */
    private int mToken;

    public EditModeWallpaperPicker(@NonNull Host host) {
        mHost = host;
    }

    /** Whether the picker is up, or on its way up. */
    public boolean isShown() {
        return mPage != null || mLoading;
    }

    /** The picker's page while it is up; null otherwise. */
    @Nullable
    public AppearanceSurfaceController.OverviewPage page() {
        return mPage;
    }

    /** Where a Wallpaper door's picker stands. */
    public enum Stand {
        /** Terl off: the Appearance editor's picker. */
        APPEARANCE_EDITOR,
        /** Edit mode is open (its Wallpaper card's Change): the picker over its card; Done and Back land on it. */
        OVER_EDIT_MODE,
        /**
         * A door from outside edit mode (Home's menu, a sheet, launcherctl): the picker alone, with no
         * edit-mode card drawn first; Done and Back land where the door was used.
         */
        ALONE
    }

    /** Where the picker a Wallpaper door opens stands. */
    @NonNull
    public static Stand standFor(boolean terl, boolean editModeOpen) {
        if (!terl) return Stand.APPEARANCE_EDITOR;
        return editModeOpen ? Stand.OVER_EDIT_MODE : Stand.ALONE;
    }

    /**
     * Whether the picker stays up through the launcher's stop: only while a pick or framing step it
     * launched is out ({@code photoOut}: the photo picker's; {@code videoOut}: a video's framing;
     * {@code pageAwaiting}: one its page launched), so the answer finds it.
     */
    public static boolean staysThroughStop(boolean pickerUp, boolean photoOut, boolean videoOut,
                                           boolean pageAwaiting) {
        return pickerUp && (photoOut || videoOut || pageAwaiting);
    }

    /** Whether a pick or framing step the picker's page launched has not answered yet. */
    public boolean awaitingResult() {
        AppearanceSurfaceController.OverviewPage page = mPage;
        return page != null && page.awaitingResult();
    }

    /** Raises the picker over edit mode. Up already, nothing. */
    public void show() {
        if (isShown()) return;
        mLoading = true;
        final int token = ++mToken;
        mHost.build(mNavigator, built -> {
            ViewGroup layer = mHost.layer();
            if (token != mToken || layer == null) {
                if (token == mToken) mLoading = false;
                built.release();
                return;
            }
            mLoading = false;
            mPage = built;
            final View root = built.root();
            if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
            root.setVisibility(View.INVISIBLE);
            // Added last: it stands over edit mode's overlay in the same layer.
            layer.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
            keepInsideBars(root);
            built.onShown();
            built.whenReady(() -> {
                if (token != mToken || mPage != built) return;
                root.setAlpha(0f);
                root.setVisibility(View.VISIBLE);
                root.animate().alpha(1f).setDuration(FADE_MS).start();
            });
        });
    }

    /**
     * The picker's page stands in the editor layer, which the status bar draws over: its header
     * takes the bars' and the cutout's insets as padding, as the Appearance editor's pages do.
     */
    private static void keepInsideBars(@NonNull View root) {
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            padToBars(v, insets);
            return insets;
        });
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            WindowInsetsCompat known = ViewCompat.getRootWindowInsets(v);
            if (known != null) padToBars(v, known);
        });
        WindowInsetsCompat known = ViewCompat.getRootWindowInsets(root);
        if (known != null) padToBars(root, known);
        ViewCompat.requestApplyInsets(root);
    }

    private static void padToBars(@NonNull View v, @NonNull WindowInsetsCompat insets) {
        Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
            | WindowInsetsCompat.Type.displayCutout());
        int[] at = new int[2];
        v.getLocationInWindow(at);
        int top = topPadding(bars.top, at[1]);
        if (v.getPaddingLeft() != bars.left || v.getPaddingTop() != top
            || v.getPaddingRight() != bars.right || v.getPaddingBottom() != bars.bottom) {
            v.setPadding(bars.left, top, bars.right, bars.bottom);
        }
    }

    /** The header's top padding: the bars' top inset less what already lies above the page. */
    static int topPadding(int barsTop, int pageTopInWindow) {
        return Math.max(0, barsTop - pageTopInWindow);
    }

    /** Back: true when the picker was up and spent it (its page's own Back, else down). */
    public boolean onBack() {
        if (!isShown()) return false;
        if (mCommitting) return true;
        AppearanceSurfaceController.OverviewPage page = mPage;
        if (page != null && page.consumeBack()) return true;
        close();
        return true;
    }

    /** Done: the pending choice applied, then the picker goes down over the card. */
    public void done() {
        final AppearanceSurfaceController.OverviewPage page = mPage;
        if (page == null) {
            close();
            return;
        }
        if (mCommitting) return;
        if (!page.hasPendingChanges()) {
            close();
            return;
        }
        mCommitting = true;
        final int token = mToken;
        page.root().postDelayed(() -> {
            if (mCommitting && token == mToken) mCommitting = false;
        }, COMMIT_BACKSTOP_MS);
        page.commit(() -> {
            if (letGoAfterApply(page) || token != mToken) return;
            mCommitting = false;
            close();
        }, () -> {
            if (letGoAfterApply(page) || token != mToken) return;
            mCommitting = false;
        });
    }

    /** Puts the picker down at once; a pending choice is dropped, an apply under way finishes first. */
    public void close() {
        closeNow(true);
    }

    /** The activity went down: the picker lets go without telling the host. */
    public void release() {
        closeNow(false);
    }

    private void closeNow(boolean tell) {
        boolean wasShown = isShown() && tell;
        mToken++;
        mLoading = false;
        AppearanceSurfaceController.OverviewPage page = mPage;
        mPage = null;
        boolean applying = mCommitting;
        mCommitting = false;
        if (page != null) {
            View root = page.root();
            root.animate().cancel();
            if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
            page.onHidden();
            if (applying) mOrphan = page;
            else page.release();
        }
        if (wasShown) mHost.onClosed();
    }

    /** The apply of a page put down meanwhile has answered: that page lets go now. */
    private boolean letGoAfterApply(@NonNull AppearanceSurfaceController.OverviewPage page) {
        if (mOrphan != page) return false;
        mOrphan = null;
        page.release();
        return true;
    }
}
