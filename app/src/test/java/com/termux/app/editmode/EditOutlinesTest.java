package com.termux.app.editmode;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Round 5: edit mode labels the live scene's surfaces with dashed outlines, as the prototype. */
public class EditOutlinesTest {

    private static final EditOutlines.Labels LABELS =
        new EditOutlines.Labels("Wallpaper", "Home", "Dock", "Keyboard");
    private static final EditOutlines.Box SCREEN = new EditOutlines.Box(0, 0, 400, 800);
    private static final EditOutlines.Box BAR = new EditOutlines.Box(8, 700, 392, 780);

    private static EditOutlines.Scene home(EditOutlines.Box keyboard) {
        return new EditOutlines.Scene(SCREEN, new EditOutlines.Box(0, 0, 400, 690),
            Collections.emptyList(), BAR, 20f, keyboard, 0f, 1f);
    }

    private static EditOutlines.Scene workspace(EditOutlines.Pane... panes) {
        return new EditOutlines.Scene(SCREEN, null, Arrays.asList(panes), BAR, 20f, null, 0f, 1f);
    }

    private static String surfaces(List<EditOutlines.Outline> outlines) {
        StringBuilder text = new StringBuilder();
        for (EditOutlines.Outline outline : outlines) {
            if (text.length() > 0) text.append(' ');
            text.append(outline.surface).append(':').append(outline.label);
        }
        return text.toString();
    }

    @Test
    public void onHomeTheFrameHomeAndTheBarAreLabelled() {
        List<EditOutlines.Outline> outlines = EditOutlines.of(home(null), LABELS, null);
        assertEquals("WALLPAPER:Wallpaper HOME:Home BAR:Dock", surfaces(outlines));
        // The frame 3dp in; Home's ring is its page's own area (the frame keeps it inside, insideOf).
        assertEquals(new EditOutlines.Box(3, 3, 397, 797), outlines.get(0).box);
        assertEquals(EditOutlines.LabelAt.CHIP, outlines.get(0).labelAt);
        assertEquals(new EditOutlines.Box(0, 0, 400, 690), outlines.get(1).box);
        assertEquals(EditOutlines.LabelAt.INSIDE, outlines.get(1).labelAt);
        assertEquals(EditOutlines.LabelAt.ON_EDGE, outlines.get(2).labelAt);
        for (EditOutlines.Outline outline : outlines) assertFalse("at rest nothing is lit", outline.lit);
    }

    @Test
    public void theKeyboardUpIsLabelledToo() {
        EditOutlines.Box keyboard = new EditOutlines.Box(0, 500, 400, 690);
        List<EditOutlines.Outline> outlines = EditOutlines.of(home(keyboard), LABELS, null);
        assertEquals("WALLPAPER:Wallpaper HOME:Home BAR:Dock KEYBOARD:Keyboard", surfaces(outlines));
    }

    @Test
    public void aDockAndKeyboardChangedAsOneAreRingedTogether() {
        EditOutlines.Box keyboard = new EditOutlines.Box(0, 500, 400, 690);
        List<EditOutlines.Outline> rings = EditOutlines.ringsOnly(EditOutlines.dockWithKeyboard(
            EditOutlines.of(home(keyboard), LABELS, EditModeController.Card.KEYBOARD)));
        assertEquals("one ring round the two", 1, rings.size());
        assertEquals(new EditOutlines.Box(0, 500, 400, 780), rings.get(0).box);
    }

    /** One ring round a side Dock and the keyboard would take in the panes between them. */
    @Test
    public void aDockAtTheSideWearsItsOwnRingBesideTheKeyboards() {
        EditOutlines.Box rail = new EditOutlines.Box(360, 20, 392, 510);
        EditOutlines.Box keyboard = new EditOutlines.Box(0, 500, 400, 690);
        EditOutlines.Scene turned = new EditOutlines.Scene(SCREEN, null, Collections.emptyList(), rail, 8f,
            keyboard, 0f, 1f);
        List<EditOutlines.Outline> rings = EditOutlines.ringsOnly(EditOutlines.dockWithKeyboard(
            EditOutlines.of(turned, LABELS, EditModeController.Card.KEYBOARD)));
        assertEquals("BAR: KEYBOARD:", surfaces(rings));
        assertEquals("the two do not cross", new EditOutlines.Box(360, 20, 392, 500), rings.get(0).box);
        assertEquals(keyboard, rings.get(1).box);
    }

