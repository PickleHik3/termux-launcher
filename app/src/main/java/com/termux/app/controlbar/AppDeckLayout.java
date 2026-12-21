package com.termux.app.controlbar;

import com.termux.app.chrome.ConcentricCorner;

/**
 * Where Home's App deck and its tools pill stand in the bar's bottom row, pure, the one owner of
 * the deck's numbers (control bar refinement, "Home bar"). The deck is an inset plane holding the
 * pinned apps, their reflections and the app-page rail; the tools pill (move, search) stands beside
 * it on the deck's top and bottom edges. The tools pill's room is reserved first; the deck takes
 * the rest and holds as many whole targets as fit: 48 dp, or 44 dp when that wins one more icon,
 * never smaller. Pinned apps past a page flow onto the next app page.
 *
 * <p>{@link Geometry} is filled when the bar is placed, never per frame; the view and the drawer
 * read it.
 */
public final class AppDeckLayout {

    /** The deck's and the tools pill's corner radius, in dp. */
    public static final float RADIUS_DP = 20f;
    /** The deck's border, in dp, and its share of the ink. */
    public static final float BORDER_DP = 0.5f;
    public static final float BORDER_INK = 0.15f;
    /** The deck's tint: its share of the ink. */
    public static final float TINT_INK = 0.09f;
    /** How far the deck stands in from the bottom row's top and bottom, in dp. */
    public static final float INSET_DP = 2f;
    /** The air inside the deck before its first target and after its last, in dp. */
    public static final float PAD_DP = 4f;
    /** A pinned app's touch target, in dp, and the compact one taken when it wins one more icon. */
    public static final float TARGET_DP = 48f;
    public static final float COMPACT_TARGET_DP = 44f;
    /** The air inside the tools pill before its first glyph and after its last, in dp. */
    public static final float PILL_PAD_DP = 4f;
    /** The thin divider between the apps and the tools pill, its width and its inset from the deck's top and bottom, dp. */
    public static final float DIVIDER_DP = 1f;
    public static final float DIVIDER_INSET_DP = 7f;
    /** The divider's share of the ink, of 255. */
    public static final int DIVIDER_ALPHA = 64;
    /** The deck's bottom band, where the rail stands, in dp; the icons sit centred above it. */
    public static final float RAIL_BAND_DP = 17f;
    /** The rail's band under several rows of icons, in dp: slimmer, so two rows stand in two lines. */
    public static final float ROWS_RAIL_BAND_DP = 11f;
    /** The air one row of several keeps round its icon, in dp, and the least its icons shrink to for it. */
    public static final float ROW_AIR_DP = 3f;
    public static final float ROW_LEAST_SCALE = 0.85f;
    /** The least height of one row of several, in dp: the icon at its smallest and the row's air. */
    public static final float ROW_LEAST_DP =
        com.termux.app.launcher.icon.AppDeckGeometry.ICON_DIAMETER_DP * ROW_LEAST_SCALE + ROW_AIR_DP;
    /** One rail segment and the air between two, in dp. */
    public static final float RAIL_SEGMENT_WIDTH_DP = 18f;
    public static final float RAIL_SEGMENT_HEIGHT_DP = 3f;
    public static final float RAIL_GAP_DP = 4f;
    /** The rail's segments' share of the ink: the page in front, and the others. */
    public static final float RAIL_ACTIVE_INK = 0.95f;
    public static final float RAIL_INACTIVE_INK = 0.28f;
    /**
     * The Pinned apps item's Spacing when nothing is set: the icons spread evenly over the deck
     * (today's look). A set spacing, in dp, packs them that far apart, centred.
     */
    public static final int GAP_AUTO = -1;
    /** The smallest the Pinned apps item's Icon size goes, as a share of the deck's own icon. */
    public static final float LEAST_ICON_SCALE = 0.7f;
    /**
     * The air between the deck's inner edge and its first and last icon on a full page today: its
     * padding and half of what a 48 dp target leaves round the icon. A set spacing keeps at least
     * this much.
     */
    public static final float EDGE_DP = PAD_DP
        + (TARGET_DP - com.termux.app.launcher.icon.AppDeckGeometry.ICON_DIAMETER_DP) / 2f;
    /** A pressed icon's scale, and how long it takes to get there and back, in ms. */
    public static final float PRESS_SCALE = 0.94f;
    public static final long PRESS_IN_MS = 110L;
    public static final long PRESS_OUT_MS = 160L;
    /**
     * How long an app page takes to settle after a swipe, in ms, on
     * {@link CubicCurve#EMPHASIZED_DECELERATE} (board "Motion": the app row follows the finger and
     * settles in 250 ms, #485).
     */
    public static final long PAGE_SETTLE_MS = 250L;
    /** The share of the deck's width a swipe must travel to flip the page on letting go. */
    public static final float FLIP_FRACTION = 0.2f;
    /** A swipe shorter than this, in ms, flips the page once it is past the slop. */
    public static final long QUICK_FLIP_MS = 250L;

