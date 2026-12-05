package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.app.controlbar.ControlBar;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** The editor names a launcher action the way the Dock does, never by its id (ADR 0051). */
@RunWith(RobolectricTestRunner.class)
public class DockEditorCardsTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Test
    public void aRegisteredActionUsesItsTitleOnTheChipAndInTheSummary() {
        String title = ControlBar.actionName(mContext, "window.new");
        DockButton button = DockButton.of(DockAct.action("window.new"));
        assertEquals(title, DockEditorCards.buttonName(mContext, button));
        String summary = DockEditorCards.describe(mContext, DockAct.action("window.new"));
        assertEquals(mContext.getString(R.string.dock_editor_act,
            mContext.getString(R.string.dock_editor_act_action), title), summary);
    }

    @Test
    public void anUnknownActionIsCalledAction() {
        assertEquals(mContext.getString(R.string.dock_button_action),
            DockEditorCards.actionName(mContext, "no.such.action"));
    }

    @Test
    public void noRegisteredActionIsNamedByItsId() {
        for (LauncherToolRegistry.ToolMetadata tool : LauncherToolRegistry.getInstance().getTools()) {
            if (!DockAct.isWord(tool.name)) continue;
            String name = DockEditorCards.actionName(mContext, tool.name);
            assertFalse(tool.name + " is named by its id", name.contains(tool.name));
        }
    }

    @Test
    public void theLabelHintIsTheDefaultFaceWhateverLabelIsSet() {
        DockButton plain = DockButton.of(DockAct.action("window.new"));
        assertEquals(DockEditorCards.buttonName(mContext, plain),
            DockEditorCards.labelHint(mContext, plain.withLabel("Go")));
        assertEquals(DockEditorCards.buttonName(mContext, plain),
            DockEditorCards.labelHint(mContext, plain));
    }
}
