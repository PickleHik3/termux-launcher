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

import com.termux.app.chrome.surface.PhysicalSurfaceDrawable;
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

/** The window card on screen (#496): its header, state tiles, actions and Send to chips, and where it stands. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WindowMenuViewTest {

    private static WindowMenuView card(Activity activity, List<String> chosen) {
        return new WindowMenuView(activity, new ReadingCardView.Style() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public float cornerRadiusPx() { return 0f; }
            @Override public int ink() { return 0xFFFFFFFF; }
        }, new WindowMenuView.Listener() {
            @Override public void onRow(@NonNull WindowMenu.Row row) { chosen.add(row.toString()); }
            @Override public void onDismiss() { chosen.add("dismiss"); }
        });
    }

    /** Workspace 1 holding a shell and a Linux app, with Workspace 2 holding one more. */
    private static TilingStack threeWindows() {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        stack.open(WindowSpec.shell(null));
        stack.open(WindowSpec.linuxApp("org.example", "App"));
        stack.moveWindow(stack.open(WindowSpec.shell(null)), Place.workspace(2));
        return stack;
    }

    @Test public void theCardShowsTheNameTheStatesTheActionsAndSendTo() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        List<String> chosen = new ArrayList<>();
        WindowMenuView card = card(activity, chosen);
        TilingStack stack = threeWindows();

        // No sheets layer here: the card fills its parts and stays off screen.
        card.showBelow(new View(activity), new Rect(), WindowMenu.subjectOf(stack, 1, false), "Terminal 1");

        assertEquals("Terminal 1", String.valueOf(card.title()));
        assertEquals("exactly one tile lit: the window's state",
            Arrays.asList("Tiled:true", "Maximised:false", "Floating:false", "Full screen:false"), card.stateTiles());
        assertEquals(Arrays.asList("Split beside", "Split below", "Minimise", "Pin to all"), card.actionLabels());
        assertEquals(Arrays.asList("Workspace 1, the window is here", "Send to Workspace 2", "Send to Home",
            "Send to New Workspace"), card.chipLabels());
        assertEquals("the chip for the Workspace it is in takes no tap",
            Arrays.asList(false, true, true, true), card.chipsEnabled());
    }

    @Test public void eachPartReportsWhatItDoes() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        List<String> chosen = new ArrayList<>();
        WindowMenuView card = card(activity, chosen);
        TilingStack stack = threeWindows();
        card.showBelow(new View(activity), new Rect(), WindowMenu.subjectOf(stack, 1, false), "Terminal 1");

        card.clickState(2);
        card.clickAction(0);
        card.clickChip(0);
        card.clickChip(1);
        card.clickRename();
        card.clickClose();

        assertEquals("the own Workspace's chip did nothing", Arrays.asList("STATE FLOATING", "SPLIT_BESIDE",
            "MOVE Workspace 2", "RENAME", "CLOSE"), chosen);
    }

    @Test public void aFloatsCardLightsFloatingAndQuietsTheSplits() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        List<String> chosen = new ArrayList<>();
        WindowMenuView card = card(activity, chosen);
        TilingStack stack = threeWindows();
        stack.setFloat(2, true);

        card.showBelow(new View(activity), new Rect(), WindowMenu.subjectOf(stack, 2, true), "App");

        assertEquals(Arrays.asList("Tiled:false", "Maximised:false", "Floating:true", "Full screen:false"),
            card.stateTiles());
        assertEquals(Arrays.asList("Split beside", "Split below", "Minimise", "Pin to all", "Scale"),
            card.actionLabels());
        assertEquals(Arrays.asList(false, false, true, true, true), card.actionsEnabled());
        card.clickAction(0);
        assertEquals("a quiet action takes no tap", new ArrayList<String>(), chosen);
    }

    @Test public void theCardWearsThePhysicalSurface() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        WindowMenuView card = card(activity, new ArrayList<>());
        card.showBelow(new View(activity), new Rect(), WindowMenu.subjectOf(threeWindows(), 1, false), "Terminal");

        View surface = ((ViewGroup) card.getChildAt(0)).getChildAt(0);
        assertTrue(surface.getBackground() instanceof PhysicalSurfaceDrawable);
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
        WindowMenuView card = card(activity, new ArrayList<>());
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
        // The surface ends where the shadow's room under it starts.
        View surface = ((ViewGroup) face).getChildAt(0);
        int surfaceBottom = cardAt[1] + face.getHeight() - surface.getPaddingBottom()
            + Math.round(WindowCardLayout.PAD_DP * activity.getResources().getDisplayMetrics().density);
        assertTrue("the card ends above the bar: " + surfaceBottom + " > " + barAt[1], surfaceBottom <= barAt[1]);
    }

    @Test public void aRailCardKeepsItsNameOnAShortScreen() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        android.widget.FrameLayout root = new android.widget.FrameLayout(activity);
        activity.setContentView(root);
        View bar = new View(activity);
        root.addView(bar, new android.widget.FrameLayout.LayoutParams(60, ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.Gravity.END));
        WindowMenuView card = card(activity, new ArrayList<>());
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        long shell = stack.open(WindowSpec.shell(null));
        View content = root.getRootView();
        content.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, 480, 300);

        assertTrue(card.show(bar, new Rect(0, 20, 60, 90), true, WindowMenu.subjectOf(stack, shell, false),
            "Terminal"));
        assertEquals("the header carries Close, so it never goes", "Terminal", String.valueOf(card.title()));
    }

    private static void layout(@NonNull View root) {
        View content = root.getRootView();
        content.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, 480, 1600);
    }
}
