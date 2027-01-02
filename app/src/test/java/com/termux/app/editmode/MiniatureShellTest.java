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
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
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
            @Nullable @Override public LegibilityMeter.Reading legibility() { return null; }
            @Override public void onLeft() { }
            @Nullable @Override public BottomInsetFrameLayout shell() { return shell; }
            @Override public boolean paletteShown() { return palette; }
            @Override public void showPalette(boolean show) { palette = show; }
            @NonNull @Override public List<EditOutlines.Pane> panesOnScreen() { return Collections.emptyList(); }
            @Nullable @Override public EditOutlines.Box homeOnScreen() { return homeBox; }
            @Override public void onPanesAtRest(@Nullable Runnable atRest) { }
            @Override public int frontPlace() { return front; }
            @Override public int lastWorkspace() { return 1; }
            @Override public int workspaceCount() { return workspaces + 1; }
            @Override public boolean workspaceHolds(int number, boolean terminal) { return number <= workspaces; }
            @Override public boolean goToPlace(int place) {
                front = place;
                return true;
            }
            @Override public int homePageCount() { return homePages; }
            @Override public int homePage() { return homePage; }
            @Override public boolean goToHomePage(int page) {
                homePage = page;
                return true;
            }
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

    private interface Host extends EditModeController.MiniatureHost, EditModeController.OutlineHost,
        EditModeController.PlaceHost { }

    /** The place in front (0 is Home), Home's page in front of how many, and the Workspaces there are. */
    private int front;
    private int homePage;
    private int homePages = 1;
    private int workspaces = 1;

    private void openAndLayOut() {
        controller.open(null);
        ShadowLooper.idleMainLooper();
    }

    /** Taps the button TalkBack names {@code label}, and says where that leaves the miniature. */
    @NonNull
    private String tapPlace(int label) {
        View button = described(layer, layer.getContext().getString(label));
        assertNotNull(layer.getContext().getString(label), button);
        button.performClick();
        ShadowLooper.idleMainLooper();
        return front == 0 ? "Home " + (homePage + 1) : "Workspace " + front;
    }

    @Nullable
    private static View described(@NonNull View view, @NonNull String label) {
        if (label.contentEquals(String.valueOf(view.getContentDescription()))) return view;
        if (!(view instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            View found = described(((ViewGroup) view).getChildAt(i), label);
            if (found != null) return found;
        }
        return null;
    }

    @Test public void theButtonOfThePlaceShowingGoesToTheNextOfItsKind() {
        homePages = 3;
        homePage = 1;
        workspaces = 2;
        openAndLayOut();

        assertEquals("Home 3", tapPlace(R.string.edit_mode_preview_next_home));
        assertEquals("round to the first", "Home 1", tapPlace(R.string.edit_mode_preview_next_home));
        assertEquals("Workspace 1", tapPlace(R.string.edit_mode_preview_workspace));
        assertEquals("Workspace 2", tapPlace(R.string.edit_mode_preview_next_workspace));
        assertEquals("Workspace 1", tapPlace(R.string.edit_mode_preview_next_workspace));
        // From another place the Home button only brings Home, on the page it had.
        assertEquals("Home 1", tapPlace(R.string.edit_mode_preview_home));
        tapPlace(R.string.edit_mode_preview_workspace);
        controller.leave();
        assertEquals("leaving goes back to Home, where edit mode opened", 0, front);
    }

    @Test public void aPlaceWithNoOtherHasNothingToStepTo() {
        openAndLayOut();
        assertEquals("Home 1", tapPlace(R.string.edit_mode_preview_home));
        assertEquals("Workspace 1", tapPlace(R.string.edit_mode_preview_workspace));
        assertEquals("Workspace 1", tapPlace(R.string.edit_mode_preview_workspace));
    }

    @Test public void leavingStaysOnTheWorkspaceSteppedTo() {
        workspaces = 3;
        front = 1;
        openAndLayOut();
        assertEquals("Workspace 2", tapPlace(R.string.edit_mode_preview_next_workspace));
        controller.leave();
        assertEquals(2, front);
    }

    @Test public void aTapWithThePaletteUpOnlyPutsItDown() {
        homePages = 2;
        openAndLayOut();
        palette = true;
        assertEquals("Home 1", tapPlace(R.string.edit_mode_preview_next_home));
        assertFalse(palette);
        assertEquals("Home 2", tapPlace(R.string.edit_mode_preview_next_home));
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
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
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
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(rest.stripTop, strip.getTop());
        assertEquals(0f, strip.getTranslationY(), 0f);
        controller.leave();
    }

    @Test public void aHeldDragStandsTheWholeScreenBetweenItsHeights() {
        openAndLayOut();
        MiniatureGeometry.Pose rest = controller.pose();
        View handle = controller.handle();
        EditThingStrip strip = controller.thingStrip();
        SheetTouchFrame frame = (SheetTouchFrame) handle.getParent();
        float slop = android.view.ViewConfiguration.get(frame.getContext()).getScaledTouchSlop();
        float x = handle.getLeft() + handle.getWidth() / 2f;
        float y = handle.getTop() + handle.getHeight() / 2f;
        long t = SystemClock.uptimeMillis();
        frame.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        frame.dispatchTouchEvent(MotionEvent.obtain(t, t + 200, MotionEvent.ACTION_MOVE, x, y - slop - 1f, 0));
        ShadowLooper.idleMainLooper();
        int travel = rest.sheetTop - controller.pose().sheetTop;
        assertTrue(travel > 4);
        float half = travel / 2f;
        frame.dispatchTouchEvent(MotionEvent.obtain(t, t + 400, MotionEvent.ACTION_MOVE, x, y - slop - half, 0));
        // The layout pass a drag asks for, and any other, leaves the screen under the finger.
        ShadowLooper.idleMainLooper();
        assertDrawnWhereHit(handle, rest.handleTop - half, "the handle under the finger");
        assertDrawnWhereHit(strip, rest.stripTop - half, "the strip with it");
        int gap = Math.round(MiniatureGeometry.GAP_DP * strip.getResources().getDisplayMetrics().density);
        assertEquals("the picture shrinks as far as the strip rose", rest.stripTop - half - gap,
            controller.drawnMiniature().bottom, 1.5f);
        frame.dispatchTouchEvent(MotionEvent.obtain(t, t + 900, MotionEvent.ACTION_CANCEL, x, y - slop - half, 0));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals("no shift is left at rest", 0f, handle.getTranslationY(), 0f);
        assertEquals(controller.pose().handleTop, handle.getTop());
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
        controller.tapSurface(ThingIds.WALLPAPER);
        assertEquals(ThingIds.WALLPAPER, controller.selectedThing());
        controller.tapSurface(ThingIds.HOME);
        assertEquals(ThingIds.HOME, controller.selectedThing());
        controller.select(ThingIds.GLOBAL);
        controller.tapSurface(ThingIds.WALLPAPER);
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

    @Test public void aTapOnTheMiniatureSelectsItsSurfaceAndNoTouchReachesTheDesktop() {
        boolean[] opened = {false};
        List<Integer> heard = new java.util.ArrayList<>();
        // An app icon at full size under the whole desktop.
        View app = new View(shell.getContext());
        app.setOnClickListener(v -> opened[0] = true);
        app.setOnTouchListener((v, event) -> {
            heard.add(event.getActionMasked());
            return false;
        });
        app.setOnGenericMotionListener((v, event) -> heard.add(event.getActionMasked()));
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
        // A swipe selects nothing, and the desktop hears neither it nor a mouse's wheel.
        homeBox = null;
        t = SystemClock.uptimeMillis();
        root.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
        root.dispatchTouchEvent(MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_MOVE, x + 80f, y, 0));
        root.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0));
        MotionEvent wheel = MotionEvent.obtain(t, t, MotionEvent.ACTION_SCROLL, x, y, 0);
        wheel.setSource(android.view.InputDevice.SOURCE_MOUSE);
        root.dispatchGenericMotionEvent(wheel);
        ShadowLooper.idleMainLooper();
        assertEquals(ThingIds.HOME, controller.selectedThing());
        assertEquals("nothing on the miniature is the desktop's", Collections.emptyList(), heard);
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
        // Names as wide as in the largest text, where six cannot stand side by side.
        for (int i = 0; i < row.getChildCount(); i++) ((TextView) row.getChildAt(i)).setMinWidth(90);
        ShadowLooper.idleMainLooper();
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
     * Edit Dock has no keyboard preview and none of the other surfaces: the preview column goes, and
     * comes back with the Dock's own card.
     */
    @Test public void editDockHasNoPreviewColumn() {
        openAndLayOut();
        assertNotNull(controller.previewKeyboardButton());
        controller.leave();
        arrange();
        assertFalse("no preview column on Edit Dock", controller.previewColumn().isShown());
        controller.setDockTab(0);
        ShadowLooper.idleMainLooper();
        assertFalse("its card leaves the board", controller.isArranging());
        assertTrue("back on the stage the column returns", controller.previewColumn().isShown());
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

    /** On a page opened from another, Back goes to that page; what the miniature previews waits for the top page. */
    @Test public void backGoesUpAPageBeforeItLowersAPreview() {
        openAndLayOut();
        Thing inner = new Thing("inner", "inner", ThingIds.HOME, "Inner", () -> null);
        controller.registerProvider(new ThingProvider() {
            @Nullable @Override public Thing hitTest(float x, float y) { return null; }
            @Override public void things(@NonNull List<Thing> out) { out.add(inner); }
            @Nullable @Override public String backTo(@NonNull Thing thing) {
                return "inner".equals(thing.id) ? ThingIds.GLOBAL : null;
            }
        });
        controller.select("inner");
        ShadowLooper.idleMainLooper();
        controller.previewKeyboardButton().performClick();
        controller.previewPaletteButton().performClick();
        assertTrue(keyboard && palette);

        assertTrue(controller.onBack());
        assertEquals("up one page first", ThingIds.GLOBAL, controller.selectedThing());
        assertTrue("the previews stand", keyboard && palette);
        assertTrue(controller.onBack());
        assertTrue("then the palette", keyboard && !palette);
        assertTrue(controller.onBack());
        assertFalse("then the keyboard", keyboard);
        assertTrue(controller.isOpen());
        assertTrue(controller.onBack());
        assertFalse(controller.isOpen());
    }

    /** The keyboard you came in with is the Workspace's: Back leaves past it and it stays up. */
    @Test public void backLeavesPastTheKeyboardYouCameInWith() {
        keyboard = true;
        openAndLayOut();
        controller.select(ThingIds.GLOBAL);
        assertTrue(controller.onBack());
        assertFalse(controller.isOpen());
        assertTrue(keyboard);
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
        static final String FOOTER = "Reset";

        @Override public void layoutFooter(@NonNull android.view.ViewGroup holder) {
            if (holder.getChildCount() > 0) return;
            android.widget.TextView reset = new android.widget.TextView(holder.getContext());
            reset.setText(FOOTER);
            holder.addView(reset);
        }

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
        int unpicked;
        @Override public void unpick() { unpicked++; }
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
        @Nullable @Override public Thing itemAt(float x, float y) { return hitTest(x, y); }
        @Nullable DockBoard.Bin bin;
        @Override public void arrange(boolean on, @Nullable DockBoard.Bin bin) {
            arranging = on;
            this.bin = bin;
        }
        @Override public void drawBoard(float scale, float pivotX, float pivotY, float tx, float ty) { }
        @Override public boolean typingShown() { return typing; }
        boolean railed;
        @Override public boolean railed() { return railed; }
        int link = DockBoard.LINK_NONE;
        @Override public int linkState() { return link; }
        @Override public int freeRoom() { return 7 * (com.termux.app.controlbar.dock.DockLayout.UNITS / 10); }
        @Override public int totalRoom() { return 30 * (com.termux.app.controlbar.dock.DockLayout.UNITS / 10); }
    }

    /** A tap on a key of the miniature's Dock opens Edit Dock with it picked; a slide off it opens nothing. */
    @Test public void aTapOnADockItemOpensItInEditDock() {
        FakeBoard board = new FakeBoard();
        controller.registerProvider(board);
        openAndLayOut();
        MiniatureGeometry.Pose pose = controller.pose();
        int[] at = new int[2];
        shell.getLocationOnScreen(at);
        float x = at[0] + pose.pivotX + (90 - at[0] - pose.pivotX) * pose.scale + pose.translationX;
        float y = at[1] + pose.pivotY + (board.shellBottom() - 100 - at[1] - pose.pivotY) * pose.scale + pose.translationY;
        com.termux.app.things.TouchDispatch.Target target = controller.touchTarget();
        com.termux.app.things.ThingRegistry.Hit hit = target.hit(x, y);
        assertEquals("dock:0.0.0", hit.thing.id);
        assertTrue("only a tap opens it", target.carriesOnHold(hit) && !target.beginMove(hit, x, y));
        target.select(hit);
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
        assertEquals("dock:0.0.0", controller.selection().primary());
        controller.leave();
    }

    /** On its side the Dock cannot be arranged: a sentence says so in place of a list that would add nothing. */
    @Test public void aDockOnItsSideSaysToTurnThePhone() {
        FakeBoard board = new FakeBoard();
        board.railed = true;
        arrange(board);
        assertEquals(View.GONE, controller.shelfScroll().getVisibility());
        java.util.ArrayList<View> found = new java.util.ArrayList<>();
        shell.getRootView().findViewsWithText(found, shell.getContext().getString(com.termux.R.string.dock_board_railed),
            View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, found.size());
        assertEquals(View.VISIBLE, found.get(0).getVisibility());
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
        // A keyboard over the Dock and half of the sheet.
        int ime = windowHeight / 2;
        controller.onImeMoved(ime);
        ShadowLooper.idleMainLooper();
        android.graphics.Rect seen = new android.graphics.Rect();
        assertTrue("the search shows", search.getGlobalVisibleRect(seen));
        assertEquals("the search shows whole", search.getHeight(), seen.height());
        assertTrue("above the keyboard's top: " + seen.bottom, seen.bottom <= windowHeight - ime);
        controller.leave();
    }

    @Test public void backOnTheLayoutTabLetsGoOfAnItemAndThenLeaves() {
        FakeBoard board = new FakeBoard();
        controller.registerProvider(board);
        controller.openDockLayout();
        ShadowLooper.idleMainLooper();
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

    /** Like any surface: the miniature stays, and Edit Dock is the card's own row. */
    @Test public void aTapOnTheMiniaturesDockSelectsItAndLeavesTheMiniatureUp() {
        FakeBoard board = new FakeBoard();
        controller.registerProvider(board);
        openAndLayOut();
        controller.touchTarget().select(new com.termux.app.things.ThingRegistry.Hit(board, board.dock, null));
        ShadowLooper.idleMainLooper();
        assertEquals(ThingIds.DOCK, controller.selectedThing());
        assertFalse(controller.isArranging());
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

    /** The list's search as edit mode sees it. */
    private static final class SearchedShelf implements EditModeController.AddSheet {
        boolean searching;
        int cleared;
        @Nullable Runnable told;

        @Override public void open(@Nullable Thing selected, @Nullable String replacing) { }
        @Nullable @Override public View shelf(@NonNull android.content.Context context) { return new View(context); }
        @Override public boolean shelfSearching() { return searching; }
        @Override public void clearShelfSearch() {
            cleared++;
            search(false);
        }
        @Override public void onShelfSearching(@Nullable Runnable listener) { told = listener; }

        void search(boolean on) {
            if (searching == on) return;
            searching = on;
            if (told != null) told.run();
        }
    }

    /** The Assistant opens edit mode over its own message field: what is typed then is not a message. */
    @Test public void aFieldOfThePageUnderneathGivesUpTheFocus() {
        shell.setFocusableInTouchMode(true);
        android.widget.EditText message = new android.widget.EditText(shell.getContext());
        shell.addView(message);
        assertTrue(message.requestFocus());
        controller.open(null);
        assertFalse(message.hasFocus());
    }

    /**
     * Under a search that found nothing, Reset this Dock was the one button on the page and read as the
     * way to clear it; and what was looked for to fill Swipe up hid the whole list afterwards.
     */
    @Test public void whatEndsTheListStepsAsideForASearchAndEachPageSearchesForItself() {
        SearchedShelf shelf = new SearchedShelf();
        controller.setAddSheet(shelf);
        FakeBoard board = arrange();
        assertTrue(says(layer, FakeBoard.FOOTER));

        shelf.search(true);
        assertFalse(says(layer, FakeBoard.FOOTER));
        shelf.search(false);
        assertTrue(says(layer, FakeBoard.FOOTER));

        int before = shelf.cleared;
        shelf.search(true);
        board.sub = "Swipe up";
        board.formChanged.run();
        ShadowLooper.idleMainLooper();
        assertEquals("Swipe up starts with no search", before + 1, shelf.cleared);
        assertFalse("and never offers to reset", says(layer, FakeBoard.FOOTER));
        shelf.search(true);
        board.closeSubPage();
        ShadowLooper.idleMainLooper();
        assertEquals("nor does it leave its own behind", before + 2, shelf.cleared);
        assertTrue(says(layer, FakeBoard.FOOTER));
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
        assertEquals("the first press picks", 0, board.unpicked);
        controller.touchTarget().select(hit);
        assertEquals("the second press lets go", 1, board.unpicked);
    }

    /** Edit Dock opened from the Dock's card: Back goes to that card, and edit mode stays. */
    @Test public void backFromEditDockGoesToTheCardItWasOpenedFrom() {
        FakeBoard board = new FakeBoard();
        controller.registerProvider(board);
        openAndLayOut();
        controller.select(ThingIds.DOCK);
        controller.openDockFromCard();
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
        assertFalse("the page is the Dock's alone", controller.thingStrip().isShown());
        controller.onBack();
        ShadowLooper.idleMainLooper();
        assertFalse(controller.isArranging());
        assertTrue("edit mode stays", controller.isOpen());
        assertEquals(ThingIds.DOCK, controller.selectedThing());
        assertTrue("and the other surfaces are back", controller.thingStrip().isShown());
        controller.leave();
    }

    /** A tap on the Dock in the miniature opens Edit Dock: Back lets go of the item, then goes to the Dock's card. */
    @Test public void backFromAnItemTappedInTheMiniatureStaysOnTheEditPage() {
        FakeBoard board = new FakeBoard();
        controller.registerProvider(board);
        openAndLayOut();
        controller.touchTarget().select(new com.termux.app.things.ThingRegistry.Hit(board, board.key, null));
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
        rebuild();
        controller.onBack();
        ShadowLooper.idleMainLooper();
        assertTrue("the item is let go", controller.isArranging());
        controller.onBack();
        ShadowLooper.idleMainLooper();
        assertFalse(controller.isArranging());
        assertTrue("edit mode stays", controller.isOpen());
        assertEquals(ThingIds.DOCK, controller.selectedThing());
        controller.leave();
    }

    /** Its first layout is drawn before the screen could be stood again: the sheet is in its place by then. */
    @Test public void editDockOpenedFromSettingsHasItsSheetInPlaceAtOnce() {
        controller.registerProvider(new FakeBoard());
        ShadowLooper.idleMainLooper();
        assertTrue("the window stands", layer.getHeight() > 0);
        controller.openDockLayout();
        assertNotNull("stood before any layout of the window's", controller.pose());
        View sheet = (View) controller.shelfScroll().getParent();
        int top = ((FrameLayout.LayoutParams) sheet.getLayoutParams()).topMargin;
        ShadowLooper.idleMainLooper();
        assertTrue("at " + top, top > 0);
        assertEquals("and there it stays", ((FrameLayout.LayoutParams) sheet.getLayoutParams()).topMargin, top);
        controller.leave();
    }

    /** Settings opens Edit Dock itself: Back from it leaves, after the phone was turned as well. */
    @Test public void backFromEditDockOpenedFromSettingsLeaves() {
        controller.registerProvider(new FakeBoard());
        controller.openDockLayout();
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
        rebuild();
        controller.onBack();
        ShadowLooper.idleMainLooper();
        assertFalse(controller.isOpen());
    }

    /** A search hit in Settings on the app icons' rows stands Edit Dock: Back leaves only the edit page that it opened. */
    @Test public void backFromASearchHitLeavesOnlyTheEditPageItOpened() {
        controller.registerProvider(new FakeBoard());
        String hit = EditModeController.Card.BAR.name() + "/" + EditSession.Setting.BAR_ICON_SIZE.encode();
        controller.openAt(hit);
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
        controller.onBack();
        ShadowLooper.idleMainLooper();
        assertFalse(controller.isOpen());

        openAndLayOut();
        controller.openAt(hit);
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
        controller.onBack();
        ShadowLooper.idleMainLooper();
        assertFalse(controller.isArranging());
        assertTrue("the edit page was there before", controller.isOpen());
        controller.leave();
    }

    /** The window is built anew, as on a rotation: edit mode is taken down and stands again as it was. */
    private void rebuild() {
        String carried = controller.carry();
        assertNotNull(carried);
        controller.leaveForRebuild();
        controller.reopen(carried);
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
    }

    /** Under the palette nothing on the board could be picked, and its button is not there to put it down. */
    @Test public void editDockPutsThePaletteDown() {
        controller.registerProvider(new FakeBoard());
        openAndLayOut();
        controller.select(ThingIds.DOCK);
        controller.previewPaletteButton().performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(palette);
        controller.openDockFromCard();
        ShadowLooper.idleMainLooper();
        assertTrue(controller.isArranging());
        assertFalse(palette);
        controller.leave();
    }

    /** Why a place refuses is said on every visit, not only the first that needed it. */
    @Test public void aRefusalIsSaidOnALaterVisitToo() {
        FakeBoard board = arrange();
        board.bin.onWords("No room there");
        assertTrue(controller.wordsView().isShown());
        controller.leave();
        ShadowLooper.idleMainLooper();
        openAndLayOut();
        controller.openDockLayout();
        ShadowLooper.idleMainLooper();
        assertNotNull(board.bin);
        board.bin.onWords("No room there");
        assertTrue(controller.wordsView().isShown());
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

    @Test public void theBinStandsAtTheSheetsEndWhileCarrying() {
        arrange();
        View bin = controller.binView();
        assertNotNull(bin);
        assertEquals(View.GONE == bin.getVisibility() || View.INVISIBLE == bin.getVisibility(), true);
        controller.bin().onCarry(true);
        assertEquals(View.VISIBLE, bin.getVisibility());
        ShadowLooper.idleMainLooper();
        View sheet = (View) controller.shelfScroll().getParent();
        assertTrue("a strip at the sheet's end", bin.getTop() > sheet.getTop() + sheet.getHeight() / 2);
        assertTrue(bin.getBottom() < sheet.getBottom());
        RectF rect = controller.bin().binRect();
        assertNotNull("in the desktop's px", rect);
        assertEquals("the whole sheet takes it: a drag up past the strip still removes",
            sheet.getHeight() / (float) sheet.getWidth(), rect.height() / rect.width(), 0.01f);
        assertTrue("it ends over the Dock's panel", bin.getBottom() <= controller.pose().top);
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

    /** A rotation or a theme change on Edit Dock: the page stands again. */
    @Test public void theLayoutTabSurvivesARebuild() {
        arrange();
        String carried = controller.carry();
        assertNotNull(carried);
        controller.leaveForRebuild();
        controller.reopen(carried);
        ShadowLooper.idleMainLooper();
        assertTrue("the board stands again", controller.isArranging());
        assertEquals("on Edit Dock", 1, controller.dockTab());
        controller.leave();
    }
}
