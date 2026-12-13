package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.fragments.settings.MaterialPreferenceFragment;
import com.termux.app.fragments.settings.SettingsLayoutUtils;
import com.termux.app.x11.ShellEnvironment;
import com.termux.app.x11.ShellEnvironmentFiles;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Workspace › Linux apps › Environment: the variables every shell gets ({@link ShellEnvironment}),
 * what each does and what it holds now, the ones apps opened from the app drawer get as well, and
 * where the user's own go. A switch turns a variable off for new shells by writing the launcher's
 * file in the user's {@code environment.d}, the same folder their own values live in.
 *
 * <p>Built at runtime: the values are read from the prefix's file off the main thread.
 */
@Keep
public final class LinuxEnvironmentFragment extends MaterialPreferenceFragment {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "linux-environment");
        thread.setDaemon(true);
        return thread;
    });

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;
        setPreferenceScreen(getPreferenceManager().createPreferenceScreen(context));
        SettingsLayoutUtils.applyScreenLayout(this);
        io.execute(() -> {
            Map<String, String> now = values(read(new File(TermuxConstants.TERMUX_PREFIX_DIR, ShellEnvironment.FILE_PATH)));
            List<String> off = ShellEnvironmentFiles.switchedOff();
            handler.post(() -> bind(now, off));
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() != null) getActivity().setTitle(R.string.settings_environment_title);
    }

    @Override
    public void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private void bind(@NonNull Map<String, String> now, @NonNull List<String> off) {
        if (!isAdded()) return;
        PreferenceScreen screen = getPreferenceScreen();
        if (screen == null) return;
        Context context = screen.getContext();
        screen.removeAll();

        PreferenceCategory shells = category(screen, "env_shells", R.string.settings_environment_group_shells);
        for (ShellEnvironment.Variable variable : ShellEnvironment.VARIABLES) {
            String value = variable == ShellEnvironment.XDG_RUNTIME_DIR
                ? TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH : now.get(variable.name);
            String purpose = context.getString(variable.summary);
            String summary = value == null
                ? context.getString(R.string.settings_environment_not_set, purpose)
                : context.getString(R.string.settings_environment_now, purpose, value);
            Preference row;
            if (variable.switchable) {
                SwitchPreferenceCompat toggle = new SwitchPreferenceCompat(context);
                toggle.setPersistent(false);
                toggle.setChecked(!off.contains(variable.name));
                toggle.setOnPreferenceChangeListener((preference, on) -> {
                    boolean turnOn = Boolean.TRUE.equals(on);
                    io.execute(() -> {
                        boolean saved = ShellEnvironmentFiles.setSwitchedOff(variable.name, !turnOn);
                        if (saved) return;
                        handler.post(() -> {
                            if (!isAdded()) return;
                            toggle.setChecked(!turnOn);
                            toggle.setSummary(context.getString(R.string.settings_environment_switch_failed,
                                "~/" + ShellEnvironment.SWITCHES_FILE));
                        });
                    });
                    return true;
                });
                row = toggle;
            } else {
                row = new Preference(context);
                row.setSelectable(false);
            }
            row.setKey("env_" + variable.name);
            row.setTitle(variable.name);
            row.setSummary(summary);
            shells.addPreference(row);
        }

        PreferenceCategory apps = category(screen, "env_apps", R.string.settings_environment_group_apps);
        apps.addPreference(info(context, "env_GDK_BACKEND", "GDK_BACKEND",
            context.getString(R.string.settings_environment_now,
                context.getString(R.string.settings_environment_gdk_backend), "wayland,x11")));
        apps.addPreference(info(context, "env_QT_QPA_PLATFORM", "QT_QPA_PLATFORM",
            context.getString(R.string.settings_environment_now,
                context.getString(R.string.settings_environment_qt_qpa_platform), "wayland;xcb")));
        apps.addPreference(info(context, "env_graphics",
            context.getString(R.string.settings_environment_graphics_title),
            context.getString(R.string.settings_environment_graphics)));

        PreferenceCategory yours = category(screen, "env_yours", R.string.settings_environment_group_yours);
        yours.addPreference(info(context, "env_user_dir", "~/" + ShellEnvironment.USER_DIR,
            context.getString(R.string.settings_environment_yours)));
        SettingsLayoutUtils.applyScreenLayout(this);
    }

    @NonNull
    private static PreferenceCategory category(@NonNull PreferenceScreen screen, @NonNull String key, int title) {
        PreferenceCategory category = new PreferenceCategory(screen.getContext());
        category.setKey(key);
        category.setTitle(title);
        screen.addPreference(category);
        return category;
    }

    @NonNull
    private static Preference info(@NonNull Context context, @NonNull String key, @NonNull CharSequence title,
                                   @NonNull CharSequence summary) {
        Preference row = new Preference(context);
        row.setKey(key);
        row.setTitle(title);
        row.setSummary(summary);
        row.setSelectable(false);
        return row;
    }

    /** {@code NAME -> value} for each line of the launcher's file that sets one. */
    @VisibleForTesting
    @NonNull
    static Map<String, String> values(@Nullable String file) {
        Map<String, String> out = new HashMap<>();
        if (file == null) return out;
        for (String line : file.split("\n")) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            if (eq > 0) out.put(line.substring(0, eq), line.substring(eq + 1));
        }
        return out;
    }

    @Nullable
    private static String read(@NonNull File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
