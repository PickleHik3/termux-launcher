package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Build;
import android.os.Bundle;

import com.termux.app.launcher.model.AppRef;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** An uninstalled package's items leave Home in one commit: icons, folder places, nothing else. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = android.app.Application.class)
public class LauncherWidgetRepositoryRemoveAppsTest {
    private static final AppRef MAPS = new AppRef("com.maps", "com.maps.Main");
    private static final AppRef WORK_MAPS = new AppRef("com.maps", "com.maps.Main", 10, 7L, true,
        "Work");
    private static final AppRef CLOCK = new AppRef("com.clock", "com.clock.Main");
    private static final AppRef MAIL = new AppRef("com.mail", "com.mail.Main");

    private static Bundle label(String value) {
        Bundle options = new Bundle();
        options.putString(LauncherWidgetRecord.APP_LABEL, value);
        return options;
    }

    private static boolean mapsInOwnProfile(AppRef ref) {
        return "com.maps".equals(ref.packageName) && ref.userSerialNumber < 0;
    }

    @Test public void anIconOfThePackageGoesAndOthersStay() {
        WidgetTestFixtures.Memory memory = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(memory);
        assertNotNull(repository.addApp(MAPS, 0, label("Maps")));
        assertNotNull(repository.addApp(CLOCK, 0, label("Clock")));
        long before = repository.revision();

        assertEquals(1, repository.removeApps(LauncherWidgetRepositoryRemoveAppsTest::mapsInOwnProfile));

        assertNull(repository.get(-1));
        assertNotNull(repository.get(-2));
        assertEquals(before + 1, repository.revision());
        assertTrue("persisted", memory.value.contains("com.clock"));
        assertFalse("persisted", memory.value.contains("com.maps"));
    }

    @Test public void theSamePackageInAnotherProfileStays() {
        LauncherWidgetRepository repository =
            new LauncherWidgetRepository(new WidgetTestFixtures.Memory());
        assertNotNull(repository.addApp(MAPS, 0, label("Maps")));
        assertNotNull(repository.addApp(WORK_MAPS, 0, label("Maps")));

        assertEquals(1, repository.removeApps(LauncherWidgetRepositoryRemoveAppsTest::mapsInOwnProfile));

        assertEquals(1, repository.records().size());
        assertEquals(7L, repository.records().get(0).appRef().userSerialNumber);
    }

    @Test public void nothingToRemoveWritesNothing() {
        WidgetTestFixtures.Memory memory = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(memory);
        assertNotNull(repository.addApp(CLOCK, 0, label("Clock")));
        long before = repository.revision();

        assertEquals(0, repository.removeApps(ref -> false));
        assertEquals(before, repository.revision());
    }

    @Test public void aFolderLosesTheMemberAndFollowsTheFolderRules() {
        LauncherWidgetRepository repository =
            new LauncherWidgetRepository(new WidgetTestFixtures.Memory());
        assertNotNull(repository.addApp(MAPS, 0, label("Maps")));
        assertNotNull(repository.addApp(CLOCK, 0, label("Clock")));
        assertNotNull(repository.addApp(MAIL, 0, label("Mail")));
        assertNotNull(repository.mergeIntoFolder(-1, -2, "Folder"));
        assertNotNull(repository.mergeIntoFolder(-3, -2, "Folder"));
        assertEquals(3, repository.get(-2).folderApps().size());

        assertEquals(1, repository.removeApps(ref -> "com.maps".equals(ref.packageName)));
        assertTrue("two apps stay a folder", repository.get(-2).isFolder());
        assertEquals(2, repository.get(-2).folderApps().size());

        WidgetCellRect cell = repository.get(-2).cell;
        assertEquals(1, repository.removeApps(ref -> "com.mail".equals(ref.packageName)));
        LauncherWidgetRecord icon = repository.get(-2);
        assertTrue("one app left is its own icon", icon.isApp());
        assertEquals("com.clock", icon.appRef().packageName);
        assertEquals("in the folder's cell", cell, icon.cell);

        assertEquals(1, repository.removeApps(ref -> "com.clock".equals(ref.packageName)));
        assertTrue(repository.records().isEmpty());
    }

    @Test public void aFailedWriteChangesNothing() {
        WidgetTestFixtures.Memory memory = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(memory);
        assertNotNull(repository.addApp(MAPS, 0, label("Maps")));
        memory.fail = true;

        assertEquals(-1, repository.removeApps(LauncherWidgetRepositoryRemoveAppsTest::mapsInOwnProfile));
        assertNotNull(repository.get(-1));
    }
}
