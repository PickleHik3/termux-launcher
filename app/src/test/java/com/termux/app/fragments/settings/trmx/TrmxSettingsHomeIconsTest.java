package com.termux.app.fragments.settings.trmx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import com.termux.shared.termux.settings.registry.SettingDeclarations;

import org.junit.Test;

/**
 * Review P2: under Trmx, Home's label size, label shadow, two-line labels, folders and
 * Labels are reached in Settings' Home group (the Home card also holds some of Home's looks), and
 * so is Lock Home layout, which an upgrade carries over (#550).
 */
public class TrmxSettingsHomeIconsTest {

    @Test public void homesIconAndLabelSettingsAreRowsOfTheHomeGroup() {
        for (String id : new String[] {SettingDeclarations.HOME_LABELS.id,
                SettingDeclarations.HOME_LABEL_SIZE.id, SettingDeclarations.HOME_LABEL_SHADOW.id,
                SettingDeclarations.HOME_LABEL_TWO_LINES.id, SettingDeclarations.HOME_FOLDERS.id,
                SettingDeclarations.HOME_LOCK_LAYOUT.id}) {
            TrmxSettingsTree.Item item = TrmxSettingsTree.setting(id);
            assertNotNull(id + " has a row", item);
            assertEquals(id + " stands in Home", TrmxSettingsTree.Group.HOME, item.group);
        }
    }
}
