package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayoutText;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.page.PaneKind;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A row of several lines at the side, where its lines are lanes beside each other. The office emulator,
 * 1 January: the Assistant item pulled two lines tall, Search and Keyboard moved into the line that opened
 * beside it, and with the phone on its side both lay over the app icons.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w800dp-h400dp-mdpi")
public class SideDockLanesTest {

    /** Every item that is no button. */
    private static final List<String> BLOCKS = Arrays.asList("apps", "frequent", "az", "chip", "marks", "cpu", "memory", "gpu",
        "battery", "weather", "notifications", "text_size", "clock", "media", "assistant:model");

    private Activity activity;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
    }

    /** The Dock of one row, its lines as the settings file writes them, down the side in {@code height} px. */
    @NonNull
    private ControlBarView side(boolean home, int height, float scale, @NonNull String... lines) {
        DockLayouts shipped = DockLayoutDefaults.shipped(true, false, false);
        Map<String, String> text = new LinkedHashMap<>();
        for (Map.Entry<String, String> line : DockLayoutText.format(shipped).entrySet())
            if (!line.getKey().startsWith(home ? "bar.home." : "bar.terminal.")) text.put(line.getKey(), line.getValue());
        String row = home ? "bar.home.row.1" : "bar.terminal.row.1";
        text.put(row, lines[0]);
        for (int i = 1; i < lines.length; i++) text.put(row + ".line." + (i + 1), lines[i]);
        text.put(row + ".show", "always, every page");
        DockLayoutText.Result read = DockLayoutText.parse(text, shipped, null);
        assertTrue(Arrays.toString(lines) + ": " + read.problems(), read.problems().isEmpty());
        DockLayout layout = read.layouts().of(home ? DockLayoutKind.HOME : DockLayoutKind.TERMINAL);

        ControlBarView view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) {}
            @Override public void onTool(@NonNull ControlBarTool tool) {}
            @Override public void onPinnedApp(int index) {}
        });
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 5; i++) apps.add(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App " + i, "app" + i));
        view.setPinnedApps(apps);
        view.setRows(ControlBarRows.of(home ? ControlBarFront.home(3, 0) : ControlBarFront.workspace(1, PaneKind.SHELL,
            Arrays.asList(new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.SHELL)), 1)));
        view.setForm(ControlBarForm.RAIL);
        view.setRailScale(scale);
        view.setButtonRows(DockButtonRows.of(layout, home ? ControlBarPlacement.Place.HOME : ControlBarPlacement.Place.WORKSPACE));
        int width = Math.round(view.railDp(false));
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
        return view;
    }

    /** What stands on {@code view}, each by a name. */
    @NonNull
    private static Map<String, RectF> pieces(@NonNull ControlBarView view) {
        Map<String, RectF> out = new LinkedHashMap<>();
        for (int i = 0; i < view.mPinnedCells.size(); i++) out.put("app " + i, view.mPinnedCells.get(i));
        for (int i = 0; i < view.mFrequent.cells.size(); i++) out.put("frequent app " + i, view.mFrequent.cells.get(i));
        for (int i = 0; i < view.mToolCells.size(); i++) out.put("tool " + i, view.mToolCells.get(i));
        for (int i = 0; i < view.mButtonCells.size(); i++) out.put("button " + i, view.mButtonCells.get(i));
        for (int i = 0; i < view.mStatusItems.count(); i++) out.put(view.mStatusItems.get(i).block.toString(), view.mStatusItems.get(i).rect);
        // Where the marks are longer than their room, they are cut at its end and scroll. A Workspace's stand in its place chip.
        RectF status = new RectF();
        view.statusBounds(status);
        for (int i = 0; i < view.mStrip.count(); i++) {
            RectF mark = new RectF(view.markCell(i));
            if (!view.mBadge.contains(mark.centerX(), mark.centerY()) && mark.intersect(status)) out.put("mark " + i, mark);
        }
        if (!view.mBadge.isEmpty()) out.put("place", view.mBadge);
        if (!view.azItem().isEmpty()) out.put("letters", view.azItem());
        return out;
    }

    /** Nothing lies over anything else, and nothing past the Dock's sides. */
    private static void assertApart(@NonNull String what, @NonNull ControlBarView view) {
        List<Map.Entry<String, RectF>> pieces = new ArrayList<>(pieces(view).entrySet());
        for (int i = 0; i < pieces.size(); i++) {
            RectF one = new RectF(pieces.get(i).getValue());
            assertTrue(what + ": " + pieces.get(i) + " in " + view.getWidth(), one.left >= -0.5f && one.right <= view.getWidth() + 0.5f);
            // Rounded to whole px, two neighbours may share one.
            one.inset(1f, 1f);
            for (int j = i + 1; j < pieces.size(); j++) {
                assertFalse(what + ": " + pieces.get(i) + " over " + pieces.get(j), RectF.intersects(one, pieces.get(j).getValue()));
            }
        }
    }

    @Test public void theButtonsBesideATallAssistantStandBesideTheApps() {
        ControlBarView view = side(true, 380, 1f, "apps*70% assistant:status*30%x2", "search*35% keyboard*35%");
        assertEquals("five apps", 5, view.mPinnedCells.size());
        assertEquals("Search and Keyboard", 2, view.mToolCells.size() + view.mButtonCells.size());
        assertApart("the developer's layout", view);
        RectF tall = view.mStatusItems.get(0).rect;
        for (RectF app : view.mPinnedCells) assertTrue("the upright row's first line is the first lane", app.centerX() < tall.centerX() - 10f);
        for (RectF tool : view.mToolCells) assertTrue("its second the next", tool.centerX() > tall.centerX() + 10f);
    }

    @Test public void whateverStandsBesideATallItemHasAPlaceOfItsOwn() {
        for (boolean home : new boolean[] {true, false}) {
            for (int height : new int[] {380, 150}) {
                for (float scale : new float[] {1f, 0.6f, 1.3f}) {
                    for (String block : BLOCKS) {
                        String where = (home ? "Home, " : "Workspace, ") + height + " px at " + scale + ", " + block;
                        assertApart(where, side(home, height, scale, block + "*70% assistant:status*30%x2", "search*35% keyboard*35%"));
                        assertApart(where + " under the buttons", side(home, height, scale, "search*35% keyboard*35% assistant:status*30%x2", block + "*70%"));
                        assertApart(where + ", three lines", side(home, height, scale, "search*35% keyboard*35% assistant:status*30%x3",
                            block + "*70%", "esc*35% tab*35%"));
                    }
                }
            }
        }
    }

    @Test public void twoItemsThatAreNoButtonsStandBesideEachOtherToo() {
        for (String one : BLOCKS) {
            for (String other : BLOCKS) {
                if (one.equals(other)) continue;
                assertApart(one + " and " + other, side(true, 380, 1f, one + "*60% assistant:status*40%x2", other + "*60%"));
            }
        }
    }

    /** A line left empty beside it, as the tall item alone makes: the apps stand where they stood, in the middle. */
    @Test public void withNothingBesideItAnItemStandsInTheMiddle() {
        ControlBarView view = side(true, 380, 1f, "apps*40% clock*30% assistant:status*30%x2", "");
        RectF tall = view.mStatusItems.get(1).rect;
        for (RectF app : view.mPinnedCells) assertEquals(tall.centerX(), app.centerX(), 0.5f);
        assertEquals("the clock is as wide as the column", tall.width(), view.mStatusItems.get(0).rect.width(), 0.5f);

        view = side(true, 380, 1f, "apps*40% clock*30% assistant:status*30%x2", ".*40% search*30%");
        for (RectF app : view.mPinnedCells) assertEquals("Search is beside the clock, not the apps", tall.centerX(), app.centerX(), 0.5f);
        assertEquals("the clock has one lane of two", tall.width() / 2f, view.mStatusItems.get(0).rect.width(), 0.5f);
    }

    /** A group's plate stands in its own lanes, so what it holds stands on it, whatever is beside one or none of them. */
    @Test public void whatAGroupHoldsStandsOnItsPlate() {
        for (String under : new String[] {"", ".*60% keyboard*20%", ".*80% keyboard*20%", ".*60% keyboard*40%"}) {
            for (String group : new String[] {"search*20% weather*20%", "battery*20% clock*20%"}) {
                ControlBarView view = side(true, 380, 1f, "chip*30% assistant:status*30%x2 (" + group + ")", under);
                String what = group + " over " + under;
                assertApart(what, view);
                assertEquals(what, 1, view.mButtonPills.size());
                RectF plate = new RectF(view.mButtonPills.get(0));
                assertTrue(what + ": one lane of two", plate.width() < view.getWidth() * 0.6f);
                plate.inset(-0.5f, -0.5f);
                int on = 0;
                for (int i = 0; i < view.mStatusItems.count(); i++) {
                    RectF item = view.mStatusItems.get(i).rect;
                    if (item.centerY() < plate.top || item.centerY() > plate.bottom) continue;
                    assertTrue(what + ": " + view.mStatusItems.get(i).block + " " + item + " on " + plate, item.left >= plate.left && item.right <= plate.right);
                    on++;
                }
                assertEquals(what, group.startsWith("search") ? 1 : 2, on);
            }
        }
    }

    /** A group as wide as the column leaves an item with nothing beside it in the middle of it, as the column does. */
    @Test public void inAGroupAcrossTheColumnAnItemStandsInTheMiddle() {
        ControlBarView view = side(true, 380, 1f, "assistant:status*30%x2 (clock*35% battery*35%)x2", ".*65% search*35%");
        RectF plate = view.mButtonPills.get(0);
        for (int i = 0; i < view.mStatusItems.count(); i++) {
            RectF item = view.mStatusItems.get(i).rect;
            switch (view.mStatusItems.get(i).block) {
                case CLOCK: assertEquals(plate.centerX(), item.centerX(), 1f); break;
                case BATTERY: assertTrue("Search is beside it", item.right <= plate.centerX() + 1f); break;
                default: break;
            }
        }
        assertApart("a group across the column", view);
    }
}
