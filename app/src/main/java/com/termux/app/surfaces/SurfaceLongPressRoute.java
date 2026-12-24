package com.termux.app.surfaces;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Where a long-press opens the surface popup (editor-redesign §3, "Long-press: three targets"), as
 * a pure answer: which target is under the press, and whether a child under the finger keeps a
 * long-press of its own.
 *
 * <pre>
 *   Answer answer = SurfaceLongPressRoute.route(x, y, zones, owners);
 *   if (answer.opensPopup()) ...   // LETTERS on the margin beside Home's letters, ...
 * </pre>
 *
 * <p>The rule table: the margin beside the A–Z letters standing on a side of Home, and the
 * keyboard's frame and top edge (the band above its top row, the margins beside and under the rows
 * and the gaps between keys; a Floating keyboard's card with its handle row). What keeps its own
 * long-press: the letters (the scrub starts on the touch, so a press on them is already a scrub)
 * and keyboard keys (each drawn key's core, {@link #POPUP_KEY_CORE_INSET_DP} inside its edges; not
 * its outer band nor the gaps).</p>
 *
 * <p>Zones are given in priority order: the first that holds the point is the target, so the
 * keyboard, drawn over the letters, is listed before them. Every box is in
 * screen pixels. No views: held by JVM tests.</p>
 */
public final class SurfaceLongPressRoute {

    private SurfaceLongPressRoute() {}

    /**
     * How far inside a keyboard key's drawn rectangle its own long-press starts, on each side.
     * The gaps between keys are about 2.4 dp, under the touch slop, so a hold aimed at a gap
     * lands on a key; the key's outer 4 dp open the popup too.
     */
    public static final float POPUP_KEY_CORE_INSET_DP = 4f;

    /** The two surfaces a long-press can open the popup on. */
    public enum Target {
        /** Home's A–Z letters on a side of the screen: a part of its Dock. */
        LETTERS(EditorDoor.POPUP_DOCK, EditorCard.DOCK),
        KEYBOARD(EditorDoor.POPUP_KEYBOARD, EditorCard.KEYBOARD);

        /** The door the popup's Edit goes through. */
        @NonNull public final EditorDoor door;
        /** The card that door opens. */
        @NonNull public final EditorCard card;

        Target(@NonNull EditorDoor door, @NonNull EditorCard card) {
            this.door = door;
            this.card = card;
        }

        /** Whether the popup offers Docked and Floating: the keyboard's alone. */
        public boolean offersForm() {
            return this == KEYBOARD;
        }
    }

    /** An axis-aligned box in screen pixels. */
    public static final class Box {
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        public Box(float left, float top, float right, float bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public boolean isEmpty() {
            return !(right > left && bottom > top);
        }

        public boolean contains(float x, float y) {
            return !isEmpty() && x >= left && x < right && y >= top && y < bottom;
        }

        public float width() {
            return right - left;
        }

        public float height() {
            return bottom - top;
        }

        @NonNull @Override public String toString() {
            return "Box{" + left + "," + top + "," + right + "," + bottom + "}";
        }
    }

    /** One surface on screen: what it opens, and where. */
    public static final class Zone {
        @NonNull public final Target target;
        @NonNull public final Box box;

        public Zone(@NonNull Target target, @NonNull Box box) {
            this.target = target;
            this.box = box;
        }
    }

    /** What a press means. */
    public static final class Answer {
        public static final Answer NONE = new Answer(null, false);

        /** The zone under the press, or null when the press is on none. */
        @Nullable public final Zone zone;
        /** A child under the finger keeps its own long-press, so the popup stays shut. */
        public final boolean childOwns;

        Answer(@Nullable Zone zone, boolean childOwns) {
            this.zone = zone;
            this.childOwns = childOwns;
        }

        public boolean opensPopup() {
            return zone != null && !childOwns;
        }

        @Nullable
        public Target target() {
            return zone == null ? null : zone.target;
        }
    }

