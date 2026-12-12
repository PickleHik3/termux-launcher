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

/**
 * Draws the Dock's status items (readings, notifications, text size, clock, media and weather
 * forms), each in the cell the view placed for it. It draws what the view placed; never lays out.
 */
final class ReadingDrawer {
    /** The glyphs' empty body (the ink at 0.45) and outline, of 255. */
    static final int READING_TRACK_ALPHA = 115;
    static final int READING_OUTLINE_ALPHA = 230;
    @NonNull private final BarDrawKit mKit;
    @NonNull private final Paint mFill;
    @NonNull private final Paint mText;
    @NonNull private final Paint.FontMetrics mMetrics = new Paint.FontMetrics();
    @NonNull private final RectF mScratch;
    @NonNull private final Rect mIconBounds;
    @NonNull private final Map<ReadingKind, Drawable> mReadingIcons;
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
    private boolean mFillDark;
    /** The roles the fills were made for: from the exact percent, not its 5 % step (88 % is not yet 90). */
    @Nullable private ReadingGlyphTone.Role mFillCpuRole;
    @Nullable private ReadingGlyphTone.Role mFillRamRole;
    @Nullable private ReadingGlyphTone.Role mFillBatteryRole;

    ReadingDrawer(@NonNull BarDrawKit kit, @NonNull Map<ReadingKind, Drawable> readingIcons,
                  @NonNull ToolDrawer tools, @Nullable Drawable cpuOutline, @Nullable Drawable cpuBody,
                  @Nullable Drawable ramOutline, @Nullable Drawable ramBody,
                  @Nullable Drawable batteryOutline, @Nullable Drawable batteryBody,
                  @Nullable Drawable batteryBolt) {
        mKit = kit;
        mFill = kit.fill;
        mText = kit.text;
        mScratch = kit.scratch;
        mIconBounds = kit.iconBounds;
        mReadingIcons = readingIcons;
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
    /** Calm or Expressive, with the meters' captions. Set when the style changes, never per frame. */
    void setCalm(boolean calm, @NonNull String cpuCaption, @NonNull String ramCaption) {
        mCalm = calm;
        mCpuCaption = cpuCaption;
        mRamCaption = ramCaption;
    }

    boolean calm() {
        return mCalm;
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
        ReadingGlyphTone.Role cpu = ReadingGlyphTone.loadRole(glyphs.cpu());
        ReadingGlyphTone.Role ram = ReadingGlyphTone.memoryRole(glyphs.ram());
        ReadingGlyphTone.Role battery = ReadingGlyphTone.batteryRole(glyphs.battery(), glyphs.charging());
        if (dark == mFillDark && mKit.accent == mFillAccent && mKit.tertiary == mFillTertiary
            && mKit.secondary == mFillSecondary && cpu == mFillCpuRole && ram == mFillRamRole
            && battery == mFillBatteryRole) return;
        mFillDark = dark;
        mFillAccent = mKit.accent;
        mFillTertiary = mKit.tertiary;
        mFillSecondary = mKit.secondary;
        mFillCpuRole = cpu;
        mFillRamRole = ram;
        mFillBatteryRole = battery;
        mCpuFill = ReadingGlyphColor.fill(cpu, mKit.accent, dark);
        mRamFill = ReadingGlyphColor.fill(ram, mKit.tertiary, dark);
        mBatteryFill = ReadingGlyphColor.fill(battery, mKit.secondary, dark);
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
                  @NonNull RectF cell, float widthDp, int lines, @Nullable ReadingGlyphs glyphs,
                  @NonNull String clock, int waiting, @Nullable GlyphLineFit.Line line) {
        if (cell.isEmpty()) return;
        if (glyphs != null) resolveFills(glyphs);
        int saved = canvas.save();
        canvas.clipRect(cell);
        DockItemForm.Form form = DockItemForm.of(block, widthDp, lines, mCalm);
        switch (form) {
            case PLAIN:
                drawPlainItem(canvas, block, cell, glyphs, clock, waiting, line);
                break;
            case GLYPH_LINE:
                drawGlyphLine(canvas, block, cell, glyphs, waiting, line);
                break;
            case STACK:
                // Minimal's readings keep their one-line drawing in a narrow tall cell.
                if (mCalm && isReading(block)) drawGlyphLine(canvas, block, cell, glyphs, waiting, null);
                else drawStack(canvas, block, cell, glyphs, waiting, 1f);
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
                if (mCalm) drawCalmMeterLine(canvas, block, cell, glyphs);
                else drawMeterLine(canvas, block, cell, glyphs);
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
                drawClockFace(canvas, cell, form, clock);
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
            case NOTE_LIST:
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
        return Math.round(dp(Math.max(DockNotesLayout.MOST_ICON_DP, DockNotesLayout.LIST_ICON_DP)));
    }

    /**
     * What a tap at {@code (x, y)} on a Notifications item {@code cells} wide and {@code lines} tall
     * reaches: the key of the notification on that line, or null for the item as a whole.
     */
    @Nullable
    String notesKeyAt(@NonNull RectF cell, float widthDp, int lines, float x, float y) {
        DockItemForm.Form form = DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS, widthDp, lines, mCalm);
        DockNotes notes = mNotes;
        mNotesLayout.place(form, cell, mKit.density, notes.apps.size(), notes.items.size());
        int line = mNotesLayout.lineAt(x, y);
        return line < 0 || line >= notes.items.size() ? null : notes.items.get(line).key;
    }

    /**
     * The waiting apps' icons, newest first, with "+n" for those past the room; or the newest
     * notifications, one per line: the app's icon, the sender in the ink and the text in the second
     * ink. With nothing waiting the icon row is the bell and the list draws nothing.
     */
    private void drawNotes(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull DockItemForm.Form form,
                           @Nullable ReadingGlyphs glyphs, int waiting) {
        DockNotes notes = mNotes;
        if (notes.items.isEmpty()) {
            // Nothing waits: the list is blank, and the icon row is the bell, which is a button.
            if (form != DockItemForm.Form.NOTE_LIST) {
                drawGlyphLine(canvas, com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS, cell, glyphs, waiting, null);
            }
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
        float size = Math.min(mKit.sp(BarType.READING_SP) * 0.85f, dp(DockNotesLayout.ROW_DP) * 0.62f);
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
    DockMediaLayout.Target mediaTargetAt(@NonNull RectF cell, float widthDp, int lines, float x, float y) {
        DockItemForm.Form form = DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.MEDIA, widthDp, lines, mCalm);
        mMediaLayout.place(form, cell, mKit.density, wordsHeight(mediaTitleSp(), mKit.readingFace),
            wordsHeight(mediaCaptionSp(), mKit.labelFace));
        return mMediaLayout.targetAt(x, y);
    }

    /** Whether a Now playing item at this size draws the progress line, which moves while it plays. */
    static boolean mediaShowsProgress(float widthDp, int lines) {
        return DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.MEDIA, widthDp, lines, false)
            == DockItemForm.Form.MEDIA_FULL;
    }

    /**
     * Now playing in a form of its own: the cover, the title and artist, the progress line and the
     * buttons where {@link DockMediaLayout} puts them. With nothing playing the item keeps its
     * place and draws nothing in it.
     */
    private void drawMedia(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull DockItemForm.Form form,
                           @Nullable ReadingGlyphs glyphs, @NonNull String clock, int waiting) {
        com.termux.app.statusbar.TopPaneMediaState state = glyphs == null ? null : glyphs.mediaState();
        if (state == null) {
            // Nothing plays: the item draws nothing. The Layout board shows its note, so the item can be found and moved.
            releaseCover();
            if (mBoard) drawIdleNote(canvas, cell);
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

    /** Lets the cover's copy go: nothing plays, the cover changed, or the bar left the pane. */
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
    float mediaProgressPx(@NonNull RectF cell, float widthDp, int lines) {
        DockItemForm.Form form = DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.MEDIA, widthDp, lines, mCalm);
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
    private void drawClockFace(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull DockItemForm.Form form,
                               @NonNull String clock) {
        DockClockArt art = mClockArt;
        if (art == null) return;
        boolean full = form == DockItemForm.Form.CLOCK_FULL;
        art.setTime(System.currentTimeMillis(), full);
        float pad = dp(ITEM_PAD_DP) * 2f;
        float caption = mKit.sp(BarType.READING_SP) * 0.8f;
        String words = form == DockItemForm.Form.CLOCK_FACE ? "" : full ? art.dateAndAlarm() : art.date();
        float wordsLine = words.isEmpty() ? 0f : wordsHeight(caption, mKit.labelFace);
        float gap = words.isEmpty() ? 0f : dp(ReadingGlyphLayout.GAP_DP);
        float width = cell.width() - 2f * pad;
        float room = cell.height() - 2f * pad - wordsLine - gap;
        // The face keeps its proportions and scales as one piece; the date stands right under it
        // and the pair is centred, so a tall item holds no air between the time and its date.
        float faceHeight = Math.min(room, width / art.widthOverHeight());
        float faceWidth = Math.min(width, faceHeight * art.widthOverHeight());
        if (faceWidth < dp(CLOCK_FACE_LEAST_DP)) {
            // Too small for a face to read: the plain time stands in.
            drawValue(canvas, clock, cell.centerX(), cell.centerY() - textHeight() / 2f);
            return;
        }
        float top = cell.centerY() - (faceHeight + gap + wordsLine) / 2f;
        mClockBox.set(cell.centerX() - faceWidth / 2f, top, cell.centerX() + faceWidth / 2f, top + faceHeight);
        art.drawFace(canvas, mClockBox);
        if (words.isEmpty()) return;
        String shown = mClockWords.fit(words, width, caption);
        drawWords(canvas, shown, cell.centerX(), mClockBox.bottom + gap, caption, mKit.labelFace,
            quietInk(), Paint.Align.CENTER);
    }

    /** Narrower than this a face is not drawn, dp: its digits would not read. */
    private static final float CLOCK_FACE_LEAST_DP = 40f;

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
                // Nothing plays: the item draws nothing, but for its note on the Layout board.
                if (title.isEmpty()) {
                    if (mBoard) drawIdleNote(canvas, cell);
                    break;
                }
                float room = cell.width() - 2f * pad - glyph - gap;
                // A title that does not fit whole is left out: the note alone says something plays.
                String shown = room <= 0f || readingTextWidth(title) > room ? "" : title;
                float width = glyph + (shown.isEmpty() ? 0f : gap + readingTextWidth(shown));
                float left = shown.isEmpty() ? cx - glyph / 2f : cell.left + pad;
                mScratch.set(left, cy - glyph / 2f, left + glyph, cy + glyph / 2f);
                mTools.drawIcon(canvas, mReadingIcons.get(ReadingKind.MEDIA), mScratch, glyph, mKit.ink);
                if (!shown.isEmpty()) {
                    drawValue(canvas, shown, left + glyph + gap + (width - glyph - gap) / 2f, cy - textHeight / 2f);
                }
                break;
            }
            default:
                break;
        }
    }

