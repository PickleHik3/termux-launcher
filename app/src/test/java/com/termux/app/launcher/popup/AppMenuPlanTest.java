package com.termux.app.launcher.popup;

import static com.termux.app.launcher.popup.AppMenuPlan.Row.ADD_TO_FOLDER;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.ADD_TO_HOME;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.APP_INFO;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.CHANGE_ICON;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.EDIT_DOCK;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.HIDE;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.MORE_SHORTCUTS;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.MOVE_TO_DOCK;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.NOTIFICATIONS;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.PIN;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.REMOVE_FROM_DOCK;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.MOVE_TO_CATEGORY;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.REMOVE_FROM_FOLDER;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.REMOVE_FROM_HOME;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.RESET_ICON;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.SHORTCUT;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.UNINSTALL;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.UNPIN;
import static com.termux.app.launcher.popup.AppMenuPlan.Row.WIDGETS;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The App menu's rows and groups, top to bottom, for every place an icon can live. */
public class AppMenuPlanTest {

    private static AppMenuPlan.Inputs dockApp() {
        AppMenuPlan.Inputs in = new AppMenuPlan.Inputs();
        in.source = AppMenuPlan.Source.PINNED;
        in.androidPackage = true;
        in.hasWidgets = true;
        in.canAddToHome = true;
        return in;
    }

    @Test
    public void aDockAppWithoutBadgeOrShortcuts_isOneGroupInLauncher3Order() {
        assertEquals(Collections.singletonList(
                Arrays.asList(WIDGETS, APP_INFO, ADD_TO_HOME, UNPIN, CHANGE_ICON, UNINSTALL)),
            AppMenuPlan.groups(dockApp()));
    }

    @Test
    public void anIconPressedOnTheDock_endsWithEditDockAloneInItsGroup() {
        AppMenuPlan.Inputs in = dockApp();
        in.onDock = true;
        assertEquals(Arrays.asList(
                Arrays.asList(WIDGETS, APP_INFO, ADD_TO_HOME, UNPIN, CHANGE_ICON, UNINSTALL),
                Collections.singletonList(EDIT_DOCK)),
            AppMenuPlan.groups(in));
    }

    @Test
    public void aBadgedDockApp_leadsWithALoneNotificationsGroup() {
        AppMenuPlan.Inputs in = dockApp();
        in.badged = true;
        List<List<AppMenuPlan.Row>> groups = AppMenuPlan.groups(in);
        assertEquals(2, groups.size());
        assertEquals(Collections.singletonList(NOTIFICATIONS), groups.get(0));
        assertEquals(UNPIN, groups.get(1).get(3));
    }

    @Test
    public void shortcutsSitBetweenNotificationsAndTheActions() {
        AppMenuPlan.Inputs in = dockApp();
        in.badged = true;
        in.shortcutCount = 2;
        List<List<AppMenuPlan.Row>> groups = AppMenuPlan.groups(in);
        assertEquals(3, groups.size());
        assertEquals(Arrays.asList(SHORTCUT, SHORTCUT), groups.get(1));
        assertEquals(WIDGETS, groups.get(2).get(0));
    }

    @Test
    public void fourShortcutsShow_fiveOrMoreShowFourThenMore() {
        AppMenuPlan.Inputs in = dockApp();
        in.shortcutCount = 4;
        assertEquals(Collections.nCopies(4, SHORTCUT), AppMenuPlan.groups(in).get(0));

        in.shortcutCount = 5;
        List<AppMenuPlan.Row> five = AppMenuPlan.groups(in).get(0);
        assertEquals(Collections.nCopies(4, SHORTCUT), five.subList(0, 4));
        assertEquals(MORE_SHORTCUTS, five.get(4));

        in.shortcutCount = 9;
        List<AppMenuPlan.Row> shortcuts = AppMenuPlan.groups(in).get(0);
        assertEquals(5, shortcuts.size());
        assertEquals(Collections.nCopies(4, SHORTCUT), shortcuts.subList(0, 4));
        assertEquals(MORE_SHORTCUTS, shortcuts.get(4));
        assertEquals(4, AppMenuPlan.visibleShortcutCount(9));
        assertEquals(0, AppMenuPlan.visibleShortcutCount(0));
    }

    @Test
    public void aCustomIcon_putsResetIconRightAfterChangeIcon() {
        AppMenuPlan.Inputs in = dockApp();
        in.customIcon = true;
        assertEquals(Arrays.asList(WIDGETS, APP_INFO, ADD_TO_HOME, UNPIN, CHANGE_ICON, RESET_ICON,
            UNINSTALL), AppMenuPlan.groups(in).get(0));
    }

