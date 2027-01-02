package com.termux.app.controlbar.dock.editor.keys;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.controlbar.dock.DockCatalogue;
import com.termux.app.controlbar.dock.edit.DockPickerCatalogue;
import com.termux.app.controlbar.dock.editor.DockAddEntries;
import com.termux.app.controlbar.dock.editor.DockEditorKit;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.editmode.add.ActionTable;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.terminal.inappkeyboard.KeyEdits;
import com.termux.app.things.AddItem;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingCard;

import java.util.List;

import juloo.keyboard2.KeyValue;
import juloo.keyboard2.KeyboardData;

/**
 * A key's card: the key's tap and its eight swipes as a grid laid out as they stand on the key,
 * one chosen; what the chosen one does, which the Dock's table under it changes. Every change is
 * one step of edit mode's Undo.
 */
final class KeyCard implements ThingCard {

    private static final int CARD_PAD_DP = 16;
    private static final int CELL_DP = 56;
    private static final int CELL_GAP_DP = 6;
    private static final int GLYPH_DP = 22;

    /** The grid's cells, row by row, as the key's slots stand on the key: NW N NE, W tap E, SW S SE. */
    static final int[] GRID = {1, 7, 2, 5, 0, 6, 3, 8, 4};

    @NonNull private final KeyThings mKeys;
    @Nullable private LinearLayout mRoot;
    @Nullable private TextView mTitle;
    @Nullable private TextView mReset;
    private final FrameLayout[] mCells = new FrameLayout[9];
    @Nullable private LinearLayout mSlotRows;
    @Nullable private ActionTable mTable;
    @Nullable private List<AddItem> mItems;
    /** The slot the table changes: 0 the tap, 1 to 8 a swipe. */
    private int mSlot;

    KeyCard(@NonNull KeyThings keys) {
        mKeys = keys;
    }

