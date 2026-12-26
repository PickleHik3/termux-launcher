package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.view.LayoutInflater;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.termux.R;
import com.termux.app.chrome.scene.WallpaperMotion;

/**
 * The Video half of the wallpaper picker: Choose video or GIF, one line about the file in use,
 * the frame rate (15, 30 or 60), and Back to photo while a motion is in use. The host imports the
 * file and sets it ({@link Actions#onChoose}). A host that sizes the page to its content reads
 * {@link #contentHeightPx} and hears {@link #setContentChangedListener} when a line shows or goes.
 */
public final class VideoPage {

    /** What the page asks of its host; on the main thread. */
    public interface Actions {
        /** Choose video or GIF. */
        void onChoose();

        void onBackToPhoto();

        /** The frame rate knob moved. */
        void onRate(int hz);
    }

    private final View mRoot;
    private final ScrollView mScroll;
    private final TextView mHint;
    private final MaterialButtonToggleGroup mRate;
    private final MaterialButton mChoose;
    private final MaterialButton mBack;
    private final LinearProgressIndicator mProgress;
    private final TextView mProgressLabel;
    private final TextView mRateNote;
    /** Per rate pill: the clip can play at it; all true until the clip's state is read. */
    private final boolean[] mAvailable = {true, true, true};
    private final VideoProgressLogic mLogic = new VideoProgressLogic();
    private boolean mBinding;
    @Nullable private Runnable mContentChanged;

