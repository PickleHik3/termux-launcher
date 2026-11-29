package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.overview.StackOverviewModel;
import com.termux.app.overview.WindowCard;
import com.termux.app.tiling.WindowKind;

import java.util.ArrayList;
import java.util.List;

/**
 * The Switcher's screen (Terl spec B): no sheet and no card behind it, only the chips floating over
 * the place in front, one per place ({@link SwitcherChips}), each with its windows as
 * {@link WindowCard}s. The chips wear the sheets' glass as one panel: one glass for the whole
 * Switcher, clipped to the union of the chips' rounded rectangles, so any number of chips costs one
 * glass registration. The view only applies what {@link Switcher} decides: the panel's box
 * ({@link SwitcherAnchor}), the pick and the scroll. It draws only when the pick or a picture
 * changes; at rest nothing draws.
 */
@SuppressLint("ViewConstructor")
final class SwitcherView extends FrameLayout {

    /** A chip's height and the gap between chips, in dp. */
    static final float CHIP_HEIGHT_DP = 64f;
    static final float CHIP_GAP_DP = 8f;
    /** The card area's inset from the chip's left (the number and icon stand there) and its other sides, in dp. */
    static final float CARDS_LEFT_DP = 44f;
    static final float CARDS_INSET_DP = 6f;
    /** The gap between cards in a chip, in dp. */
    static final float CARD_GAP_DP = 3f;
    /** A card narrower than this collapses its chip to the cards around the focused one. */
    static final float MIN_CARD_DP = 12f;
    /** The "+N" count's room at a chip's right. */
    static final float COUNT_DP = 22f;
    /** How much the picked chip grows. */
    static final float PICKED_GROW = 0.03f;

    /** What the screen wears. */
    interface Style {
        @Nullable Drawable glass(float radiusPx, @NonNull View anchor);

        float cornerRadiusPx();

        int ink();

        int accent();

        @Nullable Drawable appIcon(@NonNull String appId);

        /** Window {@code windowId}'s picture; null for its schematic card. */
        @Nullable Bitmap picture(long windowId);
    }

    /** What a touch on the screen asks, when it was opened with no finger. */
    interface Listener {
        /** A tap on chip {@code chip}, on its slot {@code slot} or -1 for the chip itself. */
        void onTap(int chip, int slot);

        /** A tap outside the chips. */
        void onDismiss();
    }

    /** The panel: the one glass, clipped to the chips' outline. */
    private static final class Panel extends FrameLayout {
        @NonNull final Path outline = new Path();

        Panel(@NonNull Context context) {
            super(context);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (outline.isEmpty()) {
                super.draw(canvas);
                return;
            }
            int save = canvas.save();
            canvas.clipPath(outline);
            super.draw(canvas);
            canvas.restoreToCount(save);
        }
    }

    /** One chip's views. */
    private static final class ChipViews {
        @NonNull final FrameLayout chip;
        @NonNull final GradientDrawable border;
        @NonNull final List<WindowCard> cards = new ArrayList<>();
        float top;

        ChipViews(@NonNull FrameLayout chip, @NonNull GradientDrawable border) {
            this.chip = chip;
            this.border = border;
        }
    }

    @NonNull private final Style mStyle;
    @NonNull private final Listener mListener;
    private final float mDensity;
    @NonNull private final Panel mPanel;
    @NonNull private final FrameLayout mContent;
    @NonNull private final List<ChipViews> mChips = new ArrayList<>();
    @NonNull private List<SwitcherChips.Chip> mModel = new ArrayList<>();
    @NonNull private final RectF mRect = new RectF();
    @Nullable private WindowCard mCarry;
    private float mScroll;
    private float mViewH;
    private float mContentH;
    private int mPickedChip = -1;
    private int mPickedSlot = -1;
    private boolean mHeld;

