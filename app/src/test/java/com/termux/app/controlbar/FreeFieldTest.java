package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.models.LauncherToolRegistry;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** When the Assistant's page draws its Dock, and which of the user's buttons its field carries when it does not. */
public class FreeFieldTest {

    private static final int W = DockLayout.STANDARD_WIDTH;
    private static final DockButton CHATS = button(LauncherToolRegistry.TOOL_ASSISTANT_CHATS);
    private static final DockButton SEARCH = button("search.open");

    private static DockButton button(String action) {
        return DockButton.of(DockAct.action(action));
    }

    private static DockLayout layout(DockRow.Show show, DockItem... items) {
        return DockLayout.of(Collections.singletonList(DockRow.of(show, false, Arrays.asList(items))));
    }

    @Test
    public void buttonsAndTheModelAreCarriedAndWhatDrawsItselfIsNot() {
        assertTrue("nothing of the user's", FreeField.carries(null));
        assertTrue(FreeField.carries(layout(DockRow.Show.ALWAYS, DockItem.button(CHATS, 0), DockItem.block(DockBlock.MODEL, W, W))));
        assertFalse(FreeField.carries(layout(DockRow.Show.ALWAYS, DockItem.button(CHATS, 0), DockItem.block(DockBlock.CLOCK, W, 2 * W))));
    }

    @Test
    public void theUsersOwnButtonsKeepTheirOrderAndThoseWithAPlaceAreNotShownTwice() {
        DockButton mine = button("workspace.new");
        DockLayout all = layout(DockRow.Show.ALWAYS, DockItem.button(CHATS, 0), DockItem.button(SEARCH, W),
            DockItem.button(button(LauncherToolRegistry.TOOL_ASSISTANT_SHARE_TERMINAL), 2 * W), DockItem.button(mine, 3 * W));
        assertEquals(Arrays.asList(SEARCH, mine), FreeField.own(all));
        assertTrue(FreeField.own(null).isEmpty());
    }

    @Test
    public void theWayToTheChatsIsThereUnlessTheUserTookItAway() {
        assertTrue(FreeField.leadsToChats(null));
        assertTrue(FreeField.leadsToChats(layout(DockRow.Show.ALWAYS, DockItem.button(CHATS, 0))));
        assertFalse(FreeField.leadsToChats(layout(DockRow.Show.ALWAYS, DockItem.button(SEARCH, 0))));
    }
}
