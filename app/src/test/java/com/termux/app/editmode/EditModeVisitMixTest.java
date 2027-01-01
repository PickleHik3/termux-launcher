package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.place.BottomInsetFrameLayout;
import com.termux.app.things.Selection;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * A visit to edit mode in random order: cards, places, the previews and Back, from Home and from every Workspace,
 * with the Workspaces' keyboard up or down. Whatever was looked at, leaving finds that keyboard and Home's as they
 * were, the palette down and the place it began on (or the Workspace stepped to), and Back always ends the visit.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
public class EditModeVisitMixTest extends SweepBase {

    private static final int MIXES = 60;
    private static final int STEPS = 25;
    private static final int WORKSPACES = 3;
    /** More presses than any page is deep, each preview included. */
    private static final int BACKS = 6;

    /** The launcher under edit mode: places, the Workspaces' one keyboard and Home's (which rests down), and a palette. */
    private final class Launcher extends Rig implements EditModeController.MiniatureHost {
        final BottomInsetFrameLayout shell;
        /** Whether Home's keyboard is up, and the Workspaces'; an arrival finds it as it was left. */
        final boolean[] keyboard = new boolean[2];
        int last = 1;
        int homePage;
        boolean palette;
        /** The palette raised the keyboard that is up: it goes with the palette, and an editor's end leaves it. */
        boolean byPalette;
        /** The inner page is being opened. */
        boolean picked;

        Launcher(int front) {
            super(front);
            if (front > 0) last = front;
            shell = new BottomInsetFrameLayout(activity);
            FrameLayout root = new FrameLayout(activity);
            activity.setContentView(root);
            root.addView(shell, new FrameLayout.LayoutParams(-1, -1));
            root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
            provide();
        }

        /** A page opened from the Global card's, known as a key is: when it is picked, and while it is selected. */
        private void provide() {
            Thing inner = new Thing("inner", "inner", ThingIds.HOME, "Inner", () -> null);
            controller.registerProvider(new ThingProvider() {
                @Nullable @Override public Thing hitTest(float x, float y) { return null; }
                private boolean selected;
                @Override public void things(@NonNull List<Thing> out) { if (selected) out.add(inner); }
                @Nullable @Override public Thing find(@NonNull String id) {
                    return "inner".equals(id) && (selected || picked) ? inner : null;
                }
                @Override public void selectionChanged(@NonNull Selection selection) {
                    selected = selection.contains("inner");
                }
                @Nullable @Override public String backTo(@NonNull Thing thing) {
                    return "inner".equals(thing.id) ? ThingIds.GLOBAL : null;
                }
            });
        }

        @Override protected void rebuilt() { provide(); }
        @Override public boolean isKeyboardShown() { return keyboard[Math.min(front, 1)]; }
        @Override public boolean showKeyboard() {
            keyboard[Math.min(front, 1)] = true;
            return true;
        }
        @Override public void hideKeyboard() {
            if (!byPalette) keyboard[Math.min(front, 1)] = false;
        }
        @Override public void previewKeyboard(boolean shown) {
            keyboard[Math.min(front, 1)] = shown;
            byPalette = false;
        }
        @Override public void holdDesktop(boolean hold) { }
        @Nullable @Override public BottomInsetFrameLayout shell() { return shell; }
        @Override public boolean paletteShown() { return palette; }
        @Override public void showPalette(boolean show) {
            if (palette == show) return;
            palette = show;
            if (show ? !isKeyboardShown() : byPalette) keyboard[Math.min(front, 1)] = show;
            else show = false;
            byPalette = show;
        }
        @Override public int lastWorkspace() { return last; }
        @Override public int workspaceCount() { return WORKSPACES; }
        @Override public boolean goToPlace(int place) {
            front = place;
            if (place > 0) last = place;
            return true;
        }
        @Override public int homePageCount() { return 2; }
        @Override public int homePage() { return homePage; }
        @Override public boolean goToHomePage(int page) {
            homePage = page;
            return true;
        }
    }

    @Test public void leavingFindsEverythingAsItWasWhateverWasLookedAt() {
        for (int mix = 1; mix <= MIXES; mix++) {
            int seed = mix;
            collector.checkSucceeds(() -> {
                visit(seed);
                return null;
            });
        }
    }

