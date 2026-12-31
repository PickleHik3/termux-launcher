package com.termux.app.assistant;

import android.content.Context;
import android.os.Bundle;
import android.view.ActionMode;
import android.view.HapticFeedbackConstants;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.util.List;

/**
 * An answer's bubble: its words. Held anywhere it says which of its blocks was held. To select some of the words they
 * become one text in the same place, for as long as that takes.
 */
final class AssistantAnswerBubble extends FrameLayout {

    interface Touched {
        /** Held at a point of its own px, on {@code block}. */
        void held(int block, float x, float y);

        /** What was selected in it is to be asked about. */
        void ask(@NonNull String words);
    }

    /** How long a selection that is made anew, as by Select all, has no toolbar. */
    private static final long ANEW_MS = 300L;

    final LinearLayout column;
    private final Touched touched;
    private final int slop;
    private final Runnable hold = this::hold;
    private float downX, downY;
    private boolean isHeld;
    /** What the user selects in, in {@link #column}'s place; null at all other times. */
    @Nullable private TextView selects;
    @Nullable private ActionMode selection;
    private final Runnable selected = () -> {
        if (selection == null) stopSelecting();
    };
    AssistantAnswerBubble(@NonNull Context context, @NonNull Touched touched) {
        super(context);
        this.touched = touched;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        int side = AssistantUi.dp(context, AssistantThreadAdapter.WORDS_SIDE_DP), over = AssistantUi.dp(context, AssistantThreadAdapter.WORDS_OVER_DP);
        column.setPadding(side, over, side, over);
        addView(column, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(plain ? widthSpec : AssistantThreadAdapter.bubbleWidth(this, widthSpec), heightSpec);
    }

    private boolean plain;

    /** Its words stand with no bubble round them, as wide as the thread. */
    void setPlain(boolean plain) {
        if (this.plain == plain) return;
        this.plain = plain;
        int side = plain ? 0 : AssistantUi.dp(this, AssistantThreadAdapter.WORDS_SIDE_DP), over = plain ? 0 : AssistantUi.dp(this, AssistantThreadAdapter.WORDS_OVER_DP);
        column.setPadding(side, over, side, over);
        requestLayout();
    }

    // ------------------------------------------------------------------------------ held

    /** Its words are links and code with touches of their own, so a hold is seen here, over all of them alike. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        watch(e);
        return isHeld;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // Where nothing in it takes the touch it comes here, seen above already.
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN) watch(e);
        return true;
    }

    private void watch(@NonNull MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                isHeld = false;
                downX = e.getX();
                downY = e.getY();
                removeCallbacks(hold);
                // The words are selected by holding them then.
                if (selects == null) postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(e.getX() - downX, e.getY() - downY) > slop) removeCallbacks(hold);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(hold);
                break;
            default:
        }
    }

    /** Code that scrolls sideways took the touch. */
    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallow) {
        if (disallow) removeCallbacks(hold);
        super.requestDisallowInterceptTouchEvent(disallow);
    }

    private void hold() {
        isHeld = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        touched.held(blockAt(downY), downX, downY);
    }

    /** The block at {@code y}, or the nearest; -1 where it has none. */
    private int blockAt(float y) {
        int at = -1;
        for (int i = 0; i < column.getChildCount() && (at < 0 || column.getChildAt(i).getTop() <= y); i++) at = i;
        return at;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(hold);
        stopSelecting();
    }

    // ------------------------------------------------------------------------------ selecting

    /** Lets the user select in {@code blocks}, which it shows, from {@code held} on, or from all of them for -1. */
    void select(@NonNull List<AssistantMarkdown.Block> blocks, int held, @NonNull AssistantUi.Palette p) {
        stopSelecting();
        int[] starts = new int[blocks.size() + 1];
        CharSequence all = AssistantMarkdownViews.whole(getContext(), blocks, p, starts);
        TextView text = AssistantUi.text(getContext());
        AssistantUi.body(text, p.onSurface);
        text.setPadding(column.getPaddingLeft(), column.getPaddingTop(), column.getPaddingRight(), column.getPaddingBottom());
        text.setText(all, TextView.BufferType.SPANNABLE);
        text.setTextIsSelectable(true);
        text.setHighlightColor(androidx.core.graphics.ColorUtils.setAlphaComponent(p.primary, 90));
        text.setDefaultFocusHighlightEnabled(false);
        text.setCustomSelectionActionModeCallback(new ActionMode.Callback() {
            @Override public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                selection = mode;
                menu.add(Menu.NONE, R.id.assistant_ask_about, 1, R.string.assistant_ask_about).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM);
                return true;
            }

            @Override public boolean onPrepareActionMode(ActionMode mode, Menu menu) { return false; }

            @Override public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                if (item.getItemId() != R.id.assistant_ask_about) return false;
                int from = Math.max(0, Math.min(text.getSelectionStart(), text.getSelectionEnd())), to = Math.max(text.getSelectionStart(), text.getSelectionEnd());
                String words = to > from ? text.getText().subSequence(from, to).toString() : "";
                stopSelecting();
                if (!words.trim().isEmpty()) touched.ask(words);
                return true;
            }

            @Override public void onDestroyActionMode(ActionMode mode) {
                selection = null;
                removeCallbacks(selected);
                postDelayed(selected, ANEW_MS);
            }
        });
        selects = text;
        column.setVisibility(GONE);
        addView(text, 0, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int from = held < 0 || held >= blocks.size() ? 0 : starts[held], to = held < 0 || held >= blocks.size() ? all.length() : starts[held + 1];
        while (to > from && Character.isWhitespace(all.charAt(to - 1))) to--;
        Bundle range = new Bundle();
        range.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, from);
        range.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, to);
        // Once it is laid out: its handles stand at its words.
        post(() -> {
            if (selects != text) return;
            text.requestFocus();
            // The one way to have a selection of its own, with its handles and its toolbar, that is not made by a finger.
            if (!text.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, range)) stopSelecting();
        });
    }

    boolean isSelecting() {
        return selects != null;
    }

    void stopSelecting() {
        removeCallbacks(selected);
        TextView text = selects;
        if (text == null) return;
        selects = null;
        ActionMode open = selection;
        selection = null;
        if (open != null) open.finish();
        text.setCustomSelectionActionModeCallback(null);
        removeView(text);
        column.setVisibility(VISIBLE);
    }
}
