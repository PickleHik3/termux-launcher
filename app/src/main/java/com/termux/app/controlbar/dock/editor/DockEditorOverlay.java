package com.termux.app.controlbar.dock.editor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Drag;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Target;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Box;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Item;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Row;
import com.termux.app.launcher.widget.WidgetEditChrome;
import com.termux.app.launcher.widget.WidgetEditPolicy;
import com.termux.app.material.M3;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.things.ResizeBracket;

import java.util.ArrayList;
import java.util.List;

/**
 * What the Dock editor draws over the live Dock, from the stage's geometry: a dashed outline round
 * every row and every button or block, a dot in each empty cell, a handle at each row's left edge,
 * the selection's accent ring with its two bar handles, the drag's ghost, and the page line under
 * the rows. The paints are widget editing's ({@code WidgetEditOverlayView}). It takes the touches
 * on the Dock's card and nothing else; the gesture policy decides, the controller steps.
 *
 * <p>Everything drawn is worked out in {@link #update} when the geometry or the selection changes;
 * a drag moves only the ghost and invalidates only this view. Nothing repaints at rest.
 */
final class DockEditorOverlay extends View {

    /** The page line's height under the rows, dp; the stage keeps that room in the card. */
    static final float PAGE_LINE_DP = com.termux.app.controlbar.DockButtonRows.STAGE_LINE_DP;
    /** The row handle: its touch width at the row's left edge, and the drawn bar, dp. */
    static final int ROW_HANDLE_DP = 16;
    private static final float ROW_HANDLE_BAR_W_DP = 4f;
    private static final float ROW_HANDLE_BAR_H_DP = 18f;
    /** The Dock grip's length along the card's top edge, dp. */
    private static final float CELL_RADIUS_DP = 10f;
    private static final float PAGE_DOT_DP = 6f;
    private static final float PAGE_DOT_GAP_DP = 10f;
    /** The room between a carried item's bottom edge and the finger, dp: the drop outline shows in it. */
    static final float CARRY_GAP_DP = 16f;
    /** The board's row numbers, made once (a Dock shows at most four rows). */
    /** The corner handle's touch box, and the dot drawn at the corner, dp. */
    static final float CORNER_HIT_DP = ResizeBracket.HIT_DP;
    private static final float CORNER_DOT_DP = 14f;
    /** The bin pill: its size, its glyph, and the room between it and the Dock's card, dp. */
    private static final float BIN_WIDTH_DP = 76f;
    private static final float BIN_HEIGHT_DP = 44f;
    private static final float BIN_GLYPH_DP = 22f;
    private static final float BIN_GAP_DP = 14f;

    /**
     * Who shows the bin while something is carried, when it is not this view: the editor's bar
     * ({@link #binRect} non-null). Null rect: the overlay draws its own pill centred above the Dock.
     */
    interface CarryHost {
        /** An item (or selection) is picked up ({@code carrying}) or let go. */
        void onCarry(boolean carrying);

        /**
         * The carried item ({@code item}, null once let go): the host draws its own picture at the
         * ghost's place, at the size of the shape the Dock draws for it.
         */
        default void onCarried(@Nullable DockEditorStage.Item item) {
        }

        /** The bin's rectangle in this view's coordinates, or null for the overlay's own pill. */
        @Nullable RectF binRect();

        /** The finger came over the bin or left it. */
        void onBinHover(boolean over);

        /** The carried item stands at {@code rect} (this view's drawn px; null: none), its drop refused or not. */
        default void onGhost(@Nullable RectF rect, @NonNull String label, boolean refused) {
        }

        /** The refusal's words while carrying, or null for none: the host says them above its ground. */
        default void onWords(@Nullable String words) {
        }
    }

    @NonNull private final DockEditorController mController;
    @NonNull private final DockEditorGestures mGestures;
    private final float mDensity;
    private final int mSlop;

