package com.termux.app.chrome.sheets;

import android.app.Activity;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.AppNoticeItem;
import com.termux.app.notice.TerminalDress;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.folder.FolderRenameController;
import com.termux.app.launcher.folder.FolderRenameModel;
import com.termux.app.launcher.folder.FolderRenameTitleView;
import com.termux.app.surfaces.SurfaceEditorController;
import com.termux.app.terminal.ClipboardText;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard;
import com.termux.shared.view.KeyboardUtils;
import com.termux.view.TerminalView;

/**
 * The sheets' own code (ADR 0018 §1, wave H step one, D17), moved out of the activity line for
 * line: the notices first. It reaches the activity only through {@link Host}.
 */
public final class SheetsController {

    /** What only the activity gives the sheets. */
    public interface Host {
        // -------------------------------------------------------------- window

        /** The activity, as the Activity the notice pill is hosted in and its strings come from. */
        @NonNull Activity activity();
        /** Whether the activity is visible ({@code mIsVisible}). */
        boolean isActivityVisible();
        /** Whether the dock's row (the suggestion bar) has been made. */
        boolean hasSuggestionBarView();
        /** Whether the preferences have been read. */
        boolean hasPreferences();

        // -------------------------------------------------------------- notices

        /** What the terminal is wearing, which the notice pill reads through. */
        @NonNull TerminalDress.Source terminalDressSource();
        /** The background-process stack below the pill; null until it is made. */
        @Nullable com.termux.app.statusbar.BackgroundProcessStackView backgroundProcessStack();
        /** The surface editor, whose being open holds Always on's notice back. */
        SurfaceEditorController surfaceEditor();
        /** Raises a transient notice on the pill (quiet while notices are suppressed). */
        void showToast(String text, boolean longDuration);

        // -------------------------------------------------------------- folder rename

        /** The launcher's config store a dock folder's rename commits into; null before it is made. */
        @Nullable LauncherConfigRepository launcherConfigRepository();
        /** Hands the in-app keyboard's interceptor slot back to whoever owns it now. */
        void restoreInAppKeyboardTypingClaim();

        // -------------------------------------------------------------- keyboards and focus

        /** The in-app keyboard; null before it is built. */
        @Nullable TermuxInAppKeyboard inAppKeyboard();
        /** Shows the in-app keyboard for typing if it is the keyboard in use; true when it is. */
        boolean ensureInAppTypingKeyboard();
        /** Gives the focus and the keys to the active pane's terminal. */
        boolean handKeysToActivePane();
        /** The current terminal view; null before it is inflated. */
        @Nullable TerminalView terminalView();
        /** The system IME is about to be asked for. */
        void onSystemImeRequested();
        /** Whether a screen point is on a key of the in-app keyboard. */
        boolean isPointOnInAppKeyboard(float rawX, float rawY);
        /** Whether a shown {@code view} contains the screen point. */
        boolean viewContainsScreenPoint(@Nullable View view, float x, float y);

        // -------------------------------------------------------------- the display's keyboard frame

        /** Whether the display on screen is in its touchpad frame. */
        boolean isDisplayTouchpadFrame();
        /** The display frame's content policy (keyboard or pad). */
        @NonNull com.termux.app.x11.DisplayFrameContentPolicy frameContent();
        /** Applies a display frame decision. */
        void applyDisplayFrameDecision(@NonNull com.termux.app.x11.DisplayFrameContentPolicy.Decision decision);

        // -------------------------------------------------------------- the sheets' own Hosts (still the activity's)

        /** A new activity half of each sheet's seam, made when that sheet is first built. */
        @NonNull com.termux.app.terminal.TerminalCommandPaletteController.Host newCommandPaletteHost();
        @NonNull com.termux.app.terminal.CommandPaletteHomeHost newPaletteHomeHost();
        /** What the palette asks of the Terl desktop; the no-op one off Terl and in tests. */
        @NonNull default com.termux.app.terminal.CommandPaletteTerlHost newPaletteTerlHost() {
            return com.termux.app.terminal.CommandPaletteTerlHost.NONE;
        }
        @NonNull com.termux.app.terminal.TerminalSheetController.Host newTerminalSheetHost();
        @NonNull com.termux.app.launcher.drawer.AppDrawerController.Host newAppDrawerHost();
        /** The dock row the drawer choreographs with; null before it is made. */
        @Nullable com.termux.app.launcher.drawer.AppDrawerController.AppDrawerDockChoreographyTarget dockChoreographyTarget();

        // -------------------------------------------------------------- the stack and the typing slot

        /** Re-applies the accessory geometry the drawer's freeze held back, if any is owed. */
        void flushPendingAccessoryGeometry();
        /** The dock's Search field gives way to the open palette, or comes back. */
        void setPromptFieldUnderPalette(boolean under);
        /** The one owner of the in-app keyboard's interceptor slot, given what is open now. */
        void applyInAppKeyboardTypingClaim(boolean palette, boolean sheet, boolean drawer);

        // -------------------------------------------------------------- the actions sheets

        /** The session in front; null when there is none. */
        @Nullable com.termux.terminal.TerminalSession currentSession();
        /** The wallpaper door a row may open, made ready on arm and let go when the sheet is gone. */
        void prepareWallpaperDoor();
        void releasePreparedWallpaper();
        /** Facts the terminal's rows are chosen by. */
        boolean shouldUseWallpaperPassthroughMode();
        boolean isTerminalStylingAvailable();
        /** Runs a terminal actions row (the activity's menu id for it, through handleTerminalAction). */
        void handleTerminalAction(@NonNull com.termux.app.launcher.home.TerminalActionsSheet.Action action);
        /** Runs a Home actions row. */
        void runHomeAction(@NonNull com.termux.app.launcher.home.HomeActionsSheetPolicy.Item item);
        /** The Home pages' controller; null before it is made. */
        @Nullable com.termux.app.launcher.widget.WidgetPaneController widgetPaneController();
        /** Facts Home's rows are chosen by. */
        boolean isDefaultHomeApp();
        @NonNull com.termux.app.wall.UseAs useAs();
        /** Where the long press that opened Home's sheet landed, for the action it runs. */
        void setHomeActionsAnchor(float rawX, float rawY);

        // -------------------------------------------------------------- the Home palette
        /** Whether a Home page is in front ({@code isWidgetsPageShowing}). */
        boolean isOnHome();
        /** Raises the in-app keyboard by hand ({@code terminalHost().showInAppKeyboard(false)}); true when it raised. */
        boolean raiseInAppKeyboard();
        /** Whether the Home layout keeps the keyboard up on Home (always on). */
        boolean isHomeKeyboardAlwaysOn();
        /** The edge the pinned apps row lies on, where the drawer grows from. */
        @NonNull com.termux.app.place.PlaceLayout.Edge appsEdge();
        /** The preferences; null until they have been read. */
        @Nullable com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences();
        /** The dock is dressed again (the row took or gave back a tile's slot). */
        void restyleDockSurface();
        /** The float the Terminal entry's New float here opens. */
        boolean openHomeFloatHere();

