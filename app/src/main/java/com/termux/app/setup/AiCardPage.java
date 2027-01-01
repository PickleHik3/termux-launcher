package com.termux.app.setup;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.ai.AiModelDownloads;
import com.termux.ai.ModelSize;
import com.termux.ai.TaiDownloadHub;
import com.termux.ai.TaiPlatformCaps;
import com.termux.ai.TaiTierPolicy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * The AI card's page: a row per capability with its model and size, ticked by tier, a Wi-Fi only
 * switch, the storage line, "Download selected" with progress, and Done when every ticked model
 * is present. Steps: 0 "Choose capabilities", 1 "Download selected models".
 */
final class AiCardPage implements SetupCardPage {

    private Context mContext;
    private Host mHost;
    private LinearLayout mRoot;
    private TaiTierPolicy.Env mEnv;
    private ModelSize.Of mSizes;
    private List<AiModelRows.Row> mRows = new ArrayList<>();
    private final Set<String> mTicked = new LinkedHashSet<>();
    private boolean mWifiOnly = true;
    private boolean mNeedWifiNote;
    /** The model ids queued by Download; null until then. */
    @Nullable private List<String> mQueued;
    private boolean mFinished;
    @Nullable private TaiDownloadHub.Listener mListener;

    /** Asks for the GPU probe off the main thread; {@code onProbed} runs there once the facts are known. */
    interface ProbeRequest {
        void request(@NonNull Context appContext, @NonNull Runnable onProbed);
    }

    /** The real request: as the Model Centre does, start the runtime for the probe on a daemon thread. */
    static final ProbeRequest RUNTIME_PROBE = (app, onProbed) -> {
        TaiPlatformCaps caps = TaiPlatformCaps.cached(app);
        if (caps.probed || !caps.anyLocalBackend()) return;
        Thread thread = new Thread(() -> {
            boolean probed;
            try {
                probed = TaiPlatformCaps.probeInRuntime(app).probed;
            } catch (RuntimeException e) {
                probed = false;
            }
            if (probed) onProbed.run();
        }, "tai-setup-gpu-probe");
        thread.setDaemon(true);
        thread.start();
    };

    /** Seams for tests: the probe request and the phone's env. */
    static ProbeRequest sProbeRequest = RUNTIME_PROBE;
    static Function<Context, TaiTierPolicy.Env> sEnvSource = TaiTierPolicy.Env::forDevice;

    /** Bumped whenever the page is built or torn down; a probe result for an older one is dropped. */
    private int mGeneration;
    /** The user ticked or unticked a row, so a late probe result must not re-tick. */
    private boolean mUserTicked;