    private AppDeckLayout() {}

    /** The target width, in dp, for a deck whose inner width (inside its padding) is {@code innerDp}. */
    public static float targetDp(float innerDp) {
        return countAt(innerDp, COMPACT_TARGET_DP) > countAt(innerDp, TARGET_DP)
            ? COMPACT_TARGET_DP : TARGET_DP;
    }

    /** How many whole targets a deck {@code innerDp} wide inside its padding holds. */
    public static int perPage(float innerDp) {
        return countAt(innerDp, targetDp(innerDp));
    }

    /**
     * The most apps a page may hold (#501): whole targets no narrower than the compact one, so a
     * page never fits more apps by shrinking a hit target below what the deck takes today. The
     * Dock card's Apps per page stops here.
     */
    public static int capacity(float innerDp) {
        return countAt(innerDp, COMPACT_TARGET_DP);
    }

    /** The apps a page holds for the chosen {@code wanted} (0 or less: as many as fit), never past {@link #capacity}. */
    public static int perPage(float innerDp, int wanted) {
        int most = perPage(innerDp);
        return wanted <= 0 ? most : Math.min(wanted, most);
    }

    /**
     * The target for {@code wanted} apps a page: the full 48 dp when that many stand at it, else
     * the compact 44 dp; as many as fit ({@link #targetDp(float)}) for 0 or less.
     */
    public static float targetDp(float innerDp, int wanted) {
        if (wanted <= 0 || wanted >= perPage(innerDp)) return targetDp(innerDp);
        return countAt(innerDp, TARGET_DP) >= wanted ? TARGET_DP : COMPACT_TARGET_DP;
    }

    /**
     * The scale a deck {@code widthDp} wide grows its targets by for a band's {@code scale}
     * ({@link DockBands#appsScale(int, float)}): never below 1, and never past what leaves room for
     * the {@code leading} cells and one compact target inside the padding, so a block that shows an
     * app at one line still shows one when it grows.
     */
    public static float grownScale(float scale, float widthDp, int leading) {
        if (!(scale > 1f)) return 1f;
        float fits = widthDp / ((Math.max(0, leading) + 1) * COMPACT_TARGET_DP + 2f * PAD_DP);
        return Math.max(1f, Math.min(scale, fits));
    }

    /**
     * The rows of icons a deck {@code deckDp} tall holds in an item {@code lines} tall: one a line,
     * while each row keeps {@link #ROW_LEAST_DP} above the rail's band; never fewer than one.
     */
    public static int rowsFor(int lines, float deckDp) {
        int fit = (int) Math.floor((deckDp - ROWS_RAIL_BAND_DP) / ROW_LEAST_DP);
        return Math.max(1, Math.min(Math.max(1, lines), fit));
    }

    private static int countAt(float innerDp, float targetDp) {
        if (!(innerDp > 0f)) return 0;
        // A hair of slack, so a width that is exactly n targets is not lost to rounding.
        return (int) Math.floor((innerDp + 1e-3f) / targetDp);
    }

    /**
     * The Dock card's Apps per page as it reads (#501): the stored choice held to {@code capacity},
     * or the capacity itself for 0 (as many as fit). At least 1 once the deck was placed.
     */
    public static int shownPerPage(int stored, int capacity) {
        if (capacity <= 0) return Math.max(1, stored);
        return stored <= 0 ? capacity : Math.max(1, Math.min(stored, capacity));
    }

