package com.termux.app;

import android.app.Application;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.termux.R;
import com.termux.app.dock.DockLayout;
import com.termux.app.dock.DockLayoutPolicy;
import com.termux.app.launcher.drawer.DockRailScrollView;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.app.place.Element;
import com.termux.app.place.PlaceLayout;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.Slot;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

/**
 * #146's second emulator round, measured against the real {@code activity_termux.xml} and the
 * activity's own rail sync: a landscape rail of 10 pins, in a band that holds four and a bit slots.
 * At the end of its scroll the last pin has to end inside the viewport.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class, qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TermuxActivityRailScrollEndTest {

    private static final int SCREEN_WIDTH = 2400;
    private static final int PINS = 10;
    /** A terminal frame inset of the order the phone draws, padding the side stacks. */
    private static final int FRAME_INSET = 26;

    /** The scene a test reads: the rail's scroll and its column, laid out. */
    private static final class Scene {
        TermuxActivity activity;
        DockRailScrollView scroll;
        SuggestionBarView column;
        int slot;
    }

    private static PlaceLayout railOnTheLeft() {
        Map<Element, Slot> slots = new EnumMap<>(Element.class);
        for (Element element : Element.values()) {
            slots.put(element, Slot.on(element == Element.APPS ? Edge.LEFT : Edge.BOTTOM, element));
        }
        slots.put(Element.STATUS, Slot.on(Edge.TOP, Element.STATUS));
        return new PlaceLayout(slots, PlaceLayout.KeyboardMode.RESIZE,
            PlaceLayout.KeyboardForm.DOCKED, 4, 4);
    }

    private static void layOut(TermuxActivity activity, int height) {
        LinearLayout column = activity.findViewById(R.id.terminal_content_column);
        column.measure(View.MeasureSpec.makeMeasureSpec(SCREEN_WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        column.layout(0, 0, SCREEN_WIDTH, height);
    }

    /**
     * The bar lent to the dock first, as the activity sets it up, then stood on the left edge by
     * the activity's own sync, in a band of four slots and six tenths of one.
     */
    private Scene railInItsHost() {
        TermuxActivity activity = Robolectric.buildActivity(TermuxActivity.class).get();
        activity.setContentView(R.layout.activity_termux);
        SuggestionBarView bar = new SuggestionBarView(activity, null);
        bar.setDockIconSizePx(Math.round(24f * bar.getResources().getDisplayMetrics().density));
        List<LauncherAppEntry> apps = new ArrayList<>();
        for (int i = 0; i < PINS; i++) {
            apps.add(new LauncherAppEntry(new AppRef("com.example.app" + i, "Main"),
                "App " + i, null));
        }
        Map<String, LauncherAppEntry> cache = ReflectionHelpers.getField(bar, "resolvedRefCache");
        List<PinnedItem> pinned = new ArrayList<>();
        for (int i = 0; i < apps.size(); i++) {
            cache.put(apps.get(i).appRef.stableId(), apps.get(i));
            pinned.add(new PinnedAppItem(apps.get(i).appRef));
        }
        ReflectionHelpers.setField(bar, "pinnedItems", pinned);
        ReflectionHelpers.setField(bar, "allApps", new ArrayList<>(apps));
        bar.setMaxButtonCount(PINS);
        ViewGroup plank = activity.findViewById(R.id.apps_bar_plank_layer);
        plank.addView(bar, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ReflectionHelpers.setField(activity, "mSuggestionBarView", bar);
        activity.wirePageTicks();

        PlaceLayout layout = railOnTheLeft();
        activity.applyEdgeStacks(layout);
        activity.syncPinnedAppsHost(layout);
        activity.applySideStackFrameInset(FRAME_INSET);
        DockLayout dock = activity.dockLayoutFor(layout);
        bar.setDockRailSizePx(dock.railIconSizePx, dock.railSlotLengthPx);

        Scene scene = new Scene();
        scene.scroll = activity.findViewById(R.id.place_apps_bar_scroll);
        scene.column = bar;
        scene.activity = activity;
        scene.slot = dock.railSlotLengthPx;
        View host = activity.findViewById(R.id.place_apps_bar_host);

        // The band's inside four slots and six tenths: the length the emulator's band held.
        int height = 1080;
        layOut(activity, height);
        int inside = host.getHeight() - scene.scroll.getPaddingTop()
            - scene.scroll.getPaddingBottom();
        height += (4 * scene.slot + (6 * scene.slot) / 10) - inside;
        layOut(activity, height);
        bar.reloadWithInput("", null);
        layOut(activity, height);
        return scene;
    }

    private static int viewportPx(DockRailScrollView scroll) {
        return scroll.getHeight() - scroll.getPaddingTop() - scroll.getPaddingBottom();
    }

    @Test
    public void theLastPinEndsInsideTheViewportAtTheEndOfTheScroll() {
        Scene scene = railInItsHost();
        DockRailScrollView scroll = scene.scroll;
        SuggestionBarView column = scene.column;
        int slot = scene.slot;

        assertSame("the column is the scroll's one child", column, scroll.getChildAt(0));
        assertEquals("every pin", PINS, column.getChildCount());
        assertEquals("the column is every slot it holds",
            DockLayoutPolicy.railContentLengthPx(PINS, slot), column.getHeight());
        View last = column.getChildAt(column.getChildCount() - 1);
        assertEquals("and its last slot ends where the column does", column.getHeight(),
            last.getBottom());
        assertEquals("the viewport stands the four whole slots the band holds", 4 * slot,
            viewportPx(scroll));

        scroll.scrollTo(0, Integer.MAX_VALUE / 2);
        assertEquals("the scroll travels the six slots it does not show", 6 * slot,
            scroll.getScrollY());
        // In the scroll's own coordinates, where its draw clips: the last slot's bottom is the
        // viewport's, so the last app is whole, and nothing is left below it.
        int lastBottom = scroll.getPaddingTop() + last.getBottom() - scroll.getScrollY();
        assertEquals("the last pin ends at the viewport's end",
            scroll.getHeight() - scroll.getPaddingBottom(), lastBottom);
        int firstShownTop = scroll.getPaddingTop()
            + column.getChildAt(column.getChildCount() - 4).getTop() - scroll.getScrollY();
        assertEquals("and the top of the viewport is a slot's top, not one cut across",
            scroll.getPaddingTop(), firstShownTop);
    }
}
