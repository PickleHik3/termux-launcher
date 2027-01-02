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
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The one Add sheet through its real view: the Dock's entries whenever some target takes them
 * (placed and replaced through that target), a hold carrying an entry to the target under the
 * finger (the one in front before Home), the pages' own add before the fallback, the Widgets
 * section saying why it is empty, the Add and Replace titles kept while widgets load, and a sheet
 * closed mid-carry letting the target go.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class AddSheetControllerTest {

    private static final AddItem ESC = new AddItem(AddItem.KIND_DOCK, "key:esc", "Esc", null);
    private static final AddItem TAB = new AddItem(AddItem.KIND_DOCK, "key:tab", "Tab", null);
    private static final AddItem APP = new AddItem(AddItem.KIND_APP, "pkg/Main", "Mail", null);

    /** Two actions may differ only in their last word, as the panes' Workspaces do: a tile shows its whole name. */
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void aTileShowsItsWholeName() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        ViewGroup tile = DockShelfFlow.tile(activity, activity.getDrawable(R.drawable.ic_rl_edit),
            "Envoyer le panneau au Workspace 12");
        int width = Math.round(78 * activity.getResources().getDisplayMetrics().density);
        tile.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        android.text.Layout name = ((android.widget.TextView) tile.getChildAt(1)).getLayout();
        int last = name.getLineCount() - 1;
        assertTrue("more than two lines of words", last >= 2);
        assertEquals(0, name.getEllipsisCount(last));
    }

    /** An item this phone cannot use is no offer; a search finds it greyed, and a tap tells why instead of placing it. */
    @Test public void anUnavailableTileIsGreyAndATapPlacesNothing() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        dock.unavailableKey = ESC.key;
        f.providers.add(dock);
        View shelf = f.sheet.shelf(f.activity);
        assertNull(tile(f, ESC.label));
        java.util.Objects.requireNonNull(editor(shelf)).setText("esc");
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        ViewGroup flow = f.sheet.shelfFlowForTest();
        View grey = null;
        for (int i = 0; i < flow.getChildCount(); i++) {
            CharSequence said = flow.getChildAt(i).getContentDescription();
            if (said != null && said.toString().startsWith(ESC.label)) grey = flow.getChildAt(i);
        }
        assertNotNull(grey);
        assertEquals(com.termux.app.editmode.add.DockShelfFlow.STANDS_ALPHA, grey.getAlpha(), 0.001f);
        assertTrue(grey.getContentDescription().toString().contains("Needs something"));
        grey.performClick();
        assertEquals("a tap places nothing", 0, dock.placed.size());
        assertEquals(Collections.singletonList("Needs something this phone lacks"), f.notices);
    }

    /** A search that finds nothing says so, the cross empties it, and what ends the list is told to step aside. */
    @Test public void aSearchThatFindsNothingSaysSoAndIsClearedByItsCross() {
        Fixture f = new Fixture();
        f.providers.add(new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP));
        View shelf = f.sheet.shelf(f.activity);
        List<Boolean> searching = new ArrayList<>();
        f.sheet.onShelfSearching(() -> searching.add(f.sheet.shelfSearching()));
        android.widget.EditText field = java.util.Objects.requireNonNull(editor(shelf));
        com.google.android.material.textfield.TextInputLayout bar = bar(field);
        assertFalse("nothing to clear", bar.isEndIconVisible());

        field.setText("paste");
        field.setText("pastezzz");

        assertFalse(field.hasFocus());
        assertTrue("it stays with the keyboard down", bar.isEndIconVisible());
        ViewGroup flow = f.sheet.shelfFlowForTest();
        assertEquals(1, flow.getChildCount());
        assertEquals(f.activity.getString(R.string.dock_shelf_no_matches, "pastezzz"),
            ((android.widget.TextView) flow.getChildAt(0)).getText().toString());

        bar.findViewById(com.google.android.material.R.id.text_input_end_icon).performClick();

        assertEquals("", field.getText().toString());
        assertFalse(bar.isEndIconVisible());
        assertNotNull("the whole list again", tile(f, ESC.label));
        assertEquals("told at its start and its end alone", java.util.Arrays.asList(true, false), searching);

        field.setText("esc");
        f.sheet.clearShelfSearch();
        assertFalse(f.sheet.shelfSearching());
        assertNotNull(tile(f, TAB.label));
    }

    @NonNull
    private static com.google.android.material.textfield.TextInputLayout bar(@NonNull View field) {
        android.view.ViewParent at = field.getParent();
        while (!(at instanceof com.google.android.material.textfield.TextInputLayout)) at = at.getParent();
        return (com.google.android.material.textfield.TextInputLayout) at;
    }

    /** What may not go in again keeps its place in the list, greyed: a tap or a hold adds nothing, and shows where it is. */
    @Test public void whatMayNotGoInAgainStaysGreyedInItsPlace() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        dock.standsKey = ESC.key;
        f.providers.add(dock);
        f.sheet.shelf(f.activity);
        assertEquals(1f, tile(f, TAB.label).getAlpha(), 0.001f);
        View found = tile(f, ESC.label);
        assertNotNull(found);
        assertEquals(DockShelfFlow.STANDS_ALPHA, found.getAlpha(), 0.001f);
        found.performClick();
        found.performLongClick();
        assertEquals(0, dock.placed.size());
        assertNull(f.sheet.carriedForTest());
        assertEquals(ESC.key, dock.shown);
        assertEquals(f.activity.getString(R.string.dock_shelf_stands, ESC.label), found.getContentDescription());
    }

    /** A widget is shown as the Dock draws it and lifts from where it is held: nothing jumps to the finger. */
    @Test public void aWidgetLiftsFromWhereItIsHeldAndLandsByItsMiddle() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        dock.reach = 5000f;
        dock.picture = new android.graphics.Picture();
        dock.picture.beginRecording(100, 60);
        dock.picture.endRecording();
        f.providers.add(dock);
        View shelf = f.sheet.shelf(f.activity);
        f.layer.addView(shelf, new FrameLayout.LayoutParams(800, ViewGroup.LayoutParams.WRAP_CONTENT));
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        DockShelfFlow.WidgetTile widget = (DockShelfFlow.WidgetTile) tile(f, ESC.label);
        assertNotNull(widget);
        // The tile is as wide as its columns; the widget stands in its middle.
        assertTrue(widget.face.getWidth() > 100);
        int[] at = new int[2];
        widget.face.getLocationOnScreen(at);
        at[0] += (widget.face.getWidth() - 100) / 2;
        f.sheet.shelfHoldForTest(shelf, ESC, at[0] + 20f, at[1] + 10f);
        assertEquals("the Dock is asked about its middle", at[0] + 50f, dock.lastX, 1f);
        View ghost = f.layer.getChildAt(f.layer.getChildCount() - 1);
        int[] layer = new int[2];
        f.layer.getLocationOnScreen(layer);
        assertEquals("it has not moved yet", at[0] - layer[0], ghost.getTranslationX(), 1f);
        assertEquals(at[1] - layer[1], ghost.getTranslationY(), 1f);
    }

    /** The widgets are drawn for the width they stand at before the first frame, not a frame later. */
    @Test public void widgetsAreDrawnAtTheirWidthBeforeTheFirstFrame() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        dock.picture = new android.graphics.Picture();
        dock.picture.beginRecording(100, 60);
        dock.picture.endRecording();
        f.providers.add(dock);
        FrameLayout holder = new FrameLayout(f.activity);
        holder.addView(f.sheet.shelf(f.activity));
        f.layer.addView(holder);
        holder.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY));
        holder.layout(0, 0, 800, 2000);
        DockShelfFlow.WidgetTile widget = (DockShelfFlow.WidgetTile) tile(f, ESC.label);
        assertNotNull(widget);

        holder.getViewTreeObserver().dispatchOnPreDraw();

        assertFalse(widget.face.wantsPicture());
    }

    @Nullable
    private static View tile(@NonNull Fixture f, @NonNull String label) {
        ViewGroup flow = f.sheet.shelfFlowForTest();
        for (int i = 0; i < flow.getChildCount(); i++) {
            CharSequence said = flow.getChildAt(i).getContentDescription();
            if (said != null && said.toString().startsWith(label)) return flow.getChildAt(i);
        }
        return null;
    }

    @Nullable
    private static android.widget.EditText editor(@NonNull View in) {
        if (in instanceof android.widget.EditText) return (android.widget.EditText) in;
        if (!(in instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) {
            android.widget.EditText found = editor(((ViewGroup) in).getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    /** Picked up with the finger nowhere near the Dock, the Dock knows; let go there, it knows that too. */
    @Test public void theDockIsToldOfAPickUpBeforeTheFingerReachesIt() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        f.providers.add(dock);
        View shelf = f.sheet.shelf(f.activity);
        f.layer.addView(shelf, new FrameLayout.LayoutParams(800, ViewGroup.LayoutParams.WRAP_CONTENT));
        f.pictureBottom = 0f;
        f.sheet.shelfHoldForTest(shelf, ESC, 50f, 50f);
        assertTrue(dock.told);
        assertEquals("never over it", -1f, dock.lastX, 0f);
        MotionEvent up = MotionEvent.obtain(0L, 10L, MotionEvent.ACTION_UP, 50f, 50f, 0);
        shelf.dispatchTouchEvent(up);
        up.recycle();
        assertFalse(dock.told);
    }

    /** A target that shows its drops itself (the Dock) is not made to pick them; the others are. */
    @Test public void aDropIsPickedOnlyWhereTheTargetAsks() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        dock.reach = 100f;
        f.providers.add(dock);
        dock.picks = false;
        f.sheet.open(null, null);
        AddItem tile = new AddItem(AddItem.KIND_DOCK, "action:drawer", "App drawer", null, "LAUNCHER");
        f.sheet.holdForTest(tile, 50f, 50f);
        f.touch(MotionEvent.ACTION_UP, 50f, 50f);
        assertEquals("dropped on the Dock", 1, dock.dropped);
        assertTrue("and not picked", f.selected.isEmpty());
    }

    /** A finger that moves past touch slop before the hold fires neither adds nor carries; a tap still adds. */
    @Test public void shelfSwipeBeforeHoldDoesNotAddOrCarry() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        f.providers.add(dock);
        View shelf = f.sheet.shelf(f.activity);
        f.layer.addView(shelf, new FrameLayout.LayoutParams(1000, ViewGroup.LayoutParams.WRAP_CONTENT));
        ViewGroup flow = f.sheet.shelfFlowForTest();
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
        assertEquals(3, chips.getChildCount());
        String[] hints = {f.activity.getString(R.string.add_search_widgets),
            f.activity.getString(R.string.add_search_apps)};
        for (int i = 0; i < hints.length; i++) {
            chips.getChildAt(i).performClick();
            assertEquals(hints[i], view.searchField().getHint().toString());
            assertEquals(hints[i], view.searchField().getContentDescription().toString());
            assertEquals(View.VISIBLE, ((View) view.searchField().getParent().getParent()).getVisibility());
        }
        chips.getChildAt(2).performClick();
        assertEquals(View.GONE, ((View) view.searchField().getParent().getParent()).getVisibility());
        chips.getChildAt(1).performClick();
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

    /** The carried entry's picture stays under the finger over the Dock too, over all of edit mode (the developer, 2026-12-12). */
    @Test public void theCarriedPictureFollowsTheFingerOverTheDockToo() {
        Fixture f = new Fixture();
        FakeTarget dock = new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_DOCK, AddItem.KIND_APP);
        dock.reach = 100f;
        f.providers.add(dock);
        f.sheet.open(null, null);
        f.sheet.holdForTest(ESC, 50f, 50f);
        assertTrue(dock.over);
        View ghost = f.layer.getChildAt(f.layer.getChildCount() - 1);
        assertTrue("the picture stands in edit mode's layer, over the sheet", ghost instanceof android.widget.TextView);
        assertEquals(ESC.label, ((android.widget.TextView) ghost).getText().toString());
        assertEquals("shown over the Dock", View.VISIBLE, ghost.getVisibility());
        int[] at = new int[2];
        f.layer.getLocationOnScreen(at);
        f.touch(MotionEvent.ACTION_MOVE, 70f, 80f);
        assertTrue(dock.over);
        assertEquals(View.VISIBLE, ghost.getVisibility());
        assertEquals(70f - at[0], ghost.getTranslationX() + ghost.getWidth() / 2f, 0.5f);
        assertEquals(80f - at[1], ghost.getTranslationY() + ghost.getHeight() / 2f, 0.5f);
        f.touch(MotionEvent.ACTION_UP, 70f, 80f);
        assertNull("gone once dropped", ghost.getParent());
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

    @Test public void pagesGoThroughTheirOwnTargetWhenItIsThere() {
        Fixture f = new Fixture();
        AddItem home = new AddItem(AddItem.KIND_PAGE, AddSheetPolicy.PAGE_HOME, "Home page", null);
        FakeTarget pages = new FakeTarget("page:", AddItem.KIND_PAGE);
        f.sheet.setPagesTarget(pages);
        f.sheet.open(null, null);
        f.sheet.pickForTest(home);
        assertEquals(1, pages.placed.size());
    }

    @Test public void widgetSearchAndReplacementExplainEmptyResults() {
        Fixture f = new Fixture();
        f.widgets = new FakeWidgets();
        FakeTarget home = new FakeTarget("home:", AddItem.KIND_WIDGET);
        f.providers.add(home);
        f.sheet.open(null, null);
        WidgetPickerSheetView view = f.view();
        assertEquals("", view.noticeForTest().toString());

        view.searchField().setText("zzzz");
        assertEquals(f.activity.getString(R.string.widget_picker_no_matches),
            view.noticeForTest().toString());
        view.searchField().setText("");
        assertEquals("", view.noticeForTest().toString());

        home.kinds.clear();
        f.sheet.open(null, ThingIds.widget(7));
        assertEquals("no widget fits the replaced one's place",
            f.activity.getString(R.string.add_nothing_fits), view.noticeForTest().toString());
    }

    /** A widget only another place takes (behind a photo's subject, not Home's grid) is live in the sheet. */
    @Test public void aWidgetAnyPlaceTakesIsLiveWhenReplacingThere() {
        Fixture f = new Fixture();
        f.widgets = new FakeWidgets();
        FakeTarget behind = new FakeTarget("behind:", AddItem.KIND_WIDGET);
        f.providers.add(behind);
        f.sheet.open(new Thing("behind:", "behind", null, "Behind", null), "behind:");
        WidgetPickerSheetView view = f.view();
        assertEquals("the row is not refused", "", view.noticeForTest().toString());
        assertTrue(view.adapter().anyProviderFits());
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

        /** The key of an item that stands already. */
        @Nullable String standsKey;
        /** Every item as a widget drawn so, or null for glyph tiles. */
        @Nullable android.graphics.Picture picture;

        @Override public boolean stands(@NonNull AddItem item) { return item.key.equals(standsKey); }

        /** What a tap on a greyed one asked to be shown. */
        @Nullable String shown;

        @Override public void showStanding(@NonNull AddItem item) { shown = item.key; }

        @Nullable @Override public android.graphics.Picture picture(@NonNull AddItem item, int widthPx) { return picture; }

        /** The key of an item this phone cannot use now, greyed with a hint on the shelf. */
        @Nullable String unavailableKey;

        @Nullable @Override public String unavailable(@NonNull Context context, @NonNull AddItem item) {
            return item.key.equals(unavailableKey) ? "Needs something this phone lacks" : null;
        }

        float lastX = -1f;
        float lastY = -1f;

        @Override public boolean carryOver(@NonNull AddItem item, float rawX, float rawY) {
            lastX = rawX;
            lastY = rawY;
            over = rawX < reach && rawY < reach;
            return over;
        }

        boolean picks = true;

        @Override public boolean picksDropped() { return picks; }

        @Nullable @Override public String dropAt(@NonNull AddItem item, float rawX, float rawY) {
            dropped++;
            over = false;
            return prefix + item.key;
        }

        /** Told of a pick-up and not yet of its end. */
        boolean told;

        @Override public void carryBegan(@NonNull AddItem item) { told = true; }

        @Override public void carryEnded(@NonNull AddItem item) { told = false; }

        @Override public void carryLeft(@NonNull AddItem item) {
            left++;
            over = false;
        }

        @Override public boolean behind() { return behindOthers; }
    }

    /** One app with one widget; {@link #hold} keeps it loading. */
    private static final class FakeWidgets implements WidgetAddSource {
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

    /** The chips keep the theme's own colours, the ones not chosen fainter, until the sheet's glass asks for others. */
    @Test public void theChipsAndNamesWearTheThemesInksOrWhatTheirGlassAsksFor() {
        Fixture f = new Fixture();
        f.providers.add(new FakeTarget(ThingIds.DOCK_ITEM_PREFIX, AddItem.KIND_APP));
        f.sheet.open(null, null);
        com.google.android.material.button.MaterialButton plain = new com.google.android.material.button.MaterialButton(
            f.activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        int accent = plain.getCurrentTextColor();
        assertEquals("the chosen one", accent, chip(f, 0).getCurrentTextColor());
        assertEquals("a quiet one", accent & 0x00FFFFFF | 0xB3000000, chip(f, 1).getCurrentTextColor());
        int outline = plain.getStrokeColor().getColorForState(plain.getDrawableState(), 0);
        assertEquals("the chosen one's outline", outline, chip(f, 0).getStrokeColor().getDefaultColor());
        f.sheet.close();

        f.glass = new EditSurfaceLook.Glass() {
            @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
            @Override public int ink(@NonNull View anchor, int themeInk) { return 0xFF400000 | themeInk >>> 24; }
        };
        f.sheet.open(null, null);
        chip(f, 1).performClick();
        assertEquals("chosen now", 0xFF4000FF, chip(f, 1).getCurrentTextColor());
        assertEquals("quiet now", 0xFF4000B3, chip(f, 0).getCurrentTextColor());
        androidx.recyclerview.widget.RecyclerView list = f.view().list();
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1500, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, 1080, 1500);
        android.widget.TextView name = (android.widget.TextView) ((ViewGroup) list.getChildAt(0)).getChildAt(1);
        assertEquals("an app's name", "Mail", name.getText().toString());
        assertEquals(0xFF4000FF, name.getCurrentTextColor());
    }

    private static com.google.android.material.button.MaterialButton chip(Fixture f, int at) {
        return (com.google.android.material.button.MaterialButton) f.view().sectionBar().getChildAt(at);
    }

    private static final class Fixture {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final FrameLayout layer;
        final List<ThingProvider> providers = new ArrayList<>();
        /** How many times the sheet asked for the providers. */
        int providerCalls;
        final List<String> selected = new ArrayList<>();
        final List<String> notices = new ArrayList<>();
        @Nullable WidgetAddSource widgets;
        @Nullable EditSurfaceLook.Glass glass;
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
                @Nullable @Override public EditSurfaceLook.Glass glass() { return glass; }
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
                @Override public void notice(@NonNull String message) { notices.add(message); }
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
