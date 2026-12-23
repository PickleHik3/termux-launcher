package com.termux.app.editmode;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Edit mode's live labels (round 5, the prototype's {@code .eo}): a dashed outline with a small
 * label on every surface over the live scene, so the reader sees what a tap opens. The screen's
 * own frame (the wallpaper, with a Wallpaper chip at its top right), Home or each pane of the
 * Workspace in front (its name), the control bar and the keyboard (their labels ride their top
 * edge). The surface of the card that is open is drawn solid in the accent instead.
 *
 * <p>Pure: rectangles in, outlines out, in the overlay's pixels. It runs once per change of what
 * edit mode measures (a layout, a card opening), never per frame.</p>
 */
public final class EditOutlines {

    private EditOutlines() {}

    /** A rectangle, left/top/right/bottom in px. */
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

        public float width() {
            return right - left;
        }

        public float height() {
            return bottom - top;
        }

        boolean isEmpty() {
            return right <= left || bottom <= top;
        }

        @NonNull
        Box inset(float l, float t, float r, float b) {
            return new Box(left + l, top + t, right - r, bottom - b);
        }

        @NonNull
        Box clippedTo(@NonNull Box room) {
            return new Box(Math.max(left, room.left), Math.max(top, room.top),
                Math.min(right, room.right), Math.min(bottom, room.bottom));
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Box)) return false;
            Box that = (Box) other;
            return left == that.left && top == that.top && right == that.right && bottom == that.bottom;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(left, top, right, bottom);
        }

        @NonNull
        @Override
        public String toString() {
            return "[" + left + "," + top + "," + right + "," + bottom + "]";
        }
    }

    /** A pane of the place in front: where it stands, its corner radius and its name. */
    public static final class Pane {
        @NonNull public final Box box;
        public final float radiusPx;
        @NonNull public final String name;

        public Pane(@NonNull Box box, float radiusPx, @NonNull String name) {
            this.box = box;
            this.radiusPx = radiusPx;
            this.name = name;
        }
    }

    /** Which surface an outline marks. */
    public enum Surface { WALLPAPER, HOME, PANE, BAR, STATUS, KEYBOARD }

    /** Where an outline's label stands. */
    public enum LabelAt {
        /** Inside its top-left corner (Home, a pane). */
        INSIDE,
        /** Riding its top edge (the control bar, the keyboard). */
        ON_EDGE,
        /** A chip at the screen's top right (the wallpaper). */
        CHIP
    }

    /** One outline to draw. */
    public static final class Outline {
        @NonNull public final Surface surface;
        @NonNull public final Box box;
        public final float radiusPx;
        /** Its label; empty for none. */
        @NonNull public final String label;
        @NonNull public final LabelAt labelAt;
        /** Its card is open: solid in the accent, not dashed. */
        public final boolean lit;

        Outline(@NonNull Surface surface, @NonNull Box box, float radiusPx, @NonNull String label,
                @NonNull LabelAt labelAt, boolean lit) {
            this.surface = surface;
            this.box = box;
            this.radiusPx = radiusPx;
            this.label = label;
            this.labelAt = labelAt;
            this.lit = lit;
        }
    }

    /** The words on the labels (from resources; held here as text so the arithmetic stays pure). */
    public static final class Labels {
        @NonNull final String wallpaper;
        @NonNull final String home;
        @NonNull final String bar;
        @NonNull final String keyboard;
        @NonNull final String status;

        public Labels(@NonNull String wallpaper, @NonNull String home, @NonNull String bar,
                      @NonNull String keyboard) {
            this(wallpaper, home, bar, keyboard, "");
        }

        public Labels(@NonNull String wallpaper, @NonNull String home, @NonNull String bar,
                      @NonNull String keyboard, @NonNull String status) {
            this.wallpaper = wallpaper;
            this.home = home;
            this.bar = bar;
            this.keyboard = keyboard;
            this.status = status;
        }
    }

    /** What edit mode measured, in the overlay's px; {@code density} turns the prototype's dp to px. */
    public static final class Scene {
        @NonNull final Box screen;
        @Nullable final Box home;
        @NonNull final List<Pane> panes;
        @Nullable final Box bar;
        final float barRadiusPx;
        @Nullable final Box keyboard;
        final float keyboardRadiusPx;
        /** The status bar on top while it shows, else null (in the Dock, or hidden: no outline). */
        @Nullable final Box status;
        final float statusRadiusPx;
        /** The Status bar card is open: its outline is solid in the accent. */
        final boolean statusLit;
        final float density;

        public Scene(@NonNull Box screen, @Nullable Box home, @NonNull List<Pane> panes,
                     @Nullable Box bar, float barRadiusPx, @Nullable Box keyboard,
                     float keyboardRadiusPx, float density) {
            this(screen, home, panes, bar, barRadiusPx, keyboard, keyboardRadiusPx, null, 0f, false, density);
        }

        public Scene(@NonNull Box screen, @Nullable Box home, @NonNull List<Pane> panes,
                     @Nullable Box bar, float barRadiusPx, @Nullable Box keyboard,
                     float keyboardRadiusPx, @Nullable Box status, float statusRadiusPx, boolean statusLit,
                     float density) {
            this.statusLit = statusLit;
            this.status = status;
            this.statusRadiusPx = statusRadiusPx;
            this.screen = screen;
            this.home = home;
            this.panes = panes;
            this.bar = bar;
            this.barRadiusPx = barRadiusPx;
            this.keyboard = keyboard;
            this.keyboardRadiusPx = keyboardRadiusPx;
            this.density = density;
        }
    }

    /** The screen frame's inset and corner, dp (the prototype's {@code #edlayer .frame}). */
    static final float FRAME_INSET_DP = 3f;
    static final float FRAME_RADIUS_DP = 36f;
    static final float HOME_RADIUS_DP = 20f;

    /**
     * The outlines for {@code scene} with {@code open} the card open (null at rest), bottom to top:
     * the screen's frame, Home or the panes, the bar, the status bar on top, the keyboard. A surface that is not in
     * sight (no Home in front, no bar, the keyboard down) has none; a pane is clipped to the
     * screen and left out when nothing of it shows. The Workspace card lights every pane.
     */
    @NonNull
    public static List<Outline> of(@NonNull Scene scene, @NonNull Labels labels,
                                   @Nullable EditModeController.Card open) {
        if (scene.screen.isEmpty()) return Collections.emptyList();
        float d = scene.density;
        List<Outline> out = new ArrayList<>(4 + scene.panes.size());
        float frame = FRAME_INSET_DP * d;
        out.add(new Outline(Surface.WALLPAPER, scene.screen.inset(frame, frame, frame, frame),
            FRAME_RADIUS_DP * d, labels.wallpaper, LabelAt.CHIP, open == EditModeController.Card.WALLPAPER));
        if (scene.home != null) {
            // The Home page's own area; whoever draws it keeps it inside its frame (insideOf).
            Box home = scene.home;
            if (!home.isEmpty()) {
                out.add(new Outline(Surface.HOME, home, HOME_RADIUS_DP * d, labels.home, LabelAt.INSIDE,
                    open == EditModeController.Card.HOME));
            }
        }
        for (Pane pane : scene.panes) {
            Box box = pane.box.clippedTo(scene.screen);
            if (box.isEmpty()) continue;
            out.add(new Outline(Surface.PANE, box, pane.radiusPx, pane.name, LabelAt.INSIDE,
                open == EditModeController.Card.WINDOWS));
        }
        if (scene.bar != null && !scene.bar.isEmpty()) {
            out.add(new Outline(Surface.BAR, scene.bar, scene.barRadiusPx, labels.bar, LabelAt.ON_EDGE,
                open == EditModeController.Card.BAR));
        }
        if (scene.status != null && !scene.status.isEmpty()) {
            // Its label never rides its edge: the strip is full of chips (placeLabels).
            out.add(new Outline(Surface.STATUS, scene.status, scene.statusRadiusPx, labels.status,
                LabelAt.ON_EDGE, scene.statusLit));
        }
        if (scene.keyboard != null && !scene.keyboard.isEmpty()) {
            out.add(new Outline(Surface.KEYBOARD, scene.keyboard, scene.keyboardRadiusPx, labels.keyboard,
                LabelAt.ON_EDGE, open == EditModeController.Card.KEYBOARD));
        }
        return out;
    }

    /**
     * The outlines while the keyboard's settings change the Dock too: one ring round the two where
     * the Dock lies over the keyboard, the Dock's own beside the keyboard's where it is a rail at
     * the side (a ring round both would take in the panes between them).
     */
    @NonNull
    static List<Outline> dockWithKeyboard(@NonNull List<Outline> outlines) {
        Outline bar = null, keyboard = null;
        for (Outline outline : outlines) {
            if (outline.surface == Surface.BAR) bar = outline;
            else if (outline.surface == Surface.KEYBOARD) keyboard = outline;
        }
        if (bar == null || keyboard == null) return outlines;
        boolean over = bar.box.width() > bar.box.height();
        List<Outline> out = new ArrayList<>(outlines.size());
        for (Outline outline : outlines) {
            if (outline == bar && !over) {
                // A rail reaches a little under the keyboard: its ring ends where the keyboard's begins.
                Box rail = bar.box.top < keyboard.box.top && bar.box.bottom > keyboard.box.top
                    ? new Box(bar.box.left, bar.box.top, bar.box.right, keyboard.box.top) : bar.box;
                out.add(new Outline(bar.surface, rail, bar.radiusPx, bar.label, bar.labelAt, keyboard.lit));
            } else if (outline == keyboard && over) {
                Box a = bar.box, b = keyboard.box;
                out.add(new Outline(keyboard.surface, new Box(Math.min(a.left, b.left), Math.min(a.top, b.top),
                    Math.max(a.right, b.right), Math.max(a.bottom, b.bottom)), keyboard.radiusPx, keyboard.label,
                    keyboard.labelAt, keyboard.lit));
            } else {
                out.add(outline);
            }
        }
        return out;
    }

    /**
     * The selection ring alone (edit-mode-miniature spec): the lit outlines, with no labels; the
     * dashed outlines and names of the rest go, the strip names them.
     */
    @NonNull
    public static List<Outline> ringsOnly(@NonNull List<Outline> outlines) {
        List<Outline> out = new ArrayList<>(1);
        for (Outline outline : outlines) {
            if (!outline.lit) continue;
            out.add(new Outline(outline.surface, outline.box, outline.radiusPx, "", outline.labelAt, true));
        }
        return out;
    }

    /**
     * {@code outlines} kept wholly inside {@code room} (the miniature's rect, its corners {@code
     * roomRadiusPx} round): each box clipped to the room shrunk by {@code edge} (the ring's half
     * stroke and its air), its corner no larger than half its shorter side. The wallpaper's ring is
     * the room's own, so it follows the room's corner inside the edge.
     */
    @NonNull
    public static List<Outline> insideOf(@NonNull List<Outline> outlines, @NonNull Box room, float edge,
                                         float roomRadiusPx) {
        return insideOf(outlines, room, edge, roomRadiusPx, 0f);
    }

    /**
     * As above, except that the bar's and the status row's rings may stand up to {@code spill} outside
     * the room: a Dock flush with the screen's edge keeps its ring's gap, outside it, instead of
     * having the ring pushed onto the Dock.
     */
    @NonNull
    public static List<Outline> insideOf(@NonNull List<Outline> outlines, @NonNull Box room, float edge,
                                         float roomRadiusPx, float spill) {
        Box inner = room.inset(edge, edge, edge, edge);
        Box spilled = room.inset(-spill, -spill, -spill, -spill);
        List<Outline> out = new ArrayList<>(outlines.size());
        for (Outline outline : outlines) {
            boolean chrome = outline.surface == Surface.BAR || outline.surface == Surface.STATUS;
            Box box = outline.box.clippedTo(chrome ? spilled : inner);
            if (box.isEmpty()) continue;
            float radius = outline.surface == Surface.WALLPAPER ? Math.max(0f, roomRadiusPx - edge)
                : outline.radiusPx;
            radius = Math.min(radius, Math.min(box.width(), box.height()) / 2f);
            out.add(new Outline(outline.surface, box, radius, outline.label, outline.labelAt, outline.lit));
        }
        return out;
    }

    // ------------------------------------------------------------------ where the labels stand

    /** The air between a label and what it keeps clear of, and between two labels, dp. */
    static final float LABEL_GAP_DP = 6f;
    /** An edge or outside label's left from its outline's left, dp. */
    static final float EDGE_LEFT_DP = 14f;
    /** A Home or pane label's left from its outline's left, and its top inside the corner, dp. */
    static final float INSIDE_LEFT_DP = 8f;
    static final float INSIDE_TOP_DP = 5f;
    /** The Wallpaper chip's resting place: 30dp from the top, 12dp from the right, 6dp under the system bar. */
    static final float CHIP_TOP_DP = 30f;
    static final float CHIP_RIGHT_DP = 12f;
    static final float CHIP_UNDER_BAR_DP = 6f;

    /**
     * The page itself (the wallpaper's frame, Home): a label may stand on it. Every other outline
     * marks content (a pane, the Dock, the status bar, the keyboard) that no label but its own
     * may cover, and its own only where the surface's top edge is its own padding.
     */
    static boolean isGround(@NonNull Surface surface) {
        return surface == Surface.WALLPAPER || surface == Surface.HOME;
    }

    /**
     * Where each label's pill stands, into {@code out} ({left, top, right, bottom} per outline, a
     * NaN left for a label not drawn). {@code sizes} holds {width, height} per outline (a width of
     * 0 or less: no label). No pill covers another outline's content, a widget ({@code avoid},
     * {left, top, right, bottom} each, {@code avoidCount} of them), another pill or the system bar
     * ({@code topInset}), or runs off the view:
     * <ul>
     *   <li>the Dock and the keyboard: riding their top edge (their own padding), else just above
     *   their outline, else just below it;</li>
     *   <li>the status bar: just below its outline (its strip is full of chips), else just above;</li>
     *   <li>Home and a pane: just above their outline, else inside their top-left corner, moved
     *   right and then down past whatever stands there;</li>
     *   <li>the Wallpaper chip, last: at the top right, moved left and then down past whatever
     *   stands there.</li>
     * </ul>
     * Each spot is first moved right (the chip: left) past what it would cover; a label with no
     * clear spot is left out (the bottom bar names every surface too). Runs once per change of
     * the outlines, the widgets, the insets or the size, never per frame.
     */
    public static void placeLabels(@NonNull List<Outline> outlines, @NonNull float[] sizes,
                                   @NonNull float[] avoid, int avoidCount, float viewWidth,
                                   float viewHeight, float topInset, float density, @NonNull float[] out) {
        int n = outlines.size();
        float[] obstacles = new float[4 * (avoidCount + 2 * n)];
        int[] owners = new int[avoidCount + 2 * n];
        int count = 0;
        for (int k = 0; k < avoidCount; k++, count++) {
            System.arraycopy(avoid, 4 * k, obstacles, 4 * count, 4);
            owners[count] = -1;
        }
        for (int i = 0; i < n; i++) {
            out[4 * i] = Float.NaN;
            Outline outline = outlines.get(i);
            if (isGround(outline.surface)) continue;
            put(obstacles, count, outline.box.left, outline.box.top, outline.box.right, outline.box.bottom);
            owners[count++] = i;
        }
        if (viewWidth <= 0f || viewHeight <= 0f) return;
        float d = density;
        float gap = LABEL_GAP_DP * d;
        int chip = -1;
        for (int i = 0; i < n; i++) {
            Outline outline = outlines.get(i);
            float w = sizes[2 * i];
            float h = sizes[2 * i + 1];
            if (w <= 0f || h <= 0f) continue;
            if (outline.labelAt == LabelAt.CHIP) {
                chip = i;
                continue;
            }
            Box box = outline.box;
            boolean placed;
            switch (outline.surface) {
                case BAR:
                case KEYBOARD: {
                    float left = box.left + EDGE_LEFT_DP * d;
                    placed = fit(out, i, left, box.top - h / 2f, w, h, 0f, topInset, viewWidth, viewHeight,
                        false, false, obstacles, owners, count, gap)
                        || fit(out, i, left, box.top - gap - h, w, h, 0f, topInset, viewWidth, viewHeight,
                        false, false, obstacles, owners, count, gap)
                        || fit(out, i, left, box.bottom + gap, w, h, 0f, topInset, viewWidth, viewHeight,
                        false, false, obstacles, owners, count, gap)
                        // A rail running top to bottom has no room above or below: its inner side.
                        || fit(out, i, box.left - gap - w, Math.max(topInset, box.top) + gap, w, h, 0f,
                        topInset, box.left, viewHeight, false, true, obstacles, owners, count, gap)
                        || fit(out, i, box.right + gap, Math.max(topInset, box.top) + gap, w, h, box.right,
                        topInset, viewWidth, viewHeight, false, true, obstacles, owners, count, gap);
                    break;
                }
                case STATUS: {
                    float left = box.left + EDGE_LEFT_DP * d;
                    placed = fit(out, i, left, box.bottom + gap, w, h, 0f, topInset, viewWidth, viewHeight,
                        false, false, obstacles, owners, count, gap)
                        || fit(out, i, left, box.top - gap - h, w, h, 0f, topInset, viewWidth, viewHeight,
                        false, false, obstacles, owners, count, gap);
                    break;
                }
                default: {
                    float left = box.left + INSIDE_LEFT_DP * d;
                    placed = fit(out, i, left, box.top - gap - h, w, h, 0f, topInset, viewWidth, viewHeight,
                        false, false, obstacles, owners, count, gap)
                        || fit(out, i, left, box.top + INSIDE_TOP_DP * d, w, h, box.left,
                        Math.max(topInset, box.top), box.right, box.bottom, false, true,
                        obstacles, owners, count, gap);
                    break;
                }
            }
            if (placed) {
                System.arraycopy(out, 4 * i, obstacles, 4 * count, 4);
                owners[count++] = -1;
            }
        }
        if (chip >= 0) {
            float w = sizes[2 * chip];
            float h = sizes[2 * chip + 1];
            float top = Math.max(CHIP_TOP_DP * d, topInset + CHIP_UNDER_BAR_DP * d);
            float right = viewWidth - CHIP_RIGHT_DP * d;
            fit(out, chip, right - w, top, w, h, 0f, top, right, viewHeight, true, true,
                obstacles, owners, count, gap);
        }
    }

    private static void put(@NonNull float[] boxes, int index, float left, float top, float right, float bottom) {
        boxes[4 * index] = left;
        boxes[4 * index + 1] = top;
        boxes[4 * index + 2] = right;
        boxes[4 * index + 3] = bottom;
    }

    /**
     * Puts label {@code self}'s {@code w} x {@code h} pill at ({@code left}, {@code top}) or the first
     * clear spot from there inside [minLeft, maxRight] x [minTop, maxBottom]: past whatever it would
     * cover, {@code gap} beyond it, rightwards (leftwards when {@code leftward}); where the line
     * has no room left, below the thing it hit when {@code down}, from the start of the line
     * again. False, {@code out} untouched, when no spot is clear. Its own outline never stops it.
     */
    private static boolean fit(@NonNull float[] out, int self, float left, float top, float w, float h,
                               float minLeft, float minTop, float maxRight, float maxBottom,
                               boolean leftward, boolean down, @NonNull float[] obstacles,
                               @NonNull int[] owners, int count, float gap) {
        float start = Math.max(minLeft, Math.min(left, maxRight - w));
        float x = start;
        float y = top;
        // Every move goes along the line past one obstacle, or down below one to a new line.
        for (int moves = 0; moves <= 2 * (count + 1) * (count + 1); moves++) {
            if (y < minTop || y + h > maxBottom || x < minLeft || x + w > maxRight) return false;
            int hit = -1;
            for (int k = 0; k < count; k++) {
                if (owners[k] == self) continue;
                int at = 4 * k;
                if (x < obstacles[at + 2] && obstacles[at] < x + w
                    && y < obstacles[at + 3] && obstacles[at + 1] < y + h) {
                    hit = at;
                    break;
                }
            }
            if (hit < 0) {
                put(out, self, x, y, x + w, y + h);
                return true;
            }
            float next = leftward ? obstacles[hit] - gap - w : obstacles[hit + 2] + gap;
            if (next >= minLeft && next + w <= maxRight) {
                x = next;
                continue;
            }
            if (!down) return false;
            // The next row opens where the first obstacle in the way ends, not the one just hit:
            // a shorter neighbour frees its column sooner.
            float nextY = Float.MAX_VALUE;
            for (int k = 0; k < count; k++) {
                if (owners[k] == self) continue;
                float below = obstacles[4 * k + 3] + gap;
                if (below > y && below < nextY) nextY = below;
            }
            if (nextY == Float.MAX_VALUE) return false;
            y = nextY;
            x = start;
        }
        return false;
    }

    // ------------------------------------------------------------------ nested outlines

    /** The least air between two nested or neighbouring outlines, dp: nearer, they read as one double line. */
    public static final float NEST_GAP_DP = 6f;

    /**
     * Pulls the {@code count} outlines in {@code boxes} ({left, top, right, bottom} each) apart so
     * each stands {@code gap} inside the enclosing outline ({@code outer*}) and {@code gap} from
     * every neighbour it faces across a shared span (two that meet or overlap split the
     * difference). One outline inside another of the list is left as it is. Allocates nothing.
     */
    public static void keepApart(@NonNull float[] boxes, int count, float outerLeft, float outerTop,
                                 float outerRight, float outerBottom, float gap) {
        keepApart(boxes, count, 0, outerLeft, outerTop, outerRight, outerBottom, gap);
    }

    /**
     * As above, the first {@code rows} boxes being empty rows: a row gives way to every item it
     * faces at once, one edge from the nearest item's edge, so the items' own edges stay where
     * they are and line up. Two items, or two rows, split the difference.
     */
    public static void keepApart(@NonNull float[] boxes, int count, int rows, float outerLeft,
                                 float outerTop, float outerRight, float outerBottom, float gap) {
        for (int i = 0; i < count; i++) {
            int at = 4 * i;
            boxes[at] = Math.max(boxes[at], outerLeft + gap);
            boxes[at + 1] = Math.max(boxes[at + 1], outerTop + gap);
            boxes[at + 2] = Math.min(boxes[at + 2], outerRight - gap);
            boxes[at + 3] = Math.min(boxes[at + 3], outerBottom - gap);
        }
        for (int i = 0; i < count; i++) {
            for (int j = i + 1; j < count; j++) {
                if (i < rows != j < rows) continue;
                apart(boxes, 4 * i, 4 * j, 0, gap);
                apart(boxes, 4 * i, 4 * j, 1, gap);
            }
        }
        for (int r = 0; r < rows && r < count; r++) {
            for (int j = rows; j < count; j++) {
                giveWay(boxes, 4 * r, 4 * j, 0, gap);
                giveWay(boxes, 4 * r, 4 * j, 1, gap);
            }
        }
    }

    /** Along {@code axis}, the row at {@code r} backs off the item at {@code j} it faces, to {@code gap} from it. */
    private static void giveWay(@NonNull float[] boxes, int r, int j, int axis, float gap) {
        int other = 1 - axis;
        float shared = Math.min(boxes[r + other + 2], boxes[j + other + 2])
            - Math.max(boxes[r + other], boxes[j + other]);
        if (shared <= 0f) return;
        float start = boxes[r + axis];
        float end = boxes[r + axis + 2];
        if (boxes[j + axis] > start && boxes[j + axis] < end + gap && boxes[j + axis + 2] > end) {
            boxes[r + axis + 2] = Math.min(end, boxes[j + axis] - gap);
        } else if (boxes[j + axis + 2] < end && boxes[j + axis + 2] > start - gap && boxes[j + axis] < start) {
            boxes[r + axis] = Math.max(start, boxes[j + axis + 2] + gap);
        }
    }

    /**
     * Along {@code axis} (0: x, 1: y), the boxes at {@code a} and {@code b} that share a span on the
     * other axis and face each other nearer than {@code gap} move their facing sides apart.
     */
    private static void apart(@NonNull float[] boxes, int a, int b, int axis, float gap) {
        int other = 1 - axis;
        float shared = Math.min(boxes[a + other + 2], boxes[b + other + 2])
            - Math.max(boxes[a + other], boxes[b + other]);
        if (shared <= 0f) return;
        int first = boxes[a + axis] <= boxes[b + axis] ? a : b;
        int second = first == a ? b : a;
        // One inside the other is nesting, not neighbours.
        if (boxes[first + axis + 2] >= boxes[second + axis + 2]) return;
        float facing = boxes[second + axis] - boxes[first + axis + 2];
        if (facing >= gap) return;
        float middle = (boxes[first + axis + 2] + boxes[second + axis]) / 2f;
        boxes[first + axis + 2] = Math.min(boxes[first + axis + 2], middle - gap / 2f);
        boxes[second + axis] = Math.max(boxes[second + axis], middle + gap / 2f);
    }
}
