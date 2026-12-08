package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.util.Map;

import static com.termux.app.controlbar.ControlBarView.READING_ICON_DP;

/**
 * Draws the reading slot: its pill, the reading's icon and text, and the glyph cluster (CPU, RAM
 * and battery bodies, the divider, the weather). It draws what the view placed; never lays out.
 */
final class ReadingDrawer {
    /** What the pill's text is, as the view works it out for its form and width. */
    interface Text {
        /** The text the pill draws now. */
        @NonNull String shown();

        /** The scale {@code text} is drawn at. */
        float scale(@NonNull String text);

        /** {@code text}'s width at the reading's own size. */
        float width(@NonNull String text);
    }

    /** The glyphs' empty body (the ink at 0.45) and outline, of 255. */
    static final int READING_TRACK_ALPHA = 115;
    static final int READING_OUTLINE_ALPHA = 230;
    @NonNull private final BarDrawKit mKit;
    @NonNull private final Paint mFill;
    @NonNull private final Paint mText;
    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();
    @NonNull private final RectF mScratch;
    @NonNull private final Rect mIconBounds;
    @NonNull private final RectF mReading;
    /** The pill being drawn: the slot's rect, or the morphing one. */
    @NonNull private RectF mPill;
    private float mSpreadT = 1f;
    /** The pill's corner, px; negative for a full pill. */
    private float mCornerPx = -1f;
    /** How far each glyph's cell grows for its value along a row ({@link ReadingDetail#valuePx}); 0 draws glyphs alone. */
    private float mValuePx;
    /** Where the glyphs were last drawn, for {@link #glyphAt}: their centres, the divider, the weather's line. */
    private float mHitCpuX = Float.NaN;
    private float mHitRamX = Float.NaN;
    private float mHitBatteryX = Float.NaN;
    private float mHitDividerX = Float.NaN;
    private float mHitWeatherTop = Float.NaN;
    /** The Calm line's cells' spans, left and right (the meters, the battery, the tail); NaN when off. */
    private float mHitCpuRight = Float.NaN;
    private float mHitRamRight = Float.NaN;
    private float mHitBatteryRight = Float.NaN;
    private float mHitTailX = Float.NaN;
    private float mHitTailRight = Float.NaN;
    /** The Calm battery's and tail's cell widths, as last laid out. */
    private float mCalmBatteryPx;
    private float mCalmTailPx;
    @NonNull private ReadingKind mHitTail = ReadingKind.WEATHER;
    /** Whether the last glyphs drawn were the Calm line, whose parts are hit by the nearest. */
    private boolean mHitCalm;
    @NonNull private final float[] mSpread = new float[ReadingSpread.SIZE];
    @NonNull private final Map<ReadingKind, Drawable> mReadingIcons;
    @NonNull private final Text mReadingText;
    @NonNull private final ToolDrawer mTools;
    /** The glyph drawables: an outline, and the body whose fill the level clips. */
    @Nullable private final Drawable mCpuOutline;
    @Nullable private final Drawable mCpuBody;
    @Nullable private final Drawable mRamOutline;
    @Nullable private final Drawable mRamBody;
    @Nullable private final Drawable mBatteryOutline;
    @Nullable private final Drawable mBatteryBody;
    @Nullable private final Drawable mBatteryBolt;
    /**
     * The weather's picture: the line drawing in a quiet palette on the Calm line, the filled one
     * in its colours among the Expressive glyphs. Null where the view gave none, and then the
     * plain cloud is drawn. The picture and its palette are made in {@link #prepareSky}, when
     * the sky, the style, the accent or the ink's side changes; a draw only moves the ink.
     */
    @Nullable private com.termux.app.statusbar.WeatherIconDrawable mSky;
    @Nullable private com.termux.app.statusbar.WeatherIcons.Icon mSkyIcon;
    private int mSkyAccent;
    private boolean mSkyCalm;
    private boolean mSkyLightInk;

    /** The drawable the weather's picture is drawn with; set once by the view that owns the context. */
    void setSkyDrawable(@Nullable com.termux.app.statusbar.WeatherIconDrawable sky) {
        mSky = sky;
    }

    /** Whether the weather draws on the Calm line now: Calm, and not down a rail. */
    private boolean skyCalm() {
        return mCalm && !mKit.form.isRail();
    }

    /**
     * Makes the weather's picture ready for the next draw. The view calls this when the glyphs,
     * the style or the inks change; a draw calls it again as a backstop, where it finds nothing
     * to do. The ink itself is not part of what it compares: only which side of the tone scale
     * it is on, so an ink blending across a page change makes nothing.
     */
    void prepareSky(@Nullable ReadingGlyphs glyphs) {
        prepareSky(glyphs, skyCalm());
    }

    private void prepareSky(@Nullable ReadingGlyphs glyphs, boolean calm) {
        com.termux.app.statusbar.WeatherIcons.Icon sky = glyphs == null ? null : glyphs.sky();
        if (mSky == null || sky == null) return;
        boolean lightInk = com.termux.app.statusbar.WeatherPalette.lightInk(mKit.ink);
        if (sky == mSkyIcon && calm == mSkyCalm && mKit.accent == mSkyAccent
            && lightInk == mSkyLightInk) return;
        mSkyIcon = sky;
        mSkyCalm = calm;
        mSkyAccent = mKit.accent;
        mSkyLightInk = lightInk;
        mSky.set(sky, calm ? com.termux.app.statusbar.WeatherIcons.Set.LINE
                : com.termux.app.statusbar.WeatherIcons.Set.FILLED,
            com.termux.app.statusbar.WeatherPalette.of(calm
                ? com.termux.app.statusbar.WeatherPalette.Mode.QUIET
                : com.termux.app.statusbar.WeatherPalette.Mode.FULL, mKit.accent, mKit.ink, mKit.accent));
    }

