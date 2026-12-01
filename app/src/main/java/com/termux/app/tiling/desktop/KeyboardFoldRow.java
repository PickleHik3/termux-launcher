package com.termux.app.tiling.desktop;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.termux.app.tiling.KeyboardFold;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongConsumer;

/**
 * The row of tabs the other windows fold into while the keyboard is up (#487): one tab per folded
 * window, at the boxes {@link KeyboardFold} gives, in the window tab's look (its capsule ground,
 * edge, kind glyph and label, {@link TilingTabStrip}). A tap on a tab shows its window. It fills
 * the Workspace's viewport but takes touches only on its tabs; nothing draws per frame.
 */
final class KeyboardFoldRow extends FrameLayout {

    /** The separator between a tab's number and its window's name. */
    private static final String NUMBER_SEPARATOR = " · ";

    @NonNull private final LongConsumer mOnTab;
    private final float mDensity;
    private final int mInk;
    private final int mSurface;
    @NonNull private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final TabLabels.Measure mMeasure = mText::measureText;
    @NonNull private final List<FoldTab> mTabs = new ArrayList<>();

    KeyboardFoldRow(@NonNull Context context, @NonNull LongConsumer onTab) {
        super(context);
        mOnTab = onTab;
        mDensity = context.getResources().getDisplayMetrics().density;
        float scaled = context.getResources().getDisplayMetrics().scaledDensity;
        float fontScale = mDensity > 0f ? scaled / mDensity : 1f;
        mInk = com.google.android.material.color.MaterialColors.getColor(this,
            com.google.android.material.R.attr.colorOnSurface, Color.WHITE);
        mSurface = com.google.android.material.color.MaterialColors.getColor(this,
            com.google.android.material.R.attr.colorSurfaceContainerHigh, Color.DKGRAY);
        mText.setTypeface(Typeface.MONOSPACE);
        mText.setTextSize(TabStripLayout.TEXT_SP * TabStripLayout.textScale(fontScale) * mDensity);
        mText.setColor(mInk);
        setClipChildren(true);
    }

    /**
     * Shows {@code tabs}, each named by its window's header tab in {@code names}. Nothing is laid
     * out or drawn again when neither changed.
     */
    void set(@NonNull List<KeyboardFold.Tab> tabs, @NonNull Map<Long, TilingTabStrip.Tab> names) {
        while (mTabs.size() > tabs.size()) removeView(mTabs.remove(mTabs.size() - 1));
        while (mTabs.size() < tabs.size()) {
            FoldTab tab = new FoldTab(getContext());
            mTabs.add(tab);
            addView(tab, new LayoutParams(0, 0));
        }
        for (int i = 0; i < tabs.size(); i++) {
            KeyboardFold.Tab box = tabs.get(i);
            FoldTab view = mTabs.get(i);
            view.set(box.windowId, box.number, names.get(box.windowId));
            LayoutParams params = (LayoutParams) view.getLayoutParams();
            int left = Math.round(box.left);
            int top = Math.round(box.top);
            int width = Math.round(box.right) - left;
            int height = Math.round(box.bottom) - top;
            if (params.leftMargin != left || params.topMargin != top || params.width != width
                || params.height != height) {
                params.leftMargin = left;
                params.topMargin = top;
                params.width = width;
                params.height = height;
                view.setLayoutParams(params);
            }
        }
    }

    /** One folded window's tab: its capsule, kind glyph and "number · name" label. */
    private final class FoldTab extends View {
        private long mWindowId;
        private int mNumber;
        @Nullable private TilingTabStrip.Tab mName;
        @Nullable private Drawable mIcon;
        @Nullable private String mFitted;
        private int mFittedWidth = -1;
        @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        @NonNull private final RectF mCell = new RectF();

        FoldTab(@NonNull Context context) {
            super(context);
            // Clickable, not focusable: a hardware key's focus stays in the window typed in.
            setClickable(true);
            setOnClickListener(v -> mOnTab.accept(mWindowId));
        }

