package com.termux.app.setup;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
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

        /** Opens {@code row} when nothing is open (a card's first row on arrival). */
        void openFirst(@NonNull Row row) {
            if (mOpen == null) toggle(row);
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
            view.setImageResource(R.drawable.ic_symbol_check);
            view.setColorFilter(SetupUi.accent(root));
            int size = SetupUi.dp(root.getContext(), 24);
            end.addView(view, new LinearLayout.LayoutParams(size, size));
            mTick = view;
            setTicked(ticked);
            return this;
        }

        void setTicked(boolean ticked) {
            if (mTick != null) mTick.setVisibility(ticked ? View.VISIBLE : View.INVISIBLE);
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

        /** Greys the row out with its reason as the line: a feature this phone cannot run. */
        void setUnavailable(@NonNull CharSequence reason) {
            setLine(reason);
            head.setAlpha(0.45f);
            head.setClickable(false);
            if (toggle != null) toggle.setEnabled(false);
        }
    }

    /** Puts the choice made at the row's end, in the accent colour, and a tap on the row changes it. */
    static void choice(@NonNull Row row, @NonNull CharSequence value, @NonNull Runnable change) {
        Context context = row.root.getContext();
        TextView view = SetupUi.text(context, 14.5f, false, SetupUi.accent(row.root));
        view.setText(value);
        view.setGravity(Gravity.END);
        view.setMaxWidth(SetupUi.dp(context, 190));
        row.end.addView(view, 0, wrap(SetupUi.dp(context, 4)));
        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_editor_chevron_right);
        chevron.setColorFilter(SetupUi.onSurfaceVariant(row.root));
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = SetupUi.dp(context, 20);
        row.end.addView(chevron, new LinearLayout.LayoutParams(size, size));
        row.onTap(change);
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
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(SetupUi.dp(context, 20));
        shape.setColor(tonal(page));
        container.setBackground(shape);
        container.setClipToOutline(true);
        page.addView(container, SetupUi.matchWrap(SetupUi.dp(context, nameRes != 0 ? 8 : 16)));
        return container;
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
        LinearLayout strip = new LinearLayout(context);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] pills = new TextView[labels.length];
        int[] current = {picked};
        for (int i = 0; i < labels.length; i++) {
            TextView pill = SetupUi.text(context, 14f, false, SetupUi.onSurface(strip));
            pill.setGravity(Gravity.CENTER);
            pill.setSingleLine(true);
            pill.setMinHeight(SetupUi.dp(context, 40));
            int pad = SetupUi.dp(context, 14);
            pill.setPadding(pad, 0, pad, 0);
            pill.setClickable(true);
            pill.setFocusable(true);
            final int index = i;
            pill.setOnClickListener(view -> {
                if (current[0] == index) return;
                if (everyTap) {
                    // An action, not a choice: nothing stays picked.
                    onPick.onPick(index);
                    return;
                }
                current[0] = index;
                for (int j = 0; j < pills.length; j++)
                    dressPill(pills[j], labels[j], j, pills.length, j == index);
                onPick.onPick(index);
            });
            pills[i] = pill;
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) params.leftMargin = SetupUi.dp(context, 2);
            strip.addView(pill, params);
            dressPill(pill, labels[i], i, labels.length, i == picked);
        }
        return strip;
    }

    private static void dressPill(@NonNull TextView pill, @NonNull CharSequence label, int index,
                                  int count, boolean picked) {
        Context context = pill.getContext();
        float outer = SetupUi.dp(context, 20), inner = SetupUi.dp(context, 6);
        float left = index == 0 ? outer : inner, right = index == count - 1 ? outer : inner;
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadii(new float[] {left, left, right, right, right, right, left, left});
        int accent = SetupUi.accent(pill);
        shape.setColor(picked ? ColorUtils.setAlphaComponent(accent, 56)
            : ColorUtils.setAlphaComponent(SetupUi.onSurface(pill), 20));
        pill.setBackground(shape);
        pill.setText(picked ? "✓ " + label : label);
        pill.setTextColor(picked ? accent : SetupUi.onSurface(pill));
        pill.setSelected(picked);
    }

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
