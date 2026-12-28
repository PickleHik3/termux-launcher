package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where the control bar stands (#424, #427), pure, the one owner of its bottom number: the bar sits
 * on the keyboard's container (the keyboard, when it is up), and on Android's navigation (the gesture
 * area, or the three buttons) wherever the stack does not already reach over it. The tiling
 * desktop's Workspaces end above the bar (beside the rail) by layout, so they read this number only
 * through the bar.
 *
 * <p>The container's drawn top is its own number: it stays laid out as tall as with the keyboard
 * up while the keyboard is down, and its one writer translates it down
 * ({@code KeyboardScene#keyboardTranslationPx}, written as the container's translation). The bar is laid
 * out at the rest's answer ({@link #settledBottomPx}) and, on every frame the stack is drawn, moved
 * by {@link #rideTyPx} from that same translation, so it rides on the keyboard with no lag and
 * nothing is laid out while the keyboard moves.
 */
public final class ControlBarPlacement {

    /** One row's height, in dp: a Workspace's top row, the one-row bar's row and the rail's. */
    public static final float ROW_DP = 44f;
    /**
     * The inside air, dp: the one gap between a bar's edge and what it holds, the same on all four
     * sides, in the Dock and the rail alike (spec one-bar-geometry-2026-12-13). The top bar is its
     * row and keeps none: its items stand only their own air ({@link DockButtonRows#ITEM_AIR_DP})
     * from its edges ({@link StatusPlacement#topBarHeightPx}). Every piece's corner is the card's
     * less the air it stands in from the card's edge ({@link #pieceCornerPx}).
     */
    public static final float INSIDE_AIR_DP = 4f;
    /** The card's padding above the top row and below the bottom one, in dp: the inside air. */
    public static final float PAD_DP = INSIDE_AIR_DP;

    /**
     * The corner every piece inside a bar wears, px, on all four corners wherever it stands: the
     * card's corner less the inside air, at least {@link
     * com.termux.app.chrome.ConcentricCorner#MIN_RADIUS_DP}, at most half the piece's height
     * ({@code pieceAcrossPx}). A piece inside a piece takes its parent's corner less their gap
     * ({@link com.termux.app.chrome.ConcentricCorner#radiusPx}).
     */
    public static float pieceCornerPx(float cardCornerPx, float pieceAcrossPx, float density) {
        return pieceCornerPx(cardCornerPx, pieceAcrossPx, INSIDE_AIR_DP * density, density);
    }

    /**
     * {@link #pieceCornerPx(float, float, float)} for pieces standing {@code airPx} in from the
     * card's edge: the top bar's, at their own air ({@link DockButtonRows#ITEM_AIR_DP}).
     */
    public static float pieceCornerPx(float cardCornerPx, float pieceAcrossPx, float airPx, float density) {
        return com.termux.app.chrome.ConcentricCorner.radiusPx(cardCornerPx, airPx, pieceAcrossPx, density);
    }
    /** The bottom row's height on Home, in dp: the tools' row, with room for the app deck. */
    public static final float HOME_BOTTOM_ROW_DP = 68f;
    /** The bottom row's height on a Workspace, in dp. */
    public static final float WORKSPACE_BOTTOM_ROW_DP = 52f;
    /**
     * Home's top row, in dp (32): a line of status items, as tall as their least height
     * ({@link DockBands#STATUS_DP}), the one owner of a line's height; the items keep their air
     * inside it.
     */
    public static final float HOME_TOP_ROW_DP = DockBands.STATUS_DP;
    /** Home's two-row bar: its padding and both rows, in dp (108). */
    public static final float HOME_HEIGHT_DP = 2 * PAD_DP + HOME_TOP_ROW_DP + HOME_BOTTOM_ROW_DP;
    /** A Workspace's two-row bar: its padding and both rows, in dp (104). */
    public static final float WORKSPACE_HEIGHT_DP = 2 * PAD_DP + ROW_DP + WORKSPACE_BOTTOM_ROW_DP;
    /**
     * The margin's default, in dp: the air between the bar and the screen's sides and what it
     * stands on. The bar's margin is the one Margin (#499), so its default is the Gap's.
     */
    public static final int DEFAULT_MARGIN_DP =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TRMX_WINDOWS_GAP;
    /** The margin's range, in dp ({@code windows.gap}, the one Margin). */
    public static final int MIN_MARGIN_DP =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_WINDOWS_GAP;
    public static final int MAX_MARGIN_DP =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_WINDOWS_GAP;

    /** One row and its padding, in dp: the one-row bar's height and the rail's width. */
    public static final float ONE_ROW_DP = ROW_DP + 2 * PAD_DP;

    private ControlBarPlacement() {}

    /** The place the bar stands for: its two rows are taller on Home than on a Workspace. */
    public enum Place {
        HOME,
        WORKSPACE;

        public static Place of(boolean home) {
            return home ? HOME : WORKSPACE;
        }
    }

    /**
     * The top row's height in {@code place}, in dp: where you are and the marks. Home's fits its
     * status pill ({@link #HOME_TOP_ROW_DP}); a Workspace's is a row.
     */
    public static float topRowDp(@NonNull Place place) {
        return place == Place.HOME ? HOME_TOP_ROW_DP : ROW_DP;
    }

    /**
     * How far a part {@code acrossPx} tall stands from the card's edge when it is centred in a row
     * {@code rowPx} tall under the card's {@code padPx}: its gap to the top or bottom edge, and the
     * inset a line keeps at the end that part stands at, so the part is as far from the side as from
     * the top (and its corner is concentric, {@code ConcentricCorner}).
     */
    public static float edgeGapPx(float padPx, float rowPx, float acrossPx) {
        return padPx + Math.max(0f, rowPx - acrossPx) / 2f;
    }

    /** The side the rail stands down in landscape ({@code bar.rail_side}). */
    public enum RailSide {
        RIGHT,
        LEFT;

        /** The stored value, read leniently: anything but {@code left} is the right side. */
        @NonNull
        public static RailSide fromPreference(@Nullable String value) {
            return "left".equals(value) ? LEFT : RIGHT;
        }
    }

    /** {@code marginDp} held inside its range. */
    public static int clampMarginDp(int marginDp) {
        return Math.max(MIN_MARGIN_DP, Math.min(MAX_MARGIN_DP, marginDp));
    }

    /**
     * The bar's margin in dp: the one Margin (#499), the same number the panes keep between
     * them, inside its range; {@link #DEFAULT_MARGIN_DP} without preferences.
     */
    public static int marginDp(
            @Nullable com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences) {
        return clampMarginDp(preferences == null ? DEFAULT_MARGIN_DP : preferences.getTrmxMarginDp());
    }

    /**
     * The margin the bar itself keeps, in dp: Docked (Global's Form) runs it flush to the screen's
     * edges, square on the screen's side, whatever Margin says; Floating keeps Margin's air.
     * Margin alone still sets the gap round the panes.
     */
    public static int barMarginDp(boolean docked, int marginDp) {
        return docked ? 0 : clampMarginDp(marginDp);
    }

    /**
     * The screen edge a bar stands flush against, its corners there square: only Docked is flush
     * (spec one-bar-geometry-2026-12-13), Margin 0 never is. A row stands on the bottom, a rail on
     * its side, the top bar on the top.
     */
    public enum FlushEdge {
        NONE,
        BOTTOM,
        LEFT,
        RIGHT,
        TOP;

        /** The Dock's edge: none Floating; Docked, the bottom for a row, the rail's side for a rail. */
        @NonNull
        public static FlushEdge ofDock(boolean docked, boolean rail, @NonNull RailSide side) {
            if (!docked) return NONE;
            if (!rail) return BOTTOM;
            return side == RailSide.LEFT ? LEFT : RIGHT;
        }

        /** The top bar's edge: the top when Docked, else none. */
        @NonNull
        public static FlushEdge ofTopBar(boolean docked) {
            return docked ? TOP : NONE;
        }

        /**
         * Zeroes the corners on this edge in {@code radii}, as {@link android.graphics.Path}'s
         * round rect takes them (top-left, top-right, bottom-right, bottom-left, x then y).
         */
        public void squareIn(@NonNull float[] radii) {
            switch (this) {
                case BOTTOM: java.util.Arrays.fill(radii, 4, 8, 0f); break;
                case TOP: java.util.Arrays.fill(radii, 0, 4, 0f); break;
                case LEFT:
                    radii[0] = radii[1] = 0f;
                    radii[6] = radii[7] = 0f;
                    break;
                case RIGHT: java.util.Arrays.fill(radii, 2, 6, 0f); break;
                default: break;
            }
        }
    }

    /**
     * How thick {@code form} stands in {@code place}: the rows' height, or the rail's width, in dp.
     * Only two rows depend on the place; one row and the rail are one row and its padding.
     */
    public static float thicknessDp(@NonNull ControlBarForm form, @NonNull Place place) {
        if (form != ControlBarForm.TWO_ROWS) return ONE_ROW_DP;
        return place == Place.HOME ? HOME_HEIGHT_DP : WORKSPACE_HEIGHT_DP;
    }

    /**
     * The A–Z letters' row in the card, in dp: Home's A–Z placed at the bottom under Trmx joins
     * the bar's glass as a row under its tools (Trmx decisions 2026-11-28), inside its padding.
     */
    public static final float AZ_ROW_DP = 24f;

    /**
     * How thick {@code form} stands when it carries Home's A–Z as a row of its card
     * ({@code azRow}): a row's form grows by the letters' row; a rail never carries it.
     */
    public static float thicknessDp(@NonNull ControlBarForm form, @NonNull Place place,
                                    boolean azRow) {
        return thicknessDp(form, place, azRow, true);
    }

    /**
     * {@link #thicknessDp(ControlBarForm, Place, boolean)} with status's place (#492): a two-row
     * Home dock without status in it is its app row alone
     * ({@link StatusPlacement#homeDockThicknessDp}). Home's one row (the keyboard up) is that app
     * row too: the top row folds away and the app row stays as it is ({@link ControlBarFold}).
     * Every other form and place is untouched.
     */
    public static float thicknessDp(@NonNull ControlBarForm form, @NonNull Place place,
                                    boolean azRow, boolean statusInDock) {
        return rowsDp(form, place, azRow, statusInDock);
    }

    /**
     * {@link #thicknessDp(ControlBarForm, Place, boolean, boolean)} for the layout in front:
     * {@code layoutDp} is its whole thickness on its grid ({@link DockButtonRows#layoutDp}, 0 for
     * no Dock), a rail's included (as thick as its columns); NaN answers the form's own number,
     * for a caller with no layout to ask. The one owner of the Dock's height: the morph, the
     * layout and the pages' room all read it here.
     */
    public static float thicknessDp(@NonNull ControlBarForm form, @NonNull Place place,
                                    boolean azRow, boolean statusInDock, float layoutDp) {
        if (!Float.isNaN(layoutDp)) return Math.max(0f, layoutDp);
        return thicknessDp(form, place, azRow, statusInDock);
    }

    private static float rowsDp(@NonNull ControlBarForm form, @NonNull Place place,
                                boolean azRow, boolean statusInDock) {
        float rows;
        if (form == ControlBarForm.TWO_ROWS && place == Place.HOME) {
            rows = StatusPlacement.homeDockThicknessDp(statusInDock);
        } else if (form == ControlBarForm.ONE_ROW && place == Place.HOME) {
            rows = StatusPlacement.homeDockThicknessDp(false);
        } else {
            rows = thicknessDp(form, place);
        }
        return rows + (carriesAzRow(form, azRow) ? AZ_ROW_DP : 0f);
    }

    /** Whether {@code form} carries the letters' row it is asked to: a rail stands on a side, never. */
    public static boolean carriesAzRow(@NonNull ControlBarForm form, boolean azRow) {
        return azRow && !form.isRail();
    }

    /**
     * How tall the stack stands drawn above the screen's bottom: its laid-out height less how far
     * its writer translates it down (negative: lifted, as the phone's keyboard lifts it).
     */
    public static float drawnStackPx(int laidOutStackPx, float translationPx) {
        return Math.max(0f, Math.max(0, laidOutStackPx) - translationPx);
    }

    /**
     * What a stack laid out {@code drawnStackPx} tall shows, with the launcher keyboard its top:
     * nothing while the keyboard's drawn bottom ({@code keyboardBottomPx}, its cut counted) is not
     * below its drawn top ({@code keyboardTopPx}), both in the stack's coordinates; all of it
     * otherwise, and when either is unknown (-1).
     */
    public static float stackShownPx(float drawnStackPx, int keyboardTopPx, int keyboardBottomPx) {
        boolean cutWhole = keyboardTopPx >= 0 && keyboardBottomPx >= 0 && keyboardBottomPx <= keyboardTopPx;
        return cutWhole ? 0f : drawnStackPx;
    }

    /**
     * How far a Docked Dock's card runs on below the bar, px: over all that lies between the bar's
     * bottom ({@code barBottomAbovePx}) and the stack drawn under it ({@code drawnStackPx}), both
     * above the screen's bottom. At rest with the keyboard down that is the strip under Android's
     * navigation, so the card reaches the screen's edge; as the keyboard rises into the strip it
     * shrinks to nothing. 0 off the bottom edge, and over the keyboard's peek card, which runs
     * under the navigation itself.
     */
    public static int footPx(@NonNull FlushEdge edge, boolean peekUnder, float barBottomAbovePx,
                             float drawnStackPx) {
        return footPx(edge, peekUnder, false, barBottomAbovePx, drawnStackPx);
    }

    /**
     * {@link #footPx(FlushEdge, boolean, float, float)}; where the bar's glass is the sheet behind
     * the keyboard ({@code sheetBehind}, {@link DockedSheet#sheetBehindKeyboard}) the card runs on
     * to the screen's edge on every frame, behind the keyboard and the peek card alike, so the
     * strip under the pill never empties while the keyboard slides.
     */
    public static int footPx(@NonNull FlushEdge edge, boolean peekUnder, boolean sheetBehind,
                             float barBottomAbovePx, float drawnStackPx) {
        if (edge != FlushEdge.BOTTOM) return 0;
        if (sheetBehind) return Math.max(0, Math.round(barBottomAbovePx));
        if (peekUnder) return 0;
        return Math.max(0, Math.round(barBottomAbovePx - Math.max(0f, drawnStackPx)));
    }

    /**
     * How far a Docked rail's card runs on past the bar to the screen's edge, px: over the camera's
     * room there, which the rail's buttons stand clear of ({@code edgeMarginPx} in the host, whose own
     * edge is {@code hostEdgeGapPx} in from the screen's). 0 off a side edge, and where Android's
     * buttons stand on that side ({@code navigationPx}), which draw their own ground.
     */
    public static int sideFootPx(@NonNull FlushEdge edge, int navigationPx, int edgeMarginPx,
                                 int hostEdgeGapPx) {
        if (edge != FlushEdge.LEFT && edge != FlushEdge.RIGHT || navigationPx > 0) return 0;
        return Math.max(0, edgeMarginPx) + Math.max(0, hostEdgeGapPx);
    }

    /** The bar's bottom above the screen's bottom on a stack drawn {@code drawnStackPx} tall. */
    public static float bottomAbovePx(int navigationPx, float drawnStackPx, int gapPx) {
        float stack = Math.max(0f, drawnStackPx);
        return stack + Math.max(0, gapPx) + Math.max(0f, Math.max(0, navigationPx) - stack);
    }

    /**
     * Where the bar is laid out: its bottom margin over the screen's bottom on the stack at its
     * rest ({@code restTranslationPx}, the stack's writer's translation at rest: the down
     * keyboard's share, else 0).
     */
    public static int settledBottomPx(int navigationPx, int laidOutStackPx, float restTranslationPx,
                                      int gapPx) {
        return Math.round(bottomAbovePx(navigationPx, drawnStackPx(laidOutStackPx, restTranslationPx),
            gapPx));
    }

    /**
     * How far below the host's bottom Android's keyboard is on a frame it is still coming up: the
     * window is laid out for all of it, and {@code -imeLiftPx} of it have yet to arrive. What the
     * stack, drawn {@code translationPx} down, still stands above the host's bottom comes off first.
     */
    public static float imeBelowPx(int laidOutStackPx, float translationPx, float imeLiftPx) {
        return Math.max(0f, Math.min(-imeLiftPx, translationPx - Math.max(0, laidOutStackPx)));
    }

    /**
     * The stack's translation with Android's keyboard going away under it: the window is laid out
     * without that keyboard, and {@code imeLiftPx} of it still show above the host's bottom.
     */
    public static float onImeTranslationPx(int laidOutStackPx, float translationPx, float imeLiftPx) {
        return imeLiftPx <= 0f ? translationPx
            : Math.min(translationPx, Math.max(0, laidOutStackPx) - imeLiftPx);
    }

    /**
     * The bar's translation as drawn: its ride on the stack ({@link #rideTyPx}), the full-screen
     * raise, less edit mode's lift. The one formula the bar writes and what reads its place uses.
     */
    public static float drawnTyPx(float rideTyPx, float raiseOffsetPx, float editLiftPx) {
        return rideTyPx + raiseOffsetPx - editLiftPx;
    }

    /**
     * The bar's translation on a frame whose stack is translated {@code translationPx}: from where it
     * is laid out ({@code laidOutBottomPx} above the screen's bottom) to where that stack carries
     * it. 0 at the rest it was laid out for.
     */
    public static float rideTyPx(int laidOutBottomPx, int navigationPx, int laidOutStackPx,
                                 float translationPx, int gapPx) {
        return laidOutBottomPx - bottomAbovePx(navigationPx, drawnStackPx(laidOutStackPx,
            translationPx), gapPx);
    }

    /**
     * The camera's keep-out on the rail's edge: Automatic keeps what Android reports and the room
     * around it ({@code cutout.inset}); Custom keeps that room even where Android reports nothing;
     * Off keeps nothing.
     *
     * @param cutoutPx how far Android's cutout reaches in from that edge
     */
    public static int cutoutClearPx(boolean off, boolean custom, int cutoutPx, int roomPx) {
        if (off) return 0;
        int cutout = Math.max(0, cutoutPx);
        int room = Math.max(0, roomPx);
        if (cutout > 0) return cutout + room;
        return custom ? room : 0;
    }

    /**
     * The rail's margin from its screen edge: its own air, plus whatever of Android's navigation
     * and the camera's keep-out that edge holds which the host does not already stand clear of.
     *
     * @param navigationPx Android's navigation on that edge (three buttons in landscape)
     * @param hostEdgeGapPx how far the host's edge already stands in from the screen's
     */
    public static int railEdgeMarginPx(int sidePx, int navigationPx, int cutoutClearPx,
                                       int hostEdgeGapPx) {
        int keepOut = Math.max(Math.max(0, navigationPx), Math.max(0, cutoutClearPx));
        return Math.max(0, sidePx) + Math.max(0, keepOut - Math.max(0, hostEdgeGapPx));
    }

    /**
     * The Workspaces' bottom margin in the pages host. Above a row they end on the bar's top, and
     * as far again as edit mode lifts the bar ({@code editLiftPx}, a translation of the bar that
     * the layout rule alone does not see): the panes shrink above the lifted bar and edit mode's
     * strip (decided 2026-11-28, reversing the clip), laid out once on entering and once on
     * leaving. Standing on the stack (a rail, or full screen) they end at the bar's settled bottom
     * ({@code settledBottomPx}); edit mode lifts only a row.
     */
    public static int workspacesBottomPx(boolean standOnStack, int settledBottomPx, int editLiftPx) {
        return standOnStack ? Math.max(0, settledBottomPx) : Math.max(0, editLiftPx);
    }

    /**
     * The bar's bottom margin over the keyboard container's top.
     *
     * @param navigationPx how far Android's navigation reaches up from the screen's bottom
     * @param stackPx the keyboard container's height under the bar (0 when it is gone)
     * @param gapPx the bar's own air below it
     */
    public static int bottomGapPx(int navigationPx, int stackPx, int gapPx) {
        return Math.max(0, gapPx) + Math.max(0, Math.max(0, navigationPx) - Math.max(0, stackPx));
    }

    /**
     * How far the bar's top stands above the screen's bottom: the stack, the bar's bottom gap
     * ({@link #bottomGapPx}) and the bar. A page under the bar (Home's grid, any wall page) ends
     * at least this far up, so nothing tappable lies under it.
     */
    public static int topInsetPx(int navigationPx, int stackPx, int gapPx, int heightPx) {
        return Math.max(0, stackPx) + bottomGapPx(navigationPx, stackPx, gapPx) + Math.max(0, heightPx);
    }

    /**
     * How far down from the window's top the top status bar's band reaches (#492), px: the bar's
     * top ({@link StatusPlacement#topBarTopPx}), its height ({@code barDp}, {@link
     * StatusPlacement#topBarDp}) and the same gap again below it; 0 when status is not on top. Read
     * once per place, insets or top row change, never per frame.
     */
    public static int statusTopBandPx(boolean statusOnTop, int statusBarPx, int cutoutBottomPx, float barDp,
                                      float density) {
        return statusTopBandPx(statusOnTop, false, false, statusBarPx, cutoutBottomPx, barDp, density);
    }

    /**
     * As {@link #statusTopBandPx(boolean, int, int, float, float)}, for a bar that is {@code docked}:
     * it stands straight under Android's status bar ({@link TopStatusBar#dockedInsetPx}), no gap above;
     * and for one that {@code rises} past the camera in Full screen, either form stands under no cutout.
     */
    public static int statusTopBandPx(boolean statusOnTop, boolean docked, boolean rises, int statusBarPx,
                                      int cutoutBottomPx, float barDp, float density) {
        if (!statusOnTop) return 0;
        int cutout = TopBarCamera.cutoutUnderPx(rises, cutoutBottomPx);
        int top = docked ? TopStatusBar.dockedInsetPx(statusBarPx, cutout, rises, density)
            : StatusPlacement.topBarTopPx(statusBarPx, cutout, density);
        return top + StatusPlacement.topBarHeightPx(barDp, density) + Math.round(StatusPlacement.TOP_GAP_DP * density);
    }

    /**
     * A Home page's top inset with the top status bar's band ({@link #statusTopBandPx}) over it:
     * what the band reaches below the page's top ({@code pageTopInWindowPx}), so every widget
     * keeps its cell and nothing sits under the bar. With no band it is 0.
     */
    public static int homeTopInsetPx(int statusBandPx, int pageTopInWindowPx) {
        if (statusBandPx <= 0) return 0;
        return Math.max(0, statusBandPx - Math.max(0, pageTopInWindowPx));
    }

    /** A page's bottom inset {@code pageInsetPx} with the bar standing in it: never under the bar. */
    public static int pageInsetPx(int pageInsetPx, int barTopInsetPx) {
        return Math.max(Math.max(0, pageInsetPx), Math.max(0, barTopInsetPx));
    }

    /**
     * The bar's top above the screen's bottom on a stack reaching {@code stackPx} above it, in the
     * form it wears on a rest with the keyboard up or down ({@code keyboardUp}): the form the bar
     * is going to, not the one a fall still holds until the keyboard reports down.
     */
    public interface BarTop {
        int abovePx(int stackPx, boolean keyboardUp);
    }

    /**
     * Where a wall page under a row-form bar ends above the wall's bottom: its own inset
     * ({@link com.termux.app.place.PageRoom#wallInsetPx}, its room plus the band Android's
     * navigation keeps) and never under the bar. The bar is read on that same inset, the stack
     * counted from the screen's bottom as the bar itself stands on it: read on the room alone, an
     * up keyboard's stack came out the kept band short and the page ended that far under the bar
     * (emulator, 12-03: the Assistant's composer under the bar's foot).
     */
    public static int wallPageInsetPx(int roomPx, int keptBandPx, boolean keyboardUp,
                                      @NonNull BarTop bar) {
        int inset = com.termux.app.place.PageRoom.wallInsetPx(roomPx, keptBandPx);
        return pageInsetPx(inset, bar.abovePx(inset, keyboardUp));
    }
}
