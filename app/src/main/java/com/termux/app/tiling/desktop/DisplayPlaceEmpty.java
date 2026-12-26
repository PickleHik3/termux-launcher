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
import com.termux.app.launcher.icon.AsyncIconBinder;
import com.termux.app.launcher.icon.LauncherIconStore;
import com.termux.app.x11.X11Apps;

import java.util.ArrayList;
import java.util.List;

/**
 * The Display place while no Linux app shows in it (ADR 0055, spec "The empty place"): one line,
 * "Open a Linux app", and the installed Linux apps as icons, a tap opening that app. Never a blank
 * screen. The apps are the drawer's own entries; a Linux app's artwork lives in the drawer's icon
 * store, not on its entry, so a cell shows what the store holds at once and loads a miss on the
 * icon thread. The cells are built again only when the apps or the icon packs changed.
 */
final class DisplayPlaceEmpty extends FrameLayout {

    private static final float CELL_WIDTH_DP = 84f;
    private static final float ICON_DP = 48f;

    @NonNull private final IconFlow mFlow;
    /** The apps the icons stand for (ids and labels, then the icon packs), as last built; null before the first. */
    @Nullable private List<Object> mShown;
    /** Puts the store's artwork in the cells: held artwork at once, a miss faded in once loaded. */
    @NonNull private final AsyncIconBinder mIcons = new AsyncIconBinder(new AsyncIconBinder.Renderer() {
        @Nullable @Override public Drawable peek(@NonNull LauncherAppEntry entry, int sizePx) {
            LauncherIconStore store = store();
            return store == null ? null : ownCopy(store.peek(entry));
        }

        @Nullable @Override public Drawable render(@NonNull LauncherAppEntry entry, int sizePx) {
            LauncherIconStore store = store();
            return store == null ? null : ownCopy(store.artwork(entry));
        }
    }, AsyncIconBinder.sharedWorker(), AsyncIconBinder.mainThreadExecutor(), () -> 0x33FFFFFF);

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
        // A renamed app, a new icon or a new icon pack builds the cells again.
        List<Object> shown = new ArrayList<>(apps.size() * 2 + 1);
        for (LauncherAppEntry app : apps) {
            shown.add(app.artworkId());
            shown.add(app.label);
        }
        LauncherIconStore store = store();
        shown.add(store == null ? "" : store.iconPackIdentity());
        if (shown.equals(mShown)) return;
        mShown = shown;
        mFlow.removeAllViews();
        for (LauncherAppEntry app : apps) mFlow.addView(cell(app));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mIcons.resumeAll();
    }

    @Override
    protected void onDetachedFromWindow() {
        // Loads still queued for these cells wait until the page is back.
        mIcons.cancelAll();
        super.onDetachedFromWindow();
    }

    /** The drawer's icon store; null before the drawer has started. */
    @Nullable
    private static LauncherIconStore store() {
        LauncherAppDataProvider provider = LauncherAppDataProvider.peekInstance();
        return provider == null ? null : provider.icons();
    }

    /**
     * A drawable of this cell's own for the store's {@code artwork}: the drawer draws the same one,
     * and a copy keeps their bounds apart (it shares the pixels).
     */
    @Nullable
    static Drawable ownCopy(@Nullable Drawable artwork) {
        if (artwork == null || artwork.getConstantState() == null) return artwork;
        return artwork.getConstantState().newDrawable().mutate();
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

    /** One app's cell: its icon over its name; a tap opens it. */
    @NonNull
    View cell(@NonNull LauncherAppEntry app) {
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
        cell.setOnClickListener(v -> LauncherAppLauncher.launchEntryCounted(v.getContext(), app));

        ImageView icon = new ImageView(context);
        int size = Math.round(ICON_DP * density);
        mIcons.bind(icon, app, size, null);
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
