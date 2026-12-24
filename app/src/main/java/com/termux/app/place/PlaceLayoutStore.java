package com.termux.app.place;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.page.PageKind;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.app.place.layout.LayoutStore;
import com.termux.app.place.layout.Layouts;
import com.termux.app.place.layout.LayoutsJson;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.LayoutStyle;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicInteger;

import static com.termux.app.place.LayoutKeys.layoutKey;
import static com.termux.app.place.LayoutKeys.layoutWideKey;
import static com.termux.app.place.LayoutKeys.memoryKey;

/**
 * What the launcher keeps about its layout in each orientation: the keyboard's type, Home's widget
 * grid, the three sizes, where a floating keyboard and the dictation pill were left, and which
 * pages were left with the keyboard up.
 *
 * <p>The values live in the {@code layouts} documents (ADR 0020), read and written through
 * {@link LayoutDocumentPrefs}; an older install's keys are brought there as the store opens
 * ({@link PlaceLayoutUpgrade}). A value never set answers with the launcher's own preference or its
 * default. {@link #revision()} moves with every write here, to a document, or to the launcher's
 * preferences, so a caller can hold what it read until something changed.
 *
 * <p>No Android views here: it works on {@link SharedPreferences} and is tested as such.
 */
public final class PlaceLayoutStore {

    /** What {@link #floatingKeyboardX} and its like answer until the thing is first dragged. */
    public static final float FLOAT_POSITION_UNSET = -1f;

    private static final String KEY_WIDGET_COLUMNS = "widget_columns";
    private static final String KEY_WIDGET_ROWS = "widget_rows";
    private static final String KEY_KEYBOARD_FLOAT_X = "keyboard_float_x";
    private static final String KEY_KEYBOARD_FLOAT_Y = "keyboard_float_y";
    private static final String KEY_VOICE_PILL_X = "voice_pill_x";
    private static final String KEY_VOICE_PILL_Y = "voice_pill_y";

    @NonNull private final TermuxAppSharedPreferences mPreferences;
    /** Null where the launcher has no preferences to read: everything answers its default. */
    @Nullable private final LayoutDocumentPrefs mStore;
    @NonNull private final AtomicInteger mRevision = new AtomicInteger();
    /** Held here: the preferences keep their listeners weakly. */
    @NonNull private final SharedPreferences.OnSharedPreferenceChangeListener mChangeListener =
        (preferences, key) -> mRevision.incrementAndGet();

    public PlaceLayoutStore(@NonNull TermuxAppSharedPreferences preferences) {
        mPreferences = preferences;
        mStore = PlaceLayoutUpgrade.bringUpToDate(preferences);
        if (mStore == null) return;
        mStore.registerOnSharedPreferenceChangeListener(mChangeListener);
        // The documents live in a file of their own, which the listener above never hears.
        LayoutStore documents = mStore.documents();
        if (documents != null) documents.addListener(new RevisionBump(documents, mRevision));
    }

    /** Bumps a store's revision on every layouts change; lets go once the store is gone. */
    private static final class RevisionBump implements LayoutStore.Listener {
        @NonNull private final LayoutStore mDocuments;
        @NonNull private final WeakReference<AtomicInteger> mRevision;

        RevisionBump(@NonNull LayoutStore documents, @NonNull AtomicInteger revision) {
            mDocuments = documents;
            mRevision = new WeakReference<>(revision);
        }

        @Override
        public void onLayoutsChanged(@NonNull Layouts layouts) {
            AtomicInteger revision = mRevision.get();
            if (revision == null) mDocuments.removeListener(this);
            else revision.incrementAndGet();
        }
    }

    /** Moves with every write that can change what this store answers. */
    public int revision() {
        return mRevision.get();
    }

    /** The preferences with the layout keys read from their documents, for a test to check. */
    @VisibleForTesting
    @Nullable
    public SharedPreferences layoutPreferences() {
        return mStore;
    }