    /** What a step of {@code by} from {@link #shownPerPage} stores: held between 1 and {@code capacity}. */
    public static int stepPerPage(int stored, int by, int capacity) {
        int next = shownPerPage(stored, capacity) + by;
        int most = capacity <= 0 ? Math.max(1, next) : capacity;
        return Math.max(1, Math.min(most, next));
    }

    /** How many app pages {@code apps} take at {@code perPage} a page: at least one. */
    public static int pageCount(int apps, int perPage) {
        if (perPage <= 0 || apps <= 0) return 1;
        return (apps + perPage - 1) / perPage;
    }

    /**
     * How many pages {@code pinned} pins and then {@code trailing} Most-used apps take at
     * {@code perPage}: the pins' pages, then one more for the Most-used apps, which never share a
     * page with a pin. At least one.
     */
    public static int pageCount(int pinned, int trailing, int perPage) {
        if (perPage <= 0) return 1;
        int pins = pinned <= 0 ? 0 : pageCount(pinned, perPage);
        return Math.max(1, pins + (trailing > 0 ? 1 : 0));
    }

    /** Where the deck stands while a swipe has travelled {@code dragPx} from page {@code page}. */
    public static float dragPosition(int page, float dragPx, float pageWidthPx, int pages) {
        float pos = page - (pageWidthPx > 0f ? dragPx / pageWidthPx : 0f);
        return Math.max(0f, Math.min(Math.max(0, pages - 1), pos));
    }

    /**
     * The page a swipe that travelled {@code dragPx} (negative: leftward, toward the next page) in
     * {@code durationMs} settles on: one along when it went a fifth of the deck, or quickly past
     * the slop; else the page it started on. Never past the first or the last.
     */
    public static int settlePage(int page, float dragPx, float pageWidthPx, long durationMs,
                                 float slopPx, int pages) {
        float travel = Math.abs(dragPx);
        boolean flips = travel >= FLIP_FRACTION * pageWidthPx
            || (durationMs < QUICK_FLIP_MS && travel > slopPx);
        int target = flips ? page + (dragPx < 0f ? 1 : -1) : page;
        return Math.max(0, Math.min(Math.max(0, pages - 1), target));
    }

    /**
     * Where the deck, the tools pill, the targets and the rail stand, in view pixels. The deck's
     * plane spans the row from its start to the divider before the tools pill; Home's leading
     * tools (the drawer) take its first cells and the pinned apps the rest, every cell an even
     * share of the plane's inside, so with few apps the gaps grow and a full page
     * stands at the target it was counted at. The leading cells stay put; the apps page.
     */
    public static final class Geometry {
        /** The plane's left: the row's start. The paged apps stand from {@link #deckLeft}. */
        public float plateLeft;
        public float deckLeft;
        public float deckTop;
        public float deckRight;
        public float deckBottom;
        public float pillLeft;
        public float pillRight;
        /** The icons' centre line, which the tools pill's glyphs stand on too. */
        public float iconCentreY;
        /** One cell's width and the first app cell's left on every page. */
        public float targetPx;
        public float firstSlotLeft;
        /** The cells before the apps (the drawer), and the app cells the row is shared among. */
        public int leading;
        public int cells;
        public int perPage;
        /**
         * The rows of icons a page holds (1 in a one-line item; a taller item holds one a line while
         * each keeps a whole target), the apps one row holds, and the rows the apps shown stand in.
         */
        public int rows = 1;
        public int perRow;
        public int rowsShown = 1;
        /** The top of the room the rows share, above the rail's band, and one row's height. */
        public float rowsTop;
        public float rowPx;
        /** The most apps a page could hold here ({@link AppDeckLayout#capacity}, less the leading cells). */
        public int capacity;
        public int pages = 1;
        /** The pins, which fill the first pages, and the Most-used apps on the page after them. */
        public int pinned;
        public int trailing;
        /** The rail's centre line, in the deck's bottom band. */
        public float railCentreY;
        /**
         * A deck on one line (the top row): no band for page dots, one page, no Most-used page; the
         * pins past what the line holds are not shown. Set before {@link #place}.
         */
        public boolean oneLine;
        /**
         * The rail's band stays though one page shows: a carry holds the Most-used page back and
         * the icons must not leave their line under it. Set before {@link #place}.
         */
        public boolean railHeld;
        /**
         * Whether a deck more than one line tall holds a row of icons a line (true, the default),
         * or one row that grows with the band. Set before {@link #place}.
         */
        public boolean multiRow = true;
        public float radiusPx;
        /** How much the targets and icons grow (1 in a one-line apps row) and the density the icons are drawn at. */
        public float scale = 1f;
        public float iconDensity;
        /**
         * The Pinned apps item's Icon size, as a share of the deck's own icon (1 is today's), and
         * its Spacing in dp at the one-line size, growing with the band as the icons do
         * ({@link #GAP_AUTO}: the even spread). Set before {@link #place}.
         */
        public float iconScale = 1f;
        public int gapDp = GAP_AUTO;
        /** The largest Icon size this deck's rows hold, as {@link #iconScale}: never below 1. */
        public float largestIconScale = 1f;
        /** The density the targets and padding are measured at: the band's scale, not the icons'. */
        public float layoutDensity;
        /** The plane's inside, between its padding, that the cells share. */
        private float innerPx;
        private float padPx;
        private float fallbackTargetPx;
        /** The height the rows share. */
        private float rowsPx;
        /** The gap a set Spacing packs the icons at, in px; negative for the even spread. */
        private float iconGapPx = -1f;
        /** The first cell's left, the leading cells' included. */
        private float slotsLeft;