        void set(long windowId, int number, @Nullable TilingTabStrip.Tab name) {
            if (windowId == mWindowId && number == mNumber && Objects.equals(name, mName)) return;
            boolean iconChanged = mName == null || name == null || mName.kind != name.kind || mName.icon != name.icon;
            mWindowId = windowId;
            mNumber = number;
            mName = name;
            if (iconChanged) mIcon = name == null ? null : iconOf(name);
            mFittedWidth = -1;
            setContentDescription(label(name == null ? "" : name.name));
            invalidate();
        }

        @NonNull
        private String label(@NonNull String name) {
            return name.isEmpty() ? Integer.toString(mNumber) : mNumber + NUMBER_SEPARATOR + name;
        }

        @Nullable
        private Drawable iconOf(@NonNull TilingTabStrip.Tab tab) {
            if (tab.icon != null) return new BitmapDrawable(getResources(), tab.icon);
            Drawable d = ContextCompat.getDrawable(getContext(), TilingTabStrip.kindIcon(tab.kind));
            if (d == null) return null;
            d = d.mutate();
            d.setTint(mInk);
            return d;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            float edge = TilingTabStrip.EDGE_DP * mDensity;
            float radius = Math.min(KeyboardFold.TAB_RADIUS_DP * mDensity, h / 2f);
            mCell.set(edge / 2f, edge / 2f, w - edge / 2f, h - edge / 2f);
            mFill.setStyle(Paint.Style.FILL);
            mFill.setColor(ColorUtils.setAlphaComponent(mSurface, TilingTabStrip.CAPSULE_SURFACE_ALPHA));
            canvas.drawRoundRect(mCell, radius, radius, mFill);
            mFill.setStyle(Paint.Style.STROKE);
            mFill.setStrokeWidth(edge);
            mFill.setColor(ColorUtils.setAlphaComponent(mInk, TilingTabStrip.EDGE_ALPHA));
            canvas.drawRoundRect(mCell, radius, radius, mFill);

            float icon = TilingTabStrip.ICON_DP * mDensity;
            float gap = TilingTabStrip.LABEL_GAP_DP * mDensity;
            float pad = TilingTabStrip.LABEL_PAD_DP * mDensity;
            if (mFittedWidth != w) fit(w - 2f * pad - icon - gap);
            String text = mFitted;
            float textWidth = text == null ? 0f : mText.measureText(text);
            float content = icon + (text == null ? 0f : gap + textWidth);
            float left = Math.max(pad, (w - content) / 2f);
            Drawable d = mIcon;
            if (d != null) {
                int top = Math.round((h - icon) / 2f);
                d.setBounds(Math.round(left), top, Math.round(left + icon), Math.round(top + icon));
                d.draw(canvas);
            }
            if (text != null) {
                Paint.FontMetrics fm = mText.getFontMetrics();
                float baseline = h / 2f - (fm.ascent + fm.descent) / 2f;
                canvas.drawText(text, left + icon + gap, baseline, mText);
            }
        }

        /** The label for {@code room} px: the number, then as much of the name as fits; null for the glyph alone. */
        private void fit(float room) {
            mFittedWidth = getWidth();
            String number = Integer.toString(mNumber);
            if (room <= 0f || mText.measureText(number) > room) {
                mFitted = null;
                return;
            }
            String name = mName == null ? "" : mName.name;
            String prefix = number + NUMBER_SEPARATOR;
            float nameRoom = room - mText.measureText(prefix);
            String fitted = name.isEmpty() || nameRoom <= 0f ? ""
                : TabLabels.fit(name, TabLabels.keeps(java.util.Collections.singletonList(name))[0], nameRoom,
                    mMeasure);
            mFitted = fitted.isEmpty() ? number : prefix + fitted;
        }
    }
}
