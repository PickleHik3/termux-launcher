package com.termux.app.controlbar.dock.editor;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

/**
 * The Dock editor's chips, cards and fields, dressed as edit mode's and widget editing's are
 * (EditModeController's strip chips, card rows and segment chips; WidgetEditBar's panel): the same
 * sizes, the theme's roles (which the launcher's scheme drives), no system palette read directly.
 */
final class DockEditorLook {

    /** Edit mode's touch height and strip pill, dp (EditModeController.TOUCH_DP, STRIP_PILL_DP). */
    static final int TOUCH_DP = 40;
    static final int STRIP_PILL_DP = 32;
    static final int STRIP_CHIP_GAP_DP = 3;
    static final int STRIP_CHIP_PAD_DP = 10;
    /** A card's corners, dp (EditModeController.CARD_RADIUS_DP). */
    static final int CARD_RADIUS_DP = 24;
    /** The context row's height, dp. */
    static final int CONTEXT_ROW_DP = 44;
    /** The smallest a segment's words shrink to rather than cut, sp. */
    static final int SEGMENT_MIN_SP = 7;
    /** The side air a segment chip's words want at full size, dp (EditModeController.SEGMENT_CHIP_SIDE_DP). */
    static final int SEGMENT_CHIP_SIDE_DP = 12;
    /** The smallest a card chip's word shrinks to when its row is short of room. */
    static final int CHIP_MIN_SP = 9;

    private DockEditorLook() {}

    static int dp(@NonNull Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static int ink(@NonNull Context context) {
        return MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF);
    }