    /**
     * How a Home page ({@code home}) or any other page is laid out in {@code orientation}.
     * {@code letters} is the side Home's letters stand on, null when they stand on none;
     * {@code lettersInTab}, that a tab there brings them out.
     */
    @NonNull
    public PlaceLayout layout(@NonNull PlaceOrientation orientation, boolean home,
                              @Nullable Edge letters, boolean lettersInTab) {
        return new PlaceLayout(orientation, home,
            mPreferences.getLayoutStyle() == LayoutStyle.FLOATING,
            home ? letters : null, lettersInTab,
            KeyboardForm.worn(placeKeyboardForm(orientation)),
            home ? isHomeKeyboardAlwaysOn() : isKeyboardShown());
    }

    // ---------------------------------------------------------------- the keyboard

    /** The keyboard's stored type: one for every page, held by Home's document. */
    @NonNull
    public KeyboardForm placeKeyboardForm(@NonNull PlaceOrientation orientation) {
        return KeyboardForm.parse(
            readString(layoutKey(LayoutVariant.HOME, orientation, LayoutsJson.KEYBOARD_FORM)),
            KeyboardForm.DOCKED);
    }

    public void setPlaceKeyboardForm(@NonNull PlaceOrientation orientation,
                                     @NonNull KeyboardForm form) {
        writeString(layoutKey(LayoutVariant.HOME, orientation, LayoutsJson.KEYBOARD_FORM),
            form.storageValue());
    }

    /**
     * Whether an open keyboard shrinks the Linux display under it or floats over it, until the user
     * chooses otherwise. The terminal's text always takes the room, whatever is stored here.
     */
    @NonNull
    public KeyboardMode keyboardMode(@NonNull PlaceOrientation orientation) {
        return KeyboardMode.parse(
            readString(layoutKey(LayoutVariant.NORMAL, orientation, LayoutsJson.KEYBOARD_MODE)),
            KeyboardMode.OVERLAY);
    }

    public void setKeyboardMode(@NonNull PlaceOrientation orientation, @NonNull KeyboardMode mode) {
        writeString(layoutKey(LayoutVariant.NORMAL, orientation, LayoutsJson.KEYBOARD_MODE),
            mode.storageValue());
    }

    /**
     * Whether the keyboard may come up away from Home: the palette's Keyboard on/off, read the
     * other way round. One value for both orientations: the keyboard is switched off because a
     * hardware keyboard is in use, not because the phone was turned.
     */
    public boolean isKeyboardShown() {
        return !mPreferences.isKeyboardTurnedOff();
    }

    public void setKeyboardShown(boolean shown) {
        if (isKeyboardShown() == shown) return;
        mPreferences.setKeyboardTurnedOff(!shown);
        mRevision.incrementAndGet();
    }

    /** Whether the keyboard stays up on every Home page and takes rows of the widget grid. */
    public boolean isHomeKeyboardAlwaysOn() {
        return mStore != null && mStore.getBoolean(
            layoutWideKey(LayoutVariant.HOME, LayoutsJson.KEYBOARD_SHOWN), false);
    }

    public void setHomeKeyboardAlwaysOn(boolean on) {
        if (isHomeKeyboardAlwaysOn() != on)
            writeBoolean(layoutWideKey(LayoutVariant.HOME, LayoutsJson.KEYBOARD_SHOWN), on);
    }

    /** The rows always on took from the grid when it was turned on; 0 while it is off. */
    public int homeKeyboardRows() {
        return mStore == null ? 0 : Math.max(0, mStore.getInt(
            layoutWideKey(LayoutVariant.HOME, LayoutsJson.KEYBOARD_ROWS), 0));
    }

    public void setHomeKeyboardRows(int rows) {
        writeInt(layoutWideKey(LayoutVariant.HOME, LayoutsJson.KEYBOARD_ROWS), Math.max(0, rows));
    }

