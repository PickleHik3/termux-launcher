package com.termux.app.launcher.widget;

import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetProviderInfo;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.DragEvent;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.termux.app.haptics.Haptics;
import com.termux.app.launcher.home.HomeLayoutLock;
import com.termux.app.launcher.pin.HomePinPolicy;
import com.termux.app.launcher.pin.HomePinTarget;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetConfigSheet;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetHost;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetKind;
import com.termux.app.launcher.widget.builtin.WidgetOwnGlass;
import com.termux.app.look.TrmxProperty;
import com.termux.app.launcher.items.Container;
import com.termux.app.launcher.items.ItemCommand;
import com.termux.app.launcher.items.ItemRules;
import com.termux.app.launcher.items.ItemTarget;
import com.termux.app.launcher.items.ItemTargets;
import com.termux.app.journal.EditJournal;
import com.termux.app.journal.StepStack;
import com.termux.app.launcher.items.ItemUndo;
import com.termux.app.launcher.items.ItemUndoNotices;
import com.termux.app.launcher.items.ItemWriter;
import com.termux.app.launcher.items.Payload;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetServices;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetSpan;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetStyle;

/** Production coordinator from the real picker through placement into the A-1 transaction. */
public final class WidgetPaneController implements LauncherWidgetHostController.Listener {
    /** Listens for a tap on Home's empty grid space (edit mode's wallpaper card); null stops. */
    public void setEmptyTap(@Nullable Runnable tap) {
        pane.grid().setEmptyTap(tap);
    }

    public interface Host {
        boolean reducedMotion();
        /** The Add widget card has closed and is hidden; its frame stays in the sheets layer. */
        default void onPickerGone() { }
        /**
         * Whether a point on screen is over the dock: an app dragged in from the drawer and let go
         * there is not put on the page under it.
         */
        default boolean isOverDock(float rawX, float rawY) { return false; }
        /**
         * Whether the dock takes an item sent there by an accessibility action now; false hides
         * the action (Trmx's deck can be one row, a rail or hidden).
         */
        default boolean dockTakesItems() { return true; }
        /** What this edit mode visit did to Home's pages, with their own Undo; null for nothing. */
        @Nullable default com.termux.app.overview.PagesJournal visitPages() { return null; }
        /** True while the surface holding the widget grid is on screen. */
        boolean isWidgetSurfaceShowing();
        /**
         * An add-widget flow is about to leave for another app's activity. Remember whatever the
         * surface needs to come back to; the controller does not know what that is.
         */
        void captureWidgetSurfaceOrigin();
        /** That flow has returned and the surface had gone away: bring it back. */
        void restoreWidgetSurfaceOrigin();
        /** A provider text editor took focus; give it the system IME. */
        default void onWidgetEditorFocused(@NonNull View editor) { }
        /** The editor lost focus; restore the terminal's IME arrangement. */
        default void onWidgetEditorClosed() { }
        /** The page on screen was drawn again: its number or its widgets may have changed. */
        default void onWidgetPageRendered() { }
        /**
         * The user's own swipe turned Home to another page: told before that page is drawn, so
         * the wall stands on its cell by the time anything reads it. The only turn the pane makes
         * on its own; every other page change comes from the wall.
         */
        default void onHomePageTurnedByUser() { }
        /**
         * The widget edit chrome came up or went away. The page's own border tab follows it: a
         * render that drops the chrome ends the session as surely as Back does, so this is told
         * from one place rather than from each way in and out.
         */
        default void onWidgetEditSessionChanged(boolean editing) { }

        /**
         * Opens one edit mode on thing {@code thingId} (null: nothing selected) when it is offered
         * (the Trmx desktop); false leaves the widget's own editing to go on as before.
         */
        default boolean openEditModeOn(@Nullable String thingId) { return false; }

        /** Brings Home in front: the Add sheet selected a widget while a Workspace was. */
        default void showHome() { }

        /** Edit mode's rows, for a widget's card. */
        @NonNull default com.termux.app.chrome.wallpaper.CardRows cardRows() {
            throw new IllegalStateException("a host whose widgets have cards hands their rows");
        }
        /** The face of every built-in widget numeral. */
        @NonNull default BuiltinWidgetStyle.Numerals builtinWidgetNumerals() {
            return BuiltinWidgetStyle.Numerals.SANS;
        }
        /**
         * A long press on the page's free area: the host puts up Home's long-press sheet, whose
         * rows act on the page on screen. The raw point is where the finger rested.
         */
        default void onHomeLongPressed(float rawX, float rawY) { }
        /**
         * The palette gesture on the page's free area let go: up opens the palette with the
         * keyboard, down puts them away (spec §5.1).
         */
        default void onHomePaletteSwipe(boolean up) { }
        /** A press on the free area with swipe up set to the drawer: ready its content. */
        default void onHomeDrawerPressed() { }
        /**
         * Swipe up on the free area, set to the drawer, took off at {@code claimRawY}: true when
         * the drag took it.
         */
        default boolean onHomeDrawerDragBegin(float claimRawY) { return false; }
        default void onHomeDrawerDrag(float rawY) { }
        /** The drawer's drag was let go; velocity is positive downward. */
        default void onHomeDrawerDragEnd(float velocityYPxPerSec) { }
        default void onHomeDrawerDragCancel() { }
        /** A swipe down on the free area took off: true when the shade follows it live. */
        default boolean onHomePullDownBegin(float rawX, float rawY, long time) { return false; }
        default void onHomePullDown(float rawX, float rawY, long time) { }
        /** The live pull down let go; {@code releaseWay} is positive for a swipe down. */
        default void onHomePullDownEnd(float rawX, float rawY, long time, int releaseWay) { }
        default void onHomePullDownCancel() { }
        /** A double tap on the page's free area (Settings › Home › Gestures). */
        default void onHomeDoubleTap() { }
        /** A two-finger swipe up ({@code up}) or down on the page's free area. */
        default void onHomeTwoFingerSwipe(boolean up) { }
        /** Two fingers pinched in on the page's free area: the page overview. */
        default void onHomePinchIn() { }
        /**
         * The Home page's content moved sideways under Home's own swipe, or as a page slides in
         * or back; {@link #homePageShiftFraction} says where it stands. Per frame of the motion.
         */
        default void onHomePageShifted() { }
        /** The activity-side services the built-in widgets need; null keeps them inert. */
        @Nullable default BuiltinWidgetServices.Host builtinWidgetHost() { return null; }
        /**
         * The launcher's menu look (the dock's), for the popup a folder on Home opens; null
         * draws it in a plain one.
         */
        @Nullable default com.termux.app.launcher.popup.AnchoredMenuTheme homeMenuTheme() {
            return null;
        }
        /**
         * A tap on a Home folder popup's title: start the dock's focusless rename, drawing the
         * draft into {@code title} and committing through {@code target}. Without a host for it
         * the title stays as it is.
         */
        default void beginHomeFolderRename(@NonNull String name,
                                           @NonNull com.termux.app.launcher.folder.FolderRenameTitleView title,
                                           @NonNull HomeFolderRenameTarget target) { }
        /** The Home folder popup went away: a rename in progress ends with it. */
        default void cancelHomeFolderRename() { }
        /** Whether a touch at this screen point types into a rename in progress (a key). */
        default boolean isFolderRenameTypingTouch(float rawX, float rawY) { return false; }
        /**
         * The edit chrome's remove was tapped on widget {@code appWidgetId}: run {@code remove},
         * now or once the user agrees (a Terminal widget whose shell is still running something).
         */
        default void confirmWidgetRemoval(int appWidgetId, @NonNull Runnable remove) {
            remove.run();
        }
        /**
         * A hold on a Home app icon: the App menu for {@code entry}, anchored on {@code anchor},
         * the card the dock and the drawer open in its Home form (no Add to home), whose Remove
         * from Home row runs {@code removeFromHome}. False when there is none to show, and the
         * hold lifts the icon at once instead.
         */
        default boolean showHomeAppMenu(@NonNull com.termux.app.launcher.model.LauncherAppEntry entry,
                                        @NonNull View anchor, @NonNull Runnable removeFromHome) {
            return false;
        }
        /** The finger holding the menu travelled on and lifted the icon: the menu closes. */
        default void dismissHomeAppMenu() { }
        /** What the terminal is wearing, for the targets to wear the notice pill's dress. */
        @Nullable default com.termux.app.notice.TerminalDress.Source homeDropTargetDress() {
            return null;
        }
        /**
         * The dock, where a Home icon, folder or stack can be put down ({@link ItemTarget}); null
         * where there is none. What is put there moves: it leaves Home.
         */
        @Nullable default ItemTarget dockTarget() { return null; }
        /**
         * Whether a second finger's tap adds Home items to a carry (a multi-pick,
         * {@link HomeMultiPick}): Trmx's Home only; v1 keeps its single carry.
         */
        default boolean multiPickOn() { return false; }
    }

    /** Where a Home folder's rename lands; the activity's rename intake commits through it. */
    public interface HomeFolderRenameTarget {
        /** Stores {@code name} (trimmed, never blank); false when the folder is gone. */
        boolean rename(@NonNull String name);
        /** The folder's name as stored now, for the title once the rename ends. */
        @NonNull String currentName();
    }

    private final WidgetPaneView pane;
    private final LauncherWidgetHostController widgets;
    private final WidgetProviderCatalogLoader catalog;
    private final Host host;
    @NonNull private final BuiltinWidgetHost builtins;
    /** The app icons' and folders' views; inert until the first icon is drawn. */
    @NonNull private final HomeAppIconFactory appIcons;
    /** The popup a folder on Home opens; made on the first tap. */
    @Nullable private HomeFolderPopup folderPopup;
    private String liveOrigin;
    private boolean awaitingExternal;
    private int currentPage;
    /** Settings › Home › Lock Home layout: nothing on the pages moves or changes by hand. */
    private boolean layoutLocked;
    /** Settings › Home › Folders: how many apps a folder takes, and how its popup lays them out. */
    private int folderCapacity = HomeFolderPolicy.MAX_APPS;
    /** Home's records as the one writer's items (spec step 3b); made on first use. */
    @Nullable private HomeItemBackend homeItems;
    @NonNull private HomeFolderDensity folderDensity = HomeFolderDensity.DEFAULT;
    private boolean editorFocusActive;

    public WidgetPaneController(@NonNull WidgetPaneView pane,
                                @NonNull LauncherWidgetHostController widgets,
                                @NonNull Host host) {
        this(pane, widgets, host, new WidgetProviderCatalogLoader(pane.getContext()));
    }

