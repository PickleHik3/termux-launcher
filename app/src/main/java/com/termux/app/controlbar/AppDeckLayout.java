package com.termux.app.controlbar;

import com.termux.app.chrome.ConcentricCorner;

/**
 * Where Home's App deck and its tools pill stand in the bar's bottom row, pure, the one owner of
 * the deck's numbers (control bar refinement, "Home bar"). The deck is an inset plane, the
 * container, holding the pinned apps and their reflections; its bottom border marks the app pages.
 * The tools pill (move, search) stands beside it on the deck's top and bottom edges. The tools
 * pill's room is reserved first; the deck takes the rest. Pinned apps past a page flow onto the
 * next app page.
 *
 * <p>Icon size is the one number the user sets, and everything else follows from it. An icon may be
 * as big as the row is tall, less the reflection's room and the container's air while those are on,
 * and as big as lets the apps share the row's width ({@link #largestIconDp}). A target is the icon
 * and the least gap, never under 44 dp, so a page holds as many as fit; a taller item holds as many
 * rows as stand in it ({@link #rowsFor}).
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
    /** The least a pinned app's touch target is across and down, in dp, and the most it is down for an icon of today's size. */
    public static final float COMPACT_TARGET_DP = 44f;
    public static final float TARGET_DP = 48f;
    /** The air inside the tools pill before its first glyph and after its last, in dp. */
    public static final float PILL_PAD_DP = 4f;
    /** The thin divider between the apps and the tools pill, its width and its inset from the deck's top and bottom, dp. */
    public static final float DIVIDER_DP = 1f;
    public static final float DIVIDER_INSET_DP = 7f;
    /** The divider's share of the ink, of 255. */
    public static final int DIVIDER_ALPHA = 64;
    /** The deck's own icon, in dp: an Icon size of 1. */
    public static final float ICON_DP = com.termux.app.launcher.icon.AppDeckGeometry.ICON_DIAMETER_DP;
    /** The smallest and the largest Icon size, as a share of {@link #ICON_DP}. */
    public static final float LEAST_ICON_SCALE = 0.7f;
    public static final float MOST_ICON_SCALE = 2f;
    /** The least air above and below an icon inside the container's border, in dp, and with no container drawn. */
    public static final float ICON_AIR_DP = 3f;
    public static final float BARE_ICON_AIR_DP = 1.5f;
    /** The room under an icon its reflection shows in, in dp: the gap and the part seen before it fades. */
    public static final float REFLECTION_ROOM_DP = 13f;
    /** The least gap between two icons of the even spread, in dp. */
    public static final float LEAST_GAP_DP = 6f;
    /** The air one row of several keeps round its icon, in dp. */
    public static final float ROW_AIR_DP = 3f;
    /**
     * How much of its row's height the largest icon may give up, as a share, so the row's width goes
     * to one more app: past it the app stands on the next page.
     */
    public static final float LEAST_FILL = 0.9f;
    /** The page line: how thick the page in front's stretch is, and the track under it with no container, in dp. */
    public static final float PAGE_LINE_DP = 2f;
    /** The soft edge round it: how far past the line, and the share of its colour. */
    static final float PAGE_GLOW_DP = 1f;
    static final float PAGE_GLOW_INK = 0.3f;
    public static final float PAGE_TRACK_DP = 1f;
    /** The track's share of the ink; with the container on, its border is the track. */
    public static final float PAGE_TRACK_INK = 0.22f;
    /**
     * The Pinned apps item's Spacing when nothing is set: the icons spread evenly over the deck
     * (today's look). A set spacing, in dp, packs them that far apart, centred.
     */
    public static final int GAP_AUTO = -1;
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

    /**
     * The largest icon, in dp, a row {@code tallDp} high holds in {@code innerDp} shared among
     * {@code apps} apps {@code gapDp} apart: as big as the row is tall, or a little less when that
     * keeps one more app on the page ({@link #LEAST_FILL}). {@code innerDp} counts one gap an app.
     */
    public static float largestIconDp(float tallDp, float innerDp, float gapDp, float leastTargetDp, int apps) {
        int most = Math.max(1, Math.min(Math.max(1, apps), countAt(innerDp, leastTargetDp)));
        int n = Math.max(1, Math.min(most, countAt(innerDp, LEAST_FILL * tallDp + gapDp)));
        return Math.min(tallDp, innerDp / n - gapDp);
    }

    /** The rows of {@code iconDp} icons a deck {@code deckDp} tall holds in an item {@code lines} tall: at most one a line. */
    public static int rowsFor(int lines, float deckDp, float iconDp) {
        return Math.max(1, Math.min(Math.max(1, lines), countAt(deckDp, iconDp + ROW_AIR_DP)));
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

    /** The cells of {@code page}'s apps on {@code deck}, for touch and TalkBack, added to {@code out}. */
    static void cellsOf(@androidx.annotation.NonNull Geometry deck, int page, float density,
                        @androidx.annotation.NonNull java.util.List<android.graphics.RectF> out) {
        // A wide spread's cell owns its share of the row across, never more than a target down (or
        // than its icon, when that is bigger), nor more than its own row of several.
        float half = Math.max(Math.min(Math.max(deck.targetPx, COMPACT_TARGET_DP * density), TARGET_DP * density),
            com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(deck.iconDensity(density))) / 2f;
        if (deck.rowsShown > 1) half = Math.min(half, deck.rowPx / 2f);
        int shown = deck.shownOn(page);
        for (int slot = 0; slot < shown; slot++) {
            float left = deck.slotLeft(slot);
            float cy = deck.slotCentreY(slot);
            out.add(new android.graphics.RectF(left, cy - half, left + deck.targetPx, cy + half));
        }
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
     * Where the deck, the tools pill, the targets and the page line stand, in view pixels. The deck's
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
         * The rows of icons a page holds (1 in a one-line item, or once the icons are too big for
         * two; {@link AppDeckLayout#rowsFor}), the apps one row holds, and the rows the apps shown
         * stand in.
         */
        public int rows = 1;
        public int perRow;
        public int rowsShown = 1;
        /** The top of the room the rows share, and one row's height. */
        public float rowsTop;
        public float rowPx;
        /**
         * The most apps a page could be chosen to hold here, less the leading cells: what one holds
         * at the asked Icon size with apps enough to fill it, whatever is chosen now.
         */
        public int capacity;
        public int pages = 1;
        /** The apps the deck holds, page after page. */
        public int apps;
        /** The page line's centre line: on the deck's bottom border. */
        public float pageLineY;
        /**
         * A deck on one line (the top row): one page; the pins past what the line holds are not
         * shown. Set before {@link #place}.
         */
        public boolean oneLine;
        /**
         * Whether one page more, not of its own apps, follows them: the frequent apps', which
         * {@link FrequentDeck} fills. With no app of its own it is the only page. Set before {@link #place}.
         */
        public boolean extraPage;
        /**
         * Whether the container is drawn round the icons, and whether they are reflected, as the
         * user switched them: what is off leaves its room to the icons. Set before {@link #place}.
         */
        public boolean container = true;
        public boolean reflection = true;
        /**
         * Whether the largest icon is the one a full page holds, however many apps there are: the
         * deck whose apps come and go as you type, or are as many as fit. Set before {@link #place}.
         */
        public boolean fullPage;
        /** Apps carried over the deck, to stand on it when let go: the icons leave them room. Set before {@link #place}. */
        public int arriving;
        public float radiusPx;
        /** The density the icons are drawn at: the screen's, times the Icon size shown. */
        public float iconDensity;
        /**
         * The Pinned apps item's Icon size, as a share of the deck's own icon (1 is today's), and
         * its Spacing in dp ({@link #GAP_AUTO}: the even spread). Set before {@link #place}.
         */
        public float iconScale = 1f;
        public int gapDp = GAP_AUTO;
        /** The largest Icon size that fits here, as {@link #iconScale}: never below 1. */
        public float largestIconScale = 1f;
        private float shownScale = 1f;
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
                wanted, 1);
        }

        /**
         * As above in an item {@code lines} tall. The Icon size decides the rest: it is held to the
         * largest that fits ({@link AppDeckLayout#largestIconDp}), a page takes the targets that fit
         * at it, and the item as many rows of them as stand in it, at most one a line. {@code wanted}
         * counts the apps of one row.
         */
        public void place(float left, float right, float rowTop, float rowBottom, float toolPx,
                          float gapPx, int pillCells, int leading, int apps, float density, int wanted,
                          int lines) {
            deckTop = rowTop + INSET_DP * density;
            deckBottom = Math.max(deckTop, rowBottom - INSET_DP * density);
            float pillWidth = pillCells > 0 ? pillCells * toolPx + 2f * PILL_PAD_DP * density : 0f;
            pillRight = right;
            pillLeft = right - pillWidth;
            plateLeft = left;
            deckRight = Math.max(left, pillCells > 0 ? pillLeft - gapPx : right);
            this.leading = Math.max(0, leading);
            this.apps = Math.max(0, apps);
            boolean packed = gapDp >= 0;
            float gap = packed ? gapDp : LEAST_GAP_DP;
            float leastTarget = packed ? 0f : COMPACT_TARGET_DP;
            float tallDp = (deckBottom - deckTop) / density;
            // With no container there is no border to stand in from: its padding is the icons'.
            float padDp = container ? PAD_DP : 0f;
            padPx = padDp * density;
            innerPx = Math.max(0f, deckRight - plateLeft - 2f * padPx);
            float airDp = container ? ICON_AIR_DP : BARE_ICON_AIR_DP;
            float roomDp = tallDp - airDp - (reflection ? REFLECTION_ROOM_DP : airDp);
            int across = fullPage ? Integer.MAX_VALUE : this.apps + Math.max(0, arriving) + this.leading;
            if (wanted > 0) across = Math.min(across, wanted + this.leading);
            float mostDp = Math.min(MOST_ICON_SCALE * ICON_DP, roomDp);
            float largestDp = largestDp(mostDp, padDp, packed, gap, leastTarget, across, density);
            largestIconScale = largestDp / ICON_DP;
            float askedDp = ICON_DP * (iconScale > 0f ? iconScale : 1f);
            float iconDp = Math.max(LEAST_ICON_SCALE * ICON_DP, Math.min(largestDp, askedDp));
            shownScale = iconDp / ICON_DP;
            iconDensity = density * shownScale;
            rows = oneLine ? 1 : rowsFor(lines, tallDp, iconDp);
            // A set spacing: the icons stand exactly that far apart, as many as fit, a page's icons
            // centred (spread). The even spread shares the inside among as many whole targets.
            iconGapPx = packed ? gapDp * density : -1f;
            fallbackTargetPx = packed ? com.termux.app.launcher.icon.AppDeckGeometry.diameterPx(iconDensity) + iconGapPx
                : Math.max(leastTarget, iconDp + gap) * density;
            int fit = Math.max(0, fitAcross(iconDp, padDp, packed, gap, leastTarget, density) - this.leading);
            // Not at the icon drawn: that one grows as fewer are chosen, and the way back would close.
            float fullDp = Math.max(LEAST_ICON_SCALE * ICON_DP, Math.min(askedDp,
                largestDp(mostDp, padDp, packed, gap, leastTarget, Integer.MAX_VALUE, density)));
            capacity = Math.max(0, fitAcross(fullDp, padDp, packed, gap, leastTarget, density) - this.leading);
            perRow = wanted <= 0 ? fit : Math.min(wanted, fit);
            perPage = perRow * rows;
            pages = oneLine ? 1 : pageCount(this.apps, perPage);
            if (oneLine) extraPage = false;
            else if (extraPage && this.apps > 0) pages++;
            rowsTop = deckTop;
            rowsPx = Math.max(0f, deckBottom - deckTop);
            iconCentreY = centreY(iconDp * density / 2f, airDp * density, density);
            pageLineY = deckBottom - BORDER_DP * density / 2f;
            radiusPx = RADIUS_DP * density;
            spread(this.apps);
        }

        /**
         * The largest icon, in dp, {@code apps} apps stand at in a row here. Never below today's
         * icon: a row too short for it keeps the icon it always had.
         */
        private float largestDp(float mostDp, float padDp, boolean packed, float gap, float leastTarget,
                                int apps, float density) {
            float innerDp = rowDp(padDp, Float.MAX_VALUE, packed, gap, density);
            float largest = Math.max(ICON_DP, largestIconDp(mostDp, innerDp, gap, leastTarget, apps));
            // A smaller icon keeps wider margins, which may cost the very app it gave up size for:
            // then it gives up none.
            int held = fitAcross(largest, padDp, packed, gap, leastTarget, density);
            return held >= apps ? largest
                : Math.max(ICON_DP, largestIconDp(mostDp, innerDp, gap, leastTarget, held));
        }

        /** How many {@code iconDp} icons stand across the deck, the leading cells' among them. */
        private int fitAcross(float iconDp, float padDp, boolean packed, float gap, float leastTarget, float density) {
            return countAt(rowDp(padDp, iconDp, packed, gap, density), Math.max(leastTarget, iconDp + gap));
        }

        /**
         * The width a row's icons share, in dp, one gap an icon: the deck's inside for the even
         * spread; packed, what the first and last icon's margins leave, the gap after the last
         * counted in. The margin is what a target leaves round an icon {@code iconDp} across, and
         * never less than half the even spread's least gap.
         */
        private float rowDp(float padDp, float iconDp, boolean packed, float gap, float density) {
            float widthDp = (deckRight - plateLeft) / density - 2f * padDp;
            if (!packed) return widthDp;
            float margin = Math.max(LEAST_GAP_DP / 2f, (TARGET_DP - iconDp) / 2f);
            return widthDp - 2f * margin + gap;
        }

        /**
         * The centre line of a deck's one row: its middle, or as far above it as the reflection
         * under an icon of {@code radius} needs, while the icon keeps its air above.
         */
        private float centreY(float radius, float air, float density) {
            float middle = (deckTop + deckBottom) / 2f;
            if (!reflection) return middle;
            return Math.max(Math.min(middle, deckTop + air + radius),
                Math.min(middle, deckBottom - REFLECTION_ROOM_DP * density - radius));
        }

        /** The density the icons are drawn at: {@link #iconDensity}, or {@code density} before the deck is placed. */
        public float iconDensity(float density) {
            return iconDensity > 0f ? iconDensity : density;
        }

        /** The Icon size drawn, as {@link #iconScale}: what was asked for, held to what fits. */
        public float shownScale() {
            return shownScale;
        }

        /** Whether the deck holds nothing: no app, no cell before the apps, no {@link #extraPage}. */
        public boolean isEmpty() {
            return apps + leading == 0 && !extraPage;
        }

        /** The pages of its own apps, before the {@link #extraPage}: none when that is all it has. */
        public int ownPages() {
            return extraPage ? pages - 1 : pages;
        }

        /** The page app {@code index} stands on. */
        public int pageOf(int index) {
            return perPage <= 0 ? 0 : index / perPage;
        }

        /** The slot on its page app {@code index} stands in. */
        public int slotOf(int index) {
            return perPage <= 0 ? 0 : index % perPage;
        }

        /** The index of the first app on {@code page}. */
        public int firstOf(int page) {
            return page * Math.max(1, perPage);
        }

        /** How many apps stand on {@code page}. */
        public int shownOn(int page) {
            return Math.max(0, Math.min(perPage, apps - page * perPage));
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
            cells = perRow <= 0 ? 0 : ownPages() > 1 ? perRow : Math.max(1, Math.min(perRow, shown));
            // A page not yet full fills its rows in order: the rows in use share the height.
            rowsShown = perRow <= 0 || ownPages() > 1 ? rows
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
                && pages == other.pages && apps == other.apps
                && pageLineY == other.pageLineY && rows == other.rows && perRow == other.perRow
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
            apps = other.apps;
            pageLineY = other.pageLineY;
            rows = other.rows;
            perRow = other.perRow;
            rowsShown = other.rowsShown;
            rowsTop = other.rowsTop;
            rowPx = other.rowPx;
            rowsPx = other.rowsPx;
            radiusPx = other.radiusPx;
            iconDensity = other.iconDensity;
            shownScale = other.shownScale;
            iconScale = other.iconScale;
            gapDp = other.gapDp;
            container = other.container;
            reflection = other.reflection;
            fullPage = other.fullPage;
            extraPage = other.extraPage;
            largestIconScale = other.largestIconScale;
            iconGapPx = other.iconGapPx;
            slotsLeft = other.slotsLeft;
        }

        /** The tools pill's vertical centre: its capsule spans the deck's top to bottom. */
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

        /**
         * How far the page line's ends stand in from the deck's: past its corners, where the bottom
         * border runs straight, and in a narrow deck of mostly corner a quarter of its width.
         */
        private float pageLineInset() {
            return Math.min(radiusPx, plateWidth() / 4f);
        }

        /** The page line's left end. */
        public float pageLineLeft() {
            return plateLeft + pageLineInset();
        }

        /** One page's stretch of the line: the line shared evenly among the {@link #pages}. */
        public float pageStretch() {
            return (plateWidth() - 2f * pageLineInset()) / Math.max(1, pages);
        }

        /** Where the lit stretch's left stands at page position {@code pagePos}: it travels with the swipe. */
        public float litLeft(float pagePos) {
            return pageLineLeft() + pagePos * pageStretch();
        }
    }
}
