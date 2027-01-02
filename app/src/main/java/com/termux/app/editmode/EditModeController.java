package com.termux.app.editmode;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.color.MaterialColors;
import com.termux.R;
import com.termux.app.journal.EditJournal;
import com.termux.app.things.BarPath;
import com.termux.app.things.Selection;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingCard;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingList;
import com.termux.app.things.ThingProvider;
import com.termux.app.things.ThingRegistry;
import com.termux.app.things.ThingTouchView;
import com.termux.app.things.TouchDispatch;
import com.termux.app.launcher.data.IconPackChoices;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.tiling.desktop.RimColour;
import com.termux.app.look.TrmxLooks;
import com.termux.app.look.TrmxProperty;
import com.termux.app.place.PlaceLayout;
import com.termux.app.look.TrmxSurface;
import com.termux.app.terminal.TerminalSampleTile;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.ArrayList;
import java.util.List;

/**
 * Edit mode on the live desktop (ADR 0040): a faint outline on every surface that has a card, a
 * tap raising that surface's card low on the screen, and the strip at the very bottom with the
 * change count, Undo, Revert and Done. Every change applies to the look store at once and stays;
 * the {@link EditSession} keeps the visit's history. Back closes the card, then leaves; with
 * changes made in the visit it first asks whether to keep or discard them ({@link #askBeforeLeaving}).
 *
 * <p>Its views are made on {@link #open} and let go on {@link #leave}: nothing is held at rest.
 * They join the editor layer through the host, and the overlay itself takes no touch, so the desktop
 * under it still moves. The keyboard has a card, and the strip's Global chip opens the Global card
 * (the prototype's and the earlier build's All glass): the Look filmstrip, Custom's Opacity and Blur,
 * Tint colour,
 * Corners, Depth and Shine, the icon pack, text size and a link to Settings.
 */
public final class EditModeController {

    /** The cards edit mode can raise. */
    public enum Card { KEYBOARD, GLOBAL, WALLPAPER, HOME, BAR, WINDOWS }

    /** What edit mode needs from the screen it edits. */
    public interface Host {
        @NonNull
        Context context();

        /** The editor layer's host ({@code WindowLayers}), or null when the pane has none. */
        @Nullable
        ViewGroup editorLayer();

        @NonNull
        TrmxLookStore looks();

        /** The in-app keyboard's view, or null when there is none. */
        @Nullable
        View keyboardView();

        /** Whether it is up or on its way there; one sliding down is not. */
        boolean isKeyboardShown();

        /**
         * Brings the in-app keyboard up for its card, as the card's own (the keyboard owner's
         * {@code EDITOR}); false when it cannot come up.
         */
        boolean showKeyboard();

        /**
         * The keyboard card closed: a keyboard it brought up goes back down, unless you claimed it
         * meanwhile; one you had up stays. The keyboard owner decides.
         */
        void hideKeyboard();

        /** The launcher's text size and icon pack, or null when they cannot be changed here. */
        @Nullable
        EditSession.Launcher launcher();

        /**
         * The icon packs on offer, the system's icons first (value ""). Slow (a package query):
         * edit mode calls it off the main thread, once per Global card.
         */
        @NonNull
        List<IconPackChoices.Entry> iconPacks();

        /** Parses {@code pack} ahead of its use. Slow: edit mode calls it off the main thread. */
        void warmIconPack(@NonNull String pack);

        /** The wallpaper's dim and drift, the theme and the colours, or null when they cannot change here. */
        @Nullable
        EditSession.Wallpaper wallpaper();

        /** Home's grid, page dots and A–Z edge, or null when they cannot change here. */
        @Nullable
        EditSession.Home home();

        /**
         * What the launcher measures behind the keyboard now (the ink and the faces it stands on),
         * or null when nothing is measured. Cheap: arithmetic on the sample it already holds.
         */
        @Nullable
        LegibilityMeter.Reading legibility();

        /** Edit mode closed: anything its live writes left owed (an icon pack's restyle) runs now. */
        void onLeft();
    }

    /**
     * What edit mode needs besides {@link Host} for the control bar's card (shown as the Dock card;
     * a sub-interface: Host stands at its method cap). A host that is not a BarHost has no Dock
     * card.
     */
    public interface BarHost extends Host {
        /** The control bar's margin, reading slot, rail side and tools, or null with no bar. */
        @Nullable
        EditSession.Bar bar();

        /** The bar's view, or null when there is none. */
        @Nullable
        View barView();

        /**
         * Brings the bar up while its card is open when it is out of sight (full screen, #426);
         * false when it is already showing.
         */
        boolean raiseBar();

        /** Puts a bar {@link #raiseBar} brought up back out of sight. */
        void lowerBar();

        /** Calls {@code moved} after each write of the bar's translation; null stops. */
        default void onBarDrawnMoved(@Nullable Runnable moved) {
        }

        /** The status bar on top, while status stands there, or null: a tap on it opens the Status bar card. */
        @Nullable
        default View statusStrip() {
            return null;
        }

        /**
         * The status row's pieces while status stands in the Dock, as a screen box {left, top, right,
         * bottom} into {@code out}; false when it stands on top, is hidden or draws nothing.
         */
        default boolean statusInDock(@NonNull int[] out) {
            return false;
        }
    }

    /**
     * What edit mode needs for Copy as config on a card's row (#454; a sub-interface: Host stands at
     * its method cap). A host that is not a ConfigHost offers no Copy as config.
     */
    public interface ConfigHost extends Host {
        /** Puts setting {@code id}'s terl.conf line ({@code id = value}) on the clipboard. */
        void copyAsConfig(@NonNull String id);
    }

    /**
     * What edit mode needs besides {@link BarHost} for the Workspace card, one card for every
     * pane kind (#451, shown as the Windows card until #482; a sub-interface: Host
     * stands at its method cap). A host that is not a PanesHost has no Workspace card.
     */
    public interface PanesHost extends BarHost {
        /** The pane gap, rim colour, unfocused dim and the terminals' text look, or null when they cannot change here. */
        @Nullable
        EditSession.Keyed panes();

        /** The font families already installed, as {id, name} pairs; none when there are none. */
        @NonNull
        List<String[]> installedFonts();

        /** Opens the Fonts page of Settings, where a family is installed and picked. */
        void openFonts();

        /** The Font size row's range in dp, {min, max}, where the screen gives none. */
        int FONT_SIZE_MIN_DP = 4;
        int FONT_SIZE_MAX_DP = 32;

        /** The terminal font size's range in dp, as {min, max}. */
        @NonNull
        default int[] fontSizeRangeDp() {
            return new int[] {FONT_SIZE_MIN_DP, FONT_SIZE_MAX_DP};
        }

        /** Whether the user has colours of their own (a colors.properties the app did not write) to go back to. */
        default boolean hasOwnColours() {
            return false;
        }

        /**
         * Whether the window in front stands bare (one pane, no frame): the Workspace card's rows
         * for frames (rim, tint, dim, corners, padding) then show only on split windows.
         */
        default boolean bareWindowInFront() {
            return false;
        }
    }

    /**
     * What edit mode needs besides {@link Host} for the Keyboard card's links (a sub-interface: Host
     * stands at its method cap). Its sizes and extra-keys row are {@link PanesHost#panes}'s.
     */
    public interface KeyboardHost extends Host {
        /** Opens Settings' keyboard style page: theme, per-key colours and typeface. */
        void openKeyboardStyle();
    }

    /**
     * What edit mode needs besides {@link Host} for its live labels (round 5; a sub-interface: Host
     * stands at its method cap). A host that is not an OutlineHost gets the frame, the bar's and
     * the keyboard's outlines and no others.
     */
    public interface OutlineHost extends Host {
        /** The place in front's panes as they stand on screen (screen px); none on Home. */
        @NonNull
        List<EditOutlines.Pane> panesOnScreen();

        /** Home's page as it stands on screen (screen px) while Home is in front, else null. */
        @Nullable
        EditOutlines.Box homeOnScreen();

        /**
         * Calls {@code atRest} once each time the panes come to rest after moving without a
         * layout (a Workspace's columns scrolled, a move between places); null stops.
         */
        void onPanesAtRest(@Nullable Runnable atRest);
    }

    /**
     * What edit mode needs besides {@link Host} for the Global card's Look tiles and its link
     * to Settings (a sub-interface: Host stands at its method cap). A host that is not a LooksHost
     * draws the tiles over a plain fill and offers no link.
     */
    public interface LooksHost extends Host {
        /**
         * The least blurred wallpaper frame the blur cache already holds, which the Look tiles
         * blur again at each Look's radius; null when it holds none. Never captures or blurs.
         */
        @Nullable
        android.graphics.Bitmap wallpaperFrame();

        /** Opens Settings. */
        void openSettings();

        /**
         * Whether the Global card offers Depth and Shine (#500): Settings › Workspace › Glass
         * refraction is on, on a phone that can refract ({@code FancierGlassPolicy.depthAndShineOffered}).
         */
        default boolean refractionTunable() {
            return true;
        }
    }

    /**
     * What edit mode needs besides {@link Host} to move between Home and a Workspace for a chip
     * (#503; a sub-interface: Host stands at its method cap). Places are {@link EditPlaces} numbers.
     * A host that is not a PlaceHost keeps every card on the place in front.
     */
    public interface PlaceHost extends Host {
        /** The place in front: {@link EditPlaces#HOME} or a Workspace's number. */
        int frontPlace();

        /** The Workspace last in front, {@link EditPlaces#HOME} for none. */
        int lastWorkspace();

        /** How many Workspaces there are, the waiting one included. */
        int workspaceCount();

        /** Whether Workspace {@code number} holds a pane; with {@code terminal}, a terminal pane. */
        boolean workspaceHolds(int number, boolean terminal);

        /** Brings {@code place} to the front; false when it is not there. */
        boolean goToPlace(int place);

        /** How many Workspaces a step goes round, numbered from 1: the empty one waiting at the end is not among them. */
        default int workspacesToShow() {
            return Math.max(0, workspaceCount() - 1);
        }

        /** Whether the Assistant has its page, so {@link EditPlaces#ASSISTANT} is a place to go to. */
        default boolean hasAssistant() {
            return false;
        }

        /** {@link #frontPlace}, the Assistant's page told from Home. */
        default int frontPage() {
            return frontPlace();
        }

        /** How many pages Home has. */
        default int homePageCount() {
            return 1;
        }

        /** The Home page in front, or last in front, from 0. */
        default int homePage() {
            return 0;
        }

        /** Shows Home page {@code page}, Home in front; false when it is not there. */
        default boolean goToHomePage(int page) {
            return false;
        }
    }

    /**
     * A host whose Wallpaper card holds the wallpaper picker: Back reaches the picker (its page's
     * own back, a framing in progress) before the card, and leaving puts it down first.
     */
    public interface PickerHost extends Host {
        /** Back on the picker: true when it was up and spent it. */
        boolean pickerBack();

        /** Puts the picker down at once, if it is up. */
        void closePicker();
    }

    /**
     * What edit mode needs to draw the desktop as its miniature and to preview the command palette
     * in it (a sub-interface: Host stands at its method cap). A host that is not a MiniatureHost
     * keeps the shell at full size behind the same screen, with the mapper at the identity.
     */
    public interface MiniatureHost extends Host {
        /** The container every surface of the desktop stands in, drawn scaled as the miniature; null for none. */
        @Nullable
        com.termux.app.place.BottomInsetFrameLayout shell();

        /** Whether the command palette is up. */
        boolean paletteShown();

        /** Brings the command palette up or puts it down, for the miniature's preview. */
        void showPalette(boolean show);

        /**
         * The in-app keyboard up or down for the miniature's preview, whoever raised it: the preview
         * button puts down even a keyboard the user had up on entry, and leaving brings it back.
         */
        default void previewKeyboard(boolean shown) {
            if (shown) showKeyboard();
            else hideKeyboard();
        }

        /**
         * The desktop is drawn as the miniature ({@code held}) or at full size again: surfaces that
         * cannot follow the miniature's transform (a Linux window on its own surface) stay in their
         * views meanwhile. Called once each way, on every road out.
         */
        default void holdDesktop(boolean held) { }
    }

    /** The bar's and the keyboard's outline corners, dp, clamped to half their height. */
    private static final float BAR_OUTLINE_RADIUS_DP = 22f;
    private static final float KEYBOARD_OUTLINE_RADIUS_DP = 16f;

    private static final int OUTLINE_STROKE_DP = 2;
    private static final int CARD_RADIUS_DP = 24;
    private static final int GAP_DP = 12;
    /** The space above a card's first control: its filmstrip, tabs, effects header and row labels. */
    private static final int CARD_FIRST_CONTROL_GAP_DP = com.termux.app.surfaces.EditSurfaceLook.ROW_GAP_DP;
    static final int TOUCH_DP = 40;
    /** Air over a label that heads a row or a run of rows (Picture, a section's heading). */
    private static final int LABEL_TOP_DP = 8;
    private static final float DISABLED_ALPHA = 0.38f;
    /** A Look tile's height and the room between two tiles, dp. */
    static final int TILE_HEIGHT_DP = 48;
    static final int TILE_GAP_DP = 4;
    /** A row label's least width on the prototype's inline rows, dp. */
    private static final int INLINE_LABEL_DP = 92;
    /** A Tint colour dot's size, dp. */
    private static final int DOT_DP = 28;
    /** The Global card's tallest, as a share of the screen: past it the card scrolls. */
    private static final float GLOBAL_CARD_MAX_SHARE = 0.55f;
    private static final int CORNERS_MAX_DP = com.termux.app.look.StoredTrmxLookStore.MAX_CORNER_DP;
    /** The end column a row's switch or glyph stands in, so they line up down a card. */
    private static final int END_COLUMN_DP = EditRows.END_COLUMN_DP;
    /** The Keyboard card's Height range, in percent of the standard height. */
    private static final int KEYBOARD_HEIGHT_MIN = Math.round(com.termux.shared.termux.settings
        .preferences.TermuxPreferenceConstants.TERMUX_APP.MIN_IN_APP_KEYBOARD_HEIGHT_SCALE * 100f);
    private static final int KEYBOARD_HEIGHT_MAX = Math.round(com.termux.shared.termux.settings
        .preferences.TermuxPreferenceConstants.TERMUX_APP.MAX_IN_APP_KEYBOARD_HEIGHT_SCALE * 100f);

    /** Reads what a slider row shows. */
    private interface Reader {
        int read();
    }

    /** A row whose value may be its own or Global's: what its marker reads and does. */
    private interface Follow {
        /** Whether the row holds its own value (a filled marker that a tap clears). */
        boolean holdsOwn();

        /** Clears the own value, as one step: the row follows Global again. */
        void followGlobal();
    }

    /** One slider row of a card. */
    private static final class RowViews {
        final EditSession.Setting setting;
        /** The surface and property of an own value; else null. */
        @Nullable final TrmxSurface surface;
        @Nullable final TrmxProperty property;
        /** What the Follow Global marker reads and does; null for a row without one. */
        @Nullable final Follow follow;
        final int min;
        final int step;
        final int valueText;
        final Reader reader;
        final SeekBar slider;
        final TextView value;
        @Nullable final View marker;
        @Nullable final View markerTarget;
        /** A Blur row: its track runs over Blur's stops, ticked, and its value reads "n of 8". */
        final boolean stops;
        boolean dragging;
        /** What a drag held back by {@link SliderSettle} waits to write; the row shows it meanwhile. */
        @Nullable Integer dragValue;
        /** What the marker last showed: null before the first refresh. */
        @Nullable Boolean shownOwn;

        RowViews(EditSession.Setting setting, @Nullable TrmxSurface surface,
                 @Nullable TrmxProperty property, @Nullable Follow follow, int min, int step,
                 int valueText, Reader reader, SeekBar slider, TextView value, @Nullable View marker,
                 @Nullable View markerTarget) {
            this.setting = setting;
            this.surface = surface;
            this.property = property;
            this.follow = follow;
            this.min = min;
            this.step = step;
            this.valueText = valueText;
            this.reader = reader;
            this.slider = slider;
            this.value = value;
            this.marker = marker;
            this.markerTarget = markerTarget;
            this.stops = setting.movesInBlurStops();
        }
    }

    /** A choice chip of the Global card: a Tint colour or an icon pack. */
    private static final class Chip {
        final String value;
        final TextView view;

        Chip(String value, TextView view) {
            this.value = value;
            this.view = view;
        }
    }

    /** A tile of one of the Workspace card's two strips: the value it writes, its cell, sample and name. */
    private static final class SampleChoice {
        final String value;
        final View cell;
        final TerminalSampleTile tile;

        SampleChoice(String value, View cell, TerminalSampleTile tile) {
            this.value = value;
            this.cell = cell;
            this.tile = tile;
        }
    }

    /** One of a CRT's control styles on the Workspace card. */
    private static final class StyleChoice {
        final com.termux.app.chrome.RetroCase.Finish finish;
        final View cell;
        final ControlStyleTile tile;

        StyleChoice(com.termux.app.chrome.RetroCase.Finish finish, View cell, ControlStyleTile tile) {
            this.finish = finish;
            this.cell = cell;
            this.tile = tile;
        }
    }

    /** A switch over a {@link EditSession.Keyed} setting: a number 1 or 0, or a choice "on…" or "off". */
    private static final class KeyedSwitch {
        final String key;
        final boolean choice;
        final com.google.android.material.materialswitch.MaterialSwitch view;

        KeyedSwitch(String key, boolean choice, com.google.android.material.materialswitch.MaterialSwitch view) {
            this.key = key;
            this.choice = choice;
            this.view = view;
        }

        boolean on(@Nullable Object value) {
            if (choice) return value instanceof String && ((String) value).startsWith("on");
            return value instanceof Integer && (Integer) value != 0;
        }
    }

    @NonNull private final Host mHost;

    @Nullable private EditSession mSession;
    @Nullable private FrameLayout mOverlay;
    /** The desktop as a small live picture (made on open, put back to full size on leave). */
    @Nullable private Miniature mMiniature;
    /** The identity while no miniature is shown: hit tests and boxes read through it either way. */
    @NonNull private final MiniatureMapper mIdentity = new MiniatureMapper();
    /** The ground round the miniature, the strip of things, the preview column and the sheet's handle. */
    @Nullable private MiniatureStage mStage;
    @Nullable private EditThingStrip mThingStrip;
    @Nullable private LinearLayout mPreviewColumn;
    @Nullable private EditGlyphButton mShowHome;
    @Nullable private EditGlyphButton mShowWorkspace;
    @Nullable private EditGlyphButton mShowKeyboard;
    @Nullable private EditGlyphButton mShowPalette;
    @Nullable private View mHandle;
    /** How far the sheet stands raised (the miniature smaller); its height is carried over a rebuild. */
    @NonNull private final SheetRise mRise;
    /** The way between the sheet's two heights as last placed, px; 0 where it has one. */
    private int mSheetTravel;
    /** The card's part of it: less, or none, for a card held up over the system keyboard. */
    private int mCardTravel;
    /** The low pose while the sheet is between its heights, {@link #mPose} being the raised one; else null. */
    @Nullable private MiniatureGeometry.Pose mLowPose;
    /** The next placement glides the miniature (Edit Dock's board came or went). */
    private boolean mGlideNext;
    /** The screen as last placed; null before the first layout. */
    @Nullable private MiniatureGeometry.Pose mPose;
    /** The keyboard as edit mode raised or lowered it where the user is. */
    @NonNull private final MiniatureKeyboard mKeyboard;
    @NonNull private final int[] mShellAt = new int[2];
    @NonNull private final int[] mOverlayAt = new int[2];
    /** The live labels over the scene ({@link EditOutlines}). */
    @Nullable private EditOutlinesView mOutlines;
    /** Their words, read once per open; and the scratch every sync reuses (review P3-2). */
    @Nullable private EditOutlines.Labels mOutlineLabels;
    @NonNull private final int[] mOutlineOrigin = new int[2];
    @NonNull private final int[] mOutlineAt = new int[2];
    @NonNull private final List<EditOutlines.Pane> mOutlinePanes = new ArrayList<>();
    @Nullable private View mCard;
    @Nullable private View mGlobalCard;
    @Nullable private View mWallpaperCard;
    @Nullable private View mHomeCard;
    @Nullable private View mBarCard;
    @Nullable private View mPanesCard;
    @NonNull private final List<Chip> mTitleBarChips = new ArrayList<>();
    /** The Display tab's choices: touch mode and the keyboard over the Display. */
    @NonNull private final List<Chip> mDisplayChips = new ArrayList<>();
    @NonNull private final List<Chip> mWorkspacesPlaceChips = new ArrayList<>();
    @NonNull private final List<Chip> mKeyboardFormChips = new ArrayList<>();
    /** The Keyboard card's rows a form adds: Width and Floating height, Split gap. */
    @Nullable private LinearLayout mKeyboardFloatingRows;
    /** The Keyboard card's Opacity and Blur: its own, or the Control bar's while Docked. */
    @Nullable private LinearLayout mKeyboardOwnLookRows;
    @Nullable private LinearLayout mKeyboardBarLookRows;
    @NonNull private final List<Chip> mContrastChips = new ArrayList<>();
    /** Global's Form chips: Docked or Floating, both bars' shape. */
    @NonNull private final List<Chip> mFormChips = new ArrayList<>();
    /** The Workspace card's two strips: the cursor's trails (Terminal tab) and the screen effects (Look tab), each as it looks. */
    @NonNull private final List<SampleChoice> mTrailTiles = new ArrayList<>();
    @NonNull private final List<SampleChoice> mAnimationTiles = new ArrayList<>();
    @NonNull private final List<SampleChoice> mEffectTiles = new ArrayList<>();
    /** The CRT's own rows, there while the effect is one: its colour and what the controls are made of. */
    @NonNull private final List<Chip> mCrtColourChips = new ArrayList<>();
    @NonNull private final List<StyleChoice> mControlTiles = new ArrayList<>();
    @Nullable private View mCrtColourRow;
    @Nullable private View mControlStyleRow;
    /** The CRT last worn, which its tile puts on again after another effect was tried. */
    @NonNull private String mLastCrt = FIRST_CRT;
    /** The CRT its tile puts on when none was worn before: amber. */
    private static final String FIRST_CRT = "crt_amber";
    /** The tile that stands for every CRT. */
    private static final String ANY_CRT = "crt";
    /** The effect tiles' programs, while the card stands. */
    @Nullable private TerminalSampleTile.Painter mSamplePainter;
    /** The effect's sliders: Strength while there is an effect, Curve while it is a CRT. */
    @Nullable private View mStrengthRow;
    @Nullable private View mCurveRow;
    @Nullable private View mAssistantEffectRow;
    @NonNull private final List<Chip> mSchemeChips = new ArrayList<>();
    @NonNull private final List<Chip> mCursorChips = new ArrayList<>();
    @NonNull private final List<Chip> mTearChips = new ArrayList<>();
    /** The Workspace and Keyboard cards' switches over {@link EditSession.Keyed} settings. */
    @NonNull private final List<KeyedSwitch> mKeyedSwitches = new ArrayList<>();
    /** The Look tab's Effects, and its header; folded away on every visit until asked for. */
    @Nullable private View mEffectsBox;
    @Nullable private TextView mEffectsHeader;
    private boolean mEffectsShown;
    /** The Dock card's Status choices (#492). */
    @NonNull private final List<Chip> mRailChips = new ArrayList<>();
    /** Whether Home was on when the Home card was built: the card is built again when that changes. */
    private boolean mHomeCardOn;
    @NonNull private final List<Chip> mAzChips = new ArrayList<>();
    @NonNull private final List<Chip> mThemeChips = new ArrayList<>();
    @Nullable private com.google.android.material.materialswitch.MaterialSwitch mDriftSwitch;
    /** The Reading tab's Thicker glass behind text, while the Global card is built. */
    @Nullable private com.google.android.material.materialswitch.MaterialSwitch mReadableGlassSwitch;
    /** Reading's line that Android's High contrast text is on (#518); shown only while it is. */
    @Nullable private TextView mAndroidContrastNote;
    @Nullable private com.google.android.material.materialswitch.MaterialSwitch mColoursSwitch;
    /** A refresh is setting a switch: its listener must not write. */
    private boolean mSettingSwitch;
    /** The Global card's Look tiles, in filmstrip order. */
    @NonNull private final List<LookTile> mLookTiles = new ArrayList<>();
    /** Each Look's own picture of the wallpaper, made from {@link #mTileSource}; let go on leave. */
    @NonNull private final java.util.Map<String, android.graphics.Bitmap> mTileFrames = new java.util.HashMap<>();
    @Nullable private android.graphics.Bitmap mTileSource;
    @Nullable private View mAsk;
    @Nullable private TextView mAskText;
    /** The Global card's Refraction section (Depth and Shine), there only while refraction is on (#500). */
    @Nullable private View mRefractionRows;
    @NonNull private final List<Chip> mTintChips = new ArrayList<>();
    @NonNull private final List<Chip> mIconPackChips = new ArrayList<>();
    @Nullable private LinearLayout mIconPackRow;
    /** The Home card's Columns and Rows steppers (null until the card is built). */
    @Nullable private Stepper mColumnStepper;
    /** The Dock card's Apps per page (#501). */
    @Nullable private Stepper mAppsStepper;
    /** The Pinned apps item's Icon size and Spacing. */
    @Nullable private RowViews mDockIconSize;
    @Nullable private Stepper mDockGapStepper;
    @Nullable private Stepper mRowStepper;
    @NonNull private final List<Chip> mHomeKeyedChips = new ArrayList<>();
    @Nullable private com.google.android.material.materialswitch.MaterialSwitch mLabelsSwitch;
    @Nullable private com.google.android.material.materialswitch.MaterialSwitch mMonochromeSwitch;
    /** The Look tapped on the filmstrip that waits for the ask's answer; null while none waits. */
    @Nullable private String mAskedLook;
    /** The icon packs' listing and parsing, off the main thread; made on open, shut on leave. */
    @Nullable private java.util.concurrent.ExecutorService mBackground;
    private final android.os.Handler mMain = new android.os.Handler(android.os.Looper.getMainLooper());
    /** Bumped by every icon pack tap and listing: a late answer for an older one is dropped. */
    private int mIconPackGeneration;
    private boolean mIconPacksAsked;
    /** The one bar: Add, the selection's path, Undo, Revert, Done. */
    @Nullable private WidgetEditBar mStrip;
    /** The legibility meter (#448): above the open card while an Opacity or Blur drag is live. */
    @Nullable private LinearLayout mMeter;
    @Nullable private TextView mMeterText;
    @Nullable private TextView mMeterDim;
    /** The Opacity and Blur drags live now; the meter shows while there is one. */
    private int mMeterDrags;
    private boolean mMeterPending;
    /** An amber meter stays up after the finger lifts, until the next change, Dim or the card closing. */
    private boolean mMeterHeld;
    /** A refresh that is part of lifting or of Dim wallpaper: it does not clear a held meter. */
    private boolean mKeepMeter;
    /** The dim the meter's Dim wallpaper writes, or -1 for none. */
    private int mMeterDimTo = -1;
    /** The meter measures at most this often while a value moves (arithmetic on a held sample). */
    private static final long METER_INTERVAL_MS = 250;
    @NonNull private final List<RowViews> mRows = new ArrayList<>();
    @Nullable private Card mOpenCard;
    /** The bar was out of sight and its card brought it up: closing the card puts it back. */
    private boolean mRaisedBar;
    /** The place edit mode was opened on ({@link EditPlaces}); STAY without a {@link PlaceHost}. */
    private int mStartPlace = EditPlaces.STAY;
    /** The place a chip last moved edit mode to, or STAY when none did: leaving goes back from it. */
    private int mMovedTo = EditPlaces.STAY;
    private final java.util.function.IntPredicate mHoldsPane = number -> workspaceHolds(number, false);
    private final java.util.function.IntPredicate mHoldsTerminal = number -> workspaceHolds(number, true);

    /**
     * A drag's costly effect ({@link EditSession.Setting#settlesOnPause}) applies on every tick on a
     * phone that keeps up, and waits for a pause on one that does not ({@link SliderPacing}, one
     * verdict per setting and place): the write, and with it the glass, layout and terminal room it
     * asks for, then runs once the finger has been still {@link SliderSettlePolicy#DELAY_MS}. Either
     * way the last value lands at once on lift, a step, a card left, Undo, Revert, Done and a rebuild.
     */
    private final SliderSettle mSettle = new SliderSettle(SliderSettle.mainTimer(mMain),
        (owner, value) -> settled((RowViews) owner, value),
        SliderPacing.forContext(this::hostContext, owner -> paceKey(((RowViews) owner).setting)));

    private final TrmxLookStore.Listener mLookListener = () -> {
        // The glass took the Look's Opacity and Blur when it was asked: ask again.
        if (this.mLook != null) this.mLook.redress();
        if (this.mStrip != null) this.mStrip.redressLook();
        refresh();
    };
    /**
     * Keeps the outline on the keyboard and the card above it after any layout of the pane (the
     * keyboard coming up or going down). Only compares positions; it moves a view only when the
     * keyboard moved.
     */
    private final ViewTreeObserver.OnGlobalLayoutListener mPlaceListener = this::place;

    public EditModeController(@NonNull Host host) {
        mHost = host;
        mKeyboard = new MiniatureKeyboard(host);
        mRise = new SheetRise(host.context(), mRiseListener);
        mThings.register(mBuiltIn);
    }

    public boolean isOpen() {
        return mOverlay != null;
    }

    /** How many Undo steps the visit holds; tests count a drag's steps with it. */
    @androidx.annotation.VisibleForTesting
    int journalSize() {
        return mJournal == null ? 0 : mJournal.size();
    }

    /** Edit mode's own card open now, or null (at rest, or a thing's card or the list is up). */
    @Nullable
    public Card openCard() {
        return mOpenCard;
    }

    /**
     * The visit as text, for the window about to be rebuilt (a theme change recreates it): the
     * selected thing and the session's history. Null when edit mode is not open.
     */
    @Nullable
    public String carry() {
        // The activity is going (a recreate): the Copy as config menu's pane goes with it.
        dismissCopyMenu();
        EditSession session = mSession;
        if (!isOpen() || session == null) return null;
        mSettle.flush();
        String saved = session.save();
        if (saved == null) return null;
        // Providers whose steps live in memory keep them for the rebuilt window's (the journal's
        // order in the saved text names them).
        for (ThingProvider provider : mThings.providers()) provider.park();
        String selected = mSelection.primary();
        return EditModeCarry.encode(new EditModeCarry.Header(
            selected == null ? EditModeDoor.AT_REST : selected,
            // The board's sheet is no card of its own: the Dock card's Layout tab is what stands.
            mArranging ? DOCK_LAYOUT_TAB : mOpenCard == null ? 0 : mCardTab[mOpenCard.ordinal()],
            mStartPlace, mMovedTo, mRise.raised(),
            mArranging, mBoardIsTheDoor))
            + "\n" + saved;
    }

    /** Opens edit mode again as {@link #carry()} left it; at rest and with no history if it cannot be read. */
    public void reopen(@NonNull String carried) {
        int cut = carried.indexOf('\n');
        EditModeCarry.Header header = EditModeCarry.decode(cut < 0 ? "" : carried.substring(0, cut));
        String thing = cut < 0 ? null : EditModeDoor.thingOf(header.card);
        EditSession restored = null;
        if (cut >= 0) {
            restored = EditSession.restore(carried.substring(cut + 1), mHost.looks(), mHost.launcher(),
                mHost.wallpaper(), mHost.home(), barSettings(), paneSettings());
        }
        if (isOpen() || !build(restored)) return;
        // The place the visit began on and the one it moved to, kept so Done still goes back to the start.
        mStartPlace = header.startPlace;
        mMovedTo = header.movedTo;
        // The sheet's height as it stood: the rebuilt screen opens at it, without a glide.
        mRise.set(header.raised);
        // The tab first, so a card built at selection (the Dock's section) stands on it; then the
        // cards already built switch to it.
        Card tabCard = EditModeDoor.cardOfThing(thing);
        if (tabCard != null) mCardTab[tabCard.ordinal()] = header.tab;
        // Arrange carried over: the board stands again, its selection (or its shelf) with it.
        if (header.arranging) {
            mCardTab[Card.BAR.ordinal()] = DOCK_LAYOUT_TAB;
            beginArrange();
            mBoardIsTheDoor = mArranging && header.boardIsTheDoor;
        }
        if (thing != null) selectThing(thing, false, false);
        if (mSelection.isEmpty()) selectThing(placeThing(), false, false);
        // The board stood: the Dock card keeps the Layout tab, whatever an older carry wrote.
        if (tabCard != null && !(mArranging && tabCard == Card.BAR)) restoreTab(tabCard, header.tab);
        refresh();
        place();
    }

    /**
     * Leaves for a window rebuild: the place stays where it is, so the rebuilt window opens on it
     * ({@link #carry()} holds the places for {@link #reopen}).
     */
    public void leaveForRebuild() {
        mStartPlace = EditPlaces.STAY;
        mMovedTo = EditPlaces.STAY;
        leave();
    }

    @Nullable
    private EditSession.Bar barSettings() {
        return mHost instanceof BarHost ? ((BarHost) mHost).bar() : null;
    }

    @Nullable
    private EditSession.Keyed paneSettings() {
        return mHost instanceof PanesHost ? ((PanesHost) mHost).panes() : null;
    }

    /** Opens edit mode on {@code card}'s thing (see {@link #openOn}); null opens with nothing selected. */
    public void open(@Nullable Card card) {
        openOn(card == null ? null : EditModeDoor.thingOf(card));
    }

    /**
     * Opens edit mode where a door's {@code extra} says ({@link EditModeDoor}): on its card and, when it
     * names a control (a Settings search hit), on the tab and at the row that hold it.
     */
    public void openAt(@Nullable String extra) {
        boolean opens = !isOpen();
        open(extra == null ? null : EditModeDoor.cardOf(extra));
        EditModeControls.Control control = EditModeDoor.controlOf(extra);
        if (control != null && isOpen()) showControl(control, opens);
    }

    /**
     * Brings {@code control}'s row into view on its card, which is open: its tab, then the row itself. {@code isTheDoor}:
     * edit mode was opened for it.
     */
    private void showControl(@NonNull EditModeControls.Control control, boolean isTheDoor) {
        if (mOpenCard != control.card) return;
        View row = rowOf(control);
        if (row == null && control.card == Card.BAR) {
            // The app icons' rows are on the Pinned apps' own card, in Edit Dock.
            openDockLayout();
            mBoardIsTheDoor = mArranging && isTheDoor;
            DockBoard board = board();
            String apps = board == null ? null : board.pinnedApps();
            if (apps != null) selectThing(apps, false, false);
            return;
        }
        EditCardTabs tabs = mTabs[control.card.ordinal()];
        // A tab may be named as the control it opens with (Look): it has no row of that name.
        int tab = tabs == null ? -1 : row != null ? tabs.holding(row)
            : tabs.named(mHost.context().getString(control.titleRes));
        if (tab >= 0) restoreTab(control.card, tab);
        if (row != null && mEffectsBox != null && !mEffectsShown && isUnder(row, mEffectsBox)) {
            mEffectsShown = true;
            showEffects();
        }
        refresh();
        place();
        View card = cardView(control.card);
        if (row != null && card instanceof ScrollView) {
            // Once the sheet has the height this tab gives it.
            card.post(() -> card.post(() -> scrollTo((ScrollView) card, row)));
        }
    }