    static int accent(@NonNull Context context) {
        return MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFF6750A4);
    }

    static int onAccent(@NonNull Context context) {
        return MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimary, 0xFFFFFFFF);
    }

    static int withAlpha(int colour, int alpha) {
        return (colour & 0x00FFFFFF) | (alpha << 24);
    }

    /** A strip chip: a glyph (or none) and a word in a pill of the ink's faint fill, single line. */
    @NonNull
    static TextView stripChip(@NonNull Context context, @DrawableRes int glyph) {
        TextView chip = new TextView(context);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setMinWidth(0);
        chip.setMinHeight(dp(context, TOUCH_DP));
        setGlyph(chip, glyph, ink(context));
        dressStripChip(chip, false);
        return chip;
    }

    static void setGlyph(@NonNull TextView chip, @DrawableRes int glyph, int tint) {
        if (glyph == 0) return;
        Drawable icon = chip.getContext().getDrawable(glyph);
        if (icon == null) return;
        icon = icon.mutate();
        icon.setTint(tint);
        int size = dp(chip.getContext(), 16);
        icon.setBounds(0, 0, size, size);
        chip.setCompoundDrawablesRelative(icon, null, null, null);
        chip.setCompoundDrawablePadding(dp(chip.getContext(), 6));
    }

    /**
     * Dresses a strip chip plain, or chosen: the accent ring edit mode's segment chips wear for the
     * one in force. Only when that changed.
     */
    static void dressStripChip(@NonNull TextView chip, boolean chosen) {
        Object shown = chip.getTag();
        if (shown instanceof Boolean && (Boolean) shown == chosen) return;
        chip.setTag(chosen);
        Context context = chip.getContext();
        int ink = ink(context);
        Drawable pill = chosen
            ? com.termux.app.surfaces.EditSurfaceLook.ring(context, true, dp(context, STRIP_PILL_DP) / 2f)
            : com.termux.app.surfaces.EditSurfaceLook.raisedPill(context, false, dp(context, STRIP_PILL_DP) / 2f);
        int vertical = Math.max(0, (dp(context, TOUCH_DP) - dp(context, STRIP_PILL_DP)) / 2);
        int gap = dp(context, STRIP_CHIP_GAP_DP);
        chip.setBackground(com.termux.app.surfaces.EditSurfaceLook.chipBackground(pill,
            withAlpha(ink, 0x33), gap, vertical));
        int pad = gap + dp(context, STRIP_CHIP_PAD_DP);
        chip.setPadding(pad, 0, pad, 0);
        chip.setTextColor(ink);
    }

    /** A round glyph button in the touch height, tinted the ink. */
    @NonNull
    static android.widget.ImageButton glyphButton(@NonNull Context context, @DrawableRes int glyph,
                                                  @NonNull CharSequence say, int tint) {
        android.widget.ImageButton button = new android.widget.ImageButton(context);
        button.setImageResource(glyph);
        button.setImageTintList(ColorStateList.valueOf(tint));
        button.setContentDescription(say);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(button, say);
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, value, true);
        button.setBackgroundResource(value.resourceId);
        int pad = dp(context, 8);
        button.setPadding(pad, pad, pad, pad);
        button.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        return button;
    }

    /** A card: the panel at 24 dp corners holding a column with a title. Returns the column. */
    @NonNull
    static LinearLayout card(@NonNull Context context, @NonNull ViewGroup holder, @NonNull CharSequence title) {
        android.widget.ScrollView scroll = new android.widget.ScrollView(context);
        // The card's sheet look is put on by what holds it (edit mode's card sheet), which has the glass.
        scroll.setClipToOutline(true);
        scroll.setClickable(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 16);
        column.setPadding(pad, pad, pad, pad / 2);
        TextView head = text(context, title, 18);
        column.addView(head);
        scroll.addView(column);
        holder.addView(scroll, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        return column;
    }

    @NonNull
    static TextView text(@NonNull Context context, @NonNull CharSequence words, int sp) {
        TextView view = new TextView(context);
        view.setText(words);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(ink(context));
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    /** A run of a card's rows, each its own capsule as edit mode's cards have them: rows go into what this returns. */
    @NonNull
    static LinearLayout capsuleRows(@NonNull Context context, @NonNull LinearLayout column) {
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        column.addView(rows, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        com.termux.app.editmode.RowCapsules.dress(rows);
        return rows;
    }

    /** A sentence in a card: wraps. */
    @NonNull
    static TextView sentence(@NonNull Context context, @NonNull CharSequence words) {
        TextView view = text(context, words, 14);
        view.setSingleLine(false);
        view.setEllipsize(null);
        view.setPadding(0, dp(context, 8), 0, dp(context, 4));
        return view;
    }

    /**
     * An inline row as edit mode's: the label at the start, the controls at the end. Returns the
     * controls. {@code segment} makes the chips share their width and the row a {@link
     * com.termux.app.editmode.LabelRow}: the chips on the label's row where they fit at full size,
     * under the label at the card's full width where they do not.
     */
    @NonNull
    static LinearLayout row(@NonNull Context context, @NonNull LinearLayout card, @NonNull CharSequence label,
                            boolean segment) {
        TextView head = text(context, label, 15);
        head.setSingleLine(false);
        head.setMaxLines(2);
        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        controls.setTag(segment);
        if (segment) {
            com.termux.app.editmode.LabelRow row = new com.termux.app.editmode.LabelRow(context, head,
                controls, dp(context, 8), dp(context, TOUCH_DP + 8), dp(context, 8), dp(context, 4));
            android.graphics.Paint paint = new android.graphics.Paint();
            float textPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14,
                context.getResources().getDisplayMetrics());
            row.setNatural(() -> com.termux.app.editmode.LabelRow.segmentNaturalPx(controls, paint,
                textPx, dp(context, SEGMENT_CHIP_SIDE_DP), dp(context, TOUCH_DP)));
            card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            return controls;
        }
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(context, TOUCH_DP + 8));
        row.addView(head, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(controls, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(row);
        return controls;
    }

    /** Shows {@code chip} chosen or not, in place. */
    static void dressChip(@NonNull TextView chip, boolean chosen) {
        Context context = chip.getContext();
        chip.setSelected(chosen);
        chip.setBackground(com.termux.app.surfaces.EditSurfaceLook.ring(context, chosen,
            dp(context, TOUCH_DP) / 2f));
        com.termux.app.editmode.ChoiceMenu.chipShown(chip);
    }

    /** A card chip (edit mode's addChip + showChip): ringed, the accent while chosen. */
    @NonNull
    static TextView chip(@NonNull Context context, @NonNull LinearLayout controls, @NonNull CharSequence label,
                         boolean chosen, @NonNull View.OnClickListener click) {
        TextView chip = new TextView(context);
        chip.setText(label);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        chip.setTextColor(ink(context));
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setGravity(Gravity.CENTER);
        chip.setMinHeight(dp(context, TOUCH_DP));
        chip.setMinWidth(0);
        boolean segment = Boolean.TRUE.equals(controls.getTag());
        int side = segment ? 2 : 10;
        chip.setPadding(dp(context, side), 0, dp(context, side), 0);
        chip.setContentDescription(label);
        chip.setOnClickListener(click);
        dressChip(chip, chosen);
        // Segment chips share the row: LabelRow decides how (equal beside the label, by word under it).
        LinearLayout.LayoutParams params = segment
            ? new LinearLayout.LayoutParams(0, dp(context, TOUCH_DP), 1f)
            : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, TOUCH_DP));
        params.rightMargin = dp(context, 4);
        // A word shrinks to its room, at any font scale; segment chips may shrink further.
        com.termux.app.editmode.ChipFit.apply(chip, segment ? SEGMENT_MIN_SP : CHIP_MIN_SP, 14);
        // Chips line up by their boxes: a shrunk word's baseline would push its chip down, cut by the row.
        controls.setBaselineAligned(false);
        com.termux.app.editmode.ChipFit.even(controls, false);
        controls.addView(chip, params);
        return chip;
    }

    /** A one-line field in a card, the ink's faint fill, the system keyboard's Done ending it. */
    @NonNull
    static EditText field(@NonNull Context context, @Nullable CharSequence value, @Nullable CharSequence hint) {
        EditText field = new EditText(context);
        field.setSingleLine(true);
        field.setText(value);
        // Nerd Font icons pasted into a label draw from the bundled symbols face, in the text and the hint.
        field.setHint(hint == null ? null : com.termux.shared.termux.font.NerdFontSpans.span(context, hint));
        com.termux.shared.termux.font.NerdFontSpans.applyTo(context, field.getText());
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable editable) {
                com.termux.shared.termux.font.NerdFontSpans.applyTo(context, editable);
            }
        });
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        field.setTextColor(ink(context));
        field.setHintTextColor(withAlpha(ink(context), 0x80));
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        field.setBackground(com.termux.app.surfaces.EditSurfaceLook.raisedPill(context, false,
            dp(context, 12)));
        int pad = dp(context, 12);
        field.setPadding(pad, dp(context, 8), pad, dp(context, 8));
        field.setMinWidth(dp(context, 140));
        return field;
    }
}
