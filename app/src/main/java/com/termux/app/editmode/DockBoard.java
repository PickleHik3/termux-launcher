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

    /** {@link #workspaceLayout}: the layout a Workspace's Dock wears with a terminal in front, or with a Display. */
    int LAYOUT_TERMINAL = 0;
    int LAYOUT_DISPLAY = 1;

    /** Which Workspace layout the board shows: the one the head chose, else the one in front. */
    default int workspaceLayout() {
        return LAYOUT_TERMINAL;
    }

    /** The head's Terminal or Display: the board shows that layout in a Workspace, whatever is in front. */
    default void chooseWorkspaceLayout(int layout) {
    }

    /** The thing id of the Pinned apps on the layout in front, whose card holds the apps' rows; null with none. */
    @Nullable
    default String pinnedApps() {
        return null;
    }

    /** The Dock item at a point of the desktop while the miniature stands, or null for free room: a tap opens it. */
    @Nullable
    default com.termux.app.things.Thing itemAt(float x, float y) {
        return null;
    }

    /** Whether the Dock stands on its side (landscape), where nothing on it can be arranged. */
    default boolean railed() {
        return false;
    }

    /**
     * Whether Display's layout follows Terminal's, for the head's link; {@link #LINK_NONE} on Home
     * and on Terminal's layout.
     */
    default int linkState() {
        return LINK_NONE;
    }

    /** A tap on the head's link: unlinks at once, or asks before linking. */
    default void tapLink() {
    }

    /**
     * Fills {@code holder} with what ends Edit Dock's sheet (the extra keys card while it is
     * offered). Called on every refresh: it builds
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


    /** The board's free room now, in units: the table refreshes when it changes. */
    int freeRoom();

    /** All the room of the rows shown now, in units. */
    default int totalRoom() {
        return 0;
    }

    /** Moves when what the Dock takes no more of changes: the shelf dims those tiles, and redraws when it does. */
    default int standingKey() {
        return 0;
    }

    /** Moves when the widgets on the shelf would be drawn differently: an icon or a first value arrived. */
    default int picturesKey() {
        return 0;
    }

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
     * Whether the card of what is picked stands open: the sheet then shows the card alone, in place of
     * the table.
     */
    default boolean itemFormOpen() {
        return false;
    }

    /** Lets go of what is picked: a second tap on it. */
    default void unpick() {
    }

    /** What edit mode runs when the form comes up or goes away in Arrange; null takes it away. */
    default void setFormListener(@Nullable Runnable changed) {
    }
}
