package com.termux.app.setup;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.termux.R;
import com.termux.app.HomeAppChooser;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.chrome.wallpaper.SetupWallpaper;
import com.termux.app.fragments.settings.termux.EssentialNotificationRulesFragment;
import com.termux.app.launcher.notifications.LauncherNotificationAccess;
import com.termux.privileged.PrivilegedBackendManager;
import com.termux.privileged.ShizukuBackend;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * The first launch: a few full pages ({@link SetupFlowView}) over the wallpaper, the launcher itself
 * out of sight behind them. Everything picked is a draft ({@link FlowPicks}) until the last page,
 * whose button writes it, starts what it asks for and opens the launcher where the layout says.
 *
 * <p>A page can open another to change something ({@link SetupState.Actions#change}); Back and Done
 * return to it. The card sheet of Settings' Setup row ({@link SetupCardSheet}) is run from here too,
 * over the launcher at rest. The wall's gestures are held while either is up.
 */
public final class SetupWizardController implements SetupFlowView.Callbacks, SetupCardSheet.Callbacks {

    /** The terminal's own setup, as its installer runs it. */
    public interface TerminalSetup {
        @NonNull TerminalState state();

        /** Tries again after a failure. */
        void retry();

        /** Shows everything a failed setup said. */
        void explain();
    }

    /** The launcher's screen under the pages, as far as its wallpaper goes. */
    public interface WallpaperScreen {
        /** Whether Android keeps the wallpaper's picture from the launcher, so glass cannot blur it. */
        boolean refused();

        /** The picture on the screen is another one: tried by the flow, or {@code set} for good at its end. */
        void changed(boolean set);

        /** The pages that try wallpapers are left ({@link #holdsColours}): their colours may come now. */
        void takeColours();
    }

    /** What the wizard needs from the activity. */
    public interface Host {
        @NonNull Context context();

        @Nullable <T extends View> T findView(int id);

        /** Holds or releases the wall's gestures. */
        void holdPaneWall(boolean held);

        @NonNull TerminalSetup terminalSetup();

        @Nullable TermuxAppSharedPreferences preferences();

        /**
         * Opens the in-app wallpaper picker. The host calls {@link #resumeFromPicker} when the
         * person is done with it (including after a photo pick and crop).
         */
        void openWallpaperPicker();

        @NonNull WallpaperScreen wallpaper();

        /**
         * Whether Android's navigation buttons are drawn dark, for the ground the flow lays under
         * them; null hands them back to the launcher.
         */
        void navigationIcons(@Nullable Boolean dark);

        /** Asks for POST_NOTIFICATIONS; the host calls {@link #onNotificationPermissionResult}. */
        void requestNotificationPermission();

        /** The wallpaper picker is open, or coming back after a relaunch: the card sheet waits for the next start. */
        boolean isWallpaperPickerOpen();

        /** The activity, for a step's permission request or system page. */
        @NonNull android.app.Activity activity();

        /** The Look store the editor writes. */
        @Nullable com.termux.app.look.TrmxLookStore looks();

        /**
         * The flow finished on a Look: it becomes the Look everywhere, every surface's own values
         * and Global's corners, tint and grain go back to what ships.
         *
         * @param lookId the Look, or null to leave the one there is with everything set on it
         * @param textPx the terminal's text size, or 0 to leave it
         */
        void applyLook(@Nullable String lookId, int textPx);

        /** Puts a new Home's cards on it ({@link FirstHome}), and a floating terminal when {@code terminal} can run. */
        void startHome(boolean terminal);

        /**
         * The flow is over: the launcher opens on Home or on Workspace 1, behind the last page, and
         * runs {@code landed} once it stands there, which lifts the page.
         */
        void land(boolean home, @NonNull Runnable landed);
    }

    private static final String SHIZUKU_GUIDE_URL =
        "https://picklehik3.github.io/termux-launcher-site/docs/#wiki/permissions";
    private static final float CARDS_FRACTION = 0.78f;
    /** The last page lifts by then, whether or not the host said the launcher has landed. */
    private static final long LIFT_BY_MS = 2000L;

    @NonNull private final Host mHost;
    private final android.os.Handler mHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean mOpen;
    /** The wallpaper picker is up: the flow is hidden, the state kept. */
    private boolean mSuspended;
    /** Getting around alone, opened from Settings: nothing is written or marked when it closes. */
    private boolean mGuideOnly;
    /** Setup was finished before and is up again because it was asked for: it can be left. */
    private boolean mRepeat;
    @Nullable private SetupSection mShown;
    @Nullable private SetupState mState;
    private final List<SetupSection> mSections = new ArrayList<>();
    private int mIndex;
    /** The pages opened over the step, the one in view last; empty on the step itself. */
    private final ArrayDeque<SetupSection> mOver = new ArrayDeque<>();
    @Nullable private FrameLayout mLayer;
    @Nullable private SetupFlowView mFlow;
    /** The card sheet after the wizard; set instead of {@link #mFlow} while it is up. */
    @Nullable private SetupCardSheet mCards;
    /** The notification permission was asked and refused: Continue goes to the system page. */
    private boolean mNotificationDenied;
    @Nullable private View mRoot;
    /** The launcher's layers as they were, while the flow has them out of sight. */
    private final List<HiddenLayer> mHidden = new ArrayList<>();
    /** The status icons were dark before the flow; null while it has not set them. */
    @Nullable private Boolean mIconsWereDark;
    /** What had the keys before the flow took them. */
    @Nullable private View mFocusBefore;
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

    /** Opens the whole flow for someone who asked for it again (Settings), over the cards or the guide. */
    public void openAgain() {
        if (mOpen && (mGuideOnly || mCards != null))
            close(false);
        open(true);
    }

    /**
     * Opens the run that was under way in this process when its activity went, where it was; true
     * when one is up. A repeat run is due by no version, so only this brings it back.
     */
    public boolean resumeRun() {
        if (!FlowResume.pending())
            return false;
        open(FlowResume.updater());
        return mOpen;
    }

    /**
     * As {@link #resumeRun}, at once, for a run whose own pages are the next thing on the screen:
     * the wallpaper picker comes back by itself, unless its Done was already pressed.
     */
    public void resumePage() {
        if (!FlowResume.isPicking() || !mHost.isWallpaperPickerOpen())
            resumeRun();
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
        lift();
        mGuideOnly = guideOnly;
        TermuxAppSharedPreferences prefs = mHost.preferences();
        mRepeat = !guideOnly && prefs != null
            && SetupWizardGate.canLeave(prefs.getSetupWizardVersion());
        View root = mHost.findView(R.id.terminal_root_container);
        ViewGroup content = com.termux.app.window.WindowLayers.windowRoot(mHost::findView);
        if (root == null || content == null)
            return;
        mOpen = true;
        // A run under way in this process carries on: the same person, step and picks.
        boolean resumed = !guideOnly && FlowResume.pending();
        if (resumed)
            updater = FlowResume.updater();
        mRoot = root;
        mHost.holdPaneWall(true);
        mState = new SetupState(mHost.context(), updater);
        FlowPicks carried = resumed ? FlowResume.picks() : null;
        if (carried != null)
            mState.setPicks(carried);
        else if (!guideOnly) {
            mState.picks().homeStart = mState.newHome();
            FlowResume.begin(updater, mState.picks());
        }
        if (!guideOnly)
            FlowResume.heldBy(mState);
        mState.setActions(new SetupState.Actions() {
            @Override public @NonNull android.app.Activity activity() {
                return mHost.activity();
            }
            @Override public void refresh() {
                if (isActive() && mFlow != null)
                    SetupWizardController.this.show(true);
            }
            @Override public @Nullable com.termux.app.look.TrmxLookStore looks() {
                return mHost.looks();
            }
            @Override public void pickWallpaper() {
                if (isActive())
                    suspendForPicker();
            }
            @Override public void wearWallpaper() {
                SetupWizardController.this.wearWallpaper();
            }
            @Override public void change(@NonNull Class<? extends SetupSection> page) {
                openOver(pageOf(page));
            }
            @Override public void buttons() {
                bindButtons();
            }
            @Override public void show(@NonNull FlowScene scene) {
                openOver(new SceneSection(scene));
            }
            @Override public @NonNull TerminalState terminal() {
                return mHost.terminalSetup().state();
            }
            @Override public void retryTerminal() {
                mHost.terminalSetup().retry();
                onTerminalChanged();
            }
            @Override public void explainTerminal() {
                mHost.terminalSetup().explain();
            }
            @Override public boolean wallpaperRefused() {
                return mHost.wallpaper().refused();
            }
        });
        root.addOnLayoutChangeListener(mRootResized);
        mSuspended = false;
        mSections.clear();
        mOver.clear();
        if (mGuideOnly) {
            mSections.add(new GettingAroundSection(true));
        } else {
            mSections.add(new WelcomeSection());
            mSections.add(new LayoutSection());
            mSections.add(new FeaturesSection());
            mSections.add(new GettingAroundSection(false));
            mSections.add(new ReviewSection());
            seed(mState);
        }
        mIndex = resumed ? FlowResume.index(mSections.size()) : 0;
        Class<? extends SetupSection> over = resumed ? FlowResume.editor() : null;
        if (over != null)
            mOver.addLast(pageOf(over));

        mLayer = new FrameLayout(mHost.context());
        mLayer.setClickable(true);
        mLayer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mFlow = new SetupFlowView(mHost.context(), this);
        // A rebuilt window learns of the system's bars after its first frame: until then, as it was.
        if (resumed)
            mFlow.setInsets(FlowResume.covered());
        mLayer.addView(mFlow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        com.termux.app.window.WindowLayers.hostIn(content, com.termux.app.window.WindowLayer.EDITOR)
            .addView(mLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        ViewCompat.setOnApplyWindowInsetsListener(mLayer, (view, insets) -> {
            view.post(this::relayout);
            return insets;
        });
        hideLauncher(content);
        if (!guideOnly) {
            SetupWallpaper.begin(mHost.context(), mState.newHome());
            startWallpaper(mState);
        }
        show(false);
        // The activity was rebuilt under the picker, which comes back by itself: the flow waits again.
        if (resumed && FlowResume.isPicking()) {
            if (mHost.isWallpaperPickerOpen()) stepAside();
            else {
                FlowResume.picking(false);
                settlePickerTrip();
            }
        }
    }

    /** Fills the draft with what a run starts on, so the last page is right with nothing opened. */
    private void seed(@NonNull SetupState state) {
        Context context = mHost.context();
        FirstTimeSetupPlan.Facts facts = FirstTimeSetupFacts.read(context, state.updater());
        TerminalSection.seed(state.picks(), facts);
        FirstTimeSetupSection.seed(state.picks(), facts);
        LookSection.seed(context, state);
        FlowPins.seed(context, state.picks(), state.newHome(), () -> {
            // The pins stand in the preview and in what the pages say of them.
            if (isActive() && mState == state && mFlow != null)
                show(true);
        });
    }

    /** The page {@code type} names, opened over a step: Review opens the layout step this way too. */
    @NonNull
    private static SetupSection pageOf(@NonNull Class<? extends SetupSection> type) {
        if (type == LayoutSection.class) return new LayoutSection();
        if (type == TerminalSection.class) return new TerminalSection();
        if (type == LookSection.class) return new LookSection();
        if (type == DockSection.class) return new DockSection();
        return new FirstTimeSetupSection();
    }

    /** A hardware key while a step is up: the step's to take before the launcher's own shortcuts. */
    public boolean onKey(@NonNull android.view.KeyEvent event) {
        return isActive() && mCards == null && mShown != null && mShown.onKey(event);
    }

    /** The flow is what a keyboard moves through: no key goes to the launcher hidden behind it. */
    public boolean holdsKeys() {
        SetupFlowView flow = mFlow;
        if (flow == null || !isActive() || mCards != null) return false;
        flow.holdFocus();
        return true;
    }

    /** Back: the page under this one, or the step before; on the first step only a repeat run is left. */
    public boolean handleBack() {
        if (!isActive())
            return false;
        SetupCardSheet cards = mCards;
        if (cards != null) {
            if (cards.isOnPage()) onPageBack();
            else close(true);
            return true;
        }
        if (mGuideOnly)
            close(true);
        else
            onBack();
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

    /** The launcher under the flow changed size (a turn, a window resize): what is up is fitted again. */
    private final View.OnLayoutChangeListener mRootResized = (view, left, top, right, bottom,
                                                              oldLeft, oldTop, oldRight, oldBottom) -> {
        if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)
            view.post(this::relayout);
    };

    /** Fits what is up to the window again, after a turn. */
    public void relayout() {
        if (!isActive())
            return;
        if (mCards != null)
            layoutCards();
        else if (mFlow != null) {
            Insets covered = covered();
            if (covered == null) return;
            FlowResume.covered(covered);
            mFlow.setInsets(covered);
        }
    }

    /** What the system covers of the window at each edge: its bars, a cutout, its keyboard; null before the window has a size. */
    @Nullable
    private Insets covered() {
        ViewGroup content = com.termux.app.window.WindowLayers.windowRoot(mHost::findView);
        WindowInsetsCompat insets = content == null ? null : ViewCompat.getRootWindowInsets(content);
        if (insets == null || content.getHeight() == 0)
            return null;
        Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
            | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
        int[] at = new int[2];
        content.getLocationInWindow(at);
        View window = content.getRootView();
        return Insets.of(Math.max(0, bars.left - at[0]), Math.max(0, bars.top - at[1]),
            Math.max(0, at[0] + content.getWidth() - (window.getWidth() - bars.right)),
            Math.max(0, at[1] + content.getHeight() - (window.getHeight() - bars.bottom)));
    }

    /** The sheet layer for the Home exit while the wizard is up, else null. */
    @Nullable
    public View exitView() {
        return closesOnHome() ? mLayer : null;
    }

    /** The Home exit starts: the launcher is behind the pages again as they fade. */
    public void exitStarted(long durationMs) {
        if (closesOnHome())
            showLauncher();
    }

    /** Drops the wizard with no ceremony: the root back at rest, the wall released. */
    public void closeImmediately() {
        close(false);
    }

    // ------------------------------------------------------------------------- wallpaper picker

    /** The picker takes the screen: it rises over the flow, whose state and page are kept. */
    private void suspendForPicker() {
        if (!mOpen || mSuspended)
            return;
        stepAside();
        mHost.openWallpaperPicker();
    }

    private void stepAside() {
        mSuspended = true;
        // A window rebuilt under the picker steps aside again: the trip began with the first.
        if (mState != null && mState.picks().wallpaperMark == null)
            mState.picks().wallpaperMark = SetupWallpaper.mark(mHost.context());
        FlowResume.picking(true);
        reachable(false);
    }

    /**
     * Whether TalkBack and a hardware keyboard reach the flow. It stays drawn under the picker, so
     * the launcher never shows between the two.
     */
    private void reachable(boolean reachable) {
        FrameLayout layer = mLayer;
        if (layer == null) return;
        layer.setImportantForAccessibility(reachable ? View.IMPORTANT_FOR_ACCESSIBILITY_NO
            : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        layer.setDescendantFocusability(reachable ? ViewGroup.FOCUS_BEFORE_DESCENDANTS
            : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        if (!reachable) layer.clearFocus();
        else if (mFlow != null) mFlow.requestFocus();
    }

    /** The picker is done: the flow comes back on the same page. */
    public void resumeFromPicker() {
        if (!mOpen || !mSuspended)
            return;
        mSuspended = false;
        FlowResume.picking(false);
        mHost.holdPaneWall(true);
        reachable(true);
        relayout();
        settlePickerTrip();
        show(true);
    }

    // ------------------------------------------------------------------------------- wallpaper

    /** The picker is gone: a wallpaper set in it is the newer pick; with none set the draft's is worn again. */
    private void settlePickerTrip() {
        SetupState state = mState;
        String mark = state == null ? null : state.picks().wallpaperMark;
        if (mark == null) return;
        state.picks().wallpaperMark = null;
        if (mark.equals(SetupWallpaper.mark(mHost.context()))) {
            wearWallpaper();
            return;
        }
        state.picks().wallpaper = null;
        SetupWallpaper.reread(mHost.context(), () -> {
            if (!isActive() || mState != state) return;
            wearWallpaper();
            show(true);
        });
    }

    /** Picks what a run starts on, once what Home wears is known, and puts the draft's on the screen. */
    private void startWallpaper(@NonNull SetupState state) {
        boolean waits = SetupWallpaper.now() == null;
        SetupWallpaper.whenKnown(() -> {
            SetupWallpaper.Now now = SetupWallpaper.now();
            if (mState != state || now == null) return;
            FlowPicks picks = state.picks();
            if (!picks.wallpaperSeeded) {
                picks.wallpaperSeeded = true;
                if (state.newHome()) picks.wallpaper = SetupWallpaper.startingPick(now);
            }
            // Under the picker the screen is the picker's.
            if (!FlowResume.isPicking()) wearWallpaper();
            // A page drawn before the answer shows no picture as picked.
            if (waits && isActive() && mFlow != null) show(true);
        });
    }

    private void wearWallpaper() {
        SetupState state = mState;
        if (state != null)
            SetupWallpaper.wear(mHost.context(), state.picks().wallpaper, () -> {
                mHost.wallpaper().changed(false);
                resumeShown();
            });
    }

    /**
     * Whether the window waits with a wallpaper's colours: taking them builds it anew, which on the
     * pages where one picture after another is tried would blank the page at each.
     */
    public boolean holdsColours() {
        return isActive() && !mGuideOnly && mCards == null && mFlow != null && !mSections.isEmpty()
            && current() instanceof LookSection;
    }

    /**
     * The storage permission was answered: the page shows whether the wallpaper reads now, or,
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

    /** The page in view: the last one opened over the step, or the step. */
    @NonNull
    private SetupSection current() {
        SetupSection over = mOver.peekLast();
        return over != null ? over : mSections.get(mIndex);
    }

    /** Shows the page in view, built afresh; {@code again} when it is the one that was up. */
    private void show(boolean again) {
        SetupState state = mState;
        SetupFlowView flow = mFlow;
        if (state == null || flow == null)
            return;
        hideShown();
        SetupSection section = current();
        Context context = mHost.context();
        SetupFlowView.Page page = new SetupFlowView.Page(section.createView(context, state));
        CharSequence name = context.getString(section.nameRes());
        boolean step = mOver.isEmpty() && !mGuideOnly;
        page.progress = step ? context.getString(R.string.flow_progress, mIndex + 1, mSections.size()) : "";
        page.announce = step ? context.getString(R.string.flow_progress_spoken, mIndex + 1,
            mSections.size(), name) : name;
        page.back = !step || mIndex > 0 || mRepeat;
        page.onWallpaper = section.onWallpaper();
        page.secondary = section.secondary(context, state);
        page.primary = primary(section, state);
        page.primaryEnabled = section.primaryEnabled(state);
        Insets covered = covered();
        if (covered != null) flow.setInsets(covered);
        flow.setTerminal(mGuideOnly ? TerminalState.READY : state.terminal());
        flow.bind(page, again);
        mShown = section;
        section.onShown();
        if (!mGuideOnly && !holdsColours()) mHost.wallpaper().takeColours();
    }

    @NonNull
    private CharSequence primary(@NonNull SetupSection section, @NonNull SetupState state) {
        CharSequence own = section.primary(mHost.context(), state);
        // Over a step the button goes back to it, whatever the page says as a step.
        if (own != null && mOver.isEmpty()) return own;
        return mHost.context().getString(mGuideOnly || !mOver.isEmpty()
            ? R.string.first_launch_done : R.string.setup_continue);
    }

    /** The buttons alone: the page stands, what it answers changed. */
    private void bindButtons() {
        if (!isActive() || mFlow == null || mState == null) return;
        SetupSection section = current();
        mFlow.bindButtons(section.secondary(mHost.context(), mState), primary(section, mState),
            section.primaryEnabled(mState));
    }

    private void openOver(@NonNull SetupSection page) {
        if (!isActive() || mFlow == null)
            return;
        mOver.addLast(page);
        remember();
        show(false);
    }

    /** Leaves the page in view for the one it was opened from. */
    private void closeOver() {
        mOver.removeLast();
        remember();
        show(false);
    }

    private void goTo(int index) {
        mIndex = index;
        remember();
        show(false);
    }

    /** What a new activity of this process opens on. A scene is only looked at: its opener is kept. */
    private void remember() {
        if (mGuideOnly)
            return;
        FlowResume.at(mIndex);
        Class<? extends SetupSection> page = null;
        for (SetupSection over : mOver)
            if (!(over instanceof SceneSection)) page = over.getClass();
        FlowResume.editing(page);
    }

    /** The terminal's setup started, ended or failed: the page says so where it stands. */
    public void onTerminalChanged() {
        if (!isActive() || mFlow == null || mState == null || mGuideOnly)
            return;
        mFlow.setTerminal(mState.terminal());
        if (current() instanceof ReviewSection)
            show(true);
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

    // ------------------------------------------------------------------------ the launcher behind

    /** One of the launcher's layers, with what showing it again takes. */
    private static final class HiddenLayer {
        @NonNull final View view;
        final float alpha;
        final int important;
        final int focus;

        HiddenLayer(@NonNull View view) {
            this.view = view;
            alpha = view.getAlpha();
            important = view.getImportantForAccessibility();
            focus = view instanceof ViewGroup ? ((ViewGroup) view).getDescendantFocusability() : 0;
        }

        void hide() {
            view.setAlpha(0f);
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            if (view instanceof ViewGroup)
                ((ViewGroup) view).setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }

        void show() {
            view.setAlpha(alpha);
            view.setImportantForAccessibility(important);
            if (view instanceof ViewGroup)
                ((ViewGroup) view).setDescendantFocusability(focus);
        }
    }

    /**
     * Takes the pages, the Dock and the sheets out of sight, leaving the wallpaper: nothing live
     * stands behind a page's words. They stay laid out, so nothing is built again when they return.
     */
    private void hideLauncher(@NonNull ViewGroup content) {
        if (!mHidden.isEmpty())
            return;
        // Blocking a layer's focus does not take the one its terminal has.
        mFocusBefore = mHost.activity().getCurrentFocus();
        for (com.termux.app.window.WindowLayer layer : new com.termux.app.window.WindowLayer[] {
                com.termux.app.window.WindowLayer.PAGES, com.termux.app.window.WindowLayer.CHROME,
                com.termux.app.window.WindowLayer.SHEETS}) {
            ViewGroup host = com.termux.app.window.WindowLayers.hostIn(content, layer);
            if (host == content)
                continue;
            mHidden.add(new HiddenLayer(host));
        }
        // The sheets under the bars, the Dock and a keyboard that was up stand behind the pages'
        // layer, on the wallpaper itself.
        for (int id : new int[] {R.id.ground_strip,
                R.id.terminal_status_bar_background, R.id.retro_veil}) {
            View sheet = mHost.findView(id);
            if (sheet != null)
                mHidden.add(new HiddenLayer(sheet));
        }
        for (HiddenLayer layer : mHidden) layer.hide();
        if (mFlow != null)
            mFlow.requestFocus();
        // The flow's ground is the theme's surface, so the system's icons have to read on that.
        boolean dark = androidx.core.graphics.ColorUtils.calculateLuminance(SetupUi.surface(content)) > 0.5;
        mHost.navigationIcons(dark);
        WindowInsetsControllerCompat bars = bars();
        if (bars != null) {
            mIconsWereDark = FlowResume.launcherIcons(bars.isAppearanceLightStatusBars());
            bars.setAppearanceLightStatusBars(dark);
        }
    }

    private void showLauncher() {
        for (HiddenLayer layer : mHidden) layer.show();
        mHidden.clear();
        View before = mFocusBefore;
        mFocusBefore = null;
        if (before != null && before.isAttachedToWindow() && before.isShown()) {
            // Quietly: the terminal's own listener would bring the phone's keyboard up with it.
            View.OnFocusChangeListener listener = before.getOnFocusChangeListener();
            before.setOnFocusChangeListener(null);
            try {
                before.requestFocus();
            } finally {
                before.setOnFocusChangeListener(listener);
            }
        }
        WindowInsetsControllerCompat bars = bars();
        if (bars != null && mIconsWereDark != null)
            bars.setAppearanceLightStatusBars(mIconsWereDark);
        mIconsWereDark = null;
        mHost.navigationIcons(null);
    }

    @Nullable
    private WindowInsetsControllerCompat bars() {
        android.view.Window window = mHost.activity().getWindow();
        View root = mRoot;
        return window == null || root == null ? null : WindowCompat.getInsetsController(window, root);
    }

    // ---------------------------------------------------------------------------------- finish

    private void close(boolean animate) {
        mCardsOfferPending = false;
        if (mOpen)
            end();
        lift();
    }

    /** The flow is over and lets go of everything; its page still covers the launcher until {@link #lift}. */
    private void end() {
        mCardsOfferPending = false;
        mOpen = false;
        mSuspended = false;
        mFlow = null;
        // The picks (a pasted key among them) end with the flow.
        mState = null;
        hideShown();
        hidePage();
        // The steps hold the picks' views (a pasted key among them): they go with the flow.
        mSections.clear();
        mOver.clear();
        mCards = null;
        if (mRoot != null)
            mRoot.removeOnLayoutChangeListener(mRootResized);
        mHost.holdPaneWall(false);
    }

    /** The launcher is there again and what stood over it goes. */
    private void lift() {
        FrameLayout layer = mLayer;
        if (layer == null)
            return;
        mLayer = null;
        showLauncher();
        mRoot = null;
        if (layer.getParent() instanceof ViewGroup)
            ((ViewGroup) layer.getParent()).removeView(layer);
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
        if (!isActive())
            return;
        if (mState != null && current().onBack(mState))
            return;
        if (!mOver.isEmpty())
            closeOver();
        else if (mGuideOnly)
            close(true);
        else if (mIndex > 0)
            goTo(mIndex - 1);
        else if (mRepeat)
            leaveUnchanged();
    }

    /**
     * The activity is gone for good: swiped away, or finished. A repeat run it was the last to show
     * is given up with it, as Back on the first step does; a first launch is still due and comes back.
     */
    public void onActivityFinished() {
        if (!mOpen || !mRepeat || mState == null || !FlowResume.isHeldBy(mState))
            return;
        FlowResume.clear();
        close(false);
        // No screen to tell: the next window reads the wallpaper as it finds it.
        SetupWallpaper.finish(mHost.context(), null, () -> {});
    }

    /** Back out of a repeat run: the draft goes, and a wallpaper that was tried gives way to the old one. */
    private void leaveUnchanged() {
        Context context = mHost.context();
        FlowResume.clear();
        close(true);
        SetupWallpaper.wear(context, null, () -> mHost.wallpaper().changed(false));
        SetupWallpaper.finish(context, null, () -> {});
    }

    @Override
    public void onSecondary() {
        SetupState state = mState;
        if (isActive() && state != null && current().onSecondary(state))
            goOn();
    }

    @Override
    public void onContinue() {
        SetupState state = mState;
        if (!isActive() || state == null)
            return;
        if (!mOver.isEmpty())
            closeOver();
        else if (current().onContinue(state))
            goOn();
    }

    @Override
    public void onTerminalState() {
        if (isActive())
            mHost.terminalSetup().explain();
    }

    /** From this step to the next; from the last one into the launcher. */
    private void goOn() {
        if (mGuideOnly)
            close(true);
        else if (mIndex < mSections.size() - 1)
            goTo(mIndex + 1);
        else if (mState != null)
            finish(mState);
    }

    /**
     * The flow's end: the draft is written, its downloads and installs start, this version of the
     * flow is marked done with every Setup card seen (the flow asked for what they ask), and the
     * launcher opens where the layout says. The flow ends in here, so it happens once.
     */
    private void finish(@NonNull SetupState state) {
        Context context = mHost.context();
        FlowPicks picks = state.picks();
        boolean home = FlowLanding.of(state.useAs(), state.terminal()) == FlowLanding.HOME;
        state.apply();
        FlowPins.save(context, picks);
        HomeSleep.save(context, picks);
        if (picks.homeStart && state.useAs().showsHomePage())
            // One still being set up fills its window when it is ready.
            mHost.startHome(state.terminal() == TerminalState.READY || state.terminal() == TerminalState.PREPARING);
        FirstLaunchJobs.start(context, picks, state.terminal());
        FlowResume.clear();
        markDone(true);
        boolean phones = FlowWallpaper.isPhones(picks);
        String look = picks.lookId;
        int textPx = LookSection.textPx(context, picks);
        // Appearance and Review offer the access a glass Look blurs the wallpaper with: leaving it is an
        // answer, and Settings has it from here. Solid needs none, so it leaves the question open.
        TermuxAppSharedPreferences prefs = mHost.preferences();
        if (look != null && LookSection.blursWallpaper(look) && picks.wallpaperOffered && phones
            && prefs != null)
            prefs.setWallpaperReadPermissionPrompted(true);
        FrameLayout page = mLayer;
        end();
        SetupWallpaper.finish(context, picks.wallpaper, () -> mHost.wallpaper().changed(true));
        mHost.applyLook(look, textPx);
        // The page stays over the launcher on its way to where it opens; another run may have taken over.
        Runnable landed = () -> {
            if (page != null && page == mLayer) lift();
        };
        mHandler.postDelayed(landed, LIFT_BY_MS);
        mHost.land(home, landed);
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
        if (mHost.isWallpaperPickerOpen())
            return false;
        if (!isCardSheetDue())
            return false;
        openCards();
        return true;
    }

    /**
     * Edit mode is opening: a card sheet that is up steps aside for this start. No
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
        lift();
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
        if (content == null || sheet == null)
            return;
        if (content.getHeight() <= 0) {
            content.postOnAnimation(() -> {
                if (mOpen && mCards != null)
                    layoutCards();
            });
            return;
        }
        Insets covered = covered();
        sheet.setNavInset(covered == null ? 0 : covered.bottom);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) sheet.getLayoutParams();
        int height = Math.round(content.getHeight() * CARDS_FRACTION);
        if (params.height != height) {
            params.height = height;
            sheet.setLayoutParams(params);
        }
    }

    /** The activity is back in front (a system page was left): the cards read the phone again. */
    public void onActivityResumed() {
        // A run that another activity finished meanwhile (Home after making Trmx the home app
        // starts one, and the run carries on there) has nothing left to ask here.
        if (isActive() && mCards == null && !mGuideOnly && mState != null
            && FlowResume.picks() != mState.picks()) {
            close(false);
            return;
        }
        if (mOpen && mCards == null && !mGuideOnly && mState != null)
            FlowResume.heldBy(mState);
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
                if (!mNotificationDenied && PermissionActions.canAskNotifications(context)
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
