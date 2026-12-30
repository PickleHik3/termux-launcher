package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.assistant.AssistantDeleteDialog;
import com.termux.app.assistant.AssistantEngine;
import com.termux.app.assistant.AssistantStorage;
import com.termux.app.assistant.AssistantStorage.Kind;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.RegistryPreferenceDataStore;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.fragments.settings.SettingsValuePreference;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Settings › AI › Assistant › Storage: how much the Assistant keeps, by kind, how long it keeps what its tools printed,
 * and deleting it. The chats behind each kind are {@link AssistantStorageListFragment}'s.
 */
@Keep
public class AssistantStorageFragment extends MaterialPreferenceFragment {
    static final String KEY_TOTAL = "assistant_storage_total";
    static final String KEY_KEEP = "assistant_keep_days";
    static final String KEY_DELETE_CHATS = "tai_delete_all_chats";
    static final String KEY_DELETE_DATA = "assistant_delete_data";
    static final String KEY_SANDBOX = "assistant_storage_sandbox";
    static final String KEY_WEB = "assistant_storage_web";
    private static final String KEY_KEEP_NOTE = "assistant_storage_keep_note";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** What was last read; null before that. */
    @Nullable private AssistantStorage.Kept kept;
    private final AssistantEngine.Listener listener = new AssistantEngine.Listener() {
        @Override public void onMessageChanged(long chatId, long messageId) {
        }

        @Override public void onChatsChanged() {
            refresh();
        }
    };

    @NonNull
    static String key(@NonNull Kind kind) {
        switch (kind) {
            case FILES: return "assistant_storage_files";
            case CHATS: return "assistant_storage_chats";
            case PICTURES: return "assistant_storage_pictures";
            default: return "assistant_storage_output";
        }
    }

    @StringRes
    static int title(@NonNull Kind kind) {
        switch (kind) {
            case FILES: return R.string.assistant_storage_files;
            case CHATS: return R.string.assistant_storage_chats;
            case PICTURES: return R.string.assistant_storage_pictures;
            default: return R.string.assistant_storage_output;
        }
    }

    @Override
    protected boolean wantsSectionChips() {
        return false;
    }

    @Override
    public void onCreatePreferences(@Nullable Bundle savedInstanceState, @Nullable String rootKey) {
        Context context = getContext();
        if (context == null) return;
        RegistryPreferenceDataStore store = RegistryPreferenceDataStore.forDevice(context,
            RegistryPreferenceDataStore.ignoringUnknownKeys());
        getPreferenceManager().setPreferenceDataStore(store);
        setPreferencesFromResource(R.xml.assistant_storage_preferences, rootKey);
        for (Kind kind : Kind.values()) {
            tapped(key(kind), () -> {
                if (getActivity() instanceof SettingsActivity) {
                    ((SettingsActivity) getActivity()).openScreen(AssistantStorageListFragment.class, title(kind),
                        AssistantStorageListFragment.arguments(kind));
                }
            });
        }
        tapped(KEY_SANDBOX, this::askDeleteSandbox);
        tapped(KEY_WEB, this::askDeleteWeb);
        tapped(KEY_DELETE_CHATS, this::askDeleteChats);
        tapped(KEY_DELETE_DATA, this::askDeleteAll);
        Preference total = findPreference(KEY_TOTAL);
        // Its line comes with the sizes; until then it holds the line's place.
        if (total != null) total.setSummary(" ");
        ListPreference keep = findPreference(KEY_KEEP);
        if (keep != null) keep.setOnPreferenceChangeListener((row, value) -> {
            int days = Integer.parseInt(String.valueOf(value));
            showKept(days);
            picked = true;
            Context app = row.getContext().getApplicationContext();
            worker.execute(() -> {
                try {
                    AssistantEngine.getInstance(app).setKeepDays(days);
                } catch (RuntimeException e) {
                    // No room left to write it: the row goes back to what holds.
                    handler.post(() -> {
                        picked = false;
                        refresh();
                    });
                }
            });
            return true;
        });
        SettingsLayoutUtils.applyScreenLayout(this);
        store.bind(getPreferenceScreen());
    }