        /**
         * Places the deck from {@code left} to {@code right} in the row from {@code rowTop} to
         * {@code rowBottom}: the tools pill ({@code pillCells} glyph cells {@code toolPx} wide)
         * at the end, {@code gapPx} of air, and the deck in the rest, holding {@code apps}.
         */
        public void place(float left, float right, float rowTop, float rowBottom, float toolPx,
                          float gapPx, int pillCells, int apps, float density) {
            place(left, right, rowTop, rowBottom, toolPx, gapPx, pillCells, 0, apps, density, 0);
        }

        /** {@link #place(float, float, float, float, float, float, int, int, float)} holding {@code wanted} apps a page (0: as many as fit). */
        public void place(float left, float right, float rowTop, float rowBottom, float toolPx,
                          float gapPx, int pillCells, int apps, float density, int wanted) {
            place(left, right, rowTop, rowBottom, toolPx, gapPx, pillCells, 0, apps, density, wanted);
        }

        /**
         * Places the deck as above with {@code leading} cells (Home's drawer) at the plane's start,
         * before the apps, in the same even spread.
         */
        public void place(float left, float right, float rowTop, float rowBottom, float toolPx,
                          float gapPx, int pillCells, int leading, int apps, float density, int wanted) {
            place(left, right, rowTop, rowBottom, toolPx, gapPx, pillCells, leading, apps, density,
                wanted, 0);
        }

        /**
         * As above with {@code mostUsed} Most-used apps after the {@code apps} pins: they stand
         * alone on the last page, as many as a page holds.
         */
        public void place(float left, float right, float rowTop, float rowBottom, float toolPx,
                          float gapPx, int pillCells, int leading, int apps, float density, int wanted,
                          int mostUsed) {
            place(left, right, rowTop, rowBottom, toolPx, gapPx, pillCells, leading, apps, density,
                wanted, mostUsed, 1f);
        }

        /**
         * As above at {@code scale} ({@link DockBands#appsScale(int, float)}, 1 or more): the
         * targets, the padding and the icons grow by it, so a page holds the targets that fit at
         * that size and the icons are drawn {@link #iconDensity} big.
         */
        public void place(float left, float right, float rowTop, float rowBottom, float toolPx,
                          float gapPx, int pillCells, int leading, int apps, float density, int wanted,
                          int mostUsed, float scale) {
            place(left, right, rowTop, rowBottom, toolPx, gapPx, pillCells, leading, apps, density, wanted,
                mostUsed, scale, 1);
        }

