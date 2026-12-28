package com.termux.app.editmode;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.chrome.RetroCase;
import com.termux.app.chrome.RetroCaseSkin;

/**
 * One of a CRT's control styles as it looks, drawn by what dresses the Dock and the keyboard: three
 * tools, the last one on, over three keys and Enter. Ringed while it is the one in force.
 */
final class ControlStyleTile extends View {

    private static final float CORNER_DP = 12f;
    private static final float INSET_DP = 6f;
    private static final float GAP_DP = 3f;
    private static final float ICON_DP = 14f;
    private static final float TEXT_DP = 12f;
    private static final String[] KEYS = {"a", "s", "d"};

    private final float mDensity;
    @NonNull private final RetroCaseSkin mSkin;
    @NonNull private final Drawable[] mTools;
    @NonNull private final Drawable mEnter;
    private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect mSlab = new Rect();
    private final RectF mAt = new RectF();
    @NonNull private final RetroCaseSkin.Shape mShape;
    private boolean mWorn;
    @ColorInt private int mAccent;
    @ColorInt private int mHairline;

    ControlStyleTile(@NonNull Context context) {
        super(context);
        mDensity = context.getResources().getDisplayMetrics().density;
        mSkin = new RetroCaseSkin(mDensity);
        mSkin.setShare(1f);
        mTools = new Drawable[] {icon(R.drawable.ic_symbol_add), icon(R.drawable.ic_ms_search),
            icon(R.drawable.ic_ms_keyboard)};
        mEnter = icon(R.drawable.ic_rl_enter);
        mShape = (canvas, paint) -> {
            float radius = mSkin.cornerPx(CORNER_DP * mDensity);
            canvas.drawRoundRect(mAt, radius, radius, paint);
        };
        mText.setTypeface(Typeface.MONOSPACE);
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTextSize(TEXT_DP * mDensity);
        mLine.setStyle(Paint.Style.STROKE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), CORNER_DP * mDensity);
            }
        });
    }

    @NonNull
    private Drawable icon(@DrawableRes int res) {
        return java.util.Objects.requireNonNull(
            androidx.appcompat.content.res.AppCompatResources.getDrawable(getContext(), res)).mutate();
    }

    /** Shows {@code worn}, ringed in {@code accent} while it is the choice in force. */
    void show(@NonNull RetroCase worn, boolean chosen, @ColorInt int accent, @ColorInt int hairline) {
        boolean turned = mSkin.setCase(worn);
        if (!turned && mWorn == chosen && mAccent == accent && mHairline == hairline) return;
        mWorn = chosen;
        mAccent = accent;
        mHairline = hairline;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        RetroCase worn = mSkin.worn();
        if (worn == null) return;
        mSlab.set(0, 0, getWidth(), getHeight());
        mSkin.drawSlab(canvas, mSlab, CORNER_DP * mDensity, 0, 1f);
        float inset = INSET_DP * mDensity;
        float gap = GAP_DP * mDensity;
        float width = getWidth() - 2f * inset;
        float rows = getHeight() - 2f * inset - gap;
        float toolsFoot = inset + rows * 0.45f;
        for (int i = 0; i < mTools.length; i++) {
            float cell = (width - 2f * gap) / 3f;
            float left = inset + i * (cell + gap);
            boolean on = i == mTools.length - 1;
            piece(canvas, RetroCaseSkin.Piece.TOOL, on, left, inset, cell, toolsFoot);
            print(canvas, mTools[i], RetroCaseSkin.Piece.TOOL, on);
        }
        boolean ruled = worn.finish == RetroCase.Finish.INK;
        float keysTop = toolsFoot + gap;
        float key = (width - 3f * gap) / 4f;
        for (int i = 0; i <= KEYS.length; i++) {
            float left = inset + i * (key + gap);
            boolean enter = i == KEYS.length;
            mAt.set(left, keysTop, left + key, getHeight() - inset);
            if (!ruled) {
                mSkin.drawPiece(canvas, mAt, RetroCaseSkin.Piece.CHIP, enter, false, mShape);
            } else {
                mLine.setStrokeWidth(mDensity);
                mLine.setColor(enter ? worn.lit : worn.line);
                if (enter) mShape.draw(canvas, mLine);
                else if (i > 0) canvas.drawLine(left - gap / 2f, keysTop, left - gap / 2f, mAt.bottom, mLine);
            }
            if (enter) {
                print(canvas, mEnter, RetroCaseSkin.Piece.CHIP, true);
                continue;
            }
            mText.setColor(worn.letter);
            canvas.drawText(KEYS[i], mAt.centerX(), mAt.centerY() + mSkin.printShiftPx(RetroCaseSkin.Piece.CHIP, false)
                - (mText.ascent() + mText.descent()) / 2f, mText);
        }
        float ring = (mWorn ? 2f : 1f) * mDensity;
        mLine.setStrokeWidth(ring);
        mLine.setColor(mWorn ? mAccent : mHairline);
        mAt.set(ring / 2f, ring / 2f, getWidth() - ring / 2f, getHeight() - ring / 2f);
        float corner = CORNER_DP * mDensity - ring / 2f;
        canvas.drawRoundRect(mAt, corner, corner, mLine);
    }

    private void piece(@NonNull Canvas canvas, @NonNull RetroCaseSkin.Piece piece, boolean on, float left, float top,
                       float width, float bottom) {
        mAt.set(left, top, left + width, bottom);
        mSkin.drawPiece(canvas, mAt, piece, on, false, mShape);
    }

    /** {@code icon} in the middle of the face at {@link #mAt}. */
    private void print(@NonNull Canvas canvas, @NonNull Drawable icon, @NonNull RetroCaseSkin.Piece piece, boolean on) {
        float half = Math.min(ICON_DP * mDensity, mAt.height() * 0.72f) / 2f;
        float x = mAt.centerX();
        float y = mAt.centerY() + mSkin.printShiftPx(piece, false);
        icon.setBounds(Math.round(x - half), Math.round(y - half), Math.round(x + half), Math.round(y + half));
        icon.setTint(mSkin.printOn(piece, on, 0));
        icon.draw(canvas);
    }
}
