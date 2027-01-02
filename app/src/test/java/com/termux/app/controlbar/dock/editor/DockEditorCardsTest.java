package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.app.controlbar.ControlBar;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.models.LauncherToolRegistry;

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

    /**
     * The hub, 2026-12-28: the app list under "App…" could not be scrolled. The card was 65 px taller
     * than the sheet it stands in, and the sheet took every drag, so apps past the eighth were out of reach.
     */
    @Test
    public void theAppListScrollsInACardTallerThanItsSheet() {
        Context context = new android.view.ContextThemeWrapper(mContext,
            com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        java.util.List<DockEditorApps.App> many = new java.util.ArrayList<>();
        for (int i = 0; i < 60; i++) {
            many.add(new DockEditorApps.App(new com.termux.app.launcher.model.LauncherAppEntry(
                new com.termux.app.launcher.model.AppRef("app" + i, "Main"), "App " + i, null)));
        }
        DockEditorApps apps = new DockEditorApps() {
            @Override public android.graphics.drawable.Drawable iconOf(App app) { return null; }
            @Override public java.util.List<App> allApps() { return many; }
            @Override public void fieldFocus(android.view.View field, boolean focused) { }
        };
        android.widget.ScrollView sheet = new android.widget.ScrollView(context);
        android.widget.FrameLayout holder = new android.widget.FrameLayout(context);
        sheet.addView(holder);
        DockEditorController controller = new DockEditorController((DockEditorController.Host)
            java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {DockEditorController.Host.class}, (proxy, method, args) -> null));
        DockEditorCards.build(DockEditorController.Card.APP, holder, controller, apps);
        int width = 400;
        holder.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.UNSPECIFIED);
        int height = holder.getMeasuredHeight() - 60;
        sheet.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY));
        sheet.layout(0, 0, width, height);
        org.junit.Assert.assertTrue("the sheet itself can scroll", sheet.canScrollVertically(1));

        float from = height - 20f;
        long down = android.os.SystemClock.uptimeMillis();
        touch(sheet, down, 0, android.view.MotionEvent.ACTION_DOWN, from);
        for (int step = 1; step <= 10; step++)
            touch(sheet, down, step * 16L, android.view.MotionEvent.ACTION_MOVE, from - step * 15f);
        touch(sheet, down, 300, android.view.MotionEvent.ACTION_CANCEL, from - 150f);

        org.junit.Assert.assertTrue("the drag scrolls the list",
            list(holder).computeVerticalScrollOffset() > 0);
    }

    private static void touch(android.view.View view, long down, long after, int action, float y) {
        android.view.MotionEvent event = android.view.MotionEvent.obtain(down, down + after, action, 200f, y, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    private static androidx.recyclerview.widget.RecyclerView list(android.view.ViewGroup root) {
        for (int i = 0; i < root.getChildCount(); i++) {
            android.view.View child = root.getChildAt(i);
            if (child instanceof androidx.recyclerview.widget.RecyclerView)
                return (androidx.recyclerview.widget.RecyclerView) child;
            androidx.recyclerview.widget.RecyclerView found = child instanceof android.view.ViewGroup
                ? list((android.view.ViewGroup) child) : null;
            if (found != null) return found;
        }
        return null;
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

    /** The hub, 2026-12-28: a Terminal button's card was titled "launcher:entry/terminal". */
    @Test
    public void anAppButtonIsNamedByItsApp() {
        com.termux.app.launcher.data.LauncherAppDataProvider.resetForTest();
        DockAct terminal = DockAct.app(com.termux.app.launcher.LauncherEntries.PACKAGE,
            com.termux.app.launcher.LauncherEntries.TERMINAL);
        String name = mContext.getString(R.string.launcher_entry_terminal);
        assertEquals(name, DockEditorCards.buttonName(mContext, DockButton.of(terminal)));
        assertEquals(mContext.getString(R.string.dock_editor_act,
            mContext.getString(R.string.dock_editor_act_app), name), DockEditorCards.describe(mContext, terminal));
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
