package com.termux.app.launcher.widget;

import android.content.Context;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.launcher.popup.AnchoredMenuGeometry;
import com.termux.app.material.M3;

/**
 * The widget grid's size, as two columns of numbers with a {@code ×} between them, hanging off
 * the tab that opened it. Dragging either column changes the grid straight away, so the widgets
 * reflow under the finger; a tap outside puts the panel away.
 */
public final class WidgetGridSizePopup {

    /** Told the size the wheels now read. */
    public interface Listener {
        void onGridSizeChanged(int columns, int rows);
    }

    /**
     * One wheel: numbers within a policy, or a pick from words. A pick reports its stop's index
     * (0 for the first word), which the caller maps back to what the stop stands for.
     */
    public static final class WheelSpec {
        @NonNull final GridSizeWheelPolicy policy;
        final int value;
        @androidx.annotation.Nullable final String[] labels;

        private WheelSpec(@NonNull GridSizeWheelPolicy policy, int value,
                          @androidx.annotation.Nullable String[] labels) {
            this.policy = policy;
            this.value = value;
            this.labels = labels;
        }

        @NonNull
        public static WheelSpec numbers(@NonNull GridSizeWheelPolicy policy, int value) {
            return new WheelSpec(policy, value, null);
        }

        /** A wheel of {@code labels.length} stops, standing on stop {@code index}. */
        @NonNull
        public static WheelSpec choices(@NonNull String[] labels, int index) {
            return new WheelSpec(new GridSizeWheelPolicy(0, Math.max(0, labels.length - 1)),
                index, labels);
        }
    }

    @NonNull private final PopupWindow mPopup;

    private WidgetGridSizePopup(@NonNull PopupWindow popup) {
        mPopup = popup;
    }

    /**
     * Show the panel under {@code tab}, which is where the tab sits in {@code page}'s own
     * coordinates.
     */
    @NonNull
    public static WidgetGridSizePopup show(@NonNull View page, @NonNull RectF tab,
                                           int columns, int rows, @NonNull Listener listener) {
        return show(page, tab, columns, rows, WidgetGridCaps.unbounded(), listener);
    }

    /** As {@link #show}, with the numbers the wall can hold; a larger stored count shows capped. */
    @NonNull
    public static WidgetGridSizePopup show(@NonNull View page, @NonNull RectF tab,
                                           int columns, int rows, @NonNull WidgetGridCaps caps,
                                           @NonNull Listener listener) {
        return show(page, tab, WheelSpec.numbers(GridSizeWheelPolicy.columns(caps), columns),
            WheelSpec.numbers(GridSizeWheelPolicy.rows(caps), rows), listener);
    }

