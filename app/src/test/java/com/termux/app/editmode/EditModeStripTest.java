package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.editmode.EditModeController.Card;
import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTerlLookStore;
import com.termux.app.look.TerlLookStore;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.List;

/**
 * Edit mode's strip switches cards (terl-integration-1): with any card open its chips still stand,
 * and each opens its own card over the one open, lit while it is. Round 1 found the chips gone
 * beside an open card, so every tap where they had stood left the Home card up.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
public class EditModeStripTest {

    private EditModeController controller;
    private FrameLayout layer;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        layer = new FrameLayout(activity);
        activity.setContentView(layer);
        TerlLookStore looks = new StoredTerlLookStore(new MemoryLookStore());
        controller = new EditModeController(new TestHost() {
            @Override public void copyAsConfig(@NonNull String id) { copied.add(id); }
            @Override public void openExtraKeys() { opened.add("keys"); }
            @Override public void openKeyboardStyle() { opened.add("style"); }
            @NonNull @Override public Context context() { return activity; }
            @Nullable @Override public ViewGroup editorLayer() { return layer; }
            @NonNull @Override public TerlLookStore looks() { return looks; }
            @Nullable @Override public View keyboardView() { return keyboardUp ? keys : null; }
            @Override public boolean isKeyboardShown() { return keyboardUp; }
            @Override public boolean showKeyboard() { return false; }
            @Override public void hideKeyboard() { }
            @Nullable @Override public EditSession.Launcher launcher() { return null; }
            @NonNull @Override public List<com.termux.app.launcher.data.IconPackChoices.Entry> iconPacks() {
                return Collections.emptyList();
            }
            @Override public void warmIconPack(@NonNull String pack) { }
            @Nullable @Override public EditSession.Wallpaper wallpaper() { return null; }
            @Nullable @Override public EditSession.Home home() { return null; }
            @Override public void onWallpaperTap(@Nullable Runnable tap) { }
            @Nullable @Override public LegibilityMeter.Reading legibility() { return null; }
            @Override public void onLeft() { }
            @Nullable @Override public EditSession.Bar bar() { return withBar ? bar : null; }
            @Nullable @Override public View barView() { return barStand; }
            @Nullable @Override public View statusStrip() { return statusStand; }
            @Override public void liftBar(int px) {
                lifted = px;
                if (barStand != null) barStand.setTranslationY(ride - px);
            }
            @Nullable @Override public View azLetters() { return azColumn; }
            @Override public boolean raiseBar() { return false; }
            @Override public void lowerBar() { }
            @Override public void onBarTap(@Nullable Runnable tap) { }
            @Nullable @Override public EditSession.Keyed windows() { return windows; }
            @Override public void onWindowTap(@Nullable Runnable tap) { }
            @NonNull @Override public List<String[]> installedFonts() { return Collections.emptyList(); }
            @Override public void openFonts() { }
            @NonNull @Override public List<EditOutlines.Window> windowsOnScreen() { return onScreen; }
            @Nullable @Override public EditOutlines.Box homeOnScreen() { return homeOnScreen; }
            @Override public void onWindowsAtRest(@Nullable Runnable atRest) { windowsAtRest = atRest; }
        });
    }

    /** The windows the host reports on screen (screen px), and Home's page when it is in front. */
    @NonNull private List<EditOutlines.Window> onScreen = Collections.emptyList();
    @Nullable private EditOutlines.Box homeOnScreen;
    /** What edit mode asked to hear when the windows come to rest. */
    @Nullable private Runnable windowsAtRest;

    /** The launcher keyboard's view, on screen at the layer's bottom while {@link #keyboardUp}. */
    @Nullable private View keys;
    private boolean keyboardUp;

    /** The host as the activity's is: the Windows card's and Copy as config's sub-interfaces. */
    private interface TestHost extends EditModeController.WindowsHost, EditModeController.ConfigHost,
        EditModeController.OutlineHost, EditModeController.KeyboardHost { }

    /** The Keyboard card's links taken: "keys" and "style". */
    private final List<String> opened = new java.util.ArrayList<>();

    /** The ids Copy as config was asked for. */
    private final List<String> copied = new java.util.ArrayList<>();

    /** Whether the host has a control bar; the round-1 tests ran with none. */
    private boolean withBar;
    /** The control bar's view, on screen at the layer's bottom when a test puts it there. */
    @Nullable private View barStand;
    /** The status bar's strip on top, when a test stands one. */
    @Nullable private View statusStand;
    private int lifted;
    /** The keyboard's ride on the bar, a translation as ControlBar.ride writes it. */
    private float ride;

    private final EditSession.Bar bar = new EditSession.Bar() {
        boolean reading = true;
        String rail = RAIL_RIGHT;
        @Override public boolean reading() { return reading; }
        @Override public void setReading(boolean on) { reading = on; }
        @NonNull @Override public String railSide() { return rail; }
        @Override public void setRailSide(@NonNull String side) { rail = side; }
        @NonNull @Override public List<String> toolOptions(@NonNull String place) {
            return java.util.Arrays.asList("keyboard", "split");
        }
        @NonNull @Override public String tools(@NonNull String place) { return "keyboard,split"; }
        @Override public void setTools(@NonNull String place, @NonNull String tools) { }
    };

    private final EditSession.Keyed windows = new EditSession.Keyed() {
        final java.util.Map<String, Object> values = new java.util.HashMap<>();
        {
            values.put(MARGIN, 8);
            values.put(UNFOCUSED_DIM, 0);
            values.put(RIM_COLOUR, "accent");
            values.put(CONTRAST, "default");
            values.put(EFFECT, "none");
            values.put(FONT, "");
            values.put(CURSOR_TRAIL, "off:comet");
        }
        @Nullable @Override public Object get(@NonNull String key) { return values.get(key); }
        @Override public void set(@NonNull String key, @NonNull Object value) { values.put(key, value); }
    };

    private void idle() {
        layer.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY));
        layer.layout(0, 0, 1080, 2340);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** The strip's chip that reads {@code label}, or null when none shows. */
    @Nullable
    private TextView chip(@NonNull String label) {
        return find(layer, label);
    }

    @Nullable
    private static TextView find(@NonNull View view, @NonNull String label) {
        // A hidden card's rows are not on screen (the Text tab's cursor Bar is not the strip's Bar).
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof TextView && label.contentEquals(((TextView) view).getText())
                && view.isClickable() && view.getVisibility() == View.VISIBLE) {
            return (TextView) view;
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            TextView found = find(group.getChildAt(i), label);
            if (found != null) return found;
        }
        return null;
    }

    /** The strip's glyph button named {@code spoken}, or null. */
    @Nullable
    private View glyph(@NonNull String spoken) {
        return described(layer, spoken);
    }

    private String label(int res) {
        return layer.getContext().getString(res);
    }



    @Test public void undoRevertAndDoneStayInReachWithACardOpen() {
        controller.open(Card.HOME);
        idle();
        View done = glyph(label(com.termux.R.string.edit_mode_done_label_none));
        assertNotNull(done);
        assertTrue("Done is on screen", done.getWidth() > 0 && done.getRight() <= 1080);
        assertNotNull(glyph(label(com.termux.R.string.edit_mode_undo_label_none)));
        done.performClick();
        assertFalse(controller.isOpen());
        assertNull(controller.openCard());
    }

    /**
     * Review P3-6, the cards' rule (glyphs, not text): the Keyboard card's Keyboard style is a
     * glyph button that is the action, named for TalkBack, with no caption line.
     */
    @Test public void theKeyboardCardsStyleLinkIsAGlyphAndTheExtraKeysSwitchIsGone() {
        controller.open(Card.KEYBOARD);
        idle();
        View style = described(layer, label(com.termux.R.string.edit_mode_keyboard_style));
        assertTrue("Keyboard style is a glyph", style instanceof android.widget.ImageButton);
        assertNull("no text action", chip("Open"));
        // The strip's switch and its pencil are gone: its keys are Dock buttons now.
        assertNull(described(layer, label(com.termux.R.string.edit_mode_extra_keys)));
        assertNull(described(layer, label(com.termux.R.string.edit_mode_edit_keys)));

        style.performClick();
        assertEquals(java.util.Arrays.asList("style"), opened);
    }

    @Nullable
    private static View described(@NonNull View view, @NonNull String name) {
        if (view.getVisibility() != View.VISIBLE) return null;
        // A control named for TalkBack: a glyph or a switch, not a chip or a label.
        if (view.getClass() != TextView.class
            && name.contentEquals(String.valueOf(view.getContentDescription())))
            return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = described(group.getChildAt(i), name);
            if (found != null) return found;
        }
        return null;
    }

    /** #483: at rest Undo and Revert are dimmed and disabled, Done is an empty ring, no badge. */
    @Test public void atRestUndoAndRevertAreDimmedAndDoneIsAnEmptyRing() {
        controller.open(Card.HOME);
        idle();
        View undo = glyph(label(com.termux.R.string.edit_mode_undo_label_none));
        View revert = glyph(label(com.termux.R.string.edit_mode_revert_label_none));
        EditGlyphButton done = (EditGlyphButton) glyph(label(com.termux.R.string.edit_mode_done_label_none));
        assertNotNull(undo);
        assertNotNull(revert);
        assertNotNull(done);
        assertFalse(undo.isEnabled());
        assertFalse(revert.isEnabled());
        assertTrue(undo.getAlpha() < 1f && revert.getAlpha() < 1f);
        assertTrue(done.isEnabled());
        assertEquals("", done.badgeText().toString());
        assertNull("no words on the bar", chip("Undo"));
        assertNull(chip("Revert"));
        assertNull(chip("Done"));
        assertNull(chip("No changes"));
    }





    @Test public void chipsStandInTwoRowsWithTheButtonsEndingTheSecond() {
        // Global, Wallpaper, Home, Dock / Workspace, Keyboard at 360 dp less the strip's padding.
        EditStripChips.Flow flow = EditStripChips.flow(340, new int[] {60, 90, 60, 60, 90, 80}, 136, 4);
        assertEquals(0, flow.chipLine[0]);
        assertEquals(0, flow.chipLine[3]);
        assertEquals("Workspace starts the second row", 1, flow.chipLine[4]);
        assertEquals(1, flow.chipLine[5]);
        assertEquals(0, flow.chipX[4]);
        assertEquals("the glyphs fit beside the second row", 1, flow.actionsLine);
        assertEquals(2, flow.lines());
    }

    /** 1.3x font: chips 30 % wider; every chip still whole and inside the row, in order. */
    @Test public void theRowsFitAt360dpAndLargeText() {
        int[] base = {64, 96, 62, 56, 94, 82};
        int[] chips = new int[base.length];
        for (int i = 0; i < chips.length; i++) chips[i] = Math.round(base[i] * 1.3f);
        EditStripChips.Flow flow = EditStripChips.flow(340, chips, 3 * 48, 4);
        int[] right = new int[flow.lines()];
        for (int i = 0; i < chips.length; i++) {
            assertEquals("chip " + i + " whole", chips[i], flow.chipWidth[i]);
            right[flow.chipLine[i]] = Math.max(right[flow.chipLine[i]], flow.chipX[i] + flow.chipWidth[i]);
            if (i > 0) assertTrue("in order", flow.chipLine[i] >= flow.chipLine[i - 1]);
        }
        for (int r : right) assertTrue(r <= 340);
        assertTrue("Workspace never shares Dock's row", flow.chipLine[4] > flow.chipLine[3]);
        assertEquals("Keyboard follows Workspace", flow.chipLine[4], flow.chipLine[5]);
    }

    @Test public void buttonsThatDoNotFitBesideTheLastChipsTakeALineOfTheirOwn() {
        EditStripChips.Flow full = EditStripChips.flow(300, new int[] {70, 70, 70, 70, 120, 120}, 150, 4);
        assertEquals(2, full.actionsLine);
    }

    @Test public void aChipWiderThanTheRowIsNarrowedToIt() {
        EditStripChips.Flow flow = EditStripChips.flow(100, new int[] {150}, 90, -1);
        assertEquals(100, flow.chipWidth[0]);
        assertEquals(1, flow.actionsLine);
    }

    @Test public void theChipsRuleStandsBesideAnyOpenCard() {
        for (Card open : new Card[] {null, Card.HOME, Card.GLOBAL, Card.WALLPAPER, Card.BAR, Card.WINDOWS}) {
            assertTrue(EditStripChips.shown(Card.GLOBAL, true));
            assertTrue(EditStripChips.shown(Card.HOME, true));
        }
        // Updated for the review of round 2: the Keyboard chip stands with the keyboard up too.
        assertTrue(EditStripChips.shown(Card.KEYBOARD, true));
        assertFalse(EditStripChips.shown(Card.BAR, false));
        assertTrue(EditStripChips.lit(Card.HOME, Card.HOME));
        assertFalse(EditStripChips.lit(Card.HOME, Card.GLOBAL));
        assertFalse(EditStripChips.lit(Card.HOME, null));
    }

    @Nullable
    private static EditStripLayout strip(@NonNull View view) {
        if (view instanceof EditStripLayout) return (EditStripLayout) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            EditStripLayout found = strip(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private static int screenTop(@NonNull View view) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        return at[1];
    }

    /** Round 3: the strip jumped up when the Bar card opened; it keeps the bottom and the bar stands above it. */
    @Test public void theStripKeepsTheBottomAndTheBarStandsAboveItWhenItsCardOpens() {
        withBar = true;
        barStand = new View(layer.getContext());
        layer.addView(barStand, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 120,
            android.view.Gravity.BOTTOM));
        controller.open(null);
        idle();
        idle();
        EditStripLayout strip = strip(layer);
        assertNotNull(strip);
        int stripTop = screenTop(strip);
        assertTrue("the bar is lifted clear of the strip", lifted > 0);
        assertTrue(screenTop(barStand) + barStand.getHeight() <= stripTop);

        controller.openCard(Card.BAR);
        idle();
        idle();
        assertEquals(Card.BAR, controller.openCard());
        assertEquals("the strip stays where it was", stripTop, screenTop(strip));
        assertTrue(screenTop(barStand) + barStand.getHeight() <= stripTop);

        controller.leave();
        assertEquals("leaving puts the bar back", 0, lifted);
    }

    /**
     * Decided 2026-11-28: the card edit mode raises never covers the bar (nor Home's A-Z row it
     * carries): every card stands above the lifted bar, which stands above the strip.
     */
    @Test public void everyCardStandsAboveTheLiftedBar() {
        withBar = true;
        barStand = new View(layer.getContext());
        layer.addView(barStand, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 120,
            android.view.Gravity.BOTTOM));
        controller.open(null);
        idle();
        idle();
        for (Card card : new Card[] {Card.GLOBAL, Card.WALLPAPER, Card.HOME, Card.BAR, Card.WINDOWS}) {
            controller.openCard(card);
            idle();
            idle();
            View open = openCardView(layer);
            assertNotNull(card + " shows", open);
            assertTrue(card + "'s card stands above the bar",
                screenTop(open) + open.getHeight() <= screenTop(barStand));
        }
    }

    /** Home's A–Z letters as a column, when a test stands one on an edge. */
    @Nullable private View azColumn;

    /** Decided 2026-11-28: no card covers Home's A–Z letters standing on the left or right edge. */
    @Test public void noCardCoversTheAzColumnOnEitherEdge() {
        for (int gravity : new int[] {android.view.Gravity.START, android.view.Gravity.END}) {
            azColumn = new View(layer.getContext());
            layer.addView(azColumn, new FrameLayout.LayoutParams(60, 1200,
                gravity | android.view.Gravity.BOTTOM));
            controller.open(null);
            idle();
            for (Card card : new Card[] {Card.GLOBAL, Card.HOME, Card.WALLPAPER}) {
                controller.openCard(card);
                idle();
                idle();
                View open = openCardView(layer);
                assertNotNull(card + " shows", open);
                int left = screenLeft(open);
                int right = left + open.getWidth();
                int azLeft = screenLeft(azColumn);
                int azRight = azLeft + azColumn.getWidth();
                assertTrue(card + " keeps clear of the letters (" + left + ".." + right + " vs "
                    + azLeft + ".." + azRight + ")", right <= azLeft || left >= azRight);
            }
            controller.leave();
            layer.removeView(azColumn);
        }
        azColumn = null;
    }

    private static int screenLeft(@NonNull View view) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        return at[0];
    }

    /** The card edit mode shows now: the visible, clickable panel above the strip. */
    @Nullable
    private View openCardView(@NonNull ViewGroup root) {
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof android.widget.ScrollView && child.getVisibility() == View.VISIBLE) return child;
            if (child instanceof ViewGroup) {
                View found = openCardView((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }


    @Nullable
    private static TextView labelled(@NonNull View view, @NonNull String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return (TextView) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            TextView found = labelled(group.getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }

    /** #454's remainder: a hold on a card's row offers Copy as config, the control's registry id. */
    @Test public void aHoldOnACardsRowOffersCopyAsConfig() {
        withBar = true;
        controller.open(Card.BAR);
        idle();
        TextView dockMargin = labelled(layer, label(com.termux.R.string.edit_mode_margin));
        assertTrue("the Dock has no Margin row (#499)", dockMargin == null || !dockMargin.isShown());
        controller.openCard(Card.GLOBAL);
        idle();
        TextView margin = labelled(layer, label(com.termux.R.string.edit_mode_margin));
        assertNotNull(margin);
        View head = (View) margin.getParent();
        assertTrue(head.performLongClick());
        android.widget.PopupMenu menu = controller.copyMenu();
        assertNotNull(menu);
        assertEquals(label(com.termux.R.string.terl_settings_copy_as_config),
            menu.getMenu().getItem(0).getTitle().toString());
        assertTrue(menu.getMenu().performIdentifierAction(menu.getMenu().getItem(0).getItemId(), 0));
        assertEquals(java.util.Collections.singletonList("windows.gap"), copied);
    }

    /** Review of round 3: the menu was kept after edit mode left, holding the closed card. */
    @Test public void leavingEditModeTakesTheCopyMenuWithIt() {
        controller.open(Card.GLOBAL);
        idle();
        View head = (View) labelled(layer, label(com.termux.R.string.edit_mode_margin)).getParent();
        assertTrue(head.performLongClick());
        assertNotNull(controller.copyMenu());
        controller.leave();
        assertNull(controller.copyMenu());

        controller.open(Card.GLOBAL);
        idle();
        head = (View) labelled(layer, label(com.termux.R.string.edit_mode_margin)).getParent();
        assertTrue(head.performLongClick());
        controller.carry();
        assertNull("a recreate takes it too", controller.copyMenu());
    }

    @Test public void aRowWithNoRegistryIdOffersNothing() {
        controller.open(Card.WINDOWS);
        idle();
        TextView font = labelled(layer, label(com.termux.R.string.edit_mode_font));
        assertNotNull("the Windows card's Font row is there", font);
        assertFalse(font.isLongClickable());
        TextView gap = labelled(layer, "Gap");
        assertNotNull("the Workspace card has the windows' own Gap row", gap);
        TextView dim = labelled(layer, label(com.termux.R.string.edit_mode_unfocused_dim));
        assertNotNull(dim);
        assertTrue("a row with an id offers it", ((View) dim.getParent()).isLongClickable());
    }


    /** Review of round 3: the lift was read off the bar mid-ride; a ride never changes it. */
    @Test public void theBarsRideNeverChangesItsLiftAboveTheStrip() {
        withBar = true;
        barStand = new View(layer.getContext());
        layer.addView(barStand, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 120,
            android.view.Gravity.BOTTOM));
        controller.open(null);
        idle();
        idle();
        int settled = lifted;
        assertTrue(settled > 0);

        // The keyboard comes up: the bar rides up by a translation, mid-slide, and a layout runs.
        ride = -400f;
        barStand.setTranslationY(ride - lifted);
        layer.requestLayout();
        idle();
        idle();
        assertEquals("the lift is the laid-out bar's, whatever the ride", settled, lifted);
    }

    // ---------------------------------------------------------------- live labels (round 5)

    @Nullable
    private static EditOutlinesView outlinesView(@NonNull View view) {
        if (view instanceof EditOutlinesView) return (EditOutlinesView) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            EditOutlinesView found = outlinesView(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    @Nullable
    private static EditOutlines.Outline outline(@NonNull EditOutlinesView view, @NonNull EditOutlines.Surface surface) {
        for (EditOutlines.Outline outline : view.outlines()) if (outline.surface == surface) return outline;
        return null;
    }

    /** A window at {@code left..right, top..bottom} of the layer, reported in screen px. */
    @NonNull
    private EditOutlines.Window windowAt(int left, int top, int right, int bottom, @NonNull String name) {
        int[] at = new int[2];
        layer.getLocationOnScreen(at);
        return new EditOutlines.Window(new EditOutlines.Box(at[0] + left, at[1] + top, at[0] + right,
            at[1] + bottom), 30f, name);
    }

    @Test
    public void statusOutlineAlignsWithLeftSystemBarInset() {
        withBar = true;
        statusStand = new View(layer.getContext());
        layer.addView(statusStand, new FrameLayout.LayoutParams(300, 90));
        statusStand.setTranslationX(100);
        statusStand.setTranslationY(60);
        idle();
        controller.open(null);
        idle();
        EditOutlinesView view = outlinesView(layer);
        assertNotNull(view);
        // A left navigation bar: the overlay pads in by 80 px, its outlines view with it.
        ((View) view.getParent()).setPadding(80, 0, 0, 0);
        idle();
        controller.open(null);
        idle();
        view = outlinesView(layer);
        EditOutlines.Outline status = outline(view, EditOutlines.Surface.STATUS);
        assertNotNull(status);
        int[] strip = new int[2];
        int[] own = new int[2];
        statusStand.getLocationOnScreen(strip);
        view.getLocationOnScreen(own);
        assertEquals(strip[0] - own[0], status.box.left, 0f);
        assertEquals(strip[1] - own[1], status.box.top, 0f);
    }

    @Test
    public void registeredWallpaperCardUsesTallRoom() {
        withBar = true;
        statusStand = new View(layer.getContext());
        layer.addView(statusStand, new FrameLayout.LayoutParams(300, 90));
        idle();
        View[] built = new View[1];
        boolean[] framing = {false};
        controller.registerCard(com.termux.app.things.ThingIds.WALLPAPER, new com.termux.app.things.ThingCard() {
            @NonNull @Override public View build(@NonNull Context context, @NonNull com.termux.app.things.Thing thing) {
                built[0] = new View(context);
                built[0].setMinimumHeight(6000);
                return built[0];
            }

            @Override public boolean tallRoom() {
                return !framing[0];
            }
        });
        controller.openOn(com.termux.app.things.ThingIds.WALLPAPER);
        idle();
        View panel = (View) built[0].getParent();
        float density = layer.getResources().getDisplayMetrics().density;
        int gap = Math.round(12 * density);
        assertTrue("reaches the gap under the status bar", panel.getTop() <= 90 + gap + 1);
        assertTrue("not into the status bar", panel.getTop() >= 90 + gap - 1);
        // While the card frames the photo it keeps the ordinary cap, so the preview stays in reach.
        framing[0] = true;
        panel.requestLayout();
        idle();
        assertTrue("framing: the ordinary cap", panel.getHeight() <= Math.round(0.55f * 2340) + 1);
        framing[0] = false;
        panel.requestLayout();
        idle();
        assertTrue("back to the tall limit", panel.getTop() <= 90 + gap + 1);
        // With the keyboard up the card stays above it.
        keys = new View(layer.getContext());
        layer.addView(keys, new FrameLayout.LayoutParams(1080, 700, android.view.Gravity.BOTTOM));
        keyboardUp = true;
        controller.leave();
        idle();
        controller.open(null);
        idle();
        controller.openOn(com.termux.app.things.ThingIds.WALLPAPER);
        idle();
        View again = (View) built[0].getParent();
        int[] panelAt = new int[2];
        int[] keysAt = new int[2];
        again.getLocationOnScreen(panelAt);
        keys.getLocationOnScreen(keysAt);
        assertTrue("above the keyboard", panelAt[1] + again.getHeight() <= keysAt[1]);
    }

    @Test
    public void statusLabelsFollowPlacement() {
        withBar = true;
        // Top: the host hands over the strip, and its outline (with the pill) is drawn.
        statusStand = new View(layer.getContext());
        layer.addView(statusStand, new FrameLayout.LayoutParams(300, 90));
        idle();
        controller.open(null);
        idle();
        assertNotNull("Top: the strip is outlined", outline(outlinesView(layer), EditOutlines.Surface.STATUS));
        controller.leave();
        idle();
        // Dock and Hidden: the host has no strip (the Dock carries the status blocks, or none is
        // drawn), so edit mode draws no Status outline of its own.
        layer.removeView(statusStand);
        statusStand = null;
        for (String placement : new String[] {"Dock", "Hidden"}) {
            controller.open(null);
            idle();
            assertNull(placement + ": no Status outline",
                outline(outlinesView(layer), EditOutlines.Surface.STATUS));
            controller.leave();
            idle();
        }
    }

    @Test
    public void editModeLabelsTheWorkspacesWindowsTheFrameAndTheBar() {
        withBar = true;
        barStand = new View(layer.getContext());
        layer.addView(barStand, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 120,
            android.view.Gravity.BOTTOM));
        idle();
        onScreen = java.util.Arrays.asList(windowAt(20, 100, 200, 700, "fish"),
            windowAt(210, 100, 400, 700, "vim"));
        controller.open(null);
        idle();
        EditOutlinesView view = outlinesView(layer);
        assertNotNull("edit mode draws its live labels", view);
        EditOutlines.Outline frame = outline(view, EditOutlines.Surface.WALLPAPER);
        assertNotNull(frame);
        assertEquals(label(com.termux.R.string.edit_mode_wallpaper_chip), frame.label);
        int windows = 0;
        for (EditOutlines.Outline outline : view.outlines()) {
            if (outline.surface != EditOutlines.Surface.WINDOW) continue;
            windows++;
            if (outline.label.equals("fish")) assertEquals(new EditOutlines.Box(20, 100, 200, 700), outline.box);
        }
        assertEquals(2, windows);
        EditOutlines.Outline bar = outline(view, EditOutlines.Surface.BAR);
        assertNotNull(bar);
        assertEquals(label(com.termux.R.string.edit_mode_card_control_bar), bar.label);
        assertNull("no Home on a Workspace", outline(view, EditOutlines.Surface.HOME));
    }

    @Test
    public void theOpenCardsSurfaceIsLitAndTheWallpaperChipOpensItsCard() {
        int[] at = new int[2];
        layer.getLocationOnScreen(at);
        homeOnScreen = new EditOutlines.Box(at[0], at[1], at[0] + 400, at[1] + 700);
        controller.open(null);
        idle();
        EditOutlinesView view = outlinesView(layer);
        assertNotNull(view);
        EditOutlines.Outline home = outline(view, EditOutlines.Surface.HOME);
        assertNotNull(home);
        assertFalse(home.lit);
        controller.openCard(Card.HOME);
        idle();
        assertTrue("Home's card lights Home's outline", outline(view, EditOutlines.Surface.HOME).lit);
        controller.closeCard();
        idle();

        // The chip is drawn, then tapped.
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(Math.max(1, view.getWidth()),
            Math.max(1, view.getHeight()),
            android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new android.graphics.Canvas(bitmap));
        android.graphics.RectF chip = view.chipRect();
        assertFalse("the Wallpaper chip is drawn", chip.isEmpty());
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, chip.centerX(), chip.centerY(), 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 50,
            android.view.MotionEvent.ACTION_UP, chip.centerX(), chip.centerY(), 0);
        assertTrue(view.onTouchEvent(down));
        view.onTouchEvent(up);
        assertEquals(Card.WALLPAPER, controller.openCard());
        // Away from the chip it takes no touch: the scene under it keeps its own.
        android.view.MotionEvent elsewhere = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, 200f, 400f, 0);
        assertFalse(view.onTouchEvent(elsewhere));
    }

    /** Review P2-3: a Workspace scrolled with no layout after it; at rest the outlines follow. */
    @Test
    public void theOutlinesFollowTheWindowsWhenTheyComeToRest() {
        onScreen = java.util.Arrays.asList(windowAt(20, 100, 200, 700, "fish"));
        controller.open(null);
        idle();
        EditOutlinesView view = outlinesView(layer);
        assertNotNull(view);
        assertNotNull("edit mode listens for the windows at rest", windowsAtRest);
        // The columns scrolled: the window stands elsewhere, and nothing is laid out.
        onScreen = java.util.Arrays.asList(windowAt(120, 100, 300, 700, "fish"));
        windowsAtRest.run();
        EditOutlines.Outline fish = null;
        for (EditOutlines.Outline outline : view.outlines()) if ("fish".equals(outline.label)) fish = outline;
        assertNotNull(fish);
        assertEquals(new EditOutlines.Box(120, 100, 300, 700), fish.box);
        controller.leave();
        assertNull("leaving stops listening", windowsAtRest);
    }

    // ------------------------------------------------------------ one edit mode: the bar and the list

    @Nullable
    private static WidgetEditBar bar(@NonNull View view) {
        if (view instanceof WidgetEditBar) return (WidgetEditBar) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            WidgetEditBar found = bar(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    @NonNull
    private List<String> path() {
        WidgetEditBar bar = bar(layer);
        assertNotNull(bar);
        List<String> names = new java.util.ArrayList<>();
        ViewGroup path = bar.pathView();
        for (int i = 0; i < path.getChildCount(); i++) {
            View child = path.getChildAt(i);
            if (child.hasOnClickListeners()) names.add(((TextView) child).getText().toString());
        }
        return names;
    }

    /** Whether a visible text reads {@code words} anywhere under {@code view}. */
    private static boolean shows(@NonNull View view, @NonNull String words) {
        if (view.getVisibility() != View.VISIBLE) return false;
        if (view instanceof TextView && words.contentEquals(((TextView) view).getText())) return true;
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) if (shows(group.getChildAt(i), words)) return true;
        return false;
    }

    private void tapPath(@NonNull String name) {
        ViewGroup path = bar(layer).pathView();
        for (int i = 0; i < path.getChildCount(); i++) {
            View child = path.getChildAt(i);
            if (child.hasOnClickListeners() && name.contentEquals(((TextView) child).getText())) {
                child.performClick();
                idle();
                return;
            }
        }
        throw new AssertionError("no " + name + " in " + path());
    }

    /** Spec "One bar": Add, the selection, Undo, Revert, Done; the six chips are gone. */
    @Test public void theBarIsAddTheSelectionUndoRevertDone() {
        withBar = true;
        controller.open(null);
        idle();
        WidgetEditBar bar = bar(layer);
        assertNotNull(bar);
        assertEquals(View.VISIBLE, bar.addChip().getVisibility());
        assertEquals(View.GONE, bar.gridChip().getVisibility());
        assertEquals(View.GONE, bar.helpButton().getVisibility());
        assertEquals("nothing selected: the bar names the page",
            java.util.Arrays.asList(label(com.termux.R.string.edit_mode_card_home)), path());
        assertNull("no chips", chip(label(com.termux.R.string.edit_mode_card_global)));
        assertNull(chip(label(com.termux.R.string.edit_mode_card_keyboard)));
    }

    @Test public void theBarNamesThePathAndAParentsNameSelectsIt() {
        withBar = true;
        controller.open(Card.BAR);
        idle();
        assertEquals(java.util.Arrays.asList(label(com.termux.R.string.edit_mode_card_home),
            label(com.termux.R.string.edit_mode_card_control_bar)), path());
        tapPath(label(com.termux.R.string.edit_mode_card_home));
        assertEquals(Card.HOME, controller.openCard());
        assertEquals(com.termux.app.things.ThingIds.HOME, controller.selectedThing());
    }

    @Test public void theSelectionOpensTheListAndAChoiceRaisesItsCard() {
        controller.open(null);
        idle();
        tapPath(label(com.termux.R.string.edit_mode_card_home));
        android.widget.LinearLayout rows = controller.listRows();
        assertNotNull("the list is up", rows);
        TextView global = find(rows, label(com.termux.R.string.edit_mode_global_thing));
        assertNotNull("everywhere: the Global look", global);
        assertTrue("its section", shows(rows, label(com.termux.R.string.edit_mode_list_everywhere)));
        global.performClick();
        idle();
        assertNull("the list goes", controller.listRows());
        assertEquals(Card.GLOBAL, controller.openCard());
        assertEquals(com.termux.app.things.ThingIds.GLOBAL, controller.selectedThing());
    }

    @Test public void backPutsTheListDownThenTheSelectionThenLeaves() {
        controller.open(Card.HOME);
        idle();
        tapPath(label(com.termux.R.string.edit_mode_card_home));
        assertTrue(controller.onBack());
        assertNull(controller.listRows());
        assertTrue(controller.isOpen());
        assertTrue(controller.onBack());
        assertNull(controller.openCard());
        assertNull(controller.selectedThing());
        assertTrue(controller.isOpen());
        assertTrue(controller.onBack());
        assertFalse(controller.isOpen());
    }

    /** The list put down without a choice brings the selection's card back up. */
    @Test public void dismissListRestoresSelectedCard() {
        controller.open(Card.HOME);
        idle();
        assertEquals(Card.HOME, controller.openCard());
        tapPath(label(com.termux.R.string.edit_mode_card_home));
        assertNotNull("the list is up", controller.listRows());
        assertNull("the list stands in the card's place", controller.openCard());
        assertTrue(controller.onBack());
        idle();
        assertNull("the list goes", controller.listRows());
        assertEquals("the card is back", Card.HOME, controller.openCard());
        assertEquals(com.termux.app.things.ThingIds.HOME, controller.selectedThing());
    }

    /** A provider's thing takes a press, is selected, raises its card and ends the bar's path. */
    @Test public void aProvidersThingTakesThePressAndRaisesItsCard() {
        List<String> said = new java.util.ArrayList<>();
        com.termux.app.things.Thing clock = new com.termux.app.things.Thing("widget:7",
            com.termux.app.things.ThingIds.WIDGET, com.termux.app.things.ThingIds.HOME, "Clock",
            () -> new com.termux.app.things.Thing.Box(100, 100, 400, 300));
        com.termux.app.things.ThingProvider widgets = new com.termux.app.things.ThingProvider() {
            @Nullable @Override public com.termux.app.things.Thing hitTest(float x, float y) {
                return clock.onScreen().contains(x, y) ? clock : null;
            }
            @Override public void things(@NonNull List<com.termux.app.things.Thing> out) { out.add(clock); }
            @Override public void selectionChanged(@NonNull com.termux.app.things.Selection selection) {
                said.add("selected " + selection.ids());
            }
            @Override public void attach(@Nullable com.termux.app.journal.EditJournal journal) {
                said.add(journal == null ? "detached" : "attached");
            }
        };
        controller.registerProvider(widgets);
        controller.open(null);
        idle();
        assertTrue(said.contains("attached"));
        com.termux.app.things.TouchDispatch.Target target = controller.touchTarget();
        assertNull("bare space is not edit mode's", target.hit(700, 1000));
        com.termux.app.things.ThingRegistry.Hit hit = target.hit(200, 200);
        assertNotNull(hit);
        target.select(hit);
        idle();
        assertEquals("widget:7", controller.selectedThing());
        assertTrue(said.contains("selected [widget:7]"));
        assertEquals(java.util.Arrays.asList(label(com.termux.R.string.edit_mode_card_home), "Clock"), path());
        assertTrue("its card (a placeholder until it has one)",
            shows(layer, label(com.termux.R.string.edit_mode_thing_no_card)));
        controller.leave();
        assertTrue(said.contains("detached"));
    }
}
