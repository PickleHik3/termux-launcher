package com.termux.app.wall;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PageKind;
import com.termux.app.terminal.PaneSurfaceStyle;

/**
 * Owns Home's pages: their row (the AI page while it is on, then the Home pages; ADR 0015, ADR
 * 0043), which page is in front, and every way in and out of them. Terminals, Linux windows and
 * the Display are panes of the Workspaces, never pages here. The activity hands it the layout and
 * the answers it cannot work out for itself, and nothing else needs to know the wall exists.
 */
public final class PaneWallController implements PaneWallLayout.Listener {

    /** Saved-instance-state key for the kind of page the wall rested on ({@link WallRow#HALF_HOME}…). */
    public static final String ARG_HALF = "wall_half";
    /** Saved-instance-state key for the Home page's index. */
    public static final String ARG_INDEX = "wall_index";

    @NonNull private final PaneWallLayout mWall;
    @NonNull private WallLanding mLanding = WallLanding.NONE;
    /** The wall's needs-only reads; {@link WallFacts#NONE} until the constructor sets them. */
    @NonNull private WallFacts mFacts = WallFacts.NONE;
    @NonNull private WallKeyboardSwipe mKeyboardSwipe = WallKeyboardSwipe.NONE;
    @Nullable private WidgetPaneFrame mWidgetsPage;
    @Nullable private com.termux.app.x11.X11PaneFrame mDisplayWindow;
    /** The Assistant page, its view and its registry id while the wall holds the page. */
    @NonNull private final WallPageSlot mAssistant = new WallPageSlot();
    /** Stands the Assistant's view on the wall and takes it off, under its kind. */
    @NonNull private final WallPageSlot.Stage mAssistantStage = new WallPageSlot.Stage() {
        @Override public void show(@NonNull View view) {
            mWall.addView(view);
            mWall.setPageView(PageKind.ASSISTANT, view);
        }

        @Override public void hide(@NonNull View view) {
            mWall.setPageView(PageKind.ASSISTANT, null);
            mWall.removeView(view);
        }
    };
    /** Who has the Assistant's view over another place now; null while it stands on the wall ({@link #lendAssistant}). */
    @Nullable private Borrower mBorrower;

    /** Has the Assistant's one view for a while, as the Dock does with a chat open in it. */
    public interface Borrower {
        /** The wall wants the view back, or drops it: it is let go of before this returns. */
        void giveBack();
    }

    /**
     * Takes the Assistant's view off the wall for {@code borrower}, which gives it back with {@link #takeBackAssistant}; null while
     * there is none. The page stays the wall's: it is dressed and dropped as before, and going to it asks for the view first.
     */
    @Nullable
    public View lendAssistant(@NonNull Borrower borrower) {
        View view = mAssistant.view();
        if (view == null) return null;
        if (mBorrower == null) {
            mAssistantStage.hide(view);
            // Where the wall last had it: beside the page in front, out of sight and maybe on its way.
            view.setTranslationX(0f);
            view.setRotationY(0f);
            view.setScaleX(1f);
            view.setScaleY(1f);
            view.setLayerType(View.LAYER_TYPE_NONE, null);
            view.setVisibility(View.VISIBLE);
        }
        mBorrower = borrower;
        return view;
    }

    /** The borrower has let go of the view: it stands on the wall again, if the wall still has the page. */
    public void takeBackAssistant() {
        if (mBorrower == null) return;
        mBorrower = null;
        View view = mAssistant.view();
        if (view == null) return;
        // The wall says where it stands, and whether that is in sight, as it places its pages.
        view.setVisibility(View.INVISIBLE);
        mAssistantStage.show(view);
    }

    @androidx.annotation.VisibleForTesting
    public boolean isAssistantLent() {
        return mBorrower != null;
    }

    private void callAssistantBack() {
        if (mBorrower != null) mBorrower.giveBack();
    }

    /** The wall is about to follow a finger: with the Assistant's page beside the one in front, that shows it. */
    void beginDrag() {
        if (mBorrower != null && (isAssistant(mWall.neighbourId(-1)) || isAssistant(mWall.neighbourId(1)))) callAssistantBack();
        mWall.beginPlainDrag();
    }

    private boolean isAssistant(int pageId) {
        return mWall.kindOf(pageId) == PageKind.ASSISTANT;
    }
    /** Scratch for the {@link DressedPages} fan-out: the frames the wall holds, in a fixed order. */
    @NonNull private final Object[] mDressed = new Object[3];
    /** The page registry the host owns (ADR 0030); null until the host sets it. */
    @Nullable private com.termux.app.page.Pages mPages;
    /** Makes the Home page for a Home page id; null until the host has its Home view ready. */
    @Nullable private java.util.function.IntFunction<com.termux.app.page.Page> mHomePageFactory;
    /** The Home pages registered in {@link #mPages}, by page id. */
    @NonNull private final java.util.Map<Integer, com.termux.app.page.Page> mHomePages =
        new java.util.HashMap<>();
    /** The Linux windows' seam (spec #384, #392); NONE without them. */
    @NonNull private WallLinux mLinux = WallLinux.NONE;
    /** The view the Linux windows' first size follows; null while none is watched. */
    @Nullable private View mLinuxSizeSource;
    /** Tells the Linux windows that size when a layout changes it. */
    private final View.OnLayoutChangeListener mLinuxSizeWatcher = (v, l, t, r, b, ol, ot, or, ob) -> {
        if (r - l != or - ol || b - t != ob - ot) mLinux.setPageSize(r - l, b - t);
    };
    @Nullable private PaneSurfaceStyle mStyle;
    /** How much of the pages' outlines the last frame left showing; 1 at rest. */
    private float mOutlineAlpha = 1f;