    /**
     * The wheels as the caller describes them; {@code rows} null leaves the rows wheel and the
     * {@code ×} out, and the listener then hears 0 for rows.
     */
    @NonNull
    public static WidgetGridSizePopup show(@NonNull View page, @NonNull RectF tab,
                                           @NonNull WheelSpec columns,
                                           @androidx.annotation.Nullable WheelSpec rows,
                                           @NonNull Listener listener) {
        Context context = page.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int onSurfaceVariant = M3.onSurfaceVariant(context);

        LinearLayout shell = new LinearLayout(context);
        shell.setOrientation(LinearLayout.HORIZONTAL);
        shell.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Math.round(14f * density);
        shell.setPadding(pad, pad, pad, pad);

        GridSizeWheelView columnsWheel = new GridSizeWheelView(context, columns.policy,
            columns.value);
        columnsWheel.setLabels(columns.labels);
        GridSizeWheelView rowsWheel = rows == null ? null
            : new GridSizeWheelView(context, rows.policy, rows.value);
        if (rowsWheel != null) rowsWheel.setLabels(rows.labels);
        GridSizeWheelView.Listener relay = value -> listener.onGridSizeChanged(
            columnsWheel.value(), rowsWheel == null ? 0 : rowsWheel.value());
        columnsWheel.setListener(relay);
        if (rowsWheel != null) rowsWheel.setListener(relay);

        shell.addView(wheelColumn(context, columnsWheel,
            context.getString(R.string.widget_grid_size_columns), onSurfaceVariant, density));
        if (rowsWheel != null) {
            TextView times = new TextView(context);
            times.setText(R.string.widget_grid_size_separator);
            times.setTextColor(onSurfaceVariant);
            M3.textAppearance(times, com.google.android.material.R.attr.textAppearanceTitleMedium);
            times.setTextColor(onSurfaceVariant);
            LinearLayout.LayoutParams timesParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            timesParams.leftMargin = Math.round(6f * density);
            timesParams.rightMargin = Math.round(6f * density);
            // The × belongs beside the numbers, not beside the labels under them.
            timesParams.bottomMargin = Math.round(18f * density);
            timesParams.gravity = Gravity.CENTER_VERTICAL;
            shell.addView(times, timesParams);
            shell.addView(wheelColumn(context, rowsWheel,
                context.getString(R.string.widget_grid_size_rows), onSurfaceVariant, density));
        }

        shell.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int width = shell.getMeasuredWidth();
        int height = shell.getMeasuredHeight();

        PopupWindow popup = new PopupWindow(context);
        popup.setContentView(shell);
        popup.setWidth(width);
        popup.setHeight(height);
        popup.setFocusable(false);
        popup.setTouchable(true);
        popup.setOutsideTouchable(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED);
        M3.styleMenuPopup(context, popup);

        int[] pageOnScreen = new int[2];
        page.getLocationOnScreen(pageOnScreen);
        // Hanging from the tab's own edge: right-aligned under it, and never off the page. An
        // anchor in the page's lower half (the edit bar's grid chip) has the panel stand above it.
        int x = clamp(Math.round(pageOnScreen[0] + tab.right) - width, pageOnScreen[0],
            Math.max(pageOnScreen[0], pageOnScreen[0] + page.getWidth() - width));
        boolean above = tab.centerY() > page.getHeight() / 2f;
        int gap = Math.round(4f * density);
        int y = clamp(above ? Math.round(pageOnScreen[1] + tab.top) - gap - height
                : Math.round(pageOnScreen[1] + tab.bottom) + gap, pageOnScreen[1],
            Math.max(pageOnScreen[1], pageOnScreen[1] + page.getHeight() - height));
        // showAtLocation wants the parent window's coordinates, not the screen's (split screen).
        int[] windowOrigin = new int[2];
        page.getRootView().getLocationOnScreen(windowOrigin);
        popup.showAtLocation(page, Gravity.TOP | Gravity.LEFT,
            AnchoredMenuGeometry.toWindowX(x, windowOrigin[0]),
            AnchoredMenuGeometry.toWindowY(y, windowOrigin[1]));

        return new WidgetGridSizePopup(popup);
    }

    /** One wheel with its label under it. */
    @NonNull
    private static View wheelColumn(@NonNull Context context, @NonNull GridSizeWheelView wheel,
                                    @NonNull String label, int labelColor, float density) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        wheel.setContentDescription(label + " " + wheel.valueText());
        column.addView(wheel, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView caption = new TextView(context);
        caption.setText(label);
        caption.setTextColor(labelColor);
        M3.textAppearance(caption, com.google.android.material.R.attr.textAppearanceLabelMedium);
        caption.setTextColor(labelColor);
        caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        captionParams.topMargin = Math.round(4f * density);
        column.addView(caption, captionParams);
        return column;
    }

    public boolean isShowing() {
        return mPopup.isShowing();
    }

    /** The panel itself: its two wheels and their labels. */
    @NonNull
    View content() {
        return mPopup.getContentView();
    }

    public void dismiss() {
        if (mPopup.isShowing()) mPopup.dismiss();
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
