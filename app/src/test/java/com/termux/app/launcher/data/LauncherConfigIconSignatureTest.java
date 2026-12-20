package com.termux.app.launcher.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedFolderItem;
import com.termux.app.launcher.model.PinnedIconOverride;
import com.termux.app.launcher.model.PinnedItem;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A config change keeps the rendered icons unless it changes an icon: dropping them for a pin or
 * a folder blinked every icon of an open drawer to a blank tile.
 */
public class LauncherConfigIconSignatureTest {
    private static final AppRef MAPS = new AppRef("com.maps", "com.maps.Main");
    private static final AppRef MAIL = new AppRef("com.mail", "com.mail.Main");
    private static final PinnedIconOverride PACK =
        new PinnedIconOverride(PinnedIconOverride.SOURCE_ICON_PACK, "com.pack", "maps_alt", "Maps");

    @Test public void pinningAndFolderingKeepTheIcons() {
        LauncherConfigSnapshot before = snapshot(Arrays.asList(new PinnedAppItem(MAPS)), folders());
        Map<String, PinnedFolderItem> withFolder = folders(new PinnedAppItem(MAIL));
        LauncherConfigSnapshot after = snapshot(
            Arrays.asList(new PinnedAppItem(MAPS), new PinnedAppItem(MAIL)), withFolder);

        assertEquals(before.iconSignature(), after.iconSignature());
    }

    @Test public void anIconChosenForAPinOrAFolderedAppChangesThem() {
        LauncherConfigSnapshot plain = snapshot(Arrays.asList(new PinnedAppItem(MAPS)), folders());
        LauncherConfigSnapshot pinIcon = snapshot(Arrays.asList(new PinnedAppItem(MAPS, PACK)),
            folders());
        LauncherConfigSnapshot folderIcon = snapshot(Arrays.asList(new PinnedAppItem(MAPS)),
            folders(new PinnedAppItem(MAIL, PACK)));

        assertNotEquals(plain.iconSignature(), pinIcon.iconSignature());
        assertNotEquals(plain.iconSignature(), folderIcon.iconSignature());
    }

    @Test public void anAppWideIconChangesThem() {
        List<PinnedItem> dock = Arrays.asList(new PinnedAppItem(MAPS));
        assertNotEquals(snapshot(dock, folders()).iconSignature(),
            new LauncherConfigSnapshot(2, dock, folders(),
                "[{\"package\":\"com.maps\",\"iconOverride\":{}}]").iconSignature());
    }

    private static LauncherConfigSnapshot snapshot(List<PinnedItem> dock,
                                                   Map<String, PinnedFolderItem> folders) {
        return new LauncherConfigSnapshot(1, new ArrayList<>(dock), folders, "[]");
    }

    private static Map<String, PinnedFolderItem> folders(PinnedAppItem... apps) {
        Map<String, PinnedFolderItem> folders = new LinkedHashMap<>();
        if (apps.length == 0) return folders;
        PinnedFolderItem folder = new PinnedFolderItem("f1", "Work");
        folder.apps.addAll(Arrays.asList(apps));
        folders.put(folder.id, folder);
        return folders;
    }
}