    /** Draws the weather's icon in {@code cell}: the sky {@code glyphs} carries, or the plain cloud. */
    private void drawSky(@NonNull Canvas canvas, @NonNull ReadingGlyphs glyphs, @NonNull RectF cell,
                         float size, boolean calm) {
        if (glyphs.sky() == null || mSky == null || size <= 0f) {
            mTools.drawIcon(canvas, mReadingIcons.get(ReadingKind.WEATHER), cell, size, mKit.ink);
            return;
        }
        prepareSky(glyphs, calm);
        mSky.setInk(mKit.ink);
        int s = Math.round(size);
        int l = Math.round(cell.centerX() - s / 2f);
        int t = Math.round(cell.centerY() - s / 2f);
        mSky.setBounds(l, t, l + s, t + s);
        mSky.draw(canvas);
    }

    /** The fills' colours and what they were worked out for, so a draw does no colour maths. */
    private int mCpuFill;
    private int mRamFill;
    private int mBatteryFill;
    private int mFillAccent;
    private int mFillTertiary;
    private int mFillSecondary;
    private boolean mFillCharging;
    private boolean mFillDark;
    private int mFillCpuStep = -2;
    private int mFillRamStep = -2;
    private int mFillBatteryStep = -2;

    ReadingDrawer(@NonNull BarDrawKit kit, @NonNull RectF reading,
                  @NonNull Map<ReadingKind, Drawable> readingIcons, @NonNull Text readingText,
                  @NonNull ToolDrawer tools, @Nullable Drawable cpuOutline, @Nullable Drawable cpuBody,
                  @Nullable Drawable ramOutline, @Nullable Drawable ramBody,
                  @Nullable Drawable batteryOutline, @Nullable Drawable batteryBody,
                  @Nullable Drawable batteryBolt) {
        mKit = kit;
        mFill = kit.fill;
        mText = kit.text;
        mScratch = kit.scratch;
        mIconBounds = kit.iconBounds;
        mReading = reading;
        mPill = reading;
        mReadingIcons = readingIcons;
        mReadingText = readingText;
        mTools = tools;
        mCpuOutline = cpuOutline;
        mCpuBody = cpuBody;
        mRamOutline = ramOutline;
        mRamBody = ramBody;
        mBatteryOutline = batteryOutline;
        mBatteryBody = batteryBody;
        mBatteryBolt = batteryBolt;
    }

    /** Whether the glyph readings draw Calm (meters in the ink) rather than Expressive (coloured glyphs). */
    private boolean mCalm;
    @NonNull private String mCpuCaption = "CPU";
    @NonNull private String mRamCaption = "MEM";
    @NonNull private final float[] mCalmLine = new float[CalmStatusLayout.SIZE];
    /** The widest battery text, so the pill keeps its length as the charge moves. */
    private static final String WIDEST_BATTERY = "100%";

    /** Calm or Expressive, with the meters' captions. Set when the style changes, never per frame. */
    void setCalm(boolean calm, @NonNull String cpuCaption, @NonNull String ramCaption) {
        mCalm = calm;
        mCpuCaption = cpuCaption;
        mRamCaption = ramCaption;
    }

    /** Whether Calm's meters carry their percent in place of their caption (the Indicators' Values choice). */
    private boolean mCalmValues;

    /** The Values choice for the Calm line: each meter reads its percent. Set when the choice changes. */
    void setCalmValues(boolean values) {
        mCalmValues = values;
    }

    /**
     * Which readings a grid span has room for ({@link ReadingFit}); all of them on the fixed rows.
     * The Calm line reads {@link #fitCalm}'s answer instead, which this resets.
     */
    void setFit(boolean cpu, boolean ram, boolean battery) {
        mFitCpu = cpu;
        mFitRam = ram;
        mFitBattery = battery;
        mFitWeather = true;
    }

    /**
     * Decides which readings the Calm line keeps in {@code roomPx} (its own widths, not the
     * Expressive glyphs'): the weather gives way first, then the battery, the memory and the
     * processor, as {@link ReadingFit} orders them. What is dropped is neither drawn nor a target.
     */
    void fitCalm(@NonNull ReadingGlyphs glyphs, float weatherTextPx, float roomPx, float padPx) {
        mFitCpu = true;
        mFitRam = true;
        mFitBattery = true;
        mFitWeather = true;
        if (calmFits(glyphs, weatherTextPx, roomPx, padPx)) return;
        mFitWeather = false;
        if (calmFits(glyphs, weatherTextPx, roomPx, padPx)) return;
        mFitBattery = false;
        if (calmFits(glyphs, weatherTextPx, roomPx, padPx)) return;
        mFitRam = false;
        if (calmFits(glyphs, weatherTextPx, roomPx, padPx)) return;
        mFitCpu = false;
    }

    private boolean calmFits(@NonNull ReadingGlyphs glyphs, float weatherTextPx, float roomPx, float padPx) {
        return calmWidthPx(glyphs, weatherTextPx) + 2f * padPx <= roomPx;
    }

    private boolean mFitWeather = true;

    private boolean mFitCpu = true;
    private boolean mFitRam = true;
    private boolean mFitBattery = true;

    boolean calm() {
        return mCalm;
    }

    /** The Calm line's width for {@code glyphs} with the weather's text {@code weatherTextPx} wide, px. */
    float calmWidthPx(@NonNull ReadingGlyphs glyphs, float weatherTextPx) {
        calmLayout(glyphs, weatherTextPx);
        return mCalmLine[CalmStatusLayout.WIDTH];
    }

    private void calmLayout(@NonNull ReadingGlyphs glyphs, float weatherTextPx) {
        float density = dp(1f);
        float battery = glyphs.batteryOn() && mFitBattery
            ? CalmStatusLayout.glyphCellPx(density, readingTextWidth(WIDEST_BATTERY), true) : 0f;
        float tail = !mFitWeather ? 0f : glyphs.media() ? CalmStatusLayout.glyphCellPx(density, 0f, true)
            : CalmStatusLayout.glyphCellPx(density, weatherTextPx, weatherTextPx > 0f);
        mCalmBatteryPx = battery;
        mCalmTailPx = tail;
        CalmStatusLayout.layout(mCalmLine, density, glyphs.cpuOn() && mFitCpu, glyphs.ramOn() && mFitRam,
            battery, tail);
    }

    /** {@code text}'s width in the reading's type, px. */
    private float readingTextWidth(@NonNull String text) {
        Typeface was = mText.getTypeface();
        float size = mText.getTextSize();
        mText.setTypeface(mKit.readingFace);
        mText.setTextSize(mKit.sp(BarType.READING_SP));
        float width = mText.measureText(text);
        mText.setTypeface(was);
        mText.setTextSize(size);
        return width;
    }