    SwitcherView(@NonNull Context context, @NonNull Style style, @NonNull Listener listener) {
        super(context);
        mStyle = style;
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mPanel = new Panel(context);
        mPanel.setClipChildren(true);
        mContent = new FrameLayout(context);
        mPanel.addView(mContent, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(mPanel, new LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        setClipChildren(false);
    }

    /** All the chips' height together, px: what the panel would be with room for every chip. */
    static float contentHeight(int chips, float density) {
        if (chips <= 0) return 0f;
        return chips * CHIP_HEIGHT_DP * density + (chips - 1) * CHIP_GAP_DP * density
            + 2f * SwitcherAnchor.PAD_DP * density;
    }

    /** The card area's size in a chip {@code chipW} wide: {width, height}, px. */
    static float[] cardArea(float chipW, float density) {
        return new float[] {
            Math.max(0f, chipW - (CARDS_LEFT_DP + CARDS_INSET_DP) * density),
            Math.max(0f, (CHIP_HEIGHT_DP - 2f * CARDS_INSET_DP) * density)};
    }

    /** Stands the panel at {@code box} and builds the chips for {@code chips}; once per opening. */
    void bind(@NonNull SwitcherAnchor.Layout layout, @NonNull List<SwitcherChips.Chip> chips) {
        SwitcherAnchor.Box box = layout.card;
        float pad = SwitcherAnchor.PAD_DP * mDensity;
        mModel = chips;
        LayoutParams params = (LayoutParams) mPanel.getLayoutParams();
        params.width = Math.round(box.width);
        params.height = Math.round(box.height);
        params.leftMargin = Math.round(box.left);
        params.topMargin = Math.round(box.top);
        mPanel.setLayoutParams(params);
        mViewH = box.height;
        mContentH = contentHeight(chips.size(), mDensity);
        mContent.removeAllViews();
        mChips.clear();
        float chipH = CHIP_HEIGHT_DP * mDensity;
        float gap = CHIP_GAP_DP * mDensity;
        float radius = chipRadius();
        Context context = getContext();
        for (int i = 0; i < chips.size(); i++) {
            ChipViews views = buildChip(context, chips.get(i), i, radius);
            views.top = pad + i * (chipH + gap);
            LayoutParams chipParams = new LayoutParams(Math.round(layout.chipWidth), Math.round(chipH));
            chipParams.topMargin = Math.round(views.top);
            chipParams.leftMargin = Math.round(pad);
            mContent.addView(views.chip, chipParams);
            mChips.add(views);
        }
        mContent.setMinimumHeight(Math.round(mContentH));
        mPanel.setBackground(mStyle.glass(radius, mPanel));
    }

    private float chipRadius() {
        return Math.min(mStyle.cornerRadiusPx(), CHIP_HEIGHT_DP * mDensity / 2f);
    }

    @NonNull
    private ChipViews buildChip(@NonNull Context context, @NonNull SwitcherChips.Chip chip, int index,
                                float radius) {
        StackOverviewModel.Row row = chip.row;
        int ink = mStyle.ink();
        FrameLayout view = new FrameLayout(context);
        GradientDrawable border = new GradientDrawable();
        border.setCornerRadius(radius);
        border.setColor(0);
        if (row.waiting) {
            border.setStroke(Math.max(1, Math.round(mDensity)), withAlpha(ink, 0x99),
                4f * mDensity, 3f * mDensity);
        }
        view.setBackground(border);
        view.setContentDescription(label(context, row));
        final int chipIndex = index;
        view.setOnClickListener(v -> mListener.onTap(chipIndex, -1));
        view.setClickable(false);

        int side = Math.round(CARDS_LEFT_DP * mDensity);
        if (row.waiting) {
            TextView plus = text(context, "+", ink);
            view.addView(plus, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        } else if (row.isHome()) {
            ImageView glyph = glyph(context, R.drawable.ic_ms_home, ink);
            int size = Math.round(18f * mDensity);
            LayoutParams glyphParams = new LayoutParams(size, size, Gravity.CENTER_VERTICAL | Gravity.LEFT);
            glyphParams.leftMargin = (side - size) / 2;
            view.addView(glyph, glyphParams);
            // Home's page dots across the card area.
            int dot = Math.round(6f * mDensity);
            int pages = Math.max(1, row.homePages);
            for (int p = 0; p < pages; p++) {
                View d = new View(context);
                GradientDrawable face = new GradientDrawable();
                face.setShape(GradientDrawable.OVAL);
                boolean front = row.front && p == row.place.homePage();
                face.setColor(front ? mStyle.accent() : withAlpha(ink, 0x66));
                d.setBackground(face);
                LayoutParams dotParams = new LayoutParams(dot, dot, Gravity.CENTER_VERTICAL | Gravity.LEFT);
                dotParams.leftMargin = side + p * dot * 2;
                view.addView(d, dotParams);
            }
        } else {
            TextView number = text(context, String.valueOf(row.place.workspaceNumber()), ink);
            LayoutParams numberParams = new LayoutParams(side, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.LEFT);
            numberParams.topMargin = Math.round(CARDS_INSET_DP * mDensity);
            view.addView(number, numberParams);
            if (row.frontKind != null) {
                int size = Math.round(16f * mDensity);
                ImageView glyph = glyph(context, WindowCard.kindIcon(row.frontKind), ink);
                LayoutParams glyphParams = new LayoutParams(size, size, Gravity.BOTTOM | Gravity.LEFT);
                glyphParams.leftMargin = (side - size) / 2;
                glyphParams.bottomMargin = Math.round(CARDS_INSET_DP * mDensity);
                view.addView(glyph, glyphParams);
            }
        }
        ChipViews views = new ChipViews(view, border);
        int inset = Math.round(CARDS_INSET_DP * mDensity);
        for (int s = 0; s < chip.slots.size(); s++) {
            SwitcherChips.Slot slot = chip.slots.get(s);
            WindowCard card = new WindowCard(context, ink, mStyle.accent(), true);
            StackOverviewModel.Card model = slot.card;
            Drawable own = model.appId != null && model.kind == WindowKind.LINUX_APP
                ? mStyle.appIcon(model.appId) : null;
            card.bind(model.kind, own, model.name, model.facts, false);
            card.setPicture(mStyle.picture(model.windowId));
            LayoutParams cardParams = new LayoutParams(Math.max(1, Math.round(slot.right - slot.left)),
                Math.max(1, Math.round(slot.bottom - slot.top)), Gravity.TOP | Gravity.LEFT);
            cardParams.leftMargin = side + Math.round(slot.left);
            cardParams.topMargin = inset + Math.round(slot.top);
            view.addView(card, cardParams);
            if (slot.tabs) {
                // A tab group's mark: a short bar over its shown tab.
                View mark = new View(context);
                mark.setBackgroundColor(withAlpha(ink, 0x99));
                LayoutParams markParams = new LayoutParams(Math.max(1, Math.round((slot.right - slot.left) / 3f)),
                    Math.max(1, Math.round(2f * mDensity)), Gravity.TOP | Gravity.LEFT);
                markParams.leftMargin = cardParams.leftMargin + Math.round(2f * mDensity);
                markParams.topMargin = Math.max(0, cardParams.topMargin - Math.round(3f * mDensity));
                view.addView(mark, markParams);
            }
            views.cards.add(card);
        }
        if (chip.more > 0) {
            TextView count = text(context, "+" + chip.more, ink);
            count.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10f * mDensity);
            LayoutParams countParams = new LayoutParams(Math.round(COUNT_DP * mDensity),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.RIGHT);
            countParams.rightMargin = inset;
            view.addView(count, countParams);
        }
        return views;
    }

    @NonNull
    private TextView text(@NonNull Context context, @NonNull String text, int ink) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(ink);
        view.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX,
            context.getResources().getDimension(R.dimen.overview_label_text));
        view.setSingleLine(true);
        view.setGravity(Gravity.CENTER);
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    @NonNull
    private ImageView glyph(@NonNull Context context, int res, int ink) {
        ImageView glyph = new ImageView(context);
        glyph.setImageResource(res);
        glyph.setColorFilter(ink);
        glyph.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return glyph;
    }

    @NonNull
    static String label(@NonNull Context context, @NonNull StackOverviewModel.Row row) {
        if (row.isHome()) return context.getString(R.string.overview_stack_home);
        if (row.waiting) return context.getString(R.string.overview_stack_new_workspace);
        int number = row.place.workspaceNumber();
        return row.name != null
            ? context.getString(R.string.overview_stack_workspace_named, number, row.name)
            : context.getString(R.string.overview_stack_workspace, number);
    }

    /**
     * Lights chip {@code chip} (grown, its border glowing) and its slot {@code slot} (-1 for none),
     * scrolling the chips to keep it whole. {@code windowLit} is false while sideways is locked:
     * the window's border lights only once it unlocks.
     */
    void pick(int chip, int slot, boolean windowLit) {
        int litSlot = windowLit ? slot : -1;
        if (chip == mPickedChip && litSlot == mPickedSlot) return;
        int ink = mStyle.ink();
        for (int i = 0; i < mChips.size(); i++) {
            ChipViews views = mChips.get(i);
            boolean picked = i == chip;
            boolean waiting = mModel.get(i).row.waiting;
            float scale = picked ? 1f + PICKED_GROW : 1f;
            if (views.chip.getScaleX() != scale) {
                views.chip.setScaleX(scale);
                views.chip.setScaleY(scale);
            }
            if (picked) views.border.setStroke(Math.round(2f * mDensity), mStyle.accent());
            else if (waiting) views.border.setStroke(Math.max(1, Math.round(mDensity)), withAlpha(ink, 0x99),
                4f * mDensity, 3f * mDensity);
            else views.border.setStroke(Math.max(1, Math.round(mDensity * 0.5f)), withAlpha(ink, 0x33));
            for (int s = 0; s < views.cards.size(); s++) {
                WindowCard card = views.cards.get(s);
                boolean lit = picked && s == litSlot;
                if (card.isLit() != lit) card.setLit(lit);
            }
        }
        mPickedChip = chip;
        mPickedSlot = litSlot;
        if (chip >= 0 && chip < mChips.size()) {
            float top = mChips.get(chip).top;
            mScroll = SwitcherAnchor.scrollToShow(top, top + CHIP_HEIGHT_DP * mDensity, mScroll, mViewH, mContentH);
            mContent.setTranslationY(-mScroll);
        }
        rebuildOutline(chip);
    }

    /** The panel's clip: the chips' rounded rectangles, as they stand after the scroll. */
    private void rebuildOutline(int picked) {
        Path outline = mPanel.outline;
        outline.reset();
        float radius = chipRadius();
        float pad = SwitcherAnchor.PAD_DP * mDensity;
        float width = mPanel.getLayoutParams().width - 2f * pad;
        float chipH = CHIP_HEIGHT_DP * mDensity;
        for (int i = 0; i < mChips.size(); i++) {
            float top = mChips.get(i).top - mScroll;
            if (top > mViewH || top + chipH < 0f) continue;
            float grow = i == picked ? PICKED_GROW / 2f : 0f;
            mRect.set(pad - width * grow, top - chipH * grow, pad + width * (1f + grow), top + chipH * (1f + grow));
            outline.addRoundRect(mRect, radius, radius, Path.Direction.CW);
        }
        mPanel.invalidate();
    }

    /** A picture arrived for window {@code windowId}: its card shows it. */
    void pictureArrived(long windowId, @Nullable Bitmap picture) {
        for (int i = 0; i < mModel.size(); i++) {
            List<SwitcherChips.Slot> slots = mModel.get(i).slots;
            for (int s = 0; s < slots.size(); s++) {
                if (slots.get(s).card.windowId == windowId) mChips.get(i).cards.get(s).setPicture(picture);
            }
        }
    }

    /** The carried window's card follows the finger at ({@code x}, {@code y}) in this view (carry mode). */
    void carry(@Nullable StackOverviewModel.Card card, float x, float y) {
        if (card == null) return;
        if (mCarry == null) {
            WindowCard view = new WindowCard(getContext(), mStyle.ink(), mStyle.accent(), true);
            Drawable own = card.appId != null && card.kind == WindowKind.LINUX_APP
                ? mStyle.appIcon(card.appId) : null;
            view.bind(card.kind, own, card.name, card.facts, true);
            view.setPicture(mStyle.picture(card.windowId));
            int w = Math.round(36f * mDensity);
            int h = Math.round(48f * mDensity);
            addView(view, new LayoutParams(w, h, Gravity.TOP | Gravity.LEFT));
            mCarry = view;
        }
        WindowCard view = mCarry;
        float w = 36f * mDensity;
        float h = 48f * mDensity;
        view.setTranslationX(x - w / 2f);
        view.setTranslationY(y - h);
    }

    /** Opened with no finger: taps go to chips, a touch outside dismisses. */
    void holdOpen() {
        mHeld = true;
        for (int i = 0; i < mChips.size(); i++) mChips.get(i).chip.setClickable(true);
    }

    boolean held() {
        return mHeld;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_UP) return true;
        int[] hit = hit(event.getX(), event.getY());
        if (hit[0] < 0) mListener.onDismiss();
        else mListener.onTap(hit[0], hit[1]);
        return true;
    }