    @Test
    public void aDrawerAppNotOnTheDock_offersPin() {
        AppMenuPlan.Inputs in = dockApp();
        in.source = AppMenuPlan.Source.UNPINNED;
        in.hasWidgets = false;
        assertEquals(Collections.singletonList(
                Arrays.asList(APP_INFO, ADD_TO_HOME, PIN, CHANGE_ICON, UNINSTALL)),
            AppMenuPlan.groups(in));
    }

    @Test
    public void aLinuxApp_hasNoPackageRows() {
        AppMenuPlan.Inputs in = dockApp();
        in.source = AppMenuPlan.Source.UNPINNED;
        in.androidPackage = false;
        in.canAddToHome = false;
        assertEquals(Collections.singletonList(Arrays.asList(PIN, CHANGE_ICON)),
            AppMenuPlan.groups(in));
    }

    @Test
    public void aLinuxAppInTheDrawer_endsWithHide() {
        AppMenuPlan.Inputs in = linuxDrawerApp();
        assertEquals(Collections.singletonList(Arrays.asList(PIN, CHANGE_ICON, HIDE)),
            AppMenuPlan.groups(in));
        in.source = AppMenuPlan.Source.PINNED;
        assertEquals(Collections.singletonList(Arrays.asList(UNPIN, CHANGE_ICON, HIDE)),
            AppMenuPlan.groups(in));
        in.customIcon = true;
        assertEquals(Collections.singletonList(Arrays.asList(UNPIN, CHANGE_ICON, RESET_ICON, HIDE)),
            AppMenuPlan.groups(in));
    }

    @Test
    public void hide_neverShowsOnTheDockTheBarHomeOrAFolder() {
        AppMenuPlan.Inputs onDock = linuxDrawerApp();
        onDock.source = AppMenuPlan.Source.PINNED;
        onDock.onDock = true;
        assertFalse(AppMenuPlan.hidesFromDrawer(onDock));

        AppMenuPlan.Inputs home = linuxDrawerApp();
        home.source = AppMenuPlan.Source.HOME;
        assertFalse(AppMenuPlan.hidesFromDrawer(home));

        AppMenuPlan.Inputs folder = linuxDrawerApp();
        folder.source = AppMenuPlan.Source.FOLDER_MEMBER;
        assertFalse(AppMenuPlan.hidesFromDrawer(folder));

        AppMenuPlan.Inputs bar = linuxDrawerApp();
        bar.source = AppMenuPlan.Source.BAR;
        assertFalse(AppMenuPlan.hidesFromDrawer(bar));

        AppMenuPlan.Inputs unoffered = linuxDrawerApp();
        unoffered.canHide = false;
        assertFalse(AppMenuPlan.hidesFromDrawer(unoffered));
    }

    private static AppMenuPlan.Inputs linuxDrawerApp() {
        AppMenuPlan.Inputs in = dockApp();
        in.source = AppMenuPlan.Source.UNPINNED;
        in.androidPackage = false;
        in.canAddToHome = false;
        in.canHide = true;
        return in;
    }

    @Test
    public void aFolderMember_tradesPinForMoveAndRemove() {
        AppMenuPlan.Inputs in = dockApp();
        in.source = AppMenuPlan.Source.FOLDER_MEMBER;
        assertEquals(Collections.singletonList(Arrays.asList(WIDGETS, APP_INFO, MOVE_TO_DOCK,
                REMOVE_FROM_FOLDER, CHANGE_ICON, UNINSTALL)),
            AppMenuPlan.groups(in));
    }

    /** On Home: no Add to home (it is there), and Remove from Home just before Uninstall. */
    @Test
    public void aHomeIcon_tradesAddToHomeForRemoveFromHome() {
        AppMenuPlan.Inputs in = dockApp();
        in.source = AppMenuPlan.Source.HOME;
        assertEquals(Collections.singletonList(Arrays.asList(WIDGETS, APP_INFO, PIN, CHANGE_ICON,
                REMOVE_FROM_HOME, UNINSTALL)),
            AppMenuPlan.groups(in));
    }

    @Test
    public void aHomeIconForAnAppOnTheDock_offersUnpin() {
        AppMenuPlan.Inputs in = dockApp();
        in.source = AppMenuPlan.Source.HOME;
        in.pinnedToDock = true;
        in.customIcon = true;
        assertEquals(Collections.singletonList(Arrays.asList(WIDGETS, APP_INFO, UNPIN, CHANGE_ICON,
                RESET_ICON, REMOVE_FROM_HOME, UNINSTALL)),
            AppMenuPlan.groups(in));
    }

