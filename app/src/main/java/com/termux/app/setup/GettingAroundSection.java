package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Getting around: demos of how to move about, in rows that open one at a time. Nothing is asked
 * of the user. A clip plays only while its row is open, one at a time; a row without a clip in
 * this build shows its lines alone.
 */
final class GettingAroundSection implements SetupSection {

    /** The rows currently built, so every clip can be stopped when the step goes. */
    private final List<RowView> mRows = new ArrayList<>();
    @Nullable private FlowRows.Group mGroup;

    @Override
    public int nameRes() {
        return R.string.first_launch_getting_around_name;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        stopAll();
        mRows.clear();
        FlowRows.Group group = new FlowRows.Group();
        mGroup = group;
        LinearLayout page = FlowRows.page(context);
        FlowRows.heading(page, R.string.first_launch_getting_around_name, 0);
        FlowRows.Row first = null;
        for (GettingAroundRows.Section section : GettingAroundRows.forLayout(state.useAs())) {
            LinearLayout container = FlowRows.section(page, section.name);
            for (GettingAroundRows.Row spec : section.rows) {
                RowView view = new RowView(context, spec);
                FlowRows.Row row = FlowRows.row(container, spec.title, spec.line);
                view.attach(row, group);
                mRows.add(view);
                if (first == null) first = row;
            }
        }
        FlowRows.body(page, context.getString(R.string.fl_around_foot), 18);
        if (first != null) group.openFirst(first);
        return page;
    }

    @Override
    public void onHidden() {
        stopAll();
    }

    private void stopAll() {
        if (mGroup != null) mGroup.closeAll();
        for (RowView row : mRows) row.release();
    }

    /** One row's inside: pills, the one clip alive, and the lines of the clip shown. */
    private static final class RowView {
        private final Context mContext;
        private final GettingAroundRows.Row mSpec;
        @Nullable private LinearLayout mClipHolder;
        @Nullable private LinearLayout mLines;
        @Nullable private DemoClipView mClip;
        private int mPicked;
        private boolean mOpen;

        RowView(@NonNull Context context, @NonNull GettingAroundRows.Row spec) {
            mContext = context;
            mSpec = spec;
        }

        void attach(@NonNull FlowRows.Row row, @NonNull FlowRows.Group group) {
            List<GettingAroundRows.Clip> available = new ArrayList<>();
            for (GettingAroundRows.Clip clip : mSpec.clips)
                if (DemoClipView.exists(mContext, DemoClipView.DEMOS + clip.name + ".mp4"))
                    available.add(clip);
            boolean pills = available.size() > 1;
            if (pills) {
                CharSequence[] labels = new CharSequence[available.size()];
                for (int i = 0; i < labels.length; i++)
                    labels[i] = mContext.getString(available.get(i).pill);
                row.inside.addView(FlowRows.pills(mContext, labels, 0, index -> {
                    mPicked = index;
                    show(available);
                }), SetupUi.matchWrap(SetupUi.dp(mContext, 2)));
            }
            mClipHolder = new LinearLayout(mContext);
            mClipHolder.setOrientation(LinearLayout.VERTICAL);
            row.inside.addView(mClipHolder, SetupUi.matchWrap(SetupUi.dp(mContext, pills ? 10 : 2)));
            mLines = new LinearLayout(mContext);
            mLines.setOrientation(LinearLayout.VERTICAL);
            row.inside.addView(mLines, SetupUi.matchWrap(0));
            if (available.isEmpty()) {
                // No clip in this build: every line of the row, read as one.
                for (GettingAroundRows.Clip clip : mSpec.clips) addLines(clip, 8);
            }
            row.expandable(group, () -> {
                // The pills keep their pick while the row is closed, so the clip does too.
                mOpen = true;
                show(available);
            }, () -> {
                mOpen = false;
                release();
            });
        }

        private void show(@NonNull List<GettingAroundRows.Clip> available) {
            if (!mOpen || mClipHolder == null || mLines == null || available.isEmpty()) return;
            release();
            GettingAroundRows.Clip clip = available.get(Math.min(mPicked, available.size() - 1));
            mClip = FlowRows.demo(mClipHolder, clip.name);
            if (mClip != null) mClip.start();
            mLines.removeAllViews();
            addLines(clip, 0);
        }

        private void addLines(@NonNull GettingAroundRows.Clip clip, int firstTopDp) {
            if (mLines == null) return;
            boolean first = true;
            for (int line : clip.lines) {
                FlowRows.body(mLines, mContext.getString(line),
                    first && mLines.getChildCount() == 0 ? firstTopDp : 6);
                first = false;
            }
        }

        /** Stops the clip and gives the decoder back. */
        void release() {
            DemoClipView clip = mClip;
            mClip = null;
            if (clip != null) clip.stop();
            if (mClipHolder != null) mClipHolder.removeAllViews();
        }
    }
}