    private void visit(int mix) {
        Random random = new Random(mix * 0x9E3779B97F4AL);
        Launcher launcher = new Launcher(random.nextInt(WORKSPACES + 1));
        launcher.keyboard[1] = random.nextBoolean();
        boolean[] was = launcher.keyboard.clone();
        int began = launcher.front;
        int home = began;
        StringBuilder done = new StringBuilder("mix " + mix + " from " + began + " " + Arrays.toString(was));
        launcher.controller.open(null);
        ShadowLooper.idleMainLooper();
        for (int step = 0; step < STEPS && launcher.controller.isOpen(); step++) {
            int before = launcher.front;
            EditModeController controller = launcher.controller;
            switch (random.nextInt(10)) {
                case 0: case 1: {
                    String[] things = {ThingIds.GLOBAL, ThingIds.WALLPAPER, ThingIds.HOME, ThingIds.WORKSPACE, ThingIds.DOCK,
                        ThingIds.KEYBOARD, "inner"};
                    String thing = things[random.nextInt(things.length)];
                    done.append(", ").append(thing);
                    launcher.picked = true;
                    controller.select(thing);
                    launcher.picked = false;
                    break;
                }
                case 2: case 3:
                    done.append(", keyboard");
                    tap(controller.previewKeyboardButton());
                    break;
                case 4:
                    done.append(", palette");
                    tap(controller.previewPaletteButton());
                    break;
                case 5:
                    done.append(", Home");
                    tap(launcher, R.string.edit_mode_preview_home, R.string.edit_mode_preview_next_home);
                    break;
                case 6:
                    done.append(", Workspace");
                    tap(launcher, R.string.edit_mode_preview_workspace, R.string.edit_mode_preview_next_workspace);
                    // Among Workspaces the user moves on; leaving stays there.
                    if (home > 0 && before > 0) home = launcher.front;
                    break;
                case 7:
                    done.append(", rebuilt");
                    launcher.rebuild();
                    controller = launcher.controller;
                    break;
                case 8:
                    done.append(", everything");
                    tap(described(launcher.layer, "Show everything you can change"));
                    break;
                default:
                    done.append(", Back");
                    boolean nested = "inner".equals(controller.selectedThing()) && controller.listRows() == null;
                    controller.onBack();
                    if (nested) assertEquals(done + ": up a page", ThingIds.GLOBAL, controller.selectedThing());
                    break;
            }
            ShadowLooper.idleMainLooper();
            if (!controller.isOpen()) break;
            assertNotNull(done + ": something is selected", controller.selectedThing());
            if (controller.listRows() == null) {
                assertEquals(done + ": the card is the selected thing's",
                    EditModeDoor.cardOfThing(controller.selectedThing()), controller.openCard());
            }
            if (controller.previewPaletteButton().isShown()) {
                assertEquals(done + ": the palette's button", launcher.palette,
                    controller.previewPaletteButton().isSelected());
            }
            if (controller.previewKeyboardButton().isShown()) {
                assertEquals(done + ": the keyboard's button", launcher.isKeyboardShown(),
                    controller.previewKeyboardButton().isSelected());
            }
        }
        EditModeController controller = launcher.controller;
        for (int back = 0; back < BACKS && controller.isOpen(); back++) {
            done.append(", Back");
            assertTrue(done + ": Back is the edit page's", controller.onBack());
            ShadowLooper.idleMainLooper();
        }
        assertFalse(done + ": Back ends the visit", controller.isOpen());
        assertEquals(done + ": the place", home, launcher.front);
        assertFalse(done + ": the palette", launcher.palette);
        assertEquals(done + ": Home's keyboard and the Workspaces'", Arrays.toString(was), Arrays.toString(launcher.keyboard));
    }

    private static void tap(@Nullable View button) {
        if (button != null && button.isShown()) button.performClick();
    }

    private static void tap(@NonNull Launcher launcher, int label, int next) {
        View button = described(launcher.layer, launcher.activity.getString(label));
        tap(button != null ? button : described(launcher.layer, launcher.activity.getString(next)));
    }

    @Nullable
    private static View described(@NonNull View view, @NonNull String label) {
        if (String.valueOf(view.getContentDescription()).endsWith(label)) return view;
        if (!(view instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            View found = described(((ViewGroup) view).getChildAt(i), label);
            if (found != null) return found;
        }
        return null;
    }
}
