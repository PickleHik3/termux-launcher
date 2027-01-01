package com.termux.ai;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;

import androidx.annotation.DrawableRes;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.notice.AppNotice;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Dictation, Read aloud and sorting apps each need a model of their own. Setup does not fetch
 * them: a feature asks the first time it is used, with the size, and says when it is ready.
 */
public final class FirstUse {

    private FirstUse() {}

    /** Where a feature stands whose model is not on the phone. */
    public enum Stand {
        /** This phone does not run it. */
        NEVER,
        /** Its model can be downloaded now. */
        ASK,
        /** Its model is on the way. */
        COMING
    }

    /** What a feature needs before it can be used. */
    public static final class Need {
        @NonNull public final Stand stand;
        /** The model this phone runs the feature with; null when it runs none. */
        @Nullable final String modelId;
        /** The download as people read it: 97 MB. */
        @NonNull public final String size;
        /** How far a download on the way is, 0 to 100. */
        public final int percent;

        Need(@NonNull Stand stand, @Nullable String modelId, @NonNull String size, int percent) {
            this.stand = stand;
            this.modelId = modelId;
            this.size = size;
            this.percent = percent;
        }
    }

    /** Asks a question with two answers; a tap outside is neither. */
    public interface Asker {
        void ask(@NonNull String title, @NonNull String message, @NonNull String other,
                 @NonNull Runnable onOther, @NonNull String confirm, @NonNull Runnable onConfirm);
    }

    /** Asks which languages to download TinyASR for, with a second button, and starts the download. */
    public interface LanguageAsker {
        void ask(@NonNull String other, @NonNull Runnable onOther);
    }

    // ---- what a feature needs -------------------------------------------------------------------

    @NonNull
    public static Need need(@NonNull Context context, @NonNull TaiFunction function) {
        return need(TaiTierPolicy.Env.forDevice(context), function,
            TaiDownloadHub.get(context).snapshot(), ModelSize.catalog(context));
    }

    @NonNull
    static Need need(@NonNull TaiTierPolicy.Env env, @NonNull TaiFunction function,
                     @NonNull List<TaiDownloadHub.Snapshot> downloads, @NonNull ModelSize.Of sizes) {
        String model = TaiTierPolicy.platformAllows(env, function)
            ? TaiTierPolicy.automatic(env, function).modelId : null;
        if (model == null) return new Need(Stand.NEVER, null, "", 0);
        TaiDownloadHub.Snapshot latest = latest(downloads, model);
        String size = ModelSize.text(sizes.bytesOf(model));
        if (latest == null || !onTheWay(latest)) return new Need(Stand.ASK, model, size, 0);
        int percent = latest.totalBytes <= 0L ? 0 : (int) Math.min(100L, latest.bytesRead * 100L / latest.totalBytes);
        return new Need(Stand.COMING, model, size, percent);
    }

    @Nullable
    private static TaiDownloadHub.Snapshot latest(@NonNull List<TaiDownloadHub.Snapshot> downloads,
                                                  @NonNull String model) {
        TaiDownloadHub.Snapshot latest = null;
        for (TaiDownloadHub.Snapshot download : downloads) // oldest first
            if (model.equals(download.modelId)) latest = download;
        return latest;
    }

    private static boolean onTheWay(@NonNull TaiDownloadHub.Snapshot download) {
        return download.isLive() || TaiDownloadQueue.continuesByItself(download.record);
    }

    // ---- asking ---------------------------------------------------------------------------------

    /**
     * Dictation was asked for and the phone has no model for it. {@code recognizer} is the button
     * that dictates with the phone's own recognizer, null when it has none. Where the model comes a
     * language at a time, {@code languages} asks instead.
     *
     * @return false when this phone cannot do it, so the recognizer is all there is
     */
    @MainThread
    public static boolean dictation(@NonNull Context context, @NonNull Asker asker, @NonNull LanguageAsker languages,
                                    @Nullable String recognizer, @NonNull Runnable onRecognizer) {
        if (asksLanguages(need(context, TaiFunction.VOICE_TYPING))) {
            languages.ask(recognizer == null ? context.getString(R.string.flow_ai_none) : recognizer,
                recognizer == null ? () -> {} : onRecognizer);
            return true;
        }
        return ask(context, TaiFunction.VOICE_TYPING, R.string.first_use_dictation_title,
            R.string.first_use_dictation_body, asker, recognizer, onRecognizer);
    }

    /** Read aloud was asked for and the phone has no voice for it. */
    @MainThread
    public static void readAloud(@NonNull Context context, @NonNull Asker asker) {
        ask(context, TaiFunction.READ_ALOUD, R.string.first_use_read_aloud_title,
            R.string.first_use_read_aloud_body, asker, null, () -> {});
    }

