package com.termux.app.setup;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.graphics.Outline;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.termux.R;
import com.termux.app.HomeAppChooser;
import com.termux.app.ReducedMotion;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.fragments.settings.termux.EssentialNotificationRulesFragment;
import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.privileged.PrivilegedBackendManager;
import com.termux.privileged.ShizukuBackend;
import com.termux.app.setup.progress.SetupProgress;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The setup wizard over the live launcher: the launcher's root is scaled into a miniature above a
 * fixed-height card ({@link SetupSheetView}), the way the Appearance editor does it, so the dock,
 * the status strip and the wall stay visible while the user picks.
 *
 * <p>The pose math is a small copy of {@code surfaces/EditorFramePose} and
 * {@code AppearanceEditorFrame.setPose}/{@code show} (those are package-private to
 * {@code surfaces}): the root's pivot is its top centre, the frame's top sits at the status inset
 * plus 16dp and its bottom 8dp over the card. The wall's gestures are held while the wizard is
 * open, as the editor's session does through {@code holdPaneWall}.
 */
public final class SetupWizardController implements SetupSheetView.Callbacks, SetupCardSheet.Callbacks {

    /** What the wizard needs from the activity. */
    public interface Host {
        @NonNull Context context();

        @Nullable <T extends View> T findView(int id);

        /** Holds or releases the wall's gestures. */
        void holdPaneWall(boolean held);

        int statusBarInsetTop();

        @Nullable TermuxAppSharedPreferences preferences();

        /**
         * Opens the in-app wallpaper picker. The host calls {@link #resumeFromPicker} when the
         * person is done with it (including after a photo pick and crop).
         */
        void openWallpaperPicker();

        /** Whether Android keeps the wallpaper's picture from the launcher, so glass cannot blur it. */
        boolean wallpaperRefused();

        /** Asks for POST_NOTIFICATIONS; the host calls {@link #onNotificationPermissionResult}. */
        void requestNotificationPermission();

        /** The Appearance editor is open, or coming back after a relaunch: the card sheet waits for the next start. */
        boolean isAppearanceEditorOpen();

        /** The activity, for a step's permission request or system page. */
        @NonNull android.app.Activity activity();

        /** The Look store the editor writes. */
        @Nullable com.termux.app.look.TrmxLookStore looks();

        /**
         * The flow finished on a Look: it becomes the Look everywhere, every surface's own values
         * and Global's corners, tint and grain go back to what ships.
         *
         * @param textPx the terminal's text size, or 0 to leave it
         */
        void applyLook(@NonNull String lookId, int textPx);

        /** Turns the launcher to its Home page, with no animation: the Layout step's Home screen pick. */
        void showHome();
    }

    private static final String SHIZUKU_GUIDE_URL =
        "https://picklehik3.github.io/termux-launcher-site/docs/#wiki/permissions";
    private static final long POSE_MS = 280L;
    private static final int TOP_GAP_DP = 16;
    private static final int GAP_DP = 8;
    /** The stage over the Dock ({@link SetupSection#createStage}): no taller, and none when shorter. */
    private static final int STAGE_MAX_DP = 176;
    private static final int STAGE_MIN_DP = 64;
    private static final float MIN_SCALE = 0.2f;
    private static final float MINIATURE_SHEET_FRACTION = 0.53f;
    private static final float REVIEW_SHEET_FRACTION = 0.78f;
    /** A card of rows: most of the window, the launcher at rest behind it. */
    private static final float CARD_SHEET_FRACTION = 0.88f;

    @NonNull private final Host mHost;
    private boolean mOpen;
    /** The wallpaper picker is up: the sheet is hidden and the root unposed, the state kept. */
    private boolean mSuspended;
    private boolean mUpdater;
    /** Getting around alone, opened from Settings: nothing is written or marked when it closes. */
    private boolean mGuideOnly;
    /** The step up was opened from the last one to change it. */
    private boolean mChanging;
    /** This run is the first of this version of the flow, the one that picks a Look. */
    private boolean mFirstRun;
    @Nullable private SetupSection mShown;
    @Nullable private SetupState mState;
    private final List<SetupSection> mSections = new ArrayList<>();
    private int mIndex;
    private int mFurthest;
    @Nullable private FrameLayout mLayer;
    /** What the step up stands over the Dock; null for most. */
    @Nullable private View mStage;
    @Nullable private SetupSheetView mSheet;
    /** The card sheet after the wizard; set instead of {@link #mSheet} while it is up. */
    @Nullable private SetupCardSheet mCards;
    /** The notification permission was asked and refused: Continue goes to the system page. */
    private boolean mNotificationDenied;
    @Nullable private View mRoot;
    @Nullable private ViewOutlineProvider mSavedProvider;
    private boolean mSavedClip;
    private boolean mClipped;
    private int mNavInsetPx;
    private int mWindowHeightPx;
    /** A check that opens the cards when they are due is still to run in this session. */
    private boolean mCardsOfferPending;

