package com.termux.app.tiling.desktop;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.LauncherAppLauncher;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.x11.X11Apps;

import java.util.ArrayList;
import java.util.List;

/**
 * The Display place while no Linux app shows in it (ADR 0055, spec "The empty place"): one line,
 * "Open a Linux app", and the installed Linux apps as icons, a tap opening that app. Never a blank
 * screen. The apps are the drawer's own entries and icons; the icons are built again only when the
 * list of apps changed.
 */
final class DisplayPlaceEmpty extends FrameLayout {

    private static final float CELL_WIDTH_DP = 84f;
    private static final float ICON_DP = 48f;

    @NonNull private final IconFlow mFlow;
    /** The apps the icons stand for (id, label and icon), as last built; null before the first. */
    @Nullable private List<Object> mShown;

    DisplayPlaceEmpty(@NonNull Context context) {
        super(context);
        float density = getResources().getDisplayMetrics().density;
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Math.round(24f * density);
        column.setPadding(pad, pad, pad, pad);

        TextView line = new TextView(context);
        line.setText(R.string.display_place_empty);
        line.setTextColor(Color.WHITE);
        line.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        line.setGravity(Gravity.CENTER);
        line.setShadowLayer(4f * density, 0f, 0f, 0x99000000);
        column.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));

        mFlow = new IconFlow(context, Math.round(CELL_WIDTH_DP * density));
        LinearLayout.LayoutParams flowParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flowParams.topMargin = Math.round(16f * density);
        column.addView(mFlow, flowParams);

        // Only the line and the icons take touches: the page's empty room stays the page's (edit
        // mode's wallpaper tap, the stack's swipes). It scrolls when the apps outgrow the page.
        ScrollView scroller = new ScrollView(context);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setOverScrollMode(OVER_SCROLL_NEVER);
        scroller.addView(column, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(scroller, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
    }

    /** Reads the installed Linux apps again; the icons are built anew only when they changed. */
    void refresh() {
        List<LauncherAppEntry> apps = linuxApps();
        // An icon pack or a renamed app is a new entry: the icons follow it.
        List<Object> shown = new ArrayList<>(apps.size() * 3);
        for (LauncherAppEntry app : apps) {
            shown.add(app.stableIdLower);
            shown.add(app.label);
            shown.add(System.identityHashCode(app.icon));
        }
        if (shown.equals(mShown)) return;
        mShown = shown;
        mFlow.removeAllViews();
        for (LauncherAppEntry app : apps) mFlow.addView(cell(app));
    }

    /** The drawer's Linux apps, as it lists them; none before the drawer has read its apps. */
    @NonNull
    private static List<LauncherAppEntry> linuxApps() {
        LauncherAppDataProvider provider = LauncherAppDataProvider.peekInstance();
        List<LauncherAppEntry> apps = new ArrayList<>();
        if (provider == null) return apps;
        for (LauncherAppEntry entry : provider.getAllApps()) {
            if (entry != null && X11Apps.isLinuxApp(entry.appRef)) apps.add(entry);
        }
        return apps;
    }

    @NonNull
    private View cell(@NonNull LauncherAppEntry app) {
        Context context = getContext();
        float density = getResources().getDisplayMetrics().density;
        LinearLayout cell = new LinearLayout(context);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Math.round(6f * density);
        cell.setPadding(pad, pad, pad, pad);
        cell.setClickable(true);
        cell.setFocusable(true);
        cell.setContentDescription(app.label);
        cell.setOnClickListener(v -> LauncherAppLauncher.launchEntry(v.getContext(), app));

        ImageView icon = new ImageView(context);
        Drawable drawable = app.icon;
        // The drawer draws the same entry: a drawable of its own keeps their bounds apart.
        if (drawable != null && drawable.getConstantState() != null) {
            drawable = drawable.getConstantState().newDrawable(getResources()).mutate();
        }
        if (drawable != null) icon.setImageDrawable(drawable);
        int size = Math.round(ICON_DP * density);
        cell.addView(icon, new LinearLayout.LayoutParams(size, size));

        TextView label = new TextView(context);
        label.setText(app.label);
        label.setTextColor(Color.WHITE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setMinWidth(0);
        label.setShadowLayer(3f * density, 0f, 0f, 0x99000000);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = Math.round(4f * density);
        cell.addView(label, labelParams);
        return cell;
    }

    /** Cells of one width in centred rows, as many to a row as fit. */
    static final class IconFlow extends ViewGroup {

        private final int mCellWidth;

        IconFlow(@NonNull Context context, int cellWidth) {
            super(context);
            mCellWidth = cellWidth;
        }

        /** How many cells of {@code cellWidth} fit in {@code width}: one at least. */
        static int perRow(int width, int cellWidth) {
            return cellWidth <= 0 ? 1 : Math.max(1, width / cellWidth);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int perRow = perRow(width, mCellWidth);
            int cellSpec = MeasureSpec.makeMeasureSpec(mCellWidth, MeasureSpec.EXACTLY);
            int height = 0;
            int rowHeight = 0;
            int count = getChildCount();
            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                child.measure(cellSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                rowHeight = Math.max(rowHeight, child.getMeasuredHeight());
                if (i % perRow == perRow - 1 || i == count - 1) {
                    height += rowHeight;
                    rowHeight = 0;
                }
            }
            setMeasuredDimension(width, resolveSize(height, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int width = r - l;
            int perRow = perRow(width, mCellWidth);
            int count = getChildCount();
            int top = 0;
            for (int start = 0; start < count; start += perRow) {
                int inRow = Math.min(perRow, count - start);
                int left = (width - inRow * mCellWidth) / 2;
                int rowHeight = 0;
                for (int i = start; i < start + inRow; i++) {
                    View child = getChildAt(i);
                    child.layout(left, top, left + mCellWidth, top + child.getMeasuredHeight());
                    left += mCellWidth;
                    rowHeight = Math.max(rowHeight, child.getMeasuredHeight());
                }
                top += rowHeight;
            }
        }
    }
}
