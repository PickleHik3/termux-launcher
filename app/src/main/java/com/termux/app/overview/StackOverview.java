package com.termux.app.overview;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.chrome.OverlayRegistry;
import com.termux.app.launcher.popup.AnchoredMenu;
import com.termux.app.launcher.popup.AnchoredMenuTheme;
import com.termux.app.launcher.popup.AppMenuCard;
import com.termux.app.launcher.popup.MenuRowFactory;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.wall.PageCardMenuPolicy;
import com.termux.app.window.WindowLayer;
import com.termux.app.window.WindowLayers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Overview (#430), the launcher's only one: every door opens it here (the place badge, a hold on the
 * Dock's empty room, the Dock's button, leader+Tab, a pinch on Home), and it is the overlay that Back, a home
 * press and the lifecycle drops reach. It puts {@link StackOverviewView} on the sheets layer with
 * the chrome hidden under it ({@link LayersUnderOverview}); the pages layer (the tiling desktop and
 * the control bar) stays drawn under the sheet, which stands clear of the bar ({@link #keepBar}).
 * It reads the rows from the stack each time it opens or something moved, and carries out what a tap
 * or a drop asks through its {@link Host}.
 */
public final class StackOverview implements OverlayRegistry.Overlay {

    /** What Home page cards' menu asks, by the page's index from 0. */
    public interface PageMenu {
        /** Whether {@code place}'s card offers "Set as home": a Home page or Workspace 1 that is not home now. */
        boolean offersHome(@NonNull Place place);
        /** How many items and floats Home page {@code page} holds; 0 for an empty page. */
        int pageContents(int page);
        /** Makes {@code place} home: a Home page (set as home) or Workspace 1. */
        void setHome(@NonNull Place place);
        /** Asks for a new name for Home page {@code page}; {@code onChanged} runs once it changed. */
        void renamePage(int page, @NonNull Runnable onChanged);
        /** Removes Home page {@code page} from the wall; false when it stayed (the layout is locked). */
        boolean removePage(int page);
        /** Home page {@code page}'s own name; null for none. */
        @Nullable String pageName(int page);
        /** Whether Home's layout is locked against moving and removing its pages; says so on screen. */
        boolean refusesPageEdit();
        /** Home page {@code from} goes to stand at {@code to}; false when it stayed. */
        boolean movePage(int from, int to);
        /** An empty Home page goes after the last; false when none was added. */
        boolean addPage();
    }

    /** What a Workspace's row does with the Workspace whole: its menu, and where it is let go. */
    public interface WorkspaceMenu {
        /** Workspace {@code from} goes to number {@code to}; false when it stayed. */
        boolean moveWorkspace(int from, int to);
        /** Asks for a new name for the Workspace {@code uid} names; {@code onChanged} runs once it changed. */
        void renameWorkspace(long uid, @NonNull Runnable onChanged);
        /**
         * Closes every pane of Workspace {@code number}, asking nothing more; {@code closed} runs
         * after each that goes.
         */
        void closeWorkspace(int number, @NonNull Runnable closed);
    }

    /** Where the places stand, as Overview lays its lines ({@link com.termux.app.tiling.PlaceMap}), and the AI page. */
    public interface Places {
        /** Where Workspaces stand from Home. */
        @NonNull com.termux.app.tiling.StackAxis axis();
        /** The AI page, standing before Home's pages while it shows. */
        @NonNull com.termux.app.page.AiPageReach aiPage();
        /** Whether the wall would lay the AI page out here once it is on (Trmx, Home shown). */
        default boolean aiPageOffered() { return false; }
        /** Turns the AI page on or off (the setting "AI page"); the wall follows at once. */
        default void setAiPage(boolean on) {}
    }

    /** Below Home, no AI page. */
    public static final Places BELOW_NO_AI = new Places() {
        @NonNull @Override public com.termux.app.tiling.StackAxis axis() { return com.termux.app.tiling.StackAxis.BELOW; }
        @NonNull @Override public com.termux.app.page.AiPageReach aiPage() { return com.termux.app.page.AiPageReach.NONE; }
    };

    @NonNull private Places mPlaces = BELOW_NO_AI;

    /** Where the places stand and the AI page; read at each opening. */
    public void setPlaces(@NonNull Places places) {
        mPlaces = places;
    }

    /** The Saved row's shelf: the saved Workspaces and what their cards' menus do. */
    public interface SavedShelf {
        /** The saved Workspaces (#431), in order, delivered to {@code onRead} on the main thread. */
        void savedWorkspaces(@NonNull Consumer<List<SavedCard>> onRead);
        /** Opens saved Workspace {@code name}. */
        void openSaved(@NonNull String name);
        /** Asks for a new name for saved Workspace {@code name}; {@code onChanged} runs once it changed. */
        void renameSaved(@NonNull String name, @NonNull Runnable onChanged);
        /** Asks before deleting saved Workspace {@code name}; {@code onChanged} runs once it is gone. */
        void deleteSaved(@NonNull String name, @NonNull Runnable onChanged);
        /** Marks saved Workspace {@code name} to open, or not, at start; {@code onChanged} runs once it is set. */
        void setOpenAtStart(@NonNull String name, boolean on, @NonNull Runnable onChanged);
    }

    /** The tiling desktop and the launcher, as Overview reads and asks them. */
    public interface Host extends PageMenu, WorkspaceMenu, SavedShelf {
        /** A copy of the stack as it stands now. */
        @NonNull TilingStack stack();

        /** Pane {@code paneId}'s shell title now; null for none and for other kinds. */
        @Nullable String titleOf(long paneId);
        /** How a glass card comes and goes (the Look's); null with reduced motion, at once. */
        @Nullable default com.termux.app.chrome.GlassMotion motion() { return null; }
        /** Whether the wake lock is held ({@code termux-wake-lock}). */
        boolean wakeLockHeld();
        /** The pane that asked for the wake lock; {@link TilingStack#NO_PANE} when none that is open did. */
        long wakeLockPane();
        /**
         * Pane {@code paneId} moves to {@code place}, last in it; with {@code whole}, the whole
         * window holding it, its split and name kept. False when nothing moved.
         */
        boolean movePane(long paneId, @NonNull Place place, boolean whole);
        /** Pane {@code paneId} joins {@code targetId}'s tile as a tab; false when nothing changed. */
        boolean joinTab(long paneId, long targetId);
        /** Focuses pane {@code paneId}, going to its place. */
        boolean focusPane(long paneId);
        /**
         * Closes pane {@code paneId} where it stands (with {@code whole}, the window holding it),
         * asking first where a shell runs a program; {@code closed} runs after each pane that goes.
         */
        void closePane(long paneId, boolean whole, @NonNull Runnable closed);
        /** Goes to {@code place}. */
        boolean goTo(@NonNull Place place);
        /** The sheet's material and the inks. */
        @NonNull OverviewLook look();
        /** A Linux app's own icon by its app id; null for its kind's glyph. */
        @Nullable Drawable appIcon(@NonNull String appId);
        /** Overview closed with the keys still its own: they go to the terminal or display in front, if any. */
        void handKeysBack();
        /** Opens edit mode (#442), Overview having closed. */
        void openEditMode();
        /** The camera's keep-out where Android's cutout reaches {@code cutoutPx} in, by the cutout settings. */
        int cutoutClearPx(int cutoutPx);
    }

    @NonNull private final Activity mActivity;
    /** Null until {@link #attach}; never while Overview is up. */
    private Host mHost;
    @NonNull private final LayersUnderOverview mUnder = new LayersUnderOverview(away -> {
        if (this.mOnChromeAway != null) this.mOnChromeAway.accept(away);
    });
    @Nullable private java.util.function.Consumer<Boolean> mOnChromeAway;
    @Nullable private StackOverviewView mView;
    @Nullable private StackOverviewModel mModel;

    /** Overview is registered before the desktop is built: it opens nothing until {@link #attach}. */
    public StackOverview(@NonNull Activity activity) {
        mActivity = activity;
    }

    /** The desktop is there: Overview can open, over what {@code host} answers. */
    public void attach(@NonNull Host host) {
        mHost = host;
    }

    /** The pane pictures: a pane's still, or null for its schematic card. */
    @NonNull private java.util.function.LongFunction<android.graphics.Bitmap> mPictures = id -> null;

    /** Asks for fresh pictures of the panes on screen as Overview opens. */
    @NonNull private Runnable mTakeOnOpen = () -> {};

    /** Gives the cards their pane pictures, and the call that takes fresh ones as Overview opens. */
    public void setPictures(@NonNull java.util.function.LongFunction<android.graphics.Bitmap> pictures,
                            @NonNull Runnable takeOnOpen) {
        mPictures = pictures;
        mTakeOnOpen = takeOnOpen;
    }

    /**
     * Who is told when Overview has opened and when it has closed, whichever way: the keyboard's
     * typing claim is asked again then ({@link #keyInterceptor} owns it while it is up).
     */
    public void setOnClaimChanged(@Nullable Runnable onClaimChanged) {
        mOnClaimChanged = onClaimChanged;
    }

    @Nullable private Runnable mOnClaimChanged;

    /** Hears true as the chrome (the top bar, the status row) goes away under Overview, false as it comes back. */
    public void setOnChromeAway(@NonNull java.util.function.Consumer<Boolean> listener) {
        mOnChromeAway = listener;
    }

    /**
     * A key aimed at Overview while it is up (a hardware keyboard with another view holding the
     * focus; the sheet's own focus takes its keys itself). True when Overview spent it.
     */
    public boolean handleKey(int keyCode, @NonNull android.view.KeyEvent event) {
        StackOverviewView view = mView;
        return view != null && view.handleKey(keyCode, event.isShiftPressed(), event.isCtrlPressed(),
            event.isAltPressed(), event.isMetaPressed());
    }

    /**
     * The on-screen keyboard's keys while Overview is up, claimed through the typing claim: Esc,
     * Enter, the arrows and Tab act on Overview; any other value is spent, never typed into the
     * terminal behind the sheet.
     */
    @NonNull
    public com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler.KeyValueInterceptor keyInterceptor() {
        return mInterceptor;
    }

    @NonNull private final com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler.KeyValueInterceptor
        mInterceptor = (value, ctrl, alt, shift) -> {
            StackOverviewView view = mView;
            if (view == null) return false;
            int keyCode;
            switch (value.getKind()) {
                case Keyevent: keyCode = value.getKeyevent(); break;
                case Event:
                    keyCode = value.getEvent() == juloo.keyboard2.KeyValue.Event.ACTION
                        ? android.view.KeyEvent.KEYCODE_ENTER : android.view.KeyEvent.KEYCODE_UNKNOWN;
                    break;
                default: keyCode = android.view.KeyEvent.KEYCODE_UNKNOWN; break;
            }
            // A chord no binding took is spent here too: it must not reach the terminal.
            view.handleKey(keyCode, shift, ctrl, alt, false);
            return true;
        };

    /** The control bar the sheet stands clear of; null for none. */
    @Nullable private View mBar;
    @Nullable private BarRest mBarRest;

    /**
     * The bar as it stands at rest, from its layout: its bounds still hold the palette while the
     * palette closes, so Overview opened from the palette read them as a bar most of the screen
     * tall (and taller than wide, a rail) and showed an empty sheet.
     */
    public interface BarRest {
        /** Whether the bar is a rail on a side, not a row. */
        boolean rail();

        /** A row's top at rest in the window, px, above the rows it carries over itself (the folded tabs, the minimised pills). */
        int topInWindowPx();

        /** Beside a rail, the room its folded tabs' column takes past the rail's inner edge, px; 0 for a row. */
        default int besideRailPx() { return 0; }
    }

    /**
     * The sheet stands clear of {@code bar}: above it, or beside it when it is a rail (round 2, as
     * the prototype keeps the bar in sight below Overview), as {@code rest} says it stands.
     */
    public void keepBar(@NonNull View bar, @NonNull BarRest rest) {
        mBar = bar;
        mBarRest = rest;
    }

    /** The bar was laid out again (the keyboard went down, another form): the sheet follows its rest. */
    public void barMoved() {
        StackOverviewView view = mView;
        if (view != null) view.setBarRoom(barRoom(WindowLayers.host(mActivity, WindowLayer.SHEETS)));
    }

    /**
     * What the bar takes of {@code host}'s edges where it stands now (left, right and bottom, in
     * px): a row its height up from the bottom, a rail its width in from its side; none while it is
     * out of sight (full screen) or not laid out.
     */
    @NonNull
    private android.graphics.Rect barRoom(@Nullable View host) {
        android.graphics.Rect room = new android.graphics.Rect();
        View bar = mBar;
        if (bar == null || host == null || !bar.isShown() || bar.getWidth() <= 0 || bar.getHeight() <= 0
                || host.getWidth() <= 0) return room;
        int[] b = new int[2];
        int[] h = new int[2];
        bar.getLocationInWindow(b);
        host.getLocationInWindow(h);
        int left = b[0] - h[0];
        BarRest rest = mBarRest;
        int top = (rest != null ? rest.topInWindowPx() : b[1]) - h[1];
        if (rest != null ? rest.rail() : bar.getHeight() > bar.getWidth()) {
            // A rail: the side it stands on, and the folded tabs' column beside it.
            int beside = rest != null ? Math.max(0, rest.besideRailPx()) : 0;
            if (left + bar.getWidth() / 2 < host.getWidth() / 2) room.left = Math.max(0, left + bar.getWidth() + beside);
            else room.right = Math.max(0, host.getWidth() - left + beside);
        } else {
            room.bottom = Math.max(0, host.getHeight() - top);
        }
        return room;
    }

    @Override public boolean isOpen() {
        return mView != null;
    }

    /** The sheet last closed, which stands in the window until it has faded out. */
    @Nullable private java.lang.ref.WeakReference<StackOverviewView> mLeft;

    /** Whether its cards are on the screen: open, or closed and still fading out. */
    public boolean isOnScreen() {
        return mView != null || mLeft != null && mLeft.get() != null && mLeft.get().getParent() != null;
    }

    /** Where the card of pane {@code paneId}'s window stands, in window px; false while it is not in view. */
    public boolean cardInWindow(long paneId, @NonNull android.graphics.Rect out) {
        return mView != null && mView.cardInWindow(paneId, out);
    }

    /** Opens Overview, or closes it when it is up. */
    public void toggle() {
        if (isOpen()) close();
        else open();
    }

    @Override public boolean onBack() {
        if (!isOpen()) return false;
        close();
        return true;
    }

    @Override public void closeImmediately(@NonNull OverlayRegistry.CloseReason reason) {
        close();
    }

    /**
     * Overview's keys when another view holds the focus and the key chain reaches the overlays: it
     * spends them while it is up. Back is not handled here (the registry's Back route closes it,
     * and swallows the release).
     */
    @NonNull
    public OverlayRegistry.TypedOverlay keys() {
        return mKeys;
    }

    @NonNull private final OverlayRegistry.TypedOverlay mKeys = new OverlayRegistry.TypedOverlay() {
        @Override public boolean onBack() { return false; }
        @Override public boolean isOpen() { return StackOverview.this.isOpen(); }
        @Override public boolean onKeyDown(int keyCode, @NonNull android.view.KeyEvent event) {
            return handleKey(keyCode, event);
        }
        @Override public boolean onCodePoint(int codePoint, boolean ctrlDown) {
            // A system IME's text has no use here: spent, never typed behind the sheet.
            return StackOverview.this.isOpen();
        }
        @Override public boolean swallowsKeyUp() { return StackOverview.this.isOpen(); }
        @Override public void closeImmediately(@NonNull OverlayRegistry.CloseReason reason) { }
        @Override public void exitViews(@NonNull List<View> out) { }
    };

    /**
     * A finger went down where a tap opens Overview: the sheet is built and the panes on screen
     * photographed while it is still down, so its lift has only to show them. A press that opens
     * nothing lets both go.
     */
    public void prepareOpen() {
        if (mHost == null || mView != null || mReady != null) return;
        mTakeOnOpen.run();
        mHost.savedWorkspaces(this::savedRead);
        mReadying.start(() -> {
            if (mView != null) return;
            mReadyModel = read();
            mReadyKey = standing(mReadyModel);
            mReady = build(mReadyModel);
        });
        mHandler.removeCallbacks(mDropReady);
        mHandler.postDelayed(mDropReady, READY_MS);
    }

    /** How long a sheet made ready waits for its tap. */
    private static final long READY_MS = 2_000L;

    @NonNull private final android.os.Handler mHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    @NonNull private final com.termux.app.window.IdleSteps mReadying = new com.termux.app.window.IdleSteps();
    /** The sheet {@link #prepareOpen} built, the rows it shows and what they were read from. */
    @Nullable private StackOverviewView mReady;
    @Nullable private StackOverviewModel mReadyModel;
    @Nullable private String mReadyKey;
    @NonNull private final Runnable mDropReady = this::dropReady;

    private void dropReady() {
        mHandler.removeCallbacks(mDropReady);
        mReadying.cancel();
        mReady = null;
        mReadyModel = null;
        mReadyKey = null;
    }

    @NonNull
    private StackOverviewView build(@NonNull StackOverviewModel model) {
        StackOverviewView view = new StackOverviewView(mActivity, mHost.look(), mListener);
        view.setSaved(mSavedCards);
        view.apply(model);
        view.setPlaceGlyphs(placeGlyphs());
        return view;
    }

    /** What {@code model}'s rows say, to tell whether a sheet built from another still stands. */
    @NonNull
    private String standing(@NonNull StackOverviewModel model) {
        StringBuilder key = new StringBuilder(mHost.stack().toJson().toString());
        for (StackOverviewModel.Row row : model.rows()) {
            key.append('\n').append(row.name).append(row.front).append(row.waiting).append(row.display)
                .append(row.pageNames);
            for (StackOverviewModel.Card card : row.cards) {
                key.append('\t').append(card.paneId).append(card.kind).append(card.name).append(card.appId)
                    .append(card.front);
            }
        }
        return key.append(model.lines()).toString();
    }

    /** Opens Overview over the place in front; nothing when it is up, or before the desktop is there. */
    public void open() {
        if (mHost == null || mView != null) return;
        // Before the sheet covers them: the panes on screen are photographed as they stand.
        mTakeOnOpen.run();
        mModel = read();
        boolean stands = mReady != null && standing(mModel).equals(mReadyKey);
        if (stands) mModel = mReadyModel;
        StackOverviewView view = stands ? mReady : build(mModel);
        dropReady();
        // The sheet stands clear of the bar: above a row, beside a rail.
        view.setBarRoom(barRoom(WindowLayers.host(mActivity, WindowLayer.SHEETS)));
        view.setWakeLock(mHost.wakeLockHeld(), mHost.wakeLockPane());
        // A sheet: over the pages and the chrome, so the control bar and the
        // keyboard never draw over it.
        boolean added = WindowLayers.add(mActivity, WindowLayer.SHEETS, view,
            new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        if (!added) {
            mModel = null;
            return;
        }
        mView = view;
        com.termux.app.chrome.GlassMotion motion = sheetMotion();
        view.arrive(motion);
        // The pages stay drawn under the sheet, the panes and the bar among them, as the
        // prototype shows them; Overview writes no alpha there, so the desktop's own fade stays the
        // one writer of its alpha (ADR 0028). The chrome layer goes under it as before.
        View chrome = WindowLayers.host(mActivity, WindowLayer.CHROME);
        if (motion == null) mUnder.hide(chrome);
        else mUnder.fadeAway(chrome, motion.enterAlphaMs);
        view.requestFocus();
        readSaved();
        if (mOnClaimChanged != null) mOnClaimChanged.run();
    }

    /** How the sheet comes and goes at the chosen speed, the bar over it with it; null for no motion. */
    @Nullable
    private com.termux.app.chrome.GlassMotion sheetMotion() {
        com.termux.app.chrome.GlassMotion motion = mHost.motion();
        float speed = com.termux.app.AnimationSpeed.multiplier(mActivity);
        return motion == null || speed <= 0f ? null : motion.forSheet(speed);
    }

    /** The Saved row is read again from the files. */
    private void readSaved() {
        StackOverviewView view = mView;
        if (view == null) return;
        mHost.savedWorkspaces(this::savedRead);
    }

    /** The saved Workspaces as last read: the next sheet is built with them. */
    @NonNull private List<SavedCard> mSavedCards = new ArrayList<>();

    private void savedRead(@NonNull List<SavedCard> saved) {
        mSavedCards = saved;
        StackOverviewView view = mView != null ? mView : mReady;
        if (view != null) view.setSaved(saved);
        // Taken since the sheet was built.
        if (mView != null) mView.refreshPictures();
    }

    /** A held saved Workspace's menu: Rename, Delete and Open at start. */
    private void showSavedMenu(@NonNull SavedCard saved, @NonNull View anchor) {
        List<AppMenuCard.Item> rows = new ArrayList<>(3);
        rows.add(item(R.string.saved_workspace_rename, R.drawable.ic_rl_edit,
            () -> mHost.renameSaved(saved.name, this::readSaved)));
        rows.add(item(R.string.saved_workspace_delete, R.drawable.ic_rl_delete,
            () -> mHost.deleteSaved(saved.name, this::readSaved)));
        rows.add(item(R.string.saved_workspace_open_at_start,
            saved.openAtStart ? R.drawable.ic_rl_checkbox_checked : R.drawable.ic_rl_checkbox_empty,
            () -> mHost.setOpenAtStart(saved.name, !saved.openAtStart, this::readSaved)));
        showHoldMenu(anchor, saved.name, rows);
    }

    // ---- the hold menu -------------------------------------------------------------------------

    /** The hold menu showing now, and its card; null for none. */
    @Nullable private AnchoredMenu mMenu;
    @Nullable private AppMenuCard mMenuCard;

    /** The hold menu's card while one shows (for tests); null for none. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    AppMenuCard menuShown() {
        return mMenu != null ? mMenuCard : null;
    }

    /**
     * A hold's menu against {@code anchor}: the launcher's rounded menu card (as an app's hold
     * opens), {@code title} over {@code rows}, each with its glyph. A row closes the menu, then acts.
     */
    private void showHoldMenu(@NonNull View anchor, @NonNull String title, @NonNull List<AppMenuCard.Item> rows) {
        StackOverviewView view = mView;
        if (view == null || rows.isEmpty() || !anchor.isAttachedToWindow()) return;
        dismissMenu();
        int[] at = new int[2];
        anchor.getLocationOnScreen(at);
        Rect bounds = new Rect(at[0], at[1], at[0] + anchor.getWidth(), at[1] + anchor.getHeight());
        List<AppMenuCard.Item> items = new ArrayList<>(rows.size() + 1);
        items.add(AppMenuCard.Item.header(title));
        items.addAll(rows);
        AnchoredMenuTheme theme = menuTheme();
        AnchoredMenu shown = new AnchoredMenu(view, theme);
        AppMenuCard card = AppMenuCard.build(mActivity, new MenuRowFactory(mActivity, theme),
            Collections.singletonList(items), true);
        // Below what was held: above, it covered the header's glyphs and Edit.
        card.opensBelow = true;
        mMenu = shown;
        mMenuCard = card;
        shown.showAppMenu(card, bounds, () -> {
            if (mMenu == shown) mMenu = null;
        }, title);
    }

    /** A hold menu row: the menu goes first, then {@code action} runs. */
    @NonNull
    private AppMenuCard.Item item(int label, int glyph, @NonNull Runnable action) {
        return new AppMenuCard.Item(mActivity.getString(label), glyph, () -> {
            dismissMenu();
            action.run();
        });
    }

    private void dismissMenu() {
        AnchoredMenu shown = mMenu;
        mMenu = null;
        mMenuCard = null;
        if (shown != null) shown.dismiss();
    }

    /** The menu card's inks: the sheets' surface, opaque, as the launcher's other hold menus. */
    @NonNull
    private AnchoredMenuTheme menuTheme() {
        final int ink = com.termux.app.material.M3.onSurface(mActivity);
        return new AnchoredMenuTheme() {
            @Override public int opacityPercent() { return 100; }
            @Override public boolean blurEnabled() { return false; }
            @Override public int blurRadiusDp() { return 0; }
        };
    }

    /** The rows Home page {@code page} has ({@link PageCardMenuPolicy}). */
    @NonNull
    private List<PageCardMenuPolicy.Action> pageActions(int page) {
        return PageCardMenuPolicy.actions(!mHost.offersHome(Place.home(page)), mHomePages);
    }

    /** A held Home page's menu: Set as home, Rename and Remove, as its rule offers them. */
    private void showPageMenu(int page, @NonNull View anchor) {
        List<AppMenuCard.Item> rows = new ArrayList<>(3);
        for (PageCardMenuPolicy.Action action : pageActions(page)) {
            rows.add(item(StackOverviewView.pageActionLabel(action), pageActionGlyph(action),
                () -> carryOutPageAction(page, action)));
        }
        showHoldMenu(anchor, pageLabel(page), rows);
    }

    /** A page menu row's glyph. */
    static int pageActionGlyph(@NonNull PageCardMenuPolicy.Action action) {
        switch (action) {
            case SET_HOME: return R.drawable.ic_rl_home;
            case RENAME: return R.drawable.ic_rl_edit;
            default: return R.drawable.ic_rl_delete;
        }
    }

    /** Carries out menu row {@code action} on Home page {@code page}, then reads the rows again. */
    private void carryOutPageAction(int page, @NonNull PageCardMenuPolicy.Action action) {
        if (!pageActions(page).contains(action)) return;
        switch (action) {
            case SET_HOME:
                setHome(Place.home(page));
                break;
            case RENAME:
                mHost.renamePage(page, this::rebuild);
                break;
            case REMOVE:
                removePage(page);
                break;
            default:
                break;
        }
    }

    /** Makes {@code place} home, then reads the rows again (the cards that offer it change). */
    private void setHome(@NonNull Place place) {
        if (!mHost.offersHome(place)) return;
        mHost.setHome(place);
        rebuild();
    }

    /** Who adds and takes away the Display place (the tiling desktop); null: its row has no menu. */
    public void setDisplayPlaceEdit(@Nullable com.termux.app.tiling.DisplayPlaceEdit display) {
        mDisplay = display;
    }

    @Nullable private com.termux.app.tiling.DisplayPlaceEdit mDisplay;

    /** The Display place's menu: Remove. Nothing closes as it goes, so nothing is asked. */
    private void showDisplayMenu(@NonNull View anchor) {
        if (mDisplay == null) return;
        showHoldMenu(anchor, mActivity.getString(R.string.display_place_name), Collections.singletonList(
            item(R.string.page_overview_menu_remove, R.drawable.ic_rl_delete, this::removeDisplayPlace)));
    }

    private void removeDisplayPlace() {
        com.termux.app.tiling.DisplayPlaceEdit display = mDisplay;
        if (display == null || !display.removeDisplayPlace()) return;
        rebuild();
    }

    /** A held Workspace row's menu: Set as home where it is offered, Rename and Close; the Display's: Remove. */
    private void showWorkspaceMenu(@NonNull Place place, @NonNull View anchor) {
        Place now = placeNow(place);
        if (now == null) {
            rebuild();
            return;
        }
        if (!now.isHome() && mHost.stack().isDisplayPlace(now.workspaceNumber())) {
            showDisplayMenu(anchor);
            return;
        }
        // The rows may be read again, and numbered anew, under the open menu: it keeps the Workspace itself.
        long uid = uidNow(place);
        List<AppMenuCard.Item> rows = new ArrayList<>(3);
        if (mHost.offersHome(now)) {
            rows.add(item(R.string.page_overview_menu_set_home, R.drawable.ic_rl_home, () -> {
                int number = mHost.stack().numberOfUid(uid);
                if (number > 0) setHome(Place.workspace(number));
            }));
        }
        rows.add(item(R.string.page_overview_menu_rename, R.drawable.ic_rl_edit, () -> renameWorkspace(uid)));
        rows.add(item(R.string.overview_stack_close, R.drawable.ic_rl_close, () -> closeWorkspace(uid)));
        showHoldMenu(anchor, workspaceLabel(mModel, place), rows);
    }

    /**
     * The number the Workspace shown as {@code place} has now: one above it may have closed since
     * the rows were read. 0 when it has gone.
     */
    private int numberNow(@NonNull Place place) {
        StackOverviewModel shown = mModel;
        if (shown == null || place.isHome()) return 0;
        StackOverviewModel now = read();
        int row = shown.rowIn(now, shown.rowAt(place));
        return row < 0 ? 0 : now.rows().get(row).place.workspaceNumber();
    }

    /** Where the place shown as {@code place} stands now; null when it has gone. Home's pages stay put. */
    @Nullable
    private Place placeNow(@NonNull Place place) {
        if (place.isHome()) return place;
        int number = numberNow(place);
        return number > 0 ? Place.workspace(number) : null;
    }

    /** The {@code uid} of the Workspace shown as {@code place}; 0 when it has gone. */
    private long uidNow(@NonNull Place place) {
        com.termux.app.tiling.TilingWorkspace workspace = mHost.stack().workspace(numberNow(place));
        return workspace == null ? 0L : workspace.uid();
    }

    private void renameWorkspace(long uid) {
        if (mHost.stack().numberOfUid(uid) == 0) rebuild();
        else mHost.renameWorkspace(uid, this::rebuild);
    }

    /** Asks once for the whole Workspace, then closes it whatever runs there: the question says so. */
    private void closeWorkspace(long uid) {
        int asked = mHost.stack().numberOfUid(uid);
        if (asked == 0) {
            rebuild();
            return;
        }
        if (mActivity.isFinishing()) return;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(mActivity)
            .setTitle(mActivity.getString(R.string.overview_stack_close_workspace,
                workspaceLabel(read(), Place.workspace(asked))))
            .setMessage(R.string.overview_stack_close_workspace_message)
            .setPositiveButton(R.string.overview_stack_close, (d, which) -> {
                // The Workspace the question named, wherever it stands as it is answered.
                int number = mHost.stack().numberOfUid(uid);
                if (number > 0) mHost.closeWorkspace(number, this::rebuildWhenFree);
                rebuild();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Reads the rows again, or once no card is under a finger: something closed in its own time. */
    private void rebuildWhenFree() {
        StackOverviewView view = mView;
        if (view != null) view.whenFree(this::rebuild);
    }

    /** Home page {@code from} was let go to stand at {@code to}. */
    private void movePage(int from, int to) {
        // Only among the pages shown: one that came or went meanwhile is read again instead.
        if (mHomePages == mHost.stack().homePageCount() && !mHost.refusesPageEdit()) mHost.movePage(from, to);
        rebuild();
    }

    /** The card after Home's last page: one more, in sight as it comes. */
    private void addPage() {
        if (mHost.refusesPageEdit() || !mHost.addPage()) return;
        rebuild();
        if (mView != null) mView.showAddPage();
    }

    /** Workspace {@code from} was let go where Workspace {@code to} stands, both as the rows show them. */
    private void moveWorkspace(int from, int to) {
        int now = numberNow(Place.workspace(from));
        int there = numberNow(Place.workspace(to));
        if (now > 0 && there > 0) mHost.moveWorkspace(now, there);
        rebuild();
    }

    /** A Workspace row's name as its row in {@code shown} reads it. */
    @NonNull
    private String workspaceLabel(@Nullable StackOverviewModel shown, @NonNull Place place) {
        if (shown != null) {
            for (StackOverviewModel.Row row : shown.rows()) {
                if (row.place.equals(place)) return StackOverviewView.rowLabel(mActivity, row);
            }
        }
        return mActivity.getString(R.string.overview_stack_workspace, place.workspaceNumber());
    }

    // ---- the AI page and the Display place: placed from the header, hidden by a hold ----------

    /** The AI page's hold menu: Hide, which turns it off; its glyph goes back to the header. */
    private void showAiPageMenu(@NonNull View anchor) {
        showHoldMenu(anchor, mActivity.getString(R.string.switcher_ai_page), Collections.singletonList(
            item(R.string.overview_ai_page_hide, R.drawable.ic_rl_eye_off, this::hideAiPage)));
    }

    private void hideAiPage() {
        if (mView == null) return;
        mPlaces.setAiPage(false);
        rebuild();
    }

    /**
     * A header glyph placed: the AI page turned on (it stands left of Home 1), or the Display place
     * added at {@code number} ({@link PlaceGlyphs#DISPLAY_AT_END} for after the last Workspace).
     */
    private void place(@NonNull PlaceGlyphs.Kind kind, int number) {
        if (mView == null) return;
        if (kind == PlaceGlyphs.Kind.AI_PAGE) {
            if (!mPlaces.aiPageOffered() || mPlaces.aiPage().shows()) return;
            mPlaces.setAiPage(true);
        } else {
            com.termux.app.tiling.DisplayPlaceEdit display = mDisplay;
            if (display == null) return;
            // A number past the last Workspace (the tap's) lands just before the waiting one.
            if (display.addDisplayPlace(number) == 0) return;
        }
        rebuild();
    }

    /** The glyphs the header shows now, by what is placed. */
    @NonNull
    private List<PlaceGlyphs.Kind> placeGlyphs() {
        return PlaceGlyphs.shown(mPlaces.aiPageOffered(), mPlaces.aiPage().shows(), mDisplay != null,
            mHost.stack().displayPlaceNumber() != 0);
    }

    /** Home page {@code page}'s name as its card reads: its own, else "Page N". */
    @NonNull
    private String pageLabel(int page) {
        StackOverviewModel shown = mModel;
        if (shown != null) {
            for (StackOverviewModel.Row row : shown.rows()) {
                if (row.isHome() && page < row.pageNames.size() && row.pageNames.get(page) != null) {
                    return row.pageNames.get(page);
                }
            }
        }
        return mActivity.getString(R.string.overview_stack_home_page, page + 1);
    }

    /** A page that holds something is only removed once the user confirms; an empty one goes at once. */
    private void removePage(int page) {
        if (mHost.refusesPageEdit()) return;
        if (mHost.pageContents(page) <= 0) {
            if (mHost.removePage(page)) rebuild();
            return;
        }
        if (mActivity.isFinishing()) return;
        // The confirm acts only on the page it named: Overview still up and, read live, the same
        // page at that place (same name, same count of Home pages); else nothing goes.
        String name = mHost.pageName(page);
        int homes = mHost.stack().homePageCount();
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(mActivity)
            .setTitle(mActivity.getString(R.string.overview_stack_remove_page, pageLabel(page)))
            .setMessage(R.string.overview_stack_remove_page_message)
            .setPositiveButton(R.string.page_overview_menu_remove, (d, which) -> {
                if (mModel == null || homes != mHost.stack().homePageCount()
                        || !java.util.Objects.equals(name, mHost.pageName(page))) return;
                if (mHost.removePage(page)) rebuild();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /** Removes the screen and shows the layers under it again. */
    /**
     * Who is told when a finger has rested on a row for {@link #LANDING_REST_MS}: that place is
     * made ready ahead of the go (live pane residency); told null when the sheet closes. Null
     * for none.
     */
    public void setLandingListener(@Nullable java.util.function.Consumer<Place> listener) {
        mLandingListener = listener;
    }

    @Nullable private java.util.function.Consumer<Place> mLandingListener;
    @NonNull private final com.termux.app.tiling.LandingRest mLanding = new com.termux.app.tiling.LandingRest(
        place -> {
            java.util.function.Consumer<Place> listener = mLandingListener;
            if (listener != null && (place == null || mView != null)) listener.accept(place);
        });

    public void close() {
        StackOverviewView view = mView;
        if (view == null) return;
        mView = null;
        dismissMenu();
        mLanding.closed();
        mModel = null;
        view.release();
        com.termux.app.chrome.GlassMotion motion = sheetMotion();
        boolean heldKeys = view.hasFocus();
        // Not held once it is gone: its cards have the pictures of every pane.
        mLeft = new java.lang.ref.WeakReference<>(view);
        if (view.leave(motion)) mUnder.fadeBack(motion.exitAlphaMs);
        else mUnder.restore();
        // Left with nobody, the next typed key goes to whatever view Android finds first.
        if (heldKeys) mHost.handKeysBack();
        if (mOnClaimChanged != null) mOnClaimChanged.run();
    }

    /** The view the Home exit fades with the others; none when closed. */
    @Override public void exitViews(@NonNull List<View> out) {
        if (mView != null) out.add(mView);
    }

    /** The Home exit started: the fade reveals the place the press lands on, not the bare ground. */
    @Override public void exitStarted(long durationMs) {
        mUnder.restore();
    }

    /** How many Home pages the last read found. */
    private int mHomePages;

    /** The wake lock was taken, released or asked for by another pane: the rows stand as they are. */
    public void onWakeLockChanged() {
        StackOverviewView view = mView;
        if (view != null) view.setWakeLock(mHost.wakeLockHeld(), mHost.wakeLockPane());
    }

    /** The rows are read again from the stack, after something moved. */
    private void rebuild() {
        StackOverviewView view = mView;
        if (view == null) return;
        mModel = read();
        view.apply(mModel);
        view.setPlaceGlyphs(placeGlyphs());
        view.setWakeLock(mHost.wakeLockHeld(), mHost.wakeLockPane());
    }

    @NonNull
    private StackOverviewModel read() {
        StackOverviewModel model = StackOverviewModel.of(mHost.stack(), mHost::titleOf, mHost::pageName,
            mPlaces.axis(), mPlaces.aiPage().shows(), mPlaces.aiPage().inFront());
        // The Home page count the menu's rule reads, taken once per read.
        mHomePages = 0;
        for (StackOverviewModel.Row row : model.rows()) if (row.isHome()) mHomePages = row.homePages;
        return model;
    }

    @NonNull private final StackOverviewView.Listener mListener = new StackOverviewView.Listener() {
        @Override public void onPlaceTouched(@Nullable Place place) {
            mLanding.over(place);
        }

        @Override public void onCard(long paneId) {
            // Closed first, so the layers are back when the desktop moves to the pane.
            close();
            mHost.focusPane(paneId);
        }

        @Override public void onPlace(@NonNull Place place) {
            // Found again before the close forgets the rows.
            Place now = placeNow(place);
            if (now == null) {
                rebuild();
                return;
            }
            close();
            mHost.goTo(now);
        }

        @Override public void onAiPage() {
            close();
            mPlaces.aiPage().show();
        }

        @Override public void onAiPageHeld(@NonNull View card) {
            showAiPageMenu(card);
        }

        @Override public void onHideAiPage() {
            hideAiPage();
        }

        @Override public void onPlaceGlyph(@NonNull PlaceGlyphs.Kind kind, int number) {
            place(kind, number);
        }

        @Override public void onDismiss() {
            close();
        }

        @Override public void onEdit() {
            close();
            mHost.openEditMode();
        }

        @Override public void onSaved(@NonNull SavedCard saved) {
            close();
            mHost.openSaved(saved.name);
        }

        @Override public void onSavedHeld(@NonNull SavedCard saved, @NonNull View card) {
            showSavedMenu(saved, card);
        }

        @Override public void onPageHeld(int page, @NonNull View card) {
            showPageMenu(page, card);
        }

        @NonNull @Override public List<PageCardMenuPolicy.Action> pageActions(int page) {
            return StackOverview.this.pageActions(page);
        }

        @Override public boolean offersHome(@NonNull Place place) {
            return mHost.offersHome(place);
        }

        @Override public void onWorkspaceHeld(@NonNull Place place, @NonNull View row) {
            showWorkspaceMenu(place, row);
        }

        @Override public void onSetHome(@NonNull Place place) {
            Place now = placeNow(place);
            if (now == null) rebuild();
            else setHome(now);
        }

        @Override public void onRemoveDisplayPlace() {
            removeDisplayPlace();
        }

        @Override public void onPageAction(int page, @NonNull PageCardMenuPolicy.Action action) {
            carryOutPageAction(page, action);
        }

        @Override public void onRenameWorkspace(@NonNull Place place) {
            renameWorkspace(uidNow(place));
        }

        @Override public void onCloseWorkspace(@NonNull Place place) {
            closeWorkspace(uidNow(place));
        }

        @Override public boolean onPlaceLifted(boolean homePage) {
            dismissMenu();
            return !homePage || !mHost.refusesPageEdit();
        }

        @Override public void onAddPage() {
            addPage();
        }

        @Override public void onMovePage(int from, int to) {
            movePage(from, to);
        }

        @Override public void onMoveWorkspace(int from, int to) {
            moveWorkspace(from, to);
        }

        @Override public void onDrop(long paneId, int row, long onCard) {
            StackOverviewModel shown = mModel;
            if (shown == null) return;
            // The stack may have changed under Overview (a shell exited, a Workspace above went):
            // the row is found again by what it holds, and the drop judged on the stack as it is.
            StackOverviewModel now = read();
            OverviewDropPolicy.StackDrop drop =
                OverviewDropPolicy.stackDrop(now, paneId, shown.rowIn(now, row), onCard);
            if (drop.type == OverviewDropPolicy.StackDrop.Type.MOVE && drop.place != null) {
                mHost.movePane(drop.paneId, drop.place, false);
            } else if (drop.type == OverviewDropPolicy.StackDrop.Type.TAB) {
                mHost.joinTab(drop.paneId, drop.targetId);
            }
            // Read again either way: what Overview shows may be stale even when nothing moved.
            rebuild();
        }

        @Override public void onTrash(long paneId, boolean whole) {
            // Read again once it is gone: a shell running a program goes only once the user agrees,
            // a Linux app when it closes, perhaps under another card held by then.
            mHost.closePane(paneId, whole, StackOverview.this::rebuildWhenFree);
            rebuild();
        }

        @Override public void onDropWindow(long pane, int row) {
            StackOverviewModel shown = mModel;
            if (shown == null) return;
            StackOverviewModel now = read();
            OverviewDropPolicy.StackDrop drop = OverviewDropPolicy.windowDrop(now, pane, shown.rowIn(now, row));
            if (drop.type == OverviewDropPolicy.StackDrop.Type.MOVE && drop.place != null) {
                mHost.movePane(drop.paneId, drop.place, true);
            }
            rebuild();
        }

        @NonNull @Override
        public OverviewDropPolicy.StackDrop judgeWindow(long pane, int row) {
            StackOverviewModel model = mModel;
            return model == null ? OverviewDropPolicy.StackDrop.NOTHING
                : OverviewDropPolicy.windowDrop(model, pane, row);
        }

        @NonNull @Override
        public OverviewDropPolicy.StackDrop judge(long paneId, int row, long onCard) {
            StackOverviewModel model = mModel;
            return model == null ? OverviewDropPolicy.StackDrop.NOTHING
                : OverviewDropPolicy.stackDrop(model, paneId, row, onCard);
        }

        @Nullable @Override public Drawable appIcon(@NonNull String appId) {
            return mHost.appIcon(appId);
        }

        @Nullable @Override public android.graphics.Bitmap picture(long paneId) {
            return mPictures.apply(paneId);
        }

        @Override public int cutoutClearPx(int cutoutPx) {
            return mHost.cutoutClearPx(cutoutPx);
        }
    };
}
