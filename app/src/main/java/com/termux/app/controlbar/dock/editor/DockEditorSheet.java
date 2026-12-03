package com.termux.app.controlbar.dock.editor;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDragHandleView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.textfield.TextInputLayout;
import com.termux.R;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.material.M3;
import com.termux.app.material.ModalSheetMotion;

import java.util.List;
import java.util.Locale;

/**
 * The Dock editor's "Add button" sheet, dressed as widget editing's picker
 * ({@code WidgetPickerSheetView}): a scrim, a card from the foot with top corners, the grabber, a
 * title with ✕, the search field, one line saying what a tap does, and the groups: Keys (with the
 * modifiers), Text, Actions, Apps and blocks. A tap adds to the Dock at once, or, while the Button
 * card picks a tap or a swipe up, fills that.
 */
final class DockEditorSheet extends FrameLayout {

    /** The sheet's share of the screen's height at most. */
    private static final float MAX_SHARE = 0.6f;

    @NonNull private final DockEditorController mController;
    @NonNull private final DockEditorApps mApps;
    @NonNull private final LinearLayout mSheet;
    @NonNull private final TextView mTitle;
    @NonNull private final EditText mSearch;
    @NonNull private final TextView mLine;
    @NonNull private final LinearLayout mGroups;
    @NonNull private String mQuery = "";
    /** What the groups were built from; built again only when it changes. */
    @Nullable private Object mShown;