    /** The values beside the glyphs: each cell {@code valuePx} longer, or 0 for the glyphs alone. Set when the bar is placed. */
    void setValuePx(float valuePx) {
        mValuePx = valuePx;
    }

    private float dp(float value) {
        return mKit.dp(value);
    }

    /** The height of a line of the reading's type ({@link BarType#READING_SP}). */
    private float textHeight() {
        Typeface was = mText.getTypeface();
        float size = mText.getTextSize();
        mText.setTypeface(mKit.readingFace);
        mText.setTextSize(mKit.sp(BarType.READING_SP));
        mText.getFontMetrics(mMetrics);
        float height = mMetrics.descent - mMetrics.ascent;
        mText.setTypeface(was);
        mText.setTextSize(size);
        return height;
    }

    /**
     * The glyph of the cluster at {@code (x, y)}, in the coordinates it was last drawn in; null
     * before it was drawn.
     */
    @Nullable
    ReadingKind glyphAt(float x, float y) {
        if (mHitCalm) {
            return ReadingGlyphHit.nearest(x, mHitCpuX, mHitCpuRight, mHitRamX, mHitRamRight, mHitBatteryX,
                mHitBatteryRight, mHitTailX, mHitTailRight, mHitTail);
        }
        if (Float.isNaN(mHitCpuX) && Float.isNaN(mHitRamX) && Float.isNaN(mHitBatteryX)
            && Float.isNaN(mHitDividerX) && Float.isNaN(mHitWeatherTop)) return null;
        return ReadingGlyphHit.kindAt(x, y, mHitCpuX, mHitRamX, mHitBatteryX, mHitDividerX, mHitWeatherTop);
    }

    /** Whether the pill shows the glyph cluster for {@code value} and {@code glyphs}. */
    static boolean glyphsShown(@Nullable ReadingValue value, @Nullable ReadingGlyphs glyphs) {
        return glyphs != null && value != null && value.kind.isGlyph();
    }

    /** The pill's corner, px; negative for a full pill (the rail's, the top status bar's). */
    void setCornerPx(float cornerPx) {
        mCornerPx = cornerPx;
    }

    /**
     * The reading slot: a pill with the reading's icon and the reading whole, its number and unit,
     * in every form (round 5: the one row and the rail cut "100%" to "100"). The rail stacks the
     * reading under the icon, made smaller where the rail is narrower than it.
     */
    /** The reading pill's corner as it is drawn over {@code pill}: the bar's corner, half its smaller side at most. */
    float pillCornerPx(@NonNull RectF pill) {
        float half = Math.min(pill.height(), pill.width()) / 2f;
        return mCornerPx < 0f ? half : Math.min(mCornerPx, half);
    }

    void drawReading(@NonNull Canvas canvas, @Nullable ReadingValue readingValue,
                     @Nullable ReadingGlyphs glyphs, float weatherTextPx, @NonNull RectF pill,
                     float spreadT) {
        mPill = pill;
        mSpreadT = spreadT;
        if (mPill.isEmpty()) return;
        float radius = pillCornerPx(mPill);
        // Its own backing, away from the ink: the reading stays legible at the bar's end, where
        // the wallpaper may be unlike the face the ink was chosen on (round 6).
        mKit.capsule.draw(canvas, mPill, radius, ReadingPill.backingColor(mKit.ink), mKit.ink,
            CapsuleLook.Role.STATUS);
        ReadingValue value = readingValue;
        if (value == null) return;
        if (glyphsShown(readingValue, glyphs)) {
            if (mCalm && !mKit.form.isRail()) drawCalm(canvas, glyphs, weatherTextPx);
            else drawGlyphs(canvas, glyphs, weatherTextPx);
            return;
        }
        String text = mReadingText.shown();
        float icon = dp(READING_ICON_DP);
        mText.setColor(mKit.ink);
        if (mKit.form.isRail()) {
            // The icon over the number, the pair centred in the pill.
            float block = text.isEmpty() ? icon : icon + dp(2f) + textHeight();
            float top = mPill.centerY() - block / 2f;
            mScratch.set(mPill.left, top, mPill.right, top + icon);
            mTools.drawIcon(canvas, mReadingIcons.get(value.kind), mScratch, icon, mText.getColor());
            if (!text.isEmpty()) {
                drawReadingText(canvas, text, mPill.centerX(), top + icon + dp(2f),
                    mReadingText.scale(text));
            }
            return;
        }
        float textWidth = text.isEmpty() ? 0f : mReadingText.width(text);
        float gap = text.isEmpty() ? 0f : dp(3f);
        float left = mPill.centerX() - (icon + gap + textWidth) / 2f;
        mScratch.set(left, mPill.top, left + icon, mPill.bottom);
        mTools.drawIcon(canvas, mReadingIcons.get(value.kind), mScratch, icon, mText.getColor());
        if (!text.isEmpty()) drawReadingText(canvas, text, left + icon + gap + textWidth / 2f,
            mPill.centerY() - textHeight() / 2f, 1f);
    }