        // -------------------------------------------------------------- glass and shape
        /** The chrome renderer's wallpaper frost ({@code mChrome.frost()}). */
        @NonNull com.termux.app.chrome.WallpaperFrostPainter chromeFrost();
        /** The chrome renderer's glass builder ({@code mChrome.glass()}). */
        @NonNull com.termux.app.chrome.GlassSurfaceFactory chromeGlass();
        /** The half the wall rests on, or the one a crossing is arriving at. */
        int restingPage();
        float dpToPx(float dp);
    }

    @NonNull private final Host mHost;
    @NonNull private final FolderRenameController mFolderRenameController;

    public SheetsController(@NonNull Host host) {
        mHost = host;
        mFolderRenameController = new FolderRenameController(ClipboardText.forContext(host.activity()));
    }

    // ================================================================== notices

    /** Always on's notice, held while the editor that turned it on is still up. */
    private final com.termux.app.place.HomeAlwaysOnNotice mAlwaysOnNotice =
        new com.termux.app.place.HomeAlwaysOnNotice();
    /** Height the in-app notice chip is occupying above the background stack; 0 when not showing. */
    private int mAppNoticeOccupancyPx;
    /**
     * Nesting depth of {@link #runWithoutNotices}. Creating a window or a pane touches the focused
     * shell, which several unrelated listeners read as a session change worth announcing; the user
     * sees the result of the split on screen already, so the whole operation runs silent.
     */
    private int mNoticeSuppressionDepth;
    /** A rebuild put the arrangement back and its notice waits for the window to be in front. */
    private boolean mWindowsRestoredNoticeOwed;

    /** Always on's notice. */
    @NonNull
    public com.termux.app.place.HomeAlwaysOnNotice alwaysOnNotice() {
        return mAlwaysOnNotice;
    }

    /** Height the notice pill occupies now, px; 0 while none is up. */
    public int appNoticeOccupancyPx() {
        return mAppNoticeOccupancyPx;
    }

    /** A rebuild put the arrangement back: its notice is owed. */
    public void oweWindowsRestoredNotice() {
        mWindowsRestoredNoticeOwed = true;
    }

    /**
     * Creates the notice pill up front, hands it the terminal it will be floating over, and joins
     * it to the column below, so the background-process stack moves down under it while a notice is
     * up rather than being drawn over.
     */
    public void ensureAppNoticeHost() {
        com.termux.app.notice.AppNoticeHostView host = AppNotice.hostFor(mHost.activity());
        if (host == null) return;
        // Read through, never copied: the corner knob, the opacity slider and the glass tint all
        // move while the surface editor is open, and the pill has to be wearing what the terminal
        // is wearing at the moment it is raised.
        host.setTerminalDressSource(mHost.terminalDressSource());
        host.setOccupancyListener(height -> {
            mAppNoticeOccupancyPx = height;
            applyNoticeColumnOffsets();
        });
    }

    /** The column under the pill: the background stack sits directly below whatever it is showing. */
    private void applyNoticeColumnOffsets() {
        com.termux.app.statusbar.BackgroundProcessStackView stack = mHost.backgroundProcessStack();
        if (stack != null)
            stack.setNoticeOccupancyPx(mAppNoticeOccupancyPx);
    }

    /**
     * Shows the "Windows restored" notice a rebuild owes, once the activity is in front
     * ({@link com.termux.app.terminal.ArrangementRecovery#restoredNoticeDue}); called again when
     * the window gains the focus. Posted, so it goes up after the frame the wall's start page and
     * the rebuilt row are laid out in, on whichever half is in front, for its ordinary hold.
     */
    public void showWindowsRestoredNoticeIfDue() {
        Activity activity = mHost.activity();
        if (!com.termux.app.terminal.ArrangementRecovery.restoredNoticeDue(
                mWindowsRestoredNoticeOwed, mHost.isActivityVisible(), activity.hasWindowFocus())) return;
        mWindowsRestoredNoticeOwed = false;
        View content = activity.findViewById(android.R.id.content);
        Runnable show = () -> com.termux.app.notice.AppNotice.show(activity,
            R.drawable.ic_rl_restore, activity.getString(R.string.notice_windows_restored), false);
        if (content != null) content.post(show);
        else show.run();
    }

    /** The one line always on says about the grid: what moved, or that nothing could. */
    public void showAlwaysOnNotice(
            @Nullable com.termux.app.launcher.widget.WidgetReflowReport report) {
        Activity activity = mHost.activity();
        String text;
        if (report == null) {
            text = activity.getString(R.string.home_always_on_no_rows);
        } else if (report.isEmpty()) {
            text = activity.getString(R.string.home_always_on_nothing_moved);
        } else {
            text = activity.getResources().getQuantityString(R.plurals.home_always_on_moved,
                report.movedCount(), report.movedCount());
        }
        // Turned on from the Layout editor, it waits for the editor to close (onClosed), so it
        // never stands over the editor's controls.
        String now = mAlwaysOnNotice.offer(text, mHost.surfaceEditor().isActive());
        if (now != null) mHost.showToast(now, false);
    }

    /**
     * Raises a notice the terminal is the subject of, on the same pill as everything else, held for
     * as long as its kind is worth reading.
     *
     * <p>These used to have a chip of their own in the terminal's top-leading corner, with one hold
     * for all of them: a refusal the user has to act on and a window number they have already seen
     * both left after 1400ms. On the pill each says how long it is worth.
     */
    public void showTerminalNotice(@Nullable String text, @NonNull AppNoticeItem.Hold hold) {
        Activity activity = mHost.activity();
        if (text == null || text.isEmpty() || activity.isFinishing() || mNoticeSuppressionDepth > 0)
            return;
        AppNotice.held(activity, hold == AppNoticeItem.Hold.REFUSAL
            ? AppNoticeItem.Kind.WARNING
            : AppNoticeItem.Kind.INFO, text, hold);
    }

    /**
     * Runs {@code body} with every transient notice swallowed.
     *
     * <p>Window and pane creation are visible in themselves — a new pane appears, the window bar
     * grows a pill — so announcing them was pure noise, and worse, the new shell also tripped the
     * session-change notice, so one keypress raised two notices at once. Only session switches and
     * new sessions are worth a notice, and neither goes through here.
     */
    public void runWithoutNotices(@NonNull Runnable body) {
        mNoticeSuppressionDepth++;
        try {
            body.run();
        } finally {
            mNoticeSuppressionDepth--;
        }
    }

    /** True while a window/pane operation is deliberately running silent. */
    public boolean areNoticesSuppressed() {
        return mNoticeSuppressionDepth > 0;
    }

