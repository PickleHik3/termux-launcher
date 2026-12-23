package com.termux.view;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Trace;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.termux.terminal.KittyImagePlaceholder;
import com.termux.terminal.KittyPlacement;
import com.termux.terminal.KittyTextSizing;
import com.termux.terminal.KittyUnicodePlaceholder;
import com.termux.terminal.TerminalBuffer;
import com.termux.terminal.TerminalContent;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalRow;
import com.termux.terminal.TextStyle;
import com.termux.terminal.WcWidth;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Renderer of a {@link TerminalEmulator} into a {@link Canvas}.
 * <p/>
 * Saves font metrics, so needs to be recreated each time the typeface or font size changes.
 */
public final class TerminalRenderer {

    public enum LigaturePolicy { NEVER, CURSOR, ALWAYS }

    /** One explicit code-point range mapped to a font. Later entries override earlier ones. */
    public static final class SymbolMap {
        public final int firstCodePoint;
        public final int lastCodePoint;
        public final Typeface typeface;
        /**
         * This map's own Android feature-setting string, or null to inherit the shared
         * {@code symbols} slot of {@link FontFeatures}. An empty string inherits too.
         */
        @Nullable public final String features;
        /** This map's own axis settings, scoped like {@link #features}. */
        @Nullable public final String variations;

        public SymbolMap(int firstCodePoint, int lastCodePoint, Typeface typeface) {
            this(firstCodePoint, lastCodePoint, typeface, null, null);
        }

        /** A range mapped to a font that carries its own shaping settings. */
        public SymbolMap(int firstCodePoint, int lastCodePoint, Typeface typeface,
                         @Nullable String features, @Nullable String variations) {
            if (firstCodePoint < 0 || lastCodePoint < firstCodePoint
                || lastCodePoint > Character.MAX_CODE_POINT || typeface == null)
                throw new IllegalArgumentException("Invalid symbol font range");
            this.firstCodePoint = firstCodePoint;
            this.lastCodePoint = lastCodePoint;
            this.typeface = typeface;
            this.features = features == null || features.isEmpty() ? null : features;
            this.variations = variations == null || variations.isEmpty() ? null : variations;
        }
    }

    /** Android feature-setting strings scoped to requested SGR faces and symbol-map runs. */
    public static final class FontFeatures {
        public static final FontFeatures NONE = new FontFeatures(null, null, null, null, null);

        @Nullable private final String regular;
        @Nullable private final String bold;
        @Nullable private final String italic;
        @Nullable private final String boldItalic;
        @Nullable private final String symbols;

        public FontFeatures(@Nullable String regular, @Nullable String bold,
                            @Nullable String italic, @Nullable String boldItalic,
                            @Nullable String symbols) {
            this.regular = regular;
            this.bold = bold;
            this.italic = italic;
            this.boldItalic = boldItalic;
            this.symbols = symbols;
        }

        /** The regular face's own features, or null. */
        @Nullable public String regular() {
            return regular;
        }

        @Nullable String forRun(boolean isBold, boolean isItalic, boolean isSymbol) {
            if (isSymbol) return symbols;
            if (isBold && isItalic) return boldItalic;
            if (isBold) return bold;
            if (isItalic) return italic;
            return regular;
        }
    }

    /** Android variable-font settings scoped like {@link FontFeatures}. */
    public static final class FontVariations {
        public static final FontVariations NONE = new FontVariations(null, null, null, null, null);

        @Nullable private final String regular;
        @Nullable private final String bold;
        @Nullable private final String italic;
        @Nullable private final String boldItalic;
        @Nullable private final String symbols;

        public FontVariations(@Nullable String regular, @Nullable String bold,
                              @Nullable String italic, @Nullable String boldItalic,
                              @Nullable String symbols) {
            this.regular = regular;
            this.bold = bold;
            this.italic = italic;
            this.boldItalic = boldItalic;
            this.symbols = symbols;
        }

        /** The regular face's axes, for a view that shows that face outside a terminal. */
        @Nullable public String regular() {
            return regular;
        }

        @Nullable String forRun(boolean isBold, boolean isItalic, boolean isSymbol) {
            if (isSymbol) return symbols;
            if (isBold && isItalic) return boldItalic;
            if (isBold) return bold;
            if (isItalic) return italic;
            return regular;
        }