    /** Whether pages of this kind were left with the keyboard up, which they come back with. */
    public boolean wasKeyboardOpen(@NonNull PageKind place) {
        return mStore != null
            && mStore.getBoolean(memoryKey(place, LayoutsJson.KEYBOARD_OPEN), false);
    }

    public void setKeyboardOpen(@NonNull PageKind place, boolean open) {
        writeBoolean(memoryKey(place, LayoutsJson.KEYBOARD_OPEN), open);
    }

    /**
     * Whether Home page {@code pageId} was left with the keyboard up. A page never written answers
     * with Home's own memory, which every Home page shared before.
     */
    public boolean wasHomePageKeyboardOpen(int pageId) {
        String key = homePageKeyboardKey(pageId);
        if (mStore != null && mStore.contains(key)) return mStore.getBoolean(key, false);
        return wasKeyboardOpen(PageKind.HOME);
    }

    public void setHomePageKeyboardOpen(int pageId, boolean open) {
        writeBoolean(homePageKeyboardKey(pageId), open);
    }

    /** {@code place.home.keyboard_open.<page id>}: one Home page's keyboard memory. */
    @VisibleForTesting
    @NonNull
    static String homePageKeyboardKey(int pageId) {
        return memoryKey(PageKind.HOME, LayoutsJson.KEYBOARD_OPEN) + "." + pageId;
    }

    // ---------------------------------------------------------------- Home's widget grid

    /** The grid's columns: landscape's own, or portrait's while landscape has none (ADR 0020 §13). */
    public int widgetColumns(@NonNull PlaceOrientation orientation) {
        int own = orientation == PlaceOrientation.LANDSCAPE ? ownLandscapeWidgetColumns() : 0;
        return own > 0 ? own : clampColumns(readInt(gridKey(PlaceOrientation.PORTRAIT,
            KEY_WIDGET_COLUMNS), mPreferences.getAppLauncherWidgetGridColumns()));
    }

    /** The grid's rows in this orientation, as {@link #widgetColumns} reads columns. */
    public int widgetRows(@NonNull PlaceOrientation orientation) {
        int own = orientation == PlaceOrientation.LANDSCAPE ? ownLandscapeWidgetRows() : 0;
        return own > 0 ? own : clampRows(readInt(gridKey(PlaceOrientation.PORTRAIT,
            KEY_WIDGET_ROWS), mPreferences.getAppLauncherWidgetGridRows()));
    }

    /** Landscape's own columns, or 0 while they follow portrait's. */
    public int ownLandscapeWidgetColumns() {
        int own = readInt(gridKey(PlaceOrientation.LANDSCAPE, KEY_WIDGET_COLUMNS), 0);
        return own > 0 ? clampColumns(own) : 0;
    }

    /** Landscape's own rows, or 0 while they follow portrait's. */
    public int ownLandscapeWidgetRows() {
        int own = readInt(gridKey(PlaceOrientation.LANDSCAPE, KEY_WIDGET_ROWS), 0);
        return own > 0 ? clampRows(own) : 0;
    }

    /** Landscape's columns follow portrait's again. */
    public void clearLandscapeWidgetColumns() {
        remove(gridKey(PlaceOrientation.LANDSCAPE, KEY_WIDGET_COLUMNS));
    }

    /** Landscape's rows follow portrait's again. */
    public void clearLandscapeWidgetRows() {
        remove(gridKey(PlaceOrientation.LANDSCAPE, KEY_WIDGET_ROWS));
    }

    public void setWidgetColumns(@NonNull PlaceOrientation orientation, int columns) {
        writeInt(gridKey(orientation, KEY_WIDGET_COLUMNS), clampColumns(columns));
    }

    public void setWidgetRows(@NonNull PlaceOrientation orientation, int rows) {
        writeInt(gridKey(orientation, KEY_WIDGET_ROWS), clampRows(rows));
    }

    @NonNull
    private static String gridKey(@NonNull PlaceOrientation orientation, @NonNull String key) {
        return layoutKey(LayoutVariant.HOME, orientation, key);
    }