        /**
         * As above in an item {@code lines} tall: it holds a row of icons a line, at the one-line
         * size, while every row keeps its least height above the rail's band; an item too short for
         * two rows, or one with {@link #multiRow} off, keeps one row at {@code scale}. {@code wanted}
         * counts the apps of one row.
         */
        public void place(float left, float right, float rowTop, float rowBottom, float toolPx,
                          float gapPx, int pillCells, int leading, int apps, float density, int wanted,
                          int mostUsed, float scale, int lines) {
            deckTop = rowTop + INSET_DP * density;
            deckBottom = Math.max(deckTop, rowBottom - INSET_DP * density);
            rows = oneLine || !multiRow ? 1 : rowsFor(lines, (deckBottom - deckTop) / density);
            // Rows keep the one-line icon; where two lines are a little short for two of them above
            // the rail, the icons give way, never past ROW_LEAST_SCALE.
            float rowsScale = rows <= 1 ? 1f : Math.min(1f, (((deckBottom - deckTop) / density - ROWS_RAIL_BAND_DP) / rows
                - ROW_AIR_DP) / com.termux.app.launcher.icon.AppDeckGeometry.ICON_DIAMETER_DP);
            float pillWidth = pillCells > 0 ? pillCells * toolPx + 2f * PILL_PAD_DP * density : 0f;
            pillRight = right;
            pillLeft = right - pillWidth;
            plateLeft = left;
            deckRight = Math.max(left, pillCells > 0 ? pillLeft - gapPx : right);
            this.leading = Math.max(0, leading);
            this.scale = rows > 1 ? rowsScale : grownScale(scale, (deckRight - plateLeft) / density, this.leading);
            layoutDensity = density * this.scale;
            // Icon size: up to what a row holds above the rail's band with its air, never below
            // today's icon (a row too short for it keeps the icon it always had).
            float iconRoomDp = rows > 1
                ? ((deckBottom - deckTop) / density - ROWS_RAIL_BAND_DP) / rows - ROW_AIR_DP
                : (deckBottom - deckTop) / density - RAIL_BAND_DP - 2f * ROW_AIR_DP;
            largestIconScale = Math.max(1f, iconRoomDp
                / (com.termux.app.launcher.icon.AppDeckGeometry.ICON_DIAMETER_DP * this.scale));
            float sized = Math.max(LEAST_ICON_SCALE, Math.min(largestIconScale,
                iconScale > 0f ? iconScale : 1f));
            iconDensity = layoutDensity * sized;
            padPx = PAD_DP * layoutDensity;
            innerPx = Math.max(0f, deckRight - plateLeft - 2f * padPx);
            int most;
            if (gapDp >= 0) {
                // A set spacing: the icons stand exactly that far apart, as many as fit while the
                // first and last keep today's margin; a page's icons stand centred (spread).
                // In the band's dp, as the icons and margins are: a taller band keeps the proportions.
                iconGapPx = gapDp * layoutDensity;
                float pitch = com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(iconDensity) + iconGapPx;
                float room = deckRight - plateLeft - 2f * EDGE_DP * layoutDensity;
                int fit = room > 0f ? (int) Math.floor((room + iconGapPx + 1e-3f) / pitch) : 0;
                most = Math.max(0, fit - this.leading);
                capacity = most;
                fallbackTargetPx = pitch;
            } else {
                iconGapPx = -1f;
                // Targets never shrink below today's with the icon; a bigger icon takes wider ones.
                // Counted in scaled dp, so a page holds the targets that fit at the grown size.
                float targetDensity = layoutDensity * Math.max(1f, sized);
                float innerDp = targetDensity > 0f ? innerPx / targetDensity : 0f;
                most = Math.max(0, perPage(innerDp) - this.leading);
                capacity = Math.max(0, capacity(innerDp) - this.leading);
                fallbackTargetPx = targetDp(innerDp, wanted) * targetDensity;
            }
            perRow = wanted <= 0 ? most : Math.min(wanted, most);
            perPage = perRow * rows;
            pinned = Math.max(0, apps);
            trailing = oneLine ? 0 : Math.max(0, Math.min(mostUsed, perPage));
            pages = oneLine ? Math.min(1, pageCount(pinned, 0, perPage)) : pageCount(pinned, trailing, perPage);
            // The rail's band is kept only while there are pages to mark (or one held back for a
            // carry): one page stands in the middle.
            float band = pages > 1 || railHeld ? (rows > 1 ? ROWS_RAIL_BAND_DP : RAIL_BAND_DP) * density : 0f;
            rowsTop = deckTop;
            rowsPx = Math.max(0f, deckBottom - deckTop - band);
            iconCentreY = rowsTop + rowsPx / 2f;
            railCentreY = deckBottom - band / 2f;
            radiusPx = RADIUS_DP * density;
            spread(pinned + trailing);
        }