    public SetupWizardController(@NonNull Host host) {
        mHost = host;
    }

    public boolean isOpen() {
        return mOpen;
    }

    /** The card sheet after the wizard is up (the wizard's own sheet does not count). */
    public boolean isCardSheetShowing() {
        return mOpen && mCards != null;
    }

    /** The launch is about to check whether the cards are due; until then due cards come first. */
    public void expectCardsOffer() {
        mCardsOfferPending = true;
    }

    /** A check that opens the cards when they are due is still to run in this session. */
    public boolean isCardsOfferPending() {
        return mCardsOfferPending;
    }

    /** Open and showing: false while the wallpaper picker has the screen. */
    public boolean isActive() {
        return mOpen && !mSuspended;
    }

    public boolean isSuspended() {
        return mOpen && mSuspended;
    }

    /**
     * Opens the wizard, with the current settings pre-selected.
     *
     * @param updater whether this person has used the app before: they get "Keep my current setup"
     */
    public void open(boolean updater) {
        open(updater, false);
    }

    /** Opens the Getting around card by itself (Settings); its button closes it. */
    public void openGettingAround() {
        if (mOpen)
            close(false);
        open(true, true);
    }

    private void open(boolean updater, boolean guideOnly) {
        if (mOpen)
            return;
        mGuideOnly = guideOnly;
        mFirstRun = !guideOnly && !ranBefore();
        View root = mHost.findView(R.id.terminal_root_container);
        ViewGroup content = com.termux.app.window.WindowLayers.windowRoot(mHost::findView);
        if (root == null || content == null)
            return;
        mOpen = true;
        // A run under way in this process carries on: the same person, step and picks.
        boolean resumed = !guideOnly && FlowResume.pending();
        if (resumed)
            updater = FlowResume.updater();
        mUpdater = updater;
        mRoot = root;
        mHost.holdPaneWall(true);
        mState = new SetupState(mHost.context(), updater);
        FlowPicks carried = resumed ? FlowResume.picks() : null;
        if (carried != null)
            mState.setPicks(carried);
        else if (!guideOnly)
            FlowResume.begin(updater, mState.picks());
        mState.setActions(new SetupState.Actions() {
            @Override public @NonNull android.app.Activity activity() {
                return mHost.activity();
            }
            @Override public void refresh() {
                if (isActive() && mCards == null)
                    showSection(mIndex, false);
            }
            @Override public @Nullable com.termux.app.look.TrmxLookStore looks() {
                return mHost.looks();
            }
            @Override public void showHome() {
                if (isActive())
                    mHost.showHome();
            }
            @Override public void pickWallpaper() {
                if (isActive())
                    suspendForPicker();
            }
            @Override public void change(@NonNull Class<? extends SetupSection> step) {
                for (int i = 0; isActive() && i < mSections.size() - 1; i++) {
                    if (!step.isInstance(mSections.get(i))) continue;
                    showSection(i, true);
                    mChanging = true;
                    return;
                }
            }
            @Override public void finishAndFollow() {
                if (isActive() && mState != null)
                    finish(mState, true);
            }
            @Override public boolean wallpaperRefused() {
                return mHost.wallpaperRefused();
            }
        });
        root.addOnLayoutChangeListener(mRootResized);
        root.getViewTreeObserver().addOnGlobalLayoutListener(mDockMoved);
        mSuspended = false;
        mSections.clear();
        if (mGuideOnly) {
            mSections.add(new GettingAroundSection(true));
        } else {
            if (ShowcaseSection.available(mHost.context()))
                mSections.add(new ShowcaseSection());
            mSections.add(new LayoutSection());
            mSections.add(new TerminalSection());
            mSections.add(new FirstTimeSetupSection());
            mSections.add(new PermissionsSection());
            // The Look step belongs to the first run of this version: a run started again from
            // Settings leaves the look alone.
            if (!ranBefore())
                mSections.add(new LookSection());
            mSections.add(new GettingAroundSection(false));
            mSections.add(new ReviewSection());
        }
        mIndex = resumed ? FlowResume.index(mSections.size()) : 0;
        mFurthest = mIndex;

        mLayer = new FrameLayout(mHost.context());
        // The layer takes every touch, so the miniature underneath is looked at, not used.
        mLayer.setClickable(true);
        mSheet = new SetupSheetView(mHost.context(), this);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM);
        mLayer.addView(mSheet, params);
        com.termux.app.window.WindowLayers.hostIn(content, com.termux.app.window.WindowLayer.EDITOR)
            .addView(mLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        showSection(mIndex, false);
        // The activity was rebuilt under the picker, which comes back by itself: the flow waits again.
        if (resumed && FlowResume.isPicking()) {
            if (mHost.isAppearanceEditorOpen()) stepAside();
            else FlowResume.picking(false);
        }
    }

