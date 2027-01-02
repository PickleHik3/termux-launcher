package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.launcher.popup.AppMenuCard;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.PaneSpec;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Overview (#430) through Overview's own doors: a row per place, a tap goes
 * to a pane or a place, a drag moves a pane or makes tabs, and Back closes it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class StackOverviewTest {

    private FrameLayout mPages, mChrome, mSheets;
    private View mDesktop, mBar;
    private static final int BAR_PX = 140;
    private StackOverview mController;
    private TilingStack mStack;
    private final List<String> mAsked = new ArrayList<>();
    private com.termux.app.tiling.StackAxis mAxis = com.termux.app.tiling.StackAxis.BELOW;
    private boolean mAiPage;
    private boolean mAiOffered = true;
    private final java.util.Map<Long, String> mTitles = new java.util.HashMap<>();
    private final List<SavedCard> mSaved = new ArrayList<>();
    private int mSavedReads;
    /** Reading the saved Workspaces takes its time: {@link #mRead} brings them in. */
    private boolean mReadsLater;
    @Nullable private Runnable mRead;
    private int mHomePage;
    private int mFullPage = -1;
    private boolean mRefuseRemoval;
    private boolean mAwake;
    private long mAwakePane = TilingStack.NO_PANE;
    /** Closing goes in its own time, run by {@link #mClosing}, as a Linux app's does. */
    private boolean mClosesLater;
    @Nullable private Runnable mClosing;
    private final java.util.Map<Integer, String> mPageNames = new java.util.HashMap<>();
    private long mFirst;
    private long mSecond;
    private long mThird;
    /** The Look's Corners the host hands Overview, px; negative hands the plain look. */
    private float mCornerPx = -1f;
    private float mGlassRadiusPx = -1f;

    /** How the sheet comes and goes; null, at once. */
    @Nullable private com.termux.app.chrome.GlassMotion mMotion;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        root.setId(R.id.window_layers_root);
        mPages = layer(activity, root, R.id.activity_termux_root_relative_layout);
        mChrome = layer(activity, root, R.id.window_layer_chrome);
        mSheets = layer(activity, root, R.id.window_layer_sheets);
        activity.setContentView(root);

        // Home, Workspace 1 with two terminals (the second in front), Workspace 2 with one, waiting 3.
        mStack = TilingStack.firstStart(1, "/home");
        mFirst = mStack.workspace(1).panes().get(0).id();
        mSecond = mStack.openIn(Place.workspace(1), PaneSpec.shell("/home"), false);
        mThird = mStack.openIn(Place.workspace(2), PaneSpec.shell("/home"), false);
        mStack.focusPane(mSecond);

        StackOverview overview = new StackOverview(activity);
        overview.attach(new StackOverview.Host() {
            @NonNull @Override public TilingStack stack() { return mStack; }
            @Nullable @Override public String titleOf(long paneId) { return mTitles.get(paneId); }
            @Override public boolean wakeLockHeld() { return mAwake; }
            @Nullable @Override public com.termux.app.chrome.GlassMotion motion() { return mMotion; }
            @Override public long wakeLockPane() { return mAwakePane; }
            @Override public void openEditMode() { mAsked.add("edit"); }
            @Override public void handKeysBack() { mDesktop.requestFocus(); }
            @Override public int cutoutClearPx(int cutoutPx) { return cutoutPx; }
            @Override public boolean offersHome(@NonNull Place place) {
                return place.isHome() ? place.homePage() != mHomePage : false;
            }
            @Override public int pageContents(int page) { return page == mFullPage ? 2 : 0; }
            @Override public void setHome(@NonNull Place place) {
                mAsked.add("set home " + place.homePage());
                mHomePage = place.homePage();
            }
            @Override public void renamePage(int page, @NonNull Runnable onChanged) {
                mAsked.add("rename page " + page);
                onChanged.run();
            }
            @Override public boolean removePage(int page) {
                mAsked.add("remove page " + page);
                if (mRefuseRemoval) return false;
                mStack = TilingStack.firstStart(Math.max(1, mStack.homePageCount() - 1), "/home");
                return true;
            }
            @Nullable @Override public String pageName(int page) { return mPageNames.get(page); }
            @Override public boolean refusesPageEdit() {
                if (mLocked) mAsked.add("locked");
                return mLocked;
            }
            @Override public boolean movePage(int from, int to) {
                mAsked.add("move page " + from + " to " + to);
                return true;
            }
            @Override public boolean addPage() {
                mStack = TilingStack.firstStart(mStack.homePageCount() + 1, "/home");
                return true;
            }
            @Override public boolean moveWorkspace(int from, int to) {
                mAsked.add("move workspace " + from + " to " + to);
                return mStack.moveWorkspace(from, to);
            }
            @Override public void renameWorkspace(long uid, @NonNull Runnable onChanged) {
                mAsked.add("rename workspace " + mStack.numberOfUid(uid));
                mStack.renameWorkspace(mStack.numberOfUid(uid), "Work");
                onChanged.run();
            }
            @Override public void closeWorkspace(int number, @NonNull Runnable closed) {
                mAsked.add("close workspace " + number);
                for (com.termux.app.tiling.TilingPane pane : new ArrayList<>(mStack.workspace(number).panes())) {
                    mStack.close(pane.id());
                }
                closed.run();
            }
            @Override public boolean movePane(long paneId, @NonNull Place place, boolean whole) {
                mAsked.add((whole ? "move window " : "move ") + paneId + " " + place);
                return mStack.movePane(paneId, place);
            }
            @Override public boolean joinTab(long paneId, long targetId) {
                mAsked.add("tab " + paneId + " " + targetId);
                return mStack.joinTab(paneId, targetId);
            }
            @Override public boolean focusPane(long paneId) {
                mAsked.add("focus " + paneId);
                return true;
            }
            @Override public void closePane(long paneId, boolean whole, @NonNull Runnable closed) {
                mAsked.add((whole ? "close window " : "close ") + paneId);
                if (mClosesLater) {
                    // A Linux app: asked now, gone in its own time.
                    mClosing = () -> {
                        mStack.close(paneId);
                        closed.run();
                    };
                    return;
                }
                mStack.close(paneId);
                closed.run();
            }
            @Override public boolean goTo(@NonNull Place place) {
                mAsked.add("go " + place);
                return true;
            }
            @NonNull @Override public OverviewLook look() {
                return mCornerPx < 0f ? look_() : new OverviewLook(new ColorDrawable(0x99000000),
                    0xFF000000, 0xFF444444, 0xFF0000FF, (radiusPx, anchor) -> {
                        mGlassRadiusPx = radiusPx;
                        return SHEET_GLASS;
                    }, mCornerPx);
            }
            @Nullable @Override public Drawable appIcon(@NonNull String appId) { return null; }
            @Override public void savedWorkspaces(@NonNull Consumer<List<SavedCard>> onRead) {
                mSavedReads++;
                mRead = () -> onRead.accept(new ArrayList<>(mSaved));
                if (!mReadsLater) mRead.run();
            }
            @Override public void openSaved(@NonNull String name) { mAsked.add("saved " + name); }
            @Override public void renameSaved(@NonNull String name, @NonNull Runnable onChanged) {
                mAsked.add("rename " + name);
                onChanged.run();
            }
            @Override public void deleteSaved(@NonNull String name, @NonNull Runnable onChanged) {
                mAsked.add("delete " + name);
                mSaved.clear();
                onChanged.run();
            }
            @Override public void setOpenAtStart(@NonNull String name, boolean on, @NonNull Runnable onChanged) {
                mAsked.add("open at start " + name + " " + on);
                onChanged.run();
            }
        });
        overview.setPlaces(new StackOverview.Places() {
            @NonNull @Override public com.termux.app.tiling.StackAxis axis() { return mAxis; }
            @NonNull @Override public com.termux.app.page.AiPageReach aiPage() {
                return new com.termux.app.page.AiPageReach() {
                    @Override public boolean shows() { return mAiPage; }
                    @Override public boolean inFront() { return false; }
                    @Override public boolean behind() { return false; }
                    @Override public boolean show() { mAsked.add("ai"); return true; }
                };
            }
            @Override public boolean aiPageOffered() { return mAiOffered; }
            @Override public void setAiPage(boolean on) {
                mAiPage = on;
                mAsked.add("ai page " + on);
            }
        });
        mController = overview;
        // The control bar and its handle stand in the pages layer, at the bottom, beside the desktop.
        mDesktop = new View(activity);
        mPages.addView(mDesktop, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        mBar = new View(activity);
        mPages.addView(mBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, BAR_PX,
            android.view.Gravity.BOTTOM));
        overview.keepBar(mBar, new StackOverview.BarRest() {
            @Override public boolean rail() { return mBarRail; }
            @Override public int besideRailPx() { return mBesideRail; }
            @Override public int topInWindowPx() {
                if (mBarRestTop >= 0) return mBarRestTop;
                int[] at = new int[2];
                mBar.getLocationInWindow(at);
                return at[1];
            }
        });
        // The bar stands laid out before anything opens, as it does under the launcher.
        idle();
    }

    @Test public void openingShowsTheStacksRowsOnTheSheetsLayerOverHiddenLayers() {
        mController.open();
        idle();

        assertTrue(mController.isOpen());
        assertEquals(1, mSheets.getChildCount());
        assertTrue(mSheets.getChildAt(0) instanceof StackOverviewView);
        // Updated for round 2: the pages stay drawn under the sheet (the panes, the bar), as the
        // prototype shows them; Overview writes no alpha there.
        assertEquals(1f, mDesktop.getAlpha(), 0f);
        assertEquals(1f, mBar.getAlpha(), 0f);
        assertEquals(1f, mPages.getAlpha(), 0f);
        assertEquals(0f, mChrome.getAlpha(), 0f);
        assertNotNull(side("Home"));
        assertNotNull(side("Workspace 1"));
        assertNotNull(side("Workspace 2"));
        assertNotNull(side("New Workspace"));
        assertNotNull(text("Drag a window here"));
        assertNotNull(text("Saved"));
        assertNotNull("no saved Workspaces yet (#431)", text("No saved Workspaces"));
    }

    /** The pane that ran termux-wake-lock carries its sign, the header one that no pane here holds. */
    @Test public void theWakeLocksSignFollowsItWhileOverviewIsOpen() {
        mController.open();
        idle();
        assertTrue("nothing is held", described("Keeps the phone awake").get(0).getVisibility() == View.GONE);

        mAwake = true;
        mAwakePane = mThird;
        mController.onWakeLockChanged();
        assertEquals(1, described("Terminal in Workspace 2, Keeps the phone awake").size());
        assertEquals(View.GONE, described("Keeps the phone awake").get(0).getVisibility());

        mStack.close(mThird);
        mAwakePane = TilingStack.NO_PANE;
        mController.onWakeLockChanged();
        assertEquals(0, described("Terminal in Workspace 2, Keeps the phone awake").size());
        assertEquals("held on with its pane gone", View.VISIBLE,
            described("Keeps the phone awake").get(0).getVisibility());

        mAwake = false;
        mController.onWakeLockChanged();
        assertEquals(View.GONE, described("Keeps the phone awake").get(0).getVisibility());
    }

    @Test public void theSheetEndsAboveTheBarItLeavesShown() {
        // Round 2: Overview covered the bar; the prototype keeps the bar below the sheet.
        mController.open();
        idle();
        View screen = mSheets.getChildAt(0);
        View sheet = ((ViewGroup) screen).getChildAt(0);
        int[] at = new int[2];
        sheet.getLocationInWindow(at);
        int[] bar = new int[2];
        mBar.getLocationInWindow(bar);
        assertTrue("the sheet ends above the bar: " + (at[1] + sheet.getHeight()) + " > " + bar[1],
            at[1] + sheet.getHeight() <= bar[1]);
    }

    /** The bar's top at rest the launcher reports, in the window; -1 for where the bar view stands. */
    private int mBarRestTop = -1;
    /** Whether the launcher reports the bar as a rail. */
    private boolean mBarRail;
    /** The folded tabs' column the launcher reports beside the rail, px. */
    private int mBesideRail;

    private int sheetBottom() {
        View screen = mSheets.getChildAt(0);
        View sheet = ((ViewGroup) screen).getChildAt(0);
        int[] at = new int[2];
        sheet.getLocationInWindow(at);
        return at[1] + sheet.getHeight();
    }

    @Test public void fromThePaletteTheSheetStandsOnTheBarsRestNotItsPaletteBounds() {
        // The palette closing as Overview opens: the bar's bounds still hold the palette, most of
        // the screen tall, and the sheet stood above them as an empty sliver.
        int[] bar = new int[2];
        mBar.getLocationInWindow(bar);
        mBarRestTop = bar[1];
        ViewGroup.LayoutParams params = mBar.getLayoutParams();
        params.height = mPages.getHeight() * 3 / 4;
        mBar.setLayoutParams(params);
        idle();

        mController.open();
        idle();

        int bottom = sheetBottom();
        assertTrue("the sheet reaches down to the bar's rest: " + bottom + " vs " + mBarRestTop,
            bottom > mPages.getHeight() / 2 && bottom <= mBarRestTop);
        View sheet = ((ViewGroup) mSheets.getChildAt(0)).getChildAt(0);
        assertTrue("a row, not a rail: the sheet keeps its width", sheet.getWidth() > mPages.getWidth() / 2);
    }

    @Test public void theSheetFollowsTheBarsRestWhenTheBarMoves() {
        int[] bar = new int[2];
        mBar.getLocationInWindow(bar);
        mBarRestTop = bar[1] - 200;
        mController.open();
        idle();
        assertTrue(sheetBottom() <= bar[1] - 200);

        mBarRestTop = bar[1];
        mController.barMoved();
        idle();

        assertTrue("the sheet came down with the bar", sheetBottom() > bar[1] - 200);
        assertTrue(sheetBottom() <= bar[1]);
    }

    /**
     * Emulator 12-13: opened as the keyboard rose, the front Workspace was scrolled in for the
     * room the sheet had before the bar came up, and stood cut off at the bottom once it had.
     * The room shrinking scrolls it in again, until a finger takes the scroll.
     */
    @Test public void theFrontRowIsScrolledInAgainWhenTheRoomShrinks() {
        for (int n = 3; n <= 9; n++) mStack.openIn(Place.workspace(n), PaneSpec.shell("/home"), false);
        mStack.goTo(Place.workspace(6));
        int[] bar = new int[2];
        mBar.getLocationInWindow(bar);
        mBarRestTop = bar[1];
        mController.open();
        idle();

        List<View> scrollers = new ArrayList<>();
        collect(mSheets, v -> v instanceof android.widget.ScrollView, scrollers);
        View rows = scrollers.get(0);
        int roomBefore = rows.getHeight();
        // The bar rises by most of the room, leaving it room for one row and a little.
        mBarRestTop = bar[1] - Math.max(0, roomBefore - 180);
        mController.barMoved();
        idle();
        assertTrue("the room shrank: " + rows.getHeight() + " from " + roomBefore,
            rows.getHeight() < roomBefore && rows.getHeight() > 0);
        List<View> front = new ArrayList<>();
        collect(mSheets, v -> "Go to Workspace 6".contentEquals(String.valueOf(v.getContentDescription())), front);
        assertEquals(1, front.size());
        int[] r = new int[2];
        int[] f = new int[2];
        rows.getLocationInWindow(r);
        front.get(0).getLocationInWindow(f);
        assertTrue("the front row starts in the room: " + f[1] + " vs " + r[1], f[1] >= r[1]);
        assertTrue("and ends in it: " + (f[1] + front.get(0).getHeight()) + " vs " + (r[1] + rows.getHeight()),
            f[1] + front.get(0).getHeight() <= r[1] + rows.getHeight());
    }

    @Test public void overviewWritesNoAlphaTheDesktopsFadeOwns() {
        // Review of round 2 (ADR 0028, one writer): opening Overview mid-fade captured the
        // desktop's alpha and closing it put that back over the fade's own.
        mDesktop.setAlpha(0.4f);
        mController.open();
        idle();
        assertEquals("the fade's alpha stands under the sheet", 0.4f, mDesktop.getAlpha(), 0f);
        mDesktop.setAlpha(1f);
        mController.close();
        idle();
        assertEquals("closing puts back nothing over the fade's", 1f, mDesktop.getAlpha(), 0f);
    }

    @Test public void theSheetStandsBesideALandscapeRail() {
        // Review of round 2: in landscape the bar is a rail at a side; the sheet stood over it.
        mBar.setLayoutParams(new FrameLayout.LayoutParams(BAR_PX, ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.Gravity.END));
        mBarRail = true;
        idle();
        mController.open();
        idle();
        View sheet = ((ViewGroup) mSheets.getChildAt(0)).getChildAt(0);
        int[] at = new int[2];
        sheet.getLocationInWindow(at);
        int[] bar = new int[2];
        mBar.getLocationInWindow(bar);
        assertTrue("the sheet ends left of the rail: " + (at[0] + sheet.getWidth()) + " > " + bar[0],
            at[0] + sheet.getWidth() <= bar[0]);
    }

    /** Emulator 12-13, review: with the keyboard up the folded tabs stand as a column beside a rail; the sheet clears it too. */
    @Test public void theSheetStandsClearOfTheFoldedTabsBesideARail() {
        mBar.setLayoutParams(new FrameLayout.LayoutParams(BAR_PX, ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.Gravity.END));
        mBarRail = true;
        mBesideRail = 150;
        idle();
        mController.open();
        idle();
        View sheet = ((ViewGroup) mSheets.getChildAt(0)).getChildAt(0);
        int[] at = new int[2];
        sheet.getLocationInWindow(at);
        int[] bar = new int[2];
        mBar.getLocationInWindow(bar);
        assertTrue("the sheet ends left of the column: " + (at[0] + sheet.getWidth()) + " > " + (bar[0] - 150),
            at[0] + sheet.getWidth() <= bar[0] - 150);
    }

    /** Review: once the user has taken the scroll, the room shrinking leaves it where they put it. */
    @Test public void aTouchKeepsTheScrollWhenTheRoomShrinks() {
        for (int n = 3; n <= 9; n++) mStack.openIn(Place.workspace(n), PaneSpec.shell("/home"), false);
        mStack.goTo(Place.workspace(6));
        int[] bar = new int[2];
        mBar.getLocationInWindow(bar);
        mBarRestTop = bar[1];
        mController.open();
        idle();
        List<View> scrollers = new ArrayList<>();
        collect(mSheets, v -> v instanceof android.widget.ScrollView, scrollers);
        android.widget.ScrollView rows = (android.widget.ScrollView) scrollers.get(0);
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, rows.getWidth() / 2f, 10f, 0);
        mSheets.getChildAt(0).dispatchTouchEvent(down);
        down.recycle();
        rows.scrollTo(0, 0);
        idle();

        mBarRestTop = bar[1] - Math.max(0, rows.getHeight() - 180);
        mController.barMoved();
        idle();

        assertEquals("the scroll stays where the user put it", 0, rows.getScrollY());
    }

    /** Review: an arrow key that moved the selection keeps the scroll; an on-screen keyboard's letter (swallowed) does not. */
    @Test public void aMovingKeyKeepsTheScroll() {
        assertEquals("the arrow's scroll stays", 0, scrollAfterAKeyAndAShrink(android.view.KeyEvent.KEYCODE_DPAD_UP));
    }

    @Test public void aSwallowedKeyLeavesTheFrontRowToBeScrolledIn() {
        assertTrue("a letter moved nothing: the front row is scrolled in again",
            scrollAfterAKeyAndAShrink(android.view.KeyEvent.KEYCODE_UNKNOWN) > 0);
    }

    /** Sideways the room is shorter than a place's row: the list went on to the place after the one in front. */
    @Test public void aRoomShorterThanARowShowsTheOneInFrontFromItsTop() {
        for (int n = 3; n <= 9; n++) mStack.openIn(Place.workspace(n), PaneSpec.shell("/home"), false);
        mStack.goTo(Place.workspace(6));
        int[] at = new int[2];
        mBar.getLocationInWindow(at);
        int barTop = mBarRestTop = at[1];
        mController.open();
        idle();
        List<View> found = new ArrayList<>();
        collect(mSheets, v -> v instanceof android.widget.ScrollView, found);
        View rows = found.get(0);
        View front = text("6");
        View row = front;
        while (((View) row.getParent()).getHeight() < rows.getHeight() && row.getParent().getParent() != rows) {
            row = (View) row.getParent();
        }
        mBarRestTop = barTop - Math.max(0, rows.getHeight() - row.getHeight() * 2 / 3);
        mController.barMoved();
        idle();

        assertTrue("shorter than a row", rows.getHeight() > 0 && rows.getHeight() < row.getHeight());
        row.getLocationInWindow(at);
        int top = at[1];
        rows.getLocationInWindow(at);
        assertEquals(at[1], top);
    }

    private int scrollAfterAKeyAndAShrink(int keyCode) {
        for (int n = 3; n <= 9; n++) mStack.openIn(Place.workspace(n), PaneSpec.shell("/home"), false);
        mStack.goTo(Place.workspace(6));
        int[] bar = new int[2];
        mBar.getLocationInWindow(bar);
        mBarRestTop = bar[1];
        mController.open();
        idle();
        StackOverviewView view = (StackOverviewView) mSheets.getChildAt(0);
        List<View> scrollers = new ArrayList<>();
        collect(mSheets, v -> v instanceof android.widget.ScrollView, scrollers);
        android.widget.ScrollView rows = (android.widget.ScrollView) scrollers.get(0);
        view.handleKey(keyCode, false, false, false, false);
        rows.scrollTo(0, 0);
        idle();
        mBarRestTop = bar[1] - Math.max(0, rows.getHeight() - 180);
        mController.barMoved();
        idle();
        return rows.getScrollY();
    }

    @Test public void theRowsStandAtTheBottomInThumbReach() {
        mController.open();
        idle();
        View screen = mSheets.getChildAt(0);
        TextView saved = text("No saved Workspaces");
        int[] at = new int[2];
        saved.getLocationInWindow(at);
        int[] top = new int[2];
        screen.getLocationInWindow(top);
        assertTrue("the last row ends near the bottom edge",
            top[1] + screen.getHeight() - (at[1] + saved.getHeight()) < screen.getHeight() / 4);
        int[] home = new int[2];
        side("Home").getLocationInWindow(home);
        assertTrue("the free room is above the rows", home[1] - top[1] > screen.getHeight() / 10);
    }

    @Test public void backTheToggleAndCloseEachLeaveWithTheLayersBack() {
        mController.open();
        assertTrue(mController.onBack());
        assertAtRest();

        mController.toggle();
        assertTrue(mController.isOpen());
        mController.toggle();
        assertAtRest();

        mController.open();
        mController.close();
        assertAtRest();
        assertFalse("Back with it closed is not spent", mController.onBack());
    }

    /** Its cards are pictures of the panes: a picture of the launcher waits until they have faded out. */
    @Test public void aClosedSheetIsOnTheScreenUntilItHasFaded() {
        mMotion = com.termux.app.chrome.GlassMotion.CLASSIC;
        assertFalse(mController.isOnScreen());
        mController.open();
        idle();
        assertTrue(mController.isOnScreen());
        mController.close();
        assertFalse(mController.isOpen());
        assertEquals("the sheet still fades", 1, mSheets.getChildCount());
        assertTrue(mController.isOnScreen());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        assertEquals(0, mSheets.getChildCount());
        assertFalse(mController.isOnScreen());
    }

    /** The sheet built while the finger was down shows what is there as it lifts, not as it landed. */
    @Test public void aSheetMadeReadyShowsWhatChangedSince() {
        mController.prepareOpen();
        // The main thread falls idle only behind a message.
        new android.os.Handler(Looper.getMainLooper()).post(() -> {});
        idle();
        mTitles.put(mThird, "htop");
        mStack.close(mFirst);
        mController.open();
        idle();
        assertNotNull(text("htop"));
        assertEquals(1, described("Terminal in Workspace 1").size());
    }

    /** On its way out the sheet is closed already: a tap goes to what is under it, and it is gone at the end. */
    @Test public void aSheetOnItsWayOutTakesNoTouch() {
        mMotion = com.termux.app.chrome.GlassMotion.CLASSIC;
        mController.open();
        idle();
        View leaving = mSheets.getChildAt(0);
        assertTrue(mController.onBack());
        assertFalse(mController.isOpen());
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 200f, 300f, 0);
        assertFalse(leaving.dispatchTouchEvent(down));
        down.recycle();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        assertEquals(0, mSheets.getChildCount());
    }

    /** Animation speed Off: the sheet is there, and gone, at once. */
    @Test public void withAnimationsOffTheSheetComesAndGoesAtOnce() {
        mMotion = com.termux.app.chrome.GlassMotion.CLASSIC;
        com.termux.app.AnimationSpeed.set(mSheets.getContext(), com.termux.app.AnimationSpeed.OFF);
        mController.open();
        ViewGroup screen = (ViewGroup) mSheets.getChildAt(0);
        for (int i = 0; i < screen.getChildCount(); i++) assertEquals(1f, screen.getChildAt(i).getAlpha(), 0f);
        idle();
        assertTrue(mController.onBack());
        assertEquals(0, mSheets.getChildCount());
    }

    // ---- the look (terl-integration-1) ----------------------------------------------------------

    @Test public void theEditPillStandsAtTheSheetsTopAboveTheRows() {
        mController.open();
        idle();
        int[] edit = new int[2];
        text("Edit").getLocationInWindow(edit);
        int[] home = new int[2];
        side("Home").getLocationInWindow(home);
        assertTrue("Edit is above Home's row", edit[1] < home[1]);
        assertNotNull("the sheet is titled", text("Overview"));
    }

    @Test public void theRowsStandOnAGlassSheetLowOnTheScreen() {
        mController.open();
        idle();
        ViewGroup screen = (ViewGroup) mSheets.getChildAt(0);
        View sheet = screen.getChildAt(0);
        assertSame("the sheet wears the sheets' glass", SHEET_GLASS, sheet.getBackground());
        assertTrue("the sheet clips to its rounded outline", sheet.getClipToOutline());
        assertTrue("free room above it", sheet.getTop() > 0);
        assertEquals("it stands on the bottom", screen.getHeight() - sheet.getBottom(),
            ((ViewGroup.MarginLayoutParams) sheet.getLayoutParams()).bottomMargin);
    }

    @Test public void theSheetWearsTheLooksCorners() {
        mCornerPx = 6f;
        mController.open();
        idle();
        View sheet = ((ViewGroup) mSheets.getChildAt(0)).getChildAt(0);
        android.graphics.Outline outline = new android.graphics.Outline();
        sheet.getOutlineProvider().getOutline(sheet, outline);
        assertEquals("the sheet is cut at the Look's Corners", 6f, outline.getRadius(), 0.01f);
        assertEquals("its glass is cut at the same corners", 6f, mGlassRadiusPx, 0.01f);
    }

    @Test public void rowsAndCardsNestInsideTheSheetsCorners() {
        // mdpi: a row stands 10 px inside the sheet and a card 10 px inside its row.
        mCornerPx = 40f;
        mController.open();
        idle();
        List<View> cards = new ArrayList<>();
        collect(mSheets, v -> v instanceof WindowCard, cards);
        assertFalse(cards.isEmpty());
        View card = cards.get(0);
        assertEquals("a card is its row's corner less the gap", 20f, cornerOf(card), 0.01f);
        View row = (View) card.getParent();
        while (!(row.getBackground() instanceof android.graphics.drawable.GradientDrawable)) {
            row = (View) row.getParent();
        }
        assertEquals("a row is the sheet's corner less the gap", 30f, cornerOf(row), 0.01f);
    }

    private static float cornerOf(@NonNull View view) {
        return ((android.graphics.drawable.GradientDrawable) view.getBackground()).getCornerRadius();
    }

    @Test public void aSquareLookCutsASquareSheet() {
        mCornerPx = 0f;
        mController.open();
        idle();
        View sheet = ((ViewGroup) mSheets.getChildAt(0)).getChildAt(0);
        android.graphics.Outline outline = new android.graphics.Outline();
        sheet.getOutlineProvider().getOutline(sheet, outline);
        assertEquals(0f, outline.getRadius(), 0.01f);
    }

    @Test public void aTerminalWithNoTitleIsCalledByItsProgramThenItsFolder() {
        assertEquals("fish", StackCardName.of("fish", "vim", "/x", "/h"));
        assertEquals("vim", StackCardName.of("  ", "vim", "/x", "/h"));
        assertEquals("src", StackCardName.of(null, null, "/h/src/", "/h"));
        assertEquals("~", StackCardName.of(null, null, "/h", "/h"));
        assertNull(StackCardName.of(null, null, null, "/h"));
    }

    @Test public void aDropOverTheHeaderMovesNothingIntoARowScrolledUnderIt() {
        // Enough Workspaces that the rows scroll, then scrolled so rows stand behind the header.
        for (int n = 3; n <= 9; n++) mStack.openIn(Place.workspace(n), PaneSpec.shell("/home"), false);
        mController.open();
        idle();
        List<View> scrollers = new ArrayList<>();
        collect(mSheets, v -> v instanceof android.widget.ScrollView, scrollers);
        android.widget.ScrollView rows = (android.widget.ScrollView) scrollers.get(0);
        rows.scrollTo(0, 10_000);
        idle();
        assertTrue("the rows overflow their room", rows.getScrollY() > 0);

        drag(card(mThird), text("Overview"), text("Overview"));

        assertTrue("nothing moved: " + mAsked, mAsked.isEmpty());
    }

    @Test public void aHeldCardLetGoOnTheTrashClosesItsPane() {
        mController.open();
        idle();
        View trash = cardLabelled("Drop here to close", 0);
        assertFalse("the trash waits for a held card", trash.isShown());
        View card = card(mThird);
        int[] from = new int[2];
        card.getLocationOnScreen(from);
        float downX = from[0] + 10f;
        float downY = from[1] + 10f;
        long t = SystemClock.uptimeMillis();
        card.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, downX, downY, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        idle();
        assertTrue("a held card shows the trash", trash.isShown());
        int[] to = new int[2];
        trash.getLocationOnScreen(to);
        float x = to[0] + trash.getWidth() / 2f;
        float y = to[1] + trash.getHeight() / 2f;
        card.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, downX, downY, 0));
        card.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, x, y, 0));
        card.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, x, y, 0));
        idle();

        assertEquals(Collections.singletonList("close " + mThird), mAsked);
        List<View> left = new ArrayList<>();
        collect(mSheets, v -> "Terminal in Workspace 2".contentEquals(String.valueOf(v.getContentDescription())), left);
        assertTrue("its card is gone", left.isEmpty());
        assertFalse("the trash goes with the hold", cardLabelled("Drop here to close", 0).isShown());
    }

    @Test public void anAppThatClosesLaterLeavesTheCardHeldThenAlonePutDownFirst() {
        mClosesLater = true;
        mController.open();
        idle();
        dragToTrash(card(mThird));
        assertNotNull("asked to close", mClosing);
        // Another card is held when the app has gone.
        View held = card(mFirst);
        int[] from = new int[2];
        held.getLocationOnScreen(from);
        long t = SystemClock.uptimeMillis();
        held.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, from[0] + 10f, from[1] + 10f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);

        mClosing.run();
        idle();

        assertTrue("the held card stays held", cardLabelled("Drop here to close", 0).isShown());
        // Put down without a drop, so only the read put off brings the change.
        held.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_CANCEL, from[0] + 10f, from[1] + 10f, 0));
        idle();
        List<View> left = new ArrayList<>();
        collect(mSheets, v -> "Terminal in Workspace 2".contentEquals(String.valueOf(v.getContentDescription())), left);
        assertTrue("once it is put down, the gone app's card goes", left.isEmpty());
    }

    @Test public void anAppGoneWhileACardIsPressedLetsTheCardLift() {
        mClosesLater = true;
        mController.open();
        idle();
        dragToTrash(card(mThird));
        View pressed = card(mFirst);
        int[] from = new int[2];
        pressed.getLocationOnScreen(from);
        long t = SystemClock.uptimeMillis();
        pressed.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, from[0] + 10f, from[1] + 10f, 0));

        mClosing.run();
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        idle();

        assertTrue("the card lifted and stays held", cardLabelled("Drop here to close", 0).isShown());
        pressed.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_CANCEL, from[0] + 10f, from[1] + 10f, 0));
        idle();
    }

    @Test public void overTheTrashTheHeldCardGoesIntoItAndComesBackOff() {
        mController.open();
        idle();
        View card = card(mThird);
        int[] from = new int[2];
        card.getLocationOnScreen(from);
        float downX = from[0] + 10f;
        float downY = from[1] + 10f;
        long t = SystemClock.uptimeMillis();
        card.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, downX, downY, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        View ghost = ((ViewGroup) mSheets.getChildAt(0)).getChildAt(1);
        View trash = cardLabelled("Drop here to close", 0);
        int[] to = new int[2];
        trash.getLocationOnScreen(to);
        card.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, downX, downY, 0));
        card.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE,
            to[0] + trash.getWidth() / 2f, to[1] + trash.getHeight() / 2f, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS);

        assertEquals("the card leaves the trash uncovered", 0f, ghost.getAlpha(), 0f);

        card.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, downX, downY, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS);

        assertEquals("off the trash the card shows again", 1f, ghost.getAlpha(), 0f);
        card.dispatchTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, downX, downY, 0));
        idle();
    }

    @Test public void theEditButtonClosesOverviewAndOpensEditMode() {
        mController.open();
        idle();
        TextView edit = text("Edit");
        assertNotNull(edit);
        edit.performClick();
        assertAtRest();
        assertEquals(Collections.singletonList("edit"), mAsked);
    }

    @Test public void theHomeExitFadesTheStacksScreen() {
        mController.open();
        List<View> views = new ArrayList<>();
        mController.exitViews(views);
        assertEquals(1, views.size());
        assertTrue(views.get(0) instanceof StackOverviewView);
    }

    @Test public void aTapOnASavedWorkspaceOpensIt() {
        mSaved.add(SavedCard.of("dev", savedOneShell()));
        mController.open();
        idle();
        mAsked.clear();

        savedCard("dev").performClick();

        assertEquals(Collections.singletonList("saved dev"), mAsked);
        assertFalse(mController.isOpen());
    }

    @Test public void aHeldSavedWorkspaceOffersRenameDeleteAndOpenAtStart() {
        mSaved.add(SavedCard.of("dev", savedOneShell().withOpenAtStart(true)));
        mController.open();
        idle();
        mAsked.clear();

        AppMenuCard menu = holdSaved("dev");
        assertEquals(java.util.Arrays.asList("Rename", "Delete", "Open at start"), titles(menu));

        click(menu, 2);
        click(holdSaved("dev"), 0);
        click(holdSaved("dev"), 1);

        assertEquals(java.util.Arrays.asList("open at start dev false", "rename dev", "delete dev"), mAsked);
        assertEquals("the row is read on opening and after each change", 4, mSavedReads);
        assertTrue("Overview stays open", mController.isOpen());
        assertNotNull("the row reads again", text("No saved Workspaces"));
    }

    @Test public void aTapOnACardGoesToItsPane() {
        mController.open();
        idle();

        card(mThird).performClick();

        assertEquals(Collections.singletonList("focus " + mThird), mAsked);
        assertAtRest();
    }

    // ---- keys and the backdrop ------------------------------------------------------------------

    private void key(int keyCode) {
        View screen = mSheets.getChildAt(0);
        long now = SystemClock.uptimeMillis();
        android.view.KeyEvent down = new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN, keyCode, 0);
        assertTrue("the sheet spends " + keyCode, screen.onKeyDown(keyCode, down));
        idle();
    }

    /** Left with nobody, the next typed key goes to whatever view Android finds first. */
    @Test public void theKeysGoBackToThePlaceInFrontAsOverviewCloses() {
        View frame = new View(mPages.getContext());
        frame.setFocusableInTouchMode(true);
        mPages.addView(frame, 0, new FrameLayout.LayoutParams(400, 800));
        mDesktop.setFocusableInTouchMode(true);
        mDesktop.requestFocus();
        mController.open();
        assertFalse("Overview takes the keys", mDesktop.isFocused());
        assertTrue(mController.onBack());
        assertTrue("and gives them back", mDesktop.isFocused());
    }

    @Test public void closingLeavesTheKeysWithAViewThatTookThemMeanwhile() {
        mDesktop.setFocusableInTouchMode(true);
        mBar.setFocusableInTouchMode(true);
        mController.open();
        mBar.requestFocus();
        mController.close();
        assertTrue(mBar.isFocused());
    }

    @Test public void escapeClosesOverviewAndHandsTheKeyboardClaimBack() {
        final int[] claims = {0};
        StackOverview stack = mController;
        stack.setOnClaimChanged(() -> claims[0]++);
        mController.open();
        idle();
        assertEquals("the claim is asked when it opens", 1, claims[0]);

        key(android.view.KeyEvent.KEYCODE_ESCAPE);

        assertAtRest();
        assertEquals("and again when it closes", 2, claims[0]);
    }

    @Test public void enterOpensTheCardInFrontAndTabStepsToTheNext() {
        mController.open();
        idle();

        // The first key selects the card in front (the second terminal of Workspace 1).
        key(android.view.KeyEvent.KEYCODE_TAB);
        key(android.view.KeyEvent.KEYCODE_ENTER);
        assertEquals(Collections.singletonList("focus " + mSecond), mAsked);
        assertAtRest();

        mAsked.clear();
        mController.open();
        idle();
        key(android.view.KeyEvent.KEYCODE_TAB);
        key(android.view.KeyEvent.KEYCODE_DPAD_LEFT);
        key(android.view.KeyEvent.KEYCODE_ENTER);
        assertEquals("left of the front card is the first terminal",
            Collections.singletonList("focus " + mFirst), mAsked);
    }

    @Test public void theDownArrowGoesToTheNextRowsCard() {
        mController.open();
        idle();
        key(android.view.KeyEvent.KEYCODE_TAB);
        key(android.view.KeyEvent.KEYCODE_DPAD_DOWN);
        key(android.view.KeyEvent.KEYCODE_ENTER);
        assertEquals(Collections.singletonList("focus " + mThird), mAsked);
    }

    @Test public void backAndModifierKeysAreLeftForTheirOwnRoutes() {
        mController.open();
        idle();
        View screen = mSheets.getChildAt(0);
        long now = SystemClock.uptimeMillis();
        assertFalse(screen.onKeyDown(android.view.KeyEvent.KEYCODE_BACK,
            new android.view.KeyEvent(now, now, android.view.KeyEvent.ACTION_DOWN,
                android.view.KeyEvent.KEYCODE_BACK, 0)));
        assertTrue(mController.isOpen());
        assertTrue(mController.onBack());
        assertAtRest();
    }

    @Test public void aTapOnTheRoomAroundTheSheetClosesOverview() {
        mController.open();
        idle();
        View screen = mSheets.getChildAt(0);
        long now = SystemClock.uptimeMillis();
        screen.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 2f, 2f, 0));
        screen.dispatchTouchEvent(MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, 2f, 2f, 0));
        idle();
        assertAtRest();
        assertTrue("a tap outside moves nowhere", mAsked.isEmpty());
    }

    @Test public void aTapOnTheSheetsOwnEmptyRoomKeepsItOpen() {
        mController.open();
        idle();
        View screen = mSheets.getChildAt(0);
        View sheet = ((ViewGroup) screen).getChildAt(0);
        int[] at = new int[2];
        sheet.getLocationOnScreen(at);
        float x = at[0] + 4f;
        float y = at[1] + 4f;
        long now = SystemClock.uptimeMillis();
        screen.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0));
        screen.dispatchTouchEvent(MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, x, y, 0));
        idle();
        assertTrue(mController.isOpen());
    }

    /**
     * Round 5: a Workspace's row is the prototype's: its number and its pane's glyph on the left
     * over a small picture of its panes laid out as they are; Home's row has Home's glyph and no
     * picture.
     */
    @Test public void aPlacesTitleStandsInAStripAlongItsTop() {
        mController.open();
        idle();
        ViewGroup one = (ViewGroup) side("Workspace 1");
        List<View> pictures = new ArrayList<>();
        collect(one, v -> v instanceof CardView, pictures);
        assertTrue("its windows' cards show the layout: the strip has no picture", pictures.isEmpty());
        List<View> numbers = new ArrayList<>();
        collect(one, v -> v instanceof TextView && "1".contentEquals(((TextView) v).getText()), numbers);
        assertEquals(1, numbers.size());
        assertEquals("a thin strip", Math.round(StackOverviewView.TITLE_STRIP_DP
            * one.getResources().getDisplayMetrics().density), one.getHeight());
        assertEquals("it spans its place", ((View) one.getParent()).getWidth(), one.getWidth());
        List<View> homeWord = new ArrayList<>();
        collect((ViewGroup) side("Home"), v -> v instanceof TextView
            && "Home".contentEquals(((TextView) v).getText()), homeWord);
        assertEquals("Home's strip says its name", 1, homeWord.size());
        assertEquals("the row says where it goes", "Go to Workspace 1",
            String.valueOf(((View) one.getParent()).getContentDescription()));
    }

    @Test public void theAiPageStandsFirstInHomesRowAndATapGoesThere() {
        mAiPage = true;
        mController.open();
        idle();
        TextView ai = text("AI");
        View tile = (View) ai.getParent();
        ViewGroup cards = (ViewGroup) ((View) tile.getParent()).getParent();
        assertEquals("before Home's pages", tile.getParent(), cards.getChildAt(0));
        tile.performClick();
        idle();
        assertTrue(mAsked.contains("ai"));
    }

    @Test public void besideHomeWorkspaceOneSharesHomesLine() {
        mAxis = com.termux.app.tiling.StackAxis.BESIDE;
        mController.open();
        idle();
        View home = side("Home").getParent() instanceof View ? (View) side("Home").getParent() : null;
        View one = (View) side("Workspace 1").getParent();
        assertNotNull(home);
        assertEquals("side by side in one line", home.getParent(), one.getParent());
        assertTrue(home.getRight() <= one.getLeft());
    }

    // ---- the AI page's hold and the header's place glyphs ----------------------------------------

    @Test public void aHeldAiPageOffersHideAndItsGlyphComesBackToTheHeader() {
        mAiPage = true;
        mController.open();
        idle();
        assertTrue("placed: no glyph in the header", described("Add the AI page").isEmpty());

        assertTrue(((View) text("AI").getParent()).performLongClick());
        AppMenuCard menu = shownMenu();
        assertEquals(Collections.singletonList("Hide"), titles(menu));
        click(menu, 0);

        assertTrue(mAsked.contains("ai page false"));
        assertNull("the AI page's card is gone", textOrNull("AI"));
        assertEquals("its glyph is back in the header", 1, described("Add the AI page").size());
        assertTrue("Overview stays open", mController.isOpen());
    }

    @Test public void theAiPageCardHasHideForTalkBack() {
        mAiPage = true;
        mController.open();
        idle();
        View tile = (View) text("AI").getParent();
        int hide = -1;
        for (AccessibilityNodeInfo.AccessibilityAction a : tile.createAccessibilityNodeInfo().getActionList()) {
            if ("Hide".contentEquals(String.valueOf(a.getLabel()))) hide = a.getId();
        }
        assertTrue(hide != -1);
        assertTrue(tile.performAccessibilityAction(hide, null));
        assertEquals(Collections.singletonList("ai page false"), mAsked);
    }

    @Test public void aTappedGlyphPlacesItsPlaceAndLeavesTheHeader() {
        useDisplayEdit();
        mController.open();
        idle();
        assertEquals(1, described("Add the AI page").size());
        assertEquals(1, described("Add the Display").size());

        described("Add the AI page").get(0).performClick();
        idle();
        assertTrue(mAsked.contains("ai page true"));
        assertNotNull("the AI page stands in Home's row", textOrNull("AI"));
        assertTrue(described("Add the AI page").isEmpty());

        described("Add the Display").get(0).performClick();
        idle();
        assertTrue("the Display place is added", mStack.displayPlaceNumber() != 0);
        assertTrue(described("Add the Display").isEmpty());
        assertNotNull("its row shows", sideOrNull("Display"));
    }

    @Test public void noGlyphForAPlaceThatCannotBePlacedHere() {
        mAiOffered = false;
        mController.open();
        idle();
        assertTrue(described("Add the AI page").isEmpty());
        assertTrue("no Display editor: no glyph", described("Add the Display").isEmpty());
    }

    @Test public void theDisplayGlyphDraggedOntoARowsLowerHalfLandsAfterIt() {
        useDisplayEdit();
        mController.open();
        idle();
        View row = (View) side("Workspace 1").getParent();
        int[] at = new int[2];
        row.getLocationOnScreen(at);
        carryGlyph(described("Add the Display").get(0), at[0] + row.getWidth() / 2f,
            at[1] + row.getHeight() * 0.75f);

        assertEquals("after Workspace 1", 2, mStack.displayPlaceNumber());
        assertTrue(described("Add the Display").isEmpty());
    }

    @Test public void theDisplayGlyphLetGoInTheGapBelowARowLandsAfterIt() {
        useDisplayEdit();
        mController.open();
        idle();
        View row = (View) side("Workspace 1").getParent();
        int[] at = new int[2];
        row.getLocationOnScreen(at);
        carryGlyph(described("Add the Display").get(0), at[0] + row.getWidth() / 2f,
            at[1] + row.getHeight() + 2f);

        assertEquals("the gap is the nearer row's: after Workspace 1", 2, mStack.displayPlaceNumber());
    }

    @Test public void theAiGlyphTakesOnlyOnHomesRow() {
        mController.open();
        idle();
        View glyph = described("Add the AI page").get(0);
        View workspace = (View) side("Workspace 1").getParent();
        int[] at = new int[2];
        workspace.getLocationOnScreen(at);
        carryGlyph(glyph, at[0] + workspace.getWidth() / 2f, at[1] + workspace.getHeight() / 2f);
        assertFalse("a Workspace's row does not take it", mAsked.contains("ai page true"));
        assertEquals("the carried card went", 1, ((ViewGroup) mSheets.getChildAt(0)).getChildCount());

        View home = (View) side("Home").getParent();
        home.getLocationOnScreen(at);
        carryGlyph(described("Add the AI page").get(0), at[0] + home.getWidth() / 2f, at[1] + home.getHeight() / 2f);
        assertTrue(mAsked.contains("ai page true"));
    }

    /** Home's layout is locked against moving and removing its pages. */
    private boolean mLocked;

    /** {@code v} held where it stands, then carried to screen point ({@code x}, {@code y}) and let go. */
    private void holdAndCarry(@NonNull View v, float x, float y, int lastAction) {
        int[] from = new int[2];
        v.getLocationOnScreen(from);
        float downX = from[0] + v.getWidth() / 2f;
        float downY = from[1] + v.getHeight() / 2f;
        long t = SystemClock.uptimeMillis();
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, downX, downY, 0));
        assertTrue("held, it opens its menu", v.performLongClick());
        assertNotNull(mController.menuShown());
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, (downX + x) / 2f, (downY + y) / 2f, 0));
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x, y, 0));
        assertNull("the menu goes as the finger moves on", mController.menuShown());
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 30, lastAction, x, y, 0));
        idle();
        assertEquals("nothing of the carry is left", 1, ((ViewGroup) mSheets.getChildAt(0)).getChildCount());
    }

    @NonNull
    private View rowOf(@NonNull String label) {
        return (View) side(label).getParent();
    }

    /** Carries the row {@code label} to {@code part} of the way down the row {@code onto}. */
    private void carryRow(@NonNull String label, @NonNull String onto, float part, int lastAction) {
        View to = rowOf(onto);
        int[] at = new int[2];
        to.getLocationOnScreen(at);
        holdAndCarry(rowOf(label), at[0] + to.getWidth() / 2f, at[1] + to.getHeight() * part, lastAction);
    }

    @Test public void aHeldWorkspacesRowTakesThePlaceOfTheOneItIsLetGoOn() {
        mController.open();
        idle();
        mAsked.clear();

        carryRow("Workspace 1", "Workspace 2", 0.25f, MotionEvent.ACTION_UP);

        assertEquals("on any part of the row", Collections.singletonList("move workspace 1 to 2"), mAsked);
        assertEquals("its panes went with it", Place.workspace(2), mStack.placeOf(mFirst));
        assertTrue("Overview stays open", mController.isOpen());
    }

    @Test public void theLandingLineOfARowHalfOutOfSightStaysInTheSheet() {
        for (int number = 3; number <= 6; number++) mStack.openIn(Place.workspace(number), PaneSpec.shell("/home"), false);
        mController.open();
        idle();
        View held = rowOf("Workspace 1");
        View scroll = held;
        while (!(scroll instanceof android.widget.ScrollView)) scroll = (View) scroll.getParent();
        scroll.scrollTo(0, 0);
        int[] at = new int[2];
        scroll.getLocationOnScreen(at);
        float bottom = at[1] + scroll.getHeight();
        held.getLocationOnScreen(at);
        float x = at[0] + held.getWidth() / 2f;
        float y = at[1] + held.getHeight() / 2f;
        long t = SystemClock.uptimeMillis();
        held.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        held.performLongClick();
        held.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, x, bottom - 2f, 0));

        View line = ((StackOverviewView) mSheets.getChildAt(0)).landingLine();
        assertNotNull(line);
        line.getLocationOnScreen(at);
        assertTrue(at[1] + " under " + bottom, at[1] <= bottom - line.getLayoutParams().height);
        held.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_CANCEL, x, y, 0));
    }

    @Test public void aWorkspaceCarriedOverHomeStandsFirst() {
        mController.open();
        idle();
        mAsked.clear();

        carryRow("Workspace 2", "Home", 0.25f, MotionEvent.ACTION_UP);

        assertEquals(Collections.singletonList("move workspace 2 to 1"), mAsked);
    }

    @Test public void aWorkspaceStaysBeforeTheOneWaitingAtTheEnd() {
        mController.open();
        idle();
        mAsked.clear();

        carryRow("Workspace 1", "New Workspace", 0.75f, MotionEvent.ACTION_UP);

        assertEquals(Collections.singletonList("move workspace 1 to 2"), mAsked);
    }

    @Test public void aWorkspaceLetGoWhereItStandsOrCancelledStays() {
        mController.open();
        idle();
        mAsked.clear();

        carryRow("Workspace 1", "Workspace 1", 0.95f, MotionEvent.ACTION_UP);
        carryRow("Workspace 1", "Workspace 2", 0.75f, MotionEvent.ACTION_CANCEL);

        assertTrue("nothing moved: " + mAsked, mAsked.isEmpty());
    }

    @Test public void aHeldHomePageTakesThePlaceOfTheOneItIsLetGoOn() {
        mStack = TilingStack.firstStart(3, "/home");
        mController.open();
        idle();
        mAsked.clear();

        View page1 = (View) text("Page 1").getParent();
        View page2 = (View) text("Page 2").getParent();
        int[] at = new int[2];
        page2.getLocationOnScreen(at);
        holdAndCarry(page1, at[0] + page2.getWidth() * 0.25f, at[1] + page2.getHeight() / 2f, MotionEvent.ACTION_UP);

        assertEquals(Collections.singletonList("move page 0 to 1"), mAsked);
    }

    @Test public void aHomePageIsNotCarriedAmongTheWorkspaces() {
        mStack = TilingStack.firstStart(2, "/home");
        mController.open();
        idle();
        mAsked.clear();

        View row = rowOf("Workspace 1");
        int[] at = new int[2];
        row.getLocationOnScreen(at);
        holdAndCarry((View) text("Page 1").getParent(), at[0] + row.getWidth() / 2f,
            at[1] + row.getHeight() / 2f, MotionEvent.ACTION_UP);

        assertTrue("nothing moved: " + mAsked, mAsked.isEmpty());
    }

    @Test public void aLockedHomesPageStaysPut() {
        mStack = TilingStack.firstStart(2, "/home");
        mLocked = true;
        mController.open();
        idle();
        mAsked.clear();

        View page2 = (View) text("Page 2").getParent();
        int[] at = new int[2];
        page2.getLocationOnScreen(at);
        holdAndCarry((View) text("Page 1").getParent(), at[0] + page2.getWidth() * 0.75f,
            at[1] + page2.getHeight() / 2f, MotionEvent.ACTION_UP);

        assertEquals("said once, moved nowhere", Collections.singletonList("locked"), mAsked);
    }

    @Test public void aHeldWorkspaceIsRenamedAndClosedWhole() {
        mController.open();
        idle();
        mAsked.clear();

        assertTrue(rowOf("Workspace 1").performLongClick());
        AppMenuCard menu = shownMenu();
        assertEquals(java.util.Arrays.asList("Rename", "Close"), titles(menu));
        click(menu, 0);
        idle();
        assertEquals(Collections.singletonList("rename workspace 1"), mAsked);

        mAsked.clear();
        assertTrue(rowOf("Workspace 2").performLongClick());
        click(shownMenu(), 1);
        assertTrue("nothing closes before the answer", mAsked.isEmpty());
        androidx.appcompat.app.AlertDialog dialog = (androidx.appcompat.app.AlertDialog)
            org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertEquals("Close Workspace 2?",
            ((TextView) dialog.findViewById(androidx.appcompat.R.id.alertTitle)).getText().toString());
        // While the question stands, the Workspaces change places: the one it named still closes.
        mStack.moveWorkspace(2, 1);
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
        idle();
        assertEquals(Collections.singletonList("close workspace 1"), mAsked);
        assertNull("its pane went", mStack.pane(mThird));
        assertNotNull(mStack.pane(mFirst));
    }

    /** Workspaces 3 and 4 with a terminal each, and Workspace 2's one asked to close in its own time. */
    private long[] twoMoreWhileTheSecondIsClosing() {
        long[] more = {mStack.openIn(Place.workspace(3), PaneSpec.shell("/home"), false),
            mStack.openIn(Place.workspace(4), PaneSpec.shell("/home"), false)};
        mClosesLater = true;
        mController.open();
        idle();
        dragToTrash(card(mThird));
        mAsked.clear();
        return more;
    }

    @Test public void anOpenMenuKeepsItsWorkspaceWhenOneAboveItGoes() {
        long[] more = twoMoreWhileTheSecondIsClosing();
        assertTrue(rowOf("Workspace 3").performLongClick());
        AppMenuCard menu = shownMenu();
        mClosing.run();
        idle();

        click(menu, 1);

        androidx.appcompat.app.AlertDialog dialog = (androidx.appcompat.app.AlertDialog)
            org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertEquals("by the number it has now", "Close Workspace 2?",
            ((TextView) dialog.findViewById(androidx.appcompat.R.id.alertTitle)).getText().toString());
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
        idle();
        assertNull("the held one closed", mStack.pane(more[0]));
        assertNotNull("not the one that took its number", mStack.pane(more[1]));
    }

    @Test public void aTapGoesToItsWorkspaceThoughOneAboveItWentMeanwhile() {
        twoMoreWhileTheSecondIsClosing();
        View pressed = rowOf("Workspace 3");
        int[] at = new int[2];
        pressed.getLocationOnScreen(at);
        long t = SystemClock.uptimeMillis();
        pressed.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, at[0] + 5f, at[1] + 5f, 0));
        mClosing.run();
        pressed.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_UP, at[0] + 5f, at[1] + 5f, 0));
        idle();

        assertEquals("by the number it has now", Collections.singletonList("go " + Place.workspace(2)), mAsked);
    }

    @Test public void aRowUnderAFingerStaysUntilItIsLetGo() {
        twoMoreWhileTheSecondIsClosing();
        View held = rowOf("Workspace 1");
        int[] at = new int[2];
        held.getLocationOnScreen(at);
        long t = SystemClock.uptimeMillis();
        held.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, at[0] + 5f, at[1] + 5f, 0));

        mClosing.run();
        idle();
        assertSame("the finger keeps its row", held, rowOf("Workspace 1"));
        assertNotNull(rowOf("Workspace 4"));

        held.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_CANCEL, at[0] + 5f, at[1] + 5f, 0));
        idle();
        assertNotSame("let go, the rows are read again", held, rowOf("Workspace 1"));
    }

    @Test public void talkBackMovesAPlaceByAnAction() {
        mStack.setHomePages(java.util.Arrays.asList(1, 2));
        mController.open();
        idle();
        mAsked.clear();

        assertTrue(act(rowOf("Workspace 1"), "Move down"));
        assertFalse("the first has nowhere up", act(rowOf("Workspace 1"), "Move up"));
        assertTrue(act((View) text("Page 2").getParent(), "Move left"));

        assertEquals(java.util.Arrays.asList("move workspace 1 to 2", "move page 1 to 0"), mAsked);
    }

    /** Runs the TalkBack action {@code label} of {@code v}; false when it has none. */
    private boolean act(@NonNull View v, @NonNull String label) {
        for (AccessibilityNodeInfo.AccessibilityAction a : v.createAccessibilityNodeInfo().getActionList()) {
            if (!label.contentEquals(String.valueOf(a.getLabel()))) continue;
            boolean done = v.performAccessibilityAction(a.getId(), null);
            idle();
            return done;
        }
        return false;
    }

    /** The Display place is added and taken away on the test's stack. */
    private void useDisplayEdit() {
        mController.setDisplayPlaceEdit(new com.termux.app.tiling.DisplayPlaceEdit() {
            @Override public int addDisplayPlace(int number) { return mStack.addDisplayPlace(number); }
            @Override public boolean removeDisplayPlace() { return mStack.removeDisplayPlace(); }
        });
    }

    /** A header glyph carried from where it stands to screen point ({@code x}, {@code y}) and let go. */
    private void carryGlyph(@NonNull View glyph, float x, float y) {
        int[] from = new int[2];
        glyph.getLocationOnScreen(from);
        float downX = from[0] + glyph.getWidth() / 2f;
        float downY = from[1] + glyph.getHeight() / 2f;
        long t = SystemClock.uptimeMillis();
        glyph.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, downX, downY, 0));
        glyph.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, (downX + x) / 2f, (downY + y) / 2f, 0));
        assertEquals("the glyph's card lifted, with its landing line", 3,
            ((ViewGroup) mSheets.getChildAt(0)).getChildCount());
        glyph.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x, y, 0));
        glyph.dispatchTouchEvent(MotionEvent.obtain(t, t + 30, MotionEvent.ACTION_UP, x, y, 0));
        idle();
    }

    /** The views TalkBack names {@code label}. */
    @NonNull
    private List<View> described(@NonNull String label) {
        List<View> found = new ArrayList<>();
        collect(mSheets, v -> label.contentEquals(String.valueOf(v.getContentDescription())), found);
        return found;
    }

    /** Pictures of Overview Below and Beside Home for a look (build/reports/overview/). */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test public void picturesOfOverviewBelowAndBesideHome() throws java.io.IOException {
        com.termux.app.testing.ReportRenders.assumeRequested();
        mAiPage = true;
        long a = mStack.openIn(Place.workspace(1), PaneSpec.shell("/a"), false);
        long b = mStack.openIn(Place.workspace(1), PaneSpec.shell("/b"), false);
        mStack.openIn(Place.workspace(2), PaneSpec.shell("/c"), false);
        com.termux.app.tiling.Windows.Metrics room = new com.termux.app.tiling.Windows.Metrics(400f, 800f, 8f, 1f, 0f, 0f);
        List<long[]> tiles = new ArrayList<>();
        com.termux.app.tiling.Windows.State windows = null;
        for (com.termux.app.tiling.TileGroup group : mStack.workspace(1).groups()) {
            long id = group.active().id();
            tiles.add(new long[] {id});
            windows = com.termux.app.tiling.Windows.sync(tiles, windows, id == b ? com.termux.app.tiling.Windows.NONE : id, room);
        }
        mStack.setLayoutState(1, com.termux.app.tiling.Windows.encode(windows));
        // Workspace 2: one window of four panes, past what Overview draws pane by pane.
        long c = mThird;
        List<long[]> four = new ArrayList<>();
        four.add(new long[] {c});
        com.termux.app.tiling.Windows.State two = com.termux.app.tiling.Windows.sync(four, null, c, room);
        long last = c;
        for (int i = 0; i < 3; i++) {
            long more = mStack.openIn(Place.workspace(2), PaneSpec.shell("/m" + i), false);
            two = com.termux.app.tiling.Windows.split(two, last, more, i % 2 == 0, room);
            last = more;
        }
        mStack.setLayoutState(2, com.termux.app.tiling.Windows.encode(two));
        mStack.goTo(Place.workspace(1));
        java.io.File dir = new java.io.File("build/reports/overview");
        dir.mkdirs();
        for (com.termux.app.tiling.StackAxis axis : com.termux.app.tiling.StackAxis.values()) {
            mAxis = axis;
            mController.open();
            idle();
            View sheet = mSheets.getChildAt(0);
            android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(Math.max(1, sheet.getWidth()),
                Math.max(1, sheet.getHeight()), android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
            canvas.drawColor(0xFF20242C);
            sheet.draw(canvas);
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                    new java.io.File(dir, axis.name().toLowerCase(java.util.Locale.ROOT) + ".png"))) {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
            }
            mController.close();
            idle();
        }
    }

    /** Round 3: only the row's label went there; the whole row does. */
    @Test public void aTapAnywhereOnARowGoesToThePlace() {
        mController.open();
        idle();

        View row = (View) side("Workspace 2").getParent();
        assertTrue(row.performClick());
        assertEquals(Collections.singletonList("go Workspace 2"), mAsked);
        assertAtRest();
    }

    /** Round 3: Home's row was empty without Floats; it shows Home's pages, a tap going to one. */
    @Test public void homesRowShowsItsPagesAndATapGoesToOne() {
        mController.open();
        idle();

        View page = (View) text("Page 1").getParent();
        assertTrue(page.performClick());
        assertEquals(Collections.singletonList("go Home page 1"), mAsked);
    }

    @Test public void aHeldHomePageOffersTheRowsItsRuleGivesAndEachReachesTheHost() {
        mStack = TilingStack.firstStart(3, "/home");
        mController.open();
        idle();
        mAsked.clear();

        View page2 = (View) text("Page 2").getParent();
        assertTrue(page2.performLongClick());
        AppMenuCard menu = shownMenu();
        assertEquals(java.util.Arrays.asList("Set as home", "Rename", "Remove"), titles(menu));
        click(menu, 0);
        assertEquals(Collections.singletonList("set home 1"), mAsked);

        // Home itself offers no Set as home.
        assertTrue(((View) text("Page 2").getParent()).performLongClick());
        menu = shownMenu();
        assertEquals(java.util.Arrays.asList("Rename", "Remove"), titles(menu));
        click(menu, 0);
        click(heldMenu("Page 2"), 1);
        assertEquals(java.util.Arrays.asList("set home 1", "rename page 1", "remove page 1"), mAsked);
        assertTrue("Overview stays open", mController.isOpen());
    }

    @Test public void aHeldOnlyHomePageCannotBeRemoved() {
        mController.open();
        idle();

        assertTrue(((View) text("Page 1").getParent()).performLongClick());
        assertEquals(Collections.singletonList("Rename"), titles(shownMenu()));
    }

    @Test public void aPageHoldingThingsAsksBeforeItIsRemoved() {
        mStack = TilingStack.firstStart(2, "/home");
        mFullPage = 1;
        mController.open();
        idle();
        mAsked.clear();

        click(heldMenu("Page 2"), 2);
        assertTrue("nothing goes before the answer", mAsked.isEmpty());
        androidx.appcompat.app.AlertDialog dialog = (androidx.appcompat.app.AlertDialog)
            org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
        idle();
        assertEquals(Collections.singletonList("remove page 1"), mAsked);
    }

    @Test public void theRemoveAnswerTakesNothingWhenThePageAtItsPlaceChanged() {
        mStack = TilingStack.firstStart(3, "/home");
        mFullPage = 1;
        mPageNames.put(1, "Work");
        mController.open();
        idle();
        mAsked.clear();

        click(heldMenu("Work"), 2);
        androidx.appcompat.app.AlertDialog dialog = (androidx.appcompat.app.AlertDialog)
            org.robolectric.shadows.ShadowDialog.getLatestDialog();
        // While the question stands, another page takes that place.
        mPageNames.put(1, "Photos");
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
        idle();

        assertTrue("a different page now stands there: nothing goes", mAsked.isEmpty());
    }

    @Test public void aRenamedPagesCardReadsItsNameAndAnUnnamedOneReadsPageN() {
        mStack = TilingStack.firstStart(2, "/home");
        mPageNames.put(1, "Work");
        mController.open();
        idle();

        View named = (View) text("Work").getParent();
        assertTrue(named.getContentDescription().toString().startsWith("Work"));
        assertNotNull(text("Page 1"));
    }

    @Test public void thePlusAfterHomesLastPageAddsOneUnlessHomeIsLocked() {
        mStack = TilingStack.firstStart(2, "/home");
        mLocked = true;
        mController.open();
        idle();
        assertTrue(described("Add a page").get(0).performClick());
        idle();
        assertEquals(2, mStack.homePageCount());

        mLocked = false;
        assertTrue(described("Add a page").get(0).performClick());
        idle();
        assertNotNull("Overview stays up and shows it", text("Page 3"));
    }

    @Test public void aRemovedPageLeavesAndARefusedOneStays() {
        mStack = TilingStack.firstStart(3, "/home");
        mRefuseRemoval = true;
        mController.open();
        idle();
        click(heldMenu("Page 3"), 2);
        idle();
        assertNotNull(text("Page 3"));

        mRefuseRemoval = false;
        click(heldMenu("Page 3"), 2);
        idle();
        assertEquals(2, mStack.homePageCount());
        assertNull(textOrNull("Page 3"));
    }

    @Test public void theRemoveQuestionNamesThePage() {
        mStack = TilingStack.firstStart(2, "/home");
        mFullPage = 1;
        mPageNames.put(1, "Work");
        mController.open();
        idle();

        click(heldMenu("Work"), 2);
        androidx.appcompat.app.AlertDialog dialog = (androidx.appcompat.app.AlertDialog)
            org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertEquals("Remove Work?", ((TextView) dialog.findViewById(androidx.appcompat.R.id.alertTitle)).getText().toString());
    }

    @Test public void talkBackGetsTheSamePageRowsAsActions() {
        mStack = TilingStack.firstStart(2, "/home");
        mController.open();
        idle();
        mAsked.clear();

        View page = (View) text("Page 2").getParent();
        int rename = -1;
        java.util.List<String> labels = new ArrayList<>();
        for (AccessibilityNodeInfo.AccessibilityAction a : page.createAccessibilityNodeInfo().getActionList()) {
            String label = String.valueOf(a.getLabel());
            labels.add(label);
            if (label.equals("Rename")) rename = a.getId();
        }
        assertTrue(labels.containsAll(java.util.Arrays.asList("Set as home", "Rename", "Remove")));
        assertTrue(page.performAccessibilityAction(rename, null));
        assertEquals(Collections.singletonList("rename page 1"), mAsked);
    }

    private AppMenuCard heldMenu(@NonNull String pageName) {
        assertTrue(((View) text(pageName).getParent()).performLongClick());
        return shownMenu();
    }

    /** The hold menu's card showing now: the launcher's rounded menu card, never a plain popup. */
    @NonNull
    private AppMenuCard shownMenu() {
        idle();
        AppMenuCard menu = mController.menuShown();
        assertNotNull("a hold menu shows", menu);
        assertTrue("it opens below what was held, clear of the header", menu.opensBelow);
        return menu;
    }

    @NonNull
    private static java.util.List<String> titles(@NonNull AppMenuCard menu) {
        java.util.List<String> out = new ArrayList<>();
        for (com.termux.app.launcher.popup.MenuRow row : menu.rows) out.add(row.rowView.getText().toString());
        return out;
    }

    /** Round 4: with the keyboard up Home's row was scrolled out of the short room; it stands pinned. */
    @Test public void homesRowStandsOutsideTheScrollingRows() {
        mController.open();
        idle();

        View homeRow = (View) side("Home").getParent();
        View up = homeRow;
        boolean inScroll = false;
        while (up.getParent() instanceof View) {
            up = (View) up.getParent();
            if (up instanceof android.widget.ScrollView) inScroll = true;
        }
        assertFalse("Home's row never scrolls away", inScroll);
        View ws = (View) side("Workspace 2").getParent();
        boolean wsInScroll = false;
        for (View v = ws; v.getParent() instanceof View; v = (View) v.getParent()) {
            if (v.getParent() instanceof android.widget.ScrollView) wsInScroll = true;
        }
        assertTrue(wsInScroll);
    }

    /** Round 3: a saved Workspace's card says what it holds. */
    @Test public void aSavedWorkspacesCardSaysHowManyPanesItHolds() {
        mSaved.add(SavedCard.of("dev", savedOneShell()));
        mController.open();
        idle();

        assertNotNull(text("1 window"));
    }

    @Test public void draggingACardOntoAnotherRowMovesItsPaneThere() {
        mController.open();
        idle();

        drag(card(mThird), (View) side("Workspace 1").getParent(), side("Workspace 1"));

        assertEquals(Collections.singletonList("move " + mThird + " Workspace 1"), mAsked);
        assertEquals(Place.workspace(1), mStack.placeOf(mThird));
        assertTrue("Overview stays open, read again", mController.isOpen());
        assertNull("the emptied Workspace went", sideOrNull("Workspace 3"));
    }

    /** Beside Home, Workspace 1's block shares Home's pinned line and still takes a drop. */
    @Test public void besideHomeACardDroppedOnWorkspaceOneMovesThere() {
        mAxis = com.termux.app.tiling.StackAxis.BESIDE;
        mController.open();
        idle();
        View one = (View) side("Workspace 1").getParent();
        assertTrue("Workspace 1 stands on Home's shared line",
            one.getParent().getParent() instanceof android.widget.HorizontalScrollView);
        ((android.widget.HorizontalScrollView) one.getParent().getParent()).scrollTo(one.getLeft(), 0);
        idle();

        drag(card(mThird), one, side("Workspace 1"));

        assertEquals(Collections.singletonList("move " + mThird + " Workspace 1"), mAsked);
        assertEquals(Place.workspace(1), mStack.placeOf(mThird));
    }

    /** Workspace 1's two terminals made one window, split top and bottom. */
    private void splitWorkspaceOne() {
        com.termux.app.tiling.Windows.Metrics room = new com.termux.app.tiling.Windows.Metrics(400f, 800f, 8f, 1f, 0f, 0f);
        List<long[]> tiles = new ArrayList<>();
        tiles.add(new long[] {mFirst});
        com.termux.app.tiling.Windows.State windows = com.termux.app.tiling.Windows.sync(tiles, null, mFirst, room);
        windows = com.termux.app.tiling.Windows.split(windows, mFirst, mSecond, false, room);
        mStack.setLayoutState(1, com.termux.app.tiling.Windows.encode(windows));
    }

    /** The window card of Workspace 1 showing its split. */
    @NonNull
    private WindowCard windowCardOfWorkspaceOne() {
        List<View> found = new ArrayList<>();
        collect(mSheets, v -> v instanceof WindowCard && ((WindowCard) v).showsSplit(), found);
        assertEquals("one split window", 1, found.size());
        return (WindowCard) found.get(0);
    }

    /** The saved Workspaces are read a moment after Overview is up, and the cards wear their pictures anew. */
    @Test public void aWindowsSplitStaysWhenThePicturesAreReadAgain() {
        splitWorkspaceOne();
        Bitmap still = Bitmap.createBitmap(40, 80, Bitmap.Config.ARGB_8888);
        mController.setPictures(id -> still, () -> {});
        mReadsLater = true;
        mController.open();
        idle();
        mRead.run();
        List<View> splits = new ArrayList<>();
        collect(mSheets, v -> v instanceof WindowShapeView && v.isShown(), splits);
        assertEquals("the pane in front's picture is not over them all", 1, splits.size());
    }

    @Test public void aWindowsTitleBarCarriesTheWholeWindow() {
        splitWorkspaceOne();
        mController.open();
        idle();
        View bar = windowCardOfWorkspaceOne().titleBar();
        assertNotNull("a window's card has a title bar", bar);

        drag(bar, (View) side("Workspace 2").getParent(), side("Workspace 2"));

        assertEquals("the whole window, by its pane in front",
            Collections.singletonList("move window " + mSecond + " Workspace 2"), mAsked);
    }

    @Test public void aWindowIsNotCarriedToHome() {
        splitWorkspaceOne();
        mController.open();
        idle();

        drag(windowCardOfWorkspaceOne().titleBar(), (View) side("Home").getParent(), side("Home"));

        assertEquals(Collections.emptyList(), mAsked);
    }

    @Test public void aPaneOfAWindowsSplitIsCarriedOnItsOwn() {
        splitWorkspaceOne();
        mController.open();
        idle();
        WindowCard card = windowCardOfWorkspaceOne();
        int[] at = new int[2];
        card.getLocationOnScreen(at);
        // Find a point on the first pane as the card draws it.
        float x = -1f;
        float y = -1f;
        for (int dy = 0; dy < card.getHeight() && x < 0f; dy++) {
            for (int dx = 0; dx < card.getWidth(); dx++) {
                if (card.paneAt(at[0] + dx, at[1] + dy) == mFirst) {
                    x = at[0] + dx;
                    y = at[1] + dy;
                    break;
                }
            }
        }
        assertTrue("the first pane is drawn", x >= 0f);

        dragAt(card, x, y, side("Workspace 2"));

        assertEquals(Collections.singletonList("move " + mFirst + " Workspace 2"), mAsked);
    }

    @Test public void draggingACardOntoHomesRowMakesItAFloatOfTheHomePageInFront() {
        mController.open();
        idle();

        drag(card(mThird), (View) side("Home").getParent(), side("Home"));

        assertEquals(Collections.singletonList("move " + mThird + " Home page 1"), mAsked);
        assertEquals(Place.home(0), mStack.placeOf(mThird));
        assertTrue(mStack.pane(mThird).isFloat());
    }

    @Test public void draggingACardOntoAnotherCardMakesThemTabs() {
        mController.open();
        idle();

        View target = card(mFirst);
        drag(card(mThird), target, target);

        assertEquals(Collections.singletonList("tab " + mThird + " " + mFirst), mAsked);
        assertEquals(Place.workspace(1), mStack.placeOf(mThird));
    }

    @Test public void lettingGoInItsOwnRowChangesNothing() {
        mController.open();
        idle();

        View own = side("Workspace 2");
        drag(card(mThird), own, own);

        assertTrue(mAsked.isEmpty());
    }

    @Test public void talkBackMovesACardToAnotherPlaceByAnAction() {
        mController.open();
        idle();
        View card = card(mThird);
        AccessibilityNodeInfo info = card.createAccessibilityNodeInfo();
        int action = -1;
        for (AccessibilityNodeInfo.AccessibilityAction a : info.getActionList()) {
            if ("Move to New Workspace".contentEquals(String.valueOf(a.getLabel()))) action = a.getId();
        }
        assertTrue("an action per other place that takes windows", action > 0);

        assertTrue(card.performAccessibilityAction(action, null));

        assertEquals(Collections.singletonList("move " + mThird + " Workspace 3"), mAsked);
    }

    @Test public void talkBacksLongPressStartsNoDrag() {
        mController.open();
        idle();
        View card = card(mThird);
        ViewGroup screen = (ViewGroup) mSheets.getChildAt(0);
        int children = screen.getChildCount();

        assertFalse(card.isLongClickable());
        card.performAccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, null);
        idle();

        assertEquals("no copy of the card is left lifted", children, screen.getChildCount());
        assertEquals(1f, card.getAlpha(), 0f);
    }

    @Test public void aDropFindsItsRowAgainWhenAWorkspaceAboveEmptiesWhileOpen() {
        long fourth = mStack.openIn(Place.workspace(3), PaneSpec.shell("/home"), false);
        mController.open();
        idle();
        View fourthCard = cardLabelled("Terminal in Workspace 3", 0);
        View shownTwo = side("Workspace 2");

        // Workspace 1's panes exit while Overview is up: 2 and 3 are 1 and 2 now.
        mStack.close(mFirst);
        mStack.close(mSecond);
        drag(fourthCard, shownTwo, shownTwo);

        assertEquals("the window joins the Workspace that was shown as 2",
            mStack.placeOf(mThird), mStack.placeOf(fourth));
        assertEquals(Place.workspace(1), mStack.placeOf(fourth));
    }

    @Test public void aTerminalsCardIsCalledByItsShellsTitle() {
        mTitles.put(mThird, "htop");
        mController.open();
        idle();

        assertNotNull(text("htop"));
    }

    @Test public void nothingOpensBeforeTheDesktopIsThere() {
        StackOverview early = new StackOverview((Activity) mSheets.getContext());
        early.prepareOpen();
        idle();
        early.open();
        early.toggle();

        assertFalse(early.isOpen());
        assertFalse(early.onBack());
        assertAtRest();
    }

    @Test public void theHomeExitShowsTheBarBeforeTheScreenGoes() {
        mController.open();
        idle();
        assertEquals(0f, mChrome.getAlpha(), 0f);
        mController.exitStarted(300L);
        assertTrue(mController.isOpen());
        assertEquals("the page is revealed whole", 1f, mChrome.getAlpha(), 0f);
        mController.closeImmediately(com.termux.app.chrome.OverlayRegistry.CloseReason.HOME);
        assertAtRest();
    }

    // ---- helpers ---------------------------------------------------------------------------------

    private void assertAtRest() {
        assertFalse(mController.isOpen());
        assertEquals(0, mSheets.getChildCount());
        assertEquals(1f, mPages.getAlpha(), 0f);
        assertEquals(1f, mChrome.getAlpha(), 0f);
    }

    /** A still finger held on {@code card}, then a slide to the middle of {@code finger}, then letting go there. */
    private void drag(@NonNull View card, @NonNull View over, @NonNull View finger) {
        int[] from = new int[2];
        card.getLocationOnScreen(from);
        dragAt(card, from[0] + 10f, from[1] + 10f, finger);
    }

    /** A hold at screen point ({@code downX}, {@code downY}) on {@code card}, then a drag to {@code finger}'s centre. */
    private void dragAt(@NonNull View card, float downX, float downY, @NonNull View finger) {
        int[] to = new int[2];
        finger.getLocationOnScreen(to);
        float x = to[0] + Math.max(1, finger.getWidth()) / 2f;
        float y = to[1] + Math.max(1, finger.getHeight()) / 2f;
        long t = SystemClock.uptimeMillis();
        card.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, downX, downY, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals("the hold lifted a copy of the card", 2, ((ViewGroup) mSheets.getChildAt(0)).getChildCount());
        card.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, downX, downY, 0));
        card.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, x, y, 0));
        card.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, x, y, 0));
        idle();
    }

    /** A hold on {@code card}, then a drag to the trash the hold shows, letting go there. */
    private void dragToTrash(@NonNull View card) {
        int[] from = new int[2];
        card.getLocationOnScreen(from);
        float downX = from[0] + 10f;
        float downY = from[1] + 10f;
        long t = SystemClock.uptimeMillis();
        card.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, downX, downY, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(
            android.view.ViewConfiguration.getLongPressTimeout() + 50, java.util.concurrent.TimeUnit.MILLISECONDS);
        idle();
        View trash = cardLabelled("Drop here to close", 0);
        int[] to = new int[2];
        trash.getLocationOnScreen(to);
        float x = to[0] + trash.getWidth() / 2f;
        float y = to[1] + trash.getHeight() / 2f;
        card.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_MOVE, downX, downY, 0));
        card.dispatchTouchEvent(MotionEvent.obtain(t, t + 10, MotionEvent.ACTION_MOVE, x, y, 0));
        card.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, x, y, 0));
        idle();
    }

    /** The {@code index}th card spoken as {@code label}. */
    @NonNull
    private View cardLabelled(@NonNull String label, int index) {
        List<View> found = new ArrayList<>();
        collect(mSheets, v -> label.contentEquals(String.valueOf(v.getContentDescription())), found);
        assertTrue(label, found.size() > index);
        return found.get(index);
    }

    /** The card of pane {@code id}: its spoken name names its row. */
    @NonNull
    private View card(long id) {
        String label = id == mThird ? "Terminal in Workspace 2" : "Terminal in Workspace 1";
        List<View> found = new ArrayList<>();
        collect(mSheets, v -> label.contentEquals(String.valueOf(v.getContentDescription())), found);
        int index = id == mSecond ? 1 : 0;
        assertTrue("card of " + id, found.size() > index);
        return found.get(index);
    }

    @NonNull
    private static com.termux.app.tiling.SavedWorkspace savedOneShell() {
        TilingStack stack = TilingStack.empty(0);
        stack.openIn(Place.workspace(1), PaneSpec.shell("/home"), false);
        return com.termux.app.tiling.SavedWorkspace.of(stack, 1, Collections.emptyMap());
    }

    /** The Saved row's card for {@code name}: the clickable item its title stands in. */
    @NonNull
    private View savedCard(@NonNull String name) {
        View view = text(name);
        while (view != null && !view.isClickable()) view = (View) view.getParent();
        assertNotNull(view);
        return view;
    }

    @NonNull
    private AppMenuCard holdSaved(@NonNull String name) {
        assertTrue(savedCard(name).performLongClick());
        return shownMenu();
    }

    private static void click(@NonNull AppMenuCard menu, int index) {
        menu.rows.get(index).rowView.performClick();
        idle();
    }

    private TextView text(@NonNull String text) {
        TextView view = textOrNull(text);
        assertNotNull(text, view);
        return view;
    }

    /**
     * The left side of the row for {@code label}: the row is found by what it says to TalkBack
     * ("Go to …", the waiting row its own label), its side is its first child (round 5: the row
     * shows its number and glyph, not its label as text).
     */
    @NonNull
    private View side(@NonNull String label) {
        View view = sideOrNull(label);
        assertNotNull(label, view);
        return view;
    }

    @Nullable
    private View sideOrNull(@NonNull String label) {
        String go = "Go to " + label;
        List<View> found = new ArrayList<>();
        collect(mSheets, v -> v instanceof LinearLayout && v.getContentDescription() != null
            && (go.contentEquals(v.getContentDescription()) || label.contentEquals(v.getContentDescription())),
            found);
        return found.isEmpty() ? null : ((ViewGroup) found.get(0)).getChildAt(0);
    }

    @Nullable
    private TextView textOrNull(@NonNull String text) {
        List<View> found = new ArrayList<>();
        collect(mSheets, v -> v instanceof TextView && text.contentEquals(((TextView) v).getText()), found);
        return found.isEmpty() ? null : (TextView) found.get(0);
    }

    private static void collect(@NonNull View view, @NonNull java.util.function.Predicate<View> match,
                                @NonNull List<View> out) {
        if (match.test(view)) out.add(view);
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), match, out);
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static FrameLayout layer(Activity activity, FrameLayout root, int id) {
        FrameLayout layer = new FrameLayout(activity);
        layer.setId(id);
        root.addView(layer, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        return layer;
    }

    @NonNull
    private static OverviewLook look_() {
        return new OverviewLook(new ColorDrawable(0x99000000), 0xFF000000, 0xFF444444, 0xFF0000FF,
            (radiusPx, anchor) -> SHEET_GLASS);
    }

    /** The glass the look hands out: the sheet wears it once it has a size. */
    private static final ColorDrawable SHEET_GLASS = new ColorDrawable(0x55FFFFFF);
}