    private final Paint mRowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPlatePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRowHandlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGhostFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGhostStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The landing outline where the item fits (a drop's cells, a tapped free cell): the fits role. */
    private final Paint mFitsFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFitsStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    // Where a carried group would land.
    private final RectF mGroupAim = new RectF();
    private boolean mHasGroupAim;
    private boolean mGroupAimFits;
    /** The board's top row: its small label in the corner of a free first cell, and a dashed line under it while it is empty. */
    private final Paint mTopLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTopLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTopGroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path mTopLine = new android.graphics.Path();
    @NonNull private String mTopLabel = "";
    private boolean mTopLabelShown;
    private int mTopRow = -1;
    /** Where the rows that show only while typing wear their keyboard, at the Dock's edge. */
    private final List<android.graphics.PointF> mTypingMarks = new ArrayList<>();
    @Nullable private Drawable mTypingGlyph;
    private static final float TYPING_DISC_DP = 20f;
    private static final float TYPING_GLYPH_DP = 14f;
    private float mTopLabelX;
    private float mTopLabelY;
    private static final float TOP_LABEL_SP = 12f;
    private static final float TOP_DASH_DP = 4f;
    private final Paint mAccentText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPageDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRefusedStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRefusedFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBinOverFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBinFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBinRim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The places for a new row: every outline, and the plus in the middle of each. */
    private final android.graphics.Path mNewRowLines = new android.graphics.Path();
    private final android.graphics.Path mNewRowPluses = new android.graphics.Path();
    private final Paint mNewRowPlusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The places drawn now; empty where the Dock takes no row more. */
    @NonNull private List<DockEditorStage.NewRow> mNewRows = java.util.Collections.emptyList();
    private boolean mTakesRow;
    /** The row a carry over one of them would make, or -1, and whether it may. */
    private int mNewRowAim = -1;
    private boolean mNewRowAimFits;
    /** The place a press went down on, or null. */
    @Nullable private DockEditorStage.NewRow mDownNewRow;
    private final int mInk;
    private final int mOnError;

    /** Worked out in {@link #update}. */
    @NonNull private Geometry mGeometry = Geometry.EMPTY;
    @NonNull private Selection mSelection = Selection.NONE;
    private final List<RectF> mRowRects = new ArrayList<>();
    private final List<RectF> mCellRects = new ArrayList<>();
    /**
     * On the board, which of {@link #mCellRects} stand for a selected item: those wear their ring
     * and no plate. The others' plates show the cells each item takes, its reserved area.
     */
    private final List<Boolean> mCellSelected = new ArrayList<>();
    /** {@link #boardOutlines}, gathered once per change so a draw allocates nothing. */
    private final List<RectF> mBoardOutlines = new ArrayList<>();
    /** The board's items whose kind is drawn in another row, by name: a blank plate is not told from another. */
    private final List<StandIn> mStandIns = new ArrayList<>();

    /** An item's name in the middle of its plate. */
    static final class StandIn {
        @NonNull final String name;
        final float x;
        final float y;

        StandIn(@NonNull String name, float x, float y) {
            this.name = name;
            this.x = x;
            this.y = y;
        }
    }
    private final List<RectF> mRowHandles = new ArrayList<>();
    private final List<RectF> mRings = new ArrayList<>();
    /** The corner radius each ring is drawn with: the plate's for an item, the cell's for a row. */
    private final List<Float> mRingRadii = new ArrayList<>();
    private int mSelectedRowHandle = -1;
    @NonNull private float[] mDots = new float[0];
    private final RectF mSingle = new RectF();
    private boolean mHasSingle;
    private final RectF mScratch = new RectF();
    /** The page line: shown, its words, the add-page word's rectangle, the dots' centres. */
    private boolean mPageLine;
    @NonNull private String mPageText = "";
    @NonNull private float[] mPageDotX = new float[0];
    private float mPageLineY;
    private int mPageInFront;
    /** The page count the last update was worked out for (the dots exist only with a page line). */
    private int mPageCount = -1;

    /** A button held from the sheet or the table: the cells it would take (its picture under the finger is the sheet's). */
    @Nullable private DockEditorController.Placement mHeldPlace;
    private boolean mHeldPlaceSet;

    /** A carry under way: the item, where the finger holds it, the lifted ghost, the label and the bin. */
    private boolean mCarrying;
    @Nullable private Item mCarryItem;
    private float mCarryGrabX;
    private float mCarryGrabY;
    private final RectF mCarryRect = new RectF();
    @NonNull private String mCarryLabel = "";
    private boolean mCarryRefused;
    private boolean mOverBin;
    @Nullable private Box mBin;
    private final RectF mBinRect = new RectF();
    private boolean mBinHosted;
    @Nullable private Drawable mBinGlyph;
    @Nullable private CarryHost mCarryHost;
    /** The corner handle's drag: the size it would give, and whether the kind may be tall. */
    @Nullable private DockEditorGestures.Size mSize;
    private boolean mCornerTall;
    /** The lines the finger asks of the top edge it pulls; 0 while it pulls none. */
    private int mPulled;
    /** Where a press on an item stands before a carry: down, held, carrying, or spent by a slip. */
    @NonNull private DockEditorGestures.Hold mHold = DockEditorGestures.Hold.PRESSED;

    /** The touch under way. */
    @Nullable private Target mDown;
    private Drag mDrag = Drag.NONE;
    private boolean mDragging;
    private float mDownX;
    /** Where the press began on the screen: a menu opens there on a hold. */
    private float mDownRawX;
    private float mDownRawY;
    private long mDownTime;
    /** Where a sideways swipe from an empty cell turns its row's pages (the Dock editor's own row swipe). */
    interface RowSwipe {
        /** A swipe began on row {@code row}; false when that row has no pages to turn. */
        boolean begin(int row, float downX, float downY, float x, float y, long downTime);

        void move(float x, float y);

        void end(boolean canceled);
    }

    @Nullable private RowSwipe mRowSwipe;
    private boolean mRowSwiping;
    private float mDownY;
    @Nullable private RectF mGhost;
    private boolean mGhostValid = true;
    @Nullable private DockEditorGestures.Drop mDrop;
    @Nullable private DockEditorGestures.Span mSpan;
    private int mRowTarget = -1;
    private int mDownPageDot = -1;
    /** An unselected item pressed while others are selected: a hold that long adds it. */
    @Nullable private Target mLongPressTarget;
    private final Runnable mLongPress = this::onLongPress;

    /**
     * Edit mode's one touch owner takes the presses on the Dock's things and drives the gestures
     * here ({@link #beginDriven}); this view then takes only the page line's taps itself.
     */
    private boolean mOwnedElsewhere;
    /** A refusal said where the finger let go, and where. */
    @Nullable private String mSaid;
    private float mSaidX;
    private float mSaidY;
    private float mLastX;
    private float mLastY;
    private final RectF mSaidBox = new RectF();
    private final Paint mSaidFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSaidText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable mUnsay = () -> {
        mSaid = null;
        invalidate();
    };
    /** How long a refusal stays at the drop point, ms. */
    static final long SAID_MS = 2600L;

    private void onLongPress() {
        Target target = mLongPressTarget;
        mLongPressTarget = null;
        if (target == null || mDragging) return;
        // A hold on an empty cell lifts its row (a tap there picks it): the finger
        // then carries the row to another row's place, the top row's included.
        if (DockEditorGestures.heldDragOf(target) == Drag.MOVE_ROW) {
            mDrag = Drag.MOVE_ROW;
            mDragging = true;
            mRowTarget = -1;
            tick();
            track(mLastX, mLastY);
            return;
        }
        if (target.kind == DockEditorGestures.Kind.EMPTY_CELL) return;
        // An item: the hold fires, the finger ticks; a release now adds it, travel carries it.
        mHold = DockEditorGestures.holdFired(mHold);
        tick();
    }

    /** The tick of a hold that fired (edit mode's touch owner calls it too, for the Dock's things). */
    void tick() {
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    void setCarryHost(@Nullable CarryHost host) {
        mCarryHost = host;
    }

    /** Whether this draws Arrange's board: no dashed rows, only its items' outlines; no row grips. */
    private boolean mBoard;
    /** The board's policy: no row grip inside the card. */
    @NonNull private DockEditorGestures mBoardGestures;
    /** Overlay px to where the shell draws the Dock now (Arrange's pose), applied to the whole drawing. */
    private final android.graphics.Matrix mBoardMatrix = new android.graphics.Matrix();

    /** Arrange's board ({@code board}) or nothing of the kind: the rows' grips go. */
    void setBoard(boolean board) {
        if (mBoard == board) return;
        mBoard = board;
        update();
        invalidate();
    }

    /**
     * Draws over the Dock where the shell's transform stands it: a point of this view maps to
     * {@code (p - pivot) * scale + pivot + translation}, {@code pivot} in this view's px.
     */
    void setBoardTransform(float scale, float pivotX, float pivotY, float translationX, float translationY) {
        float[] now = mMatrixValues;
        mBoardMatrix.getValues(now);
        float dx = pivotX * (1f - scale) + translationX;
        float dy = pivotY * (1f - scale) + translationY;
        if (now[android.graphics.Matrix.MSCALE_X] == scale && now[android.graphics.Matrix.MTRANS_X] == dx
            && now[android.graphics.Matrix.MTRANS_Y] == dy) return;
        mBoardMatrix.setScale(scale, scale);
        mBoardMatrix.postTranslate(dx, dy);
        if (!mBoardMatrix.invert(mBoardInverse)) mBoardInverse.reset();
        invalidate();
    }

    private final float[] mMatrixValues = new float[9];
    private final android.graphics.Matrix mBoardInverse = new android.graphics.Matrix();
    private final float[] mTouchPoint = new float[2];

    /** The gesture policy with this device's corner box and reading direction. */
    @NonNull
    static DockEditorGestures gesturesFor(@NonNull Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        boolean rtl = context.getResources().getConfiguration().getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        return new DockEditorGestures(WidgetEditChrome.HANDLE_HIT_DP * density, ROW_HANDLE_DP * density,
            CORNER_HIT_DP * density, rtl);
    }


    DockEditorOverlay(@NonNull Context context, @NonNull DockEditorController controller, int dockInk) {
        super(context);
        mController = controller;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mGestures = gesturesFor(context);
        mBoardGestures = mGestures.withoutRowGrips();
        int primary = M3.primary(context);
        int onSurface = dockInk;
        mInk = onSurface;
        int error = com.google.android.material.color.MaterialColors.getColor(context,
            androidx.appcompat.R.attr.colorError, 0xFFB3261E);
        mOnError = com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnError, 0xFFFFFFFF);
        mRefusedStroke.setStyle(Paint.Style.STROKE);
        mRefusedStroke.setStrokeWidth(2f * mDensity);
        mRefusedStroke.setColor(error);
        mRefusedFill.setColor(M3.stateLayer(error, M3.STATE_DRAGGED));
        mBinOverFill.setColor(error);
        mBinFill.setColor(EditSurfaceLook.raisedFill(context));
        mBinRim.setStyle(Paint.Style.STROKE);
        mBinRim.setStrokeWidth(EditSurfaceLook.raisedRimPx(context));
        mBinRim.setColor(EditSurfaceLook.raisedRim(context));
        mCornerPaint.setStyle(Paint.Style.FILL);
        mCornerPaint.setColor(primary);
        mCornerPaint.setShadowLayer(1.5f * mDensity, 0f, 1f * mDensity, 0x80000000);
        android.graphics.DashPathEffect dash = new android.graphics.DashPathEffect(
            new float[] {4f * mDensity, 3f * mDensity}, 0f);
        mRowPaint.setStyle(Paint.Style.STROKE);
        mRowPaint.setStrokeWidth(1.5f * mDensity);
        mRowPaint.setColor(DockEditorLook.withAlpha(onSurface, 0x99));
        mRowPaint.setPathEffect(dash);
        mCellPaint.set(mRowPaint);
        mCellPaint.setStrokeWidth(1f * mDensity);
        mCellPaint.setColor(DockEditorLook.withAlpha(onSurface, 0x66));
        mDotPaint.setColor(DockEditorLook.withAlpha(onSurface, 0x66));
        mDotPaint.setStrokeWidth(2.8f * mDensity);
        mDotPaint.setStrokeCap(Paint.Cap.ROUND);
        mPlatePaint.setColor(DockEditorLook.withAlpha(onSurface, 0x12));
        mCellFreeFill.setColor(DockEditorLook.withAlpha(onSurface, 0x24));
        mCellFreeStroke.setStyle(Paint.Style.STROKE);
        mCellFreeStroke.setStrokeWidth(mDensity);
        mCellFreeStroke.setColor(DockEditorLook.withAlpha(onSurface, 0x59));
        mCellTakenStroke.set(mCellFreeStroke);
        mCellTakenStroke.setColor(DockEditorLook.withAlpha(onSurface, 0x1F));
        mRingPaint.setStyle(Paint.Style.STROKE);
        mRingPaint.setStrokeWidth(2f * mDensity);
        mRingPaint.setColor(primary);
        mHandlePaint.setStyle(Paint.Style.FILL);
        mHandlePaint.setColor(primary);
        mHandlePaint.setShadowLayer(1.5f * mDensity, 0f, 1f * mDensity, 0x80000000);
        mRowHandlePaint.setColor(DockEditorLook.withAlpha(onSurface, 0x99));
        mGhostStroke.setStyle(Paint.Style.STROKE);
        mGhostStroke.setStrokeWidth(1.5f * mDensity);
        mGhostStroke.setColor(primary);
        mGhostFill.setColor(M3.stateLayer(primary, M3.STATE_DRAGGED));
        int fits = EditSurfaceLook.fits(context);
        mFitsStroke.set(mGhostStroke);
        mFitsStroke.setColor(fits);
        mFitsFill.setColor(M3.stateLayer(fits, M3.STATE_DRAGGED));
        float textSize = 12f * context.getResources().getDisplayMetrics().scaledDensity;
        mTextPaint.setColor(DockEditorLook.withAlpha(onSurface, 0xCC));
        mTextPaint.setTextSize(textSize);
        // It stands on the wallpaper, whatever that is: a ground the ink reads on goes under it.
        boolean lightInk = androidx.core.graphics.ColorUtils.calculateLuminance(onSurface | 0xFF000000) > 0.4;
        mTopGroundPaint.setColor(lightInk ? 0x99131419 : 0x99F3F2F9);
        mTopLabelPaint.setColor(DockEditorLook.withAlpha(onSurface, 0xCC));
        mTopLabelPaint.setTextSize(TOP_LABEL_SP * getResources().getDisplayMetrics().scaledDensity);
        mTopLabelPaint.setTextAlign(Paint.Align.CENTER);
        mTopLinePaint.setStyle(Paint.Style.STROKE);
        mTopLinePaint.setStrokeWidth(mDensity);
        mTopLinePaint.setColor(DockEditorLook.withAlpha(onSurface, 0x66));
        mTopLinePaint.setPathEffect(new android.graphics.DashPathEffect(
            new float[] {TOP_DASH_DP * mDensity, TOP_DASH_DP * mDensity}, 0f));
        mNewRowPlusPaint.setStyle(Paint.Style.STROKE);
        mNewRowPlusPaint.setStrokeCap(Paint.Cap.ROUND);
        mNewRowPlusPaint.setStrokeWidth(NEW_ROW_PLUS_STROKE_DP * mDensity);
        mNewRowPlusPaint.setColor(DockEditorLook.withAlpha(onSurface, 0xCC));
        mTopLabel = getContext().getString(R.string.dock_board_top);
        mAccentText.setColor(onSurface);
        mAccentText.setTextSize(textSize);
        mAccentText.setTextAlign(Paint.Align.RIGHT);
        mPageDotPaint.setColor(onSurface);
        // The same pill edit mode says a refusal in while something is carried.
        mSaidFill.setColor(com.termux.app.surfaces.EditSurfaceLook.raisedFill(context) | 0xFF000000);
        mSaidText.setColor(com.termux.app.surfaces.EditSurfaceLook.ink(context));
        mSaidText.setTextSize(textSize);
        mSaidText.setTextAlign(Paint.Align.CENTER);
        // Advertises interactivity to the hosts' hit tests, as widget editing's overlay does.
        setClickable(true);
    }

    void setRowSwipe(@Nullable RowSwipe swipe) {
        mRowSwipe = swipe;
    }

    /** Edit mode owns the touches on the Dock (true): only the page line's taps are taken here. */
    void setTouchOwnedElsewhere(boolean elsewhere) {
        mOwnedElsewhere = elsewhere;
        setClickable(!elsewhere);
    }

    /**
     * A drag edit mode's touch owner began on the Dock: {@code down} is what the finger came down on
     * and {@code drag} what the drag does, at ({@code x}, {@code y}) in this view's coordinates.
     */
    boolean beginDriven(@NonNull Target down, @NonNull Drag drag, float x, float y) {
        resetTouch();
        if (drag == Drag.NONE) return false;
        mDown = down;
        mDrag = drag;
        mDownX = x;
        mDownY = y;
        mDragging = true;
        if (drag == Drag.MOVE) beginCarry(down.item);
        if (sizes(drag)) {
            mCornerTall = down.item != null && mController.canBeTall(down.item.spot);
            // A handle's box reaches past the item: a press there is no resize until the finger travels.
            mDragging = false;
            invalidate();
            return true;
        }
        track(x, y);
        invalidate();
        return true;
    }

    /** An item is picked up where the finger came down on it: the ghost, the bin and the host learn of it. */
    private void beginCarry(@Nullable Item item) {
        if (item == null) return;
        mCarrying = true;
        mCarryItem = item;
        mCarryGrabX = mDownX - item.bounds.left;
        mCarryGrabY = mDownY - item.bounds.top;
        mCarryRefused = false;
        mOverBin = false;
        DockItem held = mController.itemAt(item.spot);
        mCarried = held;
        float room = item.bounds.width() - 4 * mDensity;
        mCarryLabel = held == null || room <= 0 ? "" : android.text.TextUtils.ellipsize(
            held.isBlock() ? DockEditorCards.blockName(getContext(), held.block())
                : DockEditorCards.buttonName(getContext(), held.button()),
            new android.text.TextPaint(mTextPaint), room, android.text.TextUtils.TruncateAt.END).toString();
        openBin();
        if (mCarryHost != null) {
            mCarryHost.onCarried(item);
            mCarryHost.onCarry(true);
        }
    }

    /** Works out where the bin stands for the carry that begins. */
    private void openBin() {
        RectF hosted = mCarryHost == null ? null : mCarryHost.binRect();
        // A host draws the bin itself: no pill of this view's own, even while it has no rect to give.
        mBinHosted = mCarryHost != null;
        if (hosted != null) {
            mBin = new Box(Math.round(hosted.left), Math.round(hosted.top), Math.round(hosted.right),
                Math.round(hosted.bottom));
        } else if (mCarryHost != null) {
            mBin = Box.NONE;
        } else {
            mBin = DockEditorGestures.binBox(mGeometry, Math.round(BIN_WIDTH_DP * mDensity),
                Math.round(BIN_HEIGHT_DP * mDensity), Math.round(BIN_GAP_DP * mDensity), getWidth());
        }
        mBinRect.set(mBin.left, mBin.top, mBin.right, mBin.bottom);
        if (!mBinHosted) {
            if (mBinGlyph == null) {
                Drawable glyph = getContext().getDrawable(R.drawable.ic_rl_delete);
                mBinGlyph = glyph == null ? null : glyph.mutate();
            }
            if (mBinGlyph != null) {
                float half = BIN_GLYPH_DP * mDensity / 2f;
                mBinGlyph.setBounds(Math.round(mBinRect.centerX() - half), Math.round(mBinRect.centerY() - half),
                    Math.round(mBinRect.centerX() + half), Math.round(mBinRect.centerY() + half));
                mBinGlyph.setTint(mInk);
            }
        }
    }

    /** Whether the finger at ({@code x}, {@code y}) is over the bin now; the bin wears it, once per change. */
    boolean hoverBin(float x, float y) {
        boolean over = DockEditorGestures.overBin(mBin, x, y);
        if (over != mOverBin) {
            mOverBin = over;
            if (mBinGlyph != null) mBinGlyph.setTint(over ? mOnError : mInk);
            if (mCarryHost != null) mCarryHost.onBinHover(over);
            if (over) announceForAccessibility(getContext().getString(R.string.dock_editor_bin));
        }
        return over;
    }

    /** The refusal's words for the cells the carry is over now, when it would be refused. */
    @Nullable private String mCarryWords;
    private final RectF mGhostDrawn = new RectF();
    private final float[] mGhostCorners = new float[4];

    /** Hands the host the carried item where it is drawn (the board's transform applied), or none. */
    private void hostGhost(boolean none) {
        CarryHost host = mCarryHost;
        if (host == null) return;
        if (none) {
            host.onGhost(null, "", false);
            return;
        }
        // The item's own shape rides, where its cells ride: the drawn shape's offset in its cells kept.
        Item carried = mCarryItem;
        float[] c = mGhostCorners;
        c[0] = mCarryRect.left;
        c[1] = mCarryRect.top;
        c[2] = mCarryRect.right;
        c[3] = mCarryRect.bottom;
        if (carried != null) {
            c[0] += carried.drawn.left - carried.bounds.left;
            c[1] += carried.drawn.top - carried.bounds.top;
            c[2] = c[0] + carried.drawn.width();
            c[3] = c[1] + carried.drawn.height();
        }
        mBoardMatrix.mapPoints(c);
        mGhostDrawn.set(c[0], c[1], c[2], c[3]);
        host.onGhost(mGhostDrawn, mCarryLabel, mCarryRefused || (mDrop != null && !mGhostValid));
    }

    private void endCarry() {
        if (!mCarrying) return;
        sayWhileCarrying(null);
        hostGhost(true);
        mCarrying = false;
        mCarryItem = null;
        mOverBin = false;
        mBin = null;
        if (mCarryHost != null) {
            mCarryHost.onCarried(null);
            mCarryHost.onCarry(false);
        }
    }

    /** Whether {@code drag} sizes an item by one of its handles. */
    private static boolean sizes(@NonNull Drag drag) {
        return drag == Drag.RESIZE_CORNER || drag == Drag.RESIZE_TOP || drag == Drag.RESIZE_LEFT
            || drag == Drag.RESIZE_RIGHT;
    }

    void dragDriven(float x, float y) {
        if (mDown == null) return;
        if (!mDragging && sizes(mDrag) && Math.hypot(x - mDownX, y - mDownY) >= mSlop) mDragging = true;
        if (mDragging) track(x, y);
    }

    /** The driven drag ends: dropped where it stands, or put back when {@code canceled}. */
    void endDriven(boolean canceled) {
        Target down = mDown;
        boolean live = mDragging && mDrag != Drag.NONE;
        boolean pressedCorner = !live && sizes(mDrag);
        float downX = mDownX;
        float downY = mDownY;
        // The drop is read before the touch state goes, as a lift does.
        if (!canceled && down != null && live) finishDrag(down);
        resetTouch();
        // A press in a handle's box that never travelled is a tap on what is under the finger.
        if (!canceled && down != null && pressedCorner) {
            Target under = mGestures.hit(mGeometry, Selection.NONE, downX, downY);
            mController.tap(under.kind == DockEditorGestures.Kind.OUTSIDE
                ? new Target(DockEditorGestures.Kind.CARD, -1, -1, null) : under);
        }
        invalidate();
    }

    /** Shows {@code words} where the finger last was (the drop point) for a moment. */
    void sayAtDrop(@NonNull String words) {
        mSaidLive = false;
        mSaid = words;
        mSaidX = mLastX;
        mSaidY = mLastY;
        removeCallbacks(mUnsay);
        postDelayed(mUnsay, SAID_MS);
        invalidate();
    }

    /** Whether the words standing are the carry's: they follow the finger and go when the drop would be taken. */
    private boolean mSaidLive;
    /** Whether the host holds words now (so they are taken away once). */
    private boolean mWordsHosted;

    /** The refusal of the cells the carried item is over ({@code words}), or null for none: said at the finger. */
    void sayWhileCarrying(@Nullable String words) {
        // A host draws the carry above its own ground, where this view's pill would be covered.
        if (mCarryHost != null) {
            if (words != null || mWordsHosted) mCarryHost.onWords(words);
            mWordsHosted = words != null;
            return;
        }
        if (words == null) {
            if (mSaidLive) {
                mSaidLive = false;
                mSaid = null;
                invalidate();
            }
            return;
        }
        mSaidLive = true;
        removeCallbacks(mUnsay);
        mSaid = words;
        mSaidX = mLastX;
        mSaidY = mLastY;
        invalidate();
    }

    /** The refusal shown at the drop point now, or null. */
    @VisibleForTesting @Nullable String said() {
        return mSaid;
    }

    /**
     * A button held from the sheet or the table is over the Dock: the cells it would take are
     * highlighted (outlined plainly where the model would refuse them); its picture under the finger
     * is the sheet's own. Only this view is invalidated, and only when the cells change.
     */
    void setHold(@Nullable DockEditorController.Placement place) {
        // The controller hands back the same answer while the finger stays on one cell.
        if (mHeldPlaceSet && place == mHeldPlace) return;
        mHeldPlace = place;
        mHeldPlaceSet = true;
        Row row = place == null ? null : mGeometry.row(place.drop.row);
        aimNewRow(place == null ? null : place.drop, place != null && place.valid);
        mGhost = row == null ? null : span(row, place.first, place.width, place.drop.line, place.height);
        mGhostValid = place != null && place.valid;
        sayWhileCarrying(place == null || place.why == null ? null : DockRefusals.say(getContext(), place.why));
        invalidate();
    }

    void clearHold() {
        if (!mHeldPlaceSet && mGhost == null) return;
        aimNewRow(null, false);
        sayWhileCarrying(null);
        mHeldPlace = null;
        mHeldPlaceSet = false;
        mGhost = null;
        mGhostValid = true;
        invalidate();
    }

    /** The layout last worked out: a row's own settings (when it shows) change it and not the geometry. */
    @Nullable private com.termux.app.controlbar.dock.DockLayout mLayoutShown;

    /** Works out everything drawn from the controller's geometry and selection; invalidates when it changed. */
    void update() {
        Geometry geometry = mController.geometry();
        Selection selection = mController.selection();
        // Always under the rows: with no row that turns (every shipped row stays), "+ Add page" still shows and
        // the controller says why nothing was added.
        boolean pageLine = !geometry.isEmpty();
        int pages = mController.pageCount();
        int page = mController.page();
        boolean takesRow = mController.offersNewRow();
        if (geometry == mGeometry && selection.equals(mSelection) && pageLine == mPageLine
            && pages == mPageCount && page == mPageInFront && mController.layout() == mLayoutShown
            && takesRow == mTakesRow) {
            return;
        }
        mLayoutShown = mController.layout();
        mTakesRow = takesRow;
        mGeometry = geometry;
        mSelection = selection;
        mPageInFront = page;
        mPageCount = pages;
        mRowRects.clear();
        mCellRects.clear();
        mCellSelected.clear();
        mRowHandles.clear();
        mRings.clear();
        mRingRadii.clear();
        mSelectedRowHandle = -1;
        mHasSingle = false;
        List<Float> dots = new ArrayList<>();
        float ring = WidgetEditChrome.RING_OFFSET_DP * mDensity;
        if (selection.group != null) {
            com.termux.app.controlbar.dock.DockGroup group = mController.groupAt(selection.group);
            DockEditorStage.Box plate = group == null ? null : DockEditorGestures.cellsBox(geometry, selection.group.row,
                group.line(), group.first(), group.lines(), group.width());
            if (plate != null) {
                mRings.add(rect(plate));
                mRingRadii.add(CELL_RADIUS_DP * mDensity);
            }
        }
        mTopLabelShown = false;
        mTypingMarks.clear();
        mStandIns.clear();
        mTopLine.rewind();
        List<com.termux.app.controlbar.dock.DockRow> layoutRows = mController.layout().rows();
        for (Row row : geometry.rows) {
            if (mBoard && row.index >= 0 && row.index < layoutRows.size() && layoutRows.get(row.index).isTop()) {
                mTopLabel = getContext().getString(R.string.dock_board_top);
                mTopLabelShown = row.items.isEmpty();
                mTopRow = row.index;
                mTopLabelX = row.bounds.centerX();
                mTopLabelY = row.bounds.centerY() - (mTopLabelPaint.ascent() + mTopLabelPaint.descent()) / 2f;
                if (row.items.isEmpty()) {
                    // An empty top bar is off in use: on the board it stands as a dashed outline.
                    float air = com.termux.app.controlbar.DockButtonRows.ITEM_AIR_DP * mDensity;
                    float corner = Math.min(CELL_RADIUS_DP * mDensity, row.bounds.height() / 2f);
                    mTopLine.addRoundRect(row.bounds.left + air, row.bounds.top + air, row.bounds.right - air,
                        row.bounds.bottom - air, corner, corner, android.graphics.Path.Direction.CW);
                } else {
                    outlineWaitingLine(row, DockEdit.waitingTopLine(mController.layout()));
                }
            }
            RectF rowRect = rect(row.bounds);
            rowRect.inset(-ring, -ring);
            int cellsBefore = mCellRects.size();
            float handleRight = mGestures.rowHandleRight(geometry, row);
            float cx = (geometry.card.left + handleRight) / 2f;
            float w = ROW_HANDLE_BAR_W_DP * mDensity / 2f;
            float h = ROW_HANDLE_BAR_H_DP * mDensity / 2f;
            RectF handle = new RectF(cx - w, row.bounds.centerY() - h, cx + w, row.bounds.centerY() + h);
            if (selection.row == row.index) {
                mSelectedRowHandle = mRowHandles.size();
                mRings.add(new RectF(rowRect));
                mRingRadii.add(CELL_RADIUS_DP * mDensity);
            }
            mRowHandles.add(handle);
            if (mBoard && row.index >= 0 && row.index < layoutRows.size()
                && layoutRows.get(row.index).show() == com.termux.app.controlbar.dock.DockRow.Show.TYPING) {
                mTypingMarks.add(new android.graphics.PointF(geometry.dock.left, row.bounds.centerY()));
            }
            addEmptyMarks(row, dots);
            for (Item item : row.items) {
                RectF cell = rect(item.bounds);
                cell.inset(mDensity, mDensity);
                mCellRects.add(cell);
                mCellSelected.add(selection.contains(item.spot));
                if (mBoard && item.elsewhere) addStandIn(item, cell);
                if (selection.contains(item.spot)) {
                    // The ring is the shape the Dock draws for the item (its cap, or its part of a pill),
                    // with that shape's corner; the cells' rect where the Dock names none.
                    RectF selected = rect(item.drawn);
                    float corner = item.drawnRadius >= 0f ? item.drawnRadius
                        : Math.min(CELL_RADIUS_DP * mDensity, selected.height() / 2f);
                    keepInCard(selected, geometry);
                    mRings.add(selected);
                    mRingRadii.add(corner);
                    if (item.spot.equals(selection.single())) {
                        mSingle.set(selected);
                        mHasSingle = true;
                    }
                }
            }
            // One outline per target: a row with items is shown by its items' outlines and its
            // handle; only a row with nothing outlined in it draws its own, so no item's outline
            // stacks on its row's.
            if (mCellRects.size() == cellsBefore) mRowRects.add(rowRect);
        }
        keepApart(geometry);
        placeNewRows();
        mBoardOutlines.clear();
        for (int i = 0; i < mCellRects.size(); i++) if (!mCellSelected.get(i)) mBoardOutlines.add(mCellRects.get(i));
        mDots = new float[dots.size()];
        for (int i = 0; i < mDots.length; i++) mDots[i] = dots.get(i);
        mPageLine = pageLine;
        if (pageLine) {
            Row last = geometry.rows.isEmpty() ? null : geometry.rows.get(geometry.rows.size() - 1);
            float top = last == null ? geometry.card.top : last.bounds.bottom;
            // The place for a new row under the last row comes first: the line has its room under that.
            if (!geometry.newRows.isEmpty()) top = geometry.newRows.get(geometry.newRows.size() - 1).bounds.bottom;
            float line = PAGE_LINE_DP * mDensity;
            mPageLineY = Math.min(geometry.card.bottom - line / 2f, top + line / 2f);
            // One page has nothing to count or turn to.
            mPageText = pages < 2 ? "" : getContext().getString(R.string.dock_editor_page, page + 1, pages);
            int dotCount = pages < 2 ? 0 : pages;
            mPageDotX = new float[dotCount];
            float gap = PAGE_DOT_GAP_DP * mDensity;
            float start = geometry.card.centerX() - (dotCount - 1) * gap / 2f;
            for (int i = 0; i < dotCount; i++) mPageDotX[i] = start + i * gap;
        } else {
            mPageDotX = new float[0];
        }
        setContentDescription(pageLine && !mPageText.isEmpty() ? mPageText : null);
        invalidate();
    }

    /**
     * The selected item's size for TalkBack: the corner handle is drawn, not a view, so the overlay
     * names the steps it takes (wider, narrower, and taller or shorter where the kind may be tall).
     */
    @Override
    public void onInitializeAccessibilityNodeInfo(@NonNull android.view.accessibility.AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        Context context = getContext();
        // The grip is drawn, not a view: its two steps are the overlay's.
        if (mController.isOpen() && mController.canStepRows(1)) {
            info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                R.id.dock_editor_action_add_row, context.getString(R.string.dock_editor_add_row)));
        }
        if (mController.isOpen() && mController.canStepRows(-1)) {
            info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                R.id.dock_editor_action_remove_row, context.getString(R.string.dock_editor_remove_row)));
        }
        if (mController.isOpen() && mController.newRowBeside(true) != -1) {
            info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                R.id.dock_editor_action_new_row_above, context.getString(R.string.dock_editor_new_row_above)));
        }
        if (mController.isOpen() && mController.newRowBeside(false) != -1) {
            info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                R.id.dock_editor_action_new_row_below, context.getString(R.string.dock_editor_new_row_below)));
        }
        DockEdit.Spot single = mController.selection().single();
        DockItem item = mController.itemAt(single);
        if (single == null || item == null) return;
        info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
            R.id.dock_editor_action_wider, context.getString(R.string.dock_editor_wider)));
        if (item.width() > DockEdit.leastWidth(item)) {
            info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                R.id.dock_editor_action_narrower, context.getString(R.string.dock_editor_narrower)));
        }
        if (mController.canBeTall(single)) {
            info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                R.id.dock_editor_action_taller, context.getString(R.string.dock_editor_taller)));
            if (item.height() > 1) {
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                    R.id.dock_editor_action_shorter, context.getString(R.string.dock_editor_shorter)));
            }
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, @Nullable android.os.Bundle arguments) {
        if (action == R.id.dock_editor_action_add_row || action == R.id.dock_editor_action_remove_row) {
            mController.stepRows(action == R.id.dock_editor_action_add_row ? 1 : -1);
            return true;
        }
        if (action == R.id.dock_editor_action_new_row_above || action == R.id.dock_editor_action_new_row_below) {
            int before = mController.newRowBeside(action == R.id.dock_editor_action_new_row_above);
            if (before != -1) mController.tapNewRow(before);
            return before != -1;
        }
        DockEdit.Spot single = mController.selection().single();
        DockItem item = mController.itemAt(single);
        if (single != null && item != null) {
            // A step is the narrowest button's width: a unit alone is under a pixel.
            int step = com.termux.app.controlbar.dock.DockLayout.LEAST_WIDTH;
            if (action == R.id.dock_editor_action_wider) {
                return mController.resize(single, new DockEditorGestures.Span(item.first(), item.width() + step));
            }
            if (action == R.id.dock_editor_action_narrower) {
                return mController.resize(single, new DockEditorGestures.Span(item.first(),
                    Math.max(DockEdit.leastWidth(item), item.width() - step)));
            }
            if (action == R.id.dock_editor_action_taller) return mController.setHeight(single, item.height() + 1);
            if (action == R.id.dock_editor_action_shorter) {
                return mController.setHeight(single, Math.max(1, item.height() - 1));
            }
        }
        return super.performAccessibilityAction(action, arguments);
    }

    /** The bin while something is carried (this view's coordinates), or null. */
    @VisibleForTesting @Nullable Box binBox() { return mBin; }

    /** Whether the finger carrying something is over the bin. */
    @VisibleForTesting boolean overBin() { return mOverBin; }

    /** Whether something is being carried. */
    @VisibleForTesting boolean carrying() { return mCarrying; }

    /**
     * The rows' and items' outlines stand {@link com.termux.app.editmode.EditOutlines#NEST_GAP_DP}
     * inside the Dock's card (where edit mode draws the Dock's own outline) and as far from each
     * other, so no two dashed lines run side by side as one double line. Once per change.
     */
    private void keepApart(@NonNull Geometry geometry) {
        int rows = mRowRects.size();
        int count = rows + mCellRects.size();
        float[] boxes = new float[4 * count];
        for (int i = 0; i < count; i++) {
            RectF r = i < rows ? mRowRects.get(i) : mCellRects.get(i - rows);
            boxes[4 * i] = r.left;
            boxes[4 * i + 1] = r.top;
            boxes[4 * i + 2] = r.right;
            boxes[4 * i + 3] = r.bottom;
        }
        com.termux.app.editmode.EditOutlines.keepApart(boxes, count, rows, geometry.card.left, geometry.card.top,
            geometry.card.right, geometry.card.bottom, com.termux.app.editmode.EditOutlines.NEST_GAP_DP * mDensity);
        for (int i = 0; i < count; i++) {
            RectF r = i < rows ? mRowRects.get(i) : mCellRects.get(i - rows);
            r.set(boxes[4 * i], boxes[4 * i + 1], boxes[4 * i + 2], boxes[4 * i + 3]);
        }
    }

    /** The ring and the bar handles stay inside the Dock's card where the item touches its side. */
    private void keepInCard(@NonNull RectF ring, @NonNull Geometry geometry) {
        float room = Math.max(mRingPaint.getStrokeWidth(), WidgetEditChrome.HANDLE_THICKNESS_DP * mDensity) / 2f;
        ring.left = Math.max(ring.left, geometry.card.left + room);
        ring.right = Math.min(ring.right, geometry.card.right - room);
    }

    /**
     * A dot's centre (x, then y) for the free room of {@code row}, line by line: one in the middle of
     * each standard item's worth of room a free stretch holds (one for a stretch narrower but
     * still wide enough for a button), where a tap aims the Add sheet.
     */
    static void addEmptyMarks(@NonNull Row row, @NonNull List<Float> dots) {
        int least = com.termux.app.controlbar.dock.DockLayout.LEAST_WIDTH;
        int standard = com.termux.app.controlbar.dock.DockLayout.STANDARD_WIDTH;
        for (int line = 0; line < row.lines; line++) {
            float y = row.lineCenterY(line);
            int from = 0;
            while (from < com.termux.app.controlbar.dock.DockLayout.UNITS) {
                Item at = row.itemAt(line, from);
                if (at != null) {
                    from = at.end();
                    continue;
                }
                int to = com.termux.app.controlbar.dock.DockLayout.UNITS;
                for (Item item : row.items) {
                    if (line >= item.spot.line && line < item.spot.line + item.height && item.spot.first > from) {
                        to = Math.min(to, item.spot.first);
                    }
                }
                if (to - from >= least) {
                    int slots = Math.max(1, (to - from) / standard);
                    for (int k = 0; k < slots; k++) {
                        dots.add(row.xOf(from + (int) ((2L * k + 1) * (to - from) / (2L * slots))));
                        dots.add(y);
                    }
                }
                from = to;
            }
        }
    }

    /** The plates the board stands its items on, the room each holds: every item's but a selected one's. */
    @NonNull List<RectF> boardOutlines() {
        return mBoard ? mBoardOutlines : java.util.Collections.<RectF>emptyList();
    }

    /** The selection's rings as drawn (one per selected item, or the row's). */
    @androidx.annotation.VisibleForTesting
    @NonNull List<RectF> rings() { return mRings; }


    /** The colour the landing outline (a drop's cells, a tapped free cell) is drawn in, where it fits or not. */
    @VisibleForTesting int landingColor(boolean fits) {
        return fits ? mFitsStroke.getColor() : mRefusedStroke.getColor();
    }

    /** The ring's corner radius, for a test. */
    @androidx.annotation.VisibleForTesting
    float ringRadius(int i) { return mRingRadii.get(i); }

    @NonNull
    private static RectF rect(@NonNull Box box) {
        return new RectF(box.left, box.top, box.right, box.bottom);
    }

    /** How long a placed item's flash lasts, ms, and how strong it starts (of 255). */
    static final long FLASH_MS = 420L;
    private static final int FLASH_ALPHA = 0x66;
    @NonNull private final RectF mFlash = new RectF();
    @NonNull private final Paint mFlashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @Nullable private android.animation.ValueAnimator mFlashing;

    /**
     * Flashes the one selected item's place once, fading out: the table placed it there. It
     * repaints only while it fades, and not at all with animations off.
     */
    void flashSelected() {
        if (mHasSingle) flash(mSingle);
    }

    /** Flashes {@code item} where it stands. */
    void flash(@NonNull Item item) {
        flash(rect(item.drawn));
    }

    private void flash(@NonNull RectF place) {
        if (mFlashing != null) mFlashing.cancel();
        mFlash.set(place);
        mFlashPaint.setColor(mRingPaint.getColor());
        android.animation.ValueAnimator fade = android.animation.ValueAnimator.ofInt(FLASH_ALPHA, 0);
        fade.setDuration(FLASH_MS);
        fade.addUpdateListener(animation -> {
            mFlashPaint.setAlpha((Integer) animation.getAnimatedValue());
            invalidate();
        });
        fade.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (mFlashing == animation) mFlashing = null;
                invalidate();
            }
        });
        mFlashing = fade;
        fade.start();
    }

    /** Whether a placed item's flash is fading now, for a test. */
    @androidx.annotation.VisibleForTesting
    boolean flashing() {
        return mFlashing != null;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (mGeometry.isEmpty()) return;
        int saved = canvas.save();
        if (mBoard) canvas.concat(mBoardMatrix);
        drawLayers(canvas);
        canvas.restoreToCount(saved);
    }

    private void addStandIn(@NonNull Item item, @NonNull RectF cell) {
        com.termux.app.controlbar.dock.DockItem held = mController.itemAt(item.spot);
        if (held == null || !held.isBlock()) return;
        CharSequence name = android.text.TextUtils.ellipsize(DockEditorCards.blockName(getContext(), held.block()),
            new android.text.TextPaint(mTopLabelPaint), cell.width() - 2 * STAND_IN_AIR_DP * mDensity,
            android.text.TextUtils.TruncateAt.END);
        mStandIns.add(new StandIn(name.toString(), cell.centerX(),
            cell.centerY() - (mTopLabelPaint.ascent() + mTopLabelPaint.descent()) / 2f));
    }

    /** The air a stand-in's name keeps from its plate's sides, dp. */
    private static final int STAND_IN_AIR_DP = 8;

    /** The names on the board's blank plates, for a test. */
    @VisibleForTesting
    @NonNull
    List<StandIn> standIns() {
        return mStandIns;
    }

    private void drawLayers(@NonNull Canvas canvas) {
        float radius = CELL_RADIUS_DP * mDensity;
        if (!mBoard) {
            for (int i = 0; i < mRowRects.size(); i++) canvas.drawRoundRect(mRowRects.get(i), radius, radius, mRowPaint);
            for (int i = 0; i < mCellRects.size(); i++) canvas.drawRoundRect(mCellRects.get(i), radius, radius, mCellPaint);
        } else {
            // Each item stands on a quiet plate, the room it holds, so one with nothing to show now is
            // still there to take; a picked one wears its ring. While the items part for a carry they
            // are not where these stand: the landing alone is shown.
            List<RectF> outlines = mController.previewing() ? java.util.Collections.<RectF>emptyList() : boardOutlines();
            for (int i = 0; i < outlines.size(); i++) canvas.drawRoundRect(outlines.get(i), radius, radius, mPlatePaint);
            if (!mController.previewing()) for (int i = 0; i < mStandIns.size(); i++) {
                StandIn each = mStandIns.get(i);
                canvas.drawText(each.name, each.x, each.y, mTopLabelPaint);
            }
        }
        if (!mBoard && mDots.length > 0) canvas.drawPoints(mDots, mDotPaint);
        if (mHasGroupAim) {
            canvas.drawRoundRect(mGroupAim, radius, radius, mGroupAimFits ? mFitsFill : mRefusedFill);
            canvas.drawRoundRect(mGroupAim, radius, radius, mGroupAimFits ? mFitsStroke : mRefusedStroke);
        }
        if (!mController.previewing()) for (int i = 0; i < mTypingMarks.size(); i++) drawTypingMark(canvas, mTypingMarks.get(i));
        if (!mTopLine.isEmpty()) canvas.drawPath(mTopLine, mTopGroundPaint);
        // Its cells say what it is while something can go there.
        if (mTopLabelShown && !(mBoard && gridOn(mTopRow))) canvas.drawText(mTopLabel, mTopLabelX, mTopLabelY, mTopLabelPaint);
        if (!mTopLine.isEmpty()) canvas.drawPath(mTopLine, mTopLinePaint);
        if (mFlashing != null) canvas.drawRoundRect(mFlash, radius, radius, mFlashPaint);
        for (int i = 0; i < mRowHandles.size(); i++) {
            RectF handle = mRowHandles.get(i);
            // The board has no row grips: a row's settings come with a tap on one of its free cells.
            if (mBoard) continue;
            float r = handle.width() / 2f;
            canvas.drawRoundRect(handle, r, r, i == mSelectedRowHandle ? mHandlePaint : mRowHandlePaint);
        }
        if (!mNewRows.isEmpty()) drawNewRows(canvas);
        if (mBoard && gridShown()) drawGrid(canvas);
        if (mGhost != null) {
            canvas.drawRoundRect(mGhost, radius, radius, mGhostValid ? mFitsFill : mRefusedFill);
            canvas.drawRoundRect(mGhost, radius, radius, mGhostValid ? mFitsStroke : mRefusedStroke);
        }
        if (mCarrying) drawCarried(canvas, radius);
        if (!mDragging && !mController.previewing()) {
            for (int i = 0; i < mRings.size(); i++) canvas.drawRoundRect(mRings.get(i), mRingRadii.get(i), mRingRadii.get(i), mRingPaint);
            if (mHasSingle && mBoard) {
                // Edit Dock: a bar at each side for the width, one on top of it for the height.
                float side = Math.min(WidgetEditChrome.HANDLE_LENGTH_DP * mDensity, mSingle.height() * 0.6f);
                float thick = WidgetEditChrome.HANDLE_THICKNESS_DP * mDensity;
                drawHandle(canvas, WidgetEditPolicy.Handle.LEFT, side, thick);
                drawHandle(canvas, WidgetEditPolicy.Handle.RIGHT, side, thick);
                if (singleMayBeTall()) {
                    drawHandle(canvas, WidgetEditPolicy.Handle.TOP,
                        Math.min(WidgetEditChrome.HANDLE_LENGTH_DP * mDensity, mSingle.width() * 0.4f), thick);
                }
            } else if (mHasSingle) {
                float length = Math.min(WidgetEditChrome.HANDLE_LENGTH_DP * mDensity, mSingle.height() * 0.7f);
                float thickness = WidgetEditChrome.HANDLE_THICKNESS_DP * mDensity;
                drawHandle(canvas, WidgetEditPolicy.Handle.LEFT, length, thickness);
                drawHandle(canvas, WidgetEditPolicy.Handle.RIGHT, length, thickness);
                canvas.drawCircle(mGestures.rtl() ? mSingle.left : mSingle.right, mSingle.bottom,
                    CORNER_DOT_DP * mDensity / 2f, mCornerPaint);
            }
        }
        if (mPageLine) {
            float baseline = mPageLineY - (mTextPaint.descent() + mTextPaint.ascent()) / 2f;
            if (!mPageText.isEmpty()) {
                canvas.drawText(mPageText, mGeometry.card.left + ROW_HANDLE_DP * mDensity, baseline, mTextPaint);
            }
            float dot = PAGE_DOT_DP * mDensity / 2f;
            for (int i = 0; i < mPageDotX.length; i++) {
                mPageDotPaint.setAlpha(i == mPageInFront ? 0xFF : 0x66);
                canvas.drawCircle(mPageDotX[i], mPageLineY, dot, mPageDotPaint);
            }
        }
        if (mSaid != null) drawSaid(canvas);
    }

    /** The carried item above the finger, and the bin (this view's own pill unless the host shows it). */
    private void drawCarried(@NonNull Canvas canvas, float radius) {
        boolean refused = mCarryRefused || (mDrop != null && !mGhostValid);
        // A host draws the carried item itself, above its own ground.
        if (mCarryHost != null) return;
        canvas.drawRoundRect(mCarryRect, radius, radius, refused ? mRefusedFill : mGhostFill);
        canvas.drawRoundRect(mCarryRect, radius, radius, refused ? mRefusedStroke : mGhostStroke);
        if (!mCarryLabel.isEmpty()) {
            mTextPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(mCarryLabel, mCarryRect.centerX(),
                mCarryRect.centerY() - (mTextPaint.descent() + mTextPaint.ascent()) / 2f, mTextPaint);
            mTextPaint.setTextAlign(Paint.Align.LEFT);
        }
        if (mBinHosted) return;
        float round = mBinRect.height() / 2f;
        canvas.drawRoundRect(mBinRect, round, round, mOverBin ? mBinOverFill : mBinFill);
        if (!mOverBin) canvas.drawRoundRect(mBinRect, round, round, mBinRim);
        if (mBinGlyph != null) mBinGlyph.draw(canvas);
    }

    /** The refusal in a pill above the drop point, kept inside the view. */
    private void drawSaid(@NonNull Canvas canvas) {
        float pad = 12 * mDensity;
        float half = Math.min(mSaidText.measureText(mSaid) / 2f + pad, getWidth() / 2f - pad);
        float height = 32 * mDensity;
        float cx = Math.max(half + pad, Math.min(getWidth() - half - pad, mSaidX));
        float bottom = Math.max(height + pad, mSaidY - 28 * mDensity);
        mSaidBox.set(cx - half, bottom - height, cx + half, bottom);
        canvas.drawRoundRect(mSaidBox, height / 2f, height / 2f, mSaidFill);
        float baseline = mSaidBox.centerY() - (mSaidText.descent() + mSaidText.ascent()) / 2f;
        canvas.save();
        canvas.clipRect(mSaidBox);
        canvas.drawText(mSaid, cx, baseline, mSaidText);
        canvas.restore();
    }

    /**
     * The edge a press at ({@code x}, {@code y}) pulls on Edit Dock, or null: the picked item's sides
     * for its width, its top edge for its height where it may be tall. This view's own px (the space
     * the touch owner hands the Dock's things, before the board's transform): the boxes keep their size
     * on the screen at any board scale, and reach at most a third of the item in, so its body stays
     * there to tap and to drag.
     */
    @Nullable
    WidgetEditPolicy.Handle edgeAt(float x, float y) {
        if (!mBoard || !mHasSingle) return null;
        float scale = mBoardMatrix.mapRadius(1f);
        float reach = EDGE_REACH_DP * mDensity / (scale > 0f ? scale : 1f);
        float acrossIn = Math.min(reach, mSingle.width() / 3f);
        if (y >= mSingle.top && y <= mSingle.bottom) {
            if (x >= mSingle.left - reach && x <= mSingle.left + acrossIn) return WidgetEditPolicy.Handle.LEFT;
            if (x >= mSingle.right - acrossIn && x <= mSingle.right + reach) return WidgetEditPolicy.Handle.RIGHT;
        }
        return singleMayBeTall() && x > mSingle.left && x < mSingle.right && y >= mSingle.top - reach
            && y <= mSingle.top + Math.min(reach, mSingle.height() / 3f) ? WidgetEditPolicy.Handle.TOP : null;
    }

    private boolean singleMayBeTall() {
        DockEdit.Spot single = mSelection.single();
        return single != null && mController.canBeTall(single);
    }

    /** How far an edge's touch box reaches out of the picked item, and in at most, dp. */
    private static final int EDGE_REACH_DP = 22;

    private void drawHandle(@NonNull Canvas canvas, @NonNull WidgetEditPolicy.Handle handle, float length,
                            float thickness) {
        WidgetEditChrome.handleBar(handle, mSingle, length, thickness, mScratch);
        float r = thickness / 2f;
        canvas.drawRoundRect(mScratch, r, r, mHandlePaint);
    }

    /** A row just made on top, still empty, stands as a dashed outline that says what fills it. */
    private void outlineWaitingLine(@NonNull Row row, @Nullable DockEdit.Spot waiting) {
        if (waiting == null) return;
        mTopLabel = getContext().getString(R.string.dock_board_top_fill);
        int lines = Math.max(1, mController.layout().rows().get(row.index).lines());
        float height = row.bounds.height() / lines;
        float air = com.termux.app.controlbar.DockButtonRows.ITEM_AIR_DP * mDensity;
        float top = row.bounds.top + waiting.line * height;
        float corner = Math.min(CELL_RADIUS_DP * mDensity, height / 2f - air);
        mTopLine.addRoundRect(row.bounds.left + air, top + air, row.bounds.right - air, top + height - air, corner, corner,
            android.graphics.Path.Direction.CW);
        mTopLabelShown = true;
        mTopLabelY = top + height / 2f - (mTopLabelPaint.ascent() + mTopLabelPaint.descent()) / 2f;
    }

    /** Works out what is drawn for the places between the rows: once per change of the geometry. */
    private void placeNewRows() {
        mNewRows = mTakesRow ? mGeometry.newRows : java.util.Collections.emptyList();
        mNewRowLines.rewind();
        mNewRowPluses.rewind();
        float half = mTopLinePaint.getStrokeWidth() / 2f;
        float arm = NEW_ROW_PLUS_DP * mDensity / 2f;
        for (DockEditorStage.NewRow place : mNewRows) {
            Box b = place.bounds;
            float corner = b.height() / 2f;
            mNewRowLines.addRoundRect(b.left + half, b.top + half, b.right - half, b.bottom - half, corner, corner,
                android.graphics.Path.Direction.CW);
            mNewRowPluses.moveTo(b.centerX() - arm, b.centerY());
            mNewRowPluses.lineTo(b.centerX() + arm, b.centerY());
            mNewRowPluses.moveTo(b.centerX(), b.centerY() - arm);
            mNewRowPluses.lineTo(b.centerX(), b.centerY() + arm);
        }
    }

    /** The places for a new row: dashed outlines with a plus, the one aimed at filled at the same size. */
    private void drawNewRows(@NonNull Canvas canvas) {
        for (DockEditorStage.NewRow place : mNewRows) {
            if (place.before != mNewRowAim) continue;
            mScratch.set(place.bounds.left, place.bounds.top, place.bounds.right, place.bounds.bottom);
            float inset = mFitsStroke.getStrokeWidth() / 2f;
            mScratch.inset(inset, inset);
            float corner = mScratch.height() / 2f;
            canvas.drawRoundRect(mScratch, corner, corner, mNewRowAimFits ? mFitsFill : mRefusedFill);
            canvas.drawRoundRect(mScratch, corner, corner, mNewRowAimFits ? mFitsStroke : mRefusedStroke);
        }
        canvas.drawPath(mNewRowLines, mTopLinePaint);
        canvas.drawPath(mNewRowPluses, mNewRowPlusPaint);
    }

    /** The plus on a place for a new row: its width and its stroke, dp. */
    private static final float NEW_ROW_PLUS_DP = 9f;
    private static final float NEW_ROW_PLUS_STROKE_DP = 1.5f;

    /** The places for a new row shown now, for a test. */
    @VisibleForTesting @NonNull List<DockEditorStage.NewRow> newRowPlaces() { return mNewRows; }

    /** The row a carry would make where it is now, or -1, for a test. */
    @VisibleForTesting int newRowAim() { return mNewRowAim; }

    /** {@code drop} lights the place it is over while it makes a row; any other, or null, puts the light out. */
    void aimNewRow(@Nullable DockEditorGestures.Drop drop, boolean fits) {
        int aim = drop != null && drop.row == DockEditorGestures.Drop.NEW_ROW ? drop.line : -1;
        if (aim == mNewRowAim && fits == mNewRowAimFits) return;
        mNewRowAim = aim;
        mNewRowAimFits = fits;
        invalidate();
    }

    /** What is carried, held {@code offset} units in, over a place for a new row; null over none. */
    @Nullable
    DockEditorGestures.Drop newRowDrop(int page, int width, int offset, float x, float y) {
        return mNewRows.isEmpty() ? null : DockEditorGestures.newRowDrop(mGeometry, page, width, offset, x, y);
    }

    /** The place for a new row at a point of the Dock, or null: a tap there moves what is picked. */
    @Nullable
    DockEditorStage.NewRow newRowAt(float x, float y) {
        return mNewRows.isEmpty() ? null : DockEditorGestures.newRowAt(mGeometry, x, y);
    }

    /** A keyboard on a disc: the row beside it shows only while you type. */
    private void drawTypingMark(@NonNull Canvas canvas, @NonNull android.graphics.PointF at) {
        if (mTypingGlyph == null) {
            Drawable glyph = getContext().getDrawable(R.drawable.ic_symbol_keyboard);
            if (glyph == null) return;
            mTypingGlyph = glyph.mutate();
            mTypingGlyph.setTint(mInk);
            mTypingDisc.setColor(com.termux.app.surfaces.EditSurfaceLook.raisedFill(getContext()) | 0xFF000000);
        }
        // Whole inside the view: the disc sits over the Dock's edge, not past the screen's.
        float x = Math.max(at.x, TYPING_DISC_DP * mDensity / 2f);
        canvas.drawCircle(x, at.y, TYPING_DISC_DP * mDensity / 2f, mTypingDisc);
        float half = TYPING_GLYPH_DP * mDensity / 2f;
        mTypingGlyph.setBounds(Math.round(x - half), Math.round(at.y - half), Math.round(x + half), Math.round(at.y + half));
        mTypingGlyph.draw(canvas);
    }

    private final Paint mTypingDisc = new Paint(Paint.ANTI_ALIAS_FLAG);

    /**
     * The cells while something is held: bright where one is free, faint where it is taken, in every row
     * that takes what is held and in none that does not. The landing covers its own.
     */
    private void drawGrid(@NonNull Canvas canvas) {
        int saved = canvas.save();
        if (mGhost != null) canvas.clipOutRect(mGhost);
        float air = GRID_AIR_DP * mDensity;
        for (int i = 0; i < mGridRows.size(); i++) {
            Row row = mGridRows.get(i);
            float tall = (float) (row.bounds.bottom - row.bounds.top) / row.lines;
            for (int line = 0; line < row.lines; line++) {
                float top = row.bounds.top + tall * line;
                for (int cell = 0; cell < DockEditorGestures.CELLS; cell++) {
                    mScratch.set(row.xOf(cell * DockEditorGestures.CELL_UNITS) + air, top + air,
                        row.xOf((cell + 1) * DockEditorGestures.CELL_UNITS) - air, top + tall - air);
                    float corner = Math.min(GRID_RADIUS_DP * mDensity, mScratch.height() / 2f);
                    if (mController.cellFree(row.index, line, cell)) {
                        canvas.drawRoundRect(mScratch, corner, corner, mCellFreeFill);
                        canvas.drawRoundRect(mScratch, corner, corner, mCellFreeStroke);
                    } else {
                        canvas.drawRoundRect(mScratch, corner, corner, mCellTakenStroke);
                    }
                }
            }
        }
        canvas.restoreToCount(saved);
    }

    private boolean gridOn(int row) {
        if (!gridShown()) return false;
        for (int i = 0; i < mGridRows.size(); i++) if (mGridRows.get(i).index == row) return true;
        return false;
    }

    /** Whether something is held now, with the rows that take it worked out: asked once per carry. */
    private boolean gridShown() {
        if (mCarryItem == null && !mController.holding()) {
            mGridAsked = false;
            return false;
        }
        if (!mGridAsked) {
            mGridAsked = true;
            mGridRows.clear();
            boolean group = mCarryItem != null && mDrag != Drag.MOVE;
            for (int i = 0; i < mGeometry.rows.size(); i++) {
                Row row = mGeometry.rows.get(i);
                if (group || mController.rowTakes(row, mCarryItem == null ? null : mCarryItem.spot)) mGridRows.add(row);
            }
        }
        return true;
    }

    private static final float GRID_AIR_DP = 1.5f;
    private static final float GRID_RADIUS_DP = 6f;
    private final Paint mCellFreeFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCellFreeStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCellTakenStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Row> mGridRows = new ArrayList<>();
    private boolean mGridAsked;

    /** The rows that show their cells for what is held, by index, for a test. */
    @VisibleForTesting
    @NonNull
    List<Integer> gridRows() {
        List<Integer> out = new ArrayList<>();
        if (gridShown()) for (Row row : mGridRows) out.add(row.index);
        return out;
    }

    /** A whole group is picked up at its {@code plate} with the finger at ({@code x}, {@code y}): its picture rides. */
    void beginGroupGhost(@NonNull DockEdit.Spot spot, @NonNull Box plate, int width, int lines, float x, float y) {
        Item item = new Item(spot, plate, width, lines);
        mCarryItem = item;
        mCarryLabel = getContext().getString(R.string.dock_editor_group);
        mCarryGrabX = x - plate.left;
        mCarryGrabY = y - plate.top;
        mOverBin = false;
        openBin();
        if (mCarryHost != null) {
            mCarryHost.onCarried(item);
            mCarryHost.onCarry(true);
        }
        moveGroupGhost(x, y, false);
    }

    void moveGroupGhost(float x, float y, boolean refused) {
        Item item = mCarryItem;
        if (item == null) return;
        // Above the finger, as one item rides ({@link #track}).
        float lift = DockEditorGestures.carryLift(item.bounds.height(), mCarryGrabY, CARRY_GAP_DP * mDensity);
        float left = x - mCarryGrabX;
        float top = y - mCarryGrabY - lift;
        mCarryRect.set(left, top, left + item.bounds.width(), top + item.bounds.height());
        mCarryRefused = refused;
        hostGhost(false);
    }

    /** The group is let go; how far its picture had gone from its place, or null when none was carried. */
    @Nullable
    float[] endGroupGhost() {
        Item item = mCarryItem;
        if (item == null) return null;
        float[] by = {mCarryRect.left - item.bounds.left, mCarryRect.top - item.bounds.top};
        hostGhost(true);
        mCarryItem = null;
        mCarryRefused = false;
        mOverBin = false;
        mBin = null;
        if (mCarryHost != null) {
            mCarryHost.onCarried(null);
            mCarryHost.onCarry(false);
        }
        return by;
    }

    /** Where a carried group would land ({@code box}, null for nowhere) and whether it fits there. */
    void setGroupAim(@Nullable DockEditorStage.Box box, boolean fits) {
        mHasGroupAim = box != null;
        mGroupAimFits = fits;
        if (box != null) mGroupAim.set(box.left, box.top, box.right, box.bottom);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        if (mBoard) {
            // The board is drawn through mBoardMatrix, so a touch is read where it would stand undrawn.
            mTouchPoint[0] = x;
            mTouchPoint[1] = y;
            mBoardInverse.mapPoints(mTouchPoint);
            x = mTouchPoint[0];
            y = mTouchPoint[1];
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                endRowSwipe(true);
                resetTouch();
                mLastX = x;
                mLastY = y;
                if (mPageLine && Math.abs(y - mPageLineY) <= PAGE_LINE_DP * mDensity / 2f
                    && mGeometry.card.contains(x, y)) {
                    int dot = pageDotAt(x);
                    if (dot >= 0) {
                        mDownPageDot = dot;
                        return true;
                    }
                }
                // Edit mode's touch owner has the Dock's things; a press it left goes on to the screen,
                // except on an empty cell: a tap there picks its row, a hold lifts it.
                if (mOwnedElsewhere) {
                    mDownNewRow = newRowAt(x, y);
                    if (mDownNewRow != null) {
                        mDownX = x;
                        mDownY = y;
                        getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    }
                    Target empty = (mBoard ? mBoardGestures : mGestures).hit(mGeometry, Selection.NONE, x, y);
                    if (empty.kind != DockEditorGestures.Kind.EMPTY_CELL || empty.row < 0) return false;
                    mDown = empty;
                    mDrag = Drag.NONE;
                    mDownX = x;
                    mDownY = y;
                    mDownRawX = event.getRawX();
                    mDownRawY = event.getRawY();
                    mDownTime = event.getDownTime();
                    mLongPressTarget = empty;
                    postDelayed(mLongPress, ViewConfiguration.getLongPressTimeout());
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                Target target = mGestures.hit(mGeometry, mSelection, x, y);
                // Nothing behind the editor takes a touch: a tap out here clears the selection, a drag does nothing.
                mDown = target;
                // A drag on an item carries nothing until its hold has fired; a handle's drag starts at once.
                mDrag = target.kind == DockEditorGestures.Kind.OUTSIDE
                    ? Drag.NONE : DockEditorGestures.dragOf(target, false);
                mDownX = x;
                mDownY = y;
                mHold = DockEditorGestures.Hold.PRESSED;
                if (target.kind == DockEditorGestures.Kind.ITEM && target.item != null) {
                    mLongPressTarget = target;
                    postDelayed(mLongPress, ViewConfiguration.getLongPressTimeout());
                }
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mDownNewRow != null) {
                    // A tap only: travel lets go of it.
                    if (Math.hypot(x - mDownX, y - mDownY) >= mSlop) resetTouch();
                    return true;
                }
                if (mDrag == Drag.MOVE_ROW && mDown != null) {
                    // A row lifted by a hold on one of its empty cells follows the finger.
                    mLastX = x;
                    mLastY = y;
                    track(x, y);
                    return true;
                }
                if (mOwnedElsewhere) {
                    // A press on an empty cell is a tap, a hold that lifts its row, or, once it travels first, a swipe,
                    // which turns that row's pages as one that starts on an item does.
                    if (mRowSwiping) {
                        if (mRowSwipe != null) mRowSwipe.move(x, y);
                    } else if (mDown != null && !mDragging && Math.hypot(x - mDownX, y - mDownY) >= mSlop) {
                        removeCallbacks(mLongPress);
                        mDragging = true;
                        RowSwipe swipe = mRowSwipe;
                        mRowSwiping = swipe != null && mDown.row >= 0
                            && swipe.begin(mDown.row, mDownX, mDownY, x, y, mDownTime);
                    }
                    return true;
                }
                if (mDown == null) return true;
                boolean pastSlop = Math.hypot(x - mDownX, y - mDownY) >= mSlop;
                if (mLongPressTarget != null && pastSlop) {
                    removeCallbacks(mLongPress);
                    mLongPressTarget = null;
                }
                if (mDown.kind == DockEditorGestures.Kind.ITEM) {
                    // Travel before the hold fired is a swipe or a slip and carries nothing; after it, the item is carried.
                    DockEditorGestures.Hold next = DockEditorGestures.holdMoved(mHold, pastSlop);
                    if (next != mHold) {
                        mHold = next;
                        mDragging = true;
                        if (next == DockEditorGestures.Hold.CARRYING) {
                            mDrag = DockEditorGestures.dragOf(mDown, true);
                            beginCarry(mDown.item);
                        }
                    }
                    if (mHold == DockEditorGestures.Hold.CARRYING) track(x, y);
                    return true;
                }
                if (mDrag == Drag.NONE) {
                    // A swipe that began outside the Dock is a drag that does nothing, not a tap.
                    if (mDown.kind == DockEditorGestures.Kind.OUTSIDE
                        && Math.hypot(x - mDownX, y - mDownY) >= mSlop) mDragging = true;
                    return true;
                }
                if (!mDragging && Math.hypot(x - mDownX, y - mDownY) < mSlop) return true;
                mDragging = true;
                track(x, y);
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (mRowSwiping) {
                    endRowSwipe(false);
                    resetTouch();
                    return true;
                }
                if (mDownNewRow != null) {
                    int before = mDownNewRow.before;
                    resetTouch();
                    mController.tapNewRow(before);
                    return true;
                }
                if (mDownPageDot >= 0) {
                    int dot = mDownPageDot;
                    resetTouch();
                    mController.turnTo(dot);
                    return true;
                }
                Target down = mDown;
                boolean dragged = mDragging;
                boolean held = DockEditorGestures.releaseAdds(mHold);
                float downX = mDownX;
                float downY = mDownY;
                if (down != null && dragged && mDrag != Drag.NONE) finishDrag(down);
                resetTouch();
                if (down != null && !dragged && held && down.kind == DockEditorGestures.Kind.ITEM) {
                    // A hold released with no movement adds the item to the selection (selects it when nothing is).
                    if (mSelection.items.isEmpty()) mController.tap(down);
                    else mController.longPress(down);
                } else if (down != null && !dragged) {
                    // A bar handle reaches into the next item: a tap there is a tap on what is under the finger.
                    if (down.kind == DockEditorGestures.Kind.HANDLE_LEFT || down.kind == DockEditorGestures.Kind.HANDLE_RIGHT
                        || down.kind == DockEditorGestures.Kind.HANDLE_CORNER) {
                        down = mGestures.hit(mGeometry, Selection.NONE, downX, downY);
                    }
                    mController.tap(down.kind == DockEditorGestures.Kind.OUTSIDE
                        ? new Target(DockEditorGestures.Kind.CARD, -1, -1, null) : down);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                endRowSwipe(true);
                resetTouch();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    /** Lets the row swipe in flight go ({@code canceled}: it settles nowhere). */
    private void endRowSwipe(boolean canceled) {
        if (!mRowSwiping) return;
        mRowSwiping = false;
        if (mRowSwipe != null) mRowSwipe.end(canceled);
    }

    @VisibleForTesting boolean pageLineShown() { return mPageLine; }

    private int pageDotAt(float x) {
        float reach = PAGE_DOT_GAP_DP * mDensity / 2f;
        for (int i = 0; i < mPageDotX.length; i++) if (Math.abs(mPageDotX[i] - x) <= reach) return i;
        return -1;
    }

    /** Moves the ghost to where the drag would land; the model judges a move only when the place changes. */
    private void track(float x, float y) {
        mLastX = x;
        mLastY = y;
        Target down = mDown;
        if (down == null) return;
        Item item = down.item;
        switch (mDrag) {
            case MOVE: {
                if (item == null) return;
                // The item rides above the finger; the outline stands at the cells the finger is over.
                float lift = DockEditorGestures.carryLift(item.bounds.height(), mCarryGrabY, CARRY_GAP_DP * mDensity);
                mCarryRect.set(x - mCarryGrabX, y - mCarryGrabY - lift,
                    x - mCarryGrabX + item.bounds.width(), y - mCarryGrabY - lift + item.bounds.height());
                boolean over = hoverBin(x, y);
                // Off the Dock is a refused drop (the item goes back); only the bin removes.
                DockEditorGestures.Drop drop = over ? null : mController.dropInto(mCarried == null ? null : mCarried.block(), x, y);
                if (drop == null && !over) {
                    drop = newRowDrop(item.spot.page, item.width, down.cell - item.spot.first, x, y);
                }
                if (drop == null && !over) {
                    drop = DockEditorGestures.carryDrop(mGeometry, item, down.cell, down.line, x, y);
                }
                mCarryRefused = !over && drop == null;
                if (drop == null) {
                    if (mDrop != null || !mPreviewing) mController.previewCarry(item.spot, null, false);
                    mPreviewing = true;
                    mDrop = null;
                    mGhost = null;
                    aimNewRow(null, false);
                    mGhostValid = true;
                    sayWhileCarrying(null);
                    hostGhost(false);
                    break;
                }
                if (!drop.equals(mDrop)) {
                    mDrop = drop;
                    Row row = mGeometry.row(drop.row);
                    DockEdit.Result trial = mController.trialMove(item.spot, drop);
                    mGhostValid = trial.isOk();
                    // The outline stands where it lands, in the room the others make for it.
                    DockItem lands = trial.isOk()
                        ? DockEdit.itemAt(trial.layouts().of(mController.kind()), trial.spot()) : null;
                    boolean newRow = drop.row == DockEditorGestures.Drop.NEW_ROW;
                    aimNewRow(drop, mGhostValid);
                    mGhost = row == null ? null : span(row, lands == null ? drop.first : lands.first(),
                        lands == null ? item.width : lands.width(),
                        drop.line == DockEdit.KEEP_LINE ? item.spot.line : drop.line,
                        drop.into && lands != null ? lands.height() : item.height);
                    // Over a place for a new row the Dock stands as it is, less what is carried.
                    mController.previewCarry(item.spot, newRow ? null : trial, false, drop.into);
                    mPreviewing = true;
                    mCarryWords = trial.isOk() ? null : DockRefusals.say(getContext(), trial);
                }
                sayWhileCarrying(mDrop != null && !mGhostValid ? mCarryWords : null);
                hostGhost(false);
                break;
            }
            case RESIZE_CORNER: {
                if (item == null) return;
                boolean left = mGestures.rtl();
                // The corner travels as far as the finger has from its press: where in the 44 dp box
                // the press landed does not size anything, so a sideways drag changes the width only.
                float cx = (left ? item.bounds.left : item.bounds.right) + (x - mDownX);
                float cy = item.bounds.bottom - 1 + (y - mDownY);
                int first = DockEditorGestures.spanFirst(mGeometry, item, left, cx);
                int width = DockEditorGestures.spanWidth(mGeometry, item, left, cx);
                int height = DockEditorGestures.cornerHeight(mGeometry, item, mCornerTall, cy);
                if (mSize != null && mSize.is(first, width, height)) return;
                DockEditorGestures.Size size = DockEditorGestures.corner(mGeometry, item, left, mCornerTall, cx, cy);
                mSize = size;
                Row row = mGeometry.row(item.spot.row);
                if (row == null) return;
                RectF cells = span(row, size.first, size.width, item.spot.line,
                    Math.min(size.height, row.lines - item.spot.line));
                if (cells != null) cells.bottom = Math.max(cells.top, DockEditorGestures.bottomOf(mGeometry, item, size.height));
                mGhost = cells;
                mGhostValid = mController.trialSize(item.spot, size).isOk();
                break;
            }
            case RESIZE_TOP: {
                if (item == null || !mCornerTall) return;
                // The top edge travels as far as the finger has: the height alone changes.
                int wanted = DockEditorGestures.pulledHeight(mGeometry, item, mDownY - y);
                if (wanted == mPulled) return;
                mPulled = wanted;
                // As tall as fits; one line too many shows why it stops.
                int tall = wanted;
                DockEditorGestures.Size size = new DockEditorGestures.Size(item.spot.first, item.width, tall);
                boolean fits = mController.trialSize(item.spot, size).isOk();
                while (!fits && tall > item.height + 1) {
                    size = new DockEditorGestures.Size(item.spot.first, item.width, --tall);
                    fits = mController.trialSize(item.spot, size).isOk();
                }
                mSize = size;
                mGhost = rect(item.bounds);
                mGhost.top -= (tall - item.height) * DockEditorGestures.linePx(mGeometry, item);
                mGhostValid = fits;
                break;
            }
            case RESIZE_LEFT:
            case RESIZE_RIGHT: {
                if (item == null) return;
                // The edge travels as far as the finger has from its press, wherever in the box that landed.
                float edge = (mDrag == Drag.RESIZE_LEFT ? item.bounds.left : item.bounds.right) + (x - mDownX);
                DockEditorGestures.Span span = DockEditorGestures.resize(mGeometry, item, mDrag == Drag.RESIZE_LEFT,
                    mBoard ? edge : x);
                if (span.equals(mSpan)) return;
                mSpan = span;
                Row row = mGeometry.row(item.spot.row);
                if (row == null) return;
                mGhost = span(row, span.first, span.width, item.spot.line, item.height);
                mGhostValid = DockEdit.resize(mController.layouts(), mController.kind(), item.spot,
                    span.first, span.width).isOk();
                break;
            }
            case MOVE_ROW: {
                int to = DockEditorGestures.rowAt(mGeometry, down.row, y);
                if (to == mRowTarget) return;
                mRowTarget = to;
                Row row = mGeometry.row(to);
                mGhost = row == null ? null : rect(row.bounds);
                mGhostValid = true;
                break;
            }
            default:
                return;
        }
        invalidate();
    }

    /**
     * The units {@code first} to {@code first + width - 1} on lines {@code line} to
     * {@code line + height - 1} of {@code row}: the row's height shared evenly among its lines, as
     * {@link Row#lineAt} reads it, held inside the row. Null when the units pass the row.
     */
    @VisibleForTesting
    @Nullable
    static RectF span(@NonNull Row row, int first, int width, int line, int height) {
        if (first < 0 || first + width > com.termux.app.controlbar.dock.DockLayout.UNITS || width < 1) return null;
        int lines = row.lines;
        int top = Math.max(0, Math.min(lines - 1, line));
        int end = Math.max(top + 1, Math.min(lines, top + Math.max(1, height)));
        float tall = row.bounds.bottom - row.bounds.top;
        return new RectF(row.xOf(first), row.bounds.top + tall * top / lines, row.xOf(first + width),
            row.bounds.top + tall * end / lines);
    }

    private void finishDrag(@NonNull Target down) {
        Item item = down.item;
        switch (mDrag) {
            case MOVE:
                if (item != null && mOverBin) mController.removeCarried(item.spot);
                else if (item != null && mDrop != null) mController.move(item.spot, mDrop);
                break;
            case RESIZE_CORNER:
            case RESIZE_TOP:
                // Only a changed size commits: a corner dragged back to where it began adds no step.
                if (item != null && mSize != null && !mSize.is(item.spot.first, item.width, item.height)) {
                    mController.resize(item.spot, mSize);
                }
                break;
            case RESIZE_LEFT:
            case RESIZE_RIGHT:
                if (item != null && mSpan != null
                    && (mSpan.first != item.spot.first || mSpan.width != item.width)) mController.resize(item.spot, mSpan);
                break;
            case MOVE_ROW:
                if (mRowTarget >= 0) mController.moveRow(down.row, mRowTarget);
                break;
            default:
                break;
        }
    }

    /** The Dock shows what the carry would do ({@link DockEditorController#previewCarry}). */
    private boolean mPreviewing;
    /** The item carried, as the layout holds it. */
    @Nullable private DockItem mCarried;

    private void resetTouch() {
        if (mPreviewing) {
            mPreviewing = false;
            if (mCarried != null && !mOverBin) {
                mController.landFrom(mCarried, mCarryRect.left, mCarryRect.top, mCarryRect.right, mCarryRect.bottom);
            }
            mController.endPreview();
        }
        mCarried = null;
        endCarry();
        mHold = DockEditorGestures.Hold.PRESSED;
        mSize = null;
        mCornerTall = false;
        mPulled = 0;
        mCarryRefused = false;
        mDown = null;
        mDrag = Drag.NONE;
        mDragging = false;
        mGhost = null;
        mGhostValid = true;
        mDrop = null;
        mSpan = null;
        mRowTarget = -1;
        mDownPageDot = -1;
        mDownNewRow = null;
        aimNewRow(null, false);
        removeCallbacks(mLongPress);
        mLongPressTarget = null;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mFlashing != null) mFlashing.cancel();
        endRowSwipe(true);
        if (mPreviewing) {
            mPreviewing = false;
            mController.endPreview();
        }
        endCarry();
        removeCallbacks(mLongPress);
        removeCallbacks(mUnsay);
        super.onDetachedFromWindow();
    }
}