    @Test
    public void onAWorkspaceEachPaneWearsItsName() {
        List<EditOutlines.Outline> outlines = EditOutlines.of(workspace(
            new EditOutlines.Pane(new EditOutlines.Box(8, 40, 200, 690), 14f, "fish"),
            new EditOutlines.Pane(new EditOutlines.Box(208, 40, 600, 690), 14f, "vim"),
            new EditOutlines.Pane(new EditOutlines.Box(-300, 40, -8, 690), 14f, "gone")), LABELS, null);
        assertEquals("a window off screen has none; one half on is clipped",
            "WALLPAPER:Wallpaper PANE:fish PANE:vim BAR:Dock", surfaces(outlines));
        assertEquals(new EditOutlines.Box(208, 40, 400, 690), outlines.get(2).box);
        assertEquals(14f, outlines.get(1).radiusPx, 0f);
    }

    @Test
    public void theOpenCardsSurfaceIsLit() {
        assertTrue(EditOutlines.of(home(null), LABELS, EditModeController.Card.WALLPAPER).get(0).lit);
        assertTrue(EditOutlines.of(home(null), LABELS, EditModeController.Card.HOME).get(1).lit);
        assertTrue(EditOutlines.of(home(null), LABELS, EditModeController.Card.BAR).get(2).lit);
        List<EditOutlines.Outline> panes = EditOutlines.of(workspace(
            new EditOutlines.Pane(new EditOutlines.Box(8, 40, 200, 690), 14f, "fish")), LABELS,
            EditModeController.Card.WINDOWS);
        assertTrue(panes.get(1).lit);
        assertFalse(panes.get(0).lit);
        // The lit pane's own rim is what its card edits: the view draws no ring over it.
        assertTrue(EditOutlinesView.hidesItsRim(panes.get(1)));
        assertFalse(EditOutlinesView.hidesItsRim(panes.get(0)));
        // Global's card is every surface's look: no one outline is lit.
        for (EditOutlines.Outline outline : EditOutlines.of(home(null), LABELS, EditModeController.Card.GLOBAL))
            assertFalse(outline.lit);
    }

    @Test
    public void noScreenNoOutlines() {
        assertTrue(EditOutlines.of(new EditOutlines.Scene(new EditOutlines.Box(0, 0, 0, 0), null,
            Collections.emptyList(), null, 0f, null, 0f, 1f), LABELS, null).isEmpty());
    }

    private static final EditOutlines.Labels STATUS_LABELS =
        new EditOutlines.Labels("Wallpaper", "Home", "Dock", "Keyboard", "Status bar");

    private static EditOutlines.Scene withStatus(EditOutlines.Box status, boolean lit) {
        return new EditOutlines.Scene(SCREEN, new EditOutlines.Box(0, 0, 400, 690),
            Collections.emptyList(), BAR, 20f, null, 0f, status, 12f, lit, 1f);
    }

    @Test
    public void theStatusOutlineStandsOnlyWhileTheStripShows() {
        assertEquals("WALLPAPER:Wallpaper HOME:Home BAR:Dock",
            surfaces(EditOutlines.of(withStatus(null, false), STATUS_LABELS, null)));
        List<EditOutlines.Outline> top = EditOutlines.of(
            withStatus(new EditOutlines.Box(8, 40, 392, 80), false), STATUS_LABELS, null);
        assertEquals("WALLPAPER:Wallpaper HOME:Home BAR:Dock STATUS:Status bar", surfaces(top));
        EditOutlines.Outline status = top.get(3);
        assertEquals(new EditOutlines.Box(8, 40, 392, 80), status.box);
        assertEquals(EditOutlines.LabelAt.ON_EDGE, status.labelAt);
        assertFalse(status.lit);
        // An empty box is no outline.
        assertEquals("WALLPAPER:Wallpaper HOME:Home BAR:Dock",
            surfaces(EditOutlines.of(withStatus(new EditOutlines.Box(8, 40, 8, 80), false), STATUS_LABELS, null)));
    }

