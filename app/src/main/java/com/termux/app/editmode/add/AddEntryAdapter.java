package com.termux.app.editmode.add;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.app.material.M3;
import com.termux.app.things.AddItem;

import java.util.ArrayList;
import java.util.List;

/**
 * The Add sheet's rows for everything that is not a widget: one line each, an icon where the
 * source has one. A tap picks; a hold carries the entry out of the sheet to the place under the
 * finger (the Dock, Home), where the listener lets it.
 */
public final class AddEntryAdapter extends RecyclerView.Adapter<AddEntryAdapter.Holder> {

    public interface Listener {
        void onPick(@NonNull AddItem item);

        /** A hold on the row, the finger at ({@code rawX}, {@code rawY}) on screen. */
        void onHold(@NonNull AddItem item, float rawX, float rawY);
    }

    public interface Icons {
        @Nullable Drawable iconOf(@NonNull AddItem item);
    }

    private final Listener listener;
    private final Icons icons;
    private final List<AddItem> rows = new ArrayList<>();
    /** Where the finger last went down on a row, on screen: a hold starts the carry there. */
    private float downRawX, downRawY;

    AddEntryAdapter(@NonNull Listener listener, @NonNull Icons icons) {
        this.listener = listener;
        this.icons = icons;
    }

    /** A row bound again for this alone keeps everything but its ink. */
    private static final Object INK = new Object();
    /** What the names are written in; 0 for the theme's own. */
    @androidx.annotation.ColorInt private int ink;

    /** The names' ink on the sheet's glass. */
    void setInk(@androidx.annotation.ColorInt int names) {
        if (names == ink) return;
        ink = names;
        notifyItemRangeChanged(0, rows.size(), INK);
    }

    void submit(@NonNull List<AddItem> items) {
        rows.clear();
        rows.addAll(items);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Math.round(16 * density);
        row.setPadding(pad, 0, pad, 0);
        row.setMinimumHeight(Math.round(48 * density));
        row.setClickable(true);
        row.setFocusable(true);
        row.setFocusableInTouchMode(false);
        ImageView icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int size = Math.round(32 * density);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(size, size);
        iconParams.setMarginEnd(Math.round(12 * density));
        row.addView(icon, iconParams);
        TextView label = new TextView(context);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        M3.textAppearance(label, com.google.android.material.R.attr.textAppearanceBodyLarge);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        return new Holder(row, icon, label);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position, @NonNull List<Object> payloads) {
        if (payloads.isEmpty()) onBindViewHolder(holder, position);
        else ink(holder);
    }

    private void ink(@NonNull Holder holder) {
        holder.label.setTextColor(ink == 0 ? M3.onSurface(holder.label.getContext()) : ink);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        AddItem item = rows.get(position);
        ink(holder);
        holder.label.setText(item.label);
        Drawable drawable = icons.iconOf(item);
        holder.icon.setImageDrawable(drawable);
        holder.icon.setVisibility(drawable == null ? View.GONE : View.VISIBLE);
        holder.itemView.setContentDescription(item.label);
        holder.itemView.setOnClickListener(view -> listener.onPick(item));
        holder.itemView.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                downRawX = event.getRawX();
                downRawY = event.getRawY();
            }
            return false;
        });
        holder.itemView.setOnLongClickListener(view -> {
            listener.onHold(item, downRawX, downRawY);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView label;

        Holder(@NonNull View itemView, @NonNull ImageView icon, @NonNull TextView label) {
            super(itemView);
            this.icon = icon;
            this.label = label;
        }
    }
}