    /** Whether this version of the flow was finished before, so this run is a repeat. */
    private boolean ranBefore() {
        TermuxAppSharedPreferences prefs = mHost.preferences();
        return prefs != null && prefs.getSetupWizardVersion() >= SetupWizardGate.CURRENT;
    }

    /** A hardware key while a step is up: the step's to take before the launcher's own shortcuts. */
    public boolean onKey(@NonNull android.view.KeyEvent event) {
        return isActive() && mCards == null && mShown != null && mShown.onKey(event);
    }

    /** Back: the previous step; on the first one nothing. */
    public boolean handleBack() {
        if (!isActive())
            return false;
        SetupCardSheet cards = mCards;
        if (cards != null) {
            if (cards.isOnPage()) onPageBack();
            else close(true);
            return true;
        }
        if (mIndex > 0)
            showSection(mChanging ? mSections.size() - 1 : mIndex - 1, true);
        else if (mGuideOnly)
            close(true);
        return true;
    }

    /**
     * Whether a press of Home closes what is up. The first-launch flow stays: its steps send
     * people out to the phone's own pages and the browser, and coming back by Home must not drop
     * the flow before its last step. The card sheet and Getting around from Settings close.
     */
    public boolean closesOnHome() {
        return isActive() && SetupWizardGate.closesOnHome(mGuideOnly, mCards != null);
    }