    /** A Linux app on Home still comes off Home; it has nothing to uninstall. */
    @Test
    public void aHomeLinuxApp_keepsRemoveFromHome() {
        AppMenuPlan.Inputs in = dockApp();
        in.source = AppMenuPlan.Source.HOME;
        in.androidPackage = false;
        assertEquals(Collections.singletonList(Arrays.asList(PIN, CHANGE_ICON, REMOVE_FROM_HOME)),
            AppMenuPlan.groups(in));
    }

    /** The drawer's menu is unchanged: an unpinned app still offers Add to home. */
    @Test
    public void aDrawerApp_stillOffersAddToHome() {
        AppMenuPlan.Inputs in = dockApp();
        in.source = AppMenuPlan.Source.UNPINNED;
        assertEquals(Collections.singletonList(Arrays.asList(WIDGETS, APP_INFO, ADD_TO_HOME, PIN,
                CHANGE_ICON, UNINSTALL)),
            AppMenuPlan.groups(in));
    }

    @Test
    public void moveToCategory_sitsAloneBelowTheShortcuts_whereTheDrawerCanSortTheApp() {
        AppMenuPlan.Inputs in = dockApp();
        in.canMoveToCategory = true;
        in.shortcutCount = 2;
        List<List<AppMenuPlan.Row>> groups = AppMenuPlan.groups(in);
        assertEquals(Arrays.asList(SHORTCUT, SHORTCUT), groups.get(0));
        assertEquals(Collections.singletonList(AppMenuPlan.Row.MOVE_TO_CATEGORY), groups.get(1));
        assertEquals(WIDGETS, groups.get(2).get(0));
    }

    @Test
    public void moveToCategory_isAbsentOnTheDock_inAFolder_forNonAndroidApps_andWithoutAPicker() {
        AppMenuPlan.Inputs in = dockApp();
        assertFalse(AppMenuPlan.movesToCategory(in));
        in.canMoveToCategory = true;
        assertTrue(AppMenuPlan.movesToCategory(in));
        in.onDock = true;
        assertFalse(AppMenuPlan.movesToCategory(in));
        in.onDock = false;
        in.source = AppMenuPlan.Source.FOLDER_MEMBER;
        assertFalse(AppMenuPlan.movesToCategory(in));
        in.source = AppMenuPlan.Source.HOME;
        assertTrue(AppMenuPlan.movesToCategory(in));
        in.androidPackage = false;
        assertFalse(AppMenuPlan.movesToCategory(in));
    }

    @Test
    public void aDrawerAppWithAFolderToJoin_offersAddToFolderAfterAddToHome() {
        AppMenuPlan.Inputs in = dockApp();
        in.source = AppMenuPlan.Source.UNPINNED;
        in.canAddToFolder = true;
        assertEquals(Collections.singletonList(
                Arrays.asList(WIDGETS, APP_INFO, ADD_TO_HOME, ADD_TO_FOLDER, PIN, CHANGE_ICON, UNINSTALL)),
            AppMenuPlan.groups(in));
    }

    @Test
    public void addToFolderIsNeverOnTheDockHomeOrAFolderMember() {
        for (AppMenuPlan.Source source : AppMenuPlan.Source.values()) {
            AppMenuPlan.Inputs in = dockApp();
            in.source = source;
            in.canAddToFolder = true;
            boolean shown = AppMenuPlan.groups(in).get(0).contains(ADD_TO_FOLDER);
            assertEquals(source.toString(), source == AppMenuPlan.Source.UNPINNED
                || source == AppMenuPlan.Source.PINNED, shown);
        }
        AppMenuPlan.Inputs onDock = dockApp();
        onDock.canAddToFolder = true;
        onDock.onDock = true;
        assertFalse(AppMenuPlan.groups(onDock).get(0).contains(ADD_TO_FOLDER));
    }

    @Test
    public void withRoot_aGroupOfItsOwnFollowsTheActionsAndOffersFreeze() {
        AppMenuPlan.Inputs in = dockApp();
        in.rootActions = true;
        assertEquals(Arrays.asList(
                Arrays.asList(WIDGETS, APP_INFO, ADD_TO_HOME, UNPIN, CHANGE_ICON, UNINSTALL),
                Arrays.asList(AppMenuPlan.Row.FORCE_STOP, AppMenuPlan.Row.CLEAR_CACHE,
                    AppMenuPlan.Row.FREEZE)),
            AppMenuPlan.groups(in));
    }

    @Test
    public void aFrozenApp_offersUnfreezeInsteadOfFreeze() {
        AppMenuPlan.Inputs in = dockApp();
        in.rootActions = true;
        in.appDisabled = true;
        assertEquals(Arrays.asList(AppMenuPlan.Row.FORCE_STOP, AppMenuPlan.Row.CLEAR_CACHE,
            AppMenuPlan.Row.UNFREEZE), AppMenuPlan.groups(in).get(1));
    }

