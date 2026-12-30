package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.app.assistant.AssistantEngine;
import com.termux.app.assistant.extensions.AssistantExtensions;
import com.termux.app.assistant.extensions.ExtensionInfo;
import com.termux.app.assistant.extensions.ExtensionInstall;
import com.termux.app.fragments.settings.SettingsMaterialDialogs;
import com.termux.app.fragments.settings.SettingsValuePreference;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Settings › AI › Assistant › Extensions (ADR 0081): what they run in, to install; each one found, to
 * turn on or off; and packages, to add or remove. Installs run on the app's install screen.
 */
@Keep
public class AssistantExtensionsFragment extends AssistantKeepsFragment<AssistantExtensionsFragment.Found> {
    static final String KEY_SETUP = "assistant_extensions_setup";
    static final String KEY_ADD = "assistant_extensions_add";

    static final class Found {
        @NonNull List<ExtensionInfo> all = new ArrayList<>();
        /** Installs what is missing; null when nothing is. */
        @Nullable InstallJob setup;
    }

    private boolean shownInstalling;
    /** An install that began or ended shows at once; not every line it writes. */
    private final InstallRun.Listener installs = () -> {
        Context context = getContext();
        if (context != null && installing(context) != shownInstalling) refresh();
    };

    @Override
    int title() {
        return R.string.assistant_extensions_title;
    }

    @Override
    int lede() {
        return R.string.assistant_extensions_lede;
    }

    @Override
    public void onResume() {
        Context context = getContext();
        // Before the first read: an install that ends while it reads is then seen to have ended.
        if (context != null) shownInstalling = installing(context);
        super.onResume();
        if (context != null) InstallRun.get(context).addListener(installs);
    }

    @Override
    public void onPause() {
        Context context = getContext();
        if (context != null) InstallRun.get(context).removeListener(installs);
        super.onPause();
    }

    private static boolean installing(@NonNull Context context) {
        return InstallRun.get(context).holdsKind(InstallJob.Kind.EXTENSION);
    }

    @NonNull
    @Override
    Found read(@NonNull Context app) {
        Found found = new Found();
        AssistantExtensions extensions = AssistantEngine.getInstance(app).extensions();
        if (extensions == null) return found;
        found.all = extensions.list();
        ExtensionInstall install = extensions.install();
        if (install != null && install.status().state != ExtensionInstall.State.READY) {
            found.setup = install.job(app.getString(R.string.assistant_extensions_title));
        }
        return found;
    }

    @Override
    void show(@NonNull Context context, @NonNull PreferenceScreen screen, @NonNull Found found) {
        shownInstalling = installing(context);
        PreferenceCategory rows = new PreferenceCategory(context);
        screen.addPreference(rows);
        if (shownInstalling) {
            rows.addPreference(row(context, getString(R.string.settings_x11_desktop_installing), null,
                () -> InstallRunFragment.open(requireActivity())));
        } else if (found.setup != null) {
            Preference setup = row(context, getString(R.string.assistant_extensions_setup),
                getString(R.string.assistant_extensions_setup_line),
                () -> InstallRunFragment.run(requireActivity(), found.setup));
            setup.setKey(KEY_SETUP);
            rows.addPreference(setup);
        }
        for (ExtensionInfo info : found.all) {
            SettingsValuePreference row = new SettingsValuePreference(context, null);
            row.setTitle(info.name);
            row.setSummary(info.changed ? getString(R.string.assistant_extension_changed)
                : info.error != null ? getString(R.string.assistant_extension_error) : shown(info.path.getPath()));
            row.setValue(getString(info.enabled ? R.string.trmx_settings_on : R.string.trmx_settings_off), false);
            // One that is on with nothing to run it stops the Assistant's every command, so it can only be turned off.
            boolean usable = info.enabled || found.setup == null;
            row.setEnabled(usable);
            // Nothing opens, so no chevron keeps its place at the end.
            row.setSelectable(usable);
            row.setOnPreferenceClickListener(p -> {
                ask(info);
                return true;
            });
            rows.addPreference(row);
        }
        if (found.setup == null && !shownInstalling) {
            Preference add = row(context, getString(R.string.assistant_extensions_add), null, this::add);
            add.setKey(KEY_ADD);
            rows.addPreference(add);
        }
        if (found.all.isEmpty()) screen.addPreference(note(context, getString(R.string.assistant_extensions_none)));
    }

    /** What the extension is, and the one question about it: on, with what that allows, or off. */
    private void ask(@NonNull ExtensionInfo info) {
        Context context = getContext();
        if (context == null) return;
        Context app = context.getApplicationContext();
        StringBuilder text = new StringBuilder();
        if (!info.enabled) text.append(getString(R.string.assistant_extension_warning)).append("\n\n");
        text.append(shown(info.path.getPath()));
        if (info.error != null) text.append("\n\n").append(shown(info.error));
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(info.name)
            .setMessage(text)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(info.enabled ? R.string.assistant_extension_turn_off : R.string.termux_x11_turn_on, (d, which) ->
                change(() -> {
                    AssistantExtensions extensions = extensions(app);
                    if (info.enabled) extensions.disable(info.path);
                    else extensions.enable(info.path);
                }));
        if (info.kind == ExtensionInfo.Kind.PACKAGE) dialog.setNeutralButton(R.string.tai_remote_remove_title, (d, which) ->
            change(() -> {
                if (extensions(app).packages() != null) extensions(app).packages().remove(info.path);
            }));
        dialog.show();
    }

    private void add() {
        Context context = getContext();
        if (context == null) return;
        Context app = context.getApplicationContext();
        EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint(R.string.assistant_extensions_add_hint);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
            .setTitle(R.string.assistant_extensions_add)
            .setView(SettingsMaterialDialogs.wrap(context, input))
            .setPositiveButton(R.string.settings_install_action, null)
            .setNegativeButton(android.R.string.cancel, null)
            .show();
        // Not through the builder: a source that is none keeps the dialog, with what was typed.
        Button install = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        install.setOnClickListener(button -> {
            try {
                AssistantExtensions extensions = extensions(app);
                if (extensions.packages() == null) return;
                InstallJob job = extensions.packages().job(input.getText().toString());
                dialog.dismiss();
                InstallRunFragment.run(requireActivity(), job);
            } catch (IOException e) {
                input.setError(getString(R.string.assistant_extensions_add_bad));
            }
        });
    }

    @NonNull
    private static AssistantExtensions extensions(@NonNull Context app) throws IOException {
        AssistantExtensions extensions = AssistantEngine.getInstance(app).extensions();
        if (extensions == null) throw new IOException("No extensions.");
        return extensions;
    }
}
