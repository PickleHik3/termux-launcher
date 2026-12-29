package com.termux.app.assistant.extensions;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import java.util.HashMap;
import java.util.Map;

/**
 * Which extensions the user enabled, each with the hash its files had then. It lies in the app's
 * {@code shared_prefs}, which the Assistant's own tools may only write when the user says so in every
 * mode ({@code OwnTerms}); nothing the model can call enables an extension.
 */
public interface ExtensionStore {
    /** Path to the hash it was enabled with. */
    @NonNull Map<String, String> enabled();

    /** The paths switched off because their files changed. */
    @NonNull Map<String, String> changed();

    void enable(@NonNull String path, @NonNull String hash);

    void disable(@NonNull String path);

    /** Switches it off and remembers that it changed. */
    void changed(@NonNull String path);

    /** The store of this app; read from disk when first asked, so never on the main thread. */
    @NonNull
    static ExtensionStore of(@NonNull Context context) {
        Context app = context.getApplicationContext();
        return new ExtensionStore() {
            private SharedPreferences preferences(String which) {
                return app.getSharedPreferences("assistant_extensions" + which, Context.MODE_PRIVATE);
            }

            private Map<String, String> read(String which) {
                Map<String, String> out = new HashMap<>();
                for (Map.Entry<String, ?> entry : preferences(which).getAll().entrySet()) {
                    out.put(entry.getKey(), String.valueOf(entry.getValue()));
                }
                return out;
            }

            @NonNull @Override public Map<String, String> enabled() {
                return read("");
            }

            @NonNull @Override public Map<String, String> changed() {
                return read("_changed");
            }

            @Override public void enable(@NonNull String path, @NonNull String hash) {
                preferences("_changed").edit().remove(path).apply();
                preferences("").edit().putString(path, hash).apply();
            }

            @Override public void disable(@NonNull String path) {
                preferences("_changed").edit().remove(path).apply();
                preferences("").edit().remove(path).apply();
            }

            @Override public void changed(@NonNull String path) {
                preferences("").edit().remove(path).apply();
                preferences("_changed").edit().putString(path, "changed").apply();
            }
        };
    }
}
