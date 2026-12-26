package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.termux.R;
import com.termux.app.fragments.settings.SegmentedPillPreference;
import com.termux.app.haptics.Haptics;

/**
 * The TAI screens' segmented button (Installed | Chat | Speech, the 1 | 2 | 3 of the
 * simultaneous-downloads row, the install sheet's choices): the theme's stock
 * {@link MaterialButtonToggleGroup} in single-selection mode, with one outlined
 * {@link MaterialButton} per label. It only adds the labels-and-index API the screens already
 * speak; the look, the motion and the radio semantics for accessibility are Material's.
 *
 * <p>The labels are fitted as {@link SegmentedPillPreference} fits its own: only the chosen segment
 * carries the check, and only where it fits, and the side padding gives way before a word does.
 * Where equal shares still cut one, the segments share the width by their words.
 */
public final class TaiSegmentedTabs extends MaterialButtonToggleGroup {
    public interface OnSegmentSelectedListener {
        void onSegmentSelected(int index);
    }

    private int selected = -1;
    private boolean applying;
    @Nullable private OnSegmentSelectedListener listener;
    private final Runnable fit = this::fit;

    public TaiSegmentedTabs(@NonNull Context context) {
        this(context, null);
    }

    public TaiSegmentedTabs(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setSingleSelection(true);
        setSelectionRequired(true);
        addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked || applying) return;
            int index = indexOfChild(group.findViewById(checkedId));
            if (index < 0 || index == selected) return;
            selected = index;
            updateChecks();
            Haptics.tick(group, HapticFeedbackConstants.CLOCK_TICK);
            if (listener != null) listener.onSegmentSelected(index);
        });
    }

    public void setOnSegmentSelectedListener(@Nullable OnSegmentSelectedListener listener) {
        this.listener = listener;
    }

    /** Replaces the labels; keeps the selection when it is still in range. */
    public void setLabels(@NonNull CharSequence... texts) {
        boolean same = getChildCount() == texts.length;
        for (int i = 0; same && i < texts.length; i++) {
            same = texts[i].toString().contentEquals(((MaterialButton) getChildAt(i)).getText());
        }
        if (same) return;
        applying = true;
        removeAllViews();
        for (CharSequence text : texts) {
            MaterialButton button = (MaterialButton) android.view.LayoutInflater.from(getContext())
                .inflate(R.layout.segment_button, this, false);
            button.setId(View.generateViewId());
            button.setText(text);
            button.setSingleLine(true);
            addView(button, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        if (selected >= texts.length) selected = -1;
        if (selected >= 0) check(getChildAt(selected).getId());
        applying = false;
        updateChecks();
        requestFit();
    }

    public int selectedIndex() {
        return selected;
    }

    /** Marks a segment as chosen; {@code animate} is kept for callers, Material owns the motion. */
    public void select(int index, boolean animate) {
        if (index == selected || index < 0 || index >= getChildCount()) return;
        applying = true;
        selected = index;
        check(getChildAt(index).getId());
        applying = false;
        updateChecks();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (width != oldWidth) requestFit();
    }

    /** Fit is judged against laid-out segments, so it waits for the layout that is under way. */
    private void requestFit() {
        removeCallbacks(fit);
        post(fit);
    }

    private void fit() {
        MaterialButton[] buttons = buttons();
        if (getWidth() == 0 || buttons.length == 0) return;
        float equal = getWidth() / (float) buttons.length;
        float widest = 0f;
        for (MaterialButton button : buttons) {
            widest = Math.max(widest, button.getPaint().measureText(button.getText().toString()));
        }
        SegmentedPillPreference.applyPadding(buttons, false);
        int side = buttons[0].getPaddingLeft() + buttons[0].getPaddingRight();
        boolean compact = widest + side > equal;
        SegmentedPillPreference.applyPadding(buttons, compact);
        if (compact) side = buttons[0].getPaddingLeft() + buttons[0].getPaddingRight();
        boolean byWords = widest + side > equal;
        for (MaterialButton button : buttons) {
            LayoutParams params = (LayoutParams) button.getLayoutParams();
            float weight = byWords ? button.getPaint().measureText(button.getText().toString()) + side : 1f;
            if (params.weight == weight) continue;
            params.weight = weight;
            button.setLayoutParams(params);
        }
        // The segments' widths may have moved: the check is placed after that layout.
        post(this::updateChecks);
    }

    private void updateChecks() {
        for (int i = 0; i < getChildCount(); i++) {
            MaterialButton button = (MaterialButton) getChildAt(i);
            boolean wanted = i == selected && SegmentedPillPreference.checkFits(button);
            if (wanted == (button.getIcon() != null)) continue;
            button.setIcon(wanted
                ? AppCompatResources.getDrawable(getContext(), R.drawable.ic_symbol_check) : null);
        }
    }

    @NonNull
    private MaterialButton[] buttons() {
        MaterialButton[] buttons = new MaterialButton[getChildCount()];
        for (int i = 0; i < buttons.length; i++) buttons[i] = (MaterialButton) getChildAt(i);
        return buttons;
    }
}