    // ---- The cells and the binding (ADR 0015) -----------------------------------------------
    // The wall lays out one cell per page; each kind's one view is bound to one page.
    /** The page list the cells were laid out from; null where only the kinds are known. */
    @Nullable private WallPages mKnownPages;
    /** Home's answers; {@link WallHome#NONE} until its pages are here. */
    @NonNull private WallHome mHome = WallHome.NONE;

    /**
     * The facts come with the constructor: it reads them on the way up, before a setter could
     * hand them over.
     */
    public PaneWallController(@NonNull PaneWallLayout wall, @NonNull WallFacts facts) {
        mWall = wall;
        mFacts = facts;
        mWall.setListener(this);
        mWall.setReducedMotion(facts.reducedMotion());
        refreshPages();
    }

    /** The seam told where the wall commits and where it rests. */
    public void setLanding(@Nullable WallLanding landing) {
        mLanding = landing == null ? WallLanding.NONE : landing;
    }

    /** The keyboard swipe's seam. */
    public void setKeyboardSwipe(@Nullable WallKeyboardSwipe swipe) {
        mKeyboardSwipe = swipe == null ? WallKeyboardSwipe.NONE : swipe;
    }

    /**
     * The host's page registry: the Assistant page registers there while the wall holds it, and
     * every landing records the front there. Re-reads the pages so a page built before this call
     * is registered and the current cell is the recorded front.
     */
    public void setPages(@Nullable com.termux.app.page.Pages pages) {
        callAssistantBack();
        mAssistant.unregister(mPages);
        if (mPages != null) for (Integer id : mHomePages.keySet()) mPages.remove(id);
        mHomePages.clear();
        // A view built before this registry wears the old host: it goes, and the sync below
        // builds the page again on this registry's host and registers it.
        mAssistant.detach(mAssistantStage);
        mPages = pages;
        syncHomePages();
        syncAssistantPage();
        recordFront();
    }

    /**
     * The Linux windows (spec #384): told the page in front on every landing, and the size a new
     * window opens at, which is the parked terminal host's. Null takes them away.
     */
    public void setLinuxWindows(@Nullable WallLinux linux) {
        mLinux = linux == null ? WallLinux.NONE : linux;
        mLinux.applyStyle(mStyle);
        watchLinuxPageSize();
        syncLinux();
    }

    /** Follows the parked terminal host's size for the Linux windows. */
    private void watchLinuxPageSize() {
        View terminal = mLinux == WallLinux.NONE ? null : mWall.parkedHost();
        if (terminal == mLinuxSizeSource) return;
        if (mLinuxSizeSource != null) mLinuxSizeSource.removeOnLayoutChangeListener(mLinuxSizeWatcher);
        mLinuxSizeSource = terminal;
        if (terminal == null) return;
        terminal.addOnLayoutChangeListener(mLinuxSizeWatcher);
        if (terminal.getWidth() > 0) mLinux.setPageSize(terminal.getWidth(), terminal.getHeight());
    }

    private void syncLinux() {
        mLinux.setFrontPage(mWall.currentPage(), mWall.currentPageId());
    }

    /**
     * The seam that makes one Home page per Home page id; the wall controller never names the
     * launcher's classes. Registers the Home pages at once and on every later page-list change.
     */
    public void setHomePageFactory(
            @Nullable java.util.function.IntFunction<com.termux.app.page.Page> factory) {
        mHomePageFactory = factory;
        syncHomePages();
        recordFront();
    }