    // ================================================================== folder rename

    /** The focusless folder rename; it holds the in-app keyboard's interceptor while active. */
    @NonNull
    public FolderRenameController folderRenameController() {
        return mFolderRenameController;
    }

    /** Installs focusless rename ahead of drawer search while TerminalView retains InputConnection. */
    public void beginFolderRename(long revision, @NonNull String folderId, @NonNull String title,
                                  @NonNull FolderRenameTitleView titleView) {
        mFolderRenameController.begin(revision, folderId, title,
            new FolderRenameController.Host() {
                @NonNull
                @Override public LauncherConfigRepository.MutationResult commit(long expected,
                    @NonNull String id, @NonNull String value) {
                    LauncherConfigRepository repository = mHost.launcherConfigRepository();
                    if (repository == null)
                        return LauncherConfigRepository.MutationResult.MISSING;
                    return repository.renameFolder(expected, id, value);
                }

                @Override public void onDraftChanged(@NonNull FolderRenameModel model) {
                    titleView.bind(model, true);
                }

                @Override public void onRenameEnded(boolean committed) {
                    LauncherConfigRepository repository = mHost.launcherConfigRepository();
                    com.termux.app.launcher.model.PinnedFolderItem latest =
                        repository == null ? null
                            : repository.loadSnapshot().folder(folderId);
                    titleView.bind(new FolderRenameModel(latest == null ? title : latest.title), false);
                    mHost.restoreInAppKeyboardTypingClaim();
                }
            });
        TermuxInAppKeyboard keyboard = mHost.inAppKeyboard();
        if (keyboard != null)
            keyboard.setKeyValueInterceptor(mFolderRenameController);
        raiseFolderRenameKeyboard();
    }

    /**
     * The same focusless rename for a folder on a Home page: the dock's intake and title view,
     * committing into the Home store instead of the dock's.
     */
    public void beginHomeFolderRename(@NonNull String name, @NonNull FolderRenameTitleView titleView,
            @NonNull com.termux.app.launcher.widget.WidgetPaneController.HomeFolderRenameTarget target) {
        mFolderRenameController.begin(0L, "home", name, new FolderRenameController.Host() {
            @NonNull
            @Override public LauncherConfigRepository.MutationResult commit(long expected,
                @NonNull String id, @NonNull String value) {
                return target.rename(value) ? LauncherConfigRepository.MutationResult.APPLIED
                    : LauncherConfigRepository.MutationResult.MISSING;
            }

            @Override public void onDraftChanged(@NonNull FolderRenameModel model) {
                titleView.bind(model, true);
            }

            @Override public void onRenameEnded(boolean committed) {
                titleView.bind(new FolderRenameModel(target.currentName()), false);
                // Whoever owns the slot now: on Home that can be the palette or a sheet too.
                mHost.restoreInAppKeyboardTypingClaim();
            }
        });
        TermuxInAppKeyboard keyboard = mHost.inAppKeyboard();
        if (keyboard != null)
            keyboard.setKeyValueInterceptor(mFolderRenameController);
        raiseFolderRenameKeyboard();
    }

    /**
     * The keyboard a folder rename is typed with. The in-app keyboard when it is on, shown if it
     * is down: the rename takes its keys through the interceptor slot, and on Home it may well
     * be down (Home rests without it unless Keyboard on Home is on), where asking the system IME
     * for itself raised nothing, since the in-app keyboard holds the system IME suppressed.
     * Otherwise the system IME, through a terminal view that holds the focus: the rename has no
     * text field, and the IME's text and keys reach the rename only by the terminal's overlay
     * channel. On Home the focus may sit elsewhere, and the IME then typed into nothing.
     */
    private void raiseFolderRenameKeyboard() {
        if (mHost.ensureInAppTypingKeyboard()) return;
        Activity activity = mHost.activity();
        if (!(activity.getCurrentFocus() instanceof TerminalView)) mHost.handKeysToActivePane();
        View target = activity.getCurrentFocus() instanceof TerminalView
            ? activity.getCurrentFocus() : mHost.terminalView();
        mHost.onSystemImeRequested();
        KeyboardUtils.showSoftKeyboard(activity, target);
    }

    /**
     * Whether a touch at this screen point is a key of the keyboard a folder rename is typed with:
     * the in-app keyboard's keys or the extra-keys row beside them. The folder popup stays open
     * for those, where any other touch outside it closes it.
     */
    public boolean isFolderRenameTypingTouch(float rawX, float rawY) {
        return isFolderRenameActive()
            && (mHost.isPointOnInAppKeyboard(rawX, rawY)
                || mHost.viewContainsScreenPoint(mHost.activity().findViewById(R.id.inapp_keyboard_container), rawX, rawY)
                || mHost.viewContainsScreenPoint(mHost.activity().findViewById(R.id.terminal_toolbar_host), rawX, rawY));
    }

    public void cancelFolderRename() { mFolderRenameController.cancel(); }

    public boolean isFolderRenameActive() { return mFolderRenameController.isActive(); }

    // ================================================================== the drawer's keyboard

    /** The display keyboard the drawer's search raised, and whether the user has claimed it since. */
    private boolean mDrawerRaisedKeyboard;
    private boolean mDrawerRaisedKeyboardClaimed;

    /** Whether the drawer's search raised the display keyboard now up. */
    public boolean drawerRaisedKeyboard() {
        return mDrawerRaisedKeyboard;
    }

    /** Whether the user has claimed the keyboard the drawer's search raised. */
    public boolean drawerRaisedKeyboardClaimed() {
        return mDrawerRaisedKeyboardClaimed;
    }

    /** The user asked for the keyboard themselves: the drawer's close leaves it up. */
    public void claimDrawerRaisedKeyboard() {
        mDrawerRaisedKeyboardClaimed = true;
    }

    /** Set while the drawer's own raise or lower runs: the keyboard's listener reads it as nobody's pin. */
    private boolean mDrawerKeyboardChanging;

    /** Whether the drawer is raising or lowering its search keyboard right now. */
    public boolean isChangingDrawerKeyboard() {
        return mDrawerKeyboardChanging;
    }

    private void showDrawerKeyboard(@NonNull TermuxInAppKeyboard keyboard) {
        mDrawerKeyboardChanging = true;
        try {
            keyboard.show(TermuxInAppKeyboard.ShowReason.DRAWER_SEARCH);
        } finally {
            mDrawerKeyboardChanging = false;
        }
    }