        /** The density the icons are drawn at: {@link #iconDensity}, or {@code density} before the deck is placed. */
        public float iconDensity(float density) {
            return iconDensity > 0f ? iconDensity : density;
        }

        /** Whether the deck holds nothing: no pin, no Most-used app, no cell before the apps. */
        public boolean isEmpty() {
            return pinned + trailing + leading == 0;
        }

        /** How many pages the pins take, before the Most-used page. */
        public int pinnedPages() {
            return pinned <= 0 || perPage <= 0 ? 0 : pageCount(pinned, perPage);
        }

        /** The page app {@code index} (pins first, then the Most-used apps) stands on. */
        public int pageOf(int index) {
            if (perPage <= 0) return 0;
            return index < pinned ? index / perPage : pinnedPages();
        }

        /** The slot on its page app {@code index} stands in. */
        public int slotOf(int index) {
            if (perPage <= 0) return 0;
            return index < pinned ? index % perPage : index - pinned;
        }

        /** The index of the first app on {@code page}. */
        public int firstOf(int page) {
            return page < pinnedPages() ? page * Math.max(1, perPage) : pinned;
        }

        /** How many apps stand on {@code page}. */
        public int shownOn(int page) {
            if (perPage <= 0) return 0;
            if (page < pinnedPages()) return Math.min(perPage, pinned - page * perPage);
            return page == pinnedPages() ? trailing : 0;
        }

        /** Whether app {@code index} is one of the Most-used apps rather than a pin. */
        public boolean isMostUsed(int index) {
            return index >= pinned;
        }

        /** Whether {@code page} is the Most-used apps page. */
        public boolean isMostUsedPage(int page) {
            return trailing > 0 && page == pinnedPages();
        }

        /**
         * The page to show once the deck is placed again, {@code page} shown before: the Most-used
         * page stays the Most-used page when the pins' pages before it grew or shrank
         * ({@code wasMostUsed}, from {@link #isMostUsedPage} before the place); any other page keeps its number.
         */
        public int followPage(int page, boolean wasMostUsed) {
            return wasMostUsed && trailing > 0 ? pinnedPages() : page;
        }

        /**
         * Gives the deck and the pill the corner every piece in the bar wears: {@code cardCornerPx}
         * less the inside air {@code airPx}, whatever further in the deck stands (spec
         * one-bar-geometry-2026-12-13). Called after {@code place}, which leaves the
         * {@link #RADIUS_DP} default.
         */
        public void followCorner(float cardCornerPx, float airPx, float density) {
            radiusPx = ConcentricCorner.radiusPx(cardCornerPx, airPx, deckBottom - deckTop, density);
        }

        /**
         * Shares the row among the leading cells and {@code shown} apps: a full page's cells when
         * the apps take more than one page, else one cell an app (at least one, never past a
         * page). A carried app opens one more cell while it is over a short deck.
         */
        public void spread(int shown) {
            cells = perRow <= 0 ? 0 : pages > 1 ? perRow : Math.max(1, Math.min(perRow, shown));
            // A page not yet full fills its rows in order: the rows in use share the height.
            rowsShown = perRow <= 0 || pages > 1 ? rows
                : Math.max(1, Math.min(rows, (Math.max(1, shown) + perRow - 1) / perRow));
            rowPx = rowsPx / rowsShown;
            if (iconGapPx >= 0f) {
                // Packed: every cell one icon and one gap wide, the icons and the gaps between
                // them centred on the plane, so its half-gaps reach past the group's ends.
                targetPx = fallbackTargetPx;
                float group = (leading + Math.max(1, cells)) * targetPx - iconGapPx;
                slotsLeft = plateLeft + (deckRight - plateLeft - group) / 2f - iconGapPx / 2f;
            } else {
                targetPx = cells > 0 ? innerPx / (leading + cells) : fallbackTargetPx;
                slotsLeft = plateLeft + padPx;
            }
            firstSlotLeft = slotsLeft + leading * targetPx;
            deckLeft = leading > 0 ? firstSlotLeft : plateLeft;
        }