    @NonNull @Override public View build(@NonNull Context context, @NonNull Thing thing) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, CARD_PAD_DP);
        root.setPadding(pad, pad, pad, pad / 2);
        mRoot = root;

        TextView title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTextColor(EditSurfaceLook.ink(context));
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mTitle = title;
        LinearLayout head = new LinearLayout(context);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // Back to what the layout ships, the whole key at once: only while the key is changed.
        mReset = DockEditorKit.chip(context, head, context.getString(R.string.key_card_reset), false, v -> {
            String identity = mKeys.selectedIdentity();
            if (identity != null) mKeys.change(mKeys.edits().reset(identity));
        });
        root.addView(head);

        LinearLayout grid = new LinearLayout(context);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setGravity(Gravity.CENTER_HORIZONTAL);
        int cell = dp(context, CELL_DP);
        int gap = dp(context, CELL_GAP_DP);
        for (int row = 0; row < 3; row++) {
            LinearLayout line = new LinearLayout(context);
            line.setOrientation(LinearLayout.HORIZONTAL);
            for (int column = 0; column < 3; column++) {
                int slot = GRID[row * 3 + column];
                FrameLayout box = new FrameLayout(context);
                box.setClickable(true);
                box.setFocusable(true);
                box.setOnClickListener(v -> choose(slot));
                LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(cell, cell);
                if (column > 0) at.setMarginStart(gap);
                line.addView(box, at);
                mCells[slot] = box;
            }
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            at.topMargin = row == 0 ? dp(context, 12) : gap;
            grid.addView(line, at);
        }
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout slotRows = new LinearLayout(context);
        slotRows.setOrientation(LinearLayout.VERTICAL);
        mSlotRows = slotRows;
        LinearLayout.LayoutParams rowsAt = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        rowsAt.topMargin = dp(context, 8);
        root.addView(slotRows, rowsAt);

        ActionTable table = new ActionTable(context, this::picked);
        mTable = table;
        LinearLayout.LayoutParams tableAt = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        tableAt.topMargin = dp(context, 8);
        root.addView(table.view(), tableAt);
        return root;
    }

    @Override public void shown(@NonNull Thing thing) {
        mSlot = 0;
        if (mTable != null && mRoot != null) {
            if (mItems == null) mItems = DockAddEntries.shelf(mRoot.getContext(), null, DockLayoutKind.TERMINAL);
            mTable.show(mItems, KeyCard::offered);
        }
        refresh();
    }

    @Override public void refresh() {
        LinearLayout root = mRoot;
        if (root == null) return;
        Context context = root.getContext();
        KeyboardData.Key key = mKeys.selectedKey();
        String identity = mKeys.selectedIdentity();
        if (mTitle != null) {
            mTitle.setText(context.getString(R.string.key_card_title,
                KeyLegend.name(context, KeyEdits.shippedCentre(key))));
        }
        if (mReset != null) {
            mReset.setVisibility(identity != null && mKeys.edits().edited(identity) ? View.VISIBLE : View.GONE);
        }
        for (int slot = 0; slot < 9; slot++) dressCell(context, slot, key == null ? null : key.keys[slot]);
        showSlotRows(context, key, identity);
    }

    @Override public void released() {
        mRoot = null;
        mTitle = null;
        mReset = null;
        mSlotRows = null;
        mTable = null;
        mItems = null;
        java.util.Arrays.fill(mCells, null);
    }

    private void choose(int slot) {
        mSlot = slot;
        refresh();
    }

    /** One grid cell: what the slot does as a glyph, else its name; the chosen one ringed. */
    private void dressCell(@NonNull Context context, int slot, @Nullable KeyValue value) {
        FrameLayout box = mCells[slot];
        if (box == null) return;
        box.removeAllViews();
        boolean chosen = slot == mSlot;
        int ink = EditSurfaceLook.ink(context);
        box.setBackground(EditSurfaceLook.ring(context, chosen, dp(context, 14)));
        Drawable glyph = KeyLegend.glyph(context, value);
        String name = KeyLegend.name(context, value);
        if (glyph != null) {
            glyph.setTint(ink);
            ImageView image = new ImageView(context);
            image.setImageDrawable(glyph);
            int size = dp(context, GLYPH_DP);
            box.addView(image, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        } else if (value != null) {
            TextView text = new TextView(context);
            text.setText(name);
            text.setTextSize(TypedValue.COMPLEX_UNIT_SP, name.length() <= 2 ? 18 : 11);
            text.setTextColor(ink);
            text.setGravity(Gravity.CENTER);
            text.setMaxLines(2);
            text.setEllipsize(android.text.TextUtils.TruncateAt.END);
            box.addView(text, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        }
        box.setContentDescription(context.getString(slotName(slot)) + ": " + name);
    }

    /**
     * Under the grid: the chosen slot and what it does, with Nothing and (once changed) As
     * shipped; a number or a choice the action carries.
     */
    private void showSlotRows(@NonNull Context context, @Nullable KeyboardData.Key key, @Nullable String identity) {
        LinearLayout rows = mSlotRows;
        if (rows == null) return;
        rows.removeAllViews();
        if (key == null || identity == null) return;
        KeyEdits edits = mKeys.edits();
        KeyValue value = key.keys[mSlot];
        LinearLayout capsules = DockEditorKit.capsuleRows(context, rows);
        LinearLayout controls = DockEditorKit.row(context, capsules,
            context.getString(slotName(mSlot)) + " · " + KeyLegend.name(context, value));
        if (value != null) {
            DockEditorKit.chip(context, controls, context.getString(R.string.key_card_nothing), false,
                v -> mKeys.change(edits.with(identity, mSlot, KeyEdits.NOTHING)));
        }
        if (edits.slot(identity, mSlot) != null) {
            DockEditorKit.chip(context, controls, context.getString(R.string.key_card_as_shipped), false,
                v -> mKeys.change(edits.with(identity, mSlot, null)));
        }
        DockAct action = KeyActions.actionOf(value);
        DockCatalogue.Button listed = action == null ? null : DockCatalogue.ofAction(action.value());
        if (listed != null && listed.value == DockCatalogue.Value.NUMBER && listed.action() != null) {
            int number = DockCatalogue.numberOf(action.value());
            String prefix = listed.action();
            DockEditorKit.stepper(context, capsules, R.string.dock_editor_number, String.valueOf(number),
                number > 1, number < DockCatalogue.MAX_NUMBER,
                () -> put(identity, DockAct.action(prefix + (number - 1))),
                () -> put(identity, DockAct.action(prefix + (number + 1))));
        } else if (listed != null && listed.argument() != null) {
            DockEditorKit.valueChoices(context, capsules, listed, listed.valueIn(action.value()), chosen -> {
                String carried = listed.carrying(chosen);
                if (carried != null) put(identity, DockAct.action(carried));
            });
        }
    }

    /** A tile of the table picked: the chosen slot does it now. */
    private void picked(@NonNull AddItem item) {
        String identity = mKeys.selectedIdentity();
        DockPickerCatalogue.Entry entry = item.payload instanceof DockPickerCatalogue.Entry
            ? (DockPickerCatalogue.Entry) item.payload : null;
        if (identity == null || entry == null || entry.button == null) return;
        put(identity, entry.button.tap());
    }

    private void put(@NonNull String identity, @NonNull DockAct act) {
        String name = KeyActions.keyNameOf(act);
        if (name == null) return;
        mKeys.change(mKeys.edits().with(identity, mSlot, name));
    }

    /** Whether a key can hold the table's {@code item}: a key, a modifier or an action, not a block or a form. */
    static boolean offered(@NonNull AddItem item) {
        if (!(item.payload instanceof DockPickerCatalogue.Entry)) return false;
        DockPickerCatalogue.Entry entry = (DockPickerCatalogue.Entry) item.payload;
        return entry.button != null && KeyActions.keyNameOf(entry.button.tap()) != null;
    }

    @StringRes
    static int slotName(int slot) {
        switch (slot) {
            case 0: return R.string.key_card_tap;
            case 1: return R.string.key_card_swipe_up_left;
            case 2: return R.string.key_card_swipe_up_right;
            case 3: return R.string.key_card_swipe_down_left;
            case 4: return R.string.key_card_swipe_down_right;
            case 5: return R.string.key_card_swipe_left;
            case 6: return R.string.key_card_swipe_right;
            case 7: return R.string.key_card_swipe_up;
            default: return R.string.key_card_swipe_down;
        }
    }

    private static int dp(@NonNull Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }
}
