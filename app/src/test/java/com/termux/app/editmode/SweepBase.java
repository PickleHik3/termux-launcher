package com.termux.app.editmode;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.colours.ColourSchemeFile;
import com.termux.app.colours.TerminalColours;
import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;
import com.termux.app.things.ThingIds;

import org.junit.AfterClass;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.ErrorCollector;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBackdropFrameRenderer;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.io.FileWriter;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The control sweep engine ({@link EditCardsSweepTest}, the Dock's sweep): opens each edit-mode card through the real controller and drives every enabled,
 * visible control the way a finger would (slider drags and key steps, chip and switch clicks,
 * stepper buttons, the glyph buttons), then reads what the stores hold, what the card shows and
 * whether Undo puts the stores back. Each control gets its own fresh controller, so one control's
 * state never hides another's. The table lands in {@code build/edit-sweep.md}.
 *
 * <p>Assertions, each its own named failure: (a) a value control changes at least one key (or opens
 * another UI); (b) the changed keys belong to the control's own surface or setting
 * ({@link #expect}); (c) what the card shows now matches the new value; (d) a slider's Follow
 * Global marker returns the surface to following Global; (e) one Undo-driven walk back restores the
 * stores' snapshot. The stores here are the real look store over memory and in-memory stand-ins for
 * the activity-side ones (the adapters inside TermuxActivity are not hostable), so a defect in
 * those adapters is outside this sweep.
 */
public abstract class SweepBase {

    /** The test class running now, for the table's file name. */
    static volatile String CURRENT = "EditCardsSweepTest";

    @Rule public org.junit.rules.TestWatcher watcher = new org.junit.rules.TestWatcher() {
        @Override protected void starting(org.junit.runner.Description description) {
            CURRENT = description.getTestClass().getSimpleName();
        }
    };

    @Rule public ErrorCollector collector = new ErrorCollector();
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    /** Table rows: card, control, action, keys changed, card shows, undo, verdict. */
    public static final List<String[]> TABLE = Collections.synchronizedList(new ArrayList<>());
    public static final Map<String, Integer> SWEPT = Collections.synchronizedMap(new LinkedHashMap<>());
    public static final List<String> RED = Collections.synchronizedList(new ArrayList<>());
    public static final List<String> NOTES = Collections.synchronizedList(new ArrayList<>());

    /** Where this class's rows begin: classes may share one JVM, so each writes only its own. */
    private static int sT, sR, sN;
    private static Set<String> sSwept = new HashSet<>();

    @org.junit.BeforeClass
    public static void markStart() {
        sT = TABLE.size();
        sR = RED.size();
        sN = NOTES.size();
        sSwept = new HashSet<>(SWEPT.keySet());
    }

    /**
     * The rigs whose screens are still open, oldest first. A sweep makes a fresh rig for each step and
     * uses at most two at once, so only the newest {@link #KEPT_OPEN} stay open: each open screen holds
     * its whole window and theme tables, and a sweep left a hundred open in one test (CI ran out of
     * memory, 2026-12-20).
     */
    private static final java.util.ArrayDeque<Rig> OPEN = new java.util.ArrayDeque<>();
    private static final int KEPT_OPEN = 3;

    static void keepOpen(@NonNull Rig rig) {
        OPEN.addLast(rig);
        while (OPEN.size() > KEPT_OPEN) OPEN.removeFirst().close();
    }

    /** Every screen the test opened is closed when it ends. */
    @org.junit.After
    public void closeRigs() {
        while (!OPEN.isEmpty()) OPEN.removeFirst().close();
    }

    @AfterClass
    public static void writeTable() throws Exception {
        Map<String, Integer> swept = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : SWEPT.entrySet()) if (!sSwept.contains(e.getKey())) swept.put(e.getKey(), e.getValue());
        StringBuilder out = new StringBuilder("# Edit-mode control sweep: " + CURRENT + "\n\n");
        out.append("Controls swept per card: ").append(swept).append("\n\n");
        out.append("| card | control | action | keys changed (old -> new) | card shows | undo | verdict |\n");
        out.append("|---|---|---|---|---|---|---|\n");
        for (String[] row : new ArrayList<>(TABLE.subList(sT, TABLE.size()))) {
            out.append("|");
            for (String cell : row) {
                String text = cell.replace("|", "/");
                out.append(' ').append(text.length() > 400 ? text.substring(0, 400) + "..." : text).append(" |");
            }
            out.append('\n');
        }
        out.append("\n## Red cases\n\n");
        for (String red : new ArrayList<>(RED.subList(sR, RED.size()))) out.append("- ").append(red).append('\n');
        out.append("\n## Notes\n\n");
        for (String note : new ArrayList<>(NOTES.subList(sN, NOTES.size()))) out.append("- ").append(note).append('\n');
        File dir = new File(System.getProperty("user.dir"), "build");
        dir.mkdirs();
        try (FileWriter writer = new FileWriter(new File(dir, "edit-sweep-" + CURRENT + ".md"), false)) {
            writer.write(out.toString());
        }
        StringBuilder all = new StringBuilder();
        File[] parts = dir.listFiles((f, name) -> name.startsWith("edit-sweep-") && name.endsWith(".md"));
        if (parts != null) {
            java.util.Arrays.sort(parts);
            for (File part : parts) {
                all.append(new String(java.nio.file.Files.readAllBytes(part.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8)).append("\n\n");
            }
        }
        try (FileWriter writer = new FileWriter(new File(dir, "edit-sweep.md"), false)) {
            writer.write(all.toString());
        }
        System.out.println(out);
    }

    // ---------------------------------------------------------------------------------- the rig

    /** One fresh edit mode over inspectable stores. */
    public class Rig implements EditModeController.PanesHost, EditModeController.LooksHost,
            EditModeController.KeyboardHost, EditModeController.ConfigHost, EditModeController.PlaceHost {
        public final Activity activity;
        public final FrameLayout layer;
        public final TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore());
        /** The place in front: 0 is Home, a Workspace's number from 1. */
        public int front;
        @Nullable Runnable paneTap;
        @Nullable Runnable barTap;
        @Nullable Runnable wallpaperTap;
        Bitmap frame = Bitmap.createBitmap(90, 180, Bitmap.Config.ARGB_8888);
        public final List<String> opened = new ArrayList<>();
        final Map<String, Object> keyedOthers = new HashMap<>();
        final Map<String, String> properties = new HashMap<>();
        final EditSession.Launcher launcher;
        final EditSession.Wallpaper wallpaper;
        final EditSession.Home home;
        final EditSession.Bar bar;
        final CursorAndColours keyed;
        final TerminalColours colours;
        String iconPack = "";
        String theme = "system";
        int dim = 20;
        int homeDim = 10;
        boolean drift;
        boolean fromWallpaper = true;
        int columns = 4;
        int rows = 6;
        String labels = EditSession.Home.LABEL_DEFAULT;
        String numerals = EditSession.Home.NUMERALS_SANS;
        String azEdge = EditSession.Home.AZ_OFF;
        boolean barReading = true;
        String rail = EditSession.Bar.RAIL_RIGHT;
        int railSize = 100;
        String barReadings = "cpu,ram,battery,weather,media";
        String detail = EditSession.Bar.DETAIL_GLYPHS;
        int appsPerPage = 0;
        int appIconSize = 100;
        int appGap = EditSession.Bar.GAP_AUTO;
        String statusPlace = "dock";
        final Map<String, String> tools = new HashMap<>();
        /** Edit mode; a new one after {@link #rebuild}, as the rebuilt window makes its own. */
        public EditModeController controller;

        /**
         * Closes the rig's screen, as leaving the app would: its window detaches. Robolectric keeps the
         * resize-frame thread of every window in lists of its own until the test ends, and the thread
         * keeps its window, so the thread is ended and lets go of the window here (165 closed screens
         * were held in one test, 2026-12-23).
         */
        void close() {
            Object window = activity.getWindow().getDecorView();
            Object frames = ReflectionHelpers.getField(window, "mBackdropFrameRenderer");
            screen.pause().stop().destroy();
            ReflectionHelpers.callStaticMethod(ShadowBackdropFrameRenderer.class, "reset");
            if (frames != null) ReflectionHelpers.setField(frames, "mDecorView", null);
        }

        /** The rig's screen, closed once newer rigs replace it ({@link #keepOpen}). */
        private final org.robolectric.android.controller.ActivityController<Activity> screen;

        public Rig(int front) {
            this.front = front;
            screen = Robolectric.buildActivity(Activity.class).setup();
            activity = screen.get();
            keepOpen(this);
            activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
            layer = new FrameLayout(activity);
            // As the launcher's own layers (activity_termux.xml): never mirrored, in any language.
            layer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            activity.setContentView(layer);
            keyedOthers.put(EditSession.Keyed.MARGIN, 8);
            keyedOthers.put(EditSession.Keyed.TILE_GAP, 6);
            keyedOthers.put(EditSession.Keyed.PANE_CORNERS, 12);
            keyedOthers.put(EditSession.Keyed.TITLE_BAR, "top");
            keyedOthers.put(EditSession.Keyed.WORKSPACES_PLACE, "below");
            keyedOthers.put(EditSession.Keyed.FOLD_TABS, 1);
            keyedOthers.put(EditSession.Keyed.FRAME_SINGLE_PANE, EditSession.OFF);
            keyedOthers.put(EditSession.Keyed.FRAME_SINGLE_DISPLAY, EditSession.OFF);
            keyedOthers.put(EditSession.Keyed.RIM_COLOUR, "accent");
            keyedOthers.put(EditSession.Keyed.UNFOCUSED_DIM, 0);
            keyedOthers.put(EditSession.Keyed.CONTRAST, "default");
            keyedOthers.put(EditSession.Keyed.CURSOR_TRAIL, "off:comet");
            keyedOthers.put(EditSession.Keyed.EFFECT, "none");
            keyedOthers.put(EditSession.Keyed.EFFECT_STRENGTH, 50);
            keyedOthers.put(EditSession.Keyed.EFFECT_CURVE, 35);
            keyedOthers.put(EditSession.Keyed.FONT, "");
            keyedOthers.put(EditSession.Keyed.RIM, 1);
            keyedOthers.put(EditSession.Keyed.FONT_SIZE, 12);
            keyedOthers.put(EditSession.Keyed.SCREEN_EVENTS, 1);
            keyedOthers.put(EditSession.Keyed.COMPOSITE, 0);
            keyedOthers.put(EditSession.Keyed.IDLE_ANIMATIONS, 1);
            keyedOthers.put(EditSession.Keyed.IDLE_TEAR_RATE, "sometimes");
            keyedOthers.put(EditSession.Keyed.ADAPTIVE_LEGIBILITY, 0);
            keyedOthers.put(EditSession.Keyed.FULL_SCREEN, 0);
            keyedOthers.put(EditSession.Keyed.KEYBOARD_HEIGHT, 100);
            keyedOthers.put(EditSession.Keyed.KEY_SPACING, 10);
            keyedOthers.put(EditSession.Keyed.KEY_CORNERS, -1);
            keyedOthers.put(EditSession.Keyed.KEYBOARD_FORM, "docked");
            keyedOthers.put(EditSession.Keyed.KEYBOARD_BOTTOM_PADDING, 0);
            keyedOthers.put(EditSession.Keyed.KEYBOARD_WIDTH, 80);
            keyedOthers.put(EditSession.Keyed.KEYBOARD_FLOAT_HEIGHT, 100);
            keyedOthers.put(EditSession.Keyed.KEYBOARD_SPLIT_GAP, 20);
            keyedOthers.put(EditSession.Keyed.ICON_SIZE, "m");
            keyedOthers.put(EditSession.Keyed.MONOCHROME, EditSession.OFF);
            keyedOthers.put(EditSession.Keyed.LABELS_SHOWN, EditSession.ON);
            keyedOthers.put(EditSession.Keyed.DOCK_FORM, EditSession.Keyed.DOCK_DOCKED);
            try {
                colours = new TerminalColours(new TerminalColours.Source() {
                    @Override public boolean fromWallpaper() { return fromWallpaperColours; }
                    @Override public void setFromWallpaper(boolean on) { fromWallpaperColours = on; }
                }, new ColourSchemeFile(new File(folder.newFolder(), "colors.properties")));
            } catch (java.io.IOException e) {
                throw new AssertionError(e);
            }
            keyed = new CursorAndColours(new CursorAndColours.Host() {
                @Nullable @Override public String property(@NonNull String key) { return properties.get(key); }
                @Override public void writeCursorProperty(@NonNull String key, @NonNull String value) {
                    properties.put(key, value);
                }
                @NonNull @Override public TerminalColours colours() { return colours; }
                @Override public void coloursChanged() { opened.add("coloursChanged"); }
            }, new EditSession.Keyed() {
                @Nullable @Override public Object get(@NonNull String key) { return keyedOthers.get(key); }
                @Override public void set(@NonNull String key, @NonNull Object value) { keyedOthers.put(key, value); }
            });
            launcher = new EditSession.Launcher() {
                @NonNull @Override public String iconPack() { return iconPack; }
                @Override public void setIconPack(@NonNull String pack) { iconPack = pack; }
            };
            wallpaper = new EditSession.Wallpaper() {
                @Override public void changePicture() { opened.add("changePicture"); }
                @NonNull @Override public String theme() { return theme; }
                @Override public void setTheme(@NonNull String to) { theme = to; }
                @Override public int dim() { return dim; }
                @Override public void setDim(int percent) { dim = percent; }
                @Override public int homeDim() { return homeDim; }
                @Override public void setHomeDim(int percent) { homeDim = percent; }
                @Override public boolean drift() { return drift; }
                @Override public void setDrift(boolean on) { drift = on; }
                @Override public boolean coloursFromWallpaper() { return fromWallpaper; }
                @Override public void setColoursFromWallpaper(boolean on) { fromWallpaper = on; }
            };
            home = new EditSession.Home() {
                @Override public boolean available() { return true; }
                @Override public int columns() { return columns; }
                @Override public void setColumns(int count) { columns = count; }
                @Override public int rows() { return rows; }
                @Override public void setRows(int count) { rows = count; }
                @NonNull @Override public String labels() { return labels; }
                @Override public void setLabels(@NonNull String size) { labels = size; }
                @NonNull @Override public String numerals() { return numerals; }
                @Override public void setNumerals(@NonNull String face) { numerals = face; }
                @NonNull @Override public String azEdge() { return azEdge; }
                @Override public void setAzEdge(@NonNull String edge) { azEdge = edge; }
                @Override public void onEmptyTap(@Nullable Runnable tap) { }
                @Override public void change() { }
            };
            bar = new EditSession.Bar() {
                @Override public boolean reading() { return barReading; }
                @Override public void setReading(boolean on) { barReading = on; }
                @NonNull @Override public String railSide() { return rail; }
                @Override public void setRailSide(@NonNull String side) { rail = side; }
                @Override public int railSize() { return railSize; }
                @Override public void setRailSize(int percent) { railSize = percent; }
                @NonNull @Override public List<String> toolOptions(@NonNull String place) {
                    return Collections.emptyList();
                }
                @NonNull @Override public String tools(@NonNull String place) {
                    String held = tools.get(place);
                    return held == null ? "" : held;
                }
                @Override public void setTools(@NonNull String place, @NonNull String value) { tools.put(place, value); }
                @NonNull @Override public String readingDetail() { return detail; }
                @Override public void setReadingDetail(@NonNull String value) { detail = value; }
                @NonNull @Override public String readings() { return barReadings; }
                @Override public void setReadings(@NonNull String shown) { barReadings = shown; }
                @Override public int appsPerPage() { return appsPerPage; }
                @Override public void setAppsPerPage(int apps) { appsPerPage = apps; }
                @Override public int appsPerPageCapacity() { return 6; }
                @Override public int appIconSize() { return appIconSize; }
                @Override public void setAppIconSize(int percent) { appIconSize = percent; }
                @Override public int appGap() { return appGap; }
                @Override public void setAppGap(int dp) { appGap = dp; }
                @NonNull @Override public String statusPlace() { return statusPlace; }
                @Override public void setStatusPlace(@NonNull String place) { statusPlace = place; }
            };
            controller = new EditModeController(this);
        }

        boolean fromWallpaperColours = true;

        // Host
        @NonNull @Override public Context context() { return activity; }
        @Nullable @Override public ViewGroup editorLayer() { return layer; }
        @NonNull @Override public TrmxLookStore looks() { return looks; }
        @Nullable @Override public View keyboardView() { return null; }
        @Override public boolean isKeyboardShown() { return false; }
        @Override public boolean showKeyboard() { return false; }
        @Override public void hideKeyboard() { }
        @Nullable @Override public EditSession.Launcher launcher() { return launcher; }
        @NonNull @Override public List<com.termux.app.launcher.data.IconPackChoices.Entry> iconPacks() {
            return Collections.emptyList();
        }
        @Override public void warmIconPack(@NonNull String pack) { }
        @Nullable @Override public EditSession.Wallpaper wallpaper() { return wallpaper; }
        @Nullable @Override public EditSession.Home home() { return home; }
        @Override public void onWallpaperTap(@Nullable Runnable tap) { wallpaperTap = tap; }
        @Nullable @Override public LegibilityMeter.Reading legibility() { return null; }
        @Override public void onLeft() { }
        // BarHost
        @Nullable @Override public EditSession.Bar bar() { return bar; }
        @Nullable @Override public View barView() { return null; }
        @Override public boolean raiseBar() { return false; }
        @Override public void lowerBar() { }
        @Override public void onBarTap(@Nullable Runnable tap) { barTap = tap; }
        // PanesHost
        @Nullable @Override public EditSession.Keyed panes() { return keyed; }
        @Override public void onPaneTap(@Nullable Runnable tap) { paneTap = tap; }
        @NonNull @Override public List<String[]> installedFonts() {
            List<String[]> fonts = new ArrayList<>();
            fonts.add(new String[] {"jetbrains", "JetBrains Mono"});
            return fonts;
        }
        @Override public void openFonts() { opened.add("openFonts"); }
        // LooksHost
        @Nullable @Override public Bitmap wallpaperFrame() { return frame; }
        @Override public void openSettings() { opened.add("openSettings"); }
        // KeyboardHost
        @Override public void openExtraKeys() { opened.add("openExtraKeys"); }
        @Override public void openKeyboardStyle() { opened.add("openKeyboardStyle"); }
        // PlaceHost
        @Override public int frontPlace() { return front; }
        @Override public int lastWorkspace() { return front > 0 ? front : 1; }
        @Override public int workspaceCount() { return 2; }
        @Override public boolean workspaceHolds(int number, boolean terminal) { return true; }
        @Override public boolean goToPlace(int place) { front = place; return true; }
        // ConfigHost
        @Override public void copyAsConfig(@NonNull String id) { opened.add("copyAsConfig:" + id); }

        /**
         * The window is rebuilt under the visit (a theme change recreates it), as the activity does
         * it: the old pane's edit mode is carried and leaves, and the new window's, over the same
         * stores, registers its providers and opens again from the carry.
         */
        public void rebuild() {
            String carried = controller.carry();
            controller.leaveForRebuild();
            idle();
            controller = new EditModeController(this);
            rebuilt();
            if (carried != null) controller.reopen(carried);
            idle();
        }

        /** The rebuilt window's providers join its new edit mode (the subclass's own wiring). */
        protected void rebuilt() { }

        /** Opens edit mode on {@code token}: a thing id here; a subclass may know more tokens. */
        public void open(@NonNull String token) {
            controller.openOn(token);
            idle();
        }

        public void idle() {
            float density = layer.getResources().getDisplayMetrics().density;
            int width = Math.round(360 * density);
            int height = Math.round(740 * density);
            layer.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            layer.layout(0, 0, width, height);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            layer.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            layer.layout(0, 0, width, height);
        }

        /** Every store the cards write, as one flat map. */
        @NonNull
        public Map<String, String> snapshot() {
            Map<String, String> m = new TreeMap<>();
            m.put("look.look", looks.look());
            m.put("look.tint", looks.tint());
            m.put("look.customTint", String.valueOf(looks.customTint()));
            m.put("look.corners", String.valueOf(looks.cornerRadiusDp()));
            m.put("look.depth", String.valueOf(looks.depth()));
            m.put("look.shine", String.valueOf(looks.shine()));
            m.put("look.edgeWidth", String.valueOf(looks.edgeWidth()));
            m.put("look.grain", looks.grainSet() ? String.valueOf(looks.grainStop()) : "follows");
            m.put("look.readableGlass", String.valueOf(looks.readableGlass()));
            for (TrmxProperty property : TrmxProperty.values()) {
                m.put("look.custom." + property, String.valueOf(looks.customValue(property)));
                m.put("look.global." + property, String.valueOf(looks.global(property)));
                for (TrmxSurface surface : TrmxSurface.values()) {
                    m.put("look.own." + surface + "." + property, looks.holdsOwn(surface, property)
                        ? String.valueOf(looks.value(surface, property)) : "follows");
                }
            }
            m.put("launcher.iconPack", iconPack);
            m.put("wallpaper.theme", theme);
            m.put("wallpaper.dim", String.valueOf(dim));
            m.put("wallpaper.homeDim", String.valueOf(homeDim));
            m.put("wallpaper.drift", String.valueOf(drift));
            m.put("wallpaper.colours", String.valueOf(fromWallpaper));
            m.put("home.columns", String.valueOf(columns));
            m.put("home.rows", String.valueOf(rows));
            m.put("home.labels", labels);
            m.put("home.numerals", numerals);
            m.put("home.azEdge", azEdge);
            m.put("bar.reading", String.valueOf(barReading));
            m.put("bar.rail", rail);
            m.put("bar.railSize", String.valueOf(railSize));
            m.put("bar.readings", barReadings);
            m.put("bar.detail", detail);
            m.put("bar.appsPerPage", String.valueOf(appsPerPage));
            m.put("bar.appIconSize", String.valueOf(appIconSize));
            m.put("bar.appGap", String.valueOf(appGap));
            m.put("bar.statusPlace", statusPlace);
            for (Map.Entry<String, String> tool : tools.entrySet()) m.put("bar.tools." + tool.getKey(), tool.getValue());
            for (Map.Entry<String, Object> other : keyedOthers.entrySet()) {
                m.put("keyed." + other.getKey(), String.valueOf(other.getValue()));
            }
            for (String key : keyedKeys()) m.put("keyedView." + key, String.valueOf(keyed.get(key)));
            m.put("place.front", String.valueOf(front));
            m.put("colours.fromWallpaper", String.valueOf(fromWallpaperColours));
            m.put("colours.current", colours.current());
            extraSnapshot(m);
            return m;
        }

        protected void extraSnapshot(@NonNull Map<String, String> m) { }
    }

    /** The Keyed constants, by reflection, so the snapshot names every key the card could write. */
    @NonNull
    static List<String> keyedKeys() {
        List<String> keys = new ArrayList<>();
        for (Field field : EditSession.Keyed.class.getFields()) {
            if (field.getType() != String.class) continue;
            try {
                String value = (String) field.get(null);
                if (value != null && !value.isEmpty() && field.getName().matches("[A-Z_]+")
                        && !field.getName().startsWith("DOCK_D") && !field.getName().equals("DOCK_FLOATING")) {
                    keys.add(value);
                }
            } catch (IllegalAccessException ignored) {
            }
        }
        return keys;
    }

    // ---------------------------------------------------------------------------------- the walk

    enum Kind { SLIDER, SWITCH, CHIP, ACTION, MARKER }

    static final class Ctl {
        View view;
        Kind kind;
        String label;
        String ctx;
        int ordinal;
        boolean enabled;

        String key() {
            return kind + "|" + ctx + "|" + label + "|" + ordinal;
        }
    }

    @Nullable
    static FrameLayout overlayOf(@NonNull Rig rig) {
        for (int i = rig.layer.getChildCount() - 1; i >= 0; i--) {
            View child = rig.layer.getChildAt(i);
            if (child instanceof FrameLayout && ((FrameLayout) child).getChildCount() > 3) return (FrameLayout) child;
        }
        return null;
    }

    @NonNull
    static List<Ctl> controls(@NonNull Rig rig) {
        List<Ctl> out = new ArrayList<>();
        FrameLayout overlay = overlayOf(rig);
        if (overlay == null) return out;
        Map<String, Integer> seen = new HashMap<>();
        for (int i = 0; i < overlay.getChildCount(); i++) {
            View child = overlay.getChildAt(i);
            if (child instanceof ScrollView && child.isShown()) walk(child, out, seen);
        }
        return out;
    }

    private static void walk(@NonNull View view, @NonNull List<Ctl> out, @NonNull Map<String, Integer> seen) {
        if (!view.isShown()) return;
        // A row's menu only taps its own chips, which are swept themselves (RowFoldAndCapsulesTest).
        if (view instanceof ChoiceMenu) return;
        Ctl ctl = null;
        if (view instanceof SeekBar) {
            ctl = make(view, Kind.SLIDER, String.valueOf(view.getContentDescription()));
        } else if (view instanceof CompoundButton) {
            ctl = make(view, Kind.SWITCH, String.valueOf(view.getContentDescription()));
        } else if (view.hasOnClickListeners()) {
            boolean marker = view instanceof FrameLayout && ((FrameLayout) view).getChildCount() == 1
                && !(((FrameLayout) view).getChildAt(0) instanceof TextView);
            String label = textOf(view);
            ctl = make(view, marker ? Kind.MARKER : (view instanceof TextView || view instanceof ViewGroup
                && hasSelectedSibling(view) ? Kind.CHIP : Kind.ACTION), label);
        }
        if (ctl != null) {
            String base = ctl.kind + "|" + ctl.ctx + "|" + ctl.label;
            int n = seen.containsKey(base) ? seen.get(base) : 0;
            seen.put(base, n + 1);
            ctl.ordinal = n;
            out.add(ctl);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) walk(group.getChildAt(i), out, seen);
        }
    }

    private static boolean hasSelectedSibling(@NonNull View view) {
        if (!(view.getParent() instanceof ViewGroup)) return false;
        ViewGroup parent = (ViewGroup) view.getParent();
        for (int i = 0; i < parent.getChildCount(); i++) {
            if (parent.getChildAt(i).hasOnClickListeners() && parent.getChildAt(i) instanceof ViewGroup) return true;
        }
        return false;
    }

    private static Ctl make(@NonNull View view, @NonNull Kind kind, @NonNull String label) {
        Ctl ctl = new Ctl();
        ctl.view = view;
        ctl.kind = kind;
        ctl.label = label;
        ctl.ctx = kind == Kind.SLIDER || kind == Kind.SWITCH ? "" : contextLabel(view);
        ctl.enabled = view.isEnabled();
        return ctl;
    }

    @NonNull
    private static String textOf(@NonNull View view) {
        CharSequence description = view.getContentDescription();
        if (description != null && description.length() > 0) return description.toString();
        if (view instanceof TextView) return ((TextView) view).getText().toString();
        return view.getClass().getSimpleName();
    }

    /** The nearest label above or before a control: the previous sibling text, climbing out of its row. */
    @NonNull
    private static String contextLabel(@NonNull View view) {
        View cur = view;
        for (int depth = 0; depth < 6 && cur.getParent() instanceof ViewGroup; depth++) {
            ViewGroup parent = (ViewGroup) cur.getParent();
            if (parent instanceof ScrollView) break;
            int index = parent.indexOfChild(cur);
            for (int i = index - 1; i >= 0; i--) {
                String text = labelText(parent.getChildAt(i));
                if (text != null) return text;
            }
            cur = parent;
        }
        return "?";
    }

    /** A reading ("10%", "3 of 8", "24 dp"): it moves with the control, so it never names it. */
    static boolean isValueText(@NonNull String text) {
        return text.replaceAll("(?i)\\b(of|dp|px|ms|x|cells?)\\b", "").matches("[\\d\\s%.+\\-]*");
    }

    @Nullable
    private static String labelText(@NonNull View view) {
        if (view instanceof TextView && !view.hasOnClickListeners()) {
            CharSequence text = ((TextView) view).getText();
            return text.length() == 0 || isValueText(text.toString()) ? null : text.toString();
        }
        if (view instanceof ViewGroup && !view.hasOnClickListeners()) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                String text = labelText(group.getChildAt(i));
                if (text != null) return text;
            }
        }
        return null;
    }

    /** What the control and its neighbours show: the thing the card says about the new value. */
    @NonNull
    static String shown(@NonNull Ctl ctl) {
        View view = ctl.view;
        switch (ctl.kind) {
            case SLIDER: {
                SeekBar bar = (SeekBar) view;
                return "progress " + bar.getProgress() + "/" + bar.getMax() + " text '" + valueText(bar) + "'";
            }
            case SWITCH:
                return "checked " + ((CompoundButton) view).isChecked();
            default: {
                StringBuilder sb = new StringBuilder("selected ").append(view.isSelected());
                if (view.getParent() instanceof ViewGroup) {
                    ViewGroup parent = (ViewGroup) view.getParent();
                    for (int i = 0; i < parent.getChildCount(); i++) {
                        View child = parent.getChildAt(i);
                        if (child instanceof TextView && !child.hasOnClickListeners()
                                && ((TextView) child).getText().length() > 0) {
                            sb.append(" text '").append(((TextView) child).getText()).append('\'');
                        }
                    }
                }
                return sb.toString();
            }
        }
    }

    /** A slider row's value text: the last plain text beside it (inline) or in the row above it. */
    @NonNull
    static String valueText(@NonNull SeekBar bar) {
        if (!(bar.getParent() instanceof ViewGroup)) return "";
        ViewGroup parent = (ViewGroup) bar.getParent();
        String text = lastPlainText(parent, bar);
        if (text != null && parent instanceof android.widget.LinearLayout
                && ((android.widget.LinearLayout) parent).getOrientation() == android.widget.LinearLayout.HORIZONTAL) {
            return text;
        }
        // A stacked row: a box of the head (label, value) over the slider's line.
        if (parent.getParent() instanceof android.widget.FrameLayout) {
            ViewGroup box = (ViewGroup) parent.getParent();
            View head = box.getChildAt(0);
            String headText = head instanceof ViewGroup ? lastPlainText((ViewGroup) head, bar) : null;
            if (headText != null) return headText;
        }
        int index = parent.indexOfChild(bar);
        if (index > 0) {
            View head = parent.getChildAt(index - 1);
            String headText = head instanceof ViewGroup ? lastPlainText((ViewGroup) head, bar) : null;
            if (headText != null) return headText;
        }
        return text == null ? "" : text;
    }

    @Nullable
    private static String lastPlainText(@NonNull ViewGroup group, @NonNull View except) {
        String last = null;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == except) continue;
            if (child instanceof TextView && !child.hasOnClickListeners()
                    && ((TextView) child).getText().length() > 0) {
                last = ((TextView) child).getText().toString();
            }
        }
        return last;
    }

    @Nullable
    static Ctl find(@NonNull List<Ctl> list, @NonNull Ctl like) {
        for (Ctl ctl : list) if (ctl.key().equals(like.key())) return ctl;
        return null;
    }

    // ---------------------------------------------------------------------------------- actions

    /** A finger's drag on a slider: down away from the target, a move onto it, up. */
    static void drag(@NonNull SeekBar bar, float fraction) {
        int width = bar.getWidth() - bar.getPaddingLeft() - bar.getPaddingRight();
        float target = bar.getPaddingLeft() + width * fraction;
        float slop = ViewConfiguration.get(bar.getContext()).getScaledTouchSlop();
        float from = fraction < 0.5f ? target + slop * 6 : target - slop * 6;
        long t = SystemClock.uptimeMillis();
        send(bar, t, t, MotionEvent.ACTION_DOWN, from);
        send(bar, t, t + 16, MotionEvent.ACTION_MOVE, target);
        send(bar, t, t + 32, MotionEvent.ACTION_MOVE, target);
        send(bar, t, t + 48, MotionEvent.ACTION_UP, target);
    }

    private static void send(@NonNull View view, long down, long at, int action, float x) {
        MotionEvent event = MotionEvent.obtain(down, at, action, x, view.getHeight() / 2f, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    static void keyStep(@NonNull SeekBar bar, int keyCode) {
        long t = SystemClock.uptimeMillis();
        bar.onKeyDown(keyCode, new KeyEvent(t, t, KeyEvent.ACTION_DOWN, keyCode, 0));
        bar.onKeyUp(keyCode, new KeyEvent(t, t + 10, KeyEvent.ACTION_UP, keyCode, 0));
    }

    @NonNull
    public static Map<String, String[]> diff(@NonNull Map<String, String> before, @NonNull Map<String, String> after) {
        Map<String, String[]> out = diffAll(before, after);
        out.keySet().removeIf(key -> key.startsWith("ui."));
        return out;
    }

    /** Every key that differs, the "ui." ones too (a sheet opened, a card shown): view state, not stored values. */
    @NonNull
    static Map<String, String[]> diffAll(@NonNull Map<String, String> before, @NonNull Map<String, String> after) {
        Map<String, String[]> out = new TreeMap<>();
        Set<String> keys = new HashSet<>(before.keySet());
        keys.addAll(after.keySet());
        for (String key : keys) {
            String a = before.get(key), b = after.get(key);
            if (a == null ? b != null : !a.equals(b)) out.put(key, new String[] {a, b});
        }
        return out;
    }

    @NonNull
    static String brief(@Nullable String value) {
        if (value == null) return "null";
        String flat = value.replace("\n", " / ");
        return flat.length() > 90 ? flat.substring(0, 90) + "..." : flat;
    }

    @NonNull
    public static String describe(@NonNull Map<String, String[]> changes) {
        if (changes.isEmpty()) return "(none)";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String[]> e : changes.entrySet()) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(e.getKey()).append(' ').append(brief(e.getValue()[0])).append("->").append(brief(e.getValue()[1]));
        }
        return sb.toString();
    }

    @Nullable
    public static WidgetEditBar stripOf(@NonNull Rig rig) {
        FrameLayout overlay = overlayOf(rig);
        if (overlay == null) return null;
        for (int i = 0; i < overlay.getChildCount(); i++) {
            if (overlay.getChildAt(i) instanceof WidgetEditBar) return (WidgetEditBar) overlay.getChildAt(i);
        }
        return null;
    }

    /** Whether the strip's Undo glyph is live now (after the card settles). */
    static boolean undoLive(@NonNull Rig rig) {
        rig.idle();
        WidgetEditBar bar = stripOf(rig);
        return bar != null && bar.canUndo();
    }

    /** Clicks Undo until the stores equal {@code want}; the clicks it took, or -1 when they never did. */
    public static int undoTo(@NonNull Rig rig, @NonNull Map<String, String> want) {
        WidgetEditBar bar = stripOf(rig);
        if (bar == null) return -1;
        int clicks = 0;
        while (clicks < 8) {
            if (diff(want, rig.snapshot()).isEmpty()) return clicks;
            rig.idle();
            if (!bar.canUndo()) return -1;
            bar.undoButton().performClick();
            rig.idle();
            clicks++;
        }
        return diff(want, rig.snapshot()).isEmpty() ? clicks : -1;
    }

    /** Clicks Revert once; the keys that still differ from {@code want}, empty when it put every store back. */
    @NonNull
    public static Map<String, String[]> revertTo(@NonNull Rig rig, @NonNull Map<String, String> want) {
        WidgetEditBar bar = stripOf(rig);
        if (bar == null) return diff(want, rig.snapshot());
        rig.idle();
        bar.revertButton().performClick();
        rig.idle();
        Map<String, String[]> left = diff(want, rig.snapshot());
        // Revert does not take the page in front back: where the visit stands is not a stored value.
        left.remove("place.front");
        return left;
    }

    /**
     * (f): on a fresh rig, the variant's clicks, the action and then Revert put every store back as
     * edit mode opened (Dock layouts and button definitions included); the clicks that brought the
     * variant up (a look chosen) go back too. An action that changed nothing is not judged.
     */
    private void revertCheck(@NonNull String card, @NonNull Ctl ctl, @NonNull Variant variant,
                             @NonNull String what, @NonNull java.util.function.Consumer<Ctl> action) {
        String thingId = rigThing(card);
        Rig rig = newRig(FRONTS.getOrDefault(thingId, 0));
        rig.open(thingId);
        Map<String, String> s0 = rig.snapshot();
        for (String key : variant.clicks) {
            Ctl click = find(controls(rig), keyed(key));
            if (click == null) return;
            click.view.performClick();
            rig.idle();
        }
        Ctl c = find(controls(rig), ctl);
        if (c == null) return;
        Map<String, String> before = rig.snapshot();
        action.accept(c);
        rig.idle();
        if (diff(before, rig.snapshot()).isEmpty()) return;
        Map<String, String[]> left = revertTo(rig, s0);
        boolean ok = left.isEmpty();
        TABLE.add(new String[] {card, label(ctl), what + ", Revert", ok ? "(restored)" : describe(left), "-", "-",
            ok ? "ok" : "RED"});
        if (!ok) fail(card, ctl, what + ", Revert", "(f) Revert does not restore: " + describe(left));
    }

    // ---------------------------------------------------------------------------------- expectation

    /**
     * (b): which keys a control may change, by card and label. The rules are the surfaces and settings
     * the labels name; a card with no entry for a label reports "no expectation written".
     */
    @Nullable
    static String[] expect(@NonNull String card, @NonNull Ctl ctl) {
        return CardExpectations.of(card, ctl.kind.name(), ctl.ctx, ctl.label);
    }

    // ---------------------------------------------------------------------------------- the sweep

    /** One variant of a card: the clicks (by control key) that bring up a tab or fold first. */
    static final class Variant {
        final List<String> clicks;
        Variant(List<String> clicks) { this.clicks = clicks; }
    }

    @NonNull
    /** A fresh rig; the Dock's sweep returns one with the Dock wired in. */
    protected Rig newRig(int front) {
        return new Rig(front);
    }

    /** Where the place in front stands for a card's token (0: Home). */
    static final Map<String, Integer> FRONTS = new HashMap<>();

    private Rig openVariant(@NonNull String thingId, @NonNull Variant variant) {
        Rig rig = newRig(FRONTS.getOrDefault(thingId, 0));
        rig.open(thingId);
        for (String key : variant.clicks) {
            Ctl ctl = find(controls(rig), keyed(key));
            Assert.assertNotNull("variant click " + key, ctl);
            ctl.view.performClick();
            rig.idle();
        }
        return rig;
    }

    private static Ctl keyed(@NonNull String key) {
        Ctl ctl = new Ctl();
        String[] parts = key.split("\\|", -1);
        ctl.kind = Kind.valueOf(parts[0]);
        ctl.ctx = parts[1];
        ctl.label = parts[2];
        ctl.ordinal = Integer.parseInt(parts[3]);
        return ctl;
    }

    /** Sweeps one card: every control of every variant, each on a fresh controller. */
    void sweep(@NonNull String card, @NonNull String thingId) {
        Deque<Variant> queue = new ArrayDeque<>();
        queue.add(new Variant(new ArrayList<>()));
        Set<String> tested = new HashSet<>();
        Set<String> signatures = new HashSet<>();
        int swept = 0;
        while (!queue.isEmpty()) {
            Variant variant = queue.poll();
            Rig probe = openVariant(thingId, variant);
            List<Ctl> list = controls(probe);
            String signature = signatureOf(list);
            if (!signatures.add(signature)) continue;
            List<String> keys = new ArrayList<>();
            for (Ctl ctl : list) keys.add(ctl.key());
            for (String key : keys) {
                if (!tested.add(key)) continue;
                Rig rig = openVariant(thingId, variant);
                Ctl ctl = find(controls(rig), keyed(key));
                if (ctl == null) continue;
                if (ctl.kind == Kind.MARKER) continue;
                if (!ctl.enabled) {
                    TABLE.add(new String[] {card, label(ctl), "(disabled)", "-", shown(ctl), "-", "skipped"});
                    continue;
                }
                swept++;
                Variant child = exercise(card, rig, ctl, variant);
                if (child != null) queue.add(child);
            }
        }
        SWEPT.put(card, swept);
    }

    @NonNull
    private static String signatureOf(@NonNull List<Ctl> list) {
        StringBuilder sb = new StringBuilder();
        for (Ctl ctl : list) if (ctl.kind != Kind.MARKER) sb.append(ctl.key()).append(';');
        return sb.toString();
    }

    @NonNull
    static String label(@NonNull Ctl ctl) {
        return ctl.ctx.isEmpty() || ctl.ctx.equals("?") ? ctl.kind + " " + ctl.label
            : ctl.kind + " " + ctl.ctx + " > " + ctl.label;
    }

    /** Drives one control; returns a variant to sweep when the action only moved the UI (a tab, a fold). */
    @Nullable
    private Variant exercise(@NonNull String card, @NonNull Rig rig, @NonNull Ctl ctl, @NonNull Variant variant) {
        switch (ctl.kind) {
            case SLIDER: {
                SeekBar bar = (SeekBar) ctl.view;
                int max = bar.getMax();
                int[] targets = {0, max, max / 2};
                Set<Integer> done = new HashSet<>();
                for (int i = 0; i < targets.length; i++) {
                    int target = targets[i];
                    String what = i == 0 ? "drag to min" : i == 1 ? "drag to max" : "drag to middle";
                    Rig fresh = i == 0 ? rig : openVariant(rigThing(card), variant);
                    Ctl c = i == 0 ? ctl : find(controls(fresh), ctl);
                    if (c == null) continue;
                    SeekBar slider = (SeekBar) c.view;
                    if (!done.add(target)) continue;
                    run(card, fresh, c, what, () -> drag(slider, max == 0 ? 0 : (float) target / max), true);
                    revertCheck(card, ctl, variant, what,
                        found -> drag((SeekBar) found.view, max == 0 ? 0 : (float) target / max));
                }
                Rig stepRig = openVariant(rigThing(card), variant);
                Ctl stepCtl = find(controls(stepRig), ctl);
                if (stepCtl != null) {
                    SeekBar slider = (SeekBar) stepCtl.view;
                    int key = slider.getProgress() >= slider.getMax() ? KeyEvent.KEYCODE_DPAD_LEFT
                        : KeyEvent.KEYCODE_DPAD_RIGHT;
                    run(card, stepRig, stepCtl, "key step " + (key == KeyEvent.KEYCODE_DPAD_LEFT ? "left" : "right"),
                        () -> keyStep(slider, key), false);
                }
                followTest(card, ctl, variant);
                return null;
            }
            case SWITCH: {
                CompoundButton toggle = (CompoundButton) ctl.view;
                String toggleWhat = "toggle " + (toggle.isChecked() ? "off" : "on");
                run(card, rig, ctl, toggleWhat, toggle::performClick, true);
                revertCheck(card, ctl, variant, toggleWhat, found -> found.view.performClick());
                Rig back = openVariant(rigThing(card), variant);
                Ctl again = find(controls(back), ctl);
                if (again != null) {
                    Map<String, String> before = back.snapshot();
                    CompoundButton b = (CompoundButton) again.view;
                    boolean was = b.isChecked();
                    b.performClick();
                    back.idle();
                    b.performClick();
                    back.idle();
                    Ctl last = find(controls(back), ctl);
                    Map<String, String[]> changes = diff(before, back.snapshot());
                    boolean ok = changes.isEmpty() && last != null && ((CompoundButton) last.view).isChecked() == was;
                    TABLE.add(new String[] {card, label(ctl), "toggle twice", describe(changes),
                        last == null ? "gone" : shown(last), "-", ok ? "ok" : "RED"});
                    if (!ok) fail(card, ctl, "toggle twice",
                        "a second click did not bring the value or the switch back: " + describe(changes));
                }
                return null;
            }
            default:
                return exerciseClick(card, rig, ctl, variant);
        }
    }

    private static String rigThing(@NonNull String card) {
        return THINGS.get(card);
    }

    static final Map<String, String> THINGS = new HashMap<>();

    @Nullable
    private Variant exerciseClick(@NonNull String card, @NonNull Rig rig, @NonNull Ctl ctl, @NonNull Variant variant) {
        boolean wasSelected = ctl.view.isSelected();
        boolean selectable = hasSelectedPeer(ctl.view);
        if (selectable && wasSelected && !multiSelect(ctl.view)) {
            TABLE.add(new String[] {card, label(ctl), "(already chosen)", "-", shown(ctl), "-", "skipped"});
            return null;
        }
        List<Ctl> before = controls(rig);
        String signature = signatureOf(before);
        Map<String, String> s0 = rig.snapshot();
        int openedBefore = rig.opened.size();
        ctl.view.performClick();
        rig.idle();
        Map<String, String> s1 = rig.snapshot();
        Map<String, String[]> changes = diff(s0, s1);
        List<Ctl> afterList = controls(rig);
        Ctl after = find(afterList, ctl);
        Map<String, String[]> uiChanges = diffAll(s0, s1);
        uiChanges.keySet().removeIf(key -> !key.startsWith("ui."));
        boolean opened = rig.opened.size() > openedBefore || !uiChanges.isEmpty();
        String openedText = rig.opened.size() > openedBefore ? "opens " + rig.opened.get(rig.opened.size() - 1)
            : !uiChanges.isEmpty() ? "view: " + describe(uiChanges) : "";
        if (changes.isEmpty() && !opened && !signatureOf(afterList).equals(signature)) {
            TABLE.add(new String[] {card, label(ctl), "click", "(none)", "UI moves (tab or fold)", "-", "ui"});
            List<String> clicks = new ArrayList<>(variant.clicks);
            clicks.add(ctl.key());
            return new Variant(clicks);
        }
        Variant spawned = null;
        if (!changes.isEmpty() && !signatureOf(afterList).equals(signature)) {
            // The click brought other controls up (Custom's sliders, Floating's rows): sweep them too.
            List<String> clicks = new ArrayList<>(variant.clicks);
            clicks.add(ctl.key());
            spawned = new Variant(clicks);
        }
        List<String> problems = new ArrayList<>();
        if (changes.isEmpty() && !opened) {
            problems.add("(a) the click changed no key and opened nothing");
        }
        if (!changes.isEmpty()) checkExpectation(card, ctl, changes, problems);
        String shownText = after == null ? "control gone" : shown(after);
        if (!changes.isEmpty() && after != null && selectable) {
            boolean now = after.view.isSelected();
            if (now == wasSelected) problems.add("(c) the chip does not show the change (selected still " + now + ")");
        }
        String undoText = "-";
        if (!changes.isEmpty() && !undoLive(rig)) problems.add("(e) the Undo glyph is still dim after the change");
        if (!changes.isEmpty()) {
            int clicks = undoTo(rig, s0);
            undoText = clicks < 0 ? "NOT restored: " + describe(diff(s0, rig.snapshot()))
                : clicks == 1 ? "1 undo" : clicks + " undos";
            if (clicks < 0) problems.add("(e) Undo does not restore: " + describe(diff(s0, rig.snapshot())));
            else if (clicks > 1) NOTES.add(card + " / " + label(ctl) + ": one click took " + clicks + " undos");
        }
        TABLE.add(new String[] {card, label(ctl), "click", changes.isEmpty() ? openedText : describe(changes),
            shownText, undoText, problems.isEmpty() ? "ok" : "RED"});
        for (String problem : problems) fail(card, ctl, "click", problem);
        if (!changes.isEmpty()) revertCheck(card, ctl, variant, "click", found -> found.view.performClick());
        return spawned;
    }

    private static boolean hasSelectedPeer(@NonNull View view) {
        if (view.isSelected()) return true;
        if (!(view.getParent() instanceof ViewGroup)) return false;
        ViewGroup parent = (ViewGroup) view.getParent();
        for (int i = 0; i < parent.getChildCount(); i++) {
            if (parent.getChildAt(i) != view && parent.getChildAt(i).isSelected()) return true;
        }
        return false;
    }

    private static boolean multiSelect(@NonNull View view) {
        if (!(view.getParent() instanceof ViewGroup)) return false;
        ViewGroup parent = (ViewGroup) view.getParent();
        int chosen = 0;
        for (int i = 0; i < parent.getChildCount(); i++) if (parent.getChildAt(i).isSelected()) chosen++;
        return chosen >= 2;
    }

    private void checkExpectation(@NonNull String card, @NonNull Ctl ctl, @NonNull Map<String, String[]> changes,
                                  @NonNull List<String> problems) {
        String[] allowed = expect(card, ctl);
        if (allowed == null) {
            NOTES.add("no expectation written: " + card + " / " + label(ctl) + " changed " + describe(changes));
            return;
        }
        for (String key : changes.keySet()) {
            boolean ok = false;
            for (String prefix : allowed) if (key.startsWith(prefix)) ok = true;
            if (!ok) {
                problems.add("(b) changed " + key + ", expected only " + java.util.Arrays.toString(allowed));
            }
        }
    }

    private static final Pattern NUMBER = Pattern.compile("-?\\d+");

    /** Drives a slider action: read before, act, read after, check, Follow Global, Undo. */
    private void run(@NonNull String card, @NonNull Rig rig, @NonNull Ctl ctl, @NonNull String what,
                     @NonNull Runnable action, boolean followToo) {
        SeekBar bar = ctl.kind == Kind.SLIDER ? (SeekBar) ctl.view : null;
        boolean checkedBefore = ctl.kind == Kind.SWITCH && ((CompoundButton) ctl.view).isChecked();
        Map<String, String> s0 = rig.snapshot();
        int progressBefore = bar == null ? 0 : bar.getProgress();
        String textBefore = bar == null ? "" : valueText(bar);
        action.run();
        rig.idle();
        Map<String, String> s1 = rig.snapshot();
        Map<String, String[]> changes = diff(s0, s1);
        Ctl after = find(controls(rig), ctl);
        List<String> problems = new ArrayList<>();
        if (bar != null && bar.getProgress() == progressBefore && changes.isEmpty()) {
            TABLE.add(new String[] {card, label(ctl), what, "(none)", "slider already there", "-", "skipped"});
            return;
        }
        if (changes.isEmpty()) problems.add("(a) the control moved but no key changed");
        else checkExpectation(card, ctl, changes, problems);
        String shownText = after == null ? "control gone" : shown(after);
        if (bar == null && after != null && !changes.isEmpty()
                && ((CompoundButton) after.view).isChecked() == checkedBefore) {
            problems.add("(c) the switch does not show the change (checked still " + checkedBefore + ")");
        }
        if (bar != null && after != null && !changes.isEmpty()) {
            SeekBar now = (SeekBar) after.view;
            String textAfter = valueText(now);
            if (now.getProgress() != bar.getProgress() && after.view != bar) {
                problems.add("(c) the slider shows " + now.getProgress() + ", it was moved to " + bar.getProgress());
            }
            if (!textAfter.equals(textBefore)) {
                Matcher m = NUMBER.matcher(textAfter);
                String shownNumber = m.find() ? m.group() : null;
                boolean found = false;
                for (String[] change : changes.values()) {
                    if (change[1] != null && change[1].equals(shownNumber)) found = true;
                }
                if (shownNumber != null && !found && !textAfter.contains(" of ")) {
                    NOTES.add(card + " / " + label(ctl) + " " + what + ": text '" + textAfter
                        + "' vs stored " + describe(changes));
                }
            } else if (progressBefore != now.getProgress()) {
                problems.add("(c) the value text '" + textAfter + "' did not change with the slider");
            }
        }
        if (!changes.isEmpty() && !undoLive(rig)) problems.add("(e) the Undo glyph is still dim after the change");
        int clicks = undoTo(rig, s0);
        String undoText = clicks < 0 ? "NOT restored: " + describe(diff(s0, rig.snapshot()))
            : clicks == 1 ? "1 undo" : clicks + " undos";
        if (clicks < 0) problems.add("(e) Undo does not restore: " + describe(diff(s0, rig.snapshot())));
        else if (clicks > 1) NOTES.add(card + " / " + label(ctl) + " " + what
            + ": one action took " + clicks + " undos");
        TABLE.add(new String[] {card, label(ctl), what, describe(changes),
            shownText, undoText, problems.isEmpty() ? "ok" : "RED"});
        for (String problem : problems) fail(card, ctl, what, problem);
    }

    /** (d): an own value's Follow Global marker returns the surface to following Global. */
    private void followTest(@NonNull String card, @NonNull Ctl ctl, @NonNull Variant variant) {
        Rig rig = openVariant(rigThing(card), variant);
        Ctl c = find(controls(rig), ctl);
        if (c == null) return;
        SeekBar slider = (SeekBar) c.view;
        Map<String, String> s0 = rig.snapshot();
        drag(slider, 1f);
        rig.idle();
        Map<String, String> s1 = rig.snapshot();
        String own = null;
        for (String key : diff(s0, s1).keySet()) if (key.startsWith("look.own.")) own = key;
        if (own == null) return;
        c = find(controls(rig), ctl);
        View marker = c == null ? null : markerOf((SeekBar) c.view);
        if (marker == null) {
            fail(card, ctl, "follow global", "(d) the row holds " + own + " but shows no Follow Global marker");
            TABLE.add(new String[] {card, label(ctl), "follow global", describe(diff(s0, s1)), "no marker", "-", "RED"});
            return;
        }
        marker.performClick();
        rig.idle();
        Map<String, String> s2 = rig.snapshot();
        List<String> problems = new ArrayList<>();
        if (!"follows".equals(s2.get(own))) problems.add("(d) Follow Global left " + own + " at " + s2.get(own));
        Ctl last = find(controls(rig), ctl);
        String shownText = last == null ? "control gone" : shown(last);
        TABLE.add(new String[] {card, label(ctl), "follow global", own + " " + s1.get(own) + "->" + s2.get(own),
            shownText, "-", problems.isEmpty() ? "ok" : "RED"});
        for (String problem : problems) fail(card, ctl, "follow global", problem);
    }

    @Nullable
    private static View markerOf(@NonNull SeekBar bar) {
        if (!(bar.getParent() instanceof ViewGroup)) return null;
        ViewGroup parent = (ViewGroup) bar.getParent();
        View found = markerIn(parent, bar);
        if (found != null) return found;
        int index = parent.indexOfChild(bar);
        if (index > 0 && parent.getChildAt(index - 1) instanceof ViewGroup) {
            return markerIn((ViewGroup) parent.getChildAt(index - 1), bar);
        }
        return null;
    }

    @Nullable
    private static View markerIn(@NonNull ViewGroup group, @NonNull View except) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == except) continue;
            if (child instanceof FrameLayout && child.hasOnClickListeners() && ((FrameLayout) child).getChildCount() == 1
                    && !(((FrameLayout) child).getChildAt(0) instanceof TextView)) {
                return child;
            }
        }
        return null;
    }

    void fail(@NonNull String card, @NonNull Ctl ctl, @NonNull String what, @NonNull String problem) {
        String line = card + " / " + label(ctl) + " / " + what + ": " + problem;
        RED.add(line);
        collector.addError(new AssertionError(line));
    }

    // ---------------------------------------------------------------------------------- the cards

    protected void card(@NonNull String name, @NonNull String token) {
        card(name, token, 0);
    }

    /** Sweeps {@code token}'s card with place {@code front} in front (0 Home, 1 a Workspace). */
    protected void card(@NonNull String name, @NonNull String token, int front) {
        THINGS.put(name, token);
        FRONTS.put(token, front);
        sweep(name, token);
    }

}