    @Test
    public void aStatusBarAtTheScreensTopLightsWithItsCard() {
        List<EditOutlines.Outline> outlines = EditOutlines.of(
            withStatus(new EditOutlines.Box(8, 0, 392, 40), true), STATUS_LABELS, null);
        EditOutlines.Outline status = outlines.get(outlines.size() - 1);
        assertEquals(EditOutlines.Surface.STATUS, status.surface);
        assertTrue(status.lit);
    }

    // ------------------------------------------------------------------ where the labels stand

    /** Pong: 1080 x 2412 at 420 dpi, the status bar and cutout 139 px. */
    private static final float D = 2.625f;
    private static final float W = 1080f;
    private static final float H = 2412f;
    private static final float INSET = 139f;
    /** Label pills at 1x font: {width, height}. */
    private static final float PILL_H = 46f;
    private static final float CHIP_H = 68f;

    private static float[] sizes(List<EditOutlines.Outline> outlines, float scale) {
        float[] sizes = new float[2 * outlines.size()];
        for (int i = 0; i < outlines.size(); i++) {
            EditOutlines.Outline outline = outlines.get(i);
            boolean chip = outline.labelAt == EditOutlines.LabelAt.CHIP;
            sizes[2 * i] = (outline.label.length() * 20f + 40f) * scale;
            sizes[2 * i + 1] = chip ? Math.max(CHIP_H, PILL_H * scale) : PILL_H * scale;
        }
        return sizes;
    }

    private static float[] place(List<EditOutlines.Outline> outlines, float[] avoid, int avoidCount,
                                 float width, float height, float scale) {
        float[] out = new float[4 * outlines.size()];
        EditOutlines.placeLabels(outlines, sizes(outlines, scale), avoid, avoidCount, width, height, INSET, D, out);
        return out;
    }

    private static boolean overlaps(float[] a, int at, float l, float t, float r, float b) {
        return a[at] < r && l < a[at + 2] && a[at + 1] < b && t < a[at + 3];
    }

    /**
     * Every placed pill: in the view, under the system bar, over no other surface's content, no
     * widget, no other pill; its own surface's only where it rides the Dock's or keyboard's edge.
     */
    private static void assertClear(List<EditOutlines.Outline> outlines, float[] out, float[] avoid,
                                    int avoidCount, float width, float height) {
        for (int i = 0; i < outlines.size(); i++) {
            int at = 4 * i;
            if (Float.isNaN(out[at])) continue;
            String name = outlines.get(i).surface + " label";
            assertTrue(name + " in the view", out[at] >= 0f && out[at + 2] <= width && out[at + 3] <= height);
            assertTrue(name + " under the system bar", out[at + 1] >= INSET);
            for (int j = 0; j < outlines.size(); j++) {
                EditOutlines.Outline other = outlines.get(j);
                if (EditOutlines.isGround(other.surface)) continue;
                EditOutlines.Box box = other.box;
                if (j == i) {
                    boolean rides = other.surface == EditOutlines.Surface.BAR
                        || other.surface == EditOutlines.Surface.KEYBOARD;
                    float half = (out[at + 3] - out[at + 1]) / 2f;
                    if (rides) assertTrue(name + " covers at most its own top edge",
                        out[at + 3] <= box.top + half + 0.001f || out[at + 1] >= box.bottom
                            || out[at + 2] <= box.left || out[at] >= box.right);
                    else if (other.surface == EditOutlines.Surface.STATUS)
                        assertFalse(name + " on its own chips", overlaps(out, at, box.left, box.top, box.right, box.bottom));
                    continue;
                }
                assertFalse(name + " over " + other.surface,
                    overlaps(out, at, box.left, box.top, box.right, box.bottom));
            }
            for (int k = 0; k < avoidCount; k++) {
                assertFalse(name + " over widget " + k, overlaps(out, at, avoid[4 * k], avoid[4 * k + 1],
                    avoid[4 * k + 2], avoid[4 * k + 3]));
            }
            for (int j = 0; j < i; j++) {
                if (Float.isNaN(out[4 * j])) continue;
                assertFalse(name + " over " + outlines.get(j).surface + " label",
                    overlaps(out, at, out[4 * j], out[4 * j + 1], out[4 * j + 2], out[4 * j + 3]));
            }
        }
    }