    @Override
    public boolean onInterceptTouchEvent(@NonNull MotionEvent event) {
        // Held open, the screen takes every touch itself so a tap on a card picks that card.
        return mHeld;
    }

    /** The chip and slot under ({@code x}, {@code y}) in this view: {chip, slot}, -1 for none. */
    @NonNull
    private int[] hit(float x, float y) {
        LayoutParams params = (LayoutParams) mPanel.getLayoutParams();
        float px = x - params.leftMargin;
        float py = y - params.topMargin + mScroll;
        int[] out = {-1, -1};
        if (px < SwitcherAnchor.PAD_DP * mDensity || px > params.width - SwitcherAnchor.PAD_DP * mDensity || y < params.topMargin || y > params.topMargin + params.height) return out;
        float chipH = CHIP_HEIGHT_DP * mDensity;
        float inset = CARDS_INSET_DP * mDensity;
        float side = CARDS_LEFT_DP * mDensity;
        for (int i = 0; i < mChips.size(); i++) {
            float top = mChips.get(i).top;
            if (py < top || py > top + chipH) continue;
            out[0] = i;
            List<SwitcherChips.Slot> slots = mModel.get(i).slots;
            for (int s = 0; s < slots.size(); s++) {
                SwitcherChips.Slot slot = slots.get(s);
                float cx = px - SwitcherAnchor.PAD_DP * mDensity - side;
                float cy = py - top - inset;
                if (cx >= slot.left && cx <= slot.right && cy >= slot.top && cy <= slot.bottom) out[1] = s;
            }
            return out;
        }
        return out;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
