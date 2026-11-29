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
    /** The fills' colours and what they were worked out for, so a draw does no colour maths. */
    private int mCpuFill;
    private int mRamFill;
    private int mBatteryFill;
    private int mFillAccent;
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

    /** Whether the pill shows the glyph cluster for {@code value} and {@code glyphs}. */
    static boolean glyphsShown(@Nullable ReadingValue value, @Nullable ReadingGlyphs glyphs) {
        return glyphs != null && value != null && value.kind.isGlyph();
    }

    /**
     * The reading slot: a pill with the reading's icon and the reading whole, its number and unit,
     * in every form (round 5: the one row and the rail cut "100%" to "100"). The rail stacks the
     * reading under the icon, made smaller where the rail is narrower than it.
     */
    void drawReading(@NonNull Canvas canvas, @Nullable ReadingValue readingValue,
                     @Nullable ReadingGlyphs glyphs, float weatherTextPx) {
        if (mReading.isEmpty()) return;
        float radius = Math.min(mReading.height(), mReading.width()) / 2f;
        // Its own backing, away from the ink: the reading stays legible at the bar's end, where
        // the wallpaper may be unlike the face the ink was chosen on (round 6).
        mKit.capsule.draw(canvas, mReading, radius, ReadingPill.backingColor(mKit.ink), mKit.ink,
            CapsuleLook.Role.STATUS);
        ReadingValue value = readingValue;
        if (value == null) return;
        if (glyphsShown(readingValue, glyphs)) {
            drawGlyphs(canvas, glyphs, weatherTextPx);
            return;
        }
        String text = mReadingText.shown();
        float icon = dp(READING_ICON_DP);
        mText.setColor(mKit.ink);
        if (mKit.form.isRail()) {
            // The icon over the number, the pair centred in the pill.
            float block = text.isEmpty() ? icon : icon + dp(2f) + textHeight();
            float top = mReading.centerY() - block / 2f;
            mScratch.set(mReading.left, top, mReading.right, top + icon);
            mTools.drawIcon(canvas, mReadingIcons.get(value.kind), mScratch, icon, mText.getColor());
            if (!text.isEmpty()) {
                drawReadingText(canvas, text, mReading.centerX(), top + icon + dp(2f),
                    mReadingText.scale(text));
            }
            return;
        }
        float textWidth = text.isEmpty() ? 0f : mReadingText.width(text);
        float gap = text.isEmpty() ? 0f : dp(3f);
        float left = mReading.centerX() - (icon + gap + textWidth) / 2f;
        mScratch.set(left, mReading.top, left + icon, mReading.bottom);
        mTools.drawIcon(canvas, mReadingIcons.get(value.kind), mScratch, icon, mText.getColor());
        if (!text.isEmpty()) drawReadingText(canvas, text, left + icon + gap + textWidth / 2f,
            mReading.centerY() - textHeight() / 2f, 1f);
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
        float lineWidth = rail ? glyphsWidth : ReadingGlyphLayout.rowWidthPx(density, weatherPx);
        float weatherLine = size + dp(ReadingGlyphLayout.RAIL_LINE_GAP_DP);
        float block = rail && weatherPx > 0f ? weatherLine + textHeight() : size;
        float top = rail ? mReading.centerY() - block / 2f : mReading.top;
        float cy = rail ? top + size / 2f : mReading.centerY();
        float x = mReading.centerX() - lineWidth / 2f;
        float gap = dp(rail ? ReadingGlyphLayout.RAIL_GAP_DP : ReadingGlyphLayout.GAP_DP);
        drawBodyGlyph(canvas, mCpuOutline, mCpuBody, x + dp(ReadingGlyphLayout.CPU_CELL_DP) / 2f, cy,
            size, ReadingGlyphLayout.CPU_BODY_TOP, ReadingGlyphLayout.CPU_BODY_BOTTOM,
            glyphs.cpuStep(), mCpuFill);
        x += dp(ReadingGlyphLayout.CPU_CELL_DP) + gap;
        drawBodyGlyph(canvas, mRamOutline, mRamBody, x + dp(ReadingGlyphLayout.RAM_CELL_DP) / 2f, cy,
            size, ReadingGlyphLayout.RAM_BODY_TOP, ReadingGlyphLayout.RAM_BODY_BOTTOM,
            glyphs.ramStep(), mRamFill);
        x += dp(ReadingGlyphLayout.RAM_CELL_DP) + gap;
        drawBatteryGlyph(canvas, x + dp(ReadingGlyphLayout.BATTERY_CELL_DP) / 2f, cy, size,
            glyphs.batteryStep(), mBatteryFill, glyphs.charging());
        if (weatherPx <= 0f) return;
        float weatherIcon = dp(ReadingGlyphLayout.WEATHER_ICON_DP);
        float dividerGap = dp(ReadingGlyphLayout.GAP_DP);
        float left = rail ? mReading.centerX() - weatherPx / 2f
            : x + dp(ReadingGlyphLayout.BATTERY_CELL_DP) + dividerGap + dp(ReadingGlyphLayout.DIVIDER_DP) + dividerGap;
        float lineCentre = rail ? top + weatherLine + textHeight() / 2f : cy;
        // The fine divider: down the capsule between the battery and the weather along a row, across
        // the cluster between the glyph line and the weather's line down the rail.
        float line = dp(ReadingGlyphLayout.DIVIDER_DP);
        float inset = dp(ReadingGlyphLayout.DIVIDER_INSET_DP);
        mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink, ReadingGlyphLayout.DIVIDER_ALPHA));
        if (rail) {
            float y = top + ReadingGlyphLayout.railDividerCentrePx(size, density) - line / 2f;
            float railInset = dp(ReadingGlyphLayout.RAIL_DIVIDER_INSET_DP);
            mScratch.set(mReading.centerX() - glyphsWidth / 2f + railInset, y,
                mReading.centerX() + glyphsWidth / 2f - railInset, y + line);
        } else {
            float dx = left - dividerGap - line;
            mScratch.set(dx, mReading.top + inset, dx + line, mReading.bottom - inset);
        }
        canvas.drawRect(mScratch, mFill);
        mScratch.set(left, lineCentre - weatherIcon / 2f, left + weatherIcon, lineCentre + weatherIcon / 2f);
        mTools.drawIcon(canvas, mReadingIcons.get(ReadingKind.WEATHER), mScratch, weatherIcon, mKit.ink);
        float textLeft = left + weatherIcon + dp(ReadingGlyphLayout.WEATHER_GAP_DP);
        drawReadingText(canvas, weather, textLeft + weatherTextPx / 2f, lineCentre - textHeight() / 2f, 1f);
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
        int backing = ReadingPill.backingColor(mKit.ink) | 0xFF000000;
        return ColorUtils.calculateContrast(backing, fill) >= ColorUtils.calculateContrast(mKit.ink | 0xFF000000, fill)
            ? backing : mKit.ink;
    }

    /**
     * Works the three fills' colours out again when the accent, the polarity or a glyph's step
     * moved; otherwise the last ones stand. The polarity is the ink's: pale ink is a dark bar.
     */
    private void resolveFills(@NonNull ReadingGlyphs glyphs) {
        boolean dark = ReadingPill.paleShare(mKit.ink) >= 0.5f;
        if (dark == mFillDark && mKit.accent == mFillAccent && glyphs.cpuStep() == mFillCpuStep
            && glyphs.ramStep() == mFillRamStep && glyphs.batteryStep() == mFillBatteryStep) return;
        mFillDark = dark;
        mFillAccent = mKit.accent;
        mFillCpuStep = glyphs.cpuStep();
        mFillRamStep = glyphs.ramStep();
        mFillBatteryStep = glyphs.batteryStep();
        mCpuFill = ReadingGlyphColor.fill(percentOfStep(mFillCpuStep), mKit.accent, dark);
        mRamFill = ReadingGlyphColor.fill(percentOfStep(mFillRamStep), mKit.accent, dark);
        mBatteryFill = ReadingGlyphColor.batteryFill(percentOfStep(mFillBatteryStep), mKit.accent, dark);
    }

    private static float percentOfStep(int step) {
        return Math.max(0, step) * 100f / ReadingGlyphs.STEPS;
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
}
