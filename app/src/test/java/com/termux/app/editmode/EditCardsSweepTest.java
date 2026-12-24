package com.termux.app.editmode;

import android.app.Application;
import android.os.Build;

import com.termux.app.things.ThingIds;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The control sweep over edit mode's cards (see {@link SweepBase}). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class, qualifiers = "w360dp-h740dp")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class EditCardsSweepTest extends SweepBase {

    @Test public void globalCard() { card("Global", ThingIds.GLOBAL); }

    @Test public void keyboardCard() { card("Keyboard", ThingIds.KEYBOARD); }

    @Test public void homeCard() { card("Home", ThingIds.HOME); }

    @Test public void panesCard() { card("Workspace", ThingIds.WORKSPACE); }

    @Test public void wallpaperCard() { card("Wallpaper (built-in)", ThingIds.WALLPAPER); }

    @Test public void dockCard() { card("Dock card", ThingIds.DOCK); }

    @Test public void statusCard() { card("Status bar", ThingIds.STATUS); }

    // ------------------------------------------------------------------------------ Workspace in front

    @Test public void workspaceFrontWorkspaceCard() { card("WS: Workspace", ThingIds.WORKSPACE, 1); }

    @Test public void workspaceFrontKeyboardCard() { card("WS: Keyboard", ThingIds.KEYBOARD, 1); }

    @Test public void workspaceFrontGlobalCard() { card("WS: Global", ThingIds.GLOBAL, 1); }

    @Test public void workspaceFrontDockCard() { card("WS: Dock card", ThingIds.DOCK, 1); }

    @Test public void workspaceFrontStatusCard() { card("WS: Status bar", ThingIds.STATUS, 1); }

    /** From a Workspace, the Home and Wallpaper chips bring Home back: the card still drives its values. */
    @Test public void workspaceFrontHomeCard() { card("WS: Home", ThingIds.HOME, 1); }

    @Test public void workspaceFrontWallpaperCard() { card("WS: Wallpaper (built-in)", ThingIds.WALLPAPER, 1); }

    /**
     * A door that names nothing (Home's hold menu Edit, Overview, the palette) opens Global from
     * Home and the Workspace's own card from a Workspace (2026-12-11).
     */
    @Test public void aDoorAtRestOpensGlobalFromHomeAndTheWorkspaceFromAWorkspace() {
        Rig home = newRig(0);
        home.controller.openOn(null);
        home.idle();
        org.junit.Assert.assertEquals(ThingIds.GLOBAL, home.controller.selectedThing());
        org.junit.Assert.assertEquals(EditModeController.Card.GLOBAL, home.controller.openCard());
        Rig workspace = newRig(1);
        workspace.controller.openOn(null);
        workspace.idle();
        org.junit.Assert.assertEquals(ThingIds.WORKSPACE, workspace.controller.selectedThing());
        org.junit.Assert.assertEquals(EditModeController.Card.WINDOWS, workspace.controller.openCard());
    }

    // ------------------------------------------------------------------------------ Settings search

    /** A Settings search hit opens its control's card on the tab that holds the control's row. */
    @Test public void aSearchHitOpensTheTabItsRowIsOn() {
        Rig rig = newRig(0);
        for (String key : new String[] {EditSession.Keyed.DISPLAY_SCALE, EditSession.Keyed.DISPLAY_ANDROID_KEYBOARD,
                EditSession.Keyed.DISPLAY_AUTO_KEYBOARD}) rig.keyedOthers.put(key, 100);
        rig.keyedOthers.put(EditSession.Keyed.TOUCH_MODE, com.termux.app.x11.X11AppSettings.TOUCH_TOUCH);
        rig.keyedOthers.put(EditSession.Keyed.DISPLAY_KEYBOARD_MODE, com.termux.app.x11.DisplayInputSettings.MODE_RESIZE);
        for (EditModeControls.Control control : EditModeControls.all()) {
            String name = control.card + " " + rig.activity.getString(control.titleRes);
            rig.controller.openAt(EditModeDoor.extraOf(control));
            rig.idle();
            org.junit.Assert.assertEquals(name, control.card, rig.controller.openCard());
            EditCardTabs tabs = rig.controller.tabsOf(control.card);
            if (tabs == null) continue;
            View row = rig.controller.rowOf(control);
            // The Look row is the strip of Looks, which its tab names.
            int tab = control.setting.equals(EditSession.Setting.LOOK) ? 0 : row == null ? -1 : tabs.holding(row);
            org.junit.Assert.assertEquals(name, tab, tabs.selected());
        }
    }

    // ------------------------------------------------------------------------------ rows

    /** Every card's rows end in one line: a row of chips or dots has no air after its last one. */
    @Test public void aRowOfChipsEndsWhereItsRowDoes() {
        List<String> short_ = new ArrayList<>();
        int rows = 0;
        for (String thing : new String[] {ThingIds.GLOBAL, ThingIds.KEYBOARD, ThingIds.HOME, ThingIds.WORKSPACE,
                ThingIds.WALLPAPER, ThingIds.DOCK}) {
            Rig rig = newRig(0);
            rig.controller.openOn(thing);
            rig.idle();
            EditCardTabs tabs = rig.controller.tabsOf(rig.controller.openCard());
            for (int tab = 0; tab < (tabs == null ? 1 : tabs.count()); tab++) {
                if (tabs != null) tabs.select(tab);
                rig.idle();
                rows += chipRows(overlayOf(rig), thing + " tab " + tab, short_);
            }
        }
        org.junit.Assert.assertEquals(java.util.Collections.emptyList(), short_);
        org.junit.Assert.assertTrue("rows seen: " + rows, rows >= 8);
    }

    /** Counts the rows of chips shown under {@code view}; {@code short_} gets those that end before their row. */
    private static int chipRows(@NonNull View view, @NonNull String where, @NonNull List<String> short_) {
        if (!(view instanceof ViewGroup) || view.getVisibility() != View.VISIBLE) return 0;
        ViewGroup group = (ViewGroup) view;
        int rows = 0;
        for (int i = 0; i < group.getChildCount(); i++) {
            View controls = group.getChildAt(i);
            rows += chipRows(controls, where, short_);
            // A label, then its chips; a row that scrolls sideways or is folded into its menu has no end to line up.
            if (i != 1 || !(group.getChildAt(0) instanceof TextView) || !(controls instanceof LinearLayout)
                || controls.getWidth() == 0 || ((ViewGroup) controls).getChildCount() < 2) continue;
            View last = ((ViewGroup) controls).getChildAt(((ViewGroup) controls).getChildCount() - 1);
            if (!(last instanceof TextView) || !last.isClickable()) continue;
            rows++;
            // What is seen: a dot is drawn smaller than the touch target it stands in.
            android.graphics.Rect inside = new android.graphics.Rect();
            if (last.getBackground() != null) last.getBackground().getPadding(inside);
            int air = group.getWidth() - group.getPaddingRight() - controls.getLeft() - last.getRight() + inside.right;
            if (air != 0) short_.add(where + " / " + labelOf(group) + " / " + labelOf(last) + ": " + air + " px");
        }
        return rows;
    }

    // ------------------------------------------------------------------------------ Workspace taps and list

    /** What a tap the desktop reports does: the selection and the card that follows. */
    private void tapCase(@NonNull String what, int front, @NonNull Function<Rig, Runnable> tap,
                         @Nullable String expectThing, @Nullable EditModeController.Card expectCard) {
        Rig rig = newRig(front);
        rig.controller.openOn(null);
        rig.idle();
        Runnable hook = tap.apply(rig);
        if (hook == null) {
            String line = "Workspace taps / " + what + ": the host was never given the tap hook";
            RED.add(line);
            collector.addError(new AssertionError(line));
            TABLE.add(new String[] {"Workspace taps", what, "tap", "-", "no hook", "-", "RED"});
            return;
        }
        hook.run();
        rig.idle();
        String thing = rig.controller.selectedThing();
        EditModeController.Card card = rig.controller.openCard();
        boolean ok = java.util.Objects.equals(expectThing, thing) && expectCard == card;
        TABLE.add(new String[] {"Workspace taps", what, "tap", "selection -> " + thing,
            "card " + card, "-", ok ? "ok" : "RED"});
        if (!ok) {
            String line = "Workspace taps / " + what + ": expected " + expectThing + " with card " + expectCard
                + ", got " + thing + " with card " + card;
            RED.add(line);
            collector.addError(new AssertionError(line));
        }
    }

    @Test public void workspaceTaps() {
        // A pane's tap selects the Workspace; the Dock's the Dock; empty air with nothing selected the wallpaper.
        tapCase("tap a window", 1, r -> r.paneTap, ThingIds.WORKSPACE, EditModeController.Card.WINDOWS);
        tapCase("tap the Dock", 1, r -> r.barTap, ThingIds.DOCK, EditModeController.Card.BAR);
        tapCase("tap empty air, nothing selected", 1, r -> r.wallpaperTap, ThingIds.WALLPAPER,
            EditModeController.Card.WALLPAPER);
        // With a pane selected, bare wallpaper selects the Wallpaper in one tap (miniature spec).
        Rig rig = newRig(1);
        rig.controller.openOn(ThingIds.WORKSPACE);
        rig.idle();
        Runnable air = rig.wallpaperTap;
        boolean cleared = false;
        if (air != null) {
            air.run();
            rig.idle();
            cleared = ThingIds.WALLPAPER.equals(rig.controller.selectedThing());
        }
        TABLE.add(new String[] {"Workspace taps", "tap empty air, Workspace selected", "tap",
            "selection -> " + rig.controller.selectedThing(), "card " + rig.controller.openCard(), "-",
            cleared ? "ok" : "RED"});
        if (!cleared) {
            String line = "Workspace taps / tap empty air with the Workspace selected did not select the Wallpaper";
            RED.add(line);
            collector.addError(new AssertionError(line));
        }
        SWEPT.put("Workspace taps", 4);
    }

    @NonNull
    private static List<View> listEntries(@NonNull Rig rig) throws Exception {
        java.lang.reflect.Field field = EditModeController.class.getDeclaredField("mListRows");
        field.setAccessible(true);
        LinearLayout rows = (LinearLayout) field.get(rig.controller);
        List<View> out = new ArrayList<>();
        if (rows == null) return out;
        for (int i = 0; i < rows.getChildCount(); i++) {
            if (rows.getChildAt(i).hasOnClickListeners()) out.add(rows.getChildAt(i));
        }
        return out;
    }

    @NonNull
    private static String entryName(@NonNull View entry) {
        if (entry instanceof TextView) return ((TextView) entry).getText().toString();
        String text = labelOf(entry);
        return text == null ? String.valueOf(entry.getContentDescription()) : text;
    }

    @Nullable
    private static String labelOf(@NonNull View view) {
        if (view instanceof TextView) return ((TextView) view).getText().toString();
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                String text = labelOf(((ViewGroup) view).getChildAt(i));
                if (text != null && !text.isEmpty()) return text;
            }
        }
        return null;
    }

    private void openList(@NonNull Rig rig) throws Exception {
        java.lang.reflect.Method open = EditModeController.class.getDeclaredMethod("openList");
        open.setAccessible(true);
        open.invoke(rig.controller);
        rig.idle();
    }

    /** The selection list: every entry, with a Workspace in front and with Home, selects its thing and raises its card. */
    @Test public void selectionList() throws Exception {
        for (int front = 1; front >= 0; front--) {
            String section = front == 1 ? "WS: Selection list" : "Selection list";
            Rig probe = newRig(front);
            probe.controller.openOn(null);
            openList(probe);
            List<String> names = new ArrayList<>();
            for (View entry : listEntries(probe)) names.add(entryName(entry));
            NOTES.add(section + " entries: " + names);
            for (int i = 0; i < names.size(); i++) {
                Rig rig = newRig(front);
                rig.controller.openOn(null);
                openList(rig);
                List<View> entries = listEntries(rig);
                if (i >= entries.size()) continue;
                View entry = entries.get(i);
                String name = entryName(entry);
                Map<String, String> before = rig.snapshot();
                entry.performClick();
                rig.idle();
                String thing = rig.controller.selectedThing();
                EditModeController.Card card = rig.controller.openCard();
                boolean moved = !diff(before, rig.snapshot()).isEmpty();
                boolean ok = thing != null;
                TABLE.add(new String[] {section, name, "tap entry", "selection -> " + thing
                    + (moved ? "; " + describe(diff(before, rig.snapshot())) : ""), "card " + card, "-",
                    ok ? "ok" : "RED"});
                if (!ok) {
                    String line = section + " / " + name + ": tapping the entry selected nothing";
                    RED.add(line);
                    collector.addError(new AssertionError(line));
                }
            }
            SWEPT.put(section, names.size());
        }
    }
    // ------------------------------------------------------------------------------ the system keyboard

    /**
     * The system keyboard reaches edit mode through the activity's dispatch ({@code onImeMoved}),
     * not the overlay's own insets listener, which never hears it on the phone (the editor layer
     * stands beside the root, which consumes the insets). The open card stands above it, and
     * goes back down when it hides.
     */
    @Test public void theOpenCardStandsAboveTheSystemKeyboard() throws Exception {
        Rig rig = newRig(0);
        rig.open(ThingIds.WALLPAPER);
        java.lang.reflect.Method open = EditModeController.class.getDeclaredMethod("openCardView");
        open.setAccessible(true);
        View card = (View) open.invoke(rig.controller);
        org.junit.Assert.assertNotNull("the Wallpaper card is open", card);
        int restMargin = ((ViewGroup.MarginLayoutParams) card.getLayoutParams()).bottomMargin;
        int windowHeight = card.getRootView().getHeight();
        int ime = windowHeight / 3;
        rig.controller.onImeMoved(ime);
        rig.idle();
        int[] at = new int[2];
        card.getLocationInWindow(at);
        org.junit.Assert.assertTrue("the card's foot " + (at[1] + card.getHeight())
                + " stands above the keyboard's top " + (windowHeight - ime),
            at[1] + card.getHeight() <= windowHeight - ime);
        rig.controller.onImeMoved(0);
        rig.idle();
        org.junit.Assert.assertEquals("the card goes back down with the keyboard", restMargin,
            ((ViewGroup.MarginLayoutParams) card.getLayoutParams()).bottomMargin);
    }

    /**
     * A short card being typed into stands whole above the system keyboard: its other rows and its
     * last action are not left out of sight (the Dock's New text card, pong 2026-12-11); with the
     * keyboard gone it is back at the sheet.
     */
    @Test public void aShortCardTypedIntoStandsWholeAboveTheKeyboard() {
        Rig rig = newRig(0);
        android.widget.EditText[] field = new android.widget.EditText[1];
        View[] last = new View[1];
        rig.controller.registerCard(ThingIds.WALLPAPER, new com.termux.app.things.ThingCard() {
            @Override public View build(android.content.Context context, com.termux.app.things.Thing thing) {
                android.widget.ScrollView scroll = new android.widget.ScrollView(context);
                android.widget.LinearLayout column = new android.widget.LinearLayout(context);
                column.setOrientation(android.widget.LinearLayout.VERTICAL);
                field[0] = new android.widget.EditText(context);
                column.addView(field[0], new android.widget.LinearLayout.LayoutParams(-1, 40));
                for (int i = 0; i < 3; i++) column.addView(new View(context), new android.widget.LinearLayout.LayoutParams(-1, 40));
                last[0] = new View(context);
                column.addView(last[0], new android.widget.LinearLayout.LayoutParams(-1, 40));
                scroll.addView(column);
                return scroll;
            }
        });
        rig.open(ThingIds.WALLPAPER);
        rig.idle();
        org.junit.Assert.assertTrue(field[0].requestFocus());
        int windowHeight = last[0].getRootView().getHeight();
        int ime = windowHeight / 2;
        rig.controller.onImeMoved(ime);
        rig.idle();
        int[] at = new int[2];
        last[0].getLocationInWindow(at);
        org.junit.Assert.assertTrue("the card's last row " + (at[1] + last[0].getHeight())
                + " stands above the keyboard's top " + (windowHeight - ime),
            at[1] + last[0].getHeight() <= windowHeight - ime);
        org.junit.Assert.assertFalse("no sheet raise", rig.controller.sheetRaised());
    }

    /** The registered Wallpaper card (the real one) brings Home forward from a Workspace, as the built-in one does. */
    @Test public void theRegisteredWallpaperCardBringsHomeForward() {
        Rig rig = newRig(1);
        rig.controller.registerCard(ThingIds.WALLPAPER, new com.termux.app.things.ThingCard() {
            @Override public View build(android.content.Context context, com.termux.app.things.Thing thing) {
                return new View(context);
            }
        });
        rig.open(ThingIds.WALLPAPER);
        org.junit.Assert.assertEquals("Home is in front", 0, rig.front);
    }

    /** The cards without tabs keep their rows in one inset panel with no line between them, the title above it. */
    @Test public void untabbedCardsHaveOneInsetPanel() {
        for (String thing : new String[] {ThingIds.WALLPAPER, ThingIds.STATUS}) {
            Rig rig = newRig(0);
            rig.open(thing);
            List<View> panels = new ArrayList<>();
            panelsIn(rig.layer, panels);
            org.junit.Assert.assertEquals(thing + ": one panel", 1, panels.size());
            ViewGroup panel = (ViewGroup) panels.get(0);
            org.junit.Assert.assertTrue(thing + ": its rows", panel.getChildCount() >= 2);
            for (int i = 0; i < panel.getChildCount(); i++) {
                org.junit.Assert.assertNull(thing + ": row " + i + " draws no line",
                    panel.getChildAt(i).getForeground());
            }
        }
    }

    private static void panelsIn(@NonNull View view, @NonNull List<View> out) {
        if (view.getVisibility() == View.GONE) return;
        if (com.termux.app.surfaces.EditSurfaceLook.isPanel(view)) out.add(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) panelsIn(group.getChildAt(i), out);
        }
    }

}
