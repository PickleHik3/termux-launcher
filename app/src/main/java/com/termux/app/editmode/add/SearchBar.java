package com.termux.app.editmode.add;

import android.content.Context;
import android.content.res.ColorStateList;

import androidx.annotation.NonNull;

import com.google.android.material.textfield.TextInputLayout;
import com.termux.R;
import com.termux.app.surfaces.EditSurfaceLook;

/**
 * The editor's one search bar: a filled pill with a search glyph at its start and no underline,
 * the hint inside it. The Layout tab's table and the Add sheet both wear it.
 */
public final class SearchBar {

    /** The bar's corner radius: half its height, a pill. */
    static final int RADIUS_DP = 28;

    private SearchBar() {}

    /** A filled box ready to hold the field; the field's own hint shows inside it. */
    @NonNull
    public static TextInputLayout box(@NonNull Context context) {
        TextInputLayout box = new TextInputLayout(context, null,
            com.google.android.material.R.attr.textInputFilledStyle);
        dress(box);
        return box;
    }

    /** Dresses {@code box} as the pill: no floating label, no line under it, the search glyph. */
    public static void dress(@NonNull TextInputLayout box) {
        Context context = box.getContext();
        float radius = RADIUS_DP * context.getResources().getDisplayMetrics().density;
        int ink = EditSurfaceLook.ink(context);
        box.setHintEnabled(false);
        box.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_FILLED);
        box.setBoxCornerRadii(radius, radius, radius, radius);
        box.setBoxStrokeWidth(0);
        box.setBoxStrokeWidthFocused(0);
        box.setBoxBackgroundColor(EditSurfaceLook.withAlpha(ink, SEARCH_ALPHA));
        box.setStartIconDrawable(R.drawable.ic_ms_search);
        box.setStartIconTintList(ColorStateList.valueOf(DockShelfFlow.muted(ink)));
        box.setStartIconContentDescription(null);
        box.setStartIconCheckable(false);
        // The filled box keeps room above the text for a label it no longer shows: even it out, so
        // the text sits on the glyph's centre line.
        int air = Math.round(TEXT_AIR_DP * context.getResources().getDisplayMetrics().density);
        box.addOnEditTextAttachedListener(layout -> {
            android.widget.EditText field = layout.getEditText();
            if (field == null) return;
            field.setPaddingRelative(field.getPaddingStart(), air, field.getPaddingEnd(), air);
            clears(layout, field, ink);
        });
    }

    /**
     * A cross at the bar's end empties it, for as long as it holds words: a search goes on with the
     * keyboard down, where Material's own clear button is gone.
     */
    private static void clears(@NonNull TextInputLayout box, @NonNull android.widget.EditText field, int ink) {
        box.setEndIconMode(TextInputLayout.END_ICON_CUSTOM);
        box.setEndIconDrawable(R.drawable.ic_rl_close);
        box.setEndIconTintList(ColorStateList.valueOf(DockShelfFlow.muted(ink)));
        box.setEndIconContentDescription(R.string.assistant_search_clear);
        box.setEndIconOnClickListener(view -> field.setText(""));
        box.setEndIconVisible(field.length() > 0);
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable text) {
                box.setEndIconVisible(text.length() > 0);
            }
        });
    }

    /** The air above and below the text inside the pill, dp. */
    private static final int TEXT_AIR_DP = 14;

    /** The pill's fill: a wash of the ink, as the segmented control's track. */
    private static final int SEARCH_ALPHA = 0x1F;
}