    /** The drawer closed: put back down what its search raised over the display, quietly. */
    public void lowerDrawerSearchKeyboard() {
        boolean raised = mDrawerRaisedKeyboard;
        mDrawerRaisedKeyboard = false;
        TermuxInAppKeyboard keyboard = mHost.inAppKeyboard();
        if (!com.termux.app.x11.DisplayKeyboardRoute.drawerCloseLowers(raised,
                mDrawerRaisedKeyboardClaimed, keyboard != null && keyboard.isVisible()))
            return;
        com.termux.app.x11.DisplayFrameContentPolicy frameContent = mHost.frameContent();
        if (mHost.isDisplayTouchpadFrame() && frameContent.isKeyboardContent()) {
            mHost.applyDisplayFrameDecision(frameContent.onTextFocus(false));
        } else if (keyboard != null) {
            mDrawerKeyboardChanging = true;
            try {
                keyboard.hide(TermuxInAppKeyboard.HideReason.DRAWER_SEARCH);
            } finally {
                mDrawerKeyboardChanging = false;
            }
        }
    }

    /**
     * Summons the system IME for the drawer's search, with <b>no focus change</b>.
     *
     * <p>The obvious call here would be {@code beginExternalTextInput()}, and it is exactly wrong:
     * it runs {@code requestAccessoryGeometrySync()}, and the accessory stack's geometry is frozen
     * for the life of the drawer transition. Thawing it mid-reveal relayouts the stack under an open
     * plane and the dock visibly jumps on close. Focus stays on the terminal view, which keeps
     * owning the input connection; the committed text reaches the drawer through
     * {@code handleAppDrawerCodePoint}.
     */
    public void requestAppDrawerSearchKeyboard() {
        TermuxInAppKeyboard keyboard = mHost.inAppKeyboard();
        // With the built-in keyboard selected the search raises it, on every place: the drawer
        // types through it and reveals it through the plane. Only the Android keyboard gets the
        // system ask below (over a running display that ask would not even be served).
        com.termux.app.x11.DisplayKeyboardRoute.DrawerSearch route = keyboard == null
            ? com.termux.app.x11.DisplayKeyboardRoute.DrawerSearch.SYSTEM_ASK
            : com.termux.app.x11.DisplayKeyboardRoute.drawerSearch(keyboard.isEnabled(),
                keyboard.isTurnedOff(), keyboard.yieldsToHardwareKeyboard());
        // A keyboard that stands aside for a physical one raises nothing; the keys type into the
        // search through the layer's own key route.
        if (route == com.termux.app.x11.DisplayKeyboardRoute.DrawerSearch.NONE) return;
        if (route != com.termux.app.x11.DisplayKeyboardRoute.DrawerSearch.SYSTEM_ASK) {
            boolean wasUp = keyboard.isVisible();
            if (route == com.termux.app.x11.DisplayKeyboardRoute.DrawerSearch.TURN_ON_AND_RAISE) {
                // Switched off with the keyboard key, and tapping the search asks for it back.
                // Nobody's pin either: held off from the visibility listener like the raise below.
                mDrawerKeyboardChanging = true;
                try {
                    keyboard.setTurnedOff(false);
                } finally {
                    mDrawerKeyboardChanging = false;
                }
            }
            // The drawer's raise is nobody's pin: it goes down again with the drawer
            // (lowerDrawerSearchKeyboard) unless the keyboard was up first or the user claims it.
            if (mHost.isDisplayTouchpadFrame()) {
                com.termux.app.x11.DisplayFrameContentPolicy frameContent = mHost.frameContent();
                if (frameContent.isKeyboardContent()) return;
                mHost.applyDisplayFrameDecision(frameContent.onTextFocus(true));
                mDrawerRaisedKeyboard = true;
                mDrawerRaisedKeyboardClaimed = false;
            } else if (!wasUp) {
                showDrawerKeyboard(keyboard);
                // Up before the drawer was pulled, it stays the Terminal's: the close leaves it.
                if (com.termux.app.x11.DisplayKeyboardRoute.drawerOwnsRaise(wasUp,
                        mAppDrawerController != null
                            && mAppDrawerController.keyboardWasUpAtPull())) {
                    mDrawerRaisedKeyboard = true;
                    mDrawerRaisedKeyboardClaimed = false;
                }
            }
            // Raised after the pull, the keyboard was not among the bands the drawer measured;
            // it measures them again so the reveal can bring it up through the plane.
            if (mAppDrawerController != null) mAppDrawerController.onBuiltInKeyboardRaised();
            return;
        }
        mHost.onSystemImeRequested();
        KeyboardUtils.showSoftKeyboard(mHost.activity(), mHost.terminalView());
    }

    // ================================================================== builders and state

    @Nullable private com.termux.app.terminal.TerminalCommandPaletteController mCommandPalette;
    @Nullable private com.termux.app.terminal.TerminalSheetController mTerminalSheet;
    @Nullable private com.termux.app.launcher.drawer.AppDrawerController mAppDrawerController;

    /** The command palette if it has been built; null otherwise (never builds one). */
    @Nullable
    public com.termux.app.terminal.TerminalCommandPaletteController commandPaletteIfBuilt() {
        return mCommandPalette;
    }

    /** The terminal sheet plane if it has been built; null otherwise (never builds one). */
    @Nullable
    public com.termux.app.terminal.TerminalSheetController terminalSheetIfBuilt() {
        return mTerminalSheet;
    }

    /** The app drawer if it has been built; null otherwise (never builds one). */
    @Nullable
    public com.termux.app.launcher.drawer.AppDrawerController appDrawerControllerIfBuilt() {
        return mAppDrawerController;
    }

    /**
     * The command palette overlay, created on first use. It lives in the activity rather than in
     * a dialog window so typing reaches it from the in-app keyboard without the system IME.
     */
    @NonNull
    public com.termux.app.terminal.TerminalCommandPaletteController getCommandPaletteController() {
        if (mCommandPalette == null) {
            mCommandPalette = new com.termux.app.terminal.TerminalCommandPaletteController(
                mHost.newCommandPaletteHost());
            mCommandPalette.setHomeHost(mHost.newPaletteHomeHost());
            // Installed from the start, so every door knows whether Terl's one palette is the one.
            mCommandPalette.setTerlHost(mHost.newPaletteTerlHost());
        }
        return mCommandPalette;
    }

    public boolean isCommandPaletteOpen() {
        return mCommandPalette != null && mCommandPalette.isOpen();
    }

    /**
     * The terminal sheet plane, created on first use. Like the palette it lives in the activity
     * rather than in a dialog window, so a prompt costs no focus change and no system IME, and it
     * binds its views lazily so a session that never opens a prompt never pays for them.
     */
    @NonNull
    public com.termux.app.terminal.TerminalSheetController getTerminalSheetController() {
        if (mTerminalSheet == null)
            mTerminalSheet = new com.termux.app.terminal.TerminalSheetController(
                mHost.newTerminalSheetHost());
        return mTerminalSheet;
    }

    /** Guarded on the field, not the lazy accessor: asking must not build a plane. */
    public boolean isTerminalSheetOpen() {
        return mTerminalSheet != null && mTerminalSheet.isOpen();
    }

