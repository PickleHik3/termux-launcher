package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockLimits;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The Assistant's button goes where there is room, beside the Apps where there is none, and takes nothing away. */
public class DockAssistantItemTest {
    private static final int C = DockLayout.UNITS / 10;

    private static DockLayout keys(int count) {
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < count; i++) items.add(DockItem.button(DockButton.of(DockAct.key(i % 2 == 0 ? "esc" : "tab")), i * C, C));
        return DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false, items)));
    }

    private static DockLayout apps(int cells) {
        return DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, cells * C)))));
    }

    private static int items(DockLayout layout) {
        int n = 0;
        for (DockRow row : layout.rows()) for (List<DockItem> page : row.pages()) n += page.size();
        return n;
    }

    @Test public void itIsAddedWhereThereIsRoom() {
        DockLayouts before = DockLayouts.linked(apps(8), keys(4));
        assertFalse(DockAssistantItem.isOn(before));
        DockLayouts after = DockAssistantItem.with(before);
        assertTrue(DockAssistantItem.isOn(after));
        for (DockLayoutKind each : Arrays.asList(DockLayoutKind.HOME, DockLayoutKind.TERMINAL, DockLayoutKind.LINUX_APPS)) {
            assertTrue(each.name(), after.of(each).holds(DockBlock.ASSISTANT));
            assertEquals(each.name(), items(before.of(each)) + 1, items(after.of(each)));
        }
        assertFalse(DockLimits.check(after).isProblem());
        assertSame("once only", after, DockAssistantItem.with(after));
    }

    @Test public void appsThatFillTheirRowGiveUpACell() {
        DockLayouts after = DockAssistantItem.with(DockLayouts.linked(apps(10), keys(4)));
        assertTrue(after.of(DockLayoutKind.HOME).holds(DockBlock.ASSISTANT));
        assertTrue(after.of(DockLayoutKind.HOME).holds(DockBlock.PINNED_APPS));
        assertFalse(DockLimits.check(after).isProblem());
    }

    @Test public void aDockThatIsFullStaysAsItIs() {
        DockLayouts before = DockLayouts.linked(keys(10), keys(10));
        assertEquals(before, DockAssistantItem.with(before));
    }
}