    /** Whether this drawer draws the Layout board, where an item with nothing to show still marks its place. */
    private boolean mBoard;

    void setBoard(boolean board) {
        mBoard = board;
    }

    /** Now playing's note, dim, in the middle of {@code cell}: what the Layout board shows while nothing plays. */
    private void drawIdleNote(@NonNull Canvas canvas, @NonNull RectF cell) {
        float glyph = itemGlyphPx();
        mScratch.set(cell.centerX() - glyph / 2f, cell.centerY() - glyph / 2f, cell.centerX() + glyph / 2f,
            cell.centerY() + glyph / 2f);
        mTools.drawIcon(canvas, mReadingIcons.get(ReadingKind.MEDIA), mScratch, glyph,
            ColorUtils.setAlphaComponent(mKit.ink, READING_TRACK_ALPHA));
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
                GlyphLineFit.line(mNeedWhole, mNeedBare, mNeedCell, 1, itemEdgePx(), leastScale(), mOwnLine);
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
    /** Which of the items each need above belongs to. */
    @NonNull private int[] mNeedAt = new int[8];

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

    /**
     * The air the item's content keeps from its cell's side, px: its own ({@link DockMetrics#edgePx})
     * less the item air the cell already stands in by ({@link DockButtonRows#ITEM_AIR_DP}), so a
     * reading has the same room for its number as before the air.
     */
    private float itemEdgePx() {
        return Math.max(0f, DockMetrics.edgePx(itemNumberPx()) - dp(DockButtonRows.ITEM_AIR_DP));
    }

    /** The least a glyph-and-number pair shrinks to before its number goes ({@link GlyphLineFit#leastScale}). */
    private float leastScale() {
        return GlyphLineFit.leastScale(mKit.fontScale);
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
    private boolean drawsPairLine(@NonNull com.termux.app.controlbar.dock.DockBlock block, float widthDp, int lines) {
        DockItemForm.Form form = DockItemForm.of(block, widthDp, lines, mCalm);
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
                cell.paired = cell.lines == 1 && drawsPairLine(cell.block, cell.widthDp, cell.lines)
                    && pairNeed(cell.block, glyphs, waiting, mNeedPair);
                if (!cell.paired) continue;
                if (m == mNeedWhole.length) growNeeds();
                mNeedWhole[m] = mNeedPair[0];
                mNeedBare[m] = mNeedPair[1];
                // Fitted on its whole cells: a plate's pad comes only out of room the line leaves spare.
                mNeedCell[m] = cell.rect.width();
                mNeedAt[m] = j;
                m++;
                height = Math.min(height, heightScale(cell.drawn));
            }
            GlyphLineFit.Line shared = first.line;
            GlyphLineFit.line(mNeedWhole, mNeedBare, mNeedCell, m, edge, leastScale(), shared);
            shared.scale = Math.min(shared.scale, height);
            for (int k = 0; k < m; k++) {
                StatusItemCells.Cell cell = items.get(mNeedAt[k]);
                float pads = cell.padStart + cell.padEnd;
                if (pads <= 0f) continue;
                float pair = (shared.bare ? mNeedBare[k] : mNeedWhole[k]) * shared.scale;
                cell.takePad((mNeedCell[k] - 2f * edge - pair) / pads);
            }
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
        mNeedAt = java.util.Arrays.copyOf(mNeedAt, size);
    }

    /** One step larger: a tall item's caption and its big number. Weather on one line stands at the line's size. */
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
        float room = cell.width() - 2f * dp(ITEM_PAD_DP) * 3f - glyph - gap - tempWidth - 2f * gap;
        // Where the high and low do not fit whole, the condition stands alone: "Clear · 15…" read as a number cut short.
        if (wordsWidth(more, caption, mKit.labelFace) > room) more = mDockWeather.condition;
        String shown = fittedWords(more, room, caption, mKit.labelFace);
        // From the item's start, as the taller forms: spare width stays after the words.
        float left = cell.left + dp(ITEM_PAD_DP) * 3f;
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
        if (temperature.isEmpty() && mDockWeather.condition.isEmpty()) {
            // No answer yet: the cloud keeps the item's place and the words say why it is bare.
            drawWords(canvas, mNoWeatherShown.fit(mNoWeather, room, caption), textLeft,
                cy - wordsHeight(caption, mKit.labelFace) / 2f, caption, mKit.labelFace, quietInk(), Paint.Align.LEFT);
            return;
        }
        String temp = temperature;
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

    /** "No weather yet", what a tall weather item says before the first answer. Set once. */
    @NonNull private String mNoWeather = "";
    @NonNull private final FittedLabel mNoWeatherShown = new FittedLabel();

    void setNoWeatherWords(@NonNull String words) {
        mNoWeather = words;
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
        // Minimal has no tints: its meters, rings and bars wear the ink.
        if (mCalm) return ColorUtils.setAlphaComponent(mKit.ink, READING_OUTLINE_ALPHA);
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

    /**
     * The last minute as bars from {@code left} to {@code right}, standing on {@code bottom}, at
     * most {@code height} tall. The bars are the part that stretches: as many as fit at their least
     * width, at most the samples a minute holds, each as wide as shares the room evenly.
     */
    private void drawBars(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                          float left, float right, float bottom, float height) {
        float least = dp(BAR_DP);
        float gap = dp(BAR_GAP_DP);
        float room = right - left;
        int bars = Math.min(ReadingHistory.CAPACITY, (int) ((room + gap) / (least + gap)));
        if (bars <= 0 || height <= 0f) return;
        float bar = (room - (bars - 1) * gap) / bars;
        int count = historyOf(block);
        int floor = ColorUtils.setAlphaComponent(mKit.ink, CalmStatusLayout.TRACK_ALPHA);
        int fill = fillOf(block);
        float r = Math.min(bar / 2f, dp(1.5f));
        // The newest at the right end; the bars without a sample yet stand as the floor.
        for (int i = 0; i < bars; i++) {
            int sample = count - bars + i;
            float x = left + i * (bar + gap);
            float value = sample >= 0 ? Math.max(0f, Math.min(100f, mHistory[sample])) : -1f;
            float h = value < 0f ? least : Math.max(least, height * value / 100f);
            mFill.setColor(value < 0f ? floor : fill);
            mScratch.set(x, bottom - h, x + bar, bottom);
            canvas.drawRoundRect(mScratch, r, r, mFill);
        }
    }

    /** One history bar's width and the air between two, dp. */
    private static final float BAR_DP = 3f;
    private static final float BAR_GAP_DP = 2f;

    /** The Meter size: the glyph, then the number over a thin meter as long as the cell allows. */
    private void drawMeterLine(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                               @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        String text = itemText(block, glyphs, 0);
        float glyph = dp(ReadingGlyphLayout.GLYPH_DP);
        float gap = dp(ITEM_GAP_DP) * 2f;
        float pad = dp(ITEM_PAD_DP) * 2f;
        float room = cell.width() - 2f * pad - glyph - gap;
        // The meter is the part that stretches: it takes the room beside the glyph.
        float meter = room;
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

    /**
     * One line, wide (History): the glyph and number, then the last minute as bars filling the
     * rest. The battery's charge barely moves in a minute, so it shows its level line there.
     */
    private void drawBarsLine(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                              @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        String text = itemText(block, glyphs, 0);
        float gap = dp(ITEM_GAP_DP) * 2f;
        float pad = dp(ITEM_PAD_DP) * 3f;
        float textWidth = text.isEmpty() ? 0f : readingTextWidth(text);
        float left = cell.left + pad;
        float cy = cell.centerY();
        float textLeft = left + drawLead(canvas, block, left, cy, glyphs) + gap;
        if (!text.isEmpty()) drawValueAt(canvas, text, textLeft + textWidth / 2f, cy - textHeight() / 2f, 1f);
        float from = textLeft + textWidth + gap * 1.5f;
        float to = cell.right - pad;
        if (block == com.termux.app.controlbar.dock.DockBlock.BATTERY) {
            float thick = dp(LEVEL_THICK_DP);
            if (to > from) drawTrack(canvas, from, cy - thick / 2f, to - from, thick, percentOf(block, glyphs), fillOf(block));
            return;
        }
        float barsHeight = Math.min(dp(ReadingGlyphLayout.GLYPH_DP) * 1.2f, cell.height() - 2f * dp(ITEM_PAD_DP) * 2f);
        drawBars(canvas, block, from, to, cy + barsHeight / 2f, barsHeight);
    }

    /** The battery's level line in its History size, dp thick. */
    private static final float LEVEL_THICK_DP = 5f;

    /**
     * What stands first in a reading's wide drawings, its left edge at {@code left} and centred on
     * {@code cy}: the glyph, or under Minimal the caption of a reading it draws by name. Returns
     * its width, px.
     */
    private float drawLead(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                           float left, float cy, @Nullable ReadingGlyphs glyphs) {
        if (mCalm && metered(block)) {
            String caption = captionOf(block);
            float size = mKit.sp(CalmStatusLayout.CAPTION_SP);
            drawWords(canvas, caption, left, cy - wordsHeight(size, mKit.labelFace) / 2f, size, mKit.labelFace,
                ColorUtils.setAlphaComponent(mKit.ink, READING_OUTLINE_ALPHA), Paint.Align.LEFT);
            return wordsWidth(caption, size, mKit.labelFace);
        }
        float glyph = dp(ReadingGlyphLayout.GLYPH_DP);
        drawItemGlyph(canvas, block, left + glyph / 2f, cy, glyph, glyphs);
        return glyph;
    }

    /** Minimal's short name for a reading it draws by name. */
    @NonNull
    private String captionOf(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        return block == com.termux.app.controlbar.dock.DockBlock.CPU ? mCpuCaption
            : block == com.termux.app.controlbar.dock.DockBlock.MEMORY ? mRamCaption : mGpuCaption;
    }

    /** Whether {@code block} is one of the four readings with a level: the processor, memory, graphics or battery. */
    private static boolean isReading(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        return metered(block) || block == com.termux.app.controlbar.dock.DockBlock.BATTERY;
    }

    /** Minimal's Meter size: the caption over a meter as long as the cell allows; the battery keeps its filling glyph. */
    private void drawCalmMeterLine(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                                   @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        if (metered(block)) drawItemMeter(canvas, block, cell, glyphs, cell.width());
        else drawGlyphLine(canvas, block, cell, glyphs, 0, null);
    }

    /** The Ring size: a ring filled to the reading, as large as the cell holds, its glyph and number inside it. */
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
        // The glyph over the number, so the ring says which reading it is; both grow with the ring.
        float size = Math.min(mKit.sp(BarType.READING_SP) * 2f, diameter * 0.26f);
        float numberHeight = wordsHeight(size, mKit.readingFace);
        float glyph = Math.min(dp(ReadingGlyphLayout.GLYPH_DP) * 1.5f, diameter * 0.2f);
        boolean named = mCalm && metered(block);
        float captionSize = Math.min(mKit.sp(CalmStatusLayout.CAPTION_SP), diameter * 0.16f);
        float leadHeight = named ? wordsHeight(captionSize, mKit.labelFace) : glyph;
        float top = cy - (leadHeight + numberHeight) / 2f;
        if (named) {
            drawWords(canvas, captionOf(block), cx, top, captionSize, mKit.labelFace, quietInk(), Paint.Align.CENTER);
        } else {
            drawItemGlyph(canvas, block, cx, top + glyph / 2f, glyph, glyphs);
        }
        String was = mText.getFontFeatureSettings();
        mText.setFontFeatureSettings(ReadingDetail.TABULAR);
        drawWords(canvas, text, cx, top + leadHeight, size, mKit.readingFace, mKit.ink, Paint.Align.CENTER);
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

    /**
     * The History size, taller than a line: the glyph and the reading's name with its second fact
     * on the top line, the number at its end, and under them the last minute as bars filling the
     * cell. The battery shows its level line there, and how long until it is full while it charges.
     */
    private void drawReadingDetail(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                                   @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        String text = itemText(block, glyphs, 0);
        float pad = dp(ITEM_PAD_DP) * 3f;
        float gap = dp(ITEM_GAP_DP) * 3f;
        float big = Math.min(mKit.sp(BarType.READING_SP) * 1.6f, cell.height() * 0.3f);
        float caption = mKit.sp(BarType.READING_SP) * 0.8f;
        float bigHeight = wordsHeight(big, mKit.readingFace);
        float rowHeight = Math.max(bigHeight, dp(ReadingGlyphLayout.GLYPH_DP));
        float left = cell.left + pad;
        float right = cell.right - pad;
        float rowCentre = cell.top + pad + rowHeight / 2f;
        float numberWidth = 0f;
        if (!text.isEmpty()) {
            String was = mText.getFontFeatureSettings();
            mText.setFontFeatureSettings(ReadingDetail.TABULAR);
            numberWidth = wordsWidth(text, big, mKit.readingFace);
            drawWords(canvas, text, right, rowCentre - bigHeight / 2f, big, mKit.readingFace, mKit.ink, Paint.Align.RIGHT);
            mText.setFontFeatureSettings(was);
        }
        boolean named = mCalm && metered(block);
        float wordsLeft = left + (named ? 0f : dp(ReadingGlyphLayout.GLYPH_DP) + gap);
        if (!named) {
            drawItemGlyph(canvas, block, left + dp(ReadingGlyphLayout.GLYPH_DP) / 2f, rowCentre, dp(ReadingGlyphLayout.GLYPH_DP), glyphs);
        }
        float wordsRoom = right - numberWidth - gap - wordsLeft;
        String words = mDetailWords[block.ordinal()].fit(namedFact(block), wordsRoom, caption);
        // Where the name and its fact do not fit together, the name stands alone.
        if (words.endsWith("\u2026")) words = mDetailNames[block.ordinal()].fit(nameOf(block), wordsRoom, caption);
        drawWords(canvas, words, wordsLeft, rowCentre - wordsHeight(caption, mKit.labelFace) / 2f, caption,
            mKit.labelFace, quietInk(), Paint.Align.LEFT);
        float top = cell.top + pad + rowHeight + gap;
        float bottom = cell.bottom - pad;
        if (bottom <= top) return;
        if (block == com.termux.app.controlbar.dock.DockBlock.BATTERY) {
            float thick = dp(LEVEL_THICK_DP);
            String until = mDetails == null ? "" : mDetails.batteryUntilFull;
            float untilHeight = until.isEmpty() ? 0f : wordsHeight(caption, mKit.labelFace);
            boolean both = bottom - top >= thick + gap + untilHeight;
            float y = top + (bottom - top - thick - (both && untilHeight > 0f ? gap + untilHeight : 0f)) / 2f;
            drawTrack(canvas, left, y, right - left, thick, percentOf(block, glyphs), fillOf(block));
            if (both && untilHeight > 0f) {
                drawWords(canvas, mDetailUntil.fit(until, right - left, caption), left, y + thick + gap, caption,
                    mKit.labelFace, quietInk(), Paint.Align.LEFT);
            }
            return;
        }
        drawBars(canvas, block, left, right, bottom, bottom - top);
    }

    /** A reading's name as its History size writes it. */
    @NonNull
    private String nameOf(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        String name = mItemNames[block.ordinal()];
        return name == null ? "" : name;
    }

    /** The name with the second fact after it ("CPU · 41°C"), made once per fact. */
    @NonNull
    private String namedFact(@NonNull com.termux.app.controlbar.dock.DockBlock block) {
        String fact = secondFact(block);
        int at = block.ordinal();
        if (fact != mNamedFrom[at] || mNamed[at] == null) {
            mNamedFrom[at] = fact;
            String name = nameOf(block);
            mNamed[at] = fact.isEmpty() ? name : name.isEmpty() ? fact : name + " \u00b7 " + fact;
        }
        return mNamed[at];
    }

    private static final int BLOCKS = com.termux.app.controlbar.dock.DockBlock.values().length;
    @NonNull private final String[] mItemNames = new String[BLOCKS];
    @NonNull private final String[] mNamedFrom = new String[BLOCKS];
    @NonNull private final String[] mNamed = new String[BLOCKS];
    @NonNull private final FittedLabel[] mDetailWords = fittedLabels();
    @NonNull private final FittedLabel[] mDetailNames = fittedLabels();
    @NonNull private final FittedLabel mDetailUntil = new FittedLabel();

    @NonNull
    private FittedLabel[] fittedLabels() {
        FittedLabel[] labels = new FittedLabel[BLOCKS];
        for (int i = 0; i < labels.length; i++) labels[i] = new FittedLabel();
        return labels;
    }

    /** The readings' names as the History size writes them ("CPU", "Memory", "GPU", "Battery"). Set once. */
    void setItemNames(@NonNull String cpu, @NonNull String memory, @NonNull String gpu, @NonNull String battery) {
        mItemNames[com.termux.app.controlbar.dock.DockBlock.CPU.ordinal()] = cpu;
        mItemNames[com.termux.app.controlbar.dock.DockBlock.MEMORY.ordinal()] = memory;
        mItemNames[com.termux.app.controlbar.dock.DockBlock.GPU.ordinal()] = gpu;
        mItemNames[com.termux.app.controlbar.dock.DockBlock.BATTERY.ordinal()] = battery;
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
        drawItemMeter(canvas, block, cell, glyphs, dp(CalmStatusLayout.METER_DP));
    }

    /** {@link #drawItemMeter} with the meter at most {@code most} px long: the part that stretches in the Meter size. */
    private void drawItemMeter(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                               @NonNull RectF cell, @Nullable ReadingGlyphs glyphs, float most) {
        float meter = Math.min(most, cell.width() - 2f * dp(ITEM_PAD_DP) * 2f);
        if (meter <= 0f) return;
        float thick = dp(CalmStatusLayout.METER_THICK_DP);
        Typeface face = mText.getTypeface();
        float size = mText.getTextSize();
        Paint.Align align = mText.getTextAlign();
        mText.setTypeface(mKit.labelFace);
        String caption = captionOf(block);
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
