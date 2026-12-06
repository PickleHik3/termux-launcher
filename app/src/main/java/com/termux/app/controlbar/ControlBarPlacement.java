package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where the control bar stands (#424, #427), pure, the one owner of its bottom number: the bar sits
 * on the accessory stack (the keyboard, when it is up), and on Android's navigation (the gesture
 * area, or the three buttons) wherever the stack does not already reach over it. The tiling
 * desktop's Workspaces end above the bar (beside the rail) by layout, so they read this number only
 * through the bar.
 *
 * <p>The stack's drawn top is the stack's own number: the stack stays laid out as tall as the
 * keyboard-up stack while the keyboard is down, and its one writer translates it down
 * ({@code StackScene#keyboardTranslationPx}, written as the container's translation). The bar is laid
 * out at the rest's answer ({@link #settledBottomPx}) and, on every frame the stack is drawn, moved
 * by {@link #rideTyPx} from that same translation, so it rides on the keyboard with no lag and
 * nothing is laid out while the keyboard moves.
 */
public final class ControlBarPlacement {

    /** One row's height, in dp. */
    public static final float ROW_DP = 44f;
    /** The card's padding above the top row and below the bottom one, in dp. */
    public static final float PAD_DP = 4f;
    /** The bottom row's height on Home, in dp: the tools' row, with room for the app deck. */
    public static final float HOME_BOTTOM_ROW_DP = 68f;
    /** The bottom row's height on a Workspace, in dp. */
    public static final float WORKSPACE_BOTTOM_ROW_DP = 52f;
    /** Home's two-row bar: its padding and both rows, in dp (120). */
    public static final float HOME_HEIGHT_DP = 2 * PAD_DP + ROW_DP + HOME_BOTTOM_ROW_DP;
    /** A Workspace's two-row bar: its padding and both rows, in dp (104). */
    public static final float WORKSPACE_HEIGHT_DP = 2 * PAD_DP + ROW_DP + WORKSPACE_BOTTOM_ROW_DP;
    /**
     * The margin's default, in dp: the air between the bar and the screen's sides and what it
     * stands on. The bar's margin is the one Margin (#499), so its default is the Gap's.
     */
    public static final int DEFAULT_MARGIN_DP =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.DEFAULT_VALUE_TERL_WINDOWS_GAP;
    /** The margin's range, in dp ({@code windows.gap}, the one Margin). */
    public static final int MIN_MARGIN_DP =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MIN_TERL_WINDOWS_GAP;
    public static final int MAX_MARGIN_DP =
        com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MAX_TERL_WINDOWS_GAP;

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

    /** The top row's height, in dp: where you are and the marks; the same in every place. */
    public static float topRowDp() {
        return ROW_DP;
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

    /**
     * Where the marks start in their span from {@code spanFrom}, from cell
     * {@code marksFirstCell}, after Home's badge, which ends at {@code badgeRightPx} (NaN: none)
     * and whose span ends at cell {@code badgeEndCell}: one pill gap {@code gapPx} after the badge,
     * so a badge narrower than its span (the house, its label hidden) leaves no hole before them.
     * Only when the two spans meet and the badge leaves room to reclaim: anything the layout puts
     * between them keeps its room, and marks already a gap or less off the badge keep their span.
     */
    public static float marksAfterBadgePx(float spanFrom, int marksFirstCell,
                                          int badgeEndCell, float badgeRightPx, float gapPx) {
        if (Float.isNaN(badgeRightPx) || badgeEndCell != marksFirstCell || badgeRightPx + gapPx >= spanFrom) {
            return spanFrom;
        }
        return badgeRightPx + gapPx;
    }

    /** The bottom row's height of a two-row bar in {@code place}, in dp. */
    public static float bottomRowDp(@NonNull Place place) {
        return place == Place.HOME ? HOME_BOTTOM_ROW_DP : WORKSPACE_BOTTOM_ROW_DP;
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
     * The bar's margin in dp: the one Margin (#499), the same number the windows keep between
     * them, inside its range; {@link #DEFAULT_MARGIN_DP} without preferences.
     */
    public static int marginDp(
            @Nullable com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences) {
        return clampMarginDp(preferences == null ? DEFAULT_MARGIN_DP : preferences.getTerlMarginDp());
    }

    /**
     * The margin the bar itself keeps, in dp: Docked (the Dock card's Form) runs it flush to the
     * screen's sides and bottom, square at rest, whatever Margin says; Floating keeps Margin's air.
     * Margin alone still sets the gap round the windows.
     */
    public static int barMarginDp(boolean docked, int marginDp) {
        return docked ? 0 : clampMarginDp(marginDp);
    }

    /**
     * Whether a margin stands the bar flush: full width, on Android's navigation, with square
     * bottom corners.
     */
    public static boolean flush(int marginDp) {
        return clampMarginDp(marginDp) == 0;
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
     * The A–Z letters' row in the card, in dp: Home's A–Z placed at the bottom under Terl joins
     * the bar's glass as a row under its tools (Terl decisions 2026-11-28), inside its padding.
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
        return thicknessDp(form, place, azRow, statusInDock, 0f);
    }

    /**
     * {@link #thicknessDp(ControlBarForm, Place, boolean, boolean)} with the Dock layout's button
     * rows shown ({@code buttonRowsDp}, {@link DockButtonRows#heightDp}): a row's form grows by
     * them; a rail shows none yet and keeps its width. The one owner of the Dock's height: the
     * morph, the layout and the pages' room all read it here.
     */
    public static float thicknessDp(@NonNull ControlBarForm form, @NonNull Place place,
                                    boolean azRow, boolean statusInDock, float buttonRowsDp) {
        return rowsDp(form, place, azRow, statusInDock) + buttonRowsDp(form, buttonRowsDp);
    }

    /**
     * {@link #thicknessDp(ControlBarForm, Place, boolean, boolean, float)} for the layout in
     * front: {@code layoutDp} is its whole thickness when it is placed on its grid or is empty
     * ({@link DockButtonRows#layoutDp}, 0 for no Dock), NaN when it keeps the fixed rows. A rail
     * keeps today's rail for every layout.
     */
    public static float thicknessDp(@NonNull ControlBarForm form, @NonNull Place place,
                                    boolean azRow, boolean statusInDock, float buttonRowsDp,
                                    float layoutDp) {
        if (!form.isRail() && !Float.isNaN(layoutDp)) return Math.max(0f, layoutDp);
        return thicknessDp(form, place, azRow, statusInDock, buttonRowsDp);
    }

    /** What button rows {@code buttonRowsDp} tall add to {@code form}: nothing on a rail. */
    public static float buttonRowsDp(@NonNull ControlBarForm form, float buttonRowsDp) {
        return form.isRail() ? 0f : Math.max(0f, buttonRowsDp);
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
     * the layout rule alone does not see): the windows shrink above the lifted bar and edit mode's
     * strip (decided 2026-11-28, reversing the clip), laid out once on entering and once on
     * leaving. Standing on the stack (a rail, or full screen) they end at the bar's settled bottom
     * ({@code settledBottomPx}); edit mode lifts only a row.
     */
    public static int workspacesBottomPx(boolean standOnStack, int settledBottomPx, int editLiftPx) {
        return standOnStack ? Math.max(0, settledBottomPx) : Math.max(0, editLiftPx);
    }

    /**
     * The bar's bottom margin over the accessory stack's top.
     *
     * @param navigationPx how far Android's navigation reaches up from the screen's bottom
     * @param stackPx the accessory stack's height under the bar (0 when it is gone)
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
     * How far a stack {@code heightPx} tall keeps room above what it draws: the top of its highest
     * shown content, the rows over the keyboard ({@code rowsTopPx}) or the keyboard's column
     * ({@code keyboardTopPx}), each in the stack's own coordinates as drawn
     * ({@link StackDrawnTop}) and negative when not shown, held inside the stack. Rows drawn at or
     * below the keyboard's top are under it (Home's keyboard cover), so the bar stands on the
     * keyboard and never on their room. 0 when nothing is shown, so the bar stands on the stack's
     * top. Read on every frame the bar rides: it allocates nothing.
     */
    public static int emptyTopPx(int heightPx, int rowsTopPx, int keyboardTopPx) {
        int top = rowsTopPx < 0 ? keyboardTopPx
            : keyboardTopPx < 0 ? rowsTopPx : Math.min(rowsTopPx, keyboardTopPx);
        if (top < 0) return 0;
        return Math.min(Math.max(0, heightPx), top);
    }

    /**
     * How far down from the window's top the top status bar's band reaches (#492), px: the bar's
     * top ({@link StatusPlacement#topBarTopPx}), its height and the same gap again below it; 0
     * when status is not on top. Read once per place or insets change, never per frame.
     */
    public static int statusTopBandPx(boolean statusOnTop, int statusBarPx, int cutoutBottomPx, float density) {
        if (!statusOnTop) return 0;
        return StatusPlacement.topBarTopPx(statusBarPx, cutoutBottomPx, density)
            + StatusPlacement.topBarHeightPx(density) + Math.round(StatusPlacement.TOP_GAP_DP * density);
    }

    /**
     * A Home page's top inset with the top status bar's band ({@link #statusTopBandPx}) over it:
     * its own inset, or, where the band reaches further below the page's top
     * ({@code pageTopInWindowPx}), down to the band, so every widget keeps its cell and nothing
     * sits under the bar. With no band it is exactly its own.
     */
    public static int homeTopInsetPx(int ownInsetPx, int statusBandPx, int pageTopInWindowPx) {
        int own = Math.max(0, ownInsetPx);
        if (statusBandPx <= 0) return own;
        return Math.max(own, statusBandPx - Math.max(0, pageTopInWindowPx));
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