    @Test
    public void withoutRootActions_noRootRowShowsEvenWhenDisabled() {
        AppMenuPlan.Inputs in = dockApp();
        in.appDisabled = true;
        assertEquals(1, AppMenuPlan.groups(in).size());
    }

    @Test
    public void theRootGroupSitsBeforeEditDock() {
        AppMenuPlan.Inputs in = dockApp();
        in.rootActions = true;
        in.onDock = true;
        List<List<AppMenuPlan.Row>> groups = AppMenuPlan.groups(in);
        assertEquals(3, groups.size());
        assertEquals(AppMenuPlan.Row.FORCE_STOP, groups.get(1).get(0));
        assertEquals(Collections.singletonList(EDIT_DOCK), groups.get(2));
    }

    @Test
    public void anAndroidAppInTheDrawer_endsWithUninstallThenHide() {
        AppMenuPlan.Inputs in = dockApp();
        in.source = AppMenuPlan.Source.UNPINNED;
        in.hasWidgets = false;
        in.canHide = true;
        assertTrue(AppMenuPlan.hidesFromDrawer(in));
        assertEquals(Collections.singletonList(
                Arrays.asList(APP_INFO, ADD_TO_HOME, PIN, CHANGE_ICON, UNINSTALL, HIDE)),
            AppMenuPlan.groups(in));
    }

    private static AppMenuPlan.Inputs barApp() {
        AppMenuPlan.Inputs in = dockApp();
        in.source = AppMenuPlan.Source.BAR;
        in.pinnedToDock = true;
        in.onDock = true;
        in.canMoveToCategory = true;
        in.canAddToFolder = true;
        in.canHide = true;
        return in;
    }

    @Test
    public void aBarApp_hasRemoveFromDockAndEditDock_andNoDrawerRows() {
        assertEquals(Arrays.asList(
                Arrays.asList(WIDGETS, APP_INFO, REMOVE_FROM_DOCK, CHANGE_ICON, UNINSTALL),
                Collections.singletonList(EDIT_DOCK)),
            AppMenuPlan.groups(barApp()));
    }

    @Test
    public void aBarLinuxApp_hasNoPackageRowsAndNoHide() {
        AppMenuPlan.Inputs in = barApp();
        in.androidPackage = false;
        assertEquals(Arrays.asList(
                Arrays.asList(REMOVE_FROM_DOCK, CHANGE_ICON),
                Collections.singletonList(EDIT_DOCK)),
            AppMenuPlan.groups(in));
    }

    @Test
    public void aBarAppWithoutAnEditDockHost_hasNoEditDockGroup() {
        AppMenuPlan.Inputs in = barApp();
        in.onDock = false;
        assertEquals(Collections.singletonList(
                Arrays.asList(WIDGETS, APP_INFO, REMOVE_FROM_DOCK, CHANGE_ICON, UNINSTALL)),
            AppMenuPlan.groups(in));
    }

    @Test
    public void moveToCategoryAndAddToFolder_areDrawerOnly() {
        AppMenuPlan.Inputs drawer = dockApp();
        drawer.source = AppMenuPlan.Source.UNPINNED;
        drawer.canMoveToCategory = true;
        drawer.canAddToFolder = true;
        assertTrue(AppMenuPlan.groups(drawer).get(0).contains(MOVE_TO_CATEGORY));
        assertTrue(AppMenuPlan.addsToFolder(drawer));

        AppMenuPlan.Inputs bar = barApp();
        bar.onDock = false;
        assertFalse(AppMenuPlan.movesToCategory(bar));
        assertFalse(AppMenuPlan.addsToFolder(bar));

        AppMenuPlan.Inputs home = dockApp();
        home.source = AppMenuPlan.Source.HOME;
        home.canMoveToCategory = true;
        home.canAddToFolder = true;
        assertFalse(AppMenuPlan.addsToFolder(home));
        assertFalse(AppMenuPlan.groups(home).stream().anyMatch(g -> g.contains(ADD_TO_FOLDER)));
    }

    @Test
    public void aBarAppWithRoot_keepsTheRootGroupBeforeEditDock() {
        AppMenuPlan.Inputs in = barApp();
        in.rootActions = true;
        List<List<AppMenuPlan.Row>> groups = AppMenuPlan.groups(in);
        assertEquals(3, groups.size());
        assertEquals(Collections.singletonList(EDIT_DOCK), groups.get(2));
    }
}