    private static int index(List<EditOutlines.Outline> outlines, EditOutlines.Surface surface) {
        for (int i = 0; i < outlines.size(); i++) if (outlines.get(i).surface == surface) return i;
        return -1;
    }

    private static List<EditOutlines.Outline> pongHome(EditOutlines.Box status, EditOutlines.Box bar,
                                                       EditOutlines.Box keyboard, float width, float height) {
        EditOutlines.Scene scene = new EditOutlines.Scene(new EditOutlines.Box(0, 0, width, height),
            new EditOutlines.Box(0, INSET, width, bar != null ? bar.top : height), Collections.emptyList(),
            bar, 20f * D, keyboard, 0f, status, 12f * D, false, D);
        return EditOutlines.of(scene, STATUS_LABELS, null);
    }

    private static final float[] NONE = new float[0];

    @Test
    public void pongsStatusBarOnTopKeepsEveryLabelOffItsChips() {
        EditOutlines.Box status = new EditOutlines.Box(0, 150, W, 260);
        List<EditOutlines.Outline> outlines = pongHome(status, new EditOutlines.Box(0, 1782, W, 2165), null, W, H);
        for (float scale : new float[] {1f, 1.3f, 2f}) {
            float[] out = place(outlines, NONE, 0, W, H, scale);
            assertClear(outlines, out, NONE, 0, W, H);
            for (EditOutlines.Surface surface : new EditOutlines.Surface[] {EditOutlines.Surface.WALLPAPER,
                EditOutlines.Surface.HOME, EditOutlines.Surface.STATUS, EditOutlines.Surface.BAR}) {
                assertFalse(surface + " labelled at " + scale + "x", Float.isNaN(out[4 * index(outlines, surface)]));
            }
            // The status bar's and the chip's labels stand just below the strip, in the gap.
            int s = 4 * index(outlines, EditOutlines.Surface.STATUS);
            assertTrue(out[s + 1] >= status.bottom);
            assertTrue(out[4 * index(outlines, EditOutlines.Surface.WALLPAPER) + 1] >= status.bottom);
        }
        // The Dock's still rides its top edge: nothing else is there.
        float[] out = place(outlines, NONE, 0, W, H, 1f);
        assertEquals(1782f - PILL_H / 2f, out[4 * index(outlines, EditOutlines.Surface.BAR) + 1], 0.001f);
    }

    @Test
    public void aStatusBarAtTheBottomTakesItsLabelAboveIt() {
        EditOutlines.Box status = new EditOutlines.Box(0, 1660, W, 1770);
        List<EditOutlines.Outline> outlines = pongHome(status, new EditOutlines.Box(0, 1782, W, 2165), null, W, H);
        float[] out = place(outlines, NONE, 0, W, H, 1f);
        assertClear(outlines, out, NONE, 0, W, H);
        int s = 4 * index(outlines, EditOutlines.Surface.STATUS);
        assertFalse(Float.isNaN(out[s]));
        assertTrue(out[s + 3] <= status.top);
    }