    private static final long UPDATE_INTERVAL_MS = 250L;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Map<String, ProgressBar> mBars = new HashMap<>();
    private final Map<String, TextView> mOfs = new HashMap<>();
    private final Map<String, List<String>> mRowMissing = new HashMap<>();
    @Nullable private TextView mFooterView;
    private Set<String> mRenderedInstalled = new LinkedHashSet<>();
    private long mLastUpdateMs;
    private boolean mUpdatePending;
    private final Runnable mUpdate = () -> {
        mUpdatePending = false;
        updateProgress();
    };

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupCards.Card card,
                           @NonNull Host host) {
        mContext = context;
        mHost = host;
        mFinished = false;
        mNeedWifiNote = false;
        mQueued = null;
        mUserTicked = false;
        mGeneration++;
        mEnv = sEnvSource.apply(context);
        mSizes = ModelSize.catalog(context);
        mWifiOnly = AiModelDownloads.wifiOnly(context);
        mRows = AiModelRows.rows(mEnv, AiModelDownloads.installedIds(context), mSizes);
        mTicked.clear();
        mTicked.addAll(AiModelRows.initialTicks(mRows));
        mRoot = new LinearLayout(context);
        mRoot.setOrientation(LinearLayout.VERTICAL);
        render();
        final int generation = mGeneration;
        sProbeRequest.request(context.getApplicationContext(),
            () -> mHandler.post(() -> onProbeLanded(generation)));
        return mRoot;
    }

    /** The probe facts landed: re-read the phone, keep a choice the user made, else re-tick. */
    void onProbeLanded(int generation) {
        if (generation != mGeneration || mContext == null || mRoot == null) return;
        mEnv = sEnvSource.apply(mContext);
        mRows = AiModelRows.rows(mEnv, AiModelDownloads.installedIds(mContext), mSizes);
        if (!mUserTicked && mQueued == null) {
            mTicked.clear();
            mTicked.addAll(AiModelRows.initialTicks(mRows));
        } else {
            Set<String> ids = new LinkedHashSet<>();
            for (AiModelRows.Row row : mRows) ids.add(row.id);
            mTicked.retainAll(ids);
        }
        render();
    }

    /** For tests: the ids ticked now. */
    Set<String> tickedForTest() {
        return new LinkedHashSet<>(mTicked);
    }

    @Override
    public void onHidden() {
        detach();
    }

    private void detach() {
        mGeneration++;
        mHandler.removeCallbacks(mUpdate);
        mUpdatePending = false;
        if (mListener != null && mContext != null) {
            TaiDownloadHub.get(mContext).removeListener(mListener);
        }
        mListener = null;
    }

    private void attach() {
        if (mListener != null) return;
        mListener = this::onSnapshots;
        // addListener posts the current snapshot, so a re-shown page catches up.
        TaiDownloadHub.get(mContext).addListener(mListener);
    }

    private void onSnapshots(@NonNull List<TaiDownloadHub.Snapshot> snapshots) {
        if (mQueued == null || mFinished) return;
        AiModelDownloads.Progress progress = AiModelDownloads.progress(snapshots, mQueued,
            AiModelDownloads.installedIds(mContext), mSizes);
        if (progress.allInstalled) {
            mFinished = true;
            detach();
            mHost.completeStep(SetupCards.AI, 1);
            mHost.completeCard(SetupCards.AI);
            return;
        }
        if (!AiModelDownloads.installedIds(mContext).equals(mRenderedInstalled)) {
            mHandler.removeCallbacks(mUpdate);
            mUpdatePending = false;
            render();
            return;
        }
        long wait = mLastUpdateMs + UPDATE_INTERVAL_MS - SystemClock.uptimeMillis();
        if (wait <= 0L) {
            updateProgress();
        } else if (!mUpdatePending) {
            mUpdatePending = true;
            mHandler.postDelayed(mUpdate, wait);
        }
    }

    /** Moves the bars, the "x of y MB" texts and the footer in place; no view is rebuilt. */
    private void updateProgress() {
        if (mQueued == null || mFinished) return;
        mLastUpdateMs = SystemClock.uptimeMillis();
        List<TaiDownloadHub.Snapshot> snapshots = TaiDownloadHub.get(mContext).snapshot();
        Set<String> installed = AiModelDownloads.installedIds(mContext);
        for (Map.Entry<String, ProgressBar> e : mBars.entrySet()) {
            AiModelDownloads.Progress p = AiModelDownloads.progress(snapshots,
                mRowMissing.get(e.getKey()), installed, mSizes);
            e.getValue().setProgress(Math.round(p.fraction() * 1000f));
            TextView of = mOfs.get(e.getKey());
            if (of != null) of.setText(mContext.getString(R.string.setup_ai_row_progress,
                ModelSize.text(p.doneBytes), ModelSize.text(p.totalBytes)));
        }
        if (mFooterView != null) {
            AiModelDownloads.Progress p =
                AiModelDownloads.progress(snapshots, mQueued, installed, mSizes);
            mFooterView.setText(mContext.getString(R.string.setup_ai_footer_progress,
                ModelSize.text(p.doneBytes), ModelSize.text(p.totalBytes)));
        }
    }

    // ------------------------------------------------------------------------------------ views

    private void render() {
        Context context = mContext;
        mRoot.removeAllViews();
        mBars.clear();
        mOfs.clear();
        mRowMissing.clear();
        mFooterView = null;
        mLastUpdateMs = SystemClock.uptimeMillis();
        TextView title = SetupUi.text(context, 22f, true, SetupUi.onSurface(mRoot));
        title.setText(R.string.tai_welcome_title);
        mRoot.addView(title, SetupUi.matchWrap(0));

        if (mRows.isEmpty()) {
            TextView none = SetupUi.text(context, 14f, false, SetupUi.onSurfaceVariant(mRoot));
            none.setText(R.string.setup_ai_no_models);
            mRoot.addView(none, SetupUi.matchWrap(SetupUi.dp(context, 8)));
            MaterialButton done = button(R.string.setup_ai_done, true);
            done.setOnClickListener(v -> mHost.completeCard(SetupCards.AI));
            mRoot.addView(done, SetupUi.matchWrap(SetupUi.dp(context, 20)));
            return;
        }

        TextView tier = SetupUi.text(context, 14f, false, SetupUi.onSurfaceVariant(mRoot));
        tier.setText(tierLine());
        mRoot.addView(tier, SetupUi.matchWrap(SetupUi.dp(context, 4)));

        boolean downloading = mQueued != null;
        List<TaiDownloadHub.Snapshot> snapshots = downloading
            ? TaiDownloadHub.get(context).snapshot() : new ArrayList<>();
        Set<String> installed = downloading
            ? AiModelDownloads.installedIds(context) : new LinkedHashSet<>();
        for (AiModelRows.Row row : mRows) {
            mRoot.addView(rowView(row, downloading, snapshots, installed),
                SetupUi.matchWrap(SetupUi.dp(context, 14)));
        }

        long free = context.getFilesDir().getUsableSpace();
        TextView footer = SetupUi.text(context, 13.5f, false, SetupUi.onSurfaceVariant(mRoot));
        AiModelRows.Footer foot = AiModelRows.footer(mRows, mTicked, free);
        if (downloading) {
            mFooterView = footer;
            mRenderedInstalled = installed;
            AiModelDownloads.Progress p =
                AiModelDownloads.progress(snapshots, mQueued, installed, mSizes);
            footer.setText(context.getString(R.string.setup_ai_footer_progress,
                ModelSize.text(p.doneBytes), ModelSize.text(p.totalBytes)));
        } else {
            footer.setText(context.getString(R.string.tai_welcome_footer, foot.selectedText,
                foot.freeText));
        }
        mRoot.addView(footer, SetupUi.matchWrap(SetupUi.dp(context, 16)));
        if (!downloading && foot.disabledReasonRes != 0) {
            TextView reason = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(mRoot));
            reason.setText(foot.disabledReasonRes);
            mRoot.addView(reason, SetupUi.matchWrap(SetupUi.dp(context, 2)));
        }

        if (!downloading) {
            SetupUi.toggleRow(mRoot, R.string.tai_welcome_wifi_only, 0, mWifiOnly, 12,
                (button, checked) -> {
                    mWifiOnly = checked;
                    AiModelDownloads.setWifiOnly(mContext, checked);
                });
            if (mNeedWifiNote) {
                TextView note = SetupUi.text(context, 13f, false, SetupUi.accent(mRoot));
                note.setText(R.string.setup_ai_need_wifi);
                mRoot.addView(note, SetupUi.matchWrap(SetupUi.dp(context, 6)));
            }
            MaterialButton download = button(R.string.tai_welcome_download, true);
            download.setEnabled(foot.downloadEnabled);
            download.setOnClickListener(v -> onDownload());
            mRoot.addView(download, SetupUi.matchWrap(SetupUi.dp(context, 16)));
            MaterialButton later = button(R.string.tai_welcome_later, false);
            later.setOnClickListener(v -> mHost.back());
            mRoot.addView(later, SetupUi.matchWrap(SetupUi.dp(context, 6)));
        } else {
            MaterialButton later = button(R.string.tai_welcome_later, false);
            later.setOnClickListener(v -> mHost.back());
            mRoot.addView(later, SetupUi.matchWrap(SetupUi.dp(context, 16)));
        }
    }

    private void onDownload() {
        List<String> order = AiModelRows.downloadOrder(mRows, mTicked, mSizes);
        AiModelDownloads.Start start = AiModelDownloads.start(mContext, order, mWifiOnly);
        if (start == AiModelDownloads.Start.NEEDS_WIFI) {
            mNeedWifiNote = true;
            render();
            return;
        }
        if (start == AiModelDownloads.Start.NOTHING) return;
        mNeedWifiNote = false;
        mQueued = order;
        AiModelDownloads.saveSelected(mContext, order);
        mHost.completeStep(SetupCards.AI, 0);
        attach();
        render();
    }

    @NonNull
    private String tierLine() {
        String chip = AiModelRows.chipName(
            Build.VERSION.SDK_INT >= 31 ? Build.SOC_MANUFACTURER : null,
            Build.VERSION.SDK_INT >= 31 ? Build.SOC_MODEL : null, Build.HARDWARE);
        AiModelRows.Header h = AiModelRows.header(mEnv, chip, Build.VERSION.RELEASE);
        return h.chip.isEmpty()
            ? mContext.getString(R.string.tai_welcome_header_no_chip, h.tierNumber, h.ramGb,
                h.androidVersion)
            : mContext.getString(R.string.tai_welcome_header, h.tierNumber, h.ramGb, h.chip,
                h.androidVersion);
    }

    @NonNull
    private MaterialButton button(int textRes, boolean primary) {
        MaterialButton button = primary ? new MaterialButton(mContext)
            : new MaterialButton(mContext, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        button.setText(textRes);
        button.setAllCaps(false);
        return button;
    }

    @NonNull
    private View rowView(@NonNull AiModelRows.Row row, boolean downloading,
                         @NonNull List<TaiDownloadHub.Snapshot> snapshots,
                         @NonNull Set<String> installedNow) {
        Context context = mContext;
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);

        ImageView glyph = new ImageView(context);
        glyph.setImageResource(row.glyphRes);
        glyph.setColorFilter(SetupUi.onSurfaceVariant(mRoot));
        int g = SetupUi.dp(context, 24);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(g, g);
        gp.rightMargin = SetupUi.dp(context, 12);
        line.addView(glyph, gp);

        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView name = SetupUi.text(context, 16f, true, SetupUi.onSurface(mRoot));
        name.setText(row.titleRes);
        words.addView(name, SetupUi.matchWrap(0));
        TextView model = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(mRoot));
        model.setText(row.modelNames);
        words.addView(model, SetupUi.matchWrap(SetupUi.dp(context, 1)));
        TextView about = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(mRoot));
        about.setText(row.lineRes);
        words.addView(about, SetupUi.matchWrap(SetupUi.dp(context, 1)));

        boolean ticked = mTicked.contains(row.id);
        boolean rowInstalled = row.installed;
        if (downloading && ticked && !row.installed) {
            AiModelDownloads.Progress p = AiModelDownloads.progress(snapshots, row.missingIds,
                installedNow, mSizes);
            rowInstalled = p.allInstalled;
            if (!rowInstalled) {
                ProgressBar bar = new ProgressBar(context, null,
                    android.R.attr.progressBarStyleHorizontal);
                bar.setMax(1000);
                bar.setProgress(Math.round(p.fraction() * 1000f));
                LinearLayout.LayoutParams bp = SetupUi.matchWrap(SetupUi.dp(context, 6));
                bp.height = SetupUi.dp(context, 4);
                words.addView(bar, bp);
                mBars.put(row.id, bar);
                mRowMissing.put(row.id, row.missingIds);
                TextView of = SetupUi.text(context, 12f, false, SetupUi.onSurfaceVariant(mRoot));
                of.setText(context.getString(R.string.setup_ai_row_progress,
                    ModelSize.text(p.doneBytes), ModelSize.text(p.totalBytes)));
                mOfs.put(row.id, of);
                words.addView(of, SetupUi.matchWrap(SetupUi.dp(context, 2)));
            }
        }
        line.addView(words,
            new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout side = new LinearLayout(context);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        if (rowInstalled) {
            TextView ok = SetupUi.text(context, 13f, true, SetupUi.accent(mRoot));
            ok.setText(R.string.tai_welcome_installed);
            side.addView(ok);
        } else {
            TextView size = SetupUi.text(context, 13f, false, SetupUi.onSurfaceVariant(mRoot));
            size.setText(row.sizeText);
            side.addView(size, ownWidth());
            if (!downloading) {
                CheckBox box = new CheckBox(context);
                box.setChecked(ticked);
                box.setContentDescription(context.getString(row.titleRes));
                box.setOnCheckedChangeListener((b, checked) -> {
                    mUserTicked = true;
                    if (checked) mTicked.add(row.id); else mTicked.remove(row.id);
                    render();
                });
                side.addView(box, ownWidth());
                line.setOnClickListener(v -> box.toggle());
            }
        }
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.leftMargin = SetupUi.dp(context, 8);
        line.addView(side, sp);
        return line;
    }

    /** As wide as its content, so the size and the tick box both end at the row's edge whatever their widths. */
    private static LinearLayout.LayoutParams ownWidth() {
        return new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