        /** Leading cell {@code index}'s left (the drawer is cell 0). */
        public float leadingLeft(int index) {
            return slotsLeft + index * targetPx;
        }

        /** Whether {@code other} stands exactly where this does, so nothing needs recording again. */
        public boolean samePlace(@androidx.annotation.NonNull Geometry other) {
            return plateLeft == other.plateLeft && leading == other.leading
                && cells == other.cells && deckLeft == other.deckLeft && deckTop == other.deckTop
                && deckRight == other.deckRight && deckBottom == other.deckBottom
                && pillLeft == other.pillLeft && pillRight == other.pillRight
                && iconCentreY == other.iconCentreY && targetPx == other.targetPx
                && firstSlotLeft == other.firstSlotLeft && perPage == other.perPage
                && pages == other.pages && pinned == other.pinned && trailing == other.trailing
                && railCentreY == other.railCentreY && rows == other.rows && perRow == other.perRow
                && rowsShown == other.rowsShown && rowsTop == other.rowsTop && rowPx == other.rowPx
                && radiusPx == other.radiusPx && iconDensity == other.iconDensity
                && largestIconScale == other.largestIconScale;
        }

        /** Takes {@code other}'s place. */
        public void set(@androidx.annotation.NonNull Geometry other) {
            plateLeft = other.plateLeft;
            leading = other.leading;
            cells = other.cells;
            capacity = other.capacity;
            innerPx = other.innerPx;
            padPx = other.padPx;
            fallbackTargetPx = other.fallbackTargetPx;
            deckLeft = other.deckLeft;
            deckTop = other.deckTop;
            deckRight = other.deckRight;
            deckBottom = other.deckBottom;
            pillLeft = other.pillLeft;
            pillRight = other.pillRight;
            iconCentreY = other.iconCentreY;
            targetPx = other.targetPx;
            firstSlotLeft = other.firstSlotLeft;
            perPage = other.perPage;
            pages = other.pages;
            pinned = other.pinned;
            trailing = other.trailing;
            railCentreY = other.railCentreY;
            rows = other.rows;
            perRow = other.perRow;
            rowsShown = other.rowsShown;
            rowsTop = other.rowsTop;
            rowPx = other.rowPx;
            rowsPx = other.rowsPx;
            radiusPx = other.radiusPx;
            scale = other.scale;
            iconDensity = other.iconDensity;
            iconScale = other.iconScale;
            gapDp = other.gapDp;
            multiRow = other.multiRow;
            largestIconScale = other.largestIconScale;
            layoutDensity = other.layoutDensity;
            iconGapPx = other.iconGapPx;
            slotsLeft = other.slotsLeft;
        }

        /** The tools pill's vertical centre: its capsule spans the deck's top to bottom, rail band included. */
        public float pillCentreY() {
            return (deckTop + deckBottom) / 2f;
        }

        public float deckWidth() {
            return deckRight - deckLeft;
        }

        /** The plane's width, from the row's start to its end before the divider. */
        public float plateWidth() {
            return deckRight - plateLeft;
        }

        public float deckHeight() {
            return deckBottom - deckTop;
        }

        /** The page width a swipe travels: the deck's own. */
        public float pageWidth() {
            return deckWidth();
        }

        /** Target {@code slot}'s left on any page, in view pixels. */
        public float slotLeft(int slot) {
            if (rows <= 1 || perRow <= 0) return firstSlotLeft + slot * targetPx;
            // A slot past the page's last stands after it, in its row.
            return slot >= perPage ? firstSlotLeft + perRow * targetPx : firstSlotLeft + (slot % perRow) * targetPx;
        }

