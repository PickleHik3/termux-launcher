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
        float battery = glyphs.batteryOn()
            ? CalmStatusLayout.glyphCellPx(density, readingTextWidth(WIDEST_BATTERY), true) : 0f;
        float tail = glyphs.media() ? CalmStatusLayout.glyphCellPx(density, 0f, true)
            : CalmStatusLayout.glyphCellPx(density, weatherTextPx, weatherTextPx > 0f);
        mCalmBatteryPx = battery;
        mCalmTailPx = tail;
        CalmStatusLayout.layout(mCalmLine, density, glyphs.cpuOn(), glyphs.ramOn(),
            battery, tail);
    }

    /** {@code text}'s width in the reading's type, px. */
    private float readingTextWidth(@NonNull String text) {
        return readingTextWidth(text, text.length());
    }

    /** The width of {@code text}'s first {@code end} characters at the reading size. */
    private float readingTextWidth(@NonNull String text, int end) {
        Typeface was = mText.getTypeface();
        float size = mText.getTextSize();
        mText.setTypeface(mKit.readingFace);
        mText.setTextSize(mKit.sp(BarType.READING_SP));
        float width = mText.measureText(text, 0, end);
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
        boolean cpuOn = glyphs.cpuOn();
        boolean ramOn = glyphs.ramOn();
        boolean batteryOn = glyphs.batteryOn();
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
        if (glyphs.cpuOn()) {
            float left = x + line[CalmStatusLayout.CPU_LEFT];
            mHitCpuX = left;
            mHitCpuRight = left + meter;
            drawMeter(canvas, CalmStatusLayout.caption(mCalmValues, mCpuCaption, glyphs.cpuText()), left, meter, captionTop, barTop, thick, glyphs.cpu());
        }
        if (glyphs.ramOn()) {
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
        if (glyphs.batteryOn()) {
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
            ReadingGlyphTone.memoryRole(percentOfStep(mFillRamStep)), mKit.tertiary, dark);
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
        drawReadingText(canvas, text, text.length(), centreX, top, fit);
    }

    /** {@code text}'s first {@code end} characters, centred on {@code centreX}. */
    private void drawReadingText(@NonNull Canvas canvas, @NonNull String text, int end, float centreX, float top,
                                 float fit) {
        Paint.Align was = mText.getTextAlign();
        float size = mText.getTextSize();
        Typeface face = mText.getTypeface();
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTypeface(mKit.readingFace);
        mText.setTextSize(mKit.sp(BarType.READING_SP) * fit);
        mText.getFontMetrics(mMetrics);
        canvas.drawText(text, 0, end, centreX, top - mMetrics.ascent, mText);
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
     * One status item in {@code cell}, {@code cells} wide and {@code lines} tall in the Dock's grid,
     * in the form that size holds ({@link DockItemForm}). Classic draws a reading at one line and one
     * cell as the glyph with its number beside it; Minimal draws the processor, memory and graphics
     * as a caption over a meter and the battery as a fill at every size. {@code clock} is the
     * time as written, {@code waiting} the notifications that wait. {@code line} is the size the
     * item's line shares ({@link #fitLines}); null fits the item on its own.
     */
    void drawItem(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                  @NonNull RectF cell, int cells, int lines, @Nullable ReadingGlyphs glyphs,
                  @NonNull String clock, int waiting, @Nullable GlyphLineFit.Line line) {
        if (cell.isEmpty()) return;
        if (glyphs != null) resolveFills(glyphs);
        int saved = canvas.save();
        canvas.clipRect(cell);
        DockItemForm.Form form = DockItemForm.of(block, cells, lines, mCalm);
        switch (form) {
            case PLAIN:
                drawPlainItem(canvas, block, cell, glyphs, clock, waiting, line);
                break;
            case GLYPH_LINE:
                drawGlyphLine(canvas, block, cell, glyphs, waiting, line);
                break;
            case STACK:
                drawStack(canvas, block, cell, glyphs, waiting, 1f);
                break;
            case BIG_STACK:
                drawStack(canvas, block, cell, glyphs, waiting, bigScale(cell));
                break;
            case WEATHER_LINE:
                drawWeatherLine(canvas, cell, glyphs);
                break;
            case WEATHER_DETAIL:
                drawWeatherDetail(canvas, cell, glyphs, cell.top, cell.bottom);
                break;
            case WEATHER_HOURS:
                drawWeatherHours(canvas, cell, glyphs);
                break;
            case METER_LINE:
                drawMeterLine(canvas, block, cell, glyphs);
                break;
            case BARS_LINE:
                drawBarsLine(canvas, block, cell, glyphs);
                break;
            case RING:
                drawRing(canvas, block, cell, glyphs);
                break;
            case READING_DETAIL:
                drawReadingDetail(canvas, block, cell, glyphs);
                break;
            case CLOCK_DATE_LINE:
                drawClockDateLine(canvas, cell, clock);
                break;
            case CLOCK_FACE:
            case CLOCK_FACE_DATE:
            case CLOCK_FULL:
                drawClockFace(canvas, cell, form);
                break;
            case MEDIA_LINE:
            case MEDIA_LINE_BUTTONS:
            case MEDIA_COVER:
            case MEDIA_COVER_TITLE:
            case MEDIA_CARD:
            case MEDIA_FULL:
                drawMedia(canvas, cell, form, glyphs, clock, waiting);
                break;
            case NOTE_APPS:
            case NOTE_TWO:
            case NOTE_THREE:
                drawNotes(canvas, cell, form, glyphs, waiting);
                break;
            default:
                break;
        }
        canvas.restoreToCount(saved);
    }

    // ---- Notifications ---------------------------------------------------------------------------

    @NonNull private DockNotes mNotes = DockNotes.EMPTY;
    @NonNull private final DockNotesLayout mNotesLayout = new DockNotesLayout();
    /** The "+n" as last written, kept so a draw builds no string. */
    private int mNotesMoreCount = -1;
    @NonNull private String mNotesMoreLabel = "";

    /** What the Notifications item lists beyond the bell. Set when it was read again. */
    void setDockNotes(@NonNull DockNotes notes) {
        mNotes = notes;
    }

    /** The size the Notifications item draws an app's icon at, px: what {@link DockNotesFeed} rasterises them to. */
    int notesIconPx() {
        return Math.round(dp(Math.max(DockNotesLayout.MOST_ICON_DP, DockNotesLayout.MOST_LINE_ICON_DP)));
    }

    /**
     * What a tap at {@code (x, y)} on a Notifications item {@code cells} wide and {@code lines} tall
     * reaches: the key of the notification on that line, or null for the item as a whole.
     */
    @Nullable
    String notesKeyAt(@NonNull RectF cell, int cells, int lines, float x, float y) {
        DockItemForm.Form form = DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS, cells, lines, mCalm);
        DockNotes notes = mNotes;
        mNotesLayout.place(form, cell, mKit.density, notes.apps.size(), notes.items.size());
        int line = mNotesLayout.lineAt(x, y);
        return line < 0 || line >= notes.items.size() ? null : notes.items.get(line).key;
    }

    /**
     * The waiting apps' icons, newest first, with "+n" for those past the room; or the newest
     * notifications, one per line: the app's icon, the sender in the ink and the text in the second
     * ink. With nothing waiting the bell stands dim in the item's place.
     */
    private void drawNotes(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull DockItemForm.Form form,
                           @Nullable ReadingGlyphs glyphs, int waiting) {
        DockNotes notes = mNotes;
        if (notes.items.isEmpty()) {
            drawGlyphLine(canvas, com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS, cell, glyphs, waiting, null);
            return;
        }
        DockNotesLayout layout = mNotesLayout;
        layout.place(form, cell, mKit.density, notes.apps.size(), notes.items.size());
        for (int i = 0; i < layout.icons.size(); i++) drawAppIcon(canvas, notes, notes.apps.get(i), layout.icons.get(i));
        if (!layout.more.isEmpty()) {
            float size = mKit.sp(BarType.READING_SP) * 0.9f;
            if (layout.moreCount != mNotesMoreCount) {
                mNotesMoreCount = layout.moreCount;
                mNotesMoreLabel = "+" + layout.moreCount;
            }
            drawWords(canvas, mNotesMoreLabel, layout.more.centerX(),
                layout.more.centerY() - wordsHeight(size, mKit.readingFace) / 2f, size, mKit.readingFace, quietInk(),
                Paint.Align.CENTER);
        }
        float size = mKit.sp(BarType.READING_SP) * 0.85f;
        float lineHeight = wordsHeight(size, mKit.labelFace);
        for (int i = 0; i < layout.lines.size(); i++) {
            com.termux.app.launcher.widget.builtin.NotificationsWidgetData.Item item = notes.items.get(i);
            drawAppIcon(canvas, notes, item.packageName, layout.lineIcons.get(i));
            RectF words = layout.lineWords.get(i);
            float top = words.centerY() - lineHeight / 2f;
            String who = item.who.isEmpty() ? item.app : item.who;
            String sender = fittedWords(who, words.width(), size, mKit.readingFace);
            drawWords(canvas, sender, words.left, top, size, mKit.readingFace, mKit.ink, Paint.Align.LEFT);
            float used = sender.isEmpty() ? 0f : wordsWidth(sender, size, mKit.readingFace) + dp(DockNotesLayout.GAP_DP);
            String text = fittedWords(item.text, words.width() - used, size, mKit.labelFace);
            drawWords(canvas, text, words.left + used, top, size, mKit.labelFace, quietInk(), Paint.Align.LEFT);
        }
    }

    /** {@code packageName}'s icon in {@code box}, or the bell when it could not be drawn. */
    private void drawAppIcon(@NonNull Canvas canvas, @NonNull DockNotes notes, @NonNull String packageName,
                             @NonNull RectF box) {
        Drawable icon = notes.icon(packageName);
        if (icon == null) {
            mTools.drawIcon(canvas, mItemBell, box, box.width() * 0.8f, mKit.ink);
            return;
        }
        icon.setBounds(Math.round(box.left), Math.round(box.top), Math.round(box.right), Math.round(box.bottom));
        icon.draw(canvas);
    }

    // ---- Now playing ----------------------------------------------------------------------------

    @Nullable private Drawable mMediaPlay;
    @Nullable private Drawable mMediaPause;
    @Nullable private Drawable mMediaPrevious;
    @Nullable private Drawable mMediaNext;
    @NonNull private final DockMediaLayout mMediaLayout = new DockMediaLayout();
    /**
     * The cover as drawn: a copy at the tile's size, made once per cover and size, with its source
     * held only weakly. The session's own picture stays with the feed.
     */
    @Nullable private android.graphics.BitmapShader mCoverShader;
    @Nullable private android.graphics.Bitmap mCoverCopy;
    /** No cover: one empty reference, so letting go allocates nothing. */
    private static final java.lang.ref.WeakReference<android.graphics.Bitmap> NO_COVER =
        new java.lang.ref.WeakReference<>(null);
    @NonNull private java.lang.ref.WeakReference<android.graphics.Bitmap> mCoverSource = NO_COVER;
    /** The largest cover copy kept, px a side: a 6×3 cover on a dense phone. */
    private static final int MOST_COVER_PX = 512;
    /** A cover that could not be copied (a hardware picture), not tried again. */
    @NonNull private java.lang.ref.WeakReference<android.graphics.Bitmap> mCoverFailed = NO_COVER;
    /** Whether a cover was drawn since {@link #beginItems}. */
    private boolean mCoverDrawn;

    /** The items are about to be drawn: a cover not drawn by {@link #endItems} is let go. */
    void beginItems() {
        mCoverDrawn = false;
    }

    /** The items were drawn: no item wears a cover now, so its copy goes. */
    void endItems() {
        if (!mCoverDrawn && mCoverCopy != null) releaseCover();
    }
    @NonNull private final android.graphics.Matrix mCoverMatrix = new android.graphics.Matrix();
    @NonNull private final Paint mCoverPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    /** Now playing's buttons. Set once. */
    void setMediaArt(@Nullable Drawable play, @Nullable Drawable pause, @Nullable Drawable previous,
                     @Nullable Drawable next) {
        mMediaPlay = play;
        mMediaPause = pause;
        mMediaPrevious = previous;
        mMediaNext = next;
    }

    /** The title's type size, px. */
    private float mediaTitleSp() {
        return mKit.sp(BarType.READING_SP);
    }

    /** The artist's type size, px. */
    private float mediaCaptionSp() {
        return mKit.sp(BarType.READING_SP) * 0.8f;
    }

    /**
     * Where a Now playing item {@code cells} wide and {@code lines} tall in {@code cell} puts its
     * parts, as it draws them: what a tap at {@code (x, y)} does.
     */
    @NonNull
    DockMediaLayout.Target mediaTargetAt(@NonNull RectF cell, int cells, int lines, float x, float y) {
        DockItemForm.Form form = DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.MEDIA, cells, lines, mCalm);
        mMediaLayout.place(form, cell, mKit.density, wordsHeight(mediaTitleSp(), mKit.readingFace),
            wordsHeight(mediaCaptionSp(), mKit.labelFace));
        return mMediaLayout.targetAt(x, y);
    }

    /** Whether a Now playing item at this size draws the progress line, which moves while it plays. */
    static boolean mediaShowsProgress(int cells, int lines) {
        return DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.MEDIA, cells, lines, false)
            == DockItemForm.Form.MEDIA_FULL;
    }

    /**
     * Now playing in a form of its own: the cover, the title and artist, the progress line and the
     * buttons where {@link DockMediaLayout} puts them. With nothing playing the item keeps its
     * place: the note stands dim in it.
     */
    private void drawMedia(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull DockItemForm.Form form,
                           @Nullable ReadingGlyphs glyphs, @NonNull String clock, int waiting) {
        com.termux.app.statusbar.TopPaneMediaState state = glyphs == null ? null : glyphs.mediaState();
        if (state == null) {
            releaseCover();
            drawPlainItem(canvas, com.termux.app.controlbar.dock.DockBlock.MEDIA, cell, glyphs, clock, waiting, null);
            return;
        }
        float titleSize = mediaTitleSp();
        float captionSize = mediaCaptionSp();
        DockMediaLayout layout = mMediaLayout;
        layout.place(form, cell, mKit.density, wordsHeight(titleSize, mKit.readingFace),
            wordsHeight(captionSize, mKit.labelFace));
        if (!layout.cover.isEmpty()) drawCover(canvas, layout.cover, state, form == DockItemForm.Form.MEDIA_COVER);
        if (!layout.title.isEmpty()) {
            float top = layout.title.centerY() - wordsHeight(titleSize, mKit.readingFace) / 2f;
            String named = state.title == null || state.title.isEmpty() ? state.artist : state.title;
            String title = fittedWords(named == null ? "" : named, layout.title.width(), titleSize,
                mKit.readingFace);
            drawWords(canvas, title, layout.title.left, top, titleSize, mKit.readingFace, mKit.ink, Paint.Align.LEFT);
        }
        if (!layout.artist.isEmpty()) {
            String artist = fittedWords(state.artist == null ? "" : state.artist, layout.artist.width(), captionSize,
                mKit.labelFace);
            drawWords(canvas, artist, layout.artist.left, layout.artist.top, captionSize, mKit.labelFace, quietInk(),
                Paint.Align.LEFT);
        }
        if (!layout.progress.isEmpty()) drawMediaProgress(canvas, layout.progress, state);
        float glyph = dp(ReadingGlyphLayout.GLYPH_DP);
        if (!layout.previous.isEmpty()) {
            mTools.drawIcon(canvas, mMediaPrevious, layout.previous, Math.min(glyph, layout.previous.height() * 0.6f), mKit.ink);
        }
        if (!layout.play.isEmpty()) {
            float radius = Math.min(layout.play.width(), layout.play.height()) * 0.42f;
            mKit.fill.setColor(ColorUtils.setAlphaComponent(mKit.ink, PLAY_DISC_ALPHA));
            canvas.drawCircle(layout.play.centerX(), layout.play.centerY(), radius, mKit.fill);
            mTools.drawIcon(canvas, state.playing ? mMediaPause : mMediaPlay, layout.play,
                Math.min(glyph, layout.play.height() * 0.6f), mKit.ink);
        }
        if (!layout.next.isEmpty()) {
            mTools.drawIcon(canvas, mMediaNext, layout.next, Math.min(glyph, layout.next.height() * 0.6f), mKit.ink);
        }
    }

    /** The play button's disc, over the bar's ground. */
    private static final int PLAY_DISC_ALPHA = 38;
    /** How far a paused cover dims. */
    private static final int PAUSED_COVER_ALPHA = 150;

    /**
     * The cover in {@code box}, cropped to a square, or the note on a quiet tile when the session
     * gives none. {@code marked} (the cover alone) shows a paused track by dimming it under the play glyph.
     */
    private void drawCover(@NonNull Canvas canvas, @NonNull RectF box,
                           @NonNull com.termux.app.statusbar.TopPaneMediaState state, boolean marked) {
        float corner = Math.min(dp(8f), box.width() / 4f);
        boolean dim = marked && !state.playing;
        android.graphics.Bitmap copy = coverCopy(state, Math.round(Math.min(box.width(), MOST_COVER_PX)));
        if (copy != null) {
            float scale = box.width() / copy.getWidth();
            mCoverMatrix.setScale(scale, scale);
            mCoverMatrix.postTranslate(box.left, box.top);
            mCoverShader.setLocalMatrix(mCoverMatrix);
            mCoverPaint.setShader(mCoverShader);
            mCoverPaint.setAlpha(dim ? PAUSED_COVER_ALPHA : 255);
            canvas.drawRoundRect(box, corner, corner, mCoverPaint);
        } else {
            mKit.fill.setColor(ColorUtils.setAlphaComponent(mKit.ink, PLAY_DISC_ALPHA));
            canvas.drawRoundRect(box, corner, corner, mKit.fill);
            mTools.drawIcon(canvas, mReadingIcons.get(ReadingKind.MEDIA), box, Math.min(box.width() * 0.5f,
                dp(ReadingGlyphLayout.GLYPH_DP) * 2f), dim ? quietInk() : mKit.ink);
        }
        if (dim) mTools.drawIcon(canvas, mMediaPlay, box, Math.min(box.width() * 0.4f, dp(24f)), mKit.ink);
    }

    /**
     * The cover of what plays as a square copy {@code px} a side, made from the feed's picture when
     * the cover or the size changed; null when the session gives none (what was kept then goes).
     */
    @Nullable
    private android.graphics.Bitmap coverCopy(@NonNull com.termux.app.statusbar.TopPaneMediaState state, int px) {
        com.termux.app.statusbar.TopPaneMediaState live = com.termux.app.statusbar.TopPaneFeed.getMedia();
        android.graphics.Bitmap art = live == null || !java.util.Objects.equals(live.title, state.title)
            || live.sessionKey != state.sessionKey ? null : live.art;
        if (art == null || art.isRecycled() || art.getWidth() <= 0 || art.getHeight() <= 0 || px <= 0
                || art == mCoverFailed.get()) {
            releaseCover();
            return null;
        }
        mCoverDrawn = true;
        android.graphics.Bitmap copy = mCoverCopy;
        if (copy != null && mCoverSource.get() == art && copy.getWidth() == px && mCoverShader != null) return copy;
        try {
            copy = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas out = new android.graphics.Canvas(copy);
            int side = Math.min(art.getWidth(), art.getHeight());
            int left = (art.getWidth() - side) / 2;
            int top = (art.getHeight() - side) / 2;
            out.drawBitmap(art, new Rect(left, top, left + side, top + side), new Rect(0, 0, px, px),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        } catch (RuntimeException e) {
            // A hardware picture cannot be copied this way: the quiet tile stands in, and this
            // picture is not tried again.
            mCoverFailed = new java.lang.ref.WeakReference<>(art);
            releaseCover();
            return null;
        }
        releaseCover();
        mCoverCopy = copy;
        mCoverSource = new java.lang.ref.WeakReference<>(art);
        mCoverShader = new android.graphics.BitmapShader(copy, android.graphics.Shader.TileMode.CLAMP,
            android.graphics.Shader.TileMode.CLAMP);
        return copy;
    }

    /** Lets the cover's copy go: nothing plays, the cover changed, or the bar left the window. */
    void releaseCover() {
        if (mCoverCopy == null && mCoverShader == null) return;
        mCoverPaint.setShader(null);
        mCoverShader = null;
        mCoverCopy = null;
        mCoverSource = NO_COVER;
    }

    /** Whether the cover's copy is held: for tests. */
    boolean holdsCover() {
        return mCoverCopy != null;
    }

    /** The progress line's length in a Now playing item in {@code cell}, px; 0 when the item shows none. */
    float mediaProgressPx(@NonNull RectF cell, int cells, int lines) {
        DockItemForm.Form form = DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.MEDIA, cells, lines, mCalm);
        mMediaLayout.place(form, cell, mKit.density, wordsHeight(mediaTitleSp(), mKit.readingFace),
            wordsHeight(mediaCaptionSp(), mKit.labelFace));
        return mMediaLayout.progress.width();
    }

    /** The progress line: the track in the second ink, what has played in the ink. */
    private void drawMediaProgress(@NonNull Canvas canvas, @NonNull RectF line,
                                   @NonNull com.termux.app.statusbar.TopPaneMediaState state) {
        float radius = line.height() / 2f;
        mKit.fill.setColor(quietInk());
        canvas.drawRoundRect(line, radius, radius, mKit.fill);
        float played = DockMediaProgress.fraction(state, android.os.SystemClock.elapsedRealtime());
        if (played <= 0f) return;
        mScratch.set(line.left, line.top, line.left + line.width() * played, line.bottom);
        mKit.fill.setColor(mKit.ink);
        canvas.drawRoundRect(mScratch, radius, radius, mKit.fill);
    }

    /** The clock's face, date and alarm; null in a bar that has none, which then draws the time alone. */
    @Nullable private DockClockArt mClockArt;

    void setClockArt(@Nullable DockClockArt art) {
        mClockArt = art;
    }

    /** One line, four cells: the time, then the date in the caption's size, centred as a pair. */
    private void drawClockDateLine(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull String clock) {
        DockClockArt art = mClockArt;
        if (art == null) {
            drawValue(canvas, clock, cell.centerX(), cell.centerY() - textHeight() / 2f);
            return;
        }
        art.setTime(System.currentTimeMillis(), false);
        float value = mKit.sp(BarType.READING_SP);
        float caption = value * 0.8f;
        float gap = dp(ReadingGlyphLayout.GAP_DP) * 2f;
        String was = mText.getFontFeatureSettings();
        // Measured as drawn, in tabular figures, so the pair stays centred.
        mText.setFontFeatureSettings(ReadingDetail.TABULAR);
        float timeWidth = wordsWidth(clock, value, mKit.readingFace);
        mText.setFontFeatureSettings(was);
        float room = cell.width() - 2f * dp(ITEM_PAD_DP) - timeWidth - gap;
        String date = room <= 0f ? "" : mClockDate.fit(art.date(), room, caption);
        float dateWidth = date.isEmpty() ? 0f : gap + wordsWidth(date, caption, mKit.labelFace);
        float left = cell.centerX() - (timeWidth + dateWidth) / 2f;
        mText.setFontFeatureSettings(ReadingDetail.TABULAR);
        drawWords(canvas, clock, left, cell.centerY() - wordsHeight(value, mKit.readingFace) / 2f, value,
            mKit.readingFace, mKit.ink, Paint.Align.LEFT);
        mText.setFontFeatureSettings(was);
        drawWords(canvas, date, left + timeWidth + gap, cell.centerY() - wordsHeight(caption, mKit.labelFace) / 2f,
            caption, mKit.labelFace, quietInk(), Paint.Align.LEFT);
    }

    /**
     * Two lines and taller: the face picked, filling the box; from four cells the date under it,
     * and at five cells and three lines the date with the next alarm.
     */
    private void drawClockFace(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull DockItemForm.Form form) {
        DockClockArt art = mClockArt;
        if (art == null) return;
        boolean full = form == DockItemForm.Form.CLOCK_FULL;
        art.setTime(System.currentTimeMillis(), full);
        float pad = dp(ITEM_PAD_DP) * 2f;
        float caption = mKit.sp(BarType.READING_SP) * 0.8f;
        String words = form == DockItemForm.Form.CLOCK_FACE ? "" : full ? art.dateAndAlarm() : art.date();
        float wordsLine = words.isEmpty() ? 0f : wordsHeight(caption, mKit.labelFace);
        float gap = words.isEmpty() ? 0f : dp(ReadingGlyphLayout.GAP_DP);
        mClockBox.set(cell.left + pad, cell.top + pad, cell.right - pad, cell.bottom - pad - wordsLine - gap);
        art.drawFace(canvas, mClockBox);
        if (words.isEmpty()) return;
        String shown = mClockWords.fit(words, cell.width() - 2f * pad, caption);
        drawWords(canvas, shown, cell.centerX(), mClockBox.bottom + gap, caption, mKit.labelFace,
            quietInk(), Paint.Align.CENTER);
    }

    /** The clock's words cut to their room once per change of words, room or size: a draw makes none. */
    private final class FittedLabel {
        @Nullable private String from;
        private float room = -1f;
        private float size = -1f;
        @NonNull private String shown = "";

        @NonNull
        String fit(@NonNull String text, float room, float size) {
            if (!text.equals(from) || room != this.room || size != this.size) {
                from = text;
                this.room = room;
                this.size = size;
                shown = fittedWords(text, room, size, mKit.labelFace);
            }
            return shown;
        }
    }

    @NonNull private final FittedLabel mClockWords = new FittedLabel();
    @NonNull private final FittedLabel mClockDate = new FittedLabel();

    /** The face's box inside a clock's cell, kept so a draw makes none. */
    @NonNull private final RectF mClockBox = new RectF();

    /** How much larger a tall item's glyph and text stand: by its cell's height over one line's, at most twice. */
    private float bigScale(@NonNull RectF cell) {
        float line = dp(ControlBarPlacement.ROW_DP);
        return Math.max(1f, Math.min(2f, 0.8f * cell.height() / line));
    }

    /** The drawing every item had at one line: what the clock, Now playing, the bell and the text size still wear. */
    private void drawPlainItem(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                               @NonNull RectF cell, @Nullable ReadingGlyphs glyphs, @NonNull String clock,
                               int waiting, @Nullable GlyphLineFit.Line line) {
        float cx = cell.centerX();
        float cy = cell.centerY();
        float glyph = itemGlyphPx();
        float gap = itemGapPx();
        float textHeight = textHeight();
        switch (block) {
            case NOTIFICATIONS:
                drawGlyphLine(canvas, block, cell, glyphs, waiting, line);
                break;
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
    }

    /** Whether {@code block} is one of the readings Minimal draws as a caption over a meter. */
    private static boolean metered(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        return block == com.termux.app.controlbar.dock.DockBlock.CPU
            || block == com.termux.app.controlbar.dock.DockBlock.MEMORY
            || block == com.termux.app.controlbar.dock.DockBlock.GPU;
    }

    /**
     * One line: the glyph and its value side by side, at the size the line shares ({@code line},
     * {@link GlyphLineFit#line}): shrunk with its neighbours where one of them is a little narrow,
     * the numbers without their "%" where even that does not fit, and the glyph alone where
     * nothing does. Never the glyph over the value, which is the two-line form's. Minimal keeps
     * its meter for the processor, memory and graphics and a filling battery without a number.
     * {@code line} null fits the pair on its own.
     */
    private void drawGlyphLine(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                               @NonNull RectF cell, @Nullable ReadingGlyphs glyphs, int waiting,
                               @Nullable GlyphLineFit.Line line) {
        if (mCalm && metered(block)) {
            drawItemMeter(canvas, block, cell, glyphs);
            return;
        }
        boolean calmBattery = mCalm && block == com.termux.app.controlbar.dock.DockBlock.BATTERY;
        float glyph = itemGlyphPx(block);
        float size = calmBattery ? glyph * ITEM_BATTERY_SCALE : glyph;
        String text = calmBattery ? "" : itemText(block, glyphs, waiting);
        float cx = cell.centerX();
        float cy = cell.centerY();
        if (text.isEmpty()) {
            drawItemGlyph(canvas, block, cx, cy, Math.min(size, cell.height() - 2f * itemEdgePx()), glyphs);
            return;
        }
        GlyphLineFit.Line fit = line;
        if (fit == null) {
            fit = mOwnLine;
            mOwnLine.reset();
            if (pairNeed(block, glyphs, waiting, mNeedPair)) {
                mNeedWhole[0] = mNeedPair[0];
                mNeedBare[0] = mNeedPair[1];
                mNeedCell[0] = cell.width();
                GlyphLineFit.line(mNeedWhole, mNeedBare, mNeedCell, 1, itemEdgePx(), mOwnLine);
                mOwnLine.scale = Math.min(mOwnLine.scale, heightScale(cell));
            }
        }
        int end = fit.bare ? GlyphLineFit.bareEnd(text) : text.length();
        float gap = itemGapPx();
        float textWidth = readingTextWidth(text, end);
        float scale = fit.scale;
        if (GlyphLineFit.alone(glyph + gap + textWidth, cell.width(), itemEdgePx(), fit)) {
            drawItemGlyph(canvas, block, cx, cy, size * scale, glyphs);
            return;
        }
        float g = glyph * scale;
        float between = gap * scale;
        float t = textWidth * scale;
        float left = cx - (g + between + t) / 2f;
        drawItemGlyph(canvas, block, left + g / 2f, cy, size * scale, glyphs);
        drawValueAt(canvas, text, end, left + g + between + t / 2f, cy - textHeight() * scale / 2f, scale);
    }

    /** A pair fitted on its own, for an item drawn without its line ({@link #drawGlyphLine}). */
    @NonNull private final GlyphLineFit.Line mOwnLine = new GlyphLineFit.Line();
    @NonNull private final float[] mNeedPair = new float[2];
    @NonNull private float[] mNeedWhole = new float[8];
    @NonNull private float[] mNeedBare = new float[8];
    @NonNull private float[] mNeedCell = new float[8];

    /** The reading's number size, px: the one size the status items' glyphs, gaps and air follow ({@link DockMetrics}). */
    private float itemNumberPx() {
        return mKit.sp(BarType.READING_SP);
    }

    private float itemGlyphPx() {
        return DockMetrics.glyphPx(mKit.fontScale, mKit.density);
    }

    /** {@code block}'s glyph box on a line: the shared box at the glyph's own optical size ({@link DockMetrics#optical}). */
    private float itemGlyphPx(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        return itemGlyphPx() * DockMetrics.optical(block);
    }

    private float itemGapPx() {
        return DockMetrics.gapPx(itemNumberPx());
    }

    private float itemEdgePx() {
        return DockMetrics.edgePx(itemNumberPx());
    }

    /** The scale at which a glyph and a number stand inside {@code cell}'s height, at most 1. */
    private float heightScale(@NonNull RectF cell) {
        float tallest = Math.max(itemGlyphPx(), textHeight());
        return GlyphLineFit.fitScale(tallest, cell.height() - 2f * itemEdgePx());
    }

    /**
     * Whether {@code block} draws its glyph and number side by side on one line, and if so its
     * width at full size into {@code out[0]} and without its unit into {@code out[1]}, px.
     */
    private boolean pairNeed(@NonNull com.termux.app.controlbar.dock.DockBlock block,
                             @Nullable ReadingGlyphs glyphs, int waiting, @NonNull float[] out) {
        if (mCalm && (metered(block) || block == com.termux.app.controlbar.dock.DockBlock.BATTERY)) return false;
        String text = itemText(block, glyphs, waiting);
        if (text.isEmpty()) return false;
        float lead = itemGlyphPx(block) + itemGapPx();
        out[0] = lead + readingTextWidth(text);
        out[1] = lead + readingTextWidth(text, GlyphLineFit.bareEnd(text));
        return true;
    }

    /** Whether an item {@code cells} by {@code lines} draws as one glyph-and-number line. */
    private boolean drawsPairLine(@NonNull com.termux.app.controlbar.dock.DockBlock block, int cells, int lines) {
        DockItemForm.Form form = DockItemForm.of(block, cells, lines, mCalm);
        return form == DockItemForm.Form.GLYPH_LINE
            || (form == DockItemForm.Form.PLAIN && block == com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS);
    }

    /**
     * Decides one size for each line of {@code items}: the pairs standing side by side on one line
     * of the grid (the same top and bottom) share one scale and drop their units together
     * ({@link GlyphLineFit#line}), so neighbours never stand at different sizes. Each cell's
     * {@link StatusItemCells.Cell#line} holds its answer; a cell that draws no pair line keeps none.
     */
    void fitLines(@NonNull StatusItemCells items, @Nullable ReadingGlyphs glyphs, int waiting) {
        int n = items.count();
        for (int i = 0; i < n; i++) items.get(i).fitted = false;
        float edge = itemEdgePx();
        for (int i = 0; i < n; i++) {
            StatusItemCells.Cell first = items.get(i);
            if (first.fitted) continue;
            int m = 0;
            float height = 1f;
            for (int j = i; j < n; j++) {
                StatusItemCells.Cell cell = items.get(j);
                if (cell.fitted || !sameLine(first.rect, cell.rect)) continue;
                cell.fitted = true;
                cell.paired = cell.lines == 1 && drawsPairLine(cell.block, cell.cells, cell.lines)
                    && pairNeed(cell.block, glyphs, waiting, mNeedPair);
                if (!cell.paired) continue;
                if (m == mNeedWhole.length) growNeeds();
                mNeedWhole[m] = mNeedPair[0];
                mNeedBare[m] = mNeedPair[1];
                mNeedCell[m] = cell.rect.width();
                m++;
                height = Math.min(height, heightScale(cell.rect));
            }
            GlyphLineFit.Line shared = first.line;
            GlyphLineFit.line(mNeedWhole, mNeedBare, mNeedCell, m, edge, shared);
            shared.scale = Math.min(shared.scale, height);
            for (int j = i + 1; j < n; j++) {
                StatusItemCells.Cell cell = items.get(j);
                if (cell.paired && sameLine(first.rect, cell.rect)) {
                    cell.line.scale = shared.scale;
                    cell.line.bare = shared.bare;
                }
            }
        }
    }

    private static boolean sameLine(@NonNull RectF a, @NonNull RectF b) {
        return Math.abs(a.top - b.top) < 0.5f && Math.abs(a.bottom - b.bottom) < 0.5f;
    }

    private void growNeeds() {
        int size = mNeedWhole.length * 2;
        mNeedWhole = java.util.Arrays.copyOf(mNeedWhole, size);
        mNeedBare = java.util.Arrays.copyOf(mNeedBare, size);
        mNeedCell = java.util.Arrays.copyOf(mNeedCell, size);
    }

    /** One step larger: the weather's pair from two cells, and a tall item's caption. */
    private static final float LARGER = 1.2f;

    /** The glyph over its value at {@code scale}, beside it where the cell is too low for both. */
    private void drawStack(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                           @NonNull RectF cell, @Nullable ReadingGlyphs glyphs, int waiting, float scale) {
        String text = itemText(block, glyphs, waiting);
        float glyph = Math.min(itemGlyphPx() * scale, cell.width() - 2f * dp(ITEM_PAD_DP));
        float gap = itemGapPx() * scale;
        float textScale = Math.min(scale, LARGER * 1.25f);
        float textHeight = textHeight() * textScale;
        float cx = cell.centerX();
        if (text.isEmpty() || cell.height() < glyph + gap + textHeight) {
            drawGlyphLine(canvas, block, cell, glyphs, waiting, null);
            return;
        }
        float top = cell.centerY() - (glyph + gap + textHeight) / 2f;
        drawItemGlyph(canvas, block, cx, top + glyph / 2f, glyph, glyphs);
        drawValueAt(canvas, fitted(text, (cell.width() - 2f * dp(ITEM_PAD_DP)) / textScale), cx, top + glyph + gap, textScale);
    }

    /** {@link #drawValue} at {@code scale} of the reading's size. */
    private void drawValueAt(@NonNull Canvas canvas, @NonNull String text, float centreX, float top, float scale) {
        drawValueAt(canvas, text, text.length(), centreX, top, scale);
    }

    /** {@code text}'s first {@code end} characters as a value: tabular figures in the ink. */
    private void drawValueAt(@NonNull Canvas canvas, @NonNull String text, int end, float centreX, float top,
                             float scale) {
        String was = mText.getFontFeatureSettings();
        mText.setFontFeatureSettings(ReadingDetail.TABULAR);
        mText.setColor(mKit.ink);
        drawReadingText(canvas, text, end, centreX, top, scale);
        mText.setFontFeatureSettings(was);
    }

    // ---- the weather's larger forms ----------------------------------------------------------------

    @NonNull private DockWeather mDockWeather = DockWeather.NONE;
    /** The next hours' skies, one drawable each, set when an answer comes and when the palette's side changes. */
    @Nullable private com.termux.app.statusbar.WeatherIconDrawable[] mHourSkies;
    private int mHourSkyAccent;
    private boolean mHourSkyLightInk;
    @Nullable private DockWeather mHourSkiesFor;

    /** The weather's condition, the day's high and low and the next hours, with a drawable per hour. */
    void setDockWeather(@NonNull DockWeather weather, @NonNull com.termux.app.statusbar.WeatherIconDrawable[] hourSkies) {
        mDockWeather = weather;
        mHourSkies = hourSkies;
        mHourSkiesFor = null;
    }

    /** The hours' skies made ready: only when the answer, the accent or the ink's side moved. */
    private void prepareHourSkies() {
        com.termux.app.statusbar.WeatherIconDrawable[] skies = mHourSkies;
        if (skies == null) return;
        boolean lightInk = com.termux.app.statusbar.WeatherPalette.lightInk(mKit.ink);
        if (mHourSkiesFor == mDockWeather && mHourSkyAccent == mKit.accent && mHourSkyLightInk == lightInk) return;
        mHourSkiesFor = mDockWeather;
        mHourSkyAccent = mKit.accent;
        mHourSkyLightInk = lightInk;
        com.termux.app.statusbar.WeatherPalette palette = com.termux.app.statusbar.WeatherPalette.of(
            com.termux.app.statusbar.WeatherPalette.Mode.QUIET, mKit.accent, mKit.ink, mKit.accent);
        for (int i = 0; i < skies.length && i < mDockWeather.hours.size(); i++) {
            skies[i].set(mDockWeather.hours.get(i).sky, com.termux.app.statusbar.WeatherIcons.Set.LINE, palette);
        }
    }

    /** Text in {@code face} at {@code sizePx} and {@code colour}, its line's top at {@code top}, aligned by {@code align}. */
    private void drawWords(@NonNull Canvas canvas, @NonNull String text, float x, float top, float sizePx,
                           @NonNull Typeface face, int colour, @NonNull Paint.Align align) {
        if (text.isEmpty()) return;
        Paint.Align was = mText.getTextAlign();
        float size = mText.getTextSize();
        Typeface faceWas = mText.getTypeface();
        mText.setTextAlign(align);
        mText.setTypeface(face);
        mText.setTextSize(sizePx);
        mText.setColor(colour);
        mText.getFontMetrics(mMetrics);
        canvas.drawText(text, x, top - mMetrics.ascent, mText);
        mText.setTextSize(size);
        mText.setTypeface(faceWas);
        mText.setTextAlign(was);
    }

    /** {@code text}'s width in {@code face} at {@code sizePx}. */
    private float wordsWidth(@NonNull String text, float sizePx, @NonNull Typeface face) {
        float size = mText.getTextSize();
        Typeface was = mText.getTypeface();
        mText.setTextSize(sizePx);
        mText.setTypeface(face);
        float width = mText.measureText(text);
        mText.setTextSize(size);
        mText.setTypeface(was);
        return width;
    }

    /** A line's height in {@code face} at {@code sizePx}. */
    private float wordsHeight(float sizePx, @NonNull Typeface face) {
        float size = mText.getTextSize();
        Typeface was = mText.getTypeface();
        mText.setTextSize(sizePx);
        mText.setTypeface(face);
        mText.getFontMetrics(mMetrics);
        float height = mMetrics.descent - mMetrics.ascent;
        mText.setTextSize(size);
        mText.setTypeface(was);
        return height;
    }

    /** {@code text} cut to {@code room} px in {@code face} at {@code sizePx}, an ellipsis where cut. */
    @NonNull
    private String fittedWords(@NonNull String text, float room, float sizePx, @NonNull Typeface face) {
        if (text.isEmpty() || wordsWidth(text, sizePx, face) <= room) return text;
        float size = mText.getTextSize();
        Typeface was = mText.getTypeface();
        mText.setTextSize(sizePx);
        mText.setTypeface(face);
        String ellipsis = "\u2026";
        int kept = mText.breakText(text, true, Math.max(0f, room - mText.measureText(ellipsis)), null);
        mText.setTextSize(size);
        mText.setTypeface(was);
        return kept <= 0 ? "" : text.substring(0, kept).trim() + ellipsis;
    }

    /** The second ink: captions and the facts under a number. */
    private int quietInk() {
        return ColorUtils.setAlphaComponent(mKit.ink, READING_TRACK_ALPHA + 60);
    }

    /** One line, four cells: the glyph and temperature, then the condition and the day's high and low. */
    private void drawWeatherLine(@NonNull Canvas canvas, @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        String temperature = glyphs == null ? "" : glyphs.weather();
        String more = mDockWeather.line;
        if (temperature.isEmpty() || more.isEmpty()) {
            drawGlyphLine(canvas, com.termux.app.controlbar.dock.DockBlock.WEATHER, cell, glyphs, 0, null);
            return;
        }
        float scale = LARGER;
        float glyph = dp(ReadingGlyphLayout.GLYPH_DP) * scale;
        float gap = dp(ITEM_GAP_DP) * scale;
        float pad = dp(ITEM_PAD_DP) * 2f;
        float tempWidth = readingTextWidth(temperature) * scale;
        float caption = mKit.sp(BarType.READING_SP) * 0.8f;
        float room = cell.width() - 2f * pad - glyph - gap - tempWidth - 2f * gap;
        // Where the high and low do not fit whole, the condition stands alone: "Clear · 15…" read as a number cut short.
        if (wordsWidth(more, caption, mKit.labelFace) > room) more = mDockWeather.condition;
        String shown = fittedWords(more, room, caption, mKit.labelFace);
        float moreWidth = shown.isEmpty() ? 0f : 2f * gap + wordsWidth(shown, caption, mKit.labelFace);
        float left = cell.centerX() - (glyph + gap + tempWidth + moreWidth) / 2f;
        float cy = cell.centerY();
        drawItemGlyph(canvas, com.termux.app.controlbar.dock.DockBlock.WEATHER, left + glyph / 2f, cy, glyph, glyphs);
        float textHeight = textHeight() * scale;
        drawValueAt(canvas, temperature, left + glyph + gap + tempWidth / 2f, cy - textHeight / 2f, scale);
        drawWords(canvas, shown, left + glyph + gap + tempWidth + 2f * gap, cy - wordsHeight(caption, mKit.labelFace) / 2f,
            caption, mKit.labelFace, quietInk(), Paint.Align.LEFT);
    }

    /**
     * Four cells and taller: a large glyph, beside it the temperature and the condition on one
     * line and the day's high and low under them, centred between {@code top} and {@code bottom}.
     */
    private void drawWeatherDetail(@NonNull Canvas canvas, @NonNull RectF cell, @Nullable ReadingGlyphs glyphs,
                                   float top, float bottom) {
        String temperature = glyphs == null ? "" : glyphs.weather();
        float height = bottom - top;
        float pad = dp(ITEM_PAD_DP) * 3f;
        float glyph = Math.min(height - 2f * dp(ITEM_PAD_DP), dp(ReadingGlyphLayout.GLYPH_DP) * bigScale(cell) * 1.4f);
        float gap = dp(ITEM_GAP_DP) * 3f;
        float big = mKit.sp(BarType.READING_SP) * Math.min(1.6f, Math.max(LARGER, height / dp(ControlBarPlacement.ROW_DP)));
        float caption = mKit.sp(BarType.READING_SP) * 0.85f;
        float bigHeight = wordsHeight(big, mKit.readingFace);
        float captionHeight = mDockWeather.highLow.isEmpty() ? 0f : wordsHeight(caption, mKit.labelFace);
        float block = bigHeight + captionHeight;
        float left = cell.left + pad;
        float cy = top + height / 2f;
        drawItemGlyph(canvas, com.termux.app.controlbar.dock.DockBlock.WEATHER, left + glyph / 2f, cy, glyph, glyphs);
        float textLeft = left + glyph + gap;
        float room = cell.right - pad - textLeft;
        float textTop = cy - block / 2f;
        String temp = temperature.isEmpty() ? "" : temperature;
        float tempWidth = temp.isEmpty() ? 0f : wordsWidth(temp, big, mKit.readingFace);
        String was = mText.getFontFeatureSettings();
        mText.setFontFeatureSettings(ReadingDetail.TABULAR);
        drawWords(canvas, temp, textLeft, textTop, big, mKit.readingFace, mKit.ink, Paint.Align.LEFT);
        mText.setFontFeatureSettings(was);
        if (!mDockWeather.condition.isEmpty()) {
            float conditionLeft = textLeft + tempWidth + (temp.isEmpty() ? 0f : gap);
            String condition = fittedWords(mDockWeather.condition, cell.right - pad - conditionLeft, big, mKit.labelFace);
            drawWords(canvas, condition, conditionLeft, textTop, big, mKit.labelFace, mKit.ink, Paint.Align.LEFT);
        }
        drawWords(canvas, fittedWords(mDockWeather.highLow, room, caption, mKit.labelFace), textLeft,
            textTop + bigHeight, caption, mKit.labelFace, quietInk(), Paint.Align.LEFT);
    }

    /** Five cells, three lines: the detail on the upper part, the next hours under it, as many as fit. */
    private void drawWeatherHours(@NonNull Canvas canvas, @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        java.util.List<DockWeather.Hour> hours = mDockWeather.hours;
        com.termux.app.statusbar.WeatherIconDrawable[] skies = mHourSkies;
        if (hours.isEmpty() || skies == null) {
            drawWeatherDetail(canvas, cell, glyphs, cell.top, cell.bottom);
            return;
        }
        float split = cell.top + cell.height() * 0.42f;
        drawWeatherDetail(canvas, cell, glyphs, cell.top, split);
        prepareHourSkies();
        float pad = dp(ITEM_PAD_DP) * 3f;
        float column = dp(HOUR_COLUMN_DP);
        int count = Math.min(Math.min(hours.size(), skies.length), (int) ((cell.width() - 2f * pad) / column));
        if (count <= 0) return;
        float caption = mKit.sp(BarType.READING_SP) * 0.75f;
        float captionHeight = wordsHeight(caption, mKit.labelFace);
        float sky = Math.min(dp(ReadingGlyphLayout.GLYPH_DP), cell.bottom - split - 2f * captionHeight - dp(ITEM_PAD_DP) * 2f);
        float blockHeight = 2f * captionHeight + sky + 2f * dp(ITEM_GAP_DP);
        float top = split + (cell.bottom - split - blockHeight) / 2f;
        float step = (cell.width() - 2f * pad) / count;
        for (int i = 0; i < count; i++) {
            DockWeather.Hour hour = hours.get(i);
            float cx = cell.left + pad + step * (i + 0.5f);
            drawWords(canvas, hour.label, cx, top, caption, mKit.labelFace, quietInk(), Paint.Align.CENTER);
            float skyTop = top + captionHeight + dp(ITEM_GAP_DP);
            if (sky > 0f) {
                int s = Math.round(sky);
                int l = Math.round(cx - s / 2f);
                int t = Math.round(skyTop);
                skies[i].setInk(mKit.ink);
                skies[i].setBounds(l, t, l + s, t + s);
                skies[i].draw(canvas);
            }
            drawWords(canvas, hour.temperature, cx, skyTop + Math.max(0f, sky) + dp(ITEM_GAP_DP), caption,
                mKit.labelFace, mKit.ink, Paint.Align.CENTER);
        }
    }

    /** The least width of one hour's column in the three-line weather, dp. */
    private static final float HOUR_COLUMN_DP = 32f;

    // ---- the readings' larger forms ----------------------------------------------------------------

    @Nullable private ReadingDetails mDetails;
    @NonNull private final float[] mHistory = new float[ReadingHistory.CAPACITY];

    /** What the readings' larger forms read beyond the glyphs: the history lines and the second facts. */
    void setReadingDetails(@Nullable ReadingDetails details) {
        mDetails = details;
    }

    /** Whether heats read in Fahrenheit, from the setting, told with every sample. */
    private boolean mFahrenheit;

    void setFahrenheit(boolean fahrenheit) {
        mFahrenheit = fahrenheit;
    }

    /** The percent {@code block} reads now, or {@link ReadingGlyphs#UNKNOWN}. */
    private static int percentOf(@NonNull com.termux.app.controlbar.dock.DockBlock block, @Nullable ReadingGlyphs glyphs) {
        if (glyphs == null) return ReadingGlyphs.UNKNOWN;
        switch (block) {
            case CPU: return glyphs.cpu();
            case MEMORY: return glyphs.ram();
            case GPU: return glyphs.gpu();
            case BATTERY: return glyphs.battery();
            default: return ReadingGlyphs.UNKNOWN;
        }
    }

    /** The colour a reading's meter, ring and bars wear: its glyph's fill; the graphics wear the accent. */
    private int fillOf(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        switch (block) {
            case CPU: return mCpuFill;
            case MEMORY: return mRamFill;
            case BATTERY: return mBatteryFill;
            default: return mKit.accent;
        }
    }

    /** {@code block}'s last minute, oldest first, into {@link #mHistory}; the count. */
    private int historyOf(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        ReadingDetails details = mDetails;
        if (details == null) return 0;
        switch (block) {
            case CPU: return details.cpu.copyTo(mHistory);
            case MEMORY: return details.ram.copyTo(mHistory);
            case BATTERY: return details.battery.copyTo(mHistory);
            case GPU: return details.gpu.copyTo(mHistory);
            default: return 0;
        }
    }

    /** A second fact for the five-cell form: the heat, the speed or the memory held; empty when unknown. */
    @NonNull
    private String secondFact(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        ReadingDetails details = mDetails;
        if (details == null) return "";
        // Made once per sample, battery answer and unit: the Dock redraws far more often than they change.
        boolean fahrenheit = mFahrenheit;
        if (details.stats != mFactsStats || details.batteryTenths != mFactsTenths || fahrenheit != mFactsFahrenheit) {
            mFactsStats = details.stats;
            mFactsTenths = details.batteryTenths;
            mFactsFahrenheit = fahrenheit;
            java.util.Arrays.fill(mFacts, null);
        }
        String kept = mFacts[block.ordinal()];
        if (kept == null) {
            kept = makeSecondFact(block, details, fahrenheit);
            mFacts[block.ordinal()] = kept;
        }
        return kept;
    }

    /** {@link #secondFact}'s words, cached per block until the sample, battery answer or unit changes. */
    @NonNull private final String[] mFacts = new String[com.termux.app.controlbar.dock.DockBlock.values().length];
    @Nullable private com.termux.app.statusbar.SystemStatsController.Stats mFactsStats;
    private int mFactsTenths = Integer.MIN_VALUE;
    private boolean mFactsFahrenheit;

    @NonNull
    private static String makeSecondFact(@NonNull com.termux.app.controlbar.dock.DockBlock block,
                                         @NonNull ReadingDetails details, boolean fahrenheit) {
        com.termux.app.statusbar.SystemStatsController.Stats stats = details.stats;
        switch (block) {
            case CPU:
                if (stats != null && stats.hardware != null && stats.hardware.cpuTempC > 0f) {
                    return StatusPopoverPage.degrees(stats.hardware.cpuTempC, fahrenheit, true);
                }
                // As the popover: the chip's heat where the cores give none.
                if (stats != null && stats.hardware != null && stats.hardware.socTempC > 0f) {
                    return StatusPopoverPage.degrees(stats.hardware.socTempC, fahrenheit, true);
                }
                return "";
            case GPU:
                if (stats != null && stats.hardware != null && stats.hardware.gpuTempC > 0f) {
                    return StatusPopoverPage.degrees(stats.hardware.gpuTempC, fahrenheit, true);
                }
                if (stats != null && stats.hardware != null && stats.hardware.gpuCurMhz > 0) {
                    return stats.hardware.gpuCurMhz + " MHz";
                }
                return "";
            case MEMORY:
                return stats == null || stats.memTotalKb <= 0 ? ""
                    : StatusPopoverPage.gigabytes(stats.memUsedKb) + " of " + StatusPopoverPage.gigabytes(stats.memTotalKb);
            case BATTERY:
                return details.batteryTenths > 0 ? StatusPopoverPage.degrees(details.batteryTenths / 10f, fahrenheit, true) : "";
            default:
                return "";
        }
    }

    /** A thin track filled to {@code percent} in {@code fill}, {@code width} long from {@code left}. */
    private void drawTrack(@NonNull Canvas canvas, float left, float top, float width, float thick, int percent, int fill) {
        float r = thick / 2f;
        mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink, CalmStatusLayout.TRACK_ALPHA));
        mScratch.set(left, top, left + width, top + thick);
        canvas.drawRoundRect(mScratch, r, r, mFill);
        float filled = CalmStatusLayout.fillPx(width, percent);
        if (filled <= 0f) return;
        mFill.setColor(fill);
        mScratch.set(left, top, left + Math.max(filled, thick), top + thick);
        canvas.drawRoundRect(mScratch, r, r, mFill);
    }

    /** The last minute as bars from {@code left} to {@code right}, standing on {@code bottom}, at most {@code height} tall. */
    private void drawBars(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                          float left, float right, float bottom, float height) {
        float bar = dp(BAR_DP);
        float gap = dp(BAR_GAP_DP);
        int fits = (int) ((right - left + gap) / (bar + gap));
        if (fits <= 0 || height <= 0f) return;
        int count = historyOf(block);
        mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink, CalmStatusLayout.TRACK_ALPHA));
        float r = Math.min(bar / 2f, dp(1.5f));
        // The newest at the right end; the bars without a sample yet stand as the floor.
        for (int i = 0; i < fits; i++) {
            int sample = count - fits + i;
            float x = right - (fits - i) * (bar + gap) + gap;
            float value = sample >= 0 ? Math.max(0f, Math.min(100f, mHistory[sample])) : -1f;
            float h = value < 0f ? bar : Math.max(bar, height * value / 100f);
            mFill.setColor(value < 0f ? ColorUtils.setAlphaComponent(mKit.ink, CalmStatusLayout.TRACK_ALPHA)
                : fillOf(block));
            mScratch.set(x, bottom - h, x + bar, bottom);
            canvas.drawRoundRect(mScratch, r, r, mFill);
        }
    }

    /** One history bar's width and the air between two, dp. */
    private static final float BAR_DP = 3f;
    private static final float BAR_GAP_DP = 2f;

    /** One line, two or three cells: the glyph, then the number over a thin meter. */
    private void drawMeterLine(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                               @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        String text = itemText(block, glyphs, 0);
        float glyph = dp(ReadingGlyphLayout.GLYPH_DP);
        float gap = dp(ITEM_GAP_DP) * 2f;
        float pad = dp(ITEM_PAD_DP) * 2f;
        float room = cell.width() - 2f * pad - glyph - gap;
        float meter = Math.min(dp(METER_LINE_DP), room);
        if (meter <= 0f || text.isEmpty()) {
            drawGlyphLine(canvas, block, cell, glyphs, 0, null);
            return;
        }
        String was = mText.getFontFeatureSettings();
        mText.setFontFeatureSettings(ReadingDetail.TABULAR);
        // The number shrinks to the room beside the glyph rather than run past the cell (pong,
        // Memory at 2×1 and font scale 1.3 read "76%" cut at its "%"); the pair centres on the wider
        // of the number and the meter.
        float textWidth = readingTextWidth(text);
        float textScale = GlyphLineFit.fitScale(textWidth, room);
        float column = Math.max(meter, textWidth * textScale);
        float thick = dp(CalmStatusLayout.METER_THICK_DP);
        float textHeight = textHeight() * textScale;
        float left = cell.centerX() - (glyph + gap + column) / 2f;
        float cy = cell.centerY();
        drawItemGlyph(canvas, block, left + glyph / 2f, cy, glyph, glyphs);
        float top = cy - (textHeight + dp(ITEM_GAP_DP) + thick) / 2f;
        float meterLeft = left + glyph + gap;
        drawWords(canvas, text, meterLeft, top, mKit.sp(BarType.READING_SP) * textScale, mKit.readingFace, mKit.ink,
            Paint.Align.LEFT);
        mText.setFontFeatureSettings(was);
        drawTrack(canvas, meterLeft, top + textHeight + dp(ITEM_GAP_DP), meter, thick, percentOf(block, glyphs), fillOf(block));
    }

    /** The meter's length on one line, at most, dp. */
    private static final float METER_LINE_DP = 44f;

    /** One line, four cells and wider: the glyph and number, then the last minute as bars. */
    private void drawBarsLine(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                              @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        String text = itemText(block, glyphs, 0);
        float glyph = dp(ReadingGlyphLayout.GLYPH_DP);
        float gap = dp(ITEM_GAP_DP) * 2f;
        float pad = dp(ITEM_PAD_DP) * 3f;
        float textWidth = text.isEmpty() ? 0f : readingTextWidth(text);
        float left = cell.left + pad;
        float cy = cell.centerY();
        drawItemGlyph(canvas, block, left + glyph / 2f, cy, glyph, glyphs);
        float textLeft = left + glyph + gap;
        if (!text.isEmpty()) drawValueAt(canvas, text, textLeft + textWidth / 2f, cy - textHeight() / 2f, 1f);
        float barsHeight = Math.min(glyph * 1.2f, cell.height() - 2f * dp(ITEM_PAD_DP) * 2f);
        drawBars(canvas, block, textLeft + textWidth + gap * 1.5f, cell.right - pad, cy + barsHeight / 2f, barsHeight);
    }

    /** Two to four cells and taller: a ring filled to the reading, the number inside it. */
    private void drawRing(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                          @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        float pad = dp(ITEM_PAD_DP) * 2f;
        float diameter = Math.min(cell.width(), cell.height()) - 2f * pad;
        if (diameter <= dp(ReadingGlyphLayout.GLYPH_DP)) {
            drawStack(canvas, block, cell, glyphs, 0, 1f);
            return;
        }
        float stroke = Math.max(dp(3f), diameter * 0.08f);
        float cx = cell.centerX();
        float cy = cell.centerY();
        float r = (diameter - stroke) / 2f;
        mScratch.set(cx - r, cy - r, cx + r, cy + r);
        Paint.Style style = mFill.getStyle();
        float width = mFill.getStrokeWidth();
        Paint.Cap cap = mFill.getStrokeCap();
        mFill.setStyle(Paint.Style.STROKE);
        mFill.setStrokeWidth(stroke);
        mFill.setStrokeCap(Paint.Cap.ROUND);
        mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink, CalmStatusLayout.TRACK_ALPHA));
        canvas.drawArc(mScratch, 0f, 360f, false, mFill);
        int percent = percentOf(block, glyphs);
        if (percent > 0) {
            mFill.setColor(fillOf(block));
            canvas.drawArc(mScratch, -90f, 360f * Math.min(100, percent) / 100f, false, mFill);
        }
        mFill.setStyle(style);
        mFill.setStrokeWidth(width);
        mFill.setStrokeCap(cap);
        String text = ringText(block, itemText(block, glyphs, 0));
        if (text.isEmpty()) {
            drawItemGlyph(canvas, block, cx, cy, Math.min(dp(ReadingGlyphLayout.GLYPH_DP), r), glyphs);
            return;
        }
        float size = Math.min(mKit.sp(BarType.READING_SP) * 2f, diameter * 0.3f);
        String was = mText.getFontFeatureSettings();
        mText.setFontFeatureSettings(ReadingDetail.TABULAR);
        drawWords(canvas, text, cx, cy - wordsHeight(size, mKit.readingFace) / 2f, size, mKit.readingFace, mKit.ink,
            Paint.Align.CENTER);
        mText.setFontFeatureSettings(was);
    }

    /** The ring's number without its "%" (the ring says it is a share), cut once per new reading text. */
    @NonNull
    private String ringText(@NonNull com.termux.app.controlbar.dock.DockBlock block, @NonNull String text) {
        int at = block.ordinal();
        if (text != mRingFrom[at]) {
            mRingFrom[at] = text;
            mRingText[at] = text.endsWith("%") ? text.substring(0, text.length() - 1) : text;
        }
        return mRingText[at];
    }

    @NonNull private final String[] mRingFrom = new String[com.termux.app.controlbar.dock.DockBlock.values().length];
    @NonNull private final String[] mRingText = new String[com.termux.app.controlbar.dock.DockBlock.values().length];

    /** Five cells and taller: the number large, a second fact under it, the last minute as bars beside them. */
    private void drawReadingDetail(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                                   @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        String text = itemText(block, glyphs, 0);
        String fact = secondFact(block);
        float pad = dp(ITEM_PAD_DP) * 3f;
        float big = Math.min(mKit.sp(BarType.READING_SP) * 2.2f, cell.height() * 0.32f);
        float caption = mKit.sp(BarType.READING_SP) * 0.8f;
        float bigHeight = wordsHeight(big, mKit.readingFace);
        float captionHeight = fact.isEmpty() ? 0f : wordsHeight(caption, mKit.labelFace);
        float left = cell.left + pad;
        float top = cell.centerY() - (bigHeight + captionHeight) / 2f;
        float numberWidth = 0f;
        if (text.isEmpty()) {
            float glyph = dp(ReadingGlyphLayout.GLYPH_DP) * bigScale(cell);
            drawItemGlyph(canvas, block, left + glyph / 2f, cell.centerY(), glyph, glyphs);
            numberWidth = glyph;
        } else {
            String was = mText.getFontFeatureSettings();
            mText.setFontFeatureSettings(ReadingDetail.TABULAR);
            drawWords(canvas, text, left, top, big, mKit.readingFace, mKit.ink, Paint.Align.LEFT);
            mText.setFontFeatureSettings(was);
            numberWidth = Math.max(wordsWidth(text, big, mKit.readingFace),
                fact.isEmpty() ? 0f : wordsWidth(fact, caption, mKit.labelFace));
            drawWords(canvas, fact, left, top + bigHeight, caption, mKit.labelFace, quietInk(), Paint.Align.LEFT);
        }
        float barsLeft = left + numberWidth + pad;
        float barsHeight = cell.height() * 0.5f;
        drawBars(canvas, block, barsLeft, cell.right - pad, cell.centerY() + barsHeight / 2f, barsHeight);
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
        String caption = block == com.termux.app.controlbar.dock.DockBlock.CPU ? mCpuCaption
            : block == com.termux.app.controlbar.dock.DockBlock.MEMORY ? mRamCaption : mGpuCaption;
        float captionSize = mKit.sp(CalmStatusLayout.CAPTION_SP);
        mText.setTextSize(captionSize);
        // The caption shrinks to its cell rather than run into its neighbour's.
        float scale = GlyphLineFit.captionScale(mText.measureText(caption), cell.width(), itemEdgePx());
        if (scale <= 0f) {
            mText.setTypeface(face);
            mText.setTextSize(size);
            return;
        }
        if (scale < 1f) mText.setTextSize(captionSize * scale);
        mText.setTextAlign(Paint.Align.CENTER);
        mText.getFontMetrics(mMetrics);
        float captionHeight = mMetrics.descent - mMetrics.ascent;
        float captionTop = cell.centerY() - (captionHeight + dp(CalmStatusLayout.CAPTION_GAP_DP) + thick) / 2f;
        float barTop = captionTop + captionHeight + dp(CalmStatusLayout.CAPTION_GAP_DP);
        int percent = glyphs == null ? ReadingGlyphs.UNKNOWN
            : block == com.termux.app.controlbar.dock.DockBlock.CPU ? glyphs.cpu()
            : block == com.termux.app.controlbar.dock.DockBlock.MEMORY ? glyphs.ram() : glyphs.gpu();
        drawMeter(canvas, caption, cell.centerX() - meter / 2f, meter, captionTop, barTop, thick, percent);
        mText.setTypeface(face);
        mText.setTextSize(size);
        mText.setTextAlign(align);
    }
}
