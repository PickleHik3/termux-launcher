package com.termux.app.controlbar;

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
    public static final float DIVIDER_DP = ReadingGlyphLayout.DIVIDER_DP;
    public static final float DIVIDER_INSET_DP = ReadingGlyphLayout.DIVIDER_INSET_DP;
    /** The divider's share of the ink, of 255: the status pill's hairline. */
    public static final int DIVIDER_ALPHA = ReadingGlyphLayout.DIVIDER_ALPHA;
    /** The deck's bottom band, where the rail stands, in dp; the icons sit centred above it. */
    public static final float RAIL_BAND_DP = 17f;
    /** One rail segment and the air between two, in dp. */
    public static final float RAIL_SEGMENT_WIDTH_DP = 18f;
    public static final float RAIL_SEGMENT_HEIGHT_DP = 3f;
    public static final float RAIL_GAP_DP = 4f;
    /** The rail's segments' share of the ink: the page in front, and the others. */
    public static final float RAIL_ACTIVE_INK = 0.95f;
    public static final float RAIL_INACTIVE_INK = 0.28f;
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

    /** Where the deck, the tools pill, the targets and the rail stand, in view pixels. */
    public static final class Geometry {
        public float deckLeft;
        public float deckTop;
        public float deckRight;
        public float deckBottom;
        public float pillLeft;
        public float pillRight;
        /** The icons' centre line, which the tools pill's glyphs stand on too. */
        public float iconCentreY;
        /** One target's width and the first target's left on every page. */
        public float targetPx;
        public float firstSlotLeft;
        public int perPage;
        /** The most apps a page could hold here ({@link AppDeckLayout#capacity}). */
        public int capacity;
        public int pages = 1;
        /** The rail's centre line, in the deck's bottom band. */
        public float railCentreY;
        public float radiusPx;

        /**
         * Places the deck from {@code left} to {@code right} in the row from {@code rowTop} to
         * {@code rowBottom}: the tools pill ({@code pillCells} glyph cells {@code toolPx} wide)
         * at the end, {@code gapPx} of air, and the deck in the rest, holding {@code apps}.
         */
        public void place(float left, float right, float rowTop, float rowBottom, float toolPx,
                          float gapPx, int pillCells, int apps, float density) {
            place(left, right, rowTop, rowBottom, toolPx, gapPx, pillCells, apps, density, 0);
        }

        /** {@link #place(float, float, float, float, float, float, int, int, float)} holding {@code wanted} apps a page (0: as many as fit). */
        public void place(float left, float right, float rowTop, float rowBottom, float toolPx,
                          float gapPx, int pillCells, int apps, float density, int wanted) {
            float pillWidth = pillCells > 0 ? pillCells * toolPx + 2f * PILL_PAD_DP * density : 0f;
            pillRight = right;
            pillLeft = right - pillWidth;
            deckLeft = left;
            deckRight = Math.max(left, pillCells > 0 ? pillLeft - gapPx : right);
            deckTop = rowTop + INSET_DP * density;
            deckBottom = Math.max(deckTop, rowBottom - INSET_DP * density);
            float band = RAIL_BAND_DP * density;
            iconCentreY = deckTop + Math.max(0f, deckBottom - deckTop - band) / 2f;
            railCentreY = deckBottom - band / 2f;
            float inner = Math.max(0f, deckRight - deckLeft - 2f * PAD_DP * density);
            float innerDp = density > 0f ? inner / density : 0f;
            perPage = perPage(innerDp, wanted);
            capacity = capacity(innerDp);
            pages = pageCount(apps, perPage);
            // The page's targets share the deck's whole width (Peek's rule): each icon centred in an
            // equal cell, so the gaps between icons are even and a cell never drops below the
            // target it was counted at. A short page fills from the first cell.
            targetPx = perPage > 0 ? inner / perPage : targetDp(innerDp, wanted) * density;
            firstSlotLeft = deckLeft + PAD_DP * density;
            radiusPx = RADIUS_DP * density;
        }

        /** Whether {@code other} stands exactly where this does, so nothing needs recording again. */
        public boolean samePlace(@androidx.annotation.NonNull Geometry other) {
            return deckLeft == other.deckLeft && deckTop == other.deckTop
                && deckRight == other.deckRight && deckBottom == other.deckBottom
                && pillLeft == other.pillLeft && pillRight == other.pillRight
                && iconCentreY == other.iconCentreY && targetPx == other.targetPx
                && firstSlotLeft == other.firstSlotLeft && perPage == other.perPage
                && pages == other.pages && railCentreY == other.railCentreY
                && radiusPx == other.radiusPx;
        }

        /** Takes {@code other}'s place. */
        public void set(@androidx.annotation.NonNull Geometry other) {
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
            railCentreY = other.railCentreY;
            radiusPx = other.radiusPx;
        }

        /** The tools pill's vertical centre: its capsule spans the deck's top to bottom, rail band included. */
        public float pillCentreY() {
            return (deckTop + deckBottom) / 2f;
        }

        public float deckWidth() {
            return deckRight - deckLeft;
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
            return firstSlotLeft + slot * targetPx;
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
