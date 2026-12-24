package com.termux.app.terminal;

import android.content.Context;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;

/**
 * The pieces every {@link TerminalSheetController} card is built from.
 *
 * <p>They live here rather than in each caller because the sheets replaced {@code AlertDialog}, and
 * a dialog gave every prompt the same message block and the same trailing button row for free. Six
 * private copies of that layout would drift apart the first time one of them was tweaked.
 */
public final class TerminalSheetViews {

    /**
     * Heading size, shared by the card's own heading and the heading row. Smaller than a dialog
     * title: a panel on the terminal's foot is competing with the terminal for the same rows.
     */
    public static final float HEADING_TEXT_SIZE_SP = 16f;

    private TerminalSheetViews() {}

    /** A vertical sheet body; the card supplies the inset, so this only stacks. */
    @NonNull
    public static LinearLayout body(@NonNull Context context) {
        LinearLayout frame = new LinearLayout(context);
        frame.setOrientation(LinearLayout.VERTICAL);
        return frame;
    }

    public static void addToFrame(@NonNull LinearLayout frame, @NonNull View child) {
        frame.addView(child, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    public static void addMessage(@NonNull LinearLayout body, @NonNull CharSequence text) {
        Context context = body.getContext();
        int density = Math.round(context.getResources().getDisplayMetrics().density);
        TextView message = new TextView(context);
        message.setText(text);
        message.setTextSize(14f);
        message.setAlpha(0.85f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = 4 * density;
        body.addView(message, params);
    }

    /**
     * One tappable line of a menu sheet. A plain text row rather than a button: these are the
     * {@code PopupMenu} items and the list-dialog items, and four filled buttons in a column read as
     * four decisions.
     *
     * @return the row, for callers that hang a long press off it — the hint picker's copy variant.
     */
    @NonNull
    public static TextView addMenuRow(@NonNull LinearLayout body, @NonNull CharSequence label,
                                      @NonNull Runnable action) {
        Context context = body.getContext();
        int density = Math.round(context.getResources().getDisplayMetrics().density);
        TextView row = new TextView(context);
        row.setText(label);
        row.setTextSize(16f);
        row.setSingleLine(true);
        // A hint or a URL row carries a whole path; without this it is cut mid-glyph at the card
        // edge rather than marked as continuing.
        row.setEllipsize(android.text.TextUtils.TruncateAt.END);
        // A shade under the 48dp target: these menus are strips on the terminal's foot, and four
        // rows at the full height push the transcript they are about off the top of the panel.
        row.setMinHeight(44 * density);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOnClickListener(v -> action.run());
        addToFrame(body, row);
        return row;
    }

    /** Keeps a long list — workspaces, hints, URLs — reachable on a short screen. */
    @NonNull
    public static View wrapScrolling(@NonNull View content) {
        ScrollView scroll = new ScrollView(content.getContext());
        scroll.addView(content, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }
}
