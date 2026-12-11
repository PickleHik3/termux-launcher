package com.termux.app.editmode;

import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The Dock as Arrange's board (spec "Arrange: the Dock as a board"): what edit mode needs from the
 * Dock's things to stand the live Dock under the bar at full size and draw the board over it. The
 * Dock's provider implements it; edit mode finds it among its providers.
 */
public interface DockBoard {

    int TOOL_NONE = 0;
    /** A drag across the board's cells makes a group; the tool ends with the drag. */
    int TOOL_GROUP = 1;
    /** A tap on a line between two cells puts a divider there or takes it away; it stays on. */
    int TOOL_DIVIDER = 2;

    /** The tool that is on: {@link #TOOL_NONE}, {@link #TOOL_GROUP} or {@link #TOOL_DIVIDER}. */
    default int tool() {
        return TOOL_NONE;
    }

    default void setTool(int tool) { }

    /** The bin that stands in the bar's place while an item is carried. */
    interface Bin {
        /** An item is picked up ({@code carrying}) or let go. */
        void onCarry(boolean carrying);

        /** The bin's rectangle in the desktop's own screen px, or null while there is none. */
        @Nullable RectF binRect();

        /** The finger came over the bin or left it. */
        void onBinHover(boolean over);

        /**
         * The carried item stands at {@code screen} (screen px; null: none) with {@code label}, drawn
         * by the host above its own ground, which would hide it outside the board; {@code refused}
         * says the drop would be refused.
         */
        default void onGhost(@Nullable RectF screen, @NonNull String label, boolean refused) {
        }

        /**
         * The carried item's own picture (the Dock's drawing of it), shown as the ghost; null once
         * the carry ends, when the host lets go of it before it is recycled.
         */
        default void onGhostPicture(@Nullable android.graphics.Bitmap picture) {
        }

        /** Why the carried item's drop is refused, said beside the ghost above the stage; null when nothing is. */
        default void onWords(@Nullable String words) {
        }
    }

    /** {@link #linkState}: the layout in front has no link (Home), follows Terminal's, or stands on its own. */
    int LINK_NONE = -1;
    int LINK_OFF = 0;
    int LINK_ON = 1;

    /** Whether Linux apps' layout follows Terminal's, for the head's link; {@link #LINK_NONE} on Home. */
    default int linkState() {
        return LINK_NONE;
    }

    /** A tap on the head's link: unlinks at once, or asks before linking. */
    default void tapLink() {
    }

    /** The rows' height in the layout in front, dp, for the Grid row. */
    default int rowHeightDp() {
        return 0;
    }

    /** Whether the Row height stepper can step by {@code by}. */
    default boolean canStepRowHeight(int by) {
        return false;
    }

    /** One step of the Row height stepper. */
    default void stepRowHeight(int by) { }

    /** The head's Reset: asks, then puts the layout in front back to how the Dock came. */
    default void askReset() {
    }

    /**
     * Fills {@code holder} with the rows that end the Layout tab (the extra keys card while it is
     * offered, then Copy as terl.conf). Called on every refresh: it builds
     * again only when what it shows changed.
     */
    default void layoutFooter(@NonNull android.view.ViewGroup holder) {
    }

    /**
     * The sub-page open in the sheet, by its title ("Replace", "Tap", "Swipe up"), or null with
     * none: the table stands under a back arrow and its tiles fill the selected item's slot.
     */
    @Nullable
    default String subPage() {
        return null;
    }

    /** The sub-page's back arrow: the item's form comes back. */
    default void closeSubPage() {
    }

    /** The Dock's rect in the desktop's screen px (left, top, right, bottom) into {@code out}; false with no Dock laid out. */
    boolean dockRect(@NonNull int[] out);

    /** Arrange begins ({@code on}: the board is drawn, carries hand their bin to {@code bin}) or ends. */
    void arrange(boolean on, @Nullable Bin bin);

    /** The shell's transform now (the one mapper's numbers), so the board is drawn where the Dock stands. */
    void drawBoard(float scale, float pivotX, float pivotY, float translationX, float translationY);

    /** Whether the board shows the rows that appear while typing. */
    boolean typingShown();

    /** Shows the rows that appear while typing ({@code typing}) or those with the keyboard down. */
    void showTyping(boolean typing);

    /** The head's keyboard tapped: the board shows the other keyboard state, and a notice says which. */
    default void tapKeyboard() {
        showTyping(!typingShown());
    }

    /** The head's keyboard held: this Dock stops (or starts again) changing as a keyboard comes up. */
    default void holdKeyboard() {
    }

    /** Whether this Dock stays the same with a keyboard up ({@link #holdKeyboard}). */
    default boolean steady() {
        return false;
    }

    /** The head's Help: how the board works, with Reset this layout and Copy as terl.conf. */
    default void showHelp() {
    }

    /** The board's free cells now (the meter line). */
    int freeCells();

    /** Every cell of the rows shown now: the meter's total ("22 of 40 cells used"). */
    default int totalCells() {
        return 0;
    }

    /** The cells across, for Arrange's Cells stepper. */
    default int cellsAcross() {
        return 0;
    }

    /** The lines of the rows shown now, for Arrange's Rows stepper. */
    default int rowsShown() {
        return 0;
    }

    /** Which one-of-a-kind blocks stand on the Dock now, as bits: the shelf dims their tiles, and redraws when it changes. */
    default int standingKey() {
        return 0;
    }

    /** Whether the Cells stepper can step by {@code by}; a step that cannot is refused with its words. */
    default boolean canStepCells(int by) {
        return false;
    }

    /** Whether the Rows stepper can step by {@code by}. */
    default boolean canStepRows(int by) {
        return false;
    }

    /** One step of the Cells stepper: refused with the refusal's words where it cannot. */
    default void stepCells(int by) { }

    /** One step of the Rows stepper: an empty row at the bottom, or the empty bottom row goes. */
    default void stepRows(int by) { }

    /** Back's step when the Dock holds it (its picking sheet, a form or a question); false when not. */
    default boolean dockBack() {
        return false;
    }

    /** Whether the Dock editor shows a form or a question (a Text, Macro or App shortcut entry's, a confirm) now. */
    default boolean formOpen() {
        return false;
    }

    /** A card holder the form is drawn into while Arrange stands, or null where the Dock has none. */
    @Nullable
    default com.termux.app.things.ThingCard formCard() {
        return null;
    }

    /**
     * Whether the selected item's strip stands open as its full form: the sheet then shows the form
     * alone, in place of the shelf.
     */
    default boolean itemFormOpen() {
        return false;
    }

    /** Opens the selected item's card (a second tap on it); false when no single item is selected. */
    default boolean openItemForm() {
        return false;
    }

    /** What edit mode runs when the form comes up or goes away in Arrange; null takes it away. */
    default void setFormListener(@Nullable Runnable changed) {
    }
}
