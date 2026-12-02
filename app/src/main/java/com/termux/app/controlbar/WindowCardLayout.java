package com.termux.app.controlbar;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The window card's geometry (#496, board "Window card · from the pill"), pure: a 312 dp card,
 * 14 dp in, its zones 12 dp apart. The header is the window's kind, its name, Rename beside the name
 * and a round Close at the far end; the state tiles share one row; the actions stand two to a row;
 * Send to's chips follow its label and scroll sideways when there are more than the row holds. The
 * view applies the answers; sizes are dp unless a name says px.
 */
final class WindowCardLayout {

    private WindowCardLayout() {}

    static final float WIDTH_DP = 312f;
    /** The card's padding round its zones, and the space between the zones. */
    static final float PAD_DP = 14f;
    static final float ZONE_GAP_DP = 12f;

    /** The header: its height, its start inset, and the space between its parts. */
    static final float HEADER_DP = 40f;
    static final float HEADER_START_DP = 4f;
    static final float HEADER_GAP_DP = 10f;
    static final float KIND_ICON_DP = 20f;
    static final float NAME_SP = 17f;
    /** Rename's touch target beside the name, and its glyph. */
    static final float RENAME_DP = 36f;
    static final float RENAME_ICON_DP = 18f;
    /** Close: a round button at the far end, and its glyph. */
    static final float CLOSE_DP = 40f;
    static final float CLOSE_ICON_DP = 20f;

    /** A state tile: its height, corners, the space between tiles, its glyph and words. */
    static final float STATE_DP = 68f;
    static final float STATE_RADIUS_DP = 18f;
    static final float STATE_GAP_DP = 8f;
    static final float STATE_ICON_DP = 24f;
    static final float STATE_ICON_GAP_DP = 6f;
    static final float STATE_SP = 11.5f;

    /** An action: two to a row, its height, corners, padding, glyph and words. */
    static final int ACTION_COLUMNS = 2;
    static final float ACTION_DP = 48f;
    static final float ACTION_RADIUS_DP = 16f;
    static final float ACTION_GAP_DP = 8f;
    static final float ACTION_PAD_DP = 14f;
    static final float ACTION_ICON_DP = 20f;
    static final float ACTION_ICON_GAP_DP = 10f;
    static final float ACTION_SP = 14f;

    /** Send to: the row's side inset, the label's words, and a chip's size, corners, rim and spacing. */
    static final float SEND_SIDE_DP = 4f;
    static final float SEND_SP = 14f;
    static final float CHIP_WIDTH_DP = 44f;
    static final float CHIP_HEIGHT_DP = 36f;
    /** The least a chip shrinks to before the row scrolls instead. */
    static final float CHIP_MIN_WIDTH_DP = 32f;
    static final float CHIP_RIM_DP = 1.5f;
    static final float CHIP_GAP_DP = 8f;
    static final float CHIP_ICON_DP = 18f;
    static final float CHIP_SP = 14f;
    /** The dashes of New's rim. */
    static final float CHIP_DASH_DP = 4f;

    /** A quiet tile's or action's ground, the rim of a chip, and what cannot act, as alphas of the ink. */
    static final float QUIET_ALPHA = 0.07f;
    static final float RIM_ALPHA = 0.40f;
    static final float HERE_INK_ALPHA = 0.55f;
    static final float DISABLED_ALPHA = 0.38f;
    /** Close's ground, an alpha of the error colour it is drawn in. */
    static final float CLOSE_GROUND_ALPHA = 0.14f;

    /** Ink on an accent: near black on a light accent, white on a dark one. */
    static final int ON_LIGHT_ACCENT = 0xFF10202E;
    static final int ON_DARK_ACCENT = 0xFFFFFFFF;

    /**
     * The widest the window's name may be in a card {@code innerPx} wide inside its padding: what the
     * kind glyph, Rename, the gaps and Close leave, never below 0.
     */
    static int nameRoomPx(int innerPx, float density) {
        float taken = HEADER_START_DP + KIND_ICON_DP + HEADER_GAP_DP + HEADER_GAP_DP + RENAME_DP
            + HEADER_GAP_DP + CLOSE_DP;
        return Math.max(0, innerPx - Math.round(taken * density));
    }

    /** How wide {@code chips} chips stand in a row, px. */
    static int chipsWidthPx(int chips, float density) {
        if (chips <= 0) return 0;
        return Math.round((chips * CHIP_WIDTH_DP + (chips - 1) * CHIP_GAP_DP) * density);
    }

    /**
     * How wide Send to's chips may stand in a card {@code innerPx} wide inside its padding, beside a
     * label {@code labelPx} wide: all of them where they fit, else the room left (they scroll).
     */
    static int chipsRoomPx(int chips, int innerPx, int labelPx, float density) {
        int room = innerPx - Math.round((2 * SEND_SIDE_DP + CHIP_GAP_DP) * density) - labelPx;
        return Math.max(0, Math.min(chipsWidthPx(chips, density), room));
    }

    /**
     * One chip's width when {@code chips} stand in {@code roomPx}: the full {@link #CHIP_WIDTH_DP}
     * where they fit, else shrunk to share the room, never below {@link #CHIP_MIN_WIDTH_DP} (past
     * that the row scrolls).
     */
    static int chipWidthPx(int chips, int roomPx, float density) {
        int full = Math.round(CHIP_WIDTH_DP * density);
        if (chips <= 0) return full;
        int share = (roomPx - Math.round((chips - 1) * CHIP_GAP_DP * density)) / chips;
        return Math.max(Math.round(CHIP_MIN_WIDTH_DP * density), Math.min(full, share));
    }

    /** How wide {@code chips} chips of {@code chipPx} each stand in a row, px. */
    static int chipsWidthPx(int chips, int chipPx, float density) {
        if (chips <= 0) return 0;
        return chips * chipPx + Math.round((chips - 1) * CHIP_GAP_DP * density);
    }

    /** The actions as they stand, {@link #ACTION_COLUMNS} to a row, in order; the last row may be short. */
    @NonNull
    static <T> List<List<T>> actionRows(@NonNull List<T> actions) {
        List<List<T>> rows = new ArrayList<>();
        for (int i = 0; i < actions.size(); i += ACTION_COLUMNS) {
            rows.add(Collections.unmodifiableList(
                new ArrayList<>(actions.subList(i, Math.min(actions.size(), i + ACTION_COLUMNS)))));
        }
        return rows;
    }

    /** The ink a lit tile's glyph and words wear on {@code accent}. */
    @ColorInt
    static int onAccent(@ColorInt int accent) {
        int r = (accent >> 16) & 0xFF;
        int g = (accent >> 8) & 0xFF;
        int b = accent & 0xFF;
        // Perceived brightness, as the scheme's tone reads it.
        double brightness = Math.sqrt(r * r * 0.241 + g * g * 0.691 + b * b * 0.068);
        return brightness >= 128 ? ON_LIGHT_ACCENT : ON_DARK_ACCENT;
    }
}
