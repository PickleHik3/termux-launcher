package com.termux.app.controlbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * The status popover's small drawings: a bar filled to a share (the memory's allocation, a process's
 * meter, today's temperature range with a mark at now) and the battery drawn at its charge. Each
 * draws from a fraction it was given; nothing is allocated in a draw.
 */
final class StatusPopoverArt {

    private StatusPopoverArt() {}

    /** A rounded bar filled to a share. */
    static final class Bar extends View {
        /** How the share is shown. */
        enum Form {
            /** The share in the accent, a gap, then the rest in the track (the memory's allocation). */
            SPLIT,
            /** The track whole and the share over it in the accent (a process's meter). */
            METER,
            /** The track whole in a faded accent with a dot at the share (today's range, now marked). */
            MARK
        }

        @NonNull private final Form mForm;
        @NonNull private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final RectF mRect = new RectF();
        private final float mGap;
        private float mShare = -1f;

        Bar(@NonNull Context context, @NonNull Form form, int ink, int accent) {
            super(context);
            mForm = form;
            float density = context.getResources().getDisplayMetrics().density;
            mGap = 3f * density;
            mTrack.setColor(form == Form.MARK ? ColorUtils.setAlphaComponent(accent, 0x55)
                : ColorUtils.setAlphaComponent(ink, form == Form.SPLIT ? 0x2D : 0x19));
            mFill.setColor(accent);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        /** The share, 0..1; below 0 nothing is filled. */
        void setShare(float share) {
            if (share == mShare) return;
            mShare = share;
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float r = Math.min(h / 2f, mForm == Form.SPLIT ? 4f * getResources().getDisplayMetrics().density : h / 2f);
            float share = Math.max(0f, Math.min(1f, mShare));
            if (mForm == Form.MARK) {
                float dot = h * 1.6f;
                mRect.set(0f, 0f, w, h);
                canvas.drawRoundRect(mRect, r, r, mTrack);
                if (mShare >= 0f) {
                    float x = dot / 2f + share * (w - dot);
                    canvas.drawCircle(x, h / 2f, dot / 2f, mFill);
                }
                return;
            }
            if (mForm == Form.METER || mShare < 0f) {
                mRect.set(0f, 0f, w, h);
                canvas.drawRoundRect(mRect, r, r, mTrack);
                if (mShare <= 0f) return;
                mRect.set(0f, 0f, Math.max(h, share * w), h);
                canvas.drawRoundRect(mRect, r, r, mFill);
                return;
            }
            // Split: the share and the rest, each with its own ends, a gap between them.
            float split = share * w;
            if (split > 0f) {
                mRect.set(0f, 0f, share >= 1f ? w : Math.max(h, split - mGap / 2f), h);
                canvas.drawRoundRect(mRect, r, r, mFill);
            }
            if (share < 1f) {
                mRect.set(split > 0f ? Math.min(w - h, split + mGap / 2f) : 0f, 0f, w, h);
                canvas.drawRoundRect(mRect, r, r, mTrack);
            }
        }
    }

    /** The battery lying down, nub to the right, its body filled to the charge in the accent. */
    static final class Battery extends View {
        @NonNull private final Paint mOutline = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final Paint mNub = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final RectF mRect = new RectF();
        private final float mDensity;
        private float mShare = -1f;

        Battery(@NonNull Context context, int ink, int accent) {
            super(context);
            mDensity = context.getResources().getDisplayMetrics().density;
            mOutline.setStyle(Paint.Style.STROKE);
            mOutline.setStrokeWidth(1.5f * mDensity);
            mOutline.setColor(ColorUtils.setAlphaComponent(ink, 0xB3));
            mNub.setColor(ColorUtils.setAlphaComponent(ink, 0x99));
            mFill.setColor(accent);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setShare(float share) {
            if (share == mShare) return;
            mShare = share;
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float stroke = mOutline.getStrokeWidth();
            float nub = 0.07f * w;
            // The body: three quarters as tall as wide is the board's 76 by 36 in a 90 by 48 box.
            float bodyRight = w - nub - 2f * mDensity;
            float corner = h * 0.25f;
            mRect.set(stroke / 2f, h * 0.125f, bodyRight, h * 0.875f);
            canvas.drawRoundRect(mRect, corner, corner, mOutline);
            float nubTop = h * 0.375f;
            mRect.set(bodyRight + 1.5f * mDensity, nubTop, w, h - nubTop);
            canvas.drawRoundRect(mRect, nub / 2f, nub / 2f, mNub);
            if (mShare <= 0f) return;
            float inset = 4f * mDensity;
            float left = stroke / 2f + inset;
            float right = bodyRight - inset;
            float fillRight = left + Math.max(0f, Math.min(1f, mShare)) * (right - left);
            float inner = corner - inset / 2f;
            mRect.set(left, h * 0.125f + inset, Math.max(left + inner, fillRight), h * 0.875f - inset);
            canvas.drawRoundRect(mRect, inner, inner, mFill);
        }
    }
}
