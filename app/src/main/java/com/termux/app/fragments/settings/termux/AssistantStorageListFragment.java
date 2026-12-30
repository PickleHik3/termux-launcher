package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;
import android.text.format.Formatter;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.assistant.AssistantDeleteDialog;
import com.termux.app.assistant.AssistantEngine;
import com.termux.app.assistant.AssistantStorage;
import com.termux.app.assistant.AssistantStorage.Item;
import com.termux.app.assistant.AssistantStorage.Kind;
import com.termux.app.fragments.settings.SettingsValuePreference;

import java.util.Collections;
import java.util.List;

/** Settings › AI › Assistant › Storage › one kind: the chats that have any of it, largest first, to delete it. */
@Keep
public class AssistantStorageListFragment extends AssistantKeepsFragment<List<Item>> {
    private final AssistantEngine.Listener listener = new AssistantEngine.Listener() {
        @Override public void onMessageChanged(long chatId, long messageId) {
        }

        @Override public void onChatsChanged() {
            refresh();
        }
    };

    @NonNull
    static Bundle arguments(@NonNull Kind kind) {
        Bundle arguments = new Bundle();
        arguments.putString(SettingsActivity.EXTRA_INITIAL_PLACE, kind.name());
        return arguments;
    }

    @NonNull
    private Kind kind() {
        String name = getArguments() == null ? null : getArguments().getString(SettingsActivity.EXTRA_INITIAL_PLACE);
        for (Kind each : Kind.values()) if (each.name().equals(name)) return each;
        return Kind.FILES;
    }

    @Override
    int title() {
        return AssistantStorageFragment.title(kind());
    }

    @Override
    int lede() {
        switch (kind()) {
            case FILES: return R.string.assistant_storage_files_lede;
            case PICTURES: return R.string.assistant_storage_pictures_lede;
            case OUTPUT: return R.string.assistant_storage_output_lede;
            default: return 0;
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) AssistantEngine.getInstance(getActivity()).addListener(listener);
    }

    @Override
    public void onPause() {
        if (getActivity() != null) AssistantEngine.getInstance(getActivity()).removeListener(listener);
        super.onPause();
    }

    @NonNull
    @Override
    List<Item> read(@NonNull Context app) {
        return AssistantEngine.getInstance(app).storage().read().of(kind());
    }

    @Override
    void show(@NonNull Context context, @NonNull PreferenceScreen screen, @NonNull List<Item> items) {
        if (items.isEmpty()) {
            screen.addPreference(note(context, getString(R.string.assistant_storage_nothing)));
            return;
        }
        Kind kind = kind();
        PreferenceCategory all = new PreferenceCategory(context);
        screen.addPreference(all);
        for (Item item : items) {
            SettingsValuePreference row = new SettingsValuePreference(context, null);
            row.setTitle(name(item));
            row.setValue(Formatter.formatShortFileSize(context, item.bytes), false);
            String count = kind == Kind.CHATS ? null : getResources().getQuantityString(
                kind == Kind.PICTURES ? R.plurals.assistant_storage_picture_count : R.plurals.assistant_storage_file_count,
                item.files, item.files);
            row.setSummary(item.works ? getString(R.string.assistant_storage_works) : count);
            // What it uses is not taken from under it. The chat itself can go: that ends its answer.
            row.setEnabled(!item.works || kind == Kind.CHATS);
            row.setOnPreferenceClickListener(tapped -> {
                ask(context, kind, item);
                return true;
            });
            all.addPreference(row);
        }
    }

    private String name(Item item) {
        return item.title == null ? getString(R.string.assistant_storage_gone)
            : item.title.isEmpty() ? getString(R.string.assistant_chat_title_new) : item.title;
    }

    private void ask(Context context, Kind kind, Item item) {
        if (kind == Kind.CHATS) {
            AssistantDeleteDialog.ask(context, getString(R.string.assistant_delete_title),
                getString(R.string.assistant_delete_body, name(item)) + " " + getString(R.string.assistant_storage_no_undo),
                Collections.singleton(item.chatId), false, this::isResumed,
                files -> AssistantEngine.getInstance(context).deleteChat(item.chatId, files));
            return;
        }
        StringBuilder message = new StringBuilder();
        if (kind == Kind.FILES) {
            message.append(String.join("\n", item.largest));
            int more = item.files - item.largest.size();
            if (more > 0) message.append('\n').append(getResources().getQuantityString(R.plurals.assistant_storage_more_files, more, more));
            message.append("\n\n");
        }
        message.append(getString(item.title == null ? R.string.assistant_storage_no_undo : R.string.assistant_storage_chat_stays));
        Context app = context.getApplicationContext();
        new MaterialAlertDialogBuilder(context)
            .setTitle(getResources().getQuantityString(kind == Kind.PICTURES ? R.plurals.assistant_storage_delete_pictures_title
                : R.plurals.assistant_storage_delete_files_title, item.files, item.files))
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.assistant_delete, (d, which) ->
                change(() -> AssistantEngine.getInstance(app).storage().delete(kind, item.chatId)))
            .show();
    }
}