    /** {@code control}'s row on its card, or a view in it: a slider's by its setting, any other by its label. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View rowOf(@NonNull EditModeControls.Control control) {
        View card = cardView(control.card);
        for (RowViews row : mRows) {
            if (row.setting.equals(control.setting) && isUnder(row.slider, card)) return row.slider;
        }
        EditCardTabs tabs = mTabs[control.card.ordinal()];
        return labelled(card, mHost.context().getString(control.titleRes), tabs == null ? null : tabs.row());
    }

    /** The first line of text in {@code view} that reads {@code words}, {@code but} aside. */
    @Nullable
    private static View labelled(@NonNull View view, @NonNull String words, @Nullable View but) {
        if (view == but) return null;
        if (view instanceof TextView && words.contentEquals(((TextView) view).getText())) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = labelled(group.getChildAt(i), words, but);
            if (found != null) return found;
        }
        return null;
    }

    static boolean isUnder(@NonNull View view, @NonNull View above) {
        for (Object at = view; at instanceof View; at = ((View) at).getParent()) if (at == above) return true;
        return false;
    }

    /** Scrolls {@code card} only as far as it takes to show {@code row} with a row's air under it. */
    private void scrollTo(@NonNull ScrollView card, @NonNull View row) {
        if (!row.isShown() || !isUnder(row, card)) return;
        android.graphics.Rect at = new android.graphics.Rect(0, 0, row.getWidth(), row.getHeight());
        card.offsetDescendantRectToMyCoords(row, at);
        int below = at.bottom + dp(TOUCH_DP) - (card.getScrollY() + card.getHeight());
        if (below > 0) card.scrollBy(0, below);
    }

    /** Selects {@code card}'s thing, which raises the card; a surface that is not on screen comes up. */
    public void openCard(@NonNull Card card) {
        selectThing(EditModeDoor.thingOf(card), false, false);
    }

    /**
     * Raises edit mode's own {@code card}; {@code move} first goes to the place it is edited on
     * ({@link EditPlaces}: a door or the list), a tap on the screen never pulls it away.
     */
    private void openCard(@NonNull Card card, boolean move) {
        if (!isOpen() || mCard == null || mGlobalCard == null || mWallpaperCard == null || mHomeCard == null
            || mBarCard == null || mPanesCard == null) return;
        if (mOpenCard == card) {
            // Chosen again after the user moved away: back to its place, the keyboard up again.
            if (move && movePlaceFor(card) && card == Card.KEYBOARD) mKeyboard.raiseForCard();
            return;
        }
        // The card before goes first, then the place moves, so the keyboard comes up on the Workspace it is edited on.
        hideCards();
        if (move) movePlaceFor(card);
        if (card == Card.HOME) rebuildHomeCardIfSwitched();
        mOpenCard = card;
        if (card == Card.KEYBOARD) {
            // The keyboard it raises stays up as a preview does, until a preview button or leaving lowers it.
            mKeyboard.raiseForCard();
        } else if (card == Card.BAR) {
            // A bar that is out of sight comes up while its card is open.
            if (mHost instanceof BarHost) mRaisedBar = ((BarHost) mHost).raiseBar();
            Thing dock = mThings.find(ThingIds.DOCK);
            if (mDockSection != null && dock != null) {
                mDockSectionShown = true;
                mDockSection.shown(dock);
            }
            standLookRowsIfBare();
        } else if (card == Card.HOME) {
            loadIconPacks();
        }
        setVisible(cardView(card), true);
        refresh();
        place();
    }

    /** Moves to the place {@code card} is edited on; false when it stays where it is. */
    private boolean movePlaceFor(@NonNull Card card) {
        if (!(mHost instanceof PlaceHost)) return false;
        PlaceHost host = (PlaceHost) mHost;
        int to = EditPlaces.target(card, host.frontPage(), host.lastWorkspace(), host.workspaceCount(),
            mHoldsPane, mHoldsTerminal);
        if (to == EditPlaces.STAY || !goTo(host, to)) return false;
        mMovedTo = to;
        return true;
    }

    /** Shows {@code place}. The Workspaces share one keyboard; one with its own beside them gets it as it was. */
    private boolean goTo(@NonNull PlaceHost host, int place) {
        if (host.frontPage() <= EditPlaces.HOME || place <= EditPlaces.HOME) {
            putPaletteDown();
            mKeyboard.putBack();
        }
        return host.goToPlace(place);
    }

    private boolean workspaceHolds(int number, boolean terminal) {
        return mHost instanceof PlaceHost && ((PlaceHost) mHost).workspaceHolds(number, terminal);
    }

    /** Leaving: back to the place edit mode was opened on, when a door or the list moved it and it still stands there. */
    private void movePlaceBack() {
        int start = mStartPlace;
        int movedTo = mMovedTo;
        mStartPlace = EditPlaces.STAY;
        mMovedTo = EditPlaces.STAY;
        if (!(mHost instanceof PlaceHost)) return;
        PlaceHost host = (PlaceHost) mHost;
        int to = EditPlaces.back(start, movedTo, host.frontPage(), host.workspaceCount());
        if (to != EditPlaces.STAY) goTo(host, to);
    }

    @NonNull
    private View cardView(@NonNull Card card) {
        View view = card == Card.GLOBAL ? mGlobalCard
            : card == Card.WALLPAPER ? mWallpaperCard : card == Card.HOME ? mHomeCard
            : card == Card.BAR ? mBarCard : card == Card.WINDOWS ? mPanesCard : mCard;
        if (view == null) throw new IllegalStateException("edit mode is not open");
        return view;
    }

    /**
     * Puts the list of everything down; false when it was not up. A card is never closed: while edit
     * mode is open something is always selected and its card stands in the sheet.
     */
    public boolean closeCard() {
        if (!isOpen() || !mListShown) return false;
        dismissList();
        return true;
    }

    /** Puts every card down, edit mode's own and a thing's; the selection stays as it is. */
    private void hideCards() {
        ThingCard thingCard = mThingCardOpen;
        mThingCardOpen = null;
        if (mThingCardView != null) setVisible(mThingCardView, false);
        mThingCardView = null;
        if (thingCard != null) thingCard.hidden();
        if (mShelfCard != null) setVisible(mShelfCard, false);
        if (mOpenCard == null) {
            place();
            return;
        }
        Card closing = mOpenCard;
        mOpenCard = null;
        if (closing == Card.BAR && mDockSectionShown && mDockSection != null) {
            mDockSectionShown = false;
            mDockSection.hidden();
        }
        if (mCard != null) setVisible(mCard, false);
        if (mGlobalCard != null) setVisible(mGlobalCard, false);
        if (mWallpaperCard != null) setVisible(mWallpaperCard, false);
        if (mHomeCard != null) setVisible(mHomeCard, false);
        if (mBarCard != null) setVisible(mBarCard, false);
        if (mPanesCard != null) setVisible(mPanesCard, false);
        for (RowViews row : mRows) endDrag(row);
        hideMeter();
        dismissAsk(false);
        // The keyboard the Keyboard card raised stays up: selecting a thing never changes what the
        // preview buttons show; Back's keyboard step and leaving lower it.
        if (mRaisedBar) {
            mRaisedBar = false;
            if (mHost instanceof BarHost) ((BarHost) mHost).lowerBar();
        }
        refresh();
        place();
    }

    /**
     * Back, one layer at a time: the wallpaper picker, the Add sheet, the list of
     * everything, a question or field inside the card, a mode the selected thing's card opened
     * ({@link ThingProvider#back}), up one card
     * ({@link ThingProvider#backTo}), and at the top a palette or keyboard the preview buttons raised, then edit mode.
     * Back never closes the card: something is always selected. False when edit mode is not open.
     */
    public boolean onBack() {
        if (!isOpen()) return false;
        if (mHost instanceof PickerHost && ((PickerHost) mHost).pickerBack()) return true;
        if (mArranging) {
            // The bar's Back and the system's take one path: a form or sheet of the Dock's goes first.
            DockBoard dockBoard = board();
            if (dockBoard != null && dockBoard.dockBack()) return true;
        }
        if (mAddSheet != null && mAddSheet.back()) return true;
        if (mArranging && !ThingIds.DOCK.equals(mSelection.primary())) {
            // A selected item or row on the board: Back lets go of it, and the table comes back.
            selectThing(ThingIds.DOCK, false, false);
            refresh();
            place();
            return true;
        }
        if (closeCard()) return true;
        if (backInCard()) return true;
        if (mArranging && !mBoardIsTheDoor) {
            setDockTab(0);
            return true;
        }
        ThingProvider selectedProvider = mThings.providerOf(mSelection.primary());
        if (selectedProvider != null && selectedProvider.back()) return true;
        String up = backTarget();
        if (up != null) {
            // A card opened from another card's door: Back goes up to that card.
            selectThing(up, false, true);
            return true;
        }
        // A palette in the miniature is a preview: Back puts it fully down, and its button with it.
        if (putPaletteDown()) {
            place();
            return true;
        }
        if (mKeyboard.back()) {
            place();
            return true;
        }
        if (hasChanges()) askBeforeLeaving();
        else leave();
        return true;
    }

    /** What opened inside the card that is up, and stands over its rows: a Look's question is answered no, a colour's field shut. */
    private boolean backInCard() {
        if (mAsk != null && mAsk.isShown()) {
            dismissAsk(true);
            return true;
        }
        if (mRimFieldRow == null || !mRimFieldRow.isShown()) return false;
        closeRimField();
        return true;
    }

    /** The card one level up from the selected thing's ({@link ThingProvider#backTo}), when it is there. */
    @Nullable
    private String backTarget() {
        String primary = mSelection.primary();
        Thing thing = mThings.find(primary);
        ThingProvider provider = primary == null ? null : mThings.providerOf(primary);
        if (thing == null || provider == null) return null;
        String up = provider.backTo(thing);
        return up != null && mThings.find(up) != null ? up : null;
    }

    /** The visit's session, for a test. */
    @Nullable
    EditSession session() {
        return mSession;
    }

    /** Whether the visit changed anything that leaving would keep: what lights the bar's Done. */
    public boolean hasChanges() {
        EditSession session = mSession;
        EditJournal journal = mJournal;
        return (session != null && session.changeCount() > 0) || (journal != null && journal.changes() > 0);
    }

    /** How Back's question is put: {@code keep}, {@code discard} or {@code stay}, one of them once. */
    public interface LeaveQuestion {
        /** Shows the question; the returned run takes it down unanswered (edit mode closed under it). */
        @NonNull Runnable ask(@NonNull Runnable keep, @NonNull Runnable discard, @NonNull Runnable stay);
    }

    @Nullable private LeaveQuestion mLeaveQuestion;
    /** Takes down the question that is up; null when none is. */
    @Nullable private Runnable mLeaveQuestionUp;

    /** Replaces the dialog Back's question is put in (a test answers it directly). Null puts the dialog back. */
    public void setLeaveQuestion(@Nullable LeaveQuestion question) {
        mLeaveQuestion = question;
    }

    /**
     * Back with changes: Keep leaves as Done does, Discard puts the visit back to how it opened
     * (the bar's Revert) and leaves, and a dismissal stays. A change that cannot be put back
     * keeps edit mode open and says so.
     */
    private void askBeforeLeaving() {
        if (mLeaveQuestionUp != null) return;
        LeaveQuestion question = mLeaveQuestion != null ? mLeaveQuestion : this::askInDialog;
        boolean[] answered = {false};
        Runnable keep = () -> {
            if (answered[0]) return;
            answered[0] = true;
            mLeaveQuestionUp = null;
            leaveDone();
        };
        Runnable discard = () -> {
            if (answered[0]) return;
            answered[0] = true;
            mLeaveQuestionUp = null;
            if (!isOpen()) return;
            EditJournal journal = mJournal;
            if (journal != null && journal.revert() == EditJournal.RevertResult.REFUSED) {
                android.widget.Toast.makeText(mHost.context(), R.string.edit_mode_revert_refused,
                    android.widget.Toast.LENGTH_SHORT).show();
                refresh();
                return;
            }
            leave();
        };
        Runnable stay = () -> {
            if (answered[0]) return;
            answered[0] = true;
            mLeaveQuestionUp = null;
        };
        mLeaveQuestionUp = question.ask(keep, discard, stay);
        // Answered while it was being put: nothing is up.
        if (answered[0]) mLeaveQuestionUp = null;
    }

    @NonNull
    private Runnable askInDialog(@NonNull Runnable keep, @NonNull Runnable discard, @NonNull Runnable stay) {
        android.app.Dialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(mHost.context())
            .setTitle(R.string.edit_mode_leave_title)
            .setMessage(R.string.edit_mode_leave_message)
            .setOnDismissListener(d -> stay.run())
            .setNegativeButton(R.string.edit_mode_leave_discard, (d, which) -> discard.run())
            .setPositiveButton(R.string.edit_mode_leave_keep, (d, which) -> keep.run())
            .show();
        return dialog::dismiss;
    }

    /** Leaves as the bar's Done does: providers hear the visit was confirmed. */
    private void leaveDone() {
        mLeavingDone = true;
        try {
            leave();
        } finally {
            mLeavingDone = false;
        }
    }

    /** Leaves edit mode. The changes stay; the history and the views go. */
    public void leave() {
        if (!isOpen()) return;
        // A drag's held-back write is part of the visit: it lands before the history goes.
        mSettle.flush();
        Runnable question = mLeaveQuestionUp;
        mLeaveQuestionUp = null;
        if (question != null) question.run();
        // The shell first: whatever follows, the home screen stands whole again, and nothing on the
        // way out places the screen (a card closing would stand the miniature up again).
        mTearingDown = true;
        mSelection.cover(false);
        Miniature miniature = mMiniature;
        try {
            leaveViews();
        } finally {
            if (miniature != null) miniature.restore();
            holdDesktop(false);
            mTargetsView = null;
            mTearingDown = false;
        }
        // A keyboard of the place's own that the preview put down comes back once the place stands whole.
        mKeyboard.putBack();
    }

    private void leaveViews() {
        endArrange();
        restoreMiniature();
        putPreviewsDown();
        if (mHost instanceof PickerHost) ((PickerHost) mHost).closePicker();
        if (mAddSheet != null) mAddSheet.close();
        dismissCopyMenu();
        hideList();
        selectThing(null, false, false);
        movePlaceBack();
        // Every provider ends its visit (its ring and handles go; its changes stay), then the history.
        for (ThingProvider provider : mThings.providers()) {
            provider.leaving(mLeavingDone);
            provider.listen(null);
            provider.attach(null);
        }
        if (mSession != null) {
            mSession.attachJournal(null);
            mSession.end();
        }
        // Nothing pending outlives the visit: the flush in leave() wrote what was held back.
        mSettle.cancel();
        mSession = null;
        if (mJournal != null) mJournal.clear();
        mJournal = null;
        for (ThingCard card : mThingCardsBuilt.values()) card.released();
        if (mDockSection != null) mDockSection.released();
        mDockSectionShown = false;
        mThingCardsBuilt.clear();
        mThingCardViews.clear();
        if (mFormImpl != null) mFormImpl.released();
        mFormImpl = null;
        mThingCardOpen = null;
        mThingCardView = null;
        mList = null;
        mListRows = null;
        mListSearch = null;
        mListShown = false;
        mTouch = null;
        if (mStrip != null) {
            // The bar's glass goes with it.
            mStrip.setVisibility(View.GONE);
            mStrip.syncLook();
        }
        mHost.looks().removeListener(mLookListener);
        if (mHost instanceof BarHost) ((BarHost) mHost).onBarDrawnMoved(null);
        FrameLayout overlay = mOverlay;
        if (overlay != null) overlay.removeCallbacks(mOutlinesAgain);
        mOutlinesPosted = false;
        mOutlineKeyboard = null;
        mOverlay = null;
        mUnderTouch = null;
        if (overlay != null) {
            ViewTreeObserver observer = overlay.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnGlobalLayoutListener(mPlaceListener);
            if (overlay.getParent() instanceof ViewGroup) {
                ((ViewGroup) overlay.getParent()).removeView(overlay);
            }
        }
        mMiniature = null;
        mStage = null;
        mThingStrip = null;
        mLayoutSwitch = null;
        mLinkRow = null;
        mLinkSwitch = null;
        mLayoutFooter = null;
        mArrangeStrip = null;
        mShelfScroll = null;
        mSubHead = null;
        mSubBack = null;
        mSubTitle = null;
        mStripScroll = null;
        mSubShown = null;
        mItemFormShown = false;
        mBinView = null;
        mGhostView = null;
        mBinOver = null;
        mWordsView = null;
        mGhostWords = null;
        mShelfCard = null;
        mPreviewColumn = null;
        mShowHome = null;
        mShowWorkspace = null;
        mShowKeyboard = null;
        mShowPalette = null;
        mHandle = null;
        mPose = null;
        mLowPose = null;
        mSheetTravel = 0;
        mCardTravel = 0;
        mGlideNext = false;
        mRise.set(false);
        mOutlines = null;
        mOutlineLabels = null;
        mOutlinePanes.clear();
        if (mHost instanceof OutlineHost) ((OutlineHost) mHost).onPanesAtRest(null);
        mCard = null;
        mGlobalCard = null;
        mWallpaperCard = null;
        mHomeCard = null;
        mBarCard = null;
        mDockLookRows = null;
        mDockAppearanceRows = null;
        mDockAppsRows = null;
        mDockColumn = null;
        mPanesCard = null;
        java.util.Arrays.fill(mCardTab, 0);
        java.util.Arrays.fill(mTabs, null);
        mKeyboardFormChips.clear();
        mKeyboardFloatingRows = null;
        mKeyboardOwnLookRows = null;
        mKeyboardBarLookRows = null;
        mFramedOnlyGroups.clear();
        mFramedOnlyNotes.clear();
        mFramedOnlyDimmed = null;
        mRimDots.clear();
        mRimCustomDot = null;
        mRimField = null;
        mRimFieldRow = null;
        mLastCustomRim = 0;
        mFontName = null;
        mTitleBarChips.clear();
        mDisplayChips.clear();
        mWorkspacesPlaceChips.clear();
        mContrastChips.clear();
        mFormChips.clear();
        for (SampleChoice choice : mTrailTiles) choice.tile.stop();
        mTrailTiles.clear();
        for (SampleChoice choice : mAnimationTiles) choice.tile.stop();
        mAnimationTiles.clear();
        mEffectTiles.clear();
        mCrtColourChips.clear();
        mControlTiles.clear();
        mCrtColourRow = null;
        mControlStyleRow = null;
        mSamplePainter = null;
        mStrengthRow = null;
        mCurveRow = null;
        mAssistantEffectRow = null;
        mSchemeChips.clear();
        mCursorChips.clear();
        mTearChips.clear();
        mKeyedSwitches.clear();
        mEffectsBox = null;
        mEffectsHeader = null;
        mEffectsShown = false;
        mRailChips.clear();
        mAppsStepper = null;
        mDockIconSize = null;
        mDockGapStepper = null;
        mAzChips.clear();
        mThemeChips.clear();
        mDriftSwitch = null;
        mReadableGlassSwitch = null;
        mAndroidContrastNote = null;
        mColoursSwitch = null;
        mLookTiles.clear();
        mTileFrames.clear();
        mTileBlur.clear();
        mTileSource = null;
        mAsk = null;
        mAskText = null;
        mRefractionRows = null;
        mTintChips.clear();
        mIconPackChips.clear();
        mIconPackRow = null;
        mColumnStepper = null;
        mRowStepper = null;
        mHomeKeyedChips.clear();
        mLabelsSwitch = null;
        mMonochromeSwitch = null;
        mAskedLook = null;
        mStrip = null;
        if (mLook != null) {
            mLook.releaseAll();
            mLook = null;
        }
        mMain.removeCallbacks(mMeterMeasure);
        mMeter = null;
        mMeterText = null;
        mMeterDim = null;
        mMeterDrags = 0;
        mMeterPending = false;
        mMeterHeld = false;
        mMeterDimTo = -1;
        mRows.clear();
        mIconPackGeneration++;
        mIconPacksAsked = false;
        if (mBackground != null) mBackground.shutdown();
        mBackground = null;
        mHost.onLeft();
    }

    /** Runs {@code work} off the main thread, then {@code then} on it while edit mode is open. */
    private void offMain(@NonNull Runnable work, @NonNull Runnable then) {
        if (mBackground == null) mBackground = java.util.concurrent.Executors.newSingleThreadExecutor();
        int generation = mIconPackGeneration;
        mBackground.execute(() -> {
            work.run();
            mMain.post(() -> {
                if (isOpen() && generation == mIconPackGeneration) then.run();
            });
        });
    }

    // ---------------------------------------------------------------- building

    /**
     * Builds the visit's views; whatever goes wrong on the way puts the shell back at full size
     * first (a shell left scaled is a broken home screen).
     */
    private boolean build(@Nullable EditSession restored) {
        try {
            return buildViews(restored);
        } catch (RuntimeException e) {
            restoreMiniature();
            throw e;
        }
    }

    /** The shell back at full size, read by accessibility and free to promote its panes again; safe from any state. */
    private void restoreMiniature() {
        // Nothing may shrink the shell again: a sheet still on its way is at its height.
        mRise.set(mRise.raised());
        Miniature miniature = mMiniature;
        if (miniature != null) miniature.restore();
        holdDesktop(false);
    }

    /**
     * Holds the desktop for the miniature, or lets it go: its own views are hidden from accessibility
     * (they report full-size bounds; {@link MiniatureTargetsView} names the surfaces where they are
     * drawn) and the host keeps its panes drawable by the transform.
     */
    private void holdDesktop(boolean held) {
        if (held == mDesktopHeld || !(mHost instanceof MiniatureHost)) return;
        mDesktopHeld = held;
        MiniatureHost host = (MiniatureHost) mHost;
        View shell = host.shell();
        if (shell != null) {
            if (held) {
                mShellAccessibility = shell.getImportantForAccessibility();
                shell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            } else {
                shell.setImportantForAccessibility(mShellAccessibility);
            }
        }
        host.holdDesktop(held);
    }

    private boolean mDesktopHeld;
    private int mShellAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO;
    @Nullable private MiniatureTargetsView mTargetsView;
    @NonNull private final int[] mTargetAt = new int[2];

    /** The miniature's named surfaces for TalkBack, at the boxes the miniature draws them in. */
    private final MiniatureTargetsView.Source mTargetSource = new MiniatureTargetsView.Source() {
        @Override public void targets(@NonNull View view, @NonNull List<MiniatureTargetsView.Target> out) {
            FrameLayout overlay = mOverlay;
            Miniature miniature = mMiniature;
            if (overlay == null || miniature == null || !miniature.shown() || mDrawn.isEmpty()) return;
            view.getLocationOnScreen(mTargetAt);
            overlay.getLocationOnScreen(mOverlayAt);
            float dx = mOverlayAt[0] + overlay.getPaddingLeft() - mTargetAt[0];
            float dy = mOverlayAt[1] - mTargetAt[1];
            android.graphics.RectF clip = new android.graphics.RectF(mDrawn);
            clip.offset(dx, dy);
            MiniatureMapper map = mapper();
            for (Thing thing : mThings.all()) {
                // Dock rows and items are reached in Arrange or the list, not on the miniature.
                if (ThingIds.GLOBAL.equals(thing.id) || ThingIds.DOCK.equals(thing.parentId)) continue;
                Thing.Box box = thing.onScreen();
                if (box == null) continue;
                MiniatureTargetsView.Target target = new MiniatureTargetsView.Target(thing.id, thing.label);
                target.box.set(map.toScreenX(box.left) - mTargetAt[0], map.toScreenY(box.top) - mTargetAt[1],
                    map.toScreenX(box.right) - mTargetAt[0], map.toScreenY(box.bottom) - mTargetAt[1]);
                if (target.box.intersect(clip)) out.add(target);
            }
        }
        @Override public void select(@NonNull String id) {
            selectThing(id, false, false);
        }
    };

    /** The miniature's TalkBack targets, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    MiniatureTargetsView targetsView() {
        return mTargetsView;
    }

    /** The overlay leaving the pane by any road (not only {@link #leave}) puts the shell back. */
    private final View.OnAttachStateChangeListener mOverlayAttach = new View.OnAttachStateChangeListener() {
        @Override public void onViewAttachedToWindow(View view) { }
        @Override public void onViewDetachedFromWindow(View view) {
            restoreMiniature();
        }
    };

    private boolean buildViews(@Nullable EditSession restored) {
        ViewGroup layer = mHost.editorLayer();
        if (layer == null) return false;
        Context context = mHost.context();
        mStartPlace = mHost instanceof PlaceHost ? ((PlaceHost) mHost).frontPage() : EditPlaces.STAY;
        mMovedTo = EditPlaces.STAY;
        mSession = restored != null ? restored
            : EditSession.begin(mHost.looks(), mHost.launcher(), mHost.wallpaper(), mHost.home(),
                barSettings(), paneSettings());
        // The one Undo history: the looks first (a restored session brings its entries back), then
        // every provider's domain as it attaches.
        mJournal = new EditJournal();
        mJournal.listen(mStepsChanged);
        mSession.attachJournal(mJournal);
        mSelection.clear();

        SheetTouchFrame overlay = new SheetTouchFrame(context);
        // Takes no touch of its own: the touch owner inside it claims presses on things, and the
        // miniature under it hears a tap as its surface picked. A drag up or down that starts on the
        // sheet's card or its handle carries the sheet with it, as a bottom sheet does (SheetDrag).
        overlay.setSheet(mSheetDrags);
        overlay.setClickable(false);
        overlay.setFocusable(false);
        // The sheet's card reaches the screen's bottom edge, under the navigation bar: the padding
        // below keeps the other views above the bar and must not cut the card's fill off there.
        overlay.setClipToPadding(false);
        ViewCompat.setOnApplyWindowInsetsListener(overlay, (view, insets) -> {
            // The ground and the sheet reach under the bars: stand the views again (after this pass,
            // never from inside it).
            if (followBars(view)) view.post(this::place);
            return insets;
        });

        // The pane's bars are known already: the overlay stands inside them from its first layout,
        // so the bar's lift (and the panes' one resize) is the settled one at once, never a
        // second when the insets are dispatched.
        WindowInsetsCompat known = ViewCompat.getRootWindowInsets(layer);
        if (known != null) {
            Insets bars = known.getInsets(WindowInsetsCompat.Type.systemBars());
            overlay.setPadding(bars.left, 0, bars.right, bars.bottom);
        }
        // A system keyboard already up when edit mode opens; its moves after come through onImeMoved.
        mImeBottomPx = known != null && known.isVisible(WindowInsetsCompat.Type.ime())
            ? known.getInsets(WindowInsetsCompat.Type.ime()).bottom : 0;

        // Bottom of the overlay: the ground round the miniature, the selection ring, the touch owner,
        // then the column, the strip, the handle, the cards (the sheet), the meter and the bar.
        mStage = new MiniatureStage(context);
        overlay.addView(mStage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        mOutlines = new EditOutlinesView(context, accentOf(context), () -> tapSurface(ThingIds.WALLPAPER));
        mOutlineLabels = new EditOutlines.Labels(
            context.getString(R.string.edit_mode_wallpaper_chip),
            context.getString(R.string.edit_mode_card_home),
            context.getString(R.string.edit_mode_card_control_bar),
            context.getString(R.string.edit_mode_card_keyboard),
            context.getString(R.string.edit_mode_card_status));
        // Panes that scroll or move with no layout after them: the ring follows at rest.
        if (mHost instanceof OutlineHost) ((OutlineHost) mHost).onPanesAtRest(this::place);
        overlay.addView(mOutlines, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        // The one touch owner, over the ring and under every card and the bar: those take their
        // own touches first, then it claims presses on things in the miniature, and the rest falls
        // to the stage (outside the miniature) or is a tap on a surface (inside it).
        mTouch = new ThingTouchView(context, mTouchTarget);
        // The Wallpaper chip answers its own press even where a widget stands under it (the touch
        // owner is above the outlines): its gesture goes to the outlines view, same bounds.
        mTouch.setOnTouchListener(new View.OnTouchListener() {
            private boolean mOnChip;
            @Override public boolean onTouch(View view, android.view.MotionEvent event) {
                int action = event.getActionMasked();
                EditOutlinesView outlines = mOutlines;
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    mOnChip = outlines != null && outlines.hitsChip(event.getX(), event.getY());
                }
                if (!mOnChip || outlines == null) return false;
                outlines.dispatchTouchEvent(event);
                if (action == android.view.MotionEvent.ACTION_UP
                    || action == android.view.MotionEvent.ACTION_CANCEL) mOnChip = false;
                return true;
            }
        });
        overlay.addView(mTouch, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        // Over the touch owner, taking no touch: the miniature's surfaces as TalkBack nodes.
        mTargetsView = new MiniatureTargetsView(context, mTargetSource);
        overlay.addView(mTargetsView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        mPreviewColumn = buildPreviewColumn(context);
        overlay.addView(mPreviewColumn, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        mThingStrip = new EditThingStrip(context, this::stripTap);
        overlay.addView(mThingStrip, topParams(ViewGroup.LayoutParams.WRAP_CONTENT));
        mHandle = buildHandle(context);
        overlay.addView(mHandle, topParams(dp(MiniatureGeometry.HANDLE_DP)));
        mCard = buildKeyboardCard(context);
        overlay.addView(mCard, cardParams());
        setVisible(mCard, false);
        mGlobalCard = buildGlobalCard(context);
        overlay.addView(mGlobalCard, cardParams());
        setVisible(mGlobalCard, false);
        mWallpaperCard = buildWallpaperCard(context);
        overlay.addView(mWallpaperCard, cardParams());
        setVisible(mWallpaperCard, false);
        mHomeCard = buildHomeCard(context);
        overlay.addView(mHomeCard, cardParams());
        setVisible(mHomeCard, false);
        mBarCard = buildBarCard(context);
        overlay.addView(mBarCard, cardParams());
        setVisible(mBarCard, false);
        mPanesCard = buildPanesCard(context);
        overlay.addView(mPanesCard, cardParams());
        setVisible(mPanesCard, false);
        mMeter = buildMeter(context);
        FrameLayout.LayoutParams meterParams = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM);
        meterParams.leftMargin = dp(GAP_DP);
        meterParams.rightMargin = dp(GAP_DP);
        overlay.addView(mMeter, meterParams);
        setVisible(mMeter, false);
        // The bar stands at the top: Back, Add, the path, Undo, Revert, Done.
        mStrip = buildStrip(context);
        mLayoutSwitch = buildLayoutSwitch(context);
        overlay.addView(mStrip, topParams(ViewGroup.LayoutParams.WRAP_CONTENT));
        // The bin stands over the sheet while a Dock item is carried in Arrange.
        mBinView = buildBin(context);
        overlay.addView(mBinView, topParams(ViewGroup.LayoutParams.WRAP_CONTENT));
        setVisible(mBinView, false);

        layer.addView(overlay, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        mOverlay = overlay;
        mMiniature = new Miniature(mHost instanceof MiniatureHost ? ((MiniatureHost) mHost).shell() : null,
            this::stand, this::miniatureTapped);
        holdDesktop(true);
        overlay.addOnAttachStateChangeListener(mOverlayAttach);
        overlay.getViewTreeObserver().addOnGlobalLayoutListener(mPlaceListener);
        ViewCompat.requestApplyInsets(overlay);
        look().syncAll();
        mHost.looks().addListener(mLookListener);
        // The outlines follow the bar wherever its translation is written (a ride, the lift).
        if (mHost instanceof BarHost) ((BarHost) mHost).onBarDrawnMoved(this::postOutlines);
        mJournal.joining(() -> {
            for (ThingProvider provider : mThings.providers()) {
                provider.attach(mJournal);
                provider.listen(mThingsChanged);
            }
        });
        return true;
    }


    /**
     * The Keyboard card, in two tabs. Layout: its Form (Docked alone under Trmx,
     * {@link #keyboardFormRow}), then its sizes: Height, Key spacing and Bottom padding, with Width and
     * Floating height for Floating and Split gap for Split. Appearance: Opacity and Blur (the
     * keyboard's own, with Follow Global; the Dock's while Docked) and a way to the keyboard's style
     * page (theme, per-key colours, typeface). The keys' corners follow Global's Corner radius, so the
     * card has no row for them. It scrolls past the room above the keyboard.
     */
    @NonNull
    private View buildKeyboardCard(@NonNull Context context) {
        ScrollView scroll = scrollPanel(context);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        card.setPadding(pad, pad, pad, pad / 2);
        scroll.addView(card);

        nameCard(scroll, R.string.edit_mode_card_keyboard);
        // Appearance: Opacity and Blur (the keyboard's own, or on Docked, where the keyboard wears
        // the Control bar's look (one sheet), the bar's: KeyboardCardRules.wearsBarLook), then its style.
        LinearLayout appearance = tabGroup(context);
        LinearLayout ownLook = new LinearLayout(context);
        ownLook.setOrientation(LinearLayout.VERTICAL);
        mRows.add(addOwnRow(context, ownLook, TrmxSurface.KEYBOARD, TrmxProperty.OPACITY,
            R.string.edit_mode_opacity));
        mRows.add(addOwnRow(context, ownLook, TrmxSurface.KEYBOARD, TrmxProperty.BLUR,
            R.string.edit_mode_blur));
        appearance.addView(ownLook);
        mKeyboardOwnLookRows = ownLook;
        LinearLayout barLook = new LinearLayout(context);
        barLook.setOrientation(LinearLayout.VERTICAL);
        mRows.add(addOwnRow(context, barLook, TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY,
            R.string.edit_mode_opacity));
        mRows.add(addOwnRow(context, barLook, TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR,
            R.string.edit_mode_blur));
        appearance.addView(barLook);
        mKeyboardBarLookRows = barLook;
        setVisible(barLook, false);
        if (mHost instanceof KeyboardHost) {
            KeyboardHost links = (KeyboardHost) mHost;
            EditRows.KIT.door(context, appearance, R.string.edit_mode_keyboard_style)
                .setOnClickListener(view -> links.openKeyboardStyle());
        }
        EditSession.Keyed keyed = paneSettings();
        if (keyed == null) {
            card.addView(appearance);
            return scroll;
        }
        // Layout: Form, then the sizes; what each form adds stands only while that form is worn.
        LinearLayout layout = tabGroup(context);
        if (keyed.get(EditSession.Keyed.KEYBOARD_FORM) != null) {
            labelled(context, layout, R.string.edit_mode_keyboard_form, keyboardFormRow(context, keyed));
        }
        mRows.add(addSliderRow(context, layout,
            EditSession.Setting.keyedNumber(EditSession.Keyed.KEYBOARD_HEIGHT), null, null,
            KEYBOARD_HEIGHT_MIN, KEYBOARD_HEIGHT_MAX, 5, R.string.edit_mode_percent,
            R.string.edit_mode_keyboard_height,
            () -> keyedNumber(keyed, EditSession.Keyed.KEYBOARD_HEIGHT)));
        mRows.add(addSliderRow(context, layout,
            EditSession.Setting.keyedNumber(EditSession.Keyed.KEY_SPACING), null, null,
            com.termux.app.settings.KeySpacingAdapter.DECLARATION.min,
            com.termux.app.settings.KeySpacingAdapter.DECLARATION.max, 1, R.string.edit_mode_dp,
            R.string.edit_mode_key_spacing, () -> keyedNumber(keyed, EditSession.Keyed.KEY_SPACING)));
        // The keys' Corners follow Global's until moved; the marker puts them back.
        EditSession.Setting keyCorners = EditSession.Setting.keyedNumber(EditSession.Keyed.KEY_CORNERS);
        Follow keyCornersFollow = new Follow() {
            @Override public boolean holdsOwn() {
                return keyedNumber(keyed, EditSession.Keyed.KEY_CORNERS) >= 0;
            }
            @Override public void followGlobal() {
                if (mSession != null) mSession.set(keyCorners,
                    com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                        .IN_APP_KEYBOARD_KEY_CORNERS_FOLLOW_GLOBAL);
            }
        };
        mRows.add(addSliderRow(context, layout, keyCorners, null, null, keyCornersFollow, 0,
            com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                .MAX_IN_APP_KEYBOARD_OWN_KEY_CORNERS, 1, R.string.edit_mode_dp,
            R.string.edit_mode_key_corners,
            () -> Math.round(new com.termux.app.look.TrmxKeyboardLook(mHost.looks())
                .keyCornerRadiusDp(keyedNumber(keyed, EditSession.Keyed.KEY_CORNERS)))));
        mRows.add(addSliderRow(context, layout,
            EditSession.Setting.keyedNumber(EditSession.Keyed.KEYBOARD_BOTTOM_PADDING), null, null,
            KeyboardCardRules.BOTTOM_PADDING_MIN_DP, KeyboardCardRules.BOTTOM_PADDING_MAX_DP, 1,
            R.string.edit_mode_dp, R.string.editor_row_bottom_padding,
            () -> keyedNumber(keyed, EditSession.Keyed.KEYBOARD_BOTTOM_PADDING)));
        LinearLayout floating = new LinearLayout(context);
        floating.setOrientation(LinearLayout.VERTICAL);
        mRows.add(addSliderRow(context, floating,
            EditSession.Setting.keyedNumber(EditSession.Keyed.KEYBOARD_WIDTH), null, null,
            KeyboardCardRules.WIDTH_MIN_PERCENT, KeyboardCardRules.WIDTH_MAX_PERCENT, 1,
            R.string.edit_mode_percent, R.string.appearance_row_keyboard_width,
            () -> keyedNumber(keyed, EditSession.Keyed.KEYBOARD_WIDTH)));
        mRows.add(addSliderRow(context, floating,
            EditSession.Setting.keyedNumber(EditSession.Keyed.KEYBOARD_FLOAT_HEIGHT), null, null,
            KeyboardCardRules.FLOATING_HEIGHT_MIN_PERCENT,
            KeyboardCardRules.FLOATING_HEIGHT_MAX_PERCENT, 1, R.string.edit_mode_percent,
            R.string.appearance_row_keyboard_float_height,
            () -> keyedNumber(keyed, EditSession.Keyed.KEYBOARD_FLOAT_HEIGHT)));
        layout.addView(floating);
        mKeyboardFloatingRows = floating;
        setVisible(floating, false);
        addTabs(context, card, Card.KEYBOARD, new int[] {R.string.edit_mode_tab_layout,
            R.string.edit_mode_tab_appearance}, layout, appearance);
        return scroll;
    }

    /**
     * The Keyboard card's Form row: the forms {@link KeyboardCardRules#forms()} offers (Docked and
     * Floating). The form worn is the one lit, and a tap on another writes it.
     */
    @NonNull
    private LinearLayout keyboardFormRow(@NonNull Context context, @NonNull EditSession.Keyed keyed) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (PlaceLayout.KeyboardForm form : KeyboardCardRules.forms()) {
            TextView chip = addChip(context, row, context.getString(formName(form)), view -> {
                if (mSession == null || form == wornKeyboardForm(keyed)) return;
                mSession.setKeyedChoice(EditSession.Keyed.KEYBOARD_FORM, form.storageValue());
                refresh();
            });
            mKeyboardFormChips.add(new Chip(form.storageValue(), chip));
        }
        return row;
    }

    private static int formName(@NonNull PlaceLayout.KeyboardForm form) {
        switch (form) {
            case FLOATING: return R.string.appearance_form_floating;
            case DOCKED:
            default: return R.string.appearance_form_docked;
        }
    }

    /** The form the keyboard wears now; null while none is stored. */
    @Nullable
    private static PlaceLayout.KeyboardForm wornKeyboardForm(@NonNull EditSession.Keyed keyed) {
        Object form = keyed.get(EditSession.Keyed.KEYBOARD_FORM);
        if (!(form instanceof String)) return null;
        return PlaceLayout.KeyboardForm.parse((String) form, PlaceLayout.KeyboardForm.DOCKED);
    }

    /** The end column every row's control stands in, so switches and glyphs line up down a card. */
    @NonNull
    private FrameLayout endColumn(@NonNull Context context, @NonNull View control) {
        FrameLayout column = new FrameLayout(context);
        column.setMinimumWidth(dp(END_COLUMN_DP));
        column.addView(control, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.END));
        return column;
    }

    /** A glyph that is the action: a touch-sized button, its name spoken and shown on a hold. */
    @NonNull
    private android.widget.ImageButton glyphButton(@NonNull Context context, int iconRes, int nameRes,
                                                   @NonNull View.OnClickListener click) {
        android.widget.ImageButton button = new android.widget.ImageButton(context);
        button.setImageResource(iconRes);
        button.setImageTintList(ColorStateList.valueOf(MaterialColors.getColor(context,
            androidx.appcompat.R.attr.colorPrimary, 0xFF8AB4F8)));
        button.setBackgroundResource(selectableBorderless(context));
        button.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        button.setMinimumWidth(dp(TOUCH_DP));
        button.setMinimumHeight(dp(TOUCH_DP));
        String name = context.getString(nameRes);
        button.setContentDescription(name);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(button, name);
        button.setOnClickListener(click);
        return button;
    }

    /**
     * A switch row over the {@link EditSession.Keyed} setting {@code key}: a number written 1 or 0,
     * or with {@code choice} a choice written "on" or "off". Each flip is one Undo step.
     */
    @NonNull
    private com.google.android.material.materialswitch.MaterialSwitch keyedSwitch(@NonNull Context context, @NonNull LinearLayout card,
                                              int labelRes, @NonNull String key, boolean choice) {
        com.google.android.material.materialswitch.MaterialSwitch toggle = addSwitchRow(context, card, labelRes, on -> {
            if (mSession == null) return;
            if (choice) mSession.setKeyedChoice(key, on ? "on" : "off");
            else mSession.set(EditSession.Setting.keyedNumber(key), on ? 1 : 0);
            refresh();
        });
        mKeyedSwitches.add(new KeyedSwitch(key, choice, toggle));
        return toggle;
    }

    /** The Keyboard card as the settings hold it: its switches. */
    private void refreshKeyboard() {
        EditSession.Keyed keyed = paneSettings();
        if (keyed == null || mOpenCard != Card.KEYBOARD) return;
        refreshKeyedSwitches(keyed);
        int accent = MaterialColors.getColor(mHost.context(), androidx.appcompat.R.attr.colorPrimary,
            0xFF8AB4F8);
        PlaceLayout.KeyboardForm worn = wornKeyboardForm(keyed);
        for (Chip chip : mKeyboardFormChips) {
            showChip(chip.view, worn != null && worn.storageValue().equals(chip.value), accent);
        }
        boolean moved = false;
        if (mKeyboardOwnLookRows != null && mKeyboardBarLookRows != null) {
            boolean bar = KeyboardCardRules.wearsBarLook(keyed.get(EditSession.Keyed.DOCK_FORM), worn);
            moved |= (mKeyboardBarLookRows.getVisibility() == View.VISIBLE) != bar;
            setVisible(mKeyboardOwnLookRows, !bar);
            setVisible(mKeyboardBarLookRows, bar);
        }
        if (mKeyboardFloatingRows != null) {
            boolean shown = KeyboardCardRules.showsFloatingRows(worn);
            moved |= (mKeyboardFloatingRows.getVisibility() == View.VISIBLE) != shown;
            setVisible(mKeyboardFloatingRows, shown);
        }
        // The card is taller or shorter: it stands above the keyboard again once laid out.
        if (moved && mCard != null) mCard.post(this::place);
    }

    /** Every keyed switch as its setting holds it, without writing back. */
    private void refreshKeyedSwitches(@NonNull EditSession.Keyed keyed) {
        mSettingSwitch = true;
        try {
            for (KeyedSwitch toggle : mKeyedSwitches) {
                boolean on = toggle.on(keyed.get(toggle.key));
                if (toggle.view.isChecked() != on) toggle.view.setChecked(on);
            }
        } finally {
            mSettingSwitch = false;
        }
    }

    @NonNull
    private RowViews addOwnRow(@NonNull Context context, @NonNull LinearLayout card,
                               @NonNull TrmxSurface surface, @NonNull TrmxProperty property,
                               int labelRes) {
        return addSliderRow(context, card, EditSession.Setting.own(surface, property), surface,
            property, property.min, property.max, 1, valueTextOf(property), labelRes,
            () -> mHost.looks().value(surface, property));
    }

    private static int valueTextOf(@NonNull TrmxProperty property) {
        return property == TrmxProperty.OPACITY ? R.string.edit_mode_percent : R.string.edit_mode_dp;
    }

    /**
     * The Global card (the prototype's, and the earlier build's, All glass): the Look filmstrip
     * (every shipped Look and Custom
     * in one row, each tile drawn as that glass; a tap wears it at once, or the card asks first
     * when it would clear own values), Custom look's Opacity, Blur and Tint while Custom is worn,
     * Shape (Corners and the one Margin, #499), then Tint colour (Auto and the wallpaper's
     * colours), Depth and Shine (app-wide, ADR 0033),
     * the icon pack, text size and All settings. Like the keyboard's card it stands above the
     * keyboard when that is up, so the keyboard wearing the Look stays in sight; it scrolls past a
     * share of the screen, or past the room above the keyboard.
     */
    @NonNull
    private View buildGlobalCard(@NonNull Context context) {
        ScrollView scroll = scrollPanel(context);

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        card.setPadding(pad, pad, pad, pad / 2);
        nameCard(scroll, R.string.edit_mode_card_global);
        EditSession.Keyed keyed = paneSettings();

        // Look: the filmstrip and its ask, Custom's rows while it is worn, then Depth and Shine.
        LinearLayout lookTab = tabGroup(context);
        View film = buildFilmstrip(context);
        // The air over the tiles is inside their box, as much as under their names.
        film.setPadding(0, dp(8), 0, dp(4));
        lookTab.addView(film, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mAsk = buildAsk(context);
        lookTab.addView(mAsk);
        setVisible(mAsk, false);

        // Opacity, Blur and Tint show under every Look with what is worn; moving one makes Custom
        // of the worn Look and wears it (EditSession.set). Grain is app-wide, in Blur's stops.
        LinearLayout custom = new LinearLayout(context);
        custom.setOrientation(LinearLayout.VERTICAL);
        for (TrmxProperty property : TrmxProperty.values()) {
            mRows.add(addSliderRow(context, custom, EditSession.Setting.custom(property), null, null,
                property.min, property.max, 1, valueTextOf(property),
                property == TrmxProperty.OPACITY ? R.string.edit_mode_opacity : R.string.edit_mode_blur,
                () -> mHost.looks().global(property)));
        }
        mRows.add(addSliderRow(context, custom, EditSession.Setting.CUSTOM_TINT, null, null, 0,
            TrmxLookStore.MAX_CUSTOM_TINT, 1, R.string.edit_mode_percent, R.string.edit_mode_tint_amount,
            () -> mHost.looks().tintAmountPercent()));
        mRows.add(addSliderRow(context, custom, EditSession.Setting.GRAIN, null, null, 0,
            com.termux.app.look.TrmxBlurStops.COUNT - 1, 1, R.string.edit_mode_grain_stop, R.string.edit_mode_grain,
            () -> mHost.looks().grainStop()));
        lookTab.addView(custom);

        // Refraction (#500): Depth and Shine are app-wide (ADR 0033), written where edit
        // mode writes them, and there only while Glass refraction is on (absent, not disabled).
        LinearLayout refraction = new LinearLayout(context);
        refraction.setOrientation(LinearLayout.VERTICAL);
        refraction.addView(sectionLabel(context, R.string.edit_mode_section_refraction));
        mRows.add(addSliderRow(context, refraction, EditSession.Setting.DEPTH, null, null, 0, 100, 1,
            R.string.edit_mode_percent, R.string.edit_mode_depth, () -> mHost.looks().depth()));
        mRows.add(addSliderRow(context, refraction, EditSession.Setting.SHINE, null, null, 0, 100, 1,
            R.string.edit_mode_percent, R.string.edit_mode_shine, () -> mHost.looks().shine()));
        mRows.add(addSliderRow(context, refraction, EditSession.Setting.EDGE_WIDTH, null, null,
            com.termux.shared.termux.settings.preferences.GlassMaterial.EDGE_WIDTH_MIN,
            com.termux.shared.termux.settings.preferences.GlassMaterial.EDGE_WIDTH_MAX, 1,
            R.string.edit_mode_percent, R.string.edit_mode_edge_width, () -> mHost.looks().edgeWidth()));
        lookTab.addView(refraction);
        mRefractionRows = refraction;
        setVisible(refraction, refractionTunable());

        // Shape (#499): Corner radius and the one Margin, which belong to every Look; no pick moves
        // them. This is the one place they are edited; the Dock's
        // Form stands on the Dock's card.
        LinearLayout shapeTab = tabGroup(context);
        mRows.add(addSliderRow(context, shapeTab, EditSession.Setting.CORNERS, null, null, 0,
            CORNERS_MAX_DP, 1, R.string.edit_mode_dp, R.string.edit_mode_corners,
            () -> mHost.looks().cornerRadiusDp()));
        if (keyed != null) {
            mRows.add(addSliderRow(context, shapeTab, EditSession.Setting.keyedNumber(EditSession.Keyed.MARGIN),
                null, null, com.termux.app.controlbar.ControlBarPlacement.MIN_MARGIN_DP,
                com.termux.app.controlbar.ControlBarPlacement.MAX_MARGIN_DP, 1, R.string.edit_mode_dp,
                R.string.edit_mode_margin, () -> keyedNumber(keyed, EditSession.Keyed.MARGIN)));
            // Full screen hides Android's bars, so the top bar and the panes take their row.
            keyedSwitch(context, shapeTab, R.string.edit_mode_full_screen, EditSession.Keyed.FULL_SCREEN, false);
        }

        // Colour: the Theme and Colours from wallpaper (they rebuild the window; the tab is carried),
        // Tint colour (Auto, then a dot in each of the wallpaper's colours: the theme takes its
        // accents only from the wallpaper) and the terminals' colour scheme.
        LinearLayout colourTab = tabGroup(context);
        if (mHost.wallpaper() != null) addWallpaperTheme(context, colourTab);
        LinearLayout tints = inlineRow(context, colourTab, R.string.edit_mode_tint);
        for (String tint : TrmxLookStore.TINTS) {
            View.OnClickListener pick = view -> {
                if (mSession == null) return;
                dismissAsk(true);
                mSession.setTint(tint);
                refresh();
            };
            TextView chip = TrmxLookStore.TINT_AUTO.equals(tint)
                ? addChip(context, tints, context.getString(R.string.edit_mode_tint_auto), pick)
                : addDot(context, tints, tintName(context, tint), pick);
            mTintChips.add(new Chip(tint, chip));
        }
        if (keyed != null) {
            labelled(context, colourTab, R.string.edit_mode_colour_scheme, scrolling(context, schemeRow(context)));
        }

        // Reading (#500): Contrast, the one reading control for every surface (ADR 0014), Adaptive
        // legibility, and Thicker glass behind text: on, glass that carries text lifts to its
        // Opacity floor (TrmxGlass; raised glass blurs either way, developer 2026-12-17).
        LinearLayout readingTab = tabGroup(context);
        if (keyed != null) {
            labelled(context, readingTab, R.string.edit_mode_contrast, contrastRow(context));
            keyedSwitch(context, readingTab, R.string.edit_mode_adaptive_legibility,
                EditSession.Keyed.ADAPTIVE_LEGIBILITY, false);
        }
        mReadableGlassSwitch = addSwitchRow(context, readingTab, R.string.edit_mode_readable_glass, on -> {
            if (mSession == null) return;
            mSession.setReadableGlass(on);
            refresh();
        });
        // Android's High contrast text is a floor under these (#518): they keep their values.
        mAndroidContrastNote = new TextView(context);
        mAndroidContrastNote.setText(R.string.edit_mode_android_high_contrast);
        mAndroidContrastNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        mAndroidContrastNote.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFB0B0B0));
        mAndroidContrastNote.setPadding(0, dp(4), 0, dp(4));
        setVisible(mAndroidContrastNote, com.termux.app.chrome.AndroidReading.highContrastText());
        readingTab.addView(mAndroidContrastNote);

        addTabs(context, card, Card.GLOBAL, new int[] {R.string.edit_mode_tab_look,
            R.string.edit_mode_tab_shape, R.string.edit_mode_tab_colour, R.string.edit_mode_tab_reading},
            lookTab, shapeTab, colourTab, readingTab);
        if (mHost instanceof LooksHost) {
            LooksHost host = (LooksHost) mHost;
            TextView all = action(context, R.string.edit_mode_all_settings, view -> host.openSettings());
            all.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            all.setPadding(0, 0, dp(12), 0);
            all.setCompoundDrawablePadding(dp(2));
            android.graphics.drawable.Drawable chevron = androidx.core.content.ContextCompat.getDrawable(
                context, R.drawable.ic_editor_chevron_right);
            if (chevron != null) {
                chevron = chevron.mutate();
                chevron.setTint(all.getCurrentTextColor());
                int size = dp(18);
                chevron.setBounds(0, 0, size, size);
                all.setCompoundDrawablesRelative(null, null, chevron, null);
            }
            card.addView(all, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        scroll.addView(card);
        return scroll;
    }

    /**
     * The name of one of edit mode's own cards: spoken as the card opens, and nowhere on the card,
     * whose lit icon in the strip already shows it. What a title took goes to the first row.
     */
    private static void nameCard(@NonNull View card, int nameRes) {
        androidx.core.view.ViewCompat.setAccessibilityPaneTitle(card, card.getContext().getString(nameRes));
    }

    /** An empty vertical group of rows: one tab's content ({@link #addTabs}). */
    @NonNull
    private static LinearLayout tabGroup(@NonNull Context context) {
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        return group;
    }

    /**
     * Puts the tab row at {@code card}'s top and {@code groups} after it, the tab
     * {@link #mCardTab} holds for {@code which} standing. A tap switches the groups in place,
     * writes the tab down for the carry, and asks the sheet to fit the new height.
     */
    @NonNull
    private EditCardTabs addTabs(@NonNull Context context, @NonNull LinearLayout card, @NonNull Card which,
                                 @NonNull int[] labels, @NonNull View... groups) {
        CharSequence[] words = new CharSequence[labels.length];
        for (int i = 0; i < labels.length; i++) words[i] = context.getString(labels[i]);
        EditCardTabs tabs = EditCardTabs.build(context, words, groups, mCardTab[which.ordinal()], index -> {
            mCardTab[which.ordinal()] = index;
            refresh();
            place();
        });
        EditCardTabs.addTo(card, 0, tabs, 0);
        for (View group : groups) card.addView(group);
        mTabs[which.ordinal()] = tabs;
        return tabs;
    }

    /** The tab {@code index} of {@code card}, after a rebuild (the carry); ignored where the card has no such tab. */
    private void restoreTab(@NonNull Card card, int index) {
        mCardTab[card.ordinal()] = index;
        EditCardTabs tabs = mTabs[card.ordinal()];
        if (tabs != null && index < tabs.count()) tabs.select(index);
    }

    /** The tab each card stands on, by {@link Card#ordinal()}; carried over a rebuild. */
    @NonNull private final int[] mCardTab = new int[Card.values().length];
    @NonNull private final EditCardTabs[] mTabs = new EditCardTabs[Card.values().length];

    /** "the wallpaper's first colour" and so on: what a Tint dot is called aloud. */
    @NonNull
    private static String tintName(@NonNull Context context, @NonNull String tint) {
        switch (tint) {
            case TrmxLookStore.TINT_SECONDARY: return context.getString(R.string.edit_mode_tint_secondary);
            case TrmxLookStore.TINT_TERTIARY: return context.getString(R.string.edit_mode_tint_tertiary);
            default: return context.getString(R.string.edit_mode_tint_primary);
        }
    }

    /** The wallpaper's colour a Tint dot shows: the theme's accent for that hue. */
    private static int tintColour(@NonNull Context context, @NonNull String tint) {
        switch (tint) {
            case TrmxLookStore.TINT_SECONDARY:
                return MaterialColors.getColor(context, com.google.android.material.R.attr.colorSecondary, 0xFF8A93A8);
            case TrmxLookStore.TINT_TERTIARY:
                return MaterialColors.getColor(context, com.google.android.material.R.attr.colorTertiary, 0xFFA88A93);
            default:
                return MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFF8AB4F8);
        }
    }

    /**
     * One of the prototype's inline rows: {@code labelRes} at the start and, at the end, the row
     * it returns for the controls. A hold on the label offers Copy as config.
     */
    @NonNull
    private LinearLayout inlineRow(@NonNull Context context, @NonNull LinearLayout card, int labelRes) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(TOUCH_DP + 8));
        TextView label = nameBeside(context, labelRes);
        copyable(label, EditModeControls.idOfTitle(labelRes));
        LinearLayout.LayoutParams name = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        name.setMarginEnd(dp(GAP_DP));
        row.addView(label, name);
        LinearLayout controls = new LinearLayout(context);
        controls.setTag(INLINE_CONTROLS);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        row.addView(controls, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(row);
        return controls;
    }

    /** Marks an inline row's controls: its chips are compact, so the row's label keeps its words. */
    private static final Object INLINE_CONTROLS = new Object();
    /**
     * Marks a segment row's controls: its chips share the row's width equally, their text
     * shrinking to fit, so four chips fit at 360 dp and a large font scale.
     */
    private static final Object SEGMENT_CONTROLS = new Object();
    /** A segment chip's side padding beside its label: a plain chip's, so its words have air. */
    private static final int SEGMENT_CHIP_SIDE_DP = 12;

    /**
     * An inline row whose chips are a segment ({@link #SEGMENT_CONTROLS}): the label at the start
     * (two lines at most), the chips sharing the rest.
     */
    @NonNull
    private LinearLayout segmentRow(@NonNull Context context, @NonNull LinearLayout card, int labelRes) {
        LinearLayout controls = inlineRow(context, card, labelRes);
        controls.setTag(SEGMENT_CONTROLS);
        ViewGroup row = (ViewGroup) controls.getParent();
        View label = row.getChildAt(0);
        if (label instanceof TextView) ((TextView) label).setMaxWidth(dp(INLINE_LABEL_DP + 8));
        label.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams share = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        share.leftMargin = dp(8);
        controls.setLayoutParams(share);
        return controls;
    }

    /** A Tint colour dot: a round chip in the colour, named aloud {@code name}. */
    @NonNull
    private TextView addDot(@NonNull Context context, @NonNull LinearLayout row, @NonNull String name,
                            @NonNull View.OnClickListener click) {
        TextView dot = new TextView(context);
        dot.setContentDescription(name);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(dot, name);
        dot.setOnClickListener(click);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(TOUCH_DP), dp(TOUCH_DP));
        ChipFit.add(row, dot, params, dp(2));
        return dot;
    }

    /**
     * {@code face}, {@code sizeDp} wide, centred on a dot. The dot stands at the end of its touch
     * target, not in its middle, so a row's last one ends in line with the rows around it.
     */
    @NonNull
    private android.graphics.drawable.Drawable inDot(@NonNull android.graphics.drawable.Drawable face, int sizeDp) {
        int end = (dp(DOT_DP) - dp(sizeDp)) / 2;
        int above = (dp(TOUCH_DP) - dp(sizeDp)) / 2;
        // Left and right as they are: the launcher's layers run left to right in every language.
        return new android.graphics.drawable.InsetDrawable(face, dp(TOUCH_DP) - dp(sizeDp) - end, above, end, above);
    }

    /** A round of {@code colour}: what a swatch shows is its colour. */
    @NonNull
    private static GradientDrawable dotOf(int colour) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(colour);
        return dot;
    }

    /** A dot's face: its colour, ringed in the accent while it is the one in force. */
    private void showDot(@NonNull TextView dot, int colour, boolean chosen, int accent) {
        Object shown = dot.getTag();
        int key = colour ^ (chosen ? 1 : 0);
        if (shown instanceof Integer && (Integer) shown == key && dot.getBackground() != null) return;
        dot.setTag(key);
        dot.setSelected(chosen);
        GradientDrawable face = dotOf(colour);
        if (chosen) face.setStroke(dp(2), accent);
        else face.setStroke(dp(1), withAlpha(MaterialColors.getColor(dot.getContext(),
            com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF), 0x40));
        dot.setBackground(inDot(face, DOT_DP));
        ChoiceMenu.chipShown(dot);
    }

    /** A card that scrolls past a share of the screen, or past the room above the keyboard. */
    /**
     * A card that scrolls inside the sheet: the sheet gives it its height ({@link #place}); before
     * it has one, it scrolls past a share of the screen.
     */
    @NonNull
    private ScrollView scrollPanel(@NonNull Context context) {
        int maxHeight = Math.round(context.getResources().getDisplayMetrics().heightPixels
            * GLOBAL_CARD_MAX_SHARE);
        ScrollView scroll = new ScrollView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
                    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                    return;
                }
                boolean unbounded = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED;
                int size = MeasureSpec.getSize(heightMeasureSpec);
                int most = unbounded ? maxHeight : Math.min(maxHeight, size);
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(
                    Math.max(0, most), MeasureSpec.AT_MOST));
            }
        };
        look().track(scroll, dp(CARD_RADIUS_DP));
        scroll.setClipToOutline(true);
        scroll.setClickable(true);
        scroll.setVerticalScrollBarEnabled(false);
        return scroll;
    }

    /**
     * The Wallpaper and colours card: the picture, its dim and drift, the theme and the colours.
     * Everything but the picture applies at once and undoes with the session. A theme or colour
     * change rebuilds the window: the session is carried over it (see {@link #carry}).
     *
     * <p>Theme offers System, Light, Dark and Black (true-black surfaces wherever Dark applies;
     * decided 2026-11-28), stored as termux.properties' night-mode.
     */
    @NonNull
    private View buildWallpaperCard(@NonNull Context context) {
        ScrollView scroll = scrollPanel(context);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        card.setPadding(pad, pad, pad, pad / 2);
        nameCard(scroll, R.string.edit_mode_card_wallpaper);
        EditSession.Wallpaper wallpaper = mHost.wallpaper();
        if (wallpaper == null) return scroll;

        // Picture: its label over its note and Change, one row.
        LinearLayout pictureRow = new LinearLayout(context);
        pictureRow.setOrientation(LinearLayout.VERTICAL);
        RowCapsules.single(pictureRow);
        TextView pictureLabel = rowLabel(context, R.string.edit_mode_picture);
        pictureLabel.setPadding(0, dp(LABEL_TOP_DP), 0, 0);
        pictureRow.addView(pictureLabel);
        card.addView(pictureRow);
        LinearLayout picture = new LinearLayout(context);
        picture.setOrientation(LinearLayout.HORIZONTAL);
        picture.setGravity(Gravity.CENTER_VERTICAL);
        TextView note = new TextView(context);
        note.setText(R.string.edit_mode_picture_note);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        note.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFB0B0B0));
        picture.addView(note, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        picture.addView(action(context, R.string.edit_mode_picture_change, view -> wallpaper.changePicture()));
        pictureRow.addView(picture);

        addWallpaperLooks(context, card);
        panelFrom(context, card, 0);
        scroll.addView(card);
        return scroll;
    }

    /**
     * The Wallpaper card's Parallax row, for the card a slice registers over this one, which dresses
     * it with its own rows; empty while the host has no wallpaper. Wallpaper tint is the Workspace's
     * ({@link #addWorkspaceTint}).
     */
    @NonNull
    public View wallpaperLooks(@NonNull Context context) {
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        if (mHost.wallpaper() != null) addWallpaperDrift(context, rows);
        return rows;
    }

    /**
     * Puts a view under edit mode's touch owner, over the live screen, or takes it away (null): a
     * press the touch owner does not claim reaches it, and every two-finger gesture does, also
     * one begun on a thing (the crop's move and zoom).
     * Dropped when edit mode closes.
     */
    public void setUnderTouch(@Nullable View view) {
        FrameLayout overlay = mOverlay;
        if (mUnderTouch != null && mUnderTouch.getParent() == overlay && overlay != null) {
            overlay.removeView(mUnderTouch);
        }
        mUnderTouch = view;
        if (mTouch != null) mTouch.setTwoFingerTarget(view != null && overlay != null ? view : null);
        if (view == null || overlay == null || mTouch == null) return;
        if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
        overlay.addView(view, overlay.indexOfChild(mTouch), new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Nullable private View mUnderTouch;

    /** Edit mode's touch owner while it is open, for a test that drives it with events. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View touchView() {
        return mTouch;
    }

    /**
     * A card without tabs keeps its rows, from child {@code from} on, in the one inset panel the
     * tabbed cards' groups stand in ({@link EditCardTabs#dressPanel}).
     */
    private static void panelFrom(@NonNull Context context, @NonNull LinearLayout card, int from) {
        if (card.getChildCount() <= from) return;
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        while (card.getChildCount() > from) {
            View row = card.getChildAt(from);
            card.removeViewAt(from);
            panel.addView(row);
        }
        EditCardTabs.dressPanel(panel, context.getResources().getDisplayMetrics().density);
        card.addView(panel);
    }

    private void addWallpaperLooks(@NonNull Context context, @NonNull LinearLayout card) {
        if (mHost.wallpaper() == null) return;
        addWallpaperDrift(context, card);
    }

    /**
     * Wallpaper tint, on the Workspace's card: it darkens the wallpaper behind a Workspace's panes
     * for a terminal that reads poorly over it; Home has its own ({@link #addHomeTint}).
     */
    private void addWorkspaceTint(@NonNull Context context, @NonNull LinearLayout card) {
        EditSession.Wallpaper wallpaper = mHost.wallpaper();
        if (wallpaper == null) return;
        mRows.add(addSliderRow(context, card, EditSession.Setting.DIM, null, null, 0, 100, 1,
            R.string.edit_mode_percent, R.string.edit_mode_dim, wallpaper::dim));
    }

    /**
     * Wallpaper tint, on the Home card: it darkens the wallpaper behind Home's pages and the AI
     * page beside them, and lets go as a Workspace arrives, which wears its own.
     */
    private void addHomeTint(@NonNull Context context, @NonNull LinearLayout card) {
        EditSession.Wallpaper wallpaper = mHost.wallpaper();
        if (wallpaper == null) return;
        mRows.add(addSliderRow(context, card, EditSession.Setting.HOME_DIM, null, null, 0, 100, 1,
            R.string.edit_mode_percent, R.string.edit_mode_dim, wallpaper::homeDim));
    }

    private void addWallpaperDrift(@NonNull Context context, @NonNull LinearLayout card) {
        if (mHost.wallpaper() == null) return;
        mDriftSwitch = addSwitchRow(context, card, R.string.edit_mode_drift, on -> {
            if (mSession == null) return;
            mSession.setDrift(on);
            refresh();
        });
    }

    /**
     * The Global card's Colour rows: Theme (System, Light, Dark, Black) and Colours from wallpaper,
     * which the Wallpaper card held before. Everything here rebuilds the window: the visit is
     * carried over it ({@link #carry}), the tab with it.
     */
    private void addWallpaperTheme(@NonNull Context context, @NonNull LinearLayout card) {
        LinearLayout themes = new LinearLayout(context);
        themes.setOrientation(LinearLayout.HORIZONTAL);
        // Four themes share the card's width, whatever the font scale (no "Bl…").
        themes.setTag(SEGMENT_CONTROLS);
        String[] values = {"system", "false", "true", "black"};
        int[] names = {R.string.appearance_theme_system, R.string.appearance_theme_light,
            R.string.appearance_theme_dark, R.string.edit_mode_theme_black};
        for (int i = 0; i < values.length; i++) {
            String theme = values[i];
            TextView chip = addChip(context, themes, context.getString(names[i]), view -> {
                if (mSession == null) return;
                mSession.setTheme(theme);
                refresh();
            });
            mThemeChips.add(new Chip(theme, chip));
        }
        labelled(context, card, R.string.edit_mode_theme, themes);

        mColoursSwitch = addSwitchRow(context, card, R.string.edit_mode_colours_from_wallpaper, on -> {
            if (mSession == null) return;
            mSession.setColoursFromWallpaper(on);
            refresh();
        });
    }

    /**
     * The Home card, in two tabs. Layout: Columns and Rows (steppers, 3 to 12), where the A–Z
     * letters stand and Home's Wallpaper tint. Icons: Show app labels, Icon size, Icon pack and Monochrome icons. The rest of
     * Home's looks (folders, label size and shadow, two-line labels) are only in Settings › Home.
     * Widget numerals has no row: only Sans ships (its stored value is still read, by Home's widgets).
     */
    private View buildHomeCard(@NonNull Context context) {
        ScrollView scroll = scrollPanel(context);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        card.setPadding(pad, pad, pad, pad / 2);
        nameCard(scroll, R.string.edit_mode_card_home);
        scroll.addView(card);
        EditSession.Home home = mHost.home();
        if (home == null) return scroll;
        mHomeCardOn = home.available();
        if (!mHomeCardOn) {
            // Use as Terminal only: there is no Home to edit.
            LinearLayout off = new LinearLayout(context);
            off.setOrientation(LinearLayout.HORIZONTAL);
            off.setGravity(Gravity.CENTER_VERTICAL);
            off.addView(text(context, R.string.edit_mode_home_off, 15,
                com.google.android.material.R.attr.colorOnSurfaceVariant),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            off.addView(action(context, R.string.edit_mode_home_change, view -> {
                home.change();
                rebuildHomeCardIfSwitched();
            }));
            card.addView(off);
            return scroll;
        }

        // Layout: Columns and Rows (steppers showing the grid's real values, each step one Undo
        // step) and where the A–Z letters stand.
        LinearLayout layoutTab = tabGroup(context);
        mColumnStepper = addStepperRow(context, layoutTab, R.string.edit_mode_columns,
            R.string.edit_mode_columns_fewer, R.string.edit_mode_columns_more,
            EditSession.Setting.COLUMNS);
        mRowStepper = addStepperRow(context, layoutTab, R.string.edit_mode_rows,
            R.string.edit_mode_rows_fewer, R.string.edit_mode_rows_more,
            EditSession.Setting.ROWS);
        // Four places: beside the label where they fit, under it where they do not (a large font scale).
        LinearLayout az = new LinearLayout(context);
        az.setOrientation(LinearLayout.HORIZONTAL);
        az.setTag(SEGMENT_CONTROLS);
        labelled(context, layoutTab, R.string.edit_mode_az, az);
        String[] edges = {EditSession.Home.AZ_OFF, EditSession.Home.AZ_LEFT,
            EditSession.Home.AZ_RIGHT, EditSession.Home.AZ_BOTTOM};
        int[] edgeNames = {R.string.edit_mode_az_off, R.string.edit_mode_az_left,
            R.string.edit_mode_az_right, R.string.edit_mode_az_bottom};
        for (int i = 0; i < edges.length; i++) {
            String edge = edges[i];
            mAzChips.add(new Chip(edge, addChip(context, az, context.getString(edgeNames[i]),
                view -> {
                    if (mSession == null) return;
                    mSession.setAzEdge(edge);
                    refresh();
                })));
        }
        addHomeTint(context, layoutTab);

        // Icons: Show app labels, Icon size, Icon pack, Monochrome icons (v2's settings, where
        // Settings writes them).
        LinearLayout iconsTab = tabGroup(context);
        EditSession.Keyed keyed = paneSettings();
        if (keyed != null && keyed.get(EditSession.Keyed.LABELS_SHOWN) != null) {
            mLabelsSwitch = addSwitchRow(context, iconsTab, R.string.edit_mode_labels, on -> {
                if (mSession == null) return;
                mSession.setKeyedChoice(EditSession.Keyed.LABELS_SHOWN,
                    on ? EditSession.ON : EditSession.OFF);
                refresh();
            });
        }
        if (keyed != null && keyed.get(EditSession.Keyed.ICON_SIZE) != null) {
            LinearLayout sizes = segmentRow(context, iconsTab, R.string.edit_mode_icon_size);
            int[] sizeNames = {R.string.edit_mode_icon_size_s, R.string.edit_mode_icon_size_m,
                R.string.edit_mode_icon_size_l, R.string.edit_mode_icon_size_xl};
            for (int i = 0; i < EditSession.HOME_ICON_SIZES.size(); i++) {
                String size = EditSession.HOME_ICON_SIZES.get(i);
                mHomeKeyedChips.add(new Chip(EditSession.Keyed.ICON_SIZE + "=" + size,
                    addChip(context, sizes, context.getString(sizeNames[i]), view -> {
                        if (mSession == null) return;
                        mSession.setKeyedChoice(EditSession.Keyed.ICON_SIZE, size);
                        refresh();
                    })));
            }
        }
        if (mHost.launcher() != null) {
            // The app icon pack: the chips come once the packs are listed off the main thread.
            HorizontalScrollView packs = new HorizontalScrollView(context);
            packs.setHorizontalScrollBarEnabled(false);
            mIconPackRow = new LinearLayout(context);
            mIconPackRow.setOrientation(LinearLayout.HORIZONTAL);
            packs.addView(mIconPackRow);
            labelled(context, iconsTab, R.string.edit_mode_icon_pack, packs);
        }
        if (keyed != null && keyed.get(EditSession.Keyed.MONOCHROME) != null) {
            mMonochromeSwitch = addSwitchRow(context, iconsTab, R.string.edit_mode_monochrome, on -> {
                if (mSession == null) return;
                mSession.setKeyedChoice(EditSession.Keyed.MONOCHROME,
                    on ? EditSession.ON : EditSession.OFF);
                refresh();
            });
        }
        addTabs(context, (LinearLayout) scroll.getChildAt(0), Card.HOME, new int[] {
            R.string.edit_mode_tab_layout, R.string.edit_mode_tab_icons}, layoutTab, iconsTab);
        return scroll;
    }

    /** A − value + row: the value in force and the two buttons that step it. */
    private static final class Stepper {
        @NonNull final TextView value;
        @NonNull final TextView fewer;
        @NonNull final TextView more;

        Stepper(@NonNull TextView value, @NonNull TextView fewer, @NonNull TextView more) {
            this.value = value;
            this.fewer = fewer;
            this.more = more;
        }
    }

    @NonNull
    private Stepper addStepperRow(@NonNull Context context, @NonNull LinearLayout card,
                                  int labelRes, int fewerRes, int moreRes,
                                  @NonNull EditSession.Setting setting) {
        LinearLayout controls = inlineRow(context, card, labelRes);
        TextView fewer = addChip(context, controls, "\u2212", view -> step(setting, -1));
        fewer.setContentDescription(context.getString(fewerRes));
        fewer.setMinWidth(dp(TOUCH_DP));
        TextView value = new TextView(context);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        value.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF));
        value.setGravity(Gravity.CENTER);
        value.setMinWidth(dp(28));
        ChipFit.add(controls, value, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), dp(4));
        TextView more = addChip(context, controls, "+", view -> step(setting, 1));
        more.setContentDescription(context.getString(moreRes));
        more.setMinWidth(dp(TOUCH_DP));
        return new Stepper(value, fewer, more);
    }

    /**
     * One step of Columns or Rows, from the value in force, held to what Home can show. It
     * steps the orientation the screen stands in (ADR 0020 §4): landscape's own count, which
     * starts from portrait's while landscape follows it.
     */
    private void step(@NonNull EditSession.Setting setting, int by) {
        if (setting == EditSession.Setting.BAR_GAP) {
            EditSession.Bar bar = barSettings();
            if (mSession == null || bar == null) return;
            mSession.setBarGap(DockIconSteps.stepGap(bar.appGap(), by));
            refresh();
            return;
        }
        if (setting == EditSession.Setting.BAR_APPS) {
            // Apps per page: held to what fits the dock on this screen (#501).
            EditSession.Bar bar = barSettings();
            if (mSession == null || bar == null) return;
            mSession.setBarAppsPerPage(com.termux.app.controlbar.AppDeckLayout.stepPerPage(
                bar.appsPerPage(), by, bar.appsPerPageCapacity()));
            refresh();
            return;
        }
        EditSession.Home home = mHost.home();
        if (mSession == null || home == null) return;
        boolean columns = setting == EditSession.Setting.COLUMNS;
        boolean landscape = home.landscape();
        int current = columns ? home.columnsInHand() : home.rowsInHand();
        int next = gridStepTarget(current, by,
            columns ? EditSession.Home.MIN_COLUMNS : EditSession.Home.MIN_ROWS,
            Math.max(current, columns ? home.maxColumns() : home.maxRows()));
        if (next == current) return;
        mSession.set(columns ? EditSession.Setting.columns(landscape)
            : EditSession.Setting.rows(landscape), next);
        refresh();
    }

    /** The value after a step of {@code by}, held between {@code min} and {@code max}. */
    static int gridStepTarget(int current, int by, int min, int max) {
        return Math.max(min, Math.min(Math.max(min, max), current + by));
    }

    /** A stepper showing {@code current}: its buttons dim at the ends of {@code min}..{@code max}. */
    private void showStepper(@Nullable Stepper stepper, int current, int min, int max, int accent) {
        showStepper(stepper, String.valueOf(current), current > min, current < max, accent);
    }

    private void showStepper(@Nullable Stepper stepper, @NonNull String shown, boolean fewer,
                             boolean more, int accent) {
        if (stepper == null) return;
        if (!shown.contentEquals(stepper.value.getText())) stepper.value.setText(shown);
        showStepButton(stepper.fewer, fewer, accent);
        showStepButton(stepper.more, more, accent);
    }

    private void showStepButton(@NonNull TextView button, boolean enabled, int accent) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.38f);
        showChip(button, false, accent);
    }

    /** Home may have been switched on or off (Change, in Settings) since the card was built. */
    private void rebuildHomeCardIfSwitched() {
        EditSession.Home home = mHost.home();
        FrameLayout overlay = mOverlay;
        View old = mHomeCard;
        if (home == null || overlay == null || old == null || home.available() == mHomeCardOn) return;
        mColumnStepper = null;
        mRowStepper = null;
        mHomeKeyedChips.clear();
        mAzChips.clear();
        mLabelsSwitch = null;
        mMonochromeSwitch = null;
        mIconPackRow = null;
        mIconPackChips.clear();
        mIconPacksAsked = false;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) old.getLayoutParams();
        if (mLook != null) mLook.forget(old);
        overlay.removeView(old);
        mHomeCard = buildHomeCard(mHost.context());
        overlay.addView(mHomeCard, params);
        setVisible(mHomeCard, mOpenCard == Card.HOME);
        if (mOpenCard == Card.HOME) loadIconPacks();
    }

    /** The Home card as the settings hold it: the chips in force and the dots switch. */
    private void refreshHome(int accent) {
        EditSession.Home home = mHost.home();
        if (home == null || !home.available() || mOpenCard != Card.HOME) return;
        mSettingSwitch = true;
        try {
            EditSession.Keyed keyed = paneSettings();
            if (keyed != null) {
                showSwitch(mLabelsSwitch, keyed, EditSession.Keyed.LABELS_SHOWN);
                showSwitch(mMonochromeSwitch, keyed, EditSession.Keyed.MONOCHROME);
                for (Chip chip : mHomeKeyedChips) showKeyedChip(chip, keyed, accent);
            }
        } finally {
            mSettingSwitch = false;
        }
        // The orientation in hand's grid (ADR 0020 §4).
        int columns = home.columnsInHand(), rows = home.rowsInHand();
        showStepper(mColumnStepper, columns, EditSession.Home.MIN_COLUMNS,
            Math.min(EditSession.Home.MAX_COLUMNS, Math.max(columns, home.maxColumns())), accent);
        showStepper(mRowStepper, rows, EditSession.Home.MIN_ROWS,
            Math.min(EditSession.Home.MAX_ROWS, Math.max(rows, home.maxRows())), accent);
        EditSession.Launcher launcher = mHost.launcher();
        if (launcher != null) {
            String pack = launcher.iconPack();
            for (Chip chip : mIconPackChips) showChip(chip.view, chip.value.equals(pack), accent);
        }
        for (Chip chip : mAzChips) showChip(chip.view, chip.value.equals(home.azEdge()), accent);
    }

    /** A switch showing a {@link EditSession.Keyed} on/off choice; only when it changed. */
    private static void showSwitch(@Nullable com.google.android.material.materialswitch.MaterialSwitch toggle,
                                   @NonNull EditSession.Keyed keyed, @NonNull String key) {
        if (toggle == null) return;
        boolean on = EditSession.ON.equals(keyed.get(key));
        if (toggle.isChecked() != on) toggle.setChecked(on);
    }

    private interface SwitchListener {
        void changed(boolean on);
    }

    @NonNull
    private com.google.android.material.materialswitch.MaterialSwitch addSwitchRow(@NonNull Context context, @NonNull LinearLayout card,
                                               int labelRes, @NonNull SwitchListener listener) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(TOUCH_DP + 8));
        LinearLayout.LayoutParams name = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        name.setMarginEnd(dp(GAP_DP));
        row.addView(nameBeside(context, labelRes), name);
        com.google.android.material.materialswitch.MaterialSwitch toggle = com.termux.app.surfaces.EditSurfaceLook.newSwitch(context);
        toggle.setContentDescription(context.getString(labelRes));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (!mSettingSwitch) listener.changed(checked);
        });
        row.addView(endColumn(context, toggle));
        copyable(row, EditModeControls.idOfTitle(labelRes));
        card.addView(row);
        return toggle;
    }

    /** One Look's tile on the filmstrip, with its name under it. */
    private static final class LookTile {
        final String id;
        final LookTileView tile;
        final TextView name;

        LookTile(String id, LookTileView tile, TextView name) {
            this.id = id;
            this.tile = tile;
            this.name = name;
        }

        /** The cell (tile and name) reads as chosen to a screen reader while the Look is worn. */
        void cellSelected(boolean worn) {
            if (tile.getParent() instanceof View) {
                View cell = (View) tile.getParent();
                if (cell.isSelected() != worn) cell.setSelected(worn);
            }
        }
    }

    /**
     * The Look filmstrip: every shipped Look and Custom, side by side in one row that never
     * scrolls (each tile takes an equal share of the card's width, its name shrinking to fit), each
     * drawn as that glass over the wallpaper. A tap wears the Look ({@link #onLookPicked}).
     */
    @NonNull
    private View buildFilmstrip(@NonNull Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        ChipFit.even(row, false);
        List<String> ids = mHost.looks().lookIds();
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            LinearLayout cell = new LinearLayout(context);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            String name = lookName(context, id);
            cell.setContentDescription(name);
            cell.setOnClickListener(view -> onLookPicked(id));
            LookTileView tile = new LookTileView(context);
            tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(tile, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                dp(TILE_HEIGHT_DP)));
            TextView label = new TextView(context);
            label.setText(name);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            label.setTextColor(MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF));
            label.setGravity(Gravity.CENTER);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            // A long name at a large font scale shrinks rather than truncates.
            ChipFit.apply(label, 8, 12);
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(20));
            labelParams.topMargin = dp(4);
            cell.addView(label, labelParams);
            LinearLayout.LayoutParams cellParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) cellParams.leftMargin = dp(TILE_GAP_DP);
            row.addView(cell, cellParams);
            mLookTiles.add(new LookTile(id, tile, label));
        }
        return row;
    }

    /** The in-card ask: a line saying what a pick clears, Cancel and Use everywhere. */
    @NonNull
    private View buildAsk(@NonNull Context context) {
        LinearLayout ask = new LinearLayout(context);
        ask.setOrientation(LinearLayout.VERTICAL);
        // The question and its answers are one row, in one capsule.
        RowCapsules.single(ask);
        ask.setPadding(0, dp(4), 0, 0);
        mAskText = new TextView(context);
        mAskText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        mAskText.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF));
        ask.addView(mAskText);
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.addView(action(context, R.string.edit_mode_pick_cancel, view -> dismissAsk(true)));
        actions.addView(action(context, R.string.edit_mode_pick_use, view -> {
            String look = mAskedLook;
            mAskedLook = null;
            if (mAsk != null) setVisible(mAsk, false);
            if (look != null && mSession != null) {
                // The Look and the widgets going back to it are one step: one Undo takes both.
                Runnable pick = () -> {
                    mSession.pick(look, true);
                    for (ThingProvider provider : mThings.providers()) provider.lookPicked();
                };
                if (mJournal != null) mJournal.grouped(pick);
                else pick.run();
            }
            refresh();
        }));
        ask.addView(actions, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        return ask;
    }

    /** A slider row: its label and value on one line, the slider under them. */
    @NonNull
    private RowViews addSliderRow(@NonNull Context context, @NonNull LinearLayout card,
                                  @NonNull EditSession.Setting setting,
                                  @Nullable TrmxSurface surface, @Nullable TrmxProperty property,
                                  int min, int max, int step, int valueText, int labelRes,
                                  @NonNull Reader reader) {
        Follow follow = surface == null || property == null ? null : new Follow() {
            @Override public boolean holdsOwn() {
                return mHost.looks().holdsOwn(surface, property);
            }
            @Override public void followGlobal() {
                if (mSession != null) mSession.followGlobal(surface, property);
            }
        };
        return addSliderRow(context, card, setting, surface, property, follow, min, max, step,
            valueText, labelRes, reader);
    }

    private RowViews addSliderRow(@NonNull Context context, @NonNull LinearLayout card,
                                  @NonNull EditSession.Setting setting,
                                  @Nullable TrmxSurface surface, @Nullable TrmxProperty property,
                                  @Nullable Follow follow, int min, int max, int step, int valueText,
                                  int labelRes, @NonNull Reader reader) {
        // Only an own value has a marker: it offers Follow Global.
        boolean stops = setting.movesInBlurStops();
        EditSliderRow ui = EditSliderRow.build(context, labelRes, stops, follow != null);
        SeekBar slider = ui.slider;
        TextView value = ui.value;
        View marker = ui.marker;
        FrameLayout target = ui.markerTarget;
        EditModeControls.Control control = EditModeControls.of(setting);
        copyable(ui.head, control == null ? null : control.id);
        card.addView(ui.view);
        slider.setMax(ui.max(min, max, step));

        RowViews row = new RowViews(setting, surface, property, follow, min, step, valueText, reader,
            slider, value, marker, target);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar seekBar) {
                if (mSession == null) return;
                dismissAsk(true);
                // Another drag's held-back write lands first, so the journal keeps its order.
                mSettle.begin(row);
                row.dragging = true;
                mSession.dragStarted(setting);
                if (setting.changesGlassLegibility()) {
                    mMeterDrags++;
                    mMeterHeld = false;
                    scheduleMeter();
                } else {
                    hideMeter();
                }
            }

            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser || mSession == null) return;
                // A drag moves its step along; a key press on the slider is a step of its own.
                int next = min + progress * step;
                if (setting == EditSession.Setting.BAR_ICON_SIZE) next = storedIconSize(next);
                if (row.stops && row.dragging && setting.settlesOnPause()) {
                    // A drag lands on the nearest tick; the thumb stands on it, and the write waits.
                    next = com.termux.app.look.TrmxBlurStops.dragged(progress);
                    int at = com.termux.app.look.TrmxBlurStops.progressOf(next);
                    if (progress != at) seekBar.setProgress(at);
                } else if (row.stops) {
                    // A drag or tap lands on the nearest tick, a key press one stop along; the thumb
                    // stands on the tick, and the same stop again writes nothing.
                    int now = row.reader.read();
                    next = row.dragging ? com.termux.app.look.TrmxBlurStops.dragged(progress)
                        : com.termux.app.look.TrmxBlurStops.stepped(now, progress);
                    int at = com.termux.app.look.TrmxBlurStops.progressOf(next);
                    if (progress != at) seekBar.setProgress(at);
                    if (next == now) return;
                }
                if (row.dragging && setting.settlesOnPause()) {
                    // A tick on what the row already shows changes nothing: a tap or a wiggle on the
                    // stop it started on must not write (a following surface would turn own).
                    if (next == (row.dragValue != null ? row.dragValue : row.reader.read())) return;
                    // The row follows the finger at once; what the value costs waits for a pause.
                    row.dragValue = next;
                    EditSliderRow.showRow(seekBar.getContext(), row.slider, row.value, row.stops, row.min,
                        row.step, row.valueText, next, true);
                    mSettle.tick(row, next);
                    return;
                }
                mSession.set(setting, next);
                if (setting.changesGlassLegibility()) scheduleMeter();
                // The look store's listener refreshes its own settings during a drag (it fires inside
                // the write, before the step is kept); a key press is a whole step, so the bar's Undo
                // refreshes here once it is kept, as the drag's lift does.
                if (!setting.writesLookStore() || !row.dragging) refresh();
            }

            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                endDrag(row);
                mKeepMeter = true;
                try {
                    refresh();
                } finally {
                    mKeepMeter = false;
                }
            }
        });
        if (target != null) {
            target.setOnClickListener(view -> {
                if (mSession == null || !follow.holdsOwn()) return;
                follow.followGlobal();
                refresh();
            });
        }
        return row;
    }

    /**
     * The one bar: Add, the selection's path, Undo, Revert and Done. Undo and
     * Revert work the one journal, so a widget moved, a look changed and (once their slices join)
     * a Dock key or a picture come back in the order they were made.
     */
    @NonNull
    private WidgetEditBar buildStrip(@NonNull Context context) {
        WidgetEditBar bar = WidgetEditBar.forEditMode(context, new WidgetEditBar.Actions() {
            @Override public void onAddWidget() {
                openAdd();
            }
            @Override public void onGridSize(@NonNull View chip) {
            }
            @Override public void onHelp() {
            }
            @Override public void onUndo() {
                mSettle.restart();
                EditJournal journal = mJournal;
                if (journal != null) journal.undo();
                refresh();
            }
            @Override public void onRevert() {
                mSettle.restart();
                EditJournal journal = mJournal;
                if (journal != null && journal.revertAsStep() == EditJournal.RevertResult.REFUSED) {
                    android.widget.Toast.makeText(mHost.context(), R.string.edit_mode_revert_refused,
                        android.widget.Toast.LENGTH_SHORT).show();
                }
                refresh();
            }
            @Override public void onDone() {
                leaveDone();
            }
            @Override public void onBack() {
                EditModeController.this.onBack();
            }
            @Override public void onPathSegment(@NonNull BarPath.Segment segment) {
                if (segment.last) openList();
                else if (segment.thingId != null) selectThing(segment.thingId, false, false);
            }
        }, sheetGlass());
        bar.setVisibility(View.VISIBLE);
        bar.syncLook();
        return bar;
    }

    // ---------------------------------------------------------------- things (one edit mode)

    /**
     * What edit mode needs for its things besides {@link Host} (a sub-interface: Host stands at its
     * method cap). A host that is not a ThingHost has no Add and no search in the list.
     */
    public interface ThingHost extends Host {
        /** A field of edit mode's is about to take the system keyboard (the list's search). */
        void onSystemImeRequested();

        /** The bar's Add, until the one Add sheet registers: what fits {@code selected} (null for nothing). */
        void openAdd(@Nullable Thing selected);
    }

    /**
     * The one Add sheet: opens on what fits {@code selected} (null for nothing), or, when
     * {@code replacing} names a thing, in replace mode for it (entries that fit its place, size and
     * row; the pick goes to its provider's {@link com.termux.app.things.AddTarget}).
     */
    public interface AddSheet {
        void open(@Nullable Thing selected, @Nullable String replacing);

        /** Back with the sheet up closes it and takes the press; false when it is not open. */
        default boolean back() {
            return false;
        }

        /** Edit mode is leaving: the sheet goes at once, whatever it held. */
        default void close() {
        }

        /** Arrange's shelf: the Dock entries as tiles, for the sheet; null where there is none. */
        @Nullable
        default View shelf(@NonNull Context context) {
            return null;
        }

        /** The shelf's tiles again, for the Dock in front now. */
        default void refreshShelf() {
        }

        /** The shelf's widgets drawn again where they stand; no tile is made anew. */
        default void refreshShelfPictures() {
        }

        /** Whether the shelf shows what a search found, and not its sections. */
        default boolean shelfSearching() {
            return false;
        }

        /** Empties the shelf's search: the whole list stands again. */
        default void clearShelfSearch() {
        }

        /** {@code told} runs when a search of the shelf begins or ends; null stops it. */
        default void onShelfSearching(@Nullable Runnable told) {
        }
    }

    /** Every surface's things; edit mode's own (the Global look, the Keyboard…) are always in it. */
    @NonNull private final ThingRegistry mThings = new ThingRegistry();
    @NonNull private final Selection mSelection = new Selection();
    /** Cards registered by thing id or by kind; kept across visits, built once per visit. */
    @NonNull private final java.util.Map<String, ThingCard> mThingCards = new java.util.HashMap<>();
    /** This visit's built cards, by the key they were registered under (or the thing's id). */
    @NonNull private final java.util.Map<String, View> mThingCardViews = new java.util.HashMap<>();
    @NonNull private final java.util.Map<String, ThingCard> mThingCardsBuilt = new java.util.HashMap<>();
    /** The card a thing has open now (not one of edit mode's own), and its view. */
    @Nullable private ThingCard mThingCardOpen;
    @Nullable private View mThingCardView;
    /** The bar's Done is what is closing edit mode (providers hear it through {@code leaving}). */
    private boolean mLeavingDone;
    /** The one Undo history of this visit; made on open, cleared on leave. */
    @Nullable private EditJournal mJournal;
    @Nullable private ThingTouchView mTouch;
    @Nullable private AddSheet mAddSheet;
    /** The list of everything, its rows and its search; made the first time it opens in a visit. */
    @Nullable private LinearLayout mList;
    @Nullable private LinearLayout mListRows;
    @Nullable private android.widget.EditText mListSearch;
    private boolean mListShown;
    private final Runnable mShowChanges = this::showChanges;
    /** The journal's steps changed: the bar's buttons follow once the edit that did it is over. */
    private final Runnable mStepsChanged = () -> {
        mMain.removeCallbacks(mShowChanges);
        mMain.post(mShowChanges);
    };
    private final ThingProvider mBuiltIn = new BuiltInThings();
    private final Runnable mThingsChanged = () -> {
        if (!isOpen()) return;
        refresh();
        // The board stands on the Dock's rect, which its things report after the Dock is laid out
        // (it grows as Arrange begins); place() moves nothing that stands where it should.
        if (isArranging()) place();
    };

    /**
     * Adds a surface's things. Registered once (the activity does it as the surface is made); while
     * edit mode is open the provider is attached at once.
     */
    public void registerProvider(@NonNull ThingProvider provider) {
        mThings.register(provider);
        if (provider instanceof DockBoard) ((DockBoard) provider).setFormListener(this::arrangeFormChanged);
        if (isOpen()) {
            provider.attach(mJournal);
            provider.listen(mThingsChanged);
        }
    }

    /**
     * The card for things with id {@code idOrKind}, or of that kind; null takes it away. A registered
     * card wins over edit mode's own (a slice replacing the Wallpaper card registers under
     * {@link ThingIds#WALLPAPER}) and over a provider's.
     */
    public void registerCard(@NonNull String idOrKind, @Nullable ThingCard card) {
        if (card == null) mThingCards.remove(idOrKind);
        else mThingCards.put(idOrKind, card);
    }

    /**
     * The Dock card's grid section, made by the Dock's things: built into edit mode's own Dock card
     * on the next visit, shown with it. Null goes back to the card's Dock editor row.
     */
    public void setDockSection(@Nullable ThingCard section) {
        mDockSection = section;
    }

    @Nullable private ThingCard mDockSection;
    private boolean mDockSectionShown;

    /**
     * Selects exactly {@code ids} (the newest last; ids no provider knows are left out), as a
     * provider does when a step of its own moved what is selected; empty clears the selection.
     */
    public void selectThings(@NonNull java.util.List<String> ids) {
        if (!isOpen()) return;
        java.util.List<String> known = new java.util.ArrayList<>();
        for (String id : ids) if (mThings.find(id) != null) known.add(id);
        if (known.equals(mSelection.ids())) return;
        if (known.isEmpty()) {
            selectThing(null, false, false);
            return;
        }
        mSelection.clear();
        for (int i = 0; i < known.size() - 1; i++) mSelection.add(known.get(i));
        selectThing(known.get(known.size() - 1), true, false);
    }

    /** A {@link EditSession.Keyed} choice as it stands (the Dock card's Form), or null where no card knows it. */
    @Nullable
    public String keyedChoice(@NonNull String key) {
        EditSession.Keyed keyed = paneSettings();
        Object value = keyed == null ? null : keyed.get(key);
        return value == null ? null : value.toString();
    }

    /** Changes a {@link EditSession.Keyed} choice as one step of the visit (Undo takes it back). */
    public void setKeyedChoice(@NonNull String key, @NonNull String value) {
        if (!isOpen() || mSession == null) return;
        mSession.setKeyedChoice(key, value);
        refresh();
    }

    /** Every provider registered now, in registration order: the Add sheet looks for the ones that take picks. */
    @NonNull
    public List<ThingProvider> providers() {
        return mThings.providers();
    }

    /** The provider that owns the thing {@code id}, or null. */
    @Nullable
    public ThingProvider providerOf(@Nullable String id) {
        return mThings.providerOf(id);
    }

    /** The one Add sheet; null goes back to the host's Add. */
    public void setAddSheet(@Nullable AddSheet sheet) {
        mAddSheet = sheet;
    }

    /** What is selected now; read only. */
    @NonNull
    public Selection selection() {
        return mSelection;
    }

    /** The newest selected thing's id, or null. */
    @Nullable
    public String selectedThing() {
        return mSelection.primary();
    }

    /**
     * Opens edit mode on thing {@code thingId} (selected, its card up), or for null on the thing a
     * door at rest opens ({@link EditModeDoor#thingAtRest}: Global from Home, the Workspace from a
     * Workspace). Already open, it only selects, and null keeps the selection. A thing no provider
     * knows opens on the place in front.
     */
    public void openOn(@Nullable String thingId) {
        boolean opening = !isOpen();
        if (opening && !build(null)) return;
        if (opening) takeFocusOffThePage();
        if (thingId != null) selectThing(thingId, false, true);
        else if (opening) selectThing(EditModeDoor.thingAtRest(placeThing().equals(ThingIds.HOME)), false, false);
        // Nothing it knows: the card of the place in front (Home on Home, Workspace on a Workspace).
        if (mSelection.isEmpty()) selectThing(placeThing(), false, false);
        refresh();
        if (opening) layOutNow();
        place();
    }

    /** A text field of the page under edit mode, as the Assistant's, hears no more: what is typed now is not for it. */
    private void takeFocusOffThePage() {
        View focused = mOverlay == null ? null : mOverlay.getRootView().findFocus();
        if (focused instanceof android.widget.EditText && !isUnder(focused, mOverlay)) focused.clearFocus();
    }

    /**
     * Gives a new overlay its size from the layer it stands in, ahead of the window's next layout: that layout is drawn
     * before {@link #place} could answer it, with the sheet at the top of the screen for one frame.
     */
    private void layOutNow() {
        FrameLayout overlay = mOverlay;
        if (overlay == null || !(overlay.getParent() instanceof View)) return;
        View layer = (View) overlay.getParent();
        int left = layer.getPaddingLeft();
        int top = layer.getPaddingTop();
        int width = layer.getWidth() - left - layer.getPaddingRight();
        int height = layer.getHeight() - top - layer.getPaddingBottom();
        if (width <= 0 || height <= 0) return;
        overlay.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        overlay.layout(left, top, left + width, top + height);
    }

    /** Selects {@code thingId} alone and raises its card, moving to the place it is edited on. */
    public void select(@NonNull String thingId) {
        if (!isOpen()) return;
        selectThing(thingId, false, true);
    }

    /**
     * Changes the selection: {@code id} alone, or added ({@code add}), or nothing for null; then
     * every provider shows it and the card follows. {@code move} goes to the place a thing is edited
     * on (a door, the list); a tap on the screen never moves it.
     */
    void selectThing(@Nullable String id, boolean add, boolean move) {
        if (!isOpen()) return;
        // Something is always selected while edit mode is up: nothing asked falls back to the place in front.
        if (id == null && !mTearingDown) id = placeThing();
        Thing chosen = mThings.find(id);
        if (id != null && chosen == null) return;
        boolean onLayout = board() != null && standsOnBoard(chosen, mCardTab[Card.BAR.ordinal()]);
        if (onLayout) {
            mCardTab[Card.BAR.ordinal()] = DOCK_LAYOUT_TAB;
            beginArrange();
        } else {
            endArrange();
        }
        if (id == null) mSelection.clear();
        else if (add) mSelection.add(id);
        else mSelection.select(id);
        hideList();
        for (ThingProvider provider : mThings.providers()) provider.selectionChanged(mSelection);
        showCardFor(mSelection.primary(), move);
        refresh();
    }

    /**
     * A tap on the miniature that no thing claimed: the surface under it is selected. Nothing goes
     * where a tap would pick what is not the page's: Edit Dock, or under the palette's preview.
     */
    private void miniatureTapped(float rawX, float rawY) {
        if (!isOpen() || mArranging || mSelection.covered()) return;
        MiniatureMapper map = mapper();
        tapSurface(surfaceAt(map.toDesktopX(rawX), map.toDesktopY(rawY)));
    }

    /** The surface at a desktop point that no thing claims: a pane's Workspace, Home, else the wallpaper. */
    @NonNull
    private String surfaceAt(float x, float y) {
        if (!(mHost instanceof OutlineHost)) return ThingIds.WALLPAPER;
        OutlineHost host = (OutlineHost) mHost;
        if (mHost instanceof PanesHost && paneSettings() != null) {
            for (EditOutlines.Pane pane : host.panesOnScreen()) {
                if (contains(pane.box, x, y)) return ThingIds.WORKSPACE;
            }
        }
        EditOutlines.Box home = host.homeOnScreen();
        return home != null && contains(home, x, y) ? ThingIds.HOME : ThingIds.WALLPAPER;
    }

    private static boolean contains(@NonNull EditOutlines.Box box, float x, float y) {
        return x >= box.left && x < box.right && y >= box.top && y < box.bottom;
    }

    /** A tap on a surface selects it, in one tap whatever was selected. */
    @androidx.annotation.VisibleForTesting
    void tapSurface(@NonNull String thing) {
        if (!isOpen()) return;
        if (mListShown) hideList();
        selectThing(thing, false, false);
    }

    /**
     * What the Add sheet opens for: the selected thing, else the thing of the card that is up. A
     * selected thing no provider lists now (a Dock row or item the Dock has since redrawn) still
     * says which section fits, by its id.
     */
    @Nullable
    private Thing addContext() {
        String id = addContextId(mSelection.primary(), mOpenCard);
        if (id == null) return null;
        Thing found = mThings.find(id);
        return found != null ? found : new Thing(id, id, null, id, null);
    }

    /** The thing id the Add sheet opens for: the selection's, else that of the card up; null for neither. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    static String addContextId(@Nullable String primary, @Nullable Card open) {
        if (primary != null) return primary;
        return open == null ? null : EditModeDoor.thingOf(open);
    }

    /** The Add sheet, or the host's Add until it registers. */
    @androidx.annotation.VisibleForTesting
    void openAdd() {
        Thing selected = addContext();
        if (mAddSheet != null) mAddSheet.open(selected, null);
        else if (mHost instanceof ThingHost) ((ThingHost) mHost).openAdd(selected);
    }

    /**
     * Opens the Add sheet aimed at {@code thingId}: its owner takes what is picked before the
     * others. Does nothing until the one Add sheet registers.
     */
    public void openAddAimedAt(@NonNull String thingId) {
        if (mAddSheet == null) return;
        mAddSheet.open(mThings.find(thingId), null);
    }

    /**
     * A card's replace glyph: opens the Add sheet in replace mode for {@code thingId}. Does nothing
     * until the one Add sheet registers.
     */
    public void openAddReplacing(@NonNull String thingId) {
        if (mAddSheet == null) return;
        mAddSheet.open(mThings.find(thingId), thingId);
    }

    // ---------------------------------------------------------------- Arrange: the Dock as a board

    /** Whether Arrange stands: the Dock at full size under the bar as the board, the shelf or a Dock thing's card. */
    private boolean mArranging;
    /**
     * Edit Dock: the bar holds the Home | Terminal | Display switch,
     * the Dock stands at the bottom, and the sheet between them holds what the Dock can take, or the
     * card of what is selected on it.
     */
    @Nullable private EditCardTabs mLayoutSwitch;
    /** "Same as Terminal": the sheet's first row on Display's layout, and its switch. */
    @Nullable private LinearLayout mLinkRow;
    @Nullable private com.google.android.material.materialswitch.MaterialSwitch mLinkSwitch;
    /** Where the Dock puts the rows that end the Layout tab ({@link DockBoard#layoutFooter}). */
    @Nullable private FrameLayout mLayoutFooter;
    @Nullable private FrameLayout mBinView;
    /** Dresses the bin for the finger over it (true) or not. */
    @Nullable private java.util.function.Consumer<Boolean> mBinOver;
    @Nullable private LinearLayout mShelfCard;
    @Nullable private FrameLayout mArrangeStrip;
    @Nullable private ScrollView mShelfScroll;
    /** The selected item's form stands open over the shelf: the strip takes the column, the shelf is put away. */
    private boolean mItemFormShown;
    /** The most of the column under the board the strip takes; the shelf keeps the rest. */
    private static final float STRIP_MOST_SHARE = 0.5f;
    private final int[] mDockRect = new int[4];
    @NonNull private final android.graphics.RectF mBinRect = new android.graphics.RectF();
    /** The free cells and the Dock the shelf was last filled for, so it is refilled only on a change. */
    private int mShelfFor = Integer.MIN_VALUE;
    /** The {@link DockBoard#picturesKey} the shelf's widgets were last drawn for. */
    private int mPicturesFor;

    /** The Dock's board among the providers, or null while no Dock is registered. */
    @Nullable
    private DockBoard board() {
        for (ThingProvider provider : mThings.providers()) {
            if (provider instanceof DockBoard) return (DockBoard) provider;
        }
        return null;
    }

    /** Whether Arrange stands now. */
    public boolean isArranging() {
        return mArranging;
    }

    /**
     * Opens the Dock card on its Layout tab, the one place the Dock is laid out (every door into
     * Dock editing comes here): edit mode opens if it is not up, the board takes the miniature's
     * place and the table stands in the sheet.
     */
    public void openDockLayout() {
        boolean opens = !isOpen();
        if (opens && !build(null)) return;
        // No Dock to lay out: its card as it stands, on Appearance.
        if (board() != null) mCardTab[Card.BAR.ordinal()] = DOCK_LAYOUT_TAB;
        selectThing(ThingIds.DOCK, false, true);
        if (opens) mBoardIsTheDoor = mArranging;
        refresh();
        if (opens) layOutNow();
        place();
    }

    /** The board stands: the Dock's overlay draws it, a carry hands its bin to the bar's place. */
    private void beginArrange() {
        DockBoard board = board();
        if (mArranging || board == null || !isOpen()) return;
        // Nothing under the palette can be picked, and its button is not here to put it down.
        putPaletteDown();
        mArranging = true;
        // The board takes the miniature's place: a sheet still on its way is at its height.
        mRise.set(mRise.raised());
        mGlideNext = true;
        mShelfFor = Integer.MIN_VALUE;
        // A search is of one visit: words left from the last would hide the list.
        if (mAddSheet != null) mAddSheet.clearShelfSearch();
        if (mListShown) hideList();
        board.arrange(true, mBin);
    }

    /** The Layout tab is left (another thing picked, the Appearance tab, leaving): the board goes, the miniature comes back. */
    private void endArrange() {
        if (!mArranging) return;
        mArranging = false;
        mBoardIsTheDoor = false;
        mGlideNext = true;
        showBin(false);
        DockBoard board = board();
        if (board != null) board.arrange(false, null);
        if (mShelfCard != null) setVisible(mShelfCard, false);
    }

    /** Edit Dock, in {@link #mCardTab}'s slot for the Dock's card (0 the card itself). */
    private static final int DOCK_LAYOUT_TAB = 1;

    /** The Layout head's switch: Home's layout, then a Workspace's with a terminal, then with a Display. */
    private static final int SWITCH_HOME = 0;
    private static final int SWITCH_TERMINAL = 1;
    private static final int SWITCH_DISPLAY = 2;
    private static final int SWITCH_ASSISTANT = 3;

    /**
     * Whether picking {@code chosen} stands the Layout tab's board: a Dock row or item, worked on at
     * full size, always; the Dock itself while its card is on Layout ({@code dockTab}); anything else
     * leaves it. In Arrange the Dock's own parent reads as the Dock ({@link #placeThing}), so the Dock
     * is told apart by its id, never by its parent.
     */
    static boolean standsOnBoard(@Nullable Thing chosen, int dockTab) {
        if (chosen == null) return false;
        if (ThingIds.DOCK.equals(chosen.id)) return dockTab == DOCK_LAYOUT_TAB;
        return ThingIds.DOCK.equals(chosen.parentId);
    }

    /** Arrange's pose for the Dock as it is laid out now, or null while it has no rect (a rail). */
    @Nullable
    private MiniatureGeometry.Pose boardPose(@NonNull MiniatureGeometry.Room room) {
        DockBoard board = board();
        if (board == null || !board.dockRect(mDockRect)) return null;
        // The shell's own px: the Dock's rect on screen at full size, from the shell's unscaled corner.
        return MiniatureGeometry.board(room, mDockRect[0] - mShellAt[0], mDockRect[1] - mShellAt[1],
            mDockRect[2] - mShellAt[0], mDockRect[3] - mShellAt[1]);
    }

    /** The Dock editor's form card, built once for Arrange; its view is kept with the thing cards'. */
    @Nullable private ThingCard mFormImpl;
    private static final String FORM_KEY = "arrange-form";

    /** The Dock editor's form came up or went away in Arrange: the sheet shows it, or the shelf again. */
    private void arrangeFormChanged() {
        if (!isOpen() || !mArranging) return;
        // Whatever of the Dock is selected (the Dock, a row, an item): the form takes the sheet's
        // place, and the strip and shelf come back with it gone.
        showCardFor(mSelection.primary(), false);
    }

    /** A form or question the Dock editor asks while Arrange stands, in the sheet's place; false when none is up. */
    private boolean showArrangeForm() {
        DockBoard board = board();
        FrameLayout overlay = mOverlay;
        Thing dock = mThings.find(ThingIds.DOCK);
        if (board == null || overlay == null || dock == null || !board.formOpen()) return false;
        if (mFormImpl == null) mFormImpl = board.formCard();
        ThingCard card = mFormImpl;
        if (card == null) return false;
        View view = mThingCardViews.get(FORM_KEY);
        if (view == null) {
            ScrollView panel = scrollPanel(mHost.context());
            panel.addView(card.build(mHost.context(), dock));
            overlay.addView(panel, overlay.indexOfChild(mMeter), cardParams());
            mThingCardViews.put(FORM_KEY, panel);
            view = panel;
        }
        mThingCardOpen = card;
        mThingCardView = view;
        setVisible(view, true);
        card.shown(dock);
        refresh();
        place();
        return true;
    }

    /**
     * The column under the board: the strip (the hint, or the selected row's or item's card), the
     * shelf's heading, then the shelf, which scrolls and takes what is left.
     */
    private void showShelf() {
        hideCards();
        if (mOverlay == null || showArrangeForm()) return;
        ensureShelfCard();
        if (mShelfCard != null) setVisible(mShelfCard, true);
        showItemForm();
        refreshStripHint();
        refresh();
        place();
    }

    /** A Dock row's or item's card in Arrange: in the strip's place, the shelf under it. */
    private void showStripCard(@NonNull ThingCard card, @NonNull Thing thing, @NonNull String key) {
        hideCards();
        if (mOverlay == null || showArrangeForm()) return;
        ensureShelfCard();
        FrameLayout strip = mArrangeStrip;
        if (strip == null || mShelfCard == null) return;
        View view = mThingCardViews.get(key);
        if (view == null || mThingCardsBuilt.get(key) != card || view.getParent() != strip) {
            if (view != null) {
                look().forget(view);
                if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
            }
            view = card.build(mHost.context(), thing);
            strip.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            mThingCardViews.put(key, view);
            mThingCardsBuilt.put(key, card);
        }
        setVisible(mShelfCard, true);
        mThingCardOpen = card;
        mThingCardView = view;
        setVisible(view, true);
        card.shown(thing);
        showItemForm();
        refreshStripHint();
        refresh();
        place();
    }

    /**
     * What stands under the board: the table; the picked item's card alone while an item is
     * picked; or a sub-page (Tap, Swipe up), the table alone under a back
     * arrow, its tiles filling the item's slot. They swap with no motion.
     */
    private void showItemForm() {
        DockBoard board = board();
        boolean open = mArranging && board != null && board.itemFormOpen();
        String sub = mArranging && board != null ? board.subPage() : null;
        if (open == mItemFormShown && java.util.Objects.equals(sub, mSubShown)) return;
        boolean subChanged = !java.util.Objects.equals(sub, mSubShown);
        mItemFormShown = open;
        mSubShown = sub;
        if (mSubHead != null) mSubHead.setVisibility(sub != null ? View.VISIBLE : View.GONE);
        if (mSubTitle != null && sub != null) mSubTitle.setText(sub);
        refreshStripHint();
        refreshShelfRoom();
        // What was looked for to fill Tap or Swipe up is not what the whole list is looked through for.
        if (subChanged && mAddSheet != null) mAddSheet.clearShelfSearch();
        refreshLayoutFooter();
        if (subChanged) {
            // The table offers the sub-page's tiles, from its top; and its own again afterwards.
            if (mAddSheet != null) mAddSheet.refreshShelf();
            if (mShelfScroll != null) mShelfScroll.scrollTo(0, 0);
        }
        if (mShelfCard != null) mShelfCard.requestLayout();
    }

    /**
     * What ends the list stands under the whole list alone: among what a search found, or under
     * nothing found, Reset this Dock reads as the way to clear the search.
     */
    private void refreshLayoutFooter() {
        if (mLayoutFooter == null) return;
        setVisible(mLayoutFooter, mSubShown == null && (mAddSheet == null || !mAddSheet.shelfSearching()));
    }

    /** The list stands unless a card has its place, this Dock is Terminal's, or it is on its side. */
    private void refreshShelfRoom() {
        if (mShelfScroll != null) {
            setVisible(mShelfScroll, !mRailShown && (mSubShown != null || (!mItemFormShown && !mLinkedShown)));
        }
    }

    /** The Dock stands on its side, where nothing is arranged, and the words that say so. */
    private boolean mRailShown;
    @Nullable private TextView mRailNote;

    /** A sentence that stands where the list was, hidden until it is true. */
    @NonNull
    private TextView sheetNote(@NonNull Context context, int words) {
        TextView note = text(context, words, 14, com.google.android.material.R.attr.colorOnSurfaceVariant);
        note.setSingleLine(false);
        note.setMaxLines(Integer.MAX_VALUE);
        note.setEllipsize(null);
        note.setVisibility(View.GONE);
        return note;
    }

    /** Whether the Dock in front is Terminal's, shared ("Same as Terminal" is on), and the words that say so. */
    private boolean mLinkedShown;
    @Nullable private TextView mLinkNote;

    /** The sub-page shown now, by its title; null with none. */
    @Nullable private String mSubShown;
    @Nullable private LinearLayout mSubHead;
    @Nullable private View mSubBack;

    /** A sub-page's back arrow, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View subPageBack() {
        return mSubBack;
    }
    @Nullable private TextView mSubTitle;
    @Nullable private ScrollView mStripScroll;

    /** The strip stands only while a card is in it: with nothing selected the table comes straight under the board. */
    private void refreshStripHint() {
        FrameLayout strip = mArrangeStrip;
        ScrollView scroll = mStripScroll;
        if (strip == null || scroll == null) return;
        View card = mThingCardView;
        boolean shown = card != null && card.getParent() == strip && card.getVisibility() == View.VISIBLE;
        setVisible(scroll, shown && mSubShown == null);
    }

    /** Builds the column under the board once: the strip in one inset panel, the heading, the shelf. */
    private void ensureShelfCard() {
        FrameLayout overlay = mOverlay;
        if (mShelfCard != null || overlay == null) return;
        Context context = mHost.context();
        float density = context.getResources().getDisplayMetrics().density;
        int gap = dp(GAP_DP);
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        // Solid, as every card.
        look().track(column, dp(CARD_RADIUS_DP));
        column.setClickable(true);
        column.setPadding(dp(16), dp(12), dp(16), 0);
        LinearLayout link = new LinearLayout(context);
        link.setOrientation(LinearLayout.VERTICAL);
        mLinkSwitch = addSwitchRow(context, link, R.string.dock_board_link, on -> {
            DockBoard board = mArranging ? board() : null;
            if (board != null) board.tapLink();
        });
        // On, there is nothing of its own to add to: the sentence stands where the list was.
        mLinkNote = sheetNote(context, R.string.dock_board_linked);
        link.addView(mLinkNote);
        mRailNote = sheetNote(context, R.string.dock_board_railed);
        mRailNote.setPadding(gap, gap, gap, gap);
        column.addView(mRailNote);
        link.setPadding(gap, 0, gap, gap / 2);
        link.setVisibility(View.GONE);
        column.addView(link);
        mLinkRow = link;
        // The strip takes at most its share of the column; a taller card scrolls inside it.
        ScrollView stripScroll = new ScrollView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                    float share = mItemFormShown ? 1f : STRIP_MOST_SHARE;
                    heightMeasureSpec = MeasureSpec.makeMeasureSpec(
                        Math.round(MeasureSpec.getSize(heightMeasureSpec) * share), MeasureSpec.AT_MOST);
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            }
        };
        stripScroll.setVerticalScrollBarEnabled(false);
        FrameLayout strip = new FrameLayout(context);
        stripScroll.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        // A sub-page's head (Tap, Swipe up): the editor's back arrow, then its title.
        LinearLayout subHead = new LinearLayout(context);
        subHead.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageButton subBack = glyphButton(context, R.drawable.ic_category_back_arrow,
            R.string.edit_mode_back, view -> {
                DockBoard open = board();
                if (open != null) open.closeSubPage();
            });
        subBack.setImageTintList(ColorStateList.valueOf(com.termux.app.surfaces.EditSurfaceLook.ink(context)));
        subHead.addView(subBack);
        mSubBack = subBack;
        TextView subTitle = text(context, R.string.edit_mode_back, 17,
            com.google.android.material.R.attr.colorOnSurface);
        subTitle.setPadding(gap / 2, 0, gap, 0);
        subHead.addView(subTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        subHead.setVisibility(View.GONE);
        column.addView(subHead);
        mSubHead = subHead;
        mSubTitle = subTitle;
        column.addView(stripScroll);
        mStripScroll = stripScroll;
        ScrollView shelfScroll = new ScrollView(context);
        shelfScroll.setVerticalScrollBarEnabled(false);
        shelfScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        shelfScroll.setVerticalFadingEdgeEnabled(true);
        shelfScroll.setFadingEdgeLength(gap);
        // The table, then what ends the page: the offer of the extra keys, and Reset this Dock.
        LinearLayout table = new LinearLayout(context);
        table.setOrientation(LinearLayout.VERTICAL);
        View shelf = mAddSheet == null ? null : mAddSheet.shelf(context);
        if (shelf != null) {
            shelf.setPadding(gap, gap / 2, gap, 0);
            table.addView(shelf, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        FrameLayout footer = new FrameLayout(context);
        footer.setPadding(gap, 0, gap, 3 * gap);
        table.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mLayoutFooter = footer;
        if (mAddSheet != null) mAddSheet.onShelfSearching(this::refreshLayoutFooter);
        shelfScroll.addView(table, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        column.addView(shelfScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mShelfScroll = shelfScroll;
        overlay.addView(column, overlay.indexOfChild(mMeter), cardParams());
        mShelfCard = column;
        mArrangeStrip = strip;
        mShelfFor = Integer.MIN_VALUE;
    }

    /**
     * The head's switch and link, the strip's hint, and the
     * table's tiles when the Dock they were made for changed. Each is set only when it changed.
     */
    private void refreshBoard(@NonNull Context context) {
        DockBoard board = mArranging ? board() : null;
        if (board == null) return;
        int free = board.freeRoom();
        int total = board.totalRoom();
        int front = mHost instanceof PlaceHost ? ((PlaceHost) mHost).frontPlace() : EditPlaces.HOME;
        EditCardTabs layouts = mLayoutSwitch;
        int layout = onAssistant() && layouts != null && layouts.count() > SWITCH_ASSISTANT ? SWITCH_ASSISTANT
            : front == EditPlaces.HOME ? SWITCH_HOME
            : board.workspaceLayout() == DockBoard.LAYOUT_DISPLAY ? SWITCH_DISPLAY : SWITCH_TERMINAL;
        if (layouts != null && layouts.selected() != layout) layouts.select(layout);
        mRailShown = board.railed();
        if (mRailNote != null) setVisible(mRailNote, mRailShown);
        int link = mRailShown ? DockBoard.LINK_NONE : board.linkState();
        if (mLinkRow != null) mLinkRow.setVisibility(link == DockBoard.LINK_NONE || mItemFormShown || mSubShown != null
            ? View.GONE : View.VISIBLE);
        if (mLinkSwitch != null && mLinkSwitch.isChecked() != (link == DockBoard.LINK_ON)) {
            boolean setting = mSettingSwitch;
            mSettingSwitch = true;
            mLinkSwitch.setChecked(link == DockBoard.LINK_ON);
            mSettingSwitch = setting;
        }
        mLinkedShown = link == DockBoard.LINK_ON;
        if (mLinkNote != null) setVisible(mLinkNote, mLinkedShown);
        refreshShelfRoom();
        refreshStripHint();
        if (mLayoutFooter != null) board.layoutFooter(mLayoutFooter);
        int shelfFor = ((free * 31 + total) * 7 + (board.typingShown() ? 1 : 0) + 2 * (onAssistant() ? EditPlaces.ASSISTANT : front)) * 128 + board.standingKey();
        if (mShelfCard != null && mShelfCard.getVisibility() == View.VISIBLE && shelfFor != mShelfFor
            && mAddSheet != null) {
            mShelfFor = shelfFor;
            mPicturesFor = board.picturesKey();
            mAddSheet.refreshShelf();
        } else if (mAddSheet != null && board.picturesKey() != mPicturesFor) {
            mPicturesFor = board.picturesKey();
            mAddSheet.refreshShelfPictures();
        }
    }

    /**
     * Which Dock Edit Dock shows, in the bar's middle: Home's, a Workspace's with a terminal in front,
     * its with a Linux app or desktop on either Display, or the Assistant's while it has a page. Null on a
     * host with no places.
     */
    @Nullable
    private EditCardTabs buildLayoutSwitch(@NonNull Context context) {
        if (!(mHost instanceof PlaceHost)) return null;
        CharSequence[] labels = {context.getString(R.string.dock_board_home),
            context.getString(R.string.dock_board_terminal), context.getString(R.string.dock_board_display)};
        if (((PlaceHost) mHost).hasAssistant()) {
            labels = java.util.Arrays.copyOf(labels, labels.length + 1);
            labels[SWITCH_ASSISTANT] = context.getString(R.string.dock_editor_assistant);
        }
        EditCardTabs layouts = EditCardTabs.buildOnStage(context, labels, SWITCH_HOME, index -> {
            if (index == SWITCH_HOME || index == SWITCH_ASSISTANT) {
                showPlace(index == SWITCH_HOME ? EditPlaces.HOME : EditPlaces.ASSISTANT);
                return;
            }
            DockBoard board = mArranging ? board() : null;
            if (board != null) {
                board.chooseWorkspaceLayout(index == SWITCH_DISPLAY
                    ? DockBoard.LAYOUT_DISPLAY : DockBoard.LAYOUT_TERMINAL);
            }
            showWorkspace();
            refresh();
        });
        layouts.row().setPadding(dp(4), 0, dp(4), 0);
        if (layouts.count() > SWITCH_ASSISTANT) layouts.shareByWords();
        return layouts;
    }

    /** A row's words in the ink, set later. */
    @NonNull
    private TextView blank(@NonNull Context context) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        view.setTextColor(com.termux.app.surfaces.EditSurfaceLook.ink(context));
        view.setSingleLine(true);
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return view;
    }

    /** The bin: a strip at the sheet's end, beside the Dock, in the error role while the finger is over it. */
    @NonNull
    private FrameLayout buildBin(@NonNull Context context) {
        FrameLayout bin = new FrameLayout(context);
        int error = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, 0xFFB3261E);
        int onError = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnError, 0xFFFFFFFF);
        TextView words = blank(context);
        words.setText(R.string.dock_board_drop_bin);
        words.setGravity(Gravity.CENTER_VERTICAL);
        words.setCompoundDrawablePadding(dp(8));
        android.graphics.drawable.Drawable glyph = context.getDrawable(R.drawable.ic_rl_delete);
        if (glyph != null) glyph.setBounds(0, 0, dp(22), dp(22));
        words.setCompoundDrawablesRelative(glyph, null, null, null);
        words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bin.addView(words, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        bin.setContentDescription(context.getString(R.string.dock_board_drop_bin));
        mBinOver = over -> {
            int ink = over ? onError : error;
            bin.setBackground(com.termux.app.surfaces.EditSurfaceLook.removeStrip(context, error, over,
                dp(CARD_RADIUS_DP - BIN_INSET_DP)));
            words.setTextColor(ink);
            words.setCompoundDrawableTintList(ColorStateList.valueOf(ink));
        };
        mBinOver.accept(false);
        return bin;
    }

    /** The bin's strip: its height, and how far in from the sheet's edges it stands, dp. */
    private static final int BIN_STRIP_DP = 72;
    private static final int BIN_INSET_DP = 10;
    /** The list under the bin while something is carried. */
    private static final float SHELF_BEHIND_BIN = 0.2f;

    /** The bin stands over the sheet's end while carrying ({@code shown}), the list behind it dimmed, and goes. */
    private void showBin(boolean shown) {
        if (mBinView != null) setVisible(mBinView, shown);
        if (mShelfScroll != null) mShelfScroll.setAlpha(shown ? SHELF_BEHIND_BIN : 1f);
        if (!shown && mGhostView != null) setVisible(mGhostView, false);
        if (!shown) mGhostOverBin = false;
        if (!shown && mBinOver != null) mBinOver.accept(false);
    }

    /** What the Dock's overlay hands its carries to in Arrange. */
    private final DockBoard.Bin mBin = new DockBoard.Bin() {
        @Override public void onCarry(boolean carrying) {
            showBin(carrying && mArranging);
        }
        @Override public void onGhostPicture(@Nullable android.graphics.Bitmap picture) {
            mGhostPicture = picture;
            TextView ghost = mGhostView;
            if (ghost != null) dressGhost(ghost);
        }

        @Nullable @Override public android.graphics.RectF binRect() {
            View sheet = mShelfCard;
            if (sheet == null || sheet.getWidth() <= 0) return null;
            sheet.getLocationOnScreen(mBinAt);
            // The strip says it, the whole sheet takes it: a quick drag up does not shoot past. On screen,
            // carried into the desktop's px through the one mapper.
            MiniatureMapper map = mapper();
            mBinRect.set(map.toDesktopX(mBinAt[0]), map.toDesktopY(mBinAt[1]),
                map.toDesktopX(mBinAt[0] + sheet.getWidth()), map.toDesktopY(mBinAt[1] + sheet.getHeight()));
            return new android.graphics.RectF(mBinRect);
        }

        @Override public void onGhost(@Nullable android.graphics.RectF screen, @NonNull String label, boolean refused) {
            placeGhost(screen, label, refused);
        }

        @Override public void onWords(@Nullable String words) {
            mGhostWords = words;
            placeWords();
        }

        @Override public void onBinHover(boolean over) {
            if (mBinOver != null) mBinOver.accept(over);
            mGhostOverBin = over;
            if (mGhostView != null) fadeGhost(mGhostView, true);
        }
    };
    private final int[] mBinAt = new int[2];

    /** The carried item, above the stage: the Dock's own drawing is under it and ends at the board's hole. */
    @Nullable private TextView mGhostView;
    private final int[] mGhostAt = new int[2];

    /** Stands the carried item's pill at {@code screen} (screen px), or takes it away for null. */
    private void placeGhost(@Nullable android.graphics.RectF screen, @NonNull String label, boolean refused) {
        FrameLayout overlay = mOverlay;
        if (overlay == null) return;
        if (screen == null || !mArranging) {
            if (mGhostView != null) setVisible(mGhostView, false);
            mGhostWords = null;
            placeWords();
            return;
        }
        if (mGhostView == null) {
            Context context = mHost.context();
            TextView ghost = new TextView(context);
            ghost.setSingleLine(true);
            ghost.setGravity(Gravity.CENTER);
            // Nothing stands behind the carried item: its picture, or its name in the ink, rides alone.
            ghost.setTextColor(com.termux.app.surfaces.EditSurfaceLook.ink(context));
            ghost.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            overlay.addView(ghost, new FrameLayout.LayoutParams(1, 1));
            mGhostView = ghost;
            mGhostDressedSet = false;
        }
        TextView ghost = mGhostView;
        dressGhost(ghost);
        int width = Math.max(1, Math.round(screen.width()));
        int height = Math.max(1, Math.round(screen.height()));
        ViewGroup.LayoutParams params = ghost.getLayoutParams();
        if (params.width != width || params.height != height) {
            params.width = width;
            params.height = height;
            ghost.setLayoutParams(params);
        }
        // The item's own picture where the Dock gave one; its name on a pill only where it did not.
        String shown = mGhostPicture != null ? "" : label;
        if (!shown.contentEquals(ghost.getText())) ghost.setText(shown);
        overlay.getLocationOnScreen(mGhostAt);
        ghost.setTranslationX(screen.left - mGhostAt[0] - ghost.getLeft());
        ghost.setTranslationY(screen.top - mGhostAt[1] - ghost.getTop());
        mGhostRefused = refused;
        boolean stood = ghost.getVisibility() == View.VISIBLE;
        setVisible(ghost, true);
        fadeGhost(ghost, stood);
        placeWords();
    }

    private boolean mGhostRefused;
    private boolean mGhostOverBin;
    private float mGhostAlpha = 1f;
    private static final long GHOST_FADE_MS = 120L;

    /** The ghost goes into the bin while the finger is over it, off the bin's words, and pales where it cannot land. */
    private void fadeGhost(@NonNull View ghost, boolean eased) {
        float alpha = mGhostOverBin ? 0f : mGhostRefused ? 0.6f : 1f;
        if (alpha == mGhostAlpha && eased) return;
        mGhostAlpha = alpha;
        ghost.animate().cancel();
        if (eased) ghost.animate().alpha(alpha).setDuration(GHOST_FADE_MS).start();
        else ghost.setAlpha(alpha);
    }

    /** The carried item's picture from the Dock (its owner recycles it after letting go here), or null. */
    @Nullable private android.graphics.Bitmap mGhostPicture;
    @Nullable private android.graphics.Bitmap mGhostDressed;
    private boolean mGhostDressedSet;

    /** The ghost wears the item's picture (the carry lifts it above the finger), or nothing when there is none. */
    private void dressGhost(@NonNull TextView ghost) {
        if (mGhostDressedSet && mGhostDressed == mGhostPicture) return;
        mGhostDressedSet = true;
        mGhostDressed = mGhostPicture;
        Context context = mHost.context();
        if (mGhostPicture != null) {
            ghost.setBackground(new android.graphics.drawable.BitmapDrawable(context.getResources(), mGhostPicture));
            ghost.setText("");
        } else {
            ghost.setBackground(null);
        }
    }

    /** The refusal said above the stage while carrying, and the words it holds. */
    @Nullable private TextView mWordsView;
    @Nullable private String mGhostWords;

    /**
     * Stands the refusal's words above the ghost (below it when the top has no room), or takes them away.
     * What is carried from the list has no ghost here: its words stand at the sheet's end, beside the Dock.
     */
    private void placeWords() {
        FrameLayout overlay = mOverlay;
        TextView ghost = mGhostView;
        String words = mGhostWords;
        if (ghost != null && ghost.getVisibility() != View.VISIBLE) ghost = null;
        View sheet = mShelfCard;
        boolean show = overlay != null && words != null && (ghost != null || (mArranging && sheet != null));
        if (!show) {
            if (mWordsView != null) setVisible(mWordsView, false);
            return;
        }
        if (mWordsView == null) {
            Context context = mHost.context();
            TextView view = new TextView(context);
            view.setSingleLine(true);
            view.setGravity(Gravity.CENTER);
            view.setTextSize(12f);
            view.setTextColor(com.termux.app.surfaces.EditSurfaceLook.ink(context));
            view.setBackground(com.termux.app.surfaces.EditSurfaceLook.raisedPill(context, false, dp(CARD_RADIUS_DP)));
            view.setPadding(dp(12), 0, dp(12), 0);
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            overlay.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));
            mWordsView = view;
        }
        TextView view = mWordsView;
        if (!words.contentEquals(view.getText())) view.setText(words);
        int height = dp(32);
        view.measure(View.MeasureSpec.makeMeasureSpec(overlay.getWidth(), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        float ghostTop = ghost != null ? ghost.getTop() + ghost.getTranslationY()
            : sheet.getBottom() + sheet.getTranslationY();
        float centre = ghost != null
            ? ghost.getLeft() + ghost.getTranslationX() + ghost.getLayoutParams().width / 2f
            : (sheet.getLeft() + sheet.getRight()) / 2f;
        float width = view.getMeasuredWidth();
        float left = Math.max(0f, Math.min(overlay.getWidth() - width, centre - width / 2f));
        float top = ghostTop - dp(8) - height;
        if (top < 0f && ghost != null) top = ghostTop + ghost.getLayoutParams().height + dp(8);
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params.width != view.getMeasuredWidth()) {
            params.width = view.getMeasuredWidth();
            view.setLayoutParams(params);
        }
        view.setTranslationX(left - view.getLeft());
        view.setTranslationY(top - view.getTop());
        setVisible(view, true);
    }

    /** The refusal's pill above the stage, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View wordsView() {
        return mWordsView;
    }

    /** The carried item's pill, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View ghostView() {
        return mGhostView;
    }

    /** The ground round the miniature, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View stageView() {
        return mStage;
    }

    /** The bin as it stands, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View binView() {
        return mBinView;
    }

    /** The bar's bin hook, for a test. */
    @androidx.annotation.VisibleForTesting
    @NonNull
    DockBoard.Bin bin() {
        return mBin;
    }

    /** Edit Dock's Home | Terminal | Display switch, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    EditCardTabs layoutSwitch() {
        return mLayoutSwitch;
    }

    /** Edit Dock's "Same as Terminal" row, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View linkRow() {
        return mLinkRow;
    }

    private boolean onAssistant() {
        return mHost instanceof PlaceHost && ((PlaceHost) mHost).frontPage() == EditPlaces.ASSISTANT;
    }

    /** The place in front as a thing: Home or the Workspace. */
    @NonNull
    private String placeThing() {
        // In Arrange nothing selected is the Dock itself: its shelf stands in the sheet.
        if (mArranging) return ThingIds.DOCK;
        return !(mHost instanceof PlaceHost) || ((PlaceHost) mHost).frontPlace() == EditPlaces.HOME
            ? ThingIds.HOME : ThingIds.WORKSPACE;
    }

    /** The card a thing shows: a registered one (by id, then kind), else its provider's; null for edit mode's own or none. */
    @Nullable
    private ThingCard thingCardFor(@NonNull Thing thing) {
        ThingCard card = mThingCards.get(thing.id);
        if (card == null) card = mThingCards.get(thing.kind);
        if (card != null) return card;
        if (EditModeDoor.cardOfThing(thing.id) != null) return null;
        ThingProvider provider = mThings.providerOf(thing.id);
        card = provider == null ? null : provider.card(thing);
        return card != null ? card : new PlaceholderCard();
    }

    /** Raises the card for {@code id} (edit mode's own, or the thing's), or puts every card down for null. */
    private void showCardFor(@Nullable String id, boolean move) {
        if (mArranging && ThingIds.DOCK.equals(id)) {
            showShelf();
            return;
        }
        Thing thing = mThings.find(id);
        if (thing == null) {
            hideCards();
            return;
        }
        ThingCard card = thingCardFor(thing);
        Card own = card == null ? EditModeDoor.cardOfThing(thing.id) : null;
        if (own != null) {
            openCard(own, move);
            return;
        }
        if (card == null) return;
        if (mArranging && ThingIds.DOCK.equals(thing.parentId)) {
            // A Dock row's or item's card stands in Arrange's strip, the shelf under it.
            showStripCard(card, thing, mThingCards.containsKey(thing.id) ? thing.id
                : mThingCards.containsKey(thing.kind) ? thing.kind : thing.id);
            return;
        }
        hideCards();
        // A registered card for one of edit mode's own things (the Wallpaper's) brings its place forward too.
        Card placeOf = move ? EditModeDoor.cardOfThing(thing.id) : null;
        if (placeOf != null) movePlaceFor(placeOf);
        FrameLayout overlay = mOverlay;
        if (overlay == null) return;
        String key = mThingCards.containsKey(thing.id) ? thing.id
            : mThingCards.containsKey(thing.kind) ? thing.kind : thing.id;
        View view = mThingCardViews.get(key);
        if (view == null || mThingCardsBuilt.get(key) != card) {
            if (view != null) {
                look().forget(view);
                overlay.removeView(view);
            }
            ScrollView panel = scrollPanel(mHost.context());
            panel.addView(card.build(mHost.context(), thing));
            overlay.addView(panel, overlay.indexOfChild(mMeter), cardParams());
            mThingCardViews.put(key, panel);
            mThingCardsBuilt.put(key, card);
            view = panel;
        }
        mThingCardOpen = card;
        mThingCardView = view;
        setVisible(view, true);
        card.shown(thing);
        // A card built just now shows the store's values, not the controls' blank state.
        refresh();
        place();
    }

    /** A card's place in the sheet; {@link #place} sets its top and height. */
    @NonNull
    private FrameLayout.LayoutParams cardParams() {
        FrameLayout.LayoutParams params = topParams(ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = dp(GAP_DP);
        params.rightMargin = dp(GAP_DP);
        return params;
    }

    /** The card up now, for a test that draws all of it. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View openCardForTest() {
        return openCardView();
    }

    /** The card up now (edit mode's own, a thing's, or the list), or null. */
    @Nullable
    private View openCardView() {
        if (mListShown && mList != null) return mList;
        if (mOpenCard != null) return cardView(mOpenCard);
        return mThingCardView;
    }

    /** A card for a thing that has none yet: its name and a line. */
    private final class PlaceholderCard implements ThingCard {
        @NonNull @Override public View build(@NonNull Context context, @NonNull Thing thing) {
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(20), dp(16), dp(20), dp(16));
            TextView title = text(context, R.string.edit_mode_thing_no_card, 16, com.google.android.material.R.attr.colorOnSurface);
            title.setText(thing.label);
            card.addView(title);
            card.addView(text(context, R.string.edit_mode_thing_no_card, 14,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
            return card;
        }
    }

    // ---------------------------------------------------------------- the list of everything

    /** Opens the list of every thing (a tap on the bar's selection): this screen first, then everywhere. */
    private void openList() {
        FrameLayout overlay = mOverlay;
        if (overlay == null) return;
        if (mList == null) {
            Context context = mHost.context();
            LinearLayout list = new LinearLayout(context);
            list.setOrientation(LinearLayout.VERTICAL);
            look().track(list, dp(CARD_RADIUS_DP));
            list.setClickable(true);
            ScrollView scroll = new ScrollView(context);
            scroll.setVerticalScrollBarEnabled(false);
            LinearLayout rows = new LinearLayout(context);
            rows.setOrientation(LinearLayout.VERTICAL);
            rows.setPadding(0, dp(8), 0, dp(8));
            scroll.addView(rows);
            int maxHeight = Math.round(context.getResources().getDisplayMetrics().heightPixels
                * GLOBAL_CARD_MAX_SHARE);
            list.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            android.widget.EditText search = new android.widget.EditText(context);
            search.setHint(R.string.edit_mode_list_search);
            search.setSingleLine(true);
            search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
            search.setOnTouchListener((view, event) -> {
                // Every path that shows the system keyboard asks the host first.
                if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN
                    && mHost instanceof ThingHost) {
                    ((ThingHost) mHost).onSystemImeRequested();
                }
                return false;
            });
            search.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
                @Override public void afterTextChanged(android.text.Editable s) {
                    fillList();
                }
            });
            LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            searchParams.setMargins(dp(16), 0, dp(16), dp(8));
            list.addView(search, searchParams);
            FrameLayout.LayoutParams params = cardParams();
            params.height = maxHeight;
            overlay.addView(list, overlay.indexOfChild(mMeter), params);
            mList = list;
            mListRows = rows;
            mListSearch = search;
        }
        hideCards();
        if (mListSearch != null && mListSearch.length() > 0) mListSearch.setText("");
        mListShown = true;
        fillList();
        setVisible(mList, true);
        place();
    }

    /** The list goes without a choice (Back, a tap beside it): the selection's card comes back up. */
    private void dismissList() {
        hideList();
        showCardFor(mSelection.primary(), false);
        place();
    }

    private void hideList() {
        if (!mListShown) return;
        mListShown = false;
        if (mList != null) setVisible(mList, false);
    }

    /** Fills the list's rows for the search as it stands. */
    private void fillList() {
        LinearLayout rows = mListRows;
        if (rows == null) return;
        Context context = mHost.context();
        String query = mListSearch == null ? null : mListSearch.getText().toString();
        ThingList list = ThingList.of(mThings.all(), query);
        rows.removeAllViews();
        if (list.isEmpty()) {
            rows.addView(listText(context, context.getString(R.string.edit_mode_list_none), null, false));
            return;
        }
        if (!list.onScreen.isEmpty()) {
            rows.addView(listText(context, context.getString(R.string.edit_mode_list_on_screen), null, true));
            for (Thing thing : list.onScreen) rows.addView(listText(context, thing.label, thing, false));
        }
        if (!list.everywhere.isEmpty()) {
            rows.addView(listText(context, context.getString(R.string.edit_mode_list_everywhere), null, true));
            for (Thing thing : list.everywhere) rows.addView(listText(context, thing.label, thing, false));
        }
    }

    @NonNull
    private TextView listText(@NonNull Context context, @NonNull CharSequence words, @Nullable Thing thing,
                              boolean heading) {
        TextView view = new TextView(context);
        view.setText(words);
        view.setSingleLine(true);
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, heading ? 12 : 15);
        view.setTextColor(MaterialColors.getColor(context, heading
            ? com.google.android.material.R.attr.colorOnSurfaceVariant
            : com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF));
        view.setPadding(dp(20), 0, dp(20), 0);
        view.setMinHeight(dp(heading ? 32 : TOUCH_DP + 8));
        if (thing != null) {
            String id = thing.id;
            view.setOnClickListener(row -> selectThing(id, false, true));
        }
        return view;
    }

    /** The list's rows as they stand, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    LinearLayout listRows() {
        return mListShown ? mListRows : null;
    }

    /** What a press on the board selects: a Dock row or item; never the Dock itself, whose press is the board's own. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    static ThingRegistry.Hit arrangeHit(@Nullable ThingRegistry.Hit hit) {
        if (hit == null || !ThingIds.DOCK.equals(hit.thing.parentId)) return null;
        return ThingIds.DOCK.equals(hit.thing.id) ? null : hit;
    }

    /** The touch owner's target: the registry's hit test, the selection, and each provider's gesture. */
    private final TouchDispatch.Target mTouchTarget = new TouchDispatch.Target() {
        @Nullable @Override public ThingRegistry.Hit hit(float x, float y) {
            if (!isOpen() || mSelection.covered()) return null;
            // Only presses on the miniature are the desktop's things; the stage takes the rest.
            if (mMiniature != null && mMiniature.shown() && !inMiniature(x, y)) return targetPastTheEdge(x, y);
            MiniatureMapper map = mapper();
            float desktopX = map.toDesktopX(x);
            float desktopY = map.toDesktopY(y);
            ThingRegistry.Hit hit = mThings.hitTest(desktopX, desktopY, mSelection);
            // A selected thing's handle first; then the surfaces edit mode names itself (the status
            // row, the keyboard, the Dock), each at least a target's size on screen, over anything
            // smaller standing in them. A Dock item in the miniature takes a tap, which opens it in Edit
            // Dock; nothing else of the Dock's does there, so the rest of the press is the Dock's.
            if (hit != null && hit.handle != null) return hit;
            // Arrange's board: the Dock's rows and items are the targets, at full size.
            // The Dock's own thing stands under the whole board, and in Arrange its parent reads as
            // the Dock too: a press on it is the board's (a free cell, a page dot, Add row).
            if (mArranging) return arrangeHit(hit);
            // A key of the keyboard (offered only while the keyboard or a key is selected) is the
            // keyboard's own target: its card edits that key.
            if (hit != null && ThingIds.KEYBOARD.equals(hit.thing.parentId)) return hit;
            boolean small = mMiniature != null && mMiniature.shown();
            Thing own = small ? mBuiltIn.hitTest(desktopX, desktopY) : null;
            DockBoard board = small && (own == null || ThingIds.DOCK.equals(own.id)) ? board() : null;
            Thing item = board == null ? null : board.itemAt(desktopX, desktopY);
            if (item != null) return new ThingRegistry.Hit(mBuiltIn, item, null);
            if (own != null) return new ThingRegistry.Hit(mBuiltIn, own, null);
            if (hit != null && ThingIds.DOCK.equals(hit.thing.parentId)) return null;
            return hit;
        }
        @Override public boolean isSelected(@NonNull String id) {
            return mSelection.contains(id);
        }
        @Override public boolean hasSelection() {
            return !mSelection.isEmpty();
        }
        @Override public void select(@NonNull ThingRegistry.Hit hit) {
            if (mSelection.size() == 1 && mSelection.contains(hit.thing.id) && !mListShown) {
                // Edit Dock: tap once picks a Dock item, tap it again lets it go.
                if (mArranging && hit.provider instanceof DockBoard) ((DockBoard) hit.provider).unpick();
                return;
            }
            selectThing(hit.thing.id, false, false);
        }
        @Override public void add(@NonNull ThingRegistry.Hit hit) {
            selectThing(hit.thing.id, true, false);
        }
        @Override public boolean beginMove(@NonNull ThingRegistry.Hit hit, float x, float y) {
            return hit.provider.beginMove(hit.thing, mapper().toDesktopX(x), mapper().toDesktopY(y));
        }
        @Override public void move(@NonNull ThingRegistry.Hit hit, float x, float y) {
            hit.provider.move(mapper().toDesktopX(x), mapper().toDesktopY(y));
        }
        @Override public void releasedAt(@NonNull ThingRegistry.Hit hit, float x, float y) {
            hit.provider.releasedAt(mapper().toDesktopX(x), mapper().toDesktopY(y));
        }
        @Override public void endMove(@NonNull ThingRegistry.Hit hit, boolean canceled) {
            hit.provider.endMove(canceled);
            refresh();
        }
        @Override public boolean beginSize(@NonNull ThingRegistry.Hit hit, float x, float y) {
            return hit.handle != null
                && hit.provider.beginSize(hit.handle, mapper().toDesktopX(x), mapper().toDesktopY(y));
        }
        @Override public void size(@NonNull ThingRegistry.Hit hit, float x, float y) {
            hit.provider.size(mapper().toDesktopX(x), mapper().toDesktopY(y));
        }
        @Override public boolean beginSwipe(@NonNull ThingRegistry.Hit hit, float downX, float downY,
                                            float x, float y) {
            MiniatureMapper map = mapper();
            return hit.provider.beginSwipe(hit.thing, map.toDesktopX(downX), map.toDesktopY(downY),
                map.toDesktopX(x), map.toDesktopY(y));
        }
        @Override public void swipe(@NonNull ThingRegistry.Hit hit, float x, float y) {
            hit.provider.swipe(mapper().toDesktopX(x), mapper().toDesktopY(y));
        }
        @Override public void endSize(@NonNull ThingRegistry.Hit hit, boolean canceled) {
            hit.provider.endSize(canceled);
            refresh();
        }
        @Override public boolean beginScale(@NonNull ThingRegistry.Hit hit) {
            if (mArranging || !hit.provider.beginScale(hit.thing)) return false;
            // Two fingers on a thing that scales: it is the one selected, as a move makes it.
            if (!(mSelection.size() == 1 && mSelection.contains(hit.thing.id))) selectThing(hit.thing.id, false, false);
            return true;
        }
        @Override public void endScale(@NonNull ThingRegistry.Hit hit, boolean canceled) {
            hit.provider.endScale(canceled);
            refresh();
        }
    };

    /**
     * A press just outside the miniature: the Status, Keyboard or Dock target that reaches past its
     * edge (each is at least a target's size), unless the point is on the strip, which keeps its own touches.
     */
    @Nullable
    private ThingRegistry.Hit targetPastTheEdge(float x, float y) {
        if (mArranging) return null;
        View strip = mThingStrip;
        if (strip != null && strip.isShown()) {
            strip.getLocationOnScreen(mEdgeAt);
            if (x >= mEdgeAt[0] && x < mEdgeAt[0] + strip.getWidth() && y >= mEdgeAt[1]
                && y < mEdgeAt[1] + strip.getHeight()) return null;
        }
        MiniatureMapper map = mapper();
        Thing own = mBuiltIn.hitTest(map.toDesktopX(x), map.toDesktopY(y));
        return own == null ? null : new ThingRegistry.Hit(mBuiltIn, own, null);
    }

    private final int[] mEdgeAt = new int[2];

    /** Whether a screen point stands on the miniature as last placed. */
    private boolean inMiniature(float x, float y) {
        MiniatureGeometry.Pose pose = mPose;
        FrameLayout overlay = mOverlay;
        if (pose == null || overlay == null) return true;
        float left = mOverlayAt[0] + overlay.getPaddingLeft();
        float top = mOverlayAt[1];
        android.graphics.RectF drawn = mDrawn;
        return x >= left + drawn.left && x < left + drawn.right && y >= top + drawn.top && y < top + drawn.bottom;
    }

    /** The touch owner's target, for a test that drives gestures without views. */
    @androidx.annotation.VisibleForTesting
    @NonNull
    TouchDispatch.Target touchTarget() {
        return mTouchTarget;
    }

    /**
     * Edit mode's own things: the Global look, the wallpaper, Home, the Dock, the Status bar, the
     * Workspace and the Keyboard. The Status bar, the keyboard and the Dock answer a hit test; a tap
     * elsewhere on the miniature is {@link #miniatureTapped}'s, which picks the surface under it.
     */
    private final class BuiltInThings implements ThingProvider {
        /**
         * The status bar on top and the keyboard answer a hit (their taps open their cards), each
         * at least {@link MiniatureGeometry#MIN_TARGET_DP} on screen; the rest come from the screen.
         */
        @Nullable @Override public Thing hitTest(float x, float y) {
            MiniatureMapper map = mapper();
            float sx = map.toScreenX(x);
            float sy = map.toScreenY(y);
            float least = dp(MiniatureGeometry.MIN_TARGET_DP);
            Thing.Box status = statusBox();
            // The top row is the Dock's: a tap on it opens the Dock's card.
            if (status != null && map.touches(status, sx, sy, least)) return find(ThingIds.DOCK);
            Thing.Box keyboard = keyboardBox();
            if (keyboard != null && map.touches(keyboard, sx, sy, least)) return find(ThingIds.KEYBOARD);
            // The Dock anywhere on it, its box grown to a target where the miniature shrinks it.
            Thing.Box dock = mMiniature != null && mMiniature.shown() ? barBox() : null;
            if (dock != null && map.touches(dock, sx, sy, least)) return find(ThingIds.DOCK);
            return null;
        }

        /** A Dock item in the miniature is only tapped: a finger that slides off it opens nothing. */
        @Override public boolean carriesOnHold(@NonNull Thing thing) {
            return ThingIds.DOCK.equals(thing.parentId) && !ThingIds.DOCK.equals(thing.id);
        }

        /** The status row wherever it stands: the bar on top, else its pieces in the Dock; null when hidden. */
        @Nullable private Thing.Box statusBox() {
            if (!(mHost instanceof BarHost)) return null;
            View strip = ((BarHost) mHost).statusStrip();
            if (strip != null && strip.isShown()) return viewBox(strip);
            int[] at = mDockStatusAt;
            if (!((BarHost) mHost).statusInDock(at)) return null;
            return new Thing.Box(at[0], at[1], at[2], at[3]);
        }

        @Override public void things(@NonNull List<Thing> out) {
            Context context = mHost.context();
            String place = placeThing();
            boolean home = ThingIds.HOME.equals(place);
            out.add(new Thing(ThingIds.WALLPAPER, ThingIds.WALLPAPER, null,
                context.getString(R.string.edit_mode_wallpaper_chip), this::screenBox));
            out.add(new Thing(ThingIds.HOME, ThingIds.HOME, null, context.getString(R.string.edit_mode_card_home),
                home ? this::homeBox : null));
            if (paneSettings() != null) {
                out.add(new Thing(ThingIds.WORKSPACE, ThingIds.WORKSPACE, null,
                    context.getString(R.string.edit_mode_card_windows), home ? null : this::screenBox));
            }
            if (barSettings() != null) {
                // The Assistant's page has its own Dock, and nothing else edited here to be under.
                out.add(new Thing(ThingIds.DOCK, ThingIds.DOCK, onAssistant() ? null : place,
                    context.getString(R.string.edit_mode_card_control_bar), this::barBox));
            }
            out.add(new Thing(ThingIds.KEYBOARD, ThingIds.KEYBOARD, null,
                context.getString(R.string.edit_mode_card_keyboard), this::keyboardBox));
            out.add(new Thing(ThingIds.GLOBAL, ThingIds.GLOBAL, null,
                context.getString(R.string.edit_mode_global_thing), null));
        }

        @Nullable private Thing.Box screenBox() {
            FrameLayout overlay = mOverlay;
            return overlay == null || overlay.getWidth() <= 0 ? null : viewBox(overlay);
        }

        @Nullable private Thing.Box homeBox() {
            EditOutlines.Box box = mHost instanceof OutlineHost ? ((OutlineHost) mHost).homeOnScreen() : null;
            if (box == null) return screenBox();
            return new Thing.Box(Math.round(box.left), Math.round(box.top), Math.round(box.right),
                Math.round(box.bottom));
        }

        @Nullable private Thing.Box barBox() {
            View bar = mHost instanceof BarHost ? ((BarHost) mHost).barView() : null;
            return bar == null || !bar.isShown() ? null : viewBox(bar);
        }

        @Nullable private Thing.Box keyboardBox() {
            View keyboard = mHost.isKeyboardShown() ? mHost.keyboardView() : null;
            return keyboard == null || !keyboard.isShown() ? null : viewBox(keyboard);
        }
    }

    @NonNull
    private static Thing.Box viewBox(@NonNull View view) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        return new Thing.Box(at[0], at[1], at[0] + view.getWidth(), at[1] + view.getHeight());
    }

    // ---------------------------------------------------------------- state

    @NonNull
    private Context hostContext() {
        return mHost.context();
    }

    /**
     * The pace key of a slider's setting: the setting and whether the front place is a Workspace,
     * because what a write costs depends on the place (Dock height resizes the terminal only on a
     * Workspace, where Home has none) and one place's "fast" must not speak for the other.
     */
    @androidx.annotation.VisibleForTesting
    int paceKey(@NonNull EditSession.Setting setting) {
        boolean workspace = mHost instanceof PlaceHost && ((PlaceHost) mHost).frontPlace() != EditPlaces.HOME;
        return 31 * setting.hashCode() + (workspace ? 1 : 0);
    }

    /** A held-back value of a drag lands: the write the tick asked for, now. False when it wrote nothing. */
    private boolean settled(@NonNull RowViews row, int value) {
        row.dragValue = null;
        if (mSession == null) return false;
        // A drag that came back to what the store holds (or never left it) writes nothing.
        if (value == row.reader.read()) return false;
        mSession.set(row.setting, value);
        if (row.setting.changesGlassLegibility()) scheduleMeter();
        if (!row.setting.writesLookStore() || !row.dragging) refresh();
        return true;
    }

    private void endDrag(@NonNull RowViews row) {
        // The lift (and a card left, which ends every drag) writes what the pause had not yet.
        mSettle.finish();
        row.dragValue = null;
        if (!row.dragging) return;
        row.dragging = false;
        if (mSession != null) mSession.dragEnded(row.setting);
        if (row.setting.changesGlassLegibility() && mMeterDrags > 0 && --mMeterDrags == 0) {
            // At lift the reading is taken once more: amber stays, readable goes.
            mMain.removeCallbacks(mMeterMeasure);
            mMeterPending = false;
            mMeterHeld = true;
            showMeter();
        }
    }

    /** Hides the meter, held or not. */
    private void hideMeter() {
        mMain.removeCallbacks(mMeterMeasure);
        mMeterPending = false;
        mMeterHeld = false;
        if (mMeter != null) setVisible(mMeter, false);
    }

    // ---------------------------------------------------------------- the legibility meter

    @NonNull
    private LinearLayout buildMeter(@NonNull Context context) {
        LinearLayout meter = new LinearLayout(context);
        meter.setOrientation(LinearLayout.HORIZONTAL);
        meter.setGravity(Gravity.CENTER_VERTICAL);
        meter.setPadding(dp(16), dp(4), dp(4), dp(4));
        look().track(meter, dp(TOUCH_DP));
        // A tap on the meter stays on the meter.
        meter.setClickable(true);
        mMeterText = new TextView(context);
        mMeterText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        meter.addView(mMeterText, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mMeterDim = action(context, R.string.edit_mode_dim_wallpaper, view -> {
            EditSession session = mSession;
            if (session == null || mMeterDimTo < 0) return;
            // One Undo step of its own; the meter reads again after it.
            session.set(EditSession.Setting.DIM, mMeterDimTo);
            mKeepMeter = true;
            try {
                refresh();
            } finally {
                mKeepMeter = false;
            }
            scheduleMeter();
        });
        meter.addView(mMeterDim);
        return meter;
    }

    /** Asks for a reading soon: at most one per {@link #METER_INTERVAL_MS}, however fast the value moves. */
    private void scheduleMeter() {
        if (mMeterPending) return;
        mMeterPending = true;
        mMain.postDelayed(mMeterMeasure, METER_INTERVAL_MS);
    }

    private final Runnable mMeterMeasure = () -> {
        mMeterPending = false;
        showMeter();
    };

    private void showMeter() {
        if (!isOpen() || mMeter == null || mMeterText == null || mMeterDim == null) return;
        if (mMeterDrags <= 0 && !mMeterHeld) return;
        LegibilityMeter.State state = LegibilityMeter.of(mHost.legibility());
        if (!LegibilityMeter.shows(state, mMeterDrags > 0)) {
            hideMeter();
            return;
        }
        Context context = mHost.context();
        String ratio = String.format(java.util.Locale.getDefault(), "%.1f", state.ratio);
        mMeterText.setText(context.getString(
            state.readable ? R.string.edit_mode_legible_ok : R.string.edit_mode_legible_poor, ratio));
        mMeterText.setTextColor(state.readable
            ? MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface,
                0xFFFFFFFF)
            : AMBER);
        mMeterDimTo = state.dimTo;
        // Wallpaper tint darkens a Workspace's wallpaper only: on Home it would change nothing.
        boolean onWorkspace = mHost instanceof PlaceHost && ((PlaceHost) mHost).frontPlace() != EditPlaces.HOME;
        setVisible(mMeterDim, state.offersDim() && onWorkspace);
        setVisible(mMeter, true);
        place();
    }

    private static final int AMBER = 0xFFFFB300;

    /**
     * A stored setting changed: the open card shows it. That may be edit mode's own write coming back, so an amber meter
     * a lift left on screen stays, and reads again.
     */
    public void refreshFromOutside() {
        mKeepMeter = true;
        try {
            refresh();
        } finally {
            mKeepMeter = false;
        }
        if (mMeterHeld) scheduleMeter();
    }

    /** Shows the store and the session as they are now. */
    private void refresh() {
        EditSession session = mSession;
        if (!isOpen() || session == null) return;
        if (mMeterHeld && !mKeepMeter && mMeterDrags == 0) hideMeter();
        // A thing's card and the Dock section show values a step or Undo may have changed.
        if (mThingCardOpen != null) mThingCardOpen.refresh();
        if (mDockSectionShown && mDockSection != null) mDockSection.refresh();
        Context context = mHost.context();
        TrmxLookStore looks = mHost.looks();
        int accent = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary,
            0xFF8AB4F8);
        for (RowViews row : mRows) {
            int value = row.dragValue != null ? row.dragValue : row.reader.read();
            EditSliderRow.showRow(context, row.slider, row.value, row.stops, row.min, row.step,
                row.valueText, value, row.dragging);
            if (row.marker == null || row.markerTarget == null || row.follow == null) continue;
            boolean own = row.follow.holdsOwn();
            if (row.shownOwn != null && row.shownOwn == own) continue;
            row.shownOwn = own;
            EditSliderRow.showMarker(context, row.marker, row.markerTarget, own);
        }
        refreshGlobal(context, looks);
        refreshWallpaper(accent);
        refreshHome(accent);
        refreshBar(accent);
        refreshPanes(accent);
        refreshKeyboard();
        refreshOneBar(context, session);
    }

    /**
     * The bar for the visit as it stands: the selection's path (a thing that went away leaves it),
     * and Undo, Revert and Done ({@link #showChanges}).
     */
    private void refreshOneBar(@NonNull Context context, @NonNull EditSession session) {
        WidgetEditBar bar = mStrip;
        if (bar == null) return;
        String primary = mSelection.primary();
        if (primary != null && mThings.find(primary) == null) {
            // Its thing went (a widget binned): the selection follows, its card goes down.
            for (String id : mSelection.ids()) if (mThings.find(id) == null) mSelection.remove(id);
            for (ThingProvider provider : mThings.providers()) provider.selectionChanged(mSelection);
            // Nothing left: the card of the place in front (Home on Home, Workspace on a Workspace).
            if (mSelection.isEmpty()) selectThing(placeThing(), false, false);
            else showCardFor(mSelection.primary(), false);
        }
        showChanges();
        if (mThingStrip != null) {
            String selected = mSelection.primary();
            Thing thing = mThings.find(selected);
            mThingStrip.setLit(stripThingOf(selected, thing == null ? null : thing.parentId));
        }
        if (mArranging) {
            // Edit Dock's bar names no path: its middle picks which Dock is edited.
            bar.setCentre(mLayoutSwitch == null ? null : mLayoutSwitch.row());
        } else {
            bar.setCentre(null);
            bar.setPath(BarPath.of(mThings, mSelection, placeThing(),
                context.getString(R.string.edit_mode_title),
                count -> context.getString(R.string.edit_mode_several, count)));
        }
        refreshBoard(context);
    }

    /**
     * Undo, Revert and Done over the one journal: Done counts the looks' changes or the journal's
     * steps, whichever is more. Run with every redraw of the bar and after every change of the
     * journal's steps, so a step made away from the cards (a shader tried) shows too.
     */
    private void showChanges() {
        EditSession session = mSession;
        WidgetEditBar bar = mStrip;
        if (!isOpen() || session == null || bar == null) return;
        EditJournal journal = mJournal;
        int steps = journal == null ? 0 : journal.changes();
        int changes = Math.max(session.changeCount(), steps);
        bar.setChanges(changes, journal != null && journal.canUndo(), changes > 0);
    }

    /**
     * The selection ring for the scene as it stands: the selected surface's outline, mapped from
     * the desktop's coordinates into the miniature (the strip names the others). Measured here, in the layout
     * pass and on a card opening or closing, and drawn only when it changed; nothing per frame.
     */
    private void syncOutlines(@NonNull FrameLayout overlay, @Nullable View keyboard) {
        EditOutlinesView view = mOutlines;
        EditOutlines.Labels labels = mOutlineLabels;
        MiniatureGeometry.Pose pose = mPose;
        if (view == null || labels == null || pose == null || overlay.getWidth() <= 0
            || overlay.getHeight() <= 0) return;
        MiniatureMapper map = mapper();
        // The ring view stands inside the overlay's padding, so boxes are shifted to its origin.
        int[] origin = mOutlineOrigin;
        view.getLocationOnScreen(origin);
        int[] overlayAt = mOverlayAt;
        overlay.getLocationOnScreen(overlayAt);
        float shiftX = overlayAt[0] + overlay.getPaddingLeft() - origin[0];
        float shiftY = overlayAt[1] - origin[1];
        EditOutlines.Box screen = new EditOutlines.Box(pose.left + shiftX, pose.top + shiftY,
            pose.right + shiftX, pose.bottom + shiftY);
        List<EditOutlines.Pane> panes = mOutlinePanes;
        panes.clear();
        // Each ring stands outside its surface's own outline (its corners mapped into the
        // miniature) by a named gap and half the stroke, so it never draws over the surface.
        float out = dp(MiniatureGeometry.RING_GAP_DP) + dp(OUTLINE_STROKE_DP) / 2f;
        float scale = map.scale();
        EditOutlines.Box home = null;
        if (mHost instanceof OutlineHost) {
            OutlineHost host = (OutlineHost) mHost;
            for (EditOutlines.Pane pane : host.panesOnScreen()) {
                panes.add(new EditOutlines.Pane(grow(map.toScreen(pane.box, origin[0], origin[1]), out),
                    pane.radiusPx * scale + out, pane.name));
            }
            EditOutlines.Box onScreen = host.homeOnScreen();
            // Home's ring is the Home page's area: the miniature's width, from its top to the page's end.
            if (onScreen != null) {
                float end = map.toScreen(onScreen, origin[0], origin[1]).bottom;
                home = new EditOutlines.Box(screen.left, screen.top, screen.right,
                    Math.max(screen.top, Math.min(screen.bottom, end)));
            }
        }
        View bar = mHost instanceof BarHost ? ((BarHost) mHost).barView() : null;
        EditOutlines.Box barRaw = bar != null && bar.isShown() ? boxOf(bar, origin, mOutlineAt) : null;
        if (home != null && barRaw != null && barRaw.width() > barRaw.height() && barRaw.top > home.top
            && barRaw.top < home.bottom) {
            // The Dock stands over the page's foot: the page ends where it starts.
            home = new EditOutlines.Box(home.left, home.top, home.right, barRaw.top);
        }
        EditOutlines.Box barBox = barRaw == null ? null : grow(barRaw, out);
        EditOutlines.Box keyboardBox = keyboard != null ? grow(boxOf(keyboard, origin, mOutlineAt), out) : null;
        // The status row's ring stands wherever it stands: the strip on top, else its pieces in the
        // Dock; hidden, none.
        View strip = mHost instanceof BarHost ? ((BarHost) mHost).statusStrip() : null;
        EditOutlines.Box statusBox = null;
        if (strip != null && strip.isShown()) {
            statusBox = grow(boxOf(strip, origin, mOutlineAt), out);
        } else if (mHost instanceof BarHost && ((BarHost) mHost).statusInDock(mDockStatusAt)) {
            int[] at = mDockStatusAt;
            statusBox = grow(mapper().toScreen(new EditOutlines.Box(at[0], at[1], at[2], at[3]), origin[0],
                origin[1]), out);
            strip = null;
        }
        EditOutlines.Scene scene = new EditOutlines.Scene(screen, home, panes,
            barBox, barBox == null ? 0f : ringRadius(bar, BAR_OUTLINE_RADIUS_DP, scale, out, barBox),
            keyboardBox, keyboardBox == null ? 0f
                : ringRadius(keyboard, KEYBOARD_OUTLINE_RADIUS_DP, scale, out, keyboardBox),
            statusBox, statusBox == null ? 0f : ringRadius(strip, BAR_OUTLINE_RADIUS_DP, scale, out, statusBox),
            false,
            mHost.context().getResources().getDisplayMetrics().density);
        // Every ring stands wholly inside the miniature's rounded rect, its stroke too, except the bar's and
        // the status row's, which keep their gap outside a Dock flush with the screen.
        float edge = dp(OUTLINE_STROKE_DP) / 2f + dp(MiniatureGeometry.RING_EDGE_DP);
        List<EditOutlines.Outline> outlines = EditOutlines.of(scene, labels, mOpenCard);
        // Docked together the Dock and the keyboard are one sheet, and the keyboard's Appearance is
        // the Dock's too: both are ringed, so a change to both is no surprise.
        if (mOpenCard == Card.KEYBOARD && mKeyboardBarLookRows != null && mKeyboardBarLookRows.isShown()) {
            outlines = EditOutlines.dockWithKeyboard(outlines);
        }
        view.setOutlines(EditOutlines.insideOf(EditOutlines.ringsOnly(outlines),
            screen, edge, pose.radiusPx, out));
        view.setAvoid(mOutlineAvoid, 0);
    }

    @NonNull private final int[] mDockStatusAt = new int[4];
    @NonNull private final float[] mOutlineAvoid = new float[0];
    @NonNull private final android.graphics.Outline mOutlineProbe = new android.graphics.Outline();

    /** {@code box} grown by {@code by} on every side. */
    @NonNull
    private static EditOutlines.Box grow(@NonNull EditOutlines.Box box, float by) {
        return new EditOutlines.Box(box.left - by, box.top - by, box.right + by, box.bottom + by);
    }

    /**
     * A ring's corner round {@code view} in the miniature: the view's own outline radius (else
     * {@code fallbackDp}), scaled as the miniature draws it, plus the ring's distance {@code out};
     * never more than half the ring's height.
     */
    private float ringRadius(@Nullable View view, float fallbackDp, float scale, float out,
                             @NonNull EditOutlines.Box ring) {
        float radius = dp(fallbackDp);
        if (view != null && view.getOutlineProvider() != null && view.getWidth() > 0 && view.getHeight() > 0) {
            android.graphics.Outline outline = mOutlineProbe;
            outline.setEmpty();
            view.getOutlineProvider().getOutline(view, outline);
            if (android.os.Build.VERSION.SDK_INT >= 24 && outline.getRadius() >= 0f && !outline.isEmpty()) {
                radius = outline.getRadius();
            }
        }
        return Math.min(radius * scale + out, ring.height() / 2f);
    }

    /** The keyboard the ring last framed, or null; read again when the bar moves. */
    @Nullable private View mOutlineKeyboard;
    private boolean mOutlinesPosted;
    @NonNull private final Runnable mOutlinesAgain = () -> {
        mOutlinesPosted = false;
        FrameLayout overlay = mOverlay;
        if (overlay != null) syncOutlines(overlay, mOutlineKeyboard);
    };

    /** The bar's translation was written: the ring reads it again after this frame, once. */
    private void postOutlines() {
        FrameLayout overlay = mOverlay;
        if (overlay == null || mOutlinesPosted) return;
        mOutlinesPosted = true;
        overlay.post(mOutlinesAgain);
    }

    /** {@code view}'s rect as it stands in the miniature (desktop px mapped), in a view at {@code origin}. */
    @NonNull
    private EditOutlines.Box boxOf(@NonNull View view, @NonNull int[] origin, @NonNull int[] at) {
        view.getLocationOnScreen(at);
        return mapper().toScreen(new EditOutlines.Box(at[0], at[1], at[0] + view.getWidth(),
            at[1] + view.getHeight()), origin[0], origin[1]);
    }

    /**
     * A screen point as the desktop's own, into {@code out}: through the miniature while it is drawn
     * (false off the picture), else the point itself. For carries that begin outside edit mode's
     * touch owner (the Add sheet's entries and widgets).
     */
    public boolean toDesktop(float x, float y, @NonNull float[] out) {
        Miniature miniature = mMiniature;
        if (!isOpen() || miniature == null || !miniature.shown()) {
            out[0] = x;
            out[1] = y;
            return true;
        }
        MiniatureMapper map = miniature.mapper();
        out[0] = map.toDesktopX(x);
        out[1] = map.toDesktopY(y);
        return inMiniature(x, y);
    }

    /** How small the desktop is drawn now, its miniature; 1 at full size. */
    public float miniatureScale() {
        return mapper().scale();
    }

    /** The mapper between the desktop and the screen: the miniature's, or the identity. */
    @NonNull
    MiniatureMapper mapper() {
        Miniature miniature = mMiniature;
        return miniature != null ? miniature.mapper() : mIdentity;
    }

    private static int accentOf(@NonNull Context context) {
        return MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFFA9C1FF);
    }

    /** What the screen's geometry is computed from, as the overlay and the shell stand now. */
    @NonNull
    private MiniatureGeometry.Room room(@NonNull FrameLayout overlay) {
        overlay.getLocationOnScreen(mOverlayAt);
        View shell = mHost instanceof MiniatureHost ? ((MiniatureHost) mHost).shell() : null;
        int shellLeft = 0;
        int shellTop = 0;
        int width = overlay.getWidth() - overlay.getPaddingLeft() - overlay.getPaddingRight();
        int shellWidth = width;
        int shellHeight = overlay.getHeight();
        mShellAt[0] = mOverlayAt[0] + overlay.getPaddingLeft();
        mShellAt[1] = mOverlayAt[1];
        if (shell != null && shell.getWidth() > 0 && shell.getHeight() > 0) {
            // Unscaled: the miniature is drawn by the shell's canvas, its location stays its own.
            shell.getLocationOnScreen(mShellAt);
            shellLeft = mShellAt[0] - mOverlayAt[0] - overlay.getPaddingLeft();
            shellTop = mShellAt[1] - mOverlayAt[1];
            shellWidth = shell.getWidth();
            shellHeight = shell.getHeight();
        }
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(overlay);
        int topInset = insets == null ? 0 : EditOutlinesView.topRoom(insets);
        return new MiniatureGeometry.Room(width, overlay.getHeight(), topInset, overlay.getPaddingBottom(),
            shellLeft, shellTop, shellWidth, shellHeight, mStrip == null ? 0 : mStrip.getHeight(),
            mThingStrip == null ? 0 : mThingStrip.getHeight(),
            mHost.context().getResources().getDisplayMetrics().density);
    }

    /**
     * Keeps the overlay's views out of the system bars, wherever the screen's turn put them; whether they
     * moved. Read from the root: the window's own root uses the insets up before the overlay is told of
     * them, so a turn that moves the bars to another side is seen here, on the layout it brings.
     */
    private boolean followBars(@NonNull View overlay) {
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(overlay);
        if (insets == null) return false;
        if (mOutlines != null) mOutlines.setTopInset(EditOutlinesView.topRoom(insets));
        Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
        if (overlay.getPaddingLeft() == bars.left && overlay.getPaddingRight() == bars.right
            && overlay.getPaddingBottom() == bars.bottom) return false;
        overlay.setPadding(bars.left, 0, bars.right, bars.bottom);
        return true;
    }

    /**
     * Stands the screen as {@link MiniatureGeometry} says: the bar at the top, the miniature and its
     * column, the strip, the handle and the open card in the sheet (above the system keyboard).
     * Moves a view only when its place changed; the miniature's transform is the only thing that
     * animates. While the sheet is between its heights every view is laid out for the raised one and
     * stands by translation, so a drag asks for one layout as it begins and one as it lands.
     */
    private void place() {
        FrameLayout overlay = mOverlay;
        if (mTearingDown || overlay == null || !overlay.isAttachedToWindow() || overlay.getWidth() <= 0
            || overlay.getHeight() <= 0) return;
        followBars(overlay);
        MiniatureGeometry.Room room = room(overlay);
        MiniatureGeometry.Pose pose = mArranging ? boardPose(room) : null;
        int ime = 0;
        if (mImeBottomPx > 0) {
            overlay.getLocationInWindow(mAtWindow);
            ime = EditModePlacement.imeOverlapPx(true, mImeBottomPx, overlay.getRootView().getHeight(),
                mAtWindow[1] + overlay.getHeight());
        }
        mIme = ime;
        mCardWholePx = ime > 0 ? focusedCardWholePx(overlay) : 0;
        MiniatureGeometry.Pose low = null;
        mSheetTravel = 0;
        mCardTravel = 0;
        if (pose == null) {
            low = MiniatureGeometry.pose(room, false);
            MiniatureGeometry.Pose raised = MiniatureGeometry.pose(room, true);
            mSheetTravel = low.sheetTop - raised.sheetTop;
            mCardTravel = low.cardTop(room, ime, mCardWholePx) - raised.cardTop(room, ime, mCardWholePx);
            boolean between = mRise.moving() && mSheetTravel > 0;
            pose = between || mRise.raised() ? raised : low;
            if (!between) low = null;
        }
        mLowPose = low;
        mPose = pose;
        mRoom = room;
        boolean glide = mGlideNext;
        mGlideNext = false;
        // Every view stands where the pose comes to rest; a glide carries them there by translation
        // only, in step with the shell (stand(), one pose for the picture, the views and the input).
        int gap = dp(GAP_DP);
        if (mStrip != null) setFrame(mStrip, gap, pose.barTop, gap, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (mPreviewColumn != null) {
            // The Layout tab has its own head (the Home | Terminal switch): the column goes.
            setFrame(mPreviewColumn, pose.columnLeft, pose.columnTop, -1, ViewGroup.LayoutParams.WRAP_CONTENT);
            setVisible(mPreviewColumn, pose.shown() && !pose.board());
        }
        boolean board = pose.board();
        if (mThingStrip != null) {
            setFrame(mThingStrip, pose.paneLeft, pose.stripTop, gap, ViewGroup.LayoutParams.WRAP_CONTENT);
            // Edit Dock is the Dock's alone: the other surfaces are a Back away.
            showOrKeep(mThingStrip, !board);
        }
        if (mHandle != null) {
            // A wide pane has one sheet height: no handle.
            setVisible(mHandle, pose.handleHeight > 0);
            setFrame(mHandle, pose.paneLeft, pose.handleTop, gap, Math.max(1, pose.handleHeight));
        }
        View under = mUnderTouch;
        if (under != null && under.getParent() == overlay) {
            // The crop frames the picture the miniature shows: it stands on the miniature.
            setFrame(under, pose.left, pose.top, -1, pose.bottom - pose.top, pose.right - pose.left);
        }
        int cardTop = pose.cardTop(room, ime, mCardWholePx);
        if (mMeter != null && mMeter.getVisibility() == View.VISIBLE) {
            // Above the sheet, so it never moves a slider under the finger.
            int above = overlay.getHeight() - cardTop + gap / 2;
            FrameLayout.LayoutParams meterParams = (FrameLayout.LayoutParams) mMeter.getLayoutParams();
            if (meterParams.bottomMargin != above) {
                meterParams.bottomMargin = above;
                mMeter.setLayoutParams(meterParams);
            }
        }
        View keyboard = mHost.isKeyboardShown() ? mHost.keyboardView() : null;
        mOutlineKeyboard = keyboard != null && keyboard.isShown() && keyboard.getWidth() > 0 ? keyboard : null;
        Miniature miniature = mMiniature;
        if (low != null) {
            if (miniature != null) miniature.hold(low, pose, mRise.at(), mShellAt[0], mShellAt[1]);
            stand(low, pose, mRise.at());
            refreshPreview();
            return;
        }
        if (miniature != null) miniature.show(pose, mShellAt[0], mShellAt[1], glide);
        // The pose the screen stands at now (mid-glide, where the glide has come): the shell's
        // show() above already stood it on a change; this covers the card's room and the keyboard.
        MiniatureGeometry.Pose from = miniature == null ? null : miniature.from();
        stand(from != null ? from : pose, pose, miniature == null ? 1f : miniature.progress());
        refreshPreview();
    }

    /**
     * Stands the screen at the pose {@code t} of the way from {@code from} to {@code to}: the stage's
     * hole and the touch owner's miniature bounds, the strip, the handle, the column and the cards
     * (by translation off their resting layout, never a layout per frame), and the ring (hidden while
     * the shell glides, framed again at rest). The shell's transform is written by {@link Miniature}
     * from the same numbers, so what is drawn is where it is hit at every frame.
     */
    private void stand(@NonNull MiniatureGeometry.Pose from, @NonNull MiniatureGeometry.Pose to, float t) {
        FrameLayout overlay = mOverlay;
        MiniatureGeometry.Room room = mRoom;
        if (mTearingDown || overlay == null || room == null) return;
        float left = lerp(from.left, to.left, t);
        float top = lerp(from.top, to.top, t);
        float right = lerp(from.right, to.right, t);
        float bottom = lerp(from.bottom, to.bottom, t);
        mDrawn.set(left, top, right, bottom);
        DockBoard board = mArranging ? board() : null;
        if (board != null && mMiniature != null) {
            // The board is drawn over the Dock where the shell stands it, at every frame of the glide.
            MiniatureMapper map = mMiniature.mapper();
            board.drawBoard(map.scale(), map.pivotX(), map.pivotY(), map.translationX(), map.translationY());
        }
        if (mStage != null) {
            float in = overlay.getPaddingLeft();
            mStage.setHole(left + in, top, right + in, bottom, to.radiusPx);
        }
        if (mStage != null && mMiniature != null) {
            if (to.board() && mHost instanceof LooksHost && mRoom != null) {
                // The panel is wallpaper to its edges where the scaled shell does not reach.
                MiniatureMapper map = mMiniature.mapper();
                mStage.setBacking(((LooksHost) mHost).wallpaperFrame(),
                    map.toScreenX(mShellAt[0]) - mOverlayAt[0], map.toScreenY(mShellAt[1]) - mOverlayAt[1],
                    map.toScreenX(mShellAt[0] + mRoom.shellWidth) - mOverlayAt[0],
                    map.toScreenY(mShellAt[1] + mRoom.shellHeight) - mOverlayAt[1], true);
            } else {
                mStage.setBacking(null, 0f, 0f, 0f, 0f, false);
            }
        }
        if (mThingStrip != null) mThingStrip.setTranslationY(lerp(from.stripTop, to.stripTop, t) - to.stripTop);
        if (mHandle != null) mHandle.setTranslationY(lerp(from.handleTop, to.handleTop, t) - to.handleTop);
        if (mPreviewColumn != null) {
            mPreviewColumn.setTranslationX(lerp(from.columnLeft, to.columnLeft, t) - to.columnLeft);
            mPreviewColumn.setTranslationY(lerp(from.columnTop, to.columnTop, t) - to.columnTop);
        }
        View under = mUnderTouch;
        if (under != null && under.getParent() == overlay) {
            under.setTranslationX(left - to.left);
            under.setTranslationY(top - to.top);
        }
        int ime = mIme;
        int fromTop = from.cardTop(room, ime, mCardWholePx);
        int toTop = to.cardTop(room, ime, mCardWholePx);
        int cardBottom = to.cardBottom(room, ime);
        // While a lowering sheet glides the card keeps the taller height it leaves, so no gap opens
        // under it; at rest it has its own.
        int frameTop = t < 1f ? Math.min(fromTop, toTop) : toTop;
        int height = Math.max(0, cardBottom - frameTop);
        int padding = to.cardBottomPadding(room, ime) + (toTop - frameTop);
        float shift = lerp(fromTop, toTop, t) - toTop;
        int paneRight = dp(GAP_DP);
        for (View card : new View[] {mCard, mGlobalCard, mWallpaperCard, mHomeCard, mBarCard, mPanesCard, mList,
            mShelfCard}) {
            if (card != null) standCard(card, to.paneLeft, paneRight, frameTop, height, padding, shift + (toTop - frameTop));
        }
        if (mBinView != null) {
            int inset = dp(BIN_INSET_DP);
            int strip = Math.min(height, dp(BIN_STRIP_DP));
            standCard(mBinView, to.paneLeft + inset, paneRight + inset, frameTop + height - strip - inset, strip, 0,
                shift + (toTop - frameTop));
        }
        for (View card : mThingCardViews.values()) {
            // A Dock row's or item's card stands inside Arrange's strip, not in the sheet.
            if (card.getParent() == overlay) {
                standCard(card, to.paneLeft, paneRight, frameTop, height, padding, shift + (toTop - frameTop));
            }
        }
        EditOutlinesView outlines = mOutlines;
        if (outlines != null) {
            float alpha = t < 1f ? 0f : 1f;
            if (outlines.getAlpha() != alpha) outlines.setAlpha(alpha);
            if (t >= 1f) syncOutlines(overlay, mOutlineKeyboard);
        }
        if (t >= 1f && mTargetsView != null) mTargetsView.refresh();
    }

    /** A card in the sheet: its frame at rest, its scroll's end above the navigation bar, and the glide's shift. */
    private static void standCard(@NonNull View card, int left, int right, int top, int height, int padding, float shift) {
        setFrame(card, left, top, right, height);
        if (card.getPaddingBottom() != padding) {
            card.setPadding(card.getPaddingLeft(), card.getPaddingTop(), card.getPaddingRight(), padding);
        }
        if (card instanceof ScrollView && ((ScrollView) card).getClipToPadding()) {
            ((ScrollView) card).setClipToPadding(false);
        }
        if (card.getTranslationY() != shift) card.setTranslationY(shift);
    }

    private static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }

    /** The miniature as drawn now (mid-glide too), in the overlay's px inside its left padding. */
    @NonNull private final android.graphics.RectF mDrawn = new android.graphics.RectF();
    @Nullable private MiniatureGeometry.Room mRoom;
    private int mIme;
    /** Set while {@link #leave} takes the screen down: nothing is placed (the shell stays at full size). */
    private boolean mTearingDown;

    /** Sets a top-anchored, full-width view's margins and height; {@code right} below 0 wraps its width. */
    private static void setFrame(@NonNull View view, int left, int top, int right, int height) {
        setFrame(view, left, top, right, height,
            right < 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static void setFrame(@NonNull View view, int left, int top, int right, int height, int width) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        int gravity = Gravity.TOP | Gravity.START;
        int rightMargin = Math.max(0, right);
        if (params.gravity == gravity && params.leftMargin == left && params.topMargin == top
            && params.rightMargin == rightMargin && params.height == height && params.width == width
            && params.bottomMargin == 0) return;
        params.gravity = gravity;
        params.leftMargin = left;
        params.topMargin = top;
        params.rightMargin = rightMargin;
        params.bottomMargin = 0;
        params.height = height;
        params.width = width;
        view.setLayoutParams(params);
    }

    /** A view anchored at the overlay's top, full width, {@code height} tall (set by {@link #place}). */
    @NonNull
    private static FrameLayout.LayoutParams topParams(int height) {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height,
            Gravity.TOP | Gravity.START);
    }

    /**
     * The system keyboard moved: {@code imeBottomPx} is its reach up from the window's bottom, 0
     * while it is down. The activity calls this from its one inset dispatch: the overlay's own
     * listener never hears the keyboard, because the editor layer stands beside the root view,
     * which consumes the insets, and under targetSdk 28 a consumed dispatch stops at the first
     * sibling. The sheet then stands above the keyboard (a text field on it has focus).
     */
    public void onImeMoved(int imeBottomPx) {
        int ime = Math.max(0, imeBottomPx);
        if (ime == mImeBottomPx) return;
        mImeBottomPx = ime;
        FrameLayout overlay = mOverlay;
        if (overlay != null) overlay.post(this::place);
    }

    /**
     * The whole height of the card holding the focused field, px, for {@link
     * MiniatureGeometry.Pose#cardTop(MiniatureGeometry.Room, int, int)}; 0 when no field in a card
     * has focus. The card's chrome around the outermost scroll holding the field plus everything
     * that scroll holds; not the scroll's bottom padding, which keeps the navigation bar clear at rest and none
     * above a keyboard. The Layout tab's table filters as it is searched, so its search counts as
     * too tall and keeps all the room: it does not move as the results narrow.
     */
    private int focusedCardWholePx(@NonNull FrameLayout overlay) {
        View focus = overlay.findFocus();
        if (!(focus instanceof android.widget.EditText)) return 0;
        View card = focus;
        ScrollView scroll = null;
        while (card.getParent() instanceof View && card.getParent() != overlay) {
            card = (View) card.getParent();
            if (card instanceof ScrollView) scroll = (ScrollView) card;
        }
        if (card.getParent() != overlay) return 0;
        // The table's search, not the selected item's form in the strip over it (that stands whole).
        if (scroll != null && scroll == mShelfScroll) return Integer.MAX_VALUE;
        if (scroll == null) scroll = firstScroll(card);
        if (scroll == null || scroll.getChildCount() == 0) return 0;
        return card.getHeight() - scroll.getHeight() + scroll.getPaddingTop() + scroll.getChildAt(0).getHeight();
    }

    @Nullable
    private static ScrollView firstScroll(@NonNull View view) {
        if (view instanceof ScrollView) return (ScrollView) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            ScrollView found = firstScroll(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    /** {@link #focusedCardWholePx} as {@link #place} last read it; {@link #stand} reads the same. */
    private int mCardWholePx;

    /** The system keyboard's reach up from the window's bottom, px; 0 while it is down. */
    private int mImeBottomPx;
    private final int[] mAtWindow = new int[2];

    // ---------------------------------------------------------------- the miniature's screen

    /** The tabs of {@code card}, for a test or a picture report; null where it has none or is not built. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    EditCardTabs tabsOf(@NonNull Card card) {
        return mTabs[card.ordinal()];
    }

    /** The sheet as {@link SheetTouchFrame} moves it: a drag on the card or the handle carries it along. */
    @NonNull private final SheetTouchFrame.Sheet mSheetDrags = new SheetTouchFrame.Sheet() {
        @Override public boolean isSheetCard(@NonNull View child) {
            for (View card : new View[] {mCard, mGlobalCard, mWallpaperCard, mHomeCard, mBarCard, mPanesCard,
                mList, mShelfCard}) {
                if (card == child) return true;
            }
            return mThingCardViews.containsValue(child);
        }

        @Override public boolean isHandle(@NonNull View child) {
            return child == mHandle;
        }

        @Override public float travel() {
            return mArranging ? 0f : mCardTravel;
        }

        @Override @NonNull public SheetRise rise() {
            return mRise;
        }
    };

    /** The screen as the sheet's height moves it: laid out as it leaves a height and as it lands, drawn between. */
    @NonNull private final SheetRise.Listener mRiseListener = new SheetRise.Listener() {
        @Override public void lifted() {
            place();
        }

        @Override public void moved() {
            MiniatureGeometry.Pose low = mLowPose;
            MiniatureGeometry.Pose raised = mPose;
            Miniature miniature = mMiniature;
            if (low == null || raised == null) return;
            // The shell's transform stands the views too (stand()); without a shell they stand alone.
            if (miniature == null || !miniature.hold(low, raised, mRise.at(), mShellAt[0], mShellAt[1])) {
                stand(low, raised, mRise.at());
            }
        }

        @Override public void landed() {
            place();
            if (mCrtRowsDue) revealCrtRows();
        }
    };

    /** The sheet goes to its raised or its low height; the miniature shrinks and grows with it. */
    @androidx.annotation.VisibleForTesting
    void setSheetRaised(boolean raised) {
        if (mRise.raised() == raised && !mRise.moving()) return;
        mRise.settle(raised, 0f, mArranging ? 0f : mSheetTravel);
    }

    /** Whether the sheet stands raised, for a test. */
    @androidx.annotation.VisibleForTesting
    boolean sheetRaised() {
        return mRise.raised();
    }

    /** The screen as last placed, for a test; null before the first layout. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    MiniatureGeometry.Pose pose() {
        return mPose;
    }

    /** The sheet's handle, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View handle() {
        return mHandle;
    }

    /** The miniature as drawn now (mid-glide too), in the overlay's px, for a test. */
    @androidx.annotation.VisibleForTesting
    @NonNull
    android.graphics.RectF drawnMiniature() {
        return mDrawn;
    }

    /** The Keyboard preview button, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View previewKeyboardButton() {
        return mShowKeyboard;
    }

    /** The Layout tab's table's scroll (its search and tiles), for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    ScrollView shelfScroll() {
        return mShelfScroll;
    }

    /** The preview buttons' column, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View previewColumn() {
        return mPreviewColumn;
    }

    /** The Command palette preview button, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    View previewPaletteButton() {
        return mShowPalette;
    }

    /** The ring view, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    EditOutlinesView ringView() {
        return mOutlines;
    }

    /** Reads the things and the store again, as a change in a provider does, for a test. */
    @androidx.annotation.VisibleForTesting
    void refreshNow() {
        refresh();
    }

    /** The strip of things, for a test. */
    @androidx.annotation.VisibleForTesting
    @Nullable
    EditThingStrip thingStrip() {
        return mThingStrip;
    }

    /** The sheet's handle: a tap toggles its height, a drag up raises it and a drag down lowers it. */
    @NonNull
    private View buildHandle(@NonNull Context context) {
        FrameLayout handle = new FrameLayout(context);
        handle.setContentDescription(context.getString(R.string.edit_mode_sheet_handle));
        handle.setClickable(true);
        handle.setOnClickListener(view -> setSheetRaised(!mRise.raised()));
        View pill = new View(context);
        pill.setBackground(com.termux.app.surfaces.EditSurfaceLook.raisedPill(context, false, dp(2)));
        pill.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        handle.addView(pill, new FrameLayout.LayoutParams(dp(36), dp(4), Gravity.CENTER));
        return handle;
    }

    /**
     * The preview buttons beside the miniature: Home, Workspace, Keyboard (only while a Workspace
     * shows) and Command palette. They change what the miniature shows and select nothing.
     */
    @NonNull
    private LinearLayout buildPreviewColumn(@NonNull Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        // They stand on the stage, in its colours.
        com.termux.app.surfaces.EditSurfaceLook.StageLook stage =
            com.termux.app.surfaces.EditSurfaceLook.stageLook(context);
        int ink = stage.ink;
        int accent = stage.accent;
        int onAccent = stage.onAccent;
        mShowHome = previewButton(context, column, R.drawable.ic_ms_home, R.string.edit_mode_preview_home,
            ink, accent, onAccent, view -> showHome());
        mShowWorkspace = previewButton(context, column, R.drawable.ic_ms_desktop_windows,
            R.string.edit_mode_preview_workspace, ink, accent, onAccent, view -> showWorkspace());
        mShowKeyboard = previewButton(context, column, R.drawable.ic_ms_keyboard,
            R.string.edit_mode_preview_keyboard, ink, accent, onAccent, view -> toggleKeyboardPreview());
        mShowPalette = previewButton(context, column, R.drawable.ic_ms_keyboard_command_key,
            R.string.edit_mode_preview_palette, ink, accent, onAccent, view -> togglePalettePreview());
        if (!(mHost instanceof MiniatureHost)) mShowPalette.setVisibility(View.GONE);
        if (!(mHost instanceof PlaceHost)) {
            mShowHome.setVisibility(View.GONE);
            mShowWorkspace.setVisibility(View.GONE);
        }
        return column;
    }

    @NonNull
    private static EditGlyphButton previewButton(@NonNull Context context, @NonNull LinearLayout column,
                                                 int glyph, int name, int ink, int accent, int onAccent,
                                                 @NonNull View.OnClickListener click) {
        EditGlyphButton button = new EditGlyphButton(context, glyph, ink, accent, onAccent);
        button.square();
        button.dim(true);
        button.say(context.getString(name));
        button.setOnClickListener(click);
        column.addView(button);
        return button;
    }

    /** Brings {@code place} into the miniature; leaving goes back from it as from a door's move. */
    private void showPlace(int place) {
        if (!(mHost instanceof PlaceHost)) return;
        PlaceHost host = (PlaceHost) mHost;
        putPreviewsDown();
        if (host.frontPage() != place && goTo(host, place)) mMovedTo = place;
        // A thing the other place hides leaves the selection: it falls back to the place in front's card.
        refresh();
        place();
    }

    /** Home, or with Home itself showing already its next page, round to the first. */
    private void showHome() {
        if (!(mHost instanceof PlaceHost)) return;
        PlaceHost host = (PlaceHost) mHost;
        if (host.frontPage() != EditPlaces.HOME || previewUp()) {
            showPlace(EditPlaces.HOME);
            return;
        }
        int next = EditPlaces.next(host.homePage(), 0, host.homePageCount());
        if (next != EditPlaces.STAY) host.goToHomePage(next);
        refresh();
        place();
    }

    /**
     * The Workspace a Workspace card would bring ({@link EditPlaces#target}), else the last or the
     * first; with one showing already, the next one, round to the first.
     */
    private void showWorkspace() {
        if (!(mHost instanceof PlaceHost)) return;
        PlaceHost host = (PlaceHost) mHost;
        int front = host.frontPlace();
        if (front != EditPlaces.HOME) {
            int next = previewUp() ? EditPlaces.STAY : EditPlaces.next(front, 1, host.workspacesToShow());
            if (next == EditPlaces.STAY) {
                putPreviewsDown();
            } else if (goTo(host, next)) {
                // Among Workspaces the user moves on, and leaving stays there; only a visit that
                // began on Home goes back to it.
                if (mStartPlace > EditPlaces.HOME) {
                    mStartPlace = next;
                    mMovedTo = EditPlaces.STAY;
                } else {
                    mMovedTo = next;
                }
            }
            refresh();
            place();
            return;
        }
        int to = EditPlaces.target(Card.WINDOWS, host.frontPlace(), host.lastWorkspace(),
            host.workspaceCount(), mHoldsPane, mHoldsTerminal);
        if (to == EditPlaces.STAY) to = host.lastWorkspace() > EditPlaces.HOME ? host.lastWorkspace() : 1;
        showPlace(to);
    }

    /** Whether the palette or a keyboard the preview raised covers the place: its button's tap only puts that down. */
    private boolean previewUp() {
        return (mHost instanceof MiniatureHost && ((MiniatureHost) mHost).paletteShown())
            || mKeyboard.raised();
    }

    private void toggleKeyboardPreview() {
        mKeyboard.toggle();
        place();
    }

    private void togglePalettePreview() {
        if (!(mHost instanceof MiniatureHost)) return;
        MiniatureHost host = (MiniatureHost) mHost;
        boolean show = !host.paletteShown();
        if (show) mKeyboard.note();
        host.showPalette(show);
        place();
    }

    /** Home and Workspace show the place itself: the palette and a keyboard the preview raised go down. */
    private void putPreviewsDown() {
        putPaletteDown();
        mKeyboard.lowerRaised();
    }

    /** Puts the palette in the miniature down; false when none is up. */
    private boolean putPaletteDown() {
        if (!(mHost instanceof MiniatureHost) || !((MiniatureHost) mHost).paletteShown()) return false;
        ((MiniatureHost) mHost).showPalette(false);
        return true;
    }

    /**
     * While the palette preview is up the miniature shows only the palette: the ring and the
     * widgets' handles and tags go, and presses on the miniature go nowhere; they come back when it
     * goes down.
     */
    private void syncPalettePreview() {
        boolean covers = mHost instanceof MiniatureHost && ((MiniatureHost) mHost).paletteShown();
        if (!mSelection.cover(covers)) return;
        if (mOutlines != null) mOutlines.setVisibility(covers ? View.INVISIBLE : View.VISIBLE);
        for (ThingProvider provider : mThings.providers()) provider.selectionChanged(mSelection);
    }

    /** The preview buttons as the miniature stands: the one showing lit, Keyboard only on a Workspace. */
    private void refreshPreview() {
        syncPalettePreview();
        boolean placed = mHost instanceof PlaceHost;
        boolean onHome = placed && ((PlaceHost) mHost).frontPlace() == EditPlaces.HOME;
        if (mShowHome != null) {
            boolean page = onHome && !onAssistant();
            lightPreview(mShowHome, page);
            stepPreview(mShowHome, page ? ((PlaceHost) mHost).homePage() : -1,
                page ? ((PlaceHost) mHost).homePageCount() : 0,
                R.string.edit_mode_preview_home, R.string.edit_mode_preview_next_home);
        }
        if (mShowWorkspace != null) {
            boolean onWorkspace = placed && !onHome;
            lightPreview(mShowWorkspace, onWorkspace);
            stepPreview(mShowWorkspace, onWorkspace ? ((PlaceHost) mHost).frontPlace() - 1 : -1,
                onWorkspace ? ((PlaceHost) mHost).workspacesToShow() : 0,
                R.string.edit_mode_preview_workspace, R.string.edit_mode_preview_next_workspace);
        }
        DockBoard board = mArranging ? board() : null;
        if (mShowKeyboard != null) {
            setVisible(mShowKeyboard, board != null || !onHome);
            lightPreview(mShowKeyboard, board != null ? board.typingShown() : mHost.isKeyboardShown());
        }
        if (mShowPalette != null && mHost instanceof MiniatureHost) {
            setVisible(mShowPalette, !mArranging);
            lightPreview(mShowPalette, ((MiniatureHost) mHost).paletteShown());
        }
    }

    /**
     * A place button whose place is showing says which of its {@code count} it is, {@code at} from
     * 0, and that another tap shows the next; with one or none it only names its place.
     */
    private void stepPreview(@NonNull EditGlyphButton button, int at, int count, int name, int next) {
        boolean steps = count > 1 && at >= 0 && at < count;
        button.dots(steps ? count : 0, at);
        Context context = button.getContext();
        button.say(context.getString(steps ? next : name));
        ViewCompat.setStateDescription(button, steps
            ? context.getString(R.string.edit_mode_preview_step, at + 1, count) : null);
    }

    private static void lightPreview(@NonNull EditGlyphButton button, boolean lit) {
        if (button.isSelected() == lit && button.getTag() != null) return;
        button.setTag(Boolean.TRUE);
        button.setSelected(lit);
        if (lit) button.fill();
        else button.dim(true);
    }

    /** A tap on the strip: selects that thing (and brings its place, as a door does). */
    private void stripTap(@NonNull String thing) {
        if (mListShown) hideList();
        selectThing(thing, false, true);
    }

    /** The strip's chip a selection lights: the thing itself, or the Dock for a Dock item or row. */
    @Nullable
    static String stripThingOf(@Nullable String selected, @Nullable String parent) {
        if (selected == null) return null;
        for (String thing : EditThingStrip.THINGS) if (thing.equals(selected)) return thing;
        return ThingIds.DOCK.equals(parent) ? ThingIds.DOCK : null;
    }

    // ---------------------------------------------------------------- the Dock card

    /**
     * The Dock card (the control bar, shown as Dock since #482), one run of rows the Dock things'
     * section lays out ({@link com.termux.app.controlbar.dock.editor.DockThings.EditMode}): the way to
     * Edit Dock, Opacity and Blur (the bar's own, with Follow Global; its Margin is Global's one Margin
     * since #499), Form, and the Dock's side and size in landscape.
     * Where status stands, how it looks and what it shows are the Status bar's card.
     */
    @NonNull
    private View buildBarCard(@NonNull Context context) {
        ScrollView scroll = scrollPanel(context);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        card.setPadding(pad, pad, pad, pad / 2);
        nameCard(scroll, R.string.edit_mode_card_control_bar);
        scroll.addView(card);
        EditSession.Bar bar = barSettings();
        if (bar == null) return scroll;

        // Opacity and Blur are one view: the Dock section stands it under the way to Edit Dock, and
        // with no section (or while it is bare) it stands here on its own.
        LinearLayout look = new LinearLayout(context);
        look.setOrientation(LinearLayout.VERTICAL);
        mRows.add(addOwnRow(context, look, TrmxSurface.CONTROL_BAR, TrmxProperty.OPACITY,
            R.string.edit_mode_opacity));
        mRows.add(addOwnRow(context, look, TrmxSurface.CONTROL_BAR, TrmxProperty.BLUR,
            R.string.edit_mode_blur));
        mDockLookRows = look;
        mDockColumn = card;

        // Form and the Dock's side in landscape go under them. Apps per page and the icons' rows are the Pinned apps item's: its form stands them. All are kept here and moved into
        // each rebuild of the Dock's cards.
        LinearLayout appearanceExtras = tabGroup(context);
        if (paneSettings() != null) {
            labelled(context, appearanceExtras, R.string.dock_things_form, choiceRow(context, mFormChips,
                EditSession.Keyed.DOCK_FORM,
                new String[] {EditSession.Keyed.DOCK_DOCKED, EditSession.Keyed.DOCK_FLOATING},
                new String[] {context.getString(R.string.appearance_form_docked),
                    context.getString(R.string.appearance_form_floating)}));
        }
        LinearLayout rail = new LinearLayout(context);
        rail.setOrientation(LinearLayout.HORIZONTAL);
        String[] sides = {EditSession.Bar.RAIL_LEFT, EditSession.Bar.RAIL_RIGHT};
        int[] sideNames = {R.string.edit_mode_rail_left, R.string.edit_mode_rail_right};
        for (int i = 0; i < sides.length; i++) {
            String side = sides[i];
            mRailChips.add(new Chip(side, addChip(context, rail, context.getString(sideNames[i]),
                view -> {
                    if (mSession == null) return;
                    mSession.setBarRailSide(side);
                    refresh();
                })));
        }
        labelled(context, appearanceExtras, R.string.edit_mode_rail_side, rail);
        // No number, as the apps' Icon size has none: past its own size it would read over 100%.
        RowViews railSize = addSliderRow(context, appearanceExtras, EditSession.Setting.BAR_RAIL_SIZE, null, null,
            TERMUX_APP.MIN_TRMX_BAR_RAIL_SIZE, TERMUX_APP.MAX_TRMX_BAR_RAIL_SIZE,
            TERMUX_APP.STEP_TRMX_BAR_RAIL_SIZE, R.string.edit_mode_percent,
            R.string.edit_mode_rail_size, () -> {
                EditSession.Bar dock = barSettings();
                return dock == null ? TERMUX_APP.DEFAULT_VALUE_TRMX_BAR_RAIL_SIZE : dock.railSize();
            });
        railSize.value.setVisibility(View.GONE);
        mRows.add(railSize);
        mDockAppearanceRows = appearanceExtras;

        LinearLayout appsRows = tabGroup(context);
        // No number: the Dock beside the card shows the size as it changes.
        mDockIconSize = addSliderRow(context, appsRows, EditSession.Setting.BAR_ICON_SIZE, null, null,
            DockIconSteps.LEAST_SIZE, DockIconSteps.FULL_SIZE, DockIconSteps.SIZE_STEP, R.string.edit_mode_percent,
            R.string.edit_mode_icon_size, () -> {
                EditSession.Bar dock = barSettings();
                return dock == null ? DockIconSteps.FULL_SIZE
                    : DockIconSteps.shownSize(dock.appIconSize(), dock.largestAppIconSize());
            });
        mDockIconSize.value.setVisibility(View.GONE);
        mDockGapStepper = addStepperRow(context, appsRows, R.string.edit_mode_dock_icon_spacing,
            R.string.edit_mode_dock_icon_spacing_less, R.string.edit_mode_dock_icon_spacing_more,
            EditSession.Setting.BAR_GAP);
        mAppsStepper = addStepperRow(context, appsRows, R.string.edit_mode_apps_per_page,
            R.string.edit_mode_apps_per_page_fewer, R.string.edit_mode_apps_per_page_more,
            EditSession.Setting.BAR_APPS);
        // On the Pinned apps card, one pill each as the card's own Width and Height steppers.
        for (Stepper stepper : new Stepper[] {mDockGapStepper, mAppsStepper}) {
            if (stepper.value.getParent() instanceof LinearLayout) {
                StepperPill.dress((LinearLayout) stepper.value.getParent(), stepper.fewer, stepper.value,
                    stepper.more);
            }
        }
        mDockAppsRows = appsRows;

        Thing dockThing = mThings.find(ThingIds.DOCK);
        if (mDockSection != null && dockThing != null) {
            card.addView(mDockSection.build(context, dockThing), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            standBareDockTabs();
        }
        return scroll;
    }

    /**
     * When the Dock section left Opacity and Blur out (it is bare, with no Dock to arrange) they
     * stand on the card itself instead.
     */
    private void standLookRowsIfBare() {
        LinearLayout look = mDockLookRows;
        if (look == null || look.getParent() != null) return;
        standBareDockTabs();
    }

    /**
     * The Dock card with no grid section (no Dock to arrange): its own tab row, Appearance holding
     * Opacity, Blur, Form and the Dock's side in landscape, Layout the rows edit mode keeps.
     */
    private void standBareDockTabs() {
        LinearLayout look = mDockLookRows;
        LinearLayout column = mDockColumn;
        LinearLayout appearanceExtras = mDockAppearanceRows;
        LinearLayout layoutExtras = mDockAppsRows;
        if (look == null || column == null || appearanceExtras == null
            || layoutExtras == null || look.getParent() != null) return;
        // The apps rows may still stand in a Pinned apps form put away since.
        if (layoutExtras.getParent() instanceof ViewGroup) ((ViewGroup) layoutExtras.getParent()).removeView(layoutExtras);
        if (appearanceExtras.getParent() instanceof ViewGroup) ((ViewGroup) appearanceExtras.getParent()).removeView(appearanceExtras);
        LinearLayout appearance = tabGroup(look.getContext());
        appearance.addView(look, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        appearance.addView(appearanceExtras, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout layout = tabGroup(look.getContext());
        layout.addView(layoutExtras, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        addTabs(look.getContext(), column, Card.BAR, new int[] {R.string.edit_mode_tab_appearance,
            R.string.edit_mode_tab_layout}, appearance, layout);
    }

    /** The Dock's own look rows (Opacity, Blur) for the Dock section to stand, or null. */
    @Nullable
    public View dockLookRows() {
        return mDockLookRows;
    }

    /** The Dock card's Form and side-in-landscape rows, kept for the Dock's cards to stand. */
    @Nullable public View dockAppearanceRows() {
        return mDockAppearanceRows;
    }

    /** The Apps item's rows (Icon size, Spacing, Apps per page), for its card to stand. */
    @Nullable public View dockAppsRows() {
        return mDockAppsRows;
    }

    /** What the Icon size slider writes for {@code size}: its end is the largest that fits, whatever that comes to. */
    private int storedIconSize(int size) {
        EditSession.Bar bar = barSettings();
        return bar == null ? size : DockIconSteps.storedSize(size, bar.largestAppIconSize());
    }

    /** What of the Dock is open: 0 its card, 1 Edit Dock. */
    public int dockTab() {
        return mCardTab[Card.BAR.ordinal()];
    }

    /**
     * Whether Edit Dock itself is what was opened, as from Settings: Back leaves edit mode there. Opened on the edit page,
     * by the card's row or a tap on the Dock in the miniature, Back goes to the Dock's card.
     */
    private boolean mBoardIsTheDoor;

    /** The Dock card's Edit Dock row. */
    public void openDockFromCard() {
        setDockTab(DOCK_LAYOUT_TAB);
    }

    /** The Dock card (0) or Edit Dock (1): written down for the carry, the sheet fits the new height. */
    public void setDockTab(int tab) {
        if (mCardTab[Card.BAR.ordinal()] == tab) return;
        mCardTab[Card.BAR.ordinal()] = tab;
        if (isOpen() && board() != null) {
            // Layout is the board in the miniature's place; Appearance brings the miniature back.
            selectThing(ThingIds.DOCK, false, false);
            restoreTab(Card.BAR, tab);
        }
        refresh();
        place();
    }

    @Nullable private LinearLayout mDockLookRows;
    @Nullable private LinearLayout mDockAppearanceRows;
    @Nullable private LinearLayout mDockAppsRows;
    @Nullable private LinearLayout mDockColumn;

    /** The Dock card as the settings hold it: its Form, the rail's side and the apps per page. */
    private void refreshBar(int accent) {
        EditSession.Bar bar = barSettings();
        if (bar == null) return;
        if (mOpenCard == Card.BAR) {
            for (Chip chip : mRailChips) showChip(chip.view, chip.value.equals(bar.railSide()), accent);
            EditSession.Keyed keyed = paneSettings();
            if (keyed != null) for (Chip chip : mFormChips) showKeyedChip(chip, keyed, accent);
        }
        // The Pinned apps item's rows stand in its form on the Layout tab, where no card is open:
        // they are kept true whenever the Dock is what is worked on.
        if (mOpenCard != Card.BAR && !mArranging) return;
        int capacity = bar.appsPerPageCapacity();
        int apps = com.termux.app.controlbar.AppDeckLayout.shownPerPage(bar.appsPerPage(), capacity);
        showStepper(mAppsStepper, apps, 1, capacity <= 0 ? apps : capacity, accent);
        if (mDockIconSize != null && mDockGapStepper != null) {
            Context context = mDockGapStepper.value.getContext();
            RowViews size = mDockIconSize;
            // The track ends at the largest icon that fits where the apps stand now.
            int steps = (DockIconSteps.mostSize(bar.largestAppIconSize()) - size.min) / size.step;
            if (!size.dragging && size.slider.getMax() != steps) size.slider.setMax(steps);
            EditSliderRow.showRow(context, size.slider, size.value, false, size.min, size.step, size.valueText,
                size.reader.read(), size.dragging);
            int gap = bar.appGap();
            showStepper(mDockGapStepper, gap < 0
                    ? context.getString(R.string.edit_mode_dock_icon_spacing_auto) : String.valueOf(gap),
                gap >= 0, gap < DockIconSteps.MOST_GAP, accent);
        }
    }

    // ---------------------------------------------------------------- the Workspace card

    /**
     * The Workspace card (#451, the Windows card until #482), one card for every pane kind, its tabs
     * named as the Global card's are. Look: the Screen effect, which lies over every pane and dresses
     * the bars, then Opacity and Blur (the panes' own, with Follow Global), Rim colour, Wallpaper tint
     * and Unfocused dim. Shape: Corner radius (the panes' own, with Follow Global), Padding between panes
     * (Global's Margin is the air at the screen's edges), the Title bar's side, whether a terminal or a
     * Display alone in its window keeps its frame, and where the Workspaces stand. Terminal: the terminals' text size, font and cursor, written where Settings
     * writes them, so every terminal wears them as the card changes. Display: the Display's scale,
     * touch and keyboard.
     */
    @NonNull
    private View buildPanesCard(@NonNull Context context) {
        ScrollView scroll = scrollPanel(context);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        card.setPadding(pad, pad, pad, pad / 2);
        nameCard(scroll, R.string.edit_mode_card_windows);
        scroll.addView(card);
        EditSession.Keyed keyed = paneSettings();
        if (keyed == null) return scroll;

        // Look and Shape, as the Global card has them: the panes' glass first, their geometry beside it.
        LinearLayout look = tabGroup(context);
        if (com.termux.app.terminal.PaneRetroEffect.available()) addEffectRows(context, look, keyed);
        mRows.add(addOwnRow(context, look, TrmxSurface.WINDOWS, TrmxProperty.OPACITY,
            R.string.edit_mode_opacity));
        mRows.add(addOwnRow(context, look, TrmxSurface.WINDOWS, TrmxProperty.BLUR,
            R.string.edit_mode_blur));
        // What a bare window wears none of: dimmed while one stands in front, still movable.
        LinearLayout framesLook = framedOnlyGroup(context, look);
        addRimColourRow(context, framesLook);
        addWorkspaceTint(context, framesLook);
        mRows.add(addSliderRow(context, framesLook,
            EditSession.Setting.keyedNumber(EditSession.Keyed.UNFOCUSED_DIM), null, null, 0, 60, 5,
            R.string.edit_mode_percent, R.string.edit_mode_unfocused_dim,
            () -> keyedNumber(keyed, EditSession.Keyed.UNFOCUSED_DIM)));
        framedOnlyNote(context, look);

        // A terminal alone in its window goes bare unless its switch is on (2026-12-16), a Linux app
        // or the Display likewise: both stand over the rows only a framed window wears.
        LinearLayout shape = tabGroup(context);
        keyedSwitch(context, shape, R.string.edit_mode_frame_single_terminal, EditSession.Keyed.FRAME_SINGLE_PANE, true);
        keyedSwitch(context, shape, R.string.edit_mode_frame_single_display, EditSession.Keyed.FRAME_SINGLE_DISPLAY, true);
        LinearLayout framesShape = framedOnlyGroup(context, shape);
        // The windows' Corners follow Global's until moved; the marker puts them back.
        EditSession.Setting paneCorners = EditSession.Setting.keyedNumber(EditSession.Keyed.PANE_CORNERS);
        Follow paneCornersFollow = new Follow() {
            @Override public boolean holdsOwn() {
                return keyedNumber(keyed, EditSession.Keyed.PANE_CORNERS) >= 0;
            }
            @Override public void followGlobal() {
                if (mSession != null) mSession.set(paneCorners,
                    com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP
                        .TRMX_WINDOWS_CORNERS_FOLLOW_GLOBAL);
            }
        };
        mRows.add(addSliderRow(context, framesShape, paneCorners, null, null, paneCornersFollow, 0,
            CORNERS_MAX_DP, 1, R.string.edit_mode_dp, R.string.edit_mode_corners,
            () -> com.termux.app.tiling.desktop.PaneLookSettings.cornersDp(
                keyedNumber(keyed, EditSession.Keyed.PANE_CORNERS), mHost.looks())));
        mRows.add(addSliderRow(context, framesShape,
            EditSession.Setting.keyedNumber(EditSession.Keyed.TILE_GAP), null, null,
            com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MIN_TRMX_WINDOWS_TILE_GAP,
            com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.MAX_TRMX_WINDOWS_TILE_GAP,
            1, R.string.edit_mode_dp, R.string.edit_mode_gap,
            () -> keyedNumber(keyed, EditSession.Keyed.TILE_GAP)));
        framedOnlyNote(context, shape);
        labelled(context, shape, R.string.edit_mode_title_bar,
            choiceRow(context, mTitleBarChips, EditSession.Keyed.TITLE_BAR,
                new String[] {"top", "bottom", "off"}, new String[] {
                    context.getString(R.string.edit_mode_title_bar_top),
                    context.getString(R.string.edit_mode_title_bar_bottom),
                    context.getString(R.string.edit_mode_title_bar_off)}));
        // Where the Workspaces stand against Home: the setting Settings has, switched here too.
        if (keyed.get(EditSession.Keyed.WORKSPACES_PLACE) != null) {
            labelled(context, shape, R.string.edit_mode_workspaces_place,
                choiceRow(context, mWorkspacesPlaceChips, EditSession.Keyed.WORKSPACES_PLACE,
                    new String[] {"below", "beside"}, new String[] {
                        context.getString(R.string.edit_mode_workspaces_below),
                        context.getString(R.string.edit_mode_workspaces_beside)}));
        }
        // The setting Settings > Workspace has, switched here too.
        if (keyed.get(EditSession.Keyed.FOLD_TABS) != null) {
            keyedSwitch(context, shape, R.string.edit_mode_fold_tabs, EditSession.Keyed.FOLD_TABS, false);
        }

        // Terminal: the terminals' text look, written where Settings writes it. Their colours and
        // Adaptive legibility are Global's Colour and Reading tabs.
        LinearLayout textTab = tabGroup(context);
        int[] fontSizes = mHost instanceof PanesHost
            ? ((PanesHost) mHost).fontSizeRangeDp()
            : new int[] {PanesHost.FONT_SIZE_MIN_DP, PanesHost.FONT_SIZE_MAX_DP};
        mRows.add(addSliderRow(context, textTab,
            EditSession.Setting.keyedNumber(EditSession.Keyed.FONT_SIZE), null, null, fontSizes[0],
            Math.max(fontSizes[0], fontSizes[1]), 1, R.string.edit_mode_dp,
            R.string.edit_mode_font_size, () -> keyedNumber(keyed, EditSession.Keyed.FONT_SIZE)));
        addFontRow(context, textTab, keyed);
        labelled(context, textTab, R.string.edit_mode_cursor, choiceRow(context, mCursorChips, EditSession.Keyed.CURSOR_STYLE,
            new String[] {"block", "bar", "underline"}, new String[] {
                context.getString(R.string.edit_mode_cursor_block),
                context.getString(R.string.edit_mode_cursor_bar),
                context.getString(R.string.edit_mode_cursor_underline)}));
        textTab.addView(sampleStrip(context, R.string.edit_mode_cursor_animation, mAnimationTiles,
            EditSession.Keyed.CURSOR_BLINK, context.getResources().getStringArray(
                R.array.appearance_editor_cursor_animation_values), context.getResources().getStringArray(
                R.array.appearance_editor_cursor_animation_entries)));
        for (SampleChoice choice : mAnimationTiles) {
            choice.tile.animate(com.termux.view.CursorAnimation.fromId(choice.value), !"off".equals(choice.value));
        }
        String[] trails = context.getResources().getStringArray(
            R.array.appearance_editor_cursor_trail_values);
        textTab.addView(sampleStrip(context, R.string.edit_mode_cursor_trail, mTrailTiles,
            EditSession.Keyed.CURSOR_TRAIL, trails, context.getResources().getStringArray(
                R.array.appearance_editor_cursor_trail_entries)));
        for (SampleChoice choice : mTrailTiles) {
            choice.tile.trail("off".equals(choice.value) ? null
                : com.termux.app.terminal.CursorTrailStyle.fromId(choice.value));
        }
        // The cursors play once when their strips come into view; a pick plays its own again.
        mTrailTiles.get(0).cell.addOnLayoutChangeListener((view, l, t, r, bottom, ol, ot, or, ob) -> {
            if (r - l > 0 && or - ol == 0) view.post(() -> {
                playTiles(mAnimationTiles, null);
                playTiles(mTrailTiles, null);
            });
        });
        LinearLayout displayTab = displayTab(context, keyed);
        addTabs(context, card, Card.WINDOWS, new int[] {R.string.edit_mode_tab_look,
            R.string.edit_mode_tab_shape, R.string.edit_mode_tab_text, R.string.edit_mode_tab_display},
            look, shape, textTab, displayTab);
        return scroll;
    }

    /** The Workspace card's rows for frames, which a bare window wears none of ({@link #refreshFramedOnly}). */
    @NonNull private final List<View> mFramedOnlyGroups = new ArrayList<>();
    /** The line under them that says so, shown while they are dimmed. */
    @NonNull private final List<View> mFramedOnlyNotes = new ArrayList<>();
    /** Whether they show dimmed now; null before the first refresh. */
    @Nullable private Boolean mFramedOnlyDimmed;

    /** A group in {@code tab} for rows only framed windows wear. */
    @NonNull
    private LinearLayout framedOnlyGroup(@NonNull Context context, @NonNull LinearLayout tab) {
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        tab.addView(group, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mFramedOnlyGroups.add(group);
        return group;
    }

    /** "Shows on windows with a frame.", under a {@link #framedOnlyGroup}; gone until they dim. */
    private void framedOnlyNote(@NonNull Context context, @NonNull LinearLayout tab) {
        TextView note = new TextView(context);
        note.setText(R.string.edit_mode_framed_windows_only);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        note.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFB0B0B0));
        note.setPadding(0, dp(2), 0, dp(8));
        note.setVisibility(View.GONE);
        tab.addView(note, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        mFramedOnlyNotes.add(note);
    }

    /**
     * Dims the rows for frames while a bare window stands in front: still movable, for framed windows, the line under them saying so. A change while
     * the card shows fades them over the window's own change; the first refresh sets them.
     */
    private void refreshFramedOnly() {
        boolean dim = mHost instanceof PanesHost && ((PanesHost) mHost).bareWindowInFront();
        if (mFramedOnlyDimmed != null && mFramedOnlyDimmed == dim) return;
        boolean fade = mFramedOnlyDimmed != null;
        mFramedOnlyDimmed = dim;
        float alpha = dim ? DISABLED_ALPHA : 1f;
        for (View group : mFramedOnlyGroups) {
            group.animate().cancel();
            if (fade && group.isAttachedToWindow()) {
                group.animate().alpha(alpha).setDuration(
                    com.termux.app.tiling.desktop.StackMotion.moveMs(group.getContext())).start();
            } else {
                group.setAlpha(alpha);
            }
        }
        for (View note : mFramedOnlyNotes) setVisible(note, dim);
    }

    /** The window in front turned bare or framed: the Workspace card's rows follow. */
    public void bareWindowChanged() {
        if (mOpenCard == Card.WINDOWS) refreshFramedOnly();
    }

    /**
     * The Workspace card's Display tab (developer, 2026-12-12): the Display's scale, its touch and
     * keyboard, these written where Settings › Linux apps › Display writes them. A row whose setting
     * has nothing to show (Auto keyboard before Linux apps are set up) is left out.
     */
    @NonNull
    private LinearLayout displayTab(@NonNull Context context, @NonNull EditSession.Keyed keyed) {
        LinearLayout tab = tabGroup(context);
        if (keyed.get(EditSession.Keyed.DISPLAY_SCALE) != null) {
            mRows.add(addSliderRow(context, tab,
                EditSession.Setting.keyedNumber(EditSession.Keyed.DISPLAY_SCALE), null, null,
                com.termux.app.x11.DisplayScaleSteps.SCALE_MIN, com.termux.app.x11.DisplayScaleSteps.SCALE_MAX,
                com.termux.app.x11.DisplayScaleSteps.SCALE_STEP, R.string.edit_mode_percent,
                R.string.edit_mode_display_scale,
                () -> keyedNumber(keyed, EditSession.Keyed.DISPLAY_SCALE)));
        }
        if (keyed.get(EditSession.Keyed.TOUCH_MODE) != null) {
            labelled(context, tab, R.string.settings_x11_touch_mode_title,
                choiceRow(context, mDisplayChips, EditSession.Keyed.TOUCH_MODE,
                    new String[] {com.termux.app.x11.X11AppSettings.TOUCH_TRACKPAD,
                        com.termux.app.x11.X11AppSettings.TOUCH_TOUCH,
                        com.termux.app.x11.X11AppSettings.TOUCH_DIRECT}, new String[] {
                        context.getString(R.string.settings_x11_app_touch_trackpad),
                        context.getString(R.string.settings_x11_app_touch_touch),
                        context.getString(R.string.settings_x11_app_touch_direct)}));
        }
        if (keyed.get(EditSession.Keyed.DISPLAY_ANDROID_KEYBOARD) != null) {
            keyedSwitch(context, tab, R.string.settings_x11_android_keyboard_title,
                EditSession.Keyed.DISPLAY_ANDROID_KEYBOARD, false);
        }
        if (keyed.get(EditSession.Keyed.DISPLAY_AUTO_KEYBOARD) != null) {
            keyedSwitch(context, tab, R.string.settings_x11_keyboard_follows_text_title,
                EditSession.Keyed.DISPLAY_AUTO_KEYBOARD, false);
        }
        return tab;
    }

    /**
     * The Font row of the Terminal tab: the chosen font's name at the end with a chevron, the whole
     * row one tap to the Fonts page of Settings, where a family is installed and picked.
     */
    private void addFontRow(@NonNull Context context, @NonNull LinearLayout group,
                            @NonNull EditSession.Keyed keyed) {
        if (keyed.get(EditSession.Keyed.FONT) == null) return;
        TextView name = EditRows.KIT.valueDoor(context, group, context.getString(R.string.edit_mode_font), view -> {
            if (mHost instanceof PanesHost) ((PanesHost) mHost).openFonts();
        });
        copyable((View) name.getParent(), EditModeControls.idOfTitle(R.string.edit_mode_font));
        mFontName = name;
        mFontNames.clear();
        if (mHost instanceof PanesHost) {
            for (String[] font : ((PanesHost) mHost).installedFonts()) mFontNames.put(font[0], font[1]);
        }
    }

    @Nullable private TextView mFontName;
    @NonNull private final java.util.Map<String, String> mFontNames = new java.util.HashMap<>();

    /** The Font row's name: the installed family's, or Default while no managed family is chosen. */
    private void refreshFontName(@NonNull EditSession.Keyed keyed) {
        TextView name = mFontName;
        if (name == null) return;
        Object id = keyed.get(EditSession.Keyed.FONT);
        String shown = id instanceof String && !((String) id).isEmpty()
            ? (mFontNames.containsKey(id) ? mFontNames.get(id) : (String) id)
            : name.getContext().getString(R.string.edit_mode_font_default);
        EditRows.KIT.showValue(name, shown);
    }

    // ---- Rim colour: three theme roles and a custom colour

    /**
     * Rim colour: a dot for each of the theme's Primary, Secondary and Tertiary, and a fourth, with a
     * pencil, in the last custom colour. A tap on the fourth opens a field for {@code #RRGGBB} or
     * {@code #RRGGBBAA} (the last pair is the rim's opacity: 00 draws none); a value that reads is
     * applied as one Undo step. The rim is always drawn: there is no switch.
     */
    private void addRimColourRow(@NonNull Context context, @NonNull LinearLayout group) {
        LinearLayout dots = inlineRow(context, group, R.string.edit_mode_rim_colour);
        String[] roles = {RimColour.PRIMARY, RimColour.SECONDARY, RimColour.TERTIARY};
        int[] names = {R.string.edit_mode_rim_primary, R.string.edit_mode_rim_secondary,
            R.string.edit_mode_rim_tertiary};
        for (int i = 0; i < roles.length; i++) {
            String role = roles[i];
            TextView dot = addDot(context, dots, context.getString(names[i]), view -> {
                if (mSession == null) return;
                closeRimField();
                mSession.setKeyedChoice(EditSession.Keyed.RIM_COLOUR, role);
                refresh();
            });
            mRimDots.add(new Chip(role, dot));
        }
        TextView custom = addDot(context, dots, context.getString(R.string.edit_mode_rim_custom),
            view -> toggleRimField());
        mRimCustomDot = custom;

        LinearLayout fieldRow = new LinearLayout(context);
        fieldRow.setOrientation(LinearLayout.HORIZONTAL);
        fieldRow.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.EditText field = new android.widget.EditText(context);
        field.setSingleLine(true);
        field.setHint(R.string.edit_mode_rim_field_hint);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        field.setContentDescription(context.getString(R.string.edit_mode_rim_custom));
        field.setOnTouchListener((view, event) -> {
            // Every path that shows the system keyboard asks the host first.
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN
                && mHost instanceof ThingHost) {
                ((ThingHost) mHost).onSystemImeRequested();
            }
            return false;
        });
        field.setOnEditorActionListener((view, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) return false;
            applyRimField();
            return true;
        });
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable text) {
                // Typing clears the error; a value that reads is applied on Done.
                if (field.getError() != null) field.setError(null);
            }
        });
        fieldRow.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fieldRow.addView(action(context, R.string.edit_mode_rim_apply, view -> applyRimField()));
        group.addView(fieldRow);
        setVisible(fieldRow, false);
        mRimField = field;
        mRimFieldRow = fieldRow;
    }

    @NonNull private final List<Chip> mRimDots = new ArrayList<>();
    @Nullable private TextView mRimCustomDot;
    @Nullable private android.widget.EditText mRimField;
    @Nullable private View mRimFieldRow;
    /** The last custom colour this visit wore, for the fourth dot while a role is chosen; 0: none yet. */
    private int mLastCustomRim;

    private void toggleRimField() {
        View row = mRimFieldRow;
        android.widget.EditText field = mRimField;
        if (row == null || field == null) return;
        if (row.getVisibility() == View.VISIBLE) {
            closeRimField();
            return;
        }
        EditSession.Keyed keyed = paneSettings();
        Object stored = keyed == null ? null : keyed.get(EditSession.Keyed.RIM_COLOUR);
        Integer custom = stored instanceof String && !RimColour.isRole((String) stored)
            ? RimColour.parseHex((String) stored) : null;
        // The field starts from the last custom colour, else from the colour in force.
        int shown = custom != null ? custom : mLastCustomRim != 0 ? mLastCustomRim
            : RimColour.resolve(field.getContext(), stored instanceof String ? (String) stored : null);
        field.setText(RimColour.formatHex(shown));
        field.setError(null);
        setVisible(row, true);
        if (mHost instanceof ThingHost) ((ThingHost) mHost).onSystemImeRequested();
        field.requestFocus();
        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
            field.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(field, 0);
        place();
    }

    private void closeRimField() {
        View row = mRimFieldRow;
        android.widget.EditText field = mRimField;
        if (row == null || field == null || row.getVisibility() != View.VISIBLE) return;
        setVisible(row, false);
        field.setError(null);
        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
            field.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
        place();
    }

    /** Done on the field: a colour that reads is worn (one Undo step) and the field closes; else it shows its error. */
    private void applyRimField() {
        android.widget.EditText field = mRimField;
        if (field == null || mSession == null) return;
        String stored = RimColour.storedForHex(field.getText().toString());
        if (stored == null) {
            field.setError(field.getContext().getString(R.string.edit_mode_rim_field_error));
            return;
        }
        Integer argb = RimColour.parseHex(stored);
        if (argb != null) mLastCustomRim = argb;
        mSession.setKeyedChoice(EditSession.Keyed.RIM_COLOUR, stored);
        closeRimField();
        refresh();
    }

    /** The rim dots as the setting holds them: the role or custom colour in force ringed. */
    private void refreshRimDots(@NonNull Context context, @NonNull EditSession.Keyed keyed, int accent) {
        if (mRimDots.isEmpty() || mRimCustomDot == null) return;
        Object value = keyed.get(EditSession.Keyed.RIM_COLOUR);
        String stored = value instanceof String ? (String) value : RimColour.PRIMARY;
        if (RimColour.LEGACY_ACCENT.equals(stored)) stored = RimColour.PRIMARY;
        for (Chip dot : mRimDots) {
            int colour = RimColour.resolve(context, dot.value) | 0xFF000000;
            showDot(dot.view, colour, dot.value.equals(stored), accent);
        }
        Integer custom = RimColour.isRole(stored) ? null : RimColour.parseHex(stored);
        if (custom != null) mLastCustomRim = custom;
        int face = custom != null ? custom : mLastCustomRim;
        showDot(mRimCustomDot, face, custom != null, accent);
        // The pencil, in whichever of the card's ink and surface colours reads against the dot.
        int ink = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF);
        int surface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, 0xFF1B1B1F);
        int under = androidx.core.graphics.ColorUtils.compositeColors(face, surface);
        int pencil = androidx.core.graphics.ColorUtils.calculateContrast(ink, under)
            >= androidx.core.graphics.ColorUtils.calculateContrast(surface, under) ? ink : surface;
        android.graphics.drawable.Drawable icon = androidx.core.content.ContextCompat.getDrawable(
            context, R.drawable.ic_ms_edit);
        if (icon != null) {
            icon = icon.mutate();
            icon.setTint(pencil);
            mRimCustomDot.setForeground(inDot(icon, 14));
        }
    }

    private static int keyedNumber(@NonNull EditSession.Keyed keyed, @NonNull String key) {
        Object value = keyed.get(key);
        return value instanceof Integer ? (Integer) value : 0;
    }

    /**
     * The colour scheme's chips: Wallpaper colours, the user's own colours when there are any to
     * go back to, then the built-in schemes by name.
     */
    @NonNull
    private LinearLayout schemeRow(@NonNull Context context) {
        List<String> values = new ArrayList<>();
        List<String> names = new ArrayList<>();
        values.add(com.termux.app.colours.TerminalColours.WALLPAPER);
        names.add(context.getString(R.string.edit_mode_scheme_wallpaper));
        if (mHost instanceof PanesHost && ((PanesHost) mHost).hasOwnColours()) {
            values.add(com.termux.app.colours.TerminalColours.OWN);
            names.add(context.getString(R.string.edit_mode_scheme_own));
        }
        for (com.termux.app.colours.TerminalSchemes.Scheme scheme
                : com.termux.app.colours.TerminalSchemes.all()) {
            values.add(scheme.id);
            names.add(scheme.name);
        }
        return choiceRow(context, mSchemeChips, EditSession.Keyed.SCHEME,
            values.toArray(new String[0]), names.toArray(new String[0]));
    }

    /** The Effects header: a tap shows or folds away the CRT extras and Adaptive legibility. */
    @NonNull
    private View effectsHeader(@NonNull Context context) {
        TextView header = text(context, R.string.edit_mode_effects, 15,
            com.google.android.material.R.attr.colorOnSurface);
        header.setPadding(0, dp(CARD_FIRST_CONTROL_GAP_DP), 0, dp(4));
        header.setMinHeight(dp(TOUCH_DP));
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundResource(selectableBorderless(context));
        header.setOnClickListener(view -> {
            mEffectsShown = !mEffectsShown;
            showEffects();
            place();
        });
        mEffectsHeader = header;
        showEffects();
        return header;
    }

    /** The Effects box and its header's arrow and spoken state as {@link #mEffectsShown} says. */
    private void showEffects() {
        if (mEffectsBox != null) setVisible(mEffectsBox, mEffectsShown);
        TextView header = mEffectsHeader;
        if (header == null) return;
        Context context = header.getContext();
        setText(header, context.getString(R.string.edit_mode_effects)
            + (mEffectsShown ? "  \u25BE" : "  \u25B8"));
        header.setContentDescription(context.getString(mEffectsShown
            ? R.string.edit_mode_effects_hide : R.string.edit_mode_effects_show));
    }

    /** A row of chips, each writing one value of the {@link EditSession.Keyed} choice {@code key}. */
    @NonNull
    private LinearLayout choiceRow(@NonNull Context context, @NonNull List<Chip> chips,
                                   @NonNull String key, @NonNull String[] values,
                                   @NonNull String[] names) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < values.length; i++) {
            String value = values[i];
            TextView chip = addChip(context, row, i < names.length ? names[i] : value, view -> {
                if (mSession == null) return;
                mSession.setKeyedChoice(key, value);
                refresh();
            });
            chips.add(new Chip(key + "=" + value, chip));
        }
        return row;
    }

    /** Contrast's three choices (#500): Softer, Default and Harder, every surface's reading. */
    @NonNull
    private LinearLayout contrastRow(@NonNull Context context) {
        return choiceRow(context, mContrastChips, EditSession.Keyed.CONTRAST,
            new String[] {"softer", "default", "harder"}, new String[] {
                context.getString(R.string.appearance_contrast_softer),
                context.getString(R.string.appearance_contrast_default),
                context.getString(R.string.appearance_contrast_harder)});
    }

    /** Whether the Global card offers Depth and Shine now ({@link LooksHost#refractionTunable}). */
    private boolean refractionTunable() {
        return !(mHost instanceof LooksHost) || ((LooksHost) mHost).refractionTunable();
    }

    @NonNull
    private HorizontalScrollView scrolling(@NonNull Context context, @NonNull View row) {
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row);
        return scroll;
    }

    private void refreshPanes(int accent) {
        EditSession.Keyed keyed = paneSettings();
        if (keyed == null || mOpenCard != Card.WINDOWS) return;
        refreshRimDots(mHost.context(), keyed, accent);
        refreshFramedOnly();
        refreshFontName(keyed);
        for (Chip chip : mTitleBarChips) showKeyedChip(chip, keyed, accent);
        for (Chip chip : mDisplayChips) showKeyedChip(chip, keyed, accent);
        for (Chip chip : mWorkspacesPlaceChips) showKeyedChip(chip, keyed, accent);
        refreshSamples(keyed, accent);
        for (Chip chip : mCursorChips) showKeyedChip(chip, keyed, accent);
        for (Chip chip : mTearChips) showKeyedChip(chip, keyed, accent);
        refreshKeyedSwitches(keyed);
    }

    /** The strips' tiles are this wide: three and a part of the next show there is more to scroll to. */
    static final int SAMPLE_WIDTH_DP = 96;
    static final int SAMPLE_HEIGHT_DP = 68;
    static final int SAMPLE_GAP_DP = 8;
    /** An effect's tile and a control style's: all of them stand in the row, so they are less tall. */
    static final int EFFECT_HEIGHT_DP = 42;
    static final int CONTROL_STYLE_HEIGHT_DP = 50;

    /**
     * One of the Workspace card's two strips: its label, and under it one tile per choice, each drawn as the
     * choice looks with its name below, in one row that scrolls sideways. A tap wears it.
     */
    @NonNull
    private View sampleStrip(@NonNull Context context, int labelRes,
                             @NonNull List<SampleChoice> choices, @NonNull String key,
                             @NonNull String[] values, @NonNull String[] names) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        RowCapsules.single(box);
        box.addView(rowLabel(context, labelRes));
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        for (int i = 0; i < values.length; i++) {
            String value = values[i];
            String name = i < names.length ? names[i] : value;
            TerminalSampleTile tile = new TerminalSampleTile(context);
            View cell = pictureCell(context, tile, SAMPLE_HEIGHT_DP, name, view -> {
                if (mSession == null) return;
                mSession.setKeyedChoice(key, value);
                refresh();
                playTiles(choices, value);
            });
            LinearLayout.LayoutParams cellParams = new LinearLayout.LayoutParams(dp(SAMPLE_WIDTH_DP),
                ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) cellParams.setMarginStart(dp(SAMPLE_GAP_DP));
            row.addView(cell, cellParams);
            choices.add(new SampleChoice(value, cell, tile));
        }
        HorizontalScrollView scroll = scrolling(context, row);
        scroll.setHorizontalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(24));
        // Opened on the choice in force, which may stand past the strip's edge.
        scroll.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l > 0 && or - ol == 0) view.post(() -> revealWorn(scroll, choices));
        });
        box.addView(scroll);
        return box;
    }

    /** A choice shown as it looks: its picture, {@code heightDp} tall, with its name below. */
    @NonNull
    private View pictureCell(@NonNull Context context, @NonNull View picture, int heightDp,
                             @NonNull String name, @NonNull View.OnClickListener click) {
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setContentDescription(name);
        cell.addView(picture, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            dp(heightDp)));
        TextView label = new TextView(context);
        label.setText(name);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        label.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF));
        label.setGravity(Gravity.CENTER);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // A long name takes more lines (three in large text), so every name keeps one size, and a
        // word wider than the tile is parted at a syllable.
        label.setMaxLines(3);
        label.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NORMAL);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp(4);
        cell.addView(label, labelParams);
        cell.setOnClickListener(click);
        return cell;
    }

    /** A label over a row of choices that share its width equally, as one capsule. */
    @NonNull
    private LinearLayout pictureRow(@NonNull Context context, @NonNull LinearLayout tab, int labelRes) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        RowCapsules.single(box);
        box.addView(pictureLabel(context, labelRes));
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        box.addView(row);
        tab.addView(box);
        return row;
    }

    /** The label over such a row, as far from its capsule's top as the names are from its foot: three stand in one sheet. */
    @NonNull
    private TextView pictureLabel(@NonNull Context context, int labelRes) {
        TextView label = rowLabel(context, labelRes);
        label.setPadding(0, dp(2), 0, dp(4));
        return label;
    }

    private void addPicture(@NonNull LinearLayout row, @NonNull View cell) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (row.getChildCount() > 0) params.setMarginStart(dp(SAMPLE_GAP_DP));
        row.addView(cell, params);
    }

    private static void revealWorn(@NonNull HorizontalScrollView scroll,
                                   @NonNull List<SampleChoice> choices) {
        for (SampleChoice choice : choices) {
            if (!choice.cell.isSelected()) continue;
            revealIn(scroll, choice.cell);
            return;
        }
    }

    private static void revealIn(@NonNull HorizontalScrollView scroll, @NonNull View choice) {
        scroll.scrollTo(choice.getLeft() - (scroll.getWidth() - choice.getWidth()) / 2, 0);
    }

    /** Plays the cursor's tile named {@code value} of one strip, or every one for null. */
    private void playTiles(@NonNull List<SampleChoice> tiles, @Nullable String value) {
        boolean still = com.termux.app.ReducedMotion.isEnabled(mHost.context());
        for (SampleChoice choice : tiles) {
            if (value == null || value.equals(choice.value)) choice.tile.play(still);
        }
    }

    /** One of the effect's percent sliders, in a run of its own so its capsule goes with it. */
    @NonNull
    private View effectSlider(@NonNull Context context, @NonNull LinearLayout tab,
                              @NonNull EditSession.Keyed keyed, @NonNull String key, int labelRes) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        mRows.add(addSliderRow(context, box, EditSession.Setting.keyedNumber(key), null, null, 0, 100,
            5, R.string.edit_mode_percent, labelRes, () -> keyedNumber(keyed, key)));
        tab.addView(box);
        return box;
    }

    /**
     * The screen effects: a tile for each, a CRT's colour and control style, their sliders and what
     * moves in them. Only a phone that can draw them has them.
     */
    private void addEffectRows(@NonNull Context context, @NonNull LinearLayout look,
                               @NonNull EditSession.Keyed keyed) {
        mSamplePainter = new TerminalSampleTile.Painter();
        LinearLayout effectTiles = pictureRow(context, look, R.string.edit_mode_effect);
        String[] effectIds = {"none", ANY_CRT, "tft", "starfield"};
        int[] effectNames = {R.string.edit_mode_effect_none, R.string.edit_mode_effect_crt,
            R.string.edit_mode_effect_tft, R.string.edit_mode_effect_starfield};
        for (int i = 0; i < effectIds.length; i++) {
            String id = effectIds[i];
            TerminalSampleTile tile = new TerminalSampleTile(context);
            View cell = pictureCell(context, tile, EFFECT_HEIGHT_DP, context.getString(effectNames[i]),
                view -> pickEffect(id));
            addPicture(effectTiles, cell);
            mEffectTiles.add(new SampleChoice(id, cell, tile));
        }
        addCrtRows(context, look);
        mStrengthRow = effectSlider(context, look, keyed, EditSession.Keyed.EFFECT_STRENGTH,
            R.string.edit_mode_effect_strength);
        mCurveRow = effectSlider(context, look, keyed, EditSession.Keyed.EFFECT_CURVE,
            R.string.edit_mode_effect_curve);
        LinearLayout onAssistant = new LinearLayout(context);
        onAssistant.setOrientation(LinearLayout.VERTICAL);
        keyedSwitch(context, onAssistant, R.string.edit_mode_effect_assistant, EditSession.Keyed.EFFECT_ASSISTANT, false);
        look.addView(onAssistant);
        mAssistantEffectRow = onAssistant;
        look.addView(effectsHeader(context));
        LinearLayout effects = new LinearLayout(context);
        effects.setOrientation(LinearLayout.VERTICAL);
        keyedSwitch(context, effects, R.string.edit_mode_screen_events, EditSession.Keyed.SCREEN_EVENTS,
            false);
        keyedSwitch(context, effects, R.string.edit_mode_composite, EditSession.Keyed.COMPOSITE, false);
        keyedSwitch(context, effects, R.string.edit_mode_idle_animations,
            EditSession.Keyed.IDLE_ANIMATIONS, false);
        labelled(context, effects, R.string.edit_mode_glitch_rate, choiceRow(context, mTearChips, EditSession.Keyed.IDLE_TEAR_RATE,
            new String[] {"rare", "sometimes", "often"}, new String[] {
                context.getString(R.string.edit_mode_glitch_rare),
                context.getString(R.string.edit_mode_glitch_sometimes),
                context.getString(R.string.edit_mode_glitch_often)}));
        look.addView(effects);
        mEffectsBox = effects;
        setVisible(effects, false);
    }

    /** What only a CRT has: the colour of its phosphor, and what the Dock, the keyboard and the search are made of. */
    private void addCrtRows(@NonNull Context context, @NonNull LinearLayout look) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        RowCapsules.single(box);
        box.addView(pictureLabel(context, R.string.edit_mode_crt_colour));
        LinearLayout chips = new LinearLayout(context);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        String[] ids = {"crt", "crt_material", "crt_green", "crt_amber"};
        int[] names = {R.string.edit_mode_crt_colour_none, R.string.edit_mode_crt_colour_material,
            R.string.edit_mode_crt_colour_green, R.string.edit_mode_crt_colour_amber};
        for (int i = 0; i < ids.length; i++) {
            String id = ids[i];
            TextView chip = addChip(context, chips, context.getString(names[i]), view -> {
                if (mSession == null) return;
                mSession.setKeyedChoice(EditSession.Keyed.EFFECT, id);
                refresh();
            });
            chip.setPadding(dp(8), 0, dp(10), 0);
            chip.setCompoundDrawablePadding(dp(6));
            // As wide as its words, and the four fill the row; wider than it they scroll at their size.
            LinearLayout.LayoutParams share = (LinearLayout.LayoutParams) chip.getLayoutParams();
            share.weight = 1f;
            if (i > 0) share.setMarginStart(dp(6));
            mCrtColourChips.add(new Chip(id, chip));
        }
        HorizontalScrollView scroll = scrolling(context, chips);
        scroll.setFillViewport(true);
        scroll.setHorizontalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(24));
        // Opened on the colour worn, which may stand past the row's edge.
        scroll.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l > 0 && or - ol == 0) view.post(() -> {
                for (Chip chip : mCrtColourChips) if (chip.view.isSelected()) revealIn(scroll, chip.view);
            });
        });
        box.addView(scroll);
        look.addView(box);
        mCrtColourRow = box;
        setVisible(box, false);

        LinearLayout styles = pictureRow(context, look, R.string.edit_mode_control_style);
        com.termux.app.chrome.RetroCase.Finish[] finishes = {com.termux.app.chrome.RetroCase.Finish.GRAPHITE,
            com.termux.app.chrome.RetroCase.Finish.INK, com.termux.app.chrome.RetroCase.Finish.STONE};
        int[] finishNames = {R.string.edit_mode_control_style_graphite, R.string.edit_mode_control_style_ink,
            R.string.edit_mode_control_style_stone};
        for (int i = 0; i < finishes.length; i++) {
            com.termux.app.chrome.RetroCase.Finish finish = finishes[i];
            ControlStyleTile tile = new ControlStyleTile(context);
            View cell = pictureCell(context, tile, CONTROL_STYLE_HEIGHT_DP, context.getString(finishNames[i]),
                view -> {
                    if (mSession == null) return;
                    mSession.setKeyedChoice(EditSession.Keyed.CONTROL_STYLE, finish.id);
                    refresh();
                });
            addPicture(styles, cell);
            mControlTiles.add(new StyleChoice(finish, cell, tile));
        }
        mControlStyleRow = (View) styles.getParent();
        mCrtRowsDue = false;
        setVisible(mControlStyleRow, false);
    }

    /** An effect's tile was tapped. The CRT comes back in the colour it last had, with the sheet up for its rows. */
    private void pickEffect(@NonNull String id) {
        EditSession.Keyed keyed = paneSettings();
        if (mSession == null || keyed == null) return;
        boolean crt = ANY_CRT.equals(id);
        boolean was = com.termux.app.terminal.PaneRetroStyle.fromId(
            String.valueOf(keyed.get(EditSession.Keyed.EFFECT))).usesCrt();
        if (crt && was) return;
        mSession.setKeyedChoice(EditSession.Keyed.EFFECT, crt ? mLastCrt : id);
        refresh();
        if (!crt) return;
        mCrtRowsDue = true;
        if (mSheetTravel > 0) setSheetRaised(true);
        if (mCrtRowsDue && !mRise.moving()) revealCrtRows();
    }

    /** The CRT's rows came in and are to be scrolled into view once the sheet stands. */
    private boolean mCrtRowsDue;

    /** The CRT's rows come in below the effects: where the sheet is too low for all of them, up to the last. */
    private void revealCrtRows() {
        mCrtRowsDue = false;
        View last = mControlStyleRow;
        if (last == null) return;
        // Laid out first: they may have come in on this very frame.
        androidx.core.view.OneShotPreDrawListener.add(last, () -> {
            if (last != mControlStyleRow || !last.isShown()) return;
            // Clear of the system's bar, which the sheet runs on under.
            androidx.core.view.WindowInsetsCompat insets = androidx.core.view.ViewCompat.getRootWindowInsets(last);
            int bar = insets == null ? 0
                : insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            last.requestRectangleOnScreen(new android.graphics.Rect(0, 0, last.getWidth(), last.getHeight() + bar));
        });
        last.invalidate();
    }

    /** The CRT's rows as the settings are, gone while the effect is none of them. */
    private void refreshCrt(@NonNull EditSession.Keyed keyed,
                            @NonNull com.termux.app.terminal.PaneRetroStyle effect, int accent, int hairline) {
        if (mCrtColourRow == null || mControlStyleRow == null) return;
        setVisible(mCrtColourRow, effect.usesCrt());
        setVisible(mControlStyleRow, effect.usesCrt());
        if (!effect.usesCrt()) return;
        int primary = MaterialColors.getColor(mHost.context(), androidx.appcompat.R.attr.colorPrimary, accent);
        for (Chip chip : mCrtColourChips) {
            com.termux.app.terminal.PaneRetroStyle style = com.termux.app.terminal.PaneRetroStyle.fromId(chip.value);
            showSwatch(chip.view, style == com.termux.app.terminal.PaneRetroStyle.CRT ? 0
                : com.termux.app.chrome.RetroCase.lightOf(style, primary));
            showChip(chip.view, style == effect, accent);
        }
        com.termux.app.chrome.RetroCase.Finish controls = com.termux.app.chrome.RetroCase.Finish.ofControls(
            String.valueOf(keyed.get(EditSession.Keyed.CONTROL_STYLE)));
        for (StyleChoice choice : mControlTiles) {
            choice.cell.setSelected(choice.finish == controls);
            choice.tile.show(java.util.Objects.requireNonNull(
                com.termux.app.chrome.RetroCase.of(effect, choice.finish, primary)),
                choice.finish == controls, accent, hairline);
        }
    }

    /** A dot of {@code colour} before the chip's name, or the sign for none at 0. */
    private void showSwatch(@NonNull TextView chip, int colour) {
        Object shown = chip.getTag();
        if (shown instanceof Integer && (Integer) shown == colour) return;
        chip.setTag(colour);
        android.graphics.drawable.Drawable swatch;
        if (colour == 0) {
            swatch = androidx.appcompat.content.res.AppCompatResources.getDrawable(chip.getContext(),
                R.drawable.ic_ms_block);
            if (swatch != null) swatch = swatch.mutate();
        } else {
            swatch = dotOf(colour);
        }
        int size = dp(colour == 0 ? 16 : 12);
        if (swatch != null) swatch.setBounds(0, 0, size, size);
        chip.setCompoundDrawablesRelative(swatch, null, null, null);
    }

    /** The two strips as the settings are: the choice in force ringed, the effects at their sliders. */
    private void refreshSamples(@NonNull EditSession.Keyed keyed, int accent) {
        if (mTrailTiles.isEmpty()) return;
        int hairline = MaterialColors.getColor(mHost.context(),
            com.google.android.material.R.attr.colorOutlineVariant, 0x33FFFFFF);
        Object trail = keyed.get(EditSession.Keyed.CURSOR_TRAIL);
        // A trail that is off reads "off:style": the off tile is the one ringed.
        String worn = trail instanceof String && ((String) trail).startsWith("off") ? "off"
            : String.valueOf(trail);
        for (SampleChoice choice : mTrailTiles) wear(choice, choice.value.equals(worn), accent, hairline);
        String animation = CursorAndColours.tileOf(keyed.get(EditSession.Keyed.CURSOR_BLINK));
        for (SampleChoice choice : mAnimationTiles) {
            wear(choice, choice.value.equals(animation), accent, hairline);
        }
        com.termux.app.terminal.PaneRetroStyle effect = com.termux.app.terminal.PaneRetroStyle.fromId(
            String.valueOf(keyed.get(EditSession.Keyed.EFFECT)));
        if (effect.usesCrt()) mLastCrt = effect.id();
        refreshCrt(keyed, effect, accent, hairline);
        for (SampleChoice choice : mEffectTiles) {
            boolean crt = ANY_CRT.equals(choice.value);
            com.termux.app.terminal.PaneRetroStyle style =
                com.termux.app.terminal.PaneRetroStyle.fromId(crt ? mLastCrt : choice.value);
            wear(choice, crt ? effect.usesCrt() : style == effect, accent, hairline);
            if (mSamplePainter != null) {
                choice.tile.wear(style, mSamplePainter,
                    keyedNumber(keyed, EditSession.Keyed.EFFECT_STRENGTH),
                    keyedNumber(keyed, EditSession.Keyed.EFFECT_CURVE),
                    keyedNumber(keyed, EditSession.Keyed.COMPOSITE) != 0);
            }
        }
        if (mStrengthRow != null) {
            setVisible(mStrengthRow, effect != com.termux.app.terminal.PaneRetroStyle.NONE);
        }
        if (mCurveRow != null) setVisible(mCurveRow, effect.usesCrt());
        if (mAssistantEffectRow != null) {
            setVisible(mAssistantEffectRow, effect != com.termux.app.terminal.PaneRetroStyle.NONE
                && mHost instanceof PlaceHost && ((PlaceHost) mHost).hasAssistant());
        }
    }

    private static void wear(@NonNull SampleChoice choice, boolean worn, int accent, int hairline) {
        choice.cell.setSelected(worn);
        choice.tile.setWorn(worn, accent, hairline);
    }

    private void showKeyedChip(@NonNull Chip chip, @NonNull EditSession.Keyed keyed, int accent) {
        int cut = chip.value.indexOf('=');
        Object now = keyed.get(chip.value.substring(0, cut));
        String mine = chip.value.substring(cut + 1);
        // A trail that is off reads "off:style": the off chip is the one lit.
        boolean on = mine.equals(now)
            || (now instanceof String && ((String) now).startsWith(mine + ":"));
        showChip(chip.view, on, accent);
    }

    // ---------------------------------------------------------------- the Global card

    /** A Look's tile was tapped: it is worn at once, or the card asks first. */
    private void onLookPicked(@NonNull String lookId) {
        EditSession session = mSession;
        if (session == null || mOpenCard != Card.GLOBAL) return;
        if (lookId.equals(mHost.looks().look())) {
            dismissAsk(false);
            return;
        }
        // A widget holding its own Opacity is put back by the pick like a surface is, so it
        // asks first even when no surface holds one.
        boolean widgetsHold = widgetsHoldOwnLook();
        boolean surfacesHold = !mHost.looks().ownValues().isEmpty();
        TrmxLookStore.Pick pick = widgetsHold && !surfacesHold ? null : session.pick(lookId, false);
        if (pick != null && pick.applied) {
            dismissAsk(false);
            refresh();
            return;
        }
        List<TrmxLookStore.OwnValue> clears = pick == null ? java.util.Collections.emptyList() : pick.clears;
        if ((clears.isEmpty() && !widgetsHold) || mAsk == null || mAskText == null) return;
        mAskedLook = lookId;
        Context context = mHost.context();
        setText(mAskText, pickAsk(context, lookName(context, lookId), clears, widgetsHold));
        setVisible(mAsk, true);
    }

    /** Whether a widget holds its own Opacity, which a Look pick puts back. */
    private boolean widgetsHoldOwnLook() {
        for (ThingProvider provider : mThings.providers()) if (provider.holdsOwnLook()) return true;
        return false;
    }

    /** Takes the ask down; {@code backToWorn} shows the Look worn again. */
    private void dismissAsk(boolean backToWorn) {
        if (mAskedLook == null) return;
        mAskedLook = null;
        if (mAsk != null) setVisible(mAsk, false);
        if (backToWorn) refresh();
    }

    /** The Wallpaper and colours card as the settings hold it: the switches and the theme chosen. */
    private void refreshWallpaper(int accent) {
        EditSession.Wallpaper wallpaper = mHost.wallpaper();
        // The rows live in the Wallpaper thing's card (a slice of it), not edit mode's own card
        // slot: they show the store whenever they were built.
        if (wallpaper == null || (mDriftSwitch == null && mColoursSwitch == null && mThemeChips.isEmpty())) return;
        mSettingSwitch = true;
        try {
            if (mDriftSwitch != null && mDriftSwitch.isChecked() != wallpaper.drift()) {
                mDriftSwitch.setChecked(wallpaper.drift());
            }
            if (mColoursSwitch != null
                && mColoursSwitch.isChecked() != wallpaper.coloursFromWallpaper()) {
                mColoursSwitch.setChecked(wallpaper.coloursFromWallpaper());
            }
        } finally {
            mSettingSwitch = false;
        }
        for (Chip chip : mThemeChips) showChip(chip.view, chip.value.equals(wallpaper.theme()), accent);
    }

    /** The Global card as the store holds it: the worn Look ringed, Custom's rows, the chips. */
    private void refreshGlobal(@NonNull Context context, @NonNull TrmxLookStore looks) {
        if (mGlobalCard == null || mOpenCard != Card.GLOBAL) return;
        String worn = looks.look();
        if (mRefractionRows != null) setVisible(mRefractionRows, refractionTunable());
        if (mAndroidContrastNote != null)
            setVisible(mAndroidContrastNote, com.termux.app.chrome.AndroidReading.highContrastText());
        if (mReadableGlassSwitch != null && mReadableGlassSwitch.isChecked() != looks.readableGlass()) {
            mSettingSwitch = true;
            try {
                mReadableGlassSwitch.setChecked(looks.readableGlass());
            } finally {
                mSettingSwitch = false;
            }
        }
        int accent = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary,
            0xFF8AB4F8);
        int ink = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface,
            0xFFFFFFFF);
        int pane = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface,
            0xFF1B1B1F);
        int fill = MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorSurfaceVariant, 0xFF44474F);
        syncTileFrames(context, looks);
        for (LookTile look : mLookTiles) {
            // Custom wears the values in force; a shipped Look its preset's.
            com.termux.app.look.TrmxLookSource.Look preset = looks.preset(look.id);
            int tint = preset != null ? preset.tintPercent : looks.customTint();
            look.tile.setFill(fill);
            look.tile.setPane(androidx.core.graphics.ColorUtils.blendARGB(pane, accent, tint / 100f),
                looks.lookValue(look.id, TrmxProperty.OPACITY), withAlpha(ink, 0x40));
            look.tile.setSlab(preset != null ? preset.bendDp
                    : com.termux.shared.termux.settings.preferences.GlassMaterial.bendForDepth(looks.depth()),
                preset != null ? preset.shine : looks.shine());
            look.tile.setWorn(look.id.equals(worn), accent);
            look.tile.setFrame(mTileFrames.get(look.id));
            look.cellSelected(look.id.equals(worn));
        }
        String tint = looks.tint();
        for (Chip chip : mTintChips) {
            boolean chosen = chip.value.equals(tint);
            if (TrmxLookStore.TINT_AUTO.equals(chip.value)) showChip(chip.view, chosen, accent);
            else showDot(chip.view, tintColour(context, chip.value), chosen, accent);
        }
        EditSession.Keyed keyed = paneSettings();
        if (keyed != null) {
            for (Chip chip : mContrastChips) showKeyedChip(chip, keyed, accent);
            for (Chip chip : mSchemeChips) showKeyedChip(chip, keyed, accent);
            refreshKeyedSwitches(keyed);
        }
    }

    /**
     * Each Look's own picture, made again only when the cache's least blurred frame changed (or a
     * Custom blur moved): a small crop blurred at the Look's radius, so no tile shows another's.
     */
    private void syncTileFrames(@NonNull Context context, @NonNull TrmxLookStore looks) {
        android.graphics.Bitmap source = mHost instanceof LooksHost ? ((LooksHost) mHost).wallpaperFrame() : null;
        if (source == null || source.isRecycled()) {
            mTileFrames.clear();
            mTileSource = null;
            return;
        }
        if (source != mTileSource) {
            mTileFrames.clear();
            mTileBlur.clear();
            mTileSource = source;
        }
        android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        for (LookTile look : mLookTiles) {
            int blur = looks.lookValue(look.id, TrmxProperty.BLUR);
            String key = look.id;
            android.graphics.Bitmap held = mTileFrames.get(key);
            Object madeAt = held == null ? null : mTileBlur.get(key);
            if (held != null && madeAt != null && (Integer) madeAt == blur) continue;
            mTileFrames.put(key, LookTileFrames.of(source, blur, metrics.density, metrics.widthPixels));
            mTileBlur.put(key, blur);
        }
    }

    /** The blur each Look's picture was made at. */
    @NonNull private final java.util.Map<String, Integer> mTileBlur = new java.util.HashMap<>();

    /** The icon packs, listed off the main thread once per visit; the chips come when it returns. */
    private void loadIconPacks() {
        if (mIconPackRow == null || mIconPacksAsked) return;
        mIconPacksAsked = true;
        List<IconPackChoices.Entry> listed = new ArrayList<>();
        offMain(() -> listed.addAll(mHost.iconPacks()), () -> showIconPacks(listed));
    }

    private void showIconPacks(@NonNull List<IconPackChoices.Entry> entries) {
        LinearLayout row = mIconPackRow;
        if (row == null || !mIconPackChips.isEmpty()) return;
        Context context = mHost.context();
        for (IconPackChoices.Entry entry : entries) {
            String pack = entry.value;
            TextView chip = addChip(context, row, entry.label, view -> pickIconPack(pack));
            mIconPackChips.add(new Chip(pack, chip));
        }
        refresh();
    }

    /**
     * A pack chip: the pack is parsed off the main thread first, then worn (one Undo step), so the
     * redraw that follows finds it parsed. A later tap wins over one still parsing.
     */
    private void pickIconPack(@NonNull String pack) {
        if (mSession == null) return;
        dismissAsk(true);
        mIconPackGeneration++;
        Runnable wear = () -> {
            if (mSession == null) return;
            mSession.setIconPack(pack);
            refresh();
        };
        if (pack.isEmpty()) wear.run();
        else offMain(() -> mHost.warmIconPack(pack), wear);
    }

    @NonNull
    private static String lookName(@NonNull Context context, @NonNull String lookId) {
        switch (lookId) {
            case TrmxLooks.CLEAR: return context.getString(R.string.termux_surface_preset_minimal);
            case TrmxLooks.FROSTED: return context.getString(R.string.termux_surface_preset_frost);
            case TrmxLooks.TINTED: return context.getString(R.string.termux_surface_preset_stock);
            case TrmxLooks.SOLID: return context.getString(R.string.termux_surface_preset_solid);
            case TrmxLooks.PRISM: return context.getString(R.string.edit_mode_look_prism);
            case TrmxLookStore.CUSTOM: return context.getString(R.string.termux_surface_preset_custom);
            default: return lookId;
        }
    }

    /**
     * The question a pick asks while something holds its own value: "Use Frosted everywhere? The
     * dock and the widgets go back to the Look." The surfaces start the sentence and govern its
     * verb, so one dock or keyboard takes the singular string and the windows, the widgets or
     * several take the plural one.
     */
    @NonNull
    static String pickAsk(@NonNull Context context, @NonNull String look,
                          @NonNull List<TrmxLookStore.OwnValue> clears, boolean widgets) {
        List<Integer> names = new ArrayList<>();
        for (TrmxSurface surface : TrmxSurface.values()) {
            for (TrmxLookStore.OwnValue value : clears) {
                if (value.surface != surface) continue;
                names.add(surface == TrmxSurface.CONTROL_BAR ? R.string.edit_mode_surface_control_bar
                    : surface == TrmxSurface.KEYBOARD ? R.string.edit_mode_surface_keyboard
                    : R.string.edit_mode_surface_windows);
                break;
            }
        }
        if (widgets) names.add(R.string.edit_mode_surface_widgets);
        List<String> words = new ArrayList<>();
        for (int name : names) words.add(context.getString(name));
        String list = "";
        if (!words.isEmpty()) {
            String last = words.remove(words.size() - 1);
            list = words.isEmpty() ? last : context.getString(R.string.edit_mode_and,
                android.text.TextUtils.join(", ", words), last);
        }
        boolean one = names.size() == 1 && (names.get(0) == R.string.edit_mode_surface_control_bar
            || names.get(0) == R.string.edit_mode_surface_keyboard);
        return context.getString(one ? R.string.edit_mode_pick_ask_one : R.string.edit_mode_pick_ask_many,
            look, capitalised(context, list));
    }

    /** The first letter in capitals by the locale's own rule, the rest as it stands. */
    @NonNull
    private static String capitalised(@NonNull Context context, @NonNull String text) {
        if (text.isEmpty()) return text;
        java.util.Locale locale = androidx.core.os.ConfigurationCompat
            .getLocales(context.getResources().getConfiguration()).get(0);
        if (locale == null) locale = java.util.Locale.getDefault();
        int end = text.offsetByCodePoints(0, 1);
        return text.substring(0, end).toUpperCase(locale) + text.substring(end);
    }

    // ---------------------------------------------------------------- small views

    /** A section's heading on a card (Custom look, Shape, Refraction, Reading): smaller and quieter than a row. */
    @NonNull
    private TextView sectionLabel(@NonNull Context context, int res) {
        TextView label = text(context, res, 13, com.google.android.material.R.attr.colorOnSurfaceVariant);
        label.setPadding(0, dp(LABEL_TOP_DP), 0, 0);
        // A heading between runs of rows: no capsule of its own.
        RowCapsules.header(label);
        return label;
    }

    /**
     * A label and its option chips as one {@link LabelRow}: the chips on the label's row where
     * they fit, under it where they do not. A hold on the label offers Copy as config.
     */
    @NonNull
    private LabelRow labelled(@NonNull Context context, @NonNull ViewGroup card, int labelRes,
                              @NonNull View controls) {
        TextView label = nameBeside(context, labelRes);
        copyable(label, EditModeControls.idOfTitle(labelRes));
        LabelRow row = new LabelRow(context, label, controls, dp(GAP_DP), dp(TOUCH_DP + 8),
            dp(CARD_FIRST_CONTROL_GAP_DP), dp(4));
        if (controls.getTag() == SEGMENT_CONTROLS) row.setNatural(() -> segmentNaturalPx((ViewGroup) controls));
        // Choices that do not fit beside the label fold into a menu: every row is one line.
        ChoiceMenu.offer(row, controls);
        card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** Measures a segment's chip words for {@link #segmentNaturalPx}, kept so a measure makes none. */
    @NonNull private final android.graphics.Paint mSegmentPaint = new android.graphics.Paint();

    /**
     * The width a segment wants beside its label: every chip as wide as the widest chip's text at
     * full size with a plain chip's padding, so the chips stay equal and none shrinks its words.
     * Wider than the room beside the label, the segment goes under it and shares the full width.
     */
    private int segmentNaturalPx(@NonNull ViewGroup segment) {
        return LabelRow.segmentNaturalPx(segment, mSegmentPaint, TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, 14, segment.getResources().getDisplayMetrics()),
            dp(SEGMENT_CHIP_SIDE_DP), dp(TOUCH_DP));
    }

    /**
     * A row's name beside its control (a switch, chips, a menu): where the control leaves it too little
     * room for one line it takes a second, never "…", a long word parted at a syllable.
     */
    @NonNull
    private TextView nameBeside(@NonNull Context context, int res) {
        TextView name = text(context, res, 15, com.google.android.material.R.attr.colorOnSurface);
        name.setSingleLine(false);
        name.setMaxLines(2);
        name.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NORMAL);
        return name;
    }

    @NonNull
    private TextView rowLabel(@NonNull Context context, int res) {
        TextView label = text(context, res, 15, com.google.android.material.R.attr.colorOnSurface);
        label.setPadding(0, dp(CARD_FIRST_CONTROL_GAP_DP), 0, dp(4));
        copyable(label, EditModeControls.idOfTitle(res));
        return label;
    }

    /**
     * A hold on a card's row ({@code row}: its head or label) offers Copy as config, its terl.conf
     * line, where the control has a registry id ({@link EditModeControls}) and the host can copy.
     */
    private void copyable(@NonNull View row, @Nullable String id) {
        if (id == null || !(mHost instanceof ConfigHost)) return;
        ConfigHost host = (ConfigHost) mHost;
        row.setOnLongClickListener(v -> {
            android.widget.PopupMenu menu = new android.widget.PopupMenu(v.getContext(), v);
            menu.getMenu().add(R.string.trmx_settings_copy_as_config);
            menu.setOnMenuItemClickListener(item -> {
                host.copyAsConfig(id);
                return true;
            });
            menu.setOnDismissListener(m -> {
                if (mCopyMenu == m) mCopyMenu = null;
            });
            dismissCopyMenu();
            mCopyMenu = menu;
            menu.show();
            return true;
        });
    }

    /** The Copy as config menu while it is up; it holds its row and the card, so it never outlives them. */
    @Nullable private android.widget.PopupMenu mCopyMenu;

    private void dismissCopyMenu() {
        android.widget.PopupMenu menu = mCopyMenu;
        mCopyMenu = null;
        if (menu != null) menu.dismiss();
    }

    @Nullable
    android.widget.PopupMenu copyMenu() {
        return mCopyMenu;
    }

    @NonNull
    private TextView addChip(@NonNull Context context, @NonNull LinearLayout row,
                             @NonNull CharSequence label, @NonNull View.OnClickListener click) {
        TextView chip = new TextView(context);
        chip.setText(label);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        chip.setTextColor(MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF));
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setGravity(Gravity.CENTER);
        chip.setMinHeight(dp(TOUCH_DP));
        chip.setMinWidth(0);
        boolean inline = row.getTag() == INLINE_CONTROLS;
        boolean segment = row.getTag() == SEGMENT_CONTROLS;
        int side = segment ? 4 : inline ? 8 : 14;
        chip.setPadding(dp(side), 0, dp(side), 0);
        chip.setContentDescription(label);
        chip.setOnClickListener(click);
        LinearLayout.LayoutParams params = segment
            ? new LinearLayout.LayoutParams(0, dp(TOUCH_DP), 1f)
            : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(TOUCH_DP));
        if (segment) {
            // Its share of the row, the text shrinking to fit it rather than cutting.
            ChipFit.apply(chip, 9, 14);
            ChipFit.even(row, false);
        }
        ChipFit.add(row, chip, params, dp(inline || segment ? 4 : 8));
        return chip;
    }

    /** The chip's ring, filled while it is the one in force; redrawn only when that changes. */
    private void showChip(@NonNull TextView chip, boolean chosen, int accent) {
        if (chip.getBackground() != null && chip.isSelected() == chosen) return;
        chip.setSelected(chosen);
        chip.setBackground(com.termux.app.surfaces.EditSurfaceLook.ring(chip.getContext(), chosen,
            dp(TOUCH_DP) / 2f));
        ChoiceMenu.chipShown(chip);
    }

    @NonNull
    private TextView text(@NonNull Context context, int res, int sp, int colorAttr) {
        TextView view = new TextView(context);
        view.setText(res);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(MaterialColors.getColor(context, colorAttr, 0xFFFFFFFF));
        view.setSingleLine(true);
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return view;
    }

    @NonNull
    private TextView action(@NonNull Context context, int res, @NonNull View.OnClickListener click) {
        TextView view = text(context, res, 14, androidx.appcompat.R.attr.colorPrimary);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(TOUCH_DP + 8));
        view.setMinWidth(0);
        view.setPadding(dp(12), 0, dp(12), 0);
        view.setBackgroundResource(selectableBorderless(context));
        view.setOnClickListener(click);
        return view;
    }

    /** The strip's pill inside its touch height, in dp (the prototype's 32 px button). */
    static final int STRIP_PILL_DP = 32;


    /** The room between two strip chips' pills (each side), and inside a pill around its text, in dp. */
    static final int STRIP_CHIP_GAP_DP = 3;
    static final int STRIP_CHIP_PAD_DP = 10;
    /** The plain path's side padding: it is text on the stage, not a pill, so it takes no chip padding. */
    static final int STRIP_PATH_PAD_DP = 4;

    /** Edit mode's bar, meter and cards, dressed while visible; made with the first one built. */
    @Nullable private com.termux.app.surfaces.EditSurfaceLook.Dresser mLook;

    @NonNull
    private com.termux.app.surfaces.EditSurfaceLook.Dresser look() {
        if (mLook == null) mLook = new com.termux.app.surfaces.EditSurfaceLook.Dresser(sheetGlass());
        return mLook;
    }

    /**
     * Edit mode's bar and cards wear the solid sheet fill, never the host's glass: their controls
     * have to read over any wallpaper and any Look being tried, and the miniature is where the
     * Look shows. Null is the solid fill everywhere a sheet is dressed.
     */
    @Nullable
    private com.termux.app.surfaces.EditSurfaceLook.Glass sheetGlass() {
        return null;
    }

    static int selectableBorderless(@NonNull Context context) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless,
            value, true);
        return value.resourceId;
    }

    private static void setText(@NonNull TextView view, @NonNull CharSequence text) {
        if (!text.toString().contentEquals(view.getText())) view.setText(text);
    }

    /** A view's visibility, and with it the glass a tracked sheet wears (only while VISIBLE). */
    /** Shows {@code view} or makes it INVISIBLE: hidden, it keeps its layout (and its height). */
    private static void showOrKeep(@NonNull View view, boolean visible) {
        int wanted = visible ? View.VISIBLE : View.INVISIBLE;
        if (view.getVisibility() != wanted) view.setVisibility(wanted);
    }

    private void setVisible(@NonNull View view, boolean visible) {
        int wanted = visible ? View.VISIBLE : View.GONE;
        if (view.getVisibility() != wanted) view.setVisibility(wanted);
        if (mLook != null) mLook.sync(view);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
            mHost.context().getResources().getDisplayMetrics()));
    }
}
