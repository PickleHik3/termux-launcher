package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.SeekBar;
import com.google.android.material.materialswitch.MaterialSwitch;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.editmode.EditModeController.Card;
import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.app.look.TrmxProperty;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The developer's decisions of 2026-11-28 on the Global (then All glass) and Home cards, through the real
 * controller on a 360 dp wide screen: the filmstrip holds only the shipped Looks and Custom, each
 * drawn as its glass, in one row that never scrolls; Tint offers Auto and the wallpaper's colours;
 * Depth, Shine, the icon weight and All settings stand on the card; the Home card has Grid columns
 * 3 / 4 / 5, Labels, Icon size and Monochrome icons.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w360dp-h740dp")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class EditModeLooksCardsTest {

    private interface TestHost extends EditModeController.PanesHost, EditModeController.LooksHost { }

    private EditModeController controller;
    private FrameLayout layer;
    private TrmxLookStore looks;
    /** The cache's least blurred frame: a fine checkerboard, so a blur shows. */
    private final Bitmap frame = checkerboard(180, 360);

    private static Bitmap checkerboard(int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                bitmap.setPixel(x, y, ((x / 6 + y / 6) % 2 == 0) ? 0xFFFFFFFF : 0xFF101820);
            }
        }
        return bitmap;
    }
    private boolean settingsOpened;
    /** Settings › Workspace › Glass refraction, as the host reads it. */
    private boolean refraction = true;
    /** Terminal glass on, as the host reads it ({@code PaneRetroEffect.terminalGlassOn}). */
    private final Map<String, Object> keyed = new HashMap<>();
    private int columns = 4;

    private final EditSession.Home home = new EditSession.Home() {
        @Override public boolean available() { return true; }
        @Override public int columns() { return columns; }
        @Override public void setColumns(int count) { columns = count; }
        @Override public int rows() { return 6; }
        @Override public void setRows(int count) { }
        @NonNull @Override public String labels() { return LABEL_DEFAULT; }
        @Override public void setLabels(@NonNull String size) { }
        @NonNull @Override public String numerals() { return NUMERALS_SANS; }
        @Override public void setNumerals(@NonNull String face) { }
        @NonNull @Override public String azEdge() { return AZ_OFF; }
        @Override public void setAzEdge(@NonNull String edge) { }
        @Override public void change() { }
    };

    private String theme = "system";
    private boolean drift = false;
    private boolean hasAssistant;

    private final EditSession.Wallpaper wallpaper = new EditSession.Wallpaper() {
        @Override public void changePicture() { }
        @NonNull @Override public String theme() { return theme; }
        @Override public void setTheme(@NonNull String to) { theme = to; }
        @Override public int dim() { return 0; }
        @Override public void setDim(int percent) { }
        @Override public int homeDim() { return 0; }
        @Override public void setHomeDim(int percent) { }
        @Override public boolean drift() { return drift; }
        @Override public void setDrift(boolean on) { drift = on; }
        @Override public boolean coloursFromWallpaper() { return true; }
        @Override public void setColoursFromWallpaper(boolean on) { }
    };

    private final EditSession.Keyed panes = new EditSession.Keyed() {
        @Nullable @Override public Object get(@NonNull String key) { return keyed.get(key); }
        @Override public void set(@NonNull String key, @NonNull Object value) { keyed.put(key, value); }
    };

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        layer = new FrameLayout(activity);
        activity.setContentView(layer);
        looks = new StoredTrmxLookStore(new MemoryLookStore());
        keyed.put(EditSession.Keyed.MARGIN, 8);
        keyed.put(EditSession.Keyed.UNFOCUSED_DIM, 0);
        keyed.put(EditSession.Keyed.RIM_COLOUR, "accent");
        keyed.put(EditSession.Keyed.CONTRAST, "default");
        keyed.put(EditSession.Keyed.EFFECT, "none");
        keyed.put(EditSession.Keyed.CONTROL_STYLE, "graphite");
        keyed.put(EditSession.Keyed.FONT, "");
        keyed.put(EditSession.Keyed.CURSOR_TRAIL, "off:comet");
        keyed.put(EditSession.Keyed.ICON_SIZE, "m");
        keyed.put(EditSession.Keyed.MONOCHROME, EditSession.OFF);
        keyed.put(EditSession.Keyed.LABELS_SHOWN, EditSession.ON);
        controller = new EditModeController(new LookHost(activity));
    }

    private class LookHost implements TestHost {
        private final Activity activity;

        LookHost(Activity activity) { this.activity = activity; }

        @NonNull @Override public Context context() { return activity; }
        @Nullable @Override public ViewGroup editorLayer() { return layer; }
        @NonNull @Override public TrmxLookStore looks() { return looks; }
        @Nullable @Override public View keyboardView() { return null; }
        @Override public boolean isKeyboardShown() { return false; }
        @Override public boolean showKeyboard() { return false; }
        @Override public void hideKeyboard() { }
        @Nullable @Override public EditSession.Launcher launcher() { return null; }
        @NonNull @Override public List<com.termux.app.launcher.data.IconPackChoices.Entry> iconPacks() {
            return Collections.emptyList();
        }
        @Override public void warmIconPack(@NonNull String pack) { }
        @Nullable @Override public EditSession.Wallpaper wallpaper() { return wallpaper; }
        @Nullable @Override public EditSession.Home home() { return home; }
        @Nullable @Override public LegibilityMeter.Reading legibility() { return null; }
        @Override public void onLeft() { }
        @Nullable @Override public EditSession.Bar bar() { return null; }
        @Nullable @Override public View barView() { return null; }
        @Override public boolean raiseBar() { return false; }
        @Override public void lowerBar() { }
        @Nullable @Override public EditSession.Keyed panes() { return panes; }
        @NonNull @Override public List<String[]> installedFonts() { return Collections.emptyList(); }
        @Override public void openFonts() { }
        @Nullable @Override public Bitmap wallpaperFrame() { return frame; }
        @Override public void openSettings() { settingsOpened = true; }
        @Override public boolean refractionTunable() { return refraction; }
    }

    /** The same with places to go to: Home, a Workspace and, with it, the Assistant's page. */
    private final class PlacedHost extends LookHost implements EditModeController.PlaceHost {
        PlacedHost(Activity activity) { super(activity); }

        @Override public int frontPlace() { return 1; }
        @Override public int lastWorkspace() { return 1; }
        @Override public int workspaceCount() { return 2; }
        @Override public boolean workspaceHolds(int number, boolean terminal) { return true; }
        @Override public boolean goToPlace(int place) { return false; }
        @Override public boolean hasAssistant() { return hasAssistant; }
    }

    private void idle() {
        int width = Math.round(360 * layer.getResources().getDisplayMetrics().density);
        int height = Math.round(740 * layer.getResources().getDisplayMetrics().density);
        layer.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        layer.layout(0, 0, width, height);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @NonNull
    private static List<LookTileView> tiles(@NonNull View view) {
        List<LookTileView> out = new ArrayList<>();
        collect(view, out);
        return out;
    }

    private static void collect(@NonNull View view, @NonNull List<LookTileView> out) {
        if (view instanceof LookTileView && view.isShown()) out.add((LookTileView) view);
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), out);
    }

    /** The shown view whose content description or text is {@code label}, clickable; null for none. */
    @Nullable
    private static View find(@NonNull View view, @NonNull String label) {
        if (view.isShown() && view.isClickable() && (label.contentEquals(
                view.getContentDescription() == null ? "" : view.getContentDescription())
                || (view instanceof TextView && label.contentEquals(((TextView) view).getText())))) {
            return view;
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = find(group.getChildAt(i), label);
            if (found != null) return found;
        }
        return null;
    }

    @Nullable
    private static <T extends View> T findByDescription(@NonNull View view, @NonNull Class<T> type,
                                                         @NonNull String description) {
        if (type.isInstance(view) && view.isShown()
                && description.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) {
            return type.cast(view);
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            T found = findByDescription(group.getChildAt(i), type, description);
            if (found != null) return found;
        }
        return null;
    }

    private String label(int res) {
        return layer.getContext().getString(res);
    }

    private static int screenLeft(@NonNull View view) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        return at[0];
    }

    private static int screenTop(@NonNull View view) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        return at[1];
    }

    /** The Wallpaper thing's card (a registered card, not edit mode's own slot) shows the stored Parallax as built; Theme is Global's. */
    @Test public void theWallpaperCardShowsTheStoredParallaxWhenBuiltAndThemeIsOnGlobalsColourTab() {
        theme = "true";
        drift = true;
        controller.registerCard(com.termux.app.things.ThingIds.WALLPAPER, new com.termux.app.things.ThingCard() {
            @NonNull @Override public View build(@NonNull Context context, @NonNull com.termux.app.things.Thing thing) {
                android.widget.LinearLayout card = new android.widget.LinearLayout(context);
                card.setOrientation(android.widget.LinearLayout.VERTICAL);
                card.addView(controller.wallpaperLooks(context));
                return card;
            }
        });
        controller.openOn(com.termux.app.things.ThingIds.WALLPAPER);
        idle();
        MaterialSwitch driftSwitch = findByDescription(layer, MaterialSwitch.class, label(R.string.edit_mode_drift));
        assertNotNull(driftSwitch);
        assertTrue("Parallax shows on while it is stored on", driftSwitch.isChecked());
        assertNull("Theme left the Wallpaper card", find(layer, label(R.string.appearance_theme_dark)));
        controller.openOn(com.termux.app.things.ThingIds.GLOBAL);
        idle();
        tab(R.string.edit_mode_tab_colour);
        View dark = find(layer, label(R.string.appearance_theme_dark));
        View light = find(layer, label(R.string.appearance_theme_light));
        assertNotNull(dark);
        assertNotNull(light);
        assertTrue("the stored theme's segment is the selected one", dark.isSelected());
        assertFalse(light.isSelected());
        // After a change the segment follows.
        light.performClick();
        assertEquals("false", theme);
        assertTrue(light.isSelected());
        assertFalse(dark.isSelected());
    }

    @Test public void theAddSheetOpensForTheSelectionElseForTheCardThatIsUp() {
        assertEquals("dock:row:1", EditModeController.addContextId("dock:row:1", Card.HOME));
        String dock = EditModeController.addContextId(null, Card.BAR);
        assertEquals(com.termux.app.things.ThingIds.DOCK, dock);
        assertNull(EditModeController.addContextId(null, null));
    }

    /**
     * Wallpaper tint darkens the wallpaper behind a Workspace only, so it is the Workspace card's
     * (the developer, 2026-12-12), not Home's Wallpaper card; a slider row: the head (label,
     * value), then the slider's line.
     */
    @Test public void wallpaperTintIsTheWorkspaceCardsSliderRow() {
        View looks = controller.wallpaperLooks(layer.getContext());
        assertFalse("the Wallpaper card has no Wallpaper tint",
            holdsText(looks, label(R.string.edit_mode_dim)));
        assertTrue("it keeps Parallax", holdsText(looks, label(R.string.edit_mode_drift)));
        controller.open(Card.GLOBAL);
        idle();
        controller.openCard(Card.WINDOWS);
        idle();
        TextView dim = textOf(layer, label(R.string.edit_mode_dim));
        assertNotNull("the Workspace card's Pane tab has Wallpaper tint", dim);
        assertEquals("one line, the value beside it", 1, dim.getMaxLines());
        ViewGroup head = (ViewGroup) dim.getParent();
        ViewGroup box = (ViewGroup) head.getParent();
        View under = box.getChildAt(box.indexOfChild(head) + 1);
        assertTrue("the slider's line stands under its label and value",
            under instanceof ViewGroup && ((ViewGroup) under).getChildAt(0) instanceof android.widget.SeekBar);
    }

    /** Whether {@code view} holds a text view reading {@code words}, shown or not (it may not be attached). */
    private static boolean holdsText(@NonNull View view, @NonNull String words) {
        if (view instanceof TextView && words.contentEquals(((TextView) view).getText())) return true;
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (holdsText(group.getChildAt(i), words)) return true;
        }
        return false;
    }

    /** The shown text view reading {@code words}; null for none. */
    @Nullable
    private static TextView textOf(@NonNull View view, @NonNull String words) {
        if (view instanceof TextView && view.isShown() && words.contentEquals(((TextView) view).getText())) {
            return (TextView) view;
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            TextView found = textOf(group.getChildAt(i), words);
            if (found != null) return found;
        }
        return null;
    }

    @Test public void theFilmstripIsTheShippedLooksAndCustomInOneRowThatNeverScrolls() {
        controller.open(Card.GLOBAL);
        idle();
        List<LookTileView> tiles = tiles(layer);
        assertEquals("Clear, Frosted, Tinted, Solid, Prism and Custom", 6, tiles.size());
        int top = screenTop(tiles.get(0));
        int right = screenLeft(layer) + layer.getWidth();
        int previousRight = Integer.MIN_VALUE;
        for (LookTileView tile : tiles) {
            assertEquals("every tile stands in the one row", top, screenTop(tile));
            float density = layer.getResources().getDisplayMetrics().density;
            assertTrue("a tile is wide enough to read as glass (" + tile.getWidth() / density + " dp)",
                tile.getWidth() >= 40 * density);
            assertTrue("each tile stands after the one before", screenLeft(tile) >= previousRight);
            previousRight = screenLeft(tile) + tile.getWidth();
            assertTrue("the last tile ends on the screen at 360 dp", previousRight <= right);
            for (View up = tile; up != null && up.getParent() instanceof View; up = (View) up.getParent()) {
                assertFalse("no tile scrolls sideways",
                    up instanceof HorizontalScrollView || up.getClass().getName().contains("RecyclerView"));
            }
        }
        for (String name : new String[] {"Clear", "Frosted", "Tinted", "Solid", "Prism", "Custom"}) {
            assertNotNull(name + " is on the filmstrip", find(layer, name));
        }
    }

    @Test public void eachTileIsDrawnAsItsGlassOverTheWallpaper() {
        controller.open(Card.GLOBAL);
        idle();
        List<LookTileView> tiles = tiles(layer);
        List<String> ids = looks.lookIds();
        java.util.Set<Bitmap> pictures = new java.util.HashSet<>();
        for (int i = 0; i < tiles.size(); i++) {
            LookTileView tile = tiles.get(i);
            assertNotNull("every tile has its own picture of the wallpaper", tile.frame());
            pictures.add(tile.frame());
            assertEquals("its pane is the Look's opacity", looks.lookValue(ids.get(i), TrmxProperty.OPACITY),
                tile.opacityPercent());
        }
        assertEquals("no tile borrows another's picture, the worn Look's least", tiles.size(), pictures.size());
        assertTrue("Frosted (not worn) shows its own blur: smoother than Clear's",
            variance(tiles.get(ids.indexOf(TrmxLooks.FROSTED)).frame())
                < variance(tiles.get(ids.indexOf(TrmxLooks.CLEAR)).frame()));
        assertTrue("Liquid's thick lens draws a heavier rim than Clear's",
            tiles.get(ids.indexOf(TrmxLooks.PRISM)).rimWidth()
                > tiles.get(ids.indexOf(TrmxLooks.CLEAR)).rimWidth());
        assertNotEquals("Tinted's pane mixes in the accent", tiles.get(ids.indexOf(TrmxLooks.CLEAR)).paneColour(),
            tiles.get(ids.indexOf(TrmxLooks.TINTED)).paneColour());
        assertTrue("Solid's pane hides more of the wallpaper than Clear's",
            LookTileView.paneAlpha(tiles.get(ids.indexOf(TrmxLooks.SOLID)).opacityPercent())
                > LookTileView.paneAlpha(tiles.get(ids.indexOf(TrmxLooks.CLEAR)).opacityPercent()));
        assertTrue("the worn Look is ringed", tiles.get(ids.indexOf(looks.look())).worn());
        // Drawing never throws, the frame held or let go.
        LookTileView first = tiles.get(0);
        android.graphics.Canvas canvas = new android.graphics.Canvas(Bitmap.createBitmap(
            Math.max(1, first.getWidth()), Math.max(1, first.getHeight()), Bitmap.Config.ARGB_8888));
        first.draw(canvas);
        first.frame().recycle();
        first.draw(canvas);
    }

    private static double variance(@NonNull Bitmap bitmap) {
        int[] pixels = new int[bitmap.getWidth() * bitmap.getHeight()];
        bitmap.getPixels(pixels, 0, bitmap.getWidth(), 0, 0, bitmap.getWidth(), bitmap.getHeight());
        return LookTileFrames.variance(pixels);
    }

    /** A Look pick sets its whole ADR 0033 preset: Prism's thickest lens and strongest light. */
    @Test public void pickingPrismSetsItsDepthAndEdgeBrightness() {
        controller.open(Card.GLOBAL);
        idle();
        find(layer, "Prism").performClick();
        idle();
        assertEquals(TrmxLooks.PRISM, looks.look());
        assertEquals(99, looks.depth());
        assertEquals(80, looks.shine());
        assertEquals(40, looks.edgeWidth());
        SeekBar depth = findByDescription(layer, SeekBar.class, label(R.string.edit_mode_depth));
        assertEquals("the Depth row shows it", 99, depth.getProgress());
    }

    @Test public void aTapOnATileWearsItsLook() {
        controller.open(Card.GLOBAL);
        idle();
        View solid = find(layer, "Solid");
        assertNotNull(solid);
        solid.performClick();
        idle();
        assertEquals(TrmxLooks.SOLID, looks.look());
        List<String> ids = looks.lookIds();
        assertTrue(tiles(layer).get(ids.indexOf(TrmxLooks.SOLID)).worn());
        assertFalse(tiles(layer).get(ids.indexOf(TrmxLooks.CLEAR)).worn());
    }

    /** The question whether the Look goes everywhere is answered no by Back; the edit page stays. */
    @Test public void backIsNoToALooksQuestion() {
        assertTrue(looks.setOwn(com.termux.app.look.TrmxSurface.KEYBOARD, TrmxProperty.OPACITY, 37));
        controller.open(Card.GLOBAL);
        idle();
        find(layer, "Solid").performClick();
        idle();
        assertNotNull("it asks", find(layer, label(R.string.edit_mode_pick_cancel)));
        controller.onBack();
        idle();
        assertTrue(controller.isOpen());
        assertEquals(Card.GLOBAL, controller.openCard());
        assertNull(find(layer, label(R.string.edit_mode_pick_cancel)));
        assertFalse(TrmxLooks.SOLID.equals(looks.look()));
        controller.onBack();
        assertFalse(controller.isOpen());
    }

    /** The field for a colour's code goes first, also once its keyboard is down. */
    @Test public void backShutsTheColourField() {
        controller.open(Card.WINDOWS);
        idle();
        find(layer, label(R.string.edit_mode_rim_custom)).performClick();
        idle();
        assertNotNull(findByDescription(layer, android.widget.EditText.class, label(R.string.edit_mode_rim_custom)));
        controller.onBack();
        idle();
        assertTrue(controller.isOpen());
        assertNull(findByDescription(layer, android.widget.EditText.class, label(R.string.edit_mode_rim_custom)));
        assertEquals("nothing was chosen", "accent", keyed.get(EditSession.Keyed.RIM_COLOUR));
        controller.onBack();
        assertFalse(controller.isOpen());
    }

    /** Opacity, Blur and Tint stand under every Look with what it wears; moving one makes Custom of it. */
    @Test public void opacityBlurAndTintShowUnderEveryLookAndMovingOneWearsCustom() {
        looks.pick(TrmxLooks.FROSTED, true);
        controller.open(Card.GLOBAL);
        idle();
        int[] rows = {R.string.edit_mode_opacity, R.string.edit_mode_blur, R.string.edit_mode_tint_amount,
            R.string.edit_mode_grain};
        for (int row : rows) {
            assertNotNull(label(row) + " stands under a named Look", findByDescription(layer, SeekBar.class, label(row)));
        }
        SeekBar opacity = findByDescription(layer, SeekBar.class, label(R.string.edit_mode_opacity));
        assertEquals("the row shows Frosted's Opacity", looks.global(TrmxProperty.OPACITY), opacity.getProgress());
        int frostedOpacity = looks.global(TrmxProperty.OPACITY);
        int frostedBlur = looks.global(TrmxProperty.BLUR);
        SeekBar tint = findByDescription(layer, SeekBar.class, label(R.string.edit_mode_tint_amount));
        SeekBar.OnSeekBarChangeListener listener = Shadows.shadowOf(tint).getOnSeekBarChangeListener();
        listener.onStartTrackingTouch(tint);
        listener.onProgressChanged(tint, 35, true);
        listener.onStopTrackingTouch(tint);
        assertEquals(TrmxLookStore.CUSTOM, looks.look());
        assertEquals(35, looks.customTint());
        assertEquals("Custom starts from the worn Look", frostedOpacity, looks.customValue(TrmxProperty.OPACITY));
        assertEquals(frostedBlur, looks.customValue(TrmxProperty.BLUR));
        find(layer, "Solid").performClick();
        idle();
        for (int row : rows) {
            assertNotNull(label(row) + " stays", findByDescription(layer, SeekBar.class, label(row)));
        }
        assertEquals("the pick left Custom's Tint alone", 35, looks.customTint());
    }

    /** #499: Corner radius and Padding stand on the Shape tab; no Look, Custom included, moves them. */
    @Test public void shapeHoldsCornersAndTheOneMarginAndLooksLeaveThem() {
        controller.open(Card.GLOBAL);
        idle();
        int tilesBottom = screenTop(tiles(layer).get(0)) + tiles(layer).get(0).getHeight();
        tab(R.string.edit_mode_tab_shape);
        SeekBar corners = findByDescription(layer, SeekBar.class, label(R.string.edit_mode_corners));
        SeekBar margin = findByDescription(layer, SeekBar.class, label(R.string.edit_mode_margin));
        assertNotNull("Corner radius is on the Shape tab", corners);
        assertNotNull("Padding is on the Shape tab", margin);
        assertNull("the tiles stand on the Look tab", find(layer, "Solid"));
        assertTrue("Margin follows Corners", screenTop(margin) > screenTop(corners));
        SeekBar.OnSeekBarChangeListener listener = Shadows.shadowOf(margin).getOnSeekBarChangeListener();
        listener.onStartTrackingTouch(margin);
        listener.onProgressChanged(margin, 12, true);
        listener.onStopTrackingTouch(margin);
        assertEquals("the Margin writes the one value", 12, keyed.get(EditSession.Keyed.MARGIN));
        looks.setCornerRadiusDp(10);
        tab(R.string.edit_mode_tab_look);
        for (String id : looks.lookIds()) {
            find(layer, lookName(id)).performClick();
            idle();
            assertEquals(id + " leaves Corners", 10, looks.cornerRadiusDp());
            assertEquals(id + " leaves Margin", 12, keyed.get(EditSession.Keyed.MARGIN));
        }
        controller.openCard(Card.WINDOWS);
        idle();
        tab(R.string.edit_mode_tab_shape);
        assertNotNull("the Workspace card's Shape tab has the panes' own Gap row", labelled(layer, "Gap between panes"));
    }

    /** The Workspace card is in the Global card's sections: Look, Shape, then Terminal and Display. */
    @Test public void theWorkspaceCardHasLookAndShapeTabsAsGlobalDoes() {
        controller.open(Card.WINDOWS);
        idle();
        for (int tab : new int[] {R.string.edit_mode_tab_look, R.string.edit_mode_tab_shape,
                R.string.edit_mode_tab_text, R.string.edit_mode_tab_display}) {
            assertNotNull(label(tab) + " is a tab", find(layer, label(tab)));
        }
        assertNotNull("Opacity opens the Look tab",
            findByDescription(layer, SeekBar.class, label(R.string.edit_mode_opacity)));
        assertNull("Corner radius waits on the Shape tab",
            findByDescription(layer, SeekBar.class, label(R.string.edit_mode_corners)));
        tab(R.string.edit_mode_tab_shape);
        assertNotNull(findByDescription(layer, SeekBar.class, label(R.string.edit_mode_corners)));
        assertNotNull(labelled(layer, label(R.string.edit_mode_title_bar)));
        assertNull("Opacity stays on the Look tab",
            findByDescription(layer, SeekBar.class, label(R.string.edit_mode_opacity)));
    }

    @NonNull
    private static String lookName(@NonNull String id) {
        switch (id) {
            case TrmxLooks.CLEAR: return "Clear";
            case TrmxLooks.FROSTED: return "Frosted";
            case TrmxLooks.TINTED: return "Tinted";
            case TrmxLooks.SOLID: return "Solid";
            case TrmxLooks.PRISM: return "Prism";
            default: return "Custom";
        }
    }

    /** The shown text view reading {@code text}; null for none. */
    @Nullable
    private static TextView labelled(@NonNull View view, @NonNull String text) {
        if (view instanceof TextView && view.isShown() && text.contentEquals(((TextView) view).getText())) {
            return (TextView) view;
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            TextView found = labelled(group.getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }

    /** #500: Depth and Shine stand in a Refraction section only while Glass refraction is on. */
    @Test public void refractionIsAbsentWhileGlassRefractionIsOff() {
        refraction = false;
        controller.open(Card.GLOBAL);
        idle();
        assertNull(labelled(layer, label(R.string.edit_mode_section_refraction)));
        assertNull("no Depth row, not even a disabled one",
            findByDescription(layer, SeekBar.class, label(R.string.edit_mode_depth)));
        assertNull(findByDescription(layer, SeekBar.class, label(R.string.edit_mode_shine)));
        refraction = true;
        controller.refreshFromOutside();
        idle();
        assertNotNull(labelled(layer, label(R.string.edit_mode_section_refraction)));
        SeekBar depth = findByDescription(layer, SeekBar.class, label(R.string.edit_mode_depth));
        assertNotNull("Depth comes back with the switch", depth);
        assertTrue("Refraction stands below the Look tiles", screenTop(depth)
            > screenTop(tiles(layer).get(0)));
    }

    /** #500: Contrast is Global's, on the Reading tab, the one reading control; the Workspace card has none. */
    @Test public void contrastIsTheGlobalCardsReadingControl() {
        controller.open(Card.GLOBAL);
        idle();
        tab(R.string.edit_mode_tab_reading);
        View harder = find(layer, label(R.string.appearance_contrast_harder));
        assertNotNull("Softer, Default, Harder stand on the Global card", harder);
        assertNotNull(find(layer, label(R.string.appearance_contrast_softer)));
        View standard = find(layer, label(R.string.appearance_contrast_default));
        assertTrue("Default is lit at first", standard.isSelected());
        harder.performClick();
        idle();
        assertEquals("harder", keyed.get(EditSession.Keyed.CONTRAST));
        assertTrue(harder.isSelected());
        assertFalse(standard.isSelected());
        controller.openCard(Card.WINDOWS);
        idle();
        View text = find(layer, label(R.string.edit_mode_tab_text));
        if (text != null) text.performClick();
        idle();
        assertNull("the Workspace card's Text tab has no Contrast row",
            labelled(layer, label(R.string.edit_mode_contrast)));
    }

    /** Taps the tab of the open card named {@code res}. */
    private void tab(int res) {
        View chip = find(layer, label(res));
        assertNotNull("a tab " + label(res), chip);
        chip.performClick();
        idle();
    }

    /** The Workspace card's Terminal tab, opened. */
    private void openTextTab() {
        controller.open(Card.GLOBAL);
        idle();
        controller.openCard(Card.WINDOWS);
        idle();
        View text = find(layer, label(R.string.edit_mode_tab_text));
        assertNotNull("the Workspace card has a Text tab", text);
        text.performClick();
        idle();
    }

    /** Every effect is a tile that shows it, and a tap wears it: the one worn is the one ringed. */
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    @Test public void anEffectsTileWearsIt() {
        openLook("starfield");
        View starfield = find(layer, "Starfield");
        assertNotNull(starfield);
        assertTrue(starfield.isSelected());
        find(layer, "CRT").performClick();
        idle();
        assertEquals("amber, until another colour was picked", "crt_amber", keyed.get(EditSession.Keyed.EFFECT));
        assertFalse(starfield.isSelected());
        assertTrue(find(layer, "CRT").isSelected());
    }

    /** The CRT's own rows come in below the effects, so the low sheet rises for them; another effect leaves it. */
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    @Test public void theSheetRisesForTheCrtsRows() {
        openLook("none");
        find(layer, "TFT").performClick();
        idle();
        assertFalse(controller.sheetRaised());
        find(layer, "CRT").performClick();
        idle();
        assertTrue(controller.sheetRaised());
    }

    /** One tile stands for every CRT: it is ringed in each colour, and goes back to the one last worn. */
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    @Test public void theCrtComesBackAsItWasAfterAnotherEffect() {
        openLook("crt");
        assertTrue(find(layer, "CRT").isSelected());
        find(layer, "Green").performClick();
        find(layer, "Stone").performClick();
        idle();
        assertEquals("crt_green", keyed.get(EditSession.Keyed.EFFECT));
        assertTrue("still the CRT", find(layer, "CRT").isSelected());
        find(layer, "TFT").performClick();
        find(layer, "CRT").performClick();
        idle();
        assertEquals("crt_green", keyed.get(EditSession.Keyed.EFFECT));
        assertEquals("stone", keyed.get(EditSession.Keyed.CONTROL_STYLE));
        assertTrue(find(layer, "Stone").isSelected());
    }

    /** Its colour and control style stand only with the CRT; the others have none to pick. */
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    @Test public void onlyTheCrtHasAColourAndAControlStyle() {
        openLook("crt_material");
        assertTrue(find(layer, "Material").isShown());
        assertTrue(find(layer, "Graphite").isShown());
        for (String other : new String[] {"None", "TFT", "Starfield"}) {
            openLook("crt_material");
            find(layer, other).performClick();
            idle();
            assertNull(other, find(layer, "Material"));
            assertNull(other, find(layer, "Graphite"));
        }
    }

    /** Effects, colours and control styles in any order, with Undo between: each Undo is the pick before it, no more. */
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    @Test public void undoWalksBackThroughAnyMixOfPicks() {
        java.util.Random random = new java.util.Random(77);
        String[] picks = {"None", "CRT", "TFT", "Starfield", "Material", "Green", "Amber", "Graphite", "Ink", "Stone", "CRT"};
        openLook("none");
        java.util.ArrayDeque<String> before = new java.util.ArrayDeque<>();
        String trail = "";
        for (int step = 0; step < 120; step++) {
            String was = keyed.get(EditSession.Keyed.EFFECT) + " " + keyed.get(EditSession.Keyed.CONTROL_STYLE);
            boolean undo = !before.isEmpty() && random.nextInt(3) == 0;
            String pick = undo ? "Undo" : picks[random.nextInt(picks.length)];
            View control = undo ? findByDescription(layer, View.class, label(com.termux.R.string.edit_mode_undo_label))
                : find(layer, pick);
            if (control == null) {
                assertFalse(trail + pick + " is missing", undo || was.startsWith("crt"));
                continue;
            }
            trail += pick + ", ";
            control.performClick();
            idle();
            String now = keyed.get(EditSession.Keyed.EFFECT) + " " + keyed.get(EditSession.Keyed.CONTROL_STYLE);
            if (undo) assertEquals(trail, before.pop(), now);
            else if (!now.equals(was)) before.push(was);
            assertEquals(trail + "the CRT's tile", now.startsWith("crt"), find(layer, "CRT").isSelected());
            assertEquals(trail + "the CRT's rows", now.startsWith("crt"), find(layer, "Stone") != null);
        }
        assertTrue("it undid something", trail.contains("Undo"));
    }

    /** The Workspace card's Look tab, opened with {@code effect} on. */
    private void openLook(String effect) {
        keyed.put(EditSession.Keyed.EFFECT, effect);
        controller.open(Card.WINDOWS);
        idle();
        tab(R.string.edit_mode_tab_look);
        controller.refreshFromOutside();
        idle();
    }

    /** The Assistant's page has its own say in the effect: a switch, where there is an effect and such a page. */
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    @Test public void theAssistantsSwitchStandsWithAnEffectAndItsPage() {
        keyed.put(EditSession.Keyed.EFFECT_ASSISTANT, 0);
        String words = label(R.string.edit_mode_effect_assistant);
        controller = new EditModeController(new PlacedHost((Activity) layer.getContext()));
        openLook("tft");
        assertNull("no such page", find(layer, words));
        hasAssistant = true;
        openLook("none");
        assertNull("no effect", find(layer, words));
        openLook("tft");
        assertNotNull(find(layer, words));
        View toggle = findByDescription(layer, com.google.android.material.materialswitch.MaterialSwitch.class, words);
        assertNotNull(toggle);
        toggle.performClick();
        idle();
        assertEquals(1, keyed.get(EditSession.Keyed.EFFECT_ASSISTANT));
    }

    /** Strength stands with any effect, Curve only with the tube it bends; neither with none. */
    @Config(sdk = Build.VERSION_CODES.TIRAMISU)
    @Test public void anEffectsSlidersStandOnlyWhereTheyDoSomething() {
        keyed.put(EditSession.Keyed.EFFECT, "none");
        controller.open(Card.WINDOWS);
        idle();
        tab(R.string.edit_mode_tab_look);
        assertNull(findByDescription(layer, View.class, label(R.string.edit_mode_effect_strength)));
        assertNull(findByDescription(layer, View.class, label(R.string.edit_mode_effect_curve)));
        find(layer, "TFT").performClick();
        idle();
        assertNotNull(findByDescription(layer, View.class, label(R.string.edit_mode_effect_strength)));
        assertNull(findByDescription(layer, View.class, label(R.string.edit_mode_effect_curve)));
        find(layer, "CRT").performClick();
        idle();
        assertNotNull(findByDescription(layer, View.class, label(R.string.edit_mode_effect_curve)));
    }

    /** Below API 33 no effect can be drawn: the card offers none, and keeps the cursor's trails. */
    @Test public void noEffectIsOfferedBelowApi33() {
        controller.open(Card.WINDOWS);
        idle();
        tab(R.string.edit_mode_tab_look);
        assertNull(find(layer, "CRT"));
        assertNull(find(layer, "Starfield"));
        openTextTab();
        assertNotNull(find(layer, "Comet"));
    }

    @Test public void tintOffersAutoAndTheWallpapersColours() {
        controller.open(Card.GLOBAL);
        idle();
        tab(R.string.edit_mode_tab_colour);
        View auto = find(layer, label(R.string.edit_mode_tint_auto));
        assertNotNull("Auto leads the Tint row", auto);
        assertTrue("Auto is the Tint worn at first", auto.isSelected());
        View second = find(layer, label(R.string.edit_mode_tint_secondary));
        assertNotNull("a dot for each of the wallpaper's colours", second);
        assertNotNull(find(layer, label(R.string.edit_mode_tint_primary)));
        assertNotNull(find(layer, label(R.string.edit_mode_tint_tertiary)));
        second.performClick();
        idle();
        assertEquals(TrmxLookStore.TINT_SECONDARY, looks.tint());
        assertTrue(second.isSelected());
        assertFalse(auto.isSelected());
    }

    @Test public void depthAndShineStandOnTheCardAndWriteTheLook() {
        controller.open(Card.GLOBAL);
        idle();
        SeekBar depth = findByDescription(layer, SeekBar.class, label(R.string.edit_mode_depth));
        SeekBar shine = findByDescription(layer, SeekBar.class, label(R.string.edit_mode_shine));
        assertNotNull("Depth is on the Global card", depth);
        assertNotNull("Shine is on the Global card", shine);
        assertEquals(looks.depth(), depth.getProgress());
        assertEquals(looks.shine(), shine.getProgress());
        SeekBar.OnSeekBarChangeListener listener = Shadows.shadowOf(depth).getOnSeekBarChangeListener();
        listener.onStartTrackingTouch(depth);
        listener.onProgressChanged(depth, 70, true);
        listener.onStopTrackingTouch(depth);
        assertEquals(70, looks.depth());
        assertNull("no Icons row until its glyphs exist", find(layer, "Bold"));
    }

    /** At 360 dp and font scale 1.3 every chip of a four-chip row reads whole, and its label too. */
    @Test public void fourChipRowsFitAtALargeFontScale() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f);
        controller.open(Card.HOME);
        idle();
        assertChipsWhole(R.string.edit_mode_az_bottom, R.string.edit_mode_az_right);
        tab(R.string.edit_mode_tab_icons);
        assertChipsWhole(R.string.edit_mode_icon_size_xl);
        controller.openCard(Card.GLOBAL);
        idle();
        tab(R.string.edit_mode_tab_colour);
        assertChipsWhole(R.string.edit_mode_theme_black, R.string.appearance_theme_system);
    }

    /** Beside its switch a long German name takes a second line, whole. */
    @Config(qualifiers = "de-w360dp-h740dp", fontScale = 1.3f)
    @Test public void aSwitchKeepsItsWholeNameInLargeText() {
        controller.open(Card.GLOBAL);
        idle();
        tab(R.string.edit_mode_tab_colour);
        TextView name = labelled(layer, label(R.string.edit_mode_colours_from_wallpaper));
        assertNotNull(name);
        android.text.Layout words = name.getLayout();
        assertEquals(name.getText() + " is whole", 0, words.getEllipsisCount(words.getLineCount() - 1));
    }

    private void assertChipsWhole(int... labels) {
        for (int res : labels) {
            TextView chip = (TextView) find(layer, label(res));
            assertNotNull(label(res), chip);
            float text = chip.getPaint().measureText(chip.getText().toString());
            float room = chip.getWidth() - chip.getTotalPaddingLeft() - chip.getTotalPaddingRight();
            assertTrue(label(res) + " reads whole: " + text + " in " + room, text <= room + 1f);
            assertTrue(label(res) + " stays on the screen", screenLeft(chip) + chip.getWidth()
                <= screenLeft(layer) + layer.getWidth());
        }
    }

    @Test public void theHomeCardHasGridColumnsLabelsIconSizeAndMonochrome() {
        controller.open(Card.HOME);
        idle();
        assertNotNull("fewer columns", find(layer, "Fewer columns"));
        assertNotNull("more columns", find(layer, "More columns"));
        assertNotNull("fewer rows", find(layer, "Fewer rows"));
        assertNotNull("more rows", find(layer, "More rows"));
        assertNull("no chip choice of 3 / 4 / 5 any more", find(layer, "5"));
        find(layer, "More columns").performClick();
        idle();
        assertEquals(5, columns);
        find(layer, "Fewer columns").performClick();
        find(layer, "Fewer columns").performClick();
        idle();
        assertEquals(3, columns);

        tab(R.string.edit_mode_tab_icons);
        MaterialSwitch labels = findByDescription(layer, MaterialSwitch.class, label(R.string.edit_mode_labels));
        assertNotNull("Labels is a switch", labels);
        assertTrue(labels.isChecked());
        labels.performClick();
        assertEquals(EditSession.OFF, keyed.get(EditSession.Keyed.LABELS_SHOWN));

        View xl = find(layer, label(R.string.edit_mode_icon_size_xl));
        assertNotNull("Icon size offers S to XL", xl);
        assertTrue(find(layer, label(R.string.edit_mode_icon_size_m)).isSelected());
        xl.performClick();
        idle();
        assertEquals("xl", keyed.get(EditSession.Keyed.ICON_SIZE));

        MaterialSwitch monochrome = findByDescription(layer, MaterialSwitch.class, label(R.string.edit_mode_monochrome));
        assertNotNull("Monochrome icons is a switch", monochrome);
        assertFalse(monochrome.isChecked());
        monochrome.performClick();
        assertEquals(EditSession.ON, keyed.get(EditSession.Keyed.MONOCHROME));
    }

    /** Theme offers System, Light, Dark and Black; Black is stored as night-mode's "black". */
    /** #483: with a change the glyphs enable, the tick shows its count and each says what it does. */
    @Test public void withChangesTheTickCountsAndEachGlyphIsNamed() {
        controller.open(Card.HOME);
        idle();
        View five = find(layer, "More columns");
        assertNotNull(five);
        five.performClick();
        idle();
        android.content.res.Resources res = layer.getResources();
        View revert = findByDescription(layer, View.class,
            res.getQuantityString(com.termux.R.plurals.edit_mode_revert_label, 1, 1));
        assertNotNull("Revert names the change", revert);
        assertTrue(revert.isEnabled());
        EditGlyphButton done = findByDescription(layer, EditGlyphButton.class,
            res.getQuantityString(com.termux.R.plurals.edit_mode_done_label, 1, 1));
        assertNotNull(done);
        assertEquals("1", done.badgeText().toString());
        View undo = findByDescription(layer, View.class, label(com.termux.R.string.edit_mode_undo_label));
        assertNotNull(undo);
        assertTrue(undo.isEnabled());
        undo.performClick();
        idle();
        assertNotNull(findByDescription(layer, View.class, label(com.termux.R.string.edit_mode_done_label_none)));
    }

    @Test public void theThemeRowOffersBlack() {
        controller.open(Card.GLOBAL);
        idle();
        tab(R.string.edit_mode_tab_colour);
        for (int name : new int[] {R.string.appearance_theme_system, R.string.appearance_theme_light,
                R.string.appearance_theme_dark}) {
            assertNotNull(find(layer, label(name)));
        }
        View black = find(layer, label(R.string.edit_mode_theme_black));
        assertNotNull("Black is a Theme", black);
        black.performClick();
        idle();
        assertEquals("black", theme);
        assertTrue(black.isSelected());
    }
}
