package com.termux.app.fragments.settings.trmx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.view.View;
import android.widget.PopupMenu;

import androidx.fragment.app.FragmentActivity;

import com.termux.app.editmode.EditModeController;
import com.termux.app.editmode.EditModeDoor;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowPopupMenu;

import java.util.List;

/** Trmx's search reaches edit mode's controls: found, routed, copied (#454). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TrmxEditModeSearchTest {

    private final Context context = RuntimeEnvironment.getApplication();

    @Before
    public void trmxOn() {
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context);
        preferences.getSharedPreferences().edit().putBoolean(TERMUX_APP.KEY_TRMX_DESKTOP, true).commit();
    }

    private TrmxSettingsSearch.Entry editModeHit(String query, String title) {
        List<TrmxSettingsSearch.Entry> hits = TrmxSettingsIndex.build(context).search(query, 60);
        for (TrmxSettingsSearch.Entry hit : hits) {
            if (hit.kind == TrmxSettingsSearch.Kind.EDIT_MODE && hit.title.equals(title)) return hit;
        }
        throw new AssertionError(title + " not among " + hits.size() + " hits for " + query);
    }

    /** The search that ships ranks a plural like the older index does: Global's control first. */
    @Test
    public void searchingCornersPutsGlobalsCornerRadiusFirst() {
        List<TrmxSettingsSearch.Entry> hits = TrmxSettingsSearch.grouped(TrmxSettingsIndex.build(context).search("corners", 60));
        assertEquals(TrmxSettingsSearch.Kind.EDIT_MODE, hits.get(0).kind);
        assertEquals("Corner radius", hits.get(0).title);
        assertEquals(EditModeController.Card.GLOBAL, EditModeDoor.cardOf(hits.get(0).card));
        assertEquals(EditModeController.Card.KEYBOARD, EditModeDoor.cardOf(editModeHit("corners", "Key corners").card));
    }

    /** Settings has the terminal's font size itself, so the search key opens that and not edit mode. */
    @Test
    public void searchingFontSizeOpensItsRowInSettings() {
        for (String query : new String[] {"font size", "terminal font size"}) {
            TrmxSettingsSearch.Entry first = TrmxSettingsSearch.grouped(
                TrmxSettingsIndex.build(context).search(query, 60)).get(0);
            assertEquals(query, "fonts_size", first.key);
        }
    }

    @Test
    public void everyControlOnACardIsFoundWithItsCard() {
        assertEquals(EditModeController.Card.GLOBAL, EditModeDoor.cardOf(editModeHit("margin", "Margin").card));
        // The Dock's Form stands on the Dock's card (2026-12-23), beside the keyboard's own.
        boolean dockForm = false;
        for (TrmxSettingsSearch.Entry hit : TrmxSettingsIndex.build(context).search("form", 60)) {
            dockForm |= hit.kind == TrmxSettingsSearch.Kind.EDIT_MODE && hit.title.equals("Form")
                && EditModeDoor.cardOf(hit.card) == EditModeController.Card.BAR;
        }
        assertTrue("the Dock's Form is found", dockForm);
        // Wallpaper tint is on two cards, Home's own and the Workspace's: both are found, and each
        // hit's path names its card so the two can be told apart.
        java.util.Map<EditModeController.Card, String> tints = new java.util.HashMap<>();
        for (TrmxSettingsSearch.Entry hit : TrmxSettingsIndex.build(context).search("wallpaper tint", 60)) {
            if (hit.kind == TrmxSettingsSearch.Kind.EDIT_MODE && hit.title.equals("Wallpaper tint")) {
                tints.put(EditModeDoor.cardOf(hit.card), hit.breadcrumb);
            }
        }
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList(
            EditModeController.Card.HOME, EditModeController.Card.WINDOWS)), tints.keySet());
        assertTrue(tints.get(EditModeController.Card.HOME), tints.get(EditModeController.Card.HOME).contains("Home"));
        assertTrue(tints.get(EditModeController.Card.WINDOWS), tints.get(EditModeController.Card.WINDOWS).contains("Workspace"));
        assertEquals(EditModeController.Card.HOME, EditModeDoor.cardOf(editModeHit("columns", "Columns").card));
        assertEquals(EditModeController.Card.GLOBAL, EditModeDoor.cardOf(editModeHit("custom", "Custom opacity").card));
        assertEquals(EditModeController.Card.GLOBAL, EditModeDoor.cardOf(editModeHit("custom", "Custom blur").card));
    }

    @Test
    public void appearanceAndEditFindTheEditModeDoor() {
        for (String query : new String[] {"appearance", "edit"}) {
            TrmxSettingsSearch.Entry hit = editModeHit(query, "Edit mode");
            assertEquals(EditModeDoor.AT_REST, hit.card);
        }
    }

    @Test
    public void underTerminalAHiddenHomeCardControlIsFoundWithItsNote() {
        TrmxSettings.registry(context).set(com.termux.app.settings.UseAsAdapter.ID, TERMUX_APP.USE_AS_TERMINAL);
        TrmxSettingsSearch.Entry columns = editModeHit("columns", "Columns");
        assertEquals(EditModeController.Card.HOME, EditModeDoor.cardOf(columns.card));
        assertTrue(columns.breadcrumb, columns.breadcrumb.endsWith("Home is off"));
        // The other cards carry no note.
        assertTrue(editModeHit("gap between", "Gap between panes").breadcrumb, !editModeHit("gap between", "Gap between panes").breadcrumb.contains("Home is off"));
    }

    @Test
    public void theNavigatorRoutesAHitToEditModeWithItsCardExtra() {
        FragmentActivity activity = Robolectric.buildActivity(FragmentActivity.class).get();
        TrmxSettingsSearch.Entry hit = editModeHit("opacity", "Workspace opacity");
        TrmxSettingsNavigator.open(activity, hit);
        Intent started = shadowOf(activity).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(EditModeController.Card.WINDOWS,
            EditModeDoor.cardOf(started.getStringExtra(EditModeDoor.EXTRA_CARD)));
    }

    @Test
    public void aHitOnEditLayoutOpensTheEditorOnTheLauncherLayout() {
        com.termux.app.activities.SettingsActivity activity = Robolectric.buildActivity(
            com.termux.app.activities.SettingsActivity.class).setup().get();
        TrmxSettingsNavigator.openPage(activity,
            com.termux.app.fragments.settings.termux.KeyboardLayoutEditorFragment.class.getName(), null);
        activity.getSupportFragmentManager().executePendingTransactions();
        androidx.fragment.app.Fragment shown = activity.getSupportFragmentManager()
            .findFragmentById(com.termux.R.id.settings);
        assertTrue(String.valueOf(shown),
            shown instanceof com.termux.app.fragments.settings.termux.KeyboardLayoutEditorFragment);
        assertEquals("main", shown.requireArguments().getString(
            com.termux.app.fragments.settings.termux.KeyboardLayoutEditorFragment.ARG_LAYOUT_ID));
    }

    @Test
    public void holdingAnEditModeHitOffersCopyAsConfigWithItsLine() {
        TrmxSettings.registry(context).set("look.keyboard.opacity", "35");
        TrmxSettingsSearch.Entry hit = editModeHit("opacity", "Keyboard opacity");
        assertEquals("look.keyboard.opacity", hit.id);
        assertTrue(TrmxRowMenu.show(new View(context), hit.id, () -> { }));
        PopupMenu menu = ShadowPopupMenu.getLatestPopupMenu();
        assertNotNull(menu);
        // Copy as config comes first; Reset follows while the value is off its default.
        assertEquals("Copy as config", menu.getMenu().getItem(0).getTitle().toString());
        shadowOf(menu).getOnMenuItemClickListener().onMenuItemClick(menu.getMenu().getItem(0));
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        assertEquals("look.keyboard.opacity = 35", clipboard.getPrimaryClip().getItemAt(0).getText().toString());
    }

    @Test
    public void noStoredValueIsFoundTwice() {
        for (String query : new String[] {"margin", "opacity", "transparent", "look", "size", "text", "workspaces",
            "labels"}) {
            java.util.Set<String> ids = new java.util.HashSet<>();
            for (TrmxSettingsSearch.Entry hit : TrmxSettingsIndex.build(context).search(query, 80)) {
                if (hit.id == null) continue;
                assertTrue(query + ": " + hit.id + " twice", ids.add(hit.id));
            }
        }
    }

    @Test
    public void groupingPutsTheControlsOnTheScreenFirstKeepingRank() {
        List<TrmxSettingsSearch.Entry> grouped = TrmxSettingsSearch.grouped(
            TrmxSettingsIndex.build(context).search("margin", 60));
        boolean settingsSeen = false;
        for (TrmxSettingsSearch.Entry hit : grouped) {
            if (hit.kind != TrmxSettingsSearch.Kind.EDIT_MODE) settingsSeen = true;
            else assertTrue("an on-screen hit after a Settings one", !settingsSeen);
        }
    }

    @Test
    public void aHitShowsItsPathAndItsCurrentValue() {
        TrmxSettingsSearch.Entry hit = editModeHit("opacity", "Keyboard opacity");
        assertEquals(hit.breadcrumb + " \u00b7 35", TrmxSearchResults.summary(hit, "35"));
        assertEquals(hit.breadcrumb, TrmxSearchResults.summary(hit, null));
    }

    @Test
    public void aSwitchShowsOnOrOffNotTrueOrFalse() {
        com.termux.shared.termux.settings.registry.SettingsRegistry registry = TrmxSettings.registry(context);
        com.termux.shared.termux.settings.registry.SettingDeclaration swipe = registry.declaration("gestures.dock_swipe");
        assertEquals("On", TrmxSearchResults.valueText(context, swipe, "true"));
        assertEquals("Off", TrmxSearchResults.valueText(context, swipe, "false"));
        assertEquals("35", TrmxSearchResults.valueText(context, null, "35"));
    }
}