        /** Two settings that name the same axes on every slot draw the same glyphs. */
        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof FontVariations)) return false;
            FontVariations o = (FontVariations) other;
            return java.util.Objects.equals(regular, o.regular)
                && java.util.Objects.equals(bold, o.bold)
                && java.util.Objects.equals(italic, o.italic)
                && java.util.Objects.equals(boldItalic, o.boldItalic)
                && java.util.Objects.equals(symbols, o.symbols);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(regular, bold, italic, boldItalic, symbols);
        }
    }

    public static final class MetricAdjustment {
        public final float value;
        public final boolean percent;

        public MetricAdjustment(float value, boolean percent) {
            this.value = value;
            this.percent = percent;
        }
    }

    /** Bounded cell and decoration metrics; null entries retain font-derived defaults. */
    public static final class FontMetricsAdjustments {
        public static final FontMetricsAdjustments NONE = new FontMetricsAdjustments(
            null, null, null, null, null, null, null);

        @Nullable final MetricAdjustment cellWidth;
        @Nullable final MetricAdjustment cellHeight;
        @Nullable final MetricAdjustment baseline;
        @Nullable final MetricAdjustment underlinePosition;
        @Nullable final MetricAdjustment underlineThickness;
        @Nullable final MetricAdjustment strikethroughPosition;
        @Nullable final MetricAdjustment strikethroughThickness;

        public FontMetricsAdjustments(@Nullable MetricAdjustment cellWidth,
                                      @Nullable MetricAdjustment cellHeight,
                                      @Nullable MetricAdjustment baseline,
                                      @Nullable MetricAdjustment underlinePosition,
                                      @Nullable MetricAdjustment underlineThickness,
                                      @Nullable MetricAdjustment strikethroughPosition,
                                      @Nullable MetricAdjustment strikethroughThickness) {
            this.cellWidth = cellWidth;
            this.cellHeight = cellHeight;
            this.baseline = baseline;
            this.underlinePosition = underlinePosition;
            this.underlineThickness = underlineThickness;
            this.strikethroughPosition = strikethroughPosition;
            this.strikethroughThickness = strikethroughThickness;
        }
    }

    /**
     * How the geometric code points — box drawing, blocks, shades, braille, the legacy-computing
     * eighths and, optionally, the Powerline separators — are drawn.
     *
     * <p>{@link Mode#SYNTHESIZE} computes their ink from the cell, which is the only way adjacent
     * cells are guaranteed to join; {@link Mode#FONT} leaves every one of them to the configured
     * face. A code point covered by an explicit {@code symbol_map} range is always left to its
     * font, since asking for that font was a deliberate choice.
     */
    public static final class BoxDrawingPolicy {

        public enum Mode { SYNTHESIZE, FONT }

        public static final BoxDrawingPolicy DEFAULT = new BoxDrawingPolicy(null, null, false);

        final Mode mode;

        /** Multipliers for the thin, light, heavy and very heavy line weights. */
        final float[] thicknessScales;

        final boolean powerline;

        public BoxDrawingPolicy(@Nullable Mode mode, @Nullable float[] thicknessScales,
                                boolean powerline) {
            this.mode = mode == null ? Mode.SYNTHESIZE : mode;
            this.thicknessScales = thicknessScales == null || thicknessScales.length < 4
                ? BoxGeometry.DEFAULT_THICKNESS_SCALES : thicknessScales.clone();
            this.powerline = powerline;
        }

        /** Whether this cell is drawn as geometry rather than shaped as text. */
        boolean synthesizes(int codePoint) {
            return mode == Mode.SYNTHESIZE && BoxGeometry.isSynthesizable(codePoint, powerline);
        }
    }

    /**
     * Per-code-point ceilings on how many cells a private-use symbol may be drawn across, which is
     * kitty's {@code narrow_symbols}. Ranges are consulted in declaration order and the last match
     * wins, as kitty's {@code cell_cap_for_codepoint} does, so a later line can re-widen part of a
     * range an earlier one narrowed.
     */
    public static final class SymbolExpansion {

        public static final SymbolExpansion DEFAULT = new SymbolExpansion(null, null, null);

        private final int[] first;
        private final int[] last;
        private final int[] columns;

        /**
         * @param first   inclusive range starts
         * @param last    inclusive range ends, parallel to {@code first}
         * @param columns cell ceiling per range, parallel to {@code first}
         */
        public SymbolExpansion(@Nullable int[] first, @Nullable int[] last,
                               @Nullable int[] columns) {
            final int size = first == null || last == null || columns == null ? 0
                : Math.min(first.length, Math.min(last.length, columns.length));
            this.first = size == 0 ? NO_BOUNDS : Arrays.copyOf(first, size);
            this.last = size == 0 ? NO_BOUNDS : Arrays.copyOf(last, size);
            this.columns = size == 0 ? NO_BOUNDS : Arrays.copyOf(columns, size);
        }

        /** The configured ceiling for this code point, or {@link Integer#MAX_VALUE} for none. */
        int maxColumnsFor(int codePoint) {
            int cap = Integer.MAX_VALUE;
            for (int i = 0; i < first.length; i++) {
                if (codePoint >= first[i] && codePoint <= last[i]) cap = columns[i];
            }
            return cap;
        }
    }

    private static final int[] NO_BOUNDS = new int[0];

    /**
     * The most cells one private-use symbol may be drawn across, matching kitty's one cell plus
     * {@code MAX_NUM_EXTRA_GLYPHS_PUA}.
     */
    static final int MAX_SYMBOL_EXPANSION_COLUMNS = 5;

    /** The variation selector that asks for the emoji form of the character before it. */
    private static final char EMOJI_PRESENTATION = '\uFE0F';

    private static final SymbolMap[] NO_SYMBOL_MAPS = new SymbolMap[0];

    private static final Typeface[] NO_FALLBACK_TYPEFACES = new Typeface[0];

    final int mTextSize;

    final Typeface mTypeface;

    @Nullable final Typeface mBoldTypeface;

    @Nullable
    final Typeface mItalicTypeface;

    @Nullable final Typeface mBoldItalicTypeface;

    final SymbolMap[] mSymbolMaps;

    /**
     * The union of every configured range, so a code point outside all of them — every ASCII cell
     * on a normal screen — is rejected by two comparisons instead of walking the whole map list.
     * {@link Integer#MAX_VALUE} and -1 when nothing is configured, which rejects everything.
     */
    private final int mSymbolMapsFirstCodePoint;
    private final int mSymbolMapsLastCodePoint;

    /**
     * Whether the map at this index may be remembered as {@link #mLastSymbolMapIndex}. Only a map
     * no later map overlaps can be: the rule is that a later range wins, so a map some later one
     * intersects may lose the next code point that lands in it, and answering from the memo would
     * silently draw the wrong font.
     */
    private final boolean[] mSymbolMapIsExclusive;

    /**
     * The map the previous cell matched, when it was exclusive. Symbol cells cluster — a status
     * line is runs of icons from one map — so this turns the reverse scan into one range test for
     * every cell after the first.
     */
    private int mLastSymbolMapIndex = -1;

    /** The distinct faces {@link #mSymbolMaps} draw from, and the one each map draws from. */
    private final Typeface[] mSymbolFaces;
    private final int[] mSymbolMapFaceIndex;

    /** Memoized {@code hasGlyph} answers for {@link #mSymbolFaces}; null when nothing is mapped. */
    @Nullable private final SymbolGlyphCache mSymbolGlyphs;

    private final SymbolGlyphCache.Coverage mSymbolCoverage = new SymbolGlyphCache.Coverage() {
        @Override
        public boolean hasGlyph(int faceIndex, int codePoint) {
            mCoveragePaint.setTypeface(mSymbolFaces[faceIndex]);
            return mCoveragePaint.hasGlyph(new String(Character.toChars(codePoint)));
        }
    };

    /** Faces consulted, in configured order, for code points the primary face has no glyph for. */
    final Typeface[] mFallbackTypefaces;

    final LigaturePolicy mLigaturePolicy;

    final FontFeatures mFontFeatures;

    final FontVariations mFontVariations;

    final FontMetricsAdjustments mFontMetricsAdjustments;

    final BoxDrawingPolicy mBoxDrawingPolicy;

    final SymbolExpansion mSymbolExpansion;

    /**
     * Suppresses this view's cursor without touching the shared emulator state.
     *
     * <p>Every pane paints its own cursor, because {@code shouldCursorBeVisible} has no focus term
     * — sensible for one terminal, wrong for a split, where several lit cursors leave nothing to
     * say which pane the keyboard is talking to. kitty holds inactive windows at
     * {@code cursor_opacity = 0} for the same reason. Per-renderer rather than per-emulator,
     * because the emulator is shared with every other view showing the same session.
     */
    private boolean mCursorSuppressed;

    /**
     * Which visible rows changed since the last frame. Retained across frames, so a renderer starts
     * with everything dirty and stays that way until it has drawn once.
     */
    private final RowRenderCache mRowCache = new RowRenderCache();

    /**
     * The recordings the unchanged rows are replayed from. Null until the first hardware-accelerated
     * frame, and never touched below API 29 or on a software canvas.
     */
    @Nullable private TerminalRowNodes mRowNodes;

    /** How many rows the last frame had to record again, for tests and for a trace to read. */
    private int mRowsRecordedLastFrame;
    // Trace only: rows recorded again although unchanged, their drawing dropped by the renderer.
    private int mRowsLostLastFrame;
    /** How many rows the last frame re-recorded image draws for; zero when they were drawn inline. */
    private int mImageRowsRecordedLastFrame;
    private boolean mRowCacheBypassed;

    /** Colour of the curly underline under a detected URL; 0 leaves URLs unmarked. */
    private int mUrlUnderlineColor;

    /**
     * What text on the default background really stands on, opaque, or 0 while that is the
     * palette's own background ({@link #setContrastBackdrop}).
     */
    private int mContrastBackdrop;
    /** Normal and faint ink held to {@link ContrastFloor} on the current backdrop, per colour. */
    private final ContrastFloor.Memo mContrastMemo = new ContrastFloor.Memo();
    /** The floor normal text is held to; the memo and faint text's share follow it. */
    private double mContrastFloor = ContrastFloor.TEXT;

    /** The URL cells of the visible rows, refreshed each frame from the screen text. */
    private final UrlUnderlines mUrlUnderlines = new UrlUnderlines();

    private final Paint mTextPaint = new Paint();
    /**
     * Cell backgrounds. Solid and never anti-aliased, as kitty draws them: a fill covers exactly
     * the pixels whose centres fall inside its cell box, so two boxes sharing an edge partition the
     * pixels along it under any transform the frame is drawn with, and nothing of the ground under
     * the grid shows between rows. The text paint is anti-aliased for its glyphs.
     */
    private final Paint mCellFillPaint = solidFillPaint();
    /** Fills for the find overlay, kept off the text paint's per-run state; tiled the same way. */
    private final Paint mOverlayPaint = solidFillPaint();
    private Typeface mCurrentTypeface;
    /**
     * The fake-bold and skew last written to {@link #mTextPaint}. Only {@code configureFont}
     * writes either, so they stay true without invalidation; the Paint starts at false and 0.
     */
    private boolean mCurrentFakeBold;
    private boolean mCurrentFakeItalic;
    /** The last (face, axes) lookup and its answer, in front of {@link VariationCache}. */
    private Typeface mLastVariationBase;
    private String mLastVariationAxes;
    private Typeface mLastVariationResult;
    /** Paint writes {@code configureFont} made, for tests. */
    int mFontStyleWrites;

    /**
     * Memoized fallback-chain lookups; sized for this renderer's chain and never resized. Carried
     * over from the renderer this one replaces when the faces are the same, see
     * {@link #sharesFacesWith}.
     */
    private final FallbackFontResolver mFallbackResolver;

    /**
     * What a code point inside a text sizing block draws from, as {@link #blockRunEnd} compares it:
     * the same resolution a plain cell gets, as one instance so the block path allocates nothing.
     */
    private final BlockFaces mBlockFaces = new BlockFaces() {
        @Nullable
        @Override
        public Object faceOf(int codePoint, boolean bold, boolean italic) {
            final SymbolMap map = symbolMapWithGlyphFor(codePoint);
            return map != null ? map : fallbackTypefaceFor(codePoint, bold, italic);
        }

        @Override
        public boolean standsAlone(int codePoint, boolean bold, boolean italic) {
            if (mBoxDrawingPolicy.synthesizes(codePoint)) return true;
            if (symbolMapWithGlyphFor(codePoint) != null) return false;
            final Typeface fallback = fallbackTypefaceFor(codePoint, bold, italic);
            configureFont(bold, italic, null, fallback);
            mTextPaint.setTextSize(mTextSize);
            final int chars = Character.toChars(codePoint, mCodePointChars, 0);
            return !GlyphFit.fits(advanceOf(codePoint, (bold ? 1 : 0) | (italic ? 2 : 0), fallback,
                mCodePointChars, 0, chars), WcWidth.width(codePoint) * mFontWidth, mFontWidth);
        }
    };

    /** Reused to measure one code point that is not in a row's own text. */
    private final char[] mCodePointChars = new char[2];

    /** Scratch paint for coverage probes, so they cannot disturb the drawing paint's state. */
    private final Paint mCoveragePaint = new Paint();

    /**
     * Coverage probes for {@link #mFallbackResolver}, as one instance so the render loop allocates
     * nothing. The probe itself only runs on a memo miss — at most once per code point and face —
     * which is what makes the string {@link Paint#hasGlyph} needs affordable.
     */
    private final FallbackFontResolver.Coverage mCoverage = new FallbackFontResolver.Coverage() {
        @Override
        public boolean hasGlyph(int faceStyle, int faceIndex, int codePoint) {
            mCoveragePaint.setTypeface(faceIndex == FallbackFontResolver.NO_OVERRIDE
                ? primaryTypeface((faceStyle & 1) != 0, (faceStyle & 2) != 0)
                : mFallbackTypefaces[faceIndex]);
            return mCoveragePaint.hasGlyph(new String(Character.toChars(codePoint)));
        }
    };

    /**
     * Variable-font instances, keyed by base typeface and axis settings.
     *
     * <p>{@link Paint#setFontVariationSettings} instantiates a new {@link Typeface} from the axes
     * every time it is called, and the draw path used to call it — plus a second call to restore
     * the previous value — for every run whose axes differed from the last one. A config combining
     * {@code symbol_map} with {@code font_variations} alternates between symbol and text runs
     * across a line, so a full screen meant dozens of variable-font instantiations per frame:
     * measured at 73ms median frame time against 12ms with the axes removed.
     *
     * <p>The set of (face, axes) pairs a config can produce is tiny and fixed, so each instance is
     * built once and the hot path just selects a typeface. The map outlives the renderer: a text
     * size change and a font reload that keeps the same faces both build a new renderer, and each
     * used to start cold and instantiate every pair again on its first frame.</p>
     */
    private final VariationCache mVariationTypefaces;

    /**
     * The variable-font instances, as a face-then-axes lookup that allocates nothing to consult.
     *
     * <p>The face is matched by identity — a {@link Typeface} has no value equality worth using
     * here — and the axis settings by their {@link String}, which are the long-lived fields of
     * {@link FontVariations} and {@link SymbolMap}, so their hash is computed once and cached on
     * the instance. The single flat map this replaces had to build a key string per lookup, and
     * {@code configureFont} is called for every run.
     */
    static final class VariationCache {

        private final java.util.IdentityHashMap<Typeface, java.util.HashMap<String, Typeface>>
            mByFace = new java.util.IdentityHashMap<>();

        /** The instance already built for this (face, axes) pair, or null for none. */
        @Nullable
        Typeface get(Typeface base, String variations) {
            java.util.HashMap<String, Typeface> byAxes = mByFace.get(base);
            return byAxes == null ? null : byAxes.get(variations);
        }

        void put(Typeface base, String variations, Typeface instance) {
            java.util.HashMap<String, Typeface> byAxes = mByFace.get(base);
            if (byAxes == null) {
                byAxes = new java.util.HashMap<>(4);
                mByFace.put(base, byAxes);
            }
            byAxes.put(variations, instance);
        }

        /** How many base faces have an entry, for tests. */
        int faceCount() {
            return mByFace.size();
        }

        /** How many (face, axes) instances are held, for tests. */
        int size() {
            int total = 0;
            for (java.util.HashMap<String, Typeface> byAxes : mByFace.values())
                total += byAxes.size();
            return total;
        }
    }

    /**
     * The width of a single mono spaced character obtained by {@link Paint#measureText(String)} on a single 'X'.
     */
    final float mFontWidth;

    /**
     * The font line height, derived from {@link Paint.FontMetricsInt} descent-ascent.
     */
    final int mFontLineSpacing;

    /**
     * The {@link Paint#ascent()}. See http://www.fampennings.nl/maarten/android/08numgrid/font.png
     */
    private final int mFontAscent;

    /** View top content inset; intentionally independent of baseline adjustment. */
    final int mFontLineSpacingAndAscent;

    /** Distance from the configured baseline to the bottom of its cell. */
    private final int mFontBaselineDescent;

    /** Width cache for normal, bold, italic and bold-italic rendering. */
    /**
     * Advance of every ASCII character in each of the four SGR styles, measured once. Shared with
     * the renderer this one replaced or was seeded from when the size, faces and axes are the
     * same: the 508 measurements were 8.6 ms of a new pane's construction on Pong (2026-09-09).
     */
    private final float[][] mAsciiMeasures;
    /** The same for every other character, in whichever primary or fallback face draws it. */
    private final AdvanceCache mAdvances = new AdvanceCache();
    private final RectF mSixelRect = new RectF();

    /** Reused by the Unicode-placeholder image path so drawing a cell allocates nothing. */
    private final KittyImagePlaceholder mKittyPlaceholder = new KittyImagePlaceholder();
    /**
     * The row whose image node is being recorded, or -1. It is a field rather than a parameter
     * because the cell walk that reports images is shared with the software path, which has no row
     * node to record into and nothing to remember.
     */
    private int mRecordingImagesForRow = -1;
    /** The emulator {@link #mImageGenerations} asks, kept so the lookup allocates nothing. */
    @Nullable private TerminalEmulator mImageGenerationSource;
    private final RowRenderCache.ImageGenerations mImageGenerations =
        imageId -> mImageGenerationSource == null ? 0
            : mImageGenerationSource.getKittyImageGeneration(imageId);
    private final Rect mKittySourceRect = new Rect();
    private final RectF mKittyDestRect = new RectF();
    private final RectF mKittyCellRect = new RectF();
    private final Paint mKittyImagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    /** The kitty placement layer, collected once a frame and painted in its two passes. */
    private final KittyLayerPainter mKittyLayer = new KittyLayerPainter();
    private final KittyLayerPainter.CanvasTarget mKittyLayerTarget = new KittyLayerPainter.CanvasTarget();

    /** Reused when drawing curly underlines, to keep the render loop allocation free. */
    private final Path mDecorationPath = new Path();

    /** Reused when centering a symbol run in its cells, for the same reason. */
    private final Paint.FontMetrics mSymbolFontMetrics = new Paint.FontMetrics();

    /** Reused by the synthesized box-drawing pass, for the same reason. */
    private final BoxGeometry.Segments mBoxSegments = new BoxGeometry.Segments();

    /** Which columns of the row being drawn the cursor covers; reused for the same reason. */
    private final CursorSpan mCursorSpan = new CursorSpan();

    /** The frame's selection, so a cell can ask about a row other than its own; reused too. */
    private final Selection mSelection = new Selection();

    /** Reused when a text sizing block's cursor rectangle is computed, for the same reason. */
    private final float[] mBlockCursorRect = new float[4];

    /**
     * The text sizing block the cursor stood in on the last frame drawn, kept for the cursor trail,
     * which has to aim at everything the cursor covers rather than its one cell. Recorded with the
     * cursor position it was resolved at, since the trail's frame callback can run before the
     * frame that draws a move; see {@link #copyCursorBlock}. Plain ints, so a frame allocates
     * nothing for it. {@code mCursorBlockRows} is 0 when the cursor stood in no block.
     */
    private int mCursorBlockAtRow = Integer.MIN_VALUE;
    private int mCursorBlockAtColumn = Integer.MIN_VALUE;
    private int mCursorBlockRow, mCursorBlockColumn, mCursorBlockRows, mCursorBlockColumns;

    /** Which visible rows this frame has to record; grown to the visible row count and reused. */
    private boolean[] mChangedRows = new boolean[0];

    /** The selection the cached rows were last recorded against; see {@link #recordAndReplayRows}. */
    private int mCachedSelectionY1 = Integer.MIN_VALUE;
    private int mCachedSelectionY2 = Integer.MIN_VALUE;
    private int mCachedSelectionX1 = Integer.MIN_VALUE;
    private int mCachedSelectionX2 = Integer.MIN_VALUE;

    private final Path mBoxPath = new Path();

    private final RectF mBoxOval = new RectF();

    /** Stroke width of underlines and their dash lengths, all derived from the font size. */
    private final float mDecorationThickness;

    /** Underline top measured from the top of its cell after all adjustments. */
    private final float mUnderlinePositionFromTop;

    private final float mStrikethroughThickness;

    /** Strikethrough center measured from the top of its cell after all adjustments. */
    private final float mStrikethroughPositionFromTop;

    private final DashPathEffect mDottedEffect;

    private final DashPathEffect mDashedEffect;

    /** The regular face this renderer draws with (the wallpaper scenes borrow it for their glyphs). */
    public Typeface getTypeface() {
        return mTypeface;
    }

    public TerminalRenderer(int textSize, Typeface typeface, Typeface italicTypeface) {
        this(textSize, typeface, null,
            italicTypeface != null && !italicTypeface.equals(typeface) ? italicTypeface : null,
            null, NO_SYMBOL_MAPS, LigaturePolicy.NEVER, FontFeatures.NONE, FontVariations.NONE,
            FontMetricsAdjustments.NONE);
    }

    /** Construct a renderer with independent real faces; null variants use synthetic styling. */
    public TerminalRenderer(int textSize, Typeface typeface, @Nullable Typeface boldTypeface,
                            @Nullable Typeface italicTypeface,
                            @Nullable Typeface boldItalicTypeface) {
        this(textSize, typeface, boldTypeface, italicTypeface, boldItalicTypeface, NO_SYMBOL_MAPS,
            LigaturePolicy.NEVER, FontFeatures.NONE);
    }

    /** Construct a renderer with real faces and explicit per-code-point symbol fonts. */
    public TerminalRenderer(int textSize, Typeface typeface, @Nullable Typeface boldTypeface,
                            @Nullable Typeface italicTypeface,
                            @Nullable Typeface boldItalicTypeface,
                            @Nullable SymbolMap[] symbolMaps) {
        this(textSize, typeface, boldTypeface, italicTypeface, boldItalicTypeface, symbolMaps,
            LigaturePolicy.NEVER, FontFeatures.NONE);
    }

    /** Construct a renderer with explicit font maps and programming-ligature policy. */
    public TerminalRenderer(int textSize, Typeface typeface, @Nullable Typeface boldTypeface,
                            @Nullable Typeface italicTypeface,
                            @Nullable Typeface boldItalicTypeface,
                            @Nullable SymbolMap[] symbolMaps,
                            @Nullable LigaturePolicy ligaturePolicy) {
        this(textSize, typeface, boldTypeface, italicTypeface, boldItalicTypeface, symbolMaps,
            ligaturePolicy, FontFeatures.NONE);
    }

    /** Construct a renderer with explicit fonts and per-run shaping controls. */
    public TerminalRenderer(int textSize, Typeface typeface, @Nullable Typeface boldTypeface,
                            @Nullable Typeface italicTypeface,
                            @Nullable Typeface boldItalicTypeface,
                            @Nullable SymbolMap[] symbolMaps,
                            @Nullable LigaturePolicy ligaturePolicy,
                            @Nullable FontFeatures fontFeatures) {
        this(textSize, typeface, boldTypeface, italicTypeface, boldItalicTypeface, symbolMaps,
            ligaturePolicy, fontFeatures, FontVariations.NONE);
    }

    /** Construct a renderer with explicit fonts and every supported per-run shaping control. */
    public TerminalRenderer(int textSize, Typeface typeface, @Nullable Typeface boldTypeface,
                            @Nullable Typeface italicTypeface,
                            @Nullable Typeface boldItalicTypeface,
                            @Nullable SymbolMap[] symbolMaps,
                            @Nullable LigaturePolicy ligaturePolicy,
                            @Nullable FontFeatures fontFeatures,
                            @Nullable FontVariations fontVariations) {
        this(textSize, typeface, boldTypeface, italicTypeface, boldItalicTypeface, symbolMaps,
            ligaturePolicy, fontFeatures, fontVariations, FontMetricsAdjustments.NONE);
    }

    /** Construct a renderer with explicit fonts, shaping controls, and bounded metrics. */
    public TerminalRenderer(int textSize, Typeface typeface, @Nullable Typeface boldTypeface,
                            @Nullable Typeface italicTypeface,
                            @Nullable Typeface boldItalicTypeface,
                            @Nullable SymbolMap[] symbolMaps,
                            @Nullable LigaturePolicy ligaturePolicy,
                            @Nullable FontFeatures fontFeatures,
                            @Nullable FontVariations fontVariations,
                            @Nullable FontMetricsAdjustments fontMetricsAdjustments) {
        this(textSize, typeface, boldTypeface, italicTypeface, boldItalicTypeface, symbolMaps,
            ligaturePolicy, fontFeatures, fontVariations, fontMetricsAdjustments,
            BoxDrawingPolicy.DEFAULT);
    }

    /** Construct a renderer with every font, shaping, metric and box-drawing control. */
    public TerminalRenderer(int textSize, Typeface typeface, @Nullable Typeface boldTypeface,
                            @Nullable Typeface italicTypeface,
                            @Nullable Typeface boldItalicTypeface,
                            @Nullable SymbolMap[] symbolMaps,
                            @Nullable LigaturePolicy ligaturePolicy,
                            @Nullable FontFeatures fontFeatures,
                            @Nullable FontVariations fontVariations,
                            @Nullable FontMetricsAdjustments fontMetricsAdjustments,
                            @Nullable BoxDrawingPolicy boxDrawingPolicy) {
        this(textSize, typeface, boldTypeface, italicTypeface, boldItalicTypeface, symbolMaps,
            ligaturePolicy, fontFeatures, fontVariations, fontMetricsAdjustments, boxDrawingPolicy,
            NO_FALLBACK_TYPEFACES);
    }

    /**
     * Construct a renderer with every control, including the ordered fallback-face chain consulted
     * for code points the face selected for a run has no glyph of its own for.
     */
    public TerminalRenderer(int textSize, Typeface typeface, @Nullable Typeface boldTypeface,
                            @Nullable Typeface italicTypeface,
                            @Nullable Typeface boldItalicTypeface,
                            @Nullable SymbolMap[] symbolMaps,
                            @Nullable LigaturePolicy ligaturePolicy,
                            @Nullable FontFeatures fontFeatures,
                            @Nullable FontVariations fontVariations,
                            @Nullable FontMetricsAdjustments fontMetricsAdjustments,
                            @Nullable BoxDrawingPolicy boxDrawingPolicy,
                            @Nullable Typeface[] fallbackTypefaces) {
        this(textSize, typeface, boldTypeface, italicTypeface, boldItalicTypeface, symbolMaps,
            ligaturePolicy, fontFeatures, fontVariations, fontMetricsAdjustments, boxDrawingPolicy,
            fallbackTypefaces, SymbolExpansion.DEFAULT);
    }

    /**
     * Construct a renderer with every control, including the per-code-point ceilings on how far a
     * private-use symbol may spread into the blank cells after it.
     */
    public TerminalRenderer(int textSize, Typeface typeface, @Nullable Typeface boldTypeface,
                            @Nullable Typeface italicTypeface,
                            @Nullable Typeface boldItalicTypeface,
                            @Nullable SymbolMap[] symbolMaps,
                            @Nullable LigaturePolicy ligaturePolicy,
                            @Nullable FontFeatures fontFeatures,
                            @Nullable FontVariations fontVariations,
                            @Nullable FontMetricsAdjustments fontMetricsAdjustments,
                            @Nullable BoxDrawingPolicy boxDrawingPolicy,
                            @Nullable Typeface[] fallbackTypefaces,
                            @Nullable SymbolExpansion symbolExpansion) {
        this(textSize, typeface, boldTypeface, italicTypeface, boldItalicTypeface, symbolMaps,
            ligaturePolicy, fontFeatures, fontVariations, fontMetricsAdjustments, boxDrawingPolicy,
            fallbackTypefaces, symbolExpansion, null);
    }

    /**
     * As above, replacing {@code previous}. When the new renderer draws with the same faces — the
     * four primaries and the fallback chain, by identity — it inherits the variable-font instances
     * and the fallback memo already built, so a text size change or a same-font reload does not
     * spend its first frame instantiating every (face, axes) pair again. Neither cache depends on
     * the text size: an instance is a face with axes applied, and glyph coverage is a property of
     * the face. A face that changed starts both caches cold, as before.
     */
    public TerminalRenderer(int textSize, Typeface typeface, @Nullable Typeface boldTypeface,
                            @Nullable Typeface italicTypeface,
                            @Nullable Typeface boldItalicTypeface,
                            @Nullable SymbolMap[] symbolMaps,
                            @Nullable LigaturePolicy ligaturePolicy,
                            @Nullable FontFeatures fontFeatures,
                            @Nullable FontVariations fontVariations,
                            @Nullable FontMetricsAdjustments fontMetricsAdjustments,
                            @Nullable BoxDrawingPolicy boxDrawingPolicy,
                            @Nullable Typeface[] fallbackTypefaces,
                            @Nullable SymbolExpansion symbolExpansion,
                            @Nullable TerminalRenderer previous) {
        mBoxDrawingPolicy = boxDrawingPolicy == null
            ? BoxDrawingPolicy.DEFAULT : boxDrawingPolicy;
        mSymbolExpansion = symbolExpansion == null ? SymbolExpansion.DEFAULT : symbolExpansion;
        mFallbackTypefaces = fallbackTypefaces == null || fallbackTypefaces.length == 0
            ? NO_FALLBACK_TYPEFACES : fallbackTypefaces.clone();
        boolean inherit = previous != null && previous.sharesFacesWith(typeface, boldTypeface,
            italicTypeface, boldItalicTypeface, mFallbackTypefaces);
        mFallbackResolver = inherit
            ? previous.mFallbackResolver : new FallbackFontResolver(mFallbackTypefaces.length);
        mVariationTypefaces = inherit ? previous.mVariationTypefaces : new VariationCache();
        boolean inheritMeasures = inherit && previous.mTextSize == textSize
            && previous.mFontVariations.equals(fontVariations == null
                ? FontVariations.NONE : fontVariations);
        mAsciiMeasures = inheritMeasures ? previous.mAsciiMeasures : new float[4][127];
        mTextSize = textSize;
        mTypeface = typeface;
        mBoldTypeface = boldTypeface;
        mItalicTypeface = italicTypeface;
        mBoldItalicTypeface = boldItalicTypeface;
        mSymbolMaps = symbolMaps == null || symbolMaps.length == 0
            ? NO_SYMBOL_MAPS : symbolMaps.clone();
        int firstCodePoint = Integer.MAX_VALUE;
        int lastCodePoint = -1;
        for (SymbolMap map : mSymbolMaps) {
            if (map.firstCodePoint < firstCodePoint) firstCodePoint = map.firstCodePoint;
            if (map.lastCodePoint > lastCodePoint) lastCodePoint = map.lastCodePoint;
        }
        mSymbolMapsFirstCodePoint = firstCodePoint;
        mSymbolMapsLastCodePoint = lastCodePoint;
        mSymbolMapIsExclusive = new boolean[mSymbolMaps.length];
        for (int i = 0; i < mSymbolMaps.length; i++) {
            boolean overlappedByALaterMap = false;
            for (int j = i + 1; j < mSymbolMaps.length && !overlappedByALaterMap; j++) {
                overlappedByALaterMap =
                    mSymbolMaps[j].firstCodePoint <= mSymbolMaps[i].lastCodePoint
                        && mSymbolMaps[j].lastCodePoint >= mSymbolMaps[i].firstCodePoint;
            }
            mSymbolMapIsExclusive[i] = !overlappedByALaterMap;
        }
        mSymbolMapFaceIndex = new int[mSymbolMaps.length];
        List<Typeface> symbolFaces = new ArrayList<>();
        for (int i = 0; i < mSymbolMaps.length; i++) {
            int index = symbolFaces.indexOf(mSymbolMaps[i].typeface);
            if (index < 0) {
                index = symbolFaces.size();
                symbolFaces.add(mSymbolMaps[i].typeface);
            }
            mSymbolMapFaceIndex[i] = index;
        }
        mSymbolFaces = symbolFaces.toArray(new Typeface[0]);
        mSymbolGlyphs = mSymbolMaps.length == 0 ? null : new SymbolGlyphCache();
        mLigaturePolicy = ligaturePolicy == null ? LigaturePolicy.NEVER : ligaturePolicy;
        mFontFeatures = fontFeatures == null ? FontFeatures.NONE : fontFeatures;
        mFontVariations = fontVariations == null ? FontVariations.NONE : fontVariations;
        mFontMetricsAdjustments = fontMetricsAdjustments == null
            ? FontMetricsAdjustments.NONE : fontMetricsAdjustments;
        mTextPaint.setTypeface(typeface);
        mTextPaint.setAntiAlias(true);
        mTextPaint.setTextSize(textSize);
        Paint.FontMetricsInt fontMetrics = mTextPaint.getFontMetricsInt();
        mFontAscent = fontMetrics.ascent;
        int baseLineSpacing = fontMetrics.descent - mFontAscent;
        float baseWidth = mTextPaint.measureText("X");
        mFontWidth = clamp(adjustMetric(baseWidth, mFontMetricsAdjustments.cellWidth), 2f, 1000f);
        mFontLineSpacing = Math.round(clamp(
            adjustMetric(baseLineSpacing, mFontMetricsAdjustments.cellHeight), 4f, 1000f));
        float baseBaselineFromTop = -mFontAscent;
        float centeredBaseline = baseBaselineFromTop + (mFontLineSpacing - baseLineSpacing) / 2f;
        float baselineAdjustment = adjustmentDelta(baseBaselineFromTop,
            mFontMetricsAdjustments.baseline);
        float baselineFromTop = clamp(centeredBaseline - baselineAdjustment, 1f,
            mFontLineSpacing - 1f);
        float effectiveBaselineRaise = centeredBaseline - baselineFromTop;
        mFontBaselineDescent = Math.round(mFontLineSpacing - baselineFromTop);
        mFontLineSpacingAndAscent = Math.round(clamp(fontMetrics.descent
            + (mFontLineSpacing - baseLineSpacing) / 2f, 0f, mFontLineSpacing));
        if (!inheritMeasures) {
            StringBuilder sb = new StringBuilder(" ");
            for (int style = 0; style < mAsciiMeasures.length; style++) {
                configureFont((style & 1) != 0, (style & 2) != 0);
                for (int i = 0; i < mAsciiMeasures[style].length; i++) {
                    sb.setCharAt(0, (char) i);
                    mAsciiMeasures[style][i] = mTextPaint.measureText(sb, 0, 1);
                }
            }
        }
        configureFont(false, false);
        float baseDecorationThickness = Math.max(1f, textSize / 16f);
        mDecorationThickness = clamp(adjustMetric(baseDecorationThickness,
            mFontMetricsAdjustments.underlineThickness), 0.5f, mFontLineSpacing / 3f);
        float baseUnderlinePosition = baseBaselineFromTop + fontMetrics.descent * 0.4f;
        mUnderlinePositionFromTop = adjustMetric(baseUnderlinePosition,
            mFontMetricsAdjustments.underlinePosition)
            + (mFontLineSpacing - baseLineSpacing) / 2f - effectiveBaselineRaise;
        mStrikethroughThickness = clamp(adjustMetric(baseDecorationThickness,
            mFontMetricsAdjustments.strikethroughThickness), 0.5f, mFontLineSpacing / 3f);
        float baseStrikethroughPosition = baseBaselineFromTop + mFontAscent / 3f;
        mStrikethroughPositionFromTop = adjustMetric(baseStrikethroughPosition,
            mFontMetricsAdjustments.strikethroughPosition)
            + (mFontLineSpacing - baseLineSpacing) / 2f - effectiveBaselineRaise;
        mDottedEffect = new DashPathEffect(new float[]{mDecorationThickness, mDecorationThickness * 2f}, 0f);
        mDashedEffect = new DashPathEffect(new float[]{mDecorationThickness * 4f, mDecorationThickness * 3f}, 0f);
    }

    /** True when a renderer built on these faces can inherit this one's caches. */
    private boolean sharesFacesWith(Typeface typeface, @Nullable Typeface boldTypeface,
                                    @Nullable Typeface italicTypeface,
                                    @Nullable Typeface boldItalicTypeface,
                                    @NonNull Typeface[] fallbackTypefaces) {
        if (mTypeface != typeface || mBoldTypeface != boldTypeface
            || mItalicTypeface != italicTypeface || mBoldItalicTypeface != boldItalicTypeface
            || mFallbackTypefaces.length != fallbackTypefaces.length)
            return false;
        for (int i = 0; i < fallbackTypefaces.length; i++) {
            if (mFallbackTypefaces[i] != fallbackTypefaces[i]) return false;
        }
        return true;
    }

    /** The variable-font instance cache, for tests that check it survives a rebuild. */
    VariationCache variationTypefaceCache() {
        return mVariationTypefaces;
    }

    /** The fallback memo, for tests that check it survives a rebuild. */
    FallbackFontResolver fallbackResolver() {
        return mFallbackResolver;
    }

    /**
     * While set, every row is drawn directly even on a hardware canvas. A recording made through
     * the row cache would hold references to the live row nodes and follow their next re-record;
     * a frozen copy of the pane — the split reveal's snapshot — needs the glyphs themselves.
     */
    public void setRowCacheBypassed(boolean bypassed) {
        mRowCacheBypassed = bypassed;
    }

    /**
     * Mark every plain-text URL on screen with a curly underline in {@code color}, so a tap target
     * is visible before it is tapped — touch has no hover. Zero turns the marks off.
     */
    public void setUrlUnderlineColor(int color) {
        if (mUrlUnderlineColor == color) return;
        mUrlUnderlineColor = color;
        mRowCache.invalidate();
    }

    public int getUrlUnderlineColor() {
        return mUrlUnderlineColor;
    }

    /**
     * Tell the renderer what text on the default background really stands on — a translucent pane
     * over the wallpaper shows the wallpaper through its tint — so that text is held to
     * {@link ContrastFloor} against it. Zero (or any transparent colour) means the palette's own
     * background, which is what an opaque pane stands on. Text on a cell background of its own is
     * left alone: it stands on that colour, which the program chose.
     *
     * <p>Set when the backdrop is measured anew, never per frame: a change re-records every row,
     * so one under {@link ContrastFloor#BACKDROP_TOLERANCE} of the applied backdrop is ignored and
     * the applied one stays, letting a slow drift accumulate until it crosses and re-records
     * once.</p>
     */
    public void setContrastBackdrop(int color) {
        final int backdrop = (color >>> 24) == 0 ? 0 : color | 0xFF000000;
        if (ContrastFloor.sameBackdrop(mContrastBackdrop, backdrop)) return;
        mContrastBackdrop = backdrop;
    }

    public int getContrastBackdrop() {
        return mContrastBackdrop;
    }

    /**
     * The contrast normal text is held to, from the user's Terminal contrast level; faint text is
     * held proportionally lower. Zero or less means {@link ContrastFloor#TEXT}. Set on change
     * only, never per frame: a change re-records every row.
     */
    public void setContrastFloor(double floor) {
        final double text = floor > 0d ? floor : ContrastFloor.TEXT;
        if (mContrastFloor == text) return;
        mContrastFloor = text;
        mContrastMemo.setTextFloor(text);
    }

    public double getContrastFloor() {
        return mContrastFloor;
    }

    private boolean mContrastHeldPale;
    /** The contrast {@link #mRowNodes} were recorded with ({@link #recordAndReplayRows}). */
    private int mRecordedContrastBackdrop;
    private double mRecordedContrastFloor = Double.NaN;
    private boolean mRecordedContrastHeldPale;

    /**
     * Whether text on the default background is held pale ({@link ContrastFloor#atLeastPale}):
     * the theme decided pale ink whatever the backdrop's brightness voted, so the floor only ever
     * lightens it. Set on change only: a change re-records every row.
     */
    public void setContrastHeldPale(boolean heldPale) {
        if (mContrastHeldPale == heldPale) return;
        mContrastHeldPale = heldPale;
        mContrastMemo.setHeldPale(heldPale);
    }

    public boolean isContrastHeldPale() {
        return mContrastHeldPale;
    }

    /**
     * The colour faint ink on a cell whose resolved background is {@code backColor} stands on: the
     * cell's own where the program chose one, else the backdrop the floor is measured against.
     */
    private int dimGround(int backColor, int defaultBackColor) {
        if (backColor != defaultBackColor) return backColor;
        return mContrastBackdrop != 0 ? mContrastBackdrop : defaultBackColor;
    }

    /**
     * The ink a glyph is drawn in: {@code foreColor} — made faint for {@code dim} — held to its
     * contrast floor where it stands on the default background {@code defaultBackColor}. Text in
     * the default background's own colour was hidden on purpose and stays so; text on a cell
     * background of its own is the program's choice and is only made faint.
     */
    int legibleInk(int foreColor, int backColor, int defaultBackColor, boolean dim) {
        if (backColor != defaultBackColor
            || (foreColor | 0xFF000000) == (defaultBackColor | 0xFF000000)) {
            return dim ? ContrastFloor.dim(foreColor, backColor) : foreColor;
        }
        mContrastMemo.setBackdrop(mContrastBackdrop != 0 ? mContrastBackdrop : defaultBackColor);
        return dim ? mContrastMemo.dimText(foreColor) : mContrastMemo.text(foreColor);
    }

    /**
     * Whether a run is only seam glyphs — box drawing, block elements, braille, sextants and the
     * Powerline separators — whose colour has to match the cell beside them rather than read as
     * text, so the contrast floor leaves them their own.
     */
    static boolean isSeamRun(char[] text, int start, int length) {
        if (length <= 0) return false;
        final int end = start + length;
        for (int i = start; i < end; ) {
            final int codePoint = Character.codePointAt(text, i, end);
            if (!BoxGeometry.isSynthesizable(codePoint, true)
                && !(codePoint >= 0xE0B0 && codePoint <= 0xE0D7) && codePoint != ' ') {
                return false;
            }
            i += Character.charCount(codePoint);
        }
        return true;
    }

    /** The ASCII advance table, for tests that check when a rebuild shares it. */
    float[][] asciiMeasures() {
        return mAsciiMeasures;
    }

    static float adjustMetric(float original, @Nullable MetricAdjustment adjustment) {
        if (adjustment == null) return original;
        return adjustment.percent ? original * adjustment.value / 100f : original + adjustment.value;
    }

    private static float adjustmentDelta(float original, @Nullable MetricAdjustment adjustment) {
        return adjustMetric(original, adjustment) - original;
    }

    private static float clamp(float value, float minimum, float maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    /**
     * Render the terminal to a canvas with at a specified row scroll, and an optional rectangular selection.
     */
    public final void render(TerminalEmulator mEmulator, Canvas canvas, int topRow, int selectionY1, int selectionY2, int selectionX1, int selectionX2, boolean transparentBackground, int transparentOverlayColor, float horizontalOffset) {
        render(mEmulator, canvas, topRow, selectionY1, selectionY2, selectionX1, selectionX2,
            transparentBackground, transparentOverlayColor, horizontalOffset, 0);
    }

    /**
     * As {@link #render}, but drawing extraRows rows past the bottom of the screen. Used when the
     * canvas is translated by a fraction of a row for smooth scrolling, where the row scrolling in
     * from below is partially visible.
     */
    public final void render(TerminalEmulator mEmulator, Canvas canvas, int topRow, int selectionY1, int selectionY2, int selectionX1, int selectionX2, boolean transparentBackground, int transparentOverlayColor, float horizontalOffset, int extraRows) {
        Trace.beginSection("Terminal.render");
        try {
            renderRows(mEmulator, canvas, topRow, selectionY1, selectionY2, selectionX1, selectionX2,
                transparentBackground, transparentOverlayColor, horizontalOffset, extraRows);
        } finally {
            Trace.endSection();
        }
        com.termux.terminal.LatencyProbe.rendered();
    }

    /**
     * The ground a frame is drawn on, laid over whatever the canvas's clip lets through: the
     * foreground under reverse video, the pane's overlay on a transparent frame, otherwise nothing.
     * {@link #render} lays it itself; a view that narrows the clip before rendering lays it first
     * over the whole of itself, so the ground does not stop at the clip.
     */
    final void clearFrame(TerminalEmulator emulator, Canvas canvas, boolean transparentBackground,
                          int transparentOverlayColor) {
        if (emulator.isReverseVideo()) {
            canvas.drawColor(emulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_FOREGROUND],
                PorterDuff.Mode.SRC);
        } else if (transparentBackground) {
            canvas.drawColor(transparentOverlayColor, PorterDuff.Mode.SRC);
        }
    }

    private boolean[] changedRowsBuffer(int visibleRows) {
        if (mChangedRows.length < visibleRows) mChangedRows = new boolean[visibleRows];
        return mChangedRows;
    }

    /**
     * The whole frame's selection, in the stream form the rest of the view works in: from
     * ({@code x1}, {@code y1}) to ({@code x2}, {@code y2}) inclusive. Held whole rather than cut
     * into a per-row pair because a cell of a text sizing block is selected when its <em>anchor
     * cell</em> is, and the anchor sits on another row.
     */
    private static final class Selection {
        int y1 = -1;
        int y2 = -1;
        int x1 = -1;
        int x2 = -1;

        void set(int selectionY1, int selectionY2, int selectionX1, int selectionX2) {
            y1 = selectionY1;
            y2 = selectionY2;
            x1 = selectionX1;
            x2 = selectionX2;
        }

        /** Whether the cell at this row and column is drawn selected. */
        boolean covers(TerminalRow line, int row, int column) {
            return TextBlockGeometry.cellSelected(line, row, column, y1, y2, x1, x2);
        }

        /** Whether a block anchored at this cell is selected, and so drawn inverted. */
        boolean coversAnchor(int row, int column) {
            return TextBlockGeometry.selectionCovers(row, column, y1, y2, x1, x2);
        }
    }

    /**
     * How far the cursor reaches across one row. Over a plain cell that is the one column it
     * stands on; over a cell of a text sizing block it is the block's full width, on every row the
     * block covers, because D2 grows the cursor to the whole block.
     */
    private static final class CursorSpan {
        /** The first column covered, or -1 when the cursor is not drawn on this row at all. */
        int column = -1;
        /** How many columns are covered; one outside a block. */
        int columns = 1;
        /** Whether this is the last row covered — the row an underline cursor is drawn on. */
        boolean lastRow = true;
    }

    /**
     * Work out which part of one row the cursor covers. A cursor inside a block reaches every row
     * of it, so a row that does not hold the cursor itself can still have to paint it.
     */
    private static void cursorSpanFor(CursorSpan out,
                                      @Nullable TerminalBuffer.TextBlock cursorBlock, int row,
                                      int cursorRow, int cursorCol, boolean cursorVisible) {
        if (cursorBlock != null) {
            final boolean covered = row >= cursorBlock.row
                && row < cursorBlock.row + cursorBlock.rows;
            out.column = covered ? cursorBlock.column : -1;
            out.columns = covered ? cursorBlock.columns : 1;
            out.lastRow = covered && row == cursorBlock.row + cursorBlock.rows - 1;
            return;
        }
        out.column = (row == cursorRow && cursorVisible) ? cursorCol : -1;
        out.columns = 1;
        out.lastRow = true;
    }

    private void renderRows(TerminalEmulator mEmulator, Canvas canvas, int topRow, int selectionY1, int selectionY2, int selectionX1, int selectionX2, boolean transparentBackground, int transparentOverlayColor, float horizontalOffset, int extraRows) {
        final boolean boldWithBright = mEmulator.isBoldWithBright();
        final boolean reverseVideo = mEmulator.isReverseVideo();
        final int endRow = Math.min(topRow + mEmulator.mRows + extraRows, mEmulator.mRows);
        final int columns = mEmulator.mColumns;
        final int cursorCol = mEmulator.getCursorCol();
        final int cursorRow = mEmulator.getCursorRow();
        final boolean cursorVisible = mEmulator.shouldCursorBeVisible() && !mCursorSuppressed;
        final TerminalContent screen = mEmulator.getContent();
        final int[] palette = mEmulator.mColors.mCurrentColors;
        final int cursorShape = mEmulator.getCursorStyle();
        mEmulator.setCellSize((int) mFontWidth, (int) mFontLineSpacing);
        Trace.beginSection("Terminal.urls");
        mUrlUnderlines.prepare(screen, topRow, endRow, columns, mEmulator.mRows, mUrlUnderlineColor != 0);
        Trace.endSection();
        Trace.beginSection("Terminal.kitty");
        mKittyLayer.collect(mEmulator, topRow, Math.max(0, endRow - topRow));
        Trace.endSection();
        clearFrame(mEmulator, canvas, transparentBackground, transparentOverlayColor);
        // D2: a cursor standing anywhere inside a text sizing block covers the whole block, so the
        // block is resolved once per frame and every row it reaches is told about it. A focused
        // pane resolves it even while its cursor blinks off or is hidden, so the trail aiming at
        // it keeps one target through a blink or a redraw that hides the cursor.
        final TerminalBuffer.TextBlock cursorBlock;
        if (mCursorSuppressed) {
            mCursorBlockAtRow = Integer.MIN_VALUE;
            mCursorBlockAtColumn = Integer.MIN_VALUE;
            cursorBlock = null;
        } else {
            final TerminalBuffer.TextBlock standingIn = screen.textBlockAt(cursorCol, cursorRow);
            recordCursorBlock(cursorRow, cursorCol, standingIn);
            cursorBlock = cursorVisible ? standingIn : null;
        }
        if (drawRowsThroughNodes(mEmulator, canvas, screen, palette, topRow, endRow, columns,
            cursorRow, cursorCol, cursorVisible, cursorBlock, cursorShape, selectionY1, selectionY2,
            selectionX1, selectionX2, boldWithBright, reverseVideo, transparentBackground,
            transparentOverlayColor, horizontalOffset, extraRows)) {
            drawExtraCursors(mEmulator, canvas, screen, palette, topRow, endRow, boldWithBright, reverseVideo, horizontalOffset);
            return;
        }
        mRowsRecordedLastFrame = Math.max(0, endRow - topRow);
        mImageRowsRecordedLastFrame = 0;
        final CursorSpan span = mCursorSpan;
        final Selection selection = mSelection;
        selection.set(selectionY1, selectionY2, selectionX1, selectionX2);
        float heightOffset = mFontLineSpacingAndAscent;
        // Backgrounds and the cursor block for every row are painted before any glyph, so a glyph
        // whose ink overhangs its cells — Nerd Font symbols routinely do — lands on top of a
        // neighbouring cell's fill instead of being clipped by it. Cell backgrounds are exactly
        // cell-aligned on screen (the per-run scale matrix cancels out for rectangles), so this
        // pass needs no font configuration or shaping.
        paintKittyLayerBelowBackgrounds(canvas, topRow, horizontalOffset);
        for (int row = topRow; row < endRow; row++) {
            heightOffset += mFontLineSpacing;
            cursorSpanFor(span, cursorBlock, row, cursorRow, cursorCol, cursorVisible);
            TerminalRow lineObject = screen.row(row);
            drawRowBackgroundAndCursor(canvas, lineObject, palette, heightOffset, columns,
                span.column, span.columns, span.lastRow,
                cursorShape, selection, row, boldWithBright, reverseVideo, horizontalOffset,
                palette[TextStyle.COLOR_INDEX_CURSOR]);
        }
        paintKittyLayer(canvas, true, topRow, horizontalOffset);
        heightOffset = mFontLineSpacingAndAscent;
        for (int row = topRow; row < endRow; row++) {
            heightOffset += mFontLineSpacing;
            cursorSpanFor(span, cursorBlock, row, cursorRow, cursorCol, cursorVisible);
            int selx1 = -1, selx2 = -1;
            if (row >= selectionY1 && row <= selectionY2) {
                if (row == selectionY1)
                    selx1 = selectionX1;
                selx2 = (row == selectionY2) ? selectionX2 : mEmulator.mColumns;
            }
            TerminalRow lineObject = screen.row(row);
            drawRowGlyphs(mEmulator, canvas, lineObject, palette, heightOffset, columns,
                span.column, span.columns,
                cursorVisible, cursorShape, selx1, selx2, boldWithBright, reverseVideo,
                horizontalOffset, false, mUrlUnderlines.segmentsFor(row - topRow));
            drawRowTextBlocks(canvas, screen, lineObject, palette, heightOffset, row, topRow,
                columns, span.column, span.columns, cursorShape, selection, boldWithBright,
                reverseVideo, horizontalOffset);
        }
        paintKittyLayer(canvas, false, topRow, horizontalOffset);
        drawExtraCursors(mEmulator, canvas, screen, palette, topRow, endRow, boldWithBright, reverseVideo, horizontalOffset);
    }

    /**
     * One pass of the kitty placement layer, straight onto the canvas. It is never recorded into a
     * row node: a placement moves without any cell moving, so it is simply drawn fresh each frame
     * from where it is now — a handful of bitmap draws, with nothing to go stale.
     */
    private void paintKittyLayer(Canvas canvas, boolean underText, int topRow, float horizontalOffset) {
        if (mKittyLayer.isEmpty()) return;
        Trace.beginSection("Kitty.draw");
        try {
            mKittyLayer.paint(mKittyLayerTarget.into(canvas), underText, topRow, mFontWidth,
                mFontLineSpacing, mFontLineSpacingAndAscent, horizontalOffset);
        } finally {
            Trace.endSection();
        }
        mKittyLayerTarget.into(null);
    }

    /**
     * The kitty layer under the cell backgrounds (the Ghostty core names it; the Java core puts
     * nothing there), over the pane's own background.
     */
    private void paintKittyLayerBelowBackgrounds(Canvas canvas, int topRow, float horizontalOffset) {
        if (mKittyLayer.isEmpty()) return;
        Trace.beginSection("Kitty.draw");
        try {
            mKittyLayer.paintLayer(mKittyLayerTarget.into(canvas), KittyPlacement.LAYER_BELOW_BACKGROUND, topRow,
                mFontWidth, mFontLineSpacing, mFontLineSpacingAndAscent, horizontalOffset);
        } finally {
            Trace.endSection();
        }
        mKittyLayerTarget.into(null);
    }

    /**
     * Replay the visible rows from their recordings, re-recording only the ones that moved.
     *
     * <p>Returns false — and draws nothing — whenever the caller must fall back to drawing the rows
     * straight onto the canvas: below API 29 there is no public {@link android.graphics.RenderNode},
     * and a software canvas cannot replay one. That fallback is the code this fork has always run,
     * unchanged.
     *
     * <p>The three passes are kept apart exactly as the direct path keeps them: every row's
     * backgrounds and cursor block first, then every row's glyphs, then every row's images, so
     * overhanging ink is never covered by the next row's fill and an image still lands over the
     * cells it covers. Each node spans the whole view and is recorded as the first row would be,
     * then moved down to its own row by a whole number of line heights, so it lands on exactly the
     * pixels the direct path draws it on: nothing about where a row lands, how its cell edges snap,
     * or how far its glyphs may reach depends on which path drew it.
     */
    private boolean drawRowsThroughNodes(TerminalEmulator mEmulator, Canvas canvas,
                                         TerminalContent screen, int[] palette, int topRow,
                                         int endRow, int columns, int cursorRow, int cursorCol,
                                         boolean cursorVisible,
                                         @Nullable TerminalBuffer.TextBlock cursorBlock,
                                         int cursorShape, int selectionY1,
                                         int selectionY2, int selectionX1, int selectionX2,
                                         boolean boldWithBright, boolean reverseVideo,
                                         boolean transparentBackground, int transparentOverlayColor,
                                         float horizontalOffset, int extraRows) {
        if (mRowCacheBypassed
            || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q
            || !canvas.isHardwareAccelerated()
            || !(canvas instanceof android.graphics.RecordingCanvas))
            return false;
        final int viewWidth = canvas.getWidth();
        final int viewHeight = canvas.getHeight();
        final int visibleRows = endRow - topRow;
        if (viewWidth <= 0 || viewHeight <= 0 || visibleRows <= 0) return false;
        Trace.beginSection("Terminal.nodes");
        try {
        recordAndReplayRows((android.graphics.RecordingCanvas) canvas, mEmulator, screen, palette,
            topRow, endRow, columns, cursorRow, cursorCol, cursorVisible, cursorBlock, cursorShape,
            selectionY1, selectionY2, selectionX1, selectionX2, boldWithBright, reverseVideo,
            transparentBackground, transparentOverlayColor, horizontalOffset, extraRows, viewWidth,
            viewHeight, visibleRows);
        } finally {
            Trace.endSection();
        }
        if (Trace.isEnabled()) {
            Trace.beginSection("Terminal.recorded " + mRowsRecordedLastFrame + "/" + visibleRows
                + " lost " + mRowsLostLastFrame);
            Trace.endSection();
        }
        return true;
    }

    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.Q)
    private void recordAndReplayRows(android.graphics.RecordingCanvas canvas,
                                     TerminalEmulator mEmulator, TerminalContent screen,
                                     int[] palette, int topRow, int endRow, int columns,
                                     int cursorRow, int cursorCol, boolean cursorVisible,
                                     @Nullable TerminalBuffer.TextBlock cursorBlock,
                                     int cursorShape, int selectionY1, int selectionY2,
                                     int selectionX1, int selectionX2, boolean boldWithBright,
                                     boolean reverseVideo, boolean transparentBackground,
                                     int transparentOverlayColor, float horizontalOffset,
                                     int extraRows, int viewWidth, int viewHeight,
                                     int visibleRows) {
        if (mRowNodes == null) {
            mRowNodes = new TerminalRowNodes();
            mRowCache.invalidate();
        }
        // The contrast the rows were recorded with: a change re-records them, here at the frame
        // rather than when it is set, so one handed away and back before the pane next draws (a
        // crossing to Home and back, out of sight) re-records nothing.
        if (mRecordedContrastBackdrop != mContrastBackdrop || mRecordedContrastFloor != mContrastFloor
            || mRecordedContrastHeldPale != mContrastHeldPale) {
            mRecordedContrastBackdrop = mContrastBackdrop;
            mRecordedContrastFloor = mContrastFloor;
            mRecordedContrastHeldPale = mContrastHeldPale;
            Trace.beginSection("Terminal.contrastInvalidate");
            mRowCache.invalidate();
            Trace.endSection();
        }
        final TerminalRowNodes nodes = mRowNodes;
        mRowCache.beginFrame(mEmulator, mEmulator.mRows, columns, topRow, extraRows,
            horizontalOffset, transparentBackground, transparentOverlayColor, reverseVideo,
            boldWithBright, palette, viewWidth, viewHeight, visibleRows);
        // Sizing the nodes after the cache, so a pane that lost rows drops their recordings here.
        // Which slot each row replays is the cache's answer (nodeOf): a row whose text scrolled,
        // or whose top row moved, takes the slot of the row it came from and keeps its recording.
        nodes.resize(visibleRows);
        final int cursorColor = palette[TextStyle.COLOR_INDEX_CURSOR];
        final long placementGeneration = mEmulator.getKittyPlacementGeneration();
        mImageGenerationSource = mEmulator;
        int recorded = 0;
        mRowsLostLastFrame = 0;
        int imageRowsRecorded = 0;
        final CursorSpan span = mCursorSpan;
        final Selection selection = mSelection;
        selection.set(selectionY1, selectionY2, selectionX1, selectionX2);
        // D4 B: the rows a block spans are one cached node, so every row is compared before any is
        // recorded — a change in a row under a block has to re-record the row that draws it.
        final boolean[] changedRows = changedRowsBuffer(visibleRows);
        // A block's cells are filled from its anchor cell, which the selection may reach without
        // touching the row the cell is on — and the anchor can even be above the top of the pane.
        // So a row carrying a block is compared against the whole selection, not its own slice.
        final boolean selectionMoved = mCachedSelectionY1 != selectionY1
            || mCachedSelectionY2 != selectionY2 || mCachedSelectionX1 != selectionX1
            || mCachedSelectionX2 != selectionX2;
        mCachedSelectionY1 = selectionY1;
        mCachedSelectionY2 = selectionY2;
        mCachedSelectionX1 = selectionX1;
        mCachedSelectionX2 = selectionX2;
        for (int index = 0; index < visibleRows; index++) {
            final int row = topRow + index;
            cursorSpanFor(span, cursorBlock, row, cursorRow, cursorCol, cursorVisible);
            int selx1 = -1, selx2 = -1;
            if (row >= selectionY1 && row <= selectionY2) {
                if (row == selectionY1)
                    selx1 = selectionX1;
                selx2 = (row == selectionY2) ? selectionX2 : columns;
            }
            final TerminalRow lineObject = screen.row(row);
            changedRows[index] = mRowCache.rowChanged(index, lineObject, columns, span.column,
                span.columns, span.lastRow, cursorShape, cursorColor, selx1, selx2,
                mUrlUnderlines.keyFor(index))
                || (selectionMoved && lineObject.hasTextSizes());
        }
        // Rows whose text scrolled here from another row take that row's recording instead.
        mRowCache.settleRows(changedRows);
        mRowCache.spreadTextBlockGroups(changedRows);
        for (int index = 0; index < visibleRows; index++) {
            final int row = topRow + index;
            cursorSpanFor(span, cursorBlock, row, cursorRow, cursorCol, cursorVisible);
            final int cursorX = span.column;
            int selx1 = -1, selx2 = -1;
            if (row >= selectionY1 && row <= selectionY2) {
                if (row == selectionY1)
                    selx1 = selectionX1;
                selx2 = (row == selectionY2) ? selectionX2 : columns;
            }
            final TerminalRow lineObject = screen.row(row);
            final boolean changed = changedRows[index];
            final boolean carriesAnImage = mRowCache.rowCarriesAnImage(index);
            final int slot = mRowCache.nodeOf(index);
            final android.graphics.RenderNode background = nodes.background(slot);
            final android.graphics.RenderNode glyphs = nodes.glyphs(slot);
            final android.graphics.RenderNode images = nodes.images(slot);
            background.setPosition(0, 0, viewWidth, viewHeight);
            glyphs.setPosition(0, 0, viewWidth, viewHeight);
            images.setPosition(0, 0, viewWidth, viewHeight);
            // Symbol expansion and glyph overhang both reach past the cells they were measured
            // for, and the canvas the node is replayed into already carries the pane's own clip.
            background.setClipToBounds(false);
            glyphs.setClipToBounds(false);
            images.setClipToBounds(false);
            // Each row is recorded as if it were the first and moved to its index when drawn, so
            // after a scroll a row still on screen replays its recording at its new place.
            final float rowTop = index * (float) mFontLineSpacing;
            background.setTranslationY(rowTop);
            glyphs.setTranslationY(rowTop);
            images.setTranslationY(rowTop);
            final float heightOffset = mFontLineSpacingAndAscent + mFontLineSpacing;
            if (carriesAnImage) {
                // The pixels a placeholder or a bitmap cell draws from are replaced without any
                // input the cache compares moving, so this node is re-recorded whenever the
                // emulator says those pixels moved — a cell walk and a drawBitmap each, no shaping
                // and no measuring. An animation flips frames far more slowly than the display
                // draws them, so most frames of an animating row answer no here and replay both
                // nodes. The glyph node above it keeps its recording either way.
                if (changed || !images.hasDisplayList()
                    || mRowCache.rowImagesMoved(index, placementGeneration, mImageGenerations)) {
                    mRowCache.beginRowImages(index, placementGeneration);
                    mRecordingImagesForRow = index;
                    Canvas imagesInto = images.beginRecording(viewWidth, viewHeight);
                    try {
                        drawRowImages(mEmulator, imagesInto, lineObject, palette, heightOffset,
                            columns, cursorX, cursorVisible, cursorShape, horizontalOffset);
                    } finally {
                        images.endRecording();
                        mRecordingImagesForRow = -1;
                    }
                    imageRowsRecorded++;
                }
            } else if (images.hasDisplayList()) {
                // The frame a row stops carrying an image is the last one it costs anything.
                images.discardDisplayList();
            }
            if (!changed && background.hasDisplayList() && glyphs.hasDisplayList()) continue;
            if (!changed) mRowsLostLastFrame++;
            Canvas into = background.beginRecording(viewWidth, viewHeight);
            try {
                drawRowBackgroundAndCursor(into, lineObject, palette, heightOffset, columns,
                    cursorX, span.columns, span.lastRow, cursorShape, selection, row,
                    boldWithBright, reverseVideo, horizontalOffset, cursorColor);
            } finally {
                background.endRecording();
            }
            into = glyphs.beginRecording(viewWidth, viewHeight);
            try {
                drawRowGlyphs(mEmulator, into, lineObject, palette, heightOffset, columns, cursorX,
                    span.columns, cursorVisible, cursorShape, selx1, selx2, boldWithBright,
                    reverseVideo, horizontalOffset, true, mUrlUnderlines.segmentsFor(index));
                // The block a row heads reaches down over the rows beneath it. Nodes are never
                // clipped to their row and are moved whole to it, so the tall layer D4 asks for is
                // this one node — which is why the whole group was dirtied above.
                drawRowTextBlocks(into, screen, lineObject, palette, heightOffset, row, topRow,
                    columns, cursorX, span.columns, cursorShape, selection, boldWithBright,
                    reverseVideo, horizontalOffset);
            } finally {
                glyphs.endRecording();
            }
            recorded++;
        }
        paintKittyLayerBelowBackgrounds(canvas, topRow, horizontalOffset);
        for (int index = 0; index < visibleRows; index++)
            canvas.drawRenderNode(nodes.background(mRowCache.nodeOf(index)));
        paintKittyLayer(canvas, true, topRow, horizontalOffset);
        for (int index = 0; index < visibleRows; index++)
            canvas.drawRenderNode(nodes.glyphs(mRowCache.nodeOf(index)));
        // Images last, over the cells the glyph pass deliberately left blank, which is the order
        // kitty paints in. Only a row that carries one holds a display list here.
        for (int index = 0; index < visibleRows; index++) {
            final android.graphics.RenderNode images = nodes.images(mRowCache.nodeOf(index));
            if (images.hasDisplayList()) canvas.drawRenderNode(images);
        }
        paintKittyLayer(canvas, false, topRow, horizontalOffset);
        mRowsRecordedLastFrame = recorded;
        mImageRowsRecordedLastFrame = imageRowsRecorded;
    }

    /**
     * Draw one row's glyphs, decorations, synthesized geometry and images, in the run segmentation
     * the whole loop shares. The row's cell backgrounds and its cursor block were laid down by an
     * earlier pass over every row, so nothing here paints a fill.
     *
     * @param imagesRecordedSeparately when set, image cells are left to {@link #drawRowImages} and
     *     this pass only flushes the run to their left and steps over them — the cells still end up
     *     blank, exactly as they are when the image is drawn here, and the image is drawn over them
     *     from the row's own node afterwards. The direct path (software canvas, or a bypassed row
     *     cache) passes false and draws everything inline in one walk.
     */
    private void drawRowGlyphs(TerminalEmulator mEmulator, Canvas canvas, TerminalRow lineObject,
                               int[] palette, float heightOffset, int columns, int cursorX,
                               int cursorColumns,
                               boolean cursorVisible, int cursorShape, int selx1, int selx2,
                               boolean boldWithBright, boolean reverseVideo,
                               float horizontalOffset, boolean imagesRecordedSeparately,
                               @Nullable int[] urlSegments) {
        final char[] line = lineObject.mText;
        final int charsUsedInLine = lineObject.getSpaceUsed();
        long lastRunStyle = 0;
        boolean lastRunInsideCursor = false;
        boolean lastRunInsideSelection = false;
        int lastRunStartColumn = -1;
        int lastRunStartIndex = 0;
        boolean lastRunFontWidthMismatch = false;
        // The advance and cells every character of the run shares when they all miss the grid by
        // the same amount and are corrected in one draw; zero for a run that needs none.
        float lastRunSharedAdvance = 0f;
        int lastRunSharedColumns = 0;
        int lastRunDecorationColor = TextStyle.DECORATION_COLOR_DEFAULT;
        int lastRunHyperlinkId = 0;
        Typeface lastRunSymbolTypeface = null;
        Typeface lastRunFallbackTypeface = null;
        // The settings the run's matched symbol map resolved to; null outside a symbol run.
        String lastRunSymbolFeatures = null;
        String lastRunSymbolVariations = null;
        // Raised by the cells that flush the run to their left and paint themselves — image,
        // placeholder, synthesized glyph, expanded symbol — so the next iteration starts a
        // fresh run at the cell after them.
        boolean startFreshRun = false;
        int currentCharIndex = 0;
        float measuredWidthForRun = 0.f;
        // Both live in side tables on the row rather than in the style long, so they are only
        // consulted for the rows that have them.
        final boolean rowHasDecorationColors = lineObject.hasDecorationColors();
        final boolean rowHasHyperlinks = lineObject.hasHyperlinks();
        // Same reasoning again for the text sizing records: only a row that carries a block pays.
        final boolean rowHasTextSizes = lineObject.hasTextSizes();
        KittyUnicodePlaceholder.Cell previousPlaceholder = null;
        int previousPlaceholderColumn = -2;
        for (int column = 0; column < columns; ) {
            if (startFreshRun) {
                measuredWidthForRun = 0.f;
                lastRunStyle = 0;
                lastRunInsideCursor = false;
                lastRunInsideSelection = false;
                lastRunStartColumn = column;
                lastRunStartIndex = currentCharIndex;
                lastRunFontWidthMismatch = false;
                lastRunSharedAdvance = 0f;
                lastRunSharedColumns = 0;
                lastRunDecorationColor = TextStyle.DECORATION_COLOR_DEFAULT;
                lastRunHyperlinkId = 0;
                lastRunSymbolTypeface = null;
                lastRunFallbackTypeface = null;
                lastRunSymbolFeatures = null;
                lastRunSymbolVariations = null;
                startFreshRun = false;
            }
            final char charAtIndex = line[currentCharIndex];
            final boolean charIsHighsurrogate = Character.isHighSurrogate(charAtIndex);
            final int charsForCodePoint = charIsHighsurrogate ? 2 : 1;
            final int codePoint = charIsHighsurrogate ? Character.toCodePoint(charAtIndex, line[currentCharIndex + 1]) : charAtIndex;
            final long style = lineObject.getStyle(column);
            final int decorationColor = rowHasDecorationColors ? lineObject.getDecorationColor(column) : TextStyle.DECORATION_COLOR_DEFAULT;
            final int hyperlinkId = rowHasHyperlinks ? lineObject.getHyperlinkId(column) : 0;
            if (rowHasTextSizes && lineObject.isTextSizeCell(column)) {
                // A text sizing block is drawn as one piece by drawRowTextBlocks, after this pass,
                // because its ink reaches outside the row's own line box. Here every one of its
                // cells only breaks the run: the anchor keeps the whole text in one cluster and
                // every other cell of the block is a blank that must not be shaped.
                previousPlaceholder = null;
                previousPlaceholderColumn = -2;
                if (column > 0 && column != lastRunStartColumn) {
                    final int columnWidthSinceLastRun = column - lastRunStartColumn;
                    final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
                    int runCursorColor = lastRunInsideCursor
                        ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] : 0;
                    boolean invertRunTextColor = lastRunInsideCursor
                        && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK;
                    drawTextRun(canvas, line, palette, heightOffset, lastRunStartColumn,
                        columnWidthSinceLastRun, lastRunStartIndex, charsSinceLastRun,
                        measuredWidthForRun, runCursorColor, cursorShape, lastRunStyle,
                        boldWithBright, reverseVideo || invertRunTextColor
                            || lastRunInsideSelection,
                        horizontalOffset, lastRunDecorationColor,
                        lastRunHyperlinkId != 0, 0, lastRunSymbolTypeface,
                        lastRunFallbackTypeface, lastRunSymbolFeatures,
                        lastRunSymbolVariations, false);
                }
                column += 1;
                // The anchor's text is one cluster of any length at stored width 1, so the row's
                // own column index is the only safe way past it.
                currentCharIndex = lineObject.findStartOfColumn(column);
                startFreshRun = true;
                continue;
            }
            if (TextStyle.isBitmap(style)) {
                previousPlaceholder = null;
                previousPlaceholderColumn = -2;
                // Flush the text run accumulated to the left of this image cell. Without this
                // a row that mixes text and image cells — which a z<0 kitty placement produces
                // routinely — silently dropped its text.
                if (column > 0 && column != lastRunStartColumn) {
                    final int columnWidthSinceLastRun = column - lastRunStartColumn;
                    final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
                    int cursorColor = lastRunInsideCursor ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] : 0;
                    boolean invertCursorTextColor = lastRunInsideCursor
                        && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK;
                    drawTextRun(canvas, line, palette, heightOffset, lastRunStartColumn,
                        columnWidthSinceLastRun, lastRunStartIndex, charsSinceLastRun,
                        measuredWidthForRun, cursorColor, cursorShape, lastRunStyle,
                        boldWithBright, reverseVideo || invertCursorTextColor
                            || lastRunInsideSelection,
                        horizontalOffset, lastRunDecorationColor,
                        lastRunHyperlinkId != 0, 0, lastRunSymbolTypeface,
                        lastRunFallbackTypeface, lastRunSymbolFeatures,
                        lastRunSymbolVariations, false);
                }
                if (!imagesRecordedSeparately)
                    drawBitmapCell(canvas, mEmulator, codePoint, style, column, heightOffset,
                        horizontalOffset);
                column += 1;
                currentCharIndex += charsForCodePoint;
                startFreshRun = true;
                continue;
            }
            if (codePoint == KittyUnicodePlaceholder.CODE_POINT) {
                // A placeholder remains normal text in the buffer (so tmux and editors can
                // move it), but its grapheme is renderer control data rather than a glyph.
                if (column > 0 && column != lastRunStartColumn) {
                    final int columnWidthSinceLastRun = column - lastRunStartColumn;
                    final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
                    int runCursorColor = lastRunInsideCursor
                        ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] : 0;
                    boolean invertRunTextColor = lastRunInsideCursor
                        && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK;
                    drawTextRun(canvas, line, palette, heightOffset, lastRunStartColumn,
                        columnWidthSinceLastRun, lastRunStartIndex, charsSinceLastRun,
                        measuredWidthForRun, runCursorColor, cursorShape, lastRunStyle,
                        boldWithBright, reverseVideo || invertRunTextColor
                            || lastRunInsideSelection,
                        horizontalOffset, lastRunDecorationColor,
                        lastRunHyperlinkId != 0, 0, lastRunSymbolTypeface,
                        lastRunFallbackTypeface, lastRunSymbolFeatures,
                        lastRunSymbolVariations, false);
                }
                int clusterEnd = placeholderClusterEnd(lineObject, line,
                    currentCharIndex + charsForCodePoint, charsUsedInLine);
                if (imagesRecordedSeparately) {
                    // Not even decoded here: the slice and the cursor drawn over it are the image
                    // node's business, and this pass is the one worth not repeating per frame.
                    previousPlaceholder = null;
                    previousPlaceholderColumn = -2;
                } else {
                    KittyUnicodePlaceholder.Cell inherited = previousPlaceholderColumn == column - 1
                        ? previousPlaceholder : null;
                    KittyUnicodePlaceholder.Cell placeholderCell = drawPlaceholderCell(canvas,
                        mEmulator, line, currentCharIndex + charsForCodePoint, clusterEnd, style,
                        decorationColor, inherited, column, heightOffset, horizontalOffset);
                    if (placeholderCell != null) {
                        previousPlaceholder = placeholderCell;
                        previousPlaceholderColumn = column;
                    } else {
                        previousPlaceholder = null;
                        previousPlaceholderColumn = -2;
                    }
                    if (cursorX == column && cursorVisible)
                        drawPlaceholderCursor(canvas, column, heightOffset, horizontalOffset,
                            cursorShape, palette[TextStyle.COLOR_INDEX_CURSOR]);
                }
                column++;
                currentCharIndex = clusterEnd;
                startFreshRun = true;
                continue;
            }
            previousPlaceholder = null;
            previousPlaceholderColumn = -2;
            final int codePointWcWidth = lineObject.getDisplayWidthAt(currentCharIndex);
            final boolean insideCursor = cursorX >= 0
                && ((column >= cursorX && column < cursorX + cursorColumns)
                    || (codePointWcWidth == 2 && cursorX == column + 1));
            final boolean insideSelection = column >= selx1 && column <= selx2;
            final int effect = TextStyle.decodeEffect(style);
            final boolean cellBold = (effect & (TextStyle.CHARACTER_ATTRIBUTE_BOLD
                | TextStyle.CHARACTER_ATTRIBUTE_BLINK)) != 0;
            final boolean cellItalic = (effect & TextStyle.CHARACTER_ATTRIBUTE_ITALIC) != 0;
            final int faceStyle = (cellBold ? 1 : 0) | (cellItalic ? 2 : 0);
            if (mBoxDrawingPolicy.synthesizes(codePoint)) {
                // Geometry, not a glyph: flush the run accumulated to the left of this cell
                // exactly as an image cell does, then draw the ink and start a fresh run.
                // The policy outranks any symbol_map here — the managed nerd-font map spans
                // the whole PUA, and matching it must not silently turn synthesis off.
                if (column > 0 && column != lastRunStartColumn) {
                    final int columnWidthSinceLastRun = column - lastRunStartColumn;
                    final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
                    int runCursorColor = lastRunInsideCursor
                        ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] : 0;
                    boolean invertRunTextColor = lastRunInsideCursor
                        && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK;
                    drawTextRun(canvas, line, palette, heightOffset, lastRunStartColumn,
                        columnWidthSinceLastRun, lastRunStartIndex, charsSinceLastRun,
                        measuredWidthForRun, runCursorColor, cursorShape, lastRunStyle,
                        boldWithBright, reverseVideo || invertRunTextColor
                            || lastRunInsideSelection,
                        horizontalOffset, lastRunDecorationColor,
                        lastRunHyperlinkId != 0, 0, lastRunSymbolTypeface,
                        lastRunFallbackTypeface, lastRunSymbolFeatures,
                        lastRunSymbolVariations, false);
                }
                final int cellColumns = Math.max(1, codePointWcWidth);
                if ((effect & TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE) == 0) {
                    final boolean invertCellTextColor = insideCursor
                        && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK;
                    drawSynthesizedCell(canvas, codePoint, column, cellColumns, heightOffset,
                        horizontalOffset, resolveInkColor(style, palette, boldWithBright,
                            reverseVideo || invertCellTextColor || insideSelection));
                }
                column += cellColumns;
                currentCharIndex += charsForCodePoint;
                while (currentCharIndex < charsUsedInLine
                    && lineObject.getDisplayWidthAt(currentCharIndex) <= 0) {
                    currentCharIndex += Character.isHighSurrogate(line[currentCharIndex]) ? 2 : 1;
                }
                startFreshRun = true;
                continue;
            }
            final SymbolMap symbolMap = symbolMapWithGlyphFor(codePoint);
            final Typeface symbolTypeface = symbolMap == null ? null : symbolMap.typeface;
            final String symbolFeatures = symbolFeaturesOf(symbolMap);
            final String symbolVariations = symbolVariationsOf(symbolMap);
            final Typeface fallbackTypeface = symbolTypeface == null
                ? fallbackTypefaceFor(codePoint, cellBold, cellItalic) : null;
            configureFont(cellBold, cellItalic, symbolTypeface, fallbackTypeface,
                symbolVariations);
            // The grid decides where a character goes and its font decides how wide it is. Where the
            // two disagree the character is fitted to its cells by GlyphFit: alone, or together
            // with neighbours that miss the grid by the same amount.
            int blankIndex = currentCharIndex + charsForCodePoint;
            final boolean emojiPresentation = blankIndex < charsUsedInLine
                && line[blankIndex] == EMOJI_PRESENTATION;
            if (emojiPresentation) blankIndex++;
            final float measuredCodePointWidth;
            if (emojiPresentation || symbolTypeface != null) {
                measuredCodePointWidth = mTextPaint.measureText(line, currentCharIndex,
                    blankIndex - currentCharIndex);
            } else {
                measuredCodePointWidth = advanceOf(codePoint, faceStyle, fallbackTypeface, line,
                    currentCharIndex, charsForCodePoint);
            }
            final boolean offGrid = !GlyphFit.fits(measuredCodePointWidth,
                codePointWcWidth * mFontWidth, mFontWidth);
            final boolean sharesFit = offGrid && symbolTypeface == null && !emojiPresentation
                && GlyphFit.sharesRun(codePoint);
            final float sharedAdvance = sharesFit ? measuredCodePointWidth : 0f;
            final int sharedColumns = sharesFit ? codePointWcWidth : 0;
            final boolean fontWidthMismatch = offGrid && !sharesFit;
            // Kitty's expansion (its fonts.c): a symbol whose own glyph is wider than one cell, and
            // which is followed by blanks that paint the same, is drawn across those cells instead
            // of being shrunk into one. The blanks are consumed; the background pass already
            // painted their fill. An icon takes as many as it needs, an ordinary symbol one, and
            // none right after another symbol, so that a row of them keeps one size.
            int wantedColumns = 1;
            if (codePointWcWidth == 1 && !insideCursor && !insideSelection) {
                if ((symbolTypeface != null || fallbackTypeface != null) && isPrivateUse(codePoint)) {
                    wantedColumns = symbolExpansionColumns(measuredCodePointWidth, mFontWidth,
                        mSymbolExpansion.maxColumnsFor(codePoint));
                } else if (offGrid && GlyphFit.isSymbol(codePoint)
                    && !followsSymbol(line, currentCharIndex)) {
                    wantedColumns = symbolExpansionColumns(measuredCodePointWidth, mFontWidth,
                        Math.min(2, mSymbolExpansion.maxColumnsFor(codePoint)));
                }
            }
            if (wantedColumns > 1) {
                int expandedColumns = 1;
                final int symbolEnd = blankIndex;
                while (expandedColumns < wantedColumns && column + expandedColumns < columns
                    && blankIndex < charsUsedInLine
                    && isExpansionBlank(line[blankIndex])
                    && lineObject.getDisplayWidthAt(blankIndex) == 1
                    && !(cursorX >= 0 && column + expandedColumns >= cursorX
                        && column + expandedColumns < cursorX + cursorColumns)
                    && !(column + expandedColumns >= selx1
                        && column + expandedColumns <= selx2)
                    && blankCellPaintsAlike(style,
                        lineObject.getStyle(column + expandedColumns),
                        palette, boldWithBright, reverseVideo)
                    && (rowHasDecorationColors
                        ? lineObject.getDecorationColor(column + expandedColumns)
                        : TextStyle.DECORATION_COLOR_DEFAULT) == decorationColor
                    && (rowHasHyperlinks
                        ? lineObject.getHyperlinkId(column + expandedColumns) : 0)
                        == hyperlinkId) {
                    expandedColumns++;
                    blankIndex++;
                }
                if (expandedColumns > 1) {
                    if (column > 0 && column != lastRunStartColumn) {
                        final int columnWidthSinceLastRun = column - lastRunStartColumn;
                        final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
                        int runCursorColor = lastRunInsideCursor
                            ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] : 0;
                        boolean invertRunTextColor = lastRunInsideCursor
                            && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK;
                        drawTextRun(canvas, line, palette, heightOffset, lastRunStartColumn,
                            columnWidthSinceLastRun, lastRunStartIndex, charsSinceLastRun,
                            measuredWidthForRun, runCursorColor, cursorShape, lastRunStyle,
                            boldWithBright, reverseVideo || invertRunTextColor
                                || lastRunInsideSelection,
                            horizontalOffset, lastRunDecorationColor,
                            lastRunHyperlinkId != 0, 0, lastRunSymbolTypeface,
                            lastRunFallbackTypeface, lastRunSymbolFeatures,
                            lastRunSymbolVariations, false);
                    }
                    drawTextRun(canvas, line, palette, heightOffset, column, expandedColumns,
                        currentCharIndex, symbolEnd - currentCharIndex, measuredCodePointWidth, 0,
                        cursorShape, style, boldWithBright, reverseVideo, horizontalOffset,
                        decorationColor, hyperlinkId != 0, 0, symbolTypeface, fallbackTypeface,
                        symbolFeatures, symbolVariations, false);
                    column += expandedColumns;
                    currentCharIndex = blankIndex;
                    while (currentCharIndex < charsUsedInLine
                        && lineObject.getDisplayWidthAt(currentCharIndex) <= 0) {
                        currentCharIndex +=
                            Character.isHighSurrogate(line[currentCharIndex]) ? 2 : 1;
                    }
                    startFreshRun = true;
                    continue;
                }
            }
            if (style != lastRunStyle || insideCursor != lastRunInsideCursor
                || insideSelection != lastRunInsideSelection || fontWidthMismatch
                || lastRunFontWidthMismatch || sharedAdvance != lastRunSharedAdvance
                || sharedColumns != lastRunSharedColumns
                || decorationColor != lastRunDecorationColor
                || hyperlinkId != lastRunHyperlinkId
                || symbolTypeface != lastRunSymbolTypeface
                || fallbackTypeface != lastRunFallbackTypeface
                || !sameSymbolSettings(symbolFeatures, symbolVariations,
                    lastRunSymbolFeatures, lastRunSymbolVariations)) {
                if (column == 0 || column == lastRunStartColumn) {
                    // Skip first column as there is nothing to draw, just record the current style.
                } else {
                    final int columnWidthSinceLastRun = column - lastRunStartColumn;
                    final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
                    int cursorColor = lastRunInsideCursor ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] : 0;
                    boolean invertCursorTextColor = false;
                    if (lastRunInsideCursor && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK) {
                        invertCursorTextColor = true;
                    }
                    drawTextRun(canvas, line, palette, heightOffset, lastRunStartColumn,
                        columnWidthSinceLastRun, lastRunStartIndex, charsSinceLastRun,
                        measuredWidthForRun, cursorColor, cursorShape, lastRunStyle,
                        boldWithBright, reverseVideo || invertCursorTextColor
                            || lastRunInsideSelection,
                        horizontalOffset, lastRunDecorationColor,
                        lastRunHyperlinkId != 0, 0, lastRunSymbolTypeface,
                        lastRunFallbackTypeface, lastRunSymbolFeatures,
                        lastRunSymbolVariations, false);
                }
                measuredWidthForRun = 0.f;
                lastRunStyle = style;
                lastRunInsideCursor = insideCursor;
                lastRunInsideSelection = insideSelection;
                lastRunStartColumn = column;
                lastRunStartIndex = currentCharIndex;
                lastRunFontWidthMismatch = fontWidthMismatch;
                lastRunSharedAdvance = sharedAdvance;
                lastRunSharedColumns = sharedColumns;
                lastRunDecorationColor = decorationColor;
                lastRunHyperlinkId = hyperlinkId;
                lastRunSymbolTypeface = symbolTypeface;
                lastRunFallbackTypeface = fallbackTypeface;
                lastRunSymbolFeatures = symbolFeatures;
                lastRunSymbolVariations = symbolVariations;
            }
            measuredWidthForRun += measuredCodePointWidth;
            column += codePointWcWidth;
            currentCharIndex += charsForCodePoint;
            while (currentCharIndex < charsUsedInLine
                && lineObject.getDisplayWidthAt(currentCharIndex) <= 0) {
                // Eat combining chars so that they are treated as part of the last non-combining code point,
                // instead of e.g. being considered inside the cursor in the next run.
                currentCharIndex += Character.isHighSurrogate(line[currentCharIndex]) ? 2 : 1;
            }
        }
        // A row that ends on one of those cells has already flushed everything before it.
        if (!startFreshRun) {
            final int columnWidthSinceLastRun = columns - lastRunStartColumn;
            final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
            int cursorColor = lastRunInsideCursor ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] : 0;
            boolean invertCursorTextColor = false;
            if (lastRunInsideCursor && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK) {
                invertCursorTextColor = true;
            }
            drawTextRun(canvas, line, palette, heightOffset, lastRunStartColumn,
                columnWidthSinceLastRun, lastRunStartIndex, charsSinceLastRun,
                measuredWidthForRun, cursorColor, cursorShape, lastRunStyle, boldWithBright,
                reverseVideo || invertCursorTextColor || lastRunInsideSelection,
                horizontalOffset, lastRunDecorationColor, lastRunHyperlinkId != 0, 0,
                lastRunSymbolTypeface, lastRunFallbackTypeface, lastRunSymbolFeatures,
                lastRunSymbolVariations, false);
        }
        if (urlSegments != null)
            drawUrlUnderlines(canvas, lineObject, urlSegments, heightOffset, horizontalOffset);
    }

    /**
     * Draw the kitty text sizing blocks (OSC 66) this row is responsible for, after its own
     * glyphs. A block is drawn as one piece and reaches outside the row's line box, which is why
     * it cannot be part of the run walk: the anchor holds the whole text and every other cell of
     * the block is a blank that {@link #drawRowGlyphs} steps over.
     *
     * <p>A block belongs to its anchor's row. The one exception is a block whose anchor has
     * scrolled above the top of the pane: the first visible row it covers draws it instead, from
     * the anchor's position, and the clip cuts off the part that is no longer on screen.
     */
    private void drawRowTextBlocks(Canvas canvas, TerminalContent screen, TerminalRow lineObject,
                                   int[] palette, float y, int externalRow, int topRow,
                                   int columns, int cursorX, int cursorColumns, int cursorShape,
                                   Selection selection, boolean boldWithBright,
                                   boolean reverseVideo, float horizontalOffset) {
        if (!lineObject.hasTextSizes()) return;
        for (int column = 0; column < columns; column++) {
            if (!lineObject.isTextSizeCell(column)) continue;
            // Null is an orphan whose anchor has left the transcript: its cells stay blank.
            final TerminalBuffer.TextBlock block = screen.textBlockAt(column, externalRow);
            if (block == null || column != block.column) continue;
            if (block.row != externalRow
                && !(externalRow == topRow && block.row < topRow)) continue;
            final boolean insideCursor = cursorColumns > 1 && cursorX == block.column;
            // A block is one selection unit, so its anchor cell answers for all of it.
            final boolean insideSelection = selection.coversAnchor(block.row, block.column);
            final boolean invert = reverseVideo || insideSelection
                || (insideCursor
                    && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK);
            drawTextBlock(canvas, screen, block, lineObject, palette, y, externalRow,
                horizontalOffset, boldWithBright, invert, 0);
        }
    }

    /**
     * Draw one block: its text at {@code scale} times the terminal's own text size — cut by the
     * {@code n/d} fraction when one was asked for — aligned inside the block by its {@code v} and
     * {@code h} keys and clipped to it, with the decorations its style carries along its bottom
     * edge. Its cell backgrounds were painted by the background pass like any other cell's, since
     * every cell of a block carries the anchor's style.
     *
     * @param lineObject any row the block covers; every one of its cells carries the anchor's
     *     style, decoration colour and hyperlink id.
     * @param y          the bottom of {@code externalRow}, in the renderer's own coordinates.
     * @param foregroundOverride a colour the extra-cursor overlay imposes, or 0.
     */
    private void drawTextBlock(Canvas canvas, TerminalContent screen,
                               TerminalBuffer.TextBlock block, TerminalRow lineObject,
                               int[] palette, float y, int externalRow, float horizontalOffset,
                               boolean boldWithBright, boolean invert, int foregroundOverride) {
        final String text = screen.textBlockText(block);
        if (text.isEmpty()) return;
        final long style = lineObject.getStyle(block.column);
        final int effect = TextStyle.decodeEffect(style);
        if ((effect & TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE) != 0) return;
        final float blockLeft = TextBlockGeometry.left(horizontalOffset, mFontWidth, block.column);
        final float blockWidth = TextBlockGeometry.width(mFontWidth, block.columns);
        final float blockTop = TextBlockGeometry.top(y, mFontLineSpacing,
            externalRow - block.row);
        final float blockHeight = TextBlockGeometry.height(mFontLineSpacing, block.rows);
        final float blockBottom = blockTop + blockHeight;
        final long blockColors = resolveRunColors(style, palette, boldWithBright, invert);
        int foreColor = legibleInk((int) (blockColors >>> 32), (int) blockColors,
            palette[TextStyle.COLOR_INDEX_BACKGROUND],
            (effect & TextStyle.CHARACTER_ATTRIBUTE_DIM) != 0);
        if (foregroundOverride != 0) foreColor = foregroundOverride;
        final boolean bold = (effect & (TextStyle.CHARACTER_ATTRIBUTE_BOLD
            | TextStyle.CHARACTER_ATTRIBUTE_BLINK)) != 0;
        final boolean italic = (effect & TextStyle.CHARACTER_ATTRIBUTE_ITALIC) != 0;
        float sizeScale = TextBlockGeometry.sizeScale(block.scale, block.fractionNumerator,
            block.fractionDenominator, block.demoted);
        // Text that filled its cells only at a fraction has too few of them at normal size.
        if (block.demoted) sizeScale = Math.min(sizeScale,
            block.columns / (float) Math.max(1, blockRunColumns(text, 0, text.length())));
        canvas.save();
        final String previousFeatures = mTextPaint.getFontFeatureSettings();
        try {
            canvas.clipRect(blockLeft, blockTop, blockLeft + blockWidth, blockBottom);
            try {
                final float boxHeight = TextBlockGeometry.boxHeight(mFontLineSpacing, sizeScale);
                final float boxTop = TextBlockGeometry.alignedTop(blockTop, blockHeight, boxHeight,
                    block.verticalAlign);
                final float baseline = TextBlockGeometry.baseline(boxTop, mFontLineSpacing,
                    mFontBaselineDescent, sizeScale);
                mTextPaint.setUnderlineText(false);
                mTextPaint.setStrikeThruText(false);
                mTextPaint.setColor(foreColor);
                // The text is split into runs that resolve to one face each — symbol_map, the
                // fallback chain, or the primary face — exactly as plain cells resolve, so an icon
                // in a block draws from the face it would draw from at normal size. The first pass
                // measures each run with its own face, for the h alignment; the second draws them
                // left to right from where that alignment puts the first. Both passes split the
                // text the same way, a wide icon's run reaching over the blanks it spreads into.
                float advance = 0f;
                for (int start = 0, glyphEnd, end; start < text.length(); start = end) {
                    glyphEnd = blockRunEnd(text, start, bold, italic, mBlockFaces);
                    end = blockSymbolExpansionEnd(text, start, glyphEnd, bold, italic, sizeScale);
                    advance += blockRun(canvas, false, text, start, glyphEnd, end, bold, italic,
                        sizeScale, 0f, boxTop, boxHeight, baseline);
                }
                float x = TextBlockGeometry.alignedLeft(blockLeft, blockWidth, advance,
                    block.horizontalAlign);
                for (int start = 0, glyphEnd, end; start < text.length(); start = end) {
                    glyphEnd = blockRunEnd(text, start, bold, italic, mBlockFaces);
                    end = blockSymbolExpansionEnd(text, start, glyphEnd, bold, italic, sizeScale);
                    x += blockRun(canvas, true, text, start, glyphEnd, end, bold, italic,
                        sizeScale, x, boxTop, boxHeight, baseline);
                }
            } finally {
                mTextPaint.setTextSize(mTextSize);
                if (!sameString(mTextPaint.getFontFeatureSettings(), previousFeatures))
                    mTextPaint.setFontFeatureSettings(previousFeatures);
            }
            // Decorations run along the block's own bottom edge rather than the anchor row's, so a
            // link or an underlined heading is marked once, under all of it.
            int underlineStyle = TextStyle.decodeUnderlineStyle(style);
            final boolean hyperlink = lineObject.hasHyperlinks()
                && lineObject.getHyperlinkId(block.column) != 0;
            if (underlineStyle == TextStyle.UNDERLINE_STYLE_NONE
                && (((effect & TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE) != 0) || hyperlink))
                underlineStyle = TextStyle.UNDERLINE_STYLE_SINGLE;
            if (underlineStyle != TextStyle.UNDERLINE_STYLE_NONE) {
                final int decorationColor = lineObject.hasDecorationColors()
                    ? lineObject.getDecorationColor(block.column)
                    : TextStyle.DECORATION_COLOR_DEFAULT;
                int lineColor = foreColor;
                if (decorationColor != TextStyle.DECORATION_COLOR_DEFAULT) {
                    lineColor = ((decorationColor & 0xff000000) == 0xff000000)
                        ? decorationColor : palette[decorationColor];
                }
                drawUnderline(canvas, blockLeft, blockLeft + blockWidth, blockBottom,
                    mFontBaselineDescent, underlineStyle, lineColor);
            }
            if ((effect & TextStyle.CHARACTER_ATTRIBUTE_STRIKETHROUGH) != 0)
                drawStrikethrough(canvas, blockLeft, blockLeft + blockWidth, blockBottom,
                    foreColor);
        } finally {
            canvas.restore();
        }
    }

    /**
     * What a code point of a text sizing block draws from: a {@link SymbolMap}, a fallback
     * {@link Typeface}, or null for the primary face. Two code points share a run only when the
     * answers are the same object.
     */
    interface BlockFaces {
        @Nullable
        Object faceOf(int codePoint, boolean bold, boolean italic);

        /** Whether the code point is fitted to its cells by itself, so no other may share its run. */
        default boolean standsAlone(int codePoint, boolean bold, boolean italic) {
            return false;
        }
    }

    /**
     * Whether the cluster at {@code index} is drawn by itself: its base does not fill its cells, or
     * it asks for an emoji's own shape.
     */
    private static boolean blockClusterStandsAlone(String text, int index, boolean bold,
                                                   boolean italic, BlockFaces faces) {
        final int codePoint = text.codePointAt(index);
        final int next = index + Character.charCount(codePoint);
        return (next < text.length() && text.charAt(next) == EMOJI_PRESENTATION)
            || faces.standsAlone(codePoint, bold, italic);
    }

    /** Whether the character before {@code index} is a symbol, with or without its emoji form. */
    private static boolean followsSymbol(char[] text, int index) {
        if (index > 0 && text[index - 1] == EMOJI_PRESENTATION) index--;
        return index > 0 && GlyphFit.isSymbol(Character.codePointBefore(text, index));
    }

    /**
     * Where the face run of a block's text that starts at {@code start} ends (exclusive). It holds
     * whole characters ({@link KittyTextSizing#characterEnd}), which is the rule plain cells
     * follow: resolution is on the base code point, never on a continuation of its cluster.
     */
    static int blockRunEnd(String text, int start, boolean bold, boolean italic,
                           BlockFaces faces) {
        final Object face = faces.faceOf(text.codePointAt(start), bold, italic);
        int index = KittyTextSizing.characterEnd(text, start);
        if (blockClusterStandsAlone(text, start, bold, italic, faces)) return index;
        while (index < text.length()
            && faces.faceOf(text.codePointAt(index), bold, italic) == face
            && !blockClusterStandsAlone(text, index, bold, italic, faces))
            index = KittyTextSizing.characterEnd(text, index);
        return index;
    }

    /**
     * Where a block's symbol run {@code [start, end)} ends once it spreads across the blanks
     * after it, as a plain cell's does (kitty's fonts.c): a run that is one private-use icon or
     * symbol of one wcwidth column, whose own glyph is wider than one cell at the block's drawn
     * size, takes up to {@link #symbolExpansionColumns} minus one of the expansion
     * blanks right after it. Any other run, or an icon with no blank after it, ends where it did.
     *
     * @param advance   the icon's own advance at the block's drawn size
     * @param cellWidth one cell at the block's drawn size
     * @param cap       the {@code narrow_symbols} ceiling for the icon's code point
     */
    static int blockExpansionEnd(String text, int start, int end, float advance,
                                 float cellWidth, int cap) {
        if (!isExpandableBlockSymbol(text, start, end)) return end;
        final int wanted = symbolExpansionColumns(advance, cellWidth, cap);
        int index = end;
        for (int columns = 1; columns < wanted && index < text.length()
            && isExpansionBlank(text.charAt(index)); columns++) {
            index++;
        }
        return index;
    }

    /** Whether {@code [start, end)} is one icon or symbol of one wcwidth column. */
    static boolean isExpandableBlockSymbol(String text, int start, int end) {
        final int codePoint = text.codePointAt(start);
        return start + Character.charCount(codePoint) == end
            && (isPrivateUse(codePoint) || GlyphFit.isSymbol(codePoint))
            && WcWidth.width(codePoint) == 1;
    }

    /**
     * {@link #blockExpansionEnd} for a face run of a block, measuring the icon on its symbol face
     * at the block's drawn size against a cell at that size. An ordinary symbol takes one blank at
     * most, and none after another symbol, as in plain cells.
     */
    private int blockSymbolExpansionEnd(String text, int start, int end, boolean bold,
                                        boolean italic, float sizeScale) {
        if (!isExpandableBlockSymbol(text, start, end) || end >= text.length()
            || !isExpansionBlank(text.charAt(end))) return end;
        final int codePoint = text.codePointAt(start);
        final SymbolMap symbolMap = symbolMapWithGlyphFor(codePoint);
        if (symbolMap == null || symbolMap.typeface == null) {
            if (!GlyphFit.isSymbol(codePoint) || mBoxDrawingPolicy.synthesizes(codePoint)
                || followsSymbol(text.toCharArray(), start)) return end;
            final Typeface fallback = fallbackTypefaceFor(codePoint, bold, italic);
            configureFont(bold, italic, null, fallback);
            mTextPaint.setTextSize(mTextSize);
            return blockExpansionEnd(text, start, end, mTextPaint.measureText(text, start, end),
                mFontWidth, Math.min(2, mSymbolExpansion.maxColumnsFor(codePoint)));
        }
        configureFont(bold, italic, symbolMap.typeface, null, symbolVariationsOf(symbolMap));
        final String runFeatures = symbolFeaturesOf(symbolMap);
        if (!sameString(mTextPaint.getFontFeatureSettings(), runFeatures))
            mTextPaint.setFontFeatureSettings(runFeatures);
        mTextPaint.setTextSize(mTextSize * sizeScale);
        return blockExpansionEnd(text, start, end, mTextPaint.measureText(text, start, end),
            mFontWidth * sizeScale, mSymbolExpansion.maxColumnsFor(codePoint));
    }

    /** How many wcwidth columns the characters in {@code [start, end)} of a block take. */
    static int blockRunColumns(String text, int start, int end) {
        int columns = 0;
        for (int index = start; index < end; index = KittyTextSizing.characterEnd(text, index))
            columns += KittyTextSizing.characterCells(text, index);
        return columns;
    }

    /**
     * Measure, or draw at {@code x}, one face run of a block, and return how far it advances.
     *
     * <p>Every run advances by the cells it owns at the block's size, so the text keeps a grid of
     * its own. Primary and fallback runs draw on the block's baseline, fitted to those cells by the
     * {@link GlyphFit} rule plain cells follow, and box drawing is the same geometry, enlarged. A
     * symbol run mirrors the plain-cell fit (see {@link #drawTextRunConfigured}) against
     * the block's scaled cells instead of one cell: scaled uniformly until its advance and line box
     * fit its columns at the drawn size and the box's height, and centred in both, so an icon sits
     * in its {@code s} by {@code s} cells the way a letter of the block does.
     *
     * <p>A symbol run spread by {@link #blockExpansionEnd} owns the blanks in
     * {@code [glyphEnd, end)} as well: they widen its box by a column each and are not drawn, and
     * the icon is measured, fitted and centred from {@code [start, glyphEnd)} alone. Every other
     * run has {@code glyphEnd == end}.
     */
    private float blockRun(Canvas canvas, boolean draw, String text, int start, int glyphEnd,
                           int end, boolean bold, boolean italic, float sizeScale, float x,
                           float boxTop, float boxHeight, float baseline) {
        final int codePoint = text.codePointAt(start);
        final SymbolMap symbolMap = symbolMapWithGlyphFor(codePoint);
        final Typeface symbolTypeface = symbolMap == null ? null : symbolMap.typeface;
        final int columns = blockRunColumns(text, start, end);
        final float boxWidth = TextBlockGeometry.symbolBoxWidth(columns, mFontWidth, sizeScale);
        if (!draw) return boxWidth;
        if (mBoxDrawingPolicy.synthesizes(codePoint)) {
            final int color = mTextPaint.getColor();
            canvas.save();
            canvas.translate(x, boxTop);
            canvas.scale(sizeScale, sizeScale);
            drawSynthesizedCell(canvas, codePoint, 0, columns, mFontLineSpacing, 0f, color);
            canvas.restore();
            mTextPaint.setColor(color);
            return boxWidth;
        }
        final Typeface fallbackTypeface = symbolTypeface == null
            ? fallbackTypefaceFor(codePoint, bold, italic) : null;
        configureFont(bold, italic, symbolTypeface, fallbackTypeface,
            symbolVariationsOf(symbolMap));
        String runFeatures = symbolTypeface != null ? symbolFeaturesOf(symbolMap)
            : mFontFeatures.forRun(bold, italic, false);
        // The cursor covers a block whole, so only a policy that is off everywhere applies.
        if (disablesLigatures(mLigaturePolicy, false)) runFeatures = withoutLigatures(runFeatures);
        if (!sameString(mTextPaint.getFontFeatureSettings(), runFeatures))
            mTextPaint.setFontFeatureSettings(runFeatures);
        final float textSize = mTextSize * sizeScale;
        mTextPaint.setTextSize(textSize);
        if (symbolTypeface == null) {
            final char[] run = text.substring(start, glyphEnd).toCharArray();
            final int flags = mTextPaint.getFlags();
            mTextPaint.setFlags(flags | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
            drawFitted(canvas, run, 0, run.length, x, baseline, boxWidth, boxHeight,
                end > glyphEnd);
            mTextPaint.setFlags(flags);
            return boxWidth;
        }
        float advance = mTextPaint.measureText(text, start, glyphEnd);
        mTextPaint.getFontMetrics(mSymbolFontMetrics);
        float ascent = mSymbolFontMetrics.ascent;
        float lineBox = mSymbolFontMetrics.descent - ascent;
        final float fit = TextBlockGeometry.symbolFitScale(advance, lineBox, boxWidth, boxHeight);
        if (fit != 1f) {
            mTextPaint.setTextSize(textSize * fit);
            advance *= fit;
            lineBox *= fit;
            ascent *= fit;
        }
        canvas.drawText(text, start, glyphEnd, TextBlockGeometry.centredLeft(x, boxWidth, advance),
            TextBlockGeometry.centredBaseline(boxTop, boxHeight, lineBox, ascent), mTextPaint);
        return boxWidth;
    }

    /**
     * The curly underline under each detected URL of a row, drawn after its glyphs so it sits on
     * top of them like any other decoration. Cells that already carry an OSC 8 hyperlink keep
     * their single underline instead: one mark per link.
     */
    private void drawUrlUnderlines(Canvas canvas, TerminalRow lineObject, int[] segments,
                                   float heightOffset, float horizontalOffset) {
        final boolean rowHasHyperlinks = lineObject.hasHyperlinks();
        for (int i = 0; i + 1 < segments.length; i += 2) {
            final int start = segments[i];
            final int end = segments[i + 1];
            if (rowHasHyperlinks && lineObject.getHyperlinkId(start) != 0) continue;
            final float left = horizontalOffset + start * mFontWidth;
            final float right = horizontalOffset + end * mFontWidth;
            drawUnderline(canvas, left, right, heightOffset, mFontBaselineDescent,
                TextStyle.UNDERLINE_STYLE_CURLY, mUrlUnderlineColor);
        }
    }

    /**
     * Draw one row's image cells — kitty placeholder slices and sixel or legacy bitmaps — and
     * nothing else.
     *
     * <p>This is the whole point of the third row node. An animation replaces the pixels behind a
     * placeholder without touching a single char of the row, so the glyph pass has nothing new to
     * say and its recording is replayed; only this walk runs again. It shares the cell stepping of
     * {@link #drawRowGlyphs} but none of its run segmentation: no advances are measured, no
     * typeface is configured, no text is shaped.
     *
     * <p>Only ever called for a row {@link RowRenderCache#rowCarriesAnImage} reported, which is
     * every row whose text holds a placeholder or whose styles hold a bitmap cell — the same two
     * conditions the branches below test, so no image and no placeholder cursor can be missed.
     */
    private void drawRowImages(TerminalEmulator mEmulator, Canvas canvas, TerminalRow lineObject,
                               int[] palette, float heightOffset, int columns, int cursorX,
                               boolean cursorVisible, int cursorShape, float horizontalOffset) {
        final char[] line = lineObject.mText;
        final int charsUsedInLine = lineObject.getSpaceUsed();
        final boolean rowHasDecorationColors = lineObject.hasDecorationColors();
        KittyUnicodePlaceholder.Cell previousPlaceholder = null;
        int previousPlaceholderColumn = -2;
        int currentCharIndex = 0;
        for (int column = 0; column < columns && currentCharIndex < charsUsedInLine; ) {
            final char charAtIndex = line[currentCharIndex];
            final boolean charIsHighsurrogate = Character.isHighSurrogate(charAtIndex);
            final int charsForCodePoint = charIsHighsurrogate ? 2 : 1;
            final int codePoint = charIsHighsurrogate
                ? Character.toCodePoint(charAtIndex, line[currentCharIndex + 1]) : charAtIndex;
            final long style = lineObject.getStyle(column);
            if (TextStyle.isBitmap(style)) {
                previousPlaceholder = null;
                previousPlaceholderColumn = -2;
                drawBitmapCell(canvas, mEmulator, codePoint, style, column, heightOffset,
                    horizontalOffset);
                column += 1;
                currentCharIndex += charsForCodePoint;
                continue;
            }
            if (codePoint == KittyUnicodePlaceholder.CODE_POINT) {
                final int clusterEnd = placeholderClusterEnd(lineObject, line,
                    currentCharIndex + charsForCodePoint, charsUsedInLine);
                final int decorationColor = rowHasDecorationColors
                    ? lineObject.getDecorationColor(column) : TextStyle.DECORATION_COLOR_DEFAULT;
                final KittyUnicodePlaceholder.Cell inherited =
                    previousPlaceholderColumn == column - 1 ? previousPlaceholder : null;
                final KittyUnicodePlaceholder.Cell placeholderCell = drawPlaceholderCell(canvas,
                    mEmulator, line, currentCharIndex + charsForCodePoint, clusterEnd, style,
                    decorationColor, inherited, column, heightOffset, horizontalOffset);
                if (placeholderCell != null) {
                    previousPlaceholder = placeholderCell;
                    previousPlaceholderColumn = column;
                } else {
                    previousPlaceholder = null;
                    previousPlaceholderColumn = -2;
                }
                // Kitty specifies that the cursor is drawn over the image, so it belongs here.
                if (cursorX == column && cursorVisible)
                    drawPlaceholderCursor(canvas, column, heightOffset, horizontalOffset,
                        cursorShape, palette[TextStyle.COLOR_INDEX_CURSOR]);
                column++;
                currentCharIndex = clusterEnd;
                continue;
            }
            previousPlaceholder = null;
            previousPlaceholderColumn = -2;
            column += Math.max(1, lineObject.getDisplayWidthAt(currentCharIndex));
            currentCharIndex += charsForCodePoint;
            while (currentCharIndex < charsUsedInLine
                && lineObject.getDisplayWidthAt(currentCharIndex) <= 0) {
                currentCharIndex += Character.isHighSurrogate(line[currentCharIndex]) ? 2 : 1;
            }
        }
    }

    /**
     * Where the placeholder grapheme that begins at {@code afterCodePoint} ends: its diacritics are
     * zero-width continuations of the cluster, so they belong to the same cell.
     */
    private static int placeholderClusterEnd(TerminalRow lineObject, char[] line,
                                             int afterCodePoint, int charsUsedInLine) {
        int clusterEnd = afterCodePoint;
        while (clusterEnd < charsUsedInLine && lineObject.getDisplayWidthAt(clusterEnd) <= 0)
            clusterEnd += Character.isHighSurrogate(line[clusterEnd]) ? 2 : 1;
        return clusterEnd;
    }

    /**
     * Decode the placeholder cluster in {@code [start, end)} and, when its placement is still on
     * screen, draw the image slice it addresses.
     *
     * @return the decoded cell, which the next column inherits its unspecified fields from, or null
     *     when the cluster does not decode to one.
     */
    @Nullable
    private KittyUnicodePlaceholder.Cell drawPlaceholderCell(Canvas canvas,
                                                             TerminalEmulator mEmulator,
                                                             char[] line, int start, int end,
                                                             long style, int decorationColor,
                                                             @Nullable
                                                             KittyUnicodePlaceholder.Cell inherited,
                                                             int column, float heightOffset,
                                                             float horizontalOffset) {
        final KittyUnicodePlaceholder.Cell cell = KittyUnicodePlaceholder.decode(line, start, end,
            TextStyle.decodeForeColor(style), decorationColor,
            TextStyle.DECORATION_COLOR_DEFAULT, inherited);
        if (cell == null) return null;
        final boolean resolved =
            mEmulator.getKittyImagePlaceholder(cell.imageId, cell.placementId, mKittyPlaceholder);
        if (mRecordingImagesForRow >= 0) {
            // Reported whether or not it resolved: a cell whose image has not arrived draws
            // nothing, and the row has to be recorded again on the frame it does arrive.
            mRowCache.noteRowImage(mRecordingImagesForRow, cell.imageId, resolved
                ? mKittyPlaceholder.generation
                : mEmulator.getKittyImageGeneration(cell.imageId));
        }
        if (resolved) drawKittyPlaceholderCell(canvas, cell, column, heightOffset, horizontalOffset);
        return cell;
    }

    /** Draw the sixel or legacy bitmap slice one image cell holds. */
    private void drawBitmapCell(Canvas canvas, TerminalEmulator mEmulator, int codePoint,
                                long style, int column, float heightOffset,
                                float horizontalOffset) {
        final TerminalBuffer screen = mEmulator.getScreen();
        final Bitmap bitmap = screen.getSixelBitmap(codePoint, style);
        if (bitmap == null) return;
        final float left = horizontalOffset + column * mFontWidth;
        final float top = heightOffset - mFontLineSpacing;
        mSixelRect.set(left, top, left + mFontWidth, top + mFontLineSpacing);
        // Filtered: the slice is scaled from the whole-pixel cell it was cut for to the real one.
        canvas.drawBitmap(bitmap, screen.getSixelRect(codePoint, style), mSixelRect, mKittyImagePaint);
    }

    /** Draw the image slice addressed by one placeholder cell, clipped to that cell. */
    private void drawKittyPlaceholderCell(Canvas canvas, KittyUnicodePlaceholder.Cell cell,
                                          int screenColumn, float bottom,
                                          float horizontalOffset) {
        int imageColumns = mKittyPlaceholder.columns > 0 ? mKittyPlaceholder.columns
            : Math.max(1, (int) Math.ceil(mKittyPlaceholder.sourceWidth / mFontWidth));
        int imageRows = mKittyPlaceholder.rows > 0 ? mKittyPlaceholder.rows
            : Math.max(1, (int) Math.ceil((double) mKittyPlaceholder.sourceHeight
                / mFontLineSpacing));
        if (cell.column >= imageColumns || cell.row >= imageRows) return;

        float boxWidth = imageColumns * mFontWidth;
        float boxHeight = imageRows * mFontLineSpacing;
        float scale = Math.min(boxWidth / mKittyPlaceholder.sourceWidth,
            boxHeight / mKittyPlaceholder.sourceHeight);
        float drawnWidth = mKittyPlaceholder.sourceWidth * scale;
        float drawnHeight = mKittyPlaceholder.sourceHeight * scale;
        float boxLeft = horizontalOffset + (screenColumn - cell.column) * mFontWidth;
        float boxTop = bottom - mFontLineSpacing - cell.row * mFontLineSpacing;
        mKittyDestRect.set(boxLeft + (boxWidth - drawnWidth) / 2f,
            boxTop + (boxHeight - drawnHeight) / 2f,
            boxLeft + (boxWidth + drawnWidth) / 2f,
            boxTop + (boxHeight + drawnHeight) / 2f);
        mKittyCellRect.set(horizontalOffset + screenColumn * mFontWidth,
            bottom - mFontLineSpacing,
            horizontalOffset + (screenColumn + 1) * mFontWidth, bottom);
        mKittySourceRect.set(mKittyPlaceholder.sourceX, mKittyPlaceholder.sourceY,
            mKittyPlaceholder.sourceX + mKittyPlaceholder.sourceWidth,
            mKittyPlaceholder.sourceY + mKittyPlaceholder.sourceHeight);
        canvas.save();
        canvas.clipRect(mKittyCellRect);
        canvas.drawBitmap(mKittyPlaceholder.bitmap, mKittySourceRect, mKittyDestRect,
            mKittyImagePaint);
        canvas.restore();
    }

    /** Kitty specifies that the cursor is drawn over placeholder images. */
    private void drawPlaceholderCursor(Canvas canvas, int column, float bottom,
                                       float horizontalOffset, int cursorShape,
                                       int cursorColor) {
        float left = horizontalOffset + column * mFontWidth;
        float right = left + mFontWidth;
        float top = bottom - mFontLineSpacing;
        if (cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE)
            top = bottom - mFontLineSpacing / 4f;
        else if (cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR)
            right = left + mFontWidth / 4f;
        mTextPaint.setColor(cursorColor);
        canvas.drawRect(left, top, right, bottom, mTextPaint);
    }

    private void drawTextRun(Canvas canvas, char[] text, int[] palette, float y, int startColumn,
                             int runWidthColumns, int startCharIndex, int runWidthChars, float mes,
                             int cursor, int cursorStyle, long textStyle, boolean boldWithBright,
                             boolean reverseVideo, float horizontalOffset, int decorationColor,
                             boolean hyperlink, int foregroundOverride,
                             @Nullable Typeface symbolTypeface, boolean drawBackgroundAndCursor) {
        drawTextRun(canvas, text, palette, y, startColumn, runWidthColumns, startCharIndex,
            runWidthChars, mes, cursor, cursorStyle, textStyle, boldWithBright, reverseVideo,
            horizontalOffset, decorationColor, hyperlink, foregroundOverride, symbolTypeface, null,
            drawBackgroundAndCursor);
    }

    private void drawTextRun(Canvas canvas, char[] text, int[] palette, float y, int startColumn,
                             int runWidthColumns, int startCharIndex, int runWidthChars, float mes,
                             int cursor, int cursorStyle, long textStyle, boolean boldWithBright,
                             boolean reverseVideo, float horizontalOffset, int decorationColor,
                             boolean hyperlink, int foregroundOverride,
                             @Nullable Typeface symbolTypeface,
                             @Nullable Typeface fallbackTypeface,
                             boolean drawBackgroundAndCursor) {
        // Callers with no matched map behind them keep the shared symbols slot they always used.
        drawTextRun(canvas, text, palette, y, startColumn, runWidthColumns, startCharIndex,
            runWidthChars, mes, cursor, cursorStyle, textStyle, boldWithBright, reverseVideo,
            horizontalOffset, decorationColor, hyperlink, foregroundOverride, symbolTypeface,
            fallbackTypeface, symbolTypeface == null ? null : mFontFeatures.symbols,
            symbolTypeface == null ? null : mFontVariations.symbols, drawBackgroundAndCursor);
    }

    /**
     * Draw one run, using the settings the run's matched {@code symbol_map} resolved to.
     *
     * <p>{@code symbolFeatures} and {@code symbolVariations} are the already-resolved settings of
     * the map that matched the run's cells — see {@link #symbolSetting(String, String)} — and are
     * only consulted when {@code symbolTypeface} is non-null.
     */
    private void drawTextRun(Canvas canvas, char[] text, int[] palette, float y, int startColumn,
                             int runWidthColumns, int startCharIndex, int runWidthChars, float mes,
                             int cursor, int cursorStyle, long textStyle, boolean boldWithBright,
                             boolean reverseVideo, float horizontalOffset, int decorationColor,
                             boolean hyperlink, int foregroundOverride,
                             @Nullable Typeface symbolTypeface,
                             @Nullable Typeface fallbackTypeface,
                             @Nullable String symbolFeatures,
                             @Nullable String symbolVariations,
                             boolean drawBackgroundAndCursor) {
        boolean disableLigatures = disablesLigatures(mLigaturePolicy, cursor != 0);
        int effect = TextStyle.decodeEffect(textStyle);
        boolean bold = (effect & (TextStyle.CHARACTER_ATTRIBUTE_BOLD
            | TextStyle.CHARACTER_ATTRIBUTE_BLINK)) != 0;
        boolean italic = (effect & TextStyle.CHARACTER_ATTRIBUTE_ITALIC) != 0;
        String previousFeatures = mTextPaint.getFontFeatureSettings();
        String runFeatures = symbolTypeface != null ? symbolFeatures
            : mFontFeatures.forRun(bold, italic, false);
        if (disableLigatures) runFeatures = withoutLigatures(runFeatures);
        boolean changedFeatures = !sameString(previousFeatures, runFeatures);
        if (changedFeatures) mTextPaint.setFontFeatureSettings(runFeatures);
        // Axes are carried by the run's typeface (see variationTypeface), not set on the Paint.
        try {
            drawTextRunConfigured(canvas, text, palette, y, startColumn, runWidthColumns,
                startCharIndex, runWidthChars, mes, cursor, cursorStyle, textStyle,
                boldWithBright, reverseVideo, horizontalOffset, decorationColor, hyperlink,
                foregroundOverride, symbolTypeface, fallbackTypeface, symbolVariations,
                drawBackgroundAndCursor);
        } finally {
            if (changedFeatures) mTextPaint.setFontFeatureSettings(previousFeatures);
        }
    }

    private static final String NO_LIGATURES = "'calt' 0, 'liga' 0, 'clig' 0";

    /** A run's features with programming ligatures turned off, in every set fonts default them to. */
    @NonNull
    public static String withoutLigatures(@Nullable String features) {
        return features == null || features.isEmpty() ? NO_LIGATURES : features + ", " + NO_LIGATURES;
    }

    static boolean disablesLigatures(LigaturePolicy policy, boolean cursorRun) {
        return policy == LigaturePolicy.ALWAYS
            || (policy == LigaturePolicy.CURSOR && cursorRun);
    }

    private static boolean sameString(@Nullable String first, @Nullable String second) {
        return first == null ? second == null : first.equals(second);
    }

    /**
     * The setting a symbol run draws with: the matched map's own when it declares one, otherwise
     * the shared {@code symbols} slot every symbol run used to be stuck with.
     */
    @Nullable
    static String symbolSetting(@Nullable String mapOwn, @Nullable String sharedSymbols) {
        return mapOwn == null || mapOwn.isEmpty() ? sharedSymbols : mapOwn;
    }

    /**
     * Whether two adjacent symbol cells resolve to the same shaping settings, so one run may span
     * both. Two maps can name one typeface and still declare different settings, so the run's
     * typeface alone cannot decide this: without the settings in the comparison the second map's
     * cells would be drawn with the first map's settings.
     */
    static boolean sameSymbolSettings(@Nullable String featuresA, @Nullable String variationsA,
                                      @Nullable String featuresB, @Nullable String variationsB) {
        return sameString(featuresA, featuresB) && sameString(variationsA, variationsB);
    }

    /** The resolved feature settings of a symbol run, or null when no map matched the cell. */
    @Nullable
    private String symbolFeaturesOf(@Nullable SymbolMap map) {
        return map == null ? null : symbolSetting(map.features, mFontFeatures.symbols);
    }

    /** The resolved axis settings of a symbol run, or null when no map matched the cell. */
    @Nullable
    private String symbolVariationsOf(@Nullable SymbolMap map) {
        return map == null ? null : symbolSetting(map.variations, mFontVariations.symbols);
    }

    private void drawTextRunConfigured(Canvas canvas, char[] text, int[] palette, float y,
                                       int startColumn, int runWidthColumns, int startCharIndex,
                                       int runWidthChars, float mes, int cursor, int cursorStyle,
                                       long textStyle, boolean boldWithBright, boolean reverseVideo,
                                       float horizontalOffset, int decorationColor,
                                       boolean hyperlink, int foregroundOverride,
                                       @Nullable Typeface symbolTypeface,
                                       @Nullable Typeface fallbackTypeface,
                                       @Nullable String symbolVariations,
                                       boolean drawBackgroundAndCursor) {
        final int effect = TextStyle.decodeEffect(textStyle);
        final boolean bold = (effect & (TextStyle.CHARACTER_ATTRIBUTE_BOLD | TextStyle.CHARACTER_ATTRIBUTE_BLINK)) != 0;
        final boolean underline = (effect & TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE) != 0;
        final boolean italic = (effect & TextStyle.CHARACTER_ATTRIBUTE_ITALIC) != 0;
        final boolean strikeThrough = (effect & TextStyle.CHARACTER_ATTRIBUTE_STRIKETHROUGH) != 0;
        final boolean dim = (effect & TextStyle.CHARACTER_ATTRIBUTE_DIM) != 0;
        // The regular face defines the terminal grid. Variant faces are fitted to those same cells
        // instead of moving later columns when their native metrics differ.
        final float fontWidth = mFontWidth;
        final int fontLineSpacing = mFontLineSpacing;
        final int fontBaselineDescent = mFontBaselineDescent;
        configureFont(bold, italic, symbolTypeface, fallbackTypeface, symbolVariations);
        // Measure the same shaped run that Canvas will draw. Per-code-point measureText() cannot
        // account for ligatures, Indic conjuncts, Arabic joining, or ZWJ emoji continuations.
        mes = shapedAdvance(text, startCharIndex, runWidthChars);
        if (!(mes > 0f)) mes = runWidthColumns * fontWidth;
        final long resolvedColors = resolveRunColors(textStyle, palette, boldWithBright, reverseVideo);
        int foreColor = (int) (resolvedColors >>> 32);
        int backColor = (int) resolvedColors;
        if (foregroundOverride != 0)
            foreColor = foregroundOverride;
        float left = horizontalOffset + startColumn * fontWidth;
        float right = left + runWidthColumns * fontWidth;
        float glyphLeft = left;
        float glyphBaseline = y - fontBaselineDescent;
        boolean scaledTextSize = false;
        final boolean icon = symbolTypeface != null || (fallbackTypeface != null
            && isPrivateUse(Character.codePointAt(text, startCharIndex)));
        if (icon) {
            // An icon, from a map or the fallback chain. A symbol face has its own advance and vertical metrics, and squeezing its glyphs on
            // one axis into the cells wcwidth() granted distorts them. The run is instead scaled
            // uniformly — up or down — until its line box meets the cell box, and centered in its
            // cells horizontally on its measured advance and vertically by that line box, so an
            // icon is as large as its cells allow and sits level with its neighbours instead of
            // riding the primary face's baseline.
            final float runWidth = runWidthColumns * fontWidth;
            mTextPaint.getFontMetrics(mSymbolFontMetrics);
            float lineBox = mSymbolFontMetrics.descent - mSymbolFontMetrics.ascent;
            float ascent = mSymbolFontMetrics.ascent;
            final float scale = Math.min(mes > 0f ? runWidth / mes : 1f,
                lineBox > 0f ? fontLineSpacing / lineBox : 1f);
            if (scale != 1f) {
                mTextPaint.setTextSize(mTextSize * scale);
                scaledTextSize = true;
                mes *= scale;
                lineBox *= scale;
                ascent *= scale;
            }
            glyphLeft = left + (runWidth - mes) / 2f;
            glyphBaseline = y - fontLineSpacing + (fontLineSpacing - lineBox) / 2f - ascent;
        }
        if (drawBackgroundAndCursor) {
            // The normal screen paints backgrounds and the cursor in a separate pass before any
            // glyph (see render()); only the extra-cursor overlay still draws them per run.
            if (backColor != palette[TextStyle.COLOR_INDEX_BACKGROUND]) {
                // Only draw non-default background.
                mTextPaint.setColor(backColor);
                canvas.drawRect(left, y - fontLineSpacing, right, y, mTextPaint);
            }
            if (cursor != 0) {
                mTextPaint.setColor(cursor);
                float cursorHeight = fontLineSpacing;
                if (cursorStyle == TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE)
                    cursorHeight /= 4.;
                else if (cursorStyle == TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR)
                    right -= ((right - left) * 3) / 4.;
                canvas.drawRect(left, y - cursorHeight, right, y, mTextPaint);
            }
        }
        if ((effect & TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE) == 0) {
            final int asked = dim ? ContrastFloor.dim(foreColor,
                dimGround(backColor, palette[TextStyle.COLOR_INDEX_BACKGROUND])) : foreColor;
            if (foregroundOverride != 0) {
                foreColor = asked;
            } else {
                final int legible = legibleInk(foreColor, backColor,
                    palette[TextStyle.COLOR_INDEX_BACKGROUND], dim);
                // A seam glyph keeps its colour so it still meets the cell beside it; the run is
                // only scanned for that when the floor would have moved its colour.
                foreColor = legible != asked && isSeamRun(text, startCharIndex, runWidthChars)
                    ? asked : legible;
            }
            // Underlines are drawn as geometry below, since Paint only knows one straight variant.
            mTextPaint.setUnderlineText(false);
            mTextPaint.setStrikeThruText(false);
            mTextPaint.setColor(foreColor);
            // The text alignment is the default Paint.Align.LEFT.
            if (icon || GlyphFit.fits(mes, runWidthColumns * fontWidth, fontWidth)) {
                canvas.drawTextRun(text, startCharIndex, runWidthChars, startCharIndex,
                    runWidthChars, glyphLeft, glyphBaseline, false, mTextPaint);
            } else {
                drawOffGridRun(canvas, text, startCharIndex, runWidthChars, glyphLeft,
                    glyphBaseline, runWidthColumns, mes);
            }
            int underlineStyle = TextStyle.decodeUnderlineStyle(textStyle);
            if (underlineStyle == TextStyle.UNDERLINE_STYLE_NONE && underline) {
                // The attribute bit without a style: DECCARA, or a style set before this fork stored one.
                underlineStyle = TextStyle.UNDERLINE_STYLE_SINGLE;
            }
            if (underlineStyle == TextStyle.UNDERLINE_STYLE_NONE && hyperlink) {
                // An OSC 8 link is underlined so that it is discoverable, since touch has no hover.
                underlineStyle = TextStyle.UNDERLINE_STYLE_SINGLE;
            }
            if (underlineStyle != TextStyle.UNDERLINE_STYLE_NONE) {
                int lineColor = foreColor;
                if (decorationColor != TextStyle.DECORATION_COLOR_DEFAULT) {
                    lineColor = ((decorationColor & 0xff000000) == 0xff000000) ? decorationColor : palette[decorationColor];
                }
                drawUnderline(canvas, left, right, y, fontBaselineDescent, underlineStyle, lineColor);
            }
            if (strikeThrough)
                drawStrikethrough(canvas, left, right, y, foreColor);
        }
        if (scaledTextSize)
            mTextPaint.setTextSize(mTextSize);
    }

    /** The advance of one code point in a primary or fallback face, measured once per renderer. */
    private float advanceOf(int codePoint, int faceStyle, @Nullable Typeface fallbackTypeface,
                            char[] line, int index, int chars) {
        int face = faceStyle;
        if (fallbackTypeface == null) {
            if (codePoint < mAsciiMeasures[faceStyle].length)
                return mAsciiMeasures[faceStyle][codePoint];
        } else {
            int fallback = 0;
            while (mFallbackTypefaces[fallback] != fallbackTypeface) fallback++;
            face += (fallback + 1) * mAsciiMeasures.length;
        }
        float advance = mAdvances.get(face, codePoint);
        if (Float.isNaN(advance)) {
            advance = mTextPaint.measureText(line, index, chars);
            mAdvances.put(face, codePoint, advance);
        }
        return advance;
    }

    /** The advance of one shaped stretch of text with the paint as it is. */
    private float shapedAdvance(char[] text, int start, int length) {
        // Before 29 the char[] overload of getTextRunAdvances is a non-SDK interface; getRunAdvance
        // (API 23) measures the same shaped run when no per-glyph advances are needed.
        return android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
            ? mTextPaint.getTextRunAdvances(text, start, length, start, length, false, null, 0)
            : mTextPaint.getRunAdvance(text, start, start + length, start, start + length, false,
                start + length);
    }

    /**
     * Draw a run whose shaped width is not that of its cells, by the {@link GlyphFit} rule.
     *
     * <p>Characters that all miss the grid by the same amount go out in one draw, resized and spaced
     * so that each lands on its own cells. Anything else is a single character, or a run in which
     * the font shaped some word to another width; that one goes out word by word, each word from its
     * own column, so that nothing after it moves off the grid.
     */
    private void drawOffGridRun(Canvas canvas, char[] text, int start, int length, float left,
                                float baseline, int columns, float advance) {
        final int first = Character.codePointAt(text, start);
        final int firstChars = Character.charCount(first);
        final int firstColumns = Math.max(1, WcWidth.width(first));
        final int count = columns / firstColumns;
        boolean shared = false;
        if (count > 1 && GlyphFit.sharesRun(first)) {
            final float each = shapedAdvance(text, start, firstChars);
            shared = !GlyphFit.fits(each, firstColumns * mFontWidth, mFontWidth)
                && Math.abs(each * count - advance) < 0.5f;
        }
        // Fractional sizes and spacing are exact only when advances are not rounded to pixels.
        final int flags = mTextPaint.getFlags();
        mTextPaint.setFlags(flags | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
        try {
            if (shared) {
                drawSharedFit(canvas, text, start, length, left, baseline, first, count,
                    columns * mFontWidth);
                return;
            }
            int word = start;
            int column = 0;
            while (word < start + length) {
                if (text[word] == ' ') {
                    word++;
                    column++;
                    continue;
                }
                int end = word;
                int wordColumns = 0;
                while (end < start + length && text[end] != ' ') {
                    final int codePoint = Character.codePointAt(text, end);
                    wordColumns += Math.max(0, WcWidth.width(codePoint));
                    end += Character.charCount(codePoint);
                }
                // The run's own columns are the ones to trust: an engine may give a cluster more
                // cells than its code points add up to, or fewer.
                if (end == start + length) wordColumns = columns - column;
                // A symbol spread over the blank after it, which is not part of its text.
                final boolean spread = wordColumns > 1 && end == word + firstChars
                    && WcWidth.width(first) == 1 && GlyphFit.isSymbol(first);
                drawFitted(canvas, text, word, end - word, left + column * mFontWidth, baseline,
                    Math.max(1, wordColumns) * mFontWidth, mFontLineSpacing, spread);
                word = end;
                column += wordColumns;
            }
        } finally {
            mTextPaint.setFlags(flags);
        }
    }

    /** Draw {@code count} characters of one width across {@code box}, each centred in its share. */
    private void drawSharedFit(Canvas canvas, char[] text, int start, int length, float left,
                               float baseline, int codePoint, int count, float box) {
        final float textSize = mTextPaint.getTextSize();
        final float advance = shapedAdvance(text, start, length);
        final float scale = GlyphFit.scale(codePoint, advance, box, textSize, mFontLineSpacing);
        mTextPaint.setTextSize(textSize * scale);
        // Half of the spacing goes before each character and half after it.
        mTextPaint.setLetterSpacing((box - advance * scale) / count / (textSize * scale));
        canvas.drawTextRun(text, start, length, start, length, left,
            baseline + GlyphFit.baselineShift(codePoint, scale, textSize), false, mTextPaint);
        mTextPaint.setLetterSpacing(0f);
        mTextPaint.setTextSize(textSize);
    }

    /**
     * Draw one character or word fitted to {@code box} pixels of a line {@code lineHeight} tall,
     * at the paint's text size.
     *
     * @param spread a symbol whose box takes in the blank after it. It starts where its own cell
     *     does, so that it stays in line with the rows above and below it.
     */
    private void drawFitted(Canvas canvas, char[] text, int start, int length, float left,
                            float baseline, float box, float lineHeight, boolean spread) {
        final int codePoint = Character.codePointAt(text, start);
        final float textSize = mTextPaint.getTextSize();
        final float advance = shapedAdvance(text, start, length);
        final float scale = GlyphFit.scale(codePoint, advance, box, textSize, lineHeight);
        if (scale != 1f) mTextPaint.setTextSize(textSize * scale);
        canvas.drawTextRun(text, start, length, start, length,
            spread ? left : left + (box - advance * scale) / 2f,
            baseline + GlyphFit.baselineShift(codePoint, scale, textSize), false, mTextPaint);
        if (scale != 1f) mTextPaint.setTextSize(textSize);
    }

    /**
     * Resolve a cell's final foreground and background colour — palette lookup, bold-is-bright,
     * and reverse video — packed as {@code (foreground << 32) | background}. The single source of
     * truth for both the background pass and the glyph pass, so the two cannot disagree.
     */
    /**
     * Whether a blank cell carrying {@code blank} paints exactly what a blank cell carrying
     * {@code symbol} would: the background, plus any underline or strikethrough drawn across it.
     *
     * A space shows nothing of its foreground colour or its face, so comparing whole styles — as
     * the private-use expansion first did — refused the common case of a coloured icon followed by
     * an uncoloured separator, and every such icon stayed squeezed into one narrow cell. What must
     * still match is anything the expanded run would then draw differently over the second cell.
     */
    static boolean blankCellPaintsAlike(long symbol, long blank, int[] palette,
                                        boolean boldWithBright, boolean reverseVideo) {
        if ((int) resolveRunColors(symbol, palette, boldWithBright, reverseVideo)
            != (int) resolveRunColors(blank, palette, boldWithBright, reverseVideo)) return false;
        if (TextStyle.decodeUnderlineStyle(symbol) != TextStyle.decodeUnderlineStyle(blank))
            return false;
        final int decorations = TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE
            | TextStyle.CHARACTER_ATTRIBUTE_STRIKETHROUGH;
        return (TextStyle.decodeEffect(symbol) & decorations)
            == (TextStyle.decodeEffect(blank) & decorations);
    }

    /**
     * How many cells a private-use symbol wants, from its own advance: kitty's
     * {@code ceil(glyph_width / cell_width)}, bounded by a {@code narrow_symbols} ceiling and by
     * {@link #MAX_SYMBOL_EXPANSION_COLUMNS}. A glyph that already fits its cell wants exactly one,
     * so it is neither grown nor re-centred over a neighbour it does not need.
     */
    static int symbolExpansionColumns(float advance, float cellWidth, int cap) {
        if (!(cellWidth > 0f) || !(advance > cellWidth * 1.01f)) return 1;
        final int wanted = (int) Math.ceil(advance / cellWidth - 0.01f);
        return Math.max(1, Math.min(Math.min(wanted, cap), MAX_SYMBOL_EXPANSION_COLUMNS));
    }

    /** The blanks a symbol may spread into: a space, or the en-space kitty also accepts. */
    static boolean isExpansionBlank(char c) {
        return c == ' ' || c == '\u2002';
    }

    static long resolveRunColors(long textStyle, int[] palette, boolean boldWithBright, boolean reverseVideo) {
        int foreColor = TextStyle.decodeForeColor(textStyle);
        final int effect = TextStyle.decodeEffect(textStyle);
        int backColor = TextStyle.decodeBackColor(textStyle);
        final boolean bold = (effect & (TextStyle.CHARACTER_ATTRIBUTE_BOLD | TextStyle.CHARACTER_ATTRIBUTE_BLINK)) != 0;
        if ((foreColor & 0xff000000) != 0xff000000) {
            // If enabled, let bold have bright colors if applicable (one of the first 8):
            if (boldWithBright && bold && foreColor >= 0 && foreColor < 8)
                foreColor += 8;
            foreColor = palette[foreColor];
        }
        if ((backColor & 0xff000000) != 0xff000000) {
            backColor = palette[backColor];
        }
        // Reverse video here if _one and only one_ of the reverse flags are set:
        if (reverseVideo ^ (effect & (TextStyle.CHARACTER_ATTRIBUTE_INVERSE)) != 0) {
            final int swap = foreColor;
            foreColor = backColor;
            backColor = swap;
        }
        return ((long) foreColor << 32) | (backColor & 0xffffffffL);
    }

    /**
     * The final ink colour of one cell, so that a synthesized glyph inverts under a block cursor or
     * inside a selection exactly as the text around it does.
     */
    private int resolveInkColor(long textStyle, int[] palette, boolean boldWithBright,
                                boolean reverseVideo) {
        final long colors = resolveRunColors(textStyle, palette, boldWithBright, reverseVideo);
        final int foreColor = (int) (colors >>> 32);
        return (TextStyle.decodeEffect(textStyle) & TextStyle.CHARACTER_ATTRIBUTE_DIM) != 0
            ? ContrastFloor.dim(foreColor,
                dimGround((int) colors, palette[TextStyle.COLOR_INDEX_BACKGROUND]))
            : foreColor;
    }

    /**
     * Paint one row's cell backgrounds and its cursor block before any glyph is drawn, so glyph
     * ink that overhangs its cells is drawn over a neighbour's fill rather than clipped under it.
     * Rectangles are cell-aligned, so no font configuration or measurement happens here; the walk
     * mirrors the run segmentation in {@link #render} so both passes agree on every cell's style.
     */
    private void drawRowBackgroundAndCursor(Canvas canvas, TerminalRow lineObject, int[] palette,
                                            float y, int columns, int cursorX, int cursorColumns,
                                            boolean cursorLastRow, int cursorShape,
                                            Selection selection, int externalRow,
                                            boolean boldWithBright,
                                            boolean reverseVideo, float horizontalOffset,
                                            int cursorColor) {
        final char[] line = lineObject.mText;
        final int charsUsedInLine = lineObject.getSpaceUsed();
        final int defaultBackColor = palette[TextStyle.COLOR_INDEX_BACKGROUND];
        final float top = y - mFontLineSpacing;
        int pendingStartColumn = -1;
        int pendingEndColumn = -1;
        int pendingColor = 0;
        // Where the cursor's own shape goes, collected here and painted after the fills: over a
        // block it spans many cells, and a bar or an underline must be drawn once for the whole
        // span rather than once per cell.
        int cursorDrawColumn = -1;
        int cursorDrawColumns = 1;
        int currentCharIndex = 0;
        for (int column = 0; column < columns; ) {
            final char charAtIndex = line[currentCharIndex];
            final int charsForCodePoint = Character.isHighSurrogate(charAtIndex) ? 2 : 1;
            final long style = lineObject.getStyle(column);
            if (TextStyle.isBitmap(style)) {
                if (pendingStartColumn != -1) {
                    drawCellRect(canvas, pendingStartColumn, pendingEndColumn, top, y, horizontalOffset, pendingColor, mCellFillPaint);
                    pendingStartColumn = -1;
                }
                column += 1;
                currentCharIndex += charsForCodePoint;
                continue;
            }
            final int codePointWcWidth = lineObject.getDisplayWidthAt(currentCharIndex);
            final int cellColumns = Math.max(1, codePointWcWidth);
            final boolean insideCursor = cursorX >= 0
                && ((column >= cursorX && column < cursorX + cursorColumns)
                    || (codePointWcWidth == 2 && cursorX == column + 1));
            // A cell of a block is filled when its anchor is, which is how the rows under a tall
            // block come to be highlighted at all: the selection itself never reaches them.
            final boolean insideSelection = selection.covers(lineObject, externalRow, column);
            final boolean invertCursorTextColor = insideCursor
                && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK;
            final int backColor = (int) resolveRunColors(style, palette, boldWithBright,
                reverseVideo || invertCursorTextColor || insideSelection);
            if (insideCursor) {
                if (pendingStartColumn != -1) {
                    drawCellRect(canvas, pendingStartColumn, pendingEndColumn, top, y, horizontalOffset, pendingColor, mCellFillPaint);
                    pendingStartColumn = -1;
                }
                if (backColor != defaultBackColor)
                    drawCellRect(canvas, column, column + cellColumns, top, y, horizontalOffset, backColor, mCellFillPaint);
                if (cursorDrawColumn == -1) {
                    cursorDrawColumn = column;
                    cursorDrawColumns = cellColumns;
                }
            } else if (backColor != defaultBackColor) {
                if (pendingStartColumn != -1 && pendingColor == backColor) {
                    pendingEndColumn = column + cellColumns;
                } else {
                    if (pendingStartColumn != -1)
                        drawCellRect(canvas, pendingStartColumn, pendingEndColumn, top, y, horizontalOffset, pendingColor, mCellFillPaint);
                    pendingStartColumn = column;
                    pendingEndColumn = column + cellColumns;
                    pendingColor = backColor;
                }
            } else if (pendingStartColumn != -1) {
                drawCellRect(canvas, pendingStartColumn, pendingEndColumn, top, y, horizontalOffset, pendingColor, mCellFillPaint);
                pendingStartColumn = -1;
            }
            column += codePointWcWidth;
            currentCharIndex += charsForCodePoint;
            while (currentCharIndex < charsUsedInLine
                && lineObject.getDisplayWidthAt(currentCharIndex) <= 0) {
                currentCharIndex += Character.isHighSurrogate(line[currentCharIndex]) ? 2 : 1;
            }
        }
        if (pendingStartColumn != -1)
            drawCellRect(canvas, pendingStartColumn, pendingEndColumn, top, y, horizontalOffset, pendingColor, mCellFillPaint);
        if (cursorDrawColumn != -1) {
            // Over a block the span is the block's, so the fill covers all of it, the bar stands at
            // its left edge and the underline is drawn only on the row that is its bottom.
            final boolean overBlock = cursorColumns > 1;
            final int shapeColumn = overBlock ? cursorX : cursorDrawColumn;
            final int shapeColumns = overBlock ? cursorColumns : cursorDrawColumns;
            final float left = TextBlockGeometry.left(horizontalOffset, mFontWidth, shapeColumn);
            final float width = TextBlockGeometry.width(mFontWidth, shapeColumns);
            final float barWidth = overBlock ? mFontWidth / 4f : width / 4f;
            final float[] rect = mBlockCursorRect;
            if (TextBlockGeometry.cursorRect(cursorShape, left, width, barWidth, top, y,
                mFontLineSpacing, cursorLastRow, rect)) {
                mTextPaint.setColor(cursorColor);
                canvas.drawRect(rect[0], rect[1], rect[2], rect[3], mTextPaint);
            }
        }
    }

    /**
     * Draw one cell of box drawing, blocks, shades, braille, legacy eighths or Powerline geometry.
     *
     * <p>Only foreground ink is painted: the cell's background, its selection fill and the cursor
     * block were all laid down by the pass in {@link #render}. The cell's pixel bounds come from
     * {@link BoxGeometry#edge}, so this cell's edges are the same integers its neighbours computed
     * and a rule drawn across the screen has no seams in it.
     */
    private void drawSynthesizedCell(Canvas canvas, int codePoint, int column, int columns,
                                     float heightOffset, float horizontalOffset, int color) {
        final int cellLeft = BoxGeometry.edge(horizontalOffset, mFontWidth, column);
        final int cellRight = BoxGeometry.edge(horizontalOffset, mFontWidth, column + columns);
        final int cellBottom = Math.round(heightOffset);
        final int cellTop = cellBottom - mFontLineSpacing;
        final BoxGeometry.Segments segments = mBoxSegments;
        if (!BoxGeometry.fill(codePoint, cellLeft, cellTop, cellRight, cellBottom,
            mBoxDrawingPolicy.thicknessScales, mBoxDrawingPolicy.powerline, segments))
            return;
        mTextPaint.setColor(color);
        for (int i = 0; i < segments.rectCount; i++) {
            final int offset = i * 4;
            canvas.drawRect(segments.rects[offset], segments.rects[offset + 1],
                segments.rects[offset + 2], segments.rects[offset + 3], mTextPaint);
        }
        for (int i = 0; i < segments.dashCount; i++) {
            final int offset = i * 6;
            final int left = segments.dashRuns[offset];
            final int top = segments.dashRuns[offset + 1];
            final int right = segments.dashRuns[offset + 2];
            final int bottom = segments.dashRuns[offset + 3];
            final int period = segments.dashRuns[offset + 4];
            final int onLength = segments.dashRuns[offset + 5];
            final boolean horizontal = (right - left) >= (bottom - top);
            final int end = horizontal ? right : bottom;
            for (int at = horizontal ? left : top; at < end; at += period) {
                final int stop = Math.min(at + onLength, end);
                if (horizontal) canvas.drawRect(at, top, stop, bottom, mTextPaint);
                else canvas.drawRect(left, at, right, stop, mTextPaint);
            }
        }
        for (int i = 0; i < segments.dotCount; i++) {
            canvas.drawCircle(segments.dots[i * 2], segments.dots[i * 2 + 1], segments.dotRadius,
                mTextPaint);
        }
        int polygonPoint = 0;
        for (int i = 0; i < segments.polygonCount; i++) {
            final int vertices = segments.polygonSizes[i];
            mBoxPath.rewind();
            mBoxPath.moveTo(segments.polygonPoints[polygonPoint],
                segments.polygonPoints[polygonPoint + 1]);
            for (int vertex = 1; vertex < vertices; vertex++) {
                mBoxPath.lineTo(segments.polygonPoints[polygonPoint + vertex * 2],
                    segments.polygonPoints[polygonPoint + vertex * 2 + 1]);
            }
            mBoxPath.close();
            canvas.drawPath(mBoxPath, mTextPaint);
            polygonPoint += vertices * 2;
        }
        if (segments.capFilled) {
            for (int i = 0; i < segments.capCount; i++) {
                final int offset = i * 6;
                mBoxOval.set(segments.caps[offset], segments.caps[offset + 1],
                    segments.caps[offset + 2], segments.caps[offset + 3]);
                canvas.drawArc(mBoxOval, segments.caps[offset + 4], segments.caps[offset + 5],
                    true, mTextPaint);
            }
        }
        if (segments.diagonalCount > 0 || segments.arcCount > 0
            || (segments.capCount > 0 && !segments.capFilled)) {
            mTextPaint.setStyle(Paint.Style.STROKE);
            mTextPaint.setStrokeWidth(segments.strokeThickness);
            for (int i = 0; i < segments.diagonalCount; i++) {
                final int offset = i * 4;
                canvas.drawLine(segments.diagonals[offset], segments.diagonals[offset + 1],
                    segments.diagonals[offset + 2], segments.diagonals[offset + 3], mTextPaint);
            }
            for (int i = 0; i < segments.arcCount; i++) {
                final int offset = i * 6;
                mBoxPath.rewind();
                mBoxPath.moveTo(segments.arcs[offset], segments.arcs[offset + 1]);
                mBoxPath.quadTo(segments.arcs[offset + 2], segments.arcs[offset + 3],
                    segments.arcs[offset + 4], segments.arcs[offset + 5]);
                canvas.drawPath(mBoxPath, mTextPaint);
            }
            if (!segments.capFilled) {
                for (int i = 0; i < segments.capCount; i++) {
                    final int offset = i * 6;
                    mBoxOval.set(segments.caps[offset], segments.caps[offset + 1],
                        segments.caps[offset + 2], segments.caps[offset + 3]);
                    canvas.drawArc(mBoxOval, segments.caps[offset + 4], segments.caps[offset + 5],
                        false, mTextPaint);
                }
            }
            mTextPaint.setStyle(Paint.Style.FILL);
            mTextPaint.setStrokeWidth(0f);
        }
        for (int i = 0; i < segments.shadeCount; i++) {
            final int offset = i * 4;
            // The shade is the foreground at a reduced alpha, blended over whatever the background
            // pass already painted, so no second colour has to be resolved here.
            mTextPaint.setColor((segments.shadeAlphaPercents[i] * 255 / 100) << 24
                | (color & 0x00ffffff));
            canvas.drawRect(segments.shadeRects[offset], segments.shadeRects[offset + 1],
                segments.shadeRects[offset + 2], segments.shadeRects[offset + 3], mTextPaint);
        }
    }

    /**
     * Paints a find session over the transcript that has just been rendered: the selection under
     * everything, then every match with the current one lit brighter, then the copy-mode cursor.
     *
     * <p>It runs as its own pass rather than through the selection channel the screen render
     * already has, because that channel carries exactly one range and inverts the cells it covers.
     * A find highlight has to be able to cover dozens of ranges at once and must stay readable, so
     * these are translucent fills laid over the glyphs, in the row geometry the render loop uses.</p>
     */
    public final void renderFindOverlay(TerminalEmulator emulator, Canvas canvas, int topRow,
                                        TerminalFindOverlay overlay, float horizontalOffset,
                                        int extraRows) {
        if (emulator == null || overlay == null || !overlay.showsOn(emulator)) return;
        final int endRow = Math.min(topRow + emulator.mRows + extraRows, emulator.mRows);
        final int columns = emulator.mColumns;
        // Same origin as the screen render's first row, so a highlight lands on its own cells.
        final float firstRowTop = mFontLineSpacingAndAscent;
        final int cursorRow = overlay.rowNow(emulator, overlay.cursorRow);
        final int anchorRow = overlay.rowNow(emulator, overlay.anchorRow);

        if (overlay.selectionMode != TerminalFindOverlay.SELECTION_NONE && overlay.cursorVisible) {
            int first = Math.min(anchorRow, cursorRow);
            int last = Math.max(anchorRow, cursorRow);
            for (int row = Math.max(topRow, first); row <= Math.min(endRow - 1, last); row++) {
                int start;
                int end;
                switch (overlay.selectionMode) {
                    case TerminalFindOverlay.SELECTION_LINE:
                        start = 0;
                        end = columns - 1;
                        break;
                    case TerminalFindOverlay.SELECTION_BLOCK:
                        start = Math.min(overlay.anchorColumn, overlay.cursorColumn);
                        end = Math.max(overlay.anchorColumn, overlay.cursorColumn);
                        break;
                    default:
                        // Charwise runs from the anchor to the cursor, whole rows in between.
                        boolean forward = cursorRow > anchorRow
                            || (cursorRow == anchorRow
                            && overlay.cursorColumn >= overlay.anchorColumn);
                        int startRow = forward ? anchorRow : cursorRow;
                        int startCol = forward ? overlay.anchorColumn : overlay.cursorColumn;
                        int endRowSel = forward ? cursorRow : anchorRow;
                        int endCol = forward ? overlay.cursorColumn : overlay.anchorColumn;
                        start = row == startRow ? startCol : 0;
                        end = row == endRowSel ? endCol : columns - 1;
                        break;
                }
                drawOverlayRect(canvas, row, topRow, firstRowTop, start, end, horizontalOffset,
                    overlay.selectionColor);
            }
        }

        for (int i = 0; i < overlay.spans.size(); i++) {
            TerminalFindOverlay.Span span = overlay.spans.get(i);
            int spanRow = overlay.rowNow(emulator, span.row);
            if (spanRow < topRow || spanRow >= endRow) continue;
            drawOverlayRect(canvas, spanRow, topRow, firstRowTop, span.startColumn, span.endColumn,
                horizontalOffset, i == overlay.currentSpan ? overlay.currentMatchColor
                    : overlay.matchColor);
        }

        if (overlay.cursorVisible && cursorRow >= topRow && cursorRow < endRow) {
            drawOverlayRect(canvas, cursorRow, topRow, firstRowTop, overlay.cursorColumn,
                overlay.cursorColumn, horizontalOffset, overlay.cursorColor);
        }
    }

    /** One overlay span over inclusive columns, with the same pixel snapping as cell backgrounds. */
    private void drawOverlayRect(Canvas canvas, int row, int topRow, float firstRowTop,
                                 int startColumn, int endColumn, float horizontalOffset, int color) {
        if (endColumn < startColumn) return;
        float top = firstRowTop + (row - topRow) * mFontLineSpacing;
        // Its own paint: the text paint carries per-run typeface, skew and effects, and this pass
        // runs between frames of that state rather than inside it.
        drawCellRect(canvas, startColumn, endColumn + 1, top, top + mFontLineSpacing,
            horizontalOffset, color, mOverlayPaint);
    }

    /**
     * One run's cell background, or an overlay span, snapped to the pixel grid.
     *
     * <p>Cell edges land on fractional pixels at most font sizes, and an anti-aliased rect edge
     * covers its boundary pixel only partly. Two runs meeting there each paint their own half of
     * that pixel, which composites to less than full coverage — over an opaque terminal background
     * that is invisible, but over the glass panes (or any transparent surface) it reads as a thin
     * vertical line between powerline segments, and as a horizontal one between rows. Rounding both
     * edges with the same monotone function makes adjacent runs share one integer boundary, so the
     * fills tile exactly: no gap, no double coverage. This is the same pixel-snapping kitty and
     * alacritty apply to cell backgrounds.
     *
     * <p>The rounding only holds while the frame is drawn on whole pixels; a translation or a scale
     * between this canvas and the screen puts the shared edge back on a fraction. So the paint is
     * not anti-aliased either ({@link #solidFillPaint}): a non-anti-aliased fill takes exactly the
     * pixels whose centres it covers, and two fills sharing an edge split those pixels between
     * them wherever the edge lands.
     */
    private void drawCellRect(Canvas canvas, int startColumn, int endColumn, float top, float bottom,
                              float horizontalOffset, int color, Paint paint) {
        paint.setColor(color);
        canvas.drawRect(GridPixels.columnEdge(horizontalOffset, mFontWidth, startColumn),
            Math.round(top), GridPixels.columnEdge(horizontalOffset, mFontWidth, endColumn),
            Math.round(bottom), paint);
    }

    /** A fill paint without anti-aliasing, which {@code new Paint()} turns on by default. */
    private static Paint solidFillPaint() {
        Paint paint = new Paint();
        paint.setAntiAlias(false);
        paint.setStyle(Paint.Style.FILL);
        return paint;
    }

    /** Draw kitty-protocol cursors after the normal screen, so they do not perturb text run batching. */
    private void drawExtraCursors(TerminalEmulator emulator, Canvas canvas, TerminalContent screen, int[] palette,
                                  int topRow, int endRow, boolean boldWithBright, boolean reverseVideo,
                                  float horizontalOffset) {
        TerminalEmulator.ExtraCursor[] cursors = emulator.getExtraCursors();
        if (cursors.length == 0 || !emulator.shouldExtraCursorsBeVisible()) return;

        TerminalEmulator.ExtraCursorColor configuredCursor = emulator.getExtraCursorColor();
        TerminalEmulator.ExtraCursorColor configuredText = emulator.getExtraCursorTextColor();
        for (TerminalEmulator.ExtraCursor cursor : cursors) {
            if (cursor.row < topRow || cursor.row >= endRow || cursor.col < 0 || cursor.col >= emulator.mColumns)
                continue;
            TerminalRow row = screen.row(cursor.row);
            int startColumn = cursor.col;
            int startIndex = row.findStartOfColumn(startColumn);
            if (startColumn > 0 && startIndex == row.findStartOfColumn(startColumn - 1))
                startColumn--;
            startIndex = row.findStartOfColumn(startColumn);
            char[] text = row.mText;
            int codePoint = Character.isHighSurrogate(text[startIndex])
                ? Character.toCodePoint(text[startIndex], text[startIndex + 1]) : text[startIndex];
            int width = Math.max(1, row.getDisplayWidthAt(startIndex));
            int endColumn = Math.min(emulator.mColumns, startColumn + width);
            int endIndex = row.findStartOfColumn(endColumn);
            int chars = Math.max(1, endIndex - startIndex);
            long style = row.getStyle(startColumn);
            int shape = cursor.shape == 29 ? emulator.getCursorStyle() : kittyCursorShape(cursor.shape);
            // A picture's cell holds the picture's number where another holds its colours.
            long colors = TextStyle.isBitmap(style) ? TextStyle.NORMAL : style;
            int cellForeground = resolveCellColor(TextStyle.decodeForeColor(colors), palette);
            int cellBackground = resolveCellColor(TextStyle.decodeBackColor(colors), palette);
            if (reverseVideo ^ ((TextStyle.decodeEffect(colors) & TextStyle.CHARACTER_ATTRIBUTE_INVERSE) != 0)) {
                int swap = cellForeground;
                cellForeground = cellBackground;
                cellBackground = swap;
            }

            int cursorColor = resolveExtraColor(configuredCursor, palette,
                palette[TextStyle.COLOR_INDEX_CURSOR]);
            int textOverride = 0;
            boolean invertText = shape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK;
            if (configuredCursor.type == 1) {
                cursorColor = cellForeground;
                textOverride = cellBackground;
                invertText = false;
            } else if (configuredText.type == 1) {
                textOverride = cellBackground;
                invertText = false;
            } else if (configuredText.type == 2 || configuredText.type == 5) {
                textOverride = resolveExtraColor(configuredText, palette, cellBackground);
                invertText = false;
            }

            float y = mFontLineSpacingAndAscent + (cursor.row - topRow + 1) * mFontLineSpacing;
            // D2 for the kitty extra cursors too: standing anywhere on a block covers all of it.
            TerminalBuffer.TextBlock block = screen.textBlockAt(cursor.col, cursor.row);
            if (block != null) {
                drawExtraCursorOverBlock(canvas, screen, block, row, palette, topRow,
                    horizontalOffset, boldWithBright, reverseVideo, invertText, shape, cursorColor,
                    textOverride);
                continue;
            }
            if (TextStyle.isBitmap(style)) {
                drawCursorShape(canvas, horizontalOffset + startColumn * mFontWidth, y,
                    width * mFontWidth, shape, cursorColor);
                continue;
            }
            int effect = TextStyle.decodeEffect(style);
            boolean cellBold = (effect & (TextStyle.CHARACTER_ATTRIBUTE_BOLD
                | TextStyle.CHARACTER_ATTRIBUTE_BLINK)) != 0;
            boolean cellItalic = (effect & TextStyle.CHARACTER_ATTRIBUTE_ITALIC) != 0;
            SymbolMap symbolMap = symbolMapWithGlyphFor(codePoint);
            Typeface symbolTypeface = symbolMap == null ? null : symbolMap.typeface;
            if (mBoxDrawingPolicy.synthesizes(codePoint)) {
                // The overlay has to reach the same conclusion as the glyph pass. Drawing this cell
                // as text would stamp the font's idea of the code point — commonly a tofu — on top
                // of the geometry already painted for it.
                int overlayBackground = (int) resolveRunColors(style, palette, boldWithBright,
                    reverseVideo || invertText);
                float left = horizontalOffset + startColumn * mFontWidth;
                if (overlayBackground != palette[TextStyle.COLOR_INDEX_BACKGROUND]) {
                    mTextPaint.setColor(overlayBackground);
                    canvas.drawRect(Math.round(left), Math.round(y - mFontLineSpacing),
                        Math.round(left + width * mFontWidth), Math.round(y), mTextPaint);
                }
                drawCursorShape(canvas, left, y, width * mFontWidth, shape, cursorColor);
                if ((effect & TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE) == 0) {
                    int ink = (int) (resolveRunColors(style, palette, boldWithBright,
                        reverseVideo || invertText) >>> 32);
                    if (textOverride != 0) ink = textOverride;
                    if ((effect & TextStyle.CHARACTER_ATTRIBUTE_DIM) != 0)
                        ink = ContrastFloor.dim(ink, dimGround(overlayBackground,
                            palette[TextStyle.COLOR_INDEX_BACKGROUND]));
                    drawSynthesizedCell(canvas, codePoint, startColumn, width, y, horizontalOffset,
                        ink);
                }
                continue;
            }
            Typeface fallbackTypeface = fallbackTypefaceFor(codePoint, cellBold, cellItalic);
            String symbolFeatures = symbolFeaturesOf(symbolMap);
            String symbolVariations = symbolVariationsOf(symbolMap);
            configureFont(cellBold, cellItalic, symbolTypeface, fallbackTypeface, symbolVariations);
            float measured = mTextPaint.measureText(text, startIndex, chars);
            int decorationColor = row.hasDecorationColors() ? row.getDecorationColor(startColumn)
                : TextStyle.DECORATION_COLOR_DEFAULT;
            boolean hyperlink = row.hasHyperlinks() && row.getHyperlinkId(startColumn) != 0;
            drawTextRun(canvas, text, palette, y, startColumn, width, startIndex, chars, measured,
                cursorColor, shape, style, boldWithBright, reverseVideo || invertText, horizontalOffset,
                decorationColor, hyperlink, textOverride, symbolTypeface, fallbackTypeface,
                symbolFeatures, symbolVariations, true);
        }
    }

    private static int kittyCursorShape(int shape) {
        if (shape == 2) return TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR;
        if (shape == 3) return TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE;
        return TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK;
    }

    /** Select a real face when configured and synthesize only the missing style component. */
    private void configureFont(boolean bold, boolean italic) {
        configureFont(bold, italic, null);
    }

    /**
     * The typeface for {@code base} with {@code variations} applied, instantiated once and reused.
     *
     * <p>A scratch {@link Paint} is the only public way to instantiate a variation typeface from an
     * existing one; after {@code setFontVariationSettings} succeeds, its typeface is the instance.
     * Failures fall back to the un-instanced face, which is what the old inline path did too.
     */
    @Nullable
    private Typeface variationTypeface(@Nullable Typeface base, @Nullable String variations) {
        if (base == null || variations == null || variations.isEmpty()) return base;
        if (base == mLastVariationBase && variations.equals(mLastVariationAxes)) {
            return mLastVariationResult;
        }
        final Typeface result = variationTypefaceUncached(base, variations);
        mLastVariationBase = base;
        mLastVariationAxes = variations;
        mLastVariationResult = result;
        return result;
    }

    @Nullable
    private Typeface variationTypefaceUncached(Typeface base, String variations) {
        Typeface cached = mVariationTypefaces.get(base, variations);
        if (cached != null) return cached;
        Typeface resolved = base;
        try {
            Paint scratch = new Paint();
            scratch.setTypeface(base);
            if (scratch.setFontVariationSettings(variations)) {
                Typeface instantiated = scratch.getTypeface();
                if (instantiated != null) resolved = instantiated;
            }
        } catch (RuntimeException ignored) {
            // An unsupported axis must never take terminal rendering down; keep the base face.
        }
        mVariationTypefaces.put(base, variations, resolved);
        return resolved;
    }

    /**
     * The real face an SGR style renders with, before any synthetic bolding or skew. This is the
     * face the fallback chain measures its coverage against, and it mirrors the selection in
     * {@link #configureFont(boolean, boolean, Typeface, Typeface)}.
     */
    private Typeface primaryTypeface(boolean bold, boolean italic) {
        if (bold && italic) {
            if (mBoldItalicTypeface != null) return mBoldItalicTypeface;
            if (mItalicTypeface != null) return mItalicTypeface;
            if (mBoldTypeface != null) return mBoldTypeface;
            return mTypeface;
        }
        if (bold) return mBoldTypeface == null ? mTypeface : mBoldTypeface;
        if (italic) return mItalicTypeface == null ? mTypeface : mItalicTypeface;
        return mTypeface;
    }

    /**
     * The configured fallback face for a code point, or null to leave the run's own face — and
     * after it Android's platform fallback — in place.
     *
     * <p>Resolution is on the cell's base code point, never on a continuation of a cluster, which
     * is the same rule {@code symbol_map} follows: combining marks are eaten into the run their
     * base started, so they inherit that decision instead of making their own.
     */
    @Nullable
    private Typeface fallbackTypefaceFor(int codePoint, boolean bold, boolean italic) {
        if (mFallbackTypefaces.length == 0) return null;
        final int faceStyle = (bold ? 1 : 0) | (italic ? 2 : 0);
        final int index = mFallbackResolver.resolve(faceStyle, codePoint, mCoverage);
        return index == FallbackFontResolver.NO_OVERRIDE ? null : mFallbackTypefaces[index];
    }

    private void configureFont(boolean bold, boolean italic, @Nullable Typeface symbolTypeface) {
        configureFont(bold, italic, symbolTypeface, null);
    }

    private void configureFont(boolean bold, boolean italic, @Nullable Typeface symbolTypeface,
                               @Nullable Typeface fallbackTypeface) {
        configureFont(bold, italic, symbolTypeface, fallbackTypeface,
            symbolTypeface == null ? null : mFontVariations.symbols);
    }

    /**
     * Symbol fonts intentionally ignore SGR face synthesis, matching Kitty's explicit map.
     *
     * <p>{@code symbolVariations} is the resolved axis setting of the map that matched this cell
     * and is only used when {@code symbolTypeface} is non-null; face runs keep taking their axes
     * from {@link #mFontVariations}.
     */
    void configureFont(boolean bold, boolean italic, @Nullable Typeface symbolTypeface,
                       @Nullable Typeface fallbackTypeface,
                       @Nullable String symbolVariations) {
        Typeface desired;
        boolean fakeBold = false;
        boolean fakeItalic = false;
        if (symbolTypeface != null) {
            desired = symbolTypeface;
        } else if (bold && italic) {
            if (mBoldItalicTypeface != null) {
                desired = mBoldItalicTypeface;
            } else if (mItalicTypeface != null) {
                desired = mItalicTypeface;
                fakeBold = true;
            } else if (mBoldTypeface != null) {
                desired = mBoldTypeface;
                fakeItalic = true;
            } else {
                desired = mTypeface;
                fakeBold = true;
                fakeItalic = true;
            }
        } else if (bold) {
            desired = mBoldTypeface == null ? mTypeface : mBoldTypeface;
            fakeBold = mBoldTypeface == null;
        } else if (italic) {
            desired = mItalicTypeface == null ? mTypeface : mItalicTypeface;
            fakeItalic = mItalicTypeface == null;
        } else {
            desired = mTypeface;
        }
        if (symbolTypeface == null && fallbackTypeface != null) {
            // A chain entry is one face with no declared variants, so the SGR style the primary
            // face would have shown is synthesized on top of it rather than silently dropped.
            desired = fallbackTypeface;
            fakeBold = bold;
            fakeItalic = italic;
        }
        desired = variationTypeface(desired, symbolTypeface != null
            ? symbolVariations : mFontVariations.forRun(bold, italic, false));
        if (desired != mCurrentTypeface) {
            mTextPaint.setTypeface(desired);
            mCurrentTypeface = desired;
        }
        if (fakeBold != mCurrentFakeBold) {
            mTextPaint.setFakeBoldText(fakeBold);
            mCurrentFakeBold = fakeBold;
            mFontStyleWrites++;
        }
        if (fakeItalic != mCurrentFakeItalic) {
            mTextPaint.setTextSkewX(fakeItalic ? -0.35f : 0f);
            mCurrentFakeItalic = fakeItalic;
            mFontStyleWrites++;
        }
    }

    /** Whether the code point is in one of the three Unicode Private Use Areas. */
    static boolean isPrivateUse(int codePoint) {
        return (codePoint >= 0xE000 && codePoint <= 0xF8FF)
            || (codePoint >= 0xF0000 && codePoint <= 0xFFFFD)
            || (codePoint >= 0x100000 && codePoint <= 0x10FFFD);
    }

    /**
     * The map a code point draws from, kept whole so the run can use its own settings.
     *
     * <p>Called once per cell, so the answer is reached without walking the list wherever that is
     * possible: outside the union of every range there can be no match, and inside the range of the
     * map the previous cell matched — when no later map overlaps that one — the answer is that same
     * map. Everything else falls through to the ordered scan, where a later range still wins.
     */
    @Nullable
    SymbolMap symbolMapFor(int codePoint) {
        final int index = symbolMapIndexFor(codePoint);
        return index < 0 ? null : mSymbolMaps[index];
    }

    /**
     * The map that draws this code point, or null when the cell belongs to the normal chain.
     *
     * <p>A mapped range wider than its font's cmap is the common case — the app's own drop-in maps
     * the whole private-use area to one symbols face, and a Nerd Font's coverage of it is full of
     * holes — so the map that owns a range is not always the map that can draw it. The winner is
     * the latest map whose range covers the code point <em>and</em> whose face has the glyph, so a
     * narrow map declared under a broad one still draws its own icons. This is what makes
     * precedence work as written: the broad drop-in outranks an earlier narrow map for every code
     * point it can actually draw, and hands back the ones it cannot.
     *
     * <p>Only when no covering map can draw the code point does the cell go to
     * {@link #fallbackTypefaceFor} and then to Android's own fallback, as any other cell would.
     */
    @Nullable
    SymbolMap symbolMapWithGlyphFor(int codePoint) {
        final int index = symbolMapIndexFor(codePoint);
        if (index < 0) return null;
        if (drawable(index, codePoint)) return mSymbolMaps[index];
        // Only reached for a code point the owning map has no glyph for, which used to be a tofu,
        // so the scan back costs nothing that was previously being spent well.
        for (int i = index - 1; i >= 0; i--) {
            SymbolMap map = mSymbolMaps[i];
            if (codePoint >= map.firstCodePoint && codePoint <= map.lastCodePoint
                && drawable(i, codePoint)) return map;
        }
        return null;
    }

    private boolean drawable(int index, int codePoint) {
        return mSymbolGlyphs == null
            || mSymbolGlyphs.covers(mSymbolMapFaceIndex[index], codePoint, mSymbolCoverage);
    }

    private int symbolMapIndexFor(int codePoint) {
        if (codePoint < mSymbolMapsFirstCodePoint || codePoint > mSymbolMapsLastCodePoint)
            return -1;
        final int last = mLastSymbolMapIndex;
        if (last >= 0 && codePoint >= mSymbolMaps[last].firstCodePoint
            && codePoint <= mSymbolMaps[last].lastCodePoint) return last;
        // Repeated directives are ordered; a later overlapping range wins.
        for (int i = mSymbolMaps.length - 1; i >= 0; i--) {
            SymbolMap map = mSymbolMaps[i];
            if (codePoint >= map.firstCodePoint && codePoint <= map.lastCodePoint) {
                if (mSymbolMapIsExclusive[i]) mLastSymbolMapIndex = i;
                return i;
            }
        }
        return -1;
    }

    /**
     * The extra-cursor overlay over a text sizing block: the cursor shape across every row of the
     * block — filled, a bar down its left edge, or an underline along its bottom — and then the
     * block's own text again on top, in whatever colour the overlay imposes.
     */
    private void drawExtraCursorOverBlock(Canvas canvas, TerminalContent screen,
                                          TerminalBuffer.TextBlock block, TerminalRow lineObject,
                                          int[] palette, int topRow, float horizontalOffset,
                                          boolean boldWithBright, boolean reverseVideo,
                                          boolean invertText, int shape, int cursorColor,
                                          int textOverride) {
        final float blockLeft = TextBlockGeometry.left(horizontalOffset, mFontWidth, block.column);
        final float blockWidth = TextBlockGeometry.width(mFontWidth, block.columns);
        final float[] rect = mBlockCursorRect;
        final long style = lineObject.getStyle(block.column);
        final int overlayBackground = (int) resolveRunColors(style, palette, boldWithBright,
            reverseVideo || invertText);
        for (int i = 0; i < block.rows; i++) {
            final float rowBottom = mFontLineSpacingAndAscent
                + (block.row + i - topRow + 1) * mFontLineSpacing;
            final float rowTop = rowBottom - mFontLineSpacing;
            if (overlayBackground != palette[TextStyle.COLOR_INDEX_BACKGROUND]) {
                mTextPaint.setColor(overlayBackground);
                canvas.drawRect(blockLeft, rowTop, blockLeft + blockWidth, rowBottom, mTextPaint);
            }
            if (TextBlockGeometry.cursorRect(shape, blockLeft, blockWidth, mFontWidth / 4f,
                rowTop, rowBottom, mFontLineSpacing, i == block.rows - 1, rect)) {
                mTextPaint.setColor(cursorColor);
                canvas.drawRect(rect[0], rect[1], rect[2], rect[3], mTextPaint);
            }
        }
        drawTextBlock(canvas, screen, block, lineObject, palette,
            mFontLineSpacingAndAscent + (block.row - topRow + 1) * mFontLineSpacing, block.row,
            horizontalOffset, boldWithBright, reverseVideo || invertText, textOverride);
    }

    private static int resolveCellColor(int color, int[] palette) {
        return (color & 0xff000000) == 0xff000000 ? color : palette[color];
    }

    private static int resolveExtraColor(TerminalEmulator.ExtraCursorColor color, int[] palette, int fallback) {
        if (color.type == 2) return color.value;
        if (color.type == 5) return palette[color.value & 0xff];
        return fallback;
    }

    private void drawCursorShape(Canvas canvas, float left, float bottom, float width, int shape, int color) {
        float top = bottom - mFontLineSpacing;
        float right = left + width;
        if (shape == TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE)
            top = bottom - mFontLineSpacing / 4f;
        else if (shape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR)
            right = left + width / 4f;
        mTextPaint.setColor(color);
        canvas.drawRect(left, top, right, bottom, mTextPaint);
    }

    /**
     * Draw one underline variant across a run, between the text baseline and the bottom of the cell.
     *
     * @param cellBottom the y coordinate of the bottom of the cell row.
     * @param descent    the distance from the baseline to {@code cellBottom}.
     */
    private void drawUnderline(Canvas canvas, float left, float right, float cellBottom, int descent, int underlineStyle, int color) {
        if (right <= left || descent <= 0)
            return;
        final float thickness = Math.min(mDecorationThickness, Math.max(1f, descent / 3f));
        final float baseline = cellBottom - descent;
        // Keep every variant inside its own cell, so that a decoration never bleeds into the row below.
        final float cellTop = cellBottom - mFontLineSpacing;
        final float top = clamp(cellTop + mUnderlinePositionFromTop, baseline,
            cellBottom - thickness);
        mTextPaint.setColor(color);
        switch(underlineStyle) {
            case TextStyle.UNDERLINE_STYLE_DOUBLE:
                {
                    float lineThickness = Math.max(1f, thickness * 0.6f);
                    float first = clamp(top, baseline, cellBottom - 3f * lineThickness);
                    float second = Math.min(first + 2f * lineThickness, cellBottom - lineThickness);
                    canvas.drawRect(left, first, right, first + lineThickness, mTextPaint);
                    canvas.drawRect(left, second, right, second + lineThickness, mTextPaint);
                    break;
                }
            case TextStyle.UNDERLINE_STYLE_CURLY:
                {
                    float amplitude = Math.max(0.5f, Math.min(thickness, descent * 0.2f));
                    float centerY = clamp(top + amplitude, baseline + amplitude,
                        cellBottom - amplitude - thickness / 2f);
                    float halfPeriod = Math.max(2f, thickness * 2.5f);
                    mDecorationPath.rewind();
                    mDecorationPath.moveTo(left, centerY);
                    boolean up = true;
                    for (float x = left; x < right; x += halfPeriod) {
                        float next = Math.min(x + halfPeriod, right);
                        float controlY = up ? (centerY - amplitude * 2f) : (centerY + amplitude * 2f);
                        mDecorationPath.quadTo((x + next) / 2f, controlY, next, centerY);
                        up = !up;
                    }
                    mTextPaint.setStyle(Paint.Style.STROKE);
                    mTextPaint.setStrokeWidth(thickness);
                    canvas.drawPath(mDecorationPath, mTextPaint);
                    mTextPaint.setStyle(Paint.Style.FILL);
                    mTextPaint.setStrokeWidth(0f);
                    break;
                }
            case TextStyle.UNDERLINE_STYLE_DOTTED:
            case TextStyle.UNDERLINE_STYLE_DASHED:
                {
                    // Dashes are drawn with drawLine(), the one form hardware acceleration accepts a
                    // DashPathEffect on across all supported API levels.
                    mTextPaint.setStyle(Paint.Style.STROKE);
                    mTextPaint.setStrokeWidth(thickness);
                    mTextPaint.setPathEffect((underlineStyle == TextStyle.UNDERLINE_STYLE_DOTTED) ? mDottedEffect : mDashedEffect);
                    float lineY = top + thickness / 2f;
                    canvas.drawLine(left, lineY, right, lineY, mTextPaint);
                    mTextPaint.setPathEffect(null);
                    mTextPaint.setStyle(Paint.Style.FILL);
                    mTextPaint.setStrokeWidth(0f);
                    break;
                }
            default:
                canvas.drawRect(left, top, right, top + thickness, mTextPaint);
                break;
        }
    }

    /** Draw a bounded, configurable strikethrough without relying on Paint's fixed metrics. */
    private void drawStrikethrough(Canvas canvas, float left, float right, float cellBottom,
                                   int color) {
        if (right <= left)
            return;
        float cellTop = cellBottom - mFontLineSpacing;
        float center = clamp(cellTop + mStrikethroughPositionFromTop,
            cellTop + mStrikethroughThickness / 2f,
            cellBottom - mStrikethroughThickness / 2f);
        mTextPaint.setColor(color);
        canvas.drawRect(left, center - mStrikethroughThickness / 2f,
            right, center + mStrikethroughThickness / 2f, mTextPaint);
    }

    /**
     * Draws the rows' text and background recordings into {@code canvas}, for a holder that keeps
     * them in the window's render tree while the view itself is hidden: the renderer drops a
     * recording no drawn node holds, and a hidden view's own node is not drawn. The caller draws
     * them where nothing is painted. Image rows are left to go: their recordings hold pixels,
     * which stay within the image store's budget only while drawn.
     */
    public void drawKeptRows(@NonNull Canvas canvas) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q
            || mRowNodes == null) return;
        TerminalRowNodes nodes = mRowNodes;
        for (int slot = 0; slot < nodes.size(); slot++) {
            if (nodes.background(slot).hasDisplayList()) canvas.drawRenderNode(nodes.background(slot));
            if (nodes.glyphs(slot).hasDisplayList()) canvas.drawRenderNode(nodes.glyphs(slot));
        }
    }

    /** Lets go of the rows' image recordings and the pixels they hold; a row shown again records its own. */
    void dropRowImages() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q || mRowNodes == null) return;
        for (int slot = 0; slot < mRowNodes.size(); slot++) mRowNodes.images(slot).discardDisplayList();
    }

    /** Whether any row's recording is still held: one the window's renderer dropped is not. */
    boolean holdsRows() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q || mRowNodes == null) return false;
        for (int slot = 0; slot < mRowNodes.size(); slot++) {
            if (mRowNodes.glyphs(slot).hasDisplayList()) return true;
        }
        return false;
    }

    /**
     * How many of the visible rows the last frame had to draw again. Everything else was replayed
     * from the recording it already had.
     */
    int rowsRecordedLastFrame() {
        return mRowsRecordedLastFrame;
    }

    /**
     * How many of the visible rows the last frame re-recorded image draws for. Zero on the direct
     * path, where a row's images are drawn inline with its glyphs.
     */
    int imageRowsRecordedLastFrame() {
        return mImageRowsRecordedLastFrame;
    }

    /** How many rows currently hold a recording, for tests. */
    int cachedRowCount() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q
            || mRowNodes == null)
            return 0;
        return mRowNodes.size();
    }

    /**
     * Drop the per-row recordings this renderer holds. A renderer that has been replaced never
     * draws again, and its display lists hold on to every bitmap and paint they recorded.
     */
    public void release() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
            && mRowNodes != null) {
            mRowNodes.discard();
        }
        mRowNodes = null;
        mRowCache.invalidate();
        mImageGenerationSource = null;
        mRowsRecordedLastFrame = 0;
        mImageRowsRecordedLastFrame = 0;
    }

    private void recordCursorBlock(int cursorRow, int cursorCol,
                                   @Nullable TerminalBuffer.TextBlock block) {
        mCursorBlockAtRow = cursorRow;
        mCursorBlockAtColumn = cursorCol;
        if (block == null) {
            mCursorBlockRows = 0;
            return;
        }
        mCursorBlockRow = block.row;
        mCursorBlockColumn = block.column;
        mCursorBlockRows = block.rows;
        mCursorBlockColumns = block.columns;
    }

    /**
     * The text sizing block a cursor at ({@code cursorRow}, {@code cursorCol}) stands in, copied
     * into {@code out} as {@code row, column, rows, columns}, the row external and negative when
     * the block's top has scrolled into the transcript. It is the block the last frame drew the
     * cursor over; only when the cursor has moved since that frame (the trail's frame callback can
     * run ahead of the frame that draws a move) is it looked up on the screen now, and kept for
     * the calls after.
     *
     * @return false when the cursor stands in no block.
     */
    public boolean copyCursorBlock(@NonNull TerminalContent screen, int cursorRow, int cursorCol,
                                   @NonNull int[] out) {
        if (cursorRow != mCursorBlockAtRow || cursorCol != mCursorBlockAtColumn)
            recordCursorBlock(cursorRow, cursorCol, screen.textBlockAt(cursorCol, cursorRow));
        if (mCursorBlockRows <= 0) return false;
        out[0] = mCursorBlockRow;
        out[1] = mCursorBlockColumn;
        out[2] = mCursorBlockRows;
        out[3] = mCursorBlockColumns;
        return true;
    }

    /** @return true when the flag changed, so the caller can skip a needless invalidate */
    public boolean setCursorSuppressed(boolean suppressed) {
        if (mCursorSuppressed == suppressed) return false;
        mCursorSuppressed = suppressed;
        return true;
    }

    public boolean isCursorSuppressed() {
        return mCursorSuppressed;
    }

    public float getFontWidth() {
        return mFontWidth;
    }

    public int getFontLineSpacing() {
        return mFontLineSpacing;
    }

    public int getFontLineSpacingAndAscent() {
        return mFontLineSpacingAndAscent;
    }

}
