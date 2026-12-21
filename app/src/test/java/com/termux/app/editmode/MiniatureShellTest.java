package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.place.BottomInsetFrameLayout;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The miniature on a live shell: open draws the shell scaled, every way out puts it back at full
 * size, and a press on the miniature reaches the thing standing under it on the desktop.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
public class MiniatureShellTest {

    private EditModeController controller;
    private BottomInsetFrameLayout shell;
    private FrameLayout layer;
    private boolean palette;
    private boolean keyboard;
    @Nullable private View keyboardBar;
    private boolean held;
    private boolean clockHere = true;
    private int keyboardLowered;
    /** Home's page as the host reports it, desktop px; null while Home is not in front. */
    @Nullable private EditOutlines.Box homeBox;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        FrameLayout root = new FrameLayout(activity);
        shell = new BottomInsetFrameLayout(activity);
        root.addView(shell, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        layer = new FrameLayout(activity);
        root.addView(layer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        activity.setContentView(root);
        TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore());
        controller = new EditModeController(new Host() {
            @NonNull @Override public Context context() { return activity; }
            @Nullable @Override public ViewGroup editorLayer() { return layer; }
            @NonNull @Override public TrmxLookStore looks() { return looks; }
            @Nullable @Override public View keyboardView() { return keyboardBar; }
            @Override public boolean isKeyboardShown() { return keyboard; }
            @Override public boolean showKeyboard() {
                keyboard = true;
                return true;
            }
            // The editor's claim ends; a keyboard the user had stays (as on the device).
            @Override public void hideKeyboard() {
                keyboardLowered++;
                keyboard = false;
            }
            @Override public void previewKeyboard(boolean shown) { keyboard = shown; }
            @Override public void holdDesktop(boolean hold) { held = hold; }
            @Nullable @Override public EditSession.Launcher launcher() { return null; }
            @NonNull @Override public List<com.termux.app.launcher.data.IconPackChoices.Entry> iconPacks() {
                return Collections.emptyList();
            }
            @Override public void warmIconPack(@NonNull String pack) { }
            @Nullable @Override public EditSession.Wallpaper wallpaper() { return null; }
            @Nullable @Override public EditSession.Home home() { return null; }
            @Override public void onWallpaperTap(@Nullable Runnable tap) { }
            @Nullable @Override public LegibilityMeter.Reading legibility() { return null; }
            @Override public void onLeft() { }
            @Nullable @Override public BottomInsetFrameLayout shell() { return shell; }
            @Override public boolean paletteShown() { return palette; }
            @Override public void showPalette(boolean show) { palette = show; }
            @NonNull @Override public List<EditOutlines.Pane> panesOnScreen() { return Collections.emptyList(); }
            @Nullable @Override public EditOutlines.Box homeOnScreen() { return homeBox; }
            @Override public void onPanesAtRest(@Nullable Runnable atRest) { }
        });
        // A widget on the desktop, in desktop coordinates (where it stands at full size).
        Thing clock = new Thing("widget:7", ThingIds.WIDGET, ThingIds.HOME, "Clock",
            () -> new Thing.Box(100, 300, 300, 500));
        controller.registerProvider(new ThingProvider() {
            @Nullable @Override public Thing hitTest(float x, float y) {
                Thing.Box box = clock.onScreen();
                return box != null && box.contains(x, y) ? clock : null;
            }
            @Override public void things(@NonNull List<Thing> out) { if (clockHere) out.add(clock); }
        });
    }

    private interface Host extends EditModeController.MiniatureHost, EditModeController.OutlineHost { }

    private void openAndLayOut() {
        controller.open(null);
        ShadowLooper.idleMainLooper();
    }

    @Test public void openDrawsTheShellAsAMiniatureAndLeaveRestoresIt() {
        openAndLayOut();
        assertTrue("the shell is drawn scaled", shell.hasContentTransform());
        MiniatureGeometry.Pose pose = controller.pose();
        assertNotNull(pose);
        assertTrue(pose.scale < 1f);
        controller.leave();
        assertFalse("leave puts the shell back at full size", shell.hasContentTransform());
    }

    @Test public void leaveForRebuildAndADetachRestoreTheShellToo() {
        openAndLayOut();
        controller.leaveForRebuild();
        assertFalse(shell.hasContentTransform());
        openAndLayOut();
        assertTrue(shell.hasContentTransform());
        // The overlay taken out of the pane by anyone: the shell comes back all the same.
        layer.removeAllViews();
        assertFalse(shell.hasContentTransform());
        controller.leave();
        ShadowLooper.idleMainLooper();
        assertFalse("nothing on the way out stands the miniature up again", shell.hasContentTransform());
    }