    DockEditorSheet(@NonNull Context context, @NonNull DockEditorController controller, @NonNull DockEditorApps apps) {
        super(context);
        mController = controller;
        mApps = apps;
        View scrim = new View(context);
        scrim.setBackgroundColor(M3.scrim(context));
        scrim.setAlpha(0.32f);
        scrim.setContentDescription(context.getString(R.string.dock_editor_close));
        scrim.setOnClickListener(v -> mController.closeSheet());
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        mSheet = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int most = Math.round(getResources().getDisplayMetrics().heightPixels * MAX_SHARE);
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST));
            }
        };
        mSheet.setOrientation(LinearLayout.VERTICAL);
        mSheet.setClickable(true);
        float corner = DockEditorLook.dp(context, ModalSheetMotion.TOP_CORNER_DP);
        MaterialShapeDrawable background = new MaterialShapeDrawable(ShapeAppearanceModel.builder()
            .setTopLeftCornerSize(corner).setTopRightCornerSize(corner)
            .setBottomLeftCornerSize(0f).setBottomRightCornerSize(0f).build());
        background.initializeElevationOverlay(context);
        background.setFillColor(ColorStateList.valueOf(M3.surfaceContainerLow(context)));
        mSheet.setBackground(background);
        mSheet.addView(new BottomSheetDragHandleView(context), new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int pad = DockEditorLook.dp(context, 16);
        header.setPadding(pad, 0, DockEditorLook.dp(context, 8), 0);
        mTitle = new TextView(context);
        M3.textAppearance(mTitle, com.google.android.material.R.attr.textAppearanceTitleLarge);
        mTitle.setTextColor(M3.onSurface(context));
        mTitle.setSingleLine(true);
        mTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(mTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        MaterialButton close = new MaterialButton(context, null,
            com.google.android.material.R.attr.materialIconButtonStyle);
        close.setIconResource(R.drawable.ic_rl_close);
        close.setContentDescription(context.getString(R.string.dock_editor_close));
        close.setOnClickListener(v -> mController.closeSheet());
        header.addView(close, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));
        mSheet.addView(header);

        TextInputLayout searchLayout = new TextInputLayout(context, null,
            com.google.android.material.R.attr.textInputFilledStyle);
        mSearch = new EditText(context);
        mSearch.setSingleLine(true);
        mSearch.setHint(R.string.dock_editor_search);
        mSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        // Inert until touched, as the widget picker's: being on screen takes no focus and no keyboard.
        mSearch.setFocusable(false);
        mSearch.setOnClickListener(v -> {
            if (mSearch.isFocusable()) return;
            mApps.onSystemImeRequested();
            mSearch.setFocusableInTouchMode(true);
            mSearch.setFocusable(true);
            mSearch.requestFocus();
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                context.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(mSearch, 0);
        });
        mSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable value) {
                mQuery = value.toString().trim().toLowerCase(Locale.ROOT);
                refresh();
            }
        });
        searchLayout.addView(mSearch, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        searchParams.setMargins(pad, DockEditorLook.dp(context, 4), pad, DockEditorLook.dp(context, 4));
        mSheet.addView(searchLayout, searchParams);

        mLine = new TextView(context);
        mLine.setText(R.string.dock_editor_sheet_line);
        M3.textAppearance(mLine, com.google.android.material.R.attr.textAppearanceBodyMedium);
        mLine.setTextColor(M3.onSurfaceVariant(context));
        mLine.setPadding(pad, DockEditorLook.dp(context, 4), pad, DockEditorLook.dp(context, 8));
        mSheet.addView(mLine);

        ScrollView scroll = new ScrollView(context);
        mGroups = new LinearLayout(context);
        mGroups.setOrientation(LinearLayout.VERTICAL);
        mGroups.setPadding(pad, 0, pad, pad);
        scroll.addView(mGroups);
        mSheet.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        addView(mSheet, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    }

    void open() {
        mShown = null;
        refresh();
        if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
    }

    void close() {
        if (getVisibility() == GONE) return;
        if (mSearch.hasFocus()) {
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(mSearch.getWindowToken(), 0);
            mSearch.clearFocus();
        }
        mSearch.setFocusable(false);
        if (mSearch.length() > 0) mSearch.setText("");
        setVisibility(GONE);
    }

    /** The groups again, when the layout, the pick or the search changed. */
    void refresh() {
        DockEditorController.Slot pick = mController.picking();
        Object shown = java.util.Arrays.asList(mController.layouts(), mController.kind(), pick, mQuery);
        if (shown.equals(mShown)) return;
        mShown = shown;
        Context context = getContext();
        mTitle.setText(pick == null ? R.string.dock_editor_sheet_title
            : pick == DockEditorController.Slot.TAP ? R.string.dock_editor_sheet_tap_title
            : R.string.dock_editor_sheet_up_title);
        mLine.setVisibility(pick == null ? VISIBLE : GONE);
        mGroups.removeAllViews();
        List<DockPickerCatalogue.Entry> entries = mController.entries();

        ChipGroup keys = group(R.string.dock_editor_group_keys);
        for (DockPickerCatalogue.Entry entry : entries) {
            if (entry.group == DockPickerCatalogue.Group.KEYS || entry.group == DockPickerCatalogue.Group.MODIFIERS) {
                entryChip(keys, entry);
            }
        }
        ChipGroup text = group(R.string.dock_editor_group_text);
        for (DockButton own : mController.layouts().buttons().values()) {
            DockAct.Kind kind = own.tap().kind();
            if (kind != DockAct.Kind.TEXT && kind != DockAct.Kind.KEYS) continue;
            chip(text, DockEditorCards.buttonName(context, own), null, v -> mController.placeButton(DockButton.of(own.tap())
                .withUp(own.up()).withLabel(own.label())));
        }
        for (DockPickerCatalogue.Entry entry : entries) {
            if (DockPickerCatalogue.FORM_TEXT.equals(entry.id)) entryChip(text, entry);
        }
        chip(text, context.getString(R.string.dock_editor_combination), null, v -> mController.openCombination());
        ChipGroup actions = group(R.string.dock_editor_group_actions);
        for (DockPickerCatalogue.Entry entry : entries) {
            if (entry.group == DockPickerCatalogue.Group.ACTIONS) entryChip(actions, entry);
        }
        ChipGroup apps = group(R.string.dock_editor_group_apps);
        for (DockEditorApps.App app : mApps.pinnedApps()) {
            chip(apps, app.label, mApps.iconOf(app), v -> mController.placeButton(
                DockButton.of(DockAct.app(app.packageName, app.activity))));
        }
        for (DockPickerCatalogue.Entry entry : entries) {
            if (DockPickerCatalogue.FORM_APP.equals(entry.id)) entryChip(apps, entry);
        }
        if (pick == null) {
            for (DockPickerCatalogue.Entry entry : entries) {
                if (entry.group == DockPickerCatalogue.Group.BLOCKS) entryChip(apps, entry);
            }
        }
        // A group the search left empty goes, with its title.
        for (int i = mGroups.getChildCount() - 1; i >= 1; i -= 2) {
            View body = mGroups.getChildAt(i);
            if (body instanceof ChipGroup && ((ChipGroup) body).getChildCount() == 0) {
                mGroups.removeViewAt(i);
                mGroups.removeViewAt(i - 1);
            }
        }
    }

    @NonNull
    private ChipGroup group(int title) {
        Context context = getContext();
        TextView head = new TextView(context);
        head.setText(title);
        M3.textAppearance(head, com.google.android.material.R.attr.textAppearanceTitleSmall);
        head.setTextColor(M3.onSurfaceVariant(context));
        head.setPadding(0, DockEditorLook.dp(context, 12), 0, DockEditorLook.dp(context, 4));
        mGroups.addView(head);
        ChipGroup chips = new ChipGroup(context);
        chips.setChipSpacingHorizontal(DockEditorLook.dp(context, 6));
        mGroups.addView(chips, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));
        return chips;
    }

    private void entryChip(@NonNull ChipGroup group, @NonNull DockPickerCatalogue.Entry entry) {
        chip(group, DockEditorCards.entryName(getContext(), entry), null, v -> mController.picked(entry));
    }

    private void chip(@NonNull ChipGroup group, @NonNull CharSequence label,
                      @Nullable android.graphics.drawable.Drawable icon, @NonNull View.OnClickListener click) {
        if (!mQuery.isEmpty() && !label.toString().toLowerCase(Locale.ROOT).contains(mQuery)) return;
        Chip chip = new Chip(getContext());
        chip.setText(label);
        chip.setContentDescription(label);
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setMaxWidth(DockEditorLook.dp(getContext(), 200));
        if (icon != null) {
            chip.setChipIcon(icon.getConstantState() != null ? icon.getConstantState().newDrawable().mutate() : icon);
            chip.setChipIconVisible(true);
        }
        chip.setOnClickListener(click);
        group.addView(chip);
    }
}
