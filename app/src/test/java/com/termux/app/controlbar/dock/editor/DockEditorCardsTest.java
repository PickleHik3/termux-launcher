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
    public void aStepperThatCannotStepIsDimmedButStillAnswersATap() {
        Context context = new android.view.ContextThemeWrapper(mContext,
            com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        android.widget.LinearLayout column = new android.widget.LinearLayout(context);
        int[] taps = {0, 0};
        DockEditorCards.stepper(context, column, R.string.dock_editor_less, "2", false, false, true, true,
            () -> taps[0]++, () -> taps[1]++);
        android.view.View minus = describing(column, context.getString(R.string.dock_editor_less));
        android.view.View plus = describing(column, context.getString(R.string.dock_editor_more));
        assertEquals(DockEditorCards.DISABLED_ALPHA, minus.getAlpha(), 0f);
        assertEquals(DockEditorCards.DISABLED_ALPHA, plus.getAlpha(), 0f);
        org.junit.Assert.assertTrue(minus.isEnabled());
        org.junit.Assert.assertTrue(plus.isEnabled());
        minus.performClick();
        plus.performClick();
        assertEquals("the refusal is the step's to say", 1, taps[0]);
        assertEquals(1, taps[1]);
        assertEquals(context.getString(R.string.dock_editor_step_unavailable),
            String.valueOf(androidx.core.view.ViewCompat.getStateDescription(plus)));
    }

    @Test
    public void aStepperWithNothingToSayStaysDisabled() {
        Context context = new android.view.ContextThemeWrapper(mContext,
            com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        android.widget.LinearLayout column = new android.widget.LinearLayout(context);
        int[] taps = {0, 0};
        DockEditorCards.stepper(context, column, R.string.dock_editor_less, "2", false, false,
            () -> taps[0]++, () -> taps[1]++);
        android.view.View minus = describing(column, context.getString(R.string.dock_editor_less));
        android.view.View plus = describing(column, context.getString(R.string.dock_editor_more));
        org.junit.Assert.assertFalse(minus.isEnabled());
        org.junit.Assert.assertFalse(plus.isEnabled());
        org.junit.Assert.assertNull(androidx.core.view.ViewCompat.getStateDescription(plus));
    }

    /** The button does Docked and says so on its face, so its card shows Docked chosen too. */
    @Test
    public void aButtonSavedForTheSplitKeyboardShowsDockedChosen() {
        Context context = new android.view.ContextThemeWrapper(mContext,
            com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        android.widget.LinearLayout column = new android.widget.LinearLayout(context);
        String saved = "keyboard.set_form:form=split";
        com.termux.app.controlbar.dock.DockCatalogue.Button button =
            com.termux.app.controlbar.dock.DockCatalogue.ofAction(saved);
        DockEditorCards.valueChoices(context, column, button, button.valueIn(saved), value -> {});
        java.util.List<String> chosen = new java.util.ArrayList<>();
        collectChosen(column, chosen);
        assertEquals(java.util.Collections.singletonList(
            com.termux.app.controlbar.ControlBar.actionValueName(context, button, "docked")), chosen);
    }

    private static void collectChosen(android.view.View root, java.util.List<String> chosen) {
        if (root instanceof android.widget.TextView && root.isSelected())
            chosen.add(String.valueOf(((android.widget.TextView) root).getText()));
        if (!(root instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup group = (android.view.ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) collectChosen(group.getChildAt(i), chosen);
    }

    private static android.view.View describing(android.view.View root, CharSequence words) {
        if (words.equals(root.getContentDescription())) return root;
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                android.view.View found = describing(group.getChildAt(i), words);
                if (found != null) return found;
            }
        }
        return null;
    }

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
