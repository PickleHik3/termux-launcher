package com.termux.app.assistant;

import android.content.Context;
import android.os.Bundle;
import android.text.Layout;
import android.view.ActionMode;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.util.List;

/**
 * An answer's bubble: its words, and its end ({@link #end}: how long it took, Copy, and its menu), which stands beside
 * the last of them where that line has the room, else on a line of its own (ADR 0092 §1). Held anywhere it says which of
 * its blocks was held. To select some of the words they become one text in the same place, for as long as that takes.
 */
final class AssistantAnswerBubble extends ViewGroup {

    interface Touched {
        /** Held at a point of its own px, on {@code block}. */
        void held(int block, float x, float y);

        /** What was selected in it is to be asked about. */
        void ask(@NonNull String words);
    }

    /** Between the last word and what stands beside it, and what is under the words of what stands on a line of its own, dp. */
    private static final int BESIDE_DP = 10;
    private static final int HIGH_DP = 44, WIDE_DP = 38;
    /** Where the middle of a line is over its foot, in the size of its letters. */
    private static final float MIDDLE = .36f;
    /** How long a selection that is made anew, as by Select all, has no toolbar. */
    private static final long ANEW_MS = 300L;

    /** What it made stands this far from the bubble's edges, and from its words where nothing else is between, dp. */
    private static final int MADE_SIDE_DP = 8, MADE_OVER_DP = 2;

    final LinearLayout column, end;
    final AssistantFilesView made;
    final TextView took;
    final ImageButton copy, more;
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
    /** Where {@link #end} stands: beside the words, with its middle there, or from there down. */
    private boolean beside;
    private int endAt;
    private int madeAt;

    AssistantAnswerBubble(@NonNull Context context, @NonNull Touched touched, @NonNull AssistantFilesView made) {
        super(context);
        this.made = made;
        this.touched = touched;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        int side = AssistantUi.dp(context, AssistantThreadAdapter.WORDS_SIDE_DP), over = AssistantUi.dp(context, AssistantThreadAdapter.WORDS_OVER_DP);
        column.setPadding(side, over, side, over);
        addView(column);
        end = new LinearLayout(context);
        end.setGravity(Gravity.CENTER_VERTICAL);
        took = AssistantUi.text(context);
        took.setSingleLine(true);
        took.setPaddingRelative(side, 0, 0, 0);
        end.addView(took, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        copy = AssistantUi.iconButton(context, R.drawable.ic_assistant_copy, R.string.assistant_copy, 0, 18f, WIDE_DP);
        more = AssistantUi.iconButton(context, R.drawable.ic_assistant_more, R.string.assistant_answer_actions, 0, 18f, WIDE_DP);
        end.addView(copy, new LinearLayout.LayoutParams(AssistantUi.dp(context, WIDE_DP), AssistantUi.dp(context, HIGH_DP)));
        end.addView(more, new LinearLayout.LayoutParams(AssistantUi.dp(context, WIDE_DP), AssistantUi.dp(context, HIGH_DP)));
        addView(end);
        addView(made);
    }

    // ------------------------------------------------------------------------------ layout

    @NonNull
    private View words() {
        return selects != null ? selects : column;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        boolean bounded = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED;
        int most = bounded ? MeasureSpec.getSize(widthSpec) : (1 << 24) - 1, free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int atMost = MeasureSpec.makeMeasureSpec(most, bounded ? MeasureSpec.AT_MOST : MeasureSpec.UNSPECIFIED);
        View words = words();
        boolean says = words.getVisibility() != GONE, ends = end.getVisibility() != GONE;
        int wide = 0, high = 0;
        if (says) {
            words.measure(atMost, free);
            wide = words.getMeasuredWidth();
            high = words.getMeasuredHeight();
        }
        beside = false;
        if (ends) {
            end.measure(atMost, free);
            int needs = says ? besideLast(most) : 0;
            if (needs > 0) {
                beside = true;
                wide = Math.max(wide, needs);
            } else {
                // Its icons have room of their own over them, which is the room under the words.
                endAt = says ? high - words.getPaddingBottom() : 0;
                high = endAt + end.getMeasuredHeight();
                wide = Math.max(wide, end.getMeasuredWidth());
            }
        }
        if (made.getVisibility() != GONE) {
            // Names have as much room as there is.
            if (bounded) wide = most;
            int side = AssistantUi.dp(this, MADE_SIDE_DP);
            made.measure(MeasureSpec.makeMeasureSpec(wide - 2 * side, bounded ? MeasureSpec.EXACTLY : MeasureSpec.UNSPECIFIED), free);
            madeAt = high + (ends && !beside ? 0 : AssistantUi.dp(this, MADE_OVER_DP));
            high = madeAt + made.getMeasuredHeight() + side;
            wide = Math.max(wide, made.getMeasuredWidth() + 2 * side);
        }
        if (says && wide != words.getMeasuredWidth()) words.measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), free);
        setMeasuredDimension(wide, high);
    }

    /** How wide this is with the end beside the last line, whose middle {@link #endAt} is then; 0 where that line has no room for it. */
    private int besideLast(int most) {
        View words = words(), last = words;
        int start = 0, top = 0;
        if (words == column) {
            last = column.getChildAt(column.getChildCount() - 1);
            if (last == null) return 0;
            LinearLayout.LayoutParams at = (LinearLayout.LayoutParams) last.getLayoutParams();
            start = column.getPaddingStart() + at.getMarginStart();
            top = column.getMeasuredHeight() - column.getPaddingBottom() - at.bottomMargin - last.getMeasuredHeight();
            if (AssistantMarkdownViews.isListItem(last)) {
                View text = ((ViewGroup) last).getChildAt(1), marker = ((ViewGroup) last).getChildAt(0);
                start += last.getPaddingStart() + marker.getMeasuredWidth() + ((MarginLayoutParams) text.getLayoutParams()).getMarginStart();
                last = text;
            }
        }
        if (!(last instanceof TextView)) return 0;
        TextView text = (TextView) last;
        Layout lines = text.getLayout();
        if (lines == null || lines.getLineCount() == 0) return 0;
        int line = lines.getLineCount() - 1;
        // Words that run the other way end where the room would be.
        if (lines.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT != (getLayoutDirection() == LAYOUT_DIRECTION_RTL)) return 0;
        endAt = top + text.getTotalPaddingTop() + lines.getLineBaseline(line) - Math.round(MIDDLE * text.getTextSize());
        int needs = start + text.getTotalPaddingStart() + (int) Math.ceil(lines.getLineMax(line)) + AssistantUi.dp(this, BESIDE_DP)
            // Beside words it has their gap, not its own room at the start.
            - (took.getVisibility() == VISIBLE ? took.getPaddingStart() : 0) + end.getMeasuredWidth();
        return needs <= most ? needs : 0;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        View words = words();
        if (words.getVisibility() != GONE) words.layout(0, 0, r - l, words.getMeasuredHeight());
        int side = AssistantUi.dp(this, MADE_SIDE_DP);
        if (made.getVisibility() != GONE) made.layout(side, madeAt, side + made.getMeasuredWidth(), madeAt + made.getMeasuredHeight());
        if (end.getVisibility() == GONE) return;
        int wide = end.getMeasuredWidth(), high = end.getMeasuredHeight();
        int left = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? 0 : r - l - wide, top = beside ? endAt - high / 2 : endAt;
        end.layout(left, top, left + wide, top + high);
    }

    @androidx.annotation.VisibleForTesting
    boolean endsBeside() { return beside; }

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
        if (made.getVisibility() != GONE && y >= madeAt) return at;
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
        addView(text, 0);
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
