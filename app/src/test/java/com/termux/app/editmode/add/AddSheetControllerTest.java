package com.termux.app.editmode.add;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.launcher.widget.WidgetAddSource;
import com.termux.app.launcher.widget.WidgetAppGroup;
import com.termux.app.launcher.widget.WidgetPickerAdapter;
import com.termux.app.launcher.widget.WidgetPickerSheetView;
import com.termux.app.launcher.widget.WidgetProviderItem;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.things.AddItem;
import com.termux.app.things.AddTarget;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The one Add sheet through its real view: the Dock's entries whenever some target takes them
 * (placed and replaced through that target), a hold carrying an entry to the target under the
 * finger (the one in front before Home), the pages view's add before the fallback, the Widgets
 * section saying why it is empty, the Add and Replace titles kept while widgets load, and a sheet
 * closed mid-carry letting the target go.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class AddSheetControllerTest {

    private static final AddItem ESC = new AddItem(AddItem.KIND_DOCK, "key:esc", "Esc", null);
    private static final AddItem TAB = new AddItem(AddItem.KIND_DOCK, "key:tab", "Tab", null);
    private static final AddItem APP = new AddItem(AddItem.KIND_APP, "pkg/Main", "Mail", null);

    @Test public void dockEntriesPlaceAndReplaceButtons() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        f.providers.add(dock);

        f.sheet.open(new Thing(ThingIds.DOCK, ThingIds.DOCK, null, "Dock", null), null);
        WidgetPickerSheetView view = f.view();
        assertEquals("a Dock selected opens on its entries", 2, view.list().getAdapter().getItemCount());

        f.sheet.pickForTest(ESC);
        assertEquals(1, dock.placed.size());
        assertNull("a tap adds", dock.replacing.get(0));
        assertEquals(ThingIds.DOCK_ITEM_PREFIX + "key:esc", f.selected.get(0));

        String old = ThingIds.DOCK_ITEM_PREFIX + "old";
        f.sheet.open(null, old);
        assertEquals("replace mode lists the Dock's entries too", 2,
            view.list().getAdapter().getItemCount());
        f.sheet.pickForTest(TAB);
        assertEquals("the pick stands in for the replaced button", old, dock.replacing.get(1));
    }

    /** Arrange's shelf finds the Dock editor though the thing named Dock belongs to edit mode itself. */
    @Test public void theShelfOffersTheDockEntriesWhenEditModeOwnsTheDockThing() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        f.providers.add(dock);
        View shelf = f.sheet.shelf(f.activity);
        ViewGroup flow = (ViewGroup) ((ViewGroup) shelf).getChildAt(0);
        assertTrue("the shelf has tiles", flow.getChildCount() > 0);
    }

    /** A finger that moves past touch slop before the hold fires neither adds nor carries; a tap still adds. */
    @Test public void shelfSwipeBeforeHoldDoesNotAddOrCarry() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        f.providers.add(dock);
        View shelf = f.sheet.shelf(f.activity);
        f.layer.addView(shelf, new FrameLayout.LayoutParams(1000, ViewGroup.LayoutParams.WRAP_CONTENT));
        ViewGroup flow = (ViewGroup) ((ViewGroup) shelf).getChildAt(0);
        flow.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        flow.layout(0, 0, 1000, flow.getMeasuredHeight());
        View tile = flow.getChildAt(0);
        long t = android.os.SystemClock.uptimeMillis();
        float x = tile.getWidth() / 2f;
        float y = tile.getHeight() / 2f;
        tile.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0));
        // Sideways inside a wide tile, past slop, then the hold's time passes.
        tile.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 20, android.view.MotionEvent.ACTION_MOVE,
            x + 0.4f * tile.getWidth(), y, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        tile.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 2100, android.view.MotionEvent.ACTION_UP,
            x + 0.4f * tile.getWidth(), y, 0));
        assertEquals("a swipe adds nothing", 0, dock.placed.size());
        assertEquals("a swipe carries nothing", 0, dock.left + dock.dropped);
        // A plain tap still adds.
        long u = android.os.SystemClock.uptimeMillis();
        tile.dispatchTouchEvent(android.view.MotionEvent.obtain(u, u, android.view.MotionEvent.ACTION_DOWN, x, y, 0));
        tile.dispatchTouchEvent(android.view.MotionEvent.obtain(u, u + 30, android.view.MotionEvent.ACTION_UP, x, y, 0));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals("a tap adds", 1, dock.placed.size());
    }

    /** Each tab names what it searches; Pages has nothing to search and hides the field. */
    @Test public void eachTabHasItsOwnSearchHintAndPagesHasNone() {
        Fixture f = new Fixture();
        f.sheet.open(null, null);
        WidgetPickerSheetView view = f.view();
        ViewGroup chips = view.sectionBar();
        assertEquals(4, chips.getChildCount());
        String[] hints = {f.activity.getString(R.string.add_search_widgets),
            f.activity.getString(R.string.add_search_dock), f.activity.getString(R.string.add_search_apps)};
        for (int i = 0; i < hints.length; i++) {
            chips.getChildAt(i).performClick();
            assertEquals(hints[i], view.searchField().getHint().toString());
            assertEquals(hints[i], view.searchField().getContentDescription().toString());
            assertEquals(View.VISIBLE, ((View) view.searchField().getParent().getParent()).getVisibility());
        }
        chips.getChildAt(3).performClick();
        assertEquals(View.GONE, ((View) view.searchField().getParent().getParent()).getVisibility());
        chips.getChildAt(2).performClick();
        assertEquals(View.VISIBLE, ((View) view.searchField().getParent().getParent()).getVisibility());
    }

    /** A section name shrinks to fit its chip, never cut: no ellipsis, and narrow sides. */
    @Test public void sectionChipsShrinkInsteadOfCutting() {
        Fixture f = new Fixture();
        f.sheet.open(null, null);
        ViewGroup chips = f.view().sectionBar();
        int side = Math.round(8 * f.activity.getResources().getDisplayMetrics().density);
        for (int i = 0; i < chips.getChildCount(); i++) {
            android.widget.TextView chip = (android.widget.TextView) chips.getChildAt(i);
            assertNull("an ellipsis stops the autosizer shrinking", chip.getEllipsize());
            assertEquals(side, chip.getPaddingStart());
            assertEquals(side, chip.getPaddingEnd());
            assertEquals(androidx.core.widget.TextViewCompat.AUTO_SIZE_TEXT_TYPE_UNIFORM,
                androidx.core.widget.TextViewCompat.getAutoSizeTextType(chip));
        }
    }

    @Test public void carryReusesTargetOrderAcrossMoves() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        dock.reach = 100f;
        f.providers.add(dock);
        f.sheet.open(null, null);
        f.sheet.holdForTest(ESC, 50f, 50f);
        int asked = f.providerCalls;
        f.touch(MotionEvent.ACTION_MOVE, 60f, 60f);
        f.touch(MotionEvent.ACTION_MOVE, 500f, 500f);
        assertFalse("off the Dock it let go", dock.over);
        f.touch(MotionEvent.ACTION_MOVE, 70f, 70f);
        assertTrue("back over the Dock", dock.over);
        assertEquals("moves reuse the hold's order", asked, f.providerCalls);
        f.touch(MotionEvent.ACTION_UP, 70f, 70f);
        assertEquals(1, dock.dropped);
    }

    /** A long press on a cap of the Dock table starts the same carry a list row's hold does, from where the finger went down. */
    @Test public void aHoldOnADockTableCapStartsTheCarryAtTheFinger() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        dock.reach = 10_000f;
        f.providers.add(dock);
        f.sheet.open(new Thing(ThingIds.DOCK, ThingIds.DOCK, null, "Dock", null), null);
        androidx.recyclerview.widget.RecyclerView list = f.view().list();
        int width = 1000;
        int height = 1600;
        list.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, width, height);
        View cap = null;
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if ("Esc".contentEquals(String.valueOf(child.getContentDescription()))) cap = child;
        }
        assertNotNull("the Esc cap is in the table", cap);
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 40f, 30f, 0);
        cap.dispatchTouchEvent(down);
        down.recycle();
        assertTrue("a long press on the cap is handled", cap.performLongClick());
        assertEquals("the carry holds the cap's entry", ESC, f.sheet.carriedForTest());
        assertTrue("the Dock is offered the carry", dock.lastX >= 0f);
        assertTrue("from where the finger went down, not from nowhere", dock.lastX > 0f || dock.lastY > 0f);
    }

    @Test public void dockSectionIsEmptyWithoutATargetThatTakesIt() {
        Fixture f = new Fixture();
        f.sheet.open(new Thing(ThingIds.DOCK, ThingIds.DOCK, null, "Dock", null), null);
        assertEquals(0, f.view().list().getAdapter().getItemCount());
        assertEquals(f.activity.getString(R.string.add_nothing_fits), f.view().noticeForTest().toString());
    }

    @Test public void holdCarriesAnEntryToTheTargetUnderTheFinger() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        dock.reach = 100f;
        FakeTarget home = new FakeTarget(ThingIds.WIDGET_PREFIX, AddItem.KIND_APP);
        home.behindOthers = true;
        home.reach = 10_000f;
        // Home registered first: it is still asked after the Dock in front of it.
        f.providers.add(home);
        f.providers.add(dock);
        f.sheet.open(null, null);

        f.sheet.holdForTest(APP, 50f, 50f);
        assertNotNull("the entry is carried", f.sheet.carriedForTest());
        assertTrue(dock.over);
        assertFalse(home.over);
        f.touch(MotionEvent.ACTION_MOVE, 500f, 500f);
        assertTrue("off the Dock, Home has it", home.over);
        assertEquals("and the Dock let go", 1, dock.left);
        f.touch(MotionEvent.ACTION_UP, 500f, 500f);
        assertEquals("dropped on Home", 1, home.dropped);
        assertEquals(0, dock.dropped);
        assertEquals(ThingIds.WIDGET_PREFIX + "pkg/Main", f.selected.get(0));
        assertNull(f.sheet.carriedForTest());
        assertTrue("dock taps placed nothing", dock.placed.isEmpty());
    }

    @Test public void carriesLandWhereTheyAreReleasedOnTheMiniature() {
        Fixture f = new Fixture();
        f.miniature = 0.5f;
        f.pictureBottom = 800f;
        FakeTarget home = new FakeTarget(ThingIds.WIDGET_PREFIX, AddItem.KIND_APP);
        home.behindOthers = true;
        home.reach = 10_000f;
        f.providers.add(home);
        f.sheet.open(null, null);
        f.sheet.holdForTest(APP, 50f, 60f);
        assertEquals("the target hears the desktop's point under the picture's", 100f, home.lastX, 0f);
        f.touch(MotionEvent.ACTION_MOVE, 300f, 400f);
        assertEquals(600f, home.lastX, 0f);
        f.touch(MotionEvent.ACTION_UP, 300f, 400f);
        assertEquals("dropped where it was released on the picture", 1, home.dropped);

        // Released off the picture: nothing is placed.
        f.sheet.open(null, null);
        f.sheet.holdForTest(APP, 50f, 60f);
        f.touch(MotionEvent.ACTION_MOVE, 300f, 900f);
        f.touch(MotionEvent.ACTION_UP, 300f, 900f);
        assertEquals("a release off the picture places nothing", 1, home.dropped);
    }

    @Test public void closingDuringCarryCancelsHomeDrag() {
        Fixture f = new Fixture();
        FakeTarget home = new FakeTarget(ThingIds.WIDGET_PREFIX, AddItem.KIND_APP);
        home.behindOthers = true;
        home.reach = 10_000f;
        f.providers.add(home);
        f.sheet.open(null, null);
        f.sheet.holdForTest(APP, 50f, 50f);
        assertTrue(home.over);
        f.sheet.close();
        assertEquals("the carry's target let go", 1, home.left);
        assertEquals(0, home.dropped);

        // The view's own carry (a widget lifted onto the pane) is cancelled the same way.
        WidgetPickerSheetView view = f.view();
        List<Integer> seen = new ArrayList<>();
        view.open();
        view.forwardCarryTo(event -> seen.add(event.getActionMasked()));
        view.closeImmediate();
        assertEquals(Collections.singletonList(MotionEvent.ACTION_CANCEL), seen);
    }

    @Test public void pagesGoThroughThePagesViewWhenItIsThere() {
        Fixture f = new Fixture();
        FakeTarget fallback = new FakeTarget("page:", AddItem.KIND_PAGE);
        f.sheet.addTarget(fallback);
        AddItem home = new AddItem(AddItem.KIND_PAGE, AddSheetPolicy.PAGE_HOME, "Home page", null);
        f.sheet.open(null, null);
        f.sheet.pickForTest(home);
        assertEquals("without the pages view, the fallback adds", 1, fallback.placed.size());

        FakeTarget pages = new FakeTarget("page:", AddItem.KIND_PAGE);
        f.sheet.setPagesTarget(pages);
        f.sheet.open(null, null);
        f.sheet.pickForTest(home);
        assertEquals("the pages view adds", 1, pages.placed.size());
        assertEquals(1, fallback.placed.size());
    }

    @Test public void widgetSearchAndReplacementExplainEmptyResults() {
        Fixture f = new Fixture();
        FakeWidgets widgets = new FakeWidgets();
        f.widgets = widgets;
        f.sheet.open(null, null);
        WidgetPickerSheetView view = f.view();
        assertEquals("", view.noticeForTest().toString());

        view.searchField().setText("zzzz");
        assertEquals(f.activity.getString(R.string.widget_picker_no_matches),
            view.noticeForTest().toString());
        view.searchField().setText("");
        assertEquals("", view.noticeForTest().toString());

        widgets.fits = false;
        f.sheet.open(null, ThingIds.widget(7));
        assertEquals("no widget fits the replaced one's place",
            f.activity.getString(R.string.add_nothing_fits), view.noticeForTest().toString());
    }

    @Test public void widgetLoadingPreservesAddAndReplaceTitles() {
        Fixture f = new Fixture();
        FakeWidgets widgets = new FakeWidgets();
        widgets.hold = true;
        f.widgets = widgets;
        f.sheet.open(null, null);
        assertEquals(f.activity.getString(R.string.add_sheet_title), f.view().titleForTest().toString());
        f.sheet.open(null, ThingIds.widget(7));
        assertEquals(f.activity.getString(R.string.add_sheet_replace_title),
            f.view().titleForTest().toString());
        widgets.release();
        assertEquals(f.activity.getString(R.string.add_sheet_replace_title),
            f.view().titleForTest().toString());
    }

    // ------------------------------------------------------------------ fixtures

    /** A provider that takes some kinds, places them under {@code prefix + key}, and takes carries within {@code reach}. */
    private static final class FakeTarget implements ThingProvider, AddTarget {
        final String prefix;
        final List<String> kinds = new ArrayList<>();
        final List<AddItem> placed = new ArrayList<>();
        final List<String> replacing = new ArrayList<>();
        float reach;
        boolean behindOthers;
        boolean over;
        int left;
        int dropped;

        FakeTarget(String prefix, String... kinds) {
            this.prefix = prefix;
            Collections.addAll(this.kinds, kinds);
        }

        @Nullable @Override public Thing hitTest(float x, float y) { return null; }

        @Override public void things(@NonNull List<Thing> out) { }

        @Override public boolean canPlace(@NonNull AddItem item, @Nullable String replacing) {
            return kinds.contains(item.kind);
        }

        @Nullable @Override public String place(@NonNull AddItem item, @Nullable String replacing) {
            placed.add(item);
            this.replacing.add(replacing);
            return prefix + item.key;
        }

        float lastX = -1f;
        float lastY = -1f;

        @Override public boolean carryOver(@NonNull AddItem item, float rawX, float rawY) {
            lastX = rawX;
            lastY = rawY;
            over = rawX < reach && rawY < reach;
            return over;
        }

        @Nullable @Override public String dropAt(@NonNull AddItem item, float rawX, float rawY) {
            dropped++;
            over = false;
            return prefix + item.key;
        }

        @Override public void carryLeft(@NonNull AddItem item) {
            left++;
            over = false;
        }

        @Override public boolean behind() { return behindOthers; }
    }

    /** One app with one widget; {@link #fits} says whether it fits, {@link #hold} keeps it loading. */
    private static final class FakeWidgets implements WidgetAddSource {
        boolean fits = true;
        boolean hold;
        @Nullable private Catalog waiting;

        void release() {
            Catalog out = waiting;
            waiting = null;
            if (out != null) out.onGroups(groups());
        }

        @NonNull private static List<WidgetAppGroup> groups() {
            WidgetProviderItem clock = WidgetProviderItem.builtin(0L, "clock", "Clock", 2, 1, 1, 1, true);
            return Collections.singletonList(new WidgetAppGroup(0L, "com.termux", "Termux", null,
                Collections.singletonList(clock)));
        }

        @Override public void loadCatalog(@Nullable String replacing, @NonNull Catalog out) {
            if (hold) {
                waiting = out;
                return;
            }
            out.onGroups(groups());
        }

        @Override public void cancelCatalog() { }

        @Override public boolean fits(@NonNull WidgetProviderItem item, @Nullable String replacing) {
            return fits;
        }

        @NonNull @Override public WidgetPickerAdapter.PreviewLoader previews() {
            return new WidgetPickerAdapter.PreviewLoader() {
                @Override public void loadPreview(@NonNull WidgetProviderItem item,
                        @NonNull com.termux.app.launcher.widget.WidgetProviderCatalogLoader.PreviewCallback callback) { }

                @Override public void releasePreviews() { }
            };
        }

        @Override public boolean canCarry() { return false; }

        @Override public boolean beginCarry(@NonNull WidgetProviderItem item, @NonNull View card,
                                            float rawX, float rawY) {
            return false;
        }

        @NonNull @Override public View carryTarget() {
            throw new UnsupportedOperationException();
        }
    }

    private static final class Fixture {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final FrameLayout layer;
        final List<ThingProvider> providers = new ArrayList<>();
        /** How many times the sheet asked for the providers. */
        int providerCalls;
        final List<String> selected = new ArrayList<>();
        @Nullable WidgetAddSource widgets;
        final AddSheetController sheet;
        /** Edit mode's miniature as the host maps it: a scale about the origin, and its bottom on screen. */
        float miniature = 1f;
        float pictureBottom = Float.MAX_VALUE;

        Fixture() {
            activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            layer = new FrameLayout(activity);
            activity.setContentView(layer);
            sheet = new AddSheetController(new AddSheetController.Host() {
                @NonNull @Override public Context context() { return activity; }
                @Nullable @Override public ViewGroup layer() { return layer; }
                @Nullable @Override public EditSurfaceLook.Glass glass() { return null; }
                @Nullable @Override public WidgetAddSource widgets() { return widgets; }
                @NonNull @Override public List<AddItem> dockItems() {
                    List<AddItem> out = new ArrayList<>();
                    out.add(ESC);
                    out.add(TAB);
                    return out;
                }
                @NonNull @Override public List<AddItem> apps() { return Collections.singletonList(APP); }
                @Nullable @Override public Drawable iconOf(@NonNull AddItem item) { return null; }
                @NonNull @Override public List<ThingProvider> providers() {
                    providerCalls++;
                    return providers;
                }
                @Nullable @Override public ThingProvider providerOf(@Nullable String thingId) {
                    if (thingId == null) return null;
                    for (ThingProvider provider : providers) {
                        if (thingId.startsWith(((FakeTarget) provider).prefix)) return provider;
                    }
                    return null;
                }
                @Override public void select(@NonNull String thingId) { selected.add(thingId); }
                @Override public void searchFocus(@Nullable View editor) { }
                @Override public void listenLook(@Nullable Runnable changed) { }
                @Override public boolean toDesktop(float rawX, float rawY, @NonNull float[] out) {
                    out[0] = rawX / miniature;
                    out[1] = rawY / miniature;
                    return rawY < pictureBottom;
                }
            });
        }

        @NonNull WidgetPickerSheetView view() {
            WidgetPickerSheetView view = sheet.viewForTest();
            assertNotNull(view);
            return view;
        }

        void touch(int action, float x, float y) {
            long now = SystemClock.uptimeMillis();
            MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
            view().dispatchTouchEvent(event);
            event.recycle();
        }
    }
}
