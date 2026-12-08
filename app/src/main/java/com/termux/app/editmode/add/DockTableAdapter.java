package com.termux.app.editmode.add;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.material.M3;
import com.termux.app.surfaces.EditSurfaceLook;
import com.termux.app.things.AddItem;

import java.util.ArrayList;
import java.util.List;

/**
 * The Add sheet's Dock buttons as a table: key caps of equal width, as many across as fit, under a
 * small header per group. A tap picks; a hold carries the entry out, as the list's rows do. An
 * action's cap shows its glyph over its name (actions' glyphs repeat); a key shows its face.
 */
public final class DockTableAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CAP = 1;
    /** An action's cap: its glyph over its name, so actions with like glyphs tell apart at a glance. */
    private static final int TYPE_NAMED_CAP = 2;
    private static final int CAP_HEIGHT_DP = 40;
    private static final int NAMED_CAP_HEIGHT_DP = 56;
    private static final int NAME_SP = 11;
    /** A name takes two lines at most. */
    private static final int NAME_LINES = 2;
    /** A line of the name is this many times its size tall (11 sp reads about 13). */
    private static final float NAME_LINE_FACTOR = 1.25f;
    /** The gap between the glyph and its name, and the room above and below the pair, dp. */
    private static final int GLYPH_GAP_DP = 2;
    private static final int NAMED_VERTICAL_PAD_DP = 6;
    private static final int CAP_GAP_DP = 3;
    private static final int CAP_RADIUS_DP = 12;
    private static final int GLYPH_DP = 18;

    private final AddEntryAdapter.Listener listener;
    private final AddEntryAdapter.Icons icons;
    private final List<DockTable.Cell> cells = new ArrayList<>();
    private float downRawX, downRawY;

    /** The caps' ink; 0 wears the edit sheet's own. */
    private final int inkOverride;
    /** Whether a hold on a cap carries its entry out; a table that cannot carry does not offer the hold. */
    private final boolean carries;

    DockTableAdapter(@NonNull AddEntryAdapter.Listener listener, @NonNull AddEntryAdapter.Icons icons) {
        this(listener, icons, 0);
    }

    /** A table whose caps wear {@code ink} (Quick add's card, on its own surface); 0 wears the sheet's. */
    public DockTableAdapter(@NonNull AddEntryAdapter.Listener listener, @NonNull AddEntryAdapter.Icons icons,
                            int ink) {
        this(listener, icons, ink, true);
    }

    /** As above; {@code carries} false leaves a cap with a tap only (no long-click, for touch or TalkBack). */
    public DockTableAdapter(@NonNull AddEntryAdapter.Listener listener, @NonNull AddEntryAdapter.Icons icons,
                            int ink, boolean carries) {
        this.listener = listener;
        this.icons = icons;
        this.inkOverride = ink;
        this.carries = carries;
    }

    /**
     * The one height of every named cap, dp: a glyph over two lines of the name at {@code fontScale},
     * never less than the base height, so the Actions rows stay even.
     */
    static int namedCapHeightDp(float fontScale) {
        int lines = (int) Math.ceil(NAME_LINES * NAME_SP * Math.max(1f, fontScale) * NAME_LINE_FACTOR);
        return Math.max(NAMED_CAP_HEIGHT_DP, GLYPH_DP + GLYPH_GAP_DP + lines + 2 * NAMED_VERTICAL_PAD_DP);
    }

    public void submit(@NonNull List<DockTable.Cell> next) {
        cells.clear();
        cells.addAll(next);
        notifyDataSetChanged();
    }

    /**
     * The list's side padding for the table: the sheet's inset less a cap's own gap, so a cap's face
     * starts where the search field does.
     */
    static int listSidePx(@NonNull Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        return Math.round((com.termux.app.launcher.widget.WidgetPickerSheetView.SIDE_DP - CAP_GAP_DP) * density);
    }

    /** A header's start padding: its text lands where the search field's text does. */
    private static int headerStartPx(@NonNull Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        return Math.round((com.termux.app.launcher.widget.WidgetPickerSheetView.FIELD_TEXT_INSET_DP
            + CAP_GAP_DP) * density);
    }

    /** Headers run the full width, caps take one column. */
    @NonNull
    public GridLayoutManager.SpanSizeLookup spans(@NonNull GridLayoutManager manager) {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override public int getSpanSize(int position) {
                DockTable.Cell cell = cells.get(position);
                return cell.isHeader() || DockTable.BACK_GROUP.equals(cell.group) ? manager.getSpanCount() : 1;
            }
        };
    }

    @Override
    public int getItemViewType(int position) {
        DockTable.Cell cell = cells.get(position);
        if (cell.isHeader()) return TYPE_HEADER;
        // Every cap of the Actions group is named, glyph or not, so its rows keep one height.
        return DockTable.named(cell.group) ? TYPE_NAMED_CAP : TYPE_CAP;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        if (viewType == TYPE_HEADER) {
            TextView header = new TextView(context);
            header.setSingleLine(true);
            header.setEllipsize(TextUtils.TruncateAt.END);
            header.setTextColor(M3.onSurfaceVariant(context));
            M3.textAppearance(header, com.google.android.material.R.attr.textAppearanceLabelLarge);
            header.setPadding(headerStartPx(context), Math.round(12 * density), 0, Math.round(4 * density));
            header.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            return new HeaderHolder(header);
        }
        FrameLayout cap = new FrameLayout(context);
        cap.setClickable(true);
        cap.setFocusable(true);
        cap.setFocusableInTouchMode(false);
        int gap = Math.round(CAP_GAP_DP * density);
        int ink = inkOverride != 0 ? inkOverride : EditSurfaceLook.ink(context);
        cap.setBackground(EditSurfaceLook.chipBackground(
            EditSurfaceLook.raisedPill(context, false, CAP_RADIUS_DP * density),
            (ink & 0x00FFFFFF) | (0x33 << 24), gap, 0));
        boolean named = viewType == TYPE_NAMED_CAP;
        TextView face = new TextView(context);
        if (named) {
            // A long name takes a second line, then ends in an ellipsis.
            face.setSingleLine(false);
            face.setMaxLines(NAME_LINES);
        } else {
            face.setSingleLine(true);
        }
        face.setEllipsize(TextUtils.TruncateAt.END);
        face.setGravity(Gravity.CENTER);
        face.setTextColor(ink);
        face.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, named ? NAME_SP : 14);
        face.setPadding(gap + Math.round(4 * density), 0, gap + Math.round(4 * density), 0);
        int size = Math.round(GLYPH_DP * density);
        ImageView glyph = new ImageView(context);
        glyph.setScaleType(ImageView.ScaleType.FIT_CENTER);
        glyph.setImageTintList(ColorStateList.valueOf(ink));
        if (named) {
            // The glyph and the name as one centred column.
            android.widget.LinearLayout column = new android.widget.LinearLayout(context);
            column.setOrientation(android.widget.LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER);
            android.widget.LinearLayout.LayoutParams glyphParams =
                new android.widget.LinearLayout.LayoutParams(size, size);
            glyphParams.gravity = Gravity.CENTER_HORIZONTAL;
            glyphParams.bottomMargin = Math.round(GLYPH_GAP_DP * density);
            column.addView(glyph, glyphParams);
            column.addView(face, new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            cap.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            cap.addView(face, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
            cap.addView(glyph, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        }
        cap.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            Math.round((named ? namedCapHeightDp(context.getResources().getConfiguration().fontScale)
                : CAP_HEIGHT_DP) * density)));
        cap.setTag(named);
        return new CapHolder(cap, face, glyph);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        DockTable.Cell cell = cells.get(position);
        if (holder instanceof HeaderHolder) {
            ((TextView) holder.itemView).setText(groupName(holder.itemView.getContext(), cell.group));
            return;
        }
        CapHolder cap = (CapHolder) holder;
        AddItem item = cell.item;
        if (item == null) return;
        Drawable glyph = icons.iconOf(item);
        cap.glyph.setImageDrawable(glyph);
        cap.glyph.setVisibility(glyph == null ? View.GONE : View.VISIBLE);
        boolean named = Boolean.TRUE.equals(cap.itemView.getTag());
        cap.face.setText(named || glyph == null ? item.label : "");
        cap.itemView.setContentDescription(item.label);
        cap.itemView.setOnClickListener(view -> listener.onPick(item));
        cap.itemView.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downRawX = event.getRawX();
                downRawY = event.getRawY();
            }
            return false;
        });
        if (carries) {
            cap.itemView.setOnLongClickListener(view -> {
                listener.onHold(item, downRawX, downRawY);
                return true;
            });
        } else {
            // Setting a listener, even null, makes the view long-clickable: clear that after.
            cap.itemView.setOnLongClickListener(null);
            cap.itemView.setLongClickable(false);
        }
    }

    @Override
    public int getItemCount() {
        return cells.size();
    }

    /** The header's words for a catalogue group's name (KEYS, MODIFIERS...). */
    static String groupName(@NonNull Context context, String group) {
        if (group == null) return "";
        switch (group) {
            case "ITEMS": return context.getString(R.string.dock_table_items);
            case "MULTIPLEXER": return context.getString(R.string.dock_table_multiplexer);
            case "LAUNCHER": return context.getString(R.string.dock_table_launcher);
            case "TERMINAL": return context.getString(R.string.dock_table_terminal);
            case "EXTRA_KEYS": return context.getString(R.string.dock_table_extra_keys);
            case "MACRO": return context.getString(R.string.dock_table_macro);
            case "MODIFIERS": return context.getString(R.string.add_dock_group_modifiers);
            case "ACTIONS": return context.getString(R.string.add_dock_group_actions);
            case "BLOCKS": return context.getString(R.string.add_dock_group_blocks);
            case "CUSTOM": return context.getString(R.string.add_dock_group_custom);
            default: return context.getString(R.string.add_dock_group_keys);
        }
    }

    private static final class HeaderHolder extends RecyclerView.ViewHolder {
        HeaderHolder(@NonNull View itemView) {
            super(itemView);
        }
    }

    private static final class CapHolder extends RecyclerView.ViewHolder {
        final TextView face;
        final ImageView glyph;

        CapHolder(@NonNull View itemView, @NonNull TextView face, @NonNull ImageView glyph) {
            super(itemView);
            this.face = face;
            this.glyph = glyph;
        }
    }

    /**
     * The table's grid: its columns are as many caps as fit the width, set where the width is
     * known (as it lays out), only when that changes.
     */
    public static final class Grid extends GridLayoutManager {
        private final float density;

        public Grid(@NonNull Context context) {
            super(context, 4);
            density = Math.max(0.1f, context.getResources().getDisplayMetrics().density);
        }

        @Override
        public void onLayoutChildren(RecyclerView.Recycler recycler, RecyclerView.State state) {
            int width = getWidth() - getPaddingLeft() - getPaddingRight();
            if (width > 0) {
                int columns = DockTable.columnsPx(width, DockTable.capPx(density));
                if (columns != getSpanCount()) setSpanCount(columns);
            }
            super.onLayoutChildren(recycler, state);
        }
    }
}