    private static boolean ask(@NonNull Context context, @NonNull TaiFunction function, @StringRes int title,
                               @StringRes int body, @NonNull Asker asker, @Nullable String other,
                               @NonNull Runnable onOther) {
        Need need = need(context, function);
        if (need.stand == Stand.NEVER) return false;
        if (need.stand == Stand.COMING) {
            AppNotice.show(context, icon(function), coming(context, function, need), false);
            return true;
        }
        asker.ask(context.getString(title), question(context, body, need),
            other == null ? context.getString(R.string.flow_ai_none) : other,
            other == null ? () -> {} : onOther,
            context.getString(R.string.assistant_download), () -> download(context, function));
        return true;
    }

    /** Whether {@code need} is a download the user picks the languages of. */
    public static boolean asksLanguages(@NonNull Need need) {
        return need.stand == Stand.ASK && TinyAsrPacks.MODEL_ID.equals(need.modelId);
    }

    /** Dictation's question, for a page that asks on a notice of its own. */
    @NonNull
    public static String dictationBody(@NonNull Context context, @NonNull Need need) {
        return question(context, R.string.first_use_dictation_body, need);
    }

    @NonNull
    private static String question(@NonNull Context context, @StringRes int body, @NonNull Need need) {
        String question = context.getString(body, need.size);
        return onMobileData(context) ? question + " " + context.getString(R.string.first_use_mobile_data) : question;
    }

    /** "Dictation is downloading · 40%". */
    @NonNull
    public static String coming(@NonNull Context context, @NonNull TaiFunction function, @NonNull Need need) {
        return context.getString(R.string.first_use_coming, name(context, function), need.percent);
    }

    // ---- the download ---------------------------------------------------------------------------

    /** The download each feature waits for, so it can say when it is ready. */
    private static final Map<TaiFunction, Ready> WAITING = new EnumMap<>(TaiFunction.class);

    /** Downloads what {@code function} needs and says when it can be used. */
    @MainThread
    public static void download(@NonNull Context context, @NonNull TaiFunction function) {
        Context app = context.getApplicationContext();
        Need need = need(app, function);
        if (need.modelId == null) return;
        Ready before = WAITING.remove(function);
        if (before != null) TaiDownloadHub.get(app).removeListener(before);
        Ready ready = new Ready(app, function, need.modelId);
        WAITING.put(function, ready);
        TaiDownloadHub.get(app).addListener(ready);
        // The size was on the question: a metered line is not a reason to skip it.
        AiModelDownloads.start(app, Collections.singletonList(need.modelId), false);
        AppNotice.show(context, icon(function), coming(context, function, need), false);
    }

    /** Waits for one download and says once that its feature is ready. */
    private static final class Ready implements TaiDownloadHub.Listener {
        private final Context app;
        private final TaiFunction function;
        private final String model;
        /** The new download has been seen; a record of an older one says nothing about it. */
        private boolean started;

        Ready(@NonNull Context app, @NonNull TaiFunction function, @NonNull String model) {
            this.app = app;
            this.function = function;
            this.model = model;
        }

        @Override
        public void onDownloadsChanged(@NonNull List<TaiDownloadHub.Snapshot> downloads) {
            TaiDownloadHub.Snapshot download = latest(downloads, model);
            if (download == null) return;
            if (onTheWay(download)) {
                started = true;
                return;
            }
            if (!started) return;
            // A failed or stopped download is told by its own notification; the next use asks again.
            TaiDownloadHub.get(app).removeListener(this);
            WAITING.remove(function, this);
            if (!TaiModelStore.STATE_INSTALLED.equals(download.status)) return;
            if (function == TaiFunction.READ_ALOUD) TaiReadAloud.invalidateAvailability();
            AppNotice.show(app, icon(function), app.getString(R.string.first_use_ready, name(app, function)), true);
        }
    }

    // ---- words and marks ------------------------------------------------------------------------

    @NonNull
    private static String name(@NonNull Context context, @NonNull TaiFunction function) {
        return context.getString(function == TaiFunction.VOICE_TYPING ? R.string.tai_fn_name_voice_typing
            : function == TaiFunction.READ_ALOUD ? R.string.tai_fn_name_read_aloud
            : R.string.first_use_sorting_name);
    }

    @DrawableRes
    private static int icon(@NonNull TaiFunction function) {
        return function == TaiFunction.VOICE_TYPING ? R.drawable.ic_rl_mic
            : function == TaiFunction.READ_ALOUD ? R.drawable.ic_symbol_read_aloud : R.drawable.ic_symbol_smart_toy;
    }

    public static boolean onMobileData(@NonNull Context context) {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkCapabilities network = manager == null ? null
            : manager.getNetworkCapabilities(manager.getActiveNetwork());
        return network != null && network.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
    }
}