    WidgetPaneController(@NonNull WidgetPaneView pane,
                         @NonNull LauncherWidgetHostController widgets,
                         @NonNull Host host, @NonNull WidgetProviderCatalogLoader catalog) {
        this.pane = pane; this.widgets = widgets; this.host = host; this.catalog = catalog;
        BuiltinWidgetServices.Host builtinHost = host.builtinWidgetHost();
        builtins = new BuiltinWidgetHost(pane.getContext(),
            new BuiltinWidgetServices(pane.getContext(),
                builtinHost != null ? builtinHost : new InertBuiltinHost()),
            host::builtinWidgetNumerals);
        pane.grid().setBuiltinFactory(builtins);
        appIcons = new HomeAppIconFactory(pane.getContext(), new HomeAppIconFactory.Listener() {
            @Override public void onUnavailableAppTapped(int id) {
                WidgetPaneController.this.onUnavailableAppTapped(id);
            }
            @Override public void onFolderTapped(int id, @NonNull View anchor) {
                openFolder(id, anchor);
            }
            @Override public void onPackageRemoved(@NonNull String packageName,
                                                   @NonNull android.os.UserHandle user) {
                WidgetPaneController.this.onPackageRemoved(packageName, user);
            }
        });
        pane.grid().setAppIconFactory(appIcons);
        widgets.setAddObserver(pinAddObserver);
        widgets.setGeometrySource(this::orientationGeometry);
        // An app dragged in from the drawer reaches Home as a platform drag the pane follows.
        pane.setOnDragListener(appDropListener);
        // A second finger's swipe turns the page under whatever the first one carries.
        pane.setDragPager(new WidgetPaneView.DragPager() {
            @Override public boolean dragTurnsPages() {
                return WidgetPaneController.this.dragTurnsPages();
            }
            @Override public void turnDragPage(int direction) { swipeDragPage(direction); }
            @Override public void tapDuringDrag(float rawX, float rawY) {
                WidgetPaneController.this.tapDuringDrag(rawX, rawY);
            }
        });
        catalog.setBuiltinSource(builtins);
        pane.grid().addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> onWallLayout());
        pane.grid().bind(widgets); pane.picker().setReducedMotion(host.reducedMotion());
        pane.setReducedMotion(host.reducedMotion());
        pane.picker().adapter().setPreviewLoader(catalog);
        // The picker's search field is a text input inside the pane like any other: it reaches the
        // system keyboard through the same seam a provider's own editor does, and never by asking
        // for it here.
        pane.picker().setSearchFocusListener(this::relayEditorFocus);
        pane.picker().setOnCloseListener(host::onPickerGone);
        pane.grid().setListener(new WidgetGridView.Listener() {
            @Override public void onWidgetLongPressed(int appWidgetId, float rawX, float rawY) {
                onItemLongPressed(appWidgetId, rawX, rawY);
            }
            @Override public void onWidgetEditDragMove(int appWidgetId, float rawX, float rawY) {
                if (hold != null && hold.appWidgetId == appWidgetId) {
                    holdMoved(rawX, rawY);
                } else if (edit != null && edit.appWidgetId == appWidgetId) {
                    moveDrag(rawX, rawY);
                }
            }
            @Override public void onWidgetEditDragEnd(int appWidgetId, boolean canceled) {
                if (hold != null && hold.appWidgetId == appWidgetId) {
                    // Let go without travelling: the App menu stays open, as it opened.
                    hold = null;
                } else if (edit != null && edit.appWidgetId == appWidgetId) {
                    endMoveDrag(canceled);
                    // The drag a long-press began is one step of the history, as a drag on the
                    // chrome is; edit mode's bar hears of it.
                    settleGesture();
                    if (editModeVisit) thingsChanged();
                }
            }
            @Override public void onEmptySpaceLongPressed(float rawX, float rawY) {
                host.onHomeLongPressed(rawX, rawY);
            }
            @Override public void onWidgetEditorFocusChanged(View editor) {
                relayEditorFocus(editor);
            }
        });
        pane.setListener(new WidgetPaneView.Listener() {
            @Override public void onPageChangeRequested(int page) { turnByUser(page); }
            @Override public void onWidgetEditCommit() { commitEditSession(); }
            @Override public void onWidgetEditDiscard() { discardEditSession(); }
            @Override public void onWidgetEditUndo() { undoEditSession(); }
            @Override public void onWidgetEditRemove() { removeSelectedWidget(); }
            @Override public void onWidgetEditSettings() {
                if (edit != null) openWidgetSettings(edit.appWidgetId);
            }
            @Override public void onWidgetEditRevert() { revertEditSession(); }
            @Override public void onWidgetEditAddWidget() {
                // The new widget lands where the picker puts it; the session keeps what it did.
                commitEditSession();
                openPicker();
            }
            @Override public void onWidgetAddPage() { menuAddPage(); }
            @Override public void onFreeAreaVerticalSwipe(boolean up) {
                host.onHomePaletteSwipe(up);
            }
            @Override public void onFreeAreaDrawerPressed() { host.onHomeDrawerPressed(); }
            @Override public boolean onFreeAreaDrawerDragBegin(float claimRawY) {
                return host.onHomeDrawerDragBegin(claimRawY);
            }
            @Override public void onFreeAreaDrawerDrag(float rawY) { host.onHomeDrawerDrag(rawY); }
            @Override public void onFreeAreaDrawerDragEnd(float velocityYPxPerSec) {
                host.onHomeDrawerDragEnd(velocityYPxPerSec);
            }
            @Override public void onFreeAreaDrawerDragCancel() { host.onHomeDrawerDragCancel(); }
            @Override public boolean onFreeAreaPullDownBegin(float rawX, float rawY, long time) {
                return host.onHomePullDownBegin(rawX, rawY, time);
            }
            @Override public void onFreeAreaPullDown(float rawX, float rawY, long time) {
                host.onHomePullDown(rawX, rawY, time);
            }
            @Override public void onFreeAreaPullDownEnd(float rawX, float rawY, long time,
                                                        int releaseWay) {
                host.onHomePullDownEnd(rawX, rawY, time, releaseWay);
            }
            @Override public void onFreeAreaPullDownCancel() { host.onHomePullDownCancel(); }
            @Override public void onFreeAreaDoubleTap() { host.onHomeDoubleTap(); }
            @Override public void onFreeAreaTwoFingerSwipe(boolean up) {
                host.onHomeTwoFingerSwipe(up);
            }
            @Override public void onFreeAreaPinchIn() { host.onHomePinchIn(); }
            @Override public void onContentShifted() { host.onHomePageShifted(); }
        }, new WidgetPickerAdapter.Listener() {
            @Override public void onProviderSelected(@NonNull WidgetProviderItem item) {
                selectProvider(item);
            }
            @Override public void onProviderHeld(@NonNull WidgetProviderItem item,
                                                 @NonNull View card, float rawX, float rawY) {
                beginCarry(item, card, rawX, rawY);
            }
        });
        widgets.setListener(this);
        // Pages saved before this rule, or left behind by a removed widget while the page was off
        // screen, are brought level with it once here; changes keep it from then on.
        trimPages();
        clampCurrentPage();
        render();
    }

    /** The grid the user asked for on this orientation, before the wall's caps; 0 until asked. */
    private int wantedRows, wantedColumns;
    /** The rows always on gives the keyboard, taken off the capped grid; 0 while it is off. */
    private int keyboardRows;
    @Nullable private WidgetGridCaps appliedCaps;
    /**
     * Home's Margin as last settled, in dp: the rim the caps are worked out with. The grid's live
     * rim follows a Margin drag tick by tick ({@link #setGridEdge}); the caps wait for it to
     * settle, because a cap that falls reflows the widgets and a reflow is kept.
     */
    private float gridEdgeDp;

    /**
     * What this wall can hold, from the largest it has been in this orientation and Home's
     * Margin as last settled; unbounded before its first layout. The grid is the wall as far as
     * cells go, so this is the answer for the wheels and the apply.
     */
    @NonNull public WidgetGridCaps gridCaps() {
        // Portrait's caps upright; turned, landscape's on an axis landscape holds its own count
        // and portrait's on one that follows portrait (ADR 0020 §13), so a landscape that never
        // set its own draws the grid it always drew.
        if (orientationGrids == null) return portraitGridCaps();
        return orientationGrids.drawCaps(isLandscape(), portraitGridCaps(), landscapeGridCaps());
    }

    /**
     * The caps of the portrait grid. The screen in its portrait form, not the wall as measured,
     * so neither a turn nor a keyboard or sheet shrinking the wall changes the caps, and nothing
     * reflows. The cells get shorter or narrower instead. Nor does the icon step: the caps keep
     * room for the largest step's dock.
     */
    @NonNull public WidgetGridCaps portraitGridCaps() {
        return WidgetGridCaps.forPortraitWall(portraitScreen(), gridEdgeDp);
    }

    /** The caps of landscape's own grid, from the same screen turned (ADR 0020 §13). */
    @NonNull public WidgetGridCaps landscapeGridCaps() {
        return WidgetGridCaps.forLandscapeWall(portraitScreen(), gridEdgeDp);
    }

    /**
     * Home's grid in each orientation, as the store holds it (ADR 0020 §13); null until the
     * activity's first grid pass, when the portrait caps hold the grid on screen.
     */
    @Nullable private HomeOrientationGrids orientationGrids;

    /**
     * The grids the caps and both orientations' widget sizes are worked out for. The grid on
     * screen is still put on the wall by {@link #applyWantedGrid}.
     */
    public void setOrientationGrids(@Nullable HomeOrientationGrids grids) {
        orientationGrids = grids;
    }

    /**
     * Whether landscape draws the grid portrait does, so it wears portrait's widget layout as it
     * is; true until the grids are known.
     */
    public boolean landscapeSharesPortraitGrid() {
        return orientationGrids == null
            || orientationGrids.landscapeSharesPortrait(portraitGridCaps(), landscapeGridCaps());
    }

    /**
     * The screen in its portrait form. Turned, the configuration's short side has the status bar
     * and the cutout taken off it, which is less than the portrait width and would cut a column;
     * so the screen is the one last read while portrait, and the caps are the portrait caps to
     * the column.
     */
    @NonNull private WidgetGridCaps.PortraitScreen portraitScreen() {
        android.content.res.Configuration config = pane.getResources().getConfiguration();
        WidgetGridCaps.PortraitScreen current = new WidgetGridCaps.PortraitScreen(
            config.screenWidthDp, config.screenHeightDp, statusBarDp(),
            WidgetGridCaps.PortraitScreen.key(config.smallestScreenWidthDp, config.densityDpi));
        boolean portrait = !isLandscape();
        WidgetGridCaps.PortraitScreen screen = WidgetGridCaps.PortraitScreen.resolve(portrait,
            current, lastPortraitScreen, portrait ? current : reckonedPortraitScreen(current));
        if (portrait && config.screenWidthDp > 0 && config.screenHeightDp > 0) {
            lastPortraitScreen = current;
        }
        return screen;
    }

    /**
     * The screen as last read while portrait, for the whole process: a turn and a new activity
     * both keep it. Null until the launcher has stood upright once.
     */
    @Nullable private static WidgetGridCaps.PortraitScreen lastPortraitScreen;

    /**
     * The portrait screen reckoned while turned, for a launcher that has not stood upright yet:
     * the display's short side across, and its long side less the status bar and the navigation
     * bar, which is what the configuration reports upright on a phone with the bar at the bottom.
     * A reckoning only: a cap it gets wrong is put right by the first portrait pass, and the
     * repository puts a wall a cap cut back as it stood. Before Android 11, the screen turned.
     */
    @NonNull private WidgetGridCaps.PortraitScreen reckonedPortraitScreen(
            @NonNull WidgetGridCaps.PortraitScreen current) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return current;
        android.content.res.Resources res = pane.getResources();
        float density = res.getDisplayMetrics().density;
        android.view.WindowManager windows =
            pane.getContext().getSystemService(android.view.WindowManager.class);
        if (windows == null || !(density > 0f)) return current;
        Rect bounds = windows.getMaximumWindowMetrics().getBounds();
        float shortDp = Math.min(bounds.width(), bounds.height()) / density;
        float longDp = Math.max(bounds.width(), bounds.height()) / density;
        @android.annotation.SuppressLint({"DiscouragedApi", "InternalInsetResource"})
        int navId = res.getIdentifier("navigation_bar_height", "dimen", "android");
        float navDp = navId != 0 ? res.getDimensionPixelSize(navId) / density : 0f;
        return new WidgetGridCaps.PortraitScreen((int) shortDp,
            (int) (longDp - current.statusBarDp - navDp), current.statusBarDp, current.key);
    }

    /** The system's {@code status_bar_height}, found once; every layout of the page asks for it. */
    private static int statusBarHeightId = -1;

    @android.annotation.SuppressLint({"DiscouragedApi", "InternalInsetResource"})
    private static int statusBarHeightId(@NonNull android.content.res.Resources res) {
        return res.getIdentifier("status_bar_height", "dimen", "android");
    }

    /** The system's status bar height, dp, or a fallback where it names none. */
    private float statusBarDp() {
        android.content.res.Resources res = pane.getResources();
        float density = res.getDisplayMetrics().density;
        int statusId = statusBarHeightId;
        if (statusId < 0) statusBarHeightId = statusId = statusBarHeightId(res);
        return statusId != 0 && density > 0f
            ? res.getDimensionPixelSize(statusId) / density
            : WidgetGridCaps.FALLBACK_STATUS_BAR_DP;
    }

    /**
     * The grid's geometry for both orientations' widget sizes: the screen, the chrome at the one
     * icon step, Home's Margin and the grid as applied (the rows given to an always-on keyboard
     * still count, since the cells keep their size).
     */
    @Nullable private WidgetOrientationCells.Geometry orientationGeometry() {
        android.content.res.Resources res = pane.getResources();
        android.content.res.Configuration config = res.getConfiguration();
        float density = res.getDisplayMetrics().density;
        if (config.screenWidthDp <= 0 || config.screenHeightDp <= 0 || density <= 0f) return null;
        WidgetGridDefinition grid = widgets.repository().gridDefinition();
        int columns = grid.columns, rows = grid.rows + keyboardRows;
        HomeOrientationGrids grids = orientationGrids;
        if (grids == null) {
            return new WidgetOrientationCells.Geometry(config.screenWidthDp,
                config.screenHeightDp, statusBarDp(), appIcons.style().iconDp, gridEdgeDp,
                columns, rows, density);
        }
        // The orientation on screen as laid out; the other as its grid will be drawn (§13).
        boolean landscape = isLandscape();
        WidgetGridCaps portraitCaps = portraitGridCaps(), landscapeCaps = landscapeGridCaps();
        int otherColumns = grids.drawnColumns(!landscape, portraitCaps, landscapeCaps);
        int otherRows = grids.drawnRows(!landscape, portraitCaps, landscapeCaps);
        return new WidgetOrientationCells.Geometry(config.screenWidthDp, config.screenHeightDp,
            statusBarDp(), appIcons.style().iconDp, gridEdgeDp,
            landscape ? otherColumns : columns, landscape ? otherRows : rows,
            landscape ? columns : otherColumns, landscape ? rows : otherRows, density);
    }

    /**
     * Home's Margin, the rim between the page's edge and the cells, in dp; the activity pushes it
     * in, since the pane has no preferences of its own. The rim moves at once. With
     * {@code settled} (anything but a tick of a Margin drag) the caps are worked out again with
     * it, and a grid that no longer fits, or now fits more, is applied through the same path a
     * resized wall takes ({@link #applyWantedGrid}); a drag's ticks leave that to its release.
     */
    public void setGridEdge(float edgeDp, boolean settled) {
        float edge = edgeDp > 0f ? edgeDp : 0f;
        float density = pane.getResources().getDisplayMetrics().density;
        pane.grid().setEdgePadding(Math.round(edge * density));
        if (!settled || Float.compare(edge, gridEdgeDp) == 0) return;
        gridEdgeDp = edge;
        if (wantedRows > 0 && !gridCaps().equals(appliedCaps)) {
            applyWantedGrid(wantedRows, wantedColumns);
        }
    }

    /**
     * Puts the user's grid on the wall, held to what the wall can hold. The stored count is not
     * touched: it is remembered here, and the grid is worked out again when the wall turns out
     * larger, so a wider orientation or a smaller font later gets the full count back.
     */
    public void applyWantedGrid(int rows, int columns) {
        applyWantedGrid(rows, columns, keyboardRows);
    }

    /**
     * {@link #applyWantedGrid(int, int, int)} with Home's Margin as the rim, taken in the same
     * pass: the caps are worked out once, with the rim the grid is about to wear, so a pass that
     * changes both the grid and the Margin (a launch, a turn of the screen) reflows at most once.
     */
    public void applyWantedGrid(int rows, int columns, int takenRows, float edgeDp) {
        float edge = edgeDp > 0f ? edgeDp : 0f;
        float density = pane.getResources().getDisplayMetrics().density;
        pane.grid().setEdgePadding(Math.round(edge * density));
        gridEdgeDp = edge;
        applyWantedGrid(rows, columns, takenRows);
    }

    /** Set around a change the edit mode's Columns and Rows make: its wall comes back on Revert. */
    private boolean restorableGridChange;

    /**
     * Runs {@code change} (a grid pass) so that the wall it reflows is kept, as a cap's cut is,
     * and returns exactly when the grid is stepped back or the edit is reverted.
     */
    public void restorableGridChange(@NonNull Runnable change) {
        restorableGridChange = true;
        try {
            change.run();
        } finally {
            restorableGridChange = false;
        }
    }

    /**
     * The same, with {@code takenRows} of the capped grid given to an always-on keyboard
     * ({@code LauncherWidgetRepository#shrinkGridRows}): the grid is applied that much shorter on
     * every later pass, so a pass that re-reads the layout never grows it back under the keyboard.
     */
    public void applyWantedGrid(int rows, int columns, int takenRows) {
        wantedRows = rows;
        wantedColumns = columns;
        keyboardRows = Math.max(0, takenRows);
        WidgetGridCaps caps = gridCaps();
        appliedCaps = caps;
        // The rows given away stay part of the grid's height, so the cells keep their size.
        pane.grid().setReservedRows(keyboardRows);
        // A grid the caps cut is kept restorable: when the caps grow back, the wall returns as
        // it stood instead of keeping the reflow.
        int cappedRows = caps.clampRows(rows);
        int cappedColumns = caps.clampColumns(columns);
        boolean capped = cappedRows < rows || cappedColumns < columns || restorableGridChange;
        widgets.applyGrid(cappedRows - keyboardRows, cappedColumns, capped);
    }

    /** The grid's height as last laid out, in px: what always on measures a keyboard row by. */
    public int gridHeightPx() {
        return pane.grid().getHeight();
    }

    private boolean isLandscape() {
        return pane.getResources().getConfiguration().orientation
            == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
    }

    private void onWallLayout() {
        if (wantedRows <= 0) return;
        if (gridCaps().equals(appliedCaps)) return;
        // Never from inside the layout pass that reported the change.
        pane.post(() -> { if (wantedRows > 0) applyWantedGrid(wantedRows, wantedColumns); });
    }

    /**
     * The launcher is back in front: the pane is drawn again and the built-ins' sources catch up.
     * The weather in particular re-reads the place picked in Settings, which the widget's own
     * controller only hears about on a refresh, not on the pane's re-render.
     */
    public void onStart() {
        sweepUninstalled();
        render();
        builtins.services().onHostStart();
    }
    /** Draw the pane again from the repository — the layout under it changed without a grid change. */
    public void redraw() { render(); }
    /** The theme, the Look or the widget style setting changed: the built-ins redress. */
    public void onLookChanged() { builtins.onStyleChanged(); }
    /** The activity answered a calendar permission request. */
    public void onCalendarPermissionChanged() { builtins.services().onCalendarPermissionChanged(); }
    /** The built-in widgets' services, for the activity to reach a widget's sources. */
    @NonNull public BuiltinWidgetHost builtins() { return builtins; }

    /** Home's grid as it is laid out now: the cells a box of pixels takes. */
    @NonNull public WidgetGridMetrics gridMetrics() { return pane.grid().metrics(); }
    public void onStop() {
        hold = null;
        hideDropTargets();
        dismissFolderPopup();
        abortCarry(true);
        abortAppDrop(true);
        catalog.cancel(); pane.picker().closeImmediate();
    }
    public void onPackageOrProfileChanged() {
        catalog.invalidate();
        render(); if (pane.picker().isOpen()) loadCatalog();
    }
    /**
     * The wall's Widgets page came to rest on screen, or left it. A page that has gone opens
     * again the way it always does — page 0, no menu — like the pull-down it replaces.
     */
    /**
     * The wall has committed to leaving this page; the slide may still be showing it. Sizes stop
     * reaching the providers from here, not from the settle: the next place's keyboard resizes the
     * wall mid-slide, and that is the size a provider must not hear.
     */
    public void onWallPageLeaving() {
        dismissFolderPopup();
        pane.grid().setPageAtRest(false);
    }

    /**
     * The Appearance editor's session ended. The cells may have passed through several sizes in
     * it (a Margin's ticks, a Style's chrome, an Undo back) while Home's settled Margin ends where
     * it began, so no rim change is left to deliver them: each widget whose cell moved is told
     * its size again once the wall rests here ({@link WidgetGridView#resyncSizes}).
     */
    public void onEditorSessionEnded() {
        pane.grid().resyncSizes();
    }

    public void onWallPageShown(boolean shown) {
        // Sizes reach the providers only while the wall rests here; see WidgetGridView. Home keeps
        // the page the wall bound it to while the wall is elsewhere: the wall turns it, a border
        // drag back off the first window included (PaneWallController.onWallDragBegin).
        pane.grid().setPageAtRest(shown);
    }

    /** How many Home pages there are. */
    public int homePageCount() {
        return Math.max(1, widgets.repository().pageCount());
    }

    /** Which Home page is in front, counting from 0. */
    public int homePageIndex() {
        return currentPage;
    }

    /**
     * How far the Home page in front stands off its rest while Home's swipe turns it, as a
     * fraction of a page width, positive to the right; 0 at rest.
     */
    public float homePageShiftFraction() {
        return pane.contentShiftFraction();
    }

    // ---- a drag from outside the page (the Dock, its top row) ---------------------------------------

    /** Whether a page of the run in front stands {@code step} away. */
    public boolean canDragPage(int step) {
        return pane.canDragPage(step);
    }

    /** See {@link WidgetPaneView#beginPageDrag}. */
    public boolean beginPageDrag() {
        return pane.beginPageDrag();
    }

    public void dragPage(float travelPx) {
        pane.dragPage(travelPx);
    }

    public void endPageDrag(int step, float travelPx, float velocityPx) {
        pane.endPageDrag(step, travelPx, velocityPx);
    }

    /** Whether the Home page in front is settling, sliding in or back; see WidgetPaneView. */
    public boolean isHomePageSettling() {
        return pane.isContentSettling();
    }

    /** Runs {@code action} once that settle lands or is cut short, or now if none is under way. */
    public void runWhenHomePageSettles(@NonNull Runnable action) {
        pane.runWhenContentSettles(action);
    }

    /** Turn Home to page {@code page} (clamped), without the swipe's slide. */
    public void showHomePage(int page) {
        setCurrentPage(page);
    }

    /** Turn Home to page {@code page} (clamped), sliding it in as a committed swipe does. */
    public void turnToHomePage(int page) {
        int before = currentPage;
        setCurrentPage(page);
        if (currentPage != before) pane.slideInFrom(currentPage > before ? 1 : -1);
    }

    /**
     * The run of Home pages the one Home frame pages inside (ADR 0015, A2a), global indexes,
     * both included; {@code last} below 0 for every page.
     */
    public void setHomeRun(int first, int last) {
        pane.setRun(first, last);
        // Re-bound to another run, the frame turns to that run's arrival page, the end nearest the
        // page it showed: it never shows one run's page while bound to another (W5).
        int lo = Math.max(0, first);
        int hi = last < 0 ? Integer.MAX_VALUE : Math.max(lo, last);
        if (currentPage < lo) setCurrentPage(lo);
        else if (currentPage > hi) setCurrentPage(hi);
    }

    /**
     * How a Home page moves while a swipe turns it, and Animation speed's multiplier on its
     * settle; the activity pushes both in as it comes to the front.
     */
    public void setPageMotion(@NonNull com.termux.app.launcher.home.HomePageTransition effect,
                              float speedMultiplier) {
        pane.setPageMotion(effect, speedMultiplier);
    }

    /**
     * Settings › Home › Lock Home layout, and the Home sheet's Lock and Unlock. Locking while the
     * widgets are being edited closes the edit as its tick would.
     */
    public void setLayoutLocked(boolean locked) {
        layoutLocked = locked;
        if (locked && pane.widgetEditActive()) commitEditSession();
    }

    public boolean isLayoutLocked() {
        return layoutLocked;
    }

    /**
     * Whether {@code edit} is refused because the layout is locked; a refusal says so on the page,
     * with the way to unlock.
     */
    public boolean refusedWhileLocked(@NonNull HomeLayoutLock.Edit edit) {
        if (HomeLayoutLock.allows(layoutLocked, edit)) return false;
        pane.showNotice(pane.getContext().getString(R.string.home_layout_locked_refusal));
        return true;
    }

    /**
     * Settings › Home › Folders: how tightly an open folder lays its apps out. A folder takes
     * {@link HomeFolderPolicy#MAX_APPS} apps for everyone; one already past that keeps its apps.
     */
    public void setFolderStyle(@NonNull HomeFolderDensity density) {
        folderDensity = density;
    }

    /** How Home's app icons and folders are drawn (Settings › Home › Icons and labels). */
    public void setIconStyle(@NonNull HomeIconStyle style) {
        appIcons.setStyle(style);
    }

    /** What swipe up on the free area runs; the drawer follows the finger as it goes. */
    public void setSwipeUpAction(@NonNull com.termux.app.launcher.home.HomeGestures.Action action) {
        pane.setSwipeUpAction(action);
    }

    /** Whether the page watches for a double tap and a two-finger swipe (each set to something). */
    public void setExtraGestures(boolean doubleTap, boolean twoFinger) {
        pane.setExtraGestures(doubleTap, twoFinger);
    }

    /** The wall's seam out of the last Home page; see {@link WidgetPaneView.Seam}. */
    public void setSeam(@Nullable WidgetPaneView.Seam seam) {
        pane.setSeam(seam);
    }
    public boolean onBackPressed() {
        // Back during an app carried in from the dock, a shortcut or the drawer gives it up: the
        // carrier ends the carry at its source, so its next move does not hand it to Home again.
        AppDropState carried = appDrop;
        if (!destroyed && carried != null && carried.drop.requestCancel()) return true;
        // Back during a carry is a cancelled carry: every carried item goes back to where it came
        // from (an app out of a folder flies back into it), as a lift that ended in a cancel does.
        if (!destroyed && edit != null && edit.dragStartBounds != null) {
            endMoveDrag(true);
            settleGesture();
            return true;
        }
        // Back keeps the edit, like Done; the cross is the only discard.
        if (pane.widgetEditActive()) { commitEditSession(); return true; }
        return pane.onBackPressed();
    }
    /**
     * Whether Home is being edited in place (a widget held, an app carried in): the activity's Back
     * order asks, under its sheets, and Back then reaches {@link #onBackPressed}. Edit mode's visit
     * is left out: edit mode takes Back itself.
     */
    public boolean inPlaceEditOpen() {
        return !destroyed && !editModeVisit && (appDrop != null || pane.widgetEditActive());
    }

    /**
     * Ends an in-place edit at once, keeping what it did, as Done would: a carry goes back where
     * it came from first. For the activity leaving the screen, Home pressed on Home, a turn.
     */
    public void closeInPlaceEditNow() {
        if (!inPlaceEditOpen()) return;
        if (appDrop != null) abortAppDrop(true);
        if (edit != null && edit.dragStartBounds != null) {
            endMoveDrag(true);
            settleGesture();
        }
        if (pane.widgetEditActive()) commitEditSession();
    }

    public void destroy() {
        destroyed = true;
        hold = null;
        hideDropTargets();
        if (folderPopup != null) folderPopup.dismissImmediate();
        builtins.destroy();
        appIcons.destroy();
        abortCarry(false);
        abortAppDrop(false);
        pane.setOnDragListener(null);
        pane.setDragPager(null);
        pane.removeCallbacks(edgeFlip);
        widgets.setListener(null); catalog.cancel();
    }

    int currentPage() { return currentPage; }

    void setCurrentPage(int page) {
        int clamped = Math.max(0, Math.min(widgets.repository().pageCount() - 1, page));
        if (clamped == currentPage) return;
        currentPage = clamped;
        render();
    }

    /** The user's swipe committed a turn to {@code page}: the host hears it before the render. */
    private void turnByUser(int page) {
        int clamped = Math.max(0, Math.min(widgets.repository().pageCount() - 1, page));
        if (clamped == currentPage) return;
        currentPage = clamped;
        host.onHomePageTurnedByUser();
        render();
    }

    /** A trim can take pages away from under the page on screen; it follows what is left. */
    private void clampCurrentPage() {
        currentPage = Math.max(0, Math.min(widgets.repository().pageCount() - 1, currentPage));
    }

    /**
     * The Widgets page's edit pencil, and Home's long-press sheet's Edit pages: one entry,
     * with the same gestures and the same ways out.
     */
    public boolean editWidgets() {
        // Locked, the pencil is spent on the notice: no edit mode, and no grid wheels either.
        if (refusedWhileLocked(HomeLayoutLock.Edit.EDIT_WIDGETS)) return true;
        // Under one edit mode the door opens edit mode with nothing selected: every widget a tap away.
        if (!editModeVisit && host.openEditModeOn(null)) return true;
        return menuEditWidgets();
    }

    /**
     * Enters the edit chrome on the current page's first widget, without a live drag; false when
     * the page has no widget to start on.
     */
    boolean menuEditWidgets() {
        List<LauncherWidgetRecord> pageRecords = widgets.repository().recordsOnPage(currentPage);
        LauncherWidgetRecord first = null;
        for (LauncherWidgetRecord record : pageRecords) {
            if (first == null || record.cell.top < first.cell.top
                || (record.cell.top == first.cell.top && record.cell.left < first.cell.left)) {
                first = record;
            }
        }
        return first != null && beginEditSession(first.appWidgetId);
    }

    /**
     * The + on the page's border tab. The new page is the user's own: it stays, empty, until they
     * put something on it, and from then on it comes and goes with its widgets.
     */
    void menuAddPage() {
        if (refusedWhileLocked(HomeLayoutLock.Edit.ADD_PAGE)) return;
        int appended = widgets.repository().addFreshPage();
        if (appended < 0) {
            pane.showNotice(messageFor(LauncherWidgetHostController.AddResult.STORAGE_FAILURE));
            return;
        }
        currentPage = appended;
        render();
    }

    /** Whether the Home page on screen holds no widget. */
    public boolean currentPageEmpty() {
        return widgets.repository().recordsOnPage(currentPage).isEmpty();
    }

    /**
     * Puts {@code app} on Home as an icon: the page in front when it has room, else the first page
     * that has, else a new page after the last. Returns the page it landed on, counting from 0,
     * or -1 when it could not be written. The page in front stays in front.
     */
    public int addApp(@NonNull com.termux.app.launcher.model.LauncherAppEntry app) {
        LauncherWidgetRecord placed = widgets.addApp(app.appRef, app.label, currentPage);
        return placed == null ? -1 : placed.page;
    }

    /**
     * Add to Home: {@link #addApp}, then Home turns to the page the icon landed on, the icon
     * grows into its place, and a notice names the page with an Undo that takes the icon (and the page it
     * made) off again. Returns the page, or -1 when it could not be written.
     */
    public int addAppShowing(@NonNull com.termux.app.launcher.model.LauncherAppEntry app) {
        return addAppShowing(app, null);
    }

    /**
     * {@link #addAppShowing(com.termux.app.launcher.model.LauncherAppEntry)} for an app moved off
     * the dock: when {@code undone} is given, the Undo pins it back through {@code undone} first
     * and only then takes the icon off ({@link #offerAppMoveUndo}).
     */
    public int addAppShowing(@NonNull com.termux.app.launcher.model.LauncherAppEntry app,
                             @Nullable com.termux.app.launcher.items.ItemUndo.PutBack undone) {
        if (destroyed) return -1;
        LauncherWidgetRecord placed = undone == null ? addAppUndoable(app)
            : widgets.addApp(app.appRef, app.label, currentPage);
        if (placed == null) return -1;
        currentPage = placed.page;
        render();
        int id = placed.appWidgetId;
        WidgetCellView cell = pane.grid().cellForId(id);
        if (cell != null) arrive(cell);
        if (undone != null) {
            offerAppMoveUndo(id, placed.page, undone);
            return placed.page;
        }
        return placed.page;
    }

    /**
     * Add to Home through the one writer: the icon on the page in front when it has room, else the
     * first page that has, else a new page after the last ({@link HomeItemPlacementPolicy}), with
     * a notice naming the page whose Undo takes the icon (and the page it made) off again.
     */
    @Nullable
    private LauncherWidgetRecord addAppUndoable(
            @NonNull com.termux.app.launcher.model.LauncherAppEntry app) {
        LauncherWidgetRepository repository = widgets.repository();
        HomeItemPlacementPolicy.Choice choice = HomeItemPlacementPolicy.place(
            repository.gridDefinition(), repository.pageCount(), currentPage,
            repository::recordsOnPage, 1, 1);
        if (choice == null) return null;
        if (choice.appendsPage && repository.addPage() < 0) return null;
        ItemWriter writer = homeWriter();
        HomeItemBackend items = homeItems();
        com.termux.app.launcher.items.LauncherItem icon = com.termux.app.launcher.items.LauncherItem
            .builder(0, com.termux.app.launcher.items.ItemKind.APP, items.place(choice.page,
                choice.cell))
            .app(app.appRef).title(app.label).build();
        ItemWriter.Result result = writer.commit(new ItemCommand.Add(icon),
            pane.getContext().getString(R.string.home_app_added, choice.page + 1),
            this::homeUndone);
        if (!result.done()) {
            trimPages();
            return null;
        }
        onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
        return repository.get(items.keyOf(result.madeId));
    }

    /**
     * An app pin moved off the dock landed on Home as icon {@code appWidgetId} on {@code page}:
     * the notice names the page, and its Undo (the one
     * {@link com.termux.app.launcher.items.ItemUndo}) pins the app back through {@code undone}
     * first and only then takes the icon off Home; when Home keeps it, the pin goes again, so the
     * app is never lost nor doubled.
     */
    private void offerAppMoveUndo(int appWidgetId, int page,
                                  @NonNull com.termux.app.launcher.items.ItemUndo.PutBack undone) {
        android.content.Context context = pane.getContext();
        com.termux.app.launcher.items.ItemUndo.shared().offer(
            new com.termux.app.launcher.items.ItemUndoNotices(context),
            context.getString(R.string.home_app_added, page + 1), false, () -> {
                if (destroyed) return false;
                LauncherWidgetRecord now = widgets.repository().get(appWidgetId);
                // Gone or changed into something else (a folder) since: nothing to take back.
                if (now == null || !now.isApp()) return false;
                Runnable unpin = undone.putBack();
                if (unpin == null) return false;
                takeOffHome(appWidgetId, null, false);
                if (widgets.repository().get(appWidgetId) != null) {
                    unpin.run();
                    return false;
                }
                return true;
            });
    }

    /**
     * A new icon on Home grows into its place and overshoots a little before it settles, as the
     * dock's new pin does ({@link com.termux.app.launcher.icon.NewIconBounce}); with reduced motion
     * it fades in where it stands.
     */
    private void arrive(@NonNull WidgetCellView cell) {
        cell.animate().cancel();
        boolean grows = !host.reducedMotion();
        float size = grows ? 0f : 1f;
        cell.setScaleX(size);
        cell.setScaleY(size);
        cell.setAlpha(0f);
        cell.animate().scaleX(1f).scaleY(1f).alpha(1f)
            .setDuration(com.termux.app.launcher.icon.NewIconBounce.GROW_MS)
            .setInterpolator(grows ? new android.view.animation.OvershootInterpolator(
                com.termux.app.launcher.icon.NewIconBounce.TENSION)
                : new android.view.animation.LinearInterpolator())
            // Cancelled (Home rebuilt, a drag lifted it): the icon is never left small or faint.
            .withEndAction(() -> settle(cell))
            .setListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationCancel(android.animation.Animator animation) {
                    settle(cell);
                }
            })
            .start();
    }

    private static void settle(@NonNull WidgetCellView cell) {
        // The view's animator keeps what was set on it: hand back Android's own curve, or every
        // later move of this icon (an edit-mode shift, a drag's return) would bounce too.
        cell.animate().setListener(null)
            .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        cell.setScaleX(1f);
        cell.setScaleY(1f);
        cell.setAlpha(1f);
    }

    /** The Undo of Add to Home: the icon goes again, and a page it made goes with it. */

    /**
     * A screen reader's Move to Home on a dock folder: the same folder
     * ({@link com.termux.app.launcher.items.FolderTransfer}) goes on the page in front when it has
     * room, else the first page that has, else a new page; Home turns to it and offers an Undo that
     * takes it off again and runs {@code undone} (the dock puts its pin back). False when it could
     * not be written.
     */
    public boolean addFolderShowing(@NonNull com.termux.app.launcher.items.FolderTransfer.HomeFolder folder,
                                    @NonNull com.termux.app.launcher.items.FolderTransfer.PutBack undone) {
        if (destroyed || refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT)) return false;
        LauncherWidgetRecord placed = widgets.repository().addFolder(folder.name, folder.apps,
            currentPage, folder.options);
        if (placed == null) return false;
        currentPage = placed.page;
        render();
        offerHomeMoveUndo(placed.appWidgetId, placed.page, undone);
        return true;
    }

    /**
     * A dock folder landed on Home as item {@code appWidgetId} on {@code page}: the notice names the
     * page, and its Undo (the one {@link com.termux.app.launcher.items.ItemUndo}) pins the folder
     * back through {@code undone} as it is on Home then, apps added since among it, and only then
     * takes it off Home; when Home keeps it, the pin goes again, so the folder is never lost nor
     * doubled.
     */
    private void offerHomeMoveUndo(int appWidgetId, int page,
                                   @NonNull com.termux.app.launcher.items.FolderTransfer.PutBack undone) {
        android.content.Context context = pane.getContext();
        com.termux.app.launcher.items.ItemUndo.shared().offer(
            new com.termux.app.launcher.items.ItemUndoNotices(context),
            context.getString(R.string.home_app_added, page + 1), false, () -> {
                if (destroyed) return false;
                LauncherWidgetRecord now = widgets.repository().get(appWidgetId);
                // Gone or changed into something else since: there is nothing to take back.
                if (now == null || !now.isFolder()) return false;
                Runnable unpin = undone.putBack(com.termux.app.launcher.items.FolderTransfer.toDock(
                    now, java.util.UUID.randomUUID().toString()));
                if (unpin == null) return false;
                takeOffHome(appWidgetId, null, false);
                if (widgets.repository().get(appWidgetId) != null) {
                    unpin.run();
                    return false;
                }
                return true;
            });
    }

    // ---- Pin requests ------------------------------------------------------------------------

    /** The widget add a pin request is waiting on, or null; {@link #pinAddObserver} answers it. */
    @Nullable private HomePinTarget.WidgetResult pinResult;
    /** The page that add made for itself, or -1 when it used one that was there. */
    private int pinCreatedPage = -1;

    private final LauncherWidgetHostController.AddObserver pinAddObserver =
        new LauncherWidgetHostController.AddObserver() {
            @Override public void onAddCommitted(int appWidgetId) {
                HomePinTarget.WidgetResult waiting = pinResult;
                if (waiting == null) return;
                pinResult = null;
                boolean newPage = pinCreatedPage >= 0;
                pinCreatedPage = -1;
                waiting.onPlaced(appWidgetId, newPage);
            }
            @Override public void onAddAbandoned(int appWidgetId) {
                failPinnedWidget();
            }
        };

    /** The add ended without the widget: the page it made for itself goes again, the card is told. */
    private void failPinnedWidget() {
        HomePinTarget.WidgetResult waiting = pinResult;
        if (waiting == null) return;
        pinResult = null;
        int made = pinCreatedPage;
        pinCreatedPage = -1;
        if (made >= 0 && widgets.repository().recordsOnPage(made).isEmpty()) {
            widgets.repository().removePage(made);
        }
        waiting.onFailed();
    }

    /**
     * Home as an app asking to pin an item sees it. Put an item on the page in front, else the
     * first with room, else a new page, through the same repository the sheet and the drawer use.
     */
    @NonNull public HomePinTarget pinTarget() { return pinTarget; }

    private final HomePinTarget pinTarget = new HomePinTarget() {
        @Override @NonNull public WidgetGridDefinition grid() {
            return widgets.repository().gridDefinition();
        }

        @Override @NonNull public int[] spanFor(@NonNull AppWidgetProviderInfo info) {
            WidgetGridDefinition grid = widgets.repository().gridDefinition();
            if (pane.grid().getWidth() > 0 && pane.grid().getHeight() > 0) {
                Rect padding = hostPadding(info);
                WidgetGridMetrics.Span span = pane.grid().metrics().spanForPixels(
                    Math.max(1, info.minWidth + padding.left + padding.right),
                    Math.max(1, info.minHeight + padding.top + padding.bottom));
                int columns = span.columns, rows = span.rows;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    columns = Math.max(columns, info.targetCellWidth);
                    rows = Math.max(rows, info.targetCellHeight);
                }
                return new int[] {Math.max(1, columns), Math.max(1, rows)};
            }
            // The grid has not been measured (Home is not the page on screen): the classic
            // 70dp-a-cell rule, which the provider's own minimum was written against.
            float density = pane.getResources().getDisplayMetrics().density;
            int columns = HomePinPolicy.classicCells(Math.round(info.minWidth / density));
            int rows = HomePinPolicy.classicCells(Math.round(info.minHeight / density));
            return new int[] {Math.min(columns, grid.columns), Math.min(rows, grid.rows)};
        }

        @Override @Nullable public int[] placeShortcut(@NonNull String owner, long profileSerial,
                                                       @NonNull Bundle options) {
            int before = widgets.repository().pageCount();
            LauncherWidgetRecord placed = widgets.addShortcut(owner, profileSerial, options,
                currentPage);
            if (placed == null) return null;
            boolean newPage = HomePinPolicy.landed(placed.page, before)
                == HomePinPolicy.Landed.ON_NEW_PAGE;
            return new int[] {placed.appWidgetId, placed.page, newPage ? 1 : 0};
        }

        @Override public boolean removeShortcut(int key) {
            return widgets.removeWidget(key) == LauncherWidgetHostController.AddResult.REMOVED;
        }

        @Override public void placeWidget(@NonNull AppWidgetProviderInfo info,
                                          @NonNull HomePinTarget.WidgetResult result) {
            LauncherWidgetRepository repository = widgets.repository();
            if (pinResult != null || repository.pending() != null) {
                pane.showNotice(messageFor(LauncherWidgetHostController.AddResult.BUSY));
                result.onFailed();
                return;
            }
            int[] span = spanFor(info);
            HomeItemPlacementPolicy.Choice choice = HomePinPolicy.place(
                repository.gridDefinition(), repository.pageCount(), currentPage,
                repository::recordsOnPage, span[0], span[1]);
            if (choice == null) {
                pane.showNotice(messageFor(LauncherWidgetHostController.AddResult.NO_SPACE));
                result.onFailed();
                return;
            }
            int page = choice.page;
            int made = -1;
            if (choice.appendsPage) {
                page = repository.addFreshPage();
                if (page < 0) {
                    pane.showNotice(messageFor(LauncherWidgetHostController.AddResult.STORAGE_FAILURE));
                    result.onFailed();
                    return;
                }
                made = page;
            }
            Bundle options = new Bundle();
            if (pane.grid().getWidth() > 0 && pane.grid().getHeight() > 0) {
                Rect bounds = pane.grid().metrics().boundsFor(choice.cell);
                Rect padding = hostPadding(info);
                int gutter = WidgetCellView.gutterPx(pane.getResources());
                options = initialOptions(
                    bounds.width() - 2 * gutter - padding.left - padding.right,
                    bounds.height() - 2 * gutter - padding.top - padding.bottom);
            }
            pinResult = result;
            pinCreatedPage = made;
            liveOrigin = UUID.randomUUID().toString();
            host.captureWidgetSurfaceOrigin();
            LauncherWidgetHostController.AddResult started = widgets.beginAdd(info, choice.cell,
                page, repository.revision(), options, liveOrigin);
            if (started == LauncherWidgetHostController.AddResult.STARTED) {
                awaitingExternal = true;
            } else if (started == LauncherWidgetHostController.AddResult.READY) {
                render();
                liveOrigin = null;
            } else {
                // Before the add had a transaction nobody was told; after, the observer was.
                if (pinResult != null) {
                    pane.showNotice(messageFor(started));
                    failPinnedWidget();
                }
                liveOrigin = null;
            }
        }

        @Override public boolean layoutLocked() { return layoutLocked; }

        @Override public void unlockLayout() {
            setLayoutLocked(false);
            com.termux.app.launcher.home.HomeSettings.setLayoutLocked(pane.getContext(), false);
        }

        @Override public void notice(@Nullable String text) {
            if (text != null && !text.isEmpty()) pane.showNotice(text);
        }
    };

    /**
     * A tap on an app icon whose app is gone: the page's edit mode opens on it, without a drag,
     * so its remove chip is one press away.
     */
    private void onUnavailableAppTapped(int id) {
        if (pane.widgetEditActive()) return;
        // The tap on a gone app opens edit mode to remove it: an edit like any hold.
        if (refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT)) return;
        beginEditSession(id);
    }

    // ---- Folders on Home ---------------------------------------------------------------------

    /** A tap on a folder: its popup, unless the page is being edited. */
    private void openFolder(int id, @NonNull View anchor) {
        if (pane.widgetEditActive()) return;
        LauncherWidgetRecord folder = widgets.repository().get(id);
        if (folder == null || !folder.isFolder()) return;
        folderPopup().show(folder, anchor, folderDensity, layoutLocked);
    }

    @NonNull private HomeFolderPopup folderPopup() {
        HomeFolderPopup popup = folderPopup;
        if (popup != null) return popup;
        com.termux.app.launcher.popup.AnchoredMenuTheme theme = host.homeMenuTheme();
        if (theme == null) theme = PLAIN_MENU_THEME;
        popup = new HomeFolderPopup(pane, theme, appIcons, new HomeFolderPopup.Callbacks() {
            @Override public void onRemoveFromFolder(int folderId, @NonNull String stableId) {
                if (refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT)) return;
                removeFromFolder(folderId, stableId);
            }
            @Override public void onBeginRename(int folderId, @NonNull String name,
                                                @NonNull com.termux.app.launcher.folder.FolderRenameTitleView title) {
                if (refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT)) return;
                // The name as stored now: the popup may have outlived a rename already.
                LauncherWidgetRecord held = widgets.repository().get(folderId);
                if (held == null || !held.isFolder()) return;
                host.beginHomeFolderRename(held.folderName(), title, new HomeFolderRenameTarget() {
                    @Override public boolean rename(@NonNull String value) {
                        return widgets.renameFolder(folderId, value, folderFallbackName());
                    }
                    @Override @NonNull public String currentName() {
                        LauncherWidgetRecord now = widgets.repository().get(folderId);
                        return now != null && now.isFolder() ? now.folderName() : name;
                    }
                });
            }
            @Override public void onPopupDismissed() { host.cancelHomeFolderRename(); }
            @Override public boolean keepsOpenOnTouch(float rawX, float rawY) {
                return host.isFolderRenameTypingTouch(rawX, rawY);
            }
            @Override public boolean onMoveInFolder(int folderId, @NonNull String stableId,
                                                    int toIndex) {
                if (refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT)) return false;
                return moveInHomeFolder(folderId, stableId, toIndex);
            }
            @Override public boolean onDragOut(int folderId, @NonNull String stableId,
                                               @NonNull View cell, float rawX, float rawY) {
                return carryOutOfFolder(folderId, stableId, cell, rawX, rawY);
            }
            @Override public void onDragOutMove(float rawX, float rawY) {
                if (folderCarryId != 0 && edit != null && edit.appWidgetId == folderCarryId) {
                    moveDrag(rawX, rawY);
                }
            }
            @Override public void onDragOutEnd(boolean canceled) {
                int carried = folderCarryId;
                folderCarryId = 0;
                folderCarrySource = null;
                if (carried != 0 && edit != null && edit.appWidgetId == carried) {
                    endMoveDrag(canceled);
                }
            }
            @Override public boolean reducedMotion() { return host.reducedMotion(); }
        });
        folderPopup = popup;
        return popup;
    }

    private void dismissFolderPopup() {
        if (folderPopup != null && folderPopup.isShowing()) folderPopup.dismiss();
    }

    /**
     * A press anywhere in the activity's window, before any view sees it: the Home folder popup,
     * shown inside the Home pane, closes for one outside the pane as it did as a window of its own
     * ({@link HomeFolderPopup#onWindowTouchDown}).
     */
    public void onWindowTouchDown(float rawX, float rawY) {
        if (folderPopup != null) folderPopup.onWindowTouchDown(rawX, rawY);
    }

    /**
     * Remove from folder: the app goes on Home as an icon, the page in front first, and what is
     * left of the folder follows the folder rules. The page it landed on is named when it is not
     * the one on screen.
     */
    private void removeFromFolder(int folderId, @NonNull String stableId) {
        takeOutOfFolder(folderId, stableId, true);
    }

    /** An app taken out of a Home folder onto Home ({@link #takeOutOfFolder}). */
    private static final class TakenOut {
        /** The icon as placed. */
        @NonNull final LauncherWidgetRecord placed;
        /** Home's items before it was taken out. */
        @NonNull final com.termux.app.launcher.items.ItemSnapshot before;
        /** The way back into the folder, the folder back too if taking it out dissolved it. */
        @NonNull final ItemCommand.Restore inverse;

        TakenOut(@NonNull LauncherWidgetRecord placed,
                 @NonNull com.termux.app.launcher.items.ItemSnapshot before,
                 @NonNull ItemCommand.Restore inverse) {
            this.placed = placed;
            this.before = before;
            this.inverse = inverse;
        }
    }

    /**
     * Takes app {@code stableId} out of folder {@code folderId} onto Home as an icon through the
     * one writer: the page in front when it has room, else the first page that has, else a new
     * page ({@link HomeItemPlacementPolicy}); what is left of the folder follows the folder rules
     * (a last app takes the folder's cell). With {@code undoable} the notice names the page and
     * its Undo puts the app back into the folder. Null, nothing changed, when it did not go.
     */
    @Nullable
    private TakenOut takeOutOfFolder(int folderId, @NonNull String stableId, boolean undoable) {
        LauncherWidgetRepository repository = widgets.repository();
        HomeItemPlacementPolicy.Choice choice = HomeItemPlacementPolicy.place(
            repository.gridDefinition(), repository.pageCount(), currentPage,
            repository::recordsOnPage, 1, 1);
        if (choice == null) return null;
        ItemWriter writer = homeWriter();
        HomeItemBackend items = homeItems();
        int member = items.memberIdOf(folderId, stableId);
        if (member == 0) return null;
        if (choice.appendsPage && repository.addPage() < 0) return null;
        com.termux.app.launcher.items.ItemSnapshot before = writer.snapshot();
        ItemCommand.Move move = new ItemCommand.Move(member, items.place(choice.page, choice.cell));
        ItemWriter.Result result = undoable
            ? writer.commit(move, pane.getContext().getString(R.string.home_app_added,
                choice.page + 1), this::homeUndone)
            : writer.commitQuiet(move);
        ItemCommand.Restore inverse = result.inverse;
        if (!result.done() || inverse == null) {
            trimPages();
            return null;
        }
        onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
        LauncherWidgetRecord placed = repository.get(items.keyOf(member));
        return placed == null ? null : new TakenOut(placed, before, inverse);
    }

    /**
     * An app held in an open folder was carried off its panel: it leaves the folder (the folder
     * rules settle what is left, as Remove from folder does) and goes on as an icon lifted off
     * Home, so the drop does everything a Home drag's does: a cell, another icon or folder after
     * the rest, another page at the edges, the dock, Remove or Uninstall. The icon is placed as
     * Remove from folder places it, the page in front first; a drop that lands nowhere (a
     * cancel, a refused drop) flies it back into the folder at its old place
     * ({@link #flyBackIntoFolder}). While it is carried the finger's events come from the popup's
     * cell ({@link HomeFolderPopup.Callbacks#onDragOutMove}), and the icon's own cell stays
     * hidden, as a widget's does while it crosses pages. False, with nothing changed, when Home is busy with
     * another drag or the app could not be taken out.
     */
    private boolean carryOutOfFolder(int folderId, @NonNull String stableId,
                                     @NonNull View source, float rawX, float rawY) {
        if (layoutLocked || edit != null || carry != null || appDrop != null || hold != null) {
            return false;
        }
        TakenOut out = takeOutOfFolder(folderId, stableId, false);
        LauncherWidgetRecord record = out == null ? null
            : widgets.repository().get(out.placed.appWidgetId);
        if (record == null) return false;
        clearDisplacementPreview(false);
        iconLiftSession = true;
        if (editSnapshot == null) {
            editSnapshot = layoutNow();
        }
        edit = new EditState(record.appWidgetId, 1, 1, 0, 0, false, false);
        WidgetEditOverlayView overlay = pane.widgetEditOverlay();
        overlay.setListener(overlayListener);
        // The chrome a crossing widget has: nothing selected on the page, the drag under way.
        overlay.show(new Rect(), false, false, editableOutlines(record.appWidgetId));
        pane.setWidgetEditSelection(WidgetPaneView.NO_SELECTION, false);
        overlay.setSpan(1, 1);
        WidgetGridDefinition definition = pane.grid().metrics().definition();
        overlay.setGrid(paneBounds(new WidgetCellRect(0, 0, definition.columns, definition.rows)),
            definition.columns, definition.rows);
        overlay.resumeMoveDrag();
        syncEditSession();
        beginMoveDrag(rawX, rawY);
        if (edit == null) return true;
        // The drag is measured from the icon's cell as placed, so its picture sits under the
        // finger; the page it is over is the one in front, wherever the icon was placed.
        Rect home = paneBounds(record.cell);
        pane.getLocationOnScreen(paneLocation);
        edit.dragStartRawX = paneLocation[0] + home.centerX();
        edit.dragStartRawY = paneLocation[1] + home.centerY();
        edit.turn.page = currentPage;
        folderCarryId = record.appWidgetId;
        folderCarrySource = source;
        folderReturn = new FolderReturn(out, folderId, record.appWidgetId);
        Rect carried = new Rect(home);
        carried.offset(Math.round(rawX - edit.dragStartRawX), Math.round(rawY - edit.dragStartRawY));
        pane.widgetDragLayer().lift(source, carried);
        WidgetCellView cell = pane.grid().cellForId(record.appWidgetId);
        if (cell != null) cell.setVisibility(View.INVISIBLE);
        pane.grid().setDragPinned(record.appWidgetId);
        edit.lifted = true;
        overlay.setDragging(true);
        moveDrag(rawX, rawY);
        return true;
    }

    /** An app carried out of a folder, with the way back into it. */
    private static final class FolderReturn {
        @NonNull final TakenOut out;
        /** The folder's key on Home, the cell the picture flies back onto. */
        final int folderKey;
        final int placedId;

        FolderReturn(@NonNull TakenOut out, int folderKey, int placedId) {
            this.out = out;
            this.folderKey = folderKey;
            this.placedId = placedId;
        }
    }

    /** Set while an app carried out of a folder is held; cleared when the session ends. */
    @Nullable private FolderReturn folderReturn;

    /**
     * The carried app goes back into its folder at its old place, and the folder comes back if
     * taking the app out dissolved it; the picture flies onto the folder's cell. False, with
     * nothing done, when the folder has changed since and cannot be put back.
     */
    private boolean flyBackIntoFolder(@NonNull FolderReturn back, boolean lifted) {
        // The writer's Undo check: refused when the folder or the icon has changed since.
        if (!homeWriter().commitQuiet(back.out.inverse).done()) return false;
        folderReturn = null;
        onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
        pane.widgetEditOverlay().clearRefusal();
        if (lifted) returnDraggedCell(back.placedId);
        clearDisplacementPreview(false);
        edit.turn.createdPage = -1;
        trimPages();
        LauncherWidgetRecord folder = widgets.repository().get(back.folderKey);
        if (folder != null) currentPage = folder.page;
        clampCurrentPage();
        render();
        exitEditMode(false);
        if (lifted) {
            pane.widgetDragLayer().drop(folder == null ? null : paneBounds(folder.cell),
                !host.reducedMotion());
        }
        return true;
    }

    /**
     * An app carried out of a folder was put down on Home: one Undo, through the one writer, puts
     * it back into the folder (the folder back too if taking it out dissolved it), in place of
     * the put-down's own Undo.
     */
    private void offerFolderCarryUndo(@NonNull FolderReturn back) {
        android.content.Context context = pane.getContext();
        LauncherWidgetRecord placed = widgets.repository().get(back.placedId);
        int page = placed != null ? placed.page : currentPage;
        offerCarriedBack(back.out.before, context.getString(R.string.home_app_added, page + 1),
            false, null);
    }

    /**
     * Home as it was before the app being dragged ({@code appWidgetId}) was carried out of a
     * folder, or null when it was not carried out of one.
     */
    @Nullable
    private com.termux.app.launcher.items.ItemSnapshot carriedFrom(int appWidgetId) {
        FolderReturn back = folderReturn;
        return back != null && back.placedId == appWidgetId ? back.out.before : null;
    }

    /**
     * An app carried out of a folder went somewhere (a cell, another icon, Remove, the dock): its
     * one Undo puts it back into the folder (the folder back too if taking it out dissolved it),
     * in place of where it went's own Undo, with {@code label} for where it went. With
     * {@code dockBack} (the dock took it) the dock gives its copy back too.
     */
    private void offerCarriedBack(@NonNull com.termux.app.launcher.items.ItemSnapshot from,
                                  @NonNull String label, boolean removal,
                                  @Nullable ItemTarget.Dropped.TakeBack dockBack) {
        ItemCommand.Restore restore = ItemWriter.inverseBetween(from, homeWriter().snapshot());
        if (restore == null) return;
        ItemUndo.shared().offer(new ItemUndoNotices(pane.getContext()), label, removal, () -> {
            if (destroyed) return false;
            ItemWriter home = homeWriter();
            ItemWriter.Result undone = home.commitQuiet(restore);
            if (!undone.done()) return false;
            if (dockBack != null && !dockBack.takeBack()) {
                // The dock moved it on since: Home lets the app go again, nothing changed.
                ItemCommand.Restore again = undone.inverse;
                if (again != null) home.commitQuiet(again);
                onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.REMOVED);
                return false;
            }
            onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
            homeUndone(undone);
            return true;
        });
    }

    // ---- Multi-pick: a carry of several items (HomeMultiPick) ----------------------------------

    /** The held stack while a carry has picked more items; null for an ordinary carry. */
    @Nullable private HomeMultiPick stack;
    /** Pictures of the two items fanned behind the carried one, by id; nothing else is kept. */
    private final Map<Integer, android.graphics.Bitmap> stackPictures = new HashMap<>();
    /** Cells given the "Add to moving items" action while a carry is held, with its action id. */
    private final Map<View, Integer> stackActionCells = new HashMap<>();

    /** Dock pins picked into the held stack, by their dock key, with what the dock does about each. */
    private final Map<String, DockPick> dockPicks = new HashMap<>();

    /**
     * A dock pin a second finger (or a screen reader's "Add to moving items") put into the carry
     * held on Home: what the dock does as the stack goes on (one-item-model spec 5.2, multi-pick).
     * The pin stays pinned until the stack lands on a Home page.
     */
    public interface DockPick {
        /** The app's label, for the icon it becomes on Home. */
        @NonNull String label();
        /** The pin shows in its place on the deck again (unpicked, or the stack went elsewhere). */
        void show();
        /** The stack landed on Home: the pin comes off the dock, quietly. False when it could not. */
        boolean unpin();
        /** The Home move was undone: the pin goes back where it stood on the dock. */
        void putBack();
    }

    /** What the dock asks of Home's carry for a pin to join it ({@link #dockPicks}). */
    public interface DockPicks {
        boolean canPickFromDock();
        boolean pickedFromDock(@NonNull String dockKey);
        boolean toggleDockPick(@NonNull String dockKey,
                               @NonNull com.termux.app.launcher.model.AppRef app,
                               @Nullable DockPick pick);
    }

    private final DockPicks dockPickPort = new DockPicks() {
        @Override public boolean canPickFromDock() {
            return WidgetPaneController.this.canPickFromDock();
        }

        @Override public boolean pickedFromDock(@NonNull String dockKey) {
            return WidgetPaneController.this.pickedFromDock(dockKey);
        }

        @Override public boolean toggleDockPick(@NonNull String dockKey,
                                                @NonNull com.termux.app.launcher.model.AppRef app,
                                                @Nullable DockPick pick) {
            return WidgetPaneController.this.toggleDockPick(dockKey, app, pick);
        }
    };

    /** Home's carry as the dock sees it, for a pin to join. */
    @NonNull public DockPicks dockPicks() {
        return dockPickPort;
    }

    /** Whether a dock pin can join the carry held now: a lifted icon's carry on Home. */
    public boolean canPickFromDock() {
        return stackOpen() && iconLiftSession;
    }

    /** Whether the dock pin keyed {@code dockKey} is in the held stack. */
    public boolean pickedFromDock(@NonNull String dockKey) {
        return dockPicks.containsKey(dockKey);
    }

    /**
     * The dock pin keyed {@code dockKey}, app {@code app}, joins the held stack; picked already, it
     * leaves it again and {@code pick} shows it. True when either happened.
     */
    public boolean toggleDockPick(@NonNull String dockKey,
                                  @NonNull com.termux.app.launcher.model.AppRef app,
                                  @Nullable DockPick pick) {
        if (dockPicks.containsKey(dockKey)) {
            unpickFromDock(dockKey);
            return true;
        }
        if (pick == null || !canPickFromDock()) return false;
        LauncherWidgetRecord carried = widgets.repository().get(edit.appWidgetId);
        if (carried == null) return false;
        if (!edit.lifted && !liftDraggedWidget(carried)) return false;
        if (stack == null) stack = new HomeMultiPick(carried);
        if (!stack.addFromDock(dockKey, app)) return false;
        dockPicks.put(dockKey, pick);
        clearMergeTarget();
        clearDisplacementPreview(false);
        Haptics.tick(pane, HapticFeedbackConstants.CLOCK_TICK);
        syncStackPicture(null);
        syncStackedCells();
        updateDragCandidate(carried);
        return true;
    }

    /** The dock pin keyed {@code dockKey} leaves the held stack and shows on the deck again. */
    private void unpickFromDock(@NonNull String dockKey) {
        DockPick pick = dockPicks.remove(dockKey);
        HomeMultiPick held = stack;
        HomeMultiPick.Item item = held == null ? null : held.dockItem(dockKey);
        if (item != null) held.remove(item.id());
        if (pick != null) pick.show();
        Haptics.tick(pane, HapticFeedbackConstants.CLOCK_TICK);
        if (held != null) {
            syncStackPicture(null);
            syncStackedCells();
        }
    }

    /** Whether a carry is held that more items may join. */
    private boolean stackOpen() {
        return !destroyed && host.multiPickOn() && !layoutLocked && edit != null
            && edit.dragStartBounds != null && carry == null && appDrop == null;
    }

    /**
     * A second finger tapped while a carry is held: an item on the page under it joins the stack;
     * the empty place a picked item left sends that item back.
     */
    void tapDuringDrag(float rawX, float rawY) {
        if (!stackOpen()) return;
        pane.getLocationOnScreen(paneLocation);
        int x = Math.round(rawX - paneLocation[0]);
        int y = Math.round(rawY - paneLocation[1]);
        int page = edit.turn.page;
        if (stack != null) {
            for (HomeMultiPick.Item item : stack.items()) {
                if (item == stack.first() || item.origin.page != page) continue;
                if (paneBounds(item.origin.cell).contains(x, y)) {
                    unpickFromStack(item.id());
                    return;
                }
            }
        }
        for (LauncherWidgetRecord other : widgets.repository().recordsOnPage(page)) {
            if (other.appWidgetId == edit.appWidgetId) continue;
            if (stack != null && stack.contains(other.appWidgetId)) continue;
            if (paneBounds(other.cell).contains(x, y)) {
                pickIntoStack(other.appWidgetId);
                return;
            }
        }
    }

    /**
     * The item {@code appWidgetId} flies into the held stack: its cell shows empty, and the carried
     * picture counts it. The carried item rides the drag layer from here on, as across pages.
     */
    boolean pickIntoStack(int appWidgetId) {
        if (!stackOpen() || appWidgetId == edit.appWidgetId) return false;
        LauncherWidgetRepository repository = widgets.repository();
        LauncherWidgetRecord record = repository.get(appWidgetId);
        LauncherWidgetRecord carried = repository.get(edit.appWidgetId);
        if (record == null || carried == null) return false;
        if (stack != null && stack.contains(appWidgetId)) return false;
        if (!edit.lifted && !liftDraggedWidget(carried)) return false;
        if (stack == null) stack = new HomeMultiPick(carried);
        if (!stack.add(record)) return false;
        clearMergeTarget();
        clearDisplacementPreview(false);
        WidgetCellView cell = pane.grid().cellForId(appWidgetId);
        Rect from = null;
        if (cell != null) {
            if (stack.size() <= 3) {
                android.graphics.Bitmap shot = WidgetDragLayerView.photograph(cell);
                if (shot != null) stackPictures.put(appWidgetId, shot);
            }
            from = paneBounds(record.cell);
            cell.setVisibility(View.INVISIBLE);
        }
        Haptics.tick(pane, HapticFeedbackConstants.CLOCK_TICK);
        syncStackPicture(stack.size() <= 3 ? from : null);
        syncStackedCells();
        updateDragCandidate(carried);
        return true;
    }

    /** The picked item {@code appWidgetId} goes back to its place and leaves the stack. */
    private void unpickFromStack(int appWidgetId) {
        if (stack == null || stack.remove(appWidgetId) == null) return;
        stackPictures.remove(appWidgetId);
        WidgetCellView cell = pane.grid().cellForId(appWidgetId);
        if (cell != null) cell.setVisibility(View.VISIBLE);
        Haptics.tick(pane, HapticFeedbackConstants.CLOCK_TICK);
        syncStackPicture(null);
        syncStackedCells();
    }

    /** The drag layer's fan and badge for the stack as it now stands. */
    private void syncStackPicture(@Nullable Rect arriving) {
        HomeMultiPick held = stack;
        if (held == null) return;
        List<HomeMultiPick.Item> items = held.items();
        android.graphics.Bitmap[] behind = new android.graphics.Bitmap[2];
        for (int i = 1; i < items.size() && i <= 2; i++) {
            int id = items.get(i).id();
            android.graphics.Bitmap shot = stackPictures.get(id);
            if (shot == null) {
                // Moved up into the fan by a send-back: photographed now if its cell is drawn.
                WidgetCellView cell = pane.grid().cellForId(id);
                shot = cell == null ? null : WidgetDragLayerView.photograph(cell);
                if (shot != null) stackPictures.put(id, shot);
            }
            behind[i - 1] = shot;
        }
        // Only the fanned ones are kept.
        java.util.Iterator<Integer> kept = stackPictures.keySet().iterator();
        while (kept.hasNext()) {
            int id = kept.next();
            int index = -1;
            for (int i = 0; i < items.size(); i++) if (items.get(i).id() == id) index = i;
            if (index < 1 || index > 2) kept.remove();
        }
        pane.widgetDragLayer().setStack(held.size(), behind[0], behind[1], arriving,
            !host.reducedMotion());
        // While the targets are up the icon is carried in the window's overlay: it wears the stack.
        if (liftOverlay != null) liftOverlay.setStack(held.size(), behind[0], behind[1]);
    }

    /**
     * Keeps the places the stack's items left empty on the page drawn, and while a carry is held
     * gives every other item on it the "Add to moving items" action.
     */
    private void syncStackedCells() {
        HomeMultiPick held = stack;
        if (held != null) {
            for (HomeMultiPick.Item item : held.items()) {
                if (item == held.first()) continue;
                WidgetCellView cell = pane.grid().cellForId(item.id());
                if (cell != null) cell.setVisibility(View.INVISIBLE);
            }
        }
        clearStackActions();
        if (!stackOpen()) return;
        String label = pane.getContext().getString(R.string.home_multi_pick_add);
        for (LauncherWidgetRecord other : widgets.repository().recordsOnPage(edit.turn.page)) {
            int id = other.appWidgetId;
            if (id == edit.appWidgetId || (held != null && held.contains(id))) continue;
            WidgetCellView cell = pane.grid().cellForId(id);
            if (cell == null) continue;
            int action = androidx.core.view.ViewCompat.addAccessibilityAction(cell, label,
                (view, arguments) -> pickIntoStack(id));
            if (action != View.NO_ID) stackActionCells.put(cell, action);
        }
    }

    /**
     * Lets the stack go without moving anything: every picked item's place shows again, the fan
     * and the badge go, and the pictures are let go.
     */
    private void endStack() {
        HomeMultiPick held = stack;
        stack = null;
        stackPictures.clear();
        if (!dockPicks.isEmpty()) {
            // Whatever was not moved off the dock shows in its place again.
            for (DockPick pick : dockPicks.values()) pick.show();
            dockPicks.clear();
        }
        if (held != null) {
            for (HomeMultiPick.Item item : held.items()) {
                if (item == held.first()) continue;
                WidgetCellView cell = pane.grid().cellForId(item.id());
                if (cell != null) cell.setVisibility(View.VISIBLE);
            }
            pane.widgetDragLayer().setStack(1, null, null, null, false);
            if (liftOverlay != null) liftOverlay.setStack(1, null, null);
        }
        clearStackActions();
    }

    // ---- Accessibility actions: the moves a drag makes, without a finger ----------------------

    /** Cells given the move actions, with the action ids they got. */
    private final Map<View, int[]> moveActionCells = new HashMap<>();

    /**
     * Gives every item on the page in front the actions of {@link HomeMoveActions}: to the page
     * before or after, to the dock, and Remove. Each runs the write a drag's drop does.
     */
    private void syncMoveActions() {
        clearMoveActions();
        if (destroyed) return;
        LauncherWidgetRepository repository = widgets.repository();
        int count = repository.pageCount();
        List<LauncherWidgetRecord> onPage = repository.recordsOnPage(currentPage);
        ItemTarget dock = host.dockTarget();
        boolean dockTakes = dock != null && host.dockTakesItems();
        boolean dockTakesFolders = dock != null
            && ItemTargets.takes(dock.kind(), Payload.Kind.FOLDER);
        android.content.Context context = pane.getContext();
        for (LauncherWidgetRecord record : onPage) {
            WidgetCellView cell = pane.grid().cellForId(record.appWidgetId);
            if (cell == null) continue;
            int id = record.appWidgetId;
            List<HomeMoveActions.Action> actions = HomeMoveActions.actionsFor(record.page, count,
                onPage.size() == 1, HomeMoveActions.dockable(record.isApp(), record.isFolder(),
                    dockTakes, dockTakesFolders));
            int[] ids = new int[actions.size()];
            for (int i = 0; i < ids.length; i++) {
                HomeMoveActions.Action action = actions.get(i);
                ids[i] = androidx.core.view.ViewCompat.addAccessibilityAction(cell,
                    context.getString(moveActionLabel(action)),
                    (view, arguments) -> performMoveAction(id, action));
            }
            moveActionCells.put(cell, ids);
        }
    }

    private static int moveActionLabel(@NonNull HomeMoveActions.Action action) {
        switch (action) {
            case PREVIOUS_PAGE: return R.string.home_action_previous_page;
            case NEXT_PAGE: return R.string.home_action_next_page;
            case ADD_TO_DOCK: return R.string.home_action_add_to_dock;
            default: return R.string.home_action_remove;
        }
    }

    private void clearMoveActions() {
        for (Map.Entry<View, int[]> marked : moveActionCells.entrySet()) {
            for (int id : marked.getValue()) {
                if (id != View.NO_ID) {
                    androidx.core.view.ViewCompat.removeAccessibilityAction(marked.getKey(), id);
                }
            }
        }
        moveActionCells.clear();
    }

    /** Runs {@code action} on item {@code appWidgetId}; false when it was refused. */
    boolean performMoveAction(int appWidgetId, @NonNull HomeMoveActions.Action action) {
        if (destroyed || (edit != null && edit.lifted)) return false;
        switch (action) {
            case PREVIOUS_PAGE: return moveByAction(appWidgetId, -1);
            case NEXT_PAGE: return moveByAction(appWidgetId, 1);
            case ADD_TO_DOCK: return dockByAction(appWidgetId);
            default: return removeByAction(appWidgetId);
        }
    }

    /**
     * Moves the item one page over, to the nearest free cell there or a new page after the last
     * ({@link HomeMoveActions#landing}), and says which page it is on now.
     */
    private boolean moveByAction(int appWidgetId, int direction) {
        if (refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT)) return false;
        LauncherWidgetRepository repository = widgets.repository();
        LauncherWidgetRecord record = repository.get(appWidgetId);
        if (record == null) return false;
        if (edit != null && edit.appWidgetId == appWidgetId) exitEditMode();
        HomeItemPlacementPolicy.Choice choice = HomeMoveActions.landing(
            repository.gridDefinition(), repository.pageCount(), record, direction,
            repository::recordsOnPage);
        if (choice == null) {
            String message = pane.getContext().getString(R.string.widget_no_room_on_page);
            pane.showNotice(message);
            pane.announceForAccessibility(message);
            return false;
        }
        if (choice.appendsPage && repository.addPage() < 0) {
            pane.showNotice(messageFor(LauncherWidgetHostController.AddResult.STORAGE_FAILURE));
            return false;
        }
        ItemWriter writer = homeWriter();
        boolean moved = writer.commit(new ItemCommand.Move(homeItems().itemIdOf(appWidgetId),
                homeItems().place(choice.page, choice.cell)),
            pane.getContext().getString(R.string.home_item_moved), this::homeUndone).done();
        if (!moved) {
            trimPages();
            pane.showNotice(messageFor(LauncherWidgetHostController.AddResult.STORAGE_FAILURE));
            return false;
        }
        // The page it left may be empty now, which shifts the page numbers: ask where it is.
        trimPages();
        LauncherWidgetRecord landed = repository.get(appWidgetId);
        if (landed != null) currentPage = landed.page;
        clampCurrentPage();
        render();
        if (landed != null) {
            pane.announceForAccessibility(pane.getContext().getString(
                R.string.home_item_moved_to_page, landed.page + 1));
        }
        return true;
    }

    /**
     * The drop on the dock without a finger: moved, not copied, so no Undo follows an app; a
     * folder goes after the last pin as the same folder, with an Undo that brings it back.
     */
    private boolean dockByAction(int appWidgetId) {
        if (refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT)) return false;
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        ItemTarget dock = host.dockTarget();
        Payload payload = record == null ? null : payloadOf(record);
        if (dock == null || payload == null || payload.kind() == Payload.Kind.SHORTCUT
            || payload.kind() == Payload.Kind.WIDGET) return false;
        ItemTarget.Landing landing = dock.landingAt(payload);
        if (landing == null) return false;
        ItemTarget.Dropped dropped = dock.drop(payload, landing);
        dock.leave();
        if (!dropped.taken) return false;
        if (edit != null && edit.appWidgetId == appWidgetId) exitEditMode();
        takeOffHome(appWidgetId, null, false, record.isFolder() ? dropped.takeBack : null);
        pane.announceForAccessibility(pane.getContext().getString(R.string.home_item_added_to_dock));
        return true;
    }

    /**
     * Remove: an app, folder or shortcut goes with the Undo a drop on the Remove target gives; a
     * widget goes as the edit chrome's remove does, after the host's confirmation.
     */
    private boolean removeByAction(int appWidgetId) {
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        if (record == null) return false;
        if (record.isApp() || record.isFolder() || record.isShortcut()) {
            if (refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT)) return false;
            removeFromHomeByMenu(appWidgetId);
            return true;
        }
        if (refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT)) return false;
        if (edit != null && edit.appWidgetId == appWidgetId) exitEditMode();
        host.confirmWidgetRemoval(appWidgetId, () -> widgets.removeWidget(appWidgetId));
        return true;
    }

    /** Takes the "Add to moving items" action off every cell that has it. */
    private void clearStackActions() {
        for (Map.Entry<View, Integer> marked : stackActionCells.entrySet()) {
            androidx.core.view.ViewCompat.removeAccessibilityAction(marked.getKey(),
                marked.getValue());
        }
        stackActionCells.clear();
    }

    /**
     * A stack of more than one is let go ({@link HomeMultiPick}): on the dock its apps are pinned
     * in pick order; on an app or folder, when every item is an app, they join it; on a cell they
     * are laid out from there; anywhere else (a cancel, the Remove or Uninstall target, off the
     * grid) every item flies back. One write, and a Home drop offers one Undo for all of it.
     */
    private void endStackDrop(boolean canceled) {
        HomeMultiPick held = stack;
        LauncherWidgetRepository repository = widgets.repository();
        syncNewPageCue(null);
        boolean overTarget = edit.dropTarget >= 0;
        hideDropTargets();
        pane.removeCallbacks(edgeFlip);
        edit.turn.edgeDirection = 0;
        int appWidgetId = edit.appWidgetId;
        boolean lifted = edit.lifted;
        SafeLauncherAppWidgetHostView hostView = safeHostViewFor(appWidgetId);
        if (hostView != null) hostView.endDeferringUpdates();
        boolean overDock = edit.overDock;
        edit.overDock = false;
        ItemTarget dock = host.dockTarget();
        LauncherWidgetRecord mergeTarget = edit.mergeTargetId == 0 ? null
            : repository.get(edit.mergeTargetId);
        boolean mergeArmed = mergeTarget != null
            && SystemClock.uptimeMillis() - edit.mergeSince >= HomeFolderPolicy.MERGE_HOVER_MS;
        clearMergeTarget();
        WidgetEditPolicy.Candidate candidate = edit.moveCandidate;
        int page = edit.turn.page;
        edit.moveCandidate = null;
        edit.dragStartBounds = null;
        edit.turn.createdPage = -1;
        clearDisplacementPreview(false);
        pane.widgetEditOverlay().clearRefusal();
        boolean moved = false;
        boolean undoable = false;
        if (!canceled && overDock && dock != null) {
            moved = dropStackOnDock(held, dock);
        } else {
            if (overDock && dock != null) dock.leave();
            if (!canceled && mergeArmed && held.canMergeInto(mergeTarget, folderCapacity)) {
                moved = mergeStack(held, mergeTarget);
                undoable = moved;
            } else if (!canceled && !overTarget && candidate != null) {
                HomeMultiPick.Layout layout = held.layout(repository.gridDefinition(),
                    repository.pageCount(), page, candidate.rect.left, candidate.rect.top,
                    repository::recordsOnPage);
                moved = moveStack(layout, held.items().size());
                undoable = moved;
            }
        }
        endStack();
        if (lifted) returnDraggedCell(appWidgetId);
        trimPagesUnderDrop();
        LauncherWidgetRecord landed = repository.get(appWidgetId);
        if (landed != null) currentPage = landed.page;
        else if (mergeTarget != null && undoable) {
            LauncherWidgetRecord folder = repository.get(mergeTarget.appWidgetId);
            if (folder != null) currentPage = folder.page;
        }
        clampCurrentPage();
        if (edit != null) edit.turn.page = currentPage;
        WidgetEditOverlayView overlay = pane.widgetEditOverlay();
        overlay.setDragging(false);
        overlay.setGhostBounds(null);
        render();
        if (iconLiftSession || landed == null) exitEditMode(false);
        if (lifted) {
            Rect home = landed != null && landed.page == currentPage ? paneBounds(landed.cell)
                : null;
            pane.widgetDragLayer().drop(home, !host.reducedMotion());
        }
        if (moved && undoable && !iconLiftSession) publishEditChanges();
    }

    /**
     * A multi-pick drop's moves as one command of the one writer, its new pages added first: one
     * write and, from a lifted stack, one Undo. Pages left empty are the caller's to trim.
     */
    private boolean moveStack(@NonNull HomeMultiPick.Layout layout, int count) {
        LauncherWidgetRepository repository = widgets.repository();
        while (repository.pageCount() < layout.pageCount) {
            if (repository.addPage() < 0) return false;
        }
        ItemWriter writer = homeWriter();
        HomeItemBackend items = homeItems();
        List<ItemCommand.Move> moves = new ArrayList<>();
        List<ItemCommand> parts = new ArrayList<>();
        List<DockPick> offDock = new ArrayList<>();
        HomeMultiPick held = stack;
        for (HomeMultiPick.Placement placement : layout.placements) {
            HomeMultiPick.Item fromDock = dockItemOf(held, placement.id);
            DockPick pick = fromDock == null ? null : dockPicks.get(fromDock.dockKey);
            com.termux.app.launcher.model.AppRef app = fromDock == null ? null
                : fromDock.origin.appRef();
            if (pick != null && app != null) {
                // A dock pin becomes an icon on Home, in the same write as the Home items move.
                parts.add(new ItemCommand.Add(com.termux.app.launcher.items.LauncherItem
                    .builder(0, com.termux.app.launcher.items.ItemKind.APP,
                        items.place(placement.page, placement.cell))
                    .app(app).title(pick.label()).build()));
                offDock.add(pick);
                continue;
            }
            if (repository.get(placement.id) == null) continue;
            moves.add(new ItemCommand.Move(items.itemIdOf(placement.id),
                items.place(placement.page, placement.cell)));
        }
        ItemCommand command = new ItemCommand.MoveAll(moves);
        if (!parts.isEmpty()) {
            parts.add(0, command);
            command = new ItemCommand.Batch(parts);
        }
        ItemWriter.Undone undone = offDock.isEmpty() ? this::homeUndone : result -> {
            homeUndone(result);
            // Home let the icons go first: the pins go back, so no app is doubled.
            for (DockPick pick : offDock) pick.putBack();
        };
        boolean done = (iconLiftSession
            ? writer.commit(command, pane.getContext().getString(R.string.home_multi_pick_moved,
                count), undone)
            : writer.commitQuiet(command)).done();
        if (done && !offDock.isEmpty()) {
            for (java.util.Iterator<DockPick> it = dockPicks.values().iterator(); it.hasNext(); ) {
                DockPick pick = it.next();
                if (!offDock.contains(pick)) continue;
                it.remove();
                pick.unpin();
            }
            onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
        }
        return done;
    }

    /** The item of {@code held} picked off the dock with id {@code id}, or null. */
    @Nullable
    private static HomeMultiPick.Item dockItemOf(@Nullable HomeMultiPick held, int id) {
        if (held == null) return null;
        for (HomeMultiPick.Item item : held.items()) {
            if (item.id() == id && item.fromDock()) return item;
        }
        return null;
    }

    /**
     * A stack let go on the icon or folder {@code target}: every picked app joins it, target
     * first, as one command of the one writer (one Undo from a lifted stack). Named after the
     * target, as a single drop names it ({@link HomeFolderPolicy#newFolderName}); onto a folder,
     * its name stays.
     */
    private boolean mergeStack(@NonNull HomeMultiPick held, @NonNull LauncherWidgetRecord target) {
        List<HomeMultiPick.Item> picked = held.items();
        if (picked.isEmpty()) return false;
        String title = target.isFolder() ? target.folderName()
            : HomeFolderPolicy.newFolderName(HomeFolderPolicy.entryOf(target),
                folderFallbackName());
        ItemWriter writer = homeWriter();
        HomeItemBackend items = homeItems();
        int targetId = items.itemIdOf(target.appWidgetId);
        List<ItemCommand> merges = new ArrayList<>(picked.size());
        for (HomeMultiPick.Item item : picked) {
            merges.add(new ItemCommand.Merge(items.itemIdOf(item.id()), targetId, title));
        }
        ItemCommand.Batch command = new ItemCommand.Batch(merges);
        return (iconLiftSession
            ? writer.commit(command, pane.getContext().getString(R.string.dock_item_into_folder),
                this::homeUndone)
            : writer.commitQuiet(command)).done();
    }

    /**
     * A stack let go over the dock ({@link ItemTarget}): the dock pins its apps and folders in pick
     * order, and those leave Home as one write; widgets, shortcuts and apps the dock has already
     * fly back. One Undo puts them back on Home and has the dock give its pins back.
     */
    private boolean dropStackOnDock(@NonNull HomeMultiPick held, @NonNull ItemTarget dock) {
        List<HomeMultiPick.Item> picked = held.items();
        List<Payload> parts = new ArrayList<>(picked.size());
        for (HomeMultiPick.Item item : picked) parts.add(payloadOf(item.origin));
        Payload.Stack payload = new Payload.Stack(parts);
        ItemTarget.Landing landing = dock.landing(payload, edit.lastRawX, edit.lastRawY);
        ItemTarget.Dropped dropped = landing == null ? ItemTarget.Dropped.REFUSED
            : dock.drop(payload, landing);
        dock.leave();
        if (!dropped.taken) return false;
        List<Integer> taken = new ArrayList<>(dropped.took.size());
        for (Payload part : dropped.took) {
            int at = parts.indexOf(part);
            if (at >= 0) taken.add(picked.get(at).id());
        }
        if (moveOffHomeToDock(taken, dropped.takeBack)) return true;
        // Home could not let them go: the dock gives its copies back, so none is doubled.
        if (dropped.takeBack != null) dropped.takeBack.takeBack();
        return false;
    }

    /**
     * Items {@code keys}, now pinned on the dock, leave Home as one write of the one writer. With
     * {@code dockBack} it offers one Undo ("Added to dock") that puts them back on Home first and
     * only then has the dock give its pins back; when the dock has moved them on since, Home lets
     * its copies go again, so nothing is lost nor doubled. False, nothing changed, when Home
     * refused.
     */
    private boolean moveOffHomeToDock(@NonNull List<Integer> keys,
                                      @Nullable ItemTarget.Dropped.TakeBack dockBack) {
        return moveOffHomeToDock(keys, dockBack, null);
    }

    /**
     * {@link #moveOffHomeToDock(List, ItemTarget.Dropped.TakeBack)}; an app carried out of a
     * folder ({@code carriedFrom}, Home before the carry) is offered back into the folder.
     */
    private boolean moveOffHomeToDock(@NonNull List<Integer> keys,
                                      @Nullable ItemTarget.Dropped.TakeBack dockBack,
                                      @Nullable com.termux.app.launcher.items.ItemSnapshot carriedFrom) {
        if (keys.isEmpty()) return false;
        LauncherWidgetRepository repository = widgets.repository();
        ItemWriter writer = homeWriter();
        HomeItemBackend items = homeItems();
        List<ItemCommand> removes = new ArrayList<>(keys.size());
        int viewing = currentPage;
        int pages = repository.pageCount();
        boolean before = false;
        for (int key : keys) {
            LauncherWidgetRecord record = repository.get(key);
            if (record == null) continue;
            if (record.page < viewing) before = true;
            removes.add(new ItemCommand.Remove(items.itemIdOf(key)));
        }
        if (removes.isEmpty()) return false;
        ItemWriter.Result removed = writer.commitQuiet(removes.size() == 1 ? removes.get(0)
            : new ItemCommand.Batch(removes));
        if (!removed.done()) return false;
        onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.REMOVED);
        if (before && repository.pageCount() < pages) {
            // A page before the one on screen went: the page on screen keeps its place.
            currentPage = Math.max(0, viewing - (pages - repository.pageCount()));
            clampCurrentPage();
            render();
        }
        ItemCommand.Restore inverse = removed.inverse;
        if (dockBack == null || inverse == null) return true;
        android.content.Context context = pane.getContext();
        if (carriedFrom != null) {
            offerCarriedBack(carriedFrom, context.getString(R.string.home_item_added_to_dock),
                false, dockBack);
            return true;
        }
        ItemUndo.shared().offer(new ItemUndoNotices(context),
            context.getString(R.string.home_item_added_to_dock), false, () -> {
                if (destroyed) return false;
                ItemWriter home = homeWriter();
                ItemWriter.Result back = home.commitQuiet(inverse);
                if (!back.done()) return false;
                if (!dockBack.takeBack()) {
                    // The dock moved them on since: Home lets its copies go, nothing changed.
                    ItemCommand.Restore again = back.inverse;
                    if (again != null) home.commitQuiet(again);
                    onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.REMOVED);
                    return false;
                }
                onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
                homeUndone(back);
                return true;
            });
        return true;
    }

    /** What Home record {@code record} is when carried ({@link Payload}). */
    @NonNull
    private static Payload payloadOf(@NonNull LauncherWidgetRecord record) {
        com.termux.app.launcher.model.AppRef app = record.isApp() ? record.appRef() : null;
        if (app != null) return new Payload.App(app);
        if (record.isFolder()) return new Payload.Folder(dockFolderOf(record));
        if (record.isShortcut()) return new Payload.Shortcut(record.appWidgetId);
        return new Payload.Widget(record.appWidgetId);
    }

    /**
     * What the dragged item is when carried, made once per drag (and again when the stack grows),
     * so hovering makes nothing per frame.
     */
    @NonNull
    private Payload dragPayload(@NonNull LauncherWidgetRecord record) {
        int size = stack == null ? 0 : stack.items().size();
        Payload held = edit.payload;
        if (held != null && edit.payloadId == record.appWidgetId && edit.payloadStack == size) {
            return held;
        }
        Payload made;
        if (stack != null) {
            List<Payload> parts = new ArrayList<>(size);
            for (HomeMultiPick.Item item : stack.items()) parts.add(payloadOf(item.origin));
            made = new Payload.Stack(parts);
        } else {
            made = payloadOf(record);
        }
        edit.payload = made;
        edit.payloadId = record.appWidgetId;
        edit.payloadStack = size;
        return made;
    }

    /**
     * The folder popup's reorder through the one writer: app {@code stableId} to {@code toIndex}
     * in folder {@code folderId}, with the Undo. True when it is there (or already was).
     */
    private boolean moveInHomeFolder(int folderId, @NonNull String stableId, int toIndex) {
        ItemWriter writer = homeWriter();
        HomeItemBackend items = homeItems();
        int member = items.memberIdOf(folderId, stableId);
        if (member == 0 || toIndex < 0) return false;
        ItemWriter.Result result = writer.commit(new ItemCommand.Move(member,
                new com.termux.app.launcher.items.Place.Folder(items.itemIdOf(folderId), toIndex)),
            pane.getContext().getString(R.string.home_item_moved), this::homeUndone);
        return result.done() || result.status == ItemWriter.Status.UNCHANGED;
    }

    /** The name a folder takes when its first app has no label. */
    @NonNull private String folderFallbackName() {
        return pane.getContext().getString(R.string.home_folder_default_name);
    }

    /** The folder popup's look when the host lends none: light ink on the default glass. */
    private static final com.termux.app.launcher.popup.AnchoredMenuTheme PLAIN_MENU_THEME =
        new com.termux.app.launcher.popup.AnchoredMenuTheme() {
            @Override public int opacityPercent() { return 85; }
            @Override public boolean blurEnabled() { return false; }
            @Override public int blurRadiusDp() { return 0; }
        };

    /** Home's long-press sheet's Remove page: the page on screen goes, if it may. */
    public void removeCurrentPage() {
        menuRemovePage();
    }

    void menuRemovePage() {
        // The sheet offers it only for an empty page, and asks nothing: a page that has gained
        // something since is not taken away from here (Edit pages asks first).
        if (itemsOnPage(currentPage) > 0) return;
        removePage(currentPage);
    }

    /** How many things page {@code page} holds: widgets, icons and folders. */
    public int itemsOnPage(int page) {
        return widgets.repository().recordsOnPage(page).size();
    }

    /**
     * What Overview's card for Home page {@code pageId} is drawn from: the grid and each item's
     * cells and kind, nothing of the items' own artwork. Null when the page is not there.
     */
    @Nullable
    public com.termux.app.overview.CardFacts.Home overviewFacts(int pageId) {
        LauncherWidgetRepository repository = widgets.repository();
        int index = repository.indexOfPage(pageId);
        if (index < 0) return null;
        WidgetGridDefinition grid = repository.gridDefinition();
        List<com.termux.app.overview.CardFacts.Cell> cells = new java.util.ArrayList<>();
        for (LauncherWidgetRecord record : repository.recordsOnPage(index)) {
            com.termux.app.overview.CardFacts.CellKind kind = record.isFolder()
                ? com.termux.app.overview.CardFacts.CellKind.FOLDER
                : record.kind == LauncherWidgetRecord.Kind.APP
                    || record.kind == LauncherWidgetRecord.Kind.SHORTCUT
                    ? com.termux.app.overview.CardFacts.CellKind.ICON
                    : com.termux.app.overview.CardFacts.CellKind.WIDGET;
            cells.add(new com.termux.app.overview.CardFacts.Cell(record.cell.left,
                record.cell.top, record.cell.right, record.cell.bottom, kind));
        }
        return new com.termux.app.overview.CardFacts.Home(grid.rows, grid.columns, cells);
    }

    /** How many apps the folders on page {@code page} hold between them. */
    public int folderAppsOnPage(int page) {
        int apps = 0;
        for (LauncherWidgetRecord record : widgets.repository().recordsOnPage(page)) {
            if (record.isFolder()) apps += record.folderApps().size();
        }
        return apps;
    }

    /**
     * Edit pages: the page with id {@code pageId} moves to position {@code toIndex} with
     * everything on it. The page on screen follows its page; what else names a page (the floats)
     * follows the Home pages' order through the wall's page store.
     */
    public boolean movePage(int pageId, int toIndex) {
        if (refusedWhileLocked(HomeLayoutLock.Edit.EDIT_PAGES)) return false;
        LauncherWidgetRepository repository = widgets.repository();
        int from = repository.indexOfPage(pageId);
        int count = repository.pageCount();
        if (from < 0 || !com.termux.app.launcher.home.HomePageEdits.canMove(count, from, toIndex)) {
            return false;
        }
        int viewingId = repository.pageIdAt(currentPage);
        if (!repository.movePage(from, toIndex)) return false;
        int viewing = repository.indexOfPage(viewingId);
        if (viewing >= 0) currentPage = viewing;
        render();
        return true;
    }

    /**
     * Edit pages: the page with id {@code pageId} goes, and with it every widget, icon and folder
     * on it (the caller has asked first when it held any); a widget's allocation is given back as
     * its own removal does. Never the last page. False when the page could not be taken away.
     */
    public boolean removePage(int pageId) {
        if (refusedWhileLocked(HomeLayoutLock.Edit.EDIT_PAGES)) return false;
        LauncherWidgetRepository repository = widgets.repository();
        int page = repository.indexOfPage(pageId);
        int count = repository.pageCount();
        if (!com.termux.app.launcher.home.HomePageEdits.canRemove(count) || page < 0) return false;
        WidgetAddTransaction waiting = repository.pending();
        if (waiting != null && waiting.page == page) {
            // A widget is on its way to this page (its app's setup is open): it stays.
            pane.showNotice(pane.getContext().getString(R.string.home_pages_editor_remove_pending));
            return false;
        }
        if (pane.widgetEditActive()) exitEditMode();
        dismissFolderPopup();
        int viewingId = repository.pageIdAt(currentPage);
        int viewingWas = currentPage;
        int left = blankPageLeftBy(page);
        int leftId = left < 0 ? -1 : repository.pageIdAt(left);
        // Each removal below trims, and with that page gone this one would be Home's last.
        boolean stands = left < 0 || setFresh(left, true);
        boolean removed = stands && removeWithItems(pageId);
        if (stands && left >= 0) setFresh(repository.indexOfPage(leftId), false);
        if (!removed) {
            pane.showNotice(messageFor(LauncherWidgetHostController.AddResult.STORAGE_FAILURE));
            render();
            return false;
        }
        releaseLoneWaitingPage();
        int viewing = repository.indexOfPage(viewingId);
        // The page on screen keeps its place; when it was the one removed, the page now in its place.
        currentPage = viewing >= 0 ? viewing : viewingWas;
        clampCurrentPage();
        render();
        return true;
    }

    /** Page {@code pageId} goes, its items first; false when the store refused, with what is left on it. */
    private boolean removeWithItems(int pageId) {
        LauncherWidgetRepository repository = widgets.repository();
        for (LauncherWidgetRecord record : repository.recordsOnPage(repository.indexOfPage(pageId))) {
            // Stop where the store refused. What did go has been trimmed with its removals;
            // the page stays with what is left on it.
            if (widgets.removeWidget(record.appWidgetId)
                    == LauncherWidgetHostController.AddResult.REMOVE_FAILED) return false;
        }
        // A page emptied by those removals went with its last widget, and the trim that took it
        // is done; a page added by hand is still there and goes now.
        int now = repository.indexOfPage(pageId);
        return now < 0 || repository.removePage(now);
    }

    /** The page Home is left with once {@code page} goes, when the others are all blank and none was added by hand; or -1. */
    private int blankPageLeftBy(int page) {
        LauncherWidgetRepository repository = widgets.repository();
        int left = -1;
        for (int other = 0; other < repository.pageCount(); other++) {
            if (other == page) continue;
            if (repository.freshPages().contains(other) || !repository.recordsOnPage(other).isEmpty()) return -1;
            if (left < 0) left = other;
        }
        return left;
    }

    /** Has trims leave blank page {@code page} standing, as one added by hand, or no more; false when nothing was saved. */
    private boolean setFresh(int page, boolean fresh) {
        LauncherWidgetRepository repository = widgets.repository();
        java.util.Set<Integer> pages = new java.util.LinkedHashSet<>(repository.freshPages());
        if (page < 0 || !(fresh ? pages.add(page) : pages.remove(page))) return false;
        return repository.setPages(repository.pageCount(), pages);
    }

    /** What page {@code pageId} holds, as it stands (the pages view keeps it before a removal). */
    @NonNull
    public List<LauncherWidgetRecord> recordsOfPage(int pageId) {
        int page = widgets.repository().indexOfPage(pageId);
        return page < 0 ? new ArrayList<>() : new ArrayList<>(widgets.repository().recordsOnPage(page));
    }

    /**
     * The pages view's Undo of a removal: {@code records}, kept from the removed page, go on page
     * {@code pageId} at their cells. An app's widget never comes back (its id went back to Android
     * with the removal), so such a record is refused whole; a key taken since is given a new one.
     */
    public boolean putBackOnPage(int pageId, @NonNull List<LauncherWidgetRecord> records) {
        if (refusedWhileLocked(HomeLayoutLock.Edit.EDIT_PAGES)) return false;
        LauncherWidgetRepository repository = widgets.repository();
        int page = repository.indexOfPage(pageId);
        if (page < 0) return false;
        // New keys come from below every key the store and the batch hold, one each.
        int free = repository.allocateBuiltinId();
        for (LauncherWidgetRecord was : records) free = Math.min(free, was.appWidgetId - 1);
        List<LauncherWidgetRecord> batch = new ArrayList<>(records.size());
        for (LauncherWidgetRecord was : records) {
            if (was.kind == LauncherWidgetRecord.Kind.APP_WIDGET) return false;
            int id = repository.get(was.appWidgetId) == null ? was.appWidgetId : free--;
            batch.add(HomeItemUndo.rekeyed(was, id).withPage(page));
        }
        if (!batch.isEmpty() && !repository.putRecords(batch)) return false;
        render();
        return true;
    }

    /** Whether the drag under way made a page for what it carries, empty until it lands. */
    private boolean dragMadePage() {
        return carry != null && carry.turn.createdPage >= 0 || appDrop != null && appDrop.turn.createdPage >= 0;
    }

    /** Takes away every empty page ({@link LauncherWidgetRepository#trimEmptyPages}). */
    private void trimPages() {
        widgets.repository().trimEmptyPageIds();
    }

    /**
     * {@link #trimPages} as a drop settles, its dragged item back in the grid. The wall owns Home's
     * pages and turns Home as one goes; that render waits for the drop's own, which draws the page
     * the item settled on. Drawn now, the item is not on it and the session would end. The caller
     * renders after this.
     */
    private void trimPagesUnderDrop() {
        dropSettling = true;
        try {
            trimPages();
        } finally {
            dropSettling = false;
        }
    }

    /** Home's items, read through the one writer's backend over Home's records. */
    @NonNull
    private HomeItemBackend homeItems() {
        if (homeItems == null) homeItems = new HomeItemBackend(widgets.repository());
        return homeItems;
    }

    /**
     * The one writer over Home, at the folder size the settings give now. Its Undo is the shared
     * one ({@link ItemUndo#shared}), so a Home Undo replaces the dock's and the dock's Home's.
     * Read once before naming items by id, so every record has the id it goes by.
     */
    @NonNull
    private ItemWriter homeWriter() {
        ItemWriter writer = new ItemWriter(homeItems(),
            ItemRules.Capacities.withHomeSetting(folderCapacity), ItemUndo.shared(),
            new ItemUndoNotices(pane.getContext()));
        writer.snapshot();
        return writer;
    }

    /** A Home Undo put things back: Home turns to the page it put them on. */
    private void homeUndone(@NonNull ItemWriter.Result result) {
        if (destroyed) return;
        if (edit != null) exitEditMode();
        LauncherWidgetRepository repository = widgets.repository();
        for (Container container : result.touched) {
            if (container.type != Container.Type.HOME_PAGE) continue;
            int page = repository.indexOfPage(container.id);
            if (page < 0 || repository.recordsOnPage(page).isEmpty()) continue;
            currentPage = page;
            break;
        }
        trimPages();
        clampCurrentPage();
        render();
    }

    /** Edit pages' Add page: an empty page after the last, kept until something lands on it. */
    public int addPage() {
        if (refusedWhileLocked(HomeLayoutLock.Edit.ADD_PAGE)) return -1;
        int appended = widgets.repository().addFreshPage();
        if (appended >= 0) render();
        return appended;
    }

    private void relayEditorFocus(@Nullable View editor) {
        if (editor != null) {
            editorFocusActive = true;
            host.onWidgetEditorFocused(editor);
        } else if (editorFocusActive) {
            editorFocusActive = false;
            host.onWidgetEditorClosed();
        }
    }

    /**
     * Whether Home's picker, when up, is one of the bar's sheets in the Back order: only while
     * Home is in front. A Workspace in front hides Home, so its Back, keys and Enter are its own.
     */
    public static boolean trmxPickerHoldsBack(boolean pickerOpen, boolean homeInFront) {
        return pickerOpen && homeInFront;
    }

    /**
     * Whether a place committed in front puts Home's open picker away: a Workspace does, as it hides
     * Home; Home again (the same place committed anew included) leaves it up.
     */
    public static boolean closesOnFrontCommitted(boolean homeCommitted, boolean pickerOpen) {
        return pickerOpen && !homeCommitted;
    }

    /** Whether the widget picker is up over Home. */
    public boolean isPickerOpen() {
        return pane.picker().isOpen();
    }

    /** Puts the picker away as Back does; false when it was not up (Trmx's Back order, SHEET). */
    public boolean closePicker() {
        return pane.onBackPressed();
    }

    /** Takes the picker off at once, with no motion (an exit that takes every sheet). */
    public void closePickerNow() {
        if (pane.picker().isOpen()) pane.picker().closeImmediate();
    }

    /** The package the open picker is narrowed to, or null for every app. */
    @Nullable private String pickerPackageFilter;

    public void openPicker() {
        openPicker(null);
    }

    /** Opens the picker listing only {@code packageName}'s widgets; null lists every app's. */
    public void openPicker(@Nullable String packageName) {
        if (refusedWhileLocked(HomeLayoutLock.Edit.ADD_ITEM)) return;
        pickerPackageFilter = packageName;
        // Built-in widgets need nothing from the platform, so the picker opens even where app
        // widgets are unsupported; the catalogue simply lists the launcher's own.
        pane.picker().setReducedMotion(host.reducedMotion());
        pane.picker().open(); pane.raisePicker(); pane.picker().showLoading();
        if (pane.grid().getWidth() == 0 || pane.grid().getHeight() == 0) {
            pane.grid().post(this::loadCatalog);
        } else loadCatalog();
    }

    private void loadCatalog() {
        if (!pane.picker().isOpen()) return;
        WidgetGridMetrics metrics = pane.grid().metrics();
        catalog.load(metrics,
            new WidgetProviderCatalogLoader.Callback() {
                @Override public void onCatalogSections(long generation,
                                                        @NonNull List<WidgetAppGroup> sections) {
                    if (pane.picker().isOpen()) pane.picker().showSections(
                        WidgetCatalogFilter.onlyPackage(sections, pickerPackageFilter));
                }
                @Override public void onCatalog(long generation,
                                                @NonNull List<WidgetAppGroup> groups) {
                    if (!pane.picker().isOpen()) return;
                    pane.picker().adapter().setFitPredicate(WidgetPaneController.this::fitsGrid);
                    pane.picker().showCatalog(
                        WidgetCatalogFilter.onlyPackage(groups, pickerPackageFilter));
                }
            });
    }

    /**
     * Whether the widget fits the grid at all. A page with no room left is not this: the widget can
     * still be held and carried to another page, so its card stays live. Only a span larger than
     * the whole grid shuts the card, since no page anywhere could take it.
     */
    private boolean fitsGrid(@NonNull WidgetProviderItem item) {
        if (!item.fits || item.columnSpan <= 0 || item.rowSpan <= 0) return false;
        WidgetGridDefinition grid = widgets.repository().gridDefinition();
        return item.columnSpan <= grid.columns && item.rowSpan <= grid.rows;
    }

    private void selectProvider(@NonNull WidgetProviderItem item) {
        LauncherWidgetRepository repository = widgets.repository();
        long revision = repository.revision();
        // New widgets always land on the page the user is looking at.
        WidgetGridPlacementPolicy.Result placement = WidgetGridPlacementPolicy.findPlacement(
            repository.gridDefinition(), repository.recordsOnPage(currentPage),
            item.columnSpan, item.rowSpan);
        if (placement.outcome == WidgetGridPlacementPolicy.Outcome.NO_CONTIGUOUS_SPACE) {
            // It fits the grid, just not this page: the sheet stays up and says how to carry it.
            pane.picker().showNoRoomOnPage();
            return;
        }
        if (placement.outcome != WidgetGridPlacementPolicy.Outcome.PLACED) {
            pane.picker().adapter().setFitPredicate(this::fitsGrid);
            pane.picker().showNoSpace(item.columnSpan, item.rowSpan, repository.gridDefinition());
            return;
        }
        LauncherWidgetHostController.AddResult result = beginAddAt(item, placement.rect,
            currentPage, revision);
        if (result == LauncherWidgetHostController.AddResult.STARTED) {
            awaitingExternal = true; pane.picker().close();
        } else if (result == LauncherWidgetHostController.AddResult.READY) {
            pane.picker().close(); render(); liveOrigin = null;
        } else if (result == LauncherWidgetHostController.AddResult.NO_SPACE) {
            // The span fitted the grid a moment ago, so it is the page that filled up.
            pane.picker().adapter().setFitPredicate(this::fitsGrid);
            pane.picker().showNoRoomOnPage();
        } else {
            pane.showNotice(messageFor(result)); liveOrigin = null;
        }
    }

    /**
     * Binds {@code item} into a cell that has already been chosen, on {@code page}. A tap chooses
     * the first free cell and a carried widget chooses the cell under the finger; from here on
     * there is one add, with one set of initial options and one transaction.
     */
    @NonNull
    private LauncherWidgetHostController.AddResult beginAddAt(@NonNull WidgetProviderItem item,
                                                              @NonNull WidgetCellRect rect,
                                                              int page, long revision) {
        return beginAddAt(item, rect, page, revision, 0);
    }

    /** As above, standing in for {@code replacesId} (0 for none), which keeps its cell until the add commits. */
    @NonNull
    private LauncherWidgetHostController.AddResult beginAddAt(@NonNull WidgetProviderItem item,
                                                              @NonNull WidgetCellRect rect,
                                                              int page, long revision, int replacesId) {
        if (item.info == null) {
            // One of the launcher's own: a single durable write, no consent, no configure.
            if (item.builtinKind == null) return LauncherWidgetHostController.AddResult.FAILED;
            return widgets.addBuiltin(item.builtinKind, rect, page, revision,
                builtins.initialConfig(item.builtinKind), replacesId);
        }
        Rect bounds = pane.grid().metrics().boundsFor(rect);
        // The first options describe the same area the grid will report once the cell is laid
        // out: inside the cell's gutter and the framework's own widget padding. Sizing the bind
        // to the bare cell told the provider it had room it would never get.
        Rect padding = hostPadding(item.info);
        int gutter = WidgetCellView.gutterPx(pane.getResources());
        Bundle options = initialOptions(
            bounds.width() - 2 * gutter - padding.left - padding.right,
            bounds.height() - 2 * gutter - padding.top - padding.bottom);
        liveOrigin = UUID.randomUUID().toString();
        host.captureWidgetSurfaceOrigin();
        return widgets.beginAdd(item.info, rect, page, revision, options, liveOrigin, replacesId);
    }

    /** The padding the framework's host view will put around this provider's widget. */
    @NonNull private Rect hostPadding(@NonNull AppWidgetProviderInfo info) {
        try {
            return AppWidgetHostView.getDefaultPaddingForWidget(pane.getContext(), info.provider,
                null);
        } catch (RuntimeException exception) {
            return new Rect();
        }
    }

    @NonNull private Bundle initialOptions(int width, int height) {
        WidgetSizeOptionsPolicy.Result calculated = WidgetSizeOptionsPolicy.calculate(new Bundle(),
            width, height, pane.getResources().getDisplayMetrics().density,
            pane.getResources().getConfiguration().orientation, Build.VERSION.SDK_INT);
        return calculated.options;
    }

    @Override public void onWidgetRepositoryChanged(@NonNull LauncherWidgetHostController.AddResult result) {
        // A widget arrived or left: a page with nothing on it goes with it. A carry that has made
        // a page for the widget in the air keeps it until the carry ends, which trims it then.
        if (!dragMadePage()) trimPages();
        clampCurrentPage();
        render();
        if (result == LauncherWidgetHostController.AddResult.REMOVE_FAILED) {
            pane.showNotice(pane.getContext().getString(R.string.widget_remove_failed));
        }
        // The wall was emptied because nothing on it could be reconnected. One sentence for the
        // whole wall, and the reconciliation that emptied it cannot say this twice: there is
        // nothing left to lose.
        if (result == LauncherWidgetHostController.AddResult.WALL_RESET) {
            pane.showNotice(pane.getContext().getString(R.string.widget_wall_reset));
        }
        if (awaitingExternal && result != LauncherWidgetHostController.AddResult.IGNORED
            && result != LauncherWidgetHostController.AddResult.STARTED) {
            awaitingExternal = false;
            if (!host.isWidgetSurfaceShowing()) host.restoreWidgetSurfaceOrigin();
            boolean sheetAdd = pendingAdd != null;
            settlePendingAdd(result);
            if (result != LauncherWidgetHostController.AddResult.READY
                && result != LauncherWidgetHostController.AddResult.WALL_RESET) {
                if (sheetAdd) addNotice(messageFor(result));
                else pane.showNotice(messageFor(result));
            }
        }
        if (result != LauncherWidgetHostController.AddResult.IGNORED) liveOrigin = null;
    }

    /** Live widget-edit session; non-null only while the edit chrome owns the pane. */
    private static final class EditState {
        final int appWidgetId;
        final int minColumnSpan, minRowSpan;
        /** The provider's own ceiling on a span, or 0 where it names none. */
        final int maxColumnSpan, maxRowSpan;
        final boolean horizontalResizable, verticalResizable;
        float dragStartRawX, dragStartRawY;
        Rect dragStartBounds;
        WidgetEditPolicy.Candidate moveCandidate;
        WidgetEditPolicy.Candidate resizeCandidate;
        /** The page the move is over, and the turns at the pane's edge that brought it there. */
        final PageTurn turn = new PageTurn();
        /** True once the widget has been taken out of the grid to cross pages. */
        boolean lifted;
        float lastRawX, lastRawY;
        /**
         * The icon or folder the dragged app icon rests over, or 0 for none ({@link
         * HomeFolderPolicy}): released there after the hover, the two merge. No real key is 0.
         */
        int mergeTargetId;
        /** When the rest over {@link #mergeTargetId} began, in uptime milliseconds. */
        long mergeSince;
        /**
         * Whether this drag has put up the Remove and Uninstall targets (an icon or a folder that
         * has travelled), and which of them the finger is over, -1 for none.
         */
        boolean targetsShown;
        int dropTarget = -1;
        /** The dragged app icon is over the dock, which has opened a gap for it. */
        boolean overDock;
        /** What the dock is shown while this drag hovers it ({@link #dragPayload}), and for what. */
        @Nullable Payload payload;
        int payloadId;
        int payloadStack = -1;
        EditState(int appWidgetId, int minColumnSpan, int minRowSpan,
                  int maxColumnSpan, int maxRowSpan,
                  boolean horizontalResizable, boolean verticalResizable) {
            this.appWidgetId = appWidgetId;
            this.minColumnSpan = minColumnSpan;
            this.minRowSpan = minRowSpan;
            this.maxColumnSpan = maxColumnSpan;
            this.maxRowSpan = maxRowSpan;
            this.horizontalResizable = horizontalResizable;
            this.verticalResizable = verticalResizable;
        }
    }

    private EditState edit;

    /**
     * A drag that can turn the page by resting in the pane's edge band: a widget being moved in
     * edit mode, or one carried out of the picker. Both turn pages the same way, so both keep this.
     */
    private static final class PageTurn {
        /** The page the drag is over now: where it started until the finger turns it. */
        int page;
        /** Which edge band the finger is resting in: -1 the leading one, +1 the trailing one. */
        int edgeDirection;
        /** The page this drag made past the end of the run, or -1: one drag makes at most one. */
        int createdPage = -1;
        /**
         * Whether the edge bands count yet. A drag that starts inside a band (a picker card held
         * near the pane's edge, a widget sitting at the grid's edge) arms them only once the
         * finger has been outside a band or has travelled a band's width from where the hold
         * began; otherwise the page turns 350 ms after the hold with the finger never having moved.
         */
        boolean armed;
        float startRawX;

        void start(int startPage, float rawX) {
            page = startPage; edgeDirection = 0; createdPage = -1; armed = false; startRawX = rawX;
        }
    }

    /**
     * Neighbours currently shown pushed aside, appWidgetId to the cell they preview. One drag runs
     * at a time — a widget being moved, a widget being resized, or a widget being carried in from
     * the picker — and all three shuffle the page the same way, so all three preview it from here.
     */
    @NonNull private Map<Integer, WidgetCellRect> previewDisplaced = Collections.emptyMap();

    /**
     * How long a dragged widget rests in an edge band before the page turns under it. The dock's
     * row waits twice as long under a carried icon ({@code DockDropPolicy.EDGE_HOLD_MS}).
     */
    public static final long EDGE_FLIP_DELAY_MS = 350L;
    /** How wide that band is, measured in from the pane's leading and trailing edges. */
    public static final int EDGE_BAND_DP = 24;

    private final Runnable edgeFlip = this::flipDragPage;
    /** A drop is taking away the pages its drag left empty; see {@link #trimPagesUnderDrop}. */
    private boolean dropSettling;
    /** The hover over a merge target has lasted long enough: say so with the ghost. */
    private final Runnable mergeArm = this::armMergeTarget;
    private static final float MERGE_TARGET_SCALE = HomeFolderPolicy.MERGE_TARGET_SCALE;
    private final int[] paneLocation = new int[2];

    /**
     * The layout at one moment of the edit session: where it began (Revert puts it back), and
     * before each change since (Undo puts back the last).
     */
    private static final class EditSnapshot {
        @NonNull final List<LauncherWidgetRecord> records;
        /** Its pages by wall id: one can be moved, taken away or put back under a new one since. */
        @NonNull final List<Integer> pageIds;
        /** Which of those pages were the user's own empty ones, so the cross puts them back too. */
        @NonNull final java.util.Set<Integer> freshPages;
        /** What a Revert put away: going back to it brings back what the visit had added. */
        boolean beforeRevert;
        EditSnapshot(@NonNull List<LauncherWidgetRecord> records, @NonNull List<Integer> pageIds,
                     @NonNull java.util.Set<Integer> freshPages) {
            this.records = records;
            this.pageIds = pageIds;
            this.freshPages = freshPages;
        }

        /** These pages by the ids they have now, after what {@code visit} put back. */
        @NonNull List<Integer> pageIds(@Nullable com.termux.app.overview.PagesJournal visit) {
            List<Integer> now = new ArrayList<>(pageIds.size());
            for (int id : pageIds) now.add(visit == null ? id : visit.homePageNow(id));
            return now;
        }

        /** The id page {@code page} has now; -1 for none. */
        int pageId(int page, @Nullable com.termux.app.overview.PagesJournal visit) {
            if (page < 0 || page >= pageIds.size()) return -1;
            return visit == null ? pageIds.get(page) : visit.homePageNow(pageIds.get(page));
        }

        /** The pages with nothing on them: the user's own, and the one a bare Home has. */
        @NonNull java.util.Set<Integer> emptyPages() {
            java.util.Set<Integer> empty = new java.util.HashSet<>();
            for (int page = 0; page < pageIds.size(); page++) empty.add(page);
            for (LauncherWidgetRecord record : records) empty.remove(record.page);
            return empty;
        }

        /** Whether every widget here holds the settings its card changes as in {@code other}. */
        boolean sameSettings(@NonNull EditSnapshot other) {
            java.util.Map<Integer, LauncherWidgetRecord> theirs = new java.util.HashMap<>();
            for (LauncherWidgetRecord record : other.records) theirs.put(record.appWidgetId, record);
            for (LauncherWidgetRecord mine : records) {
                LauncherWidgetRecord their = theirs.get(mine.appWidgetId);
                if (their != null && settingsDiffer(mine, their)) return false;
            }
            return true;
        }

        /** Whether {@code other} holds every widget on the same page and cells, and the same pages. */
        boolean sameLayout(@NonNull EditSnapshot other) {
            if (!pageIds.equals(other.pageIds) || records.size() != other.records.size()) return false;
            java.util.Map<Integer, LauncherWidgetRecord> theirs = new java.util.HashMap<>();
            for (LauncherWidgetRecord record : other.records) theirs.put(record.appWidgetId, record);
            for (LauncherWidgetRecord mine : records) {
                LauncherWidgetRecord their = theirs.get(mine.appWidgetId);
                if (their == null || their.page != mine.page || !their.cell.equals(mine.cell)) {
                    return false;
                }
            }
            return true;
        }
    }

    @Nullable private EditSnapshot editSnapshot;
    /** Home as the edit mode visit opened on it, for its pages: the visit can change those first. */
    @Nullable private EditSnapshot visitPagesOpened;
    /** The layout before each change the session made, oldest first: Undo takes the last. */
    private final StepStack<EditSnapshot> editHistory = new StepStack<>();
    @Nullable private EditJournal editJournal;

    /**
     * Reports each layout change of an edit session to {@code journal} (the "widgets" domain) and
     * takes Undo and Revert from it. The edit bar's own buttons work as before; the journal skips
     * what they took. The steps are in memory only; an edit mode visit parks them over a rebuilt
     * window ({@link #widgetThings}' park), outside one a rebuilt window starts without them. Null detaches.
     */
    void attachEditJournal(@Nullable EditJournal journal) {
        if (editJournal != null && editJournal != journal) editJournal.unregister(editDomain);
        editJournal = journal;
        if (journal != null) journal.register(editDomain);
    }

    private final EditJournal.Domain editDomain = new EditJournal.Domain() {
        @NonNull @Override public String id() {
            return EditJournal.DOMAIN_WIDGETS;
        }

        @Override public boolean hasStep(long token) {
            return sessionOpen() && editHistory.has(token);
        }

        @Override public boolean undoLast() {
            if (!sessionOpen() || editHistory.isEmpty()) return false;
            return undoEditSession();
        }

        @Override public void undone() {
            if (dragMadePage()) return;
            LauncherWidgetRepository repository = widgets.repository();
            com.termux.app.overview.PagesJournal visit = host.visitPages();
            // An added page that stood in for none is the user's own again with its step.
            java.util.Set<Integer> own = new java.util.HashSet<>(repository.freshPages());
            for (int page = 0; visit != null && page < repository.pageCount(); page++) {
                if (repository.recordsOnPage(page).isEmpty() && visit.takesBack(repository.pageIdAt(page))) own.add(page);
            }
            repository.setPages(repository.pageCount(), own);
            // The blank page Home had for want of another goes once a step has put one back.
            if (repository.pageCount() < 2 || repository.trimEmptyPageIds().isEmpty()) return;
            clampCurrentPage();
            render();
        }

        @Override public boolean revertAsStep() {
            if (!sessionOpen() || editSnapshot == null) return true;
            EditSnapshot before = layoutNow();
            if (!restoreOpening(editSnapshot, true)) return false;
            EditSnapshot after = layoutNow();
            if (!before.sameLayout(after) || !before.sameSettings(after)) {
                before.beforeRevert = true;
                long token = editHistory.push(before);
                if (editJournal != null) editJournal.recorded(editDomain, token);
            }
            publishEditChanges();
            return true;
        }

        @Override public boolean revertAll() {
            // The opening layout is put back whatever the step window still holds.
            if (sessionOpen() && editSnapshot != null) {
                // The steps go only once the store took the layout back: a refusal keeps them.
                // The journal lets go of them, once the pages are back too.
                if (!restoreOpening(editSnapshot, false)) return false;
                publishEditChanges();
            }
            return true;
        }

        @Override public void forget(long token) {
            editHistory.forget(token);
            publishEditChanges();
        }

        @Override public boolean survivesRebuild() {
            // Under edit mode the visit's history is parked over the rebuild (the provider's park).
            return true;
        }
    };
    /** The layout when the gesture under way began; a change once it ends is one step of history. */
    @Nullable private EditSnapshot gestureMark;

    /**
     * The pages {@link #restoreLayout} let stand empty until the pages' own history had its turn, by
     * wall id: the store counts them as the user's own, and they are not.
     */
    @NonNull private java.util.Set<Integer> waitingPages = java.util.Collections.emptySet();

    @NonNull private EditSnapshot layoutNow() {
        LauncherWidgetRepository repository = widgets.repository();
        List<Integer> pageIds = repository.pageIds();
        java.util.Set<Integer> own = new java.util.HashSet<>(repository.freshPages());
        own.removeIf(page -> page < pageIds.size() && waitingPages.contains(pageIds.get(page)));
        return new EditSnapshot(repository.records(), pageIds, own);
    }

    /** The layout before a drag's item lands: the page the drag made is not of it, and goes with the item. */
    @NonNull private EditSnapshot layoutBefore(@NonNull PageTurn turn) {
        EditSnapshot now = layoutNow();
        int made = turn.createdPage;
        if (made < 0 || made >= now.pageIds.size()) return now;
        return new EditSnapshot(now.records, now.pageIds.subList(0, made), now.freshPages);
    }

    /**
     * A waiting page that is Home's only one is no more counted as the user's own: Home keeps its
     * last page anyway, and the next one to come takes the blank one's place.
     */
    private void releaseLoneWaitingPage() {
        LauncherWidgetRepository repository = widgets.repository();
        if (repository.pageCount() == 1 && waitingPages.contains(repository.pageIdAt(0))) setFresh(0, false);
    }

    /** A move or resize begins: remember the layout it starts from. */
    private void markGesture() {
        if (gestureMark == null) gestureMark = layoutNow();
    }

    /** The gesture ended: if it changed the layout, that is one more step Undo can take back. */
    private void settleGesture() {
        EditSnapshot mark = gestureMark;
        gestureMark = null;
        if (mark == null || edit == null) return;
        EditSnapshot now = layoutNow();
        if (!mark.sameLayout(now) || !mark.sameSettings(now)) {
            long token = editHistory.push(mark);
            if (editJournal != null) editJournal.recorded(editDomain, token);
        }
        publishEditChanges();
    }

    /** Tells the pane (and so the edit bar) how many changes the session holds. */
    private void publishEditChanges() {
        pane.setWidgetEditChanges(editHistory.size());
    }

    /**
     * The edit bar's bin. Only this widget goes: its ID is handed back to Android, and the
     * provider's app and its data are left alone.
     */
    private void removeSelectedWidget() {
        if (edit == null) return;
        int appWidgetId = edit.appWidgetId;
        exitEditMode();
        host.confirmWidgetRemoval(appWidgetId, () -> widgets.removeWidget(appWidgetId));
    }

    private final WidgetEditOverlayView.Listener overlayListener =
        new WidgetEditOverlayView.Listener() {
            @Override public void onMoveDragStart(float rawX, float rawY) {
                if (edit == null) return;
                beginMoveDrag(rawX, rawY);
                pane.widgetEditOverlay().setDragging(true);
            }
            @Override public void onMoveDragMove(float rawX, float rawY) {
                if (edit != null) moveDrag(rawX, rawY);
            }
            @Override public void onMoveDragEnd(boolean canceled) {
                if (edit != null) endMoveDrag(canceled);
                settleGesture();
            }
            @Override public void onResizeDrag(@NonNull WidgetEditPolicy.Handle handle,
                                               int desiredEdgePx) {
                if (edit != null) resizeDrag(handle, desiredEdgePx);
            }
            @Override public void onResizeDragEnd() {
                if (edit != null) endResizeDrag();
                settleGesture();
            }
            @Override public void onSelectWidget(int appWidgetId, float rawX, float rawY) {
                if (edit != null && edit.appWidgetId == appWidgetId) return;
                enterEditMode(appWidgetId, rawX, rawY);
            }
            @Override public void onDismiss() { exitEditMode(); }
        };

    /**
     * Selects a widget with the finger already down on it: a long-press on a widget outside edit
     * mode, or a press on one of the outlined widgets while a session is open.
     *
     * <p>A hold on a widget edits it in place, as a phone's home screen does: the same finger
     * carries it, its handles size it and the widget bar adds, removes and finishes. Edit mode and
     * its cards stay closed (developer, 2026-12-12); inside an edit mode visit the selection is
     * edit mode's, as before.
     */
    private void enterEditMode(int appWidgetId, float rawX, float rawY) {
        dismissFolderPopup();
        // Anything the outgoing selection was previewing belongs to a plan that is now over.
        clearDisplacementPreview(false);
        if (!beginEditSession(appWidgetId)) return;
        // The finger is still down: this same gesture continues as a move drag.
        beginMoveDrag(rawX, rawY);
        pane.widgetEditOverlay().setDragging(true);
    }

    /** Shared edit-chrome entry; menu entry stops here, a widget long-press continues as a drag. */
    private boolean beginEditSession(int appWidgetId) {
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        WidgetCellView cell = pane.grid().cellForId(appWidgetId);
        if (record == null || cell == null) return false;
        // The first widget of a session is where the discard button's "as it was" comes from;
        // selecting another widget later is the same session and must not move that mark.
        if (editSnapshot == null) {
            editSnapshot = layoutNow();
        }
        // Only an app widget has a provider to ask; an app icon is 1×1 with no handles.
        AppWidgetProviderInfo info = record.hasPlatformId()
            ? widgets.providerInfo(appWidgetId) : null;
        WidgetGridMetrics metrics = pane.grid().metrics();
        int minColumns = 1, minRows = 1;
        int maxColumns = 0, maxRows = 0;
        boolean horizontal = false, vertical = false;
        if (record.isBuiltin()) {
            // Designed at five sizes and drawn at the largest that fits: any size the grid
            // allows down to the smallest design, measured in pixels like an app widget's
            // minimum, so a dense grid cannot squeeze one into a cell its text will not fit.
            horizontal = true; vertical = true;
            float density = pane.getResources().getDisplayMetrics().density;
            // Each kind names its own smallest span (Notifications has no 1×1, Glance no 1 column);
            // a placement already below it keeps loading and may stay or shrink, never forced up.
            BuiltinWidgetKind builtinKind = BuiltinWidgetKind.fromId(record.builtinKind);
            WidgetGridMetrics.Span minSpan = WidgetEditPolicy.builtinMinimum(metrics,
                builtinKind == null ? BuiltinWidgetSpan.ONE_BY_ONE : builtinKind.minSpan,
                density, record.cell.columnSpan(), record.cell.rowSpan());
            minColumns = minSpan.columns;
            minRows = minSpan.rows;
        } else if (info != null && record.state == LauncherWidgetRecord.State.ACTIVE) {
            horizontal = (info.resizeMode
                & AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0;
            vertical = (info.resizeMode
                & AppWidgetProviderInfo.RESIZE_VERTICAL) != 0;
            WidgetGridMetrics.Span minSpan = metrics.spanForPixels(
                Math.max(1, info.minResizeWidth), Math.max(1, info.minResizeHeight));
            minColumns = minSpan.columns > 0
                ? Math.min(minSpan.columns, record.cell.columnSpan()) : record.cell.columnSpan();
            minRows = minSpan.rows > 0
                ? Math.min(minSpan.rows, record.cell.rowSpan()) : record.cell.rowSpan();
            // Android asks hosts not to grow a widget past the maximum it names; the span is read
            // against the provider's content size like the minimum is, not the cell's.
            int padWidth = cell == null || cell.getWidth() <= 0 ? 0
                : cell.getWidth() - cell.providerContentWidth();
            int padHeight = cell == null || cell.getHeight() <= 0 ? 0
                : cell.getHeight() - cell.providerContentHeight();
            // Maximums arrived in API 31; reading the fields before it throws NoSuchFieldError.
            int maxWidth = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? info.maxResizeWidth : 0;
            int maxHeight = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? info.maxResizeHeight : 0;
            WidgetGridMetrics.Span maxSpan = metrics.largestSpanWithin(
                maxWidth > 0 ? maxWidth + padWidth : 0,
                maxHeight > 0 ? maxHeight + padHeight : 0);
            maxColumns = maxSpan.columns;
            maxRows = maxSpan.rows;
        }
        edit = new EditState(appWidgetId, minColumns, minRows, maxColumns, maxRows,
            horizontal, vertical);
        WidgetEditOverlayView overlay = pane.widgetEditOverlay();
        overlay.setListener(overlayListener);
        overlay.show(paneBounds(record.cell), horizontal, vertical, editableOutlines(appWidgetId));
        overlay.setTouchOwnedElsewhere(editModeVisit);
        pane.setWidgetEditSelection(appWidgetId,
            record.isBuiltin() ? builtins.hasSettings(record) : widgets.canReconfigure(appWidgetId));
        overlay.setSpan(record.cell.columnSpan(), record.cell.rowSpan());
        WidgetGridDefinition definition = metrics.definition();
        overlay.setGrid(paneBounds(new WidgetCellRect(0, 0, definition.columns, definition.rows)),
            definition.columns, definition.rows);
        syncEditSession();
        return true;
    }

    /**
     * The cog on the selected widget: hand the user back to the provider's own settings screen.
     * It is another app's activity, so the surface is remembered the way the add flow remembers
     * it, and the edit session closes — coming back to chrome measured against the old layout
     * would be wrong if the provider resized itself.
     */
    private void openWidgetSettings(int appWidgetId) {
        LauncherWidgetRecord builtin = widgets.repository().get(appWidgetId);
        if (builtin != null && builtin.isBuiltin()) {
            // The launcher's own sheet, over the page: nothing leaves, the session simply ends.
            exitEditMode();
            BuiltinWidgetKind kind = BuiltinWidgetKind.fromId(builtin.builtinKind);
            CharSequence title = pane.getResources().getString(
                R.string.builtin_widget_settings_title,
                kind == null ? builtin.builtinKind : pane.getResources().getString(kind.label));
            builtins.services().host().onSystemImeRequested();
            BuiltinWidgetConfigSheet.show(pane.getContext(), title, builtins.configFields(builtin),
                builtins.settingsOf(builtin), config -> {
                    boolean stored = widgets.updateBuiltinConfig(appWidgetId, config);
                    if (stored) render();
                    return stored;
                }, () -> builtins.services().host().onSystemImeReleased(), kind);
            return;
        }
        exitEditMode();
        host.captureWidgetSurfaceOrigin();
        LauncherWidgetHostController.AddResult result = widgets.reconfigureWidget(appWidgetId);
        if (result == LauncherWidgetHostController.AddResult.STARTED) {
            awaitingExternal = true;
        } else if (result != LauncherWidgetHostController.AddResult.IGNORED) {
            pane.showNotice(messageFor(result));
        }
    }

    /**
     * The rest of the page, outlined so edit mode reads as page-wide and one press can take the
     * selection anywhere. Measured here because every session — a pencil, a long-press, the chrome
     * restored after a render — comes through this method, so the outlines can never lag the grid.
     */
    @NonNull private List<WidgetEditOverlayView.Outline> editableOutlines(int selectedId) {
        List<WidgetEditOverlayView.Outline> outlines = new ArrayList<>();
        for (LauncherWidgetRecord other : widgets.repository().recordsOnPage(currentPage)) {
            if (other.appWidgetId == selectedId) continue;
            outlines.add(new WidgetEditOverlayView.Outline(other.appWidgetId,
                paneBounds(other.cell)));
        }
        return outlines;
    }

    private void exitEditMode() {
        exitEditMode(true);
    }

    /**
     * Closes the session. {@code releaseDragLayer} false keeps the picture a drop is about to
     * settle into its cell: an icon's lift ends with its drop, and the settle still has to play.
     */
    private void exitEditMode(boolean releaseDragLayer) {
        pane.removeCallbacks(edgeFlip);
        clearMergeTarget();
        hideDropTargets();
        leaveDock();
        endStack();
        if (edit != null && edit.lifted) returnDraggedCell(edit.appWidgetId);
        if (releaseDragLayer) pane.releaseWidgetDragLayer();
        clearDisplacementPreview(false);
        edit = null;
        // In an edit mode visit the history is the visit's: a selection moving away keeps it.
        if (!editModeVisit) {
            editSnapshot = null;
            editHistory.clear();
        }
        gestureMark = null;
        publishEditChanges();
        iconLiftSession = false;
        syncNewPageCue(null);
        folderCarryId = 0;
        folderCarrySource = null;
        folderReturn = null;
        pane.hideWidgetEditOverlay();
        pane.setWidgetEditSelection(WidgetPaneView.NO_SELECTION, false);
        syncEditSession();
    }

    /** The edit bar's Done. Every change is already saved, so this only closes. */
    void commitEditSession() {
        if (edit == null) return;
        exitEditMode();
    }

    /**
     * Put the layout back as the session found it and close. Everything the session moved, resized
     * or carried to another page goes back where it was, pages and all.
     */
    void discardEditSession() {
        if (edit == null) return;
        EditSnapshot snapshot = editSnapshot;
        exitEditMode();
        if (snapshot != null) restoreOpening(snapshot, false);
    }

    /** The edit bar's Undo: the layout as it stood before the session's last change. */
    boolean undoEditSession() {
        if (!sessionOpen() || editHistory.isEmpty()) return false;
        // The step is taken off only once the store took the layout back; a refusal keeps it.
        EditSnapshot last = editHistory.peekLast();
        if (!restoreLayout(last, last.beforeRevert)) {
            pane.showNotice(pane.getContext().getString(R.string.widget_undo_failed));
            return false;
        }
        editHistory.removeLast();
        publishEditChanges();
        return true;
    }

    /** The edit bar's Revert: the layout as the session found it; the session stays open. */
    void revertEditSession() {
        if (!sessionOpen() || editSnapshot == null || editHistory.isEmpty()) return;
        if (!restoreOpening(editSnapshot, false)) {
            pane.showNotice(pane.getContext().getString(R.string.widget_undo_failed));
            return;
        }
        editHistory.clear();
        publishEditChanges();
    }

    /**
     * Puts every widget still here back where {@code snapshot} had it, pages and all, and draws the
     * page again (which brings an open session's chrome back at its widget's new bounds). A widget
     * dropped in the bin does not come back: it was handed to Android the moment it was dropped,
     * and nothing here still holds it.
     */
    private boolean restoreLayout(@NonNull EditSnapshot snapshot, boolean hold) {
        return restoreLayout(snapshot, snapshot, false, hold);
    }

    /**
     * {@link #restoreLayout(EditSnapshot, boolean)} for {@code snapshot}, the layout before the
     * session's first change, as Revert and leaving put it back: in an edit mode visit the pages may
     * have changed before that, so they and what stood on them are Home's as the visit opened. The
     * same layout as Undo's first step is only what that step says.
     */
    private boolean restoreOpening(@NonNull EditSnapshot snapshot, boolean hold) {
        com.termux.app.overview.PagesJournal visit = host.visitPages();
        return restoreLayout(snapshot, visitPagesOpened == null ? snapshot : visitPagesOpened,
            visit != null && visit.homePagesChanged(), hold);
    }

    /**
     * Puts {@code snapshot} back, on the pages of {@code opened}. {@code pagesToCome} says that the
     * pages' own history has still to take its turn, so they keep the order they have. With {@code
     * hold} (a Revert, and its undo) the widgets that go are held until edit mode closes, their host
     * IDs with them, so a later step back can put them where they stood.
     */
    private boolean restoreLayout(@NonNull EditSnapshot snapshot, @NonNull EditSnapshot opened,
                                  boolean pagesToCome, boolean hold) {
        LauncherWidgetRepository repository = widgets.repository();
        com.termux.app.overview.PagesJournal visit = host.visitPages();
        // Each item of the layout, and the page it belongs on. What stood on a page that was away
        // when a Revert's layout was taken is told by Home as the visit opened on it.
        java.util.Map<LauncherWidgetRecord, Integer> layout = new java.util.LinkedHashMap<>();
        java.util.Set<Integer> held = new java.util.HashSet<>();
        for (EditSnapshot from : new EditSnapshot[] {snapshot, opened}) {
            for (LauncherWidgetRecord was : from.records) {
                if (held.add(was.appWidgetId)) layout.put(was, from.pageId(was.page, visit));
            }
        }
        // What the visit added through the Add sheet since then goes, all in the one save that puts
        // the layout back: a widget's host ID is given back only once that save is in (it waits on
        // the store's releasing set), so a refused save leaves the widget, its ID and the step.
        List<Integer> remove = new ArrayList<>();
        for (LauncherWidgetRecord now : repository.records()) {
            int id = now.appWidgetId;
            if (held.contains(id) || !visitAdds.contains(id)) continue;
            remove.add(id);
        }
        java.util.Set<Integer> waiting = repository.releasing();
        // A built-in a replacement took off comes back, and what a Revert holds; anything binned
        // does not.
        java.util.function.Predicate<LauncherWidgetRecord> comesBack = was ->
            visitReplaced.containsKey(was.appWidgetId) || (visitHeld.contains(was.appWidgetId)
                && (!was.hasPlatformId() || waiting.contains(was.appWidgetId)));
        List<Integer> standing = repository.pageIds();
        java.util.Set<Integer> holding = new java.util.HashSet<>();
        for (LauncherWidgetRecord was : layout.keySet()) {
            if (repository.get(was.appWidgetId) != null || comesBack.test(was)) holding.add(layout.get(was));
        }
        List<Integer> pages = pagesOf(snapshot, opened, pagesToCome, holding);
        List<LauncherWidgetRecord> batch = new ArrayList<>();
        for (LauncherWidgetRecord was : layout.keySet()) {
            int page = pages.indexOf(layout.get(was));
            // Its page is still to be put back: it stays where it is until then.
            if (page < 0) continue;
            LauncherWidgetRecord now = repository.get(was.appWidgetId);
            if (now == null) {
                if (comesBack.test(was)) batch.add(was.withPage(page));
                continue;
            }
            boolean settings = settingsDiffer(now, was);
            if (!pages.get(page).equals(standing.get(now.page)) || !now.cell.equals(was.cell) || settings) {
                LauncherWidgetRecord back = now.withPage(page).withCell(was.cell);
                // What its card changed goes back as it was; what the widget itself keeps stays.
                if (settings) back = back.withSizeOptions(cardSettingsOf(now.sizeOptions(), was.sizeOptions()));
                batch.add(back);
            }
        }
        java.util.Set<Integer> fresh = new java.util.HashSet<>();
        for (int page : opened.freshPages) fresh.add(pages.indexOf(opened.pageId(page, visit)));
        // An added page waits, empty, for its own step to take it away.
        for (int id : pages) if (visit != null && visit.takesBack(id)) fresh.add(pages.indexOf(id));
        java.util.Set<Integer> own = new java.util.HashSet<>(fresh);
        // The one page of a bare Home stays beside an added one, or that one could not go again.
        if (pages.size() > 1) for (int page : opened.emptyPages()) fresh.add(pages.indexOf(opened.pageId(page, visit)));
        // What belongs on a page may come back only with the pages' turn: until then it stays.
        if (pagesToCome) for (int id : opened.pageIds(visit)) fresh.add(pages.indexOf(id));
        fresh.remove(-1);
        boolean restored = repository.restoreLayout(remove, batch, pages, fresh);
        List<Integer> stand = repository.pageIds();
        if (restored) {
            fresh.removeAll(own);
            waitingPages = new java.util.HashSet<>();
            for (int page : fresh) if (page < stand.size()) waitingPages.add(stand.get(page));
        }
        for (int i = 0; restored && visit != null && i < pages.size() && i < stand.size(); i++) {
            if (!standing.contains(pages.get(i))) visit.homePageCameBack(pages.get(i), stand.get(i));
        }
        if (restored) {
            if (edit != null && remove.contains(edit.appWidgetId)) exitEditMode();
            visitAdds.removeAll(remove);
            if (hold) visitHeld.addAll(remove);
            for (LauncherWidgetRecord back : batch) {
                // One that came back goes again when Undo or Revert reaches a layout without it.
                boolean returned = visitReplaced.remove(back.appWidgetId) != null && hold;
                if (visitHeld.remove(back.appWidgetId) || returned) visitAdds.add(back.appWidgetId);
            }
            widgets.releasePending(visitHeld);
        }
        // A widget binned during the session does not come back, so the page it was the last thing
        // on does not either: the restored count is trimmed to what the layout now holds.
        trimPages();
        releaseLoneWaitingPage();
        clampCurrentPage();
        render();
        return restored;
    }

    /**
     * Home's pages, by id and in order, for {@code layout} to go back on: the ones that stand, and
     * those that have gone and hold something again ({@code holding}, by their ids now) or were
     * empty. Which pages there were is what {@code opened} says: the layout of a Revert is only
     * taken at the visit's first widget change, and the visit can change the pages before that.
     * With {@code pagesToCome} they keep the order they have. One the visit removed is left out:
     * the pages' own history puts it back.
     */
    @NonNull
    private List<Integer> pagesOf(@NonNull EditSnapshot layout, @NonNull EditSnapshot opened,
                                  boolean pagesToCome, @NonNull java.util.Set<Integer> holding) {
        com.termux.app.overview.PagesJournal visit = host.visitPages();
        List<Integer> standing = widgets.repository().pageIds();
        java.util.Set<Integer> held = new java.util.HashSet<>(standing);
        held.addAll(holding);
        for (int page : opened.emptyPages()) held.add(opened.pageId(page, visit));
        // A page that came since by itself, for what a smaller grid left no room for, is Home's too.
        List<Integer> order = joined(opened.pageIds(visit), layout.pageIds(visit));
        order.removeIf(id -> !held.contains(id)
            || (visit != null && !standing.contains(id) && visit.putsBack(id)));
        return pagesToCome ? joined(standing, order) : joined(order, standing);
    }

    /** {@code pages}, with those only {@code more} has each after the one before it there. */
    @NonNull
    private static List<Integer> joined(@NonNull List<Integer> pages, @NonNull List<Integer> more) {
        List<Integer> all = new ArrayList<>(new java.util.LinkedHashSet<>(pages));
        int at = 0;
        for (int id : more) {
            int has = all.indexOf(id);
            if (has < 0) all.add(at, id);
            at = (has < 0 ? at : has) + 1;
        }
        return all;
    }

    /** Whether two records of one widget differ in what its card changes: its Opacity and its own settings. */
    private static boolean settingsDiffer(@NonNull LauncherWidgetRecord a, @NonNull LauncherWidgetRecord b) {
        if (!a.isBuiltin() || !b.isBuiltin()) return false;
        return WidgetOwnGlass.opacityOf(a.sizeOptions()) != WidgetOwnGlass.opacityOf(b.sizeOptions())
            || com.termux.app.launcher.widget.builtin.BuiltinWidgetRows.differ(a.sizeOptions(), b.sizeOptions());
    }

    /** {@code now}'s settings with what the card changes as {@code was} held it. */
    @NonNull
    private static Bundle cardSettingsOf(@NonNull Bundle now, @NonNull Bundle was) {
        return com.termux.app.launcher.widget.builtin.BuiltinWidgetRows.restored(
            WidgetOwnGlass.withOpacity(now, WidgetOwnGlass.opacityOf(was)), was);
    }

    /** Whether the host has been told the edit chrome is up. */
    private boolean editSessionAnnounced;

    /** Tell the host when, and only when, that has changed. */
    private void syncEditSession() {
        // An icon lifted off Home rides the session's drag without being an edit: the page's tab
        // keeps its resting face for the moment the icon is in the air.
        boolean active = pane.widgetEditActive() && !iconLiftSession && !editModeVisit;
        if (active == editSessionAnnounced) return;
        editSessionAnnounced = active;
        host.onWidgetEditSessionChanged(active);
    }

    private void beginMoveDrag(float rawX, float rawY) {
        LauncherWidgetRecord record = widgets.repository().get(edit.appWidgetId);
        if (record == null) { exitEditMode(); return; }
        markGesture();
        edit.dragStartRawX = rawX;
        edit.dragStartRawY = rawY;
        edit.dragStartBounds = pane.grid().metrics().boundsFor(record.cell);
        edit.moveCandidate = null;
        edit.targetsShown = false;
        edit.dropTarget = -1;
        edit.turn.start(record.page, rawX);
        edit.lastRawX = rawX;
        edit.lastRawY = rawY;
        pane.removeCallbacks(edgeFlip);
        clearDisplacementPreview(false);
        // Hold the live view still for the drag's duration: a provider push mid-move would
        // re-inflate its content under the finger. endMoveDrag releases it; a dropped gesture is
        // covered by SafeLauncherAppWidgetHostView's own 1 s timeout.
        SafeLauncherAppWidgetHostView hostView = safeHostViewFor(edit.appWidgetId);
        if (hostView != null) hostView.beginDeferringUpdates();
        syncStackedCells();
    }

    /** The live host view for {@code appWidgetId}, or null when there is none or it is not ours. */
    @Nullable private SafeLauncherAppWidgetHostView safeHostViewFor(int appWidgetId) {
        AppWidgetHostView view = widgets.createHostView(appWidgetId);
        return view instanceof SafeLauncherAppWidgetHostView
            ? (SafeLauncherAppWidgetHostView) view : null;
    }

    private void moveDrag(float rawX, float rawY) {
        LauncherWidgetRecord record = widgets.repository().get(edit.appWidgetId);
        if (record == null || edit.dragStartBounds == null) return;
        edit.lastRawX = rawX;
        edit.lastRawY = rawY;
        float translationX = rawX - edit.dragStartRawX;
        float translationY = rawY - edit.dragStartRawY;
        if (edit.lifted) {
            Rect carried = paneBounds(record.cell);
            carried.offset(Math.round(translationX), Math.round(translationY));
            pane.widgetDragLayer().moveTo(carried);
        } else {
            WidgetCellView cell = pane.grid().cellForId(edit.appWidgetId);
            if (cell == null) return;
            cell.setTranslationX(translationX);
            cell.setTranslationY(translationY);
            // The carried cell draws over its neighbours by child order; the 8 dp lift is its shadow.
            com.termux.app.window.WindowLayers.raiseWithin(cell);
            cell.setTranslationZ(dp(8));
        }
        placeCarried(rawX, rawY);
        if (overDropTarget(record, rawX, rawY)) {
            leaveDock();
            return;
        }
        if (overDock(record, rawX, rawY)) return;
        watchPageEdge(edit.turn, rawX);
        updateDragCandidate(record);
    }

    /**
     * Whether the dragged app icon is over the dock, which takes it ({@link LiftDropPolicy}): the
     * dock opens a gap at the finger and turns its pages at its ends, and the page offers nothing
     * meanwhile, as over a drop target.
     */
    private boolean overDock(@NonNull LauncherWidgetRecord record, float rawX, float rawY) {
        boolean folder = record.isFolder();
        ItemTarget dock = (record.isApp() || folder || stack != null)
            && LiftDropPolicy.accepts(folder ? LiftDropPolicy.Item.HOME_FOLDER
                : LiftDropPolicy.Item.HOME_APP, LiftDropPolicy.Place.DOCK)
            ? host.dockTarget() : null;
        // What the dock takes is its own (ItemTargets): a folder parts only Trmx's App deck, a
        // stack lands as its apps and folders; v1's row takes apps only.
        boolean over = dock != null && dock.hover(dragPayload(record), rawX, rawY);
        if (over == edit.overDock) return over;
        edit.overDock = over;
        if (over) stopPageOffers();
        return over;
    }

    /** The dragged icon left the dock (for a drop target): its gap closes. */
    private void leaveDock() {
        if (edit == null || !edit.overDock) return;
        edit.overDock = false;
        ItemTarget dock = host.dockTarget();
        if (dock != null) dock.leave();
    }

    /**
     * Where the widget would land on the page it is over, and what that page would have to shuffle
     * to take it. The page is {@link PageTurn#page}, which is the widget's own until a turn
     * at the edge moves it on, so the same ghost and the same neighbour preview serve both.
     */
    /** An icon, folder or shortcut: carried, it never pushes a widget aside. */
    private static boolean isIconRecord(@NonNull LauncherWidgetRecord record) {
        return record.isApp() || record.isFolder() || record.isShortcut();
    }

    private void updateDragCandidate(@NonNull LauncherWidgetRecord record) {
        if (edit.dragStartBounds == null) return;
        Rect dragged = new Rect(edit.dragStartBounds);
        dragged.offset(Math.round(edit.lastRawX - edit.dragStartRawX),
            Math.round(edit.lastRawY - edit.dragStartRawY));
        WidgetGridMetrics metrics = pane.grid().metrics();
        edit.moveCandidate = WidgetEditPolicy.snapMove(metrics,
            widgets.repository().recordsOnPage(edit.turn.page), edit.appWidgetId, record.cell,
            dragged, !isIconRecord(record));
        WidgetEditOverlayView overlay = pane.widgetEditOverlay();
        LauncherWidgetRecord over = mergeTargetUnder(record, dragged.centerX(), dragged.centerY());
        if (over != null) {
            // Resting over an icon or a folder: the page holds still under it, so the target does
            // not slide out from under the finger. The ghost marks it once a release would merge.
            if (edit.mergeTargetId != over.appWidgetId) {
                clearMergeTarget();
                edit.mergeTargetId = over.appWidgetId;
                edit.mergeSince = SystemClock.uptimeMillis();
                pane.postDelayed(mergeArm, HomeFolderPolicy.MERGE_HOVER_MS);
                overlay.setGhostBounds(null);
            }
            overlay.clearRefusal();
            previewDisplacement(Collections.emptyMap());
            return;
        }
        clearMergeTarget();
        if (stack != null && stack.size() > 1) {
            // A stack lays out from the cell under it and pushes nothing aside: the ghost marks
            // where the first item goes.
            previewDisplacement(Collections.emptyMap());
            overlay.clearRefusal();
            overlay.setGhostBounds(paneBounds(edit.moveCandidate.rect), true);
            return;
        }
        showRefusal(edit.moveCandidate.refusedBy, edit.turn.page);
        if (edit.moveCandidate.valid) {
            overlay.setGhostBounds(paneBounds(edit.moveCandidate.rect), true);
        } else if (edit.turn.page != record.page) {
            // Nowhere on this page to put it: the ghost stays under the finger and says so in red.
            WidgetEditPolicy.Candidate nearest = WidgetEditPolicy.snapMove(metrics,
                Collections.emptyList(), edit.appWidgetId, record.cell, dragged);
            overlay.setGhostBounds(paneBounds(nearest.rect), false);
        } else {
            overlay.setGhostBounds(null);
        }
        previewDisplacement(edit.moveCandidate.valid
            ? edit.moveCandidate.displaced : Collections.emptyMap());
    }

    /**
     * A widget held against the pane's leading or trailing edge turns the page after a pause, and
     * turns it again for as long as it is held there. Leaving the band stops it; so does the first
     * page going back. Past the last page there is one more turn: a page is made for the widget,
     * and it is the drop that keeps it.
     */
    private void watchPageEdge(@NonNull PageTurn turn, float rawX) {
        watchEdgeBand(turn, rawX);
        syncNewPageCue(turn);
    }

    /**
     * The trailing edge's new-page cue for the drag {@code turn} (null: none under way): up while
     * the drag is over the last page and may still make one past it, filled while the finger rests
     * in that band. Only past the last page: the leading edge never makes a page.
     */
    private void syncNewPageCue(@Nullable PageTurn turn) {
        int pages = widgets.repository().pageCount();
        boolean offered = turn != null && !layoutLocked && turn.page == pages - 1
            && canTurnTo(turn, pages, 1);
        // Most renders have no drag and no cue: the layer is not made for them.
        if (!offered && !newPageCueShown) return;
        newPageCueShown = offered;
        pane.widgetDragLayer().setNewPageCue(offered ? 1 : 0, offered && turn.edgeDirection > 0);
    }

    /** The drag layer is showing the new-page cue. */
    private boolean newPageCueShown;

    private void watchEdgeBand(@NonNull PageTurn turn, float rawX) {
        pane.getLocationOnScreen(paneLocation);
        float x = rawX - paneLocation[0];
        float band = dp(EDGE_BAND_DP);
        int direction = 0;
        if (pane.getWidth() > 2 * band) {
            if (x <= band) direction = -1;
            else if (x >= pane.getWidth() - band) direction = 1;
        }
        if (!turn.armed) {
            if (direction != 0 && Math.abs(rawX - turn.startRawX) < band) return;  // Still where the hold began.
            turn.armed = true;
        }
        if (direction != 0 && !canTurnTo(turn, turn.page + direction, direction)) direction = 0;
        if (direction == turn.edgeDirection) return;
        turn.edgeDirection = direction;
        pane.removeCallbacks(edgeFlip);
        if (direction != 0) pane.postDelayed(edgeFlip, EDGE_FLIP_DELAY_MS);
    }

    /**
     * Whether the drag can turn onto that page: one that is there, or the one page past the end
     * this drag is allowed to make. Never past the first page, and never a second new one.
     */
    private boolean canTurnTo(@NonNull PageTurn turn, int target, int direction) {
        if (target < 0) return false;
        int pages = widgets.repository().pageCount();
        if (target < pages) return true;
        return direction > 0 && target == pages && turn.createdPage < 0;
    }

    /** The pause elapsed with the widget still in the band: the neighbouring page comes in. */
    private void flipDragPage() {
        // Still in the band: the next page follows after the same pause.
        if (turnDragPage()) pane.postDelayed(edgeFlip, EDGE_FLIP_DELAY_MS);
    }

    /**
     * Turns whatever is being dragged one page the way its turn's {@code edgeDirection} says,
     * carrying it across: a widget or icon being moved, a widget from the picker, an app from
     * the drawer. Whether the page turned.
     */
    private boolean turnDragPage() {
        if (carry != null) return flipCarryPage(carry);
        if (appDrop != null) return flipAppDropPage(appDrop);
        if (edit == null || edit.dragStartBounds == null || !mayTurn(edit.turn)) return false;
        LauncherWidgetRecord record = widgets.repository().get(edit.appWidgetId);
        if (record == null) return false;
        if (!liftDraggedWidget(record)) { edit.turn.edgeDirection = 0; return false; }
        if (!turnPage(edit.turn)) return false;
        updateDragCandidate(record);
        return true;
    }

    /** The turn of the drag under way that can carry its item to another page, or null. */
    @Nullable private PageTurn dragTurn() {
        if (carry != null) return carry.turn;
        if (appDrop != null) return appDrop.turn;
        if (edit != null && edit.dragStartBounds != null) return edit.turn;
        return null;
    }

    /** Whether something is being dragged that a second finger's swipe can turn the page under. */
    boolean dragTurnsPages() { return dragTurn() != null; }

    /**
     * A second finger swiped while the first carries something: the page turns one way,
     * {@code direction} +1 for the next and -1 for the previous, through the same turn the edge
     * band makes, so the carried item crosses exactly as it does there. The band's own wait is
     * started afresh by the first finger's next move. Whether the page turned.
     */
    boolean swipeDragPage(int direction) {
        PageTurn turn = dragTurn();
        if (turn == null || direction == 0) return false;
        pane.removeCallbacks(edgeFlip);
        turn.edgeDirection = direction > 0 ? 1 : -1;
        boolean turned = turnDragPage();
        turn.edgeDirection = 0;
        return turned;
    }

    /** Whether the band the finger rests in still leads somewhere; it stops watching if not. */
    private boolean mayTurn(@NonNull PageTurn turn) {
        int direction = turn.edgeDirection;
        if (direction != 0 && canTurnTo(turn, turn.page + direction, direction)) return true;
        turn.edgeDirection = 0;
        return false;
    }

    /**
     * Turns the pane one page in the direction of the band, sliding the page in as a swipe does.
     * Past the last page the page being turned onto is made here. It is an ordinary empty page,
     * so the trim at the end of the drag takes it away again unless the widget is dropped on it.
     */
    private boolean turnPage(@NonNull PageTurn turn) {
        int direction = turn.edgeDirection;
        int target = turn.page + direction;
        if (target >= widgets.repository().pageCount()) {
            int appended = widgets.repository().addPage();
            if (appended < 0) { turn.edgeDirection = 0; return false; }
            turn.createdPage = appended;
            target = appended;
        }
        clearDisplacementPreview(false);
        turn.page = target;
        currentPage = target;
        render();
        pane.slideInFrom(direction);
        return true;
    }

    /**
     * Takes the dragged widget out of the grid for the crossing. What the finger carries from here
     * is a picture of the cell in the pane's drag layer; the cell itself stays attached, hidden and
     * off the page, because the gesture is being delivered through it and removing it with the page
     * it left would cancel the drag in mid-air.
     */
    private boolean liftDraggedWidget(@NonNull LauncherWidgetRecord record) {
        if (edit.lifted) return true;
        WidgetCellView cell = pane.grid().cellForId(edit.appWidgetId);
        if (cell == null) return false;
        Rect carried = paneBounds(record.cell);
        carried.offset(Math.round(cell.getTranslationX()), Math.round(cell.getTranslationY()));
        if (!pane.widgetDragLayer().lift(cell, carried)) return false;
        if (liftOverlay != null && liftOverlay.isCarrying()) {
            // The overlay already carries the icon over the page's edge: one picture, not two.
            pane.widgetDragLayer().setPictureHidden(true);
            dragLayerHidden = true;
        }
        cell.setTranslationX(0f);
        cell.setTranslationY(0f);
        cell.setTranslationZ(0f);
        cell.setVisibility(View.INVISIBLE);
        pane.grid().setDragPinned(edit.appWidgetId);
        edit.lifted = true;
        return true;
    }

    /** Gives the hidden cell back to the grid; the picture it stood in for is dropped separately. */
    private void returnDraggedCell(int appWidgetId) {
        WidgetCellView cell = pane.grid().cellForId(appWidgetId);
        if (cell != null) {
            cell.setTranslationX(0f);
            cell.setTranslationY(0f);
            cell.setTranslationZ(0f);
            cell.setVisibility(View.VISIBLE);
        }
        pane.grid().setDragPinned(0);
        if (edit != null) edit.lifted = false;
    }

    /**
     * Slides the neighbours a candidate pushes aside to where they would land. Only the ones
     * whose target actually changed since the last move event are touched, so a drag that keeps
     * the same plan costs nothing per frame.
     */
    private void previewDisplacement(@NonNull Map<Integer, WidgetCellRect> next) {
        Map<Integer, WidgetCellRect> previous = previewDisplaced;
        if (previous.equals(next)) return;
        WidgetGridMetrics metrics = pane.grid().metrics();
        for (Map.Entry<Integer, WidgetCellRect> entry : previous.entrySet()) {
            if (!next.containsKey(entry.getKey())) slideCell(entry.getKey(), null, metrics, true);
        }
        for (Map.Entry<Integer, WidgetCellRect> entry : next.entrySet()) {
            if (entry.getValue().equals(previous.get(entry.getKey()))) continue;
            slideCell(entry.getKey(), entry.getValue(), metrics, true);
        }
        previewDisplaced = next;
    }

    /** Returns every previewed neighbour to its real position; the plan is dropped either way. */
    private void clearDisplacementPreview(boolean animate) {
        if (previewDisplaced.isEmpty()) return;
        WidgetGridMetrics metrics = pane.grid().metrics();
        for (Integer appWidgetId : previewDisplaced.keySet()) {
            slideCell(appWidgetId, null, metrics, animate);
        }
        previewDisplaced = Collections.emptyMap();
    }

    /** A null target means "back where the layout puts you". Never raises the cell. */
    private void slideCell(int appWidgetId, @Nullable WidgetCellRect target,
                           @NonNull WidgetGridMetrics metrics, boolean animate) {
        WidgetCellView cell = pane.grid().cellForId(appWidgetId);
        if (cell == null) return;
        float translationX = 0f, translationY = 0f;
        if (target != null) {
            LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
            if (record == null) return;
            Rect from = metrics.boundsFor(record.cell);
            Rect to = metrics.boundsFor(target);
            translationX = to.left - from.left;
            translationY = to.top - from.top;
        }
        cell.animate().cancel();
        if (animate && !host.reducedMotion()) {
            cell.animate().translationX(translationX).translationY(translationY)
                .setDuration(160).start();
        } else {
            cell.setTranslationX(translationX);
            cell.setTranslationY(translationY);
        }
    }

    private void endMoveDrag(boolean canceled) {
        // Back already ended this drag while the finger was down; its lift must not settle twice.
        if (!WidgetEditPolicy.moveDragLive(edit.dragStartBounds != null)) return;
        if (stack != null && stack.size() > 1) {
            endStackDrop(canceled);
            return;
        }
        endStack();
        syncNewPageCue(null);
        int over = edit.dropTarget;
        List<HomeDropTargets.Target> targets = dropKinds;
        hideDropTargets();
        if (!canceled && targets != null && over >= 0 && over < targets.size()) {
            dropOnTarget(targets.get(over));
            return;
        }
        if (edit.overDock) {
            edit.overDock = false;
            ItemTarget dock = host.dockTarget();
            if (!canceled && dock != null) {
                dropOnDock(dock);
                return;
            }
            if (dock != null) dock.leave();
        }
        pane.removeCallbacks(edgeFlip);
        edit.turn.edgeDirection = 0;
        int appWidgetId = edit.appWidgetId;
        boolean lifted = edit.lifted;
        SafeLauncherAppWidgetHostView hostView = safeHostViewFor(appWidgetId);
        if (hostView != null) hostView.endDeferringUpdates();
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        if (!canceled && record != null && edit.mergeTargetId != 0) {
            LauncherWidgetRecord target = widgets.repository().get(edit.mergeTargetId);
            HomeFolderPolicy.Drop drop = HomeFolderPolicy.dropAction(record, target,
                SystemClock.uptimeMillis() - edit.mergeSince, folderCapacity);
            if (drop != HomeFolderPolicy.Drop.MOVE && finishMerge(record, target)) return;
        }
        clearMergeTarget();
        WidgetEditPolicy.Candidate candidate = edit.moveCandidate;
        int target = edit.turn.page;
        edit.moveCandidate = null;
        edit.dragStartBounds = null;
        boolean crossed = record != null && target != record.page;
        boolean committed = false;
        if (!canceled && record != null && candidate != null && candidate.valid
            && (crossed || !candidate.rect.equals(record.cell))) {
            committed = commitMove(record, candidate, target);
        }
        // An app carried out of a folder that lands nowhere flies back into it (ADR 0015 §5).
        boolean settledHere = committed || (!canceled && record != null && candidate != null
            && candidate.valid && !crossed && candidate.rect.equals(record.cell));
        FolderReturn back = folderReturn;
        if (!settledHere && back != null && back.placedId == appWidgetId
            && flyBackIntoFolder(back, lifted)) {
            return;
        }
        if (settledHere && back != null && back.placedId == appWidgetId) offerFolderCarryUndo(back);
        // Dropped over a page with no room for it: the widget goes home, and so does the page.
        boolean blocked = crossed && !committed && !canceled;
        // A widget that would not step aside says so as the drop springs back. A drop sent home
        // from another page clears it instead: the page it was measured on is going away, and the
        // no-room notice below already explains that one.
        if (canceled || (crossed && !committed)) pane.widgetEditOverlay().clearRefusal();
        else pane.widgetEditOverlay().flashRefusal();
        if (lifted) returnDraggedCell(appWidgetId);
        // The real layout takes over on render(); a surviving translation would double the offset.
        clearDisplacementPreview(!committed);
        WidgetCellView cell = lifted ? null : pane.grid().cellForId(appWidgetId);
        if (cell != null) {
            if (committed || host.reducedMotion()) {
                cell.setTranslationX(0f); cell.setTranslationY(0f); cell.setTranslationZ(0f);
            } else {
                cell.animate().translationX(0f).translationY(0f).translationZ(0f)
                    .setDuration(160).start();
            }
        }
        int backwards = 0;
        if (crossed && !committed) backwards = record.page > target ? 1 : -1;
        boolean created = edit.turn.createdPage >= 0;
        edit.turn.createdPage = -1;
        // The drag is over: a page it made and did not land on goes again, and so does a page the
        // widget it carried away was the last thing on.
        if (committed || created) trimPagesUnderDrop();
        if (committed || crossed) {
            // The trim can have renumbered the pages under all this; the widget's own page is
            // where the pane belongs, whether it landed there or was sent home.
            LauncherWidgetRecord settled = widgets.repository().get(appWidgetId);
            if (settled != null) currentPage = settled.page;
        }
        clampCurrentPage();
        if (edit != null) edit.turn.page = currentPage;
        if (committed || crossed || created) {
            render();
            if (backwards != 0) pane.slideInFrom(backwards);
        } else {
            WidgetEditOverlayView overlay = pane.widgetEditOverlay();
            overlay.setDragging(false);
            overlay.setGhostBounds(null);
        }
        // An icon lifted off Home was never an edit: its session ends with the drop.
        if (iconLiftSession) exitEditMode(false);
        if (lifted) {
            LauncherWidgetRecord landed = widgets.repository().get(appWidgetId);
            pane.widgetDragLayer().drop(landed == null ? null : paneBounds(landed.cell),
                !host.reducedMotion());
        }
        // An icon let go where its page has no free cell goes back, and says why.
        boolean noRoomHere = !canceled && !crossed && record != null && isIconRecord(record)
            && candidate != null && !candidate.valid;
        if (blocked || noRoomHere) {
            pane.showNotice(pane.getContext().getString(R.string.widget_no_room_on_page));
        }
    }

    /**
     * The app icon or folder whose cell, on the page the drag is over, holds the dragged icon's
     * centre and could take it ({@link HomeFolderPolicy#canTarget}); null over anything else.
     */
    @Nullable
    private LauncherWidgetRecord mergeTargetUnder(@NonNull LauncherWidgetRecord dragged,
                                                  int centerX, int centerY) {
        if (!dragged.isApp()) return null;
        WidgetGridMetrics metrics = pane.grid().metrics();
        for (LauncherWidgetRecord other : widgets.repository().recordsOnPage(edit.turn.page)) {
            if (other.appWidgetId == dragged.appWidgetId) continue;
            if (!metrics.boundsFor(other.cell).contains(centerX, centerY)) continue;
            return HomeFolderPolicy.canTarget(dragged, other, folderCapacity) ? other : null;
        }
        return null;
    }

    /** The hover lasted: the target swells and the ghost sits on it, so a release reads as a merge. */
    private void armMergeTarget() {
        if (edit == null || edit.mergeTargetId == 0) return;
        LauncherWidgetRecord dragged = widgets.repository().get(edit.appWidgetId);
        LauncherWidgetRecord target = widgets.repository().get(edit.mergeTargetId);
        if (dragged == null || HomeFolderPolicy.dropAction(dragged, target,
            SystemClock.uptimeMillis() - edit.mergeSince, folderCapacity)
            == HomeFolderPolicy.Drop.MOVE) return;
        pane.widgetEditOverlay().setGhostBounds(paneBounds(target.cell), true);
        WidgetCellView cell = pane.grid().cellForId(target.appWidgetId);
        if (cell == null) return;
        if (host.reducedMotion()) {
            cell.setScaleX(MERGE_TARGET_SCALE); cell.setScaleY(MERGE_TARGET_SCALE);
        } else {
            cell.animate().scaleX(MERGE_TARGET_SCALE).scaleY(MERGE_TARGET_SCALE)
                .setDuration(120).start();
        }
    }

    /** Forgets the merge target, if any, and lets it settle back to its size. */
    private void clearMergeTarget() {
        pane.removeCallbacks(mergeArm);
        if (edit == null || edit.mergeTargetId == 0) return;
        WidgetCellView cell = pane.grid().cellForId(edit.mergeTargetId);
        if (cell != null) {
            cell.animate().scaleX(1f).scaleY(1f).setDuration(host.reducedMotion() ? 0 : 120)
                .start();
        }
        edit.mergeTargetId = 0;
        edit.mergeSince = 0L;
    }

    /**
     * The drop merged: the dragged icon and {@code target} become one folder, or the icon joins
     * the folder ({@link LauncherWidgetRepository#mergeIntoFolder}), in one commit. The session
     * carries on with the folder selected; the dragged icon is gone, so the cross on the border
     * tab does not bring it back, as it does not bring back a widget dropped in the bin.
     */
    private boolean finishMerge(@NonNull LauncherWidgetRecord record,
                                @NonNull LauncherWidgetRecord target) {
        int appWidgetId = record.appWidgetId;
        boolean lifted = edit.lifted;
        clearMergeTarget();
        // Straight to the store, as a move commits: the session settles the page itself below.
        LauncherWidgetRecord folder = mergeOnHome(record, target);
        if (folder == null) return false;
        edit.moveCandidate = null;
        edit.dragStartBounds = null;
        edit.turn.createdPage = -1;
        if (lifted) returnDraggedCell(appWidgetId);
        clearDisplacementPreview(false);
        WidgetCellView cell = pane.grid().cellForId(target.appWidgetId);
        if (cell != null) { cell.animate().cancel(); cell.setScaleX(1f); cell.setScaleY(1f); }
        // A page the drag made, or one the icon was the last thing on, goes again.
        trimPages();
        LauncherWidgetRecord settled = widgets.repository().get(folder.appWidgetId);
        if (settled != null) currentPage = settled.page;
        clampCurrentPage();
        WidgetEditOverlayView overlay = pane.widgetEditOverlay();
        overlay.setDragging(false);
        overlay.setGhostBounds(null);
        edit = null;
        render();
        if (iconLiftSession) {
            // A lifted icon's merge is the end of it: no session carries on with the folder.
            exitEditMode(false);
        } else {
            if (settled != null) beginEditSession(settled.appWidgetId);
            if (edit == null) exitEditMode();
        }
        if (lifted) {
            pane.widgetDragLayer().drop(settled == null ? null : paneBounds(settled.cell),
                !host.reducedMotion());
        }
        return true;
    }

    /**
     * Icon {@code record} dropped on {@code target} through the one writer: a folder named as
     * {@link HomeFolderPolicy#merge} names it, in the target's place under the target's key, or
     * the icon joins the folder. A lifted icon's merge offers the Undo. The folder as stored, or
     * null when it was refused.
     */
    @Nullable
    private LauncherWidgetRecord mergeOnHome(@NonNull LauncherWidgetRecord record,
                                             @NonNull LauncherWidgetRecord target) {
        if (!HomeFolderPolicy.canTarget(record, target, folderCapacity)) return null;
        LauncherWidgetRecord.FolderApp dropped = HomeFolderPolicy.entryOf(record);
        if (dropped == null) return null;
        String title = target.isFolder() ? target.folderName()
            : HomeFolderPolicy.newFolderName(HomeFolderPolicy.entryOf(target),
                folderFallbackName());
        ItemWriter writer = homeWriter();
        HomeItemBackend items = homeItems();
        ItemCommand.Merge merge = new ItemCommand.Merge(items.itemIdOf(record.appWidgetId),
            items.itemIdOf(target.appWidgetId), title);
        com.termux.app.launcher.items.ItemSnapshot carried = carriedFrom(record.appWidgetId);
        String label = pane.getContext().getString(R.string.dock_item_into_folder);
        ItemWriter.Result result = iconLiftSession && carried == null
            ? writer.commit(merge, label, this::homeUndone)
            : writer.commitQuiet(merge);
        if (!result.done()) return null;
        if (carried != null) offerCarriedBack(carried, label, false, null);
        LauncherWidgetRecord folder = widgets.repository().get(target.appWidgetId);
        return folder != null && folder.isFolder() ? folder : null;
    }

    /** One atomic commit for the dragged widget and everything it pushed aside. */
    private boolean commitMove(@NonNull LauncherWidgetRecord record,
                               @NonNull WidgetEditPolicy.Candidate candidate, int page) {
        LauncherWidgetRepository repository = widgets.repository();
        if (repository.pageIdAt(page) < 0) return false;
        ItemWriter writer = homeWriter();
        HomeItemBackend items = homeItems();
        List<ItemCommand.Move> moves = new ArrayList<>();
        moves.add(new ItemCommand.Move(items.itemIdOf(record.appWidgetId),
            items.place(page, candidate.rect)));
        for (Map.Entry<Integer, WidgetCellRect> entry : candidate.displaced.entrySet()) {
            LauncherWidgetRecord neighbour = repository.get(entry.getKey());
            if (neighbour == null) return false;
            moves.add(new ItemCommand.Move(items.itemIdOf(neighbour.appWidgetId),
                items.place(neighbour.page, entry.getValue())));
        }
        ItemCommand command = moves.size() == 1 ? moves.get(0) : new ItemCommand.MoveAll(moves);
        // A lifted icon's move offers the one Undo; an edit session's own bar undoes its moves.
        // An app carried out of a folder offers its own, which also brings the folder back
        // (offerFolderCarryUndo), so the move raises no notice of its own.
        return (iconLiftSession && carriedFrom(record.appWidgetId) == null
            ? writer.commit(command, pane.getContext().getString(R.string.home_item_moved),
                this::homeUndone)
            : writer.commitQuiet(command)).done();
    }

    // ---- An icon lifted off Home, and the Remove and Uninstall targets ------------------------

    /** A finger holding a Home app icon whose App menu is open, until it lifts the icon or lets go. */
    private static final class IconHold {
        final int appWidgetId;
        final float downRawX, downRawY;
        /** A locked layout has said so once in this hold; it does not say it again per move. */
        boolean refused;

        IconHold(int appWidgetId, float downRawX, float downRawY) {
            this.appWidgetId = appWidgetId;
            this.downRawX = downRawX;
            this.downRawY = downRawY;
        }
    }

    @Nullable private IconHold hold;
    /** The edit session open now was opened by lifting an icon, and closes with its drop. */
    private boolean iconLiftSession;
    /** The icon carried out of an open folder, 0 for none; its finger is on the popup's cell. */
    private int folderCarryId;
    /** That popup cell, the picture the carried icon is drawn from. */
    @Nullable private View folderCarrySource;
    private boolean destroyed;

    /**
     * The targets' pills and the dragged icon's picture, drawn in the window's overlay while an
     * icon is dragged; made on the first drag.
     */
    @Nullable private LiftOverlay liftOverlay;
    /** Where the targets are, on screen, and which they are; null while none are up. */
    @Nullable private HomeDropTargets.Layout dropLayout;
    @Nullable private List<HomeDropTargets.Target> dropKinds;
    /** The cell the overlay's picture of the dragged icon stands in for, hidden meanwhile. */
    @Nullable private View carriedCell;
    private final int[] carriedLocation = new int[2];
    /** The drag layer was faded out for the picture: a page turn lifted the icon into it. */
    private boolean dragLayerHidden;

    /**
     * A long press on anything on the page ({@link HomeIconLift#onLongPress}): an app icon opens
     * its App menu and waits to see whether the finger lifts it; a folder, or an app that is gone,
     * lifts at once; a widget is edited where it stands ({@link #enterEditMode}).
     */
    private void onItemLongPressed(int appWidgetId, float rawX, float rawY) {
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        boolean iconLike = record != null && (record.isApp() || record.isFolder());
        com.termux.app.launcher.model.LauncherAppEntry entry = record != null && record.isApp()
            ? appIcons.menuEntryFor(record) : null;
        switch (HomeIconLift.onLongPress(pane.widgetEditActive(), entry != null, iconLike,
                layoutLocked)) {
            case MENU:
                if (beginIconHold(appWidgetId, entry, rawX, rawY)) return;
                // No menu to show after all: the hold lifts the icon, as a folder's does.
                if (refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT)) return;
                liftIcon(appWidgetId, rawX, rawY, rawX, rawY);
                return;
            case LIFT:
                liftIcon(appWidgetId, rawX, rawY, rawX, rawY);
                return;
            case REFUSE:
                refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT);
                return;
            case EDIT:
            default:
                enterEditMode(appWidgetId, rawX, rawY);
        }
    }

    /** Opens the App menu over the held icon and starts watching the finger; false with no menu. */
    private boolean beginIconHold(int appWidgetId,
                                  @NonNull com.termux.app.launcher.model.LauncherAppEntry entry,
                                  float rawX, float rawY) {
        dismissFolderPopup();
        WidgetCellView cell = pane.grid().cellForId(appWidgetId);
        View anchor = appIcons.viewOf(appWidgetId);
        if (anchor == null || !anchor.isAttachedToWindow()) anchor = cell;
        if (anchor == null || !host.showHomeAppMenu(entry, anchor,
                () -> removeFromHomeByMenu(appWidgetId))) return false;
        hold = new IconHold(appWidgetId, rawX, rawY);
        keepFinger(cell);
        return true;
    }

    /**
     * The finger holding the menu moved: past the lift distance it closes the menu and carries the
     * icon, unless the layout is locked, which says so once and leaves the menu up.
     */
    private void holdMoved(float rawX, float rawY) {
        IconHold held = hold;
        if (held == null) return;
        int distance = HomeIconLift.liftDistancePx(
            ViewConfiguration.get(pane.getContext()).getScaledTouchSlop());
        boolean past = HomeIconLift.pastLiftDistance(rawX - held.downRawX, rawY - held.downRawY,
            distance);
        switch (HomeIconLift.onHoldMove(past, layoutLocked, held.refused)) {
            case LIFT:
                hold = null;
                host.dismissHomeAppMenu();
                liftIcon(held.appWidgetId, held.downRawX, held.downRawY, rawX, rawY);
                break;
            case REFUSE:
                held.refused = true;
                refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT);
                break;
            case STAY:
            default:
                break;
        }
    }

    /**
     * Lifts the icon {@code appWidgetId} under the finger: the move drag edit mode uses (the ghost,
     * the neighbours stepping aside, the turn at the page's edge, a rest on another icon making a
     * folder), without the edit chrome staying once it is dropped. The drag is measured from where
     * the finger went down, so the icon is where the finger is, not a lift distance behind it.
     */
    private void liftIcon(int appWidgetId, float fromRawX, float fromRawY, float rawX, float rawY) {
        dismissFolderPopup();
        clearDisplacementPreview(false);
        iconLiftSession = true;
        if (!beginEditSession(appWidgetId)) {
            iconLiftSession = false;
            return;
        }
        beginMoveDrag(fromRawX, fromRawY);
        if (edit == null) return;
        pane.widgetEditOverlay().setDragging(true);
        keepFinger(pane.grid().cellForId(appWidgetId));
        if (fromRawX != rawX || fromRawY != rawY) moveDrag(rawX, rawY);
    }

    /**
     * The page's own swipes (paging, the palette gesture) and everything above the page leave this
     * finger alone until it lifts: it is deciding between the menu and a drag, or dragging.
     */
    private static void keepFinger(@Nullable View cell) {
        android.view.ViewParent parent = cell == null ? null : cell.getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
    }

    /**
     * Whether the dragged icon is over a drop target: the targets come up once an icon or a folder
     * has travelled, and while the finger is over one nothing on the page is on offer and the
     * page holds still. The pill under the finger lights, with a tick as it does.
     */
    private boolean overDropTarget(@NonNull LauncherWidgetRecord record, float rawX, float rawY) {
        if (!record.isApp() && !record.isFolder()) return false;
        if (!edit.targetsShown) {
            int slop = ViewConfiguration.get(pane.getContext()).getScaledTouchSlop();
            if (!HomeIconLift.pastLiftDistance(rawX - edit.dragStartRawX,
                    rawY - edit.dragStartRawY, slop)) return false;
            // Asked once per drag: a window with no room for them does not ask on every move.
            edit.targetsShown = true;
            showDropTargets(record, rawX, rawY);
        }
        HomeDropTargets.Layout layout = dropLayout;
        if (layout == null) return false;
        int over = HomeDropTargets.hit(layout, rawX, rawY);
        if (over == edit.dropTarget) return over >= 0;
        edit.dropTarget = over;
        if (liftOverlay != null) liftOverlay.highlight(over);
        if (over < 0) return false;
        Haptics.tick(pane, HapticFeedbackConstants.CLOCK_TICK);
        // Onto a target: what the page was offering goes, once, until the finger comes back.
        stopPageOffers();
        return true;
    }

    /**
     * The finger is over somewhere the page does not take the icon from (a drop target, the
     * dock): the page's edge turn, merge ring, ghost and neighbour preview go, until it comes back.
     */
    private void stopPageOffers() {
        pane.removeCallbacks(edgeFlip);
        edit.turn.edgeDirection = 0;
        clearMergeTarget();
        edit.moveCandidate = null;
        WidgetEditOverlayView overlay = pane.widgetEditOverlay();
        overlay.setGhostBounds(null);
        overlay.clearRefusal();
        previewDisplacement(Collections.emptyMap());
    }

    /**
     * Puts the targets up just under the system bar: Remove, and Uninstall for an app that can be
     * uninstalled. Measured and placed once here; the drag only hit-tests them.
     */
    private void showDropTargets(@NonNull LauncherWidgetRecord record, float rawX, float rawY) {
        LiftOverlay overlay = liftOverlay;
        if (overlay == null) {
            overlay = new LiftOverlay(pane);
            liftOverlay = overlay;
        }
        List<HomeDropTargets.Target> kinds = LiftDropPolicy.targetsFor(record.isFolder()
            ? LiftDropPolicy.Item.HOME_FOLDER : LiftDropPolicy.Item.HOME_APP, canUninstall(record));
        HomeDropTargets.Layout layout = overlay.showTargets(kinds,
            host.homeDropTargetDress(), !host.reducedMotion());
        if (layout == null) return;
        dropLayout = layout;
        dropKinds = kinds;
        carryInOverlay(overlay, rawX, rawY);
    }

    /**
     * The dragged icon, while the targets are up: a picture of its cell drawn in the same overlay,
     * over the pills, so it can travel up into the status chrome's band. The page clips its own
     * cells (and the status bar is drawn over the page), so the icon in the grid is hidden for as
     * long as the picture stands in for it. One cell's pixels, let go with the targets.
     */
    private void carryInOverlay(@NonNull LiftOverlay overlay, float rawX, float rawY) {
        if (edit == null) return;
        if (edit.lifted) {
            carryFolderMemberInOverlay(overlay, rawX, rawY);
            return;
        }
        WidgetCellView cell = pane.grid().cellForId(edit.appWidgetId);
        if (cell == null || cell.getWidth() <= 0 || cell.getHeight() <= 0) return;
        android.graphics.Bitmap bitmap;
        try {
            bitmap = android.graphics.Bitmap.createBitmap(cell.getWidth(), cell.getHeight(),
                android.graphics.Bitmap.Config.ARGB_8888);
        } catch (RuntimeException | OutOfMemoryError failure) {
            return;
        }
        cell.draw(new android.graphics.Canvas(bitmap));
        cell.getLocationOnScreen(carriedLocation);
        android.graphics.drawable.BitmapDrawable picture =
            new android.graphics.drawable.BitmapDrawable(pane.getResources(), bitmap);
        if (!overlay.carry(picture, bitmap.getWidth(), bitmap.getHeight(),
                carriedLocation[0] - rawX, carriedLocation[1] - rawY, rawX, rawY)) return;
        carriedCell = cell;
        // An icon lifted while it is still growing in stands at rest, hidden, under the finger.
        cell.animate().cancel();
        cell.setAlpha(0f);
    }

    /**
     * {@link #carryInOverlay} for an icon carried out of a folder: its picture is the popup's cell,
     * centred under the finger, and the page's drag layer, which drew it until now, steps aside.
     */
    private void carryFolderMemberInOverlay(@NonNull LiftOverlay overlay, float rawX, float rawY) {
        View source = folderCarrySource;
        if (source == null || edit.appWidgetId != folderCarryId
            || source.getWidth() <= 0 || source.getHeight() <= 0) return;
        android.graphics.Bitmap bitmap;
        try {
            bitmap = android.graphics.Bitmap.createBitmap(source.getWidth(), source.getHeight(),
                android.graphics.Bitmap.Config.ARGB_8888);
        } catch (RuntimeException | OutOfMemoryError failure) {
            return;
        }
        source.draw(new android.graphics.Canvas(bitmap));
        android.graphics.drawable.BitmapDrawable picture =
            new android.graphics.drawable.BitmapDrawable(pane.getResources(), bitmap);
        if (!overlay.carry(picture, bitmap.getWidth(), bitmap.getHeight(),
                -bitmap.getWidth() / 2f, -bitmap.getHeight() / 2f, rawX, rawY)) return;
        pane.widgetDragLayer().setPictureHidden(true);
        dragLayerHidden = true;
    }

    /** Puts the overlay's picture of the dragged icon under the finger. */
    private void placeCarried(float rawX, float rawY) {
        if (liftOverlay != null) liftOverlay.moveTo(rawX, rawY);
    }

    /** Takes the targets down, if they are up, and lets the picture of the icon go. */
    private void hideDropTargets() {
        if (edit != null) edit.dropTarget = -1;
        dropLayout = null;
        dropKinds = null;
        if (liftOverlay != null) liftOverlay.release();
        if (carriedCell != null) carriedCell.setAlpha(1f);
        carriedCell = null;
        if (dragLayerHidden) pane.widgetDragLayer().setPictureHidden(false);
        dragLayerHidden = false;
    }

    /**
     * Whether the app behind an icon can be uninstalled from here: an Android app of this profile,
     * installed, not part of the system image, and not this launcher.
     */
    private boolean canUninstall(@NonNull LauncherWidgetRecord record) {
        return record.isApp() && LiftOverlay.canUninstall(pane.getContext(), record.appRef());
    }

    /**
     * The drag let go over a target. Uninstall: the icon goes back where it came from, as a
     * cancelled drag does, and the system's uninstall flow opens for its app. Remove: the item
     * leaves from where it is in the air (nothing flies back to its cell first), and the page says
     * so with an Undo.
     */
    private void dropOnTarget(@NonNull HomeDropTargets.Target target) {
        int appWidgetId = edit.appWidgetId;
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        if (target == HomeDropTargets.Target.UNINSTALL || record == null) {
            endMoveDrag(true);
            if (record != null) requestUninstall(record);
            return;
        }
        leaveHome(appWidgetId, true);
    }

    /**
     * The dragged app icon was let go over the dock. Taken, it moves there (Launcher3's way: an
     * icon is moved, not copied, so no Undo follows); refused, it goes back to its cell, as a
     * cancelled drag does, and the dock has said why.
     */
    private void dropOnDock(@NonNull ItemTarget dock) {
        int appWidgetId = edit.appWidgetId;
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        // A folder goes onto the deck as the same folder (FolderTransfer), with an Undo that brings
        // it back; over a pin it parts the row, as a folder never goes into a folder.
        Payload payload = record == null ? null : dragPayload(record);
        ItemTarget.Landing landing = payload == null ? null
            : dock.landing(payload, edit.lastRawX, edit.lastRawY);
        ItemTarget.Dropped dropped = landing == null ? ItemTarget.Dropped.REFUSED
            : dock.drop(payload, landing);
        dock.leave();
        if (!dropped.taken) {
            endMoveDrag(true);
            return;
        }
        boolean carried = carriedFrom(appWidgetId) != null;
        leaveHome(appWidgetId, false, record.isFolder() || carried ? dropped.takeBack : null);
    }

    /** Home folder {@code record} as the dock holds it: the same name, apps, order and look. */
    @NonNull
    private static com.termux.app.launcher.model.PinnedFolderItem dockFolderOf(
            @NonNull LauncherWidgetRecord record) {
        return com.termux.app.launcher.items.FolderTransfer.toDock(record,
            java.util.UUID.randomUUID().toString());
    }

    /**
     * Ends the drag with the icon leaving Home from where it is in the air (nothing flies back to
     * its cell first): dropped on Remove, with an Undo, or moved to the dock, without one.
     */
    private void leaveHome(int appWidgetId, boolean offerUndo) {
        leaveHome(appWidgetId, offerUndo, null);
    }

    /**
     * {@link #leaveHome(int, boolean)}; with {@code dockBack} (a folder the dock took) the move
     * offers an Undo that puts it back on Home and has the dock give it back.
     */
    private void leaveHome(int appWidgetId, boolean offerUndo,
                           @Nullable ItemTarget.Dropped.TakeBack dockBack) {
        boolean created = edit.turn.createdPage >= 0;
        edit.turn.createdPage = -1;
        // The session's end forgets the carry out of a folder: what it goes back to is kept here.
        com.termux.app.launcher.items.ItemSnapshot carriedFrom = carriedFrom(appWidgetId);
        WidgetCellView cell = pane.grid().cellForId(appWidgetId);
        exitEditMode(true);
        if (cell != null) {
            // Hidden where it stands until the store has let it go, after this touch has ended.
            cell.animate().cancel();
            cell.setTranslationX(0f);
            cell.setTranslationY(0f);
            cell.setTranslationZ(0f);
            cell.setVisibility(View.INVISIBLE);
        }
        // The cell is the view this touch is still being delivered through: it leaves the grid on
        // the next turn of the loop, not from inside its own dispatch.
        pane.post(() -> {
            if (destroyed) return;
            if (created) {
                // The page this drag made goes again; the record never left its own page.
                trimPages();
                clampCurrentPage();
                render();
            }
            takeOffHome(appWidgetId, cell, offerUndo, dockBack, carriedFrom);
        });
    }

    /**
     * The App menu's Remove from Home: what a drop on the Remove target does, with the same Undo.
     * A locked layout refuses it as it refuses the lift.
     */
    private void removeFromHomeByMenu(int appWidgetId) {
        if (destroyed || refusedWhileLocked(HomeLayoutLock.Edit.HOLD_TO_EDIT)) return;
        if (edit != null && edit.appWidgetId == appWidgetId) exitEditMode();
        takeOffHome(appWidgetId, null, true);
    }

    /**
     * Takes the item off Home, and with {@code offerUndo} offers it back for
     * {@link HomeItemUndo#HOLD_MS}.
     */
    private void takeOffHome(int appWidgetId, @Nullable WidgetCellView hidden, boolean offerUndo) {
        takeOffHome(appWidgetId, hidden, offerUndo, null);
    }

    /**
     * {@link #takeOffHome(int, WidgetCellView, boolean)}; a folder the dock took with
     * {@code dockBack} is offered back instead ({@link #moveOffHomeToDock}).
     */
    private void takeOffHome(int appWidgetId, @Nullable WidgetCellView hidden, boolean offerUndo,
                             @Nullable ItemTarget.Dropped.TakeBack dockBack) {
        takeOffHome(appWidgetId, hidden, offerUndo, dockBack, null);
    }

    /**
     * {@link #takeOffHome(int, WidgetCellView, boolean, ItemTarget.Dropped.TakeBack)}; an app
     * carried out of a folder ({@code carriedFrom}, Home before the carry) is offered back into
     * the folder.
     */
    private void takeOffHome(int appWidgetId, @Nullable WidgetCellView hidden, boolean offerUndo,
                             @Nullable ItemTarget.Dropped.TakeBack dockBack,
                             @Nullable com.termux.app.launcher.items.ItemSnapshot carriedFrom) {
        if (destroyed) return;
        LauncherWidgetRepository repository = widgets.repository();
        LauncherWidgetRecord record = repository.get(appWidgetId);
        if (record == null) return;
        if (dockBack != null && !record.hasPlatformId()) {
            if (moveOffHomeToDock(Collections.singletonList(appWidgetId), dockBack,
                    carriedFrom)) {
                return;
            }
            // Home could not let it go: the dock gives its copy back, and it stays here.
            dockBack.takeBack();
            if (hidden != null) hidden.setVisibility(View.VISIBLE);
            pane.showNotice(pane.getContext().getString(R.string.widget_remove_failed));
            return;
        }
        int pages = repository.pageCount();
        int viewing = currentPage;
        boolean alone = repository.recordsOnPage(record.page).size() == 1;
        if (offerUndo && !record.hasPlatformId()) {
            // An icon, folder, shortcut or built-in: the one writer takes it off, with its Undo.
            android.content.Context context = pane.getContext();
            ItemCommand.Remove remove = new ItemCommand.Remove(homeItems().itemIdOf(appWidgetId));
            ItemWriter.Result removed = carriedFrom != null ? homeWriter().commitQuiet(remove)
                : homeWriter().commit(remove, context.getString(R.string.home_item_removed),
                    this::homeUndone);
            if (!removed.done()) {
                if (hidden != null) hidden.setVisibility(View.VISIBLE);
                pane.showNotice(context.getString(R.string.widget_remove_failed));
                return;
            }
            if (carriedFrom != null) {
                offerCarriedBack(carriedFrom, context.getString(R.string.home_item_removed), true,
                    null);
            }
            onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.REMOVED);
            if (alone && repository.pageCount() < pages && record.page < viewing) {
                currentPage = viewing - 1;
                render();
            }
            return;
        }
        if (widgets.removeWidget(appWidgetId) != LauncherWidgetHostController.AddResult.REMOVED) {
            // The store refused, and the page has said so: the icon is still there.
            if (hidden != null) hidden.setVisibility(View.VISIBLE);
            return;
        }
        boolean pageRemoved = alone && repository.pageCount() < pages;
        if (pageRemoved && record.page < viewing) {
            // A page before the one on screen went: the page on screen keeps its place.
            currentPage = viewing - 1;
            render();
        }
        if (!offerUndo) return;
        HomeItemUndo.Snapshot snapshot = new HomeItemUndo.Snapshot(record, pageRemoved);
        android.content.Context context = pane.getContext();
        ItemUndo.shared().offer(new ItemUndoNotices(context),
            context.getString(R.string.home_item_removed), true, () -> restoreRemoved(snapshot));
    }

    /** The Undo: the item goes back where it was ({@link HomeItemUndo}), and the page turns to it. */
    private boolean restoreRemoved(@NonNull HomeItemUndo.Snapshot snapshot) {
        if (destroyed) return false;
        HomeItemUndo.Result result = HomeItemUndo.restore(widgets.repository(), snapshot);
        if (result == null) return false;
        currentPage = result.record.page;
        render();
        return true;
    }

    // ---- Apps that were uninstalled --------------------------------------------------------

    private boolean sweptUninstalled;

    /**
     * An app uninstalled for good takes its icons, folder places and shortcuts off Home, as
     * Remove from Home does but without the Undo ({@link HomeUninstallPolicy}). An update, an
     * archived app, a disabled or suspended one and a paused profile keep theirs.
     */
    private void onPackageRemoved(@NonNull String packageName, @NonNull android.os.UserHandle user) {
        if (destroyed) return;
        android.content.Context context = pane.getContext();
        boolean installed = false;
        boolean archived = false;
        if (user.equals(android.os.Process.myUserHandle())) {
            HomePackageProbe.State state = HomePackageProbe.stateOfOwn(context, packageName);
            installed = state == HomePackageProbe.State.INSTALLED
                || state == HomePackageProbe.State.UNKNOWN;
            archived = state == HomePackageProbe.State.ARCHIVED;
        }
        if (HomeUninstallPolicy.decide(HomeUninstallPolicy.Event.REMOVED, false, true, archived,
            installed, false) != HomeUninstallPolicy.Decision.REMOVE) return;
        dropApps(ref -> packageName.equals(ref.packageName)
            && HomePackageProbe.isInProfile(context, ref, user));
    }

    /**
     * Once per launch: Home items whose package is no longer installed in this profile, stranded
     * while the launcher was not running, go. A package the package manager cannot answer for
     * stays.
     */
    private void sweepUninstalled() {
        if (sweptUninstalled || destroyed) return;
        sweptUninstalled = true;
        android.content.Context context = pane.getContext();
        java.util.Set<String> gone = new java.util.HashSet<>();
        java.util.Set<String> checked = new java.util.HashSet<>();
        java.util.List<com.termux.app.launcher.model.AppRef> refs = new ArrayList<>();
        for (LauncherWidgetRecord record : widgets.repository().records()) {
            com.termux.app.launcher.model.AppRef ref = record.appRef();
            if (ref != null) refs.add(ref);
            for (LauncherWidgetRecord.FolderApp member : record.folderApps()) refs.add(member.app());
            if (record.isShortcut()) {
                refs.add(new com.termux.app.launcher.model.AppRef(
                    record.provider.getPackageName(), "", -1, record.profileSerial, false, ""));
            }
        }
        for (com.termux.app.launcher.model.AppRef ref : refs) {
            if (!checked.add(ref.packageName)
                || !HomePackageProbe.isOwnProfile(context, ref)) continue;
            HomePackageProbe.State state = HomePackageProbe.stateOfOwn(context, ref.packageName);
            boolean absent = state == HomePackageProbe.State.ABSENT;
            if (HomeUninstallPolicy.decide(HomeUninstallPolicy.Event.STARTUP, false, true,
                state == HomePackageProbe.State.ARCHIVED, !absent
                    && state != HomePackageProbe.State.ARCHIVED, false)
                == HomeUninstallPolicy.Decision.REMOVE) gone.add(ref.packageName);
        }
        if (gone.isEmpty()) return;
        dropApps(ref -> gone.contains(ref.packageName)
            && HomePackageProbe.isOwnProfile(context, ref));
    }

    private void dropApps(@NonNull java.util.function.Predicate<com.termux.app.launcher.model.AppRef> gone) {
        if (widgets.repository().removeApps(gone) <= 0) return;
        if (!dragMadePage()) trimPages();
        clampCurrentPage();
        render();
    }

    /** The system's uninstall flow for the app behind {@code record}, as the App menu's row opens it. */
    private void requestUninstall(@NonNull LauncherWidgetRecord record) {
        com.termux.app.launcher.model.AppRef ref = record.appRef();
        if (ref == null) return;
        try {
            android.content.Intent intent = new android.content.Intent(
                android.content.Intent.ACTION_DELETE,
                android.net.Uri.parse("package:" + ref.packageName));
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            pane.getContext().startActivity(intent);
        } catch (RuntimeException ignored) {
            // No uninstaller to hand over to: the icon is back in its cell, and nothing else moved.
        }
    }


    // ---- A widget carried out of the picker -------------------------------------------------

    /**
     * The id the snap runs the carried widget under. It has no {@code appWidgetId} until it binds,
     * and the snap needs one to leave out of the page it is measuring against; no real widget can
     * ever carry this value, so nothing on the page is accidentally ignored.
     */
    private static final int CARRIED_APP_WIDGET_ID = Integer.MIN_VALUE;

    /** A widget on its way from a picker card to the cell the finger is choosing for it. */
    private static final class CarryState {
        @NonNull final WidgetProviderItem item;
        /**
         * The page under the finger: the one on screen when the card was held, until a rest in
         * the pane's edge band turns it, making one past the last page if it has to.
         */
        final PageTurn turn = new PageTurn();
        @NonNull final WidgetCellRect span;
        /** The picture's size in grid pixels — the cell the widget will occupy, not the card. */
        final int width, height;
        @Nullable WidgetEditPolicy.Candidate candidate;
        /** Where the finger last was, so a page turn can measure the new page under it. */
        float lastRawX, lastRawY;
        CarryState(@NonNull WidgetProviderItem item, int page, @NonNull WidgetCellRect span,
                   int width, int height, float rawX) {
            this.item = item; this.span = span;
            this.width = width; this.height = height;
            turn.start(page, rawX);
        }
    }

    @Nullable private CarryState carry;

    private final WidgetPaneView.CarryListener carryListener = new WidgetPaneView.CarryListener() {
        @Override public void onCarryMove(float rawX, float rawY) { carryTo(rawX, rawY); }
        @Override public void onCarryEnd(float rawX, float rawY, boolean canceled) {
            endCarry(rawX, rawY, canceled);
        }
    };

    /**
     * A card was held: the widget comes out of the sheet and follows the finger. The picture is
     * the card's own, drawn at the size the widget will be on the grid, so what the finger carries
     * and what the target under it outlines are the same shape.
     *
     * <p>A page with no room is no reason to refuse: resting the widget in the pane's trailing
     * edge band turns to the next page, and makes one past the last. Only a widget larger than the whole grid is refused, as its greyed card
     * refuses the tap, so the one rule about space is stated in one place.
     */
    void beginCarry(@NonNull WidgetProviderItem item, @NonNull View card, float rawX, float rawY) {
        if (carry != null || edit != null || awaitingExternal) return;
        if (!fitsGrid(item)) return;
        WidgetCellRect span = new WidgetCellRect(0, 0, item.columnSpan, item.rowSpan);
        Rect cell = pane.grid().metrics().boundsFor(span);
        if (cell.width() <= 0 || cell.height() <= 0) return;
        // The slot is the card's picture of the widget; the card around it is a list row.
        View picture = card.findViewWithTag("slot");
        if (picture == null) picture = card;
        CarryState state = new CarryState(item, currentPage, span, cell.width(), cell.height(), rawX);
        if (!pane.widgetDragLayer().lift(picture, carriedBounds(state, rawX, rawY))) return;
        carry = state;
        pane.beginCarry(carryListener);
        // The sheet has done its job; the page under it is what the rest of this gesture is about.
        pane.picker().close();
        carryTo(rawX, rawY);
    }

    /** Where the carried picture sits for a finger at {@code rawX, rawY}, in pane coordinates. */
    @NonNull private Rect carriedBounds(@NonNull CarryState state, float rawX, float rawY) {
        pane.getLocationOnScreen(paneLocation);
        int centerX = Math.round(rawX - paneLocation[0]);
        int centerY = Math.round(rawY - paneLocation[1]);
        return new Rect(centerX - state.width / 2, centerY - state.height / 2,
            centerX - state.width / 2 + state.width, centerY - state.height / 2 + state.height);
    }

    /**
     * The carried widget follows the finger, and the page says where it would land. The snap and
     * the shuffle are the ones a widget already on the page gets when it is moved — the carried
     * widget is simply one the page has never seen, so nothing is left out of the measurement.
     */
    private void carryTo(float rawX, float rawY) {
        CarryState state = carry;
        if (state == null) return;
        state.lastRawX = rawX;
        state.lastRawY = rawY;
        pane.widgetDragLayer().moveTo(carriedBounds(state, rawX, rawY));
        watchPageEdge(state.turn, rawX);
        updateCarryCandidate(state);
    }

    /**
     * The cell the carried widget would take on the page under it, and what that page would have
     * to shuffle to give it; red where the page has no room, as an edit-mode move shows it.
     */
    private void updateCarryCandidate(@NonNull CarryState state) {
        Rect picture = carriedBounds(state, state.lastRawX, state.lastRawY);
        if (!overGrid(picture.centerX(), picture.centerY())) {
            // Off the page: nothing is being offered a cell, so nothing is outlined or pushed.
            state.candidate = null;
            pane.widgetDragLayer().setGhost(null, true);
            previewDisplacement(Collections.emptyMap());
            return;
        }
        Rect dragged = new Rect(picture);
        dragged.offset(-pane.grid().getLeft(), -pane.grid().getTop());
        WidgetEditPolicy.Candidate candidate = WidgetEditPolicy.snapMove(pane.grid().metrics(),
            widgets.repository().recordsOnPage(state.turn.page), CARRIED_APP_WIDGET_ID,
            state.span,
            dragged);
        state.candidate = candidate;
        pane.widgetDragLayer().setGhost(paneBounds(candidate.rect), candidate.valid);
        previewDisplacement(candidate.valid ? candidate.displaced : Collections.emptyMap());
    }

    /**
     * The carried widget rested in the edge band: the next page comes in under it, exactly as it
     * does for a widget moved in edit mode. The picture is already in the drag layer, so nothing
     * has to be lifted first.
     */
    private boolean flipCarryPage(@NonNull CarryState state) {
        if (!mayTurn(state.turn) || !turnPage(state.turn)) return false;
        updateCarryCandidate(state);
        return true;
    }

    /** Whether a point in pane coordinates is over the page's grid. */
    private boolean overGrid(int paneX, int paneY) {
        WidgetGridView grid = pane.grid();
        return paneX >= grid.getLeft() && paneX < grid.getRight()
            && paneY >= grid.getTop() && paneY < grid.getBottom();
    }

    /**
     * The finger let go. Over a cell the page can give it, the widget binds there through the
     * same add every tap uses; anywhere else the carry simply ends and nothing is added — the
     * sheet has closed and reopening it under a finger that has already left would be a second
     * gesture, not the end of this one.
     */
    private void endCarry(float rawX, float rawY, boolean canceled) {
        CarryState state = carry;
        carry = null;
        syncNewPageCue(null);
        if (state == null) return;
        pane.removeCallbacks(edgeFlip);
        state.turn.edgeDirection = 0;
        Rect picture = carriedBounds(state, rawX, rawY);
        WidgetEditPolicy.Candidate candidate = state.candidate;
        boolean over = !canceled && overGrid(picture.centerX(), picture.centerY());
        boolean refused = over && candidate != null && !candidate.valid;
        boolean placed = over && candidate != null && candidate.valid
            && placeCarried(state, candidate);
        pane.widgetDragLayer().setGhost(null, true);
        // A placement renders the page from the repository, which is where the neighbours now are.
        clearDisplacementPreview(!placed);
        pane.widgetDragLayer().drop(placed ? paneBounds(candidate.rect) : null,
            !host.reducedMotion());
        trimCarryPage(state, true);
        if (refused) pane.showNotice(pane.getContext().getString(R.string.widget_no_room_on_page));
    }

    /**
     * The carry is over: a page it made and left empty goes again, as it does after an edit-mode
     * move. A page the widget landed on, or is waiting on a bind for, is kept by the trim itself.
     */
    private void trimCarryPage(@NonNull CarryState state, boolean redraw) {
        trimDragPage(state.turn, redraw);
    }

    /** {@link #trimCarryPage} for any drag that turns pages: the page it made goes if left empty. */
    private void trimDragPage(@NonNull PageTurn turn, boolean redraw) {
        if (turn.createdPage < 0) return;
        turn.createdPage = -1;
        int before = currentPage;
        trimPages();
        clampCurrentPage();
        if (!redraw) return;
        render();
        // The page on screen was the one taken away: the one before it comes back in.
        if (currentPage < before) pane.slideInFrom(-1);
    }

    /**
     * Commits the drop: the neighbours the target pushes aside move first, because the cell has to
     * be free before the add can reserve it, and they go back if the add is refused.
     */
    private boolean placeCarried(@NonNull CarryState state,
                                 @NonNull WidgetEditPolicy.Candidate candidate) {
        LauncherWidgetRepository repository = widgets.repository();
        // The page under the finger was taken away while the widget was in the air.
        if (state.turn.page < 0 || state.turn.page >= repository.pageCount()) return false;
        // Under edit mode the add (the neighbours it pushed aside with it) is one Undo step.
        EditSnapshot addMark = editModeVisit ? layoutBefore(state.turn) : null;
        List<LauncherWidgetRecord> restore = Collections.emptyList();
        if (!candidate.displaced.isEmpty()) {
            List<LauncherWidgetRecord> batch = new ArrayList<>();
            restore = new ArrayList<>();
            for (Map.Entry<Integer, WidgetCellRect> entry : candidate.displaced.entrySet()) {
                LauncherWidgetRecord neighbour = repository.get(entry.getKey());
                if (neighbour == null) return false;
                restore.add(neighbour);
                batch.add(neighbour.withCell(entry.getValue()));
            }
            if (!repository.putRecords(batch)) return false;
        }
        LauncherWidgetHostController.AddResult result = beginAddAt(state.item, candidate.rect,
            state.turn.page, repository.revision());
        if (result == LauncherWidgetHostController.AddResult.STARTED) {
            awaitingExternal = true;
            WidgetAddTransaction pending = repository.pending();
            if (addMark != null && pending != null) pendingAdd = new PendingAdd(addMark, pending.appWidgetId, null);
            render();
            return true;
        }
        if (result == LauncherWidgetHostController.AddResult.READY) {
            liveOrigin = null;
            render();
            if (addMark != null) {
                int added = addedSince(addMark);
                if (added != NO_THING_WIDGET) recordAddStep(addMark, added);
            }
            return true;
        }
        if (!restore.isEmpty()) repository.putRecords(restore);
        liveOrigin = null;
        pane.showNotice(result == LauncherWidgetHostController.AddResult.NO_SPACE
            ? pane.getContext().getString(R.string.widget_no_room_on_page)
            : messageFor(result));
        render();
        return false;
    }

    // ---- An app carried in from the drawer ----------------------------------------------------

    /**
     * An app icon on its way from the drawer to the cell the finger is choosing for it. The drawer
     * started the platform drag and went; from here the pane follows it exactly as it follows a
     * widget carried out of the picker: the same drag layer, edge bands, page turns and ghost.
     */
    private static final class AppDropState {
        @NonNull final HomeAppDrop drop;
        final PageTurn turn = new PageTurn();
        /** The free cell nearest the finger on the page under it; null off the grid or when full. */
        @Nullable WidgetCellRect cell;
        float lastRawX, lastRawY;
        /** The dock's row took the finger last time (its gap is open): the page offers nothing. */
        boolean overDock;
        /** What the dock is shown while the app hovers it, made once. */
        @Nullable Payload payload;
        /** The cell the finger was over when the target was last worked out, to skip repeats. */
        int lastColumn = -1, lastRow = -1, lastPage = -1;
        AppDropState(@NonNull HomeAppDrop drop, int page, float rawX, float rawY) {
            this.drop = drop;
            lastRawX = rawX;
            lastRawY = rawY;
            turn.start(page, rawX);
        }
    }

    @Nullable private AppDropState appDrop;

    /**
     * Whether an app dragged in from the drawer can be taken now: not while the layout is
     * locked, and not while another drag, edit session or widget add is already in flight.
     */
    public boolean canTakeAppDrop() {
        return HomeAppDropPolicy.handsOverToHome(true, layoutLocked,
            carry != null || edit != null || appDrop != null || awaitingExternal);
    }

    /**
     * The drawer handed over a drag carrying {@code drop}: the icon is picked up here, under the
     * finger, on the page in front, at the size the drawer was carrying it so it does not jump; it
     * takes Home's own size as it settles into a cell. The pane is told where the finger goes from
     * now on by the platform drag's location events, and by the drawer, through the drop's
     * follower, for the events its views still catch while it closes.
     */
    public void onAppDropStarted(@NonNull HomeAppDrop drop, float rawX, float rawY) {
        if (!canTakeAppDrop()) return;
        dismissFolderPopup();
        AppDropState state = new AppDropState(drop, currentPage, rawX, rawY);
        appDrop = state;
        if (drop.isCarriedOutside()) {
            // Its carrier draws the icon above the window; the page, which clips its layer, only
            // outlines the cell it would take.
            pane.widgetDragLayer().carryGhostOnly();
        } else {
            int liftPx = drop.liftPx > 0 ? drop.liftPx : appDropIconPx();
            pane.widgetDragLayer().liftIcon(drop.icon, liftPx, appDropBounds(rawX, rawY));
        }
        drop.follow(new HomeAppDrop.Follower() {
            @Override public void moveTo(float x, float y) {
                if (appDrop == state) appDropTo(state, x, y);
            }

            @Override public boolean releaseAt(float x, float y) {
                return appDrop == state && endAppDrop(x, y, false);
            }

            @Override public void leave() {
                if (appDrop != state) return;
                pane.removeCallbacks(edgeFlip);
                state.turn.edgeDirection = 0;
                clearAppDropTarget(state);
            }

            @Override public void cancel() {
                if (appDrop == state) endAppDrop(state.lastRawX, state.lastRawY, true);
            }
        });
        appDropTo(state, rawX, rawY);
    }

    /** The icon's size on this grid, as a Home icon in one cell is drawn. */
    private int appDropIconPx() {
        Rect cell = pane.grid().metrics().boundsFor(new WidgetCellRect(0, 0, 1, 1));
        float density = pane.getResources().getDisplayMetrics().density;
        return HomeAppIconMetrics.of(cell.width(), cell.height(), 0, density,
            appIcons.style().iconScale()).iconPx;
    }

    /** Where the carried icon's cell-sized box sits for a finger at {@code rawX, rawY}. */
    @NonNull private Rect appDropBounds(float rawX, float rawY) {
        Rect cell = pane.grid().metrics().boundsFor(new WidgetCellRect(0, 0, 1, 1));
        pane.getLocationOnScreen(paneLocation);
        int centerX = Math.round(rawX - paneLocation[0]);
        int centerY = Math.round(rawY - paneLocation[1]);
        int width = Math.max(1, cell.width());
        int height = Math.max(1, cell.height());
        return new Rect(centerX - width / 2, centerY - height / 2,
            centerX - width / 2 + width, centerY - height / 2 + height);
    }

    private final View.OnDragListener appDropListener = (view, event) -> {
        Object local = event.getLocalState();
        if (!(local instanceof HomeAppDrop)) return false;
        AppDropState state = appDrop;
        boolean ours = state != null && state.drop == local;
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                // Interested in every app drag: the hand-over may start it before it reaches us.
                return true;
            case DragEvent.ACTION_DRAG_LOCATION:
                if (ours) {
                    view.getLocationOnScreen(paneLocation);
                    appDropTo(state, paneLocation[0] + event.getX(), paneLocation[1] + event.getY());
                }
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
                // Over something else that takes drags: nothing here is on offer meanwhile.
                if (ours) clearAppDropTarget(state);
                return true;
            case DragEvent.ACTION_DROP:
                if (!ours) return false;
                view.getLocationOnScreen(paneLocation);
                return endAppDrop(paneLocation[0] + event.getX(), paneLocation[1] + event.getY(),
                    false);
            case DragEvent.ACTION_DRAG_ENDED:
                // Released anywhere the pane did not hear of, or cancelled: nothing is put down.
                if (ours) endAppDrop(state.lastRawX, state.lastRawY, true);
                return true;
            default:
                return true;
        }
    };

    /** The carried icon follows the finger, and the page outlines the cell it would take. */
    private void appDropTo(@NonNull AppDropState state, float rawX, float rawY) {
        state.lastRawX = rawX;
        state.lastRawY = rawY;
        pane.widgetDragLayer().moveTo(appDropBounds(rawX, rawY));
        if (appDropOverDock(state, rawX, rawY)) return;
        watchPageEdge(state.turn, rawX);
        updateAppDropTarget(state, false);
    }

    /**
     * An app from the drawer is over the dock's row: the row opens a gap at the finger and the page
     * offers nothing meanwhile. Only an app of its own takes the row; a shortcut, or an icon its
     * carrier has already shown to the dock, does not.
     */
    private boolean appDropOverDock(@NonNull AppDropState state, float rawX, float rawY) {
        ItemTarget dock = dockTakesAppDrop(state.drop) ? host.dockTarget() : null;
        if (dock != null && state.payload == null) state.payload = new Payload.App(state.drop.app);
        boolean over = dock != null && dock.hover(state.payload, rawX, rawY);
        if (over == state.overDock) return over;
        state.overDock = over;
        if (over) {
            pane.removeCallbacks(edgeFlip);
            state.turn.edgeDirection = 0;
            clearAppDropTarget(state);
        } else if (dock != null) {
            dock.leave();
        }
        return over;
    }

    private static boolean dockTakesAppDrop(@NonNull HomeAppDrop drop) {
        return !drop.isCarriedOutside() && drop.shortcut() == null && drop.folder() == null
            && LiftDropPolicy.accepts(LiftDropPolicy.Item.DRAWER_APP, LiftDropPolicy.Place.DOCK);
    }

    /** The drag ended with the row's gap open: it closes. */
    private void leaveAppDropDock(@NonNull AppDropState state) {
        if (!state.overDock) return;
        state.overDock = false;
        ItemTarget dock = host.dockTarget();
        if (dock != null) dock.leave();
    }

    /**
     * The free cell nearest the finger on the page under it, outlined; red under the finger when
     * the page has none. Worked out again only when the finger crosses into another cell or the
     * page turns, so a finger resting in one cell costs nothing.
     */
    private void updateAppDropTarget(@NonNull AppDropState state, boolean force) {
        Rect picture = appDropBounds(state.lastRawX, state.lastRawY);
        WidgetGridView grid = pane.grid();
        if (!overGrid(picture.centerX(), picture.centerY())
            || host.isOverDock(state.lastRawX, state.lastRawY)) {
            clearAppDropTarget(state);
            return;
        }
        WidgetGridMetrics metrics = grid.metrics();
        WidgetGridDefinition definition = metrics.definition();
        int columns = definition.columns;
        int rows = definition.rows;
        Rect first = metrics.boundsFor(new WidgetCellRect(0, 0, 1, 1));
        Rect last = metrics.boundsFor(new WidgetCellRect(columns - 1, rows - 1, columns, rows));
        float pitchX = columns > 1 ? (last.exactCenterX() - first.exactCenterX()) / (columns - 1)
            : first.width();
        float pitchY = rows > 1 ? (last.exactCenterY() - first.exactCenterY()) / (rows - 1)
            : first.height();
        float column = HomeAppDropPolicy.toCellUnits(picture.centerX() - grid.getLeft(),
            first.exactCenterX(), pitchX);
        float row = HomeAppDropPolicy.toCellUnits(picture.centerY() - grid.getTop(),
            first.exactCenterY(), pitchY);
        WidgetCellRect under = HomeAppDropPolicy.cellUnder(columns, rows, column, row);
        if (!force && under.left == state.lastColumn && under.top == state.lastRow
            && state.turn.page == state.lastPage) return;
        state.lastColumn = under.left;
        state.lastRow = under.top;
        state.lastPage = state.turn.page;
        List<WidgetCellRect> occupied = new ArrayList<>();
        for (LauncherWidgetRecord record : widgets.repository().recordsOnPage(state.turn.page)) {
            occupied.add(record.cell);
        }
        state.cell = HomeAppDropPolicy.nearestFreeCell(columns, rows, occupied, column, row);
        pane.widgetDragLayer().setGhost(paneBounds(state.cell != null ? state.cell : under),
            state.cell != null);
    }

    /** Nothing on offer: off the grid, over the dock, or over something else that takes drags. */
    private void clearAppDropTarget(@NonNull AppDropState state) {
        state.cell = null;
        state.lastColumn = -1;
        state.lastRow = -1;
        state.lastPage = -1;
        pane.widgetDragLayer().setGhost(null, true);
    }

    /** The finger rested in the edge band: the next page comes in under the icon. */
    private boolean flipAppDropPage(@NonNull AppDropState state) {
        if (!mayTurn(state.turn) || !turnPage(state.turn)) return false;
        updateAppDropTarget(state, true);
        return true;
    }

    /**
     * The finger let go, or the drag ended without reaching the pane. Over a free cell the icon
     * goes there (the picture settles onto it); over a full page the page says it has no room;
     * anywhere else nothing is put down. A page the drag made and left empty goes again.
     *
     * @return whether the icon was put down, on Home or in the dock's row
     */
    private boolean endAppDrop(float rawX, float rawY, boolean canceled) {
        AppDropState state = appDrop;
        appDrop = null;
        syncNewPageCue(null);
        if (state == null) return false;
        state.drop.follow(null);
        pane.removeCallbacks(edgeFlip);
        state.turn.edgeDirection = 0;
        if (!canceled && !state.overDock) {
            state.lastRawX = rawX;
            state.lastRawY = rawY;
            updateAppDropTarget(state, true);
        }
        ItemTarget dock = !canceled && state.overDock ? host.dockTarget() : null;
        if (dock != null) {
            Payload payload = state.payload != null ? state.payload : new Payload.App(state.drop.app);
            ItemTarget.Landing landing = dock.landing(payload, rawX, rawY);
            boolean taken = landing != null && dock.drop(payload, landing).taken;
            leaveAppDropDock(state);
            if (taken) {
                // The row shows the pin; the picture simply goes, with no cell to settle onto.
                pane.widgetDragLayer().setGhost(null, true);
                pane.widgetDragLayer().drop(null, appDropIconPx(), false);
                trimDragPage(state.turn, true);
                return true;
            }
            // Refused: the row has said why, and it goes as a cancel does.
            canceled = true;
        }
        leaveAppDropDock(state);
        Rect picture = appDropBounds(rawX, rawY);
        HomeAppDropPolicy.Outcome outcome = HomeAppDropPolicy.resolve(canceled,
            host.isOverDock(rawX, rawY), overGrid(picture.centerX(), picture.centerY()),
            state.cell != null);
        WidgetCellRect cell = state.cell;
        boolean placed = outcome == HomeAppDropPolicy.Outcome.PLACE && cell != null
            && state.turn.page >= 0 && state.turn.page < widgets.repository().pageCount()
            && putDown(state.drop, state.turn.page, cell);
        WidgetDragLayerView layer = pane.widgetDragLayer();
        layer.setGhost(null, true);
        layer.drop(placed ? paneBounds(cell) : null, appDropIconPx(), !host.reducedMotion());
        trimDragPage(state.turn, true);
        if (outcome == HomeAppDropPolicy.Outcome.NO_ROOM) {
            pane.showNotice(pane.getContext().getString(R.string.widget_no_room_on_page));
        }
        return placed;
    }

    /**
     * Stores what an app drag carried at {@code cell} of {@code page}: the app's icon, or, for a
     * shortcut dragged out of the App menu, a pinned shortcut (the record a pin request makes),
     * kept pinned for this launcher so it stays when the app stops offering it.
     */
    private boolean putDown(@NonNull HomeAppDrop drop, int page, @NonNull WidgetCellRect cell) {
        java.util.List<LauncherWidgetRecord.FolderApp> folder = drop.folder();
        if (folder != null) {
            // A dock folder carried off Trmx's App deck: the same folder on Home (FolderTransfer),
            // with an Undo that takes it off Home and puts the pin back.
            LauncherWidgetRecord placed = widgets.addFolderAt(drop.label, folder,
                page, cell, drop.folderOptions());
            if (placed == null) return false;
            com.termux.app.launcher.items.FolderTransfer.PutBack undone = drop.folderUndone();
            if (undone != null) offerHomeMoveUndo(placed.appWidgetId, placed.page, undone);
            return true;
        }
        HomeAppDrop.Shortcut shortcut = drop.shortcut();
        if (shortcut == null) {
            LauncherWidgetRecord placed = widgets.addAppAt(drop.app, drop.label, page, cell);
            if (placed == null) return false;
            // An app pin carried off the dock: its Undo pins it back, then takes the icon off.
            com.termux.app.launcher.items.ItemUndo.PutBack undone = drop.appUndone();
            if (undone != null) offerAppMoveUndo(placed.appWidgetId, placed.page, undone);
            return true;
        }
        LauncherWidgetRecord placed = widgets.addShortcutAt(shortcut.packageName,
            shortcut.profileSerial, shortcut.id, drop.label, page, cell);
        if (placed == null) return false;
        HomeShortcuts.keepPinned(pane.getContext(), placed);
        return true;
    }

    /** Lets go of an app drag the pane can no longer finish; nothing is put down. */
    private void abortAppDrop(boolean redraw) {
        AppDropState state = appDrop;
        if (state == null) return;
        appDrop = null;
        syncNewPageCue(null);
        state.drop.follow(null);
        leaveAppDropDock(state);
        pane.removeCallbacks(edgeFlip);
        pane.widgetDragLayer().setGhost(null, true);
        pane.releaseWidgetDragLayer();
        trimDragPage(state.turn, redraw);
    }

    /**
     * Lets go of a carry that the pane is no longer in a position to finish. Nothing is placed, so
     * a page the carry made goes again; {@code redraw} is false once the pane is being torn down.
     */
    private void abortCarry(boolean redraw) {
        CarryState state = carry;
        if (state == null) return;
        carry = null;
        syncNewPageCue(null);
        pane.removeCallbacks(edgeFlip);
        pane.endCarry();
        pane.widgetDragLayer().setGhost(null, true);
        clearDisplacementPreview(false);
        pane.releaseWidgetDragLayer();
        trimCarryPage(state, redraw);
    }

    /**
     * The edge under the finger, and what the page has to shuffle to give the widget that span.
     * A grow that lands on a neighbour pushes it aside just as a move does, and the neighbours
     * slide to where they would go while the finger is still down.
     */
    private void resizeDrag(@NonNull WidgetEditPolicy.Handle handle, int desiredEdgePx) {
        LauncherWidgetRecord record = widgets.repository().get(edit.appWidgetId);
        if (record == null) return;
        // Same reason as the move path: a provider push mid-resize would re-inflate under the
        // finger. Asked on every move event, so the safety release trails the gesture.
        SafeLauncherAppWidgetHostView hostView = safeHostViewFor(edit.appWidgetId);
        if (hostView != null) hostView.beginDeferringUpdates();
        boolean horizontal = handle == WidgetEditPolicy.Handle.LEFT
            || handle == WidgetEditPolicy.Handle.RIGHT;
        int gridEdgePx = horizontal ? desiredEdgePx - pane.grid().getLeft()
            : desiredEdgePx - pane.grid().getTop();
        markGesture();
        edit.resizeCandidate = WidgetEditPolicy.resize(pane.grid().metrics(),
            widgets.repository().recordsOnPage(record.page), edit.appWidgetId, record.cell,
            handle, gridEdgePx, edit.minColumnSpan, edit.minRowSpan,
            edit.maxColumnSpan, edit.maxRowSpan);
        pane.widgetEditOverlay().setFrameBounds(paneBounds(edit.resizeCandidate.rect));
        pane.widgetEditOverlay().setSpan(edit.resizeCandidate.rect.columnSpan(),
            edit.resizeCandidate.rect.rowSpan());
        previewDisplacement(edit.resizeCandidate.displaced);
        showRefusal(edit.resizeCandidate.refusedBy, record.page);
    }

    /**
     * Tints the widgets that would not make room for what the finger asks, in the overlay's
     * refusing red, so a grow that stops short or a drop that springs back shows who stopped it.
     */
    private void showRefusal(@NonNull Set<Integer> refusedBy, int page) {
        if (refusedBy.isEmpty()) {
            pane.widgetEditOverlay().showRefusal(Collections.emptyList());
            return;
        }
        List<Rect> bounds = new ArrayList<>(refusedBy.size());
        for (LauncherWidgetRecord other : widgets.repository().recordsOnPage(page)) {
            if (refusedBy.contains(other.appWidgetId)) bounds.add(paneBounds(other.cell));
        }
        pane.widgetEditOverlay().showRefusal(bounds);
    }

    private void endResizeDrag() {
        SafeLauncherAppWidgetHostView resized = safeHostViewFor(edit.appWidgetId);
        if (resized != null) resized.endDeferringUpdates();
        LauncherWidgetRecord record = widgets.repository().get(edit.appWidgetId);
        WidgetEditPolicy.Candidate candidate = edit.resizeCandidate;
        edit.resizeCandidate = null;
        pane.widgetEditOverlay().flashRefusal();
        // The new span and every neighbour it pushed aside go in together: the same atomic batch
        // the move path commits, so a refused write leaves the page exactly as it was.
        if (record != null && candidate != null && !candidate.rect.equals(record.cell)
            && commitMove(record, candidate, record.page)) {
            // A render lays the neighbours out where the commit put them and drops the preview.
            render();
            return;
        }
        clearDisplacementPreview(true);
        if (record != null) {
            pane.widgetEditOverlay().setFrameBounds(paneBounds(record.cell));
            pane.widgetEditOverlay().setSpan(record.cell.columnSpan(), record.cell.rowSpan());
        }
    }

    /**
     * A resize taken away before it ended: the frame and every neighbour it was pushing go back,
     * nothing is written, so no step is kept.
     */
    private void cancelResizeDrag() {
        SafeLauncherAppWidgetHostView resized = safeHostViewFor(edit.appWidgetId);
        if (resized != null) resized.endDeferringUpdates();
        LauncherWidgetRecord record = widgets.repository().get(edit.appWidgetId);
        edit.resizeCandidate = null;
        pane.widgetEditOverlay().clearRefusal();
        clearDisplacementPreview(true);
        if (record != null) {
            pane.widgetEditOverlay().setFrameBounds(paneBounds(record.cell));
            pane.widgetEditOverlay().setSpan(record.cell.columnSpan(), record.cell.rowSpan());
        }
    }

    @NonNull private Rect paneBounds(@NonNull WidgetCellRect rect) {
        Rect bounds = pane.grid().metrics().boundsFor(rect);
        bounds.offset(pane.grid().getLeft(), pane.grid().getTop());
        return bounds;
    }

    private int dp(int value) {
        return Math.round(value * pane.getResources().getDisplayMetrics().density);
    }

    /**
     * The Home card's "Glass widgets" switch moved: every built-in widget's own On or Off is shown
     * following it, in the Appearance editor's draft
     * ({@link LauncherWidgetRepository#draftGlassFollowsPage}), and the page draws again.
     */
    public void draftBuiltinGlassFollowsPage() {
        if (widgets.repository().draftGlassFollowsPage())
            render();
    }

    /** Whether the editor's glass draft shows a widget other than the store holds it. */
    public boolean isBuiltinGlassDraftDirty() {
        return widgets.repository().isGlassDraftDirty();
    }

    /** The editor's Done: the glass draft is written, once. */
    public void commitBuiltinGlassDraft() {
        if (widgets.repository().commitGlassDraft())
            render();
    }

    /** The editor's Discard or Undo: the glass draft goes and the widgets show the store again. */
    public void discardBuiltinGlassDraft() {
        if (widgets.repository().discardGlassDraft())
            render();
    }

    private void render() {
        // A drop settling draws once it has (trimPagesUnderDrop).
        if (dropSettling) return;
        // Any surviving drag preview belongs to the layout this render is about to replace.
        clearDisplacementPreview(false);
        currentPage = Math.max(0, Math.min(widgets.repository().pageCount() - 1, currentPage));
        pane.setReducedMotion(host.reducedMotion());
        pane.render(widgets.repository(), widgets.capability(), currentPage);
        // Built-in views outlive their page so a return draws them as they were; only a widget
        // gone from the whole wall lets its view go.
        java.util.Set<Integer> live = new java.util.HashSet<>();
        for (LauncherWidgetRecord record : widgets.repository().records()) live.add(record.appWidgetId);
        builtins.retainOnly(live);
        appIcons.retainOnly(live);
        // The places a multi-pick's items left stay empty on whatever page is drawn.
        syncStackedCells();
        syncMoveActions();
        // A render hides the edit chrome. While a session is open and its widget is still on the
        // page - after a commit, a grid resize from the page's own tab, another widget arriving -
        // the chrome comes straight back at the widget's new bounds, and the host never hears the
        // session end. Only a widget that is gone ends it here.
        restoreEditChrome();
        syncEditSession();
        // A turn has moved the drag onto another page: the cue follows; a drag that ended takes it.
        syncNewPageCue(dragTurn());
        host.onWidgetPageRendered();
    }

    /** The open session again, sized for the grid the render just laid out. */
    private void restoreEditChrome() {
        if (edit == null) return;
        if (edit.lifted) { restoreCrossingChrome(); return; }
        if (!beginEditSession(edit.appWidgetId)) edit = null;
    }

    /**
     * The chrome for a page the dragged widget has not landed on. Its own frame is nowhere — the
     * widget is in the air — so the page underneath is outlined and the ghost carries the session,
     * and the ordinary "the widget is gone, end the session" rule must not fire on the way past.
     */
    private void restoreCrossingChrome() {
        WidgetEditOverlayView overlay = pane.widgetEditOverlay();
        overlay.setListener(overlayListener);
        overlay.show(new Rect(), false, false, editableOutlines(edit.appWidgetId));
        pane.setWidgetEditSelection(WidgetPaneView.NO_SELECTION, false);
        overlay.resumeMoveDrag();
    }

    @NonNull private String messageFor(LauncherWidgetHostController.AddResult result) {
        switch (result) {
            case UNSUPPORTED: return pane.getContext().getString(R.string.widget_unsupported);
            case BUSY: return pane.getContext().getString(R.string.widget_add_busy);
            case CONFIGURATION_UNAVAILABLE:
                return pane.getContext().getString(R.string.widget_configuration_unavailable);
            case STORAGE_FAILURE: return pane.getContext().getString(R.string.widget_storage_failure);
            case DECLINED: return pane.getContext().getString(R.string.widget_add_failed);
            case NO_SPACE: return pane.getContext().getString(R.string.widget_grid_full);
            case REMOVE_FAILED: return pane.getContext().getString(R.string.widget_remove_failed);
            case WALL_RESET: return pane.getContext().getString(R.string.widget_wall_reset);
            default: return pane.getContext().getString(R.string.widget_add_failed);
        }
    }

    /** What the built-ins get when the host offers nothing: no permission, no window, no face. */
    private static final class InertBuiltinHost implements BuiltinWidgetServices.Host {
        @Override public void requestCalendarPermission() { }
        @Override public boolean openCommandWindow(@NonNull List<String> command,
                                                   @Nullable String title) { return false; }
        @Override @Nullable public android.graphics.Typeface monoTypeface() { return null; }
    }

    // ---------------------------------------------------------------- one edit mode: widgets as things

    /**
     * Edit mode is open with this pane's widgets as things ({@link #thingProvider}): the widget
     * session's history lasts the whole visit (a selection moving away keeps it), the pane's own
     * edit bar stays down (edit mode's bar serves) and the edit chrome takes no touch of its own.
     */
    private boolean editModeVisit;
    @Nullable private Runnable thingsChanged;
    /** The handle a size gesture from edit mode's touch owner holds, or null. */
    @Nullable private WidgetEditPolicy.Handle thingHandle;
    private final int[] overlayLocation = new int[2];

    /** Whether a session's history is open: a widget selected, or an edit mode visit. */
    private boolean sessionOpen() {
        return edit != null || editModeVisit;
    }

    /** Home's widgets as edit mode's things; the activity registers it once. */
    @NonNull
    public com.termux.app.things.ThingProvider thingProvider() {
        return widgetThings;
    }

    private void thingsChanged() {
        if (thingsChanged != null) thingsChanged.run();
    }

    @NonNull
    private String widgetLabel(@NonNull LauncherWidgetRecord record) {
        android.content.res.Resources res = pane.getResources();
        if (record.isBuiltin()) {
            BuiltinWidgetKind kind = BuiltinWidgetKind.fromId(record.builtinKind);
            return kind == null ? record.builtinKind : res.getString(kind.label);
        }
        // An app icon, a shortcut or a folder is named for what it opens, not "Widget".
        String own = record.isFolder() ? record.folderName() : record.isApp() || record.isShortcut()
            ? record.sizeOptions().getString(LauncherWidgetRecord.APP_LABEL, "") : "";
        if (own != null && !own.isEmpty()) return own;
        String known = widgetLabels.get(record.appWidgetId);
        if (known != null) return known;
        AppWidgetProviderInfo info = record.hasPlatformId() ? widgets.providerInfo(record.appWidgetId) : null;
        CharSequence label = info == null ? null : info.loadLabel(pane.getContext().getPackageManager());
        String name = label == null || label.length() == 0 ? res.getString(R.string.edit_mode_widget_thing)
            : label.toString();
        widgetLabels.put(record.appWidgetId, name);
        return name;
    }

    /**
     * The provider labels already read, by widget id. A label comes from the package manager, so it
     * is read once, off the hit-test path: a press looks only here ({@link #widgetThingUnread}).
     */
    private final java.util.Map<Integer, String> widgetLabels = new java.util.HashMap<>();

    /** {@code record} as a thing without reading a label: the one known, else the generic name. */
    @NonNull
    private com.termux.app.things.Thing widgetThingUnread(@NonNull LauncherWidgetRecord record) {
        int id = record.appWidgetId;
        String label = record.isBuiltin() || record.isApp() || record.isShortcut() || record.isFolder()
            ? widgetLabel(record) : widgetLabels.get(id);
        if (label == null) label = pane.getResources().getString(R.string.edit_mode_widget_thing);
        return new com.termux.app.things.Thing(com.termux.app.things.ThingIds.widget(id),
            com.termux.app.things.ThingIds.WIDGET, com.termux.app.things.ThingIds.HOME, label,
            () -> widgetBox(id));
    }

    /** {@code record}'s box on screen while the pane shows, else null. */
    @Nullable
    private com.termux.app.things.Thing.Box widgetBox(int appWidgetId) {
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        if (record == null || record.page != currentPage || !pane.isShown()) return null;
        Rect visible = new Rect();
        if (!pane.getGlobalVisibleRect(visible)) return null;
        Rect bounds = paneBounds(record.cell);
        pane.getLocationOnScreen(paneLocation);
        bounds.offset(paneLocation[0], paneLocation[1]);
        if (!Rect.intersects(bounds, visible)) return null;
        return new com.termux.app.things.Thing.Box(bounds.left, bounds.top, bounds.right, bounds.bottom);
    }

    @NonNull
    private com.termux.app.things.Thing widgetThing(@NonNull LauncherWidgetRecord record) {
        int id = record.appWidgetId;
        return new com.termux.app.things.Thing(com.termux.app.things.ThingIds.widget(id),
            com.termux.app.things.ThingIds.WIDGET, com.termux.app.things.ThingIds.HOME, widgetLabel(record),
            () -> widgetBox(id));
    }

    /**
     * The id {@link com.termux.app.things.ThingIds#widgetId} answers for a thing that is no widget.
     * Not -1: built-in widgets, icons and folders have negative ids, from -1 down.
     */
    private static final int NO_THING_WIDGET = WidgetPaneView.NO_SELECTION;

    private static int thingWidgetId(@Nullable String id) {
        return com.termux.app.things.ThingIds.widgetId(id, NO_THING_WIDGET);
    }

    /** Selects {@code appWidgetId} for edit mode's selection, its ring and handles up; false when it cannot be. */
    private boolean selectForThing(int appWidgetId) {
        if (edit != null && edit.appWidgetId == appWidgetId) return true;
        // A widget on another page (the list, the Add sheet) brings Home and its page to it.
        LauncherWidgetRecord target = widgets.repository().get(appWidgetId);
        if (target != null) {
            if (!pane.isShown()) host.showHome();
            if (target.page != currentPage) {
                currentPage = target.page;
                host.onHomePageTurnedByUser();
                render();
            }
        }
        dismissFolderPopup();
        clearDisplacementPreview(false);
        return beginEditSession(appWidgetId);
    }

    /**
     * Whether edit mode may not move, size or remove a widget because Home's layout is locked; a
     * refusal says so, as the pencil and a long-press do.
     */
    private boolean thingEditRefused() {
        return refusedWhileLocked(HomeLayoutLock.Edit.EDIT_WIDGETS);
    }

    /**
     * The card's bin: the widget stays selected while the removal waits to be agreed, and edit mode
     * hears of it only once it is gone.
     */
    private void removeThing(int appWidgetId) {
        if (thingEditRefused() || !selectForThing(appWidgetId)) return;
        host.confirmWidgetRemoval(appWidgetId, () -> {
            if (edit != null && edit.appWidgetId == appWidgetId) exitEditMode();
            widgets.removeWidget(appWidgetId);
            thingsChanged();
        });
    }

    /**
     * A visit's widget history kept over a rebuild of the window ({@code EditModeController.carry}),
     * for the controller the rebuilt window attaches; the steps keep their tokens, so the journal's
     * carried order finds them again. In memory, as edit mode's carry is.
     */
    private static final class ParkedHistory {
        /** Null while no widget has been touched. */
        @Nullable final EditSnapshot opening;
        @Nullable final EditSnapshot pagesOpened;
        @NonNull final StepStack<EditSnapshot> steps;
        /** The visit's adds and the built-ins its replacements took off, which Undo still answers for. */
        @NonNull final java.util.Set<Integer> adds;
        @NonNull final java.util.Map<Integer, LauncherWidgetRecord> replaced;
        /** What a Revert holds; an app's widget among them does not outlive the window. */
        @NonNull final java.util.Set<Integer> held;
        /** The lowest key given to an item: the layouts here may name one that has gone. */
        final int lowestKey;
        /** A sheet add waiting on Android's bind or configure screen, whose step is still to record. */
        @Nullable final PendingAdd pendingAdd;

        ParkedHistory(@Nullable EditSnapshot opening, @Nullable EditSnapshot pagesOpened,
                      @NonNull StepStack<EditSnapshot> steps,
                      @NonNull java.util.Set<Integer> adds,
                      @NonNull java.util.Map<Integer, LauncherWidgetRecord> replaced,
                      @NonNull java.util.Set<Integer> held, int lowestKey,
                      @Nullable PendingAdd pendingAdd) {
            this.opening = opening;
            this.pagesOpened = pagesOpened;
            this.steps = steps;
            this.adds = new java.util.HashSet<>(adds);
            this.replaced = new java.util.HashMap<>(replaced);
            this.held = new java.util.HashSet<>(held);
            this.lowestKey = lowestKey;
            this.pendingAdd = pendingAdd;
        }
    }

    @Nullable private static ParkedHistory parkedHistory;

    /** Each widget's card, made the first time it shows in a visit. */
    private final java.util.Map<Integer, WidgetThingCard> widgetCards = new java.util.HashMap<>();

    private final WidgetThings widgetThings = new WidgetThings();

    /** Home's widgets as things, and Home as a place the Add sheet puts widgets, icons and pages. */
    private final class WidgetThings implements com.termux.app.things.ThingProvider,
            com.termux.app.things.AddTarget {
        @Nullable @Override public com.termux.app.things.Thing hitTest(float x, float y) {
            if (!editModeVisit) return null;
            LauncherWidgetRecord best = null;
            long bestArea = Long.MAX_VALUE;
            for (LauncherWidgetRecord record : widgets.repository().recordsOnPage(currentPage)) {
                com.termux.app.things.Thing.Box box = widgetBox(record.appWidgetId);
                if (box == null || !box.contains(x, y) || box.area() >= bestArea) continue;
                best = record;
                bestArea = box.area();
            }
            return best == null ? null : widgetThingUnread(best);
        }

        @Nullable @Override public Handle handleAt(float x, float y,
                                                   @NonNull com.termux.app.things.Selection selection) {
            if (!editModeVisit || edit == null) return null;
            String id = com.termux.app.things.ThingIds.widget(edit.appWidgetId);
            if (!selection.contains(id)) return null;
            WidgetEditOverlayView overlay = pane.widgetEditOverlay();
            overlay.getLocationOnScreen(overlayLocation);
            WidgetEditPolicy.Handle handle = overlay.handleAt(x - overlayLocation[0], y - overlayLocation[1]);
            return handle == null ? null : new Handle(id, handle.name());
        }

        @Override public void things(@NonNull List<com.termux.app.things.Thing> out) {
            // Every Home page's, the one in front first: the list's Everywhere search finds them
            // all, and selecting one turns Home to it.
            LauncherWidgetRepository repository = widgets.repository();
            for (LauncherWidgetRecord record : repository.recordsOnPage(currentPage)) {
                out.add(widgetThing(record));
            }
            for (int page = 0; page < repository.pageCount(); page++) {
                if (page == currentPage) continue;
                for (LauncherWidgetRecord record : repository.recordsOnPage(page)) {
                    out.add(widgetThing(record));
                }
            }
        }

        @Nullable @Override public com.termux.app.things.Thing find(@NonNull String id) {
            int appWidgetId = thingWidgetId(id);
            LauncherWidgetRecord record = appWidgetId == NO_THING_WIDGET ? null
                : widgets.repository().get(appWidgetId);
            return record == null ? null : widgetThing(record);
        }

        @Override public void selectionChanged(@NonNull com.termux.app.things.Selection selection) {
            if (!editModeVisit) return;
            List<String> ids = selection.ids();
            int newest = NO_THING_WIDGET;
            java.util.Set<Integer> others = new java.util.HashSet<>();
            for (int i = ids.size() - 1; i >= 0; i--) {
                int id = thingWidgetId(ids.get(i));
                if (id == NO_THING_WIDGET) continue;
                if (newest == NO_THING_WIDGET) newest = id;
                else others.add(id);
            }
            if (newest == NO_THING_WIDGET) {
                if (edit != null) exitEditMode();
                return;
            }
            if (!selectForThing(newest)) return;
            // Every other selected widget wears the ring too; the newest has the handles.
            pane.widgetEditOverlay().setAlsoSelected(others);
        }

        /** A widget is carried only after a hold: a swipe or a slip across it moves nothing. */
        @Override public boolean carriesOnHold(@NonNull com.termux.app.things.Thing thing) {
            return thingWidgetId(thing.id) != NO_THING_WIDGET;
        }

        @Override public boolean beginMove(@NonNull com.termux.app.things.Thing thing, float x, float y) {
            int id = thingWidgetId(thing.id);
            if (id == NO_THING_WIDGET || thingEditRefused() || !selectForThing(id) || edit == null) return false;
            beginMoveDrag(x, y);
            if (edit == null) return false;
            pane.widgetEditOverlay().setDragging(true);
            return true;
        }

        @Override public void move(float x, float y) {
            if (edit != null) moveDrag(x, y);
        }

        @Override public void endMove(boolean canceled) {
            if (edit != null) endMoveDrag(canceled);
            settleGesture();
            thingsChanged();
        }

        @Override public boolean beginSize(@NonNull Handle handle, float x, float y) {
            if (edit == null || thingEditRefused()) return false;
            try {
                thingHandle = WidgetEditPolicy.Handle.valueOf(handle.handle);
            } catch (IllegalArgumentException e) {
                thingHandle = null;
            }
            return thingHandle != null;
        }

        @Override public void size(float x, float y) {
            WidgetEditPolicy.Handle handle = thingHandle;
            if (handle == null || edit == null) return;
            WidgetEditOverlayView overlay = pane.widgetEditOverlay();
            overlay.getLocationOnScreen(overlayLocation);
            boolean horizontal = handle == WidgetEditPolicy.Handle.LEFT || handle == WidgetEditPolicy.Handle.RIGHT;
            resizeDrag(handle, Math.round(horizontal ? x - overlayLocation[0] : y - overlayLocation[1]));
        }

        @Override public void endSize(boolean canceled) {
            boolean sizing = thingHandle != null;
            thingHandle = null;
            if (sizing && edit != null) {
                if (canceled) cancelResizeDrag();
                else endResizeDrag();
            }
            settleGesture();
            thingsChanged();
        }

        @Nullable @Override public com.termux.app.things.ThingCard card(@NonNull com.termux.app.things.Thing thing) {
            int id = thingWidgetId(thing.id);
            if (id == NO_THING_WIDGET) return null;
            WidgetThingCard card = widgetCards.get(id);
            if (card == null) {
                card = new WidgetThingCard(id);
                widgetCards.put(id, card);
            }
            return card;
        }

        @Override public void attach(@Nullable EditJournal journal) {
            if (journal != null) {
                ParkedHistory parked = parkedHistory;
                parkedHistory = null;
                editModeVisit = true;
                pane.setEditModeOwnsTouch(true);
                // A rebuilt window's visit: the history parked over the rebuild is this visit's. The
                // pages join the journal after the widgets, so what they carried still waits here.
                boolean carriesOn = parked != null && (journal.awaits(EditJournal.DOMAIN_WIDGETS)
                    || journal.awaits(EditJournal.DOMAIN_PAGES));
                visitPagesOpened = carriesOn ? parked.pagesOpened : layoutNow();
                if (carriesOn) widgets.repository().keepKeysFrom(parked.lowestKey);
                if (parked != null && editSnapshot == null && editHistory.isEmpty()
                    && journal.awaits(EditJournal.DOMAIN_WIDGETS)) {
                    editSnapshot = parked.opening;
                    editHistory.copyFrom(parked.steps);
                    visitAdds.addAll(parked.adds);
                    visitReplaced.putAll(parked.replaced);
                    visitHeld.addAll(parked.held);
                    publishEditChanges();
                }
                attachEditJournal(journal);
                // An add that was on Android's screen when the window was rebuilt: its step is
                // this visit's, whether it landed before this pane attached or lands later.
                if (parked != null && parked.pendingAdd != null && pendingAdd == null) {
                    resumePendingAdd(parked.pendingAdd);
                }
                return;
            }
            attachEditJournal(null);
            editModeVisit = false;
            pane.setEditModeOwnsTouch(false);
            thingHandle = null;
            if (edit != null) exitEditMode();
            editSnapshot = null;
            visitPagesOpened = null;
            editHistory.clear();
            visitAdds.clear();
            visitReplaced.clear();
            if (!visitHeld.isEmpty()) {
                visitHeld.clear();
                widgets.releasePending();
            }
            addNotices = null;
            publishEditChanges();
            pane.widgetEditOverlay().setAlsoSelected(java.util.Collections.emptySet());
            widgetCards.clear();
            widgetLabels.clear();
        }

        @Override public void park() {
            EditSnapshot opening = editSnapshot != null ? editSnapshot
                : pendingAdd != null ? pendingAdd.mark : null;
            parkedHistory = editModeVisit
                ? new ParkedHistory(opening, visitPagesOpened, editHistory.copy(), visitAdds, visitReplaced, visitHeld,
                    widgets.repository().lowestKey(), pendingAdd) : null;
        }

        @Override public void listen(@Nullable Runnable changed) {
            thingsChanged = changed;
        }

        @Override public boolean holdsOwnLook() {
            return anyOwnGlass();
        }

        @Override public void lookPicked() {
            followLookEverywhere();
        }

        @Override public boolean canPlace(@NonNull com.termux.app.things.AddItem item,
                                          @Nullable String replacing) {
            return canPlaceOnHome(item, replacing);
        }

        @Nullable @Override public String place(@NonNull com.termux.app.things.AddItem item,
                                                @Nullable String replacing) {
            return placeOnHome(item, replacing);
        }

        @Override public boolean carryOver(@NonNull com.termux.app.things.AddItem item, float rawX, float rawY) {
            return carryAppOver(item, rawX, rawY);
        }

        @Nullable @Override public String dropAt(@NonNull com.termux.app.things.AddItem item,
                                                 float rawX, float rawY) {
            return dropCarriedApp(rawX, rawY);
        }

        @Override public void carryLeft(@NonNull com.termux.app.things.AddItem item) {
            HomeAppDrop drop = sheetDrop;
            sheetDrop = null;
            if (drop != null && drop.follower() != null) drop.follower().cancel();
        }

        @Override public boolean behind() {
            // Home fills the page: the Dock in front of it is asked first.
            return true;
        }
    }

    /** An app carried out of the Add sheet onto the page, as one dragged in from the drawer is. */
    @Nullable private HomeAppDrop sheetDrop;

    /**
     * An app held in the Add sheet is over ({@code rawX}, {@code rawY}): over the page it is
     * picked up there (the first time) and follows the finger, offering the cell under it.
     */
    private boolean carryAppOver(@NonNull com.termux.app.things.AddItem item, float rawX, float rawY) {
        if (destroyed || !com.termux.app.things.AddItem.KIND_APP.equals(item.kind)
            || !(item.payload instanceof com.termux.app.launcher.model.LauncherAppEntry)) return false;
        if (!pane.isShown() || pane.getWidth() == 0 || pane.getHeight() == 0) return false;
        pane.getLocationOnScreen(paneLocation);
        boolean inside = rawX >= paneLocation[0] && rawX < paneLocation[0] + pane.getWidth()
            && rawY >= paneLocation[1] && rawY < paneLocation[1] + pane.getHeight();
        HomeAppDrop drop = sheetDrop;
        if (!inside) {
            if (drop != null && drop.follower() != null) drop.follower().leave();
            return false;
        }
        if (drop == null) {
            // A selected widget's session ends first: the carry is its own gesture.
            if (edit != null) exitEditMode();
            if (!canTakeAppDrop()) return false;
            com.termux.app.launcher.model.LauncherAppEntry app =
                (com.termux.app.launcher.model.LauncherAppEntry) item.payload;
            android.graphics.drawable.Drawable icon = com.termux.app.launcher.data.LauncherAppDataProvider
                .getInstance(pane.getContext()).icons().artwork(app);
            if (icon == null) icon = new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT);
            drop = new HomeAppDrop(app.appRef, app.label, icon, 0);
            sheetDrop = drop;
            onAppDropStarted(drop, rawX, rawY);
            if (appDrop == null) {
                sheetDrop = null;
                return false;
            }
            return true;
        }
        if (drop.follower() != null) drop.follower().moveTo(rawX, rawY);
        return true;
    }

    /** The carried app let go on the page: the icon's thing id (one Undo step), or null. */
    @Nullable
    private String dropCarriedApp(float rawX, float rawY) {
        HomeAppDrop drop = sheetDrop;
        sheetDrop = null;
        HomeAppDrop.Follower follower = drop == null ? null : drop.follower();
        if (follower == null) return null;
        EditSnapshot mark = appDrop == null ? layoutNow() : layoutBefore(appDrop.turn);
        if (!follower.releaseAt(rawX, rawY)) return null;
        int added = addedSince(mark);
        if (added == NO_THING_WIDGET) return com.termux.app.things.ThingIds.HOME;
        recordAddStep(mark, added);
        thingsChanged();
        return com.termux.app.things.ThingIds.widget(added);
    }

    // ---------------------------------------------------------------- one edit mode: the Add sheet's side

    /** Whether the record is a widget (app or built-in), not an icon or a folder. */
    private static boolean isWidgetRecord(@Nullable LauncherWidgetRecord record) {
        return record != null && (record.isBuiltin() || record.hasPlatformId());
    }

    private boolean canPlaceOnHome(@NonNull com.termux.app.things.AddItem item, @Nullable String replacing) {
        if (destroyed) return false;
        if (com.termux.app.things.AddItem.KIND_APP.equals(item.kind)) {
            return replacing == null && item.payload instanceof com.termux.app.launcher.model.LauncherAppEntry;
        }
        if (!com.termux.app.things.AddItem.KIND_WIDGET.equals(item.kind)
            || !(item.payload instanceof WidgetProviderItem)) {
            return false;
        }
        return widgetFits((WidgetProviderItem) item.payload, replacing);
    }

    /**
     * Whether a widget row can go in: it fits the grid, and in replace mode the place of the
     * widget it stands in for (its smallest size within the old size).
     */
    private boolean widgetFits(@NonNull WidgetProviderItem item, @Nullable String replacing) {
        if (!fitsGrid(item)) return false;
        if (replacing == null) return true;
        LauncherWidgetRecord old = widgets.repository().get(thingWidgetId(replacing));
        return isWidgetRecord(old) && com.termux.app.editmode.add.AddSheetPolicy.widgetFitsPlace(
            item.minimumColumnSpan, item.minimumRowSpan, old.cell.columnSpan(), old.cell.rowSpan());
    }

    @Nullable
    private String placeOnHome(@NonNull com.termux.app.things.AddItem item, @Nullable String replacing) {
        if (!canPlaceOnHome(item, replacing)) return null;
        if (item.payload instanceof com.termux.app.launcher.model.LauncherAppEntry) {
            if (refusedWhileLocked(HomeLayoutLock.Edit.ADD_ITEM)) return null;
            EditSnapshot mark = layoutNow();
            int page = addAppShowing((com.termux.app.launcher.model.LauncherAppEntry) item.payload);
            if (page < 0) return null;
            int added = addedSince(mark);
            if (added == NO_THING_WIDGET) return com.termux.app.things.ThingIds.HOME;
            recordAddStep(mark, added);
            return com.termux.app.things.ThingIds.widget(added);
        }
        return placeWidget((WidgetProviderItem) item.payload, replacing);
    }

    /**
     * Puts a widget on Home: on the page in front in the first free place, or, replacing, in the
     * old widget's cell at its size and page. The old one stays until the new one is in, and the
     * save that puts the new one in takes the old one off: a declined bind, a cancelled
     * configuration or a refused write leaves it where it was. The new widget's id when it is in;
     * Home's own while a bind or a configuration waits on the system (the add lands later, as
     * its own Undo step); null when it could not go.
     */
    @Nullable
    private String placeWidget(@NonNull WidgetProviderItem item, @Nullable String replacing) {
        if (refusedWhileLocked(HomeLayoutLock.Edit.ADD_ITEM)) return null;
        LauncherWidgetRepository repository = widgets.repository();
        LauncherWidgetRecord old = replacing == null ? null : repository.get(thingWidgetId(replacing));
        if (replacing != null && !isWidgetRecord(old)) return null;
        WidgetCellRect rect;
        int page = old != null ? old.page : currentPage;
        if (old != null) {
            rect = old.cell;
        } else {
            WidgetGridPlacementPolicy.Result placement = WidgetGridPlacementPolicy.findPlacement(
                repository.gridDefinition(), repository.recordsOnPage(page),
                item.columnSpan, item.rowSpan);
            if (placement.outcome != WidgetGridPlacementPolicy.Outcome.PLACED) {
                addNotice(pane.getContext().getString(R.string.widget_picker_no_room_on_page));
                return null;
            }
            rect = placement.rect;
        }
        EditSnapshot mark = layoutNow();
        int replacesId = old == null ? 0 : old.appWidgetId;
        LauncherWidgetHostController.AddResult result = beginAddAt(item, rect, page,
            repository.revision(), replacesId);
        if (result == LauncherWidgetHostController.AddResult.STARTED) {
            awaitingExternal = true;
            WidgetAddTransaction pending = repository.pending();
            pendingAdd = pending == null ? null : new PendingAdd(mark, pending.appWidgetId, old);
            return com.termux.app.things.ThingIds.HOME;
        }
        if (result != LauncherWidgetHostController.AddResult.READY) {
            liveOrigin = null;
            addNotice(messageFor(result));
            return null;
        }
        liveOrigin = null;
        int added = addedSince(mark);
        if (old != null && edit != null && edit.appWidgetId == old.appWidgetId) exitEditMode();
        render();
        if (added == NO_THING_WIDGET) return com.termux.app.things.ThingIds.HOME;
        recordAddStep(mark, added, old);
        thingsChanged();
        return com.termux.app.things.ThingIds.widget(added);
    }

    /** The record on Home now that {@code mark} did not hold, or {@link #NO_THING_WIDGET}. */
    private int addedSince(@NonNull EditSnapshot mark) {
        java.util.Set<Integer> before = new java.util.HashSet<>();
        for (LauncherWidgetRecord record : mark.records) before.add(record.appWidgetId);
        for (LauncherWidgetRecord record : widgets.repository().records()) {
            if (!before.contains(record.appWidgetId)) return record.appWidgetId;
        }
        return NO_THING_WIDGET;
    }

    /** An add the Add sheet started that waits on the system: what to record once it lands. */
    private static final class PendingAdd {
        @NonNull final EditSnapshot mark;
        final int appWidgetId;
        @Nullable final LauncherWidgetRecord replaced;

        PendingAdd(@NonNull EditSnapshot mark, int appWidgetId, @Nullable LauncherWidgetRecord replaced) {
            this.mark = mark;
            this.appWidgetId = appWidgetId;
            this.replaced = replaced;
        }
    }

    @Nullable private PendingAdd pendingAdd;
    /** What this edit mode visit added through the Add sheet: Undo and Revert take exactly these off. */
    private final java.util.Set<Integer> visitAdds = new java.util.HashSet<>();
    /**
     * Built-ins a replacement took off during the visit, by id: they hold no host ID, so Undo and
     * Revert can put them back where they stood.
     */
    private final java.util.Map<Integer, LauncherWidgetRecord> visitReplaced = new java.util.HashMap<>();
    /** Widgets a Revert took off, by id, held for its Undo until edit mode closes. */
    private final java.util.Set<Integer> visitHeld = new java.util.HashSet<>();
    /** Where an add's refusal is said while edit mode has the Add sheet; null says it on the pane. */
    @Nullable private java.util.function.Consumer<String> addNotices;

    /** One add that landed: one Undo step, whose Undo takes {@code addedId} off again. */
    private void recordAddStep(@NonNull EditSnapshot mark, int addedId) {
        recordAddStep(mark, addedId, null);
    }

    private void recordAddStep(@NonNull EditSnapshot mark, int addedId, @Nullable LauncherWidgetRecord replaced) {
        if (!editModeVisit) return;
        if (editSnapshot == null) editSnapshot = mark;
        visitAdds.add(addedId);
        if (replaced != null && !replaced.hasPlatformId()) visitReplaced.put(replaced.appWidgetId, replaced);
        long token = editHistory.push(mark);
        if (editJournal != null) editJournal.recorded(editDomain, token);
        publishEditChanges();
    }

    /** A refusal of the Add sheet's pick, said where the user is. */
    private void addNotice(@NonNull String message) {
        java.util.function.Consumer<String> sink = addNotices;
        if (editModeVisit && sink != null) sink.accept(message);
        else pane.showNotice(message);
    }

    /**
     * Takes up a sheet add parked over a window rebuild: still reserved, it waits here as it did
     * before; already landed (the result reached the store before this pane attached), its step is
     * recorded now; gone, nothing is.
     */
    private void resumePendingAdd(@NonNull PendingAdd parked) {
        WidgetAddTransaction reserved = widgets.repository().pending();
        pendingAdd = parked;
        if (reserved != null && reserved.appWidgetId == parked.appWidgetId) {
            awaitingExternal = true;
            return;
        }
        settlePendingAdd(widgets.repository().get(parked.appWidgetId) != null
            ? LauncherWidgetHostController.AddResult.READY : LauncherWidgetHostController.AddResult.FAILED);
    }

    /** A sheet add that waited on the system has ended: one step when it landed, the refusal where the user is. */
    private void settlePendingAdd(@NonNull LauncherWidgetHostController.AddResult result) {
        PendingAdd added = pendingAdd;
        pendingAdd = null;
        if (added == null) return;
        if (result == LauncherWidgetHostController.AddResult.READY
            && widgets.repository().get(added.appWidgetId) != null) {
            if (added.replaced != null && edit != null && edit.appWidgetId == added.replaced.appWidgetId
                && widgets.repository().get(added.replaced.appWidgetId) == null) {
                exitEditMode();
            }
            recordAddStep(added.mark, added.appWidgetId, added.replaced);
            thingsChanged();
        }
    }

    /** What the one Add sheet takes from this pane to list and carry widgets. */
    @NonNull
    public WidgetAddSource addSource() {
        return addSource;
    }

    private final WidgetAddSource addSource = new WidgetAddSource() {
        @Override public void loadCatalog(@Nullable String replacing, @NonNull Catalog out) {
            Runnable load = () -> catalog.load(pane.grid().metrics(),
                new WidgetProviderCatalogLoader.Callback() {
                    @Override public void onCatalogSections(long generation,
                                                            @NonNull List<WidgetAppGroup> sections) {
                        out.onSections(sections);
                    }

                    @Override public void onCatalog(long generation, @NonNull List<WidgetAppGroup> groups) {
                        out.onGroups(groups);
                    }
                });
            // A pane never laid out (Home not yet in front) has no grid to size the cards by.
            if (pane.grid().getWidth() == 0 || pane.grid().getHeight() == 0) pane.grid().post(load);
            else load.run();
        }

        @Override public void cancelCatalog() {
            catalog.cancel();
        }

        @NonNull @Override public WidgetPickerAdapter.PreviewLoader previews() {
            return catalog;
        }

        @Override public boolean canCarry() {
            return pane.isShown() && pane.getWidth() > 0 && carry == null && !awaitingExternal;
        }

        @Override public boolean beginCarry(@NonNull WidgetProviderItem item, @NonNull View card,
                                            float rawX, float rawY) {
            // A selected widget's session ends first: a carry is its own gesture.
            if (edit != null) exitEditMode();
            WidgetPaneController.this.beginCarry(item, card, rawX, rawY);
            return carry != null;
        }

        @NonNull @Override public View carryTarget() {
            return pane;
        }

        @Override public void noticesTo(@Nullable java.util.function.Consumer<String> sink) {
            addNotices = sink;
        }
    };

    /**
     * A built-in's settings as its card changes them: stored at once, as one step Undo takes back.
     * False when edit mode may not change this widget (the reason is said once).
     */
    private boolean storeSettings(int appWidgetId, @NonNull android.os.Bundle config) {
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        if (record == null || !record.isBuiltin() || !beginOwnGlass(appWidgetId)) return false;
        boolean stored = widgets.updateBuiltinConfig(appWidgetId, config);
        settleGesture();
        if (!stored) return false;
        render();
        thingsChanged();
        return true;
    }

    /** The widget card's Glass choice: {@code value} of {@link BuiltinWidgetGlass}, empty to follow the page. */
    private void setGlass(int appWidgetId, @NonNull String value) {
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        if (record == null) return;
        String key = com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.CONFIG_KEY;
        String now = record.sizeOptions().getString(key);
        if (value.equals(now == null ? "" : now)) return;
        storeSettings(appWidgetId, com.termux.app.launcher.widget.builtin.BuiltinWidgetRows.with(
            record.sizeOptions(), key, value));
    }

    /**
     * Whether a widget's card shows its Opacity: a built-in wearing the Look's glass
     * ({@link WidgetOwnGlass#offered}). An app widget has no card of the launcher's behind it, and
     * Bare and Glance draw none.
     */
    private boolean offersOwnGlass(@Nullable LauncherWidgetRecord record) {
        if (record == null || !record.isBuiltin()) return false;
        return WidgetOwnGlass.offered(BuiltinWidgetKind.fromId(record.builtinKind),
            record.sizeOptions().getString(com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.CONFIG_KEY),
            pageWearsGlass());
    }

    /** The Look's "Widgets on glass", as stored now. */
    private boolean pageWearsGlass() {
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs = lookPreferences();
        // No store to read is the shipped default: on.
        return prefs == null || prefs.isWidgetsOnGlassEnabled();
    }

    @Nullable
    private com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences lookPreferences() {
        return com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences
            .build(pane.getContext(), false);
    }

    /**
     * What the card's Opacity row shows: the widget's own number, else the Look's, the one a
     * widget that follows wears now. The Look is read from the store, as the page's style reads
     * it, so a widget whose view is not attached yet shows the Look's number, not a shipped one.
     */
    private int ownOpacityShown(@NonNull LauncherWidgetRecord record) {
        int own = WidgetOwnGlass.opacityOf(record.sizeOptions());
        if (own >= 0) return own;
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs = lookPreferences();
        return com.termux.app.chrome.SheetLook.widgets(com.termux.app.chrome.SheetLook.trmxLook(prefs),
            prefs != null && prefs.isUseSystemWallpaperEnabled()).opacityPercent;
    }

    /**
     * A drag of the card's Opacity began: the widget's layout is marked, so the whole drag is one
     * step the Undo takes back. False when edit mode may not change this widget (the reason is
     * said once, by {@link #thingEditRefused}).
     */
    private boolean beginOwnGlass(int appWidgetId) {
        if (thingEditRefused() || !selectForThing(appWidgetId) || edit == null) return false;
        markGesture();
        return true;
    }

    /**
     * The widget shows {@code opacity} (negative follows the Look) now, in its view only: the
     * glass is dressed again, nothing is written until the drag lets go.
     */
    private boolean previewOwnGlass(int appWidgetId, int opacity) {
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        com.termux.app.launcher.widget.builtin.BuiltinWidgetView view = builtins.viewOf(appWidgetId);
        if (record == null || view == null) return false;
        view.bind(WidgetOwnGlass.withOpacity(builtins.settingsOf(record), opacity));
        return true;
    }

    /**
     * The widget holds {@code opacity} (negative follows the Look): written once, as the one step
     * of the gesture {@link #beginOwnGlass} marked.
     */
    private void commitOwnGlass(int appWidgetId, int opacity) {
        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
        if (record == null || !record.isBuiltin()) { settleGesture(); return; }
        Bundle config = WidgetOwnGlass.withOpacity(record.sizeOptions(), opacity);
        boolean same = !settingsDiffer(record, record.withSizeOptions(config));
        if (same || widgets.updateBuiltinConfig(appWidgetId, config)) {
            settleGesture();
            render();
            // Edit mode's bar hears of the step (its Undo and Revert enable), as after a move.
            thingsChanged();
        } else {
            // Refused: the view goes back to what the store holds.
            gestureMark = null;
            previewOwnGlass(appWidgetId, WidgetOwnGlass.opacityOf(record.sizeOptions()));
        }
    }

    /** Whether any built-in widget holds an own Opacity: what a Look pick would put back. */
    private boolean anyOwnGlass() {
        for (LauncherWidgetRecord record : widgets.repository().records()) {
            if (record.isBuiltin() && WidgetOwnGlass.holdsOpacity(record.sizeOptions())) return true;
        }
        return false;
    }

    /**
     * A Look was picked everywhere: every widget follows it again, as one step of the visit's
     * history (the pick groups it with the Look's own step, {@link EditJournal#grouped}), as
     * every surface's own Opacity and Blur go back with the pick.
     */
    private void followLookEverywhere() {
        List<LauncherWidgetRecord> changed = WidgetOwnGlass.followLook(widgets.repository().records());
        if (changed.isEmpty()) return;
        EditSnapshot mark = layoutNow();
        if (!widgets.repository().putRecords(changed)) return;
        if (sessionOpen()) {
            // The first change of a visit is where Revert's "as it opened" comes from, as an add's is.
            if (editSnapshot == null) editSnapshot = mark;
            long token = editHistory.push(mark);
            if (editJournal != null) editJournal.recorded(editDomain, token);
            publishEditChanges();
        }
        render();
        thingsChanged();
    }

    /** Whether the widget has a Card/Bare choice: the built-ins that offer Bare. */
    private boolean offersBare(@Nullable LauncherWidgetRecord record) {
        if (record == null || !record.isBuiltin()) return false;
        BuiltinWidgetKind kind = BuiltinWidgetKind.fromId(record.builtinKind);
        for (String choice : com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.choices(kind)) {
            if (com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.BARE.equals(choice)) return true;
        }
        return false;
    }

    /**
     * One widget's card: its name and its bin, then its rows as every edit card has them. A
     * built-in has all its settings here; an app's widget has a door to that app's own screen,
     * where it has one. Its size is the handles' on the picture, its place a drag's.
     * Each widget has its own, so a card edit mode keeps for a thing always speaks for that thing.
     */
    private final class WidgetThingCard implements com.termux.app.things.ThingCard {
        /** The name's size, sp: edit mode's card titles'. */
        private static final int CARD_TITLE_SP = 18;
        private final int appWidgetId;
        @Nullable private android.widget.TextView title;
        @Nullable private View bin;
        /** Every row; hidden for a widget with none. */
        @Nullable private android.widget.LinearLayout rows;
        /** Card or Bare, for the widgets that have a Bare look. */
        @Nullable private View backgroundRow;
        @Nullable private android.widget.TextView cardChoice;
        @Nullable private android.widget.TextView bareChoice;
        /** Whether a card wears glass; until it is moved it follows Home's. */
        @Nullable private View glassSwitchRow;
        @Nullable private android.widget.CompoundButton glassSwitch;
        /** The Opacity row, the one the surfaces' cards show; hidden where there is no glass. */
        @Nullable private OwnGlassRow glassRow;
        /** The built-in's own settings. */
        @Nullable private com.termux.app.launcher.widget.builtin.BuiltinWidgetRows settingsRows;
        @Nullable private com.termux.app.statusbar.WeatherPlaceRow placeRow;
        /** The app's own settings screen. */
        @Nullable private View appSettings;

        WidgetThingCard(int appWidgetId) {
            this.appWidgetId = appWidgetId;
        }

        @NonNull @Override public View build(@NonNull android.content.Context context,
                                             @NonNull com.termux.app.things.Thing thing) {
            com.termux.app.chrome.wallpaper.CardRows kit = host.cardRows();
            float density = context.getResources().getDisplayMetrics().density;
            int pad = Math.round(16 * density);
            int touch = Math.round(48 * density);
            int error = com.google.android.material.color.MaterialColors.getColor(context,
                androidx.appcompat.R.attr.colorError, 0xFFB3261E);
            android.widget.LinearLayout head = new android.widget.LinearLayout(context);
            head.setGravity(android.view.Gravity.CENTER_VERTICAL);
            android.widget.TextView name = kit.label(context, "");
            name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,
                CARD_TITLE_SP);
            name.setMaxLines(1);
            head.addView(name, new android.widget.LinearLayout.LayoutParams(0,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            android.widget.ImageView remove = glyph(context, R.drawable.ic_rl_delete, error,
                R.string.widget_edit_remove_label, touch);
            remove.setOnClickListener(view -> removeThing(appWidgetId));
            head.addView(remove, new android.widget.LinearLayout.LayoutParams(touch, touch));
            title = name;
            bin = remove;
            android.widget.LinearLayout column = new android.widget.LinearLayout(context);
            column.setOrientation(android.widget.LinearLayout.VERTICAL);
            column.setPadding(pad, pad / 2, pad, pad / 2);
            column.addView(head);

            android.widget.LinearLayout group = new android.widget.LinearLayout(context);
            group.setOrientation(android.widget.LinearLayout.VERTICAL);
            rows = group;
            android.widget.LinearLayout looks = new android.widget.LinearLayout(context);
            cardChoice = kit.chip(context, looks, context.getString(R.string.edit_widget_card),
                view -> { setGlass(appWidgetId, ""); reshow(); });
            bareChoice = kit.chip(context, looks, context.getString(R.string.edit_widget_bare), view -> {
                setGlass(appWidgetId, com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.BARE);
                reshow();
            });
            backgroundRow = kit.choiceRow(context, group, R.string.edit_widget_background, looks);
            glassSwitch = kit.switchRow(context, group, R.string.builtin_widget_glass);
            glassSwitchRow = group.getChildAt(group.getChildCount() - 1);
            // Opacity of this widget's glass: the surfaces' row, following the Look until moved,
            // with the marker that puts the widget back on it.
            OwnGlassRow glass = new OwnGlassRow(context);
            glassRow = glass;
            group.addView(glass.ui.view);

            LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
            BuiltinWidgetKind kind = record == null || !record.isBuiltin() ? null
                : BuiltinWidgetKind.fromId(record.builtinKind);
            if (record != null && kind != null) {
                settingsRows = com.termux.app.launcher.widget.builtin.BuiltinWidgetRows.add(context, kit, group,
                    builtins.configFields(record), new Settings());
            }
            appSettings = kit.door(context, group, R.string.widget_edit_settings_label);
            appSettings.setOnClickListener(view -> openWidgetSettings(appWidgetId));
            kit.dress(group);
            column.addView(group);
            if (kind == BuiltinWidgetKind.WEATHER || kind == BuiltinWidgetKind.GLANCE) {
                placeRow = com.termux.app.statusbar.WeatherPlaceRow.add(context, kit, column, group, changed ->
                    com.termux.app.fragments.settings.termux.WeatherPlacePickerDialog.show(context, changed,
                        () -> builtins.services().host().onSystemImeRequested(),
                        () -> builtins.services().host().onSystemImeReleased()));
            }
            return column;
        }

        /** The widget as its settings' rows read and write it. */
        private final class Settings implements com.termux.app.launcher.widget.builtin.BuiltinWidgetRows.Widget {
            @NonNull @Override public Bundle settings() {
                LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
                return record == null ? new Bundle() : builtins.settingsOf(record);
            }

            @Override public void set(@NonNull String key, @NonNull String value) {
                LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
                if (record != null) {
                    storeSettings(appWidgetId, com.termux.app.launcher.widget.builtin.BuiltinWidgetRows.with(
                        record.sizeOptions(), key, value));
                }
                // Refused or stored, the rows say what the widget holds.
                reshow();
            }

            @Override public void onSystemImeRequested() {
                builtins.services().host().onSystemImeRequested();
            }

            @Override public void onSystemImeReleased() {
                builtins.services().host().onSystemImeReleased();
            }
        }

        @Nullable private com.termux.app.things.Thing shownFor;

        private void reshow() {
            if (shownFor != null) shown(shownFor);
        }

        @Override public void shown(@NonNull com.termux.app.things.Thing thing) {
            shownFor = thing;
            LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
            if (title != null && !thing.label.contentEquals(title.getText())) title.setText(thing.label);
            if (bin != null) bin.setVisibility(record != null ? View.VISIBLE : View.GONE);
            String glass = record == null || !record.isBuiltin() ? null : record.sizeOptions().getString(
                com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.CONFIG_KEY);
            boolean bare = com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.choseBare(glass);
            boolean background = offersBare(record);
            show(backgroundRow, background);
            if (background && cardChoice != null && bareChoice != null) {
                host.cardRows().showChip(cardChoice, !bare);
                host.cardRows().showChip(bareChoice, bare);
            }
            show(glassSwitchRow, background && !bare);
            if (glassSwitch != null) {
                boolean page = pageWearsGlass();
                glassSwitch.setOnCheckedChangeListener(null);
                glassSwitch.setChecked(com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.resolve(glass, page));
                // Put where Home's own switch stands, it follows that again.
                glassSwitch.setOnCheckedChangeListener((button, on) -> {
                    setGlass(appWidgetId, on == page ? ""
                        : on ? com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.ON
                        : com.termux.app.launcher.widget.builtin.BuiltinWidgetGlass.OFF);
                    reshow();
                });
            }
            boolean opacity = offersOwnGlass(record);
            if (glassRow != null) {
                show(glassRow.ui.view, opacity);
                if (opacity) glassRow.show(record);
            }
            if (settingsRows != null) settingsRows.show();
            if (placeRow != null) placeRow.show();
            show(appSettings, record != null && !record.isBuiltin() && widgets.canReconfigure(appWidgetId));
            if (rows != null) {
                boolean any = false;
                for (int i = 0; i < rows.getChildCount(); i++) {
                    any |= rows.getChildAt(i).getVisibility() == View.VISIBLE;
                }
                show(rows, any);
            }
        }

        private void show(@Nullable View view, boolean shown) {
            int visibility = shown ? View.VISIBLE : View.GONE;
            if (view != null && view.getVisibility() != visibility) view.setVisibility(visibility);
        }

        @Override public void released() {
            title = null;
            bin = null;
            rows = null;
            backgroundRow = null;
            cardChoice = null;
            bareChoice = null;
            glassSwitchRow = null;
            glassSwitch = null;
            settingsRows = null;
            placeRow = null;
            appSettings = null;
            if (glassRow != null) glassRow.settle.cancel();
            glassRow = null;
        }

        /** Edit mode showed its values again (a step, Undo, Revert): the card reads them. */
        @Override public void refresh() {
            reshow();
        }

        /** The widget Opacity preview's own verdict in {@link com.termux.app.editmode.SliderPacing}. */
        private static final int WIDGET_OPACITY_PACE_KEY = 0x57_01;

        /**
         * The card's Opacity row: {@link EditSliderRow}, as every surface's own. A drag shows in
         * the widget at once and is written, as one step, when it lets go; a key press is a step
         * of its own; the marker puts the row back on the Look. With Home's layout locked a drag
         * is refused once, says so once, and the thumb goes back to the stored number.
         */
        private final class OwnGlassRow {
            @NonNull final com.termux.app.editmode.EditSliderRow ui;
            private boolean dragging;
            /** The finger went down and edit mode refused: the rest of that drag is ignored. */
            private boolean refused;
            /** What the drag holds until it lets go. */
            private int held = -1;
            /** The widget's re-dress waits for a pause in the drag; the row's words follow the finger. */
            private final com.termux.app.editmode.SliderSettle settle =
                new com.termux.app.editmode.SliderSettle(
                    com.termux.app.editmode.SliderSettle.mainTimer(
                        new android.os.Handler(android.os.Looper.getMainLooper())),
                    (owner, value) -> previewOwnGlass(appWidgetId, value),
                    com.termux.app.editmode.SliderPacing.forContext(pane::getContext,
                        owner -> WIDGET_OPACITY_PACE_KEY));

            OwnGlassRow(@NonNull android.content.Context context) {
                ui = com.termux.app.editmode.EditSliderRow.build(context, R.string.edit_mode_opacity,
                    false, true);
                ui.slider.setMax(ui.max(TrmxProperty.OPACITY.min, TrmxProperty.OPACITY.max, 1));
                ui.slider.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                    @Override public void onStartTrackingTouch(android.widget.SeekBar bar) {
                        refused = false;
                        if (!beginOwnGlass(appWidgetId)) {
                            refused = true;
                            reshow();
                            return;
                        }
                        dragging = true;
                        settle.begin(this);
                        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
                        held = record == null ? -1 : WidgetOwnGlass.opacityOf(record.sizeOptions());
                    }

                    @Override public void onProgressChanged(android.widget.SeekBar bar, int progress,
                                                            boolean fromUser) {
                        if (!fromUser) return;
                        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
                        if (record == null) return;
                        if (refused) {
                            // The thumb stays where the store has it, whatever the finger does.
                            int at = ownOpacityShown(record) - TrmxProperty.OPACITY.min;
                            if (bar.getProgress() != at) bar.setProgress(at);
                            return;
                        }
                        int shown = ownOpacityShown(record);
                        if (dragging) {
                            held = progress;
                            settle.tick(this, held);
                            ui.show(bar.getContext(), progress, TrmxProperty.OPACITY.min, 1,
                                R.string.edit_mode_percent, true);
                            return;
                        }
                        // A key press on the slider: a whole step.
                        if (progress == shown) return;
                        if (!beginOwnGlass(appWidgetId)) {
                            reshow();
                            return;
                        }
                        commitOwnGlass(appWidgetId, progress);
                        reshow();
                    }

                    @Override public void onStopTrackingTouch(android.widget.SeekBar bar) {
                        // The commit dresses the widget as it ends; a pending preview is not needed.
                        settle.cancel();
                        if (refused) {
                            refused = false;
                            reshow();
                            return;
                        }
                        if (!dragging) return;
                        dragging = false;
                        commitOwnGlass(appWidgetId, held);
                        reshow();
                    }
                });
                if (ui.markerTarget != null) {
                    ui.markerTarget.setOnClickListener(view -> {
                        LauncherWidgetRecord record = widgets.repository().get(appWidgetId);
                        if (record == null || !WidgetOwnGlass.holdsOpacity(record.sizeOptions())
                            || !beginOwnGlass(appWidgetId)) return;
                        commitOwnGlass(appWidgetId, -1);
                        reshow();
                    });
                }
            }

            /** The row as the record holds it: its own number or the Look's, the marker filled when own. */
            void show(@NonNull LauncherWidgetRecord record) {
                android.content.Context context = ui.view.getContext();
                ui.show(context, ownOpacityShown(record), TrmxProperty.OPACITY.min, 1,
                    R.string.edit_mode_percent, dragging);
                ui.showOwn(context, WidgetOwnGlass.holdsOpacity(record.sizeOptions()));
            }
        }
    }

    @NonNull
    private static android.widget.ImageView glyph(@NonNull android.content.Context context, int drawable,
                                                  int tint, int says, int touch) {
        android.widget.ImageView view = new android.widget.ImageView(context);
        view.setImageResource(drawable);
        view.setImageTintList(android.content.res.ColorStateList.valueOf(tint));
        view.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        view.setContentDescription(context.getString(says));
        view.setMinimumWidth(touch);
        view.setMinimumHeight(touch);
        return view;
    }
}