    private static int clampColumns(int columns) {
        return Math.max(TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_COLUMNS,
            Math.min(TERMUX_APP.MAX_APP_LAUNCHER_WIDGET_GRID_COLUMNS, columns));
    }

    private static int clampRows(int rows) {
        return Math.max(TERMUX_APP.MIN_APP_LAUNCHER_WIDGET_GRID_ROWS,
            Math.min(TERMUX_APP.MAX_APP_LAUNCHER_WIDGET_GRID_ROWS, rows));
    }

    // ---------------------------------------------------------------- the three sizes

    /*
     * How tall the dock, the keyboard and the air under its last key row stand, one value for every
     * page (docs/adr/0001-sizes-live-in-the-layout-store.md, whose per-place scope ADR 0003
     * retired). They are not part of PlaceLayout: they move under a dragging finger, so they are
     * asked for where they are used instead of retiring the held layout per frame.
     */

    /** How tall the pinned apps row stands, as a multiple of its unscaled height. */
    public float dockHeightScale(@NonNull PlaceOrientation orientation) {
        String key = sizeKey(orientation, LayoutsJson.DOCK_HEIGHT);
        float value = mStore != null && mStore.contains(key)
            ? mStore.getFloat(key, TERMUX_APP.DEFAULT_APP_LAUNCHER_BAR_HEIGHT)
            : mPreferences.getSharedAppLauncherBarHeightScale();
        return TermuxAppSharedPreferences.clampAppLauncherBarHeightScale(value);
    }

    public void setDockHeightScale(@NonNull PlaceOrientation orientation, float scale) {
        writeFloat(sizeKey(orientation, LayoutsJson.DOCK_HEIGHT),
            TermuxAppSharedPreferences.clampAppLauncherBarHeightScale(scale));
    }

    /** How tall the in-app keyboard stands, as a multiple of its unscaled height. */
    public float keyboardHeightScale(@NonNull PlaceOrientation orientation) {
        String key = sizeKey(orientation, LayoutsJson.KEYBOARD_HEIGHT);
        float value = mStore != null && mStore.contains(key)
            ? mStore.getFloat(key, mPreferences.getDefaultInAppKeyboardHeightScale())
            : mPreferences.getSharedInAppKeyboardHeightScale(
                orientation == PlaceOrientation.LANDSCAPE);
        return TermuxAppSharedPreferences.clampInAppKeyboardHeightScale(value);
    }

    public void setKeyboardHeightScale(@NonNull PlaceOrientation orientation, float scale) {
        writeFloat(sizeKey(orientation, LayoutsJson.KEYBOARD_HEIGHT),
            TermuxAppSharedPreferences.clampInAppKeyboardHeightScale(scale));
    }

    /** Extra air in dp under the last key row, inside the keyboard's own surface. */
    public int keyboardChinDp(@NonNull PlaceOrientation orientation) {
        String key = sizeKey(orientation, LayoutsJson.KEYBOARD_CHIN);
        int value = mStore != null && mStore.contains(key)
            ? mStore.getInt(key, TERMUX_APP.DEFAULT_IN_APP_KEYBOARD_BOTTOM_PADDING)
            : mPreferences.getSharedInAppKeyboardBottomPadding();
        return TermuxAppSharedPreferences.clampInAppKeyboardBottomPadding(value);
    }

    public void setKeyboardChinDp(@NonNull PlaceOrientation orientation, int dp) {
        writeInt(sizeKey(orientation, LayoutsJson.KEYBOARD_CHIN),
            TermuxAppSharedPreferences.clampInAppKeyboardBottomPadding(dp));
    }

    @NonNull
    private static String sizeKey(@NonNull PlaceOrientation orientation, @NonNull String key) {
        return layoutKey(LayoutVariant.NORMAL, orientation, key);
    }

    // ---------------------------------------------------------------- where things were left

