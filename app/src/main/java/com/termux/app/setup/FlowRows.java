package com.termux.app.setup;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.termux.R;

/**
 * The first-launch cards' rows, in the in-app settings look: a section name in the accent colour
 * over one tonal container, hairlines between its rows, a switch or a tick at a row's end, and a
 * chevron on a row with something inside, which extends it in place (one row at a time per
 * {@link Group}). A card builds its page with {@link #page}, {@link #heading} and
 * {@link #section}, then adds rows to the container a section returns.
 */
final class FlowRows {

    private FlowRows() {}

    /** The rows of one card that open one at a time. */
    static final class Group {
        @Nullable private Row mOpen;

        /** Opens {@code row}, closing the one that was open; a second call on the open row closes it. */
        void toggle(@NonNull Row row) {
            Row was = mOpen;
            if (was != null) was.setOpen(false);
            mOpen = was == row ? null : row;
            if (mOpen != null) mOpen.setOpen(true);
        }

        /** Closes whatever is open, as the card leaves the screen. */
        void closeAll() {
            Row was = mOpen;
            mOpen = null;
            if (was != null) was.setOpen(false);
        }
    }

    /** One row: its words, what stands at its end, and what it opens to. */
    static final class Row {
        @NonNull final LinearLayout root;
        @NonNull final LinearLayout head;
        @NonNull final TextView title;
        @NonNull final TextView line;
        /** Holds the row's end: a switch, a tick, a size. Empty until something is put in. */
        @NonNull final LinearLayout end;
        /** What the row opens to; fill it once, it is shown and hidden by the chevron. */
        @NonNull final LinearLayout inside;
        @Nullable MaterialSwitch toggle;
        @Nullable private ImageView mChevron;
        @Nullable private ImageView mTick;
        private boolean mTicked;
        /** {@link #opens}: a chevron stands where the tick will. */
        private boolean mOpens;
        @Nullable private Runnable mOnOpen;
        @Nullable private Runnable mOnClose;

        Row(@NonNull Context context) {
            root = new LinearLayout(context);
            root.setOrientation(LinearLayout.VERTICAL);
            head = new LinearLayout(context);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setMinimumHeight(SetupUi.dp(context, 56));
            int side = SetupUi.dp(context, 16);
            head.setPadding(side, SetupUi.dp(context, 10), side, SetupUi.dp(context, 10));
            LinearLayout words = new LinearLayout(context);
            words.setOrientation(LinearLayout.VERTICAL);
            title = SetupUi.text(context, 16f, false, SetupUi.onSurface(root));
            words.addView(title, SetupUi.matchWrap(0));
            line = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(root));
            line.setVisibility(View.GONE);
            words.addView(line, SetupUi.matchWrap(SetupUi.dp(context, 1)));
            head.addView(words, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            end = new LinearLayout(context);
            end.setOrientation(LinearLayout.HORIZONTAL);
            end.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams endParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            endParams.leftMargin = SetupUi.dp(context, 12);
            head.addView(end, endParams);
            root.addView(head, SetupUi.matchWrap(0));
            inside = new LinearLayout(context);
            inside.setOrientation(LinearLayout.VERTICAL);
            inside.setPadding(side, 0, side, SetupUi.dp(context, 14));
            inside.setVisibility(View.GONE);
            root.addView(inside, SetupUi.matchWrap(0));
        }

        /** Sets the line under the title; null or empty hides it. */
        @NonNull
        Row setLine(@Nullable CharSequence text) {
            boolean shown = text != null && text.length() > 0;
            if (shown) line.setText(text);
            line.setVisibility(shown ? View.VISIBLE : View.GONE);
            return this;
        }

        /** A switch at the row's end. The row's own tap is left for the chevron or {@link #onTap}. */
        @NonNull
        Row withSwitch(boolean checked, @NonNull CompoundButton.OnCheckedChangeListener listener) {
            MaterialSwitch view = new MaterialSwitch(root.getContext());
            view.setContentDescription(title.getText());
            view.setChecked(checked);
            view.setOnCheckedChangeListener(listener);
            end.addView(view, wrap(0));
            toggle = view;
            return this;
        }

        /** Quiet words at the row's end, before a switch: a download's size. */
        @NonNull
        Row withNote(@NonNull CharSequence text) {
            TextView note = SetupUi.text(root.getContext(), 12.5f, false,
                SetupUi.onSurfaceVariant(root));
            note.setText(text);
            end.addView(note, 0, wrap(SetupUi.dp(root.getContext(), 8)));
            return this;
        }

        /** A tick at the row's end, shown when {@code ticked}; {@link #setTicked} moves it. */
        @NonNull
        Row withTick(boolean ticked) {
            ImageView view = new ImageView(root.getContext());
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            int size = SetupUi.dp(root.getContext(), 24);
            end.addView(view, new LinearLayout.LayoutParams(size, size));
            mTick = view;
            setTicked(ticked);
            return this;
        }