    private void tapped(@NonNull String key, @NonNull Runnable does) {
        Preference row = findPreference(key);
        if (row != null) row.setOnPreferenceClickListener(tapped -> {
            does.run();
            return true;
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() == null) return;
        getActivity().setTitle(R.string.assistant_storage_title);
        AssistantEngine.getInstance(getActivity()).addListener(listener);
        refresh();
    }

    @Override
    public void onPause() {
        if (getActivity() != null) AssistantEngine.getInstance(getActivity()).removeListener(listener);
        super.onPause();
    }

    @Override
    public void onDestroy() {
        // A time that was picked is still kept.
        worker.shutdown();
        super.onDestroy();
    }

    /** The user picked a time here: what is read of it is no news. */
    private boolean picked;

    private void refresh() {
        Context context = getContext();
        if (context == null || worker.isShutdown()) return;
        Context app = context.getApplicationContext();
        worker.execute(() -> {
            AssistantEngine engine = AssistantEngine.getInstance(app);
            int days = engine.keepDays();
            // Before the folders are gone through, which can take a while; a time picked by then is newer.
            handler.post(() -> {
                ListPreference keep = findPreference(KEY_KEEP);
                if (!isAdded() || picked || keep == null) return;
                keep.setValue(String.valueOf(days));
                showKept(days);
            });
            AssistantStorage.Kept read = engine.storage().read();
            handler.post(() -> {
                if (!isAdded()) return;
                kept = read;
                show(read);
            });
        });
    }

    private void show(@NonNull AssistantStorage.Kept kept) {
        Preference total = findPreference(KEY_TOTAL);
        if (total != null) total.setSummary(getString(R.string.assistant_storage_total, size(kept.bytes())));
        for (Kind kind : Kind.values()) {
            SettingsValuePreference row = findPreference(key(kind));
            if (row == null) continue;
            boolean any = !kept.of(kind).isEmpty();
            row.setValue(any ? size(kept.bytes(kind)) : getString(R.string.assistant_storage_none), false);
            row.setEnabled(any);
            if (kind == Kind.CHATS) row.setSummary(kept.mostlyTools ? getString(R.string.assistant_storage_mostly_tools) : null);
        }
        SettingsValuePreference sandbox = findPreference(KEY_SANDBOX);
        if (sandbox != null) {
            sandbox.setVisible(kept.sandboxBytes > 0);
            sandbox.setValue(size(kept.sandboxBytes), false);
            sandbox.setSummary(kept.sandboxWorks ? getString(R.string.assistant_sandbox_works) : null);
            sandbox.setEnabled(!kept.sandboxWorks);
        }
        SettingsValuePreference web = findPreference(KEY_WEB);
        if (web != null) {
            web.setVisible(kept.webBytes > 0);
            web.setValue(size(kept.webBytes), false);
        }
        int chats = kept.of(Kind.CHATS).size();
        Preference deleteChats = findPreference(KEY_DELETE_CHATS), deleteData = findPreference(KEY_DELETE_DATA);
        if (deleteChats != null) {
            deleteChats.setEnabled(chats > 0);
            deleteChats.setSummary(chats > 0 ? getResources().getQuantityString(R.plurals.tai_chats_on_phone, chats, chats)
                : getString(R.string.tai_chats_none));
        }
        if (deleteData != null) deleteData.setEnabled(kept.bytes() > 0 || chats > 0);
    }

    private void showKept(int days) {
        Preference note = findPreference(KEY_KEEP_NOTE);
        if (note != null) note.setSummary(days == 0 ? R.string.assistant_storage_keep_all_note : R.string.assistant_storage_keep_note);
    }

    private void askDeleteChats() {
        Context context = getContext();
        int count = kept == null ? 0 : kept.of(Kind.CHATS).size();
        if (context == null || count == 0) return;
        String message = getResources().getQuantityString(R.plurals.tai_delete_all_chats_dialog_message, count, count);
        if (!kept.of(Kind.FILES).isEmpty()) message += " " + getString(R.string.assistant_storage_files_stay);
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.tai_delete_all_chats_dialog_title)
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.tai_delete_all_chats_confirm, (d, which) -> AssistantEngine.getInstance(context).deleteAllChats(false))
            .show();
    }

    private void askDeleteSandbox() {
        Context context = getContext();
        if (context == null || kept == null) return;
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.assistant_sandbox_delete_title)
            .setMessage(getString(R.string.assistant_sandbox_delete_body, size(kept.sandboxBytes)))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.tai_delete_all_chats_confirm, (d, which) -> AssistantEngine.getInstance(context).deleteSandbox())
            .show();
    }

    private void askDeleteWeb() {
        Context context = getContext();
        if (context == null || kept == null) return;
        new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.assistant_web_delete_title)
            .setMessage(getString(R.string.assistant_web_delete_body, size(kept.webBytes)))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.tai_delete_all_chats_confirm, (d, which) -> AssistantEngine.getInstance(context).deleteWeb())
            .show();
    }

    /** The files made in chats have a tick of their own, set at first: the row says all of it goes. */
    private void askDeleteAll() {
        Context context = getContext();
        if (context == null || kept == null) return;
        String chats = sizeOrNone(Kind.CHATS), pictures = sizeOrNone(Kind.PICTURES), output = sizeOrNone(Kind.OUTPUT);
        String body = kept.sandboxBytes == 0 ? getString(R.string.assistant_storage_delete_data_body, chats, pictures, output)
            : getString(R.string.assistant_storage_delete_data_body_sandbox, chats, pictures, output, size(kept.sandboxBytes));
        // One more line of the list, before the sentence under it.
        if (kept.webBytes > 0) body = body.replace("\n\n", "\n" + getString(R.string.assistant_storage_delete_data_web, size(kept.webBytes)) + "\n\n");
        AssistantDeleteDialog.ask(context, getString(R.string.assistant_storage_delete_data_title), body, null, true, this::isResumed, files -> {
                AssistantEngine engine = AssistantEngine.getInstance(context);
                engine.deleteAllChats(files);
                engine.deleteSandbox();
                engine.deleteWeb();
            });
    }

    private String sizeOrNone(Kind kind) {
        return kept == null || kept.of(kind).isEmpty() ? getString(R.string.assistant_storage_none) : size(kept.bytes(kind));
    }

    private String size(long bytes) {
        return Formatter.formatShortFileSize(requireContext(), bytes);
    }
}