    @Test public void sheetHeightChangeKeepsDrawAndHitGeometryAligned() {
        openAndLayOut();
        MiniatureGeometry.Pose rest = controller.pose();
        View handle = controller.handle();
        EditThingStrip strip = controller.thingStrip();
        assertNotNull(rest);
        assertNotNull(handle);
        assertNotNull(strip);
        handle.performClick();
        // The layout the new height asks for runs; the glide is under way.
        ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS);
        MiniatureGeometry.Pose raised = controller.pose();
        assertNotNull(raised);
        assertTrue(raised.sheetTop < rest.sheetTop);
        int gap = Math.round(MiniatureGeometry.GAP_DP
            * strip.getResources().getDisplayMetrics().density);
        RectF drawn = controller.drawnMiniature();
        assertDrawnWhereHit(strip, drawn.bottom + gap, "the strip mid-glide");
        assertDrawnWhereHit(handle, drawn.bottom + gap + strip.getHeight(), "the handle mid-glide");
        int[] at = new int[2];
        shell.getLocationOnScreen(at);
        assertEquals("the picture's bottom is the hit area's", drawn.bottom,
            controller.mapper().toScreenY(at[1] + shell.getHeight()), 1.5f);
        // At rest: every view at its pose with no shift, and the glide kept to its end.
        ShadowLooper.idleMainLooper(Miniature.MOVE_MS + 100, TimeUnit.MILLISECONDS);
        assertEquals(raised.stripTop, strip.getTop());
        assertEquals(0f, strip.getTranslationY(), 0f);
        assertEquals(raised.handleTop, handle.getTop());
        assertEquals(0f, handle.getTranslationY(), 0f);
        assertEquals(raised.bottom, controller.drawnMiniature().bottom, 0.5f);
        // A press where the strip is drawn reaches its chip.
        LinearLayout row = (LinearLayout) strip.getChildAt(0);
        View global = row.getChildAt(0);
        float x = global.getLeft() + global.getWidth() / 2f;
        float y = global.getHeight() / 2f;
        long t = SystemClock.uptimeMillis();
        strip.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        strip.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0));
        ShadowLooper.idleMainLooper();
        assertEquals(ThingIds.GLOBAL, controller.selectedThing());
        // And down again.
        handle.performClick();
        ShadowLooper.idleMainLooper(Miniature.MOVE_MS + 100, TimeUnit.MILLISECONDS);
        assertEquals(rest.stripTop, strip.getTop());
        assertEquals(0f, strip.getTranslationY(), 0f);
        controller.leave();
    }

    private static void assertDrawnWhereHit(@NonNull View view, float drawnTop, @NonNull String what) {
        // Drawn and hit are the same box: the layout's top shifted by the view's own translation.
        assertEquals(what, drawnTop, view.getTop() + view.getTranslationY(), 1.5f);
    }

    @Test public void promotedLinuxWindowsStayInTheirViewsUntilExit() {
        openAndLayOut();
        assertTrue("the host keeps every window drawable by the transform", held);
        controller.leave();
        assertFalse("and lets go on leaving", held);
        openAndLayOut();
        assertTrue(held);
        layer.removeAllViews();
        assertFalse("a detach lets go too", held);
        controller.leave();
        assertFalse(held);
    }

    @Test public void accessiblePreviewNodesFollowThePicture() {
        int before = shell.getImportantForAccessibility();
        openAndLayOut();
        assertEquals("the scaled desktop's own views are hidden from TalkBack",
            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, shell.getImportantForAccessibility());
        MiniatureTargetsView targets = controller.targetsView();
        assertNotNull(targets);
        MiniatureGeometry.Pose pose = controller.pose();
        assertNotNull(pose);
        int index = -1;
        List<MiniatureTargetsView.Target> list = targets.targets();
        for (int i = 0; i < list.size(); i++) if ("widget:7".equals(list.get(i).id)) index = i;
        assertTrue("the widget is a node", index >= 0);
        RectF box = list.get(index).box;
        int[] at = new int[2];
        targets.getLocationOnScreen(at);
        MiniatureMapper map = controller.mapper();
        assertEquals(map.toScreenX(100) - at[0], box.left, 1f);
        assertEquals(map.toScreenY(300) - at[1], box.top, 1f);
        assertEquals(map.toScreenX(300) - at[0], box.right, 1f);
        assertTrue("its click selects it", targets.clickTarget(index));
        assertEquals("widget:7", controller.selectedThing());
        controller.leave();
        assertEquals("restored on leaving", before, shell.getImportantForAccessibility());
    }

    /** From Home, a door that names nothing opens Global, the look of everything (2026-12-11). */
    @Test public void openingWithNothingAskedFromHomeShowsGlobal() {
        openAndLayOut();
        assertEquals(ThingIds.GLOBAL, controller.selectedThing());
        EditThingStrip strip = controller.thingStrip();
        assertNotNull(strip);
        assertEquals(ThingIds.GLOBAL, strip.lit());
        controller.leave();
    }

    @Test public void emptyAreasSelectTheirOwnSurface() {
        openAndLayOut();
        controller.tapEmpty(false);
        assertEquals(ThingIds.WALLPAPER, controller.selectedThing());
        controller.tapEmpty(true);
        assertEquals(ThingIds.HOME, controller.selectedThing());
        controller.select(ThingIds.GLOBAL);
        controller.tapEmpty(false);
        assertEquals("one tap, whatever was selected", ThingIds.WALLPAPER, controller.selectedThing());
        controller.leave();
    }

    @Test public void previewCanHideAndRestoreUserOwnedKeyboard() {
        keyboard = true;
        openAndLayOut();
        View button = controller.previewKeyboardButton();
        assertNotNull(button);
        assertTrue("lit: the keyboard shows", button.isSelected());
        button.performClick();
        assertFalse("the preview puts the user's keyboard down", keyboard);
        ShadowLooper.idleMainLooper();
        assertFalse(button.isSelected());
        button.performClick();
        assertTrue("and brings it back", keyboard);
        button.performClick();
        assertFalse(keyboard);
        controller.leave();
        assertTrue("leaving gives the user's keyboard back", keyboard);
    }

    @Test public void heightOnlyResizeAtScaleFloorUpdatesBounds() {
        View child = new View(shell.getContext());
        child.setClickable(true);
        shell.addView(child, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        setShellHeight(1400);
        openAndLayOut();
        MiniatureGeometry.Pose before = controller.pose();
        assertNotNull(before);
        assumeTrue("the floor holds at this height", before.scale == MiniatureGeometry.MIN_SCALE);
        setShellHeight(1450);
        ShadowLooper.idleMainLooper();
        MiniatureGeometry.Pose after = controller.pose();
        assertNotNull(after);
        assumeTrue(after.scale == before.scale && after.translationY == before.translationY);
        // Just inside the taller shell's drawn bottom, past the old one: the shell takes the press.
        float y = before.translationY + 1440 * MiniatureGeometry.MIN_SCALE;
        float x = shell.getWidth() / 2f;
        long t = SystemClock.uptimeMillis();
        assertTrue("the clip and touch bounds follow the resized shell",
            shell.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)));
        shell.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_CANCEL, x, y, 0));
        controller.leave();
    }

    private void setShellHeight(int height) {
        ViewGroup.LayoutParams params = shell.getLayoutParams();
        params.height = height;
        shell.setLayoutParams(params);
        ShadowLooper.idleMainLooper();
    }

    @Test public void aPressOnTheMiniatureSelectsTheThingUnderItOnTheDesktop() {
        openAndLayOut();
        MiniatureGeometry.Pose pose = controller.pose();
        assertNotNull(pose);
        View touch = controller.touchView();
        assertNotNull(touch);
        int[] at = new int[2];
        shell.getLocationOnScreen(at);
        // The widget's centre (200, 400 desktop) as the miniature draws it.
        float x = at[0] + pose.pivotX + (200 - at[0] - pose.pivotX) * pose.scale + pose.translationX;
        float y = at[1] + pose.pivotY + (400 - at[1] - pose.pivotY) * pose.scale + pose.translationY;
        long t = SystemClock.uptimeMillis();
        touch.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        touch.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0));
        assertEquals("widget:7", controller.selectedThing());
        // A press below the miniature (on the sheet's ground) is no thing's, wherever the desktop
        // would have something at full size.
        controller.closeCard();
        float below = at[1] + pose.bottom + 4f;
        assertFalse(controller.touchTarget().hit(at[0] + 200f, below) != null);
    }

    @Test public void aTapOnTheMiniatureSelectsItsSurfaceAndNeverReachesTheDesktop() {
        boolean[] opened = {false};
        int[] moves = {0};
        // An app icon at full size under the whole desktop.
        View app = new View(shell.getContext());
        app.setOnClickListener(v -> opened[0] = true);
        app.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) moves[0]++;
            return false;
        });
        shell.addView(app, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        openAndLayOut();
        MiniatureGeometry.Pose pose = controller.pose();
        assertNotNull(pose);
        ViewGroup root = (ViewGroup) shell.getParent();
        int[] at = new int[2];
        shell.getLocationOnScreen(at);
        // Desktop (200, 700), where no thing stands, as the miniature draws it.
        float x = at[0] + pose.pivotX + (200 - at[0] - pose.pivotX) * pose.scale + pose.translationX;
        float y = at[1] + pose.pivotY + (700 - at[1] - pose.pivotY) * pose.scale + pose.translationY;
        long t = SystemClock.uptimeMillis();
        root.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        root.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0));
        ShadowLooper.idleMainLooper();
        assertFalse("the app under the finger is not opened", opened[0]);
        assertEquals("the surface under it is selected instead", ThingIds.WALLPAPER, controller.selectedThing());
        // With Home in front down to desktop y 800, the same point is Home's.
        homeBox = new EditOutlines.Box(at[0], at[1], at[0] + shell.getWidth(), at[1] + 800);
        t = SystemClock.uptimeMillis();
        root.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        root.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0));
        ShadowLooper.idleMainLooper();
        assertFalse(opened[0]);
        assertEquals("a tap on Home's page selects Home", ThingIds.HOME, controller.selectedThing());
        // A swipe still reaches the desktop, whose pages turn under it.
        t = SystemClock.uptimeMillis();
        root.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        root.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x + 80f, y, 0));
        root.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x + 80f, y, 0));
        ShadowLooper.idleMainLooper();
        assertTrue("the swipe reached the desktop", moves[0] > 0);
        controller.leave();
    }

    @Test public void aSlimKeyboardTargetReachesPastTheMiniaturesEdge() {
        openAndLayOut();
        MiniatureGeometry.Pose pose = controller.pose();
        assertNotNull(pose);
        int[] at = new int[2];
        shell.getLocationOnScreen(at);
        // A slim target at the desktop's top, so its grown box reaches above the miniature's top edge
        // (below it stands the strip, which keeps its own touches).
        float edge = at[1] + pose.top;
        keyboardBar = new View(shell.getContext());
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(400, 20);
        params.leftMargin = 0;
        params.topMargin = 0;
        shell.addView(keyboardBar, params);
        keyboardBar.layout(0, 0, 400, 20);
        keyboard = true;
        controller.select(ThingIds.GLOBAL);
        ShadowLooper.idleMainLooper();
        float x = at[0] + pose.left + 20f;
        float just = edge - 6f;
        assertNotNull("inside the edge it is the keyboard's", controller.touchTarget().hit(x, edge + 8f));
        int[] bar = new int[2];
        keyboardBar.getLocationOnScreen(bar);
        assertNotNull("the keyboard's target is not cut at the edge: shell " + shell.getWidth() + "x"
            + shell.getHeight() + " bar at " + bar[0] + "," + bar[1] + " shown " + keyboardBar.isShown()
            + " pose " + pose.left + "," + pose.top + "," + pose.right + "," + pose.bottom + " scale "
            + pose.scale + " at " + at[1] + " probe " + x + "," + just,
            controller.touchTarget().hit(x, just));
        assertEquals(ThingIds.KEYBOARD, controller.touchTarget().hit(x, just).thing.id);
    }

    @Test public void theHandleRaisesTheSheetAndShrinksTheMiniature() {
        openAndLayOut();
        MiniatureGeometry.Pose rest = controller.pose();
        View handle = controller.handle();
        assertNotNull(rest);
        assertNotNull(handle);
        handle.performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(controller.sheetRaised());
        MiniatureGeometry.Pose raised = controller.pose();
        assertNotNull(raised);
        assertTrue(raised.scale <= rest.scale);
        assertTrue(raised.sheetTop < rest.sheetTop);
        // The carry keeps the height over a rebuild.
        String carried = controller.carry();
        assertNotNull(carried);
        controller.leaveForRebuild();
        controller.reopen(carried);
        ShadowLooper.idleMainLooper();
        assertTrue(controller.sheetRaised());
        controller.leave();
    }

    @Test public void theStripSelectsAThingAndLightsItsChip() {
        openAndLayOut();
        EditThingStrip strip = controller.thingStrip();
        assertNotNull(strip);
        LinearLayout row = (LinearLayout) strip.getChildAt(0);
        assertEquals(EditThingStrip.THINGS.length, row.getChildCount());
        // Global is the first chip.
        row.getChildAt(0).performClick();
        assertEquals(ThingIds.GLOBAL, controller.selectedThing());
        assertEquals(ThingIds.GLOBAL, strip.lit());
        controller.leave();
    }

    @Test public void theStripEntriesHaveTheirOwnIdsInOrder() {
        openAndLayOut();
        LinearLayout row = (LinearLayout) controller.thingStrip().getChildAt(0);
        int[] ids = {com.termux.R.id.edit_strip_global, com.termux.R.id.edit_strip_wallpaper,
            com.termux.R.id.edit_strip_home, com.termux.R.id.edit_strip_workspace,
            com.termux.R.id.edit_strip_dock, com.termux.R.id.edit_strip_keyboard};
        assertEquals(ids.length, row.getChildCount());
        for (int i = 0; i < ids.length; i++) assertEquals("entry " + i, ids[i], row.getChildAt(i).getId());
        controller.leave();
    }

    @Test public void stripRevealsTheWholeBoldSelection() {
        openAndLayOut();
        EditThingStrip strip = controller.thingStrip();
        LinearLayout row = (LinearLayout) strip.getChildAt(0);
        assertTrue("the strip scrolls here", row.getWidth() > strip.getWidth());
        for (String thing : new String[] {ThingIds.KEYBOARD, ThingIds.WORKSPACE, ThingIds.GLOBAL}) {
            strip.setLit(thing);
            ShadowLooper.idleMainLooper();
            View chip = row.getChildAt(java.util.Arrays.asList(EditThingStrip.THINGS).indexOf(thing));
            assertTrue(thing + ": its whole entry stands in sight", chip.getLeft() >= strip.getScrollX()
                && chip.getRight() <= strip.getScrollX() + strip.getWidth());
        }
        controller.leave();
    }

    /**
     * The Layout tab has its own head over the board (the Home | Terminal switch, no keyboard
     * preview): the preview column goes; on the Appearance tab the column returns.
     */
    @Test public void theLayoutTabTradesThePreviewColumnForItsHead() {
        openAndLayOut();
        assertNotNull(controller.previewKeyboardButton());
        controller.leave();
        arrange();
        assertFalse("no preview column on the Layout tab", controller.previewColumn().isShown());
        View head = controller.layoutHead();
        assertNotNull(head);
        assertTrue("the head shows", head.isShown());
        assertTrue("the strip of cards stays", controller.thingStrip().isShown());
        controller.setDockTab(0);
        ShadowLooper.idleMainLooper();
        assertFalse("Appearance leaves the board", controller.isArranging());
        assertTrue("back on the stage the column returns", controller.previewColumn().isShown());
        assertFalse(head.isShown());
        assertEquals("the Dock card stays", ThingIds.DOCK, controller.selectedThing());
    }

    // ---- round 3: the selection is never empty, Back's order, the previews, the rings

    @Test public void backFromACardLeavesEditModeNeverABlankSheet() {
        openAndLayOut();
        controller.select(ThingIds.GLOBAL);
        assertEquals(ThingIds.GLOBAL, controller.selectedThing());
        assertNotNull("a card stands in the sheet", controller.openCard());
        assertTrue(controller.onBack());
        assertFalse("Back from a card leaves; it never closes the card", controller.isOpen());
    }

    @Test public void clearingTheSelectionFallsBackToThePlacesCard() {
        openAndLayOut();
        controller.select("widget:7");
        controller.selectThings(Collections.emptyList());
        assertEquals("something is always selected", ThingIds.HOME, controller.selectedThing());
        assertEquals(ThingIds.HOME, controller.thingStrip().lit());
        assertFalse("the list is the only layer closeCard puts down", controller.closeCard());
        assertEquals(ThingIds.HOME, controller.selectedThing());
        controller.leave();
    }

    @Test public void aSelectedThingThatGoesLeavesThePlacesCardNotABlankSheet() {
        openAndLayOut();
        controller.select("widget:7");
        assertEquals("widget:7", controller.selectedThing());
        clockHere = false;
        controller.refreshNow();
        assertEquals(ThingIds.HOME, controller.selectedThing());
        assertEquals("its chip is lit", ThingIds.HOME, controller.thingStrip().lit());
        controller.leave();
    }

    @Test public void backPutsAPreviewedPaletteFullyDownAndUnlightsItsButton() {
        openAndLayOut();
        controller.select(ThingIds.GLOBAL);
        View button = controller.previewPaletteButton();
        assertNotNull(button);
        button.performClick();
        assertTrue(palette);
        assertTrue("lit while it shows", button.isSelected());
        assertTrue(controller.onBack());
        assertFalse("fully down", palette);
        assertFalse("its button is unlit", button.isSelected());
        assertTrue("Back took the palette, not edit mode", controller.isOpen());
        assertEquals(ThingIds.GLOBAL, controller.selectedThing());
        controller.leave();
    }

    @Test public void backLowersAPreviewKeyboardBeforeLeaving() {
        openAndLayOut();
        controller.select(ThingIds.GLOBAL);
        View button = controller.previewKeyboardButton();
        assertNotNull(button);
        assertFalse(keyboard);
        button.performClick();
        assertTrue(keyboard);
        assertTrue(controller.onBack());
        assertFalse(keyboard);
        assertTrue(controller.isOpen());
        assertTrue(controller.onBack());
        assertFalse(controller.isOpen());
    }

    @Test public void selectingAThingNeverChangesWhatThePreviewButtonsShow() {
        openAndLayOut();
        controller.select(ThingIds.KEYBOARD);
        assertTrue("the Keyboard card raises the keyboard", keyboard);
        int lowered = keyboardLowered;
        controller.select(ThingIds.GLOBAL);
        assertTrue("Global stays on whatever is shown", keyboard);
        assertEquals(lowered, keyboardLowered);
        assertTrue("its button stays lit", controller.previewKeyboardButton().isSelected());
        controller.leave();
        assertFalse("leaving lowers what the card raised", keyboard);
    }

    @Test public void aPalettePreviewHidesTheRingAndTakesNoPresses() {
        openAndLayOut();
        controller.select("widget:7");
        EditOutlinesView ring = controller.ringView();
        assertNotNull(ring);
        assertEquals(View.VISIBLE, ring.getVisibility());
        MiniatureGeometry.Pose pose = controller.pose();
        int[] at = new int[2];
        shell.getLocationOnScreen(at);
        float x = at[0] + pose.pivotX + (200 - at[0] - pose.pivotX) * pose.scale + pose.translationX;
        float y = at[1] + pose.pivotY + (400 - at[1] - pose.pivotY) * pose.scale + pose.translationY;
        assertNotNull(controller.touchTarget().hit(x, y));
        controller.previewPaletteButton().performClick();
        assertEquals("no ring over the palette", View.INVISIBLE, ring.getVisibility());
        assertEquals("a press goes nowhere", null, controller.touchTarget().hit(x, y));
        controller.onBack();
        assertEquals("the ring returns with the desktop", View.VISIBLE, ring.getVisibility());
        assertNotNull(controller.touchTarget().hit(x, y));
        controller.leave();
    }

    @Test public void everyRingStandsInsideTheMiniatureAndHomesIsThePageArea() {
        openAndLayOut();
        controller.select(ThingIds.WALLPAPER);
        EditOutlinesView ring = controller.ringView();
        assertNotNull(ring);
        RectF drawn = controller.drawnMiniature();
        for (EditOutlines.Outline outline : ring.outlines()) {
            assertTrue(outline.box.left > drawn.left && outline.box.top > drawn.top
                && outline.box.right < drawn.right && outline.box.bottom < drawn.bottom);
        }
        assertFalse(ring.outlines().isEmpty());
        controller.leave();
    }

    // ---------------------------------------------------------------- Arrange's board

    /** A Dock of one row at the shell's bottom, as the board: its rect and its one key. */
    private final class FakeBoard implements ThingProvider, DockBoard {
        boolean arranging;
        boolean typing;
        final Thing dock = new Thing(ThingIds.DOCK, ThingIds.DOCK, null, "Dock",
            () -> new Thing.Box(0, shellBottom() - 200, shell.getWidth(), shellBottom()));
        final Thing key = new Thing("dock:0.0.0", "dock-item", ThingIds.DOCK, "Esc",
            () -> new Thing.Box(40, shellBottom() - 150, 140, shellBottom() - 50));

        private int shellBottom() {
            int[] at = new int[2];
            shell.getLocationOnScreen(at);
            return at[1] + shell.getHeight();
        }

        @Nullable @Override public Thing hitTest(float x, float y) {
            Thing.Box box = key.onScreen();
            return box != null && box.contains(x, y) ? key : null;
        }
        @Override public void things(@NonNull List<Thing> out) {
            out.add(dock);
            out.add(key);
        }
        boolean form;
        @Nullable String sub;
        @Nullable @Override public String subPage() { return sub; }
        @Override public void closeSubPage() {
            sub = null;
            if (formChanged != null) formChanged.run();
        }
        @Nullable Runnable formChanged;
        @Override public boolean formOpen() { return form; }
        int itemForms;
        @Override public boolean openItemForm() { itemForms++; return true; }
        @Override public boolean dockBack() {
            if (!form) return false;
            form = false;
            if (formChanged != null) formChanged.run();
            return true;
        }
        @Override public void setFormListener(@Nullable Runnable changed) { formChanged = changed; }
        @Nullable @Override public com.termux.app.things.ThingCard formCard() {
            return (context, thing) -> {
                android.widget.TextView words = new android.widget.TextView(context);
                words.setText("FORM");
                return words;
            };
        }
        @Override public boolean dockRect(@NonNull int[] out) {
            Thing.Box box = dock.onScreen();
            if (box == null) return false;
            out[0] = Math.round(box.left);
            out[1] = Math.round(box.top);
            out[2] = Math.round(box.right);
            out[3] = Math.round(box.bottom);
            return true;
        }
        @Override public void arrange(boolean on, @Nullable DockBoard.Bin bin) { arranging = on; }
        @Override public void drawBoard(float scale, float pivotX, float pivotY, float tx, float ty) { }
        @Override public boolean typingShown() { return typing; }
        @Override public void showTyping(boolean shown) { typing = shown; }
        int resets;
        @Override public void askReset() { resets++; }
        int helps;
        @Override public void toggleHelp() { helps++; }
        int link = DockBoard.LINK_NONE;
        @Override public int linkState() { return link; }
        @Override public int freeRoom() { return 7 * (com.termux.app.controlbar.dock.DockLayout.UNITS / 10); }
        @Override public int totalRoom() { return 30 * (com.termux.app.controlbar.dock.DockLayout.UNITS / 10); }
    }

    @NonNull
    private FakeBoard arrange() {
        return arrange(new FakeBoard());
    }

    private FakeBoard arrange(FakeBoard board) {
        controller.registerProvider(board);
        openAndLayOut();
        controller.openDockLayout();
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
        assertTrue(board.arranging);
        MiniatureGeometry.Pose pose = controller.pose();
        assertNotNull(pose);
        assertTrue("the board pose stands", pose.board());
        assertTrue(shell.hasContentTransform());
        return board;
    }

    @Test public void everyLeavePathRestoresTheShellFromTheBoardPose() {
        FakeBoard board = arrange();
        controller.leave();
        assertFalse("Done puts the shell back at full size", shell.hasContentTransform());
        assertFalse(board.arranging);
        assertFalse(controller.isArranging());

        controller.openDockLayout();
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
        controller.leaveForRebuild();
        assertFalse("a rebuild puts the shell back", shell.hasContentTransform());
        assertFalse(board.arranging);

        controller.openDockLayout();
        ShadowLooper.idleMainLooper();
        layer.removeAllViews();
        assertFalse("a detach puts the shell back", shell.hasContentTransform());
        controller.leave();
    }

    /**
     * The Layout table's search typed into: the sheet takes the room under the edit bar and the
     * search stands whole above the keyboard (pong 2026-12-12: the sheet kept its tabs and Status
     * look and left the search out of sight).
     */
    @Test public void theLayoutTablesSearchStandsAboveTheKeyboard() {
        arrange();
        android.widget.ScrollView scroll = controller.shelfScroll();
        assertNotNull(scroll);
        ViewGroup table = (ViewGroup) scroll.getChildAt(0);
        // A row over the table, as the tabs stand over it on a phone.
        ViewGroup column = (ViewGroup) scroll.getParent();
        float density = scroll.getResources().getDisplayMetrics().density;
        column.addView(new View(scroll.getContext()), column.indexOfChild(scroll),
            new android.widget.LinearLayout.LayoutParams(-1, Math.round(100 * density)));
        android.widget.EditText search = new android.widget.EditText(scroll.getContext());
        table.addView(search, 0, new android.widget.LinearLayout.LayoutParams(-1, 60));
        for (int i = 0; i < 30; i++) {
            table.addView(new View(scroll.getContext()), new android.widget.LinearLayout.LayoutParams(-1, 80));
        }
        ShadowLooper.idleMainLooper();
        assertTrue(search.requestFocus());
        int windowHeight = search.getRootView().getHeight();
        // The keyboard's top just under the sheet's: the least card is all the room there is.
        int ime = windowHeight - controller.pose().sheetTop - 20;
        controller.onImeMoved(ime);
        ShadowLooper.idleMainLooper();
        android.graphics.Rect seen = new android.graphics.Rect();
        assertTrue("the search shows", search.getGlobalVisibleRect(seen));
        assertEquals("the search shows whole", search.getHeight(), seen.height());
        assertTrue("above the keyboard's top: " + seen.bottom, seen.bottom <= windowHeight - ime);
        controller.leave();
    }

    /**
     * A field of the selected item's form in the strip over the table is no search: the sheet
     * stands only as tall as it needs, never up to the edit bar over the board (review 12-12).
     */
    @Test public void anItemFormsFieldOverTheTableDoesNotTakeTheWholeRoom() {
        arrange();
        android.widget.ScrollView shelf = controller.shelfScroll();
        assertNotNull(shelf);
        ViewGroup column = (ViewGroup) shelf.getParent();
        android.widget.ScrollView strip = null;
        for (int i = 0; i < column.getChildCount(); i++) {
            if (column.getChildAt(i) instanceof android.widget.ScrollView && column.getChildAt(i) != shelf) {
                strip = (android.widget.ScrollView) column.getChildAt(i);
            }
        }
        assertNotNull(strip);
        strip.setVisibility(View.VISIBLE);
        ViewGroup holder = (ViewGroup) strip.getChildAt(0);
        android.widget.EditText label = new android.widget.EditText(strip.getContext());
        holder.addView(label, new android.widget.FrameLayout.LayoutParams(-1, 60));
        ShadowLooper.idleMainLooper();
        assertTrue(label.requestFocus());
        int ime = label.getRootView().getHeight() / 4;
        controller.onImeMoved(ime);
        ShadowLooper.idleMainLooper();
        int[] at = new int[2];
        column.getLocationInWindow(at);
        MiniatureGeometry.Pose pose = controller.pose();
        int whole = pose.cardTop(controller.room(), ime, Integer.MAX_VALUE);
        int[] overlay = new int[2];
        ((View) column.getParent()).getLocationInWindow(overlay);
        assertTrue("the sheet stands lower than the whole room's top: " + (at[1] - overlay[1]) + " vs " + whole,
            at[1] - overlay[1] > whole);
        controller.leave();
    }

    @Test public void theBarsHelpAsksTheBoard() {
        FakeBoard board = arrange();
        View help = controller.helpButton();
        assertNotNull(help);
        assertTrue("Help stands in the bar while the board stands", help.isShown());
        help.performClick();
        assertEquals(1, board.helps);
        controller.leave();
    }

    @Test public void backOnTheLayoutTabLetsGoOfAnItemAndThenLeaves() {
        FakeBoard board = arrange();
        assertEquals("the table: the Dock itself is selected", ThingIds.DOCK, controller.selectedThing());
        controller.select(board.key.id);
        ShadowLooper.idleMainLooper();
        assertEquals(board.key.id, controller.selectedThing());
        assertTrue(controller.onBack());
        assertEquals("Back lets go of the item", ThingIds.DOCK, controller.selectedThing());
        assertTrue("the Layout tab stays", controller.isArranging());
        assertTrue(controller.onBack());
        assertFalse("with nothing selected Back leaves edit mode", controller.isOpen());
        assertFalse(board.arranging);
    }

    /** Every door into Dock editing is the Dock card on its Layout tab; a Dock item picked in the miniature too. */
    @Test public void aDockItemPickedOnTheAppearanceTabOpensTheLayoutTab() {
        FakeBoard board = new FakeBoard();
        controller.registerProvider(board);
        openAndLayOut();
        controller.select(ThingIds.DOCK);
        assertFalse("the Dock card opens on Appearance", controller.isArranging());
        controller.select(board.key.id);
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
        assertEquals(1, controller.dockTab());
        controller.leave();
    }

    @Test public void aTapOnTheDockOpensItsLayoutTab() {
        FakeBoard board = new FakeBoard();
        controller.registerProvider(board);
        openAndLayOut();
        controller.select(ThingIds.DOCK);
        assertEquals("the card was left on Appearance", 0, controller.dockTab());
        controller.select(ThingIds.HOME);
        controller.tapDock();
        ShadowLooper.idleMainLooper();
        assertEquals(ThingIds.DOCK, controller.selectedThing());
        assertTrue("the board stands", controller.isArranging());
        assertEquals(1, controller.dockTab());
        controller.leave();
    }

    /** The press on the miniature's Dock goes through the touch layer, the route a finger takes (review P1). */
    @Test public void aPressOnTheMiniaturesDockOpensItsLayoutTab() {
        FakeBoard board = new FakeBoard();
        controller.registerProvider(board);
        openAndLayOut();
        assertFalse("the Dock is not selected yet", ThingIds.DOCK.equals(controller.selectedThing()));
        // A drag or a hold on the Dock, not yet selected, only selects it: its card stands on Appearance.
        controller.touchTarget().select(new com.termux.app.things.ThingRegistry.Hit(board, board.dock, null));
        ShadowLooper.idleMainLooper();
        assertEquals(ThingIds.DOCK, controller.selectedThing());
        assertEquals("a drag or a hold leaves the card on Appearance", 0, controller.dockTab());
        assertFalse(controller.isArranging());
        // The Dock selected already, on Appearance: a tap opens Layout all the same.
        controller.touchTarget().tap(new com.termux.app.things.ThingRegistry.Hit(board, board.dock, null));
        ShadowLooper.idleMainLooper();
        assertEquals(ThingIds.DOCK, controller.selectedThing());
        assertTrue("the board stands", controller.isArranging());
        assertEquals(1, controller.dockTab());
        controller.leave();
    }

    /** Whether a visible view in the layer says {@code words}. */
    private boolean says(@NonNull View view, @NonNull String words) {
        if (!view.isShown()) return false;
        if (view instanceof android.widget.TextView && words.contentEquals(((android.widget.TextView) view).getText())) {
            return true;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (says(group.getChildAt(i), words)) return true;
        }
        return false;
    }

    /** A sub-page stands in the same sheet under the editor's back arrow, which closes it; the hint gives way. */
    @Test public void aSubPageStandsUnderABackArrowThatClosesIt() {
        FakeBoard board = arrange();
        assertFalse(says(layer, "Swipe up"));
        board.sub = "Swipe up";
        board.formChanged.run();
        ShadowLooper.idleMainLooper();
        assertTrue("the sub-page's title", says(layer, "Swipe up"));
        assertTrue("still the Layout tab", controller.isArranging());
        View back = controller.subPageBack();
        assertNotNull(back);
        assertTrue("the back arrow of the sub-page", back.isShown());
        back.performClick();
        ShadowLooper.idleMainLooper();
        org.junit.Assert.assertNull(board.sub);
        assertFalse(says(layer, "Swipe up"));
        controller.leave();
    }

    @Test public void arrangeShowsCustomAddForm() {
        FakeBoard board = arrange();
        assertNotNull("edit mode listens for the form", board.formChanged);
        assertFalse(says(layer, "FORM"));
        board.form = true;
        board.formChanged.run();
        ShadowLooper.idleMainLooper();
        assertTrue("the form replaces the shelf", says(layer, "FORM"));
        assertTrue("still Arrange", controller.isArranging());
        board.form = false;
        board.formChanged.run();
        ShadowLooper.idleMainLooper();
        assertFalse("Back returns to the shelf", says(layer, "FORM"));
        assertTrue(controller.isArranging());
    }

    /** A free-cell tap selects a row: Macro or App then open the full form over the shelf, and Back restores the row. */
    @Test public void arrangeOpensTheFullFormFromASelectedItemAndBackRestoresIt() {
        FakeBoard board = arrange();
        controller.select(board.key.id);
        ShadowLooper.idleMainLooper();
        assertEquals(board.key.id, controller.selectedThing());
        assertFalse(says(layer, "FORM"));
        board.form = true;
        board.formChanged.run();
        ShadowLooper.idleMainLooper();
        assertTrue("the form replaces the strip and the shelf", says(layer, "FORM"));
        board.form = false;
        board.formChanged.run();
        ShadowLooper.idleMainLooper();
        assertFalse("Back takes the form away", says(layer, "FORM"));
        assertEquals("the selected item stays selected", board.key.id, controller.selectedThing());
        assertTrue(controller.isArranging());
    }

    /** The Dock itself, whose parent reads as the Dock in Arrange, leaves the board on Appearance; its rows and items never do. */
    @Test public void theDockStandsTheBoardOnlyOnItsLayoutTab() {
        Thing dockInArrange = new Thing(ThingIds.DOCK, ThingIds.DOCK, ThingIds.DOCK, "Dock", () -> null);
        Thing dockAtRest = new Thing(ThingIds.DOCK, ThingIds.DOCK, ThingIds.HOME, "Dock", () -> null);
        Thing item = new Thing("dock:0.0.0", "dock-item", ThingIds.DOCK, "Esc", () -> null);
        assertFalse(EditModeController.standsOnBoard(dockInArrange, 0));
        assertTrue(EditModeController.standsOnBoard(dockInArrange, 1));
        assertFalse(EditModeController.standsOnBoard(dockAtRest, 0));
        assertTrue(EditModeController.standsOnBoard(dockAtRest, 1));
        assertTrue(EditModeController.standsOnBoard(item, 0));
        assertFalse(EditModeController.standsOnBoard(null, 1));
    }

    /** A press on a Dock item selects it; a second press on it, through the touch target, opens its card. */
    @Test public void aSecondPressOnTheSelectedDockItemOpensItsCard() {
        FakeBoard board = arrange();
        com.termux.app.things.ThingRegistry.Hit hit = new com.termux.app.things.ThingRegistry.Hit(board, board.key, null);
        controller.touchTarget().select(hit);
        ShadowLooper.idleMainLooper();
        assertEquals(board.key.id, controller.selectedThing());
        assertEquals("the first press only selects", 0, board.itemForms);
        controller.touchTarget().select(hit);
        assertEquals("the second press opens the card", 1, board.itemForms);
    }

    /** The bar reads Home > Dock > Arrange whatever of the Dock is selected. */
    @Test public void theLayoutTabKeepsItsPathWhenSelectionChanges() {
        FakeBoard board = arrange();
        assertTrue("the Dock", says(layer, "Layout"));
        controller.select(board.key.id);
        ShadowLooper.idleMainLooper();
        assertTrue("an item selected", says(layer, "Layout"));
        controller.select(ThingIds.DOCK);
        ShadowLooper.idleMainLooper();
        assertTrue("the Dock again", says(layer, "Layout"));
    }

    @Test public void theBarsBackArrowTakesTheFormBeforeArrange() {
        FakeBoard board = arrange();
        board.form = true;
        board.formChanged.run();
        ShadowLooper.idleMainLooper();
        assertTrue(says(layer, "FORM"));
        WidgetEditBar bar = barIn(layer);
        assertNotNull(bar);
        bar.backButton().performClick();
        ShadowLooper.idleMainLooper();
        assertFalse("the form is away", says(layer, "FORM"));
        assertTrue("still Arrange: the shelf is back", controller.isArranging());
        assertTrue(board.arranging);
        bar.backButton().performClick();
        ShadowLooper.idleMainLooper();
        assertFalse("the next Back leaves Arrange", controller.isArranging());
    }

    @Nullable private static WidgetEditBar barIn(@NonNull View view) {
        if (view instanceof WidgetEditBar) return (WidgetEditBar) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            WidgetEditBar found = barIn(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    @Test public void pickingADockItemEntersArrangeAndAnotherThingLeavesIt() {
        FakeBoard board = new FakeBoard();
        controller.registerProvider(board);
        openAndLayOut();
        controller.select("dock:0.0.0");
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
        assertEquals("dock:0.0.0", controller.selectedThing());
        controller.select("widget:7");
        ShadowLooper.idleMainLooper();
        assertFalse(controller.isArranging());
        assertFalse(board.arranging);
    }

    @Test public void theBinTakesTheBarsPlaceWhileCarryingAndTheControlsReturn() {
        arrange();
        View bin = controller.binView();
        assertNotNull(bin);
        assertEquals(View.GONE == bin.getVisibility() || View.INVISIBLE == bin.getVisibility(), true);
        controller.bin().onCarry(true);
        assertEquals(View.VISIBLE, bin.getVisibility());
        assertNotNull("the bar's rect in the desktop's px", controller.bin().binRect());
        controller.bin().onCarry(false);
        assertTrue(bin.getVisibility() != View.VISIBLE);
    }

    /** The ghost is the carried item's own picture from the Dock, not its name; it lets go of it at the end. */
    @Test public void aCarriedGhostIsTheItemsOwnPicture() {
        arrange();
        android.graphics.Bitmap picture = android.graphics.Bitmap.createBitmap(120, 60, android.graphics.Bitmap.Config.ARGB_8888);
        controller.bin().onCarry(true);
        controller.bin().onGhostPicture(picture);
        controller.bin().onGhost(new RectF(100f, 80f, 220f, 140f), "Drawer", false);
        android.widget.TextView ghost = (android.widget.TextView) controller.ghostView();
        assertNotNull(ghost);
        assertEquals("no name over the picture", "", ghost.getText().toString());
        assertTrue(ghost.getBackground() instanceof android.graphics.drawable.BitmapDrawable);
        assertTrue("the item's own picture", ((android.graphics.drawable.BitmapDrawable) ghost.getBackground()).getBitmap() == picture);
        assertEquals("at the item's size", 120, ghost.getLayoutParams().width);
        controller.bin().onGhostPicture(null);
        assertTrue("let go before its owner recycles it",
            !(ghost.getBackground() instanceof android.graphics.drawable.BitmapDrawable));
        controller.bin().onCarry(false);
    }

    @Test public void aCarriedGhostIsDrawnAboveTheStageUpToTheBin() {
        arrange();
        org.junit.Assert.assertNull("no ghost before a carry", controller.ghostView());
        controller.bin().onCarry(true);
        controller.bin().onGhost(new RectF(100f, 80f, 220f, 140f), "Esc", false);
        View ghost = controller.ghostView();
        assertNotNull(ghost);
        assertEquals(View.VISIBLE, ghost.getVisibility());
        android.view.ViewGroup ground = (android.view.ViewGroup) controller.stageView().getParent();
        assertTrue("above the stage in Z", ground.indexOfChild(ghost) > ground.indexOfChild(controller.stageView()));
        controller.bin().onCarry(false);
        assertTrue("let go: it goes", ghost.getVisibility() != View.VISIBLE);
    }

    /** On a 411 dp phone with the link showing, every glyph of the board's head stands whole inside it. */
    @Test public void theHeadFitsWithTheLinkShowing() {
        FakeBoard linked = new FakeBoard();
        linked.link = DockBoard.LINK_ON;
        arrange(linked);
        ViewGroup head = (ViewGroup) controller.layoutHead();
        assertNotNull(head);
        layer.measure(View.MeasureSpec.makeMeasureSpec(layer.getWidth(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(layer.getHeight(), View.MeasureSpec.EXACTLY));
        layer.layout(layer.getLeft(), layer.getTop(), layer.getRight(), layer.getBottom());
        float density = layer.getResources().getDisplayMetrics().density;
        for (int i = 0; i < head.getChildCount(); i++) {
            View child = head.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            assertTrue("child " + i + " ends inside the head", child.getRight() <= head.getWidth() - head.getPaddingRight());
            if (child instanceof EditGlyphButton) {
                assertTrue("glyph " + i + " keeps its touch width: " + child.getWidth(),
                    child.getWidth() >= Math.round(40 * density));
            }
        }
        controller.leave();
    }

    /** A rotation or a theme change on the Layout tab: the board stands again on that tab, and Appearance still answers. */
    @Test public void theLayoutTabSurvivesARebuild() {
        arrange();
        String carried = controller.carry();
        assertNotNull(carried);
        controller.leaveForRebuild();
        controller.reopen(carried);
        ShadowLooper.idleMainLooper();
        assertTrue("the board stands again", controller.isArranging());
        assertEquals("on the Layout tab", 1, controller.dockTab());
        EditCardTabs tabs = controller.layoutTabs();
        assertNotNull(tabs);
        ((ViewGroup) tabs.row()).getChildAt(0).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse("the Appearance chip leaves the board", controller.isArranging());
        assertEquals(0, controller.dockTab());
        assertEquals(ThingIds.DOCK, controller.selectedThing());
        controller.leave();
    }
}
