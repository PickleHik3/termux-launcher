package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.launcher.icon.AppDeckArt;
import com.termux.app.launcher.icon.AppDeckBead;
import com.termux.app.launcher.icon.AppDeckGeometry;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.notifications.NotificationDots;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Dock's Frequent apps in one {@link ControlBarView}: the ranked apps of each layout, as many of
 * them as fit on one page, drawn like the Apps item. They stand as an item of their own, or as the last
 * page of the Apps item ({@link #placePage}), in its plane. The view places them, asks where a finger
 * landed and draws them; which apps are ranked is the host's ({@link FrequentApps}).
 *
 * <p>An app keeps its place while it is among those shown ({@link FrequentApps#arrange}), for each
 * layout and for each number of icons that fits, so a rail or a keyboard that leaves less room does
 * not shuffle them. Only the apps shown hold icons and art.
 */
final class FrequentDeck {

    /** Makes the tile of one app: its own icon instance, label and package. */
    interface Tiles {
        @NonNull ControlBarView.PinnedApp tile(@NonNull LauncherAppEntry entry);
    }

    /** {@link #mStood}'s place for the order a layout last stood in, whatever fitted. */
    private static final int LATEST = -1;

    @NonNull final AppDeckLayout.Geometry geometry = new AppDeckLayout.Geometry();
    /** The apps' cells, for touch and TalkBack: on the deck, or down a rail. */
    @NonNull final List<RectF> cells = new ArrayList<>();

    @NonNull private final Context mContext;
    @NonNull private final BarDrawKit mKit;
    @NonNull private final DeckDrawer mDrawer;
    @NonNull private final DeckArtFeed mFeed;
    @Nullable private Tiles mTiles;
    /** The ranked apps of each layout that holds the item. */
    @NonNull private Map<DockLayoutKind, List<LauncherAppEntry>> mRanked = Collections.emptyMap();
    @NonNull private DockLayoutKind mKind = DockLayoutKind.HOME;
    @NonNull private DockLayoutKind mPlacedKind = DockLayoutKind.HOME;
    @NonNull private List<ControlBarView.PinnedApp> mShown = Collections.emptyList();
    /** The keys as they last stood: a layout's by how many fit, and its latest under {@link #LATEST}. */
    @NonNull private final Map<DockLayoutKind, Map<Integer, List<String>>> mStood = new EnumMap<>(DockLayoutKind.class);
    private boolean mDeck;
    private boolean mRail;
    /** The page of the Apps item it stands as, or -1 as an item of its own. */
    private int mPage = -1;
    /** Whether that page is the one in front: only then has it cells. */
    private boolean mFront;
    /** It has a place on the bar but no app to show there yet. */
    private boolean mAwaits;
    /** The app carried off the item, its place empty; -1 for none. */
    private int mCarried = -1;
    @NonNull private float[] mStill = new float[0];
    @NonNull private Set<String> mDots = Collections.emptySet();
    private boolean mReflections = true;

    @NonNull private final DeckDrawer.Source mSource = new DeckDrawer.Source() {
        @Override public int appCount() {
            return mShown.size();
        }

        @NonNull @Override public ControlBarView.PinnedApp app(int index) {
            return mShown.get(index);
        }

        @Nullable @Override public AppDeckArt art(int index) {
            return mFeed.art(index);
        }

        @Nullable @Override public android.graphics.Bitmap shadow() {
            return mFeed.shadow();
        }

        @Nullable @Override public AppDeckBead bead() {
            return mFeed.bead();
        }

        @Override public boolean dot(int index) {
            return NotificationDots.shows(true, mShown.get(index).packageName, mDots);
        }

        @Override public boolean reflections() {
            return mReflections;
        }
    };

    FrequentDeck(@NonNull Context context, @NonNull BarDrawKit kit, @NonNull Runnable redraw) {
        mContext = context;
        mKit = kit;
        mDrawer = new DeckDrawer(kit);
        mFeed = new DeckArtFeed(context, kit.density, () -> {
            mDrawer.invalidateContent();
            redraw.run();
        });
    }

    void setTiles(@NonNull Tiles tiles) {
        mTiles = tiles;
    }

    /**
     * The ranked apps of every layout that holds the item; a layout without it has none, and with
     * no layout left the icons and their art go. {@code fresh}: an icon pack or an override may have
     * changed what an app looks like, so its tile is made again. Whether anything changed, when the
     * view places the item again.
     */
    boolean setRanked(@NonNull Map<DockLayoutKind, List<LauncherAppEntry>> ranked, boolean fresh) {
        if (!fresh && ranked.equals(mRanked)) return false;
        mRanked = ranked;
        mStood.keySet().retainAll(ranked.keySet());
        if (fresh || ranked.isEmpty()) {
            mShown = Collections.emptyList();
            mCarried = -1;
            mDrawer.setCarry(null, 0, -1);
        }
        if (ranked.isEmpty()) mFeed.release();
        return true;
    }

    /** The layout the bar draws, whose apps the next placing shows; whether it is another one. */
    boolean setKind(@NonNull DockLayoutKind kind) {
        boolean other = kind != mKind;
        mKind = kind;
        return other;
    }

    /** Whether the item stands with another layout's apps than the one the bar draws now. */
    boolean stale() {
        return placed() && mPlacedKind != mKind;
    }

    /** Taken off the bar until it is placed again; the icons stay for the next placing. */
    void clear() {
        mDeck = false;
        mRail = false;
        mAwaits = false;
        mPage = -1;
        cells.clear();
    }

    /** Whether it has a place on the bar, on the grid or down a rail, with or without apps to show there. */
    boolean placed() {
        return mDeck || mRail || mAwaits;
    }

    /** The bar has a page for it, which shows only once there is an app to show. */
    void await() {
        mAwaits = true;
        mPlacedKind = mKind;
    }

    /** Whether the layout the bar draws has an app to show. */
    boolean ranked() {
        List<LauncherAppEntry> ranked = mRanked.get(mKind);
        return ranked != null && !ranked.isEmpty();
    }

    /** Whether it stands as the last page of the Apps item. */
    boolean asPage() {
        return mPage >= 0;
    }

    /** Whether the item stands as a deck, on the grid. */
    boolean onDeck() {
        return mDeck;
    }

    /** Whether it is placed with no app to show. */
    boolean empty() {
        return mShown.isEmpty();
    }

    @NonNull
    List<ControlBarView.PinnedApp> shown() {
        return mShown;
    }

    /**
     * Stands the item from {@code from} to {@code to}, wearing the size, the spacing and the look of
     * {@code apps} (the Apps item). Its icons follow with {@link #fill}, once the bar is placed.
     */
    void place(@NonNull AppDeckLayout.Geometry apps, float from, float to, float top, float bottom, float tool,
               float gap, int lines) {
        place(apps, from, to, top, bottom, tool, gap, lines, 0, -1);
    }

    /**
     * Stands it as the last page of {@code apps}, the Apps item as placed there, with {@code wanted} apps in
     * a row as the pins have (0: as many as fit).
     */
    void placePage(@NonNull AppDeckLayout.Geometry apps, float from, float to, float top, float bottom, float tool,
                   float gap, int lines, int wanted) {
        place(apps, from, to, top, bottom, tool, gap, lines, wanted, apps.pages - 1);
    }

    private void place(@NonNull AppDeckLayout.Geometry apps, float from, float to, float top, float bottom,
                       float tool, float gap, int lines, int wanted, int page) {
        mPage = page;
        mWanted = wanted;
        geometry.iconScale = apps.iconScale;
        geometry.gapDp = apps.gapDp;
        geometry.oneLine = apps.oneLine;
        geometry.container = apps.container;
        geometry.reflection = apps.reflection;
        // It shows as many as fit, so its icons are sized for a full page.
        geometry.fullPage = true;
        mPlaced[0] = from;
        mPlaced[1] = to;
        mPlaced[2] = top;
        mPlaced[3] = bottom;
        mPlaced[4] = tool;
        mPlaced[5] = gap;
        mLines = lines;
        placeHolding(1);
        mDeck = true;
    }

    /** The span, the band, the tool and the gap the deck was last placed with. */
    @NonNull private final float[] mPlaced = new float[6];
    private int mLines;
    private int mWanted;

    /** Shows as many apps as fit at Icon size {@code scale}: the pinned apps' as drawn, beside them. */
    void fill(float scale) {
        geometry.iconScale = scale;
        // How many fit does not follow from how many there are: the first placing only counts.
        placeHolding(1);
        show(geometry.perPage);
        placeHolding(mShown.size());
    }

    private void placeHolding(int apps) {
        geometry.place(mPlaced[0], mPlaced[1], mPlaced[2], mPlaced[3], mPlaced[4], mPlaced[5], 0, 0, apps,
            mKit.density, mWanted, mLines);
    }

    /** While {@code held}, placing the deck again renders no icon anew ({@link DeckArtFeed#holdDensity}). */
    void holdArt(boolean held) {
        mFeed.holdDensity(held);
    }

    /** The corner the bar's pieces wear is known: the deck takes it, and its cells are read. */
    void settle(float cardCornerPx, float airPx) {
        followCorner(cardCornerPx, airPx);
        mFeed.setDensity(geometry.iconDensity(mKit.density));
        placeCells();
    }

    private void placeCells() {
        cells.clear();
        if (mPage < 0 || mFront) AppDeckLayout.cellsOf(geometry, 0, mKit.density, cells);
    }

    /** Whether the Apps item's page it stands as is the one in front. */
    void setFront(boolean front) {
        mFront = front;
        if (mDeck && mPage >= 0) placeCells();
    }

    /** How far its page is from the front with the Apps item's pages at {@code pagePos}: 0 when it stands there. */
    private float away(float pagePos) {
        return mPage < 0 ? 0f : pagePos - mPage;
    }

    /** The deck's corner, concentric with the card's; whether it moved. */
    boolean followCorner(float cardCornerPx, float airPx) {
        float was = geometry.radiusPx;
        geometry.followCorner(cardCornerPx, airPx, mKit.density);
        mDrawer.setGeometry(geometry);
        return was != geometry.radiusPx;
    }

    /** Places the item down a rail, one icon a cell {@code tool} square, as many as fit whole. */
    void placeDown(float centre, float tool, float gap, float from, float to) {
        int room = tool + gap > 0f ? (int) Math.floor((to - from + gap + 0.5f) / (tool + gap)) : 0;
        show(Math.max(0, room));
        mRail = true;
        float at = from;
        for (int i = 0; i < mShown.size(); i++) {
            cells.add(new RectF(centre - tool / 2f, at, centre + tool / 2f, at + tool));
            at += tool + gap;
        }
    }

    /** Shows the first {@code room} ranked apps in the places they last stood in. */
    private void show(int room) {
        List<LauncherAppEntry> ranked = mRanked.get(mKind);
        if (ranked == null) ranked = Collections.emptyList();
        Map<Integer, List<String>> stood = mStood.get(mKind);
        if (stood == null) mStood.put(mKind, stood = new HashMap<>());
        List<String> before = stood.get(room);
        if (before == null) before = stood.get(LATEST);
        List<LauncherAppEntry> now = FrequentApps.arrange(before == null ? Collections.emptyList() : before,
            ranked, FrequentDeck::keyOf, room);
        List<String> keys = new ArrayList<>(now.size());
        for (LauncherAppEntry entry : now) keys.add(keyOf(entry));
        // Nothing to show is mostly the catalogue being read again: the places wait for it.
        if (!keys.isEmpty()) {
            stood.put(room, keys);
            stood.put(LATEST, keys);
        }
        mPlacedKind = mKind;
        if (showsNow(now)) return;
        Map<String, ControlBarView.PinnedApp> had = new HashMap<>();
        for (ControlBarView.PinnedApp app : mShown) had.put(app.key(), app);
        List<ControlBarView.PinnedApp> shown = new ArrayList<>(now.size());
        for (LauncherAppEntry entry : now) {
            ControlBarView.PinnedApp kept = had.get(keyOf(entry));
            shown.add(kept != null && kept.entry == entry ? kept : mTiles != null ? mTiles.tile(entry)
                : new ControlBarView.PinnedApp(null, entry.label == null ? "" : entry.label,
                    entry.appRef.packageName, entry));
        }
        boolean moved = !keys.equals(shownKeys());
        mShown = shown;
        if (moved) {
            // The same apps read again leave the one being carried its place.
            mCarried = -1;
            mDrawer.setCarry(null, 0, -1);
        }
        mFeed.setApps(shown);
        askBead();
        mDrawer.invalidateContent();
    }

    @NonNull
    private static String keyOf(@NonNull LauncherAppEntry entry) {
        return entry.appRef.stableId();
    }

    @NonNull
    private List<String> shownKeys() {
        List<String> keys = new ArrayList<>(mShown.size());
        for (ControlBarView.PinnedApp app : mShown) keys.add(app.key());
        return keys;
    }

    /** Whether the tiles are those of {@code now}; an updated app is another entry under the same key. */
    private boolean showsNow(@NonNull List<LauncherAppEntry> now) {
        if (now.size() != mShown.size()) return false;
        for (int i = 0; i < now.size(); i++) if (mShown.get(i).entry != now.get(i)) return false;
        return true;
    }

    // ---- drawing -----------------------------------------------------------------------------------

    void setReflections(boolean reflections) {
        if (reflections == mReflections) return;
        mReflections = reflections;
        mDrawer.invalidateContent();
    }

    /** The packages that show a notification dot; the bead is asked for when an app here wears one. */
    void setDots(@NonNull Set<String> dots) {
        mDots = dots;
        askBead();
        mDrawer.invalidateContent();
    }

    void askBead() {
        if (mDots.isEmpty()) return;
        for (ControlBarView.PinnedApp app : mShown) {
            if (!NotificationDots.shows(true, app.packageName, mDots)) continue;
            mFeed.askBead(mKit.keptAccent());
            return;
        }
    }

    /** The ink, the accent or the art's look changed: the icons are recorded again. */
    void invalidateContent() {
        mDrawer.invalidateContent();
    }

    /**
     * The plane ({@code plane}) and the icons on the grid, app {@code pressed} (or -1) scaled by {@code pressScale}.
     * As a page of the Apps item it stands in that one's plane, as far across as {@code pagePos} has it.
     */
    void draw(@NonNull Canvas canvas, boolean plane, boolean outline, float pagePos, int pressed, float pressScale) {
        float away = away(pagePos);
        if (!mDeck || mShown.isEmpty() || Math.abs(away) >= 1f) return;
        if (plane && mPage < 0) mDrawer.drawPlanes(canvas, geometry, outline);
        mDrawer.drawContent(canvas, geometry, mSource, away, pressed, pressScale);
    }

    @NonNull private final DeckMove mMove = new DeckMove();

    /** Its room is about to change: remembers where the icons are ({@link DeckMove}). */
    void takeMove(float pagePos) {
        if (mDeck) mMove.take(geometry, away(pagePos), shownKeys(), mKit.density);
    }

    void beginMove() {
        if (mDeck) mMove.begin(shownKeys());
    }

    void moveAt(float f) {
        if (f >= 1f) mMove.end();
        else mMove.at(f);
    }

    /** As {@link #draw}, on the way {@link #moveAt} says; {@code leaving} is the bar as it stood. */
    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.Q)
    void drawMoving(@NonNull android.graphics.RecordingCanvas canvas, boolean outline, float pagePos,
                    @NonNull android.graphics.RenderNode leaving) {
        float away = away(pagePos);
        if (!mDeck || Math.abs(away) >= 1f) return;
        mDrawer.drawMoving(canvas, geometry, mSource, away, outline && mPage < 0, 0f, mMove, leaving);
    }

    /** Whether the item stands down a rail, where the tools' drawer draws its icons. */
    boolean onRail() {
        return mRail;
    }

    // ---- the finger --------------------------------------------------------------------------------

    /** Whether ({@code x}, {@code y}) is on the icons' run, the gaps between them included. */
    boolean onRun(float x, float y) {
        if (cells.isEmpty()) return false;
        RectF first = cells.get(0);
        float left = first.left, top = first.top, right = first.right, bottom = first.bottom;
        for (RectF cell : cells) {
            left = Math.min(left, cell.left);
            top = Math.min(top, cell.top);
            right = Math.max(right, cell.right);
            bottom = Math.max(bottom, cell.bottom);
        }
        return x >= left && x <= right && y >= top && y <= bottom;
    }

    /** App {@code index}, or null past the last. */
    @Nullable
    ControlBarView.PinnedApp app(int index) {
        return index >= 0 && index < mShown.size() && index < cells.size() ? mShown.get(index) : null;
    }

    /** App {@code index}'s picture for a carry: its deck art, or its plain icon while that renders. */
    @Nullable
    Drawable picture(int index) {
        AppDeckArt art = mFeed.art(index);
        if (art != null) return new BitmapDrawable(mContext.getResources(), art.icon);
        return index < mShown.size() ? mShown.get(index).icon : null;
    }

    /** The side a deck icon is drawn at, px. */
    int iconPx() {
        return AppDeckGeometry.diameterPx(geometry.iconDensity(mKit.density));
    }

    /** App {@code index} is carried: its place shows empty until {@link #endCarry}. */
    void carry(int index) {
        mCarried = index;
        if (mStill.length < 2 * mShown.size()) mStill = new float[2 * mShown.size()];
        mDrawer.setCarry(mStill, mShown.size(), index);
    }

    /** Whether an app of the item is being carried. */
    boolean carrying() {
        return mCarried >= 0;
    }

    /** The carry is over, however it ended. */
    void endCarry() {
        mCarried = -1;
        mDrawer.setCarry(null, 0, -1);
    }

    /** Whether ({@code x}, {@code y}) is still on the place the carried app left empty. */
    boolean overCarried(float x, float y) {
        return mCarried >= 0 && mCarried < cells.size() && cells.get(mCarried).contains(x, y);
    }

    /** Where the carried app's icon stands in the bar, into {@code out}: false when it left the item. */
    boolean carriedPlace(@NonNull Rect out) {
        if (mCarried < 0 || !mDeck || mCarried >= cells.size()) return false;
        RectF cell = cells.get(mCarried);
        int size = iconPx();
        int left = Math.round(cell.centerX() - size / 2f);
        int top = Math.round(cell.centerY() - size / 2f);
        out.set(left, top, left + size, top + size);
        return true;
    }
}