    /**
     * The app drawer plane, created on first use. Like the palette it lives in the activity rather
     * than in a window of its own, and binds its views lazily, so an install that never pulls the
     * drawer down never pays for it.
     */
    @NonNull
    public com.termux.app.launcher.drawer.AppDrawerController getAppDrawerController() {
        if (mAppDrawerController == null) {
            mAppDrawerController = new com.termux.app.launcher.drawer.AppDrawerController(
                mHost.newAppDrawerHost());
            // Registered here rather than in setSuggestionBarView() so the accessor stays lazy: the
            // only thing that builds a controller is a drag, and a drag comes from the row itself,
            // which therefore already exists by the time this runs.
            mAppDrawerController.setDockChoreographyTarget(mHost.dockChoreographyTarget());
        }
        return mAppDrawerController;
    }

    /**
     * True while the app drawer plane owns the accessory stack's transforms — open, or mid open/
     * close drag. Every accessory-geometry seam gates on this: while the plane is engaged the stack
     * must not relayout, because that runs the flush-padding solver and a terminal resize (SIGWINCH)
     * per frame.
     */
    public boolean isAppDrawerEngaged() {
        return mAppDrawerController != null && mAppDrawerController.isEngaged();
    }

    /**
     * Closes the app drawer plane with no animation. Called from the lifecycle and HOME paths, where
     * a settling spring would otherwise be resumed against stale geometry.
     *
     * <p>Deliberately does not go through {@link #getAppDrawerController()}: a drawer that was never
     * opened has nothing to close, and building the controller here would defeat the lazy accessor.
     */
    public void closeAppDrawerImmediate(boolean homePress) {
        try {
            if (mAppDrawerController != null) mAppDrawerController.closeImmediate(homePress);
        } finally {
            mHost.flushPendingAccessoryGeometry();
        }
    }

    /** The drawer's plane for the Home exit, without building a drawer nobody opened. */
    @Nullable
    public android.view.View appDrawerExitView() {
        return mAppDrawerController == null ? null : mAppDrawerController.exitView();
    }

    /** True while the drawer plane is up — what the key-release swallow asks. */
    public boolean isAppDrawerOpen() {
        return mAppDrawerController != null && mAppDrawerController.isOpen();
    }

    /**
     * A Linux app opens inside the launcher, so nothing puts the drawer away the way starting an
     * Android app does — that one is closed by {@code onStop} on the way out. Tapping a Linux tile
     * never leaves the launcher, so the drawer would stay over the place the app just opened on.
     * Guarded on the open check rather than reached through the lazy accessor, so a launch from
     * launcherctl does not build a drawer nobody pulled down.
     */
    public void closeAppDrawerForLinuxLaunch() {
        if (isAppDrawerOpen()) mAppDrawerController.close(false);
    }

    /** The activity is destroyed: the palette and the sheet plane go with it, unanimated. */
    public void releasePaletteAndSheet() {
        if (mCommandPalette != null) {
            mCommandPalette.dismissImmediately();
            mCommandPalette = null;
        }
        if (mTerminalSheet != null) {
            mTerminalSheet.dismissImmediately();
            mTerminalSheet = null;
        }
    }

    // ================================================================== keys and interceptors

    /**
     * Routes in-app keyboard values to the palette while it is open. The palette owns the
     * interceptor slot on the keyboard's own handler, so nothing forks the key pipeline.
     *
     * <p>This is only one of three ways typing reaches a focusless overlay, and any new one must
     * wire all three or it will look dead on somebody's keyboard:
     *
     * <ul>
     *   <li>hardware and external keyboards, as key events through
     *       {@link #handleCommandPaletteKey};
     *   <li>the in-app keyboard, as resolved key values through this interceptor;
     *   <li>system IMEs, as committed text through {@link #handleCommandPaletteCodePoint} — those
     *       send no key events at all for ordinary characters.
     * </ul>
     */
    public void setCommandPaletteInterceptorActive(boolean active) {
        // The Search field is not a second search box under the open palette.
        mHost.setPromptFieldUnderPalette(active);
        if (mHost.inAppKeyboard() == null)
            return;
        mHost.applyInAppKeyboardTypingClaim(active, isTerminalSheetOpen(), isAppDrawerOpen());
    }

    /**
     * Routes in-app keyboard values to the terminal sheet plane while a sheet is up, the same slot
     * and the same three channels the palette documents above.
     *
     * <p>Releasing means "whoever owns the slot now", not "nobody": the drawer's search may be open
     * behind a sheet the drawer itself never closed.
     */
    public void setTerminalSheetInterceptorActive(boolean active) {
        if (mHost.inAppKeyboard() == null)
            return;
        mHost.applyInAppKeyboardTypingClaim(isCommandPaletteOpen(), active, isAppDrawerOpen());
    }

    /**
     * Routes in-app keyboard values to the app drawer's search while it is open.
     *
     * <p>Shares the single interceptor slot with the palette, which is safe in exactly one
     * direction: {@code TerminalCommandPaletteController.show()} closes the drawer before it
     * installs its own interceptor, and the drawer's close releases this one on the way. The drawer
     * cannot open over the palette — the dock's arbiter vetoes a drawer drag while it is up — so the
     * two are never both claiming.
     *
     * <p>Guarded on the field rather than the lazy accessor: deactivating a drawer that was never
     * opened must not build one.
     */
    public void setAppDrawerInterceptorActive(boolean active) {
        mHost.applyInAppKeyboardTypingClaim(isCommandPaletteOpen(), isTerminalSheetOpen(), active);
    }

    /** Hardware and external-keyboard strokes claimed by the open app drawer's search. */
    public boolean handleAppDrawerKey(int keyCode, @NonNull android.view.KeyEvent event) {
        if (mFolderRenameController.handleKeyDown(keyCode, event)) return true;
        return mAppDrawerController != null
            && mAppDrawerController.handleSearchKey(keyCode, event);
    }

    /**
     * Text committed by a system IME, claimed by the open app drawer's search. The drawer has no
     * focused text field by design, so this is the only route by which a third-party keyboard's
     * ordinary characters reach it rather than the shell behind the plane.
     */
    public boolean handleAppDrawerCodePoint(int codePoint, boolean ctrlDown) {
        if (mFolderRenameController.handleCodePoint(codePoint, ctrlDown)) return true;
        return mAppDrawerController != null
            && mAppDrawerController.handleSearchCodePoint(codePoint, ctrlDown);
    }

    /** Hardware and external-keyboard strokes claimed by the open palette. */
    public boolean handleCommandPaletteKey(int keyCode, @NonNull android.view.KeyEvent event) {
        return mCommandPalette != null && mCommandPalette.handleHardwareKey(keyCode, event);
    }

