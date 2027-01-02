package com.termux.app.assistant;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.io.File;
import java.util.List;
import java.util.Objects;

/**
 * Pictures side by side, each at its full size however many there are, with its words under it: more than fit are scrolled to,
 * and only those near what is in view are held.
 */
final class AssistantPicturesView extends HorizontalScrollView {
    static final float LEAST_DP = 120f;
    private static final float GONE_DP = 200f, FADE_DP = 28f;
    /** So much of the next one shows beside one that is as wide as the row. */
    private static final float PEEK_DP = 32f;
    private static final int WORDS_LINES = 4;

    private final LinearLayout row;
    private final int gap;
    /** How far it scrolls, as it was laid out last. */
    private int range;

    /** {@code sideDp}: before the first and after the last; what is scrolled goes on through it. */
    AssistantPicturesView(@NonNull Context context, float sideDp, float gapDp) {
        super(context);
        setHorizontalScrollBarEnabled(false);
        setHorizontalFadingEdgeEnabled(true);
        setFadingEdgeLength(AssistantUi.dp(context, FADE_DP));
        setOverScrollMode(OVER_SCROLL_NEVER);
        gap = AssistantUi.dp(context, gapDp);
        row = new LinearLayout(context);
        row.setBaselineAligned(false);
        int side = AssistantUi.dp(context, sideDp);
        row.setPadding(side, 0, side, 0);
        addView(row, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** One more, at the end, as tall as the tallest. */
    void add(@NonNull Cell cell) {
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        at.setMarginStart(row.getChildCount() == 0 ? 0 : gap);
        row.addView(cell, at);
    }

    /**
     * All its pictures so high that the tallest is {@code px}, or as they are made for {@link Integer#MAX_VALUE}; whether one
     * changed. For what measures it: it is laid out again with that.
     */
    boolean setHigh(int px) {
        boolean changed = false;
        for (int i = 0; i < row.getChildCount(); i++) {
            Cell cell = (Cell) row.getChildAt(i);
            if (cell.picture == null || !cell.picture.setHigh(px)) continue;
            cell.forceLayout();
            changed = true;
        }
        if (changed) row.forceLayout();
        return changed;
    }

    /** How high the tallest picture is, as it was measured last. */
    int highest() {
        int highest = 0;
        for (int i = 0; i < row.getChildCount(); i++) {
            View picture = ((Cell) row.getChildAt(i)).picture;
            if (picture != null) highest = Math.max(highest, picture.getMeasuredHeight());
        }
        return highest;
    }

    /** Shows what an answer names; a view that stands is kept, as they come one by one. */
    void show(@NonNull List<AssistantMarkdown.Picture> pictures, int ink, @NonNull AssistantUi.Palette p, @NonNull AssistantMarkdownViews.CodeActions actions) {
        for (int i = 0; i < pictures.size(); i++) {
            if (i == row.getChildCount()) add(new Named(getContext()));
            ((Named) row.getChildAt(i)).show(pictures.get(i), ink, p, actions);
        }
        if (row.getChildCount() > pictures.size()) row.removeViews(pictures.size(), row.getChildCount() - pictures.size());
        if (isLaidOut()) holdNear();
        // One used again may be as it was in every size, and is still to look whether its files are.
        else requestLayout();
    }

    /** Has the pictures a scroll may bring next read, and those far from it let go of. */
    private void holdNear() {
        int wide = getWidth();
        for (int i = 0; i < row.getChildCount(); i++) {
            View cell = row.getChildAt(i);
            if (cell instanceof Named) ((Named) cell).hold(cell.getRight() >= getScrollX() - wide && cell.getLeft() <= getScrollX() + 2 * wide);
        }
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        holdNear();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) {
            int room = MeasureSpec.getSize(widthSpec) - row.getPaddingLeft() - row.getPaddingRight();
            if (row.getChildCount() > 1) room -= AssistantUi.dp(this, PEEK_DP);
            for (int i = 0; i < row.getChildCount(); i++) ((Cell) row.getChildAt(i)).setMost(room);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        boolean first = !isLaidOut();
        super.onLayout(changed, l, t, r, b);
        int now = Math.max(0, row.getWidth() - (r - l));
        // From the right the first one is at the far end of that, and stays in view as others come.
        if (!first && now != range && getLayoutDirection() == LAYOUT_DIRECTION_RTL) scrollTo(getScrollX() + now - range, 0);
        range = now;
        // Which asks for a layout itself.
        post(this::holdNear);
    }

    /** A picture, and under it what belongs to it, in the middle of a cell that words may need wider; or beside it, so wide. */
    static class Cell extends LinearLayout {
        /** Null for one that has words alone. */
        @Nullable final AssistantPictureView picture;
        private final int least, beside;

        /** {@code besideDp}: 0 for what stands under the picture. {@code leastDp}: no narrower, however narrow the picture. */
        Cell(@NonNull Context context, @Nullable AssistantPictureView picture, float besideDp, float leastDp) {
            super(context);
            setOrientation(besideDp > 0f ? HORIZONTAL : VERTICAL);
            setBaselineAligned(false);
            this.picture = picture;
            beside = AssistantUi.dp(context, besideDp);
            least = AssistantUi.dp(context, leastDp);
            if (picture == null) return;
            LayoutParams at = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (besideDp <= 0f) at.gravity = android.view.Gravity.CENTER_HORIZONTAL;
            addView(picture, at);
        }

        private void setMost(int px) {
            if (picture != null) picture.setMost(Math.max(1, px - getPaddingLeft() - getPaddingRight() - beside));
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int wide = AssistantUi.dp(this, GONE_DP);
            if (picture != null && picture.getVisibility() != GONE) {
                int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
                picture.measure(free, free);
                wide = Math.max(least, picture.getMeasuredWidth() + beside + getPaddingLeft() + getPaddingRight());
            }
            super.onMeasure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), heightSpec);
        }
    }