    /**
     * The launcher under the sheet changed size (a turn, a window resize): the pose is fitted
     * again once that layout pass is over, since the turn's own call comes before the new size.
     */
    private final View.OnLayoutChangeListener mRootResized = (view, left, top, right, bottom,
                                                              oldLeft, oldTop, oldRight, oldBottom) -> {
        if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)
            view.post(this::relayout);
    };

    /** The Dock's foot in the launcher the stage was last laid over; -1 with none. */
    private float mStageDockFoot = -1f;

    /** The Dock settles late (the picker closing, the keyboard moving): the stage follows it. */
    private final android.view.ViewTreeObserver.OnGlobalLayoutListener mDockMoved = () -> {
        View root = mRoot;
        if (mStage != null && root != null && isActive() && mCards == null
            && dockFoot(root) != mStageDockFoot)
            root.post(this::relayout);
    };

    /** The Dock the stage stands over, or null for a rail or no Dock at all. */
    @Nullable
    private View stageDock() {
        View dock = mHost.findView(R.id.control_bar);
        return dock != null && dock.isShown() && dock.getWidth() > dock.getHeight() ? dock : null;
    }

    private float dockFoot(@NonNull View root) {
        View dock = stageDock();
        // Without a Dock across the foot, the launcher's own foot stands on the sheet.
        return dock == null ? root.getHeight() : rootTopInContent(dock, root) + dock.getHeight();
    }

    /** Fits the miniature and the card to the window again, after a turn. */
    public void relayout() {
        if (isActive() && mCards != null)
            layoutCards();
        else if (isActive())
            layout(false);
    }

    /** The sheet layer for the Home exit while the wizard is up, else null. */
    @Nullable
    public View exitView() {
        return closesOnHome() ? mLayer : null;
    }

    /**
     * The Home exit starts: the miniature the wizard posed the page in grows back to full size
     * over the exit, beside the sheet's fade. The end ({@link #closeImmediately}) snaps it to rest.
     */
    public void exitStarted(long durationMs) {
        View root = mRoot;
        if (!closesOnHome() || root == null)
            return;
        root.animate().cancel();
        root.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
            .setDuration(durationMs).start();
    }

    /** Drops the wizard with no ceremony: the root back at rest, the wall released. */
    public void closeImmediately() {
        close(false);
    }

    // ------------------------------------------------------------------------- wallpaper picker

    /**
     * The picker takes the screen: the sheet layer goes, the root goes back to rest at once (the
     * editor poses it itself), and the state, the section and the snapshot stay.
     */
    private void suspendForPicker() {
        if (!mOpen || mSuspended)
            return;
        stepAside();
        mHost.openWallpaperPicker();
    }

    private void stepAside() {
        mSuspended = true;
        FlowResume.picking(true);
        FrameLayout layer = mLayer;
        if (layer != null)
            layer.setVisibility(View.GONE);
        View root = mRoot;
        if (root != null) {
            root.animate().cancel();
            root.setScaleX(1f);
            root.setScaleY(1f);
            root.setTranslationX(0f);
            root.setTranslationY(0f);
            unclip(root);
        }
        mHost.holdPaneWall(false);
    }

    /** The picker is done: the sheet and the miniature come back on the same section. */
    public void resumeFromPicker() {
        if (!mOpen || !mSuspended)
            return;
        mSuspended = false;
        FlowResume.picking(false);
        mHost.holdPaneWall(true);
        FrameLayout layer = mLayer;
        if (layer != null)
            layer.setVisibility(View.VISIBLE);
        showSection(mIndex, false);
    }

    /**
     * The storage permission was answered: Customize shows whether the wallpaper reads now, or,
     * when Finish or Skip asked, the cards open. Declined, the look stays as it can be drawn.
     */
    public void onWallpaperPermissionResult() {
        resumeShown();
    }

    private void resumeShown() {
        SetupSection shown = mShown;
        if (isActive() && mCards == null && shown != null)
            shown.onResumed();
    }

    // ------------------------------------------------------------------------------- sections

    private void showSection(int index, boolean animate) {
        SetupSection section = mSections.get(index);
        SetupState state = mState;
        SetupSheetView sheet = mSheet;
        if (state == null || sheet == null)
            return;
        hideShown();
        if (index != mIndex)
            mChanging = false;
        mIndex = index;
        mFurthest = Math.max(mFurthest, index);
        if (!mGuideOnly)
            FlowResume.at(index);
        Context context = mHost.context();
        boolean last = index == mSections.size() - 1;
        View body = section.createView(context, state);
        int words = section.continueRes();
        sheet.bind(index, mSections.size(), mFurthest, context.getString(section.nameRes()), body,
            section.fullScreen(), section.canSkip() && !last,
            context.getString(mGuideOnly ? R.string.first_launch_done
                : words != 0 ? words : last ? R.string.setup_finish : R.string.setup_continue),
            index > 0);
        mShown = section;
        if (mStage != null && mLayer != null)
            mLayer.removeView(mStage);
        mStage = section.createStage(context, state);
        if (mStage != null && mLayer != null)
            mLayer.addView(mStage, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.TOP));
        layout(animate);
        section.onShown();
    }

    /** The activity goes: the step lets go of what it listens to. The run itself carries on in the next one. */
    public void release() {
        hideShown();
    }

    /** Tells the step that is up that it is leaving, so nothing of it keeps playing. */
    private void hideShown() {
        SetupSection shown = mShown;
        mShown = null;
        if (shown != null)
            shown.onHidden();
    }

    private void layout(boolean animate) {
        ViewGroup content = com.termux.app.window.WindowLayers.windowRoot(mHost::findView);
        SetupSheetView sheet = mSheet;
        View root = mRoot;
        if (content == null || sheet == null || root == null || mSuspended)
            return;
        if (content.getHeight() <= 0 || root.getHeight() <= 0) {
            // Not laid out yet: try again on the next frame.
            content.postOnAnimation(() -> {
                if (mOpen)
                    layout(false);
            });
            return;
        }
        mWindowHeightPx = content.getHeight();
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(content);
        Insets bars = insets == null ? Insets.NONE
            : insets.getInsets(WindowInsetsCompat.Type.systemBars());
        int[] contentInWindow = new int[2];
        content.getLocationInWindow(contentInWindow);
        mNavInsetPx = Math.max(0, contentInWindow[1] + mWindowHeightPx
            - (content.getRootView().getHeight() - bars.bottom));
        SetupSection section = mSections.get(mIndex);
        boolean miniature = section.showsMiniature();
        int sheetHeight = section.fullScreen() ? mWindowHeightPx : Math.round(mWindowHeightPx
            * (miniature ? MINIATURE_SHEET_FRACTION : CARD_SHEET_FRACTION));
        sheet.setNavInset(mNavInsetPx);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) sheet.getLayoutParams();
        if (params.height != sheetHeight) {
            params.height = sheetHeight;
            sheet.setLayoutParams(params);
        }
        if (!miniature) {
            moveRoot(1f, 0f, animate);
            return;
        }
        float density = mHost.context().getResources().getDisplayMetrics().density;
        if (mStage != null) {
            layoutStage(mStage, root, content, mWindowHeightPx - sheetHeight, density, animate);
            return;
        }
        float top = mHost.statusBarInsetTop() + TOP_GAP_DP * density;
        float bottom = mWindowHeightPx - sheetHeight - GAP_DP * density;
        float scale = Math.max(MIN_SCALE, Math.min(1f, (bottom - top) / root.getHeight()));
        moveRoot(scale, top - rootTopInContent(root, content), animate);
    }

    /** Lifts the launcher at its real size until its Dock stands on the sheet, the stage over the Dock. */
    private void layoutStage(@NonNull View stage, @NonNull View root, @NonNull ViewGroup content,
                             int sheetTop, float density, boolean animate) {
        float gap = GAP_DP * density;
        float rootTop = rootTopInContent(root, content);
        View dock = stageDock();
        float dockBottom = dockFoot(root);
        float dockTop = dock == null ? dockBottom : dockBottom - dock.getHeight();
        mStageDockFoot = dockBottom;
        float lift = Math.min(0f, sheetTop - gap - rootTop - dockBottom);
        moveRoot(1f, lift, animate);
        float bottom = Math.min(sheetTop, rootTop + dockTop + lift) - gap;
        float room = bottom - mHost.statusBarInsetTop() - gap;
        int height = Math.round(Math.min(room, STAGE_MAX_DP * density));
        boolean fits = height >= STAGE_MIN_DP * density;
        stage.setVisibility(fits ? View.VISIBLE : View.GONE);
        if (!fits) return;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) stage.getLayoutParams();
        params.height = height;
        params.topMargin = Math.round(bottom) - height;
        params.leftMargin = params.rightMargin = Math.round(gap);
        stage.setLayoutParams(params);
    }

    private static float rootTopInContent(@NonNull View root, @NonNull View content) {
        float top = 0f;
        View view = root;
        while (view != null && view != content) {
            top += view.getTop();
            view = view.getParent() instanceof View ? (View) view.getParent() : null;
        }
        return top;
    }

    // ------------------------------------------------------------------------------------ pose

    private void moveRoot(float scale, float translationY, boolean animate) {
        View root = mRoot;
        if (root == null)
            return;
        root.setPivotX(root.getWidth() / 2f);
        root.setPivotY(0f);
        if (scale < 1f)
            clip(root, scale);
        root.animate().cancel();
        Runnable done = () -> {
            if (scale >= 1f)
                unclip(root);
        };
        if (!animate || ReducedMotion.isEnabled(mHost.context())) {
            root.setScaleX(scale);
            root.setScaleY(scale);
            root.setTranslationX(0f);
            root.setTranslationY(translationY);
            done.run();
            return;
        }
        root.animate().scaleX(scale).scaleY(scale).translationX(0f).translationY(translationY)
            .setDuration(POSE_MS).setInterpolator(new DecelerateInterpolator(2f))
            .withEndAction(done).start();
    }

    /** Rounds the miniature's corners; the radius is in the root's own px, so it grows with 1/scale. */
    private void clip(@NonNull View root, float scale) {
        if (!mClipped) {
            mSavedProvider = root.getOutlineProvider();
            mSavedClip = root.getClipToOutline();
            mClipped = true;
        }
        float radius = SetupUi.dp(root.getContext(), 28) / Math.max(scale, MIN_SCALE);
        root.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        root.setClipToOutline(true);
    }

    private void unclip(@NonNull View root) {
        if (!mClipped)
            return;
        root.setClipToOutline(mSavedClip);
        root.setOutlineProvider(mSavedProvider);
        mClipped = false;
    }

    // ---------------------------------------------------------------------------------- finish

    private void close(boolean animate) {
        mCardsOfferPending = false;
        if (!mOpen)
            return;
        mOpen = false;
        mSuspended = false;
        View root = mRoot;
        if (root != null) {
            root.animate().cancel();
            root.setScaleX(1f);
            root.setScaleY(1f);
            root.setTranslationX(0f);
            root.setTranslationY(0f);
            unclip(root);
        }
        FrameLayout layer = mLayer;
        if (layer != null && layer.getParent() instanceof ViewGroup)
            ((ViewGroup) layer.getParent()).removeView(layer);
        mLayer = null;
        mStage = null;
        mSheet = null;
        // The picks (a pasted key among them) end with the flow.
        mState = null;
        hideShown();
        hidePage();
        // The steps hold the picks' views (a pasted key among them): they go with the flow.
        mSections.clear();
        mCards = null;
        if (root != null) {
            root.removeOnLayoutChangeListener(mRootResized);
            root.getViewTreeObserver().removeOnGlobalLayoutListener(mDockMoved);
        }
        mRoot = null;
        mHost.holdPaneWall(false);
    }

    /**
     * Records that this wizard version ran.
     *
     * @param cardsSeen every card that exists now counts as shown, so none is due (Keep)
     */
    private void markDone(boolean cardsSeen) {
        TermuxAppSharedPreferences prefs = mHost.preferences();
        if (prefs == null)
            return;
        prefs.setSetupWizardVersion(SetupWizardGate.CURRENT);
        // A user finishing setup now starts with nothing seen, so the sheet that opens right after
        // Finish or Skip shows every card once. Keep leaves every card seen, as the launch-time
        // seeding does for earlier users, so nothing is due after it.
        Context context = mHost.context();
        SetupCards.Stored stored = SetupCardSystem.stored(context);
        boolean changed = cardsSeen ? stored.markSeen(SetupCardSystem.cards(context))
            : stored.startSeen();
        if (changed)
            SetupCardSystem.save(context, stored);
        // The old tour is gone, but this stays the "has used the app before" marker the gate
        // reads, and older code paths that read it still see the tour as done (8 is its last run).
        if (prefs.getFirstBootTourCompletedVersion() < 8)
            prefs.setFirstBootTourCompletedVersion(8);
    }

    @Override
    public void onBack() {
        if (isActive() && mIndex > 0)
            showSection(mIndex - 1, true);
    }

    /** Skip passes one step; what was picked before it still counts. */
    @Override
    public void onSkip() {
        if (mIndex < mSections.size() - 1 && mSections.get(mIndex).canSkip()) {
            SetupState state = mState;
            if (state != null)
                mSections.get(mIndex).onSkipped(state);
            showSection(next(), true);
        }
    }

    @Override
    public void onContinue() {
        SetupState state = mState;
        if (state == null || !mSections.get(mIndex).onContinue(state))
            return;
        if (mIndex < mSections.size() - 1) {
            showSection(next(), true);
            return;
        }
        if (mGuideOnly) {
            close(true);
            return;
        }
        finish(state, false);
    }

    /** The step after this one: the last again when this one was opened from there to change it. */
    private int next() {
        return mChanging ? mSections.size() - 1 : mIndex + 1;
    }

    /**
     * The flow's end: the picks are written, their downloads and installs start, this version of
     * the flow is marked done with every Setup card seen (the flow asked for what they ask), and
     * the Look picked is applied.
     *
     * @param follow the work that starts is opened over the launcher
     */
    private void finish(@NonNull SetupState state, boolean follow) {
        state.apply();
        FirstLaunchJobs.Started started = FirstLaunchJobs.start(mHost.context(), state.picks());
        FlowResume.clear();
        markDone(true);
        String look = state.picks().lookId;
        int textPx = LookSection.textPx(mHost.context(), state.picks());
        // The Look step offered the access a glass Look blurs the wallpaper with: leaving it is an
        // answer, and Settings has it from here. Solid needs none, so it leaves the question open.
        TermuxAppSharedPreferences prefs = mHost.preferences();
        if (look != null && LookSection.blursWallpaper(look) && state.picks().wallpaperOffered
            && prefs != null)
            prefs.setWallpaperReadPermissionPrompted(true);
        close(true);
        if (look != null)
            mHost.applyLook(look, textPx);
        if (follow)
            SetupProgress.openWork(mHost.activity(), started == FirstLaunchJobs.Started.MODELS);
    }

    @Override
    public void onStepTapped(int index) {
        if (!isActive())
            return;
        if (SetupStepPolicy.canJump(mIndex, mFurthest, mSections.size(), index))
            showSection(index, true);
    }


    // ------------------------------------------------------------------------------ card sheet

    /**
     * The cards are due at launch: the wizard is done and a card that is open and completable has
     * never been shown in the sheet. A user who finished setup before the seen set existed gets it
     * seeded here with every card that exists now, without showing the sheet.
     */
    public boolean isCardSheetDue() {
        TermuxAppSharedPreferences prefs = mHost.preferences();
        if (prefs == null)
            return false;
        boolean wizardDone = prefs.getSetupWizardVersion() >= SetupWizardGate.CURRENT;
        if (!wizardDone)
            return false;
        Context context = mHost.context();
        List<SetupCards.Card> cards = SetupCardSystem.cards(context);
        SetupCards.Stored stored = SetupCardSystem.stored(context);
        if (!stored.isSeenKnown()) {
            stored.markSeen(cards);
            SetupCardSystem.save(context, stored);
        }
        return SetupCards.isDueForLaunch(true, cards,
            !AiModelDownloads.selected(context).isEmpty(), stored);
    }

    /** Opens the card sheet when it is due; true when it is up. */
    public boolean openCardsIfDue() {
        // The session's chance: due cards that do not open now wait for the next start.
        mCardsOfferPending = false;
        if (mOpen)
            return true;
        if (mHost.isAppearanceEditorOpen())
            return false;
        if (!isCardSheetDue())
            return false;
        openCards();
        return true;
    }

    /**
     * The Appearance editor is opening: a card sheet that is up steps aside for this start. No
     * card is marked dismissed; it was already marked seen when it opened, so it does not return by itself. The
     * wizard's own sheet is left alone.
     */
    public void stepAsideForEditor() {
        if (isCardSheetShowing())
            close(false);
    }

    /** Opens the card sheet whatever is due (Settings' Setup row). */
    public void openCards() {
        openCards(null);
    }

    /**
     * Opens the card sheet, straight on one card's page when {@code pageId} names one (Settings'
     * Models for this phone row).
     */
    public void openCards(@Nullable String pageId) {
        mCardsOfferPending = false;
        if (mOpen) {
            if (pageId != null)
                showPage(pageId);
            return;
        }
        View root = mHost.findView(R.id.terminal_root_container);
        ViewGroup content = com.termux.app.window.WindowLayers.windowRoot(mHost::findView);
        if (root == null || content == null)
            return;
        mOpen = true;
        mSuspended = false;
        mRoot = root;
        mHost.holdPaneWall(true);
        mLayer = new FrameLayout(mHost.context());
        mLayer.setClickable(true);
        SetupCardSheet sheet = new SetupCardSheet(mHost.context(), this);
        mCards = sheet;
        mLayer.addView(sheet, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        com.termux.app.window.WindowLayers.hostIn(content, com.termux.app.window.WindowLayer.EDITOR)
            .addView(mLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        List<SetupCards.Card> shown = SetupCardSystem.cards(mHost.context());
        // Saved now, not on close, so a process kill cannot bring the sheet back.
        SetupCards.Stored stored = SetupCardSystem.stored(mHost.context());
        if (stored.markSeen(shown))
            SetupCardSystem.save(mHost.context(), stored);
        sheet.bindList(shown, false);
        layoutCards();
        if (pageId != null)
            showPage(pageId);
    }

    /** The sheet is 78% of the window; the launcher root stays at rest beneath it. */
    private void layoutCards() {
        ViewGroup content = com.termux.app.window.WindowLayers.windowRoot(mHost::findView);
        SetupCardSheet sheet = mCards;
        View root = mRoot;
        if (content == null || sheet == null || root == null)
            return;
        if (content.getHeight() <= 0) {
            content.postOnAnimation(() -> {
                if (mOpen && mCards != null)
                    layoutCards();
            });
            return;
        }
        mWindowHeightPx = content.getHeight();
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(content);
        Insets bars = insets == null ? Insets.NONE
            : insets.getInsets(WindowInsetsCompat.Type.systemBars());
        int[] contentInWindow = new int[2];
        content.getLocationInWindow(contentInWindow);
        mNavInsetPx = Math.max(0, contentInWindow[1] + mWindowHeightPx
            - (content.getRootView().getHeight() - bars.bottom));
        sheet.setNavInset(mNavInsetPx);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) sheet.getLayoutParams();
        int height = Math.round(mWindowHeightPx * REVIEW_SHEET_FRACTION);
        if (params.height != height) {
            params.height = height;
            sheet.setLayoutParams(params);
        }
        moveRoot(1f, 0f, false);
    }

    /** The activity is back in front (a system page was left): the cards read the phone again. */
    public void onActivityResumed() {
        // A first run that another activity finished meanwhile (Home after making Trmx the home
        // app starts one, and the run carries on there) has nothing left to ask here.
        if (isActive() && mCards == null && mFirstRun && ranBefore()) {
            close(false);
            return;
        }
        refreshCards();
        resumeShown();
    }

    /** POST_NOTIFICATIONS was answered. */
    public void onNotificationPermissionResult(boolean granted) {
        mNotificationDenied = !granted;
        refreshCards();
        resumeShown();
    }

    private void refreshCards() {
        SetupCardSheet sheet = mCards;
        if (mOpen && sheet != null && !sheet.isOnPage())
            sheet.bindList(SetupCardSystem.cards(mHost.context()), true);
    }

    private void startSafely(@NonNull Intent intent) {
        try {
            mHost.context().startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            // The phone has no such page; the card stays open.
        }
    }

    @Override
    public void onContinue(@NonNull String id) {
        Context context = mHost.context();
        switch (id) {
            case SetupCards.SHIZUKU: {
                PrivilegedBackendManager manager = PrivilegedBackendManager.getInstance();
                manager.initializeIfNeeded(context).thenAccept(ready -> {
                    manager.requestPrivilegedPermission(ShizukuBackend.PERMISSION_REQUEST_CODE);
                    FrameLayout layer = mLayer;
                    if (layer != null)
                        layer.post(this::refreshCards);
                });
                break;
            }
            case SetupCards.ACCESSIBILITY:
                startSafely(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                break;
            case SetupCards.NOTIFICATIONS:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !mNotificationDenied
                    && ContextCompat.checkSelfPermission(context,
                        Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    mHost.requestNotificationPermission();
                } else {
                    startSafely(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName()));
                }
                break;
            case SetupCards.NOTIFICATION_ACCESS:
                onNotificationAccess();
                break;
            case SetupCards.PINNED:
                startSafely(SettingsActivity.createFragmentIntent(context,
                    EssentialNotificationRulesFragment.class,
                    R.string.settings_essential_notifications_title));
                break;
            case SetupCards.HOME:
                HomeAppChooser.open(context);
                break;
            default:
                showPage(id);
                break;
        }
    }

    @Nullable private SetupCardPage mPage;

    private void showPage(@NonNull String id) {
        SetupCardSheet sheet = mCards;
        if (sheet == null)
            return;
        for (SetupCards.Card card : SetupCardSystem.cards(mHost.context())) {
            if (card.id.equals(id)) {
                hidePage();
                SetupCardPage page = SetupCardPages.create(id);
                if (page == null) {
                    sheet.bindPage(card);
                    return;
                }
                mPage = page;
                sheet.bindPage(page.createView(mHost.context(), card, mPageHost));
                return;
            }
        }
    }

    /** The page's way back and its bookkeeping, shared by every card page. */
    private final SetupCardPage.Host mPageHost = new SetupCardPage.Host() {
        @Override public @NonNull Context context() {
            return mHost.context();
        }
        @Override public void back() {
            onPageBack();
        }
        @Override public void completeStep(@NonNull String cardId, int step) {
            SetupCards.Stored stored = SetupCardSystem.stored(mHost.context());
            stored.completeStep(cardId, step);
            SetupCardSystem.save(mHost.context(), stored);
        }
        @Override public void completeCard(@NonNull String cardId) {
            SetupCards.Stored stored = SetupCardSystem.stored(mHost.context());
            for (SetupCards.Card card : SetupCardSystem.cards(mHost.context()))
                if (card.id.equals(cardId))
                    for (int i = 0; i < card.steps.length; i++) stored.completeStep(cardId, i);
            SetupCardSystem.save(mHost.context(), stored);
            onPageBack();
        }
        @Override public void startSafely(@NonNull Intent intent) {
            SetupWizardController.this.startSafely(intent);
        }
    };

    /** Stops the page that is up, if any, before the list or another page shows. */
    private void hidePage() {
        SetupCardPage page = mPage;
        mPage = null;
        if (page != null)
            page.onHidden();
    }

    @Override
    public void onNotificationAccess() {
        Context context = mHost.context();
        try {
            context.startActivity(LauncherNotificationAccess.detailSettingsIntent(context));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            startSafely(LauncherNotificationAccess.listSettingsIntent());
        }
    }

    @Override
    public void onDismiss(@NonNull String id) {
        setDismissed(id, true);
    }

    @Override
    public void onReopen(@NonNull String id) {
        setDismissed(id, false);
    }

    private void setDismissed(@NonNull String id, boolean dismissed) {
        Context context = mHost.context();
        SetupCards.Stored stored = SetupCardSystem.stored(context);
        stored.setDismissed(id, dismissed);
        SetupCardSystem.save(context, stored);
        refreshCards();
    }

    @Override
    public void onOpenLauncher() {
        close(true);
    }

    @Override
    public void onSettings() {
        startSafely(com.termux.app.activities.SettingsDoor.plain(mHost.context()));
    }

    @Override
    public void onPageBack() {
        hidePage();
        SetupCardSheet sheet = mCards;
        if (mOpen && sheet != null)
            sheet.bindList(SetupCardSystem.cards(mHost.context()), false);
    }

    @Override
    public void onShizukuGuide() {
        startSafely(new Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_GUIDE_URL)));
    }

    @Override
    public boolean isShizukuInstalled() {
        return SetupCardSystem.isShizukuInstalled(mHost.context());
    }

    @Override
    public boolean isNotificationAccessOn() {
        return LauncherNotificationAccess.isEnabled(mHost.context());
    }
}
