package com.termux.app.overview;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.util.Collections;
import java.util.List;

/**
 * The picture on a card: the panes of its {@link CardFacts} as outlined blocks. It is drawn from a
 * plain list {@link CardGeometry} filled when the card got its size and facts, with its paints made
 * once, so {@code onDraw} allocates nothing; and it draws only when it is told to, so a card at rest costs
 * nothing. It holds no view; its one bitmap route is a pane's picture from the store
 * ({@link #setPicture}, Trmx spec B), drawn centre-cropped with a reused paint, rects and clip, and
 * held only by reference: the store owns it.
 */
final class CardView extends android.view.View {

    private static final float OUTLINE_ALPHA = 0.34f;
    private static final float ACTIVE_OUTLINE_ALPHA = 0.7f;
    private static final float BLOCK_ALPHA = 0.2f;

    @Nullable private CardFacts.Workspace mFacts;
    @NonNull private List<CardGeometry.PaneBox> mPanes = Collections.emptyList();

    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mRect = new RectF();
    @Nullable private Bitmap mPicture;
    @NonNull private final Paint mPicturePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Rect mPictureSource = new Rect();
    @NonNull private final RectF mPictureBounds = new RectF();
    @NonNull private final int[] mSourceBox = new int[4];
    @NonNull private final Path mPictureClip = new Path();
    private float mPictureCorner;
    private boolean mPictureFromTop;
    private final int mInk;
    private final int mAccent;
    private float mPad;
    private final float mGap;
    private final float mCorner;

    CardView(@NonNull Context context, int ink, int accent) {
        super(context);
        Resources r = context.getResources();
        mInk = ink;
        mAccent = accent;
        mPad = r.getDimension(R.dimen.overview_card_pad);
        mGap = r.getDimension(R.dimen.overview_pane_gap);
        mCorner = r.getDimension(R.dimen.overview_pane_corner);
        mFill.setStyle(Paint.Style.FILL);
        mStroke.setStyle(Paint.Style.STROKE);
        mStroke.setStrokeWidth(r.getDimension(R.dimen.overview_pane_stroke));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The room left round the facts: a whole card's by default, none for a mark in a card's corner. */
    void setPad(float pad) {
        mPad = Math.max(0f, pad);
        layoutFacts();
        invalidate();
    }

    /** Gives the card its facts (null for a plain card) and draws them once. */
    void setFacts(@Nullable CardFacts.Workspace facts) {
        mFacts = facts;
        layoutFacts();
        invalidate();
    }

    /**
     * Gives the card a pane's picture (null for none): drawn over the whole card in place of the
     * facts, cropped to the card's proportions ({@link CardGeometry#pictureSource}).
     */
    void setPicture(@Nullable Bitmap picture) {
        if (picture == mPicture) return;
        mPicture = picture;
        layoutPicture();
        invalidate();
    }

    /** Keeps the picture's crop to its top ({@code fromTop}: a terminal's), else its centre. */
    void setPictureFromTop(boolean fromTop) {
        if (mPictureFromTop == fromTop) return;
        mPictureFromTop = fromTop;
        layoutPicture();
        invalidate();
    }

    /** The corner the picture is clipped to. */
    void setCornerRadius(float radius) {
        mPictureCorner = Math.max(0f, radius);
        layoutPicture();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutFacts();
        layoutPicture();
    }

    /** The picture's source crop and clip at the current size; nothing runs here per frame. */
    private void layoutPicture() {
        Bitmap picture = mPicture;
        mPictureClip.reset();
        if (picture == null || getWidth() <= 0 || getHeight() <= 0) return;
        CardGeometry.pictureSource(picture.getWidth(), picture.getHeight(), getWidth(), getHeight(),
            mPictureFromTop, mSourceBox);
        mPictureSource.set(mSourceBox[0], mSourceBox[1], mSourceBox[2], mSourceBox[3]);
        mPictureBounds.set(0f, 0f, getWidth(), getHeight());
        mPictureClip.addRoundRect(mPictureBounds, mPictureCorner, mPictureCorner, Path.Direction.CW);
    }

    /** Asks the geometry for the boxes at the current size; nothing runs here per frame. */
    private void layoutFacts() {
        float w = getWidth() - 2f * mPad;
        float h = getHeight() - 2f * mPad;
        mPanes = mFacts == null || w <= 0f || h <= 0f ? Collections.emptyList()
            : CardGeometry.workspace(mFacts, w, h, mGap);
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        Bitmap picture = mPicture;
        if (picture != null && !picture.isRecycled() && !mPictureSource.isEmpty()) {
            int clip = canvas.save();
            canvas.clipPath(mPictureClip);
            canvas.drawBitmap(picture, mPictureSource, mPictureBounds, mPicturePaint);
            canvas.restoreToCount(clip);
            return;
        }
        if (mPanes.isEmpty()) return;
        int save = canvas.save();
        canvas.translate(mPad, mPad);
        for (int i = 0; i < mPanes.size(); i++) drawPane(canvas, mPanes.get(i));
        canvas.restoreToCount(save);
    }

    private void drawPane(@NonNull Canvas canvas, @NonNull CardGeometry.PaneBox pane) {
        mRect.set(pane.left, pane.top, pane.right, pane.bottom);
        mFill.setColor(withAlpha(mInk, BLOCK_ALPHA));
        canvas.drawRoundRect(mRect, mCorner, mCorner, mFill);
        mStroke.setColor(pane.pane.active ? withAlpha(mAccent, ACTIVE_OUTLINE_ALPHA)
            : withAlpha(mInk, OUTLINE_ALPHA));
        canvas.drawRoundRect(mRect, mCorner, mCorner, mStroke);
    }

    private static int withAlpha(int color, float alpha) {
        return (color & 0x00FFFFFF) | (Math.round(alpha * 255f) << 24);
    }
}
