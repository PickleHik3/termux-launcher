package com.termux.app.controlbar.dock.editor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.Nullable;

import com.termux.R;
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
    private static final float CELL_RADIUS_DP = 10f;
    /** The ghost under the finger while a sheet chip is held, dp square. */
    private static final float HELD_GHOST_DP = 44f;
    private static final float PAGE_DOT_DP = 6f;
    private static final float PAGE_DOT_GAP_DP = 10f;

    @NonNull private final DockEditorController mController;
    @NonNull private final DockEditorGestures mGestures;
    private final float mDensity;
    private final int mSlop;

    private final Paint mRowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mRowHandlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGhostFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGhostStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mAccentText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPageDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Worked out in {@link #update}. */
    @NonNull private Geometry mGeometry = Geometry.EMPTY;
    @NonNull private Selection mSelection = Selection.NONE;
    private final List<RectF> mRowRects = new ArrayList<>();
    private final List<RectF> mCellRects = new ArrayList<>();
    private boolean mReservedSeen;
    private final List<RectF> mRowHandles = new ArrayList<>();
    private final List<RectF> mRings = new ArrayList<>();
    private int mSelectedRowHandle = -1;
    @NonNull private float[] mDots = new float[0];
    private final RectF mSingle = new RectF();
    private boolean mHasSingle;
    private final RectF mScratch = new RectF();
    /** The page line: shown, its words, the add-page word's rectangle, the dots' centres. */
    private boolean mPageLine;
    @NonNull private String mPageText = "";
    @NonNull private String mAddRowText = "";
    private final RectF mAddRow = new RectF();
    @NonNull private float[] mPageDotX = new float[0];
    private float mPageLineY;
    private int mPageInFront;
    /** The page count the last update was worked out for (the dots exist only with a page line). */
    private int mPageCount = -1;

    /** A button held from the sheet: its words, where the finger is, and the cells it would take. */
    @Nullable private String mHeldLabel;
    @Nullable private CharSequence mHeldSource;
    @Nullable private DockEditorController.Placement mHeldPlace;
    private boolean mHeldPlaceSet;
    private float mHeldX;
    private float mHeldY;
    private final RectF mHeldBox = new RectF();
    private float mHeldBoxHalf;

    /** The touch under way. */
    @Nullable private Target mDown;
    private Drag mDrag = Drag.NONE;
    private boolean mDragging;
    private float mDownX;
    /** Where the press began on the screen: quick add's menu opens there on a hold of an empty cell. */
    private float mDownRawX;
    private float mDownRawY;
    private long mDownTime;
    /** The view beneath that a swipe from an empty cell was handed on to, until the gesture ends. */
    @Nullable private View mHandTarget;
    private final int[] mHandAt = new int[2];
    private final int[] mHandTargetAt = new int[2];
    private float mDownY;
    @Nullable private RectF mGhost;
    private boolean mGhostValid = true;
    @Nullable private DockEditorGestures.Drop mDrop;
    @Nullable private DockEditorGestures.Span mSpan;
    private int mRowTarget = -1;
    private int mDownPageDot = -1;
    private boolean mDownAddRow;
    /** An unselected item pressed while others are selected: a hold that long adds it. */
    @Nullable private Target mLongPressTarget;
    private boolean mLongPressed;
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
        mLongPressed = true;
        if (target.kind == DockEditorGestures.Kind.EMPTY_CELL) mController.holdEmpty(target, mDownRawX, mDownRawY);
        else mController.longPress(target);
    }


    DockEditorOverlay(@NonNull Context context, @NonNull DockEditorController controller, int dockInk) {
        super(context);
        mController = controller;
        mDensity = context.getResources().getDisplayMetrics().density;
        mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mGestures = new DockEditorGestures(WidgetEditChrome.HANDLE_HIT_DP * mDensity, ROW_HANDLE_DP * mDensity);
        int primary = M3.primary(context);
        int onSurface = dockInk;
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
        float textSize = 12f * context.getResources().getDisplayMetrics().scaledDensity;
        mTextPaint.setColor(DockEditorLook.withAlpha(onSurface, 0xCC));
        mTextPaint.setTextSize(textSize);
        mAccentText.setColor(onSurface);
        mAccentText.setTextSize(textSize);
        mAccentText.setTextAlign(Paint.Align.RIGHT);
        mPageDotPaint.setColor(onSurface);
        mAddRowText = context.getString(R.string.dock_editor_add_row);
        mSaidFill.setColor(com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorSurfaceInverse, 0xFF303030));
        mSaidText.setColor(com.google.android.material.color.MaterialColors.getColor(context,
            com.google.android.material.R.attr.colorOnSurfaceInverse, 0xFFFFFFFF));
        mSaidText.setTextSize(textSize);
        mSaidText.setTextAlign(Paint.Align.CENTER);
        // Advertises interactivity to the hosts' hit tests, as widget editing's overlay does.
        setClickable(true);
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
        track(x, y);
        invalidate();
        return true;
    }

    void dragDriven(float x, float y) {
        if (mDown != null && mDragging) track(x, y);
    }

    /** The driven drag ends: dropped where it stands, or put back when {@code canceled}. */
    void endDriven(boolean canceled) {
        Target down = mDown;
        boolean live = mDragging && mDrag != Drag.NONE;
        // The drop is read before the touch state goes, as a lift does.
        if (!canceled && down != null && live) finishDrag(down);
        resetTouch();
        invalidate();
    }

    /** Shows {@code words} where the finger last was (the drop point) for a moment. */
    void sayAtDrop(@NonNull String words) {
        mSaid = words;
        mSaidX = mLastX;
        mSaidY = mLastY;
        removeCallbacks(mUnsay);
        postDelayed(mUnsay, SAID_MS);
        invalidate();
    }

    /** The refusal shown at the drop point now, or null. */
    @VisibleForTesting @Nullable String said() {
        return mSaid;
    }

    /**
     * A button held from the sheet follows the finger: a small ghost under it, and the cells it would
     * take highlighted (outlined plainly when the model would refuse them). Only this view is
     * invalidated, and only while the finger moves.
     */
    void setHold(@NonNull CharSequence label, float x, float y, @Nullable DockEditorController.Placement place) {
        mHeldX = x;
        mHeldY = y;
        if (mHeldLabel == null || mHeldSource != label) {
            mHeldSource = label;
            // Worked out once per hold: the words fitted to the ghost.
            mHeldBoxHalf = HELD_GHOST_DP * mDensity / 2f;
            mHeldLabel = android.text.TextUtils.ellipsize(label, new android.text.TextPaint(mTextPaint),
                mHeldBoxHalf * 2f - 4 * mDensity, android.text.TextUtils.TruncateAt.END).toString();
            mHeldPlace = null;
            mHeldPlaceSet = false;
        }
        // The controller hands back the same answer while the finger stays on one cell.
        if (!mHeldPlaceSet || place != mHeldPlace) {
            mHeldPlace = place;
            mHeldPlaceSet = true;
            Row row = place == null ? null : mGeometry.row(place.drop.row);
            mGhost = row == null ? null : span(row, place.drop.first, place.width, place.drop.line, 1);
            mGhostValid = place != null && place.valid;
        }
        invalidate();
    }

    void clearHold() {
        if (mHeldLabel == null && mGhost == null) return;
        mHeldLabel = null;
        mHeldSource = null;
        mHeldPlace = null;
        mHeldPlaceSet = false;
        mGhost = null;
        mGhostValid = true;
        invalidate();
    }

    /** Works out everything drawn from the controller's geometry and selection; invalidates when it changed. */
    void update() {
        Geometry geometry = mController.geometry();
        Selection selection = mController.selection();
        // Always under the rows: with no row that turns (every shipped row stays), "+ Add page" still shows and
        // the controller says why nothing was added.
        boolean pageLine = !geometry.isEmpty();
        int pages = mController.pageCount();
        int page = mController.page();
        boolean reserved = mController.statusReserved();
        if (geometry == mGeometry && selection.equals(mSelection) && pageLine == mPageLine
            && pages == mPageCount && page == mPageInFront && reserved == mReservedSeen) {
            return;
        }
        mGeometry = geometry;
        mReservedSeen = reserved;
        mSelection = selection;
        mPageInFront = page;
        mPageCount = pages;
        mRowRects.clear();
        mCellRects.clear();
        mRowHandles.clear();
        mRings.clear();
        mSelectedRowHandle = -1;
        mHasSingle = false;
        List<Float> dots = new ArrayList<>();
        float ring = WidgetEditChrome.RING_OFFSET_DP * mDensity;
        for (Row row : geometry.rows) {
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
            }
            mRowHandles.add(handle);
            addEmptyMarks(row, dots);
            for (Item item : row.items) {
                // A status block the Dock does not hold keeps its cells but draws nothing here: the
                // top bar's outline is edit mode's (the controller reads the row's place).
                if (!mController.isReserved(item.spot)) {
                    RectF cell = rect(item.bounds);
                    cell.inset(mDensity, mDensity);
                    mCellRects.add(cell);
                }
                if (selection.contains(item.spot)) {
                    RectF selected = rect(item.bounds);
                    selected.inset(-ring, -ring);
                    keepInCard(selected, geometry);
                    mRings.add(selected);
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
        mDots = new float[dots.size()];
        for (int i = 0; i < mDots.length; i++) mDots[i] = dots.get(i);
        mPageLine = pageLine;
        if (pageLine) {
            Row last = geometry.rows.isEmpty() ? null : geometry.rows.get(geometry.rows.size() - 1);
            float top = last == null ? geometry.card.top : last.bounds.bottom;
            float line = PAGE_LINE_DP * mDensity;
            mPageLineY = Math.min(geometry.card.bottom - line / 2f, top + line / 2f);
            // One page has nothing to count or turn to: only "+ Add row" shows.
            mPageText = pages < 2 ? "" : getContext().getString(R.string.dock_editor_page, page + 1, pages);
            float right = geometry.card.right - ROW_HANDLE_DP * mDensity;
            float width = mAccentText.measureText(mAddRowText);
            mAddRow.set(right - width - 8 * mDensity, mPageLineY - line / 2f, right + 8 * mDensity, mPageLineY + line / 2f);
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
     * A dot's centre (x, then y) for every empty cell of {@code row}, line by line: each in the
     * middle of its column on its own line, the cell a tap there aims the Add sheet at.
     */
    static void addEmptyMarks(@NonNull Row row, @NonNull List<Float> dots) {
        for (int line = 0; line < row.lines; line++) {
            float y = row.lineCenterY(line);
            for (int c = 0; c < row.cells.size(); c++) {
                if (row.itemAt(line, c) != null) continue;
                dots.add(row.cells.get(c).centerX());
                dots.add(y);
            }
        }
    }

    /** The free-cell dots as drawn. */
    @androidx.annotation.VisibleForTesting
    int dotCount() { return mDots.length / 2; }

    /** The item outlines as drawn (one per item that is not a reserved status block). */
    @androidx.annotation.VisibleForTesting
    @NonNull List<RectF> cellRects() { return mCellRects; }

    /** The selection's rings as drawn (one per selected item, or the row's). */
    @androidx.annotation.VisibleForTesting
    @NonNull List<RectF> rings() { return mRings; }

    @NonNull
    private static RectF rect(@NonNull Box box) {
        return new RectF(box.left, box.top, box.right, box.bottom);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (mGeometry.isEmpty()) return;
        float radius = CELL_RADIUS_DP * mDensity;
        if (mHeldLabel != null) drawHeld(canvas, radius);
        for (int i = 0; i < mRowRects.size(); i++) canvas.drawRoundRect(mRowRects.get(i), radius, radius, mRowPaint);
        for (int i = 0; i < mCellRects.size(); i++) canvas.drawRoundRect(mCellRects.get(i), radius, radius, mCellPaint);
        if (mDots.length > 0) canvas.drawPoints(mDots, mDotPaint);
        for (int i = 0; i < mRowHandles.size(); i++) {
            RectF handle = mRowHandles.get(i);
            float r = handle.width() / 2f;
            canvas.drawRoundRect(handle, r, r, i == mSelectedRowHandle ? mHandlePaint : mRowHandlePaint);
        }
        if (mGhost != null) {
            canvas.drawRoundRect(mGhost, radius, radius, mGhostFill);
            canvas.drawRoundRect(mGhost, radius, radius, mGhostValid ? mGhostStroke : mRowPaint);
        }
        if (!mDragging) {
            for (int i = 0; i < mRings.size(); i++) canvas.drawRoundRect(mRings.get(i), radius, radius, mRingPaint);
            if (mHasSingle) {
                float length = Math.min(WidgetEditChrome.HANDLE_LENGTH_DP * mDensity, mSingle.height() * 0.7f);
                float thickness = WidgetEditChrome.HANDLE_THICKNESS_DP * mDensity;
                drawHandle(canvas, WidgetEditPolicy.Handle.LEFT, length, thickness);
                drawHandle(canvas, WidgetEditPolicy.Handle.RIGHT, length, thickness);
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
            canvas.drawText(mAddRowText, mAddRow.right - 8 * mDensity, baseline, mAccentText);
        }
        if (mSaid != null) drawSaid(canvas);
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

    /** Drawn first, so the rows' outlines and the drop's cells stay over it. */
    private void drawHeld(@NonNull Canvas canvas, float radius) {
        mHeldBox.set(mHeldX - mHeldBoxHalf, mHeldY - mHeldBoxHalf, mHeldX + mHeldBoxHalf, mHeldY + mHeldBoxHalf);
        canvas.drawRoundRect(mHeldBox, radius, radius, mGhostFill);
        canvas.drawRoundRect(mHeldBox, radius, radius, mGhostStroke);
        float baseline = mHeldY - (mTextPaint.descent() + mTextPaint.ascent()) / 2f;
        mTextPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(mHeldLabel, mHeldX, baseline, mTextPaint);
        mTextPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawHandle(@NonNull Canvas canvas, @NonNull WidgetEditPolicy.Handle handle, float length,
                            float thickness) {
        WidgetEditChrome.handleBar(handle, mSingle, length, thickness, mScratch);
        float r = thickness / 2f;
        canvas.drawRoundRect(mScratch, r, r, mHandlePaint);
    }

    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                cancelHandOn();
                resetTouch();
                mLastX = x;
                mLastY = y;
                if (mPageLine && Math.abs(y - mPageLineY) <= PAGE_LINE_DP * mDensity / 2f
                    && mGeometry.card.contains(x, y)) {
                    if (mAddRow.contains(x, y)) {
                        mDownAddRow = true;
                        return true;
                    }
                    int dot = pageDotAt(x);
                    if (dot >= 0) {
                        mDownPageDot = dot;
                        return true;
                    }
                }
                // Edit mode's touch owner has the Dock's things; a press it left goes on to the screen,
                // except on an empty cell: a tap there opens the Add sheet, a hold quick add's menu.
                if (mOwnedElsewhere) {
                    Target empty = mGestures.hit(mGeometry, Selection.NONE, x, y);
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
                mDrag = target.kind == DockEditorGestures.Kind.OUTSIDE
                    ? Drag.NONE : DockEditorGestures.dragOf(mSelection, target);
                mDownX = x;
                mDownY = y;
                if (!mSelection.items.isEmpty()) {
                    // A bar handle reaches into the next item: the press is on what is under the finger.
                    Target pressed = target.kind == DockEditorGestures.Kind.HANDLE_LEFT
                        || target.kind == DockEditorGestures.Kind.HANDLE_RIGHT
                        ? mGestures.hit(mGeometry, Selection.NONE, x, y) : target;
                    if (pressed.kind == DockEditorGestures.Kind.ITEM && pressed.item != null
                        && !mSelection.contains(pressed.item.spot)) {
                        mLongPressTarget = pressed;
                        postDelayed(mLongPress, ViewConfiguration.getLongPressTimeout());
                    }
                }
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mOwnedElsewhere) {
                    // A press on an empty cell is only a tap or a hold: once it travels it is a swipe,
                    // and goes on to the view beneath as if this view had never taken it.
                    if (mHandTarget != null) {
                        forwardHandOn(event);
                    } else if (mDown != null && !mDragging && Math.hypot(x - mDownX, y - mDownY) >= mSlop) {
                        handOn(event);
                    }
                    return true;
                }
                if (mDown == null) return true;
                if (mLongPressTarget != null && Math.hypot(x - mDownX, y - mDownY) >= mSlop) {
                    removeCallbacks(mLongPress);
                    mLongPressTarget = null;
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
                if (mHandTarget != null) {
                    forwardHandOn(event);
                    mHandTarget = null;
                    return true;
                }
                if (mDownAddRow && mAddRow.contains(x, y)) {
                    resetTouch();
                    mController.addRow();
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
                boolean pressed = mLongPressed;
                float downX = mDownX;
                float downY = mDownY;
                if (down != null && dragged && mDrag != Drag.NONE) finishDrag(down);
                resetTouch();
                if (down != null && !dragged && !pressed) {
                    // A bar handle reaches into the next item: a tap there is a tap on what is under the finger.
                    if (down.kind == DockEditorGestures.Kind.HANDLE_LEFT || down.kind == DockEditorGestures.Kind.HANDLE_RIGHT) {
                        down = mGestures.hit(mGeometry, Selection.NONE, downX, downY);
                    }
                    mController.tap(down.kind == DockEditorGestures.Kind.OUTSIDE
                        ? new Target(DockEditorGestures.Kind.CARD, -1, -1, null) : down);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                if (mHandTarget != null) {
                    forwardHandOn(event);
                    mHandTarget = null;
                }
                resetTouch();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    /**
     * A swipe that began on an empty cell: the view beneath this one in the window takes it. Its press
     * is replayed at the original point and the move that crossed touch slop follows; the rest of the
     * gesture is forwarded by {@link #forwardHandOn}. The view is given the events directly, never
     * through the root, so no dispatch runs inside this one. Nothing beneath takes it: nothing happens.
     */
    private void handOn(@NonNull MotionEvent move) {
        removeCallbacks(mLongPress);
        float downX = mDownX;
        float downY = mDownY;
        long downTime = mDownTime;
        resetTouch();
        mDragging = true;
        MotionEvent down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, downX, downY, 0);
        try {
            mHandTarget = beneathTaking(down);
        } finally {
            down.recycle();
        }
        if (mHandTarget != null) forwardHandOn(move);
    }

    /**
     * Gives the nearest view below this one in the window that holds the press and takes it the press
     * ({@code down}, in this view's coordinates); null when none does. Walks the siblings under this
     * view and under each ancestor, nearest first, as a dispatch would.
     */
    @Nullable
    private View beneathTaking(@NonNull MotionEvent down) {
        getLocationInWindow(mHandAt);
        float wx = mHandAt[0] + down.getX();
        float wy = mHandAt[1] + down.getY();
        View child = this;
        while (child.getParent() instanceof android.view.ViewGroup) {
            android.view.ViewGroup parent = (android.view.ViewGroup) child.getParent();
            for (int i = parent.indexOfChild(child) - 1; i >= 0; i--) {
                View sibling = parent.getChildAt(i);
                if (sibling.getVisibility() != VISIBLE) continue;
                sibling.getLocationInWindow(mHandTargetAt);
                float lx = wx - mHandTargetAt[0];
                float ly = wy - mHandTargetAt[1];
                if (lx < 0 || ly < 0 || lx >= sibling.getWidth() || ly >= sibling.getHeight()) continue;
                down.setLocation(lx, ly);
                boolean taken = sibling.dispatchTouchEvent(down);
                down.setLocation(wx - mHandAt[0], wy - mHandAt[1]);
                if (taken) return sibling;
            }
            child = parent;
        }
        return null;
    }

    /** Forwards the gesture's event to the view it was handed on to, in that view's coordinates; a gone one is dropped. */
    private void forwardHandOn(@NonNull MotionEvent event) {
        View target = mHandTarget;
        if (target == null) return;
        if (!target.isAttachedToWindow() || !isAttachedToWindow()) {
            cancelHandOn();
            return;
        }
        getLocationInWindow(mHandAt);
        target.getLocationInWindow(mHandTargetAt);
        float dx = mHandAt[0] - mHandTargetAt[0];
        float dy = mHandAt[1] - mHandTargetAt[1];
        event.offsetLocation(dx, dy);
        try {
            target.dispatchTouchEvent(event);
        } finally {
            event.offsetLocation(-dx, -dy);
        }
    }

    /** Ends a hand-on in flight with a cancel, so the view it went to lets go of the gesture. */
    private void cancelHandOn() {
        View target = mHandTarget;
        mHandTarget = null;
        if (target == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(mDownTime, now, MotionEvent.ACTION_CANCEL, mLastX, mLastY, 0);
        try {
            target.dispatchTouchEvent(cancel);
        } finally {
            cancel.recycle();
        }
    }

    @VisibleForTesting boolean pageLineShown() { return mPageLine; }

    @VisibleForTesting @NonNull RectF addRowRect() { return mAddRow; }

    @VisibleForTesting @NonNull String addRowText() { return mAddRowText; }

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
                DockEditorGestures.Drop drop = DockEditorGestures.drop(mGeometry, item, down.cell, down.line, x, y);
                if (drop == null || drop.equals(mDrop)) return;
                mDrop = drop;
                Row row = mGeometry.row(drop.row);
                if (row == null) return;
                mGhost = span(row, drop.first, item.width,
                    drop.line == DockEdit.KEEP_LINE ? item.spot.line : drop.line, item.height);
                mGhostValid = mController.trialMove(item.spot, drop).isOk();
                break;
            }
            case RESIZE_LEFT:
            case RESIZE_RIGHT: {
                if (item == null) return;
                DockEditorGestures.Span span = DockEditorGestures.resize(mGeometry, item, mDrag == Drag.RESIZE_LEFT, x);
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
     * The cells {@code first} to {@code first + width - 1} on lines {@code line} to
     * {@code line + height - 1} of {@code row}: the row's height shared evenly among its lines, as
     * {@link Row#lineAt} reads it, held inside the row. Null when the cells pass the row.
     */
    @VisibleForTesting
    @Nullable
    static RectF span(@NonNull Row row, int first, int width, int line, int height) {
        if (first < 0 || first + width > row.cells.size() || width < 1) return null;
        Box from = row.cells.get(first);
        Box to = row.cells.get(first + width - 1);
        int lines = row.lines;
        int top = Math.max(0, Math.min(lines - 1, line));
        int end = Math.max(top + 1, Math.min(lines, top + Math.max(1, height)));
        float tall = from.bottom - from.top;
        return new RectF(from.left, from.top + tall * top / lines, to.right, from.top + tall * end / lines);
    }

    private void finishDrag(@NonNull Target down) {
        Item item = down.item;
        switch (mDrag) {
            case MOVE:
                if (item != null && mDrop != null) mController.move(item.spot, mDrop);
                break;
            case RESIZE_LEFT:
            case RESIZE_RIGHT:
                if (item != null && mSpan != null) mController.resize(item.spot, mSpan);
                break;
            case MOVE_ROW:
                if (mRowTarget >= 0) mController.moveRow(down.row, mRowTarget);
                break;
            default:
                break;
        }
    }

    private void resetTouch() {
        mDown = null;
        mDrag = Drag.NONE;
        mDragging = false;
        mGhost = null;
        mGhostValid = true;
        mDrop = null;
        mSpan = null;
        mRowTarget = -1;
        mDownPageDot = -1;
        mDownAddRow = false;
        removeCallbacks(mLongPress);
        mLongPressTarget = null;
        mLongPressed = false;
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelHandOn();
        removeCallbacks(mLongPress);
        removeCallbacks(mUnsay);
        super.onDetachedFromWindow();
    }
}