    /** One of an answer's: a tap opens its file. */
    private static final class Named extends Cell {
        private final TextView words;
        @Nullable private String said;
        @Nullable private File file;
        @Nullable private AssistantMarkdownViews.CodeActions reads;
        /** When the file held was written; 0 for none held. */
        private long written;

        Named(@NonNull Context context) {
            super(context, new AssistantPictureView(context, AssistantPictureView.HIGH_DP), 0f, LEAST_DP);
            words = AssistantUi.text(context);
            words.setMaxLines(WORDS_LINES);
            words.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams at = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            at.topMargin = AssistantUi.dp(context, 6);
            addView(words, at);
        }

        void show(@NonNull AssistantMarkdown.Picture of, int ink, @NonNull AssistantUi.Palette p, @NonNull AssistantMarkdownViews.CodeActions actions) {
            // Asked each time: the same name leads to another file in another chat.
            File named = actions.picture(of.file);
            if (!of.file.equals(said) || !Objects.equals(named, file)) {
                hold(false);
                picture.forgetShape();
            }
            said = of.file;
            file = named;
            reads = actions;
            AssistantUi.setVisible(picture, file != null);
            AssistantUi.bodySmall(words, ink);
            String name = new File(of.file).getName();
            String gone = file != null || actions.isWriting() ? "" : getContext().getString(R.string.assistant_file_gone, name);
            AssistantUi.setText(words, of.words.isEmpty() ? gone : gone.isEmpty() ? of.words : of.words + "\n" + gone);
            AssistantUi.setVisible(words, words.length() > 0);
            if (file == null) return;
            File shown = file;
            picture.setBackgroundColor(p.surfaceHigh);
            picture.setContentDescription(of.words.isEmpty() ? name : of.words);
            words.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            picture.setOnClickListener(v -> actions.open(shown));
        }

        /** Reads the picture, unless it is held as the file is now, or lets go of it. */
        void hold(boolean near) {
            long now = near && file != null ? file.lastModified() : 0L;
            if (now == written) return;
            written = now;
            if (now == 0L) AssistantPictures.letGo(picture);
            else if (reads != null) reads.show(picture, file.getPath(), picture.highPx());
        }
    }
}