    public VideoPage(@NonNull Context context, @NonNull Actions actions) {
        mRoot = LayoutInflater.from(context).inflate(R.layout.video_page, null, false);
        mScroll = mRoot.findViewById(R.id.video_scroll);
        mHint = mRoot.findViewById(R.id.video_hint);
        mChoose = mRoot.findViewById(R.id.video_choose);
        mBack = mRoot.findViewById(R.id.video_back_to_photo);
        mProgress = mRoot.findViewById(R.id.video_progress);
        mProgressLabel = mRoot.findViewById(R.id.video_progress_label);
        mRateNote = mRoot.findViewById(R.id.video_rate_note);

        View rateRow = mRoot.findViewById(R.id.video_knob_rate);
        ((TextView) rateRow.findViewById(android.R.id.title)).setText(R.string.live_knob_frame_rate);
        rateRow.findViewById(android.R.id.summary).setVisibility(View.GONE);
        mRate = rateRow.findViewById(R.id.segmented_pill_track);
        MaterialButton b15 = rateRow.findViewById(R.id.segmented_pill_default);
        MaterialButton b30 = rateRow.findViewById(R.id.segmented_pill_capsule);
        MaterialButton b60 = rateRow.findViewById(R.id.segmented_pill_third);
        b15.setText(R.string.live_rate_15);
        b30.setText(R.string.live_rate_30);
        b60.setText(R.string.live_rate_60);
        b60.setVisibility(View.VISIBLE);
        b15.setTag(15);
        b30.setTag(30);
        b60.setTag(60);
        mRate.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (mBinding || !isChecked) return;
            View b = group.findViewById(checkedId);
            if (b != null && b.getTag() instanceof Integer) actions.onRate((Integer) b.getTag());
        });

        mChoose.setOnClickListener(v -> actions.onChoose());
        mBack.setOnClickListener(v -> actions.onBackToPhoto());
    }

    @NonNull
    public View root() {
        return mRoot;
    }

    /** The card's rate chips by {@link #RATES}, once {@link #forCard} made them; null elsewhere. */
    @Nullable private TextView[] mRateChips;
    private static final int[] RATES = {15, 30, 60};

    /**
     * The page as edit mode's Wallpaper card holds it: under the card's own Video tab it needs no
     * heading, its button is the cards', and Frame rate is a row of theirs with the note as its
     * second line.
     */
    void forCard(@NonNull com.termux.app.chrome.wallpaper.CardRows rows) {
        if (mRateChips != null) return;
        Context context = mRoot.getContext();
        mRoot.findViewById(R.id.video_heading).setVisibility(View.GONE);
        com.termux.app.surfaces.EditSurfaceLook.cardButton(mChoose);
        LinearLayout content = (LinearLayout) mScroll.getChildAt(0);
        content.setPadding(0, 0, 0, 0);
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            LinearLayout.LayoutParams at = (LinearLayout.LayoutParams) child.getLayoutParams();
            at.setMarginStart(0);
            at.setMarginEnd(0);
        }
        ((LinearLayout.LayoutParams) mChoose.getLayoutParams()).topMargin =
            Math.round(4 * context.getResources().getDisplayMetrics().density);
        View old = mRoot.findViewById(R.id.video_knob_rate);
        int at = content.indexOfChild(old);
        old.setVisibility(View.GONE);
        LinearLayout group = new LinearLayout(context);
        group.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        rows.single(row);
        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] chips = new TextView[RATES.length];
        int[] names = {R.string.live_rate_15, R.string.live_rate_30, R.string.live_rate_60};
        for (int i = 0; i < RATES.length; i++) {
            View pill = mRate.getChildAt(i);
            chips[i] = rows.chip(context, controls, context.getString(names[i]), v -> mRate.check(pill.getId()));
        }
        rows.choiceRow(context, row, R.string.live_knob_frame_rate, controls);
        content.removeView(mRateNote);
        mRateNote.setPaddingRelative(0, 0, 0,
            Math.round(8 * context.getResources().getDisplayMetrics().density));
        row.addView(mRateNote);
        group.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        rows.dress(group);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = Math.round(8 * context.getResources().getDisplayMetrics().density);
        params.bottomMargin = params.topMargin;
        content.addView(group, at, params);
        mRateChips = chips;
        mRateRows = rows;
        mRate.addOnButtonCheckedListener((g, id, checked) -> showRateChips());
        showRateChips();
    }

    @Nullable private CardRows mRateRows;

    /** The chips as the pills under them stand: the rate in force ringed, one the clip cannot play dimmed. */
    private void showRateChips() {
        TextView[] chips = mRateChips;
        if (chips == null || mRateRows == null) return;
        for (int i = 0; i < chips.length; i++) {
            View pill = mRate.getChildAt(i);
            mRateRows.showChip(chips[i], mRate.getCheckedButtonId() == pill.getId());
            chips[i].setEnabled(pill.isEnabled());
            chips[i].setAlpha(pill.isEnabled() ? 1f : 0.38f);
        }
    }

    /** The page's whole height at {@code widthPx}, measured from what it shows now. */
    public int contentHeightPx(int widthPx) {
        if (widthPx <= 0 || mScroll.getChildCount() == 0) return 0;
        View content = mScroll.getChildAt(0);
        content.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return content.getMeasuredHeight() + mScroll.getPaddingTop() + mScroll.getPaddingBottom();
    }

    /** Runs when a line showed or went, so {@link #contentHeightPx} may have changed; null stops it. */
    public void setContentChangedListener(@Nullable Runnable listener) {
        mContentChanged = listener;
    }

    private void contentChanged() {
        Runnable changed = mContentChanged;
        if (changed != null) changed.run();
    }

    /** Checks the pill for rateHz (the draw rate in use) without telling the host. */
    public void selectRate(int rateHz) {
        mBinding = true;
        try {
            for (int i = 0; i < mRate.getChildCount(); i++) {
                View b = mRate.getChildAt(i);
                if (b.getTag() instanceof Integer && (Integer) b.getTag() == rateHz) mRate.check(b.getId());
            }
        } finally {
            mBinding = false;
        }
    }

    /** Disables the rates above the clip's own and says why in one line; null state clears both. */
    public void setClip(@Nullable com.termux.app.chrome.scene.VideoVariants.State state) {
        float fps = state == null ? 0f : state.fps;
        boolean[] on = state == null ? new boolean[] {true, true, true} : VideoRateLogic.enabled(fps);
        System.arraycopy(on, 0, mAvailable, 0, mAvailable.length);
        boolean reason = state != null && VideoRateLogic.showsReason(fps);
        mRateNote.setText(reason ? mRoot.getContext().getString(R.string.video_rate_reason,
            VideoRateLogic.clipFps(fps)) : "");
        mRateNote.setVisibility(reason ? View.VISIBLE : View.GONE);
        render();
        contentChanged();
    }

    /** A version for hz is being made from the stored clip; the rate pills stay usable. */
    public void startPreparing(int hz) {
        mLogic.startPreparing(hz);
        render();
    }

    /** The version ended (made, failed or replaced); the host then sets the hint. */
    public void endPreparing() {
        mLogic.finish(true);
        render();
    }

    /** An import began for a video (rateHz) or a GIF (0); sets the bar's wording. */
    public void setImportRate(int rateHz) {
        mLogic.setImportRate(rateHz);
        render();
    }

    /** Opens the page with the rate set and Back to photo only while a motion is in use. */
    public void show(@NonNull WallpaperMotion stored, int rateHz) {
        mBinding = true;
        try {
            for (int i = 0; i < mRate.getChildCount(); i++) {
                View b = mRate.getChildAt(i);
                if (b.getTag() instanceof Integer && (Integer) b.getTag() == rateHz) mRate.check(b.getId());
            }
            mBack.setVisibility(LiveSceneLogic.showsBackToPhoto(stored) ? View.VISIBLE : View.GONE);
            mScroll.scrollTo(0, 0);
        } finally {
            mBinding = false;
        }
        setBusy(false);
        contentChanged();
    }

    /** One line about the file (or what went wrong) under the button; null or empty hides it. */
    public void setHint(@Nullable String text) {
        boolean any = text != null && !text.isEmpty();
        mHint.setText(any ? text : "");
        mHint.setVisibility(any ? View.VISIBLE : View.GONE);
        contentChanged();
    }

    public void setBackToPhotoVisible(boolean visible) {
        mBack.setVisibility(visible ? View.VISIBLE : View.GONE);
        contentChanged();
    }

    /** The host is setting the wallpaper: the buttons wait and the bar shows "Setting wallpaper…". */
    public void setBusy(boolean busy) {
        if (busy) mLogic.startApplying();
        else mLogic.finish(true);
        render();
    }

    /** An import began: indeterminate "Copying…" until the first progress arrives. */
    public void startImport() {
        mLogic.start();
        render();
    }

    /** A conversion fraction (0 to 1) from the import; main thread. */
    public void onImportProgress(float fraction) {
        if (mLogic.onProgress(fraction, SystemClock.uptimeMillis())) render();
    }

    /** The import ended; the host then sets the hint. */
    public void endImport() {
        mLogic.finish(true);
        render();
    }

    private void render() {
        boolean busy = mLogic.busy();
        // The bar and its label show and go with the work: the page's height changes with them.
        boolean resized = (mProgressLabel.getVisibility() == View.VISIBLE) != busy;
        mProgress.setVisibility(busy ? View.VISIBLE : View.GONE);
        mProgressLabel.setVisibility(busy ? View.VISIBLE : View.GONE);
        if (busy) {
            if (mLogic.indeterminate()) {
                mProgress.setIndeterminate(true);
            } else {
                if (mProgress.isIndeterminate()) {
                    mProgress.setVisibility(View.INVISIBLE);
                    mProgress.setIndeterminate(false);
                    mProgress.setVisibility(View.VISIBLE);
                }
                mProgress.setProgressCompat(mLogic.percent(), false);
            }
            mProgressLabel.setText(mLogic.label(mRoot.getContext().getString(R.string.video_copying),
                mRoot.getContext().getString(R.string.video_converting),
                mRoot.getContext().getString(R.string.video_applying),
                mRoot.getContext().getString(R.string.video_preparing)));
        }
        mChoose.setEnabled(!busy);
        mBack.setEnabled(!busy);
        boolean rates = !busy || mLogic.preparing();
        mRate.setEnabled(rates);
        for (int i = 0; i < mRate.getChildCount(); i++) {
            View b = mRate.getChildAt(i);
            int idx = b.getTag() instanceof Integer
                ? com.termux.app.chrome.scene.VideoVariantRules.rateIndex((Integer) b.getTag()) : -1;
            b.setEnabled(rates && (idx < 0 || mAvailable[idx]));
        }
        showRateChips();
        if (resized) contentChanged();
    }

    // --- tests ---

    @NonNull
    View chooseButton() {
        return mChoose;
    }

    @NonNull
    View backToPhotoButton() {
        return mBack;
    }

    @NonNull
    TextView hintLine() {
        return mHint;
    }
}
