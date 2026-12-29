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
 * model becomes Tidy dictation's own pick, which shows on its page and is the user's to change.
 * Where it only stood in for a model on the phone that had no room, it keeps standing in
 * ({@link TaiFunctionModels#onlineStandsIn}). An update changes nobody's options.
 */
public final class TidyOnlineCarryOver {
    private static final String LOG_TAG = "TidyOnlineCarryOver";
    /** Stored once the step has looked, so an online model set up later is never picked for the user. */
    @VisibleForTesting static final String KEY_DONE = "tai_tidy_online_kept";

    private TidyOnlineCarryOver() {}

    /**
     * Whether Tidy dictation, switched on and with an online model set up, went online by itself
     * before: on Automatic, with that model either going first ("Use first") or standing in because
     * no model on the phone could tidy. {@code automatic}: no pick, or a pick of a model that is
     * gone, which was read as Automatic.
     */
    @VisibleForTesting
    static boolean wentOnline(boolean automatic, boolean onlineFirst, boolean aLocalModelTidies) {
        return automatic && (onlineFirst || !aLocalModelTidies);
    }

    /** Whether the online model only stood in, for a model on the phone that Automatic chose. */
    @VisibleForTesting
    static boolean keepsStandIn(boolean automatic, boolean onlineFirst, boolean aLocalModelTidies) {
        return automatic && !onlineFirst && aLocalModelTidies;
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
            String pick = pick(prefs);
            boolean chosen = TaiFunctionModels.VALUE_OFF.equals(pick) || TaiFunctionModels.isRemote(pick);
            if (!prefs.isInAppKeyboardVoicePolishEnabled() || !online.isConfigured() || chosen) {
                finish(prefs, pick, null);
            } else if (pick.isEmpty() && online.prefersRemote()) {
                finish(prefs, pick, online.modelId());
            } else {
                // Whether a picked model is still there, and whether one on the phone tidies, come
                // from the installed models: not a read for this thread.
                new Thread(() -> {
                    try {
                        lookAtInstalled(app, prefs, online, pick);
                    } catch (Throwable t) {
                        Logger.logStackTraceWithMessage(LOG_TAG, "Tidy dictation's online check failed", t);
                    }
                }, "tidy-online-carry-over").start();
            }
        } catch (Throwable t) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Tidy dictation's online check failed", t);
        }
    }

    /** The cases that need the installed models. Not for the main thread. */
    @VisibleForTesting
    static void lookAtInstalled(@NonNull Context app, @NonNull TermuxAppSharedPreferences prefs,
                                @NonNull TaiRemoteSettings online, @NonNull String pick) {
        TaiFunctionModels.Resolution now = TaiFunctionModels.forContext(app).resolve(TaiFunction.TIDY_DICTATION);
        // A picked model that is gone was read as Automatic, and still is.
        boolean automatic = pick.isEmpty() || now.source != TaiFunctionModels.Source.PICK;
        keep(app, prefs, online, pick, automatic, now.modelId != null);
    }

    /** Stores what the old rule gave this install: the online model as the pick, or as the stand-in. */
    @VisibleForTesting
    static void keep(@NonNull Context app, @NonNull TermuxAppSharedPreferences prefs, @NonNull TaiRemoteSettings online,
                     @NonNull String pick, boolean automatic, boolean aLocalModelTidies) {
        boolean went = wentOnline(automatic, online.prefersRemote(), aLocalModelTidies);
        // Local first with a model on the phone: the online model only stood in when that one had no
        // room, and keeps doing so.
        if (keepsStandIn(automatic, online.prefersRemote(), aLocalModelTidies) && pick.equals(pick(prefs))) {
            new TaiSettings(app).setFunctionValue(TaiFunctionModels.KEY_TIDY_ONLINE_STAND_IN,
                TaiFunctionModels.STAND_IN_KEPT);
            Logger.logInfo(LOG_TAG, "Tidy dictation keeps the online model as its stand-in");
        }
        finish(prefs, pick, went ? online.modelId() : null);
    }

    @NonNull
    private static String pick(@NonNull TermuxAppSharedPreferences prefs) {
        String pick = prefs.getInAppKeyboardVoicePolishModelId();
        return pick == null ? "" : pick.trim();
    }

    /** Stores the online model as the pick, unless the user chose something since {@code readPick}. */
    private static void finish(@NonNull TermuxAppSharedPreferences prefs, @NonNull String readPick,
                               @Nullable String onlineModel) {
        if (onlineModel != null && !onlineModel.isEmpty() && readPick.equals(pick(prefs))) {
            prefs.setInAppKeyboardVoicePolishModelId(TaiFunctionModels.REMOTE_PREFIX + onlineModel);
            Logger.logInfo(LOG_TAG, "Tidy dictation keeps the online model, now as its own pick");
        }
        SharedPreferences store = prefs.getSharedPreferences();
        if (store != null) store.edit().putBoolean(KEY_DONE, true).apply();
    }
}