        /**
         * The row opens a page or a box of the phone's: a chevron says so where the tick comes once
         * the answer is yes.
         */
        @NonNull
        Row opens(@NonNull Runnable action) {
            mOpens = true;
            setTicked(mTicked);
            return onTap(action);
        }

        void setTicked(boolean ticked) {
            mTicked = ticked;
            if (mTick == null) return;
            boolean chevron = mOpens && !ticked;
            mTick.setVisibility(ticked || chevron ? View.VISIBLE : View.INVISIBLE);
            mTick.setImageResource(chevron ? R.drawable.ic_editor_chevron_right : R.drawable.ic_symbol_check);
            mTick.setColorFilter(chevron ? SetupUi.onSurfaceVariant(root) : SetupUi.accent(root));
            // The chevron is drawn smaller than the tick, as at the end of Review's rows.
            int pad = chevron ? SetupUi.dp(root.getContext(), 2) : 0;
            mTick.setPadding(pad, pad, pad, pad);
        }

        /** The whole row answers a tap. Not for a row that is {@link #expandable}. */
        @NonNull
        Row onTap(@NonNull Runnable action) {
            head.setClickable(true);
            head.setFocusable(true);
            head.setOnClickListener(view -> action.run());
            return this;
        }

        /**
         * A downward chevron after the words; a tap on the row opens {@link #inside} in place and
         * closes the group's other row. {@code onOpen} and {@code onClose} start and stop what
         * plays inside.
         */
        @NonNull
        Row expandable(@NonNull Group group, @Nullable Runnable onOpen, @Nullable Runnable onClose) {
            ImageView chevron = new ImageView(root.getContext());
            chevron.setImageResource(R.drawable.ic_editor_expand_more);
            chevron.setColorFilter(SetupUi.onSurfaceVariant(root));
            int size = SetupUi.dp(root.getContext(), 24);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
            params.leftMargin = SetupUi.dp(root.getContext(), 4);
            end.addView(chevron, params);
            mChevron = chevron;
            mOnOpen = onOpen;
            mOnClose = onClose;
            head.setClickable(true);
            head.setFocusable(true);
            head.setOnClickListener(view -> group.toggle(this));
            return this;
        }

        boolean isOpen() {
            return inside.getVisibility() == View.VISIBLE;
        }

        private void setOpen(boolean open) {
            if (isOpen() == open) return;
            inside.setVisibility(open ? View.VISIBLE : View.GONE);
            if (mChevron != null) mChevron.setRotation(open ? 180f : 0f);
            Runnable then = open ? mOnOpen : mOnClose;
            if (then != null) then.run();
        }
    }