    /** Keeps one Home page registered per Home page id the wall holds; drops those that left. */
    private void syncHomePages() {
        java.util.function.IntFunction<com.termux.app.page.Page> factory = mHomePageFactory;
        if (mPages == null || factory == null) {
            if (mPages != null) for (Integer id : mHomePages.keySet()) mPages.remove(id);
            mHomePages.clear();
            return;
        }
        // A row laid out from the kinds alone holds one Home cell under the kind's own id.
        java.util.List<Integer> homes = new java.util.ArrayList<>();
        if (mKnownPages != null) {
            for (WallPages.Page home : mKnownPages.homePages()) homes.add(home.id);
        } else if (mFacts.useAs().rowPages().contains(PageKind.HOME)) {
            homes.add(PaneWallLayout.kindPageId(PageKind.HOME));
        }
        // The new pages go in before the old ones leave, so a switch between ids never empties
        // the declared glass for a moment.
        for (int i = 0; i < homes.size(); i++) {
            int id = homes.get(i);
            if (mHomePages.containsKey(id)) continue;
            com.termux.app.page.Page page = factory.apply(id);
            mHomePages.put(id, page);
            mPages.put(id, page);
        }
        java.util.Iterator<java.util.Map.Entry<Integer, com.termux.app.page.Page>> it =
            mHomePages.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<Integer, com.termux.app.page.Page> entry = it.next();
            boolean kept = homes.contains(entry.getKey());
            if (kept) continue;
            mPages.remove(entry.getKey());
            it.remove();
        }
    }

    /** Records the cell the wall rests on as the front, when it is not moving. */
    private void recordFront() {
        if (mPages == null || mWall.isMoving()) return;
        mPages.landed(mWall.currentPageId(), mWall.currentPage());
    }

    @NonNull
    public PaneWallLayout wall() {
        return mWall;
    }

    /**
     * The terminals' own pane host, parked behind the pages: the Workspaces stand over it and hold
     * every terminal.
     */
    public void attachTerminalPage(@NonNull View paneHost) {
        mWall.setParkedHost(paneHost);
        watchLinuxPageSize();
    }

    /**
     * Re-read the page list (ADR 0015): the wall lays out one cell per page, and keeps the page
     * it is on. Harmless and cheap when nothing changed. A page that leaves while the wall rests
     * on it hands the wall to the page on its left, which is bound and shown where it stands.
     */
    public void refreshPages() {
        mWall.setReducedMotion(mFacts.reducedMotion());
        int before = mWall.currentPageId();
        mWall.setCells(cells());
        int after = mWall.currentPageId();
        // The bindings follow the list: a bound page that went hands its view to another.
        if (after != before && mWall.boundPageId(PageKind.HOME) == after) bindHome(after);
        syncHomePages();
        syncLinux();
        syncAssistantPage();
        recordFront();
        mLanding.frontChanged();
    }

    /**
     * The cells the wall lays out: the AI page while it is on, then one per Home page of {@link
     * WallFacts#wallPages}, in order, by page id. One kind-only cell where the pages are not known,
     * and the terminal's where Home is not shown (Terminal only).
     */
    @NonNull
    private java.util.List<PaneWallLayout.Cell> cells() {
        WallPages pages = mFacts.wallPages();
        java.util.List<PaneWallLayout.Cell> out = new java.util.ArrayList<>();
        boolean homeShown = mFacts.useAs().showsHomePage();
        if (!homeShown || pages == null || pages.homePages().isEmpty()) {
            mKnownPages = null;
            PageKind kind = homeShown ? PageKind.HOME : PageKind.TERMINAL;
            out.add(new PaneWallLayout.Cell(PaneWallLayout.kindPageId(kind), kind, null));
            return out;
        }
        // The AI page left of Home 1 (ADR 0043), placed here, in the layout: the stored pages keep
        // the order the user gave them.
        if (aiPageLaidOut()) {
            WallPages.Page assistant = pages.assistant();
            out.add(new PaneWallLayout.Cell(TrmxWall.aiPageId(pages), PageKind.ASSISTANT,
                assistant == null ? null : PageNames.of(mWall.getContext(), pages, assistant)));
        }
        for (WallPages.Page page : pages.homePages())
            out.add(new PaneWallLayout.Cell(page.id, page.kind, PageNames.of(mWall.getContext(), pages, page)));
        mKnownPages = pages;
        return out;
    }

    /**
     * The frames the wall dresses and fades, in {@link #mDressed}: the Home pages' shared frame,
     * the Display's and the Assistant's view. {@link DressedPages} skips what is not built.
     */
    @NonNull
    private Object[] dressedFrames() {
        mDressed[0] = mWidgetsPage;
        mDressed[1] = mDisplayWindow;
        mDressed[2] = mAssistant.view();
        return mDressed;
    }

    /**
     * Builds the Assistant page's view while the wall holds an Assistant page and binds it, and
     * drops it once the page is gone.
     */
    private void syncAssistantPage() {
        int id = assistantCellId();
        if (id == PaneWallLayout.NO_PAGE) {
            callAssistantBack();
            mAssistant.drop(mPages, mAssistantStage);
            return;
        }
        if (!mAssistant.isBuilt()) {
            mAssistant.build(mFacts.assistantPageHost().createPage(mWall.getContext(),
                mPages == null ? com.termux.app.page.PageHost.NONE : mPages.host()), mAssistantStage);
            View view = mAssistant.view();
            if (view instanceof DressedPage) ((DressedPage) view).applyStyle(mStyle);
        }
        mWall.bind(PageKind.ASSISTANT, id);
        mAssistant.register(mPages, id);
    }

    /** The Assistant page's view while the wall holds the page; null otherwise. */
    @Nullable
    public View assistantView() {
        return mAssistant.view();
    }

    /** Whether the wall lays the AI page out now. */
    public boolean laysOutAssistant() {
        return assistantCellId() != PaneWallLayout.NO_PAGE;
    }

    /** Go to the Assistant page; false when the wall has none. */
    public boolean goToAssistantPage(boolean animate) {
        int id = assistantCellId();
        return id != PaneWallLayout.NO_PAGE && goToPage(id, animate);
    }

    /** Whether the AI page stands on the wall: it is on, and Home is shown (ADR 0043). */
    private boolean aiPageLaidOut() {
        return aiPageCouldShow() && mFacts.aiPage();
    }

    /** Whether the wall would lay the AI page out once it is on: Home is shown (ADR 0043). */
    public boolean aiPageCouldShow() {
        return mFacts.useAs().showsHomePage();
    }

    /**
     * The id of the AI page's cell ({@link TrmxWall#aiPageId}; the stored pages need not hold it),
     * or {@link PaneWallLayout#NO_PAGE} while the wall lays none out.
     */
    private int assistantCellId() {
        WallPages pages = mKnownPages;
        return pages != null && aiPageLaidOut() ? TrmxWall.aiPageId(pages) : PaneWallLayout.NO_PAGE;
    }

    /**
     * The page kind of the cell {@code steps} cells from the current one (0: the current cell),
     * in cell order; null past either end of the wall. What the chrome dresses for during a
     * slide: the arriving cell's kind, live or still (ADR 0015).
     */
    @Nullable
    public PageKind kindAt(int steps) {
        int id = steps == 0 ? mWall.currentPageId() : mWall.neighbourId(steps);
        return id == PaneWallLayout.NO_PAGE ? null : mWall.kindOf(id);
    }

    /** The cells {@link #mCellKinds} was read from. */
    @Nullable private java.util.List<PaneWallLayout.Cell> mCellKindsOf;
    @NonNull private java.util.List<PageKind> mCellKinds = java.util.Collections.emptyList();

    /**
     * The page kinds of the wall's cells, one entry per cell in cell order: what the chrome
     * travel, the ground strip and the status lens read the cells around the current one from,
     * with {@link #currentCellIndex}. Read on every frame of a slide; it allocates only when the
     * cells change.
     */
    @NonNull
    public java.util.List<PageKind> cellKinds() {
        java.util.List<PaneWallLayout.Cell> cells = mWall.cells();
        if (cells != mCellKindsOf) {
            java.util.List<PageKind> kinds = new java.util.ArrayList<>(cells.size());
            for (PaneWallLayout.Cell cell : cells) kinds.add(cell.kind);
            mCellKinds = java.util.Collections.unmodifiableList(kinds);
            mCellKindsOf = cells;
        }
        return mCellKinds;
    }

    /** {@link #slideCellKinds}' list during a far jump; reused, so a frame allocates nothing. */
    @NonNull private final java.util.ArrayList<PageKind> mSlideKinds =
        new java.util.ArrayList<>();

    /**
     * The page kinds of the cells as the slide shows them, for the chrome's travel: {@link
     * #cellKinds}, but during a far jump the cell the wall left stands beside the arriving
     * one, so every cell on that side reads as the left page's kind. Without this a jump from
     * the AI page to Home 2 over Home 1 reads Home beside Home, and the chrome never travels
     * toward the arriving place.
     */
    @NonNull
    public java.util.List<PageKind> slideCellKinds() {
        java.util.List<PageKind> kinds = cellKinds();
        int left = mWall.jumpLeftCellIndex();
        int side = mWall.jumpSide();
        if (left < 0 || side == 0) return kinds;
        int at = currentCellIndex();
        PageKind leftKind = kinds.get(left);
        mSlideKinds.clear();
        for (int i = 0; i < kinds.size(); i++) {
            boolean onLeftSide = side > 0 ? i > at : i < at;
            mSlideKinds.add(onLeftSide ? leftKind : kinds.get(i));
        }
        return mSlideKinds;
    }

    /** The index of the current page's cell in {@link #cellKinds}. */
    public int currentCellIndex() {
        return Math.max(0, mWall.indexOfCell(mWall.currentPageId()));
    }

    /**
     * Go to page {@code pageId}'s cell. The slide shows the page as it stands, live or as its
     * still (picture, else card); the landing binds its kind's view to it ({@link
     * #onWallCellSettled}), so a slide caught and rested elsewhere leaves every binding as it was
     * (ADR 0015). From one Home page to another the wall stands still and its frame turns.
     */
    private boolean goToPage(int pageId, boolean animate) {
        PageKind kind = mWall.kindOf(pageId);
        if (kind == null) return false;
        if (kind == PageKind.ASSISTANT) callAssistantBack();
        if (turnsInPlace(pageId)) {
            boolean changed = pageId != mWall.currentPageId();
            // The frame turns as a swipe turns it, the wallpaper panning with the page.
            bindHome(pageId, animate);
            mWall.follow(pageId);
            // It lands as a slide does: the front is recorded and the host's settle refreshes what
            // follows the current page.
            if (changed) onWallCellSettled(pageId, PageKind.HOME);
            return true;
        }
        return mWall.goToCell(pageId, animate);
    }

    /** Bind the view of page {@code pageId}'s kind to it: the binding a landing makes. */
    private void bindCell(int pageId) {
        PageKind kind = mWall.kindOf(pageId);
        if (kind == null) return;
        if (kind == PageKind.HOME) bindHome(pageId);
        else mWall.bind(kind, pageId);
    }

    /**
     * Bind the Home frame to Home page {@code pageId}, turned to it. The page the frame leaves
     * keeps its picture first, taken while the frame still shows it.
     */
    private void bindHome(int pageId) {
        bindHome(pageId, false);
    }

    /** @param slide the frame turns to the page with a swipe's slide rather than at once */
    private void bindHome(int pageId, boolean slide) {
        if (mWall.kindOf(pageId) != PageKind.HOME) return;
        mWall.takePicture(PageKind.HOME, pageId);
        int index = homeIndexOf(pageId);
        if (index >= 0 && mHome.index() != index) {
            mTurningHome = true;
            if (slide) mHome.turn(index);
            else mHome.show(index);
            mTurningHome = false;
        }
        mWall.bind(PageKind.HOME, pageId);
    }

    /** Whether page {@code pageId} is reached by the Home frame turning, the wall standing still. */
    private boolean turnsInPlace(int pageId) {
        return mWall.kindOf(pageId) == PageKind.HOME && mWall.currentPage() == PageKind.HOME
            && !mWall.isMoving();
    }

    /** The global Home-page index of Home page {@code pageId}; -1 when it is no Home cell. */
    private int homeIndexOf(int pageId) {
        if (pageId < 0) return -1;
        int index = 0;
        for (PaneWallLayout.Cell cell : mWall.cells()) {
            if (cell.pageId == pageId) return cell.kind == PageKind.HOME ? index : -1;
            if (cell.kind == PageKind.HOME) index++;
        }
        return -1;
    }

    /** The Home page at global Home-page index {@code index}; NO_PAGE when the pages are not known. */
    private int homeIdAt(int index) {
        if (mKnownPages == null) return PaneWallLayout.NO_PAGE;
        int at = 0;
        for (PaneWallLayout.Cell cell : mWall.cells()) {
            if (cell.kind != PageKind.HOME) continue;
            if (at++ == index) return cell.pageId;
        }
        return PaneWallLayout.NO_PAGE;
    }

    /**
     * Home page {@code id} came in front ({@link com.termux.app.launcher.home.HomePageInFront}):
     * the wall stands on its cell, before the page is drawn. Its own turns it makes itself
     * ({@link #bindHome}). Only while the frame is bound to the cell the wall rests on: a wall
     * carried to another Home cell (a home press, a far jump under way) has not bound the frame
     * yet, and the frame's old page must not pull the wall back.
     */
    public void onHomePageInFront(int id) {
        if (mTurningHome || mKnownPages == null || mWall.isMoving()) return;
        if (mWall.currentPage() != PageKind.HOME) {
            mWall.bind(PageKind.HOME, id);
        } else if (mWall.boundPageId(PageKind.HOME) == mWall.currentPageId()) {
            mWall.follow(id);
        }
    }

    /** The wall itself is turning Home's frame to the page it goes to. */
    private boolean mTurningHome;

    /**
     * True while the wall itself moves: its slide to another page and a border drag. A finger swipe between Home pages is not covered: Home's own pager
     * ({@code WidgetPaneView}) turns it and the wall stays at rest.
     */
    public boolean isTurning() {
        return mWall.isMoving();
    }

    /**
     * Go to global Home page {@code index}: its cell, the frame bound to it on the way; where the
     * pages are not known, the Home page turned to it.
     */
    private boolean goToHomePage(int index, boolean animate) {
        return goToHomePage(index, animate, false);
    }

    /**
     * @param bindFirst bind the Home frame to the page before the slide, so it slides in live
     *                  rather than as a still or an empty frame: the home press's own arrival.
     *                  The pages the frame leaves keep their picture (bindHome takes it).
     */
    private boolean goToHomePage(int index, boolean animate, boolean bindFirst) {
        int id = homeIdAt(index);
        if (id != PaneWallLayout.NO_PAGE) {
            return bindFirst ? goToHomeBound(id, animate) : goToPage(id, animate);
        }
        mHome.show(index);
        return goTo(PageKind.HOME, animate);
    }

    /**
     * Go to global Home page {@code index} (clamped to the pages there are), the frame bound to
     * it before any slide: how the activity shows a Home page of its choosing (a float's page,
     * a position at once), so the wall, not the frame, decides which Home page shows.
     */
    public boolean goToHomePageAt(int index, boolean animate) {
        int count = Math.max(1, mHome.count());
        return goToHomePage(Math.max(0, Math.min(count - 1, index)), animate, true);
    }

    /** The index of the Home page shown, or waiting behind what is in front. */
    public int homePageShown() {
        return Math.max(0, Math.min(homePageCount() - 1, mHome.index()));
    }

    public int homePageCount() {
        return Math.max(1, mHome.count());
    }

    /** The page the wall is on and the one Home's frame shows: what it gives puts both back, at once ({@code app/sight}). */
    @NonNull
    public Runnable stand() {
        int page = mWall.currentPageId(), home = homePageShown();
        return () -> {
            if (mWall.kindOf(page) != PageKind.HOME) {
                int id = homeIdAt(home);
                if (id != PaneWallLayout.NO_PAGE) bindHome(id);
                else mHome.show(home);
            }
            goToPage(page, false);
        };
    }

    /**
     * Go to the first Home page; false when the wall already rests on it or holds no Home page.
     * The Back chain's tail (ADR 0030 section 3).
     */
    public boolean goToHomePageOne(boolean animate) {
        if (!mFacts.useAs().showsHomePage()) return false;
        int index = homeIndexOf(mWall.currentPageId());
        if (index < 0 && mWall.currentPage() == PageKind.HOME) index = mHome.index();
        if (PaneWallPolicy.restsOnHomePageOne(mWall.currentPage(), mWall.isMoving(), index)) return false;
        return goToHomePage(0, animate, true);
    }

    /**
     * Go to Home page {@code id} with the Home frame bound to it before the slide, so it slides
     * in live rather than as its still: the home press's and the Home key's arrival. The page
     * the frame leaves keeps its picture ({@link #bindHome} takes it).
     */
    private boolean goToHomeBound(int id, boolean animate) {
        // From a Home page goToPage turns to it, the frame's own slide.
        if (mWall.currentPageId() != id && !(animate && turnsInPlace(id))) {
            bindHome(id);
        }
        return goToPage(id, animate);
    }

    /**
     * The seam out of Home for the widget grid: whether a swipe off Home's first or last page has
     * somewhere to go on that side, and the wall's plain drag to carry it there.
     */
    @NonNull
    public com.termux.app.launcher.widget.WidgetPaneView.Seam homeSeam() {
        return new com.termux.app.launcher.widget.WidgetPaneView.Seam() {
            @Override public boolean canLeaveForward() {
                return mWall.currentPage() == PageKind.HOME && !mWall.isMoving()
                    && mWall.areGesturesEnabled()
                    && (mWall.neighbourId(1) != PaneWallLayout.NO_PAGE
                        || mFacts.canPassPastEnd(PageKind.HOME, 1));
            }
            // Backward from Home 1 is the AI page.
            @Override public boolean canLeaveBackward() {
                return mWall.currentPage() == PageKind.HOME && !mWall.isMoving()
                    && mWall.areGesturesEnabled()
                    && mWall.neighbourId(-1) != PaneWallLayout.NO_PAGE;
            }
            @Override public void begin() {
                beginDrag();
            }
            @Override public void drag(float dxPx) { mWall.dragTo(dxPx); }
            @Override public void end(float velocityPxPerSec) { mWall.endDrag(velocityPxPerSec); }
            @Override public void cancel() { mWall.cancelDrag(); }
        };
    }

    /** Home's pages under a drag from the Dock or its top row; {@code home} is the page grid, once there is one. */
    @NonNull
    public PagesDrag homePagesDrag(
            @NonNull java.util.function.Supplier<com.termux.app.launcher.widget.WidgetPaneController> home) {
        return new HomePagesDrag(this, mWall, home);
    }

    /** Home's last page stands in front, at once: Home is about to come in from the Workspaces beside it. */
    void showLastHomePage() {
        goToHomePageAt(Math.max(1, mHome.count()) - 1, false);
    }

    /** The seam out to Home; null for none. */
    public void setHome(@Nullable WallHome home) {
        mHome = home == null ? WallHome.NONE : home;
    }

    /** Build the wall's Widgets page: the app-widget grid, dressed as a pane. */
    @Nullable
    public WidgetPaneFrame attachWidgetsPage(@NonNull LayoutInflater inflater) {
        if (mWidgetsPage != null) return mWidgetsPage;
        WidgetPaneFrame frame = (WidgetPaneFrame) inflater.inflate(
            com.termux.R.layout.view_widget_pane, mWall, false);
        mWall.addView(frame, 0);
        mWidgetsPage = frame;
        mWall.setPageView(PageKind.HOME, frame);
        applyStyle(mStyle);
        return frame;
    }

    @Nullable
    public WidgetPaneFrame widgetsPage() {
        return mWidgetsPage;
    }

    /** True once the widget grid has been moved onto the wall. */
    public boolean hasWidgetsPage() {
        return mWidgetsPage != null;
    }

    /**
     * Build the display's frame, parked out of sight until a Workspace's Display pane takes it
     * ({@link #lendDisplayWindow}). Inflated here rather than in the layout file so an install that
     * never runs a display never builds its surface.
     */
    @Nullable
    public com.termux.app.x11.X11PaneFrame attachDisplayWindow(@NonNull LayoutInflater inflater) {
        if (mDisplayWindow != null) return mDisplayWindow;
        return attachDisplayWindow((com.termux.app.x11.X11PaneFrame) inflater.inflate(
            com.termux.R.layout.view_x11_pane, mWall, false));
    }

    /** {@code frame} built, parked here. Separate for the tests. */
    @androidx.annotation.VisibleForTesting
    @NonNull
    com.termux.app.x11.X11PaneFrame attachDisplayWindow(@NonNull com.termux.app.x11.X11PaneFrame frame) {
        if (mDisplayWindow != null) return mDisplayWindow;
        frame.setVisibility(View.GONE);
        mWall.addView(frame);
        mDisplayWindow = frame;
        applyStyle(mStyle);
        return frame;
    }

    @Nullable
    public com.termux.app.x11.X11PaneFrame displayWindow() {
        return mDisplayWindow;
    }

    /**
     * Drop the display's frame, wherever it stands: the X view's native context goes with it when
     * the view leaves the window.
     */
    public void detachDisplayWindow() {
        com.termux.app.x11.X11PaneFrame frame = mDisplayWindow;
        if (frame == null) return;
        mDisplayWindow = null;
        if (frame.getParent() instanceof ViewGroup) ((ViewGroup) frame.getParent()).removeView(frame);
    }

    /**
     * The display's frame for a Workspace's Display pane to hold (#419): it leaves the wall and
     * stays this controller's to dress and tear down. Null when no frame is built.
     */
    @Nullable
    public com.termux.app.x11.X11PaneFrame lendDisplayWindow() {
        com.termux.app.x11.X11PaneFrame frame = mDisplayWindow;
        if (frame == null) return null;
        if (frame.getParent() == mWall) mWall.removeView(frame);
        frame.setVisibility(View.VISIBLE);
        frame.joinWindow();
        return frame;
    }

    /**
     * The wall's ground colour moved and nothing else did. Only the display's corner mask reads
     * it, so the pages keep their dress.
     */
    public void applyWallGround(@Nullable PaneSurfaceStyle style) {
        mStyle = style;
        if (mDisplayWindow != null) mDisplayWindow.applyStyle(style);
    }

    /**
     * Dress every page and the display's frame from the surface style. Terminals dress themselves
     * through {@code TerminalPaneController}; this runs on the same triggers: a wallpaper change, a
     * blur change, an editor slider tick.
     */
    public void applyStyle(@Nullable PaneSurfaceStyle style) {
        mStyle = style;
        // The grabber wears the rims' accent; a re-dress is where a scheme change arrives.
        mWall.refreshGrabberColor();
        DressedPages.applyStyle(dressedFrames(), style);
        mLinux.applyStyle(style);
    }

    /** The Assistant's page wears another effect: it alone is dressed again. */
    public void redressAssistant() {
        View view = mAssistant.view();
        if (view instanceof DressedPage) ((DressedPage) view).applyStyle(mStyle);
    }

    /** The kind of the page the wall is on. */
    @NonNull
    public PageKind currentPage() {
        return mWall.currentPage();
    }

    // ---- The row's live position, for the wallpaper's pan ----------------------------------

    /** How many stops the wallpaper's row spans: the AI page while it is on, then Home's pages. */
    public int rowCount() {
        return TrmxWall.rowCount(mHome.count(), aiPageLaidOut());
    }

    /**
     * Where the wall stands on the wallpaper's row right now, in stops: the current cell's stop,
     * shifted by Home's own swipe, and blended toward the page it slides beside.
     * Read on every frame the wallpaper pans; it must not allocate.
     */
    public float rowPosition() {
        float at = rowStopOfCell(mWall.currentPageId());
        int width = mWall.getWidth();
        if (width > 0 && mWall.currentPage() == PageKind.HOME)
            at = WallParallax.innerPosition(at, mHome.shiftFraction());
        float offsetPx = mWall.offsetPx();
        if (offsetPx == 0f || width <= 0) return at;
        int neighbour = mWall.slideNeighbourId();
        // Past the row's end nothing comes in, and the picture holds.
        float neighbourAt = neighbour == PaneWallLayout.NO_PAGE ? at : rowStopOfCell(neighbour);
        return WallParallax.slidePosition(at, neighbourAt, offsetPx, width);
    }

    /**
     * The stop the Home page at {@code homeIndex} rests on in the wallpaper's row: where the
     * wallpaper stands under it at its rest ({@link WallMap#acrossPx}).
     */
    public int homeRowStop(int homeIndex) {
        return TrmxWall.rowIndex(PageKind.HOME, homeIndex, mHome.count(), aiPageLaidOut());
    }

    /** Where page {@code pageId}'s cell stands on the wallpaper's row. */
    private int rowStopOfCell(int pageId) {
        PageKind kind = mWall.kindOf(pageId);
        if (kind == null || kind == PageKind.TERMINAL) return 0;
        // A kind-only Home cell holds every Home page: the frame says which.
        int home = kind != PageKind.HOME ? 0 : pageId >= 0 ? homeIndexOf(pageId) : mHome.index();
        return TrmxWall.rowIndex(kind, home, mHome.count(), aiPageLaidOut());
    }

    /**
     * Go to a page by name ({@code wall.go}, the extra keys): {@code left}/{@code right} the
     * neighbouring page; {@code home} and {@code widgets} alike the page the home press lands on.
     * The target arrives as it stands, live or as its still, and its view is bound when the wall
     * lands; a far one arrives one width from a stand-off. False when the wall has no such page.
     */
    public boolean goTo(@Nullable String name) {
        if (name == null) return false;
        switch (name.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "left": return goToPage(mWall.neighbourId(-1), true);
            case "right": return goToPage(mWall.neighbourId(1), true);
            case "home":
            case "widgets":
                return mFacts.useAs().showsHomePage()
                    && goToHomePageAt(homeKind() == PageKind.HOME ? mHome.pressPage() : 0, true);
            default: return false;
        }
    }

    /**
     * Go to a page of kind {@code page}: the current cell when it is of that kind, else the page
     * its view is bound to.
     */
    public boolean goTo(@NonNull PageKind page, boolean animate) {
        if (page == PageKind.ASSISTANT) callAssistantBack();
        return mWall.goTo(page, animate);
    }

    /**
     * The Android home press: the page set as home, wherever the wall is. A far one slides one
     * width from a stand-off and the pages between are never shown or started.
     */
    public void goHome(boolean animate) {
        PageKind home = homeKind();
        if (home == PageKind.ASSISTANT && goToAssistantPage(animate)) return;
        // With the Terminal as home the press belongs to the Workspaces: Home's pages stay put.
        if (home == PageKind.TERMINAL || !mFacts.useAs().showsHomePage()) return;
        goToHomePageAt(mHome.pressPage(), animate);
    }

    /**
     * Whether {@link #goHome} now turns the wall to a Home page from a page of another kind: the
     * press whose landing is held behind a frame with no pages
     * ({@link com.termux.app.chrome.HomeLandingGate}).
     */
    public boolean goHomeTurnsToHomePage() {
        PageKind home = homeKind();
        return mFacts.useAs().showsHomePage() && home != PageKind.ASSISTANT
            && home != PageKind.TERMINAL && mWall.currentPage() != PageKind.HOME;
    }

    /** The kind of the stored page set as home; null where none is known. */
    @Nullable
    private PageKind homeKind() {
        WallPages pages = mFacts.wallPages();
        WallPages.Page home = pages == null ? null : pages.home();
        return home == null ? null : home.kind;
    }

    /**
     * Land where Start in says on a cold start, without a slide: the page the home press lands on.
     * Starting in a Workspace leaves the wall where it is.
     */
    public void landOnColdStart(@Nullable String startIn) {
        if (WallRow.coldStart(mFacts.useAs().startIn(startIn)) == PageKind.HOME) goHome(false);
    }

    /** Hold the wall still while another surface owns the gesture. */
    public void setGesturesEnabled(boolean enabled) {
        mWall.setGesturesEnabled(enabled);
    }

    // ---- Saved state -----------------------------------------------------------------------

    /**
     * Activity recreation (rotation, theme) keeps the page in front. Process death does not: a
     * cold start follows Start in ({@link #landOnColdStart}).
     */
    public void onSaveInstanceState(@NonNull Bundle state) {
        PageKind page = mWall.currentPage();
        state.putString(ARG_HALF, WallRow.halfOf(page));
        state.putInt(ARG_INDEX, page == PageKind.HOME ? mHome.index() : 0);
    }

    /**
     * Back to the saved page. One this version does not know comes back to Home page 1; a state
     * with none at all changes nothing.
     *
     * @return whether the state named a page, so the caller does not land a cold start too
     */
    public boolean restoreInstanceState(@Nullable Bundle state) {
        if (state == null || !state.containsKey(ARG_HALF)) return false;
        String half = state.getString(ARG_HALF);
        // Terminal only: the Workspaces come back by themselves.
        if (WallRow.HALF_TERMINAL.equals(half)) return true;
        if (WallRow.HALF_ASSISTANT.equals(half) && goToAssistantPage(false)) return true;
        int index = WallRow.HALF_HOME.equals(half) ? state.getInt(ARG_INDEX, 0) : 0;
        goToHomePage(Math.max(0, Math.min(index, mHome.count() - 1)), false);
        return true;
    }

    // ---- PaneWallLayout.Listener -----------------------------------------------------------

    @Override
    public void onWallCellChanged(int pageId, @NonNull PageKind page) {
        if (mPages != null) mPages.recordCommit(pageId, page);
        mLanding.frontChanged();
        mLanding.committed(page);
        if (mPages != null) mPages.committed(pageId, page);
    }

    /**
     * The wall came to rest on page {@code pageId}'s cell: the landing binds that page's kind's
     * view to it, and the still there gives way (ADR 0015). The chrome is not touched here: it
     * took the page kind's dress when the slide committed.
     */
    @Override
    public void onWallCellSettled(int pageId, @NonNull PageKind page) {
        bindCell(pageId);
        // Recorded before the host's settle, which applies the typing claim and reads the front.
        if (mPages != null) mPages.landed(pageId, page);
        mLanding.frontChanged();
        mLanding.landed(page);
        syncLinux();
    }

    @Override
    public boolean onWallPastEnd(@NonNull PageKind page, int steps) {
        return mFacts.passPastEnd(page, steps);
    }

    @Nullable
    @Override
    public com.termux.app.touch.ScreenDrag dragElsewhere(@NonNull PageKind page) {
        return page == PageKind.ASSISTANT ? mFacts.assistantDrag() : null;
    }

    @Override
    public boolean isBorderPagingEnabled(@NonNull PageKind page) {
        // A Home page has no border; it pages by a plain swipe anywhere.
        return page == PageKind.ASSISTANT;
    }

    /** The AI page's chat pages the row by a sideways swipe, as a Home page's grid does. */
    @Override
    public boolean isBodySwipePaging(@NonNull PageKind page, float rawX, float rawY) {
        View assistant = mAssistant.view();
        return page == PageKind.ASSISTANT && assistant instanceof DressedPage
            && ((DressedPage) assistant).bodySwipePagesWall(rawX, rawY);
    }

    @Override
    public void onWallOffsetChanged(float offsetPx) {
        if (mPages != null) {
            int width = mWall.getWidth();
            mPages.travelled(width > 0 ? Math.abs(offsetPx) / width : 0f);
        }
        reaimPages();
        syncOutlineAlpha(offsetPx);
        mLanding.moved(offsetPx);
    }

    /**
     * The pages' outlines fade out over the first stretch of a slide and back in over the last,
     * so one edge shows while two pages share the screen. Written only when the number moves,
     * which is a few frames at either end; a page pressed into a line's outer edge keeps its
     * outline, since it is alone on screen.
     */
    private void syncOutlineAlpha(float offsetPx) {
        float alpha = PaneWallPolicy.blendsPlaces(mWall.pages(), mWall.currentPage(), offsetPx)
            ? PaneWallPolicy.outlineAlpha(offsetPx, mWall.getWidth()) : 1f;
        if (alpha == mOutlineAlpha) return;
        mOutlineAlpha = alpha;
        DressedPages.setOutlineTravelAlpha(dressedFrames(), alpha);
    }

    @Override
    public boolean isBorderKeyboardSwipeEnabled() {
        return mKeyboardSwipe.isEnabled();
    }

    @Override
    public void onBorderKeyboardSwipe(boolean open) {
        mKeyboardSwipe.onSwipe(open);
    }

    @Override
    public int onKeyboardRevealBegin(boolean opening) {
        return mKeyboardSwipe.onRevealBegin(opening);
    }

    @Override
    public void onKeyboardRevealProgress(float reveal) {
        mKeyboardSwipe.onRevealProgress(reveal);
    }

    @Override
    public void onKeyboardRevealEnd(boolean open) {
        mKeyboardSwipe.onRevealEnd(open);
    }

    @Override
    public void onPagePoseChanged() {
        reaimPages();
    }

    /**
     * The pages' glass is aimed at the wallpaper in screen space, past the transforms the wall
     * puts on its pages — the slide, the sink, the plank's tilt — and a transform never redraws
     * a child: each page re-aims its slab for this frame. Only on the frames the wall moves.
     */
    private void reaimPages() {
        if (mWidgetsPage != null) mWidgetsPage.onWallMoved();
    }

    @Override
    public boolean isPlankTiltEnabled(@NonNull PageKind page) {
        return mFacts.isPlankTiltEnabled();
    }
}