    /**
     * Text committed by a system IME, claimed by the open palette. Third-party keyboards commit
     * characters through the input connection instead of sending key events, so without this they
     * would type straight into the shell behind the overlay.
     */
    public boolean handleCommandPaletteCodePoint(int codePoint, boolean ctrlDown) {
        return mCommandPalette != null
            && mCommandPalette.handleSoftKeyboardCodePoint(codePoint, ctrlDown);
    }

    /** Hardware and external-keyboard strokes claimed by the open sheet plane. */
    public boolean handleTerminalSheetKey(int keyCode, @NonNull android.view.KeyEvent event) {
        return mTerminalSheet != null && mTerminalSheet.handleHardwareKey(keyCode, event);
    }

    /** The sheet plane's twin of {@link #handleCommandPaletteCodePoint}, for the same reason. */
    public boolean handleTerminalSheetCodePoint(int codePoint, boolean ctrlDown) {
        return mTerminalSheet != null
            && mTerminalSheet.handleSoftKeyboardCodePoint(codePoint, ctrlDown);
    }

    // ================================================================== the drawer's warm-up and edges

    private final Runnable mAppDrawerWarmRunnable = this::scheduleAppDrawerWarmupWhenIdle;
    /** One idle handler at a time: the drawer's warm-up is a once-per-process build. */
    @Nullable private android.os.MessageQueue.IdleHandler mAppDrawerWarmIdleHandler;

    /** What the activity posts, after the catalog's warm-up, to warm the drawer on a quiet thread. */
    @NonNull
    public Runnable appDrawerWarmRunnable() {
        return mAppDrawerWarmRunnable;
    }

    /**
     * The drawer's grid, built before the first pull instead of inside it.
     *
     * <p>Waits for a quiet main thread rather than taking the frame it lands on: the build is a
     * {@code RecyclerView} layout and sixteen binds, and a launcher that is still starting, or a
     * finger that is mid-scroll, has better uses for that frame. If the queue never goes idle the
     * warm-up never runs and the first pull pays what it has always paid.
     */
    private void scheduleAppDrawerWarmupWhenIdle() {
        if (mAppDrawerWarmIdleHandler != null || !canWarmAppDrawer()) return;
        mAppDrawerWarmIdleHandler = () -> {
            mAppDrawerWarmIdleHandler = null;
            if (canWarmAppDrawer()) getAppDrawerController().warmUp();
            return false;
        };
        android.os.Looper.myQueue().addIdleHandler(mAppDrawerWarmIdleHandler);
    }

    /**
     * The same states the drawer's own gesture arbiter is asked for, plus the preference: a drawer
     * that is switched off is never built, and one whose plane would be in the way of the surface
     * editor, the command palette or a drawer already engaged waits for the next start instead.
     */
    public boolean canWarmAppDrawer() {
        return mHost.isActivityVisible()
            && mHost.hasSuggestionBarView()
            && mHost.hasPreferences()
            && !mHost.surfaceEditor().isActive()
            && !isCommandPaletteOpen()
            && !isAppDrawerEngaged()
            && !isAppDrawerOpen();
    }

    /**
     * The drawer's host bleeds under the status bar and the cutout: a negative top margin of the
     * insets' own size (see the activity's insets listener). Its bottom is the screen's edge
     * already, with the band under the pill from {@link #bottomBandPx}.
     */
    public void applyAppDrawerEdgeBleed(@NonNull androidx.core.view.WindowInsetsCompat insetsCompat) {
        View host = mHost.activity().findViewById(R.id.app_drawer_host);
        if (host == null) return;
        android.view.ViewGroup.LayoutParams layoutParams = host.getLayoutParams();
        if (!(layoutParams instanceof android.view.ViewGroup.MarginLayoutParams)) return;
        androidx.core.graphics.Insets edges =
            insetsCompat.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
        int barTop = edges.top;
        android.view.ViewGroup.MarginLayoutParams margins = (android.view.ViewGroup.MarginLayoutParams) layoutParams;
        if (margins.topMargin == -barTop && margins.bottomMargin == 0) return;
        margins.topMargin = -barTop;
        margins.bottomMargin = 0;
        host.setLayoutParams(margins);
    }

    // ================================================================== the actions sheets

    /** The band under the pill the sheets layer reaches through ({@link #applyBottomBand}). */
    private int mBottomBandPx;

    /**
     * The one owner's band ({@link com.termux.app.place.BottomInsets#sheetsBandPx}): kept here,
     * handed to the actions sheets built or yet to be, and read by the drawer's host.
     */
    public void applyBottomBand(int bandPx) {
        mBottomBandPx = bandPx;
        if (mTerminalActionsSheet != null) mTerminalActionsSheet.setBottomBandPx(bandPx);
        if (mHomeActionsSheet != null) mHomeActionsSheet.setBottomBandPx(bandPx);
    }

    /** The band the sheets layer reaches through under the pill; 0 while the system keyboard is up. */
    public int bottomBandPx() {
        return mBottomBandPx;
    }

    @Nullable private com.termux.app.launcher.home.HomeActionsSheet mTerminalActionsSheet;
    @Nullable private com.termux.app.launcher.home.HomeActionsSheet mHomeActionsSheet;

    /** The terminal's actions sheet if it has been built; null otherwise. */
    @Nullable
    public com.termux.app.launcher.home.HomeActionsSheet terminalActionsSheetIfBuilt() {
        return mTerminalActionsSheet;
    }

    /** Home's actions sheet if it has been built; null otherwise. */
    @Nullable
    public com.termux.app.launcher.home.HomeActionsSheet homeActionsSheetIfBuilt() {
        return mHomeActionsSheet;
    }