    @Test
    public void withTheKeyboardUpNoLabelCoversTheDockOrTheKeys() {
        EditOutlines.Box bar = new EditOutlines.Box(0, 1150, W, 1450);
        EditOutlines.Box keyboard = new EditOutlines.Box(0, 1450, W, 2300);
        for (EditOutlines.Box status : new EditOutlines.Box[] {null, new EditOutlines.Box(0, 150, W, 260)}) {
            List<EditOutlines.Outline> outlines = pongHome(status, bar, keyboard, W, H);
            float[] out = place(outlines, NONE, 0, W, H, 1f);
            assertClear(outlines, out, NONE, 0, W, H);
        }
    }

    @Test
    public void aFloatingDocksCardIsClearedTheSameWay() {
        // Floating: a card inset from the screen's sides and bottom.
        EditOutlines.Box bar = new EditOutlines.Box(32, 1900, W - 32, 2240);
        List<EditOutlines.Outline> outlines = pongHome(new EditOutlines.Box(0, 150, W, 260), bar, null, W, H);
        float[] out = place(outlines, NONE, 0, W, H, 1f);
        assertClear(outlines, out, NONE, 0, W, H);
        assertFalse(Float.isNaN(out[4 * index(outlines, EditOutlines.Surface.BAR)]));
    }

    @Test
    public void inLandscapeWithARailTheLabelsKeepClear() {
        float w = 2412f;
        float h = 1080f;
        // The rail on the right, then on the left.
        for (boolean right : new boolean[] {true, false}) {
            EditOutlines.Box rail = right ? new EditOutlines.Box(w - 200, 0, w, h) : new EditOutlines.Box(0, 0, 200, h);
            EditOutlines.Box area = right ? new EditOutlines.Box(0, INSET, w - 200, h)
                : new EditOutlines.Box(200, INSET, w, h);
            EditOutlines.Scene scene = new EditOutlines.Scene(new EditOutlines.Box(0, 0, w, h),
                area, Collections.emptyList(), rail, 20f * D, null, 0f,
                new EditOutlines.Box(area.left, 150, area.right, 260), 12f * D, false, D);
            List<EditOutlines.Outline> outlines = EditOutlines.of(scene, STATUS_LABELS, null);
            for (float scale : new float[] {1f, 2f}) {
                float[] out = place(outlines, NONE, 0, w, h, scale);
                assertClear(outlines, out, NONE, 0, w, h);
                assertFalse(Float.isNaN(out[4 * index(outlines, EditOutlines.Surface.WALLPAPER)]));
                // The rail runs top to bottom: the Dock's pill stands on its inner side, off the rail.
                int dock = 4 * index(outlines, EditOutlines.Surface.BAR);
                assertFalse("the Dock pill is drawn", Float.isNaN(out[dock]));
                assertTrue("the Dock pill is off the rail",
                    right ? out[dock + 2] <= rail.left : out[dock] >= rail.right);
            }
        }
    }

    @Test
    public void emptyRowKeepsAdjacentItemOutlinesAligned() {
        float gap = 6f;
        // Row 0 (empty) over two items whose tops differ from the row's bottom by different amounts.
        float[] boxes = {
            0f, 0f, 1000f, 100f,
            10f, 100f, 400f, 200f,
            400f, 104f, 990f, 200f,
        };
        EditOutlines.keepApart(boxes, 3, 1, 0f, 0f, 1000f, 300f, gap);
        assertEquals("item tops stay as they were", 100f, boxes[5], 0.001f);
        assertEquals(104f, boxes[9], 0.001f);
        // The row's one bottom edge stands a gap above the nearest item edge.
        assertEquals(100f - gap, boxes[3], 0.001f);
        // Either order of the items gives the same row.
        float[] swapped = {
            0f, 0f, 1000f, 100f,
            400f, 104f, 990f, 200f,
            10f, 100f, 400f, 200f,
        };
        EditOutlines.keepApart(swapped, 3, 1, 0f, 0f, 1000f, 300f, gap);
        assertEquals(boxes[3], swapped[3], 0.001f);
    }

