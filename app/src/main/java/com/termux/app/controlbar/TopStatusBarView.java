package com.termux.app.controlbar;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.tiling.WindowKind;
import com.termux.app.ReducedMotion;

import com.termux.app.controlbar.dock.DockGrid;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The top status bar (#492): one capsule under Android's status bar that holds the status row
 * while it stands on top ({@link StatusRow}). Its items are the status row's: the place chip, Home's
 * pages pill and the indicators and weather, each in the span it has in the Dock's row
 * ({@link #setItems}); no clock, media or notification icons. It draws with its own kit, strip and
 * thumb and the dock's drawers ({@link PlaceDrawer}, {@link PagePill} through {@link MarkDrawer},
 * {@link ReadingDrawer}), so an item looks the same here as in the Dock; what it shows comes from
 * {@link ControlBar}, which hands it the dock's rows and the one reading slot's answers. Its place
 * is {@link TopStatusBar}'s.
 * Nothing repaints at rest; setters place rects only and never ask for a layout.
 */
@SuppressLint("ViewConstructor")
final class TopStatusBarView extends View {

    /** What a tap on the bar asks. */
    interface Listener {
        /** Pip {@code index} of Home's pages pill was tapped. */
        void onTopPage(int index);

        /** The place chip was tapped. */
        void onTopPlace();

        /** The status item {@code block} was tapped, in {@code cell}. */
        void onTopItem(@NonNull com.termux.app.controlbar.dock.DockBlock block, @NonNull Rect cell);
    }

    /**
     * Where the bar's glass comes from: the dock's own (the glass service wears one entry for the
     * bar as it does for the dock) and where it is let go. Null source: the capsule's own fill.
     */
    interface GlassSource {
        /** The glass for a capsule {@code radiusPx} round on {@code anchor}; null for none. */
        @Nullable Drawable glass(float radiusPx, @NonNull View anchor);

        /** The bar is away: its glass lets its entry go. */
        void letGo(@NonNull View anchor);
    }

    @NonNull private final Listener mListener;
    @Nullable private GlassSource mGlassSource;
    private boolean mGlassWorn;
    @NonNull private final BarDrawKit mKit;
    @NonNull private final PillThumb mThumb = new PillThumb();
    @NonNull private final MarkDrawer mMarks;
    /** A Workspace's window marks: a pip per window, folded into "+n" past the span ({@link WindowPips#fold}). */
    @NonNull private final WindowPipDrawer mPips;
    /** The first window whose pip shows, while a Workspace is in front. */
    private int mPipFirst;
    /** The "+n" after the pips and how many it stands for; empty and 0 when all show. */
    @NonNull private final RectF mMarksMore = new RectF();
    private int mMarksHidden;
    @NonNull private String mMarksMoreLabel = "";
    @NonNull private final Paint.FontMetrics mMarksMoreMetrics = new Paint.FontMetrics();
    @NonNull private final PlaceDrawer mPlace;
    @NonNull private final RectF mBadge = new RectF();
    private int mPlaceBacking = PlacePill.backingColor(0xFFE6E1E5, 0xFFE6E1E5, ControlBarView.PLACE_TARGET);
    /** The status row's items and the cells they are laid across ({@link #setItems}). */
    @NonNull private List<DockItem> mItems = java.util.Collections.emptyList();
    /** The items drawn each in its own cell: a reading, the notifications mark, the text size, the clock. */
    @NonNull private final StatusItemCells mStatusItems = new StatusItemCells();
    @NonNull private final StatusClock mClock = new StatusClock(this);
    /** The notifications that wait, for the notifications item. */
    private int mWaiting;
    private int mCells = DockLayout.DEFAULT_CELLS;
    @NonNull private final ReadingDrawer mReadingDrawer;
    @NonNull private final Map<ReadingKind, Drawable> mReadingIcons = new EnumMap<>(ReadingKind.class);
    @NonNull private final RectF mBar = new RectF();
    @NonNull private final RectF mReading = new RectF();
    /** The status row laid by content, one gap apart (StatusRun), as the Dock lays it. */
    @NonNull private final StatusRun mRun = new StatusRun();
    @NonNull private final Rect mReadingCell = new Rect();
    @NonNull private MarkStrip mStrip = new MarkStrip(0, 0f, 0f, 0f);
    private float mStripLeft;
    /** Where the Marks span ends: its marks are drawn inside it. */
    private float mStripRight;
    @Nullable private ControlBarRows mRows;
    @Nullable private ReadingValue mValue;
    @Nullable private ReadingGlyphs mGlyphs;
    private boolean mReadingShown;
    private boolean mValuesWanted;
    private boolean mValuesShown;
    private float mValueTextPx;
    private float mWeatherTextPx;
    @NonNull private String mWeatherMeasured = "";
    private float mDownX;
    private float mDownY;
    private boolean mDownOn;
    private final float mSlop;

    /** The icon reading's text as fitted to its pill by {@link #placeReading}, drawn as it is. */
    @NonNull private String mReadingTitle = "";

    @NonNull private final ReadingDrawer.Text mText = new ReadingDrawer.Text() {
        @NonNull @Override public String shown() {
            return mReadingTitle;
        }

        @Override public float scale(@NonNull String text) {
            return 1f;
        }

        @Override public float width(@NonNull String text) {
            return readingTextWidth(text);
        }
    };

    TopStatusBarView(@NonNull Context context, @NonNull Listener listener) {
        super(context);
        mListener = listener;
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mKit = new BarDrawKit(getResources().getDisplayMetrics().density);
        mKit.fontScale = getResources().getConfiguration().fontScale;
        mKit.text.setTypeface(mKit.labelFace);
        mKit.text.setTextSize(mKit.sp(BarType.LABEL_SP));
        Map<WindowKind, Drawable> kindIcons = new EnumMap<>(WindowKind.class);
        kindIcons.put(WindowKind.SHELL, icon(R.drawable.ic_ms_terminal));
        kindIcons.put(WindowKind.LINUX_APP, icon(R.drawable.ic_distro_linux));
        kindIcons.put(WindowKind.DISPLAY, icon(R.drawable.ic_ms_desktop_windows));
        kindIcons.put(WindowKind.ASSISTANT, icon(R.drawable.ic_ms_auto_awesome));
        mReadingIcons.put(ReadingKind.CPU, icon(R.drawable.ic_ms_speed));
        mReadingIcons.put(ReadingKind.RAM, icon(R.drawable.ic_ms_memory));
        mReadingIcons.put(ReadingKind.BATTERY, icon(R.drawable.ic_ms_battery_full));
        mReadingIcons.put(ReadingKind.WEATHER, icon(R.drawable.ic_reading_cloud));
        mReadingIcons.put(ReadingKind.MEDIA, icon(R.drawable.ic_ms_music_note));
        // The bar has no tools; the drawer is only how pips and readings draw their icons.
        ToolDrawer tools = new ToolDrawer(mKit, new EnumMap<>(ControlBarTool.class), new ArrayList<>(),
            new ArrayList<>(), new ArrayList<>());
        mMarks = new MarkDrawer(mKit, kindIcons, tools, mThumb);
        mPips = new WindowPipDrawer(mKit, kindIcons, tools);
        mPlace = new PlaceDrawer(context, mKit, mBadge, icon(R.drawable.ic_ms_home), kindIcons, tools);
        mReadingDrawer = new ReadingDrawer(mKit, mReading, mReadingIcons, mText, tools,
            icon(R.drawable.ic_reading_cpu_outline), icon(R.drawable.ic_reading_cpu_body),
            icon(R.drawable.ic_reading_ram_outline), icon(R.drawable.ic_reading_ram_body),
            icon(R.drawable.ic_reading_battery_outline), icon(R.drawable.ic_reading_battery_body),
            icon(R.drawable.ic_reading_battery_bolt));
        mReadingDrawer.setSkyDrawable(new com.termux.app.statusbar.WeatherIconDrawable(context));
        mReadingDrawer.setItemArt(icon(R.drawable.ic_rl_bell), icon(R.drawable.ic_dk_font_size_toggle),
            icon(R.drawable.ic_ms_speed),
            context.getString(R.string.control_bar_minimal_gpu));
        mReadingDrawer.setMediaArt(icon(R.drawable.ic_rl_play), icon(R.drawable.ic_rl_pause),
            icon(R.drawable.ic_rl_skip_previous), icon(R.drawable.ic_rl_skip_next));
        setContentDescription(context.getString(R.string.control_bar_top_status));
    }

    @Nullable
    private Drawable icon(@DrawableRes int id) {
        Drawable drawable = ContextCompat.getDrawable(getContext(), id);
        return drawable == null ? null : drawable.mutate();
    }

    private float dp(float value) {
        return mKit.dp(value);
    }

    // ---- what the controller sets ----------------------------------------------------------------

    /**
     * The status row's items to draw ({@link StatusRow#topItems}), across {@code cells} cells; nothing
     * happens when they are the ones shown.
     */
    void setItems(@NonNull List<DockItem> items, int cells) {
        if (cells == mCells && items.equals(mItems)) return;
        mItems = items;
        mCells = cells;
        place();
        invalidate();
    }

    /** The status row's items as last set. */
    @NonNull
    List<DockItem> items() {
        return mItems;
    }

    /** The notifications that wait changed: the notifications item reads their count. */
    void setWaiting(int waiting) {
        if (waiting == mWaiting) return;
        mWaiting = waiting;
        if (mStatusItems.has(com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS)) invalidate();
    }

    /** Home's rows, for its pages pill; nothing happens when they are the ones shown. */
    void setRows(@NonNull ControlBarRows rows) {
        if (rows.equals(mRows)) return;
        moveThumb(mRows, rows);
        mRows = rows;
        place();
        invalidate();
    }

    /** The reading slot's answer: {@code shown} false leaves the bar its pages alone. */
    void setReading(boolean shown, @Nullable ReadingValue value) {
        if (shown == mReadingShown && java.util.Objects.equals(value, mValue)) return;
        mReadingShown = shown;
        mValue = value;
        place();
        invalidate();
    }

    /** The clock's face and words for its larger forms, made with the first face told. */
    @Nullable private DockClockArt mClockArt;

    /** The face the clock wears from two lines tall ({@code dock.clock_face}). */
    void setClockFace(@NonNull String face) {
        if (mClockArt == null) {
            mClockArt = new DockClockArt(getContext());
            mClockArt.setInk(mKit.ink);
            mReadingDrawer.setClockArt(mClockArt);
        }
        if (mClockArt.face() == com.termux.app.launcher.widget.builtin.ClockFace.fromKey(face)) return;
        mClockArt.setFace(face);
        invalidate();
    }

    void setFahrenheit(boolean fahrenheit) {
        mReadingDrawer.setFahrenheit(fahrenheit);
    }

    /** The history and facts a wide reading's one-line form reads, as the Dock's. */
    void setReadingDetails(@Nullable ReadingDetails details) {
        mReadingDrawer.setReadingDetails(details);
        invalidate();
    }

    /** The weather's condition and the day's high and low for a wide weather item; one line holds no hours. */
    void setDockWeather(@NonNull DockWeather weather) {
        mReadingDrawer.setDockWeather(weather, NO_HOURS);
        invalidate();
    }

    private static final com.termux.app.statusbar.WeatherIconDrawable[] NO_HOURS =
        new com.termux.app.statusbar.WeatherIconDrawable[0];

    /** The glyphs changed ({@link ReadingSlot.Sink#onGlyphs}); placed again when the weather's text moved. */
    /** What the Notifications item lists beyond the bell, as last read. */
    void setDockNotes(@NonNull DockNotes notes) {
        mReadingDrawer.setDockNotes(notes);
        if (mStatusItems.has(com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS)) invalidate();
    }

    void setReadingGlyphs(@NonNull ReadingGlyphs glyphs) {
        boolean first = mGlyphs == null;
        mGlyphs = glyphs;
        mReadingDrawer.prepareSky(glyphs);
        String weather = glyphs.weather();
        boolean calmMoved = mReadingDrawer.calm()
            && mReadingDrawer.calmWidthPx(glyphs, mWeatherTextPx) != mCalmPlacedPx;
        // Expressive fits its pill to the indicators it holds: one turned on or off places it again.
        int shape = (glyphs.cpuOn() ? 1 : 0) | (glyphs.ramOn() ? 2 : 0) | (glyphs.batteryOn() ? 4 : 0)
            | (glyphs.media() ? 8 : 0);
        boolean shapeMoved = shape != mShapePlaced;
        mShapePlaced = shape;
        if (first || calmMoved || shapeMoved || !weather.equals(mWeatherMeasured)) {
            mWeatherMeasured = weather;
            mWeatherTextPx = weather.isEmpty() ? 0f : readingTextWidth(weather);
            place();
        } else if (mReadingShown) {
            glyphs.setValues(mValuesShown || mReadingDrawer.calm());
        }
        invalidate();
    }

    /** Which indicators the glyphs held when the pill was last placed (bits: cpu, ram, battery, media). */
    private int mShapePlaced = -1;

    /** The Calm line's width the pill was last placed for, px. */
    private float mCalmPlacedPx = -1f;

    /** Calm (thin meters in the ink) or Expressive (the coloured glyphs); places again when it moved. */
    void setStatusStyle(boolean calm) {
        if (calm == mReadingDrawer.calm()) return;
        mReadingDrawer.setCalm(calm, getContext().getString(R.string.control_bar_calm_cpu),
            getContext().getString(R.string.control_bar_calm_memory));
        mReadingDrawer.prepareSky(mGlyphs);
        place();
        invalidate();
    }

    /** Whether the indicators want their values (#493): a wish the bar's own room answers. */
    void setReadingDetail(boolean values) {
        if (values == mValuesWanted) return;
        mValuesWanted = values;
        mReadingDrawer.setCalmValues(values);
        place();
        invalidate();
    }

    /** The dock's inks: {@code ink} for marks and glyphs, {@code accent} for what is lit. */
    void setInks(int ink, int accent) {
        refreshSchemeRoles();
        // The clock's face takes the ink at rest only: a crossing's blended inks would remake it each frame.
        if (mClockArt != null && mClockArt.setInk(ink)) invalidate();
        if (mKit.ink == ink && mKit.accent == accent) return;
        mKit.ink = ink;
        mKit.accent = accent;
        mKit.capsuleBacking = ReadingPill.backingColor(ink);
        mPlaceBacking = PlacePill.backingColor(ink, accent, ControlBarView.PLACE_TARGET);
        invalidate();
    }

    /** The ink alone, on a crossing's frames. */
    void setInk(int ink) {
        if (mKit.ink == ink) return;
        mKit.ink = ink;
        mKit.capsuleBacking = ReadingPill.backingColor(ink);
        mPlaceBacking = PlacePill.backingColor(ink, mKit.accent, ControlBarView.PLACE_TARGET);
        invalidate();
    }

    /** The source of the bar's glass; null leaves the capsule's own fill. */
    void setGlassSource(@Nullable GlassSource source) {
        if (source == mGlassSource) return;
        letGlassGo();
        mGlassSource = source;
        dressGlass();
    }

    /** The look moved: the glass is asked for again while the bar is on screen. */
    void redressGlass() {
        dressGlass();
    }

    /** Whether the bar wears the glass service's glass (else the capsule's own fill). */
    boolean wearsGlass() {
        return mGlassWorn;
    }

    /**
     * Wears the dock's glass while the bar stands and is sized (a capsule, round at half its
     * height); the capsule's own fill is the fallback when none is granted. Hidden, the glass goes.
     */
    private void dressGlass() {
        GlassSource source = mGlassSource;
        if (source == null || getVisibility() != VISIBLE || getWidth() <= 0 || getHeight() <= 0) return;
        Drawable glass = source.glass(getHeight() / 2f, this);
        mGlassWorn = glass != null;
        setBackground(glass);
    }

    /** Lets the glass go: its entry, and the background back to none. */
    private void letGlassGo() {
        GlassSource source = mGlassSource;
        if (source != null) source.letGo(this);
        mGlassWorn = false;
        if (getBackground() != null) setBackground(null);
    }

    /** Shows or hides the bar; nothing happens when it already is. */
    void show(boolean shown) {
        int visibility = shown ? VISIBLE : GONE;
        if (getVisibility() == visibility) return;
        setVisibility(visibility);
        if (shown) dressGlass();
        else letGlassGo();
    }

    boolean valuesShown() {
        return mValuesShown;
    }

    /** The indicators' cell, in the bar's coordinates, where the popover anchors. */
    @NonNull
    Rect readingCell() {
        mReading.roundOut(mReadingCell);
        return mReadingCell;
    }

    private void refreshSchemeRoles() {
        mKit.tertiary = com.google.android.material.color.MaterialColors.getColor(this,
            com.google.android.material.R.attr.colorTertiary, mKit.tertiary);
        mKit.secondary = com.google.android.material.color.MaterialColors.getColor(this,
            com.google.android.material.R.attr.colorSecondary, mKit.secondary);
    }

    // ---- placing ---------------------------------------------------------------------------------

    /**
     * Where the bar stands: below Android's status bar and cutout, wherever the keyboard is. The
     * chrome layer starts below the root's status-bar padding, so where it starts is read after
     * every layout pass, once it is known, rather than at attach (when it still reads 0 and the bar
     * stood a whole status bar too low).
     */
    @NonNull private final android.view.ViewTreeObserver.OnGlobalLayoutListener mFollowLayout =
        this::follow;
    /** Where the layer stands in the window, reused by every {@link #follow}. */
    @NonNull private final int[] mLayerAt = new int[2];

    @NonNull
    @Override
    public WindowInsets onApplyWindowInsets(@NonNull WindowInsets insets) {
        // The root consumes the system insets before they reach the layers; read the window's own.
        follow();
        return super.onApplyWindowInsets(insets);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnGlobalLayoutListener(mFollowLayout);
        follow();
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnGlobalLayoutListener(mFollowLayout);
        mClock.setRunning(false);
        removeCallbacks(mMediaHold);
        mReadingDrawer.releaseCover();
        super.onDetachedFromWindow();
    }

    private void follow() {
        if (getVisibility() != VISIBLE) return;
        WindowInsets insets = getRootWindowInsets();
        if (insets == null) return;
        // The status bar as it shows: hidden (fullscreen), it leaves no band to stand under.
        int status = androidx.core.view.WindowInsetsCompat.toWindowInsetsCompat(insets, this)
            .getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top;
        int cutout = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && insets.getDisplayCutout() != null) {
            cutout = insets.getDisplayCutout().getSafeInsetTop();
        }
        int layerTop = 0;
        if (getParent() instanceof View) {
            ((View) getParent()).getLocationInWindow(mLayerAt);
            layerTop = mLayerAt[1];
        }
        float top = TopStatusBar.topInLayerPx(status, cutout, layerTop, mKit.density);
        if (getTranslationY() != top) setTranslationY(top);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        place();
        dressGlass();
    }

    /**
     * The bar's rects: each of the status row's items in the span it has in the Dock's row, laid
     * across the bar's cells from one end pad to the other.
     */
    private void place() {
        int width = getWidth();
        int height = getHeight();
        mBar.set(0f, 0f, width, height);
        float pad = TopStatusBar.endPadPx(height, mKit.density);
        ControlBarRows rows = mRows;
        boolean home = rows != null && rows.home;
        DockGrid grid = new DockGrid(pad, width - pad, 0f, mCells);
        float pillHeight = PageSegments.heightPx(height, mKit.density);
        float top = PageSegments.top(height / 2f, pillHeight);
        mValuesShown = false;
        mPlace.clearBadge();
        mReading.setEmpty();
        mStatusItems.clear();
        mStrip = new MarkStrip(0, 0f, 0f, 0f);
        mStripLeft = pad;
        mStripRight = pad;
        mPipFirst = 0;
        mMarksMore.setEmpty();
        mMarksHidden = 0;
        // The items stand by their content, one gap apart where their spans meet (StatusRun), as
        // the Dock's grid places them.
        mRun.reset();
        float gap = dp(StatusRun.GAP_DP);
        for (DockItem item : mItems) {
            if (!item.isBlock() || item.first() < 0 || item.end() > mCells) continue;
            DockGrid.Span span = grid.span(item);
            float from = mRun.startPx(item.line(), item.first(), span.from, gap);
            float drawn = Float.NaN;
            switch (item.block()) {
                case PLACE:
                    // Home's mark on Home; a Workspace's kind and number over its windows.
                    if (rows != null) {
                        mBadge.set(span.from, top, span.to, top + pillHeight);
                        mPlace.fitBadge(rows);
                        if (!mBadge.isEmpty()) drawn = mBadge.right;
                    }
                    break;
                case MARKS: {
                    float gapPx = dp(ControlBarView.MARK_GAP_DP);
                    mStripLeft = from;
                    mStripRight = span.to;
                    if (home) {
                        int shown = PageSegments.shown(rows.marks.size()) ? rows.marks.size() : 0;
                        float cell = mMarks.segmentCellPx(rows.homePageMarks());
                        mStrip = new MarkStrip(shown, cell, gapPx, mStripRight - mStripLeft);
                        if (shown > 0) drawn = mStripLeft + mStrip.packedLength();
                    } else if (rows != null) {
                        // A pip per window, as many as the span holds, the rest a "+n" after them.
                        float cell = WindowPips.cellPx(height, mKit.density);
                        float room = mStripRight - mStripLeft;
                        WindowPips.Fold fold = WindowPips.fold(rows.marks.size(), rows.litIndex(), room, cell, gapPx);
                        mPipFirst = fold.first;
                        if (fold.hidden != mMarksHidden || mMarksMoreLabel.isEmpty()) {
                            mMarksMoreLabel = fold.hidden > 0 ? WorkspaceCapsuleDrawer.moreLabel(fold.hidden) : "";
                        }
                        mMarksHidden = fold.hidden;
                        if (fold.hidden > 0) {
                            float at = mStripLeft + fold.shown * (cell + gapPx);
                            mMarksMore.set(at, 0f, Math.min(mStripRight, at + cell), height);
                            room = Math.max(0f, at - gapPx - mStripLeft);
                        }
                        mStrip = new MarkStrip(fold.shown, cell, gapPx, room);
                        if (fold.shown > 0) {
                            drawn = mMarksMore.isEmpty() ? mStripLeft + mStrip.packedLength() : mMarksMore.right;
                        }
                    }
                    break;
                }
                default:
                    if (StatusItemCells.holds(item.block())) {
                        mStatusItems.add(item.block(), span.from, 0f, span.to, height);
                        // One line here, but as wide as placed: a wide reading draws its wide form.
                        mStatusItems.sizeLast(item.block(), item.width(), 1);
                        drawn = span.to;
                    }
                    break;
            }
            mRun.drew(item.line(), item.first(), item.end(), drawn);
        }
    }

    /** Which readings stand whole in the span (the Dock grid's rule). */
    @NonNull private final ReadingFit mFit = new ReadingFit();
    /** The width the drawn readings take with their pads, as last placed, px (0: none). */
    private float mReadingContentPx;

    /** The weather text's width as the span shows it: 0 when the span has no room for it. */
    private float fitWeatherPx() {
        return mFit.weather ? mWeatherTextPx : 0f;
    }

    /** The place badge as placed, for tests. */
    @NonNull
    RectF badgeBounds() {
        return new RectF(mBadge);
    }

    /** Whether the place badge draws its label, for tests. */
    boolean badgeLabelShown() {
        return mPlace.labelShown();
    }

    /** The place badge's width with its label, for tests. */
    float badgeFullWidth(@NonNull ControlBarRows rows) {
        return mPlace.fullWidth(rows);
    }

    /** The place badge's width without its label, for tests. */
    float badgeIconOnlyWidth(@NonNull ControlBarRows rows) {
        return mPlace.iconOnlyWidth(rows);
    }

    /** The indicators' pill as placed, in the bar's coordinates, for tests. */
    @NonNull
    RectF readingBounds() {
        return new RectF(mReading);
    }

    /** The width of the icon reading's title as drawn, px, for tests. */
    float readingTitleWidthPx() {
        return mReadingTitle.isEmpty() ? 0f : readingTextWidth(mReadingTitle);
    }

    /** The width the drawn readings take with their pads, px, for tests. */
    float readingContentPx() {
        return mReadingContentPx;
    }

    /** {@code text} cut with an ellipsis to {@code roomPx} at the reading's size and face; empty when no room. */
    @NonNull
    private String fitReadingText(@NonNull String text, float roomPx) {
        if (text.isEmpty() || roomPx <= 0f) return "";
        if (readingTextWidth(text) <= roomPx) return text;
        Paint paint = mKit.text;
        float size = paint.getTextSize();
        Typeface face = paint.getTypeface();
        paint.setTypeface(mKit.readingFace);
        paint.setTextSize(mKit.sp(BarType.READING_SP));
        String fitted = android.text.TextUtils.ellipsize(text, new android.text.TextPaint(paint), roomPx,
            android.text.TextUtils.TruncateAt.END).toString();
        paint.setTypeface(face);
        paint.setTextSize(size);
        return fitted;
    }

    /** {@code text}'s width at the reading's size and face. */
    private float readingTextWidth(@NonNull String text) {
        Paint paint = mKit.text;
        float size = paint.getTextSize();
        Typeface face = paint.getTypeface();
        paint.setTypeface(mKit.readingFace);
        paint.setTextSize(mKit.sp(BarType.READING_SP));
        float width = paint.measureText(text);
        paint.setTypeface(face);
        paint.setTextSize(size);
        return width;
    }

    /** The widest value ({@link ReadingDetail#WIDEST}) at the reading's size, in tabular figures. */
    private float valueTextWidth() {
        String was = mKit.text.getFontFeatureSettings();
        mKit.text.setFontFeatureSettings(ReadingDetail.TABULAR);
        float width = readingTextWidth(ReadingDetail.WIDEST);
        mKit.text.setFontFeatureSettings(was);
        return width;
    }

    /** Home's page changed in the same pill: the thumb travels there; else it stands there at once. */
    private void moveThumb(@Nullable ControlBarRows before, @NonNull ControlBarRows after) {
        int lit = after.home ? after.litIndex() : -1;
        boolean samePill = before != null && before.home && after.home
            && before.marks.size() == after.marks.size()
            && before.homePageMarks() == after.homePageMarks();
        if (!samePill || !isAttachedToWindow() || getVisibility() != VISIBLE || getHeight() <= 0) {
            mThumb.snap(lit);
            return;
        }
        Context context = getContext();
        boolean fade = PillThumb.fades(com.termux.app.AnimationSpeed.isOff(context),
            ReducedMotion.isEnabled(context) || !ValueAnimator.areAnimatorsEnabled());
        long duration = PillThumb.durationMs(fade, com.termux.app.AnimationSpeed.multiplier(context));
        if (mThumb.retarget(lit, android.view.animation.AnimationUtils.currentAnimationTimeMillis(),
                fade, duration)) {
            postInvalidateOnAnimation();
        }
    }

    // ---- drawing ---------------------------------------------------------------------------------

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (mBar.isEmpty()) return;
        // The dock's glass is the background while granted; else the same capsule as the dock's
        // track, one unbroken bar.
        if (!mGlassWorn) {
            mKit.capsule.draw(canvas, mBar, mBar.height() / 2f, mKit.capsuleBacking, mKit.ink,
                CapsuleLook.Role.TOOLS);
        }
        ControlBarRows rows = mRows;
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
        // Each item stays inside its span: a narrow chip's label or a mark's digits never paint
        // over the next item.
        if (rows != null && !mBadge.isEmpty()) {
            int saved = canvas.save();
            canvas.clipRect(mBadge.left, 0f, mBadge.right, getHeight());
            mPlace.drawBadge(canvas, rows, mPlaceBacking);
            canvas.restoreToCount(saved);
        }
        if (rows != null && mStrip.count() > 0) {
            int saved = canvas.save();
            canvas.clipRect(mStripLeft, 0f, mStripRight, getHeight());
            if (rows.home) {
                mMarks.drawMarks(canvas, rows, mStrip, mStripLeft, 0f, getHeight(), now, true, 0f);
            } else {
                mPips.draw(canvas, rows, mStrip, mPipFirst, mStripLeft, 0f, getHeight(), false, -1L, true, 0f);
                if (!mMarksMore.isEmpty()) drawMarksMore(canvas);
            }
            canvas.restoreToCount(saved);
            if (mThumb.movingAt(now)) postInvalidateOnAnimation();
        }
        int items = mStatusItems.count();
        boolean clock = mStatusItems.has(com.termux.app.controlbar.dock.DockBlock.CLOCK);
        String time = clock ? mClock.text() : "";
        for (int i = 0; i < items; i++) {
            StatusItemCells.Cell cell = mStatusItems.get(i);
            mReadingDrawer.drawItem(canvas, cell.block, cell.rect, cell.cells, cell.lines, mGlyphs, time, mWaiting);
        }
        mClock.setRunning(clock && isAttachedToWindow() && getVisibility() == VISIBLE);
    }

    /** The "+n" after a Workspace's pips, in the idle ink. */
    private void drawMarksMore(@NonNull Canvas canvas) {
        Paint text = mKit.text;
        Paint.Align align = text.getTextAlign();
        float size = text.getTextSize();
        int colour = text.getColor();
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(mKit.sp(BarType.READING_SP) * 0.9f);
        text.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(mKit.ink,
            Math.round(255f * PageSegments.IDLE_INK)));
        text.getFontMetrics(mMarksMoreMetrics);
        canvas.drawText(mMarksMoreLabel, mMarksMore.centerX(),
            mMarksMore.centerY() - (mMarksMoreMetrics.ascent + mMarksMoreMetrics.descent) / 2f, text);
        text.setTextAlign(align);
        text.setTextSize(size);
        text.setColor(colour);
    }

    // ---- touch -----------------------------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = x;
                mDownY = y;
                mDownOn = pageAt(x) != MarkStrip.NONE || mStatusItems.at(x, y) != null || mBadge.contains(x, y)
                    || mMarksMore.contains(x, y);
                removeCallbacks(mMediaHold);
                StatusItemCells.Cell held = mStatusItems.at(x, y);
                // Now playing's tap plays or pauses: its hold opens the Media page.
                if (held != null && held.block == com.termux.app.controlbar.dock.DockBlock.MEDIA) {
                    mMediaHeld = held;
                    postDelayed(mMediaHold, android.view.ViewConfiguration.getLongPressTimeout());
                }
                return mDownOn;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(x - mDownX) > mSlop || Math.abs(y - mDownY) > mSlop) {
                    mDownOn = false;
                    removeCallbacks(mMediaHold);
                }
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(mMediaHold);
                if (!mDownOn) return true;
                mDownOn = false;
                int page = pageAt(x);
                if (page != MarkStrip.NONE) {
                    // A Home page's mark, or a Workspace's window from the first pip shown.
                    mListener.onTopPage(page + mPipFirst);
                } else if (mMarksMore.contains(x, y)) {
                    // The "+n": the Switcher lists every window.
                    mListener.onTopPlace();
                } else if (mStatusItems.at(x, y) != null) {
                    StatusItemCells.Cell cell = mStatusItems.at(x, y);
                    com.termux.app.statusbar.TopPaneMediaState playing = mGlyphs == null ? null : mGlyphs.mediaState();
                    if (cell.block == com.termux.app.controlbar.dock.DockBlock.MEDIA && playing != null
                            && DockItemForm.of(cell.block, cell.cells, cell.lines, false) != DockItemForm.Form.PLAIN) {
                        // Now playing: each button acts, anywhere else plays or pauses.
                        DockMediaActs.run(mReadingDrawer.mediaTargetAt(cell.rect, cell.cells, cell.lines, x, y), playing);
                    } else {
                        cell.rect.roundOut(mReadingCell);
                        mListener.onTopItem(cell.block, mReadingCell);
                    }
                } else if (mBadge.contains(x, y)) {
                    mListener.onTopPlace();
                }
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                mDownOn = false;
                removeCallbacks(mMediaHold);
                return true;
            default:
                return true;
        }
    }

    /** The Now playing item a finger holds, and the hold that opens its Media page. */
    @Nullable private StatusItemCells.Cell mMediaHeld;
    @NonNull private final Runnable mMediaHold = this::mediaHeld;

    private void mediaHeld() {
        StatusItemCells.Cell cell = mMediaHeld;
        if (cell == null || !mDownOn) return;
        mDownOn = false;
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        cell.rect.roundOut(mReadingCell);
        mListener.onTopItem(cell.block, mReadingCell);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    /** The pip under {@code x}, or {@link MarkStrip#NONE}. */
    private int pageAt(float x) {
        return mStrip.count() <= 0 ? MarkStrip.NONE : mStrip.indexAt(x - mStripLeft);
    }
}
