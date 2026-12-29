package com.termux.ai;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * Tidy dictation on Automatic no longer goes to the online model by itself
 * ({@link TaiFunctionModels#automaticGoesOnline}). An install where it did keeps that: once, the online
 * model becomes Tidy dictation's own pick, which shows on its page and is the user's to change. An
 * update changes nobody's options.
 */
public final class TidyOnlineCarryOver {
    private static final String LOG_TAG = "TidyOnlineCarryOver";
    /** Stored once the step has looked, so an online model set up later is never picked for the user. */
    @VisibleForTesting static final String KEY_DONE = "tai_tidy_online_kept";

    private TidyOnlineCarryOver() {}

    /**
     * Whether Tidy dictation went online by itself before: its switch on, Automatic, an online model
     * set up, and that model either going first ("Use first") or standing in because no model on the
     * phone could tidy.
     */
    @VisibleForTesting
    static boolean wentOnline(boolean tidyOn, @Nullable String pick, boolean onlineSetUp, boolean onlineFirst,
                              boolean aLocalModelTidies) {
        return tidyOn && (pick == null || pick.isEmpty()) && onlineSetUp && (onlineFirst || !aLocalModelTidies);
    }

    /** Once per install, at start-up. Never throws. */
    public static void runOnce(@NonNull Context context) {
        try {
            Context app = context.getApplicationContext();
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, false);
            if (prefs == null) return;
            SharedPreferences store = prefs.getSharedPreferences();
            if (store == null || store.getBoolean(KEY_DONE, false)) return;
            TaiRemoteSettings online = new TaiRemoteSettings(app);
            boolean tidyOn = prefs.isInAppKeyboardVoicePolishEnabled();
            String pick = prefs.getInAppKeyboardVoicePolishModelId();
            boolean setUp = online.isConfigured();
            if (!wentOnline(tidyOn, pick, setUp, true, false)) {
                finish(prefs, null);
            } else if (online.prefersRemote()) {
                finish(prefs, online.modelId());
            } else {
                // Local goes first: it went online only where no model on the phone tidies. Reading
                // those is not for this thread.
                new Thread(() -> {
                    try {
                        boolean local = TaiFunctionModels.forContext(app)
                            .resolve(TaiFunction.TIDY_DICTATION).modelId != null;
                        finish(prefs, wentOnline(tidyOn, pick, setUp, false, local) ? online.modelId() : null);
                    } catch (Throwable t) {
                        Logger.logStackTraceWithMessage(LOG_TAG, "Tidy dictation's online check failed", t);
                    }
                }, "tidy-online-carry-over").start();
            }
        } catch (Throwable t) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Tidy dictation's online check failed", t);
        }
    }

    private static void finish(@NonNull TermuxAppSharedPreferences prefs, @Nullable String onlineModel) {
        if (onlineModel != null && !onlineModel.isEmpty()) {
            prefs.setInAppKeyboardVoicePolishModelId(TaiFunctionModels.REMOTE_PREFIX + onlineModel);
            Logger.logInfo(LOG_TAG, "Tidy dictation keeps the online model, now as its own pick");
        }
        SharedPreferences store = prefs.getSharedPreferences();
        if (store != null) store.edit().putBoolean(KEY_DONE, true).apply();
    }
}