    @Test
    public void wallpaperChipUsesSpaceBelowTheShorterWidget() {
        List<EditOutlines.Outline> outlines = pongHome(null, new EditOutlines.Box(0, 1782, W, 2165), null, W, H);
        // A short widget on the right, a tall one on the left with no room between them.
        float[] widgets = {0f, 100f, 590f, 1500f, 600f, 100f, W, 400f};
        float[] out = place(outlines, widgets, 2, W, H, 1f);
        assertClear(outlines, out, widgets, 2, W, H);
        int chip = 4 * index(outlines, EditOutlines.Surface.WALLPAPER);
        assertFalse("the chip is drawn", Float.isNaN(out[chip]));
        assertEquals(400f + 6f * D, out[chip + 1], 0.001f);
    }

    @Test
    public void theChipStepsLeftOfAWidgetAndIsLeftOutWhereNoSpotIsFree() {
        List<EditOutlines.Outline> outlines = pongHome(null, new EditOutlines.Box(0, 1782, W, 2165), null, W, H);
        float[] widget = {700f, 100f, W, 600f};
        float[] out = place(outlines, widget, 1, W, H, 1f);
        assertClear(outlines, out, widget, 1, W, H);
        int chip = 4 * index(outlines, EditOutlines.Surface.WALLPAPER);
        assertEquals(700f - 6f * D, out[chip + 2], 0.001f);
        // A wall of widgets: the chip has nowhere free and is not drawn (the bottom bar names it).
        float[] wall = {0f, 0f, W, H};
        out = place(outlines, wall, 1, W, H, 1f);
        assertTrue(Float.isNaN(out[chip]));
        assertClear(outlines, out, wall, 1, W, H);
    }

    @Test
    public void panesSideBySideNeverWearLabelsOverEachOther() {
        EditOutlines.Scene scene = new EditOutlines.Scene(new EditOutlines.Box(0, 0, W, H), null,
            Arrays.asList(new EditOutlines.Pane(new EditOutlines.Box(0, 300, 540, 1700), 14f, "fish"),
                new EditOutlines.Pane(new EditOutlines.Box(540, 300, W, 1000), 14f, "vim"),
                new EditOutlines.Pane(new EditOutlines.Box(540, 1000, W, 1700), 14f, "htop")),
            new EditOutlines.Box(0, 1782, W, 2165), 20f * D, null, 0f, new EditOutlines.Box(0, 150, W, 260),
            12f * D, false, D);
        List<EditOutlines.Outline> outlines = EditOutlines.of(scene, STATUS_LABELS, null);
        float[] out = place(outlines, NONE, 0, W, H, 1f);
        assertClear(outlines, out, NONE, 0, W, H);
    }

    // ------------------------------------------------------------------ nested outlines

    @Test
    public void nestedAndNeighbouringOutlinesKeepTheirGap() {
        float gap = EditOutlines.NEST_GAP_DP * D;
        // The Dock's card, an empty row's outline (3dp beyond its row) and the apps row's items.
        float[] boxes = {
            -8f, 3f, 1088f, 120f,
            2f, 121f, 60f, 300f,
            60f, 121f, 1000f, 300f,
            1000f, 121f, 1078f, 300f,
        };
        EditOutlines.keepApart(boxes, 4, 0f, 0f, 1080f, 380f, gap);
        for (int i = 0; i < 4; i++) {
            int at = 4 * i;
            assertTrue("box " + i + " inside the card by the gap", boxes[at] >= gap - 0.001f
                && boxes[at + 1] >= gap - 0.001f && boxes[at + 2] <= 1080f - gap + 0.001f
                && boxes[at + 3] <= 380f - gap + 0.001f);
            assertTrue("box " + i + " still a shape", boxes[at + 2] - boxes[at] > gap
                && boxes[at + 3] - boxes[at + 1] > gap);
        }
        // The empty row and the row below it read as two outlines, a gap apart.
        for (int i = 1; i < 4; i++) assertTrue(boxes[4 * i + 1] - boxes[3] >= gap - 0.001f);
        // Side by side items stand a gap apart.
        assertTrue(boxes[8] - boxes[6] >= gap - 0.001f);
        assertTrue(boxes[12] - boxes[10] >= gap - 0.001f);
    }

