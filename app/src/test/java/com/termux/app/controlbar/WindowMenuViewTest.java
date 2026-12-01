package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.WindowSpec;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The window menu's card (#425): its rows' words, a list opened in its place, and Back. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WindowMenuViewTest {

    @Test public void aListOpensInTheCardsPlaceAndBackReturns() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        List<String> chosen = new ArrayList<>();
        WindowMenuView card = new WindowMenuView(activity, new ReadingCardView.Style() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 0f; }
            @Override public int ink() { return 0xFFFFFFFF; }
        }, new WindowMenuView.Listener() {
            @Override public void onRow(@NonNull WindowMenu.Row row) { chosen.add(row.toString()); }
            @Override public void onDismiss() { chosen.add("dismiss"); }
        });
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long shell = stack.open(WindowSpec.shell(null));
        stack.open(WindowSpec.linuxApp("org.example", "App"));
        stack.renameWorkspace(1, "Work");

        // No sheets layer here: the card fills its rows and stays off screen.
        card.show(new View(activity), new Rect(), false, WindowMenu.subjectOf(stack, shell, false), "Terminal");

        // Spec "The tiling wall": Window size first, then what dragging cannot do.
        assertEquals(Arrays.asList("⅓ ½ ⅔ Full", "Split side by side", "Split stacked",
            "Send to Workspace", "Float above tiles", "Rename"), strings(card.rowLabels()));
        assertTrue("Send to Workspace carries the chevron", card.rowEnd(3) != null);
        assertTrue("Float above tiles carries its switch, off while tiled",
            card.rowEnd(4) instanceof WindowMenuSwitch && !((WindowMenuSwitch) card.rowEnd(4)).isOn());
        assertEquals("a card opened from a held mark is titled with the window's name", "Terminal",
            card.title().toString());
        for (int i = 1; i < 6; i++) assertTrue("row " + i + " has its icon", card.rowIcon(i) != null);
        card.clickWidth(0);
        assertEquals(Arrays.asList("SET_WIDTH"), chosen);
        chosen.clear();
        card.clickRow(3);
        assertEquals(Arrays.asList("‹  Back", "New Workspace", "Home"), strings(card.rowLabels()));
        card.clickRow(0);
        card.clickRow(1);
        assertEquals(Arrays.asList("SPLIT_BESIDE"), chosen);
    }

    private static WindowMenuView card(Activity activity, List<String> chosen) {
        return new WindowMenuView(activity, new ReadingCardView.Style() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 0f; }
            @Override public int ink() { return 0xFFFFFFFF; }
        }, new WindowMenuView.Listener() {
            @Override public void onRow(@NonNull WindowMenu.Row row) { chosen.add(row.toString()); }
            @Override public void onDismiss() { }
        });
    }

    @Test public void aPillsCardStartsWithWindowSizeAndMarksTheSizeTheWindowStandsAt() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WindowMenuView card = card(activity, new ArrayList<>());
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(WindowSpec.shell(null));
        long b = stack.open(WindowSpec.shell(null));
        // A half-and-half bay: a is the half at the start.
        List<com.termux.app.tiling.Bays.Shape> bays = Arrays.asList(new com.termux.app.tiling.Bays.Shape(
            new long[] {a, b}, new float[] {0f, 0f, 0.49f, 1f, 0.51f, 0f, 1f, 1f}, 0.6f, a, new float[] {0.5f, 0.5f}));

        card.showBelow(new View(activity), new Rect(), WindowMenu.subjectOf(stack, a, false, null, bays), "Terminal");

        assertEquals("Window size", card.title().toString());
        assertEquals(Arrays.asList("One third:false", "Half:true", "Two thirds:false",
            "Full:false"), card.tileStates());
    }

    @Test public void aWindowAtNoPresetMarksNoTile() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WindowMenuView card = card(activity, new ArrayList<>());
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(WindowSpec.shell(null));

        card.showBelow(new View(activity), new Rect(), WindowMenu.subjectOf(stack, a, false), "Terminal");

        assertEquals(Arrays.asList("One third:false", "Half:false", "Two thirds:false",
            "Full:false"), card.tileStates());
    }

    @Test public void floatAboveTilesIsOneSwitchRowThatTogglesBothWays() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        List<String> chosen = new ArrayList<>();
        WindowMenuView card = card(activity, chosen);
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long a = stack.open(WindowSpec.shell(null));
        stack.setFloat(a, true);

        card.showBelow(new View(activity), new Rect(), WindowMenu.subjectOf(stack, a, false), "Terminal");

        // A Float's rows: Send is absent alone in its Workspace; Float above tiles, Pin, Rename.
        List<String> labels = strings(card.rowLabels());
        int at = labels.indexOf("Float above tiles");
        assertTrue(labels.toString(), at >= 0);
        assertTrue("on while floating", ((WindowMenuSwitch) card.rowEnd(at)).isOn());
        card.clickRow(at);
        assertEquals(Arrays.asList("TILE"), chosen);
    }

    @Test public void theCardStandsAboveTheWholeBarNeverOverIt() {
        // Round 2: the menu ran over the bar's marks.
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        // The card's host keeps Android's navigation clear in its padding, as the window's root does.
        ((View) root.getParent()).setPadding(0, 0, 0, 48);
        View bar = new View(activity);
        android.widget.FrameLayout.LayoutParams barParams = new android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 200, android.view.Gravity.BOTTOM);
        root.addView(bar, barParams);
        WindowMenuView card = new WindowMenuView(activity, new ReadingCardView.Style() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 0f; }
            @Override public int ink() { return 0xFFFFFFFF; }
        }, new WindowMenuView.Listener() {
            @Override public void onRow(@NonNull WindowMenu.Row row) { }
            @Override public void onDismiss() { }
        });
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long shell = stack.open(WindowSpec.shell(null));
        layout(root);

        // The held mark's cell in the bar's top row.
        assertTrue(card.show(bar, new Rect(40, 20, 120, 90), false, WindowMenu.subjectOf(stack, shell, false),
            "Terminal"));
        layout(root);

        int[] barAt = new int[2];
        int[] cardAt = new int[2];
        bar.getLocationInWindow(barAt);
        View face = card.getChildAt(0);
        face.getLocationInWindow(cardAt);
        assertTrue("the card ends above the bar: " + (cardAt[1] + face.getHeight()) + " > " + barAt[1],
            cardAt[1] + face.getHeight() <= barAt[1]);
    }

    @Test public void aRailCardDropsItsNameLineOnAScreenTooShortForIt() {
        assertEquals("Window size", railCardTitle(300));
    }

    @Test public void aRailCardKeepsItsNameLineWhereItFits() {
        assertEquals("Terminal", railCardTitle(1600));
    }

    /** The title of the card opened from a rail cell in a host {@code hostHeight} tall. */
    private static String railCardTitle(int hostHeight) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        View bar = new View(activity);
        root.addView(bar, new android.widget.FrameLayout.LayoutParams(60, ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.Gravity.END));
        WindowMenuView card = new WindowMenuView(activity, new ReadingCardView.Style() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 0f; }
            @Override public int ink() { return 0xFFFFFFFF; }
        }, new WindowMenuView.Listener() {
            @Override public void onRow(@NonNull WindowMenu.Row row) { }
            @Override public void onDismiss() { }
        });
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long shell = stack.open(WindowSpec.shell(null));
        View content = root.getRootView();
        content.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(hostHeight, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, 480, hostHeight);
        assertTrue(card.show(bar, new Rect(0, 20, 60, 90), true, WindowMenu.subjectOf(stack, shell, false),
            "Terminal"));
        return String.valueOf(card.title());
    }

    private static void layout(@NonNull View root) {
        View content = root.getRootView();
        content.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, 480, 1600);
    }

    private static List<String> strings(List<CharSequence> labels) {
        List<String> out = new ArrayList<>();
        for (CharSequence label : labels) out.add(label.toString());
        return out;
    }
}
