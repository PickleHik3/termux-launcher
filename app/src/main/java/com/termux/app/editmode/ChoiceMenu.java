package com.termux.app.editmode;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.google.android.material.color.MaterialColors;
import com.termux.R;

import java.util.ArrayList;
import java.util.List;

/**
 * A row of choices folded into one line: the choice in force and a drop-down mark, at the end of
 * its label's row ({@link LabelRow}) where the choices themselves do not fit beside the label. A
 * tap lists every choice shown in a menu, the one in force checked; picking one taps its chip, so
 * the chips stay the one place a choice is made and shown, and this follows them.
 */
public final class ChoiceMenu extends TextView {

    /** The chips' row: its {@link TextView} children are the choices, the selected one in force. */
    @NonNull private final ViewGroup mChips;
    /** The row's label, said before the choice; null until the row offers the menu. */
    @Nullable private CharSequence mLabel;
    @Nullable private PopupMenu mMenu;

    public ChoiceMenu(@NonNull Context context, @NonNull ViewGroup chips) {
        super(context);
        mChips = chips;
        chips.setTag(R.id.edit_choice_menu, this);
        float density = context.getResources().getDisplayMetrics().density;
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        int ink = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF);
        setTextColor(ink);
        setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        setMinHeight(Math.round(EditModeController.TOUCH_DP * density));
        setMinWidth(0);
        int side = Math.round(12 * density);
        setPaddingRelative(side, 0, Math.round(8 * density), 0);
        setCompoundDrawablePadding(Math.round(2 * density));
        Drawable more = ContextCompat.getDrawable(context, R.drawable.ic_editor_expand_more);
        if (more != null) {
            more = more.mutate();
            more.setTint(ink);
            int size = Math.round(20 * density);
            more.setBounds(0, 0, size, size);
            setCompoundDrawablesRelative(null, null, more, null);
        }
        setBackground(com.termux.app.surfaces.EditSurfaceLook.ring(context, false,
            EditModeController.TOUCH_DP * density / 2f));
        // Given less than its words (a long choice at a large font scale), the words shrink to fit, and
        // past the smallest size they end in "…", or the word that wraps would be missing unsaid.
        ChipFit.apply(this, 11, 14);
        setEllipsize(TextUtils.TruncateAt.END);
        setOnClickListener(view -> open());
        sync();
    }

    /**
     * The row of chips {@code controls} is or holds (a row scrolling sideways), or null when it is
     * not one: only a row of choices folds into a menu.
     */
    @Nullable
    public static ViewGroup chipsOf(@NonNull View controls) {
        View row = controls;
        if (row instanceof android.widget.HorizontalScrollView && ((ViewGroup) row).getChildCount() == 1) {
            row = ((ViewGroup) row).getChildAt(0);
        }
        if (!(row instanceof android.widget.LinearLayout)) return null;
        // A row still empty is one whose chips come later (the icon packs, listed off the main thread).
        ViewGroup chips = (ViewGroup) row;
        for (int i = 0; i < chips.getChildCount(); i++) {
            View child = chips.getChildAt(i);
            if (!(child instanceof TextView) || !child.isClickable()) return null;
        }
        return chips;
    }

    /**
     * Gives {@code row} a menu over its controls where they are a row of choices; a row of anything
     * else keeps standing its controls under the label where they do not fit.
     */
    @Nullable
    public static ChoiceMenu offer(@NonNull LabelRow row, @NonNull View controls) {
        ViewGroup chips = chipsOf(controls);
        if (chips == null) return null;
        ChoiceMenu menu = new ChoiceMenu(row.getContext(), chips);
        if (row.label() instanceof TextView) menu.mLabel = ((TextView) row.label()).getText();
        menu.sync();
        row.setMenu(menu);
        return menu;
    }

    /** The choices' row wears a menu: called when one of its chips is shown chosen or not. */
    public static void chipShown(@NonNull View chip) {
        for (android.view.ViewParent parent = chip.getParent(); parent instanceof View;
             parent = parent.getParent()) {
            Object menu = ((View) parent).getTag(R.id.edit_choice_menu);
            if (menu instanceof ChoiceMenu) {
                ((ChoiceMenu) menu).sync();
                return;
            }
            if (parent instanceof LabelRow) return;
        }
    }

    /** Shows the choice in force, and says it with the row's label aloud. */
    public void sync() {
        TextView chosen = chosen();
        CharSequence word = chosen == null ? "" : name(chosen);
        if (!TextUtils.equals(getText(), word)) setText(word);
        CharSequence said = TextUtils.isEmpty(mLabel) ? word : mLabel + ", " + word;
        if (!TextUtils.equals(getContentDescription(), said)) setContentDescription(said);
    }

    /** The choices shown, in order. */
    @NonNull
    @VisibleForTesting
    List<TextView> choices() {
        List<TextView> out = new ArrayList<>();
        collect(mChips, out);
        return out;
    }

    private static void collect(@NonNull ViewGroup group, @NonNull List<TextView> out) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != VISIBLE) continue;
            if (child instanceof TextView && child.isClickable()) out.add((TextView) child);
            else if (child instanceof ViewGroup) collect((ViewGroup) child, out);
        }
    }

    @Nullable
    private TextView chosen() {
        for (TextView choice : choices()) if (choice.isSelected()) return choice;
        return null;
    }

    @NonNull
    private static CharSequence name(@NonNull TextView choice) {
        CharSequence text = choice.getText();
        if (!TextUtils.isEmpty(text)) return text;
        CharSequence said = choice.getContentDescription();
        return said == null ? "" : said;
    }

    /** Lists the choices; picking one taps its chip. */
    void open() {
        dismiss();
        PopupMenu menu = new PopupMenu(getContext(), this, Gravity.END);
        List<TextView> choices = choices();
        for (int i = 0; i < choices.size(); i++) {
            TextView choice = choices.get(i);
            menu.getMenu().add(Menu.NONE, i, i, name(choice)).setCheckable(true).setChecked(choice.isSelected());
        }
        menu.getMenu().setGroupCheckable(Menu.NONE, true, true);
        menu.setOnMenuItemClickListener(item -> {
            int index = item.getItemId();
            if (index >= 0 && index < choices.size()) choices.get(index).performClick();
            return true;
        });
        menu.setOnDismissListener(m -> {
            if (mMenu == m) mMenu = null;
        });
        mMenu = menu;
        menu.show();
    }

    /** Closes the menu if it is up (the card closing or rebuilding under it). */
    public void dismiss() {
        PopupMenu menu = mMenu;
        mMenu = null;
        if (menu != null) menu.dismiss();
    }

    @Override
    protected void onDetachedFromWindow() {
        dismiss();
        super.onDetachedFromWindow();
    }
}