    /** Puts the choice made at the row's end, in the accent colour, and a tap on the row changes it. */
    static void choice(@NonNull Row row, @NonNull CharSequence value, @NonNull Runnable change) {
        Context context = row.root.getContext();
        TextView view = SetupUi.text(context, 14.5f, false, SetupUi.accent(row.root));
        view.setText(value);
        view.setGravity(Gravity.END);
        int size = SetupUi.dp(context, 20);
        BesideTitle beside = new BesideTitle(context, row.title, size);
        beside.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        row.end.addView(beside, 0, wrap(SetupUi.dp(context, 4)));
        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_editor_chevron_right);
        chevron.setColorFilter(SetupUi.onSurfaceVariant(row.root));
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.end.addView(chevron, new LinearLayout.LayoutParams(size, size));
        row.onTap(change);
    }

    /**
     * Holds a row's value and leaves its title room: the whole title where that is less than half the
     * row, else half of it, and never less than its longest word, which would break in the middle.
     */
    private static final class BesideTitle extends FrameLayout {
        @NonNull private final TextView mTitle;
        /** The width of what stands after the value. */
        private final int mAfter;

        BesideTitle(@NonNull Context context, @NonNull TextView title, int after) {
            super(context);
            mTitle = title;
            mAfter = after;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                int room = MeasureSpec.getSize(widthMeasureSpec) - mAfter;
                String title = mTitle.getText().toString();
                float longest = 0f;
                for (String word : title.split("\\s+")) longest = Math.max(longest, mTitle.getPaint().measureText(word));
                float whole = mTitle.getPaint().measureText(title);
                int kept = (int) Math.ceil(Math.max(longest, Math.min(whole, room / 2f))) + 1;
                widthMeasureSpec = MeasureSpec.makeMeasureSpec(Math.max(0, room - kept), MeasureSpec.AT_MOST);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    /** A card's page: a vertical column the sheet scrolls. */
    @NonNull
    static LinearLayout page(@NonNull Context context) {
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        return page;
    }

    /** The card's heading, with an optional line under it. */
    static void heading(@NonNull LinearLayout page, @StringRes int titleRes, @StringRes int lineRes) {
        Context context = page.getContext();
        SetupUi.headline(page, titleRes, 32f);
        if (lineRes != 0) {
            TextView line = SetupUi.text(context, 14f, false, SetupUi.onSurfaceVariant(page));
            line.setText(lineRes);
            page.addView(line, SetupUi.matchWrap(SetupUi.dp(context, 4)));
        }
    }

    /**
     * A section: its name in the accent colour ({@code 0} for none) over one tonal container.
     * Add rows to the container with {@link #row}.
     */
    @NonNull
    static LinearLayout section(@NonNull LinearLayout page, @StringRes int nameRes) {
        Context context = page.getContext();
        if (nameRes != 0) {
            TextView name = SetupUi.text(context, 13f, false, SetupUi.accent(page));
            name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            name.setText(nameRes);
            LinearLayout.LayoutParams params = SetupUi.matchWrap(SetupUi.dp(context, 18));
            params.leftMargin = SetupUi.dp(context, 16);
            page.addView(name, params);
        }
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackground(container(page));
        container.setClipToOutline(true);
        page.addView(container, SetupUi.matchWrap(SetupUi.dp(context, nameRes != 0 ? 8 : 16)));
        return container;
    }

    /** The ground a section's rows stand on. */
    @NonNull
    static GradientDrawable container(@NonNull View page) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(SetupUi.dp(page.getContext(), 20));
        shape.setColor(tonal(page));
        return shape;
    }

    /** Adds a row to a section's container, under a hairline when it is not the first. */
    @NonNull
    static Row row(@NonNull LinearLayout container, @NonNull CharSequence title,
                   @Nullable CharSequence line) {
        Context context = container.getContext();
        if (container.getChildCount() > 0) {
            View hairline = new View(context);
            hairline.setBackgroundColor(ColorUtils.setAlphaComponent(
                SetupUi.onSurface(container), 28));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, SetupUi.dp(context, 1) / 2));
            params.leftMargin = SetupUi.dp(context, 16);
            params.rightMargin = SetupUi.dp(context, 16);
            container.addView(hairline, params);
        }
        Row row = new Row(context);
        row.title.setText(title);
        row.setLine(line);
        container.addView(row.root, SetupUi.matchWrap(0));
        return row;
    }

    /** {@link #row} with string resources; {@code lineRes} 0 for no line. */
    @NonNull
    static Row row(@NonNull LinearLayout container, @StringRes int titleRes, @StringRes int lineRes) {
        Context context = container.getContext();
        return row(container, context.getString(titleRes),
            lineRes == 0 ? null : context.getString(lineRes));
    }

    /** What picking a pill does. */
    interface OnPick {
        void onPick(int index);
    }

    /**
     * Split pills for a pick of two or three: the picked one is filled and ticked. The view
     * restyles itself on a tap, then calls {@code onPick}.
     */
    @NonNull
    static View pills(@NonNull Context context, @NonNull CharSequence[] labels, int picked,
                      @NonNull OnPick onPick) {
        return pills(context, labels, picked, false, onPick);
    }

    /**
     * Pills that each do something: every tap calls {@code onPick}, the tapped one's included, so
     * an ask that failed can be made again. None starts picked.
     */
    @NonNull
    static View actionPills(@NonNull Context context, @NonNull CharSequence[] labels,
                            @NonNull OnPick onPick) {
        return pills(context, labels, -1, true, onPick);
    }

    @NonNull
    private static View pills(@NonNull Context context, @NonNull CharSequence[] labels, int picked,
                              boolean everyTap, @NonNull OnPick onPick) {
        PillStrip strip = new PillStrip(context, labels, picked);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            strip.mPills[i].setOnClickListener(view -> {
                if (strip.mPicked == index) return;
                // An action, not a choice: nothing stays picked.
                if (!everyTap) strip.pick(index);
                onPick.onPick(index);
            });
        }
        return strip;
    }

    /**
     * The pills side by side, every name whole: where the picked one's tick does not fit it is left
     * out, and where a name does not fit without it they stand under each other.
     */
    private static final class PillStrip extends LinearLayout {
        @NonNull private final CharSequence[] mLabels;
        @NonNull final TextView[] mPills;
        int mPicked;
        private boolean mTicks = true;

        PillStrip(@NonNull Context context, @NonNull CharSequence[] labels, int picked) {
            super(context);
            mLabels = labels;
            mPicked = picked;
            mPills = new TextView[labels.length];
            int side = SetupUi.dp(context, 14);
            for (int i = 0; i < labels.length; i++) {
                TextView pill = SetupUi.text(context, 14f, false, SetupUi.onSurface(this));
                pill.setGravity(Gravity.CENTER);
                pill.setSingleLine(true);
                pill.setMinHeight(SetupUi.dp(context, 40));
                pill.setPadding(side, 0, side, 0);
                pill.setClickable(true);
                pill.setFocusable(true);
                mPills[i] = pill;
                addView(pill);
            }
            arrange(HORIZONTAL);
        }

        void pick(int index) {
            mPicked = index;
            dress();
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            super.onSizeChanged(width, height, oldWidth, oldHeight);
            if (width != oldWidth) post(this::fit);
        }

        private void fit() {
            TextView first = mPills[0];
            float room = (getWidth() - gap() * (mPills.length - 1f)) / mPills.length
                - first.getPaddingLeft() - first.getPaddingRight();
            float name = 0;
            for (CharSequence label : mLabels)
                name = Math.max(name, first.getPaint().measureText(label.toString()));
            int orientation = name > room ? VERTICAL : HORIZONTAL;
            boolean ticks = orientation == VERTICAL || name + first.getPaint().measureText(TICK) <= room;
            if (orientation == getOrientation() && ticks == mTicks) return;
            mTicks = ticks;
            arrange(orientation);
        }

        private int gap() {
            return SetupUi.dp(getContext(), 2);
        }

        private void arrange(int orientation) {
            setOrientation(orientation);
            boolean across = orientation == HORIZONTAL;
            for (int i = 0; i < mPills.length; i++) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    across ? 0 : LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, across ? 1f : 0f);
                if (i > 0 && across) params.leftMargin = gap();
                else if (i > 0) params.topMargin = gap();
                mPills[i].setLayoutParams(params);
            }
            dress();
        }

        private void dress() {
            float outer = SetupUi.dp(getContext(), 20), inner = SetupUi.dp(getContext(), 6);
            boolean across = getOrientation() == HORIZONTAL;
            for (int i = 0; i < mPills.length; i++) {
                TextView pill = mPills[i];
                boolean picked = i == mPicked;
                float start = i == 0 ? outer : inner, end = i == mPills.length - 1 ? outer : inner;
                float topRight = across ? end : start, bottomLeft = across ? start : end;
                GradientDrawable shape = new GradientDrawable();
                shape.setCornerRadii(new float[] {start, start, topRight, topRight, end, end,
                    bottomLeft, bottomLeft});
                int accent = SetupUi.accent(pill);
                shape.setColor(picked ? ColorUtils.setAlphaComponent(accent, 56)
                    : ColorUtils.setAlphaComponent(SetupUi.onSurface(pill), 20));
                pill.setBackground(shape);
                pill.setText(picked && mTicks ? TICK + mLabels[i] : mLabels[i]);
                pill.setTextColor(picked ? accent : SetupUi.onSurface(pill));
                pill.setSelected(picked);
            }
        }
    }

    private static final String TICK = "✓ ";

    /** A plain line of body text inside a row. */
    @NonNull
    static TextView body(@NonNull LinearLayout parent, @NonNull CharSequence text, int topMarginDp) {
        Context context = parent.getContext();
        TextView view = SetupUi.text(context, 13.5f, false, SetupUi.onSurfaceVariant(parent));
        view.setText(text);
        view.setLineSpacing(SetupUi.dp(context, 2), 1f);
        parent.addView(view, SetupUi.matchWrap(SetupUi.dp(context, topMarginDp)));
        return view;
    }

    /**
     * A demo clip inside a row, from {@code assets/first-launch/demos/NAME.mp4}; null when the
     * build carries no such clip, and the row then shows its lines alone. Start and stop it from
     * the row's {@link Row#expandable} callbacks.
     */
    @Nullable
    static DemoClipView demo(@NonNull LinearLayout parent, @NonNull String name) {
        Context context = parent.getContext();
        String asset = DemoClipView.DEMOS + name + ".mp4";
        if (!DemoClipView.exists(context, asset)) return null;
        DemoClipView clip = new DemoClipView(context);
        clip.setClip(asset);
        clip.setCornerRadius(SetupUi.dp(context, 14));
        parent.addView(clip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            SetupUi.dp(context, 360)));
        return clip;
    }


    @NonNull
    private static LinearLayout.LayoutParams wrap(int rightMarginPx) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.rightMargin = rightMarginPx;
        return params;
    }

    /** The container's fill: the surface one tone up. */
    static int tonal(@NonNull View view) {
        int fallback = ColorUtils.compositeColors(
            ColorUtils.setAlphaComponent(SetupUi.onSurface(view), 18), SetupUi.surface(view));
        return MaterialColors.getColor(view,
            com.google.android.material.R.attr.colorSurfaceContainerHigh, fallback);
    }
}