    @Test
    public void outlinesAlreadyApartStayWhereTheyAre() {
        float[] boxes = {40f, 40f, 400f, 200f, 440f, 40f, 800f, 200f};
        EditOutlines.keepApart(boxes, 2, 0f, 0f, 1000f, 300f, 16f);
        assertEquals(40f, boxes[0], 0f);
        assertEquals(400f, boxes[2], 0f);
        assertEquals(440f, boxes[4], 0f);
        assertEquals(200f, boxes[7], 0f);
    }

    @Test
    public void everyRingIsKeptWhollyInsideTheMiniaturesRoundedRect() {
        EditOutlines.Box room = new EditOutlines.Box(100, 50, 500, 850);
        List<EditOutlines.Outline> rings = EditOutlines.insideOf(Arrays.asList(
            new EditOutlines.Outline(EditOutlines.Surface.KEYBOARD, new EditOutlines.Box(90, 600, 510, 860),
                30f, "", EditOutlines.LabelAt.ON_EDGE, true),
            new EditOutlines.Outline(EditOutlines.Surface.WALLPAPER, new EditOutlines.Box(103, 53, 497, 847),
                100f, "", EditOutlines.LabelAt.CHIP, true),
            new EditOutlines.Outline(EditOutlines.Surface.PANE, new EditOutlines.Box(-50, -50, 40, 40),
                10f, "", EditOutlines.LabelAt.INSIDE, true)), room, 4f, 20f);
        assertEquals("a ring wholly outside is dropped", 2, rings.size());
        assertEquals(new EditOutlines.Box(104, 600, 496, 846), rings.get(0).box);
        assertEquals("the wallpaper's ring follows the room's corner inside the edge", 16f,
            rings.get(1).radiusPx, 0f);
        for (EditOutlines.Outline ring : rings) {
            assertTrue(ring.box.left >= 104 && ring.box.top >= 54 && ring.box.right <= 496 && ring.box.bottom <= 846);
        }
    }

    @Test
    public void aFlushDocksRingKeepsItsGapOutsideTheScreenWhileAFloatingOneStaysInside() {
        EditOutlines.Box room = new EditOutlines.Box(100, 50, 500, 850);
        // Docked: the Dock spans the screen's width; its ring is the Dock grown by 4 on every side.
        EditOutlines.Box flush = new EditOutlines.Box(96, 780, 504, 854);
        // Floating: a card standing 12 in from the sides, its ring grown the same.
        EditOutlines.Box floating = new EditOutlines.Box(108, 780, 492, 840);
        List<EditOutlines.Outline> rings = EditOutlines.insideOf(Arrays.asList(
            new EditOutlines.Outline(EditOutlines.Surface.BAR, flush, 30f, "", EditOutlines.LabelAt.ON_EDGE, true)),
            room, 4f, 20f, 4f);
        assertEquals("the flush ring's sides stand outside the screen, clear of the Dock", flush.left,
            rings.get(0).box.left, 0f);
        assertEquals(flush.right, rings.get(0).box.right, 0f);
        rings = EditOutlines.insideOf(Arrays.asList(
            new EditOutlines.Outline(EditOutlines.Surface.BAR, floating, 30f, "", EditOutlines.LabelAt.ON_EDGE, true)),
            room, 4f, 20f, 4f);
        assertEquals("a floating Dock's ring is untouched", floating, rings.get(0).box);
        rings = EditOutlines.insideOf(Arrays.asList(
            new EditOutlines.Outline(EditOutlines.Surface.KEYBOARD, flush, 30f, "", EditOutlines.LabelAt.ON_EDGE, true)),
            room, 4f, 20f, 4f);
        assertEquals("the keyboard's ring keeps to the inside", 104f, rings.get(0).box.left, 0f);
    }
}