        /** How far across, in px, a pin in {@code slot} parted {@code by} slots stands from its own place. */
        public float shiftAcross(int slot, int by) {
            return by == 0 ? 0f : slotLeft(slot + by) - slotLeft(slot);
        }

        /** How far down, in px, a pin in {@code slot} parted {@code by} slots stands: to another row's line. */
        public float shiftDown(int slot, int by) {
            return by == 0 ? 0f : slotCentreY(slot + by) - slotCentreY(slot);
        }

        /** The row target {@code slot} stands in on its page. */
        public int rowOf(int slot) {
            return rows <= 1 || perRow <= 0 ? 0 : Math.max(0, Math.min(rowsShown - 1, slot / perRow));
        }

        /**
         * The inner band of target {@code slot}'s row into {@code out}: the row's own slice of the
         * deck, held {@code borderPx} inside the plate's top and bottom so nothing drawn in it
         * reaches the plate's border, across the target's width.
         */
        public void rowBand(int slot, float borderPx, android.graphics.RectF out) {
            float top = rows <= 1 ? rowsTop : rowsTop + rowPx * rowOf(slot);
            float left = slotLeft(slot);
            out.set(left, Math.max(top, deckTop + borderPx), left + targetPx,
                Math.min(top + rowPx, deckBottom - borderPx));
        }

        /** The centre line of target {@code slot}'s row, in view pixels: {@link #iconCentreY} in a deck of one row. */
        public float slotCentreY(int slot) {
            return rows <= 1 ? iconCentreY : rowsTop + rowPx * (rowOf(slot) + 0.5f);
        }

        /**
         * The slot a carried app at ({@code x}, {@code y}) is over, 0 to {@link #perPage}: past a
         * row's last target is the next row's first, and past the page's last is the page's end.
         */
        public int slotAt(float x, float y) {
            if (!(targetPx > 0f) || perRow <= 0) return 0;
            int col = Math.max(0, Math.min(perRow, (int) Math.floor(Math.max(0f, x - firstSlotLeft) / targetPx)));
            int row = rows <= 1 || !(rowPx > 0f) ? 0
                : Math.max(0, Math.min(rowsShown - 1, (int) Math.floor((y - rowsTop) / rowPx)));
            return Math.min(perPage, row * perRow + col);
        }

        /** How far into its target, 0 to 1, a carried app at {@code x} is: 0 past a row's last target. */
        public float slotRatioAt(float x) {
            if (!(targetPx > 0f) || perRow <= 0) return 0f;
            float along = Math.max(0f, x - firstSlotLeft) / targetPx;
            return along >= perRow ? 0f : along - (float) Math.floor(along);
        }

        /**
         * The thin divider between the apps and the tools pill (calm bar): its left edge, centred
         * in the air between the deck and the pill; NaN without a pill.
         */
        public float dividerLeft(float density) {
            if (pillRight <= pillLeft) return Float.NaN;
            return (deckRight + pillLeft) / 2f - DIVIDER_DP * density / 2f;
        }

        /** The divider's top and bottom: the deck's height, inset as the status pill's hairline is. */
        public float dividerTop(float density) {
            return Math.min(pillCentreY(), deckTop + DIVIDER_INSET_DP * density);
        }

        public float dividerBottom(float density) {
            return Math.max(pillCentreY(), deckBottom - DIVIDER_INSET_DP * density);
        }

        /** The rail's width for {@link #pages} segments. */
        public float railWidth(float density) {
            if (pages <= 1) return 0f;
            return pages * RAIL_SEGMENT_WIDTH_DP * density + (pages - 1) * RAIL_GAP_DP * density;
        }

        /** The rail's left: centred under the icons (a full page's targets, centred in the deck). */
        public float railLeft(float density) {
            return (deckLeft + deckRight) / 2f - railWidth(density) / 2f;
        }

        /** Where the active segment's left stands at page position {@code pagePos}: it travels with the swipe. */
        public float activeSegmentLeft(float pagePos, float density) {
            return railLeft(density) + pagePos * (RAIL_SEGMENT_WIDTH_DP + RAIL_GAP_DP) * density;
        }
    }
}
