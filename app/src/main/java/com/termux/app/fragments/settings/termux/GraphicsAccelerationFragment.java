package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.termux.R;
import com.termux.app.notice.AppNotice;
import com.termux.app.x11.GraphicsEvidence;
import com.termux.app.x11.GraphicsGuard;
import com.termux.app.x11.X11CliInstaller;
import com.termux.app.x11.X11GpuBenchmarkEstimate;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.install.InstallScreen;
import com.termux.app.x11.X11GpuBenchmarkRun;
import com.termux.app.x11.X11GpuProbe;
import com.termux.app.x11.X11GpuProfileStore;
import com.termux.app.x11.X11LinuxAppRunner;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Graphics acceleration (#162): what this phone's own test found, and the user's pick. The phone's
 * graphics chip on top with Share result, a warning when it is one known to freeze with the virgl
 * profiles or when a driver froze this phone ({@link GraphicsGuard}), every profile that fits it
 * with whether it is installed and its last benchmark result, picked like a radio list (Automatic
 * uses only what passed, {@link GraphicsEvidence}), and a note that software always works. Run
 * benchmark floats over the list's foot. Which single apps draw in software is on each app's page
 * under Apps.
 *
 * <p>The benchmark's Home is the model, in shape and in parts: one list rebuilt whole on every
 * change and diffed by {@link TaiBenchListAdapter}, rows built in code from {@link TaiBenchViews},
 * the store and the device read on a single thread of its own and posted back. The benchmark
 * itself is {@code termux-x11-gpu-setup}, which installs packages and tests each profile on a
 * private display. Run benchmark asks once first, with the sizes the script works out
 * ({@code --estimate}), then hands it to the install screen's runner ({@link InstallRun}) and
 * opens that screen; while it runs the floating bar shows its step and opens the screen again.
 * The page hands the script
 * {@link GraphicsGuard#testTable}, so the profile table has one owner, and reads its results
 * file back when the run ends or the page is next shown ({@link GraphicsGuard#evidence}).
 */
@Keep
public class GraphicsAccelerationFragment extends Fragment implements TaiBenchListAdapter.Factory {
    private static final int TYPE_DEVICE = 0;
    static final int TYPE_HINT = 1;
    private static final int TYPE_SECTION = 2;
    static final int TYPE_PROFILE = 3;
    private static final int TYPE_NOTE = 4;

    /** Where the page leaves the profile table for the script it starts; the prefix's tmp. */
    private static final String TABLE_PATH = TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH
        + "/x11-gpu-profiles.sh";

    /** A probe answer for tests, which have no GL context or getprop to probe. */
    @VisibleForTesting @Nullable static volatile X11GpuProbe.Result probeForTest;

    /** Everything the page shows, read off the main thread at once. */
    private static final class Facts {
        @NonNull final X11GpuProbe.Result gpu;
        @NonNull final String pick;
        /** What this phone's test found; its windowed scores are the ones shown when Linux apps open in Windows. */
        @NonNull final GraphicsEvidence evidence;
        @NonNull final Map<String, GraphicsGuard.Freeze> froze;
        /** What Linux apps draw with now. */
        @NonNull final X11GpuProbe.Recommendation used;
        /** {@link #used} is not the version that was tested, or Android was updated since. */
        final boolean changed;
        final boolean scriptInstalled;

        /** File work. */
        Facts(@NonNull Context app, @NonNull X11GpuProbe.Result gpu, @NonNull String pick) {
            GraphicsGuard guard = GraphicsGuard.get(app);
            this.gpu = gpu;
            this.pick = pick;
            this.evidence = guard.evidence(gpu);
            this.froze = new java.util.LinkedHashMap<>(guard.froze());
            X11GpuProbe.Profile now = X11LinuxAppRunner.installedEnv(gpu, pick, false, evidence).profile;
            X11GpuProbe.Recommendation row = now == null ? null : gpu.find(now);
            this.used = row == null ? gpu.software() : row;
            this.changed = guard.changedSinceTested(used, evidence.results);
            this.scriptInstalled = new File(X11CliInstaller.GPU_SETUP_SCRIPT_PATH).isFile();
        }
    }

    /** One choice of the radio list: Automatic ({@link #profile} null) or a profile that fits. */
    private static final class ProfileRow {
        @NonNull final String id;
        @Nullable final X11GpuProbe.Recommendation profile;
        final boolean picked;
        @Nullable final X11GpuProfileStore.Score score;
        /** Automatic's line: what it draws with now, and on what grounds; empty on a profile's own row. */
        @NonNull final String automatic;
        /** The chip is known to freeze with the drivers. */
        final boolean freeze;
        /** This phone froze with it. */
        final boolean froze;
        /** This phone proved the profile better for battery: the row says so. */
        final boolean battery;

        ProfileRow(@NonNull String id, @Nullable X11GpuProbe.Recommendation profile, boolean picked,
                   @Nullable X11GpuProfileStore.Score score, @NonNull String automatic,
                   boolean freeze, boolean froze, boolean battery) {
            this.id = id;
            this.profile = profile;
            this.picked = picked;
            this.score = score;
            this.automatic = automatic;
            this.freeze = freeze;
            this.froze = froze;
            this.battery = battery;
        }

        @NonNull
        String signature() {
            return id + '|' + picked + '|' + (profile == null ? "" : profile.installed) + '|'
                + (score == null ? "" : score.outcome.id + score.score + score.renderer) + '|' + automatic
                + '|' + freeze + '|' + froze + '|' + battery;
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "x11-gpu-page");
        thread.setDaemon(true);
        return thread;
    });
    private final TaiBenchListAdapter adapter = new TaiBenchListAdapter(this);
    @Nullable private Facts facts;
    @Nullable private View bar;
    @Nullable private X11GpuProfileStore store;
    @Nullable private AlertDialog confirmDialog;
    /** Whether the bar last showed a graphics test running, so one that just ended reads its results once. */
    private boolean shownTestRunning;

    /** The runner changed: the bar follows the graphics test (its step, or Run again). */
    private final InstallRun.Listener runListener = () -> bindBar(facts);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        Context context = requireContext();
        store = new X11GpuProfileStore(context);
        RecyclerView list = new RecyclerView(context);
        list.setId(R.id.x11_gpu_list);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, TaiBenchViews.dp(context, 32));
        if (TaiMotion.reduced(context)) {
            list.setItemAnimator(null);
        } else {
            DefaultItemAnimator animator = new DefaultItemAnimator();
            animator.setSupportsChangeAnimations(false);
            animator.setMoveDuration(TaiMotion.ARRIVE_MS);
            list.setItemAnimator(animator);
        }
        list.setAdapter(adapter);
        FrameLayout root = new FrameLayout(context);
        root.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View floating = createBar(context);
        root.addView(floating, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        // The last row scrolls clear of the bar.
        floating.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int pad = (bottom - top) + TaiBenchViews.dp(context, 8);
            if (list.getPaddingBottom() != pad) list.setPadding(0, 0, 0, pad);
        });
        bar = floating;
        return root;
    }

    @Override
    public void onDestroyView() {
        AlertDialog dialog = confirmDialog;
        if (dialog != null) dialog.dismiss();
        confirmDialog = null;
        bar = null;
        shownTestRunning = false;
        super.onDestroyView();
    }

    @Override
    public void onStart() {
        super.onStart();
        // A test that runs on shows its step in the bar.
        InstallRun.get(requireContext()).addListener(runListener);
        rebuild();
        // A benchmark that ended while the page was away left a new results file.
        refresh();
    }

    @Override
    public void onStop() {
        InstallRun.get(requireContext()).removeListener(runListener);
        super.onStop();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(R.string.settings_x11_gpu_title);
    }

    @Override
    public void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    /** Probes, takes in a newer results file and reads the store, off the main thread. */
    private void refresh() {
        Context context = getContext();
        X11GpuProfileStore kept = store;
        if (context == null || kept == null || executor.isShutdown()) return;
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            Facts gathered;
            try {
                X11GpuProbe.Result override = probeForTest;
                gathered = new Facts(app, override != null ? override : X11GpuProbe.probe(app), kept.pick());
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage("GraphicsAcceleration", "The graphics page could not be read", e);
                return;
            }
            Facts result = gathered;
            handler.post(() -> {
                if (!isAdded()) return;
                facts = result;
                rebuild();
            });
        });
    }

    // ---- the list ----

    private void rebuild() {
        Context context = getContext();
        if (context == null) return;
        List<TaiBenchListAdapter.Item> items = new ArrayList<>();
        Facts f = facts;
        items.add(new TaiBenchListAdapter.Item(TYPE_DEVICE, "device", f == null ? "" : f.gpu.gpu + '|'
            + (f.evidence.results == null ? 0L : f.evidence.results.timestamp) + '|' + f.changed + '|' + f.froze.size(), f));
        if (f != null) {
            for (Map.Entry<String, GraphicsGuard.Freeze> one : f.froze.entrySet()) {
                X11GpuProbe.Profile profile = X11GpuProbe.Profile.of(one.getKey());
                if (profile == null) continue;
                Hint hint = new Hint(getString(R.string.settings_x11_gpu_froze_title, profileName(context, profile)),
                    getString(one.getValue().testing ? R.string.settings_x11_gpu_froze_test_body
                        : R.string.settings_x11_gpu_froze_apps_body), "");
                items.add(new TaiBenchListAdapter.Item(TYPE_HINT, "froze-" + profile.id, hint.title + hint.body, hint));
            }
            if (f.gpu.knownFreeze) {
                items.add(new TaiBenchListAdapter.Item(TYPE_HINT, "hint", "hint",
                    new Hint(getString(R.string.settings_x11_gpu_hint_title), getString(R.string.settings_x11_gpu_hint_body),
                        getString(R.string.settings_x11_gpu_hint_pill))));
            }
            String header = getString(R.string.settings_x11_gpu_section_profiles);
            items.add(new TaiBenchListAdapter.Item(TYPE_SECTION, "profiles", header, header));
            boolean advancedShown = false;
            for (ProfileRow row : profileRows(context, f)) {
                // On a known-freeze chip every GPU profile is an advanced, warned choice, below
                // Automatic and Software.
                if (row.freeze && !advancedShown) {
                    String advanced = getString(R.string.settings_x11_gpu_section_advanced);
                    items.add(new TaiBenchListAdapter.Item(TYPE_SECTION, "advanced", advanced, advanced));
                    advancedShown = true;
                }
                items.add(new TaiBenchListAdapter.Item(TYPE_PROFILE, row.id, row.signature(), row));
            }
            String note = getString(R.string.settings_x11_gpu_note_software);
            items.add(new TaiBenchListAdapter.Item(TYPE_NOTE, "note", note, note));
        }
        adapter.submit(items);
        bindBar(f);
    }

    /** Automatic first, then every profile that fits the GPU, in the probe's order. */
    @NonNull
    private static List<ProfileRow> profileRows(@NonNull Context context, @NonNull Facts f) {
        List<ProfileRow> rows = new ArrayList<>();
        X11GpuProfileStore.Results results = f.evidence.results;
        rows.add(new ProfileRow(X11GpuProfileStore.AUTO, null, X11GpuProfileStore.AUTO.equals(f.pick),
            null, automaticLine(context, f.gpu, f.evidence), false, false, false));
        for (X11GpuProbe.Recommendation r : f.gpu.ranked) {
            boolean freeze = f.gpu.knownFreeze && r.profile != X11GpuProbe.Profile.SOFTWARE;
            boolean froze = f.froze.containsKey(r.profile.id);
            X11GpuProfileStore.Score score = results == null || froze ? null : results.get(r.profile.id);
            rows.add(new ProfileRow(r.profile.id, r, r.profile.id.equals(f.pick),
                score == null ? null : score.forRoute(f.evidence.windows), "", freeze, froze,
                f.evidence.windows && !freeze && !froze && results != null && results.provenForBattery(r.profile.id)));
        }
        return rows;
    }

    /** What Automatic draws with now and why: it passed the test, it was in use before there was one, or neither. */
    @VisibleForTesting
    @NonNull
    static String automaticLine(@NonNull Context context, @NonNull X11GpuProbe.Result gpu, @NonNull GraphicsEvidence evidence) {
        X11GpuProbe.Profile now = evidence.automatic(gpu).profile;
        boolean software = now == X11GpuProbe.Profile.SOFTWARE;
        int line;
        if (gpu.knownFreeze) line = R.string.settings_x11_gpu_auto_summary_safe;
        else if (software ? evidence.results != null : evidence.passed(now.id)) line = R.string.settings_x11_gpu_auto_summary;
        else if (software) line = R.string.settings_x11_gpu_auto_summary_untested;
        else line = R.string.settings_x11_gpu_auto_summary_carried;
        return context.getString(line, profileName(context, now));
    }

    /** A card that warns: what happened, what follows from it, and a pill or none. */
    private static final class Hint {
        @NonNull final String title;
        @NonNull final String body;
        @NonNull final String pill;

        Hint(@NonNull String title, @NonNull String body, @NonNull String pill) {
            this.title = title;
            this.body = body;
            this.pill = pill;
        }
    }

    // ---- rows ----

    @NonNull
    @Override
    public View create(@NonNull ViewGroup parent, int type) {
        Context context = parent.getContext();
        switch (type) {
            case TYPE_DEVICE: return createDevice(context);
            case TYPE_HINT: return createHint(context);
            case TYPE_SECTION: return TaiBenchViews.sectionHeader(context, "", "");
            case TYPE_PROFILE: return createProfile(context);
            default: return createNote(context);
        }
    }

    @Override
    public void bind(@NonNull View view, @NonNull TaiBenchListAdapter.Item item) {
        switch (item.type) {
            case TYPE_DEVICE: bindDevice(view, (Facts) item.data); break;
            case TYPE_HINT: bindHint(view, (Hint) item.data); break;
            case TYPE_SECTION: ((TextView) ((ViewGroup) view).getChildAt(0)).setText((String) item.data); break;
            case TYPE_PROFILE: bindProfile(view, (ProfileRow) item.data); break;
            default: ((TextView) view.findViewById(R.id.x11_gpu_text)).setText((String) item.data); break;
        }
    }

    @NonNull
    private View createDevice(@NonNull Context context) {
        TaiBenchViews.Card card = TaiBenchViews.card(context);
        card.core.addView(TaiBenchViews.title(context, getString(R.string.settings_x11_gpu_device_title)));
        TextView gpu = TaiBenchViews.body(context, "");
        gpu.setId(R.id.x11_gpu_text);
        card.core.addView(gpu, TaiBenchViews.block(context, 4));
        TextView last = TaiBenchViews.mono(context, "");
        last.setId(R.id.x11_gpu_detail);
        card.core.addView(last, TaiBenchViews.block(context, 4));
        TextView changed = TaiBenchViews.body(context, getString(R.string.settings_x11_gpu_changed));
        changed.setId(R.id.x11_gpu_status);
        card.core.addView(changed, TaiBenchViews.block(context, 8));
        TextView share = TaiBenchViews.ghostButton(context, getString(R.string.settings_x11_gpu_share));
        share.setId(R.id.x11_gpu_share);
        share.setOnClickListener(v -> share());
        LinearLayout.LayoutParams shareParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shareParams.topMargin = TaiBenchViews.dp(context, 8);
        card.core.addView(share, shareParams);
        return card.outer;
    }

    private void bindDevice(@NonNull View view, @Nullable Facts f) {
        TextView gpu = view.findViewById(R.id.x11_gpu_text);
        TextView last = view.findViewById(R.id.x11_gpu_detail);
        gpu.setText(f == null ? getString(R.string.settings_x11_gpu_device_reading) : f.gpu.gpu);
        boolean tested = f != null && f.evidence.results != null && !f.evidence.results.byProfile.isEmpty();
        last.setText(tested ? getString(R.string.settings_x11_gpu_last_run, TaiBenchViews.ago(f.evidence.results.timestamp))
            : getString(R.string.settings_x11_gpu_not_tested));
        // After a freeze the card below says what the last test came to.
        last.setVisibility(f == null || (!tested && !f.froze.isEmpty()) ? View.GONE : View.VISIBLE);
        view.findViewById(R.id.x11_gpu_status).setVisibility(f != null && f.changed ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.x11_gpu_share).setVisibility(tested || (f != null && !f.froze.isEmpty()) ? View.VISIBLE : View.GONE);
    }

    @NonNull
    private View createHint(@NonNull Context context) {
        TaiBenchViews.Card card = TaiBenchViews.card(context);
        TextView pill = TaiBenchViews.pill(context, "", TaiModelCentreRows.Tone.WARN);
        pill.setId(R.id.x11_gpu_pill);
        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pillParams.bottomMargin = TaiBenchViews.dp(context, 8);
        card.core.addView(pill, pillParams);
        TextView title = TaiBenchViews.title(context, "");
        title.setId(R.id.x11_gpu_title);
        card.core.addView(title);
        TextView body = TaiBenchViews.body(context, "");
        body.setId(R.id.x11_gpu_text);
        card.core.addView(body, TaiBenchViews.block(context, 4));
        return card.outer;
    }

    private static void bindHint(@NonNull View view, @NonNull Hint hint) {
        TextView pill = view.findViewById(R.id.x11_gpu_pill);
        pill.setText(hint.pill);
        pill.setVisibility(hint.pill.isEmpty() ? View.GONE : View.VISIBLE);
        ((TextView) view.findViewById(R.id.x11_gpu_title)).setText(hint.title);
        ((TextView) view.findViewById(R.id.x11_gpu_text)).setText(hint.body);
    }

    @NonNull
    private View createProfile(@NonNull Context context) {
        TaiBenchViews.Card card = TaiBenchViews.card(context);
        LinearLayout line = new LinearLayout(context);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        MaterialRadioButton radio = new MaterialRadioButton(context);
        radio.setId(R.id.x11_gpu_radio);
        // The whole card is the target; the button only shows the state.
        radio.setClickable(false);
        radio.setFocusable(false);
        radio.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.addView(radio, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout middle = new LinearLayout(context);
        middle.setOrientation(LinearLayout.VERTICAL);
        middle.setMinimumWidth(0);
        TextView title = TaiBenchViews.title(context, "");
        title.setId(R.id.x11_gpu_title);
        middle.addView(title);
        TextView summary = TaiBenchViews.body(context, "");
        summary.setId(R.id.x11_gpu_text);
        middle.addView(summary, TaiBenchViews.block(context, 2));
        TextView status = TaiBenchViews.body(context, "");
        status.setId(R.id.x11_gpu_status);
        middle.addView(status, TaiBenchViews.block(context, 4));
        TextView details = TaiBenchViews.mono(context, "");
        details.setId(R.id.x11_gpu_detail);
        middle.addView(details, TaiBenchViews.block(context, 2));
        TextView pill = TaiBenchViews.pill(context, "", TaiModelCentreRows.Tone.WARN);
        pill.setId(R.id.x11_gpu_pill);
        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pillParams.topMargin = TaiBenchViews.dp(context, 6);
        middle.addView(pill, pillParams);
        LinearLayout.LayoutParams middleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        middleParams.setMarginStart(TaiBenchViews.dp(context, 4));
        line.addView(middle, middleParams);
        card.core.addView(line);
        android.util.TypedValue ripple = new android.util.TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        card.core.setBackgroundResource(ripple.resourceId);
        card.core.setOnClickListener(v -> {
            Object id = v.getTag();
            if (id instanceof String) pick((String) id);
        });
        // The row's bind reaches the click target through the outer view's tag.
        card.outer.setTag(card.core);
        return card.outer;
    }

    private void bindProfile(@NonNull View view, @NonNull ProfileRow row) {
        Context context = view.getContext();
        View target = (View) view.getTag();
        target.setTag(row.id);
        MaterialRadioButton radio = view.findViewById(R.id.x11_gpu_radio);
        if (radio.isChecked() != row.picked) radio.setChecked(row.picked);
        TextView title = view.findViewById(R.id.x11_gpu_title);
        TextView summary = view.findViewById(R.id.x11_gpu_text);
        TextView status = view.findViewById(R.id.x11_gpu_status);
        TextView details = view.findViewById(R.id.x11_gpu_detail);
        TextView pill = view.findViewById(R.id.x11_gpu_pill);
        String statusText;
        String detailsText;
        if (row.profile == null) {
            title.setText(R.string.settings_x11_gpu_auto_title);
            summary.setText(row.automatic);
            statusText = "";
            detailsText = "";
        } else {
            X11GpuProbe.Profile profile = row.profile.profile;
            title.setText(profileName(context, profile));
            summary.setText(row.battery
                ? profileSummary(context, profile) + "\n" + getString(R.string.settings_x11_gpu_battery_summary)
                : profileSummary(context, profile));
            String installed = row.profile.installed || profile == X11GpuProbe.Profile.SOFTWARE
                ? getString(R.string.settings_x11_gpu_installed)
                : getString(R.string.settings_x11_gpu_needs, String.join(", ", row.profile.packages));
            // A profile the benchmark never tries here says why, before and after any run.
            statusText = row.profile.notTriedReason != null && !row.freeze
                ? context.getString(R.string.settings_x11_gpu_driver_too_old)
                : row.froze ? installed : installed + " · " + scoreText(context, row.score);
            // Mechanism names stay on this one line: the profile's id and what drew the test.
            detailsText = row.score == null || row.score.renderer.isEmpty() ? profile.id
                : profile.id + " · " + row.score.renderer;
        }
        status.setText(statusText);
        status.setVisibility(statusText.isEmpty() ? View.GONE : View.VISIBLE);
        details.setText(detailsText);
        details.setVisibility(detailsText.isEmpty() ? View.GONE : View.VISIBLE);
        String warn = row.froze ? getString(R.string.settings_x11_gpu_froze_pill)
            : !row.freeze || row.profile == null ? ""
            : getString(X11GpuProbe.isVirgl(row.profile.profile) ? R.string.settings_x11_gpu_hint_pill
                : R.string.settings_x11_gpu_untested_pill);
        // A frozen chip never shows the battery mark (the row's flag already leaves it out).
        if (warn.isEmpty() && row.battery) warn = getString(R.string.settings_x11_gpu_battery_pill);
        TaiModelCentreAdapter.tonePill(pill, row.battery && !row.freeze
            ? TaiModelCentreRows.Tone.ACCENT : TaiModelCentreRows.Tone.WARN);
        pill.setText(warn);
        pill.setVisibility(warn.isEmpty() ? View.GONE : View.VISIBLE);
        target.setContentDescription(title.getText() + ". " + summary.getText()
            + (statusText.isEmpty() ? "" : ". " + statusText) + (warn.isEmpty() ? "" : ". " + warn));
    }

    @NonNull
    private View createNote(@NonNull Context context) {
        TextView note = TaiBenchViews.body(context, "");
        note.setId(R.id.x11_gpu_text);
        note.setPadding(TaiBenchViews.dp(context, 22), TaiBenchViews.dp(context, 8), TaiBenchViews.dp(context, 22), TaiBenchViews.dp(context, 4));
        return note;
    }

    // ---- the floating bar ----

    @NonNull
    private View createBar(@NonNull Context context) {
        TaiBenchViews.Card card = TaiBenchViews.card(context);
        card.outer.setPadding(TaiBenchViews.dp(context, 16), TaiBenchViews.dp(context, 6), TaiBenchViews.dp(context, 16), TaiBenchViews.dp(context, 12));
        // The bar floats over the list, so it wears a tint the cards never do, an outline and a
        // deeper shadow: it reads as the layer on top in light and dark alike.
        card.shell.setCardBackgroundColor(TaiBenchViews.color(context,
            com.google.android.material.R.attr.colorSecondaryContainer));
        card.shell.setStrokeColor(TaiBenchViews.color(context, com.google.android.material.R.attr.colorOutline));
        card.shell.setStrokeWidth(TaiBenchViews.dp(context, 1));
        card.shell.setElevation(TaiBenchViews.dp(context, 12));
        int onBar = TaiBenchViews.color(context, com.google.android.material.R.attr.colorOnSecondaryContainer);
        TextView line = TaiBenchViews.mono(context, getString(R.string.settings_x11_gpu_run_summary));
        line.setTextColor(onBar);
        line.setId(R.id.x11_gpu_text);
        card.core.addView(line);
        TextView run = TaiBenchViews.goButton(context, getString(R.string.settings_x11_gpu_run_action));
        run.setId(R.id.x11_gpu_action);
        run.setMinHeight(TaiBenchViews.dp(context, 44));
        run.setOnClickListener(v -> {
            TaiMotion.tick(v);
            InstallJob job = InstallRun.get(v.getContext()).job();
            if (InstallRun.get(v.getContext()).isRunning() && job != null
                    && job.kind == InstallJob.Kind.GRAPHICS_TEST) {
                InstallRunFragment.open(requireActivity());
            } else {
                runBenchmark();
            }
        });
        card.core.addView(run, TaiBenchViews.block(context, 10));
        TaiBenchViews.setEnabled(run, false);
        return card.outer;
    }

    private void bindBar(@Nullable Facts f) {
        View view = bar;
        Context context = getContext();
        if (view == null || context == null) return;
        InstallRun run = InstallRun.get(context);
        InstallJob job = run.job();
        boolean testRunning = run.isRunning() && job != null && job.kind == InstallJob.Kind.GRAPHICS_TEST;
        // A test that ended while the page watched has just written its results.
        if (shownTestRunning && !testRunning) refresh();
        shownTestRunning = testRunning;
        TextView line = view.findViewById(R.id.x11_gpu_text);
        TextView action = view.findViewById(R.id.x11_gpu_action);
        if (testRunning) {
            InstallRun.Snapshot now = run.snapshot();
            String step = InstallScreen.step(context, now.step, now.subject);
            if (!TextUtils.equals(line.getText(), step)) line.setText(step);
            setText(action, getString(R.string.install_see_progress));
            TaiBenchViews.setEnabled(action, true);
            return;
        }
        boolean ready = f != null && f.scriptInstalled;
        line.setText(f != null && !f.scriptInstalled ? R.string.settings_x11_gpu_run_needs_display
            : R.string.settings_x11_gpu_run_summary);
        setText(action, getString(R.string.settings_x11_gpu_run_action));
        TaiBenchViews.setEnabled(action, ready);
    }

    private static void setText(@NonNull TextView view, @NonNull String text) {
        if (!TextUtils.equals(view.getText(), text)) view.setText(text);
    }

    // ---- actions ----

    /** The user's pick, kept and shown at once; the next app opened gets it. One that froze this phone asks first. */
    @VisibleForTesting
    void pick(@NonNull String id) {
        X11GpuProfileStore kept = store;
        Facts f = facts;
        X11GpuProbe.Profile profile = X11GpuProbe.Profile.of(id);
        if (kept == null || f == null) return;
        if (profile == null || !f.froze.containsKey(id)) {
            kept.setPick(id);
            refresh();
            return;
        }
        Context app = requireContext().getApplicationContext();
        askToUseFrozen(requireContext(), profile, () -> {
            if (executor.isShutdown()) return;
            executor.execute(() -> GraphicsGuard.get(app).allow(id));
            kept.setPick(id);
            refresh();
        });
    }

    /** Asks before {@code profile}, which froze this phone, is used again; {@code use} runs on a yes. */
    static void askToUseFrozen(@NonNull Context context, @NonNull X11GpuProbe.Profile profile, @NonNull Runnable use) {
        new MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.settings_x11_gpu_froze_use_title, profileName(context, profile)))
            .setMessage(R.string.settings_x11_gpu_froze_use_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.settings_x11_gpu_froze_use, (dialog, which) -> use.run())
            .show();
    }

    /** This phone's chip and results as text, to whichever app the user picks. */
    private void share() {
        Facts f = facts;
        if (f == null) return;
        String text = com.termux.app.x11.GraphicsReport.text(android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL,
            android.os.Build.VERSION.RELEASE, com.termux.BuildConfig.VERSION_NAME, f.gpu, f.pick, f.used.profile,
            f.evidence, f.froze);
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(Intent.createChooser(send, null));
        } catch (RuntimeException e) {
            Logger.logWarn("GraphicsAcceleration", "The result could not be shared: " + e);
        }
    }

    /**
     * Writes the profile table where the script can read it, then asks once before anything runs:
     * what the run downloads, the space it takes while it runs and what it gives back, as the
     * script works them out. Run starts it on this page.
     */
    private void runBenchmark() {
        Facts f = facts;
        Context context = getContext();
        if (f == null || context == null || !f.scriptInstalled || executor.isShutdown()) return;
        if (confirmDialog != null) return;
        Context app = context.getApplicationContext();
        X11GpuProbe.Result gpu = f.gpu;
        executor.execute(() -> {
            String table = GraphicsGuard.get(app).testTable(gpu);
            // A script written by an older build would refuse --estimate or --profiles and stop at
            // once; the launcher rewrites it on its next start (X11CliInstaller), so say that instead.
            if (!knowsPageOptions(new File(X11CliInstaller.GPU_SETUP_SCRIPT_PATH))) {
                handler.post(() -> AppNotice.show(app, R.string.settings_x11_gpu_run_outdated));
                return;
            }
            boolean written;
            try {
                File file = new File(TABLE_PATH);
                File parent = file.getParentFile();
                if (parent != null && !parent.isDirectory()) parent.mkdirs();
                Files.write(file.toPath(), table.getBytes(StandardCharsets.UTF_8));
                written = true;
            } catch (Exception e) {
                Logger.logStackTraceWithMessage("GraphicsAcceleration", "The profile table could not be written", e);
                written = false;
            }
            boolean ok = written;
            handler.post(() -> {
                if (ok && isAdded() && getView() != null) confirm();
            });
        });
    }

    /** The one question before a run, filled in with the sizes once the script has worked them out. */
    private void confirm() {
        Context context = requireContext();
        Context app = context.getApplicationContext();
        X11GpuBenchmarkRun.Estimate estimate = new X11GpuBenchmarkRun.Estimate();
        Facts f = facts;
        boolean windows = f != null && f.evidence.windows;
        boolean drivers = f != null && !f.gpu.knownFreeze;
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.settings_x11_gpu_confirm_title)
            .setMessage(confirmMessage(context, null, windows, drivers))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.settings_x11_gpu_confirm_run, (d, which) -> start(app))
            .create();
        dialog.setOnDismissListener(d -> {
            estimate.cancel();
            if (confirmDialog == d) confirmDialog = null;
        });
        confirmDialog = dialog;
        dialog.show();
        // Run waits for the sizes: the estimate may be refreshing the package lists, and a run
        // started beside it would find them locked.
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(false);
        Thread worker = new Thread(() -> {
            X11GpuBenchmarkEstimate sizes = estimate.run(app, X11CliInstaller.GPU_SETUP_SCRIPT_PATH, TABLE_PATH);
            handler.post(() -> {
                if (confirmDialog != dialog || !dialog.isShowing()) return;
                dialog.setMessage(confirmMessage(dialog.getContext(), sizes, windows, drivers));
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(true);
            });
        }, "x11-gpu-estimate");
        worker.setDaemon(true);
        worker.start();
    }

    /** The confirmation's text: the three sizes (or why they are missing), then what the run does. */
    @VisibleForTesting
    @NonNull
    static String confirmMessage(@NonNull Context context, @Nullable X11GpuBenchmarkEstimate sizes) {
        return confirmMessage(context, sizes, false, false);
    }

    /**
     * The same; {@code windows} adds that it runs on the home screen (Linux apps open in Windows),
     * {@code drivers} that a driver it tries can freeze the phone.
     */
    @VisibleForTesting
    @NonNull
    static String confirmMessage(@NonNull Context context, @Nullable X11GpuBenchmarkEstimate sizes,
                                 boolean windows, boolean drivers) {
        StringBuilder text = new StringBuilder();
        if (sizes == null) {
            text.append(context.getString(R.string.settings_x11_gpu_confirm_working));
        } else if (sizes.noSizesKnown()) {
            text.append(context.getString(R.string.settings_x11_gpu_confirm_unknown));
        } else {
            sizeLine(context, text, R.string.settings_x11_gpu_confirm_download, sizes.downloadBytes);
            sizeLine(context, text, R.string.settings_x11_gpu_confirm_space, sizes.installBytes);
            sizeLine(context, text, R.string.settings_x11_gpu_confirm_given_back, sizes.removableBytes);
            if (!sizes.sizesKnown()) {
                text.append('\n').append(context.getString(R.string.settings_x11_gpu_confirm_partial));
            }
        }
        text.append("\n\n").append(context.getString(R.string.settings_x11_gpu_confirm_note));
        if (windows) text.append(' ').append(context.getString(R.string.settings_x11_gpu_confirm_windows));
        if (drivers) text.append("\n\n").append(context.getString(R.string.settings_x11_gpu_confirm_freeze));
        return text.toString();
    }

    private static void sizeLine(@NonNull Context context, @NonNull StringBuilder text, int line, long bytes) {
        if (bytes == X11GpuBenchmarkEstimate.UNKNOWN) return;
        if (text.length() > 0) text.append('\n');
        text.append(context.getString(line, Formatter.formatShortFileSize(context, bytes)));
    }

    /**
     * Hands the confirmed test over ({@link com.termux.app.x11.GraphicsBenchmarkOnHome#start}):
     * under Wayland Display it runs on the home screen, where the test windows get frames, and the
     * launcher goes there now; otherwise the install screen opens on it. Stop interrupts it, so the
     * script puts back what it installed.
     */
    private void start(@NonNull Context app) {
        android.app.Activity activity = getActivity();
        if (activity == null) return;
        com.termux.app.x11.GraphicsBenchmarkOnHome.start(activity, TABLE_PATH);
    }

    /**
     * Whether the installed benchmark script takes the options this page runs it with:
     * {@code --profiles=}, {@code --estimate} and {@code --on-home}, and tests in windows when Linux apps open in
     * Windows ({@code --wayland-env}): an older one would choose by the off-screen test alone. It must
     * also note each driver before trying it ({@link GraphicsGuard}).
     * File work.
     */
    @VisibleForTesting
    static boolean knowsPageOptions(@NonNull File script) {
        try {
            String text = new String(Files.readAllBytes(script.toPath()), StandardCharsets.UTF_8);
            return text.contains("--profiles=*)") && text.contains("--estimate")
                && text.contains("--wayland-env") && text.contains("--on-home)") && text.contains("x11-gpu-trying");
        } catch (Exception e) {
            return false;
        }
    }

    // ---- words ----

    @NonNull
    static String profileName(@NonNull Context context, @NonNull X11GpuProbe.Profile profile) {
        return context.getString(com.termux.app.x11.GraphicsBenchmarkOnHome.name(profile));
    }

    @NonNull
    private static String profileSummary(@NonNull Context context, @NonNull X11GpuProbe.Profile profile) {
        switch (profile) {
            case TURNIP_ZINK: return context.getString(R.string.settings_x11_gpu_profile_turnip_zink_summary);
            case VIRGL: return context.getString(R.string.settings_x11_gpu_profile_virgl_summary);
            case VIRGL_ANGLE: return context.getString(R.string.settings_x11_gpu_profile_virgl_angle_summary);
            case VULKAN_WRAPPER: return context.getString(R.string.settings_x11_gpu_profile_vulkan_wrapper_summary);
            default: return context.getString(R.string.settings_x11_gpu_profile_software_summary);
        }
    }

    @NonNull
    static String scoreText(@NonNull Context context, @Nullable X11GpuProfileStore.Score score) {
        if (score == null) return context.getString(R.string.settings_x11_gpu_not_measured);
        switch (score.outcome) {
            case OK: return context.getString(R.string.settings_x11_gpu_score, score.score);
            case TIMED_OUT: return context.getString(R.string.settings_x11_gpu_outcome_timed_out);
            case TOO_MUCH_MEMORY: return context.getString(R.string.settings_x11_gpu_outcome_memory);
            case NOT_ACCELERATED: return context.getString(R.string.settings_x11_gpu_outcome_not_accelerated);
            case SKIPPED: return context.getString(R.string.settings_x11_gpu_outcome_skipped);
            case UNAVAILABLE: return context.getString(R.string.settings_x11_gpu_outcome_unavailable);
            default: return context.getString(R.string.settings_x11_gpu_outcome_crashed);
        }
    }

    /**
     * The entry row's summary on Set up Linux apps: what is picked (Automatic names what it
     * resolves to) and that profile's last result where Linux apps open.
     */
    @NonNull
    static String rowSummary(@NonNull Context context, @NonNull X11GpuProbe.Result gpu, @NonNull String pick,
                             @NonNull GraphicsEvidence evidence) {
        X11LinuxAppRunner.GpuChoice choice = X11LinuxAppRunner.installedEnv(gpu, pick, false, evidence);
        X11GpuProbe.Profile used = choice.profile != null ? choice.profile : X11GpuProbe.Profile.SOFTWARE;
        X11GpuProbe.Profile picked = X11GpuProbe.Profile.of(pick);
        String label = picked == null
            ? context.getString(R.string.settings_x11_gpu_auto_named, profileName(context, used))
            : profileName(context, picked);
        X11GpuProbe.Profile measured = picked != null ? picked : used;
        X11GpuProfileStore.Score score = evidence.results == null ? null : evidence.results.get(measured.id);
        return context.getString(R.string.settings_x11_gpu_row_summary, label,
            scoreText(context, score == null ? null : score.forRoute(evidence.windows)));
    }

    // ---- tests ----

    /** The view types on show, in order, for tests. */
    @NonNull
    List<Integer> itemTypesForTest() {
        List<Integer> types = new ArrayList<>();
        for (int i = 0; i < adapter.getItemCount(); i++) types.add(adapter.getItemViewType(i));
        return types;
    }

    /** Whether the device has been read once, for tests. */
    boolean loadedForTest() {
        return facts != null;
    }
}