    /**
     * @param anchor accepted for the callers that pass one; the sheet always rises from the bottom.
     */
    public boolean showTerminalActionSheet(@Nullable android.graphics.PointF anchor) {
        com.termux.terminal.TerminalSession currentSession = mHost.currentSession();
        if (currentSession == null) {
            return false;
        }
        if (mTerminalActionsSheet != null && mTerminalActionsSheet.isOpen()) {
            return true;
        }
        Activity activity = mHost.activity();
        android.view.ViewGroup content = com.termux.app.window.WindowLayers.host(activity, com.termux.app.window.WindowLayer.SHEETS);
        if (content == null) return false;
        if (mTerminalActionsSheet == null) {
            mTerminalActionsSheet = new com.termux.app.launcher.home.HomeActionsSheet(activity,
                new com.termux.app.launcher.home.HomeActionsSheet.Listener() {
                    @Override public void onHomeAction(
                            @NonNull com.termux.app.launcher.home.HomeActionsSheetPolicy.Item item) { }
                    @Override public void onSheetClosed() {
                        TerminalView terminalView = mHost.terminalView();
                        if (terminalView != null) terminalView.onContextMenuClosed(null);
                    }
                    @Override public void onRowArmed(
                            @NonNull com.termux.app.launcher.home.ActionSheetRow row) {
                        if (row.token instanceof com.termux.app.launcher.home.TerminalActionsSheet.Action
                            && ((com.termux.app.launcher.home.TerminalActionsSheet.Action) row.token)
                                .preparesWallpaper())
                            mHost.prepareWallpaperDoor();
                    }
                    @Override public void onSheetGone() {
                        mHost.releasePreparedWallpaper();
                    }
                });
            mTerminalActionsSheet.setBottomBandPx(mBottomBandPx);
            content.addView(mTerminalActionsSheet, new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        }
        // One door to the wallpaper, the Look and the Layout: the editor, at rest on the Terminal.
        // Style stands only when the companion is installed: a row that opens the Appearance
        // settings under the name of a plugin the device does not have is a broken promise.
        mTerminalActionsSheet.openRows(activity.getString(R.string.terminal_actions_title),
            com.termux.app.launcher.home.TerminalActionsSheet.rows(activity,
                mHost.shouldUseWallpaperPassthroughMode(), mHost.isTerminalStylingAvailable(),
                currentSession.getPid()),
            row -> mHost.handleTerminalAction(
                (com.termux.app.launcher.home.TerminalActionsSheet.Action) row.token));
        return true;
    }

    public void showHomeActionsSheet(float rawX, float rawY) {
        Activity activity = mHost.activity();
        android.view.ViewGroup content = com.termux.app.window.WindowLayers.host(activity, com.termux.app.window.WindowLayer.SHEETS);
        if (content == null) return;
        if (mHomeActionsSheet == null) {
            mHomeActionsSheet = new com.termux.app.launcher.home.HomeActionsSheet(activity,
                new com.termux.app.launcher.home.HomeActionsSheet.Listener() {
                    @Override public void onHomeAction(
                            @NonNull com.termux.app.launcher.home.HomeActionsSheetPolicy.Item item) {
                        mHost.runHomeAction(item);
                    }
                    @Override public void onActionArmed(
                            @NonNull com.termux.app.launcher.home.HomeActionsSheetPolicy.Item item) {
                        if (com.termux.app.launcher.home.HomeActionsSheetPolicy.preparesWallpaper(item))
                            mHost.prepareWallpaperDoor();
                    }
                    @Override public void onSheetGone() {
                        mHost.releasePreparedWallpaper();
                    }
                    @Override public void onLayoutLockChanged(boolean locked) {
                        com.termux.app.launcher.home.HomeSettings.setLayoutLocked(
                            activity, locked);
                        com.termux.app.launcher.widget.WidgetPaneController pane = mHost.widgetPaneController();
                        if (pane != null) pane.setLayoutLocked(locked);
                    }
                });
            mHomeActionsSheet.setBottomBandPx(mBottomBandPx);
            content.addView(mHomeActionsSheet, new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        }
        mHost.setHomeActionsAnchor(rawX, rawY);
        com.termux.app.launcher.widget.WidgetPaneController pane = mHost.widgetPaneController();
        boolean hasPages = pane != null;
        // Set as default home is for people using the launcher as Home and not yet holding it;
        // someone who chose Terminal in the welcome card is never asked.
        boolean defaultHome = mHost.isDefaultHomeApp()
            || mHost.useAs() == com.termux.app.wall.UseAs.TERMINAL;
        boolean pageEmpty = hasPages && pane.currentPageEmpty();
        int pageCount = hasPages ? pane.homePageCount() : 0;
        mHomeActionsSheet.open(locked -> com.termux.app.launcher.home.HomeActionsSheetPolicy.itemsFor(
                defaultHome, hasPages, pageEmpty, pageCount, locked),
            com.termux.app.launcher.home.HomeSettings.isLayoutLocked(activity));
    }

    // ================================================================== the Home palette

    /**
     * The Home palette with the keyboard, as one overlay: the swipe up's, and any other Home
     * gesture set to the palette (Settings › Home › Gestures).
     */
    public void openHomePalette(boolean keyboardWasUp) {
        com.termux.app.terminal.TerminalCommandPaletteController palette =
            getCommandPaletteController();
        if (palette.isOpen()) return;
        // Under Terl the control bar's palette, which raises (and lowers) its own keyboard.
        if (palette.opensBarInstead(com.termux.app.terminal.CommandPaletteContext.HOME)) {
            palette.openFromBar();
            return;
        }
        if (keyboardWasUp || !mHost.raiseInAppKeyboard()) {
            // Nothing raised (already up, or no in-app keyboard to raise): the palette alone.
            palette.showHomeOverlay(true);
            return;
        }
        // A keyboard raised just now is laid out by the next frame; the palette sprouts from its
        // space bar, so it opens once the keyboard stands where it will be.
        View decor = mHost.activity().getWindow().getDecorView();
        decor.post(() -> {
            if (mHost.isOnHome()) palette.showHomeOverlay(false);
            else if (mHost.inAppKeyboard() != null && mHost.inAppKeyboard().isVisible()
                && !mHost.isHomeKeyboardAlwaysOn()) {
                // The wall moved away before the palette could open: nothing to pair with.
                lowerHomePaletteKeyboard();
            }
        });
    }

    /** The app drawer, grown out of the pinned apps row wherever it lies, as the palette opens it. */
    public void openAppDrawerFromHome() {
        com.termux.app.place.PlaceLayout.Edge edge = mHost.appsEdge();
        getAppDrawerController().open(com.termux.app.launcher.drawer.AppDrawerPullGeometry.pullFor(edge),
            com.termux.app.launcher.drawer.AppDrawerPullGeometry.seedFor(edge));
    }

    /**
     * Whether the swipe up on a Home page opens the palette (Settings › Home › Gestures). The
     * wall's grabber asks before every frame, so the answer is kept and read again only after a
     * write to that row.
     */
    public boolean isHomePaletteGestureEnabled() {
        Boolean kept = mHomePaletteGesture;
        if (kept != null) return kept;
        if (mHomeGestureWatch == null) {
            mHomeGestureWatch = (store, key) -> {
                if (com.termux.app.launcher.home.HomeGestures.movedBy(key,
                        com.termux.app.launcher.home.HomeGestures.Gesture.SWIPE_UP)
                    || com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
                        .TERMUX_APP.KEY_TERL_DESKTOP.equals(key))
                    mHomePaletteGesture = null;
            };
            com.termux.app.launcher.home.HomeSettings.watch(mHost.activity(), mHomeGestureWatch);
        }
        boolean enabled = com.termux.app.launcher.home.HomeSettings.gestureAction(mHost.activity(),
                com.termux.app.launcher.home.HomeGestures.Gesture.SWIPE_UP)
            == com.termux.app.launcher.home.HomeGestures.Action.PALETTE;
        mHomePaletteGesture = enabled;
        return enabled;
    }

    /** {@link #isHomePaletteGestureEnabled}'s kept answer; null reads the row again. */
    @Nullable private Boolean mHomePaletteGesture;
    /** Clears that answer on a write to the row; held here because the store holds it weakly. */
    @Nullable private android.content.SharedPreferences.OnSharedPreferenceChangeListener
        mHomeGestureWatch;

    /** The keyboard the Home palette raised goes down with it. */
    public void lowerHomePaletteKeyboard() {
        TermuxInAppKeyboard keyboard = mHost.inAppKeyboard();
        if (keyboard == null || !keyboard.isVisible()) return;
        keyboard.hide(
            com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.HideReason.TOOL);
    }

    /** The palette's row set where it is opened: the Home set on a Home page. */
    @NonNull
    public com.termux.app.terminal.CommandPaletteContext paletteContextHere() {
        return mHost.isOnHome() ? com.termux.app.terminal.CommandPaletteContext.HOME
            : com.termux.app.terminal.CommandPaletteContext.TERMINAL;
    }

    // ------------------------------------------------------------------ Command palette tile
    //
    // The Command palette button (Dock card Options, pref dock_command_palette_button, one switch
    // for both halves): the apps row's trailing slot (PaletteTilePolicy), with any Dock design.
    // A tap opens the palette with the keyboard raised, as the Search field's does.

    @Nullable private android.content.SharedPreferences mPaletteTileStore;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener
        mPaletteTileKnob = (preferences, key) -> {
            if ((com.termux.app.surfaces.cards.DockCard.KEY_COMMAND_PALETTE_BUTTON.equals(key)
                || com.termux.app.surfaces.cards.DockCard.KEY_FLOAT_TERMINAL_BUTTON.equals(key)
                || com.termux.app.surfaces.cards.DockCard.KEY_COMMAND_PALETTE_COLUMN.equals(key)
                || com.termux.app.surfaces.cards.DockCard.KEY_FLOAT_TERMINAL_COLUMN.equals(key))
                // Qualified: a field initialiser's lambda may not name mHost before the constructor sets it.
                && SheetsController.this.mHost.hasSuggestionBarView()) {
                // The row takes or gives back the slot, and the dock is dressed again (beads).
                SheetsController.this.mHost.restyleDockSurface();
            }
        };

    public void syncPaletteTile(@NonNull com.termux.app.SuggestionBarView bar) {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences =
            mHost.preferences();
        android.content.SharedPreferences store =
            preferences == null ? null : preferences.getSharedPreferences();
        if (store != null && mPaletteTileStore != store) {
            if (mPaletteTileStore != null)
                com.termux.shared.settings.preferences.PreferenceDraft.unlisten(mPaletteTileStore, mPaletteTileKnob);
            com.termux.shared.settings.preferences.PreferenceDraft.listen(store, mPaletteTileKnob);
            mPaletteTileStore = store;
        }
        boolean on = store == null
            ? com.termux.app.surfaces.cards.DockCard.DEFAULT_COMMAND_PALETTE_BUTTON
            : com.termux.shared.settings.preferences.SharedPreferencesPreview.readsFor(store).getBoolean(com.termux.app.surfaces.cards.DockCard.KEY_COMMAND_PALETTE_BUTTON,
                com.termux.app.surfaces.cards.DockCard.DEFAULT_COMMAND_PALETTE_BUTTON);
        // Its column is one for every layout; absent, the row's last.
        int column = store == null ? com.termux.app.dock.PaletteTilePolicy.DEFAULT_COLUMN
            : com.termux.shared.settings.preferences.SharedPreferencesPreview.readsFor(store).getInt(com.termux.app.surfaces.cards.DockCard.KEY_COMMAND_PALETTE_COLUMN,
                com.termux.app.dock.PaletteTilePolicy.DEFAULT_COLUMN);
        bar.setPaletteTile(on, column,
            on ? () -> getCommandPaletteController().openFromField(null, true) : null);
        // New float terminal: the same float the Terminal entry's New float here opens.
        boolean floatOn = store != null && com.termux.shared.settings.preferences.SharedPreferencesPreview.readsFor(store).getBoolean(
            com.termux.app.surfaces.cards.DockCard.KEY_FLOAT_TERMINAL_BUTTON,
            com.termux.app.surfaces.cards.DockCard.DEFAULT_FLOAT_TERMINAL_BUTTON);
        int floatColumn = store == null ? com.termux.app.dock.PaletteTilePolicy.DEFAULT_COLUMN
            : com.termux.shared.settings.preferences.SharedPreferencesPreview.readsFor(store).getInt(com.termux.app.surfaces.cards.DockCard.KEY_FLOAT_TERMINAL_COLUMN,
                com.termux.app.dock.PaletteTilePolicy.DEFAULT_COLUMN);
        bar.setFloatTile(floatOn, floatColumn, floatOn ? mHost::openHomeFloatHere : null);
    }

    // ================================================================== glass and shape

    /** Wallpaper frost for the command palette glass; true when the live blur should rest. */
    public boolean applyCommandPaletteWallpaperFrost(@NonNull android.widget.ImageView frost) {
        return mHost.chromeFrost().applyCommandPalette(frost);
    }

    /** {@link #applyCommandPaletteWallpaperFrost(android.widget.ImageView)} at {@code blurDp} (Terl's). */
    public boolean applyCommandPaletteWallpaperFrost(@NonNull android.widget.ImageView frost, int blurDp) {
        return mHost.chromeFrost().applyCommandPalette(frost, blurDp);
    }

    /** Wallpaper frost for the sheet plane's glass; true when the live blur should rest. */
    public boolean applyTerminalSheetWallpaperFrost(@NonNull android.widget.ImageView frost) {
        return mHost.chromeFrost().applyTerminalSheet(frost);
    }

    /**
     * Global's Corners, as stored (dp; -1 follows the style): what the command palette's corners
     * follow. The sheets hold no corners of their own.
     */
    public int commandPaletteCornersDp() {
        return com.termux.app.chrome.SheetGlass.of(mHost.preferences()).cornersDp;
    }

    /**
     * Glass for a sheet card. Same builder, tint and rim as the dock and the rename chip, so the
     * plane reads as the same kit rather than as a Material dialog that lost its window.
     */
    @NonNull
    public android.graphics.drawable.Drawable buildTerminalSheetSurface() {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences =
            mHost.preferences();
        // Global's glass at the sheets' opacity floor (ADR 0031).
        com.termux.app.chrome.ElementGlass sheets = com.termux.app.chrome.SheetGlass.of(preferences);
        float barAlpha = preferences != null ? sheets.tintAlpha() : 0.5f;
        int grain = preferences != null ? sheets.grainPercent
            : com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_DOCK_GLASS_GRAIN;
        return mHost.chromeGlass().forElement(sheets).surface(barAlpha, 0f, 1f, false, grain,
            mHost.dpToPx(com.termux.app.terminal.TerminalSheetController.cornerRadiusDp()), !sheets.rimOff(),
            null, sheets.tintPercent);
    }
}