    /**
     * Where a floating keyboard was left, as a fraction of the room it can be moved in: {@code 0}
     * against the left or top edge, {@code 1} against the right or bottom one. A fraction rather
     * than pixels, so the same memory survives a rotation, a font-scale change and a keyboard the
     * user has since made taller; {@link #FLOAT_POSITION_UNSET} until it is dragged for the first
     * time, which is the caller's cue to place it wherever it starts.
     */
    public float floatingKeyboardX(@NonNull PlaceOrientation orientation) {
        return readFraction(orientation, KEY_KEYBOARD_FLOAT_X);
    }

    public float floatingKeyboardY(@NonNull PlaceOrientation orientation) {
        return readFraction(orientation, KEY_KEYBOARD_FLOAT_Y);
    }

    /** Remembers a dragged position; either fraction outside 0..1 forgets it instead. */
    public void setFloatingKeyboardPosition(@NonNull PlaceOrientation orientation,
                                            float x, float y) {
        writeFraction(orientation, KEY_KEYBOARD_FLOAT_X, x);
        writeFraction(orientation, KEY_KEYBOARD_FLOAT_Y, y);
    }

    /**
     * Where the dictation pill and its panel were dragged to by their handle, as {@link
     * #floatingKeyboardX} keeps it; unset until the first drag, and again after a double tap on the
     * handle puts the pill back in its top right corner.
     */
    public float voicePillX(@NonNull PlaceOrientation orientation) {
        return readFraction(orientation, KEY_VOICE_PILL_X);
    }

    public float voicePillY(@NonNull PlaceOrientation orientation) {
        return readFraction(orientation, KEY_VOICE_PILL_Y);
    }

    /** Remembers a dragged place; either fraction outside 0..1 forgets it instead. */
    public void setVoicePillPosition(@NonNull PlaceOrientation orientation, float x, float y) {
        writeFraction(orientation, KEY_VOICE_PILL_X, x);
        writeFraction(orientation, KEY_VOICE_PILL_Y, y);
    }

    private static boolean isFraction(float value) {
        return value >= 0f && value <= 1f;
    }

    private float readFraction(@NonNull PlaceOrientation orientation, @NonNull String name) {
        String key = layoutKey(LayoutVariant.NORMAL, orientation, name);
        if (mStore == null || !mStore.contains(key)) return FLOAT_POSITION_UNSET;
        float value = mStore.getFloat(key, FLOAT_POSITION_UNSET);
        return isFraction(value) ? value : FLOAT_POSITION_UNSET;
    }

    private void writeFraction(@NonNull PlaceOrientation orientation, @NonNull String name,
                               float value) {
        String key = layoutKey(LayoutVariant.NORMAL, orientation, name);
        if (isFraction(value)) writeFloat(key, value);
        else remove(key);
    }

    // ---------------------------------------------------------------- reading and writing

    @Nullable
    private String readString(@NonNull String key) {
        return mStore == null ? null : mStore.getString(key, null);
    }

    private int readInt(@NonNull String key, int fallback) {
        return mStore != null && mStore.contains(key) ? mStore.getInt(key, fallback) : fallback;
    }

    private void writeString(@NonNull String key, @NonNull String value) {
        if (mStore == null) return;
        mStore.edit().putString(key, value).apply();
        mRevision.incrementAndGet();
    }

    private void writeBoolean(@NonNull String key, boolean value) {
        if (mStore == null) return;
        mStore.edit().putBoolean(key, value).apply();
        mRevision.incrementAndGet();
    }

    private void writeInt(@NonNull String key, int value) {
        if (mStore == null) return;
        mStore.edit().putInt(key, value).apply();
        mRevision.incrementAndGet();
    }

    private void writeFloat(@NonNull String key, float value) {
        if (mStore == null) return;
        mStore.edit().putFloat(key, value).apply();
        mRevision.incrementAndGet();
    }

    private void remove(@NonNull String key) {
        if (mStore == null || !mStore.contains(key)) return;
        mStore.edit().remove(key).apply();
        mRevision.incrementAndGet();
    }
}
