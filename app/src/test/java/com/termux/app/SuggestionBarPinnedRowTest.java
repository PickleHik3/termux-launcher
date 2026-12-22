package com.termux.app;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.termux.R;
import com.termux.app.launcher.LauncherEntries;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The dock's pinned row draws what the store holds. The "pin your apps" hint is for an empty
 * store, never for a row that missed a write (#77): the Terminal pin once stayed off the row
 * while the store still held it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SuggestionBarPinnedRowTest {

    private Activity activity;
    private FrameLayout host;
    private SuggestionBarView bar;

    @Before public void setUp() {
        LauncherAppDataProvider.resetForTest();
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        host = new FrameLayout(activity);
        activity.setContentView(host, new ViewGroup.LayoutParams(1058, 140));
        bar = new SuggestionBarView(host.getContext(), null);
        // The dock hands the row its icon; a row handed no size draws none (#135).
        bar.setDockIconSizePx(Math.round(24f * bar.getResources().getDisplayMetrics().density));
        host.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        idle();
    }

    @Test public void aRowRenderedBeforeTheStoreArrivedRendersItsPinsWhenItDoes() {
        bar.reload();
        idle();
        assertTrue("no store yet: the row invites a pin", showsEmptyHint());

        bar.setConfigRepository(storeHoldingTerminal());
        idle();

        assertFalse("the store holds the Terminal pin", showsEmptyHint());
        assertEquals(1, renderedPins());
    }

    @Test public void anEmptiedCopyNeverHidesThePinsTheStoreHolds() {
        bar.setConfigRepository(storeHoldingTerminal());
        idle();
        ReflectionHelpers.setField(bar, "pinnedItems", new ArrayList<PinnedItem>());

        bar.reload();
        idle();

        assertFalse(showsEmptyHint());
        assertEquals(1, renderedPins());
    }

    @Test public void aPinWrittenWhileTheRowWasDetachedShowsWhenItReturns() {
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        bar.setConfigRepository(store);
        bar.reload();
        idle();
        assertTrue(showsEmptyHint());

        host.removeView(bar);
        store.savePinnedItems(Collections.singletonList(new PinnedAppItem(LauncherEntries.terminal())));
        host.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        idle();

        assertFalse(showsEmptyHint());
        assertEquals(1, renderedPins());
    }

    @Test public void theFingerprintFollowsWhatTheRowDraws() {
        List<PinnedItem> terminal = Collections.singletonList(new PinnedAppItem(LauncherEntries.terminal()));
        assertEquals(SuggestionBarView.pinsFingerprint(terminal),
            SuggestionBarView.pinsFingerprint(new ArrayList<>(terminal)));
        assertFalse(SuggestionBarView.pinsFingerprint(terminal)
            .equals(SuggestionBarView.pinsFingerprint(new ArrayList<>())));
    }

    @Test public void aLongPressHeldStillOnThePinnedTerminalEntryKeepsItPinned() {
        LauncherConfigRepository store = storeHoldingTerminal();
        bar.setConfigRepository(store);
        bar.reload();
        idle();
        assertEquals(1, renderedPins());

        View target = findNamed(bar, activity.getString(R.string.launcher_entry_terminal));
        int[] at = new int[2];
        target.getLocationOnScreen(at);
        float x = at[0] + target.getWidth() / 2f;
        float y = at[1] + target.getHeight() / 2f;
        long down = android.os.SystemClock.uptimeMillis();
        int[] barAt = new int[2];
        bar.getLocationOnScreen(barAt);
        dispatch(android.view.MotionEvent.ACTION_DOWN, down, down, x, y, barAt);
        for (int i = 1; i <= 16; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50));
            long now = android.os.SystemClock.uptimeMillis();
            dispatch(android.view.MotionEvent.ACTION_MOVE, down, now, x, y, barAt);
        }
        dispatch(android.view.MotionEvent.ACTION_UP, down, android.os.SystemClock.uptimeMillis(), x, y, barAt);
        idle();

        assertEquals("a press without a drag never unpins", 1, store.loadPinnedItems().size());
    }

    @Test public void aStillPressNeverRunsTheMenuRowUnderIt() {
        int slop = 21;
        assertFalse("held still, even with a row under the finger",
            SuggestionBarView.menuReleaseCommits(true, 0f, slop));
        assertFalse("a tremor inside the arm distance",
            SuggestionBarView.menuReleaseCommits(true, slop * 0.5f, slop));
        assertFalse("travel without a row",
            SuggestionBarView.menuReleaseCommits(false, slop * 4f, slop));
        assertTrue("slid onto a row",
            SuggestionBarView.menuReleaseCommits(true, slop * 4f, slop));
    }

    @Test public void unpinningFromAStaleRowKeepsThePinsTheRowMissed() throws Exception {
        PinnedAppItem terminal = new PinnedAppItem(LauncherEntries.terminal());
        PinnedAppItem alpha = new PinnedAppItem(new AppRef("com.example.alpha", "com.example.alpha.Main"));
        PinnedAppItem beta = new PinnedAppItem(new AppRef("com.example.beta", "com.example.beta.Main"));
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(new ArrayList<PinnedItem>(java.util.Arrays.asList(terminal, alpha, beta)));
        // No idle: a catalogue load would prune the two made-up apps before the unpin runs.
        bar.setConfigRepository(store);
        // The row's copy fell behind: it still holds only the Terminal entry.
        ReflectionHelpers.setField(bar, "pinnedItems",
            new ArrayList<PinnedItem>(Collections.singletonList(terminal)));

        java.lang.reflect.Method removePinnedAt =
            SuggestionBarView.class.getDeclaredMethod("removePinnedAt", int.class);
        removePinnedAt.setAccessible(true);
        removePinnedAt.invoke(bar, 0);

        List<PinnedItem> left = store.loadPinnedItems();
        assertEquals(2, left.size());
        assertEquals(alpha.appRef.stableId(), ((PinnedAppItem) left.get(0)).appRef.stableId());
        assertEquals(beta.appRef.stableId(), ((PinnedAppItem) left.get(1)).appRef.stableId());
    }

    /** Every Linux app is listed under one package, so looking one up by its package finds any of them. */
    @Test public void aRemovedLinuxAppsPinNeverBecomesAnotherLinuxApp() {
        AppRef kept = com.termux.app.x11.X11Apps.ref("kept");
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(java.util.Arrays.<PinnedItem>asList(new PinnedAppItem(LauncherEntries.terminal()),
            new PinnedAppItem(com.termux.app.x11.X11Apps.ref("removed"))));
        bar.setConfigRepository(store);
        ReflectionHelpers.setField(bar, "allApps", new ArrayList<>(Collections.singletonList(
            new com.termux.app.launcher.model.LauncherAppEntry(kept, "Kept", null))));

        catalogueListsDisplay(true);
        ReflectionHelpers.callInstanceMethod(bar, "pruneUnavailablePinnedItems");

        List<PinnedItem> left = store.loadPinnedItems();
        assertEquals(1, left.size());
        assertEquals(LauncherEntries.terminal().stableId(), ((PinnedAppItem) left.get(0)).appRef.stableId());
    }

    /** Show Linux apps in drawer off takes them out of the catalogue; turning it on again brings the pins back. */
    @Test public void linuxPinsStayWhileTheDrawerDoesNotListLinuxApps() {
        PinnedFolderItem folder = new PinnedFolderItem("tools", "Tools");
        folder.apps.add(new PinnedAppItem(LauncherEntries.terminal()));
        folder.apps.add(new PinnedAppItem(com.termux.app.x11.X11Apps.ref("gimp")));
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(java.util.Arrays.<PinnedItem>asList(folder,
            new PinnedAppItem(com.termux.app.x11.X11Apps.ref("firefox")),
            new PinnedAppItem(new AppRef("com.example.gone", "com.example.gone.Main"))));
        bar.setConfigRepository(store);
        ReflectionHelpers.setField(bar, "allApps", new ArrayList<>(Collections.singletonList(
            new com.termux.app.launcher.model.LauncherAppEntry(
                new AppRef("com.example.alpha", "com.example.alpha.Main"), "Alpha", null))));
        catalogueListsDisplay(false);

        ReflectionHelpers.callInstanceMethod(bar, "pruneUnavailablePinnedItems");

        List<PinnedItem> left = store.loadPinnedItems();
        assertEquals("only the uninstalled Android app is gone", 2, left.size());
        assertEquals(2, ((PinnedFolderItem) left.get(0)).apps.size());
        assertEquals(com.termux.app.x11.X11Apps.ref("firefox").stableId(),
            ((PinnedAppItem) left.get(1)).appRef.stableId());
    }

    /** Choose apps cannot show a Linux app the catalogue does not list, so saving must not untick it. */
    @Test public void savingAFoldersAppsKeepsTheLinuxAppsItCouldNotShow() {
        AppRef alpha = new AppRef("com.example.alpha", "com.example.alpha.Main");
        PinnedFolderItem folder = new PinnedFolderItem("tools", "Tools");
        folder.apps.add(new PinnedAppItem(alpha));
        folder.apps.add(new PinnedAppItem(com.termux.app.x11.X11Apps.ref("gimp")));
        List<com.termux.app.launcher.model.LauncherAppEntry> shown = new ArrayList<>(Collections.singletonList(
            new com.termux.app.launcher.model.LauncherAppEntry(alpha, "Alpha", null)));
        ReflectionHelpers.setField(bar, "allApps", shown);
        catalogueListsDisplay(false);

        List<PinnedAppItem> saved = ReflectionHelpers.callInstanceMethod(bar, "collectSelectedFolderApps",
            ReflectionHelpers.ClassParameter.from(PinnedFolderItem.class, folder),
            ReflectionHelpers.ClassParameter.from(List.class, shown),
            ReflectionHelpers.ClassParameter.from(java.util.Set.class, Collections.singleton(alpha.stableId())));

        assertEquals(2, saved.size());
        assertEquals(com.termux.app.x11.X11Apps.ref("gimp").stableId(), saved.get(1).appRef.stableId());
    }

    /** The Display entry is in the catalogue exactly while Linux apps are listed. */
    private void catalogueListsDisplay(boolean listed) {
        java.util.Map<String, com.termux.app.launcher.model.LauncherAppEntry> byId = ReflectionHelpers.getField(
            com.termux.app.launcher.data.LauncherAppDataProvider.getInstance(bar.getContext()), "cachedById");
        AppRef display = LauncherEntries.display();
        if (listed) byId.put(display.stableId(),
            new com.termux.app.launcher.model.LauncherAppEntry(display, "Display", null));
        else byId.remove(display.stableId());
    }

    @Test public void uninstallingAPinnedAppLeavesAFolderWhereItWasPutInTheDrawer() {
        PinnedFolderItem folder = new PinnedFolderItem("tools", "Tools");
        folder.apps.add(new PinnedAppItem(LauncherEntries.terminal()));
        folder.apps.add(new PinnedAppItem(LauncherEntries.assistant()));
        folder.drawerAnchor = PinnedFolderItem.DRAWER_ANCHOR_END;
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(java.util.Arrays.<PinnedItem>asList(folder,
            new PinnedAppItem(new AppRef("com.example.gone", "com.example.gone.Main"))));
        bar.setConfigRepository(store);
        ReflectionHelpers.setField(bar, "allApps", new ArrayList<>(Collections.singletonList(
            new com.termux.app.launcher.model.LauncherAppEntry(
                new AppRef("com.example.alpha", "com.example.alpha.Main"), "Alpha", null))));

        ReflectionHelpers.callInstanceMethod(bar, "pruneUnavailablePinnedItems");

        List<PinnedItem> left = store.loadPinnedItems();
        assertEquals("the uninstalled app is gone", 1, left.size());
        assertEquals(PinnedFolderItem.DRAWER_ANCHOR_END, ((PinnedFolderItem) left.get(0)).drawerAnchor);
    }

    @Test public void theCatalogueLoadNeverPrunesTheLauncherEntries() throws Exception {
        PinnedAppItem terminal = new PinnedAppItem(LauncherEntries.terminal());
        PinnedAppItem gone = new PinnedAppItem(new AppRef("com.example.gone", "com.example.gone.Main"));
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(new ArrayList<PinnedItem>(java.util.Arrays.asList(terminal, gone)));
        bar.setConfigRepository(store);
        // A catalogue that holds one installed app and has not resolved the entries (an upgrade's
        // package-change reload): the made-up app is pruned, the Terminal entry stays.
        ReflectionHelpers.setField(bar, "allApps", new ArrayList<>(Collections.singletonList(
            new com.termux.app.launcher.model.LauncherAppEntry(
                new AppRef("com.example.alpha", "com.example.alpha.Main"), "Alpha", null))));

        java.lang.reflect.Method prune =
            SuggestionBarView.class.getDeclaredMethod("pruneUnavailablePinnedItems");
        prune.setAccessible(true);
        prune.invoke(bar);

        List<PinnedItem> left = store.loadPinnedItems();
        assertEquals(1, left.size());
        assertEquals(terminal.appRef.stableId(), ((PinnedAppItem) left.get(0)).appRef.stableId());
    }

    @Test public void aSlotAfterAnUnresolvedPinActsOnItsOwnPinNotTheTerminalEntry() throws Exception {
        PinnedAppItem display = new PinnedAppItem(LauncherEntries.display());
        PinnedAppItem terminal = new PinnedAppItem(LauncherEntries.terminal());
        AppRef alphaRef = new AppRef("com.example.alpha", "com.example.alpha.Main");
        PinnedAppItem alpha = new PinnedAppItem(alphaRef);
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(new ArrayList<PinnedItem>(java.util.Arrays.asList(display, terminal, alpha)));
        // A catalogue that lists one installed app and not the Display entry (Show Linux apps in
        // drawer off, or not loaded yet): Display does not resolve, so the row draws Terminal and
        // Alpha in its first two columns.
        ReflectionHelpers.setField(bar, "allApps", new ArrayList<>(Collections.singletonList(
            new com.termux.app.launcher.model.LauncherAppEntry(alphaRef, "Alpha", null))));
        bar.setConfigRepository(store);
        bar.reload();
        idle();

        int[] drawn = ReflectionHelpers.getField(bar, "drawnPinnedIndices");
        assertEquals("Display is not drawn, and never as a second Terminal", 2, drawn.length);
        assertEquals("the first column is the Terminal pin", 1, drawn[0]);
        assertEquals("the second column is Alpha's pin", 2, drawn[1]);

        // Unpin from the column that draws Alpha: Alpha goes, the Terminal entry stays.
        java.lang.reflect.Method removePinnedAt =
            SuggestionBarView.class.getDeclaredMethod("removePinnedAt", int.class);
        removePinnedAt.setAccessible(true);
        removePinnedAt.invoke(bar, drawn[1]);

        List<PinnedItem> left = store.loadPinnedItems();
        assertEquals(2, left.size());
        assertEquals(display.appRef.stableId(), ((PinnedAppItem) left.get(0)).appRef.stableId());
        assertEquals(terminal.appRef.stableId(), ((PinnedAppItem) left.get(1)).appRef.stableId());
    }

    @Test public void aDropOverADrawnColumnLandsOnThatColumnsPin() {
        // Nothing drawn yet, or every pin drawn: the page offset plus the column, as before.
        assertEquals(7, SuggestionBarView.pinnedIndexAtDrawnSlot(null, 2, 5));
        assertEquals(7, SuggestionBarView.pinnedIndexAtDrawnSlot(new int[] {5, 6, 7}, 2, 5));
        assertEquals(9, SuggestionBarView.pinnedIndexAtDrawnSlot(new int[] {5, 6, 7}, 4, 5));
        // Pin 0 does not resolve: column 0 draws pin 1, and a column past the last drawn pin
        // lands just after it.
        assertEquals(1, SuggestionBarView.pinnedIndexAtDrawnSlot(new int[] {1, 2}, 0, 0));
        assertEquals(2, SuggestionBarView.pinnedIndexAtDrawnSlot(new int[] {1, 2}, 1, 0));
        assertEquals(3, SuggestionBarView.pinnedIndexAtDrawnSlot(new int[] {1, 2}, 2, 0));
    }

    @Test public void aPinIsFoundByWhatItIsNotWhereItSat() {
        PinnedAppItem terminal = new PinnedAppItem(LauncherEntries.terminal());
        PinnedAppItem alpha = new PinnedAppItem(new AppRef("com.example.alpha", "com.example.alpha.Main"));
        List<PinnedItem> items = new ArrayList<PinnedItem>(java.util.Arrays.asList(alpha, terminal));
        assertEquals(1, SuggestionBarView.indexOfSamePin(items,
            new PinnedAppItem(LauncherEntries.terminal())));
        assertEquals(-1, SuggestionBarView.indexOfSamePin(items,
            new PinnedAppItem(LauncherEntries.display())));
    }

    private void dispatch(int action, long down, long time, float rawX, float rawY, int[] barAt) {
        android.view.MotionEvent event = android.view.MotionEvent.obtain(down, time, action, rawX, rawY, 0);
        event.offsetLocation(-barAt[0], -barAt[1]);
        bar.dispatchTouchEvent(event);
        event.recycle();
    }

    private static View findNamed(View view, String name) {
        if (name.contentEquals(String.valueOf(view.getContentDescription()))) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findNamed(group.getChildAt(i), name);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static LauncherConfigRepository storeHoldingTerminal() {
        LauncherConfigRepository store = new LauncherConfigRepository(new Store());
        store.savePinnedItems(Collections.singletonList(new PinnedAppItem(LauncherEntries.terminal())));
        return store;
    }

    private static void idle() {
        for (int i = 0; i < 4; i++) Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private boolean showsEmptyHint() {
        String hint = activity.getString(R.string.termux_app_launcher_empty_pinned_hint);
        for (int i = 0; i < bar.getChildCount(); i++) {
            View child = bar.getChildAt(i);
            if (child instanceof TextView && hint.contentEquals(((TextView) child).getText())) return true;
        }
        return false;
    }

    /** Views on the row named for the Terminal entry, the way TalkBack reads its slot. */
    private int renderedPins() {
        return countNamed(bar, activity.getString(R.string.launcher_entry_terminal));
    }

    private static int countNamed(View view, String name) {
        int count = name.contentEquals(String.valueOf(view.getContentDescription())) ? 1 : 0;
        if (count == 0 && view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) count += countNamed(group.getChildAt(i), name);
        }
        return count;
    }

    private static final class Store implements LauncherConfigRepository.PreferencesStore {
        String raw = "{\"schemaVersion\":5,\"items\":[],\"folders\":[]}";
        @Override public String getPinnedItemsV2() { return raw; }
        @Override public int getPinnedItemsSchemaVersion() { return 5; }
        @Override public boolean commitPinnedItems(String value, int version) {
            raw = value;
            return true;
        }
        @Override public String getLegacyDefaultButtons() { return ""; }
    }
}
