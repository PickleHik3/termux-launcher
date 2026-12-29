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
    /** Every width this drawer takes, on {@link #mText}: counted, so a test can tell a redraw that measured nothing. */
    @NonNull private final FittedWords.Measure mMeasure;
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
     * The weather's picture: the filled drawing in its colours, among the glyphs. Null where the
     * view gave none, and then the plain cloud is drawn. The picture and its palette are made in
     * {@link #prepareSky}, when the sky, the accent or the ink's side changes; a draw only moves the ink.
     */
    @Nullable private com.termux.app.statusbar.WeatherIconDrawable mSky;
    @Nullable private com.termux.app.statusbar.WeatherIcons.Icon mSkyIcon;
    private int mSkyAccent;
    private boolean mSkyLightInk;

    /** The drawable the weather's picture is drawn with; set once by the view that owns the context. */
    void setSkyDrawable(@Nullable com.termux.app.statusbar.WeatherIconDrawable sky) {
        mSky = sky;
    }

    /**
     * Makes the weather's picture ready for the next draw. The view calls this when the glyphs
     * or the inks change; a draw calls it again as a backstop, where it finds nothing
     * to do. The ink itself is not part of what it compares: only which side of the tone scale
     * it is on, so an ink blending across a page change makes nothing.
     */
    void prepareSky(@Nullable ReadingGlyphs glyphs) {
        com.termux.app.statusbar.WeatherIcons.Icon sky = glyphs == null ? null : glyphs.sky();
        if (mSky == null || sky == null) return;
        boolean lightInk = com.termux.app.statusbar.WeatherPalette.lightInk(mKit.ink);
        int accent = mKit.keptAccent();
        if (sky == mSkyIcon && accent == mSkyAccent && lightInk == mSkyLightInk) return;
        mSkyIcon = sky;
        mSkyAccent = accent;
        mSkyLightInk = lightInk;
        mSky.set(sky, com.termux.app.statusbar.WeatherIcons.Set.FILLED,
            com.termux.app.statusbar.WeatherPalette.of(com.termux.app.statusbar.WeatherPalette.Mode.FULL,
                accent, mKit.ink, accent));
    }

    /** Draws the weather's icon in {@code cell}: the sky {@code glyphs} carries, or the plain cloud. */
    private void drawSky(@NonNull Canvas canvas, @NonNull ReadingGlyphs glyphs, @NonNull RectF cell,
                         float size) {
        if (glyphs.sky() == null || mSky == null || size <= 0f) {
            mTools.drawIcon(canvas, mReadingIcons.get(ReadingKind.WEATHER), cell, size, mKit.ink);
            return;
        }
        prepareSky(glyphs);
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
        mMeasure = kit.measure;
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

    /** {@code text}'s width in the reading's type, px. */
    private float readingTextWidth(@NonNull String text) {
        return readingTextWidth(text, text.length());
    }

    /** The width of {@code text}'s first {@code end} characters at the reading size. */
    private float readingTextWidth(@NonNull String text, int end) {
        return mMeasure.width(text, end, mKit.sp(BarType.READING_SP), mKit.readingFace, null);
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

    /** The empty height at the top of that line, over its digits. */
    private float airOverDigits() {
        Typeface was = mText.getTypeface();
        float size = mText.getTextSize();
        mText.setTypeface(mKit.readingFace);
        mText.setTextSize(mKit.sp(BarType.READING_SP));
        mText.getFontMetrics(mMetrics);
        mText.getTextBounds("0", 0, 1, mKit.iconBounds);
        float air = mKit.iconBounds.top - mMetrics.ascent;
        mText.setTypeface(was);
        mText.setTextSize(size);
        return Math.max(0f, air);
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
    /** The least room at each end of a cell that an item's meter or title keeps, dp. */
    private static final float ITEM_PAD_DP = 3f;

    @Nullable private Drawable mItemBell;
    @Nullable private Drawable mItemTextSize;
    @Nullable private Drawable mItemGpu;

    /** Draws the model item, and where the items' line ends, px. */
    @Nullable private DockModelDrawer mModel;
    @Nullable private Drawable mItemModel;
    private float mLineEndPx;

    void setModelArt(@NonNull DockModelDrawer model, @Nullable Drawable glyph) {
        mModel = model;
        mItemModel = glyph;
    }

    /** Draws the Assistant's widget. */
    @Nullable private DockAssistantDrawer mAssistant;

    void setAssistantArt(@NonNull DockAssistantDrawer assistant) {
        mAssistant = assistant;
    }

    void setLineEndPx(float px) {
        mLineEndPx = px;
    }

    /** The glyphs of the items that are not readings. */
    void setItemArt(@Nullable Drawable bell, @Nullable Drawable textSize, @Nullable Drawable gpu) {
        mItemGpu = gpu;
        mItemBell = bell;
        mItemTextSize = textSize;
    }

    /**
     * One status item in {@code cell}, {@code cells} wide and {@code lines} tall in the Dock's grid,
     * in the form that size holds ({@link DockItemForm}): a reading at one line and one cell is the
     * glyph with its number beside it. {@code clock} is the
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
        DockItemForm.Form form = DockItemForm.of(block, widthDp, lines);
        switch (form) {
            case MODEL_LINE:
                if (mModel != null) mModel.draw(canvas, cell, mLineEndPx);
                break;
            case ASSISTANT_FACE:
            case ASSISTANT_WORDS:
                if (mAssistant != null) {
                    mAssistant.draw(canvas, cell, form == DockItemForm.Form.ASSISTANT_WORDS, android.os.SystemClock.uptimeMillis());
                }
                break;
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
        DockItemForm.Form form = DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.NOTIFICATIONS, widthDp, lines);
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
        DockItemForm.Form form = DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.MEDIA, widthDp, lines);
        mMediaLayout.place(form, cell, mKit.density, wordsHeight(mediaTitleSp(), mKit.readingFace),
            wordsHeight(mediaCaptionSp(), mKit.labelFace));
        return mMediaLayout.targetAt(x, y);
    }

    /** Whether a Now playing item at this size draws the progress line, which moves while it plays. */
    static boolean mediaShowsProgress(float widthDp, int lines) {
        return DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.MEDIA, widthDp, lines)
            == DockItemForm.Form.MEDIA_FULL;
    }

    /**
     * Now playing in a form of its own: the cover, the title and artist, the progress line and the
     * buttons where {@link DockMediaLayout} puts them. With nothing playing the item keeps its
     * place and draws nothing in it.
     */
    private void drawMedia(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull DockItemForm.Form form,
                           @Nullable ReadingGlyphs glyphs, @NonNull String clock, int waiting) {
        com.termux.app.statusbar.TopPaneMediaState state = mediaShown(glyphs);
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
        if (!layout.cover.isEmpty()) {
            drawCover(canvas, layout.cover, Math.min(dp(8f), layout.cover.width() / 4f), state,
                form == DockItemForm.Form.MEDIA_COVER);
        }
        if (!layout.title.isEmpty()) {
            String named = state.title == null || state.title.isEmpty() ? state.artist : state.title;
            String whole = named == null ? "" : named;
            float size = fitSize(whole, layout.title.width(), titleSize, mKit.readingFace);
            String title = fittedWords(whole, layout.title.width(), size, mKit.readingFace);
            drawWords(canvas, title, layout.title.left, layout.title.centerY() - wordsHeight(size, mKit.readingFace) / 2f,
                size, mKit.readingFace, mKit.ink, Paint.Align.LEFT);
        }
        if (!layout.artist.isEmpty()) {
            String whole = state.artist == null ? "" : state.artist;
            float size = fitSize(whole, layout.artist.width(), captionSize, mKit.labelFace);
            String artist = fittedWords(whole, layout.artist.width(), size, mKit.labelFace);
            drawWords(canvas, artist, layout.artist.left, layout.artist.top, size, mKit.labelFace, quietInk(),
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
     * The cover in {@code box}, cropped to a square with this {@code corner}, or the note on a quiet tile
     * when the session gives none. {@code marked} (no play button beside it) shows a paused track by
     * dimming it under the play glyph.
     */
    private void drawCover(@NonNull Canvas canvas, @NonNull RectF box, float corner,
                           @NonNull com.termux.app.statusbar.TopPaneMediaState state, boolean marked) {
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

    /** The shade over a paused cover this small, and its play mark's share of it: white reads on it in light and dark. */
    private static final int PAUSED_SHADE = 0x8C0A0E0E;
    private static final float PAUSED_MARK = 0.62f;

    /**
     * The cover as the circle at the start of a scrolling title ({@link MediaTitleItem}): paused, it
     * is shaded under a play mark; with no cover the mark stands in for the note.
     */
    void drawRoundCover(@NonNull Canvas canvas, @NonNull RectF box,
                        @NonNull com.termux.app.statusbar.TopPaneMediaState state) {
        float half = box.width() / 2f;
        boolean covered = coverCopy(state, Math.round(Math.min(box.width(), MOST_COVER_PX))) != null;
        if (state.playing || covered) drawCover(canvas, box, half, state, false);
        if (state.playing) return;
        mKit.fill.setColor(covered ? PAUSED_SHADE : ColorUtils.setAlphaComponent(mKit.ink, PLAY_DISC_ALPHA));
        canvas.drawCircle(box.centerX(), box.centerY(), half, mKit.fill);
        mTools.drawIcon(canvas, mMediaPlay, box, box.width() * PAUSED_MARK, covered ? android.graphics.Color.WHITE : mKit.ink);
    }

    /** What Now playing shows: what plays, or the sample song in the widget list's picture; null when nothing does. */
    @Nullable
    com.termux.app.statusbar.TopPaneMediaState mediaShown(@Nullable ReadingGlyphs glyphs) {
        com.termux.app.statusbar.TopPaneMediaState state = glyphs == null ? null : glyphs.mediaState();
        if (mPlayerLeaves && state != null) mLastMedia = state;
        if (state != null) return state;
        return mLastMedia != null && !mBoard ? mLastMedia : mSampleMedia;
    }

    /** What Now playing last showed, kept only while its item leaves the bar when nothing plays. */
    @Nullable private com.termux.app.statusbar.TopPaneMediaState mLastMedia;
    private boolean mPlayerLeaves;

    /** Whether the bar's Now playing goes away while nothing plays: until it does it shows what played last. */
    void setPlayerLeaves(boolean leaves) {
        mPlayerLeaves = leaves;
        if (!leaves) mLastMedia = null;
    }

    /** Now playing's note alone in {@code cell}, for the Layout board while nothing plays; nothing on the Dock itself. */
    void drawNoMedia(@NonNull Canvas canvas, @NonNull RectF cell) {
        if (mBoard) drawIdleNote(canvas, cell);
    }

    private boolean mKeepsCover;

    /** While the bar draws what is on its way out: the cover is the one last drawn, whatever plays now. */
    void keepCover(boolean keep) {
        mKeepsCover = keep;
    }

    /**
     * The cover of what plays as a square copy {@code px} a side, made from the feed's picture when
     * the cover or the size changed; null when the session gives none (what was kept then goes).
     */
    @Nullable
    private android.graphics.Bitmap coverCopy(@NonNull com.termux.app.statusbar.TopPaneMediaState state, int px) {
        if (mKeepsCover) return mCoverCopy;
        com.termux.app.statusbar.TopPaneMediaState live = com.termux.app.statusbar.TopPaneFeed.getMedia();
        if (live == null && mLastMedia != null) {
            // Its app has just closed it: the cover stays as long as the song does.
            mCoverDrawn = true;
            return mCoverCopy;
        }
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
        DockItemForm.Form form = DockItemForm.of(com.termux.app.controlbar.dock.DockBlock.MEDIA, widthDp, lines);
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

    /**
     * The time on its own, whole in {@code cell}: shrunk to it, and without its AM or PM where the
     * two do not fit at the least size a reading stands at (a column of the side Dock).
     */
    private void drawPlainClock(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull String clock) {
        float room = cell.width() - 2f * dp(ITEM_PAD_DP);
        float most = mKit.sp(BarType.READING_SP);
        if (!clock.equals(mClockWritten)) {
            mClockWritten = clock;
            mClockFigures = StatusClock.figures(clock);
        }
        String shown = tabularWidth(clock, leastPx(), mKit.readingFace) <= room ? clock : mClockFigures;
        float fit = WordsFit.scale(tabularWidth(shown, most, mKit.readingFace), room, 1f, leastScale());
        drawValueAt(canvas, shown, cell.centerX(),
            cell.centerY() - wordsHeight(most * fit, mKit.readingFace) / 2f, fit);
    }

    /** The time last drawn on its own, and its figures. */
    @NonNull private String mClockWritten = "";
    @NonNull private String mClockFigures = "";

    /** One line, four cells: the time, then the date in the caption's size, centred as a pair. */
    private void drawClockDateLine(@NonNull Canvas canvas, @NonNull RectF cell, @NonNull String clock) {
        DockClockArt art = mClockArt;
        if (art == null) {
            drawPlainClock(canvas, cell, clock);
            return;
        }
        art.setTime(System.currentTimeMillis(), false);
        float value = mKit.sp(BarType.READING_SP);
        float caption = value * CAPTION_OF_READING;
        float gap = dp(ReadingGlyphLayout.GAP_DP) * 2f;
        String was = mText.getFontFeatureSettings();
        // Measured as drawn, in tabular figures, so the pair stays centred.
        mText.setFontFeatureSettings(ReadingDetail.TABULAR);
        float timeWidth = wordsWidth(clock, value, mKit.readingFace);
        mText.setFontFeatureSettings(was);
        // The time and the date share one scale: as large as the item's height allows, shrunk
        // with the width until both stand whole.
        String fullDate = art.date();
        float room = cell.width() - 2f * dp(ITEM_PAD_DP);
        float natural = timeWidth + (fullDate.isEmpty() ? 0f : gap + wordsWidth(fullDate, caption, mKit.labelFace));
        // One size per line: no larger than its neighbours' readings stand at this height.
        float most = heightScale(cell);
        // The date, the smaller words, stops at the least size a reading stands at.
        float least = Math.min(leastScale() / CAPTION_OF_READING, most);
        float scale = WordsFit.scale(natural, room, most, least);
        for (int i = 0; i < SETTLE_STEPS && scale > least; i++) {
            float drawn = tabularWidth(clock, value * scale, mKit.readingFace)
                + (fullDate.isEmpty() ? 0f : gap * scale + wordsWidth(fullDate, caption * scale, mKit.labelFace));
            if (drawn <= room) break;
            scale = Math.max(least, scale * room / drawn);
        }
        value *= scale;
        caption *= scale;
        gap *= scale;
        timeWidth = tabularWidth(clock, value, mKit.readingFace);
        float dateRoom = room - timeWidth - gap;
        String date = dateRoom <= 0f ? "" : mClockDate.fit(mMeasure, fullDate, dateRoom, caption, caption, mKit.labelFace, FittedWords.Cut.END).shown();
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
            drawPlainClock(canvas, cell, clock);
            return;
        }
        float top = cell.centerY() - (faceHeight + gap + wordsLine) / 2f;
        mClockBox.set(cell.centerX() - faceWidth / 2f, top, cell.centerX() + faceWidth / 2f, top + faceHeight);
        art.drawFace(canvas, mClockBox, mKit.glow);
        if (words.isEmpty()) return;
        float wordsSize = fitSize(words, width, caption, mKit.labelFace);
        String shown = mClockWords.fit(mMeasure, words, width, wordsSize, wordsSize, mKit.labelFace, FittedWords.Cut.END).shown();
        drawWords(canvas, shown, cell.centerX(), mClockBox.bottom + gap, wordsSize, mKit.labelFace,
            quietInk(), Paint.Align.CENTER);
    }

    /** Narrower than this a face is not drawn, dp: its digits would not read. */
    private static final float CLOCK_FACE_LEAST_DP = 40f;

    @NonNull private final FittedWords mClockWords = new FittedWords();
    @NonNull private final FittedWords mClockDate = new FittedWords();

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
            case MODEL:
                drawItemGlyph(canvas, block, cx, cy, glyph, glyphs);
                if (mModel != null) mModel.drawDot(canvas, cx + glyph / 2f, cy - glyph / 2f, dp(6f));
                break;
            case CLOCK:
                drawPlainClock(canvas, cell, clock);
                break;
            case MEDIA: {
                float pad = dp(ITEM_PAD_DP);
                com.termux.app.statusbar.TopPaneMediaState media = mediaShown(glyphs);
                String title = media != null ? media.title : glyphs == null ? "" : glyphs.mediaTitle();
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

    /**
     * Whether {@code block} has something to draw: Now playing with nothing playing, and a list of
     * no notifications, keep their place and draw nothing in it.
     */
    boolean shows(@NonNull com.termux.app.controlbar.dock.DockBlock block, float widthDp, int lines,
                  @Nullable ReadingGlyphs glyphs) {
        switch (block) {
            case MEDIA:
                return mBoard || mediaShown(glyphs) != null || (glyphs != null && !glyphs.mediaTitle().isEmpty());
            case NOTIFICATIONS:
                return !mNotes.items.isEmpty() || DockItemForm.of(block, widthDp, lines) != DockItemForm.Form.NOTE_LIST;
            default:
                return true;
        }
    }

    /** Whether this drawer draws the Layout board, where an item with nothing to show still marks its place. */
    private boolean mBoard;

    void setBoard(boolean board) {
        mBoard = board;
    }

    /** What Now playing shows while nothing plays: a song in the widget list's picture, null on the Dock itself. */
    @Nullable private com.termux.app.statusbar.TopPaneMediaState mSampleMedia;

    void setSampleMedia(@Nullable com.termux.app.statusbar.TopPaneMediaState sample) {
        mSampleMedia = sample;
    }

    /** Now playing's note, dim, in the middle of {@code cell}: what the Layout board shows while nothing plays. */
    private void drawIdleNote(@NonNull Canvas canvas, @NonNull RectF cell) {
        float glyph = itemGlyphPx();
        mScratch.set(cell.centerX() - glyph / 2f, cell.centerY() - glyph / 2f, cell.centerX() + glyph / 2f,
            cell.centerY() + glyph / 2f);
        mTools.drawIcon(canvas, mReadingIcons.get(ReadingKind.MEDIA), mScratch, glyph,
            ColorUtils.setAlphaComponent(mKit.ink, READING_TRACK_ALPHA));
    }

    /**
     * One line: the glyph and its value side by side, at the size the line shares ({@code line},
     * {@link GlyphLineFit#line}): shrunk with its neighbours where one of them is a little narrow,
     * the numbers without their "%" where even that does not fit, and the glyph alone where
     * nothing does. Never the glyph over the value, which is the two-line form's.
     * {@code line} null fits the pair on its own.
     */
    private void drawGlyphLine(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                               @NonNull RectF cell, @Nullable ReadingGlyphs glyphs, int waiting,
                               @Nullable GlyphLineFit.Line line) {
        float glyph = itemGlyphPx(block);
        String text = itemText(block, glyphs, waiting);
        float cx = cell.centerX();
        float cy = cell.centerY();
        if (text.isEmpty()) {
            drawItemGlyph(canvas, block, cx, cy, Math.min(glyph, cell.height() - 2f * itemEdgePx()), glyphs);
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
            drawItemGlyph(canvas, block, cx, cy, glyph * scale, glyphs);
            return;
        }
        float g = glyph * scale;
        float between = gap * scale;
        float t = textWidth * scale;
        float left = cx - (g + between + t) / 2f;
        drawItemGlyph(canvas, block, left + g / 2f, cy, glyph * scale, glyphs);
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
        String text = itemText(block, glyphs, waiting);
        if (text.isEmpty()) return false;
        float lead = itemGlyphPx(block) + itemGapPx();
        out[0] = lead + readingTextWidth(text);
        out[1] = lead + readingTextWidth(text, GlyphLineFit.bareEnd(text));
        return true;
    }

    /** Whether an item {@code cells} by {@code lines} draws as one glyph-and-number line. */
    private boolean drawsPairLine(@NonNull com.termux.app.controlbar.dock.DockBlock block, float widthDp, int lines) {
        DockItemForm.Form form = DockItemForm.of(block, widthDp, lines);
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
                // The pad at a plate's end comes first: the line fits in what the pad leaves, its
                // readings dropping their % or shrinking together (spec one-bar-geometry-2026-12-13).
                mNeedCell[m] = cell.drawn.width();
                mNeedAt[m] = j;
                m++;
                height = Math.min(height, heightScale(cell.drawn));
            }
            GlyphLineFit.Line shared = first.line;
            GlyphLineFit.line(mNeedWhole, mNeedBare, mNeedCell, m, edge, leastScale(), shared);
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
        // The number shrinks to the cell's width before it is cut.
        float textRoom = cell.width() - 2f * dp(ITEM_PAD_DP);
        textScale = WordsFit.scale(readingTextWidth(text), textRoom, textScale, leastScale());
        float textHeight = textHeight() * textScale;
        float cx = cell.centerX();
        if (text.isEmpty() || cell.height() < glyph + gap + textHeight) {
            drawGlyphLine(canvas, block, cell, glyphs, waiting, null);
            return;
        }
        float top = cell.centerY() - (glyph + gap + textHeight) / 2f;
        drawItemGlyph(canvas, block, cx, top + glyph / 2f, glyph, glyphs);
        drawValueAt(canvas, fitted(text, textRoom / textScale), cx, top + glyph + gap, textScale);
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
        int accent = mKit.keptAccent();
        if (mHourSkiesFor == mDockWeather && mHourSkyAccent == accent && mHourSkyLightInk == lightInk) return;
        mHourSkiesFor = mDockWeather;
        mHourSkyAccent = accent;
        mHourSkyLightInk = lightInk;
        com.termux.app.statusbar.WeatherPalette palette = com.termux.app.statusbar.WeatherPalette.of(
            com.termux.app.statusbar.WeatherPalette.Mode.QUIET, accent, mKit.ink, accent);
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
        return mMeasure.width(text, sizePx, face);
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
        return FittedWords.cut(mMeasure, text, room, sizePx, face, FittedWords.Cut.END);
    }

    /**
     * The size {@code text} in {@code face} stands whole in {@code room} at: {@code mostPx} where it
     * fits, shrunk to the room where it does not, never below the least a reading stands at
     * ({@link #leastPx}); below that {@link #fittedWords} cuts it.
     */
    private float fitSize(@NonNull String text, float room, float mostPx, @NonNull Typeface face) {
        return FittedWords.size(mMeasure, text, room, mostPx, leastPx(), face);
    }

    /** How many times a fitted size is measured again before it stands ({@link FittedWords#SETTLE_STEPS}). */
    private static final int SETTLE_STEPS = FittedWords.SETTLE_STEPS;
    /** How far under its room a settling step aims ({@link #drawWeatherDetail}). */
    private static final float FIT_UNDERSHOOT = 0.99f;

    /** The words beside a one-line reading (the weather's condition, the clock's date), of the reading's size. */
    private static final float CAPTION_OF_READING = 0.8f;

    /** {@code text}'s width in {@code face} at {@code sizePx}, in tabular figures as a value is drawn. */
    private float tabularWidth(@NonNull String text, float sizePx, @NonNull Typeface face) {
        return mMeasure.width(text, text.length(), sizePx, face, ReadingDetail.TABULAR);
    }

    /** The least size a reading's text stands at on screen, px: below it words are cut, not shrunk. */
    private float leastPx() {
        return mKit.sp(BarType.READING_SP) * leastScale();
    }

    /** The second ink: captions and the facts under a number. */
    private int quietInk() {
        return ColorUtils.setAlphaComponent(mKit.ink, READING_TRACK_ALPHA + 60);
    }

    /**
     * One line, four cells: the glyph and temperature, then the condition and the day's high and
     * low. The whole line shares one scale: as large as the item's height allows, shrunk with the
     * width until it stands whole ({@link WordsFit}).
     */
    private void drawWeatherLine(@NonNull Canvas canvas, @NonNull RectF cell, @Nullable ReadingGlyphs glyphs) {
        String temperature = glyphs == null ? "" : glyphs.weather();
        String more = mDockWeather.line;
        if (temperature.isEmpty() || more.isEmpty()) {
            drawGlyphLine(canvas, com.termux.app.controlbar.dock.DockBlock.WEATHER, cell, glyphs, 0, null);
            return;
        }
        float glyph = dp(ReadingGlyphLayout.GLYPH_DP);
        float gap = dp(ITEM_GAP_DP);
        float tempWidth = readingTextWidth(temperature);
        float caption = mKit.sp(BarType.READING_SP) * CAPTION_OF_READING;
        float edge = dp(ITEM_PAD_DP) * 3f;
        float room = cell.width() - 2f * edge;
        // The glyph, the temperature and the gaps before the words, at scale 1.
        float lead = glyph + gap + tempWidth + 2f * gap;
        // One size per line: no larger than its neighbours' readings stand at this height.
        float most = heightScale(cell);
        float scale = weatherLineScale(more, lead, caption, room, most);
        if (lead * scale + wordsWidth(more, caption * scale, mKit.labelFace) > room) {
            // Where the high and low do not fit whole even at the least size, the condition stands
            // alone: "Clear · 15…" read as a number cut short.
            more = mDockWeather.condition;
            scale = weatherLineScale(more, lead, caption, room, most);
        }
        float words = caption * scale;
        String shown = fittedWords(more, room - lead * scale, words, mKit.labelFace);
        // From the item's start, as the taller forms: spare width stays after the words.
        float left = cell.left + edge;
        float cy = cell.centerY();
        drawItemGlyph(canvas, com.termux.app.controlbar.dock.DockBlock.WEATHER, left + glyph * scale / 2f, cy,
            glyph * scale, glyphs);
        drawValueAt(canvas, temperature, left + (glyph + gap + tempWidth / 2f) * scale, cy - textHeight() * scale / 2f,
            scale);
        drawWords(canvas, shown, left + lead * scale, cy - wordsHeight(words, mKit.labelFace) / 2f,
            words, mKit.labelFace, quietInk(), Paint.Align.LEFT);
    }

    /**
     * The scale the weather's line stands at: {@code lead} (glyph, temperature, gaps) and
     * {@code words} at {@code captionPx}, at scale 1, shrunk from {@code most} until they hold in
     * {@code room}, measured again at the scale picked ({@link #fitSize}).
     */
    private float weatherLineScale(@NonNull String words, float lead, float captionPx, float room, float most) {
        // The words, the smaller text, stop at the least size a reading stands at.
        float least = Math.min(leastScale() / CAPTION_OF_READING, most);
        float scale = WordsFit.scale(lead + wordsWidth(words, captionPx, mKit.labelFace), room, most, least);
        for (int i = 0; i < SETTLE_STEPS && scale > least; i++) {
            float drawn = lead * scale + wordsWidth(words, captionPx * scale, mKit.labelFace);
            if (drawn <= room) break;
            scale = Math.max(least, scale * room / drawn);
        }
        return scale;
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
        float left = cell.left + pad;
        float cy = top + height / 2f;
        drawItemGlyph(canvas, com.termux.app.controlbar.dock.DockBlock.WEATHER, left + glyph / 2f, cy, glyph, glyphs);
        float textLeft = left + glyph + gap;
        float room = cell.right - pad - textLeft;
        // The temperature and the condition share their line and shrink together until it holds
        // them whole; the high and low under them shrink on their own.
        String condition = mDockWeather.condition;
        // The gap between them keeps its width: only the words scale.
        float between = temperature.isEmpty() || condition.isEmpty() ? 0f : gap;
        float target = room - between;
        float least = Math.min(leastPx(), big);
        for (int i = 0; i <= SETTLE_STEPS && big > least; i++) {
            float drawn = (temperature.isEmpty() ? 0f : tabularWidth(temperature, big, mKit.readingFace))
                + (condition.isEmpty() ? 0f : wordsWidth(condition, big, mKit.labelFace));
            if (drawn <= target) break;
            // A shade under the room: words do not scale quite in step with their size, and a
            // step that lands exactly on the room can still measure a hair over it.
            big = Math.max(least, big * target / drawn * FIT_UNDERSHOOT);
        }
        caption = fitSize(mDockWeather.highLow, room, caption, mKit.labelFace);
        float bigHeight = wordsHeight(big, mKit.readingFace);
        float captionHeight = mDockWeather.highLow.isEmpty() ? 0f : wordsHeight(caption, mKit.labelFace);
        float block = bigHeight + captionHeight;
        float textTop = cy - block / 2f;
        if (temperature.isEmpty() && mDockWeather.condition.isEmpty()) {
            // No answer yet: the cloud keeps the item's place and the words say why it is bare.
            float none = fitSize(mNoWeather, room, mKit.sp(BarType.READING_SP) * 0.85f, mKit.labelFace);
            drawWords(canvas, mNoWeatherShown.fit(mMeasure, mNoWeather, room, none, none, mKit.labelFace, FittedWords.Cut.END).shown(), textLeft,
                cy - wordsHeight(none, mKit.labelFace) / 2f, none, mKit.labelFace, quietInk(), Paint.Align.LEFT);
            return;
        }
        String temp = temperature;
        float tempWidth = temp.isEmpty() ? 0f : tabularWidth(temp, big, mKit.readingFace);
        String was = mText.getFontFeatureSettings();
        mText.setFontFeatureSettings(ReadingDetail.TABULAR);
        drawWords(canvas, temp, textLeft, textTop, big, mKit.readingFace, mKit.ink, Paint.Align.LEFT);
        mText.setFontFeatureSettings(was);
        if (!condition.isEmpty()) {
            float conditionLeft = textLeft + tempWidth + (temp.isEmpty() ? 0f : gap);
            String shown = fittedWords(condition, cell.right - pad - conditionLeft, big, mKit.labelFace);
            drawWords(canvas, shown, conditionLeft, textTop, big, mKit.labelFace, mKit.ink, Paint.Align.LEFT);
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
        float step = (cell.width() - 2f * pad) / count;
        // Every column's words at one size: the widest hour or temperature fits its column whole.
        float caption = mKit.sp(BarType.READING_SP) * 0.75f;
        String widest = "";
        float widestPx = 0f;
        for (int i = 0; i < count; i++) {
            DockWeather.Hour hour = hours.get(i);
            float label = wordsWidth(hour.label, caption, mKit.labelFace);
            if (label > widestPx) {
                widestPx = label;
                widest = hour.label;
            }
            float temperature = wordsWidth(hour.temperature, caption, mKit.labelFace);
            if (temperature > widestPx) {
                widestPx = temperature;
                widest = hour.temperature;
            }
        }
        caption = fitSize(widest, step - dp(ITEM_GAP_DP), caption, mKit.labelFace);
        float captionHeight = wordsHeight(caption, mKit.labelFace);
        float sky = Math.min(dp(ReadingGlyphLayout.GLYPH_DP), cell.bottom - split - 2f * captionHeight - dp(ITEM_PAD_DP) * 2f);
        float blockHeight = 2f * captionHeight + sky + 2f * dp(ITEM_GAP_DP);
        float top = split + (cell.bottom - split - blockHeight) / 2f;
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
    @NonNull private final FittedWords mNoWeatherShown = new FittedWords();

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
                    : StatusPopoverPage.gigabytes(stats.memUsedKb) + " / " + StatusPopoverPage.gigabytes(stats.memTotalKb);
            case BATTERY:
                return details.batteryTenths > 0 ? StatusPopoverPage.degrees(details.batteryTenths / 10f, fahrenheit, true) : "";
            default:
                return "";
        }
    }

    /** A thin track filled to {@code percent} in {@code fill}, {@code width} long from {@code left}. */
    private void drawTrack(@NonNull Canvas canvas, float left, float top, float width, float thick, int percent, int fill) {
        float r = thick / 2f;
        mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink, ReadingMeter.TRACK_ALPHA));
        mScratch.set(left, top, left + width, top + thick);
        canvas.drawRoundRect(mScratch, r, r, mFill);
        float filled = ReadingMeter.fillPx(width, percent);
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
        int floor = ColorUtils.setAlphaComponent(mKit.ink, ReadingMeter.TRACK_ALPHA);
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
        float thick = dp(ReadingMeter.THICK_DP);
        // In a low cell (the top row, turned on its side) the pair keeps clear of the capsule's rim: the air
        // over the digits stands in it, and the number shrinks if that is not enough.
        float edge = DockMetrics.edgePx(itemNumberPx()) + dp(DockButtonRows.ITEM_AIR_DP);
        float under = dp(ITEM_GAP_DP) + thick;
        float overDigits = airOverDigits();
        float textScale = Math.min(GlyphLineFit.fitScale(textWidth, room), GlyphLineFit.fitScale(
            textHeight() - overDigits, cell.height() - 2f * edge - under));
        float column = Math.max(meter, textWidth * textScale);
        float textHeight = textHeight() * textScale;
        float left = cell.centerX() - (glyph + gap + column) / 2f;
        float cy = cell.centerY();
        drawItemGlyph(canvas, block, left + glyph / 2f, cy, glyph, glyphs);
        float top = Math.min(cy - (textHeight + under) / 2f, cell.bottom - edge - under - textHeight);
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
     * {@code cy}: the glyph. Returns its width, px.
     */
    private float drawLead(@NonNull Canvas canvas, @NonNull com.termux.app.controlbar.dock.DockBlock block,
                           float left, float cy, @Nullable ReadingGlyphs glyphs) {
        float glyph = dp(ReadingGlyphLayout.GLYPH_DP);
        drawItemGlyph(canvas, block, left + glyph / 2f, cy, glyph, glyphs);
        return glyph;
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
        mFill.setColor(ColorUtils.setAlphaComponent(mKit.ink, ReadingMeter.TRACK_ALPHA));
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
        float top = cy - (glyph + numberHeight) / 2f;
        drawItemGlyph(canvas, block, cx, top + glyph / 2f, glyph, glyphs);
        String was = mText.getFontFeatureSettings();
        mText.setFontFeatureSettings(ReadingDetail.TABULAR);
        drawWords(canvas, text, cx, top + glyph, size, mKit.readingFace, mKit.ink, Paint.Align.CENTER);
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
        float wordsLeft = left + dp(ReadingGlyphLayout.GLYPH_DP) + gap;
        drawItemGlyph(canvas, block, left + dp(ReadingGlyphLayout.GLYPH_DP) / 2f, rowCentre, dp(ReadingGlyphLayout.GLYPH_DP), glyphs);
        float wordsRoom = right - numberWidth - gap - wordsLeft;
        // The name and its fact shrink to their room; where they do not fit together even then,
        // the name stands alone.
        String fact = namedFact(block);
        float wordsSize = fitSize(fact, wordsRoom, caption, mKit.labelFace);
        String words = mDetailWords[block.ordinal()].fit(mMeasure, fact, wordsRoom, wordsSize, wordsSize, mKit.labelFace, FittedWords.Cut.END).shown();
        if (words.endsWith("\u2026")) {
            wordsSize = fitSize(nameOf(block), wordsRoom, caption, mKit.labelFace);
            words = mDetailNames[block.ordinal()].fit(mMeasure, nameOf(block), wordsRoom, wordsSize, wordsSize, mKit.labelFace, FittedWords.Cut.END).shown();
        }
        drawWords(canvas, words, wordsLeft, rowCentre - wordsHeight(wordsSize, mKit.labelFace) / 2f, wordsSize,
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
                float untilSize = fitSize(until, right - left, caption, mKit.labelFace);
                drawWords(canvas, mDetailUntil.fit(mMeasure, until, right - left, untilSize, untilSize, mKit.labelFace, FittedWords.Cut.END).shown(), left, y + thick + gap, untilSize,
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
    @NonNull private final FittedWords[] mDetailWords = fittedLabels();
    @NonNull private final FittedWords[] mDetailNames = fittedLabels();
    @NonNull private final FittedWords mDetailUntil = new FittedWords();

    @NonNull
    private FittedWords[] fittedLabels() {
        FittedWords[] labels = new FittedWords[BLOCKS];
        for (int i = 0; i < labels.length; i++) labels[i] = new FittedWords();
        return labels;
    }

    /** How many widths this drawer has measured: a redraw that changed nothing it fits adds none. */
    @androidx.annotation.VisibleForTesting
    int measuresForTest() {
        return mMeasure.count();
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
        return FittedWords.cut(mMeasure, text, room, mKit.sp(BarType.READING_SP), mKit.readingFace, FittedWords.Cut.END);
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
                    mBatteryFill,
                    glyphs != null && glyphs.charging());
                break;
            case WEATHER:
                // The sky's own picture, as the status line draws it; the plain cloud until one is known.
                mScratch.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f);
                if (glyphs != null) drawSky(canvas, glyphs, mScratch, size);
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
            case MODEL:
                mScratch.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f);
                mTools.drawIcon(canvas, mItemModel, mScratch, size, mKit.ink);
                break;
            default:
                break;
        }
    }
}
