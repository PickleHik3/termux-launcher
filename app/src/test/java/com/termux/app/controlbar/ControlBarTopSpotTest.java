package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockGrid;
import com.termux.app.controlbar.dock.StatusItems;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.ReadingKind;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The top spot is the Dock's own view showing the layout's top row ({@link ControlBarView#topSpot}):
 * it stands under the status bar where the chrome layer starts, wears the Dock's glass while shown,
 * draws the row as the Dock draws any row, and runs a tap as the Dock runs it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w412dp-h800dp-mdpi")
public class ControlBarTopSpotTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;

    private static final int BAR_W = 388;

    private final List<String> heard = new ArrayList<>();

    private final ControlBarView.Listener mListener = new ControlBarView.Listener() {
        @Override public void onMark(int index) { heard.add("mark " + index); }
        @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
        @Override public void onPinnedApp(int index) { heard.add("app " + index); }
        @Override public void onReadingHeld(@NonNull android.graphics.Rect cell, @Nullable ReadingKind glyph) {
            heard.add("reading " + glyph);
        }
        @Override public void onReading(@Nullable ReadingKind glyph) { heard.add("reading " + glyph); }
        @Override public void onNotifications(@Nullable String key) { heard.add("notifications " + key); }
        @Override public void onDockAct(@NonNull DockAct act, boolean hold) {
            heard.add("act " + act);
        }
        @Override public void onDockAct(@NonNull ControlBarView from,
                                        @NonNull DockAct act, boolean hold) {
            heard.add("touched " + (from.topSpot() != null));
            onDockAct(act, hold);
        }
    };

    @NonNull
    private ControlBarView laidOut(@NonNull Activity activity) {
        ControlBarView bar = ControlBarView.topSpot(activity, mListener);
        int height = Math.round(StatusPlacement.MIN_TOP_BAR_DP * activity.getResources().getDisplayMetrics().density);
        bar.measure(View.MeasureSpec.makeMeasureSpec(BAR_W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, BAR_W, height);
        return bar;
    }

    /** {@code items} as Home's top row, handed to the top spot as the controller hands it. */
    private static void showTop(@NonNull ControlBarView bar, @NonNull List<DockItem> items) {
        DockLayout layout = DockLayout.of(Arrays.asList(DockRow.of(DockRow.Show.TOP, false, items)));
        bar.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        bar.setButtonRows(DockButtonRows.of(StatusItems.topAsDock(layout, false), ControlBarPlacement.Place.HOME));
    }

    /**
     * The chrome layer starts below the root's status-bar padding, known only after layout; read at
     * attach it was 0 and the bar stood the whole padding too low (pong, 12-02).
     */
    @Test public void theTopSpotStandsByWhereTheLayerStartsOnceItIsLaidOut() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.get();
        int rootPadding = 5;
        FrameLayout root = new FrameLayout(activity);
        root.setPadding(0, rootPadding, 0, 0);
        FrameLayout layer = new FrameLayout(activity);
        root.addView(layer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ControlBarView bar = ControlBarView.topSpot(activity, mListener);
        layer.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
        activity.setContentView(root);
        controller.setup();
        ShadowLooper.idleMainLooper();

        int[] at = new int[2];
        layer.getLocationInWindow(at);
        assertEquals("the layer starts below the root's padding", rootPadding, at[1], 0);
        float density = activity.getResources().getDisplayMetrics().density;
        assertEquals("placed from where the layer stands, not from 0",
            TopStatusBar.topInLayerPx(0, 0, at[1], density), bar.getTranslationY(), 0f);
    }

    /** The glass the Dock's service grants is the background, a capsule; none grants nothing. */
    @Test public void theTopSpotWearsTheDocksGlass() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ControlBarView bar = laidOut(activity);
        TopSpot spot = bar.topSpot();
        assertNotNull(spot);
        final Drawable glass = new ColorDrawable(0x80FFFFFF);
        final Drawable[] grant = {glass};
        final float[] radius = {-1f};
        spot.setGlassSource(new TopSpot.GlassSource() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                radius[0] = radiusPx;
                return grant[0];
            }

            @Override public void letGo(@NonNull View anchor) {}
        });
        spot.show(false);
        assertFalse(spot.wearsGlass());
        assertNotSame(glass, bar.getBackground());
        bar.setCornerRadiusPx(6f);
        spot.show(true);
        assertTrue(spot.wearsGlass());
        assertSame(glass, bar.getBackground());
        assertEquals("Global's Corners (2026-12-12, no longer a capsule)", 6f, radius[0], 0f);
        bar.setCornerRadiusPx(500f);
        spot.dressGlass();
        assertEquals("half its height at most", bar.getHeight() / 2f, radius[0], 0f);
        grant[0] = null;
        spot.dressGlass();
        assertFalse(spot.wearsGlass());
        assertNull(bar.getBackground());
    }

    /** Hiding the top spot (nothing on top, a keyboard up, the Dock away) lets its glass go, once. */
    @Test public void hidingTheTopSpotLetsItsGlassGo() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ControlBarView bar = laidOut(activity);
        TopSpot spot = bar.topSpot();
        assertNotNull(spot);
        final int[] letGo = {0};
        spot.setGlassSource(new TopSpot.GlassSource() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                return new ColorDrawable(0x80FFFFFF);
            }

            @Override public void letGo(@NonNull View anchor) {
                letGo[0]++;
            }
        });
        spot.show(false);
        spot.show(true);
        int before = letGo[0];
        spot.show(false);
        assertEquals(before + 1, letGo[0]);
        assertFalse(spot.wearsGlass());
        spot.show(false);
        assertEquals(before + 1, letGo[0]);
    }

    /**
     * Going Home from a Workspace the top bar was there in one frame and not in the next (pong,
     * 12-24). It fades, its glass with it, and neither end asks for a layout inside the slide; what
     * stands under it is told at once.
     */
    @Test public void theTopSpotLeavesAndComesByAFade() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        ControlBarView bar = inLayer(controller, new View(controller.get()));
        TopSpot spot = bar.topSpot();
        assertNotNull(spot);
        final int[] letGo = {0};
        spot.setGlassSource(new TopSpot.GlassSource() {
            @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                return new ColorDrawable(0x80FFFFFF);
            }

            @Override public void letGo(@NonNull View anchor) {
                letGo[0]++;
            }
        });
        letGo[0] = 0;
        ShadowLooper.idleMainLooper();

        spot.show(false);
        assertFalse(bar.standsOnTop());
        assertEquals("it draws on", View.VISIBLE, bar.getVisibility());
        assertEquals("from where it stood", 1f, bar.getAlpha(), 0f);
        assertEquals(0, letGo[0]);
        assertFalse(bar.isLayoutRequested());
        ShadowLooper.idleMainLooper(200, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(View.INVISIBLE, bar.getVisibility());
        assertEquals(1, letGo[0]);

        spot.show(true);
        assertTrue(bar.standsOnTop());
        assertEquals("from nothing", 0f, bar.getAlpha(), 0f);
        assertFalse(bar.isLayoutRequested());
        ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(1f, bar.getAlpha(), 0f);
        assertTrue(spot.wearsGlass());
    }

    /** A tap on a reading in the top row runs what a tap on it in the Dock runs. */
    @Test public void aTapOnAReadingRunsWhatTheDocksRuns() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ControlBarView bar = laidOut(activity);
        int units = DockLayout.UNITS;
        DockItem cpu = DockItem.block(DockBlock.CPU, units - C, C);
        showTop(bar, Arrays.asList(DockItem.block(DockBlock.MARKS, 0, 2 * C), cpu));
        float pad = TopStatusBar.endPadPx(activity.getResources().getDisplayMetrics().density);
        DockGrid.Span span = new DockGrid(pad, BAR_W - pad, dpOf(activity, DockButtonRows.CELL_GAP_DP), units).span(cpu);
        float x = (span.from + span.to) / 2f;
        float y = bar.getHeight() / 2f;
        long t = android.os.SystemClock.uptimeMillis();
        bar.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        bar.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, x, y, 0));
        ShadowLooper.idleMainLooper();
        assertTrue("the reading opened: " + heard, heard.contains("reading CPU"));
    }

    /** The top spot in a layer laid out in an activity, with the far card's view behind it. */
    private ControlBarView inLayer(@NonNull ActivityController<Activity> controller, @NonNull View far) {
        Activity activity = controller.get();
        FrameLayout layer = new FrameLayout(activity);
        ControlBarView bar = ControlBarView.topSpot(activity, mListener);
        layer.addView(far, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
        layer.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40));
        activity.setContentView(layer);
        controller.setup();
        ShadowLooper.idleMainLooper();
        return bar;
    }

    /**
     * In Full screen the top spot rises to the screen's top past the camera. Floating, its glass is
     * a card each side of the camera's gap, the far one worn by the view behind it; Docked, one card
     * stays behind the camera and only the items rise.
     */
    @Test public void inFullScreenTheTopSpotRisesAndSplitsRoundTheCamera() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        View far = new View(controller.get());
        ControlBarView bar = inLayer(controller, far);
        Activity activity = controller.get();
        int units = DockLayout.UNITS;
        showTop(bar, Arrays.asList(DockItem.block(DockBlock.MARKS, 0, 2 * C),
            DockItem.block(DockBlock.CPU, units - C, C)));
        TopSpot spot = bar.topSpot();
        assertNotNull(spot);
        final List<View> worn = new ArrayList<>();
        spot.setGlassSource(new TopSpot.GlassSource() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                worn.add(anchor);
                return new ColorDrawable(0x80FFFFFF);
            }

            @Override public void letGo(@NonNull View anchor) {}
        });
        spot.setFarCard(far);
        float density = activity.getResources().getDisplayMetrics().density;
        float under = bar.getTranslationY();
        int width = bar.getWidth();
        int[] box = {width / 2 - 20, 0, width / 2 + 20, Math.round(under) + 10};
        spot.setCameraBox(box);
        ShadowLooper.idleMainLooper();

        assertTrue(spot.rises());
        assertEquals("at the screen's top, as with no cutout", TopStatusBar.topInLayerPx(0, 0, 0, density),
            bar.getTranslationY(), 0f);
        assertTrue("the spot's own card", bar.getBackground() instanceof CardGlass);
        assertEquals("wearing a card asks for no padding, so no layout", 0, bar.getPaddingLeft() + bar.getPaddingRight());
        assertEquals(View.VISIBLE, far.getVisibility());
        assertTrue("the far card wears glass of its own", worn.contains(far));
        assertFalse(far.getBackground() instanceof CardGlass);
        assertEquals("the far card is only as large as its card: from the gap's end", box[2], far.getLeft());
        assertEquals(bar.getRight(), far.getRight());
        assertEquals(bar.getTranslationY(), far.getTranslationY(), 0f);

        // Docked: one card from the screen's top, its items under the same air as Floating's.
        spot.setDocked(true);
        ShadowLooper.idleMainLooper();
        assertTrue(spot.rises());
        assertEquals(StatusPlacement.topBarTopPx(0, 0, density), bar.topInsetPx());
        assertEquals(View.GONE, far.getVisibility());
        assertFalse(bar.getBackground() instanceof CardGlass);

        // Out of Full screen (no box) it stands as it always stood.
        spot.setDocked(false);
        spot.setCameraBox(null);
        ShadowLooper.idleMainLooper();
        assertFalse(spot.rises());
        assertEquals(View.GONE, far.getVisibility());
        assertFalse(bar.getBackground() instanceof CardGlass);
    }

    /**
     * The far card stands from the gap's end to the spot's end with the spot's own side margins, and
     * follows the spot when those margins change.
     */
    @Test public void theFarCardStandsFromTheGapsEndWithTheBarsMargin() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        View far = new View(controller.get());
        ControlBarView bar = inLayer(controller, far);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) bar.getLayoutParams();
        params.leftMargin = 24;
        params.rightMargin = 24;
        bar.setLayoutParams(params);
        ShadowLooper.idleMainLooper();
        showTop(bar, Arrays.asList(DockItem.block(DockBlock.MARKS, 0, 2 * C),
            DockItem.block(DockBlock.CPU, DockLayout.UNITS - C, C)));
        TopSpot spot = bar.topSpot();
        assertNotNull(spot);
        spot.setGlassSource(new TopSpot.GlassSource() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) {
                return new ColorDrawable(0x80FFFFFF);
            }

            @Override public void letGo(@NonNull View anchor) {}
        });
        spot.setFarCard(far);
        int middle = (bar.getLeft() + bar.getRight()) / 2;
        int[] box = {middle - 20, 0, middle + 20, Math.round(bar.getTranslationY()) + 10};
        spot.setCameraBox(box);
        ShadowLooper.idleMainLooper();

        assertEquals(View.VISIBLE, far.getVisibility());
        assertEquals("from the camera's right edge, on screen", box[2], far.getLeft());
        assertEquals("to the spot's end, within its margin", bar.getRight(), far.getRight());
        assertNotNull("its own glass", far.getBackground());

        // The margins change: the spot narrows and its far card's end follows it.
        params = (FrameLayout.LayoutParams) bar.getLayoutParams();
        params.leftMargin = 48;
        params.rightMargin = 48;
        bar.setLayoutParams(params);
        ShadowLooper.idleMainLooper();
        ShadowLooper.idleMainLooper();
        assertEquals(box[2], far.getLeft());
        assertEquals(bar.getRight(), far.getRight());
    }

    /** Turned out of Full screen while hidden, the spot no longer rises, though it is not followed. */
    @Test public void outOfFullScreenWhileHiddenTheTopSpotNoLongerRises() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        View far = new View(controller.get());
        ControlBarView bar = inLayer(controller, far);
        showTop(bar, Arrays.asList(DockItem.block(DockBlock.MARKS, 0, 2 * C),
            DockItem.block(DockBlock.CPU, DockLayout.UNITS - C, C)));
        TopSpot spot = bar.topSpot();
        assertNotNull(spot);
        int width = bar.getWidth();
        spot.setCameraBox(new int[] {width / 2 - 20, 0, width / 2 + 20, Math.round(bar.getTranslationY()) + 10});
        ShadowLooper.idleMainLooper();
        assertTrue(spot.rises());

        bar.setVisibility(View.GONE);
        spot.setCameraBox(null);
        ShadowLooper.idleMainLooper();
        assertFalse(spot.rises());
    }

    /** Split round the camera, the tint correction layer lies on the cards and leaves the gap clear. */
    @Test public void theTintLayerLeavesTheCameraGapClear() {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        View far = new View(controller.get());
        ControlBarView bar = inLayer(controller, far);
        showTop(bar, Arrays.asList(DockItem.block(DockBlock.MARKS, 0, 2 * C),
            DockItem.block(DockBlock.CPU, DockLayout.UNITS - C, C)));
        TopSpot spot = bar.topSpot();
        assertNotNull(spot);
        int width = bar.getWidth();
        int[] box = {width / 2 - 20, 0, width / 2 + 20, Math.round(bar.getTranslationY()) + 10};
        spot.setCameraBox(box);
        ShadowLooper.idleMainLooper();
        bar.setTint(0x4D000000);
        final List<RectF> tinted = new ArrayList<>();
        bar.draw(new Canvas(Bitmap.createBitmap(width, Math.max(1, bar.getHeight()), Bitmap.Config.ARGB_8888)) {
            @Override public void drawRect(float l, float t, float r, float b, @NonNull Paint paint) {
                if (paint.getColor() == 0x4D000000) tinted.add(new RectF(l, t, r, b));
            }

            @Override public void drawRoundRect(float l, float t, float r, float b, float rx, float ry, @NonNull Paint paint) {
                if (paint.getColor() == 0x4D000000) tinted.add(new RectF(l, t, r, b));
            }
        });
        assertEquals("a tint for each card: " + tinted, 2, tinted.size());
        for (RectF r : tinted) {
            assertTrue("no tint over the gap: " + r, r.right <= box[0] || r.left >= box[2]);
        }
    }

    /**
     * The top bar is its row: a button's plate, which fills a Dock row, stands its own air in from
     * the bar's edges above and below, never flush with them.
     */
    @Test public void inTheTopBarAPlateKeepsItsOwnAirFromTheEdges() {
        ControlBarView bar = topBarOf(Collections.<DockItem>emptyList());
        float density = bar.getResources().getDisplayMetrics().density;
        assertFalse("a plate stands", bar.mButtonPills.isEmpty());
        float air = DockButtonRows.ITEM_AIR_DP * density;
        for (RectF plate : bar.mButtonPills) {
            assertEquals("its air above: " + plate, air, plate.top, 0.5f);
            assertEquals("its air below: " + plate, bar.getHeight() - air, plate.bottom, 0.5f);
            assertTrue("its air at the bar's start: " + plate, plate.left >= air - 0.5f);
        }
    }

    /**
     * Its pieces' corners nest in the bar's at the air they keep from its edge, their own: at the
     * default 24 dp corner a plate is a full pill in the pill-shaped bar, as before it was trimmed
     * (review of 12-16: the inside air took 4 dp off and left 8 dp corners on 21 dp plates).
     */
    @Test public void inTheTopBarAPlateIsAPillAtTheDefaultCorner() {
        ControlBarView bar = topBarOf(Collections.<DockItem>emptyList());
        float density = bar.getResources().getDisplayMetrics().density;
        bar.setCornerRadiusPx(24f * density);
        assertFalse("a plate stands", bar.mButtonPills.isEmpty());
        for (RectF pill : bar.mButtonPills) {
            DockPlate plate = (DockPlate) pill;
            assertEquals("half its height: " + plate, plate.height() / 2f, plate.cornerPx, 0.5f);
        }
    }

    /**
     * A group beside the pinned apps on the top row wears the apps' capsule's height and corner, as
     * in the Dock, though both stand their own air in from the bar's edges (review of 12-16).
     */
    @Test public void inTheTopBarAGroupBesideThePinsMatchesTheirCapsule() {
        ControlBarView bar = topBarOf(Collections.singletonList(
            DockItem.block(DockBlock.PINNED_APPS, 4 * C, DockLayout.UNITS - 4 * C)));
        bar.setPinnedApps(Collections.singletonList(
            new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App", "pkg")));
        ShadowLooper.idleMainLooper();
        assertFalse("a plate stands", bar.mButtonPills.isEmpty());
        for (RectF pill : bar.mButtonPills) {
            DockPlate plate = (DockPlate) pill;
            assertTrue("it matches the apps: " + plate, plate.matchesApps());
            assertEquals(bar.mDeck.deckTop, plate.appsTop(), 0.5f);
            assertEquals(bar.mDeck.deckBottom, plate.appsBottom(), 0.5f);
        }
    }

    /**
     * The place chip beside the pinned apps on the top row stands as tall as their capsule, as a
     * group there does: never two heights side by side (the developer, 12-16).
     */
    @Test public void inTheTopBarThePlaceChipBesideThePinsIsAsTallAsTheirCapsule() {
        ControlBarView bar = topBarOf(Arrays.asList(
            DockItem.block(DockBlock.PINNED_APPS, 4 * C, DockLayout.UNITS - 6 * C),
            DockItem.block(DockBlock.PLACE, DockLayout.UNITS - 2 * C, 2 * C)));
        bar.setPinnedApps(Collections.singletonList(
            new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App", "pkg")));
        ShadowLooper.idleMainLooper();
        RectF chip = bar.reelRectForTest();
        assertFalse("the chip stands", chip.isEmpty());
        assertEquals("its top: " + chip, bar.mDeck.deckTop, chip.top, 0.5f);
        assertEquals("its bottom: " + chip, bar.mDeck.deckBottom, chip.bottom, 0.5f);
    }

    /** Without the pins on its line the chip stands its whole room, its own air from the bar's edges. */
    @Test public void inTheTopBarThePlaceChipWithoutPinsStandsItsRoom() {
        ControlBarView bar = topBarOf(Collections.singletonList(
            DockItem.block(DockBlock.PLACE, DockLayout.UNITS - 2 * C, 2 * C)));
        float air = DockButtonRows.ITEM_AIR_DP * bar.getResources().getDisplayMetrics().density;
        RectF chip = bar.reelRectForTest();
        assertFalse("the chip stands", chip.isEmpty());
        assertEquals("its top: " + chip, air, chip.top, 0.5f);
        assertEquals("its bottom: " + chip, bar.getHeight() - air, chip.bottom, 0.5f);
    }

    /**
     * A top bar as tall as its row ({@link StatusPlacement#topBarHeightPx}) holding a group of two
     * keys at its start and {@code rest} after them, laid out.
     */
    private ControlBarView topBarOf(@NonNull List<DockItem> rest) {
        ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        Activity activity = controller.get();
        float density = activity.getResources().getDisplayMetrics().density;
        FrameLayout layer = new FrameLayout(activity);
        ControlBarView bar = ControlBarView.topSpot(activity, mListener);
        List<DockItem> items = new ArrayList<>(Arrays.asList(
            DockItem.button(DockButton.of(
                DockAct.key("esc")), 0, 2 * C),
            DockItem.button(DockButton.of(
                DockAct.key("tab")), 2 * C, 2 * C)));
        items.addAll(rest);
        float rowDp = StatusPlacement.topBarDp(Collections.singletonList(DockRow.of(DockRow.Show.TOP, false, items)));
        layer.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            StatusPlacement.topBarHeightPx(rowDp, density)));
        activity.setContentView(layer);
        controller.setup();
        // The two keys in one group: its plate.
        DockRow row = com.termux.app.controlbar.dock.TestGroups.grouped(DockRow.of(DockRow.Show.TOP, false, items), 0,
            com.termux.app.controlbar.dock.TestGroups.group(0, 0, 4 * C));
        bar.setRows(ControlBarRows.of(ControlBarFront.home(3, 0)));
        bar.setButtonRows(DockButtonRows.of(StatusItems.topAsDock(DockLayout.of(Arrays.asList(row)), false),
            ControlBarPlacement.Place.HOME));
        ShadowLooper.idleMainLooper();
        return bar;
    }

    private static float dpOf(@NonNull Activity activity, float dp) {
        return dp * activity.getResources().getDisplayMetrics().density;
    }

    /** Each value text drawn, with where its middle stands. */
    private static final class Recording extends Canvas {
        final List<String> texts = new ArrayList<>();
        final List<Float> middles = new ArrayList<>();
        final List<Float> sizes = new ArrayList<>();

        Recording(Bitmap bitmap) {
            super(bitmap);
        }

        @Override public void drawText(@NonNull String text, float x, float y, @NonNull Paint paint) {
            Paint.FontMetrics metrics = paint.getFontMetrics();
            texts.add(text);
            middles.add(y + (metrics.ascent + metrics.descent) / 2f);
            sizes.add(paint.getTextSize());
            super.drawText(text, x, y, paint);
        }

        @Override public void drawText(@NonNull String text, int start, int end, float x, float y,
                                       @NonNull Paint paint) {
            Paint.FontMetrics metrics = paint.getFontMetrics();
            texts.add(text.substring(start, end));
            middles.add(y + (metrics.ascent + metrics.descent) / 2f);
            sizes.add(paint.getTextSize());
            super.drawText(text, start, end, x, y, paint);
        }
    }

    @After public void plainFontScale() {
        RuntimeEnvironment.setFontScale(1f);
    }

    /**
     * Classic's readings in the top row are one line: the glyph with its number beside it, at every
     * value (Memory at 63% stacked on pong, 12-10).
     */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void classicReadingsStandOnOneLineAtEveryValue() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ControlBarView bar = laidOut(activity);
        int units = DockLayout.UNITS;
        showTop(bar, Arrays.asList(
            DockItem.block(DockBlock.CPU, units - 3 * C, C),
            DockItem.block(DockBlock.MEMORY, units - 2 * C, C),
            DockItem.block(DockBlock.WEATHER, units - C, C)));
        float middle = bar.getHeight() / 2f;
        List<String> stacked = new ArrayList<>();
        for (int value : new int[] {5, 63, 88, 100}) {
            ReadingGlyphs glyphs = new ReadingGlyphs();
            glyphs.update(value, value, value, false, "31°");
            bar.setReadingGlyphs(glyphs);
            Recording canvas = new Recording(Bitmap.createBitmap(BAR_W, bar.getHeight(), Bitmap.Config.ARGB_8888));
            bar.draw(canvas);
            assertEquals("each reading drew its whole number at " + value,
                Arrays.asList(value + "%", value + "%", "31°"), canvas.texts);
            for (int i = 0; i < canvas.texts.size(); i++) {
                float off = canvas.middles.get(i) - middle;
                if (Math.abs(off) > 1.5f) stacked.add(canvas.texts.get(i) + " (" + off + "px off the line)");
            }
        }
        assertEquals("every number stands beside its glyph", "[]", stacked.toString());
    }

    /**
     * In a cramped cell a full reading loses its "%" before its number, and its neighbours on the
     * line lose theirs with it, at the same size: at a tenth of the line at a font scale of 3
     * "100%" does not fit beside its glyph even at the least size, "100" does (pong 12-10, 24.png:
     * Memory bare beside a CPU that kept its unit, at another size). Since the least size holds
     * still as the font grows (pong 2026-12-11), "100%" fits whole past 2.
     */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void aCrampedReadingDropsItsUnitBeforeItsNumber() {
        RuntimeEnvironment.setFontScale(3f);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ControlBarView bar = laidOut(activity);
        int units = DockLayout.UNITS;
        showTop(bar, Arrays.asList(
            DockItem.block(DockBlock.CPU, units - 2 * C, C),
            DockItem.block(DockBlock.MEMORY, units - C, C)));
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(100, 63, 100, false, null);
        bar.setReadingGlyphs(glyphs);
        Recording canvas = new Recording(Bitmap.createBitmap(BAR_W, bar.getHeight(), Bitmap.Config.ARGB_8888));
        bar.draw(canvas);
        assertEquals("the line drops its units together", "[100, 63]", canvas.texts.toString());
        assertEquals("neighbours stand at one size", canvas.sizes.get(0), canvas.sizes.get(1), 0.01f);
        float middle = bar.getHeight() / 2f;
        for (float m : canvas.middles) assertEquals("beside its glyph", middle, m, 1.5f);
    }

    /**
     * Four one-cell readings keep their numbers as the font grows, at one size (pong 2026-12-11:
     * at 1.3 every number in the top row went, and Weather and Battery lost theirs in the Dock).
     */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void fourOneCellReadingsKeepTheirNumbersAtLargerFonts() {
        for (float scale : new float[] {1f, 1.3f, 2f}) {
            RuntimeEnvironment.setFontScale(scale);
            Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
            ControlBarView bar = laidOut(activity);
            int units = DockLayout.UNITS;
            showTop(bar, Arrays.asList(
                DockItem.block(DockBlock.WEATHER, units - 4 * C, C),
                DockItem.block(DockBlock.CPU, units - 3 * C, C),
                DockItem.block(DockBlock.MEMORY, units - 2 * C, C),
                DockItem.block(DockBlock.BATTERY, units - 1 * C, C)));
            ReadingGlyphs glyphs = new ReadingGlyphs();
            glyphs.update(40, 61, 100, false, "16°");
            bar.setReadingGlyphs(glyphs);
            Recording canvas = new Recording(Bitmap.createBitmap(BAR_W, bar.getHeight(), Bitmap.Config.ARGB_8888));
            bar.draw(canvas);
            List<String> stems = new ArrayList<>();
            for (String text : canvas.texts) stems.add(text.replace("%", ""));
            assertEquals("every number stands at font scale " + scale,
                Arrays.asList("16°", "40", "61", "100"), stems);
            for (float size : canvas.sizes)
                assertEquals("one size on the line at " + scale, canvas.sizes.get(0), size, 0.01f);
        }
    }

    /**
     * Each status item is its own node for a screen reader: found under the finger, spoken with the
     * exact number its size may hide, tapped and held as a finger taps and holds it.
     */
    @Test public void eachStatusItemIsItsOwnNodeForAScreenReader() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ControlBarView bar = laidOut(activity);
        int units = DockLayout.UNITS;
        showTop(bar, Arrays.asList(
            DockItem.block(DockBlock.CPU, units - 2 * C, C),
            DockItem.block(DockBlock.BATTERY, units - C, C)));
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(18, 76, 100, true, null);
        bar.setReadingGlyphs(glyphs);
        assertEquals(2, bar.mStatusItems.count());
        android.graphics.RectF battery = bar.mStatusItems.get(1).rect;
        int node = bar.virtualViewAt(battery.centerX(), battery.centerY());
        assertEquals(ControlBarView.ITEM_BASE + 1, node);
        assertEquals("Battery 100%, Charging", bar.labelOf(node).toString());
        assertEquals("CPU 18%", bar.labelOf(ControlBarView.ITEM_BASE).toString());
        assertTrue(bar.clickVirtualView(ControlBarView.ITEM_BASE));
        assertEquals(Collections.singletonList("reading CPU"), heard);
        android.graphics.Rect card = bar.readingCell();
        assertEquals("the card stands at the item tapped", Math.round(bar.mStatusItems.get(0).rect.centerX()),
            card.centerX(), 1);
        assertNull("no node past the items", bar.labelOf(ControlBarView.ITEM_BASE + 2));
    }

    /** A screen reader's tap on the notifications opens the list, never the notification under its centre. */
    @Test public void aScreenReadersTapOnTheNotificationsOpensTheList() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ControlBarView bar = laidOut(activity);
        showTop(bar, Collections.singletonList(DockItem.block(DockBlock.NOTIFICATIONS, DockLayout.UNITS - C, C)));
        assertTrue(bar.clickVirtualView(ControlBarView.ITEM_BASE));
        assertEquals(Collections.singletonList("notifications null"), heard);
    }

    /**
     * The pinned apps on the top row: one line of icons, as many as fit, one page, no band for page
     * dots; a tap opens the app (the developer's answer, 12-10).
     */
    @Test public void thePinnedAppsStandOnTheTopRowAsOneLine() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ControlBarView bar = laidOut(activity);
        showTop(bar, Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, DockLayout.UNITS)));
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 30; i++) apps.add(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App " + i, "pkg" + i));
        bar.setPinnedApps(apps);
        assertTrue(bar.mDeck.oneLine);
        assertEquals("one page however many pins", 1, bar.mDeck.pages);
        assertTrue("some pins fit", bar.mDeck.perPage > 0 && bar.mDeck.perPage < 30);
        float density = activity.getResources().getDisplayMetrics().density;
        assertTrue("the icons stand in the middle of the line, no dots band under them",
            Math.abs(bar.mDeck.iconCentreY - (bar.mDeck.deckTop + bar.mDeck.deckBottom) / 2f) < density);
        assertEquals("the top row renders art for the pins its line shows", bar.mDeck.perPage, bar.mArtFeed.appCount());
        assertEquals("App 0", bar.labelOf(ControlBarView.APP_BASE).toString());
        assertTrue(bar.clickVirtualView(ControlBarView.APP_BASE));
        assertEquals(Collections.singletonList("app 0"), heard);
    }

    /** A top row of status items keeps no pin art: the pins' icons render only where they stand. */
    @Test public void aTopRowWithoutPinsRendersNoPinArt() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ControlBarView bar = laidOut(activity);
        showTop(bar, Collections.singletonList(DockItem.block(DockBlock.CPU, DockLayout.UNITS - C, C)));
        bar.setPinnedApps(Collections.singletonList(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App", "pkg")));
        assertEquals(0, bar.mArtFeed.appCount());
        showTop(bar, Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, DockLayout.UNITS)));
        assertEquals("the pins come on top: their art is rendered", 1, bar.mArtFeed.appCount());
    }

    /** A key on the top row is a key as in the Dock: a tap sends it, and the touch says it began on top. */
    @Test public void aKeyOnTheTopRowIsTappedAsInTheDock() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ControlBarView bar = laidOut(activity);
        showTop(bar, Arrays.asList(
            DockItem.button(DockButton.of(DockAct.key("esc")), 0, C),
            DockItem.block(DockBlock.CPU, DockLayout.UNITS - C, C)));
        bar.setKeyTarget(true);
        int units = DockLayout.UNITS;
        float pad = TopStatusBar.endPadPx(activity.getResources().getDisplayMetrics().density);
        DockGrid.Span span = new DockGrid(pad, BAR_W - pad, dpOf(activity, DockButtonRows.CELL_GAP_DP), units)
            .span(DockItem.block(DockBlock.CPU, 0, C));
        float x = (span.from + span.to) / 2f;
        float y = bar.getHeight() / 2f;
        long t = android.os.SystemClock.uptimeMillis();
        bar.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        bar.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, x, y, 0));
        ShadowLooper.idleMainLooper();
        assertTrue("the touch began on top: " + heard, heard.contains("touched true"));
        boolean sent = false;
        for (String h : heard) sent |= h.startsWith("act ") && h.contains("esc");
        assertTrue("esc was sent: " + heard, sent);
    }

    /**
     * A Workspace's top row stands centred in the capsule and inside it, as Home's does: the top
     * spot has no Dock room to stand in (review of 12-10).
     */
    @Test public void aWorkspacesTopRowStandsCentredInTheCapsule() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        // A Workspace's reading on top.
        ControlBarView workspace = laidOut(activity);
        DockItem cpu = DockItem.block(DockBlock.CPU, 0, C);
        DockLayout layout = DockLayout.of(Arrays.asList(DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(cpu))));
        workspace.setRows(ControlBarRows.of(ControlBarFront.workspace(1, null,
            Collections.<ControlBarFront.Pane>emptyList(), -1L)));
        workspace.setButtonRows(DockButtonRows.of(StatusItems.topAsDock(layout, false), ControlBarPlacement.Place.WORKSPACE));
        float pad = TopStatusBar.endPadPx(activity.getResources().getDisplayMetrics().density);
        DockGrid.Span span = new DockGrid(pad, BAR_W - pad, dpOf(activity, DockButtonRows.CELL_GAP_DP),
            DockLayout.UNITS).span(cpu);
        float x = (span.from + span.to) / 2f;
        long t = android.os.SystemClock.uptimeMillis();
        workspace.onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, workspace.getHeight() / 2f, 0));
        android.graphics.Rect cell = workspace.readingCell();
        assertTrue("inside the capsule: " + cell, cell.top >= 0 && cell.bottom <= workspace.getHeight());
        assertEquals("centred: " + cell, workspace.getHeight() / 2f, cell.exactCenterY(), 1.5f);
        workspace.onTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_CANCEL, x, 0, 0));
    }

}