    /**
     * What a press at ({@code x}, {@code y}) means: the first zone holding it, and whether any of
     * {@code owners} (the boxes of children with a long-press of their own) holds it too.
     */
    @NonNull
    public static Answer route(float x, float y, @NonNull List<Zone> zones,
                               @NonNull List<Box> owners) {
        return route(x, y, zones, owners, Collections.emptyList());
    }

    /**
     * {@link #route}, with {@code handles}: the boxes of the keyboard's grab handles (the docked
     * grip's touch area in the band above the keys, the Floating card's handle row). A press that
     * starts on one is the handle's (its drag, tap and long-press popup), so it is on no target
     * and the surface popup never arms for it.
     */
    @NonNull
    public static Answer route(float x, float y, @NonNull List<Zone> zones,
                               @NonNull List<Box> owners, @NonNull List<Box> handles) {
        for (Box handle : handles) {
            if (handle.contains(x, y)) return Answer.NONE;
        }
        Zone hit = null;
        for (Zone zone : zones) {
            if (zone.box.contains(x, y)) {
                hit = zone;
                break;
            }
        }
        if (hit == null) return Answer.NONE;
        for (Box owner : owners) {
            if (owner.contains(x, y)) return new Answer(hit, true);
        }
        return new Answer(hit, false);
    }

    /**
     * The docked grip's touch area on a keyboard host standing at {@code host}: the band
     * {@code bandPx} tall across its top, {@code touchWidthPx} wide round its centre, as the grip
     * takes a touch ({@code KeyboardHandle.onHandle}). Never outside the host.
     */
    @NonNull
    public static Box gripBox(@NonNull Box host, float bandPx, float touchWidthPx) {
        float centre = (host.left + host.right) / 2f;
        float half = Math.max(0f, touchWidthPx) / 2f;
        return new Box(Math.max(host.left, centre - half), host.top,
            Math.min(host.right, centre + half),
            Math.min(host.bottom, host.top + Math.max(0f, bandPx)));
    }

    /**
     * Whether ({@code x}, {@code y}) is on a keyboard key's core: inside {@code drawnKey} (the
     * key's drawn rectangle) inset by {@code insetPx} on each side. Only the core keeps the key's
     * long-press (repeat, alternates); its outer band, the gaps and the margins open the popup.
     * False for an empty rectangle or one the inset leaves empty.
     */
    public static boolean onKeyCore(float x, float y, @NonNull Box drawnKey, float insetPx) {
        float inset = Math.max(0f, insetPx);
        Box core = new Box(drawnKey.left + inset, drawnKey.top + inset,
            drawnKey.right - inset, drawnKey.bottom - inset);
        return core.contains(x, y);
    }

    /**
     * Whether a finger that has moved ({@code dx}, {@code dy}) since its touch-down is still a
     * hold: within the touch slop. Past it, the gesture is a swipe or a scrub, never the popup.
     */
    public static boolean stillHolding(float dx, float dy, float slopPx) {
        float slop = Math.max(0f, slopPx);
        return dx * dx + dy * dy <= slop * slop;
    }

    /**
     * The box the popup is placed against, its arrow pointing at the press: across a lying-down
     * zone (wider than tall) the zone's full height at the press's x, so the card clears the bar
     * above or below; along a standing one the zone's full width at the press's y.
     */
    @NonNull
    public static Box anchor(@NonNull Box zone, float x, float y) {
        if (zone.isEmpty()) return new Box(x, y, x + 1f, y + 1f);
        if (zone.width() >= zone.height()) {
            float cx = Math.max(zone.left, Math.min(zone.right - 1f, x));
            return new Box(cx, zone.top, cx + 1f, zone.bottom);
        }
        float cy = Math.max(zone.top, Math.min(zone.bottom - 1f, y));
        return new Box(zone.left, cy, zone.right, cy + 1f);
    }
}