    /**
     * The glyph cluster: CPU, RAM and battery as bodies filled from the bottom to their level, then
     * the weather's icon and temperature. One line along a row; down the rail the glyphs stand over
     * the weather. Draws drawables and clips, allocates nothing and asks for no layout.
     */
    private void drawGlyphs(@NonNull Canvas canvas, @NonNull ReadingGlyphs glyphs,
                            float weatherTextPx) {
        resolveFills(glyphs);
        float density = dp(1f);
        float size = dp(ReadingGlyphLayout.GLYPH_DP);
        String weather = glyphs.weather();
        float weatherPx = ReadingGlyphLayout.weatherWidthPx(density, weatherTextPx);
        boolean rail = mKit.form.isRail();
        float glyphsWidth = ReadingGlyphLayout.glyphsWidthPx(density);
        float valuePx = rail ? 0f : mValuePx;
        boolean cpuOn = glyphs.cpuOn() && mFitCpu;
        boolean ramOn = glyphs.ramOn() && mFitRam;
        boolean batteryOn = glyphs.batteryOn() && mFitBattery;
        // Along a row a reading switched off takes no room; down the rail its place stays empty.
        ReadingSpread.layout(mSpread, density, weatherPx, mSpreadT, valuePx, cpuOn, ramOn, batteryOn);
        float lineWidth = rail ? glyphsWidth : mSpread[ReadingSpread.LINE_WIDTH];
        float weatherLine = size + dp(ReadingGlyphLayout.RAIL_LINE_GAP_DP);
        float block = rail && weatherPx > 0f ? weatherLine + textHeight() : size;
        float top = rail ? mPill.centerY() - block / 2f : mPill.top;
        float cy = rail ? top + size / 2f : mPill.centerY();
        // Along a row the cells stand where ReadingSpread puts them at this frame's t; down the
        // rail they keep their own fixed gap.
        float x = mPill.centerX() - lineWidth / 2f;
        float gap = dp(ReadingGlyphLayout.RAIL_GAP_DP);
        float cpuX = rail ? x + dp(ReadingGlyphLayout.CPU_CELL_DP) / 2f : x + mSpread[ReadingSpread.CPU_CENTRE];
        float ramX = rail ? x + dp(ReadingGlyphLayout.CPU_CELL_DP) + gap + dp(ReadingGlyphLayout.RAM_CELL_DP) / 2f
            : x + mSpread[ReadingSpread.RAM_CENTRE];
        float batteryX = rail ? x + dp(ReadingGlyphLayout.CPU_CELL_DP) + gap + dp(ReadingGlyphLayout.RAM_CELL_DP)
            + gap + dp(ReadingGlyphLayout.BATTERY_CELL_DP) / 2f : x + mSpread[ReadingSpread.BATTERY_CENTRE];
        mHitCalm = false;
        mHitTailX = Float.NaN;
        mHitCpuX = cpuOn ? cpuX : Float.NaN;
        mHitRamX = ramOn ? ramX : Float.NaN;
        mHitBatteryX = batteryOn ? batteryX : Float.NaN;
        boolean anyGlyph = cpuOn || ramOn || batteryOn;
        mHitDividerX = !rail && weatherPx > 0f
            ? (anyGlyph ? x + mSpread[ReadingSpread.DIVIDER_LEFT] : x) : Float.NaN;
        mHitWeatherTop = rail && weatherPx > 0f
            ? top + ReadingGlyphLayout.railDividerCentrePx(size, density) : Float.NaN;
        if (cpuOn) {
            drawBodyGlyph(canvas, mCpuOutline, mCpuBody, cpuX, cy,
                size, ReadingGlyphLayout.CPU_BODY_TOP, ReadingGlyphLayout.CPU_BODY_BOTTOM,
                glyphs.cpuStep(), mCpuFill);
        }
        if (ramOn) {
            drawBodyGlyph(canvas, mRamOutline, mRamBody, ramX, cy,
                size, ReadingGlyphLayout.RAM_BODY_TOP, ReadingGlyphLayout.RAM_BODY_BOTTOM,
                glyphs.ramStep(), mRamFill);
        }
        if (batteryOn) {
            drawBatteryGlyph(canvas, batteryX, cy, size,
                glyphs.batteryStep(), mBatteryFill, glyphs.charging());
        }
        if (valuePx > 0f) {
            // Each value in tabular figures, centred in the widest value's box after its glyph.
            float valueGap = dp(ReadingDetail.VALUE_GAP_DP);
            float box = valuePx - valueGap;
            float textTop = cy - textHeight() / 2f;
            if (cpuOn) drawValue(canvas, glyphs.cpuText(),
                cpuX + dp(ReadingGlyphLayout.CPU_CELL_DP) / 2f + valueGap + box / 2f, textTop);
            if (ramOn) drawValue(canvas, glyphs.ramText(),
                ramX + dp(ReadingGlyphLayout.RAM_CELL_DP) / 2f + valueGap + box / 2f, textTop);
            if (batteryOn) drawValue(canvas, glyphs.batteryText(),
                batteryX + dp(ReadingGlyphLayout.BATTERY_CELL_DP) / 2f + valueGap + box / 2f, textTop);
        }
        if (weatherPx <= 0f) return;
        float weatherIcon = dp(ReadingGlyphLayout.WEATHER_ICON_DP);
        float left = rail ? mPill.centerX() - weatherPx / 2f : x + mSpread[ReadingSpread.WEATHER_LEFT];
        float lineCentre = rail ? top + weatherLine + textHeight() / 2f : cy;
        // The fine divider: down the capsule between the battery and the weather along a row, across
        // the cluster between the glyph line and the weather's line down the rail.
        float line = dp(ReadingGlyphLayout.DIVIDER_DP);
        float inset = dp(ReadingGlyphLayout.DIVIDER_INSET_DP);
        mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink, ReadingGlyphLayout.DIVIDER_ALPHA));
        if (rail) {
            float y = top + ReadingGlyphLayout.railDividerCentrePx(size, density) - line / 2f;
            float railInset = dp(ReadingGlyphLayout.RAIL_DIVIDER_INSET_DP);
            mScratch.set(mPill.centerX() - glyphsWidth / 2f + railInset, y,
                mPill.centerX() + glyphsWidth / 2f - railInset, y + line);
        } else if (anyGlyph) {
            float dx = x + mSpread[ReadingSpread.DIVIDER_LEFT];
            mScratch.set(dx, mPill.top + inset, dx + line, mPill.bottom - inset);
        } else {
            // The weather alone along a row: no divider.
            mScratch.setEmpty();
        }
        if (!mScratch.isEmpty()) canvas.drawRect(mScratch, mFill);
        mScratch.set(left, lineCentre - weatherIcon / 2f, left + weatherIcon, lineCentre + weatherIcon / 2f);
        drawSky(canvas, glyphs, mScratch, weatherIcon, false);
        float textLeft = left + weatherIcon + dp(ReadingGlyphLayout.WEATHER_GAP_DP);
        drawReadingText(canvas, weather, textLeft + weatherTextPx / 2f, lineCentre - textHeight() / 2f, 1f);
    }

    /**
     * The Calm line: the processor and memory as thin meters in the ink under their captions, a
     * hairline, the battery's glyph and percent, then the weather (or what is playing). One ink,
     * no coloured fills. Draws only; allocates nothing.
     */
    private void drawCalm(@NonNull Canvas canvas, @NonNull ReadingGlyphs glyphs, float weatherTextPx) {
        calmLayout(glyphs, weatherTextPx);
        float[] line = mCalmLine;
        float x = mPill.centerX() - line[CalmStatusLayout.WIDTH] / 2f;
        float cy = mPill.centerY();
        float meter = dp(CalmStatusLayout.METER_DP);
        float thick = dp(CalmStatusLayout.METER_THICK_DP);
        // The caption over its bar, the pair centred on the pill's middle.
        Typeface face = mText.getTypeface();
        float size = mText.getTextSize();
        Paint.Align align = mText.getTextAlign();
        mText.setTypeface(mKit.labelFace);
        mText.setTextSize(mKit.sp(CalmStatusLayout.CAPTION_SP));
        mText.setTextAlign(Paint.Align.CENTER);
        mText.getFontMetrics(mMetrics);
        float captionHeight = mMetrics.descent - mMetrics.ascent;
        float block = captionHeight + dp(CalmStatusLayout.CAPTION_GAP_DP) + thick;
        float captionTop = cy - block / 2f;
        float barTop = captionTop + captionHeight + dp(CalmStatusLayout.CAPTION_GAP_DP);
        mHitCalm = true;
        mHitCpuX = Float.NaN;
        mHitRamX = Float.NaN;
        mHitBatteryX = Float.NaN;
        mHitDividerX = Float.NaN;
        mHitWeatherTop = Float.NaN;
        mHitTailX = Float.NaN;
        mHitCpuRight = Float.NaN;
        mHitRamRight = Float.NaN;
        mHitBatteryRight = Float.NaN;
        mHitTailRight = Float.NaN;
        // The tail opens the tab of what it shows: what is playing, or the weather.
        mHitTail = ReadingGlyphHit.tailKind(glyphs.media());
        if (glyphs.cpuOn() && mFitCpu) {
            float left = x + line[CalmStatusLayout.CPU_LEFT];
            mHitCpuX = left;
            mHitCpuRight = left + meter;
            drawMeter(canvas, CalmStatusLayout.caption(mCalmValues, mCpuCaption, glyphs.cpuText()), left, meter, captionTop, barTop, thick, glyphs.cpu());
        }
        if (glyphs.ramOn() && mFitRam) {
            float left = x + line[CalmStatusLayout.RAM_LEFT];
            mHitRamX = left;
            mHitRamRight = left + meter;
            drawMeter(canvas, CalmStatusLayout.caption(mCalmValues, mRamCaption, glyphs.ramText()), left, meter, captionTop, barTop, thick, glyphs.ram());
        }
        mText.setTypeface(face);
        mText.setTextSize(size);
        mText.setTextAlign(align);
        if (!Float.isNaN(line[CalmStatusLayout.DIVIDER_LEFT])) {
            float dx = x + line[CalmStatusLayout.DIVIDER_LEFT];
            float inset = dp(ReadingGlyphLayout.DIVIDER_INSET_DP);
            mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink, ReadingGlyphLayout.DIVIDER_ALPHA));
            mScratch.set(dx, mPill.top + inset, dx + dp(CalmStatusLayout.DIVIDER_DP), mPill.bottom - inset);
            canvas.drawRect(mScratch, mFill);
        }
        float glyph = dp(CalmStatusLayout.GLYPH_DP);
        float glyphGap = dp(CalmStatusLayout.GLYPH_GAP_DP);
        float textTop = cy - textHeight() / 2f;
        if (glyphs.batteryOn() && mFitBattery) {
            float left = x + line[CalmStatusLayout.BATTERY_LEFT];
            mHitBatteryX = left;
            mHitBatteryRight = left + mCalmBatteryPx;
            drawBatteryGlyph(canvas, left + glyph / 2f, cy, glyph, glyphs.batteryStep(),
                ColorUtils.setAlphaComponent(mKit.ink, READING_OUTLINE_ALPHA), glyphs.charging());
            String text = glyphs.batteryText();
            drawValue(canvas, text, left + glyph + glyphGap + readingTextWidth(text) / 2f, textTop);
        }
        if (Float.isNaN(line[CalmStatusLayout.TAIL_LEFT])) return;
        float left = x + line[CalmStatusLayout.TAIL_LEFT];
        mHitTailX = left;
        mHitTailRight = left + mCalmTailPx;
        mScratch.set(left, cy - glyph / 2f, left + glyph, cy + glyph / 2f);
        if (glyphs.media()) {
            mTools.drawIcon(canvas, mReadingIcons.get(ReadingKind.MEDIA), mScratch, glyph, mKit.ink);
            return;
        }
        drawSky(canvas, glyphs, mScratch, glyph, true);
        drawReadingText(canvas, glyphs.weather(), left + glyph + glyphGap + weatherTextPx / 2f, textTop, 1f);
    }

    /** One Calm meter: {@code caption} centred over a thin track filled to {@code percent} in the ink. */
    private void drawMeter(@NonNull Canvas canvas, @NonNull String caption, float left, float meter,
                           float captionTop, float barTop, float thick, int percent) {
        mText.setColor(ColorUtils.setAlphaComponent(mKit.ink, READING_OUTLINE_ALPHA));
        canvas.drawText(caption, left + meter / 2f, captionTop - mMetrics.ascent, mText);
        float r = thick / 2f;
        mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink, CalmStatusLayout.TRACK_ALPHA));
        mScratch.set(left, barTop, left + meter, barTop + thick);
        canvas.drawRoundRect(mScratch, r, r, mFill);
        float fill = CalmStatusLayout.fillPx(meter, percent);
        if (fill <= 0f) return;
        mFill.setColor(mKit.ink);
        mScratch.set(left, barTop, left + Math.max(fill, thick), barTop + thick);
        canvas.drawRoundRect(mScratch, r, r, mFill);
    }

    /**
     * One body glyph centred on {@code (cx, cy)}: its body in a dim track, the same body filled from
     * the bottom to {@code step} in {@code fill}, then its outline.
     */
    private void drawBodyGlyph(@NonNull Canvas canvas, @Nullable Drawable outline, @Nullable Drawable body,
                               float cx, float cy, float size, float bodyTop, float bodyBottom, int step,
                               int fill) {
        if (outline == null || body == null) return;
        int s = Math.round(size);
        int left = Math.round(cx - s / 2f);
        int top = Math.round(cy - s / 2f);
        mIconBounds.set(left, top, left + s, top + s);
        int inkTop = top + Math.round(bodyTop * s);
        int inkBottom = top + Math.round(bodyBottom * s);
        int fillTop = ReadingGlyphLayout.fillTopRow(step, inkTop, inkBottom);
        body.setBounds(mIconBounds);
        body.setTint(ColorUtils.setAlphaComponent(mKit.ink, READING_TRACK_ALPHA));
        body.draw(canvas);
        if (step > 0 && fillTop < inkBottom) {
            int saved = canvas.save();
            canvas.clipRect(left, fillTop, left + s, top + s);
            body.setTint(fill);
            body.draw(canvas);
            canvas.restoreToCount(saved);
        }
        outline.setBounds(mIconBounds);
        outline.setTint(ColorUtils.setAlphaComponent(mKit.ink, READING_OUTLINE_ALPHA));
        outline.draw(canvas);
        if (ReadingGlyphTone.isUnknown(step)) drawDash(canvas, left, top, s, bodyTop, bodyBottom);
    }

    /** The neutral dash of an unknown reading: a short ink bar across the middle of the body. */
    private void drawDash(@NonNull Canvas canvas, int left, int top, int s, float bodyTop,
                          float bodyBottom) {
        float cy = top + s * (bodyTop + bodyBottom) / 2f;
        float half = s * ReadingGlyphLayout.DASH_HALF_WIDTH;
        float thick = s * ReadingGlyphLayout.DASH_THICKNESS / 2f;
        mScratch.set(left + s / 2f - half, cy - thick, left + s / 2f + half, cy + thick);
        mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink, READING_OUTLINE_ALPHA));
        canvas.drawRoundRect(mScratch, thick, thick, mFill);
    }

    /**
     * The horizontal battery centred on {@code (cx, cy)}: its body in a dim track, the same body
     * filled from the left to {@code step} in {@code fill}, its outline and nub, and the bolt while
     * charging. Draws drawables and clips only.
     */
    private void drawBatteryGlyph(@NonNull Canvas canvas, float cx, float cy, float size, int step,
                                  int fill, boolean charging) {
        Drawable outline = mBatteryOutline;
        Drawable body = mBatteryBody;
        if (outline == null || body == null) return;
        int s = Math.round(size);
        int left = Math.round(cx - s / 2f);
        int top = Math.round(cy - s / 2f);
        mIconBounds.set(left, top, left + s, top + s);
        int inkLeft = left + Math.round(ReadingGlyphLayout.BATTERY_BODY_LEFT * s);
        int inkRight = left + Math.round(ReadingGlyphLayout.BATTERY_BODY_RIGHT * s);
        int fillRight = ReadingGlyphLayout.fillRightCol(step, inkLeft, inkRight);
        body.setBounds(mIconBounds);
        body.setTint(ColorUtils.setAlphaComponent(mKit.ink, READING_TRACK_ALPHA));
        body.draw(canvas);
        if (step > 0 && fillRight > inkLeft) {
            int saved = canvas.save();
            canvas.clipRect(left, top, fillRight, top + s);
            body.setTint(fill);
            body.draw(canvas);
            canvas.restoreToCount(saved);
        }
        outline.setBounds(mIconBounds);
        outline.setTint(ColorUtils.setAlphaComponent(mKit.ink, READING_OUTLINE_ALPHA));
        outline.draw(canvas);
        if (ReadingGlyphTone.isUnknown(step)) {
            drawDash(canvas, left, top, s, ReadingGlyphLayout.BATTERY_BODY_TOP, ReadingGlyphLayout.BATTERY_BODY_BOTTOM);
        }
        if (charging && mBatteryBolt != null) {
            // On the fill the bolt wears the pill's backing, the ink's opposite; over the track the ink.
            int boltCol = left + Math.round(ReadingGlyphLayout.BATTERY_BOLT_CENTRE * s);
            mBatteryBolt.setBounds(mIconBounds);
            mBatteryBolt.setTint(step > 0 && fillRight >= boltCol ? boltOn(fill) : mKit.ink);
            mBatteryBolt.draw(canvas);
        }
    }

    /**
     * The bolt's colour over {@code fill}: whichever of the ink and the pill's backing (the ink's
     * opposite) stands out more against it, so a pale yellow fill takes the dark one.
     */
    private int boltOn(int fill) {
        return ReadingPill.boltOn(mKit.ink, fill);
    }

    /**
     * Works the three fills' colours out again when a scheme colour, the polarity, a glyph's step or
     * the charging mark moved; otherwise the last ones stand. The polarity is the ink's: pale ink is
     * a dark bar. Each glyph wears its own scheme role (primary, tertiary, secondary); only a warning
     * or critical level turns it amber or red ({@link ReadingGlyphTone}).
     */
    private void resolveFills(@NonNull ReadingGlyphs glyphs) {
        boolean dark = ReadingPill.paleShare(mKit.ink) >= 0.5f;
        if (dark == mFillDark && mKit.accent == mFillAccent && mKit.tertiary == mFillTertiary
            && mKit.secondary == mFillSecondary && glyphs.cpuStep() == mFillCpuStep
            && glyphs.ramStep() == mFillRamStep && glyphs.batteryStep() == mFillBatteryStep
            && glyphs.charging() == mFillCharging) return;
        mFillDark = dark;
        mFillAccent = mKit.accent;
        mFillTertiary = mKit.tertiary;
        mFillSecondary = mKit.secondary;
        mFillCharging = glyphs.charging();
        mFillCpuStep = glyphs.cpuStep();
        mFillRamStep = glyphs.ramStep();
        mFillBatteryStep = glyphs.batteryStep();
        mCpuFill = ReadingGlyphColor.fill(
            ReadingGlyphTone.loadRole(percentOfStep(mFillCpuStep)), mKit.accent, dark);
        mRamFill = ReadingGlyphColor.fill(
            ReadingGlyphTone.loadRole(percentOfStep(mFillRamStep)), mKit.tertiary, dark);
        mBatteryFill = ReadingGlyphColor.fill(
            ReadingGlyphTone.batteryRole(percentOfStep(mFillBatteryStep), mFillCharging), mKit.secondary, dark);
    }

    /** The percent a step stands for, or {@link ReadingGlyphs#UNKNOWN} (the roles read it as normal). */
    private static int percentOfStep(int step) {
        return ReadingGlyphTone.isUnknown(step) ? ReadingGlyphs.UNKNOWN : step * 100 / ReadingGlyphs.STEPS;
    }

    /** A glyph's value: {@link #drawReadingText} in tabular figures, so the digits do not jostle. */
    private void drawValue(@NonNull Canvas canvas, @NonNull String text, float centreX, float top) {
        String was = mText.getFontFeatureSettings();
        mText.setFontFeatureSettings(ReadingDetail.TABULAR);
        mText.setColor(mKit.ink);
        drawReadingText(canvas, text, centreX, top, 1f);
        mText.setFontFeatureSettings(was);
    }

    /**
     * {@code text} centred on {@code centreX} with its line's top at {@code top}, at {@code fit}
     * of the reading's size (below 1 only down a rail too narrow for it).
     */
    private void drawReadingText(@NonNull Canvas canvas, @NonNull String text, float centreX, float top,
                                 float fit) {
        Paint.Align was = mText.getTextAlign();
        float size = mText.getTextSize();
        Typeface face = mText.getTypeface();
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(mKit.readingFace);
        mText.setTextSize(mKit.sp(BarType.READING_SP) * fit);
        mText.getFontMetrics(mMetrics);
        canvas.drawText(text, centreX, top - mMetrics.ascent, mText);
        mText.setTextSize(size);
        mText.setTypeface(face);
        mText.setTextAlign(was);
    }

    // ---- one item in its own cell (spec "Status", 2026-12-08) ------------------------------------

    /** Between an item's glyph and its number, dp. */
    private static final float ITEM_GAP_DP = 2f;
    /** How much larger the battery stands when it is the whole item (Minimal: it only fills). */
    private static final float ITEM_BATTERY_SCALE = 1.25f;
    /** The least room at each end of a cell that an item's meter or title keeps, dp. */
    private static final float ITEM_PAD_DP = 3f;

    @Nullable private Drawable mItemBell;
    @Nullable private Drawable mItemTextSize;
    @Nullable private Drawable mItemGpu;
    @NonNull private String mGpuCaption = "GPU";

    /** The glyphs of the items that are not readings, and the graphics meter's caption. */
    void setItemArt(@Nullable Drawable bell, @Nullable Drawable textSize, @Nullable Drawable gpu,
                    @NonNull String gpuCaption) {
        mItemGpu = gpu;
        mItemBell = bell;
        mItemTextSize = textSize;
        mGpuCaption = gpuCaption;
    }

    /**
     * One status item in {@code cell}. Classic: its glyph with its number under it, beside it
     * where the cell is too low, or the glyph alone where it is too narrow as well. Minimal: the
     * processor, memory and graphics are a caption over a meter and the battery only fills.
     * {@code clock} is the time as written, {@code waiting} the notifications that wait.
     */
    void drawItem(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                  @NonNull RectF cell, @Nullable ReadingGlyphs glyphs, @NonNull String clock, int waiting) {
        if (cell.isEmpty()) return;
        if (glyphs != null) resolveFills(glyphs);
        float cx = cell.centerX();
        float cy = cell.centerY();
        float glyph = dp(ReadingGlyphLayout.GLYPH_DP);
        float gap = dp(ITEM_GAP_DP);
        float textHeight = textHeight();
        int saved = canvas.save();
        canvas.clipRect(cell);
        switch (block) {
            case CPU:
            case MEMORY:
            case GPU:
                if (mCalm) {
                    drawItemMeter(canvas, block, cell, glyphs);
                    break;
                }
                // Falls to the glyph and its number.
            case BATTERY:
            case WEATHER:
            case NOTIFICATIONS: {
                String text = itemText(block, glyphs, waiting);
                boolean wantsText = !text.isEmpty() && !(mCalm && block == com.termux.app.controlbar.dock.DockBlock.BATTERY);
                float size = mCalm && block == com.termux.app.controlbar.dock.DockBlock.BATTERY ? glyph * ITEM_BATTERY_SCALE : glyph;
                float textWidth = wantsText ? readingTextWidth(text) : 0f;
                if (wantsText && cell.height() >= glyph + gap + textHeight) {
                    float top = cy - (glyph + gap + textHeight) / 2f;
                    drawItemGlyph(canvas, block, cx, top + glyph / 2f, size, glyphs);
                    drawValue(canvas, text, cx, top + glyph + gap);
                } else if (wantsText && cell.width() >= glyph + gap + textWidth) {
                    float left = cx - (glyph + gap + textWidth) / 2f;
                    drawItemGlyph(canvas, block, left + glyph / 2f, cy, size, glyphs);
                    drawValue(canvas, text, left + glyph + gap + textWidth / 2f, cy - textHeight / 2f);
                } else {
                    drawItemGlyph(canvas, block, cx, cy, size, glyphs);
                }
                break;
            }
            case TEXT_SIZE:
                drawItemGlyph(canvas, block, cx, cy, glyph, glyphs);
                break;
            case CLOCK:
                drawValue(canvas, clock, cx, cy - textHeight / 2f);
                break;
            case MEDIA: {
                float pad = dp(ITEM_PAD_DP);
                String title = glyphs == null ? "" : glyphs.mediaTitle();
                float room = cell.width() - 2f * pad - glyph - gap;
                String shown = title.isEmpty() || room <= 0f ? "" : fitted(title, room);
                float width = glyph + (shown.isEmpty() ? 0f : gap + readingTextWidth(shown));
                float left = shown.isEmpty() ? cx - glyph / 2f : cell.left + pad;
                mScratch.set(left, cy - glyph / 2f, left + glyph, cy + glyph / 2f);
                // Nothing playing: the note stands dim, so the item keeps its place.
                int ink = title.isEmpty() ? ColorUtils.setAlphaComponent(mKit.ink, READING_TRACK_ALPHA) : mKit.ink;
                mTools.drawIcon(canvas, mReadingIcons.get(ReadingKind.MEDIA), mScratch, glyph, ink);
                if (!shown.isEmpty()) {
                    drawValue(canvas, shown, left + glyph + gap + (width - glyph - gap) / 2f, cy - textHeight / 2f);
                }
                break;
            }
            default:
                break;
        }
        canvas.restoreToCount(saved);
    }

    /** {@code text} cut to fit {@code room} px in the reading's type, with an ellipsis when cut. */
    @NonNull
    private String fitted(@NonNull String text, float room) {
        if (readingTextWidth(text) <= room) return text;
        Typeface was = mText.getTypeface();
        float size = mText.getTextSize();
        mText.setTypeface(mKit.readingFace);
        mText.setTextSize(mKit.sp(BarType.READING_SP));
        String ellipsis = "\u2026";
        int kept = mText.breakText(text, true, Math.max(0f, room - mText.measureText(ellipsis)), null);
        mText.setTypeface(was);
        mText.setTextSize(size);
        return kept <= 0 ? "" : text.substring(0, kept).trim() + ellipsis;
    }

    /** The number an item shows beside its glyph; empty for none. */
    @NonNull
    private static String itemText(@NonNull com.termux.app.controlbar.dock.DockBlock block,
                                   @Nullable ReadingGlyphs glyphs, int waiting) {
        switch (block) {
            case CPU: return glyphs == null ? "" : glyphs.cpuText();
            case MEMORY: return glyphs == null ? "" : glyphs.ramText();
            case GPU: return glyphs == null ? "" : glyphs.gpuText();
            case BATTERY: return glyphs == null ? "" : glyphs.batteryText();
            case WEATHER: return glyphs == null ? "" : glyphs.weather();
            case NOTIFICATIONS:
                return com.termux.app.statusbar.StatusNotificationsMark.shown(true, waiting)
                    ? com.termux.app.statusbar.StatusNotificationsMark.label(waiting) : "";
            default: return "";
        }
    }

    private void drawItemGlyph(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                               float cx, float cy, float size, @Nullable ReadingGlyphs glyphs) {
        switch (block) {
            case CPU:
                drawBodyGlyph(canvas, mCpuOutline, mCpuBody, cx, cy, size, ReadingGlyphLayout.CPU_BODY_TOP,
                    ReadingGlyphLayout.CPU_BODY_BOTTOM, glyphs == null ? ReadingGlyphs.UNKNOWN : glyphs.cpuStep(), mCpuFill);
                break;
            case GPU:
                // The same gauge its tile on the table wears, so it is told from the processor beside it.
                mScratch.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f);
                mTools.drawIcon(canvas, mItemGpu, mScratch, size, mKit.ink);
                break;
            case MEMORY:
                drawBodyGlyph(canvas, mRamOutline, mRamBody, cx, cy, size, ReadingGlyphLayout.RAM_BODY_TOP,
                    ReadingGlyphLayout.RAM_BODY_BOTTOM, glyphs == null ? ReadingGlyphs.UNKNOWN : glyphs.ramStep(), mRamFill);
                break;
            case BATTERY:
                drawBatteryGlyph(canvas, cx, cy, size, glyphs == null ? ReadingGlyphs.UNKNOWN : glyphs.batteryStep(),
                    mCalm ? ColorUtils.setAlphaComponent(mKit.ink, READING_OUTLINE_ALPHA) : mBatteryFill,
                    glyphs != null && glyphs.charging());
                break;
            case WEATHER:
                // The sky's own picture, as the status line draws it; the plain cloud until one is known.
                mScratch.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f);
                if (glyphs != null) drawSky(canvas, glyphs, mScratch, size, skyCalm());
                else mTools.drawIcon(canvas, mReadingIcons.get(ReadingKind.WEATHER), mScratch, size, mKit.ink);
                break;
            case NOTIFICATIONS:
                mScratch.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f);
                mTools.drawIcon(canvas, mItemBell, mScratch, size, mKit.ink);
                break;
            case TEXT_SIZE:
                mScratch.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f);
                mTools.drawIcon(canvas, mItemTextSize, mScratch, size, mKit.ink);
                break;
            default:
                break;
        }
    }

    /** Minimal's meter for {@code block}: its caption over a thin track, as wide as the cell allows. */
    private void drawItemMeter(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                               @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        float meter = Math.min(dp(CalmStatusLayout.METER_DP), cell.width() - 2f * dp(ITEM_PAD_DP));
        if (meter <= 0f) return;
        float thick = dp(CalmStatusLayout.METER_THICK_DP);
        Typeface face = mText.getTypeface();
        float size = mText.getTextSize();
        Paint.Align align = mText.getTextAlign();
        mText.setTypeface(mKit.labelFace);
        mText.setTextSize(mKit.sp(CalmStatusLayout.CAPTION_SP));
        mText.setTextAlign(Paint.Align.CENTER);
        mText.getFontMetrics(mMetrics);
        float captionHeight = mMetrics.descent - mMetrics.ascent;
        float captionTop = cell.centerY() - (captionHeight + dp(CalmStatusLayout.CAPTION_GAP_DP) + thick) / 2f;
        float barTop = captionTop + captionHeight + dp(CalmStatusLayout.CAPTION_GAP_DP);
        String caption = block == com.termux.app.controlbar.dock.DockBlock.CPU ? mCpuCaption
            : block == com.termux.app.controlbar.dock.DockBlock.MEMORY ? mRamCaption : mGpuCaption;
        int percent = glyphs == null ? ReadingGlyphs.UNKNOWN
            : block == com.termux.app.controlbar.dock.DockBlock.CPU ? glyphs.cpu()
            : block == com.termux.app.controlbar.dock.DockBlock.MEMORY ? glyphs.ram() : glyphs.gpu();
        drawMeter(canvas, caption, cell.centerX() - meter / 2f, meter, captionTop, barTop, thick, percent);
        mText.setTypeface(face);
        mText.setTextSize(size);
        mText.setTextAlign(align);
    }
}
